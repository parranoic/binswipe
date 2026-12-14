package com.speedycleaner.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

private const val REPOSITORY = "https://github.com/parranoic/binswipe"
private const val RELEASE_API = "https://api.github.com/repos/parranoic/binswipe/releases/latest"
private val stableVersion = Regex("v?([0-9]+)\\.([0-9]+)\\.([0-9]+)")

internal sealed interface UpdateCheck {
    data object Checking : UpdateCheck
    data object UpToDate : UpdateCheck
    data object Unavailable : UpdateCheck
    data class Available(val version: String, val url: String, val hasApk: Boolean) : UpdateCheck
}

private fun versionParts(version: String): List<Int>? {
    val parts = stableVersion.matchEntire(version)?.groupValues?.drop(1) ?: return null
    return parts.map { it.toIntOrNull() ?: return null }
}

internal fun compareStableVersions(left: String, right: String): Int? {
    val a = versionParts(left) ?: return null
    val b = versionParts(right) ?: return null
    for (index in a.indices) {
        val comparison = a[index].compareTo(b[index])
        if (comparison != 0) return comparison
    }
    return 0
}

internal fun releaseUpdate(json: JSONObject, installed: String): UpdateCheck {
    val tag = json.optString("tag_name")
    if (json.optBoolean("draft") || json.optBoolean("prerelease")) return UpdateCheck.Unavailable
    val comparison = compareStableVersions(tag, installed) ?: return UpdateCheck.Unavailable
    if (comparison <= 0) return UpdateCheck.UpToDate

    val version = tag.removePrefix("v")
    val filename = "BinSwipe-v$version.apk"
    val assets = json.optJSONArray("assets")
    val hasApk = (0 until (assets?.length() ?: 0)).any { index ->
        val asset = assets?.optJSONObject(index)
        asset?.optString("name") == filename && asset.optString("state") == "uploaded"
    }
    val link = if (hasApk) "$REPOSITORY/releases/download/$tag/$filename" else "$REPOSITORY/releases/tag/$tag"
    return UpdateCheck.Available(version, link, hasApk)
}

private fun githubConnection(address: String) = (URL(address).openConnection() as HttpURLConnection).apply {
    instanceFollowRedirects = false
    connectTimeout = 6_000
    readTimeout = 8_000
    setRequestProperty("User-Agent", "BinSwipe")
}

private fun apiUpdate(): UpdateCheck {
    val connection = githubConnection(RELEASE_API)
    try {
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        if (connection.responseCode != HttpURLConnection.HTTP_OK) return UpdateCheck.Unavailable
        val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val result = StringBuilder()
            val block = CharArray(4096)
            while (true) {
                val count = reader.read(block)
                if (count < 0) break
                if (result.length + count > 512_000) throw IOException("Release metadata is too large")
                result.append(block, 0, count)
            }
            result.toString()
        }
        return releaseUpdate(JSONObject(response), BuildConfig.VERSION_NAME)
    } catch (_: IOException) {
        return UpdateCheck.Unavailable
    } catch (_: org.json.JSONException) {
        return UpdateCheck.Unavailable
    } finally {
        connection.disconnect()
    }
}

internal fun releaseTagFromRedirect(location: String): String? {
    val origin = URI(REPOSITORY)
    val redirected = try {
        origin.resolve(location)
    } catch (_: IllegalArgumentException) {
        return null
    }
    val prefix = "${origin.path}/releases/tag/"
    if (redirected.scheme != "https" || redirected.authority != origin.authority ||
        redirected.rawQuery != null || redirected.rawFragment != null ||
        redirected.rawPath?.startsWith(prefix) != true) return null
    return redirected.rawPath.removePrefix(prefix).takeIf(stableVersion::matches)
}

private fun releasePageUpdate(): UpdateCheck {
    val connection = githubConnection("$REPOSITORY/releases/latest")
    try {
        if (connection.responseCode !in 300..399) return UpdateCheck.Unavailable
        val location = connection.getHeaderField("Location") ?: return UpdateCheck.Unavailable
        val tag = releaseTagFromRedirect(location) ?: return UpdateCheck.Unavailable
        return releaseUpdate(JSONObject().put("tag_name", tag), BuildConfig.VERSION_NAME)
    } catch (_: IOException) {
        return UpdateCheck.Unavailable
    } finally {
        connection.disconnect()
    }
}

internal suspend fun checkRelease(): UpdateCheck = withContext(Dispatchers.IO) {
    val result = apiUpdate()
    if (result == UpdateCheck.Unavailable) releasePageUpdate() else result
}

@Composable
internal fun UpdateSheet(model: CleanerModel, close: () -> Unit) {
    val context = LocalContext.current
    var browserError by remember { mutableStateOf(false) }
    fun openRelease(url: String) {
        browserError = try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            false
        } catch (_: ActivityNotFoundException) {
            true
        }
    }
    Sheet("ABOUT", "Check for updates", close) {
        Label("Installed version ${BuildConfig.VERSION_NAME}", 12, colors.secondary)
        when (val result = model.updateCheck) {
            UpdateCheck.Checking -> Label("Checking GitHub…", 13)
            UpdateCheck.UpToDate -> Label("BinSwipe is up to date.", 13, weight = 700)
            UpdateCheck.Unavailable -> {
                Label("Couldn’t check GitHub. Try again when you’re online.", 13)
                Action("Try again", action = model::checkUpdates)
                Action("Open GitHub releases", glyph = Glyph.NEXT) { openRelease("$REPOSITORY/releases") }
            }
            is UpdateCheck.Available -> {
                Label("Version ${result.version} is available.", 13, weight = 700)
                Label("Your browser opens the download. Android asks before installing an update.", 12, colors.secondary)
                Action(if (result.hasApk) "Download update" else "View GitHub release", glyph = Glyph.NEXT) {
                    openRelease(result.url)
                }
            }
        }
        if (browserError) Label("No browser is available to open the release.", 12, colors.secondary)
    }
}
