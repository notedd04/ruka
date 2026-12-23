package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

/**
 * Target distribution platform for publish-readiness checks and export manifests.
 */
enum class AioPublishTarget(
    val id: String,
    val displayName: String,
    val maxInitialBytes: Long,
    val requiresBundledAssets: Boolean,
    val requiresTryCatchStorage: Boolean,
    val notes: String
) {
    WEB("web", "Web Share", 25L * 1024 * 1024, false, false, "Single HTML or folder hosted anywhere."),
    ITCH("itch", "itch.io", 500L * 1024 * 1024, true, true, "ZIP with root index.html; disclose AI usage; default 10% platform cut."),
    CRAZYGAMES("crazygames", "CrazyGames", 50L * 1024 * 1024, true, true, "Basic Launch (no SDK) -> Full Launch (SDK, PEGI 12, EUR 100 payout min)."),
    POKI("poki", "Poki", 8L * 1024 * 1024, true, true, "Curated submission; keep initial load < 8 MB, no external requests, Poki SDK."),
    ANDROID("android", "Android / Google Play", 150L * 1024 * 1024, true, true, "Export Kotlin/Java bridge + WebView/native shell; Play Billing/AdMob + 14-day test.")
    ;

    companion object {
        fun fromDirective(raw: String?): AioPublishTarget = when (raw?.trim()?.lowercase()) {
            "itch", "itch.io" -> ITCH
            "crazygames", "crazy" -> CRAZYGAMES
            "poki" -> POKI
            "android", "apk", "play", "google_play", "playstore" -> ANDROID
            else -> WEB
        }
    }
}

/**
 * Output of translating an AIO Script creation into a reusable Kotlin & Java Android library.
 */
data class AioNativeLibraryBundle(
    val packageName: String,
    val files: Map<String, String>,
    val customNatives: List<AioNativeSource>,
    val extractedActions: List<String>,
    val extractedPalette: Map<String, String>,
    val target: AioPublishTarget
)

/**
 * Report verifying how ready a compiled creation is to publish or sell on [target].
 */
data class AioPublishReadiness(
    val target: AioPublishTarget,
    val estimatedBytes: Long,
    val ready: Boolean,
    val passedChecks: List<String>,
    val actionItems: List<String>
)

/**
 * Translates an [AioCompiled] program (directives, CSS palette tokens, HTML declarative actions,
 * `<data>` JSON blocks, `<logic>` hooks, and optional `<native>` Kotlin/Java blocks) into a real,
 * compilable **Kotlin + Java Android library** — giving every AIO creation typed native config,
 * a WebView `@JavascriptInterface` bridge, a pluggable room-code multiplayer transport contract,
 * Compose color tokens, and a Java interop facade.
 */
object AioNativeLibraryGenerator {

    private val CSS_VAR_RX = Regex("""--([a-zA-Z0-9_-]+)\s*:\s*([^;}\n]+)""")
    private val HEX_COLOR_RX = Regex("""^#([0-9a-fA-F]{6}|[0-9a-fA-F]{3}|[0-9a-fA-F]{8})$""")
    private val DATA_ACTION_RX = Regex("""data-aio-(?:action|sfx|haptic|juice)\s*=\s*["']([^"']+)["']""")
    private val DATA_CONST_RX = Regex("""const\s+([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(\{[\s\S]*?\}|\[[\s\S]*?\])\s*;""")
    private val EXTERNAL_NET_RX = Regex("""https?://(?!aio\.ark\.local|p-[a-z0-9-]+\.aio\.local)[^\s"'<>)]+""", RegexOption.IGNORE_CASE)

    /**
     * Generates a complete Kotlin + Java library bundle for [compiled] under [packageName].
     */
    fun generate(
        compiled: AioCompiled,
        packageName: String = "com.aio.generated",
        rawSource: String = ""
    ): AioNativeLibraryBundle {
        val safePkg = sanitizePackageName(packageName)
        val classPrefix = toPascalCase(compiled.title.orEmpty().ifBlank { "AioCreation" })
            .take(28)
            .ifBlank { "AioCreation" }
        val target = AioPublishTarget.fromDirective(compiled.target)
        val mpMode = compiled.multiplayer?.lowercase()?.ifBlank { "off" } ?: "off"
        val palette = extractPaletteTokens(compiled.html + "\n" + rawSource)
        val actions = extractDeclarativeActions(compiled.html)
        val dataConsts = extractDataConstants(compiled.html)
        val pkgDir = safePkg.replace('.', '/')

        val files = linkedMapOf<String, String>()
        files["src/main/kotlin/$pkgDir/${classPrefix}Config.kt"] =
            buildConfigKt(safePkg, classPrefix, compiled, mpMode, target, dataConsts)
        files["src/main/kotlin/$pkgDir/${classPrefix}Styles.kt"] =
            buildStylesKt(safePkg, classPrefix, palette, compiled.orientation ?: "auto", compiled.aspect ?: "auto")
        files["src/main/kotlin/$pkgDir/AioMultiplayerTransport.kt"] =
            buildMultiplayerTransportKt(safePkg, mpMode)
        files["src/main/kotlin/$pkgDir/${classPrefix}Bridge.kt"] =
            buildBridgeKt(safePkg, classPrefix, actions)
        files["src/main/java/$pkgDir/${classPrefix}Facade.java"] =
            buildJavaFacade(safePkg, classPrefix, mpMode, target)

        // Preserve every authored <native lang="kotlin|java"> block verbatim inside the library.
        compiled.natives.forEach { native ->
            val langDir = if (native.lang.equals("java", ignoreCase = true)) "java" else "kotlin"
            val safeName = native.fileName.replace(Regex("[^A-Za-z0-9_.\\-]"), "_").ifBlank { "CustomNative.kt" }
            files["src/main/$langDir/$pkgDir/custom/$safeName"] = ensurePackageHeader(native.code, safePkg, native.lang)
        }

        return AioNativeLibraryBundle(
            packageName = safePkg,
            files = files,
            customNatives = compiled.natives,
            extractedActions = actions,
            extractedPalette = palette,
            target = target
        )
    }

    /**
     * Convenience map of filename -> source suitable for attaching to [com.example.ui.components.CreationProject.nativeFiles].
     */
    fun generateFlatMap(
        compiled: AioCompiled,
        packageName: String = "com.aio.generated",
        rawSource: String = ""
    ): Map<String, String> =
        generate(compiled, packageName, rawSource).files.entries.associate { (path, content) ->
            path.substringAfterLast('/') to content
        }

    /**
     * Evaluates publish/monetization readiness against [target] platform limits and requirements.
     */
    fun evaluatePublishReadiness(
        compiled: AioCompiled,
        target: AioPublishTarget = AioPublishTarget.fromDirective(compiled.target)
    ): AioPublishReadiness {
        val html = compiled.html
        val bytes = html.toByteArray(Charsets.UTF_8).size.toLong()
        val passed = mutableListOf<String>()
        val todo = mutableListOf<String>()

        if (bytes <= target.maxInitialBytes) {
            passed += "Initial bundle size OK (${bytes / 1024} KB <= ${target.maxInitialBytes / (1024 * 1024)} MB)"
        } else {
            todo += "Shrink initial bundle below ${target.maxInitialBytes / (1024 * 1024)} MB (currently ${bytes / 1024} KB)"
        }

        val fatalLint = compiled.lint.filter { it.severity == LintSeverity.ERROR }
        if (fatalLint.isEmpty()) {
            passed += "Zero syntax/DOM lint errors"
        } else {
            todo += "Fix ${fatalLint.size} lint error(s): ${fatalLint.first().message}"
        }

        val hasViewport = html.contains("viewport-fit=cover", ignoreCase = true)
        if (hasViewport) passed += "Mobile safe-area viewport configured"
        else todo += "Add viewport-fit=cover for notched phones"

        val hasMute = html.contains("mute", ignoreCase = true) || html.contains("aio.sfx", ignoreCase = true)
        if (hasMute) passed += "Audio/mute hook detected"
        else todo += "Add a visible mute toggle (required by web portals & mobile stores)"

        val hasPauseOrRetry = html.contains("pause", ignoreCase = true) || html.contains("retry", ignoreCase = true) || html.contains("restart", ignoreCase = true)
        if (hasPauseOrRetry) passed += "Pause/retry flow detected"
        else todo += "Add pause menu and instant zero-latency retry"

        if (target.requiresTryCatchStorage) {
            val usesLs = html.contains("localStorage", ignoreCase = true)
            val safeLs = !usesLs || html.contains("try", ignoreCase = true) || html.contains("aio.store", ignoreCase = true)
            if (safeLs) passed += "Storage access is incognito-safe"
            else todo += "Wrap localStorage calls in try/catch (required in sandboxed iframes)"
        }

        if (target == AioPublishTarget.POKI) {
            val externalUrls = EXTERNAL_NET_RX.findAll(html).map { it.value }.distinct().toList()
            val externalLibs = AioLibraryCatalog.resolveAll(compiled.libs).map { it.id }
            if (externalUrls.isEmpty() && externalLibs.isEmpty()) {
                passed += "No external network requests detected"
            } else {
                if (externalUrls.isNotEmpty()) {
                    todo += "Bundle ${externalUrls.size} external URL(s) locally before Poki submission"
                }
                if (externalLibs.isNotEmpty()) {
                    todo += "Replace external @lib (${externalLibs.joinToString(",")}) with offline aio.vector/aio.spatial/aio.stage3d for Poki"
                }
            }
        }

        if (target == AioPublishTarget.ITCH) {
            todo += "Include AI-assistance disclosure note on the itch.io project page"
        } else if (target == AioPublishTarget.CRAZYGAMES) {
            passed += "Ready for CrazyGames Basic Launch (add SDK before Full Launch)"
        } else if (target == AioPublishTarget.ANDROID) {
            passed += "Kotlin/Java bridge library generated (${generate(compiled).files.size} source files)"
        }

        return AioPublishReadiness(
            target = target,
            estimatedBytes = bytes,
            ready = fatalLint.isEmpty() &&
                bytes <= target.maxInitialBytes &&
                (target != AioPublishTarget.POKI || (EXTERNAL_NET_RX.findAll(html).none() && !AioLibraryCatalog.hasExternalLibs(compiled.libs))),
            passedChecks = passed,
            actionItems = todo
        )
    }

    /**
     * Generates a clean publish manifest JSON summarizing export target, multiplayer mode, and checks.
     */
    fun buildPublishManifestJson(
        compiled: AioCompiled,
        target: AioPublishTarget = AioPublishTarget.fromDirective(compiled.target)
    ): String {
        val report = evaluatePublishReadiness(compiled, target)
        return JSONObject().apply {
            put("title", compiled.title ?: "AIO Creation")
            put("subtitle", compiled.subtitle ?: "")
            put("kind", compiled.kind ?: "game")
            put("target", target.id)
            put("orientation", compiled.orientation ?: "auto")
            put("aspect", compiled.aspect ?: "auto")
            put("fps", compiled.fps ?: 60)
            put("multiplayer", compiled.multiplayer ?: "off")
            put("libs", JSONArray(compiled.libs))
            put("ready", report.ready)
            put("estimatedBytes", report.estimatedBytes)
            put("passedChecks", JSONArray(report.passedChecks))
            put("actionItems", JSONArray(report.actionItems))
        }.toString(2)
    }

    private fun buildConfigKt(
        pkg: String,
        prefix: String,
        compiled: AioCompiled,
        mpMode: String,
        target: AioPublishTarget,
        dataConsts: Map<String, String>
    ): String = buildString {
        appendLine("package $pkg")
        appendLine()
        appendLine("/** Generated from AIO Script header directives and <data> blocks. */")
        appendLine("object ${prefix}Config {")
        appendLine("    const val TITLE: String = ${qt(compiled.title ?: "AIO Creation")}")
        appendLine("    const val SUBTITLE: String = ${qt(compiled.subtitle ?: "")}")
        appendLine("    const val KIND: String = ${qt(compiled.kind ?: "game")}")
        appendLine("    const val ORIENTATION: String = ${qt(compiled.orientation ?: "auto")}")
        appendLine("    const val ASPECT_RATIO: String = ${qt(compiled.aspect ?: "auto")}")
        appendLine("    const val TARGET_FPS: Int = ${compiled.fps ?: 60}")
        appendLine("    const val MULTIPLAYER_MODE: String = ${qt(mpMode)}")
        appendLine("    const val PUBLISH_TARGET: String = ${qt(target.id)}")
        if (dataConsts.isNotEmpty()) {
            appendLine()
            appendLine("    /** Raw JSON datasets extracted from <data name=\"...\"> blocks. */")
            dataConsts.forEach { (name, json) ->
                val constName = "DATA_${name.uppercase()}"
                appendLine("    const val $constName: String = ${qt(json)}")
            }
        }
        appendLine("}")
    }

    private fun buildStylesKt(
        pkg: String,
        prefix: String,
        palette: Map<String, String>,
        orientation: String,
        aspect: String
    ): String = buildString {
        appendLine("package $pkg")
        appendLine()
        appendLine("/** Color tokens (ARGB Long) and layout hints translated from AIO CSS variables. */")
        appendLine("object ${prefix}Styles {")
        appendLine("    const val PREFERRED_ORIENTATION: String = ${qt(orientation)}")
        appendLine("    const val PREFERRED_ASPECT: String = ${qt(aspect)}")
        if (palette.isEmpty()) {
            appendLine("    const val BG_ARGB: Long = 0xFF070A12L")
            appendLine("    const val SURFACE_ARGB: Long = 0xFF0E1424L")
            appendLine("    const val ACCENT_ARGB: Long = 0xFF3D6BFFL")
            appendLine("    const val TEXT_ARGB: Long = 0xFFF4F7FFL")
        } else {
            palette.entries.take(16).forEach { (k, hex) ->
                val constName = k.uppercase().replace(Regex("[^A-Z0-9]+"), "_").trim('_').ifBlank { "COLOR" }
                appendLine("    const val ${constName}_ARGB: Long = ${hexToArgbLiteral(hex)}")
            }
        }
        appendLine("}")
    }

    private fun buildMultiplayerTransportKt(pkg: String, mpMode: String): String = """
package $pkg

import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

data class AioNetPlayer(
    val id: String,
    val name: String,
    val isHost: Boolean
)

data class AioNetPacket(
    val roomCode: String,
    val senderId: String,
    val type: String,
    val payloadJson: String,
    val timestampMs: Long = System.currentTimeMillis()
)

interface AioMultiplayerTransport {
    val modeName: String
    fun createRoom(hostName: String): String
    fun joinRoom(code: String, playerName: String): Boolean
    fun leaveRoom()
    fun sendPacket(type: String, payloadJson: String): Boolean
    fun listPlayers(): List<AioNetPlayer>
    fun addPacketListener(listener: (AioNetPacket) -> Unit)
}

/**
 * In-process room-code transport for offline play, split-screen testing, and unit tests.
 * Swap with a WebSocket / Nearby Connections / Colyseus / Playroom implementation to play over WAN/LAN.
 */
class LocalLoopbackMultiplayerTransport(
    private val localPlayerId: String = "p_${System.nanoTime().toString().takeLast(6)}"
) : AioMultiplayerTransport {

    override val modeName: String = "local-loopback ($mpMode)"

    private val rooms = ConcurrentHashMap<String, CopyOnWriteArrayList<AioNetPlayer>>()
    private val listeners = CopyOnWriteArrayList<(AioNetPacket) -> Unit>()

    @Volatile
    private var activeRoomCode: String? = null

    override fun createRoom(hostName: String): String {
        val code = generateRoomCode()
        val list = CopyOnWriteArrayList<AioNetPlayer>()
        list.add(AioNetPlayer(id = localPlayerId, name = hostName.ifBlank { "Host" }, isHost = true))
        rooms[code] = list
        activeRoomCode = code
        return code
    }

    override fun joinRoom(code: String, playerName: String): Boolean {
        val normalized = code.trim().uppercase()
        val list = rooms[normalized] ?: return false
        if (list.none { it.id == localPlayerId }) {
            list.add(AioNetPlayer(id = localPlayerId, name = playerName.ifBlank { "Player" }, isHost = false))
        }
        activeRoomCode = normalized
        return true
    }

    override fun leaveRoom() {
        val code = activeRoomCode ?: return
        rooms[code]?.removeIf { it.id == localPlayerId }
        if (rooms[code]?.isEmpty() == true) rooms.remove(code)
        activeRoomCode = null
    }

    override fun sendPacket(type: String, payloadJson: String): Boolean {
        val code = activeRoomCode ?: return false
        val pkt = AioNetPacket(roomCode = code, senderId = localPlayerId, type = type, payloadJson = payloadJson)
        listeners.forEach { it(pkt) }
        return true
    }

    override fun listPlayers(): List<AioNetPlayer> =
        activeRoomCode?.let { rooms[it]?.toList() }.orEmpty()

    override fun addPacketListener(listener: (AioNetPacket) -> Unit) {
        listeners.add(listener)
    }

    companion object {
        private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val rng = SecureRandom()

        fun generateRoomCode(length: Int = 6): String = buildString(length) {
            repeat(length) { append(ALPHABET[rng.nextInt(ALPHABET.length)]) }
        }
    }
}
""".trimIndent() + "\n"

    private fun buildBridgeKt(pkg: String, prefix: String, actions: List<String>): String = buildString {
        appendLine("package $pkg")
        appendLine()
        appendLine("import android.webkit.JavascriptInterface")
        appendLine()
        appendLine("/** Typed host callbacks implemented by the Android Activity/Fragment hosting this AIO creation. */")
        appendLine("interface ${prefix}HostCallbacks {")
        appendLine("    fun saveData(key: String, value: String)")
        appendLine("    fun loadData(key: String): String?")
        appendLine("    fun removeData(key: String)")
        appendLine("    fun haptic(kind: String)")
        appendLine("    fun showToast(message: String)")
        appendLine("    fun shareText(title: String, text: String)")
        appendLine("    fun setOrientation(mode: String)")
        appendLine("    fun onDeclarativeAction(action: String)")
        appendLine("    fun getStorageStatsJson(): String = \"{}\"")
        appendLine("    fun clearAppCacheJson(): String = \"{\\\"freedBytes\\\":0}\"")
        appendLine("    fun openSystemStorage() {}")
        appendLine("    fun listInstalledAppsJson(): String = \"[]\"")
        appendLine("    fun getAppPermissionsJson(packageName: String): String = \"{}\"")
        appendLine("    fun openAppSettings(packageName: String) {}")
        appendLine("    fun getBatteryJson(): String = \"{}\"")
        appendLine("    fun getVolumePercent(): Int = -1")
        appendLine("    fun setVolumePercent(percent: Int): Int = -1")
        appendLine("    fun getBrightnessLevel(): Float = -1f")
        appendLine("    fun setBrightnessLevel(level01: Float): Float = -1f")
        appendLine("}")
        appendLine()
        appendLine("/**")
        appendLine(" * Ready-to-register Android WebView bridge exposing storage, app-permission inspection,")
        appendLine(" * hardware controls, declarative AIO HTML actions, and room-code multiplayer transport.")
        appendLine(" */")
        appendLine("class ${prefix}Bridge(")
        appendLine("    private val host: ${prefix}HostCallbacks,")
        appendLine("    private val transport: AioMultiplayerTransport = LocalLoopbackMultiplayerTransport()")
        appendLine(") {")
        appendLine("    @JavascriptInterface fun saveData(key: String, value: String) = host.saveData(key, value)")
        appendLine("    @JavascriptInterface fun loadData(key: String): String = host.loadData(key).orEmpty()")
        appendLine("    @JavascriptInterface fun removeData(key: String) = host.removeData(key)")
        appendLine("    @JavascriptInterface fun haptic(kind: String) = host.haptic(kind)")
        appendLine("    @JavascriptInterface fun toast(message: String) = host.showToast(message)")
        appendLine("    @JavascriptInterface fun share(title: String, text: String) = host.shareText(title, text)")
        appendLine("    @JavascriptInterface fun setOrientation(mode: String) = host.setOrientation(mode)")
        appendLine("    @JavascriptInterface fun getStorageStats(): String = host.getStorageStatsJson()")
        appendLine("    @JavascriptInterface fun clearAppCache(): String = host.clearAppCacheJson()")
        appendLine("    @JavascriptInterface fun openSystemStorage() = host.openSystemStorage()")
        appendLine("    @JavascriptInterface fun listInstalledApps(): String = host.listInstalledAppsJson()")
        appendLine("    @JavascriptInterface fun getAppPermissions(packageName: String): String = host.getAppPermissionsJson(packageName)")
        appendLine("    @JavascriptInterface fun openAppSettings(packageName: String) = host.openAppSettings(packageName)")
        appendLine("    @JavascriptInterface fun getBattery(): String = host.getBatteryJson()")
        appendLine("    @JavascriptInterface fun getVolume(): Int = host.getVolumePercent()")
        appendLine("    @JavascriptInterface fun setVolume(percent: Int): Int = host.setVolumePercent(percent)")
        appendLine("    @JavascriptInterface fun getBrightness(): Float = host.getBrightnessLevel()")
        appendLine("    @JavascriptInterface fun setBrightness(level01: Float): Float = host.setBrightnessLevel(level01)")
        appendLine("    @JavascriptInterface fun createRoom(hostName: String): String = transport.createRoom(hostName)")
        appendLine("    @JavascriptInterface fun joinRoom(code: String, playerName: String): Boolean = transport.joinRoom(code, playerName)")
        appendLine("    @JavascriptInterface fun leaveRoom() = transport.leaveRoom()")
        appendLine("    @JavascriptInterface fun sendPacket(type: String, payloadJson: String): Boolean = transport.sendPacket(type, payloadJson)")
        appendLine("    @JavascriptInterface fun triggerAction(action: String) = host.onDeclarativeAction(action)")
        appendLine("    @JavascriptInterface fun getMultiplayerMode(): String = transport.modeName")
        appendLine("    @JavascriptInterface fun getKnownActions(): String = ${qt(actions.joinToString(","))}")
        appendLine("}")
    }

    private fun buildJavaFacade(
        pkg: String,
        prefix: String,
        mpMode: String,
        target: AioPublishTarget
    ): String = """
package $pkg;

import android.webkit.WebView;
import java.util.List;

/**
 * Java interop facade for calling the translated AIO creation library from Java Android code.
 */
public final class ${prefix}Facade {
    private ${prefix}Facade() {}

    public static String getTitle() { return ${prefix}Config.TITLE; }
    public static String getKind() { return ${prefix}Config.KIND; }
    public static String getMultiplayerMode() { return "$mpMode"; }
    public static String getPublishTarget() { return "${target.id}"; }

    public static AioMultiplayerTransport createLocalTransport() {
        return new LocalLoopbackMultiplayerTransport("java_host");
    }

    public static void attachBridge(WebView webView, ${prefix}HostCallbacks callbacks, AioMultiplayerTransport transport) {
        if (webView == null || callbacks == null) return;
        AioMultiplayerTransport effective = transport != null ? transport : createLocalTransport();
        webView.addJavascriptInterface(new ${prefix}Bridge(callbacks, effective), "AIONativeLib");
    }

    public static List<AioNetPlayer> listPlayers(AioMultiplayerTransport transport) {
        return transport.listPlayers();
    }
}
""".trimIndent() + "\n"

    private fun extractPaletteTokens(text: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        CSS_VAR_RX.findAll(text).forEach { m ->
            val key = m.groupValues[1].trim()
            val value = m.groupValues[2].trim()
            if (HEX_COLOR_RX.matches(value)) out.putIfAbsent(key, value)
        }
        return out
    }

    private fun extractDeclarativeActions(html: String): List<String> =
        DATA_ACTION_RX.findAll(html).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.distinct().toList()

    private fun extractDataConstants(html: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        DATA_CONST_RX.findAll(html).forEach { m ->
            val name = m.groupValues[1]
            val json = m.groupValues[2].trim()
            val valid = runCatching { if (json.startsWith("[")) JSONArray(json) else JSONObject(json) }.isSuccess
            if (valid) out[name] = json
        }
        return out
    }

    private fun hexToArgbLiteral(hex: String): String {
        val clean = hex.removePrefix("#").uppercase()
        val expanded = when (clean.length) {
            3 -> "FF${clean[0]}${clean[0]}${clean[1]}${clean[1]}${clean[2]}${clean[2]}"
            6 -> "FF$clean"
            8 -> clean
            else -> "FF070A12"
        }
        return "0x${expanded}L"
    }

    private fun ensurePackageHeader(code: String, pkg: String, lang: String): String {
        val trimmed = code.trim()
        if (trimmed.startsWith("package ")) return trimmed + "\n"
        val semi = if (lang.equals("java", ignoreCase = true)) ";" else ""
        return "package $pkg.custom$semi\n\n$trimmed\n"
    }

    private fun sanitizePackageName(raw: String): String =
        raw.lowercase().split('.').map { seg ->
            seg.replace(Regex("[^a-z0-9_]"), "").ifBlank { "aio" }
        }.filter { it.isNotEmpty() }.joinToString(".").ifBlank { "com.aio.generated" }

    private fun toPascalCase(raw: String): String =
        raw.split(Regex("[^A-Za-z0-9]+"))
            .filter { it.isNotBlank() }
            .joinToString("") { part ->
                part.lowercase().replaceFirstChar { it.uppercaseChar() }
            }
            .let { if (it.firstOrNull()?.isDigit() == true) "App$it" else it }

    private fun qt(value: String): String =
        "\"" + value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\r", "\\r")
            .replace("\n", "\\n")
            .replace("$", "\\$") + "\""
}
