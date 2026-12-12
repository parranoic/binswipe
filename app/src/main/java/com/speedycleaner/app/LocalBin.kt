package com.speedycleaner.app

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.system.Os
import android.system.OsConstants
import java.security.DigestInputStream
import java.security.MessageDigest
import java.io.FileInputStream
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

internal data class Recovery(
    val original: File, val stored: File, val record: File, val mediaKey: String?,
    val size: Long, val device: Long, val inode: Long, val modified: Long
) {
    val deletionId get() = "${record.path}|$device|$inode|$size|$modified"
}

/** Every entry owns a unique directory. Its record is durable before the original is moved. */
internal class LocalBin(private val context: Context) {
    private fun roots() = (listOf(Environment.getExternalStorageDirectory()) +
        context.externalMediaDirs.mapNotNull { dir ->
            dir?.absolutePath?.substringBefore("/Android/", "")?.takeIf(String::isNotEmpty)?.let(::File)
        }).mapNotNull { runCatching { it.canonicalFile }.getOrNull() }.distinct()

    private fun bin(root: File) = File(root, ".SpeedyCleanerRecycleBin")

    fun entries(): List<Recovery> = roots().flatMap { root ->
        bin(root).listFiles().orEmpty().mapNotNull { dir ->
            runCatching {
                require(dir.canonicalFile == dir && bin(root).canonicalFile == bin(root))
                val record = File(dir, "recovery.json")
                require(record.canonicalFile == record)
                val index = JSONObject(record.readText())
                val original = File(index.getString("original")).canonicalFile
                require(original.path.startsWith(root.path + File.separator))
                val stored = File(dir, "media/${original.name}")
                require(stored.isFile && stored.canonicalFile == stored)
                val stat = Os.lstat(stored.path)
                Recovery(original, stored, record, index.optString("mediaKey").takeIf(String::isNotEmpty),
                    stat.st_size, stat.st_dev, stat.st_ino, stat.st_mtime)
            }.getOrNull()
        }
    }

    fun move(media: Media): Boolean = runCatching {
        check(Build.VERSION.SDK_INT < 30)
        val original = File(requireNotNull(media.legacyPath)).canonicalFile
        val root = roots().first { original.path.startsWith(it.path + File.separator) }
        check(original.isFile && original.length() == media.size && original.name == media.name)
        val directory = bin(root)
        check(directory.isDirectory || directory.mkdir())
        check(directory.canonicalFile == directory)
        val destination = File(directory, UUID.randomUUID().toString())
        check(destination.mkdir())
        val content = File(destination, "media")
        check(content.mkdir())

        val stored = File(content, original.name)
        val record = File(destination, "recovery.json")
        FileOutputStream(record).use {
            it.write(JSONObject().put("original", original.path).put("mediaKey", media.key).toString().toByteArray())
            it.fd.sync()
        }
        check(Os.stat(original.path).st_dev == Os.stat(content.path).st_dev)
        Os.rename(original.path, stored.path)
        runCatching { MediaScannerConnection.scanFile(context, arrayOf(original.path), null, null) }
        true
    }.getOrDefault(false)

    fun restore(entry: Recovery): Boolean = runCatching {
        check(entry.stored.isFile && entry.stored.canonicalFile == entry.stored)
        check(entry.original.canonicalFile == entry.original && entry.original.parentFile?.isDirectory == true)
        // Both hard links and the copy fallback reserve the original name without replacing a file.
        val stored = Os.stat(entry.stored.path)
        val original = runCatching { Os.lstat(entry.original.path) }.getOrNull()
        if (original != null) {
            check(original.st_ino == stored.st_ino && original.st_dev == stored.st_dev)
        } else if (runCatching { Os.link(entry.stored.path, entry.original.path) }.isFailure) {
            copyBack(entry)
        }
        check(entry.stored.delete())
        runCatching {
            entry.record.delete()
            entry.stored.parentFile?.delete()
            entry.record.parentFile?.delete()
            MediaScannerConnection.scanFile(context, arrayOf(entry.original.path), null, null)
        }
        true
    }.getOrDefault(false)

    fun permanentlyDelete(entry: Recovery): Boolean = runCatching {
        check(Build.VERSION.SDK_INT < 30)
        val current = Os.lstat(entry.stored.path)
        check(entry.stored.canonicalFile == entry.stored && entry.record.canonicalFile == entry.record)
        check(entry.stored.isFile && entry.record.isFile)
        check(entry.stored.parentFile?.parentFile == entry.record.parentFile)
        check(roots().any { bin(it) == entry.record.parentFile?.parentFile })
        check(entry.device == current.st_dev && entry.inode == current.st_ino &&
            entry.size == current.st_size && entry.modified == current.st_mtime)
        check(entry.stored.delete())
        runCatching {
            entry.record.delete()
            entry.stored.parentFile?.delete()
            entry.record.parentFile?.delete()
        }
        true
    }.getOrDefault(false)

    private fun copyBack(entry: Recovery) {
        val digest = MessageDigest.getInstance("SHA-256")
        val descriptor = Os.open(entry.original.path,
            OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_EXCL or OsConstants.O_NOFOLLOW, 0x180)
        val file = try {
            val identity = Os.fstat(descriptor)
            FileOutputStream(descriptor).use { output ->
                DigestInputStream(FileInputStream(entry.stored), digest).use { source -> source.copyTo(output) }
                output.flush()
                descriptor.sync()
            }
            identity
        } finally {
            if (descriptor.valid()) Os.close(descriptor)
        }
        val expected = digest.digest()
        DigestInputStream(FileInputStream(entry.original), digest).use {
            val buffer = ByteArray(64 * 1024)
            while (it.read(buffer) != -1) Unit
        }
        val restored = Os.lstat(entry.original.path)
        check(restored.st_dev == file.st_dev && restored.st_ino == file.st_ino && digest.digest().contentEquals(expected))
        entry.original.setLastModified(entry.stored.lastModified())
        // An interrupted copy leaves the recovery file intact.
    }
}
