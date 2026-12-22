package com.ghostmikz.ghostly.data

import androidx.core.util.AtomicFile
import java.io.File
import java.util.concurrent.Executors

/**
 * The app's small JSON files, written atomically (a power cut leaves the old file, never half of a
 * new one) and on one background thread, so writes keep their order.
 */
internal object SafeFiles {
    private val writer =
        Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "ghostly-files").apply { isDaemon = true } }

    /**
     * Null when the file doesn't exist yet. An unreadable file is set aside first, since the next write
     * replaces it.
     */
    fun read(file: File): String? {
        val atomic = AtomicFile(file)
        if (!file.exists() && !File(file.path + ".new").exists()) return null
        return runCatching { String(atomic.readFully()) }
            .onFailure { setAside(file) }
            .getOrNull()
    }

    /** [text] is taken now, so later changes can't leak into it. */
    fun write(file: File, text: String) {
        writer.execute {
            val atomic = AtomicFile(file)
            val out = runCatching { atomic.startWrite() }.getOrNull() ?: return@execute
            try {
                out.write(text.toByteArray())
                atomic.finishWrite(out)
            } catch (e: Exception) {
                atomic.failWrite(out)
            }
        }
    }

    /** Keeps an unreadable file from being overwritten, so its contents can still be recovered by hand. */
    fun setAside(file: File) {
        runCatching { file.copyTo(File(file.path + ".unreadable"), overwrite = true) }
    }
}
