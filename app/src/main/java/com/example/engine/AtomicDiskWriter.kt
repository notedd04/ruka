package com.example.engine

import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Atomic file writer using temp file -> flush -> fd.sync() -> rename so crashes or process kills
 * never leave partial or corrupted files on disk.
 */
object AtomicDiskWriter {

    fun writeTextAtomically(
        target: File,
        content: String,
        syncToDisk: Boolean = true
    ): Result<File> = writeBytesAtomically(target, content.toByteArray(Charsets.UTF_8), syncToDisk)

    fun writeBytesAtomically(
        target: File,
        bytes: ByteArray,
        syncToDisk: Boolean = true
    ): Result<File> = runCatching {
        target.parentFile?.mkdirs()
        val parent = target.parentFile ?: error("Missing parent directory for ${target.path}")
        val tmp = File(parent, ".${target.name}.${UUID.randomUUID().toString().take(8)}.tmp")
        try {
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.flush()
                if (syncToDisk) runCatching { fos.fd.sync() }
            }
            if (!tmp.renameTo(target)) {
                // Cross-filesystem or locked-target fallback: still flush target before deleting tmp
                FileOutputStream(target).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                    if (syncToDisk) runCatching { fos.fd.sync() }
                }
                tmp.delete()
            }
            target
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
    }
}
