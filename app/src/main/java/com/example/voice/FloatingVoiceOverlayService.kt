package com.example.voice

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.AioContainer
import com.example.ui.theme.ThemeProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class FloatingVoiceOverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var coordinator: VoiceCallSessionCoordinator
    private lateinit var windowManager: WindowManager

    private var stateJob: Job? = null
    private var overlayContainer: LinearLayout? = null
    private var topRowContainer: LinearLayout? = null
    private var orbCanvasView: SystemFloatingOrbView? = null
    private var quickMenuLayout: LinearLayout? = null
    private var muteButtonView: SystemOrbMuteView? = null
    private var transcriptButtonView: SystemOrbTranscriptView? = null
    private var transcriptPeekCard: LinearLayout? = null
    private var transcriptPeekText: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var edgeSnapAnimator: ValueAnimator? = null

    private var isQuickMenuExpanded = false
    private var isTranscriptPeekExpanded = false
    private var anchoredRight = true

    override fun onCreate() {
        super.onCreate()
        coordinator = AioContainer.getInstance(applicationContext).voiceSessionCoordinator
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_END_CALL -> {
                coordinator.requestEndCall()
                removeOverlayView()
                stopSelfSafe()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                coordinator.requestToggleMute()
            }
            ACTION_OPEN_CALL -> {
                coordinator.requestExpandFromSystem()
                launchMainActivity(expandVoice = true)
            }
        }

        val notification = buildNotification(coordinator.state.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } catch (_: Exception) {
                startForeground(NOTIFICATION_ID, notification)
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        observeCoordinatorState()
        return START_STICKY
    }

    private fun observeCoordinatorState() {
        if (stateJob != null) return
        stateJob = serviceScope.launch {
            combine(coordinator.state, coordinator.isAppForeground) { voiceState, isForeground ->
                voiceState to isForeground
            }.collect { (voiceState, isForeground) ->
                if (!voiceState.isOpen) {
                    removeOverlayView()
                    stopSelfSafe()
                    return@collect
                }

                val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, buildNotification(voiceState))

                val shouldShowSystemOrb = !isForeground &&
                    voiceState.isMinimized &&
                    Settings.canDrawOverlays(this@FloatingVoiceOverlayService)

                if (shouldShowSystemOrb) {
                    ensureOverlayAttached()
                    orbCanvasView?.updateCallState(
                        phase = voiceState.phase,
                        amplitude = voiceState.amplitude,
                        isMuted = voiceState.isMuted,
                        extendedVisuals = voiceState.extendedVisuals,
                        themeProfile = voiceState.themeProfile
                    )
                    muteButtonView?.setMuted(voiceState.isMuted)
                    transcriptButtonView?.setActive(isTranscriptPeekExpanded)
                    val peekBody = when {
                        voiceState.liveUserPartial.isNotBlank() -> "You: ${voiceState.liveUserPartial}"
                        voiceState.currentReplyPartial.isNotBlank() -> voiceState.currentReplyPartial
                        voiceState.transcriptTurns.isNotEmpty() -> {
                            val last = voiceState.transcriptTurns.last()
                            "${if (last.isUser) "You" else voiceState.modelName}: ${last.text}"
                        }
                        else -> "Listening live — tap to expand call."
                    }
                    transcriptPeekText?.text = peekBody
                } else {
                    removeOverlayView()
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureOverlayAttached() {
        if (overlayContainer != null) return

        val density = resources.displayMetrics.density
        val orbDiameterPx = (72 * density).toInt()
        val actionPillSizePx = (42 * density).toInt()
        val quickMenuWidthPx = (184 * density).toInt()
        val gapPx = (8 * density).toInt()
        val expandedRowWidthPx = orbDiameterPx + gapPx + quickMenuWidthPx
        val marginPx = (14 * density).toInt()
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels

        anchoredRight = true
        isQuickMenuExpanded = false
        isTranscriptPeekExpanded = false

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenWidth - orbDiameterPx - marginPx
            y = (screenHeight * 0.28f).toInt()
        }
        layoutParams = params

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRowContainer = topRow

        val orbView = SystemFloatingOrbView(this).apply {
            layoutParams = LinearLayout.LayoutParams(orbDiameterPx, orbDiameterPx)
            contentDescription = "Floating AIO Voice Call Orb. Tap for quick menu."
        }
        orbCanvasView = orbView

        val quickMenu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(quickMenuWidthPx, (50 * density).toInt()).apply {
                marginStart = 0
                marginEnd = 0
            }
            setPadding((6 * density).toInt(), (4 * density).toInt(), (6 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 999f * density
                setColor(Color.parseColor("#EE0E131D"))
                setStroke((1f * density).toInt().coerceAtLeast(1), Color.parseColor("#557AA2FF"))
            }
            visibility = View.GONE
        }
        quickMenuLayout = quickMenu

        val muteBtn = SystemOrbMuteView(this).apply {
            layoutParams = LinearLayout.LayoutParams(actionPillSizePx, actionPillSizePx)
            contentDescription = "Toggle Microphone Mute"
            setOnClickListener {
                coordinator.requestToggleMute()
            }
        }
        muteButtonView = muteBtn

        val peekTextView = TextView(this).apply {
            setTextColor(Color.parseColor("#EEF2FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            text = "Listening live..."
        }
        transcriptPeekText = peekTextView

        val peekTitleView = TextView(this).apply {
            setTextColor(Color.parseColor("#9EC5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            text = "LIVE CAPTION · TAP TO EXPAND"
            setPadding(0, 0, 0, (4 * density).toInt())
        }

        val peekCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(expandedRowWidthPx, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = gapPx
            }
            setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 18f * density
                setColor(Color.parseColor("#EE0E131D"))
                setStroke((1f * density).toInt().coerceAtLeast(1), Color.parseColor("#557AA2FF"))
            }
            visibility = View.GONE
            addView(peekTitleView)
            addView(peekTextView)
            setOnClickListener {
                isQuickMenuExpanded = false
                isTranscriptPeekExpanded = false
                coordinator.requestExpandFromSystem()
                launchMainActivity(expandVoice = true)
            }
        }
        transcriptPeekCard = peekCard

        val transcriptBtn = SystemOrbTranscriptView(this).apply {
            layoutParams = LinearLayout.LayoutParams(actionPillSizePx, actionPillSizePx)
            contentDescription = "Toggle Transcript Peek"
            setOnClickListener {
                isTranscriptPeekExpanded = !isTranscriptPeekExpanded
                setActive(isTranscriptPeekExpanded)
                peekCard.visibility = if (isQuickMenuExpanded && isTranscriptPeekExpanded) View.VISIBLE else View.GONE
                layoutParams?.let { p ->
                    runCatching { windowManager.updateViewLayout(container, p) }
                }
            }
        }
        transcriptButtonView = transcriptBtn

        val expandBtn = SystemOrbExpandView(this).apply {
            layoutParams = LinearLayout.LayoutParams(actionPillSizePx, actionPillSizePx)
            contentDescription = "Expand Voice Call"
            setOnClickListener {
                isQuickMenuExpanded = false
                isTranscriptPeekExpanded = false
                coordinator.requestExpandFromSystem()
                launchMainActivity(expandVoice = true)
            }
        }

        val closeBtn = SystemOrbCloseView(this).apply {
            layoutParams = LinearLayout.LayoutParams(actionPillSizePx, actionPillSizePx)
            contentDescription = "End Voice Call"
            setOnClickListener {
                coordinator.requestEndCall()
                removeOverlayView()
                stopSelfSafe()
            }
        }

        quickMenu.addView(muteBtn)
        quickMenu.addView(transcriptBtn)
        quickMenu.addView(expandBtn)
        quickMenu.addView(closeBtn)

        fun applyMenuPlacement() {
            topRow.removeAllViews()
            val menuLp = quickMenu.layoutParams as LinearLayout.LayoutParams
            if (anchoredRight) {
                menuLp.marginStart = 0
                menuLp.marginEnd = gapPx
                topRow.addView(quickMenu)
                topRow.addView(orbView)
                container.gravity = Gravity.END
            } else {
                menuLp.marginStart = gapPx
                menuLp.marginEnd = 0
                topRow.addView(orbView)
                topRow.addView(quickMenu)
                container.gravity = Gravity.START
            }
            quickMenu.layoutParams = menuLp
            quickMenu.visibility = if (isQuickMenuExpanded) View.VISIBLE else View.GONE
            peekCard.visibility = if (isQuickMenuExpanded && isTranscriptPeekExpanded) View.VISIBLE else View.GONE

            layoutParams?.let { p ->
                val activeW = if (isQuickMenuExpanded) expandedRowWidthPx else orbDiameterPx
                p.x = if (anchoredRight) {
                    (screenWidth - activeW - marginPx).coerceAtLeast(marginPx)
                } else {
                    marginPx
                }
                runCatching { windowManager.updateViewLayout(container, p) }
            }
        }

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var isDragging = false
        val touchSlop = (10 * density)

        orbView.setOnTouchListener { _, event ->
            val currentParams = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    edgeSnapAnimator?.cancel()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = currentParams.x
                    startY = currentParams.y
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                        if (isQuickMenuExpanded) {
                            isQuickMenuExpanded = false
                            isTranscriptPeekExpanded = false
                            applyMenuPlacement()
                            startX = currentParams.x
                        }
                    }
                    if (isDragging) {
                        val maxX = (screenWidth - orbDiameterPx - marginPx).coerceAtLeast(marginPx)
                        val maxY = (screenHeight - orbDiameterPx - (46 * density).toInt()).coerceAtLeast(64)
                        currentParams.x = (startX + dx.toInt()).coerceIn(marginPx, maxX)
                        currentParams.y = (startY + dy.toInt()).coerceIn((36 * density).toInt(), maxY)
                        runCatching { windowManager.updateViewLayout(container, currentParams) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!isDragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        isQuickMenuExpanded = !isQuickMenuExpanded
                        if (!isQuickMenuExpanded) isTranscriptPeekExpanded = false
                        applyMenuPlacement()
                    } else {
                        anchoredRight = currentParams.x + orbDiameterPx / 2 >= screenWidth / 2
                        val targetX = if (anchoredRight) {
                            screenWidth - orbDiameterPx - marginPx
                        } else {
                            marginPx
                        }
                        animateOverlaySnap(container, currentParams, targetX)
                    }
                    true
                }
                else -> false
            }
        }

        topRow.addView(quickMenu)
        topRow.addView(orbView)
        container.addView(topRow)
        container.addView(peekCard)
        overlayContainer = container
        runCatching { windowManager.addView(container, params) }
    }

    private fun animateOverlaySnap(view: View, params: WindowManager.LayoutParams, targetX: Int) {
        edgeSnapAnimator?.cancel()
        edgeSnapAnimator = ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            start()
        }
    }

    private fun removeOverlayView() {
        edgeSnapAnimator?.cancel()
        edgeSnapAnimator = null
        orbCanvasView?.stopAnimation()
        orbCanvasView = null
        topRowContainer = null
        quickMenuLayout = null
        muteButtonView = null
        transcriptButtonView = null
        transcriptPeekCard = null
        transcriptPeekText = null
        overlayContainer?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        overlayContainer = null
        layoutParams = null
    }

    private fun launchMainActivity(expandVoice: Boolean) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(EXTRA_EXPAND_VOICE, expandVoice)
        }
        startActivity(intent)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Active Voice Call",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps your AIO Mobile voice call live when switching apps"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(state: VoiceCallUiState): Notification {
        val openIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, FloatingVoiceOverlayService::class.java).setAction(ACTION_OPEN_CALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val muteIntent = PendingIntent.getService(
            this,
            103,
            Intent(this, FloatingVoiceOverlayService::class.java).setAction(ACTION_TOGGLE_MUTE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val endIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, FloatingVoiceOverlayService::class.java).setAction(ACTION_END_CALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val status = when {
            state.isMuted -> "Muted"
            state.phase == VoiceCallPhase.LISTENING -> "Listening…"
            state.phase == VoiceCallPhase.THINKING -> "Thinking…"
            state.phase == VoiceCallPhase.SPEAKING -> "Speaking…"
            state.phase == VoiceCallPhase.CONNECTING -> "Connecting…"
            state.phase == VoiceCallPhase.ERROR -> "Paused"
            else -> "Ready"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${state.modelName} · Voice Call")
            .setContentText("$status · Tap to open call")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, if (state.isMuted) "Unmute" else "Mute", muteIntent)
            .addAction(0, "End", endIntent)
            .build()
    }

    private fun stopSelfSafe() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        stateJob?.cancel()
        stateJob = null
        removeOverlayView()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Sculpted Miniature 3D Contour Wave Orb matching Reference 2:
     * Multi-layer twisted contour loops over a dark glass core + reactive audio aura.
     */
    private class SystemFloatingOrbView(context: Context) : View(context) {
        private var currentPhase = VoiceCallPhase.LISTENING
        private var currentAmp = 0f
        private var muted = false
        private var extended = true
        private var activeProfile = ThemeProfile.COBALT_OBSIDIAN
        private var pulseProgress = 0f

        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val spherePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val contourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val contourPath = Path()

        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2400L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                pulseProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        fun updateCallState(
            phase: VoiceCallPhase,
            amplitude: Float,
            isMuted: Boolean,
            extendedVisuals: Boolean,
            themeProfile: ThemeProfile = ThemeProfile.COBALT_OBSIDIAN
        ) {
            currentPhase = phase
            currentAmp = amplitude.coerceIn(0f, 1f)
            muted = isMuted
            extended = extendedVisuals
            activeProfile = themeProfile
            invalidate()
        }

        fun stopAnimation() {
            animator.cancel()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val minDim = minOf(width, height).toFloat()
            val density = resources.displayMetrics.density
            val sphereR = minDim * 0.39f

            val (profilePrimary, profileHighlight) = when (activeProfile) {
                ThemeProfile.COBALT_OBSIDIAN -> Color.parseColor("#5B9BFF") to Color.parseColor("#9EC5FF")
                ThemeProfile.CYBERPUNK_NEON -> Color.parseColor("#F43F9E") to Color.parseColor("#10F5B5")
                ThemeProfile.SUNSET_LUXE -> Color.parseColor("#F59E0B") to Color.parseColor("#FB7185")
                ThemeProfile.MATRIX_AMBER -> Color.parseColor("#FBBF24") to Color.parseColor("#34D399")
                ThemeProfile.ARCTIC_AURORA -> Color.parseColor("#38BDF8") to Color.parseColor("#2DD4BF")
            }

            val ringPrimary = when {
                currentPhase == VoiceCallPhase.ERROR -> Color.parseColor("#EF4444")
                muted -> Color.parseColor("#64748B")
                else -> profilePrimary
            }
            val ringHighlight = when {
                currentPhase == VoiceCallPhase.ERROR -> Color.parseColor("#FCA5A5")
                muted -> Color.parseColor("#94A3B8")
                else -> profileHighlight
            }

            if (extended && !muted) {
                val haloR = minDim * (0.48f + currentAmp * 0.04f)
                val haloCore = Color.argb(
                    (88 + currentAmp * 70).toInt().coerceIn(0, 165),
                    Color.red(ringPrimary),
                    Color.green(ringPrimary),
                    Color.blue(ringPrimary)
                )
                haloPaint.shader = RadialGradient(
                    cx, cy, haloR,
                    intArrayOf(haloCore, Color.TRANSPARENT),
                    floatArrayOf(0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, haloR, haloPaint)
            }

            spherePaint.shader = RadialGradient(
                cx - sphereR * 0.25f,
                cy - sphereR * 0.25f,
                sphereR * 1.4f,
                intArrayOf(
                    Color.parseColor("#1D2634"),
                    Color.parseColor("#0C1018"),
                    Color.parseColor("#06090F")
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, sphereR, spherePaint)

            if (!muted && (currentPhase == VoiceCallPhase.LISTENING || currentPhase == VoiceCallPhase.SPEAKING)) {
                rimPaint.color = ringHighlight
                rimPaint.alpha = ((1f - pulseProgress) * 145).toInt().coerceIn(20, 150)
                rimPaint.strokeWidth = 1.4f * density
                canvas.drawCircle(cx, cy, sphereR * (1.03f + pulseProgress * 0.16f), rimPaint)
            }

            // 9 twisted 3D contour loops
            val phaseRad = (pulseProgress * 2.0 * PI).toFloat()
            val layers = 9
            val verts = 38
            val energy = when {
                muted -> 0.03f
                currentPhase == VoiceCallPhase.SPEAKING -> 0.14f + currentAmp * 0.10f
                else -> 0.08f + currentAmp * 0.08f
            }
            contourPaint.strokeWidth = 1.1f * density

            for (layer in 0 until layers) {
                val t = layer.toFloat() / (layers - 1).toFloat()
                val rBase = sphereR * (0.34f + t * 0.62f)
                val twist = phaseRad * (if (layer % 2 == 0) 1f else -0.8f) + t * 2.4f
                contourPath.reset()
                for (v in 0 until verts) {
                    val theta = (2.0 * PI * v / verts).toFloat()
                    val mod = 1f + energy * (0.5f + t * 0.5f) *
                        (sin(theta * 3f + twist) + 0.5f * cos(theta * 4f - twist))
                    val r = rBase * mod
                    val px = cx + cos(theta) * r
                    val py = cy + sin(theta) * r
                    if (v == 0) contourPath.moveTo(px, py) else contourPath.lineTo(px, py)
                }
                contourPath.close()
                contourPaint.color = if (layer % 2 == 0) Color.parseColor("#DDE7EE") else ringPrimary
                contourPaint.alpha = ((0.26f + t * 0.58f) * 255).toInt().coerceIn(40, 225)
                canvas.drawPath(contourPath, contourPaint)
            }
        }
    }

    private class SystemOrbMuteView(context: Context) : View(context) {
        private var muted = false
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val slashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F87171")
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        fun setMuted(isMuted: Boolean) {
            if (muted != isMuted) {
                muted = isMuted
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(width, height) * 0.44f
            val density = resources.displayMetrics.density

            if (muted) {
                bgPaint.color = Color.parseColor("#33F87171")
                canvas.drawCircle(cx, cy, r, bgPaint)
            }

            glyphPaint.strokeWidth = 1.6f * density
            glyphPaint.color = if (muted) Color.parseColor("#FCA5A5") else Color.WHITE

            val capW = r * 0.25f
            val capRect = RectF(cx - capW, cy - r * 0.36f, cx + capW, cy + r * 0.05f)
            canvas.drawRoundRect(capRect, capW, capW, glyphPaint)
            val arcW = r * 0.44f
            val arcRect = RectF(cx - arcW, cy - r * 0.12f, cx + arcW, cy + r * 0.28f)
            canvas.drawArc(arcRect, 0f, 180f, false, glyphPaint)
            canvas.drawLine(cx, cy + r * 0.28f, cx, cy + r * 0.42f, glyphPaint)
            canvas.drawLine(cx - r * 0.22f, cy + r * 0.42f, cx + r * 0.22f, cy + r * 0.42f, glyphPaint)

            if (muted) {
                slashPaint.strokeWidth = 1.8f * density
                canvas.drawLine(cx - r * 0.38f, cy - r * 0.38f, cx + r * 0.38f, cy + r * 0.38f, slashPaint)
            }
        }
    }

    private class SystemOrbTranscriptView(context: Context) : View(context) {
        private var active = false
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#335B9BFF")
            style = Paint.Style.FILL
        }
        private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        fun setActive(isActive: Boolean) {
            if (active != isActive) {
                active = isActive
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(width, height) * 0.44f
            val density = resources.displayMetrics.density

            if (active) canvas.drawCircle(cx, cy, r, bgPaint)

            glyphPaint.strokeWidth = 1.6f * density
            glyphPaint.color = if (active) Color.parseColor("#9EC5FF") else Color.WHITE

            val boxRect = RectF(cx - r * 0.42f, cy - r * 0.32f, cx + r * 0.42f, cy + r * 0.32f)
            canvas.drawRoundRect(boxRect, 4f * density, 4f * density, glyphPaint)
            canvas.drawLine(cx - r * 0.24f, cy - r * 0.08f, cx + r * 0.24f, cy - r * 0.08f, glyphPaint)
            canvas.drawLine(cx - r * 0.24f, cy + r * 0.12f, cx + r * 0.10f, cy + r * 0.12f, glyphPaint)
        }
    }

    private class SystemOrbExpandView(context: Context) : View(context) {
        private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9EC5FF")
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(width, height) * 0.36f
            val density = resources.displayMetrics.density
            glyphPaint.strokeWidth = 1.7f * density

            // Top-right expand arrow
            canvas.drawLine(cx + r * 0.10f, cy - r * 0.10f, cx + r * 0.72f, cy - r * 0.72f, glyphPaint)
            canvas.drawLine(cx + r * 0.28f, cy - r * 0.72f, cx + r * 0.72f, cy - r * 0.72f, glyphPaint)
            canvas.drawLine(cx + r * 0.72f, cy - r * 0.72f, cx + r * 0.72f, cy - r * 0.28f, glyphPaint)

            // Bottom-left expand arrow
            canvas.drawLine(cx - r * 0.10f, cy + r * 0.10f, cx - r * 0.72f, cy + r * 0.72f, glyphPaint)
            canvas.drawLine(cx - r * 0.28f, cy + r * 0.72f, cx - r * 0.72f, cy + r * 0.72f, glyphPaint)
            canvas.drawLine(cx - r * 0.72f, cy + r * 0.72f, cx - r * 0.72f, cy + r * 0.28f, glyphPaint)
        }
    }

    private class SystemOrbCloseView(context: Context) : View(context) {
        private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F87171")
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(width, height) * 0.44f
            val density = resources.displayMetrics.density

            crossPaint.strokeWidth = 1.9f * density
            val arm = r * 0.34f
            canvas.drawLine(cx - arm, cy - arm, cx + arm, cy + arm, crossPaint)
            canvas.drawLine(cx + arm, cy - arm, cx - arm, cy + arm, crossPaint)
        }
    }

    companion object {
        private const val CHANNEL_ID = "aio_active_voice_call"
        private const val NOTIFICATION_ID = 4401
        const val ACTION_OPEN_CALL = "com.example.voice.ACTION_OPEN_CALL"
        const val ACTION_TOGGLE_MUTE = "com.example.voice.ACTION_TOGGLE_MUTE"
        const val ACTION_END_CALL = "com.example.voice.ACTION_END_CALL"
        const val EXTRA_EXPAND_VOICE = "aio_expand_voice"

        fun startOrUpdate(context: Context) {
            val intent = Intent(context, FloatingVoiceOverlayService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, FloatingVoiceOverlayService::class.java))
            }
        }
    }
}
