package com.example.core

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale

private const val TAG = "SafeBuildManager"

object SafeBuildManager {
    const val CHUNK_SIZE_BYTES = 25 * 1024 * 1024 // 25 MB chunks to stay well under GitHub limits

    fun packageAndSplitSafeBuild(
        context: Context,
        sourceApkFile: File,
        versionName: String = "1.1",
        versionCode: Int = 2
    ): Result<List<File>> {
        if (!sourceApkFile.exists()) {
            return Result.failure(IllegalArgumentException("Source APK not found at ${sourceApkFile.absolutePath}"))
        }

        return try {
            val rootDir = sourceApkFile.absoluteFile.parentFile?.parentFile?.parentFile?.parentFile ?: File(".")
            val safeDir = File(rootDir, "safe_builds").apply { mkdirs() }

            val targetName = "AIO-Mobile-v$versionName-debug.APK.txt"
            val targetFile = File(safeDir, targetName)
            sourceApkFile.copyTo(targetFile, overwrite = true)

            // Compute SHA-256
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(targetFile).use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val fileSizeMb = targetFile.length() / (1024.0 * 1024.0)

            // Split into part files if larger than CHUNK_SIZE_BYTES (or always provide part template for GitHub)
            val chunkFiles = mutableListOf<File>()
            FileInputStream(targetFile).use { input ->
                var partIndex = 1
                val buffer = ByteArray(CHUNK_SIZE_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    val partFile = File(safeDir, "$targetName.part$partIndex")
                    FileOutputStream(partFile).use { output ->
                        output.write(buffer, 0, read)
                    }
                    chunkFiles.add(partFile)
                    partIndex++
                }
            }

            // Write BUILD_INFO.txt
            File(safeDir, "BUILD_INFO.txt").writeText(
                """
                SHA-256: $sha256
                File: safe_builds/$targetName
                Size: %.2f MB (%d bytes)
                Version: v$versionName (code $versionCode)
                Date: ${LocalDate.now()}
                Split Parts: ${chunkFiles.size} chunks (max 25MB each for GitHub push limit)
                """.trimIndent()
            )

            // Write reassembly script
            File(safeDir, "reassemble_apk.sh").writeText(
                """
                #!/usr/bin/env bash
                # Reassemble split APK parts for AIO Mobile v$versionName
                cat $targetName.part* > $targetName
                echo "Reassembled $targetName successfully."
                """.trimIndent()
            )

            Log.d(TAG, "Successfully packaged and split safe build into ${chunkFiles.size} parts.")
            Result.success(chunkFiles)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to package safe build", e)
            Result.failure(e)
        }
    }
}
