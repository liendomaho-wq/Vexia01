package com.nova.asistente.core

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.Settings
import java.io.File

/**
 * Limpiador real del dispositivo (cumple con Scoped Storage y políticas de Android):
 * - Escanea y elimina caché interna, externa y codeCache de la app.
 * - Detecta y elimina archivos temporales/residuales (.tmp, .log, .bak, .chk, thumbs.db)
 *   y carpetas vacías dentro de directorios accesibles sin tocar fotos ni documentos personales.
 * - Abre el gestor de almacenamiento del sistema para limpiar cachés protegidas de otras apps.
 */
object DeviceCleaner {
    data class ScanReport(
        val junkBytes: Long,
        val cacheBytes: Long,
        val tempFileCount: Int,
        val emptyFolderCount: Int
    ) {
        val totalMb: Double get() = junkBytes / (1024.0 * 1024.0)
        val cacheMb: Double get() = cacheBytes / (1024.0 * 1024.0)
    }

    data class CleanReport(
        val freedBytes: Long,
        val filesDeleted: Int,
        val foldersDeleted: Int
    ) {
        val freedMb: Double get() = freedBytes / (1024.0 * 1024.0)
    }

    private val JUNK_EXTENSIONS = setOf("tmp", "temp", "log", "bak", "chk", "old", "dmp")
    private val JUNK_NAMES = setOf("thumbs.db", ".ds_store", "desktop.ini")
    private val PROTECTED_DIR_NAMES = setOf("dcim", "pictures", "music", "movies", "documents", "podcasts", "ringtones", "alarms", "notifications")

    fun scan(ctx: Context): ScanReport {
        var cacheBytes = 0L
        var tempBytes = 0L
        var tempFiles = 0
        var emptyDirs = 0

        cacheRoots(ctx).forEach { root ->
            if (root.exists()) {
                val stats = measureDir(root, onlyJunk = false, depth = 0, maxDepth = 5)
                cacheBytes += stats.bytes
                tempFiles += stats.files
                emptyDirs += stats.emptyDirs
            }
        }

        residualRoots(ctx).forEach { root ->
            if (root.exists()) {
                val stats = measureDir(root, onlyJunk = true, depth = 0, maxDepth = 4)
                tempBytes += stats.bytes
                tempFiles += stats.files
                emptyDirs += stats.emptyDirs
            }
        }

        return ScanReport(
            junkBytes = cacheBytes + tempBytes,
            cacheBytes = cacheBytes,
            tempFileCount = tempFiles,
            emptyFolderCount = emptyDirs
        )
    }

    fun clean(ctx: Context): CleanReport {
        var freed = 0L
        var filesDeleted = 0
        var foldersDeleted = 0

        cacheRoots(ctx).forEach { root ->
            if (root.exists()) {
                val res = deleteInDir(root, deleteAllFiles = true, keepRoot = true, depth = 0, maxDepth = 5)
                freed += res.freed
                filesDeleted += res.files
                foldersDeleted += res.dirs
            }
        }

        residualRoots(ctx).forEach { root ->
            if (root.exists()) {
                val res = deleteInDir(root, deleteAllFiles = false, keepRoot = true, depth = 0, maxDepth = 4)
                freed += res.freed
                filesDeleted += res.files
                foldersDeleted += res.dirs
            }
        }

        return CleanReport(
            freedBytes = freed,
            filesDeleted = filesDeleted,
            foldersDeleted = foldersDeleted
        )
    }

    fun openSystemStorageSettings(ctx: Context): Boolean {
        return runCatching {
            val i = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            true
        }.getOrDefault(false)
    }

    private fun cacheRoots(ctx: Context): List<File> = buildList {
        add(ctx.cacheDir)
        ctx.codeCacheDir?.let { add(it) }
        ctx.externalCacheDir?.let { add(it) }
        ctx.externalCacheDirs?.filterNotNull()?.forEach { add(it) }
    }.distinctBy { it.absolutePath }

    private fun residualRoots(ctx: Context): List<File> = buildList {
        ctx.getExternalFilesDir(null)?.let { add(it) }
        runCatching {
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (downloads != null && downloads.exists() && downloads.canRead()) add(downloads)
        }
        runCatching {
            val ext = Environment.getExternalStorageDirectory()
            if (ext != null && ext.exists() && ext.canRead()) {
                listOf("Temp", "tmp", "cache", "Lost.dir").forEach { name ->
                    val candidate = File(ext, name)
                    if (candidate.exists() && candidate.isDirectory) add(candidate)
                }
            }
        }
    }.distinctBy { it.absolutePath }

    private fun isJunkFile(file: File): Boolean {
        val name = file.name.lowercase()
        if (name in JUNK_NAMES) return true
        val ext = file.extension.lowercase()
        if (ext in JUNK_EXTENSIONS) return true
        if (name.startsWith("vexia_neural_") && file.lastModified() < System.currentTimeMillis() - 60_000L) return true
        if (name.startsWith("._")) return true
        return false
    }

    private data class Measure(var bytes: Long = 0L, var files: Int = 0, var emptyDirs: Int = 0)
    private data class DeleteRes(var freed: Long = 0L, var files: Int = 0, var dirs: Int = 0)

    private fun measureDir(dir: File, onlyJunk: Boolean, depth: Int, maxDepth: Int): Measure {
        val m = Measure()
        if (depth > maxDepth) return m
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return m
        if (children.isEmpty() && depth > 0) {
            m.emptyDirs++
            return m
        }
        for (c in children) {
            if (c.isDirectory) {
                if (onlyJunk && c.name.lowercase() in PROTECTED_DIR_NAMES) continue
                val sub = measureDir(c, onlyJunk, depth + 1, maxDepth)
                m.bytes += sub.bytes
                m.files += sub.files
                m.emptyDirs += sub.emptyDirs
            } else if (c.isFile) {
                if (!onlyJunk || isJunkFile(c)) {
                    m.bytes += c.length()
                    m.files++
                }
            }
        }
        return m
    }

    private fun deleteInDir(
        dir: File,
        deleteAllFiles: Boolean,
        keepRoot: Boolean,
        depth: Int,
        maxDepth: Int
    ): DeleteRes {
        val r = DeleteRes()
        if (depth > maxDepth) return r
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return r
        for (c in children) {
            if (c.isDirectory) {
                if (!deleteAllFiles && c.name.lowercase() in PROTECTED_DIR_NAMES) continue
                val sub = deleteInDir(c, deleteAllFiles, keepRoot = false, depth + 1, maxDepth)
                r.freed += sub.freed
                r.files += sub.files
                r.dirs += sub.dirs
            } else if (c.isFile) {
                if (deleteAllFiles || isJunkFile(c)) {
                    val size = c.length()
                    if (runCatching { c.delete() }.getOrDefault(false)) {
                        r.freed += size
                        r.files++
                    }
                }
            }
        }
        if (!keepRoot) {
            val remaining = runCatching { dir.listFiles() }.getOrNull()
            if (remaining != null && remaining.isEmpty()) {
                if (runCatching { dir.delete() }.getOrDefault(false)) {
                    r.dirs++
                }
            }
        }
        return r
    }
}
