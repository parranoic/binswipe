package com.speedycleaner.app

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun Brand(size: Int = 40) {
    Box(Modifier.size(size.dp).background(colors.accent, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Icon(Glyph.BOLT, if (colors.light) Color.White else Color(0xff111428), if (size > 34) 22 else 16)
    }
}

@Composable
internal fun Home(model: CleanerModel, permission: () -> Unit, filter: () -> Unit, privacy: () -> Unit) {
    val context = LocalContext.current
    val library = model.library
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val albums = remember(library, query) { library?.albums.orEmpty().filter { it.title.contains(query, true) } }
    val resume = library?.albums?.find { it.id == model.folder }
    val resumeMedia = if (model.folder == ALL) library?.all.orEmpty() else resume?.items.orEmpty()
    val resumeCount = resumeMedia.count { it.key in model.decisions }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val columns = when {
            !model.grid -> GridCells.Fixed(1)
            wide -> GridCells.Adaptive(155.dp)
            else -> GridCells.Fixed(2)
        }
        LazyVerticalGrid(columns, Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Brand()
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row { Label("BinSwipe", 25, weight = 800); Label(".", 25, colors.accent, 800) }
                        Label("Make room for more", 10, colors.secondary)
                    }
                    IconAction(Glyph.SETTINGS, "Settings", fill = colors.surface) { model.screen = Screen.SETTINGS }
                }
            }
            if (library != null) item(span = { GridItemSpan(maxLineSpan) }) {
                val used = library.total - library.free
                val percent = (100.0 * used / library.total.coerceAtLeast(1)).toInt()
                Column(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(16.dp))
                    .border(1.dp, colors.line, RoundedCornerShape(16.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Eyebrow("DEVICE STORAGE")
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Label(bytes(context, used), 24, weight = 800)
                                Label("of ${bytes(context, library.total)}", 11, colors.secondary, modifier = Modifier.padding(bottom = 2.dp))
                            }
                        }
                        Icon(Glyph.DRIVE, colors.accent)
                    }
                    Progress(percent / 100f, height = 6)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Label("${bytes(context, library.free)} available", 10, colors.secondary)
                        Label("$percent% used", 10, colors.secondary)
                    }
                }
            }
            if (!model.access.allowed || model.access.limited ||
                Build.VERSION.SDK_INT >= 33 && !(model.access.photos && model.access.videos)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Action(if (model.access.allowed) "Manage photo and video access" else "Allow access to photos and videos",
                        glyph = Glyph.IMAGE, fill = colors.surface, tint = colors.accent, action = permission)
                }
            }
            if (resumeCount > 0 && resumeCount < resumeMedia.size && model.enabled("Resume previous session")) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(colors.surface)
                        .border(1.dp, colors.line, RoundedCornerShape(15.dp)).clickable(role = Role.Button) { model.start(model.folder, true) }
                        .padding(9.dp), horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Thumbnail(resumeMedia.first(), Modifier.size(49.dp).clip(RoundedCornerShape(10.dp)))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Eyebrow("PICK UP WHERE YOU LEFT OFF", colors.accent)
                            Label(resume?.title ?: "All media", 14, weight = 700, lines = 1)
                            val fraction = resumeCount.toFloat() / resumeMedia.size
                            Label("${resumeMedia.size - resumeCount} items left · ${(fraction * 100).toInt()}% reviewed", 10, colors.secondary)
                            Progress(fraction, height = 3)
                        }
                        Icon(Glyph.NEXT, colors.secondary, 17)
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Eyebrow("YOUR LIBRARY"); Label("Choose a folder", 21, weight = 800) }
                    IconAction(Glyph.SEARCH, "Search folders", hit = 43) { showSearch = !showSearch; if (!showSearch) query = "" }
                    IconAction(Glyph.SLIDERS, "Filter and sort", hit = 43, action = filter)
                    IconAction(if (model.grid) Glyph.LIST else Glyph.GRID, "Toggle grid or list", hit = 43, action = model::toggleGrid)
                }
            }
            if (showSearch) item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(12.dp)).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Glyph.SEARCH, colors.secondary, 17)
                    BasicTextField(query, { query = it }, Modifier.weight(1f).padding(horizontal = 10.dp), singleLine = true,
                        textStyle = TextStyle(fontFamily = roboto, fontSize = 13.sp, color = colors.text),
                        cursorBrush = SolidColor(colors.accent),
                        decorationBox = { field -> Box { if (query.isEmpty()) Label("Find an album", 13, colors.secondary); field() } })
                    IconAction(Glyph.CLOSE, "Close search") { query = ""; showSearch = false }
                }
            }
            if (library != null && model.access.allowed) item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(colors.surface)
                    .clickable(role = Role.Button) { model.start(ALL) }.padding(9.dp),
                    horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(37.dp).background(colors.elevated, RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center) { Icon(Glyph.IMAGE, colors.accent, 19) }
                    Column(Modifier.weight(1f)) {
                        Label("All media", 13, weight = 700)
                        Label("${library.all.size} items · ${bytes(context, library.all.sumOf(Media::size))}", 10, colors.secondary)
                    }
                    Icon(Glyph.NEXT, colors.secondary, 17)
                }
            }
            if (model.queue.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Action("Review ${model.queue.size} items · ${bytes(context, model.totalMarked)}", glyph = Glyph.TRASH,
                    fill = colors.surface, action = model::openReview)
            }
            items(albums, key = Album::id) { album ->
                val thumb = album.items.first()
                val shape = RoundedCornerShape(14.dp)
                val details: @Composable () -> Unit = {
                    Column(Modifier.padding(horizontal = 9.dp, vertical = 7.dp)) {
                        Label(album.title, 12, weight = 700, lines = 1)
                        val reviewed = album.items.count { it.key in model.decisions }
                        Label("${album.items.size} items · ${bytes(context, album.size)}", 10, colors.secondary)
                        if (reviewed > 0) Label("$reviewed reviewed", 10, colors.secondary)
                    }
                }
                val tile = Modifier.fillMaxWidth().clip(shape).background(colors.surface)
                    .clickable(role = Role.Button) { model.start(album.id, resume = model.folder == album.id) }
                if (model.grid) Column(tile) {
                    Box(Modifier.fillMaxWidth().height(if (wide) 112.dp else 88.dp)) {
                        Thumbnail(thumb, Modifier.fillMaxSize())
                        if (thumb.video) Box(Modifier.align(Alignment.BottomEnd).padding(7.dp).size(24.dp)
                            .background(Color(0xb5101014), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Glyph.VIDEO, Color.White, 13)
                        }
                    }
                    details()
                } else Row(tile, verticalAlignment = Alignment.CenterVertically) {
                    Thumbnail(thumb, Modifier.size(58.dp, 54.dp))
                    details()
                }
            }
            if (model.access.allowed && albums.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Label(when {
                    model.loadError -> "Unable to load media"
                    library == null -> "Loading media…"
                    query.isNotEmpty() -> "No matching folders"
                    else -> "No accessible photos or videos"
                }, 12, colors.secondary, modifier = Modifier.padding(12.dp))
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = privacy).heightIn(min = 44.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Glyph.SHIELD, colors.secondary, 14)
                    Label("Your photos stay on your device", 10, colors.secondary)
                    Icon(Glyph.HELP, colors.secondary, 15)
                }
            }
        }
    }
}

@Composable
internal fun SubHeader(kicker: String, title: String, back: () -> Unit, end: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 55.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Glyph.BACK, "Back", action = back)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Eyebrow(kicker)
            Label(title, 20, weight = 800)
        }
        end()
    }
}

@Composable
internal fun Review(model: CleanerModel, wide: Boolean, preview: (Media) -> Unit, commit: (List<String>) -> Unit) {
    val context = LocalContext.current
    val queue = model.queue
    var exclusions by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val selected = remember(queue, exclusions) { queue.filter { it.key !in exclusions && it.media != null } }
    val available = queue.count { it.media != null }
    val locked = model.busy || model.inFlight.isNotEmpty()
    val system = Build.VERSION.SDK_INT >= 30
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 5.dp)) {
        SubHeader("SAFE CLEANUP", "Review deletions", model::closeReview) {
            if (available > 0) Action(if (selected.size == available) "Deselect" else "Select all",
                Modifier, fill = Color.Transparent, tint = colors.accent, enabled = !locked) {
                exclusions = if (selected.size == available) ArrayList(queue.map(Mark::key)) else arrayListOf()
            }
        }
        LazyVerticalGrid(GridCells.Adaptive(if (wide) 144.dp else 98.dp), Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(15.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Metric("${selected.size}", "selected", Modifier.weight(1f))
                    Metric(bytes(context, selected.sumOf(Mark::size)), "potentially freed", Modifier.weight(1.25f))
                    if (queue.isNotEmpty()) Action("Unmark all", Modifier, height = 42, enabled = !locked) {
                        model.unmark(queue.map(Mark::key))
                    }
                }
            }
            if (queue.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuccessMark(56)
                    Label("Nothing in the queue", 18, weight = 700)
                    Label("Items marked for deletion will appear here for a final review.", 12, colors.secondary,
                        align = TextAlign.Center)
                    Action("Back to cleaning", Modifier, action = model::closeReview)
                }
            }
            if (available != queue.size) item(span = { GridItemSpan(maxLineSpan) }) {
                Label("Unavailable items stay in the queue until you remove them or restore access.", 11, colors.secondary,
                    modifier = Modifier.padding(vertical = 5.dp))
            }
            items(queue, key = Mark::key) { mark ->
                val shape = RoundedCornerShape(11.dp)
                val checked = mark.key !in exclusions && mark.media != null
                Box(Modifier.aspectRatio(1f).clip(shape).background(colors.elevated)) {
                    val media = mark.media
                    if (media != null) {
                        Thumbnail(media, Modifier.fillMaxSize().clickable(role = Role.Button,
                            onClickLabel = "Preview ${mark.name}") { preview(media) })
                        if (media.video) Label(timeLabel(media.duration), 10, Color.White, modifier = Modifier
                            .align(Alignment.BottomEnd).padding(5.dp).background(Color(0xc00b0b0d), RoundedCornerShape(5.dp)).padding(3.dp))
                    } else Label(mark.name, 10, colors.secondary, modifier = Modifier.align(Alignment.Center)
                        .padding(horizontal = 8.dp), lines = 2, align = TextAlign.Center)
                    if (checked) Box(Modifier.matchParentSize().border(2.dp, colors.accent, shape))
                    if (media != null && !locked) IconAction(if (checked) Glyph.CHECK else Glyph.GRID,
                        if (checked) "Deselect ${mark.name}" else "Select ${mark.name}",
                        Modifier.align(Alignment.TopStart), fill = if (checked) colors.accent.copy(alpha = .95f) else Color(0xb00b0b0d),
                        tint = if (checked) Color(0xff111428) else Color.White, size = 14, hit = 40) {
                        exclusions = ArrayList(if (checked) exclusions + mark.key else exclusions - mark.key)
                    }
                    if (!locked) IconAction(Glyph.CLOSE, "Unmark ${mark.name}", Modifier.align(Alignment.TopEnd),
                        tint = Color.White, fill = Color(0xb00b0b0d), size = 14, hit = 40) { model.unmark(listOf(mark.key)) }
                }
            }
        }
        Column(Modifier.padding(bottom = 5.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Glyph.SHIELD, green, 17)
                Label(if (system) "Items move to your device’s recycle bin and can be restored while available."
                    else "Items move to BinSwipe’s local recycle bin when a safe move is available.", 10, colors.secondary)
            }
            Action(if (locked) "Checking recycle bin…" else "Move ${selected.size} items to ${if (system) "Recycle Bin" else "local recycle bin"}",
                glyph = Glyph.TRASH, fill = colors.text, tint = colors.bg, enabled = selected.isNotEmpty() && !locked, height = 49) {
                commit(selected.map(Mark::key))
            }
        }
    }
}

@Composable
private fun Metric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) { Label(value, 16, weight = 800); Label(label, 10, colors.secondary) }
}

@Composable
internal fun SuccessMark(size: Int) {
    val scale = remember { Animatable(.75f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, tween(350)) }
    Box(Modifier.size(size.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .background(Color(0xff142a22), RoundedCornerShape(21.dp))
        .border(1.dp, Color(0xff285540), RoundedCornerShape(21.dp)), contentAlignment = Alignment.Center) {
        Icon(Glyph.DOUBLE, green, 28)
    }
}

@Composable
internal fun Completion(model: CleanerModel) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 26.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Spacer(Modifier.height(18.dp))
        SuccessMark(68)
        Eyebrow("NICE WORK", green)
        Label("Folder reviewed", 27, weight = 800, align = TextAlign.Center)
        Label("You’re all caught up. Every item got a second look.", 12, colors.secondary, align = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Rule()
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceAround) {
            Metric(model.rated.toString(), "reviewed")
            Metric(model.kept.toString(), "kept")
            Metric(model.queue.size.toString(), "marked")
        }
        Rule()
        Row(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(15.dp)).padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyph.DRIVE, colors.accent, 19)
            Metric(bytes(context, model.totalMarked), "Potential space to recover")
        }
        Spacer(Modifier.height(6.dp))
        Action("Review deletions", glyph = Glyph.NEXT, fill = colors.accent, tint = colors.bg, action = model::openReview)
        Action("Clean another folder") { model.screen = Screen.HOME }
        Action("Return home", fill = Color.Transparent, tint = colors.secondary) { model.screen = Screen.HOME }
        Action("Undo last decision", glyph = Glyph.UNDO, fill = Color.Transparent, tint = colors.secondary, action = model::undo)
    }
}
