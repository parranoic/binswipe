package com.speedycleaner.app

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val settingGroups = listOf(
    "CLEANING" to listOf("Skip reviewed", "Exclude favorites", "Haptic feedback", "Media information", "Swipe labels", "Reverse swipe directions"),
    "VIDEO" to listOf("Autoplay videos", "Start muted", "Loop videos"),
    "SESSION" to listOf("Save progress automatically", "Resume previous session")
)

@Composable
internal fun Settings(model: CleanerModel, sheet: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 21.dp, vertical = 5.dp)) {
        SubHeader("MAKE IT YOURS", "Settings", { model.screen = Screen.HOME })
        LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(19.dp),
            contentPadding = PaddingValues(top = 9.dp, bottom = 22.dp)) {
            item {
                SettingLink("Check for updates", "Connect to GitHub", Glyph.NEXT) {
                    model.checkUpdates()
                    sheet("updates")
                }
            }
            item {
                Eyebrow("APPEARANCE")
                Spacer(Modifier.height(9.dp))
                Label("Theme", 12, weight = 700)
                Label(model.theme, 10, colors.secondary, modifier = Modifier.padding(vertical = 3.dp))
                Options(listOf("System", "Dark", "Light", "AMOLED"), model.theme, model::chooseTheme)
                if (Build.VERSION.SDK_INT >= 31) SwitchRow("Dynamic colors", model.enabled("Dynamic colors")) { model.toggle("Dynamic colors") }
            }
            item {
                Eyebrow("DEFAULTS")
                SettingLink("Sort order", model.sort, Glyph.DOWN) { sheet("sort") }
                SettingLink("Media type", model.type, Glyph.DOWN) { sheet("type") }
            }
            items(settingGroups) { (title, names) ->
                Eyebrow(title)
                names.forEach { name -> SwitchRow(name, model.enabled(name)) { model.toggle(name) } }
            }
            item {
                Column(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(13.dp)).padding(11.dp)) {
                    Eyebrow("SAFETY")
                    LockRow(if (Build.VERSION.SDK_INT >= 30) "Always use device recycle bin" else "Always use local recycle bin")
                    Rule()
                    LockRow("Always confirm before moving or deleting")
                    Rule()
                    val local = Build.VERSION.SDK_INT < 30
                    SettingLink(if (local) "Local recycle bin" else "Device recycle bin",
                        if (local) "Restore or permanently delete files" else "Manage items moved by BinSwipe", Glyph.NEXT) {
                        model.screen = Screen.BIN
                        model.reloadBin()
                    }
                    SettingLink("Media loss disclaimer", null, Glyph.NEXT) { sheet("media-loss") }
                }
            }
            item {
                Eyebrow("ABOUT")
                Row(Modifier.padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Brand(31)
                    Column { Label("BinSwipe", 12, weight = 700); Label("Version ${BuildConfig.VERSION_NAME}", 10, colors.secondary) }
                }
                Rule()
                SettingLink("Privacy information", null, Glyph.NEXT) { sheet("privacy") }
                SettingLink("Licenses", null, Glyph.NEXT) { sheet("licenses") }
            }
        }
    }
}

@Composable
private fun LockRow(name: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Label(name, 12, weight = 600)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                val tint = if (colors.light) colors.secondary else Color(0xff7dceac)
                Icon(Glyph.LOCK, tint, 11)
                Label("Required for your safety", 10, tint)
            }
        }
        Box(Modifier.size(24.dp).background(Color(0xff18342a), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Glyph.CHECK, green, 14)
        }
    }
}

@Composable
private fun SettingLink(title: String, subtitle: String?, glyph: Glyph, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = click)
        .padding(horizontal = 3.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(title, 12, weight = 600)
            if (subtitle != null) Label(subtitle, 10, colors.secondary, modifier = Modifier.padding(top = 2.dp))
        }
        Icon(glyph, colors.secondary, 16)
    }
    Rule()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Options(values: List<String>, selected: String, change: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        values.forEach { value ->
            val shape = RoundedCornerShape(14.dp)
            val chosen = value == selected
            Box(Modifier.heightIn(min = 41.dp).clip(shape).background(if (chosen) colors.accent.copy(alpha = .22f) else colors.elevated)
                .border(1.dp, if (chosen) colors.accent else colors.line, shape)
                .selectable(chosen, role = Role.RadioButton) { change(value) }.padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center) { Label(value, 11, if (chosen) colors.text else colors.secondary) }
        }
    }
}

@Composable
internal fun Sheet(kicker: String, title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(220)) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .62f * progress.value))
        .windowInsetsPadding(WindowInsets.safeDrawing).imePadding(), contentAlignment = Alignment.BottomCenter) {
        val maxSheetHeight = maxHeight * .93f
        Box(Modifier.matchParentSize().clickable(onClickLabel = "Close sheet", onClick = close))
        val shape = RoundedCornerShape(topStart = 23.dp, topEnd = 23.dp)
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = maxSheetHeight)
            .graphicsLayer { alpha = .7f + progress.value * .3f; translationY = (1f - progress.value) * 55 }
            .clip(shape).background(colors.surface).border(1.dp, colors.line, shape)
            .verticalScroll(rememberScrollState()).padding(start = 21.dp, end = 21.dp, top = 9.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(34.dp, 4.dp).background(colors.secondary, CircleShape))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Eyebrow(kicker); Label(title, 19, weight = 800) }
                IconAction(Glyph.CLOSE, "Close", fill = colors.elevated, action = close)
            }
            content()
        }
    }
}

@Composable
internal fun FilterOverlay(model: CleanerModel, kind: String, close: () -> Unit) {
    var dateOpen by remember { mutableStateOf(false) }
    Sheet("MAKE IT YOURS", when (kind) { "type" -> "Media type"; "sort" -> "Sort order"; else -> "Filters & sorting" }, close) {
        if (kind != "sort") {
            Eyebrow("SHOW ME")
            Column(Modifier.fillMaxWidth().border(1.dp, colors.line, RoundedCornerShape(13.dp)).padding(horizontal = 10.dp)) {
                types.forEachIndexed { index, value ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        .selectable(value == model.type, role = Role.RadioButton) { model.chooseType(value) },
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (index == 2) Glyph.VIDEO else Glyph.IMAGE, colors.secondary, 17)
                        Label(value, 12, modifier = Modifier.weight(1f))
                        Box(Modifier.size(17.dp).border(if (value == model.type) 5.dp else 1.dp,
                            if (value == model.type) colors.accent else colors.secondary, CircleShape))
                    }
                    if (index != types.lastIndex) Rule()
                }
            }
        }
        if (kind != "type") {
            Eyebrow("SORT BY")
            Options(sorts, model.sort, model::chooseSort)
        }
        if (kind == "filter") {
            SettingLink("Date range", model.dateRange, Glyph.DOWN) { dateOpen = !dateOpen }
            if (dateOpen) Options(dates, model.dateRange) { model.setDate(it); dateOpen = false }
            Column {
                SwitchRow("Skip previously reviewed", model.enabled("Skip reviewed")) { model.toggle("Skip reviewed") }
                if (Build.VERSION.SDK_INT >= 30) SwitchRow("Exclude favorites", model.enabled("Exclude favorites")) { model.toggle("Exclude favorites") }
            }
        }
        Action(if (kind == "filter") "Show ${model.type.lowercase()}" else "Done",
            fill = colors.text, tint = colors.bg, action = close)
    }
}

@Composable
internal fun InfoOverlay(media: Media, close: () -> Unit) {
    val context = LocalContext.current
    Sheet("FILE DETAILS", "Media information", close) {
        Thumbnail(media, Modifier.fillMaxWidth().height(125.dp).clip(RoundedCornerShape(12.dp)))
        val rows = listOf("Name" to media.name, "Date captured" to media.dateLabel, "Dimensions" to media.dimensions,
            "File size" to bytes(context, media.size), "Format" to media.name.substringAfterLast('.', "Unknown").uppercase(),
            "Location" to "${if (media.volume == "external_primary" || media.volume == "external") "Internal storage" else media.volume} / ${media.folder}") +
            if (media.video) listOf("Duration" to timeLabel(media.duration)) else emptyList()
        Column {
            rows.forEach { (name, value) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 39.dp).padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Label(name, 11, colors.secondary, modifier = Modifier.weight(.42f))
                    Label(value, 11, weight = 600, modifier = Modifier.weight(.58f), align = androidx.compose.ui.text.style.TextAlign.End)
                }
                Rule()
            }
        }
        Action("Done", action = close)
    }
}

@Composable
internal fun Confirmation(
    title: String, description: String, count: Int, size: Long, cancel: String, confirm: String,
    close: () -> Unit, proceed: () -> Unit
) {
    val context = LocalContext.current
    val scale = remember { Animatable(.92f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, tween(160)) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(25.dp)
        Column(Modifier.padding(23.dp).widthIn(max = 370.dp).fillMaxWidth()
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }.clip(shape).background(colors.elevated)
            .border(1.dp, colors.line, shape).verticalScroll(rememberScrollState()).padding(19.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(43.dp).background(Color(0xff331c20), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                Icon(Glyph.TRASH, Color(0xffff7a86), 22)
            }
            Label(title, 19, weight = 800)
            Label(description, 12, colors.secondary)
            Row(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(11.dp)).padding(11.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                Label("$count ${if (count == 1) "item" else "items"}", 11, weight = 700)
                Label("${bytes(context, size)} total", 11, colors.secondary)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically) {
                Action(cancel, Modifier.weight(1f, fill = false), fill = Color.Transparent, action = close)
                Action(confirm, Modifier.weight(1f, fill = false), fill = Color(0xffffdbdf), tint = Color(0xff351216),
                    radius = 30, action = proceed)
            }
        }
    }
}

@Composable
internal fun AboutOverlay(licenses: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    Sheet("ABOUT", if (licenses) "Licenses" else "Privacy information", close) {
        if (licenses) {
            val notices = remember(context) {
                listOf(
                    "BinSwipe" to R.raw.binswipe_license,
                    "Roboto" to R.raw.roboto_license,
                    "Lucide and Feather icons" to R.raw.lucide_license,
                    "AndroidX, Media3, Coil, and Gradle wrapper" to R.raw.apache_2_0_license
                ).map { (title, resource) ->
                    title to context.resources.openRawResource(resource).bufferedReader().use { it.readText() }
                }
            }
            notices.forEach { (title, license) ->
                Label(title, 14, weight = 700)
                Label(license, 10, colors.secondary)
            }
        } else {
            Label("BinSwipe reads the photos and videos you allow Android to share. Your media and review history stay on this device. Sorting works offline. BinSwipe contacts GitHub only when you check for updates.", 13)
            Label("Marking an item adds it to the review queue. A confirmed move places it in the device or local recycle bin, depending on your Android version. Permanent deletion requires a separate confirmation in the recycle bin.", 12, colors.secondary)
        }
        Action("Done", action = close)
    }
}

@Composable
internal fun MediaLossNotice(firstUse: Boolean, close: () -> Unit) {
    Dialog(onDismissRequest = { if (!firstUse) close() },
        properties = DialogProperties(dismissOnBackPress = !firstUse, dismissOnClickOutside = !firstUse)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp)).background(colors.elevated)
            .verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Glyph.SHIELD, colors.accent, 24)
            Label("Media loss disclaimer", 20, weight = 800)
            Label("BinSwipe’s review and restore workflow has been manually tested. Back up important photos and videos and check your selections before deleting.", 13, colors.secondary)
            Label("Permanent deletion cannot be undone. The developer is not responsible for lost media.", 13, weight = 600)
            Action(if (firstUse) "I understand" else "Done", fill = colors.text, tint = colors.bg, action = close)
        }
    }
}

@Composable
internal fun BinScreen(model: CleanerModel, permission: () -> Unit, confirmDelete: (List<String>) -> Unit) {
    val context = LocalContext.current
    val local = Build.VERSION.SDK_INT < 30
    val locked = model.busy || model.inFlight.isNotEmpty()
    val originals = model.recoveries
    val system = model.systemRecoveries
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 5.dp)) {
        SubHeader("SAFE CLEANUP", if (local) "Local recycle bin" else "Device recycle bin", { model.screen = Screen.SETTINGS })
        if (if (local) originals.isNotEmpty() else system.isNotEmpty()) {
            Action(if (local) "Empty local recycle bin" else "Delete all shown items permanently",
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                glyph = Glyph.TRASH, tint = Color(0xffff9ca6), fill = Color(0xff331c20), enabled = !locked) {
                confirmDelete(if (local) originals.map(Recovery::deletionId) else system.map(Mark::key))
            }
        }
        LazyVerticalGrid(GridCells.Adaptive(290.dp), Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Label(if (local) "Restore files to their original location or delete them permanently."
                    else "This list shows items moved here by BinSwipe that Android still makes accessible.", 12, colors.secondary)
            }
            if (!model.access.allowed) item(span = { GridItemSpan(maxLineSpan) }) {
                Action("Grant media access", action = permission)
            }
            if (local) {
                if (originals.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Label("The local recycle bin is empty.", 12, colors.secondary, modifier = Modifier.padding(vertical = 12.dp))
                }
                items(originals, key = { it.record.path }) { recovery ->
                    BinRow(recovery.original.name, recovery.size, bytes(context, recovery.size), locked,
                        restore = { model.restoreLocal(recovery) }) { confirmDelete(listOf(recovery.deletionId)) }
                }
            } else {
                if (system.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Label("There are no accessible items moved by BinSwipe.", 12, colors.secondary, modifier = Modifier.padding(vertical = 12.dp))
                }
                items(system, key = Mark::key) { mark ->
                    BinRow(mark.name, mark.size, bytes(context, mark.size), locked) { confirmDelete(listOf(mark.key)) }
                }
            }
        }
    }
}

@Composable
private fun BinRow(name: String, size: Long, sizeLabel: String, locked: Boolean, restore: (() -> Unit)? = null, delete: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(12.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Label(name, 12, weight = 600)
        if (size > 0) Label(sizeLabel, 10, colors.secondary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (restore != null) Action("Restore", Modifier.weight(1f), glyph = Glyph.UNDO, enabled = !locked, action = restore)
            Action("Delete permanently", Modifier.weight(restore?.let { 1.5f } ?: 1f), glyph = Glyph.TRASH,
                tint = Color(0xffff9ca6), fill = Color(0xff331c20), enabled = !locked, action = delete)
        }
    }
}
