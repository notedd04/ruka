package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.AioApkBuilderAndSigner
import com.example.engine.AioCreationCatalog
import com.example.engine.AioIconDesign
import com.example.engine.AioIconShape
import com.example.engine.AioIconStudioEngine
import com.example.engine.AioIconSymbol
import com.example.engine.CreationCategory
import com.example.engine.HomeShortcutInstaller
import com.example.engine.VerifiedApkArtifact
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class InstallTargetMode {
    STANDALONE_APK,
    HOME_SHORTCUT,
    CLOUD_GITHUB_APK
}

/**
 * Guided 3-step installation & Icon Studio wizard:
 * Step 0: Auto-generated adaptive icon studio (editable palette, shape, glyph, Photo Picker image, label)
 * Step 1: Choose Install Target (Standalone AIO-Signed APK, Instant Home Web-App, or Cloud GitHub Build)
 * Step 2: Build -> Sign with persistent AIO Keystore -> Cryptographic Verify -> Install / Share
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppInstallWizardDialog(
    initialTitle: String,
    contentHash: String,
    compiledHtml: String,
    categoryHint: CreationCategory? = null,
    sourceThumbFile: File? = null,
    onCloudBuildRequested: ((appLabel: String, compiledHtml: String) -> Unit)? = null,
    onResultToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val resolvedCategory = remember(compiledHtml, categoryHint) {
        categoryHint ?: AioCreationCatalog.inferFromCode(compiledHtml)
    }
    val initialDesign = remember(initialTitle, resolvedCategory, compiledHtml) {
        AioIconStudioEngine.autoDesignForCreation(initialTitle, resolvedCategory, compiledHtml)
    }

    var step by remember { mutableIntStateOf(0) }
    var appLabel by remember { mutableStateOf(initialDesign.label) }
    var customConcept by remember { mutableStateOf("") }
    var regenSeed by remember { mutableIntStateOf(0) }
    var design by remember { mutableStateOf(initialDesign) }
    var targetMode by remember { mutableStateOf(InstallTargetMode.STANDALONE_APK) }

    var isBuilding by remember { mutableStateOf(false) }
    var isSavingApk by remember { mutableStateOf(false) }
    var savedApkNote by remember { mutableStateOf<String?>(null) }
    var buildError by remember { mutableStateOf<String?>(null) }
    var verifiedApk by remember { mutableStateOf<VerifiedApkArtifact?>(null) }

    val saveApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { destUri ->
        val apk = verifiedApk ?: return@rememberLauncherForActivityResult
        if (destUri == null) return@rememberLauncherForActivityResult
        isSavingApk = true
        scope.launch {
            val result = AioApkBuilderAndSigner.saveApkToUri(context, apk.apkFile, destUri)
            isSavingApk = false
            result.onSuccess { bytes ->
                val kb = (bytes / 1024L).coerceAtLeast(1L)
                savedApkNote = "Saved ${AioApkBuilderAndSigner.suggestedExportFileName(apk.appLabel)} ($kb KB). Open it from Files or Downloads to install."
                onResultToast("APK saved ($kb KB)")
            }.onFailure { err ->
                buildError = err.message ?: "Could not save APK to selected folder."
                onResultToast("Save failed: ${err.message ?: "error"}")
            }
        }
    }

    val previewBitmap = remember(design, appLabel) {
        val current = design.copy(label = appLabel.ifBlank { "AIO App" })
        val layers = AioIconStudioEngine.renderAdaptiveLayers(current, size = 256)
        layers.legacy.also {
            runCatching { layers.background.recycle() }
            runCatching { layers.foreground.recycle() }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.filesDir, "app_icons").apply { mkdirs() }
                    val dest = File(dir, "custom_${contentHash.take(10)}.jpg")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val bmp = BitmapFactory.decodeStream(input) ?: return@runCatching null
                        val maxDim = 512
                        val scale = minOf(maxDim.toFloat() / bmp.width.coerceAtLeast(1), maxDim.toFloat() / bmp.height.coerceAtLeast(1), 1f)
                        val sw = (bmp.width * scale).toInt().coerceAtLeast(64)
                        val sh = (bmp.height * scale).toInt().coerceAtLeast(64)
                        val scaled = Bitmap.createScaledBitmap(bmp, sw, sh, true)
                        if (scaled != bmp) bmp.recycle()
                        FileOutputStream(dest).use { fos ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                        }
                        scaled.recycle()
                        dest.absolutePath
                    }
                }.getOrNull()
            }
            if (savedPath != null) {
                design = design.copy(customBitmapPath = savedPath)
            }
        }
    }

    val detectedCapabilities = remember(compiledHtml) {
        buildList {
            if (compiledHtml.contains("AIO.media", ignoreCase = true)) add("Local & Online Music")
            if (compiledHtml.contains("AIO.sensors", ignoreCase = true)) add("Motion Sensors")
            if (compiledHtml.contains("AIO.device", ignoreCase = true)) add("Device Controls")
            if (compiledHtml.contains("AIO.notify", ignoreCase = true)) add("Alarms & Alerts")
            if (compiledHtml.contains("AIO.pickImage", ignoreCase = true) || compiledHtml.contains("AIO.files", ignoreCase = true)) {
                add("Media & File Pickers")
            }
            if (isEmpty()) add("Offline Native Shell")
        }
    }

    fun startPackaging() {
        val finalDesign = design.copy(label = appLabel.trim().ifBlank { "AIO App" }.take(28))
        when (targetMode) {
            InstallTargetMode.HOME_SHORTCUT -> {
                val layers = AioIconStudioEngine.renderAdaptiveLayers(finalDesign, size = 256)
                val res = HomeShortcutInstaller.pinCreation(
                    context = context,
                    title = finalDesign.label,
                    contentHash = contentHash,
                    compiledHtml = compiledHtml,
                    sourceThumbFile = sourceThumbFile,
                    category = resolvedCategory.name,
                    customIconBitmap = layers.legacy
                )
                onResultToast(res.message)
                onDismiss()
            }
            InstallTargetMode.CLOUD_GITHUB_APK -> {
                if (onCloudBuildRequested != null) {
                    onCloudBuildRequested(finalDesign.label, compiledHtml)
                    onDismiss()
                } else {
                    buildError = "Connect a GitHub repository in Settings → Cloud Compute to trigger cloud APK builds, or use Standalone Signed APK right on your phone."
                }
            }
            InstallTargetMode.STANDALONE_APK -> {
                step = 2
                isBuilding = true
                savedApkNote = null
                buildError = null
                verifiedApk = null
                scope.launch {
                    val bundle = withContext(Dispatchers.Default) {
                        val layers = AioIconStudioEngine.renderAdaptiveLayers(finalDesign, size = 512)
                        layers.toPngBundle().also { layers.recycleAll() }
                    }
                    val res = AioApkBuilderAndSigner.buildSignAndVerifyApk(
                        context = context,
                        title = finalDesign.label,
                        contentHash = contentHash,
                        compiledHtml = compiledHtml,
                        iconBundle = bundle
                    )
                    isBuilding = false
                    res.onSuccess { artifact ->
                        verifiedApk = artifact
                    }.onFailure { err ->
                        buildError = err.message ?: "APK compilation failed."
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isBuilding) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(max = 680.dp)
                .testTag("app_install_wizard_dialog")
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0 && !isBuilding) {
                        IconButton(
                            onClick = { step = (step - 1).coerceAtLeast(0) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back step")
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (step) {
                                0 -> "App Icon & Identity"
                                1 -> "Install & Packaging"
                                else -> "AIO Signed APK"
                            },
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Step ${step + 1} of 3",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { if (!isBuilding) onDismiss() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close install wizard")
                    }
                }

                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (step) {
                        0 -> {
                            // Live Adaptive Icon Preview
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Image(
                                    bitmap = previewBitmap.asImageBitmap(),
                                    contentDescription = "Generated adaptive app icon preview",
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Auto-generated from your app's palette",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                photoPicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("install_pick_icon_btn")
                                        ) {
                                            Icon(Icons.Outlined.Image, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (design.customBitmapPath != null) "Change photo" else "Pick image",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                regenSeed++
                                                design = AioIconStudioEngine.regenerateDesign(
                                                    current = design.copy(label = appLabel.ifBlank { "AIO App" }),
                                                    category = resolvedCategory,
                                                    conceptHint = customConcept,
                                                    salt = regenSeed
                                                )
                                            },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("install_regenerate_icon_btn")
                                        ) {
                                            Icon(Icons.Outlined.Refresh, contentDescription = "Regenerate vector icon", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Regenerate", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    if (design.customBitmapPath != null) {
                                        TextButton(
                                            onClick = { design = design.copy(customBitmapPath = null) },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Use vector symbol instead", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = appLabel,
                                onValueChange = { appLabel = it.take(28) },
                                label = { Text("App Name on Home Screen") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("install_app_label_input")
                            )

                            OutlinedTextField(
                                value = customConcept,
                                onValueChange = { concept ->
                                    customConcept = concept.take(48)
                                    if (concept.trim().length >= 3) {
                                        design = AioIconStudioEngine.applyCustomConcept(
                                            current = design.copy(label = appLabel.ifBlank { "AIO App" }),
                                            concept = concept,
                                            category = resolvedCategory
                                        )
                                    }
                                },
                                label = { Text("Custom Concept (e.g. music synth, weather radar)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("install_custom_concept_input")
                            )

                            // Palette Swatches
                            Text(
                                text = "Icon Style & Colors",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AioIconStudioEngine.presets.forEach { preset ->
                                    val selected = design.startArgb == preset.startArgb && design.endArgb == preset.endArgb
                                    Surface(
                                        shape = CircleShape,
                                        border = BorderStroke(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                design = design.copy(
                                                    startArgb = preset.startArgb,
                                                    endArgb = preset.endArgb,
                                                    accentArgb = preset.accentArgb
                                                )
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier.background(
                                                Brush.linearGradient(
                                                    listOf(Color(preset.startArgb), Color(preset.endArgb))
                                                )
                                            )
                                        )
                                    }
                                }
                            }

                            // Shape selector
                            Text(
                                text = "Shape",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AioIconShape.entries.forEach { shape ->
                                    val selected = design.shape == shape
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { design = design.copy(shape = shape) }
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                            Text(
                                                text = shape.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            if (design.customBitmapPath == null) {
                                Text(
                                    text = "Symbol",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AioIconSymbol.entries.forEach { sym ->
                                        val selected = design.symbol == sym
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { design = design.copy(symbol = sym) }
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                                Text(
                                                    text = sym.label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            InstallOptionCard(
                                selected = targetMode == InstallTargetMode.STANDALONE_APK,
                                icon = Icons.Outlined.Android,
                                title = "Standalone APK (Save or Share)",
                                subtitle = "Builds and signs a self-contained Android APK on your device. Save it to Downloads or share it anywhere — no install permission needed.",
                                badge = "RECOMMENDED",
                                tag = "install_mode_apk"
                            ) { targetMode = InstallTargetMode.STANDALONE_APK }

                            InstallOptionCard(
                                selected = targetMode == InstallTargetMode.HOME_SHORTCUT,
                                icon = Icons.Outlined.AddToHomeScreen,
                                title = "Home Screen Web-App",
                                subtitle = "Adds your custom adaptive icon straight to your launcher with instant native AIO runtime bridge access.",
                                badge = "INSTANT",
                                tag = "install_mode_shortcut"
                            ) { targetMode = InstallTargetMode.HOME_SHORTCUT }

                            InstallOptionCard(
                                selected = targetMode == InstallTargetMode.CLOUD_GITHUB_APK,
                                icon = Icons.Outlined.CloudUpload,
                                title = "Cloud GitHub Actions Build",
                                subtitle = "Publishes and builds via your connected GitHub repository under Settings → Advanced.",
                                badge = "CLOUD",
                                tag = "install_mode_cloud"
                            ) { targetMode = InstallTargetMode.CLOUD_GITHUB_APK }

                            // Native Capabilities Badge List
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Included Native Capabilities",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = detectedCapabilities.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (!buildError.isNullOrBlank()) {
                                Text(
                                    text = buildError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        2 -> {
                            when {
                                isBuilding -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        CircularProgressIndicator()
                                        Text(
                                            text = "Compiling, signing with AIO Keystore & verifying...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                buildError != null -> {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "APK Build Error",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                            Text(
                                                text = buildError.orEmpty(),
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                }
                                verifiedApk != null -> {
                                    val apk = verifiedApk
                                    if (apk != null) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    Icons.Outlined.VerifiedUser,
                                                    contentDescription = "AIO signature verified",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Text(
                                                    text = "AIO Key Signature Verified",
                                                    fontFamily = SpaceGroteskFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Text(
                                                text = "Package: ${apk.packageName}",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 11.sp
                                            )
                                            Text(
                                                text = "Size: ${apk.sizeBytes / 1024} KB · ${apk.verificationNote}",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "SHA-256: ${apk.sha256CertFingerprint.chunked(8).take(4).joinToString(":")}",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = savedApkNote
                                                    ?: "Save to Downloads or share this APK, then open it from your Files app to install.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (savedApkNote != null) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.padding(top = 4.dp)
                                            )
                                            TextButton(
                                                onClick = {
                                                    val summary = AioApkBuilderAndSigner.buildExportSummary(apk)
                                                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("APK Build Details", summary))
                                                    onResultToast("Copied APK verification details")
                                                },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("install_wizard_copy_details_btn")
                                            ) {
                                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Copy details")
                                            }
                                        }
                                    }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Footer Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (step) {
                        0 -> {
                            TextButton(
                                onClick = onDismiss,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("Cancel") }
                            Spacer(Modifier.weight(1f))
                            Button(
                                onClick = { step = 1 },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("install_wizard_next_btn")
                            ) { Text("Next: Packaging") }
                        }
                        1 -> {
                            TextButton(
                                onClick = { step = 0 },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("Edit Icon") }
                            Spacer(Modifier.weight(1f))
                            Button(
                                onClick = { startPackaging() },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("install_wizard_build_btn")
                            ) {
                                Text(
                                    when (targetMode) {
                                        InstallTargetMode.STANDALONE_APK -> "Build & Sign APK"
                                        InstallTargetMode.HOME_SHORTCUT -> "Install to Home"
                                        InstallTargetMode.CLOUD_GITHUB_APK -> "Start Cloud Build"
                                    }
                                )
                            }
                        }
                        2 -> {
                            val apk = verifiedApk
                            if (apk != null) {
                                OutlinedButton(
                                    onClick = { AioApkBuilderAndSigner.shareApkFile(context, apk.apkFile, apk.appLabel) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("install_wizard_share_apk_btn")
                                ) {
                                    Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Share APK")
                                }
                                Button(
                                    enabled = !isSavingApk,
                                    onClick = {
                                        val suggested = AioApkBuilderAndSigner.suggestedExportFileName(apk.appLabel)
                                        saveApkLauncher.launch(suggested)
                                    },
                                    modifier = Modifier
                                        .weight(1.25f)
                                        .heightIn(min = 48.dp)
                                        .testTag("install_wizard_save_apk_btn")
                                ) {
                                    Icon(Icons.Outlined.Download, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isSavingApk) "Saving…" else "Save APK")
                                }
                            } else if (!isBuilding) {
                                TextButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) { Text("Close") }
                                Spacer(Modifier.weight(1f))
                                FilledTonalButton(
                                    onClick = { startPackaging() },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) { Text("Retry") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstallOptionCard(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    badge: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = badge,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
