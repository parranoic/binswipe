package com.speedycleaner.app

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.text.format.Formatter
import java.io.File
import java.text.DateFormat
import java.util.Date

internal data class Media(
    val key: String, val uri: Uri, val name: String, val folder: String, val album: String,
    val volume: String, val size: Long, val added: Long, val date: Long,
    val width: Int, val height: Int, val duration: Long, val video: Boolean,
    val favorite: Boolean, val legacyPath: String?
) {
    val dimensions get() = if (width > 0 && height > 0) "$width × $height" else "Unknown dimensions"
    val dateLabel get() = if (date > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        .format(Date(date)) else "Unknown date"
}

internal data class Album(val id: String, val title: String, val items: List<Media>) {
    val size = items.sumOf(Media::size)
}

internal data class Library(val albums: List<Album>, val all: List<Media>, val total: Long, val free: Long) {
    val byKey = all.associateBy(Media::key)
}

internal const val ALL = "*"
internal val types = listOf("Photos & videos", "Photos only", "Videos only")
internal val sorts = listOf("Newest first", "Oldest first", "Largest files first", "Random order")
internal val dates = listOf("Any time", "Last 7 days", "Last 30 days", "Last year")
internal fun bytes(context: Context, size: Long): String = Formatter.formatShortFileSize(context, size)
internal fun timeLabel(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

internal fun readLibrary(context: Context, photos: Boolean, videos: Boolean): Library {
    val media = buildList {
        val volumes = if (Build.VERSION.SDK_INT >= 29) MediaStore.getExternalVolumeNames(context) else setOf("external")
        for (volume in volumes) {
            if (photos) addAll(readMedia(context.contentResolver, volume, false))
            if (videos) addAll(readMedia(context.contentResolver, volume, true))
        }
    }.sortedWith(compareByDescending<Media> { it.date }.thenBy { it.key })
    val albums = media.groupBy(Media::album).map { (id, items) -> Album(id, items.first().folder, items) }
        .sortedWith(compareBy<Album> { !it.title.equals("Camera", true) }.thenBy { it.title.lowercase() })
    val storage = StatFs(Environment.getExternalStorageDirectory().path)
    return Library(albums, media, storage.totalBytes, storage.availableBytes)
}

private fun readMedia(resolver: ContentResolver, volume: String, video: Boolean): List<Media> {
    val collection = if (video) MediaStore.Video.Media.getContentUri(volume) else MediaStore.Images.Media.getContentUri(volume)
    val columns = buildList {
        addAll(listOf("_id", "_display_name", "_size", "date_added", "datetaken", "bucket_id", "bucket_display_name", "width", "height"))
        if (Build.VERSION.SDK_INT >= 30) addAll(listOf("is_favorite", "generation_added", "relative_path"))
        if (Build.VERSION.SDK_INT < 30) add("_data")
        if (video) add("duration") else add("orientation")
    }
    return buildList {
        resolver.query(collection, columns.toTypedArray(), null, null, null)?.use { cursor ->
            fun str(column: String) = cursor.getColumnIndex(column).let { if (it >= 0) cursor.getString(it) else null }
            fun number(column: String) = cursor.getColumnIndex(column).let { if (it >= 0) cursor.getLong(it) else 0L }
            while (cursor.moveToNext()) {
                val uri = ContentUris.withAppendedId(collection, number("_id"))
                val name = str("_display_name") ?: uri.lastPathSegment.orEmpty()
                val path = str("_data")
                val folderPath = str("relative_path")?.trimEnd('/') ?: path?.let { File(it).parent }
                val folder = str("bucket_display_name") ?: folderPath?.substringAfterLast('/') ?: "Media"
                val added = number("date_added")
                val generation = number("generation_added")
                val identity = "$uri|$added|$generation"
                val rotated = number("orientation") % 180 != 0L
                add(Media(identity, uri, name, folder, "$volume/${folderPath ?: str("bucket_id") ?: folder}", volume,
                    number("_size").coerceAtLeast(0), added, number("datetaken").takeIf { it > 0 } ?: added * 1000,
                    number(if (rotated) "height" else "width").toInt(), number(if (rotated) "width" else "height").toInt(),
                    number("duration"), video, number("is_favorite") == 1L, path))
            }
        }
    }
}

internal fun isTrashed(resolver: ContentResolver, key: String): Boolean {
    if (Build.VERSION.SDK_INT < 30) return false
    val uri = Uri.parse(key.substringBefore('|'))
    val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
    return runCatching {
        resolver.query(uri, arrayOf("is_trashed", "date_added", "generation_added"), args, null)?.use {
            it.moveToFirst() && it.getInt(0) == 1 && "$uri|${it.getLong(1)}|${it.getLong(2)}" == key
        } == true
    }.getOrDefault(false)
}

internal fun matchesMedia(resolver: ContentResolver, media: Media): Boolean = runCatching {
    val modern = Build.VERSION.SDK_INT >= 30
    val projection = if (modern) arrayOf("date_added", "generation_added", "_display_name", "_size")
        else arrayOf("date_added", "_data", "_display_name", "_size")
    resolver.query(media.uri, projection, null, null, null)?.use {
        if (!it.moveToFirst() || it.getLong(0) != media.added ||
            it.getString(2) != media.name || it.getLong(3) != media.size) false
        else if (modern) "${media.uri}|${it.getLong(0)}|${it.getLong(1)}" == media.key
        else it.getString(1) == media.legacyPath
    } == true
}.getOrDefault(false)
