package com.example.voice

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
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
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.AioContainer
import com.example.engine.DeviceActionHelper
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
    private var windowManager: WindowManager? = null

    private var stateJob: Job? = null
    private var overlayContainer: LinearLayout? = null
    private var orbRowContainer: LinearLayout? = null
    private var orbCanvasView: SystemFloatingOrbView? = null
    private var orbStatusPill: TextView? = null
    private var expandedPanelCard: LinearLayout? = null
    private var panelBadgeText: TextView? = null
    private var panelStatusChip: TextView? = null
    private var panelCaptionText: TextView? = null
    private var muteButtonView: SystemOrbMuteView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var edgeSnapAnimator: ValueAnimator? = null

    private var isPanelExpanded = false
    private var transientStatusLine: String? = null
    private var transientStatusUntilMillis: Long = 0L
    private var anchoredRight = true

    override fun onCreate() {
        super.onCreate()
        coordinator = AioContainer.getInstance(applicationContext).voiceSessionCoordinator
        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
        if (windowManager == null) {
            stopSelfSafe()
            return
        }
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!hasMicrophonePermission(this)) {
                stopSelfSafe()
                return START_NOT_STICKY
            }
            val started = runCatching {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
                true
            }.getOrDefault(false)
            if (!started) {
                stopSelfSafe()
                return START_NOT_STICKY
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val started = runCatching {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
                true
            }.getOrDefault(false)
            if (!started) {
                runCatching { startForeground(NOTIFICATION_ID, notification) }
            }
        } else {
            runCatching { startForeground(NOTIFICATION_ID, notification) }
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

                val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
                runCatching { nm?.notify(NOTIFICATION_ID, buildNotification(voiceState)) }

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

                    val shortStatus = when {
                        voiceState.isMuted -> "MUTED"
                        voiceState.phase == VoiceCallPhase.SPEAKING -> "SPEAK"
                        voiceState.phase == VoiceCallPhase.LISTENING -> "LIVE"
                        voiceState.phase == VoiceCallPhase.THINKING -> "THINK"
                        voiceState.phase == VoiceCallPhase.CONNECTING -> "SYNC"
                        voiceState.phase == VoiceCallPhase.ERROR -> "ERR"
                        else -> "AIO"
                    }
                    orbStatusPill?.text = shortStatus
                    panelStatusChip?.text = shortStatus
                    val statusTint = when {
                        voiceState.phase == VoiceCallPhase.ERROR -> "#FCA5A5"
                        voiceState.isMuted -> "#94A3B8"
                        voiceState.phase == VoiceCallPhase.SPEAKING -> "#9EC5FF"
                        else -> "#6EE7B7"
                    }
                    panelStatusChip?.setTextColor(Color.parseColor(statusTint))
                    panelBadgeText?.text = voiceState.activeVoiceBadge

                    val now = System.currentTimeMillis()
                    val activeTransient = transientStatusLine?.takeIf { now < transientStatusUntilMillis }
                    val captionBody = when {
                        activeTransient != null -> activeTransient
                        !voiceState.activeActionReceipt.isNullOrBlank() -> voiceState.activeActionReceipt
                        voiceState.liveUserPartial.isNotBlank() -> "You: ${voiceState.liveUserPartial}"
                        voiceState.currentReplyPartial.isNotBlank() -> voiceState.currentReplyPartial
                        voiceState.transcriptTurns.isNotEmpty() -> {
                            val last = voiceState.transcriptTurns.last()
                            "${if (last.isUser) "You" else "AIO"}: ${last.text}"
                        }
                        voiceState.isMuted -> "Microphone muted — tap Mute to resume."
                        else -> "AIO is listening live across apps."
                    }
                    panelCaptionText?.text = captionBody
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
        val orbDiameterPx = (66 * density).toInt()
        val panelWidthPx = (272 * density).toInt()
        val gapPx = (8 * density).toInt()
        val marginPx = (14 * density).toInt()
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels

        anchoredRight = true
        isPanelExpanded = false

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
            y = (screenHeight * 0.26f).toInt()
        }
        layoutParams = params

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        val orbColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val orbView = SystemFloatingOrbView(this).apply {
            layoutParams = LinearLayout.LayoutParams(orbDiameterPx, orbDiameterPx)
            contentDescription = "Floating AIO Voice Orb. Tap to open command panel."
        }
        orbCanvasView = orbView

        val microStatus = TextView(this).apply {
            text = "LIVE"
            setTextColor(Color.parseColor("#E6EEFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.08f
            setPadding((8 * density).toInt(), (2 * density).toInt(), (8 * density).toInt(), (2 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 999f * density
                setColor(Color.parseColor("#F00A0F1A"))
                setStroke((1f * density).toInt().coerceAtLeast(1), Color.parseColor("#665B9BFF"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (3 * density).toInt()
            }
        }
        orbStatusPill = microStatus

        orbColumn.addView(orbView)
        orbColumn.addView(microStatus)

        val orbRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            addView(orbColumn)
        }
        orbRowContainer = orbRow

        // Sleek OLED dark glass floating command panel
        val panelCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(panelWidthPx, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = gapPx
            }
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 22f * density
                setColor(Color.parseColor("#F50B101C"))
                setStroke((1.1f * density).toInt().coerceAtLeast(1), Color.parseColor("#594D8EFF"))
            }
            elevation = 16f * density
            visibility = View.GONE
        }

        // Panel Header: Mini AIO vector badge + "AIO" + active voice badge + live status chip
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val miniBadge = MiniAioEmblemView(this).apply {
            layoutParams = LinearLayout.LayoutParams((24 * density).toInt(), (24 * density).toInt()).apply {
                marginEnd = (8 * density).toInt()
            }
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleText = TextView(this).apply {
            text = "AIO"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.04f
        }
        val voiceBadge = TextView(this).apply {
            text = "AIO · Aoede"
            setTextColor(Color.parseColor("#9EC5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.MONOSPACE
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        panelBadgeText = voiceBadge
        titleCol.addView(titleText)
        titleCol.addView(voiceBadge)

        val statusChip = TextView(this).apply {
            text = "LIVE"
            setTextColor(Color.parseColor("#6EE7B7"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding((8 * density).toInt(), (3 * density).toInt(), (8 * density).toInt(), (3 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 999f * density
                setColor(Color.parseColor("#1A5B9BFF"))
                setStroke((1f * density).toInt().coerceAtLeast(1), Color.parseColor("#449EC5FF"))
            }
        }
        panelStatusChip = statusChip

        headerRow.addView(miniBadge)
        headerRow.addView(titleCol)
        headerRow.addView(statusChip)

        // Subtle live caption / action receipt box (tappable to expand full call)
        val captionBox = TextView(this).apply {
            text = "AIO is listening live across apps."
            setTextColor(Color.parseColor("#E2EAFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(2f * density, 1f)
            setPadding((10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 14f * density
                setColor(Color.parseColor("#141C2E"))
                setStroke((0.8f * density).toInt().coerceAtLeast(1), Color.parseColor("#2A9EC5FF"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (9 * density).toInt()
                bottomMargin = (10 * density).toInt()
            }
            setOnClickListener {
                isPanelExpanded = false
                coordinator.requestExpandFromSystem()
                launchMainActivity(expandVoice = true)
            }
        }
        panelCaptionText = captionBox

        // Control action row: Mute · Play/Pause · Diagnostics · Expand · End
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val btnSizePx = (44 * density).toInt()
        fun pillBg(fillHex: String, strokeHex: String) = GradientDrawable().apply {
            cornerRadius = 14f * density
            setColor(Color.parseColor(fillHex))
            setStroke((1f * density).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
        }

        fun makeActionLp(isLast: Boolean = false) = LinearLayout.LayoutParams(0, btnSizePx, 1f).apply {
            if (!isLast) marginEnd = (6 * density).toInt()
        }

        val muteBtn = SystemOrbMuteView(this).apply {
            layoutParams = makeActionLp()
            background = pillBg("#151D30", "#33FFFFFF")
            contentDescription = "Mute or unmute microphone"
            setOnClickListener {
                coordinator.requestToggleMute()
            }
        }
        muteButtonView = muteBtn

        val mediaBtn = SystemOrbMediaView(this).apply {
            layoutParams = makeActionLp()
            background = pillBg("#151D30", "#33FFFFFF")
            contentDescription = "Play or pause media"
            setOnClickListener {
                val res = DeviceActionHelper.controlMedia(applicationContext, "toggle")
                showTransientPanelLine(res.summary)
            }
        }

        val healthBtn = SystemOrbHealthView(this).apply {
            layoutParams = makeActionLp()
            background = pillBg("#151D30", "#33FFFFFF")
            contentDescription = "Check device health diagnostics"
            setOnClickListener {
                val snap = DeviceActionHelper.collectDeviceDiagnostics(applicationContext)
                val ramPct = if (snap.totalRamMb > 0) (snap.availableRamMb * 100 / snap.totalRamMb) else 0
                showTransientPanelLine(
                    "RAM free: ${snap.availableRamMb}MB ($ramPct%) · Bat ${snap.batteryPercent}% · Free ${snap.freeStorageGb}GB"
                )
            }
        }

        val expandBtn = SystemOrbExpandView(this).apply {
            layoutParams = makeActionLp()
            background = pillBg("#172542", "#555B9BFF")
            contentDescription = "Open full voice call"
            setOnClickListener {
                isPanelExpanded = false
                coordinator.requestExpandFromSystem()
                launchMainActivity(expandVoice = true)
            }
        }

        val closeBtn = SystemOrbCloseView(this).apply {
            layoutParams = makeActionLp(isLast = true)
            background = pillBg("#2B1218", "#77EF4444")
            contentDescription = "End voice call"
            setOnClickListener {
                coordinator.requestEndCall()
                removeOverlayView()
                stopSelfSafe()
            }
        }

        actionRow.addView(muteBtn)
        actionRow.addView(mediaBtn)
        actionRow.addView(healthBtn)
        actionRow.addView(expandBtn)
        actionRow.addView(closeBtn)

        panelCard.addView(headerRow)
        panelCard.addView(captionBox)
        panelCard.addView(actionRow)
        expandedPanelCard = panelCard

        fun applyPanelPlacement() {
            container.gravity = if (anchoredRight) Gravity.END else Gravity.START
            orbRow.gravity = if (anchoredRight) Gravity.END else Gravity.START
            panelCard.visibility = if (isPanelExpanded) View.VISIBLE else View.GONE

            layoutParams?.let { p ->
                val activeW = if (isPanelExpanded) panelWidthPx else orbDiameterPx
                p.x = if (anchoredRight) {
                    (screenWidth - activeW - marginPx).coerceAtLeast(marginPx)
                } else {
                    marginPx
                }
                val maxY = (screenHeight - (if (isPanelExpanded) (240 * density).toInt() else orbDiameterPx) - (36 * density).toInt())
                    .coerceAtLeast((36 * density).toInt())
                p.y = p.y.coerceIn((36 * density).toInt(), maxY)
                runCatching { windowManager?.updateViewLayout(container, p) }
            }
        }

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var isDragging = false
        val touchSlop = 10f * density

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
                        if (isPanelExpanded) {
                            isPanelExpanded = false
                            applyPanelPlacement()
                            startX = currentParams.x
                        }
                    }
                    if (isDragging) {
                        val maxX = (screenWidth - orbDiameterPx - marginPx).coerceAtLeast(marginPx)
                        val maxY = (screenHeight - orbDiameterPx - (56 * density).toInt()).coerceAtLeast(64)
                        currentParams.x = (startX + dx.toInt()).coerceIn(marginPx, maxX)
                        currentParams.y = (startY + dy.toInt()).coerceIn((36 * density).toInt(), maxY)
                        runCatching { windowManager?.updateViewLayout(container, currentParams) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!isDragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        isPanelExpanded = !isPanelExpanded
                        applyPanelPlacement()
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

        container.addView(orbRow)
        container.addView(panelCard)
        overlayContainer = container
        runCatching { windowManager?.addView(container, params) }
    }

    private fun showTransientPanelLine(message: String) {
        transientStatusLine = message
        transientStatusUntilMillis = System.currentTimeMillis() + 5_500L
        panelCaptionText?.text = message
    }

    private fun animateOverlaySnap(view: View, params: WindowManager.LayoutParams, targetX: Int) {
        edgeSnapAnimator?.cancel()
        edgeSnapAnimator = ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                runCatching { windowManager?.updateViewLayout(view, params) }
            }
            start()
        }
    }

    private fun removeOverlayView() {
        edgeSnapAnimator?.cancel()
        edgeSnapAnimator = null
        orbCanvasView?.stopAnimation()
        orbCanvasView = null
        orbStatusPill = null
        orbRowContainer = null
        expandedPanelCard = null
        panelBadgeText = null
        panelStatusChip = null
        panelCaptionText = null
        muteButtonView = null
        overlayContainer?.let { view ->
            runCatching { windowManager?.removeView(view) }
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
        runCatching { startActivity(intent) }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager ?: return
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
            .setContentTitle("${state.activeVoiceBadge} · Voice Call")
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

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onTimeout(startId: Int, fgsType: Int) {
        stateJob?.cancel()
        stateJob = null
        removeOverlayView()
        stopSelfSafe()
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
     * Modern AIO orbital app-icon floating orb matching ic_launcher_foreground.xml:
     * Dark obsidian glass disc, subtle rim, expanding audio ripple, rotating white outer ring,
     * flexing orbital cubic arcs (#FFFFFF & #DCEBFF), and a gliding luminous energy node.
     */
    private class SystemFloatingOrbView(context: Context) : View(context) {
        private var currentPhase = VoiceCallPhase.LISTENING
        private var currentAmp = 0f
        private var muted = false
        private var extended = true
        private var activeProfile = ThemeProfile.COBALT_OBSIDIAN
        private var animProgress = 0f

        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val arc1Path = Path()
        private val arc2Path = Path()

        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3400L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                animProgress = it.animatedValue as Float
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
            val discR = minDim * 0.41f

            val (profilePrimary, profileHighlight) = when (activeProfile) {
                ThemeProfile.STONE_INDIGO -> Color.parseColor("#37426B") to Color.parseColor("#8FA2D6")
                ThemeProfile.COBALT_OBSIDIAN -> Color.parseColor("#4D8EFF") to Color.parseColor("#DCEBFF")
                ThemeProfile.CYBERPUNK_NEON -> Color.parseColor("#F43F9E") to Color.parseColor("#A7F3D0")
                ThemeProfile.SUNSET_LUXE -> Color.parseColor("#F59E0B") to Color.parseColor("#FDE68A")
                ThemeProfile.MATRIX_AMBER -> Color.parseColor("#FBBF24") to Color.parseColor("#A7F3D0")
                ThemeProfile.ARCTIC_AURORA -> Color.parseColor("#38BDF8") to Color.parseColor("#CCFBF1")
            }

            val accentColor = when {
                currentPhase == VoiceCallPhase.ERROR -> Color.parseColor("#EF4444")
                muted -> Color.parseColor("#64748B")
                else -> profilePrimary
            }
            val arcSecondary = when {
                currentPhase == VoiceCallPhase.ERROR -> Color.parseColor("#FCA5A5")
                muted -> Color.parseColor("#64748B")
                else -> profileHighlight
            }

            // Ambient radial halo
            if (extended && !muted) {
                val haloR = minDim * (0.49f + currentAmp * 0.03f)
                val haloAlpha = (72 + currentAmp * 85).toInt().coerceIn(0, 165)
                haloPaint.shader = RadialGradient(
                    cx, cy, haloR,
                    intArrayOf(
                        Color.argb(haloAlpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, haloR, haloPaint)
            }

            // Expanding audio ripple ring while listening / speaking / thinking
            if (!muted && (currentPhase == VoiceCallPhase.LISTENING || currentPhase == VoiceCallPhase.SPEAKING || currentPhase == VoiceCallPhase.THINKING)) {
                val ripple = (animProgress * 1.5f) % 1f
                rimPaint.color = accentColor
                rimPaint.alpha = ((1f - ripple) * 145).toInt().coerceIn(0, 150)
                rimPaint.strokeWidth = 1.3f * density
                canvas.drawCircle(cx, cy, discR * (1.02f + ripple * 0.16f), rimPaint)
            }

            // Obsidian dark glass disc (#0B0F1A)
            discPaint.shader = RadialGradient(
                cx - discR * 0.22f,
                cy - discR * 0.26f,
                discR * 1.38f,
                intArrayOf(
                    Color.parseColor("#182134"),
                    Color.parseColor("#0B0F1A"),
                    Color.parseColor("#060911")
                ),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, discR, discPaint)

            // Subtle glass rim
            rimPaint.color = if (muted) Color.parseColor("#5564748B") else accentColor
            rimPaint.alpha = if (muted) 115 else 195
            rimPaint.strokeWidth = 1.35f * density
            canvas.drawCircle(cx, cy, discR - 0.7f * density, rimPaint)

            // Soft interior aura (#9EC5FF alpha ~0.12 mirroring ic_launcher_foreground.xml)
            val breath = if (muted) 0.94f else (1f + 0.04f * sin(animProgress * 2.0 * PI).toFloat())
            val r = discR * (0.62f * breath + if (muted) 0f else currentAmp * 0.08f)
            auraPaint.color = Color.argb(
                if (muted) 14 else (32 + currentAmp * 34).toInt().coerceIn(24, 72),
                158, 197, 255
            )
            canvas.drawCircle(cx, cy, r * 1.06f, auraPaint)

            // Exact normalized ic_launcher_foreground.xml geometry (108x108 viewport, center=54, r=24.5)
            val strokeW = (r * 0.175f).coerceIn(2.0f * density, 3.4f * density)
            ringPaint.strokeWidth = strokeW
            ringPaint.color = when {
                currentPhase == VoiceCallPhase.ERROR -> Color.parseColor("#F87171")
                muted -> Color.argb(95, 255, 255, 255)
                else -> Color.WHITE
            }
            arcPaint.strokeWidth = strokeW
            arcPaint.color = arcSecondary
            arcPaint.alpha = if (muted) 75 else 242

            val flex = if (muted) 0f else (sin(animProgress * 4.0 * PI).toFloat() * (0.04f + currentAmp * 0.12f))
            val rotDeg = when {
                muted -> 0f
                currentPhase == VoiceCallPhase.THINKING -> animProgress * 360f
                currentPhase == VoiceCallPhase.SPEAKING -> animProgress * 120f
                else -> animProgress * 52f
            }

            canvas.save()
            canvas.rotate(rotDeg, cx, cy)

            // Outer orbital circle
            canvas.drawCircle(cx, cy, r, ringPaint)

            // Sweeping orbital cubic arc 1 (M40.5,33.5 C41.5,54.5 55.0,63.0 76.3,64.2)
            arc1Path.reset()
            arc1Path.moveTo(cx - 0.551f * r, cy - 0.837f * r)
            arc1Path.cubicTo(
                cx - (0.510f - flex) * r, cy + (0.020f + flex) * r,
                cx + (0.041f + flex) * r, cy + (0.367f + flex * 0.5f) * r,
                cx + 0.910f * r, cy + 0.416f * r
            )
            canvas.drawPath(arc1Path, ringPaint)

            // Intersecting orbital cubic arc 2 (M70.4,35.8 C43.5,42.0 38.0,58.0 45.7,77.0)
            arc2Path.reset()
            arc2Path.moveTo(cx + 0.669f * r, cy - 0.743f * r)
            arc2Path.cubicTo(
                cx - (0.429f + flex) * r, cy - (0.490f - flex) * r,
                cx - (0.653f + flex * 0.5f) * r, cy + (0.163f + flex) * r,
                cx - 0.339f * r, cy + 0.939f * r
            )
            canvas.drawPath(arc2Path, arcPaint)

            // Gliding luminous energy node along outer ring
            if (!muted) {
                val theta = (animProgress * 2.0 * PI).toFloat()
                val nx = cx + cos(theta) * r
                val ny = cy + sin(theta) * r
                nodePaint.color = Color.WHITE
                canvas.drawCircle(nx, ny, (2.1f + currentAmp * 1.1f) * density, nodePaint)
            }

            canvas.restore()

            // Crisp muted diagonal slash overlay if mic muted
            if (muted) {
                rimPaint.color = Color.parseColor("#F87171")
                rimPaint.alpha = 235
                rimPaint.strokeWidth = 2.0f * density
                val arm = r * 0.55f
                canvas.drawLine(cx - arm, cy - arm, cx + arm, cy + arm, rimPaint)
            }
        }
    }

    /** Compact static AIO orbital emblem for the floating panel header. */
    private class MiniAioEmblemView(context: Context) : View(context) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#131D33")
            style = Paint.Style.FILL
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val fullR = minOf(width, height) * 0.48f
            val r = fullR * 0.62f
            canvas.drawCircle(cx, cy, fullR, bgPaint)

            strokePaint.strokeWidth = (r * 0.22f).coerceAtLeast(1.8f)
            strokePaint.color = Color.WHITE
            canvas.drawCircle(cx, cy, r, strokePaint)

            path.reset()
            path.moveTo(cx - 0.55f * r, cy - 0.835f * r)
            path.cubicTo(
                cx - 0.51f * r, cy + 0.02f * r,
                cx + 0.04f * r, cy + 0.37f * r,
                cx + 0.91f * r, cy + 0.415f * r
            )
            canvas.drawPath(path, strokePaint)

            strokePaint.color = Color.parseColor("#9EC5FF")
            path.reset()
            path.moveTo(cx + 0.67f * r, cy - 0.742f * r)
            path.cubicTo(
                cx - 0.43f * r, cy - 0.49f * r,
                cx - 0.65f * r, cy + 0.16f * r,
                cx - 0.34f * r, cy + 0.940f * r
            )
            canvas.drawPath(path, strokePaint)
        }
    }

    private class SystemOrbMuteView(context: Context) : View(context) {
        private var muted = false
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
            val r = minOf(width, height) * 0.40f
            val density = resources.displayMetrics.density

            glyphPaint.strokeWidth = 1.6f * density
            glyphPaint.color = if (muted) Color.parseColor("#FCA5A5") else Color.WHITE

            val capW = r * 0.25f
            val capRect = RectF(cx - capW, cy - r * 0.38f, cx + capW, cy + r * 0.05f)
            canvas.drawRoundRect(capRect, capW, capW, glyphPaint)
            val arcW = r * 0.45f
            val arcRect = RectF(cx - arcW, cy - r * 0.12f, cx + arcW, cy + r * 0.28f)
            canvas.drawArc(arcRect, 0f, 180f, false, glyphPaint)
            canvas.drawLine(cx, cy + r * 0.28f, cx, cy + r * 0.42f, glyphPaint)
            canvas.drawLine(cx - r * 0.22f, cy + r * 0.42f, cx + r * 0.22f, cy + r * 0.42f, glyphPaint)

            if (muted) {
                slashPaint.strokeWidth = 1.8f * density
                canvas.drawLine(cx - r * 0.40f, cy - r * 0.40f, cx + r * 0.40f, cy + r * 0.40f, slashPaint)
            }
        }
    }

    private class SystemOrbMediaView(context: Context) : View(context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val tri = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(width, height) * 0.24f
            val density = resources.displayMetrics.density
            fillPaint.strokeWidth = 1.6f * density

            // Play triangle + pause bar
            tri.reset()
            tri.moveTo(cx - r * 0.85f, cy - r * 0.72f)
            tri.lineTo(cx + r * 0.15f, cy)
            tri.lineTo(cx - r * 0.85f, cy + r * 0.72f)
            tri.close()
            canvas.drawPath(tri, fillPaint)
            canvas.drawLine(cx + r * 0.55f, cy - r * 0.65f, cx + r * 0.55f, cy + r * 0.65f, fillPaint)
            canvas.drawLine(cx + r * 0.95f, cy - r * 0.65f, cx + r * 0.95f, cy + r * 0.65f, fillPaint)
        }
    }

    private class SystemOrbHealthView(context: Context) : View(context) {
        private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6EE7B7")
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val wave = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(width, height) * 0.28f
            val density = resources.displayMetrics.density
            pulsePaint.strokeWidth = 1.6f * density
            wave.reset()
            wave.moveTo(cx - r, cy)
            wave.lineTo(cx - r * 0.45f, cy)
            wave.lineTo(cx - r * 0.18f, cy - r * 0.72f)
            wave.lineTo(cx + r * 0.16f, cy + r * 0.68f)
            wave.lineTo(cx + r * 0.44f, cy)
            wave.lineTo(cx + r, cy)
            canvas.drawPath(wave, pulsePaint)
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
            val r = minOf(width, height) * 0.27f
            val density = resources.displayMetrics.density
            glyphPaint.strokeWidth = 1.7f * density

            canvas.drawLine(cx + r * 0.12f, cy - r * 0.12f, cx + r * 0.85f, cy - r * 0.85f, glyphPaint)
            canvas.drawLine(cx + r * 0.32f, cy - r * 0.85f, cx + r * 0.85f, cy - r * 0.85f, glyphPaint)
            canvas.drawLine(cx + r * 0.85f, cy - r * 0.85f, cx + r * 0.85f, cy - r * 0.32f, glyphPaint)

            canvas.drawLine(cx - r * 0.12f, cy + r * 0.12f, cx - r * 0.85f, cy + r * 0.85f, glyphPaint)
            canvas.drawLine(cx - r * 0.32f, cy + r * 0.85f, cx - r * 0.85f, cy + r * 0.85f, glyphPaint)
            canvas.drawLine(cx - r * 0.85f, cy + r * 0.85f, cx - r * 0.85f, cy + r * 0.32f, glyphPaint)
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
            val arm = minOf(width, height) * 0.16f
            val density = resources.displayMetrics.density

            crossPaint.strokeWidth = 1.9f * density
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

        fun hasMicrophonePermission(context: Context): Boolean {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        }

        fun startOrUpdate(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !hasMicrophonePermission(context)) {
                return
            }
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
