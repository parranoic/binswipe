package com.speedycleaner.app

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal enum class Screen { HOME, CLEAN, REVIEW, SETTINGS, COMPLETE, BIN }
internal enum class Decision { KEEP, MARK, SKIP }
internal data class Mark(val key: String, val name: String, val size: Long, val media: Media?)
internal data class Change(val key: String, val before: Decision?, val after: Decision, val mark: Mark?)
internal data class Access(val photos: Boolean, val videos: Boolean, val limited: Boolean) {
    val allowed get() = photos || videos || limited
}

internal class CleanerModel(app: Application) : AndroidViewModel(app) {
    private val preferences = app.getSharedPreferences("speedy", 0)
    private val resolver = app.contentResolver
    private val bin = LocalBin(app)
    val settings = mutableStateMapOf<String, Boolean>()
    val decisions = mutableStateMapOf<String, Decision>()
    private val marks = mutableStateMapOf<String, Mark>()
    private val systemBin = mutableStateMapOf<String, Mark>()
    private val history = mutableStateListOf<Change>()
    private val visited = mutableStateMapOf<String, Boolean>()
    private val cursors = mutableStateMapOf<String, String>()
    var library by mutableStateOf<Library?>(null)
        private set
    var access by mutableStateOf(Access(false, false, false))
        private set
    var loadError by mutableStateOf(false)
        private set
    var folder by mutableStateOf(ALL)
        private set
    var screen by mutableStateOf(Screen.HOME)
    private var reviewOrigin = Screen.HOME
    var type by mutableStateOf(types[0]); private set
    var sort by mutableStateOf(sorts[0]); private set
    var dateRange by mutableStateOf(dates[0]); private set
    private var since by mutableLongStateOf(0L)
    var theme by mutableStateOf("Dark"); private set
    var grid by mutableStateOf(true); private set
    var notice by mutableStateOf("")
    var noticeVersion by mutableIntStateOf(0)
        private set
    var inFlight by mutableStateOf<List<String>>(emptyList())
        private set
    var systemRecoveries by mutableStateOf(emptyList<Mark>())
        private set
    var noticeAccepted by mutableStateOf(preferences.getBoolean("media_loss_notice_accepted", false))
        private set
    private var binJob: Job? = null
    var busy by mutableStateOf(false)
        private set
    var recoveries by mutableStateOf(emptyList<Recovery>())
        private set
    private var refreshJob: Job? = null
    private var pendingKeys: Set<String> = emptySet()

    val folderName get() = if (folder == ALL) "All media" else library?.albums?.find { it.id == folder }?.title ?: "Folder"
    val rated get() = decisions.size
    val kept get() = decisions.values.count { it == Decision.KEEP }
    val queue by derivedStateOf { marks.values.sortedBy { it.key }.map { it.copy(media = library?.byKey?.get(it.key)) } }
    val totalMarked by derivedStateOf { queue.sumOf(Mark::size) }
    val candidates by derivedStateOf {
        val source = if (folder == ALL) library?.all.orEmpty()
        else library?.albums?.find { it.id == folder }?.items.orEmpty()
        val filtered = source.filter { item ->
            (type != types[1] || !item.video) && (type != types[2] || item.video) &&
                (!enabled("Exclude favorites") || !item.favorite) && item.date >= since
        }
        when (sort) {
            sorts[1] -> filtered.sortedBy(Media::date)
            sorts[2] -> filtered.sortedByDescending(Media::size)
            sorts[3] -> filtered.sortedBy { it.key.hashCode() * 0x45d9f3b }
            else -> filtered
        }
    }
    val current by derivedStateOf {
        val key = cursors[folder]
        candidates.firstOrNull { it.key == key && !visited.containsKey(it.key) }
            ?: candidates.firstOrNull { !visited.containsKey(it.key) &&
                (decisions[it.key] == null || !enabled("Skip reviewed")) && decisions[it.key] != Decision.MARK }
    }
    val next by derivedStateOf {
        val key = current?.key
        candidates.asSequence().filter { it.key != key && !visited.containsKey(it.key) &&
            (decisions[it.key] == null || !enabled("Skip reviewed")) && decisions[it.key] != Decision.MARK }.take(2).toList()
    }
    val currentIndex by derivedStateOf {
        val key = current?.key
        candidates.indexOfFirst { it.key == key }.coerceAtLeast(0)
    }

    init {
        listOf("Skip reviewed", "Haptic feedback", "Media information", "Swipe labels",
            "Autoplay videos", "Start muted", "Save progress automatically", "Resume previous session")
            .forEach { settings[it] = true }
        runCatching { restore(JSONObject(preferences.getString("state", "{}") ?: "{}")) }
        if (Build.VERSION.SDK_INT < 30) reloadBin()
    }

    var updateCheck by mutableStateOf<UpdateCheck>(UpdateCheck.Unavailable)
        private set

    fun checkUpdates() {
        if (updateCheck == UpdateCheck.Checking) return
        updateCheck = UpdateCheck.Checking
        viewModelScope.launch { updateCheck = checkRelease() }
    }

    fun acceptNotice() {
        preferences.edit().putBoolean("media_loss_notice_accepted", true).apply()
        noticeAccepted = true
    }

    fun enabled(name: String) = settings[name] == true
    fun message(text: String) { notice = text; noticeVersion++ }

    fun refresh(nextAccess: Access = access) {
        if (access != nextAccess) library = null
        access = nextAccess
        refreshJob?.cancel()
        val pending = pendingKeys
        refreshJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val loaded = runCatching { readLibrary(getApplication(), nextAccess.photos || nextAccess.limited, nextAccess.videos || nextAccess.limited) }
                val alreadyTrashed = if (Build.VERSION.SDK_INT >= 30 && nextAccess.allowed) {
                    val known = loaded.getOrNull()?.byKey.orEmpty()
                    // A missing item can be outside the current permission grant. Require a positive trash result.
                    pending.filter { it !in known && isTrashed(resolver, it) }
                } else emptyList()
                loaded to alreadyTrashed
            }
            library = result.first.getOrNull() ?: library
            loadError = result.first.isFailure
            if (inFlight.isEmpty()) rememberSystemTrash(result.second)
            if (screen == Screen.BIN && Build.VERSION.SDK_INT >= 30 && !busy) reloadBin()
        }
    }



    fun start(id: String, resume: Boolean = false) {
        if (folder != id || !resume) {
            visited.clear()
            if (!resume) cursors.remove(id)
        }
        folder = id
        screen = if (current == null && candidates.isNotEmpty()) Screen.COMPLETE else Screen.CLEAN
        persist()
    }

    fun decide(key: String, decision: Decision) {
        val media = current?.takeIf { it.key == key } ?: return
        if (screen != Screen.CLEAN) return
        history += Change(key, decisions[key], decision, marks[key])
        decisions[key] = decision
        if (decision == Decision.MARK) marks[key] = Mark(key, media.name, media.size, null) else marks.remove(key)
        visited[key] = true
        cursors.remove(folder)
        current?.let { cursors[folder] = it.key }
        if (current == null) screen = Screen.COMPLETE
        persist()
    }

    fun undo() {
        val index = history.indexOfLast { change ->
            change.key in library?.byKey.orEmpty() && candidates.any { it.key == change.key } &&
                decisions[change.key] == change.after
        }
        if (index < 0) { message("Nothing to undo"); return }
        val change = history.removeAt(index)
        change.before?.let { decisions[change.key] = it } ?: decisions.remove(change.key)
        change.mark?.let { marks[change.key] = it } ?: marks.remove(change.key)
        visited.remove(change.key)
        cursors[folder] = change.key
        screen = Screen.CLEAN
        message("Last action undone")
        persist()
    }

    fun openReview() { reviewOrigin = screen; screen = Screen.REVIEW }
    fun closeReview() { screen = reviewOrigin }
    fun unmark(keys: Collection<String>) {
        keys.forEach { key ->
            if (marks.remove(key) != null) {
                decisions.remove(key)
                visited.remove(key)
                history.removeAll { it.key == key }
            }
        }
        persist()
    }

    fun toggle(name: String) { settings[name] = !enabled(name); persist() }
    fun chooseType(value: String) { type = value; persist() }
    fun chooseSort(value: String) { sort = value; persist() }
    fun setDate(value: String) {
        dateRange = value
        since = when (value) {
            dates[1] -> System.currentTimeMillis() - 7 * 86_400_000L
            dates[2] -> System.currentTimeMillis() - 30 * 86_400_000L
            dates[3] -> System.currentTimeMillis() - 365 * 86_400_000L
            else -> 0L
        }
        persist()
    }
    fun chooseTheme(value: String) { theme = value; persist() }
    fun toggleGrid() { grid = !grid; persist() }

    fun beginSystemTrash(keys: List<String>, launch: (List<Uri>) -> Unit) {
        if (busy || inFlight.isNotEmpty()) return
        val selected = keys.mapNotNull { key -> marks[key]?.run { library?.byKey?.get(key) } }
        if (selected.isEmpty()) { message("Selected items are unavailable"); return }
        busy = true
        viewModelScope.launch {
            val batch = withContext(Dispatchers.IO) {
                selected.asSequence().take(TRASH_BATCH).filter { matchesMedia(resolver, it) }.toList()
            }
            busy = false
            if (batch.isEmpty()) {
                message("Selected items changed or are unavailable")
                return@launch
            }
            inFlight = batch.map(Media::key)
            persist()
            runCatching { launch(batch.map(Media::uri)) }.onFailure {
                inFlight = emptyList()
                persist()
                message("Android could not open the recycle bin")
            }
        }
    }

    fun finishSystemTrash(approved: Boolean) {
        val requested = inFlight
        if (requested.isEmpty()) return
        if (!approved) {
            inFlight = emptyList()
            persist()
            message("Move canceled")
            return
        }
        busy = true
        viewModelScope.launch {
            val moved = withContext(Dispatchers.IO) { requested.filter { isTrashed(resolver, it) } }
            rememberSystemTrash(moved)
            inFlight = emptyList()
            busy = false
            persist()
            message(if (moved.size == requested.size) "Moved ${moved.size} items to Recycle Bin"
                else "${moved.size} moved · ${requested.size - moved.size} still in the queue")
            refresh()
        }
    }

    private fun rememberSystemTrash(moved: List<String>) {
        moved.forEach { key -> marks[key]?.let { systemBin[key] = it } }
        forgetTrashed(moved)
    }

    private fun forgetTrashed(moved: List<String>) {
        if (moved.isEmpty()) return
        moved.forEach { key ->
            marks.remove(key)
            decisions[key] = Decision.SKIP
            history.removeAll { it.key == key }
        }
        persist()
    }

    fun moveLocal(keys: List<String>) {
        if (busy) return
        busy = true
        val selected = keys.mapNotNull { library?.byKey?.get(it) }
        viewModelScope.launch {
            val moved = withContext(Dispatchers.IO) { selected.filter { matchesMedia(resolver, it) && bin.move(it) }.map(Media::key) }
            forgetTrashed(moved)
            busy = false
            message(if (moved.size == keys.size) "Moved ${moved.size} items to the local recycle bin"
                else "${moved.size} moved · ${keys.size - moved.size} left untouched")
            reloadBin()
            refresh()
        }
    }

    fun reloadBin() {
        if (busy) return
        binJob?.cancel()
        val known = systemBin.values.toList()
        binJob = viewModelScope.launch {
            if (Build.VERSION.SDK_INT >= 30) {
                systemRecoveries = withContext(Dispatchers.IO) {
                    known.filter { isTrashed(resolver, it.key) }.sortedBy(Mark::name)
                }
            } else {
                recoveries = withContext(Dispatchers.IO) { bin.entries() }
                forgetTrashed(recoveries.mapNotNull(Recovery::mediaKey).filter { it in marks })
            }
        }
    }

    fun permanentlyDeleteLocal(ids: List<String>) {
        if (!noticeAccepted || Build.VERSION.SDK_INT >= 30 || busy || screen != Screen.BIN) return
        val selected = ids.toHashSet()
        val entries = recoveries.filter { it.deletionId in selected }
        if (entries.isEmpty()) { message("Selected items are no longer available"); return }
        binJob?.cancel()
        busy = true
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) { entries.filter(bin::permanentlyDelete) }
            forgetTrashed(deleted.mapNotNull(Recovery::mediaKey).filter { it in marks })
            busy = false
            message(if (deleted.size == ids.size) "Permanently deleted ${deleted.size} items"
                else "${deleted.size} deleted · ${ids.size - deleted.size} could not be deleted")
            reloadBin()
            refresh()
        }
    }

    fun beginSystemDelete(keys: List<String>, launch: (List<Uri>) -> Unit) {
        if (!noticeAccepted || Build.VERSION.SDK_INT < 30 || busy || inFlight.isNotEmpty() || screen != Screen.BIN) return
        val selected = keys.filter { it in systemBin }.take(TRASH_BATCH)
        binJob?.cancel()
        busy = true
        viewModelScope.launch {
            val verified = withContext(Dispatchers.IO) { selected.filter { isTrashed(resolver, it) } }
            if (verified.isEmpty()) {
                busy = false
                message("Selected items are no longer available in the recycle bin")
                reloadBin()
                return@launch
            }
            runCatching { launch(verified.map { Uri.parse(it.substringBefore('|')) }) }.onFailure {
                busy = false
                message("Android could not open permanent deletion")
                reloadBin()
            }
        }
    }

    fun finishSystemDelete(approved: Boolean) {
        busy = false
        message(if (approved) "Android completed the deletion request" else "Permanent deletion canceled")
        reloadBin()
        refresh()
    }

    fun restoreLocal(entry: Recovery) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) { bin.restore(entry) }
            busy = false
            message(if (restored) "Restored ${entry.original.name}" else "Could not safely restore this file")
            reloadBin()
            refresh()
        }
    }

    private fun restore(root: JSONObject) {
        root.optJSONArray("systemBin")?.let { rows ->
            for (index in 0 until rows.length()) {
                val row = rows.getJSONArray(index)
                val key = row.getString(0)
                systemBin[key] = Mark(key, row.getString(1), row.getLong(2), null)
            }
        }
        root.optJSONObject("settings")?.let { options -> options.keys().forEach { settings[it] = options.getBoolean(it) } }
        theme = root.optString("theme", "Dark")
        grid = root.optBoolean("grid", true)
        sort = root.optString("sort", sorts[0])
        type = root.optString("type", types[0])
        setRestoredDate(root.optString("date", dates[0]))
        root.optJSONObject("decisions")?.let { rows -> rows.keys().forEach { decisions[it] = Decision.valueOf(rows.getString(it)) } }
        root.optJSONArray("marks")?.let { rows ->
            for (index in 0 until rows.length()) {
                val row = rows.getJSONArray(index)
                val key = row.getString(0)
                marks[key] = Mark(key, row.getString(1), row.getLong(2), null)
                decisions[key] = Decision.MARK
            }
        }
        if (enabled("Resume previous session") && enabled("Save progress automatically")) {
            folder = root.optString("folder", ALL)
            root.optJSONObject("cursors")?.let { rows -> rows.keys().forEach { cursors[it] = rows.getString(it) } }
            root.optJSONArray("visited")?.let { rows -> for (i in 0 until rows.length()) visited[rows.getString(i)] = true }
        }
        root.optJSONArray("history")?.let { rows ->
            for (index in 0 until rows.length()) {
                val row = rows.getJSONArray(index)
                val key = row.getString(0)
                val before = if (row.isNull(1)) null else Decision.valueOf(row.getString(1))
                val oldMark = if (row.length() > 3) Mark(key, row.getString(3), row.getLong(4), null) else null
                history += Change(key, before, Decision.valueOf(row.getString(2)), oldMark)
            }
        }
        root.optJSONArray("inFlight")?.let { rows ->
            inFlight = List(rows.length()) { rows.getString(it) }
        }
        pendingKeys = marks.keys.toSet()
    }

    private fun setRestoredDate(value: String) {
        dateRange = value
        val days = mapOf(dates[1] to 7, dates[2] to 30, dates[3] to 365)[value]
        since = days?.let { System.currentTimeMillis() - it * 86_400_000L } ?: 0L
    }

    private fun persist() {
        pendingKeys = marks.keys.toSet()
        val save = enabled("Save progress automatically")
        val root = JSONObject()
            .put("settings", JSONObject(settings.toMap()))
            .put("theme", theme).put("grid", grid).put("type", type).put("sort", sort).put("date", dateRange)
            .put("marks", JSONArray(marks.values.map { JSONArray(listOf(it.key, it.name, it.size)) }))
            .put("inFlight", JSONArray(inFlight))
            .put("systemBin", JSONArray(systemBin.values.map { JSONArray(listOf(it.key, it.name, it.size)) }))
        if (save) {
            root.put("folder", folder).put("cursors", JSONObject(cursors.toMap())).put("visited", JSONArray(visited.keys.toList()))
                .put("decisions", JSONObject(decisions.mapValues { it.value.name }))
                .put("history", JSONArray(history.map {
                    val row = JSONArray(listOf(it.key, it.before?.name ?: JSONObject.NULL, it.after.name))
                    it.mark?.let { mark -> row.put(mark.name).put(mark.size) }
                    row
                }))
        }
        preferences.edit().putString("state", root.toString()).apply()
    }

    companion object { const val TRASH_BATCH = 2000 }
}
