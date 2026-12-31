package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

data class VerifiedApkArtifact(
    val apkFile: File,
    val packageName: String,
    val appLabel: String,
    val sizeBytes: Long,
    val sha256CertFingerprint: String,
    val signatureVerified: Boolean,
    val verificationNote: String
)

/**
 * Pure-Kotlin/Android on-device standalone APK compiler, signer, and cryptographic verifier.
 * - Uses the pre-compiled `assets/aio_wrapper_base.apk` template (Play-policy compliant, zero DCL).
 * - Patches binary `AndroidManifest.xml` string pool for custom package ID and app label.
 * - Injects compiled HTML bundle + custom adaptive launcher icon PNGs from [AioIconStudioEngine].
 * - Aligns uncompressed entries to 4-byte boundaries, signs with a persistent **AIO App Signing Keystore**
 *   (both v1 JAR signature and APK Signature Scheme v2), and cryptographically verifies the result.
 */
object AioApkBuilderAndSigner {

    private const val BASE_TEMPLATE_ASSET = "aio_wrapper_base.apk"
    private const val PLACEHOLDER_PACKAGE = "com.aistudio.aiowrap.slot00000000"
    private const val PLACEHOLDER_LABEL = "AIO App Template"
    private const val KEYSTORE_ALIAS = "aio_app_signer_v1"
    private val LEGACY_KEYSTORE_PASS = "aio-signer-key-v1".toCharArray()
    private const val KEYSTORE_VAULT_ALIAS = "apk_signer_keystore_pass"
    private val THREE_JS_REGEX = Regex("""\bTHREE\s*\.\s*(Scene|WebGLRenderer|PerspectiveCamera)|from\s+['"]three(?:/addons/[^'"]*)?['"]|three(?:\.module)?(?:\.min)?\.js""")
    private const val APK_SIG_BLOCK_V2_ID = 0x7109871a
    private const val APK_SIG_MAGIC_LO = 0x20676953204b5041L // "APK Sig "
    private const val APK_SIG_MAGIC_HI = 0x3234206b636f6c42L // "Block 42"

    data class SigningIdentity(
        val privateKey: PrivateKey,
        val certificate: X509Certificate,
        val sha256Fingerprint: String
    )

    suspend fun buildSignAndVerifyApk(
        context: Context,
        title: String,
        contentHash: String,
        compiledHtml: String,
        iconBundle: AdaptiveIconPngBundle,
        overrideApkOut: File? = null
    ): Result<VerifiedApkArtifact> = withContext(Dispatchers.IO) {
        runCatching {
            val baseBytes = context.assets.open(BASE_TEMPLATE_ASSET).use { it.readBytes() }
            val signingDir = File(context.filesDir, "keystore").apply { mkdirs() }
            val identity = loadOrCreateAioSigningIdentity(File(signingDir, "aio_app_signing.p12"), context)

            val targetPkg = buildSafePackageName(title, contentHash)
            val cleanLabel = title.trim().ifBlank { "AIO App" }.take(28)
            val normalizedHtml = LegacyHtmlNormalizer.ensurePlayableHtml(compiledHtml)
                .ifBlank { compiledHtml }

            val entries = readZipEntries(baseBytes)
            val requiredPermissions = detectRequiredPermissions(normalizedHtml)
            val patchedManifest = BinaryManifestPatcher.patchPackageLabelAndPermissions(
                manifestBytes = entries["AndroidManifest.xml"]?.data
                    ?: error("Base APK template missing AndroidManifest.xml"),
                oldPackage = PLACEHOLDER_PACKAGE,
                newPackage = targetPkg,
                oldLabel = PLACEHOLDER_LABEL,
                newLabel = cleanLabel,
                requiredPermissions = requiredPermissions
            )

            // Replace payload HTML + adaptive & legacy icon entries
            val updated = LinkedHashMap<String, Pair<ByteArray, Boolean>>()
            entries.forEach { (name, entry) ->
                val data = when (name) {
                    "AndroidManifest.xml" -> patchedManifest
                    "assets/aio_app.html" -> normalizedHtml.toByteArray(Charsets.UTF_8)
                    "res/mipmap-xxxhdpi-v4/ic_launcher_fg.png" -> iconBundle.fgPng
                    "res/mipmap-xxxhdpi-v4/ic_launcher_bg.png" -> iconBundle.bgPng
                    "res/mipmap-xxxhdpi-v4/ic_launcher.png",
                    "res/mipmap-xxxhdpi-v4/ic_launcher_round.png" -> iconBundle.legacyPng
                    else -> entry.data
                }
                // Keep resources.arsc & PNGs uncompressed (STORED) aligned to 4 bytes
                val storeRaw = name == "resources.arsc" || name.endsWith(".png", ignoreCase = true)
                updated[name] = data to storeRaw
            }

            // Bundle offline Three.js and Muse Motion 3.0.0 assets inside standalone APKs whenever referenced
            val needsThreeAssets = normalizedHtml.contains("vendor/three", ignoreCase = true) ||
                THREE_JS_REGEX.containsMatchIn(normalizedHtml)
            val needsMuseAssets = normalizedHtml.contains("muse-motion", ignoreCase = true) ||
                Regex("""\b(?:window\.)?Muse\s*\.""").containsMatchIn(normalizedHtml)
            if (needsThreeAssets) {
                listVendorAssetPaths(context).forEach { relPath ->
                    runCatching {
                        context.assets.open(relPath).use { it.readBytes() }
                    }.getOrNull()?.let { bytes ->
                        updated["assets/$relPath"] = bytes to false
                    }
                }
            }
            if (needsMuseAssets) {
                listOf("vendor/muse-motion.global.js", "vendor/muse-motion.js").forEach { relPath ->
                    runCatching {
                        context.assets.open(relPath).use { it.readBytes() }
                    }.getOrNull()?.let { bytes ->
                        updated["assets/$relPath"] = bytes to false
                    }
                }
            }

            // Inject v1 JAR signature files before building final aligned ZIP + v2 block
            addV1JarSignatureEntries(updated, identity)

            val exportsDir = File(context.filesDir, "apk_exports").apply { mkdirs() }
            cleanOldExports(exportsDir, keepMax = 12)
            val slug = cleanLabel.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "aio_app" }
            val outFile = overrideApkOut ?: File(exportsDir, "${slug}_${contentHash.take(6)}.apk")
            outFile.parentFile?.mkdirs()

            val zipParts = buildAlignedZipParts(updated)
            val signedApkBytes = insertApkSignatureSchemeV2Block(zipParts, identity)
            FileOutputStream(outFile).use { it.write(signedApkBytes) }

            val verified = verifyApkSignature(outFile, identity.sha256Fingerprint)
            require(verified.first) { "Signature self-verification failed: ${verified.second}" }

            VerifiedApkArtifact(
                apkFile = outFile,
                packageName = targetPkg,
                appLabel = cleanLabel,
                sizeBytes = outFile.length(),
                sha256CertFingerprint = identity.sha256Fingerprint,
                signatureVerified = true,
                verificationNote = "${verified.second} · Standalone WebView APK (ready to save or share)"
            )
        }
    }

    /**
     * Scans exported HTML/JS creation code for `aio.*` / `AIOBridge` / Web API capabilities and
     * maps them to Play-policy-compliant Android `<uses-permission>` declarations.
     * Broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_*`) are never requested.
     */
    fun detectRequiredPermissions(sourceCode: String): List<String> {
        if (sourceCode.isBlank()) return emptyList()
        val permissions = linkedSetOf<String>()
        val commentStripped = sourceCode
            .replace(Regex("""<!--[\s\S]*?-->"""), " ")
            .replace(Regex("""/\*[\s\S]*?\*/"""), " ")
            .replace(Regex("""(?m)//[^\n]*"""), " ")
        val lower = commentStripped.lowercase()

        if (lower.contains("aio.camera") ||
            lower.contains("requestpermission('camera'") ||
            lower.contains("requestpermission(\"camera\"") ||
            lower.contains("navigator.mediadevices.getusermedia") ||
            lower.contains("video: true")
        ) {
            permissions += "android.permission.CAMERA"
        }

        if (lower.contains("aio.location") ||
            lower.contains("navigator.geolocation") ||
            lower.contains("callnative('location'") ||
            lower.contains("callnative(\"location\"") ||
            lower.contains("requestpermission('location'") ||
            lower.contains("requestpermission(\"location\"")
        ) {
            permissions += "android.permission.ACCESS_FINE_LOCATION"
            permissions += "android.permission.ACCESS_COARSE_LOCATION"
        }

        if (lower.contains("aio.notify") ||
            lower.contains("notifyshow") ||
            lower.contains("notification.requestpermission") ||
            lower.contains("requestpermission('notifications'") ||
            lower.contains("requestpermission(\"notifications\"")
        ) {
            permissions += "android.permission.POST_NOTIFICATIONS"
        }

        if (lower.contains("aio.audio") ||
            lower.contains("aio.mic") ||
            lower.contains("aio.media") ||
            lower.contains("requestpermission('mic'") ||
            lower.contains("requestpermission(\"mic\"") ||
            lower.contains("requestpermission('audio'") ||
            lower.contains("requestpermission(\"audio\"") ||
            lower.contains("audio: true")
        ) {
            permissions += "android.permission.RECORD_AUDIO"
            permissions += "android.permission.MODIFY_AUDIO_SETTINGS"
        }

        if (lower.contains("aio.device.flashlight") || lower.contains("deviceflashlight")) {
            permissions += "android.permission.CAMERA"
            permissions += "android.permission.FLASHLIGHT"
        }

        return permissions.toList()
    }

    fun getOrReadAioFingerprint(context: Context): String {
        val dir = File(context.filesDir, "keystore").apply { mkdirs() }
        return loadOrCreateAioSigningIdentity(File(dir, "aio_app_signing.p12"), context).sha256Fingerprint
    }

    fun suggestedExportFileName(appLabel: String): String {
        val slug = appLabel.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "aio_app" }
            .take(32)
        return "$slug.apk"
    }

    suspend fun saveApkToUri(
        context: Context,
        apkFile: File,
        destinationUri: Uri
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            var totalBytes = 0L
            FileInputStream(apkFile).use { input ->
                val out = context.contentResolver.openOutputStream(destinationUri, "w")
                    ?: error("Could not open destination file for writing.")
                out.use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        totalBytes += read
                    }
                    output.flush()
                }
            }
            require(totalBytes > 0L) { "Exported APK was empty." }
            totalBytes
        }
    }

    fun buildExportSummary(artifact: VerifiedApkArtifact): String = buildString {
        appendLine("App: ${artifact.appLabel}")
        appendLine("Package: ${artifact.packageName}")
        appendLine("Size: ${artifact.sizeBytes / 1024} KB (${artifact.sizeBytes} bytes)")
        appendLine("Signature: ${if (artifact.signatureVerified) "Verified (v1 + v2)" else "Unverified"}")
        append("SHA-256: ${artifact.sha256CertFingerprint}")
    }

    fun shareApkFile(context: Context, apkFile: File, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, suggestedExportFileName(title))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share $title APK"))
    }

    fun buildSafePackageName(title: String, hash: String): String {
        val cleanSlug = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "")
            .dropWhile { it.isDigit() }
            .ifBlank { "app" }
            .take(12)
        val cleanHash = hash.lowercase().replace(Regex("[^a-z0-9]"), "").take(6).ifBlank { "01" }
        return "com.aistudio.aioapp.${cleanSlug}$cleanHash"
    }

    private fun resolveOrCreateKeystorePassword(keystoreFile: File, context: Context?): CharArray {
        val vault = context?.let { runCatching { com.example.core.security.EncryptedKeyVault(it.applicationContext) }.getOrNull() }
        val fromVault = vault?.getCustomKey(KEYSTORE_VAULT_ALIAS)?.takeIf { it.isNotBlank() }
        if (fromVault != null) return fromVault.toCharArray()

        val sidecar = File(keystoreFile.parentFile ?: File("."), ".${keystoreFile.nameWithoutExtension}.pass")
        if (sidecar.exists()) {
            val saved = runCatching { sidecar.readText(Charsets.UTF_8).trim() }.getOrDefault("")
            if (saved.isNotBlank()) return saved.toCharArray()
        }

        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#%"
        val rng = java.security.SecureRandom()
        val generated = CharArray(24) { alphabet[rng.nextInt(alphabet.length)] }
        val genStr = String(generated)
        if (vault != null) {
            vault.saveCustomKey(KEYSTORE_VAULT_ALIAS, genStr)
            if (vault.getCustomKey(KEYSTORE_VAULT_ALIAS).isNotBlank()) {
                return generated
            }
        }
        runCatching {
            sidecar.parentFile?.mkdirs()
            sidecar.writeText(genStr, Charsets.UTF_8)
        }
        return generated
    }

    fun loadOrCreateAioSigningIdentity(keystoreFile: File, context: Context? = null): SigningIdentity {
        val ks = KeyStore.getInstance("PKCS12")
        val primaryPass = resolveOrCreateKeystorePassword(keystoreFile, context)
        if (keystoreFile.exists() && keystoreFile.length() > 64L) {
            for (candidatePass in listOf(primaryPass, LEGACY_KEYSTORE_PASS)) {
                val loaded = runCatching {
                    FileInputStream(keystoreFile).use { ks.load(it, candidatePass) }
                    val pk = ks.getKey(KEYSTORE_ALIAS, candidatePass) as? PrivateKey
                    val cert = ks.getCertificate(KEYSTORE_ALIAS) as? X509Certificate
                    if (pk != null && cert != null) {
                        SigningIdentity(pk, cert, sha256Hex(cert.encoded))
                    } else null
                }.getOrNull()
                if (loaded != null) return loaded
            }
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val keyPair = kpg.generateKeyPair()
        val certDer = SelfSignedCertDer.createX509CertDer(
            keyPair = keyPair,
            commonName = "AIO Mobile App Signer",
            org = "AIO Studio",
            validDays = 3650 * 2
        )
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate

        ks.load(null, null)
        ks.setKeyEntry(KEYSTORE_ALIAS, keyPair.private, primaryPass, arrayOf(cert))
        keystoreFile.parentFile?.mkdirs()
        FileOutputStream(keystoreFile).use { ks.store(it, primaryPass) }

        return SigningIdentity(keyPair.private, cert, sha256Hex(cert.encoded))
    }

    /**
     * Cryptographically verifies an APK's v2 APK Signing Block against its embedded X.509 certificate
     * AND verifies the certificate matches the expected AIO signing fingerprint.
     */
    fun verifyApkSignature(apkFile: File, expectedSha256: String? = null): Pair<Boolean, String> =
        runCatching {
            if (!apkFile.exists() || apkFile.length() < 64L) {
                return@runCatching false to "APK file missing"
            }
            val bytes = apkFile.readBytes()
            val eocdPos = findEocdOffset(bytes)
            if (eocdPos < 0) return@runCatching false to "Missing ZIP EOCD"
            val cdOffset = readUInt32LE(bytes, eocdPos + 16).toInt()
            if (cdOffset < 32 || cdOffset > eocdPos) return@runCatching false to "Invalid CD offset"

            val magicPos = cdOffset - 16
            val magicLo = readUInt64LE(bytes, magicPos)
            val magicHi = readUInt64LE(bytes, magicPos + 8)
            if (magicLo != APK_SIG_MAGIC_LO || magicHi != APK_SIG_MAGIC_HI) {
                return@runCatching false to "Missing APK Signing Block v2 magic"
            }

            val blockSizeAfterHeader = readUInt64LE(bytes, cdOffset - 24).toInt()
            val sigBlockStart = cdOffset - 8 - blockSizeAfterHeader
            if (sigBlockStart < 0) return@runCatching false to "Corrupt APK Signing Block bounds"
            val blockSizeTop = readUInt64LE(bytes, sigBlockStart).toInt()
            if (blockSizeTop != blockSizeAfterHeader) {
                return@runCatching false to "APK Signing Block size mismatch"
            }

            // Locate Scheme v2 pair inside signing block
            var pos = sigBlockStart + 8
            val pairsEnd = cdOffset - 24
            var v2Value: ByteArray? = null
            while (pos + 12 <= pairsEnd) {
                val pairLen = readUInt64LE(bytes, pos).toInt()
                val pairId = readUInt32LE(bytes, pos + 8).toInt()
                if (pairId == APK_SIG_BLOCK_V2_ID) {
                    v2Value = bytes.copyOfRange(pos + 12, pos + 8 + pairLen)
                    break
                }
                pos += 8 + pairLen
            }
            val signersOuter = v2Value ?: return@runCatching false to "No APK Signature Scheme v2 payload"

            val buf = ByteBuffer.wrap(signersOuter).order(ByteOrder.LITTLE_ENDIAN)
            val signersLen = buf.int
            val signerLen = buf.int
            val signedDataLen = buf.int
            val signedDataStart = buf.position()
            val signedDataBytes = signersOuter.copyOfRange(signedDataStart, signedDataStart + signedDataLen)
            buf.position(signedDataStart + signedDataLen)

            val sigsLen = buf.int
            val sigEntryLen = buf.int
            val sigAlgId = buf.int
            val sigBytesLen = buf.int
            val sigBytes = ByteArray(sigBytesLen)
            buf.get(sigBytes)

            val pubsLen = buf.int
            val pubBytes = ByteArray(pubsLen)
            buf.get(pubBytes)

            // Parse X.509 certificate from signedDataBytes to verify RSA signature & fingerprint
            val sd = ByteBuffer.wrap(signedDataBytes).order(ByteOrder.LITTLE_ENDIAN)
            val digestsLen = sd.int
            val digestsEnd = sd.position() + digestsLen
            var expectedRootDigest: ByteArray? = null
            while (sd.position() < digestsEnd) {
                val dEntryLen = sd.int
                val dAlgId = sd.int
                val dLen = sd.int
                val dVal = ByteArray(dLen)
                sd.get(dVal)
                if (dAlgId == 0x0103) expectedRootDigest = dVal
            }
            val certsLen = sd.int
            val certLen = sd.int
            val certBytes = ByteArray(certLen)
            sd.get(certBytes)
            val cert = CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(certBytes)) as X509Certificate

            val fp = sha256Hex(cert.encoded)
            if (expectedSha256 != null && !fp.equals(expectedSha256, ignoreCase = true)) {
                return@runCatching false to "Signer key mismatch"
            }

            val verifier = Signature.getInstance("SHA256withRSA")
            verifier.initVerify(cert.publicKey)
            verifier.update(signedDataBytes)
            if (!verifier.verify(sigBytes)) {
                return@runCatching false to "RSA signature invalid ($sigAlgId)"
            }

            // Recompute ZIP section v2 SHA-256 content digest
            val patchedEocd = bytes.copyOfRange(eocdPos, bytes.size)
            writeUInt32LE(patchedEocd, 16, sigBlockStart.toLong())
            val recomputedDigest = computeV2Sha256ContentDigest(
                zipSection1 = bytes.copyOfRange(0, sigBlockStart),
                centralDir = bytes.copyOfRange(cdOffset, eocdPos),
                eocdWithBlockOffset = patchedEocd
            )
            if (expectedRootDigest == null || !recomputedDigest.contentEquals(expectedRootDigest)) {
                return@runCatching false to "APK content digest mismatch"
            }

            val v1Names = hashSetOf<String>()
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    if (e.name.startsWith("META-INF/")) v1Names += e.name
                    e = zis.nextEntry
                }
            }
            if (!v1Names.containsAll(listOf("META-INF/MANIFEST.MF", "META-INF/AIOKEY.SF", "META-INF/AIOKEY.RSA"))) {
                return@runCatching false to "Missing v1 JAR signature entries"
            }

            true to "Verified AIO Signature Scheme v2 + v1 (${fp.take(12)}...)"
        }.getOrElse { false to "${it.javaClass.simpleName}: ${it.message ?: "Verification error"}" }

    private fun cleanOldExports(dir: File, keepMax: Int) {
        runCatching {
            val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".apk") }
                ?.sortedByDescending { it.lastModified() } ?: return
            files.drop(keepMax).forEach { runCatching { it.delete() } }
        }
    }

    private fun listVendorAssetPaths(context: Context): List<String> {
        val result = mutableListOf<String>()
        fun walk(dir: String) {
            val list = runCatching { context.assets.list(dir) }.getOrNull() ?: return
            if (list.isEmpty()) {
                if (dir.endsWith(".js") || dir.endsWith(".mjs") || dir.endsWith(".json")) {
                    result += dir
                }
            } else {
                list.forEach { child -> walk("$dir/$child") }
            }
        }
        walk("vendor/three")
        return result
    }

    // ---------------- Internal ZIP, Signing & Binary AXML Helpers ----------------

    private data class ZipEntryBlob(val data: ByteArray, val compressed: Boolean)

    private fun readZipEntries(zipBytes: ByteArray): LinkedHashMap<String, ZipEntryBlob> {
        val map = LinkedHashMap<String, ZipEntryBlob>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && !entry.name.startsWith("META-INF/")) {
                    map[entry.name] = ZipEntryBlob(zis.readBytes(), entry.method == ZipEntry.DEFLATED)
                }
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun addV1JarSignatureEntries(
        entries: LinkedHashMap<String, Pair<ByteArray, Boolean>>,
        identity: SigningIdentity
    ) {
        val mfSb = StringBuilder("Manifest-Version: 1.0\r\nCreated-By: AIO Signer 2.0\r\n\r\n")
        val sfEntries = StringBuilder()
        val md = MessageDigest.getInstance("SHA-256")
        val b64 = Base64.getEncoder()

        entries.keys.sorted().forEach { name ->
            val data = entries[name]?.first ?: return@forEach
            val entryDigest = b64.encodeToString(md.digest(data))
            val block = "Name: $name\r\nSHA-256-Digest: $entryDigest\r\n\r\n"
            mfSb.append(block)
            val blockDigest = b64.encodeToString(md.digest(block.toByteArray(Charsets.UTF_8)))
            sfEntries.append("Name: $name\r\nSHA-256-Digest: $blockDigest\r\n\r\n")
        }

        val mfBytes = mfSb.toString().toByteArray(Charsets.UTF_8)
        val mainAttrBlock = "Manifest-Version: 1.0\r\nCreated-By: AIO Signer 2.0\r\n\r\n"
        val sfHeader = StringBuilder()
            .append("Signature-Version: 1.0\r\n")
            .append("Created-By: AIO Signer 2.0\r\n")
            .append("X-Android-APK-Signed: 2\r\n")
            .append("SHA-256-Digest-Manifest: ${b64.encodeToString(md.digest(mfBytes))}\r\n")
            .append("SHA-256-Digest-Manifest-Main-Attributes: ${b64.encodeToString(md.digest(mainAttrBlock.toByteArray(Charsets.UTF_8)))}\r\n\r\n")
            .append(sfEntries)
            .toString()
            .toByteArray(Charsets.UTF_8)

        val pkcs7Bytes = Pkcs7DerBuilder.createSignedData(sfHeader, identity.privateKey, identity.certificate)
        entries["META-INF/MANIFEST.MF"] = mfBytes to false
        entries["META-INF/AIOKEY.SF"] = sfHeader to false
        entries["META-INF/AIOKEY.RSA"] = pkcs7Bytes to false
    }

    private data class AlignedZipParts(
        val entriesSection: ByteArray,
        val centralDir: ByteArray,
        val eocd: ByteArray
    )

    private fun buildAlignedZipParts(entries: LinkedHashMap<String, Pair<ByteArray, Boolean>>): AlignedZipParts {
        val entriesOut = ByteArrayOutputStream()
        val cdOut = ByteArrayOutputStream()
        val crc = CRC32()
        var entryCount = 0

        entries.forEach { (name, pair) ->
            val rawData = pair.first
            val storeRaw = pair.second
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            val method: Int
            val payload: ByteArray
            if (storeRaw) {
                method = ZipEntry.STORED
                payload = rawData
            } else {
                val def = compressDeflate(rawData)
                if (def.size < rawData.size) {
                    method = ZipEntry.DEFLATED
                    payload = def
                } else {
                    method = ZipEntry.STORED
                    payload = rawData
                }
            }

            crc.reset()
            crc.update(rawData)
            val crcVal = crc.value

            val localOffset = entriesOut.size()
            val extraLen = if (method == ZipEntry.STORED) {
                val dataOffset = localOffset + 30 + nameBytes.size
                val alignPad = (4 - (dataOffset % 4)) % 4
                alignPad
            } else 0

            // Local file header (30 bytes)
            val lfh = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN)
            lfh.putInt(0x04034b50)
            lfh.putShort(20)
            lfh.putShort(0x0800) // UTF-8 filename flag
            lfh.putShort(method.toShort())
            lfh.putShort(0)
            lfh.putShort(0)
            lfh.putInt(crcVal.toInt())
            lfh.putInt(payload.size)
            lfh.putInt(rawData.size)
            lfh.putShort(nameBytes.size.toShort())
            lfh.putShort(extraLen.toShort())
            entriesOut.write(lfh.array())
            entriesOut.write(nameBytes)
            if (extraLen > 0) entriesOut.write(ByteArray(extraLen))
            entriesOut.write(payload)

            // Central directory header (46 bytes)
            val cdh = ByteBuffer.allocate(46).order(ByteOrder.LITTLE_ENDIAN)
            cdh.putInt(0x02014b50)
            cdh.putShort(20)
            cdh.putShort(20)
            cdh.putShort(0x0800)
            cdh.putShort(method.toShort())
            cdh.putShort(0)
            cdh.putShort(0)
            cdh.putInt(crcVal.toInt())
            cdh.putInt(payload.size)
            cdh.putInt(rawData.size)
            cdh.putShort(nameBytes.size.toShort())
            cdh.putShort(0)
            cdh.putShort(0)
            cdh.putShort(0)
            cdh.putShort(0)
            cdh.putInt(0)
            cdh.putInt(localOffset)
            cdOut.write(cdh.array())
            cdOut.write(nameBytes)
            entryCount++
        }

        val entriesBytes = entriesOut.toByteArray()
        val cdBytes = cdOut.toByteArray()
        val eocdBuf = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
        eocdBuf.putInt(0x06054b50)
        eocdBuf.putShort(0)
        eocdBuf.putShort(0)
        eocdBuf.putShort(entryCount.toShort())
        eocdBuf.putShort(entryCount.toShort())
        eocdBuf.putInt(cdBytes.size)
        eocdBuf.putInt(entriesBytes.size)
        eocdBuf.putShort(0)

        return AlignedZipParts(entriesBytes, cdBytes, eocdBuf.array())
    }

    private fun insertApkSignatureSchemeV2Block(
        parts: AlignedZipParts,
        identity: SigningIdentity
    ): ByteArray {
        val digest = computeV2Sha256ContentDigest(
            zipSection1 = parts.entriesSection,
            centralDir = parts.centralDir,
            eocdWithBlockOffset = parts.eocd // EOCD still points to start of signing block (= entriesSection.size)
        )

        val certBytes = identity.certificate.encoded
        val pubKeyBytes = identity.certificate.publicKey.encoded

        val digestsLp = lengthPrefixed { out ->
            out.writeIntLE(4 + 4 + digest.size)
            out.writeIntLE(0x0103) // RSA PKCS#1 v1.5 SHA-256
            out.writeBytesLp(digest)
        }
        val certsLp = lengthPrefixed { out ->
            out.writeBytesLp(certBytes)
        }
        val emptyAttrs = ByteArray(0)
        val signedData = ByteArrayOutputStream().apply {
            write(digestsLp)
            write(certsLp)
            writeBytesLp(emptyAttrs)
        }.toByteArray()

        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(identity.privateKey)
            update(signedData)
        }.sign()

        val sigsLp = lengthPrefixed { out ->
            out.writeIntLE(4 + 4 + sig.size)
            out.writeIntLE(0x0103)
            out.writeBytesLp(sig)
        }

        val signerBytes = ByteArrayOutputStream().apply {
            writeBytesLp(signedData)
            write(sigsLp)
            writeBytesLp(pubKeyBytes)
        }.toByteArray()

        val signersLp = lengthPrefixed { out -> out.writeBytesLp(signerBytes) }
        val v2SchemePayload = signersLp

        // Pair: uint64 (4 + payload.size), uint32 ID, payload
        val pairSize = 4L + v2SchemePayload.size.toLong()
        val unpaddedContentLen = 8 + pairSize
        // Pad APK Signing Block total size to multiple of 4096 bytes for clean alignment;
        // if remainder < 12 bytes, bump by one 4096-byte page so a valid verity padding pair fits.
        val minTotal = 8 + unpaddedContentLen + 24
        var paddedTotal = ((minTotal + 4095) / 4096) * 4096
        if (paddedTotal - minTotal in 1L..11L) {
            paddedTotal += 4096L
        }
        val padPairTotalLen = (paddedTotal - minTotal).toInt()
        val blockSizeField = paddedTotal - 8

        val signingBlock = ByteArrayOutputStream().apply {
            writeLongLE(blockSizeField)
            writeLongLE(pairSize)
            writeIntLE(APK_SIG_BLOCK_V2_ID)
            write(v2SchemePayload)
            if (padPairTotalLen >= 12) {
                val padPayloadLen = padPairTotalLen - 12
                writeLongLE(4L + padPayloadLen)
                writeIntLE(0x42726577) // Android verity padding ID
                write(ByteArray(padPayloadLen))
            }
            writeLongLE(blockSizeField)
            writeLongLE(APK_SIG_MAGIC_LO)
            writeLongLE(APK_SIG_MAGIC_HI)
        }.toByteArray()

        val finalEocd = parts.eocd.copyOf()
        val finalCdOffset = parts.entriesSection.size + signingBlock.size
        writeUInt32LE(finalEocd, 16, finalCdOffset.toLong())

        return ByteArrayOutputStream(
            parts.entriesSection.size + signingBlock.size + parts.centralDir.size + finalEocd.size
        ).apply {
            write(parts.entriesSection)
            write(signingBlock)
            write(parts.centralDir)
            write(finalEocd)
        }.toByteArray()
    }

    private fun computeV2Sha256ContentDigest(
        zipSection1: ByteArray,
        centralDir: ByteArray,
        eocdWithBlockOffset: ByteArray
    ): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        val chunkDigests = mutableListOf<ByteArray>()

        fun processChunks(bytes: ByteArray) {
            var offset = 0
            val chunkSize = 1024 * 1024
            if (bytes.isEmpty()) return
            while (offset < bytes.size) {
                val len = minOf(chunkSize, bytes.size - offset)
                md.reset()
                md.update(0xa5.toByte())
                md.update(intToLE(len))
                md.update(bytes, offset, len)
                chunkDigests.add(md.digest())
                offset += len
            }
        }

        processChunks(zipSection1)
        processChunks(centralDir)
        processChunks(eocdWithBlockOffset)

        md.reset()
        md.update(0x5a.toByte())
        md.update(intToLE(chunkDigests.size))
        chunkDigests.forEach { md.update(it) }
        return md.digest()
    }

    private fun compressDeflate(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_SPEED, true)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size)
        val buf = ByteArray(8192)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) out.write(buf, 0, n) else break
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun findEocdOffset(bytes: ByteArray): Int {
        for (i in (bytes.size - 22) downTo maxOf(0, bytes.size - 65_557)) {
            if (bytes[i] == 0x50.toByte() &&
                bytes[i + 1] == 0x4b.toByte() &&
                bytes[i + 2] == 0x05.toByte() &&
                bytes[i + 3] == 0x06.toByte()
            ) return i
        }
        return -1
    }

    private fun readUInt32LE(b: ByteArray, off: Int): Long =
        ByteBuffer.wrap(b, off, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL

    private fun readUInt64LE(b: ByteArray, off: Int): Long =
        ByteBuffer.wrap(b, off, 8).order(ByteOrder.LITTLE_ENDIAN).long

    private fun writeUInt32LE(b: ByteArray, off: Int, v: Long) {
        ByteBuffer.wrap(b, off, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(v.toInt())
    }

    private fun intToLE(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02X".format(it) }

    private fun lengthPrefixed(block: (ByteArrayOutputStream) -> Unit): ByteArray {
        val inner = ByteArrayOutputStream().also(block).toByteArray()
        return ByteArrayOutputStream(4 + inner.size).apply {
            writeIntLE(inner.size)
            write(inner)
        }.toByteArray()
    }

    private fun ByteArrayOutputStream.writeIntLE(v: Int) {
        write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
    }

    private fun ByteArrayOutputStream.writeLongLE(v: Long) {
        write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array())
    }

    private fun ByteArrayOutputStream.writeBytesLp(b: ByteArray) {
        writeIntLE(b.size)
        write(b)
    }
}

/**
 * Binary Android AXML String Pool patcher supporting both UTF-8 and UTF-16LE string pools.
 * Safely rewrites strings of any length and updates all offsets, alignment padding, and chunk sizes.
 */
internal object BinaryManifestPatcher {

    private const val CHUNK_STRING_POOL = 0x0001
    private const val CHUNK_XML = 0x0003
    private const val CHUNK_RES_MAP = 0x0180
    private const val CHUNK_START_ELEMENT = 0x0102
    private const val CHUNK_END_ELEMENT = 0x0103
    private const val ATTR_TYPE_STRING = 0x03
    private const val ANDROID_NS_URI = "http://schemas.android.com/apk/res/android"
    private const val ANDROID_ATTR_NAME_RES_ID = 0x01010003

    fun patchPackageAndLabel(
        manifestBytes: ByteArray,
        oldPackage: String,
        newPackage: String,
        oldLabel: String,
        newLabel: String
    ): ByteArray = patchPackageLabelAndPermissions(
        manifestBytes = manifestBytes,
        oldPackage = oldPackage,
        newPackage = newPackage,
        oldLabel = oldLabel,
        newLabel = newLabel,
        requiredPermissions = emptyList()
    )

    fun patchPackageLabelAndPermissions(
        manifestBytes: ByteArray,
        oldPackage: String,
        newPackage: String,
        oldLabel: String,
        newLabel: String,
        requiredPermissions: List<String>
    ): ByteArray {
        require(manifestBytes.size >= 40) { "Truncated AXML manifest" }
        val buf = ByteBuffer.wrap(manifestBytes).order(ByteOrder.LITTLE_ENDIAN)
        val xmlType = buf.short.toInt() and 0xFFFF
        val xmlHeaderSize = buf.short.toInt() and 0xFFFF
        buf.int // xmlTotalSize
        require(xmlType == CHUNK_XML) { "Invalid AXML header" }

        val poolStart = xmlHeaderSize
        buf.position(poolStart)
        val poolType = buf.short.toInt() and 0xFFFF
        val poolHeaderSize = buf.short.toInt() and 0xFFFF
        val poolChunkSize = buf.int
        require(poolType == CHUNK_STRING_POOL) { "Expected string pool chunk" }

        val stringCount = buf.int
        val styleCount = buf.int
        val origFlags = buf.int
        val flags = origFlags and 0x0001.inv() // Clear SORTED_FLAG since replaced/appended strings may alter sort order
        val stringsStart = buf.int
        val stylesStart = buf.int
        val isUtf8 = (origFlags and 0x0100) != 0

        val stringOffsets = IntArray(stringCount) { buf.int }
        val styleOffsets = IntArray(styleCount) { buf.int }
        val dataBase = poolStart + stringsStart
        val decodedStrings = MutableList(stringCount) { i ->
            val s = decodeStringAt(manifestBytes, dataBase + stringOffsets[i], isUtf8)
            when (s) {
                oldPackage -> newPackage
                oldLabel -> newLabel
                else -> s
            }
        }

        val oldStylesBytes = if (styleCount > 0 && stylesStart > 0) {
            manifestBytes.copyOfRange(poolStart + stylesStart, poolStart + poolChunkSize)
        } else ByteArray(0)

        val tailStart = poolStart + poolChunkSize
        val tailBytes = manifestBytes.copyOfRange(tailStart, manifestBytes.size)
        val patchedTailBytes = if (requiredPermissions.isNotEmpty()) {
            injectUsesPermissionChunks(
                tailBytes = tailBytes,
                strings = decodedStrings,
                requiredPermissions = requiredPermissions
            )
        } else {
            tailBytes
        }

        val newStringCount = decodedStrings.size
        val encodedOut = ByteArrayOutputStream()
        val newStringOffsets = IntArray(newStringCount)
        decodedStrings.forEachIndexed { i, str ->
            newStringOffsets[i] = encodedOut.size()
            writeEncodedString(encodedOut, str, isUtf8)
        }
        while (encodedOut.size() % 4 != 0) encodedOut.write(0)
        val newStringsBytes = encodedOut.toByteArray()

        val headerPlusOffsetsSize = 28 + (newStringCount * 4) + (styleCount * 4)
        val newStringsStart = headerPlusOffsetsSize
        val newStylesStart = if (styleCount > 0) newStringsStart + newStringsBytes.size else 0
        val newPoolChunkSize = headerPlusOffsetsSize + newStringsBytes.size + oldStylesBytes.size
        val newXmlTotalSize = xmlHeaderSize + newPoolChunkSize + patchedTailBytes.size

        val out = ByteArrayOutputStream(newXmlTotalSize)
        fun writeU16(v: Int) = out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array())
        fun writeI32(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())

        // AXML header
        writeU16(CHUNK_XML)
        writeU16(xmlHeaderSize)
        writeI32(newXmlTotalSize)
        if (xmlHeaderSize > 8) out.write(manifestBytes, 8, xmlHeaderSize - 8)

        // Rebuilt RES_STRING_POOL_TYPE
        writeU16(CHUNK_STRING_POOL)
        writeU16(poolHeaderSize)
        writeI32(newPoolChunkSize)
        writeI32(newStringCount)
        writeI32(styleCount)
        writeI32(flags)
        writeI32(newStringsStart)
        writeI32(newStylesStart)
        newStringOffsets.forEach { writeI32(it) }
        styleOffsets.forEach { writeI32(it) }
        out.write(newStringsBytes)
        out.write(oldStylesBytes)
        out.write(patchedTailBytes)
        return out.toByteArray()
    }

    /**
     * Reads all declared `<uses-permission android:name="...">` entries from a binary AXML manifest.
     */
    fun inspectManifestPermissions(manifestBytes: ByteArray): List<String> {
        val strings = readStringPool(manifestBytes) ?: return emptyList()
        val buf = ByteBuffer.wrap(manifestBytes).order(ByteOrder.LITTLE_ENDIAN)
        val xmlHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        var pos = xmlHeaderSize
        val permissions = mutableListOf<String>()
        while (pos + 8 <= manifestBytes.size) {
            val ctype = buf.getShort(pos).toInt() and 0xFFFF
            val csize = buf.getInt(pos + 4)
            if (csize < 8 || pos + csize > manifestBytes.size) break
            if (ctype == CHUNK_START_ELEMENT && csize >= 36) {
                val elNameIdx = buf.getInt(pos + 20)
                val elName = strings.getOrNull(elNameIdx)
                if (elName == "uses-permission") {
                    val attrStart = (buf.getShort(pos + 24).toInt() and 0xFFFF) + 16
                    val attrSize = buf.getShort(pos + 26).toInt() and 0xFFFF
                    val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                    for (a in 0 until attrCount) {
                        val ao = pos + attrStart + a * attrSize
                        if (ao + 20 > pos + csize) break
                        val aNameIdx = buf.getInt(ao + 4)
                        val aRawIdx = buf.getInt(ao + 8)
                        val aData = buf.getInt(ao + 16)
                        if (strings.getOrNull(aNameIdx) == "name") {
                            val perm = strings.getOrNull(if (aRawIdx >= 0) aRawIdx else aData)
                            if (!perm.isNullOrBlank()) permissions += perm
                        }
                    }
                }
            }
            pos += csize
        }
        return permissions
    }

    /**
     * Reads `(packageName, applicationLabel)` from a binary AXML manifest.
     */
    fun inspectManifestPackageAndLabel(manifestBytes: ByteArray): Pair<String?, String?> {
        val strings = readStringPool(manifestBytes) ?: return null to null
        val buf = ByteBuffer.wrap(manifestBytes).order(ByteOrder.LITTLE_ENDIAN)
        val xmlHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        var pos = xmlHeaderSize
        var pkg: String? = null
        var label: String? = null
        while (pos + 8 <= manifestBytes.size) {
            val ctype = buf.getShort(pos).toInt() and 0xFFFF
            val csize = buf.getInt(pos + 4)
            if (csize < 8 || pos + csize > manifestBytes.size) break
            if (ctype == CHUNK_START_ELEMENT && csize >= 36) {
                val elName = strings.getOrNull(buf.getInt(pos + 20))
                val attrStart = (buf.getShort(pos + 24).toInt() and 0xFFFF) + 16
                val attrSize = buf.getShort(pos + 26).toInt() and 0xFFFF
                val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                for (a in 0 until attrCount) {
                    val ao = pos + attrStart + a * attrSize
                    if (ao + 20 > pos + csize) break
                    val aName = strings.getOrNull(buf.getInt(ao + 4))
                    val aRaw = buf.getInt(ao + 8)
                    val aType = buf.get(ao + 15).toInt() and 0xFF
                    val aData = buf.getInt(ao + 16)
                    if (elName == "manifest" && aName == "package" && aType == ATTR_TYPE_STRING) {
                        pkg = strings.getOrNull(if (aRaw >= 0) aRaw else aData)
                    } else if (elName == "application" && aName == "label" && aType == ATTR_TYPE_STRING) {
                        label = strings.getOrNull(if (aRaw >= 0) aRaw else aData)
                    }
                }
            }
            pos += csize
        }
        return pkg to label
    }

    private fun readStringPool(manifestBytes: ByteArray): List<String>? {
        if (manifestBytes.size < 40) return null
        val buf = ByteBuffer.wrap(manifestBytes).order(ByteOrder.LITTLE_ENDIAN)
        if ((buf.getShort(0).toInt() and 0xFFFF) != CHUNK_XML) return null
        val poolStart = buf.getShort(2).toInt() and 0xFFFF
        if (poolStart + 28 > manifestBytes.size) return null
        if ((buf.getShort(poolStart).toInt() and 0xFFFF) != CHUNK_STRING_POOL) return null
        val sc = buf.getInt(poolStart + 8)
        val flags = buf.getInt(poolStart + 16)
        val stringsStart = buf.getInt(poolStart + 20)
        val isUtf8 = (flags and 0x0100) != 0
        val base = poolStart + stringsStart
        return List(sc) { i ->
            val off = buf.getInt(poolStart + 28 + i * 4)
            decodeStringAt(manifestBytes, base + off, isUtf8)
        }
    }

    private fun injectUsesPermissionChunks(
        tailBytes: ByteArray,
        strings: MutableList<String>,
        requiredPermissions: List<String>
    ): ByteArray {
        val buf = ByteBuffer.wrap(tailBytes).order(ByteOrder.LITTLE_ENDIAN)
        val existingPerms = HashSet<String>()
        var resIdMapCount = 0
        var nameAttrIdx = -1
        var androidNsIdx = strings.indexOf(ANDROID_NS_URI)
        var usesPermissionIdx = strings.indexOf("uses-permission")
        var insertOffset = -1
        var manifestEndOffset = -1

        var pos = 0
        while (pos + 8 <= tailBytes.size) {
            val ctype = buf.getShort(pos).toInt() and 0xFFFF
            val csize = buf.getInt(pos + 4)
            if (csize < 8 || pos + csize > tailBytes.size) break
            when (ctype) {
                CHUNK_RES_MAP -> {
                    resIdMapCount = (csize - 8) / 4
                    for (r in 0 until resIdMapCount) {
                        if (buf.getInt(pos + 8 + r * 4) == ANDROID_ATTR_NAME_RES_ID) {
                            nameAttrIdx = r
                            break
                        }
                    }
                }
                CHUNK_START_ELEMENT -> {
                    val elName = strings.getOrNull(buf.getInt(pos + 20))
                    if (elName == "uses-permission" && csize >= 36) {
                        val attrStart = (buf.getShort(pos + 24).toInt() and 0xFFFF) + 16
                        val attrSize = buf.getShort(pos + 26).toInt() and 0xFFFF
                        val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                        for (a in 0 until attrCount) {
                            val ao = pos + attrStart + a * attrSize
                            if (ao + 20 > pos + csize) break
                            val aNameIdx = buf.getInt(ao + 4)
                            val aRawIdx = buf.getInt(ao + 8)
                            val aData = buf.getInt(ao + 16)
                            if (strings.getOrNull(aNameIdx) == "name") {
                                strings.getOrNull(if (aRawIdx >= 0) aRawIdx else aData)?.let {
                                    existingPerms += it
                                }
                            }
                        }
                    } else if (elName == "application" && insertOffset < 0) {
                        insertOffset = pos
                    }
                }
                CHUNK_END_ELEMENT -> {
                    val elName = strings.getOrNull(buf.getInt(pos + 20))
                    if (elName == "manifest" && manifestEndOffset < 0) {
                        manifestEndOffset = pos
                    }
                }
            }
            pos += csize
        }

        if (nameAttrIdx < 0) {
            val fallbackNameIdx = strings.indexOf("name")
            if (fallbackNameIdx in 0 until resIdMapCount) {
                nameAttrIdx = fallbackNameIdx
            }
        }
        val effectiveInsert = if (insertOffset >= 0) insertOffset else manifestEndOffset
        if (effectiveInsert < 0 || nameAttrIdx < 0 || androidNsIdx < 0) {
            return tailBytes
        }

        val toInject = requiredPermissions
            .map { it.trim() }
            .filter { it.isNotEmpty() && it !in existingPerms }
            .distinct()
        if (toInject.isEmpty()) return tailBytes

        if (usesPermissionIdx < 0) {
            usesPermissionIdx = strings.size
            strings += "uses-permission"
        }

        val injectedOut = ByteArrayOutputStream(toInject.size * 80)
        toInject.forEach { perm ->
            var permIdx = strings.indexOf(perm)
            if (permIdx < 0) {
                permIdx = strings.size
                strings += perm
            }
            // RES_XML_START_ELEMENT_TYPE (56 bytes)
            val startBuf = ByteBuffer.allocate(56).order(ByteOrder.LITTLE_ENDIAN)
            startBuf.putShort(CHUNK_START_ELEMENT.toShort())
            startBuf.putShort(16.toShort())
            startBuf.putInt(56)
            startBuf.putInt(0) // lineNumber
            startBuf.putInt(-1) // comment
            startBuf.putInt(-1) // ns
            startBuf.putInt(usesPermissionIdx) // name
            startBuf.putShort(20.toShort()) // attrStart (relative to header end 16 -> 36)
            startBuf.putShort(20.toShort()) // attrSize
            startBuf.putShort(1.toShort()) // attrCount
            startBuf.putShort(0.toShort()) // idIndex
            startBuf.putShort(0.toShort()) // classIndex
            startBuf.putShort(0.toShort()) // styleIndex
            // Attribute: android:name="<perm>"
            startBuf.putInt(androidNsIdx)
            startBuf.putInt(nameAttrIdx)
            startBuf.putInt(permIdx) // rawValue
            startBuf.putShort(8.toShort()) // Res_value.size
            startBuf.put(0.toByte()) // res0
            startBuf.put(ATTR_TYPE_STRING.toByte()) // dataType
            startBuf.putInt(permIdx) // data
            injectedOut.write(startBuf.array())

            // RES_XML_END_ELEMENT_TYPE (24 bytes)
            val endBuf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            endBuf.putShort(CHUNK_END_ELEMENT.toShort())
            endBuf.putShort(16.toShort())
            endBuf.putInt(24)
            endBuf.putInt(0)
            endBuf.putInt(-1)
            endBuf.putInt(-1)
            endBuf.putInt(usesPermissionIdx)
            injectedOut.write(endBuf.array())
        }

        val injectedBytes = injectedOut.toByteArray()
        return ByteArrayOutputStream(tailBytes.size + injectedBytes.size).apply {
            write(tailBytes, 0, effectiveInsert)
            write(injectedBytes)
            write(tailBytes, effectiveInsert, tailBytes.size - effectiveInsert)
        }.toByteArray()
    }

    private fun decodeStringAt(bytes: ByteArray, offset: Int, isUtf8: Boolean): String {
        var pos = offset
        return if (isUtf8) {
            // Skip char length (1 or 2 bytes)
            if ((bytes[pos].toInt() and 0x80) != 0) pos += 2 else pos += 1
            val byteLen = if ((bytes[pos].toInt() and 0x80) != 0) {
                val hi = bytes[pos++].toInt() and 0x7F
                val lo = bytes[pos++].toInt() and 0xFF
                (hi shl 8) or lo
            } else {
                bytes[pos++].toInt() and 0x7F
            }
            String(bytes, pos, byteLen.coerceAtMost(bytes.size - pos), Charsets.UTF_8)
        } else {
            val lo = bytes[pos++].toInt() and 0xFF
            val hi = bytes[pos++].toInt() and 0xFF
            var len = (hi shl 8) or lo
            if ((len and 0x8000) != 0) {
                val lo2 = bytes[pos++].toInt() and 0xFF
                val hi2 = bytes[pos++].toInt() and 0xFF
                len = ((len and 0x7FFF) shl 16) or ((hi2 shl 8) or lo2)
            }
            String(bytes, pos, (len * 2).coerceAtMost(bytes.size - pos), Charsets.UTF_16LE)
        }
    }

    private fun writeEncodedString(out: ByteArrayOutputStream, str: String, isUtf8: Boolean) {
        if (isUtf8) {
            val u16Len = str.length
            val u8 = str.toByteArray(Charsets.UTF_8)
            val u8Len = u8.size
            writeUtf8Len(out, u16Len)
            writeUtf8Len(out, u8Len)
            out.write(u8)
            out.write(0)
        } else {
            val u16 = str.toByteArray(Charsets.UTF_16LE)
            val len = str.length
            if (len >= 0x8000) {
                val hi16 = ((len shr 16) and 0x7FFF) or 0x8000
                val lo16 = len and 0xFFFF
                out.write(hi16 and 0xFF); out.write((hi16 shr 8) and 0xFF)
                out.write(lo16 and 0xFF); out.write((lo16 shr 8) and 0xFF)
            } else {
                out.write(len and 0xFF); out.write((len shr 8) and 0xFF)
            }
            out.write(u16)
            out.write(0); out.write(0)
        }
    }

    private fun writeUtf8Len(out: ByteArrayOutputStream, len: Int) {
        if (len >= 0x80) {
            out.write(((len shr 8) and 0x7F) or 0x80)
            out.write(len and 0xFF)
        } else {
            out.write(len and 0x7F)
        }
    }
}

/** Minimal pure-Kotlin DER ASN.1 X.509 v3 Certificate generator for RSA-SHA256 signing. */
private object SelfSignedCertDer {
    private val OID_SHA256_WITH_RSA = intArrayOf(1, 2, 840, 113549, 1, 1, 11)
    private val OID_COMMON_NAME = intArrayOf(2, 5, 4, 3)
    private val OID_ORG = intArrayOf(2, 5, 4, 10)

    fun createX509CertDer(
        keyPair: KeyPair,
        commonName: String,
        org: String,
        validDays: Int
    ): ByteArray {
        val now = Date()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = now
            add(Calendar.DAY_OF_YEAR, validDays)
        }
        val serial = BigInteger(63, java.security.SecureRandom()).abs().max(BigInteger.ONE)

        val dn = Der.seq(
            Der.set(Der.seq(Der.oid(OID_COMMON_NAME), Der.utf8(commonName))),
            Der.set(Der.seq(Der.oid(OID_ORG), Der.utf8(org)))
        )
        val sigAlg = Der.seq(Der.oid(OID_SHA256_WITH_RSA), Der.nullTag())
        val validity = Der.seq(Der.utcTime(now), Der.utcTime(cal.time))

        val tbs = Der.seq(
            Der.explicitTag(0, Der.integer(BigInteger.valueOf(2))), // v3
            Der.integer(serial),
            sigAlg,
            dn,
            validity,
            dn,
            keyPair.public.encoded // SubjectPublicKeyInfo is already DER
        )

        val sigBytes = Signature.getInstance("SHA256withRSA").apply {
            initSign(keyPair.private)
            update(tbs)
        }.sign()

        return Der.seq(tbs, sigAlg, Der.bitString(sigBytes))
    }
}

/** Minimal pure-Kotlin DER PKCS#7 SignedData builder for Android v1 JAR signing (`AIOKEY.RSA`). */
private object Pkcs7DerBuilder {
    private val OID_DATA = intArrayOf(1, 2, 840, 113549, 1, 7, 1)
    private val OID_SIGNED_DATA = intArrayOf(1, 2, 840, 113549, 1, 7, 2)
    private val OID_SHA256 = intArrayOf(2, 16, 840, 1, 101, 3, 4, 2, 1)
    private val OID_RSA_ENCRYPTION = intArrayOf(1, 2, 840, 113549, 1, 1, 1)

    fun createSignedData(
        content: ByteArray,
        privateKey: PrivateKey,
        certificate: X509Certificate
    ): ByteArray {
        val sigBytes = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update(content)
        }.sign()

        val digestAlgId = Der.seq(Der.oid(OID_SHA256), Der.nullTag())
        val digestAlgSet = Der.set(digestAlgId)
        val encapContentInfo = Der.seq(Der.oid(OID_DATA))
        val certsExplicit = Der.explicitTag(0, certificate.encoded)

        val issuerAndSerial = Der.seq(
            certificate.issuerX500Principal.encoded,
            Der.integer(certificate.serialNumber)
        )
        val sigEncAlg = Der.seq(Der.oid(OID_RSA_ENCRYPTION), Der.nullTag())
        val signerInfo = Der.seq(
            Der.integer(BigInteger.ONE),
            issuerAndSerial,
            digestAlgId,
            sigEncAlg,
            Der.octetString(sigBytes)
        )
        val signerInfos = Der.set(signerInfo)

        val signedData = Der.seq(
            Der.integer(BigInteger.ONE),
            digestAlgSet,
            encapContentInfo,
            certsExplicit,
            signerInfos
        )
        return Der.seq(
            Der.oid(OID_SIGNED_DATA),
            Der.explicitTag(0, signedData)
        )
    }
}

private object Der {
    fun seq(vararg items: ByteArray): ByteArray = tag(0x30, concat(items))
    fun set(vararg items: ByteArray): ByteArray = tag(0x31, concat(items))
    fun explicitTag(num: Int, inner: ByteArray): ByteArray = tag(0xA0 or num, inner)
    fun nullTag(): ByteArray = byteArrayOf(0x05, 0x00)
    fun integer(v: BigInteger): ByteArray = tag(0x02, v.toByteArray())
    fun octetString(b: ByteArray): ByteArray = tag(0x04, b)
    fun utf8(s: String): ByteArray = tag(0x0C, s.toByteArray(Charsets.UTF_8))
    fun bitString(b: ByteArray): ByteArray = tag(0x03, byteArrayOf(0) + b)

    fun utcTime(date: Date): ByteArray {
        val fmt = java.text.SimpleDateFormat("yyMMddHHmmss'Z'", java.util.Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return tag(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    fun oid(arcs: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val stack = IntArray(8)
            var sp = 0
            stack[sp++] = v and 0x7F
            v = v ushr 7
            while (v > 0) {
                stack[sp++] = (v and 0x7F) or 0x80
                v = v ushr 7
            }
            for (k in sp - 1 downTo 0) out.write(stack[k])
        }
        return tag(0x06, out.toByteArray())
    }

    private fun tag(tagByte: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tagByte)
        val len = content.size
        when {
            len < 128 -> out.write(len)
            len < 256 -> { out.write(0x81); out.write(len) }
            len < 65536 -> { out.write(0x82); out.write(len shr 8); out.write(len and 0xFF) }
            else -> {
                out.write(0x83)
                out.write(len shr 16); out.write((len shr 8) and 0xFF); out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun concat(items: Array<out ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return out.toByteArray()
    }
}
