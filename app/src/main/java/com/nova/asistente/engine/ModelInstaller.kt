package com.nova.asistente.engine

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Instala el modelo local GGUF incluido en assets/model.gguf (si está presente)
 * en el almacenamiento privado de la app para abrirlo con mmap en llama.cpp.
 */
object ModelInstaller {
    const val ASSET = "model.gguf"
    const val FILE_NAME = "gemma-3-1b-it-Q4_K_M.gguf"

    interface Progress {
        fun onProgress(pct: Int, done: Long, total: Long)
        fun onReady(path: String)
        fun onError(message: String)
    }

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    var lastPercent: Int = -1
        private set

    @Volatile
    var lastError: String = ""
        private set

    fun bundledSize(context: Context): Long {
        try {
            context.assets.openFd(ASSET).use { return it.length }
        } catch (_: Throwable) {
        }
        return try {
            context.assets.open(ASSET).use { it.available().toLong() }
        } catch (_: Throwable) {
            -1L
        }
    }

    fun isBundled(context: Context): Boolean {
        return try {
            context.assets.open(ASSET).use { true }
        } catch (_: Throwable) {
            false
        }
    }

    fun targetFile(context: Context): File = File(context.filesDir, FILE_NAME)

    fun isReady(context: Context): Boolean {
        val f = targetFile(context)
        if (!f.isFile || f.length() < 1024L) return false
        val expected = bundledSize(context)
        return expected <= 0L || f.length() == expected
    }

    fun readyPath(context: Context): String =
        if (isReady(context)) targetFile(context).absolutePath else ""

    @Synchronized
    fun ensure(appContext: Context, cb: Progress?) {
        if (!isBundled(appContext)) {
            cb?.onError("no-bundled")
            return
        }
        if (isReady(appContext)) {
            cb?.onReady(targetFile(appContext).absolutePath)
            return
        }
        if (isRunning) return
        isRunning = true
        lastPercent = 0
        lastError = ""
        Thread({
            val dst = targetFile(appContext)
            val tmp = File(dst.path + ".part")
            try {
                val expected = bundledSize(appContext)
                tmp.delete()
                var done = 0L
                var lastReported = -1
                val buf = ByteArray(1024 * 1024)
                appContext.assets.open(ASSET).use { input ->
                    FileOutputStream(tmp).use { output ->
                        var n = input.read(buf)
                        while (n > 0) {
                            output.write(buf, 0, n)
                            done += n
                            if (expected > 0) {
                                val pct = (done * 100 / expected).toInt()
                                if (pct != lastReported) {
                                    lastReported = pct
                                    lastPercent = pct
                                    cb?.onProgress(pct, done, expected)
                                }
                            } else {
                                cb?.onProgress(-1, done, -1)
                            }
                            n = input.read(buf)
                        }
                        output.flush()
                    }
                }
                if (dst.exists()) dst.delete()
                if (!tmp.renameTo(dst)) throw IOException("No se pudo renombrar ${tmp.name}")
                if (!isReady(appContext)) throw IOException("Copia incompleta")
                lastPercent = 100
                cb?.onReady(dst.absolutePath)
            } catch (t: Throwable) {
                lastError = t.message ?: "error"
                runCatching { tmp.delete() }
                lastPercent = -1
                cb?.onError(lastError)
            } finally {
                isRunning = false
            }
        }, "vexia-model-install").start()
    }
}
