package com.speedycleaner.app

import android.Manifest.permission.*
import android.content.ContentResolver
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.exoplayer.ExoPlayer
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val model by viewModels<CleanerModel>()
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        model.refresh(mediaAccess())
    }
    private val trash = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        model.finishSystemTrash(it.resultCode == RESULT_OK)
    }
    private val delete = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        model.finishSystemDelete(it.resultCode == RESULT_OK)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val updateLibrary = Runnable { model.refresh(mediaAccess()) }
    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            handler.removeCallbacks(updateLibrary)
            handler.postDelayed(updateLibrary, 450)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (savedInstanceState == null && model.inFlight.isNotEmpty()) model.finishSystemTrash(true)
        setContent {
            val light = model.theme == "Light" || model.theme == "System" && !isSystemInDarkTheme()
            val palette = if (light) Palette(Color(0xfff3f3f8), Color.White, Color(0xffe6e7ef),
                Color(0xff17171b), Color(0xff565662), Color(0xffd5d6e0), Color(0xff4659bc), true)
            else if (model.theme == "AMOLED") Palette(bg = Color.Black) else Palette()
            val accent = if (Build.VERSION.SDK_INT >= 31 && model.enabled("Dynamic colors")) {
                if (light) dynamicLightColorScheme(this).primary else dynamicDarkColorScheme(this).primary
            } else palette.accent
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
            val player = remember { ExoPlayer.Builder(applicationContext).build() }
            DisposableEffect(player) { onDispose { player.release() } }
            CompositionLocalProvider(LocalPalette provides palette.copy(accent = accent), LocalLoader provides loader, LocalPlayer provides player) {
                MaterialTheme(colorScheme = darkColorScheme(primary = accent, surface = palette.surface)) {
                    CleanerRoot(model, ::requestMedia, ::setViewerImmersive, ::requestPermanentDelete) { uris ->
                        if (Build.VERSION.SDK_INT >= 30) {
                            val request = MediaStore.createTrashRequest(contentResolver, uris, true)
                            trash.launch(IntentSenderRequest.Builder(request.intentSender).build())
                        }
                    }
                }
            }
        }
    }

    private val loader by lazy {
        ImageLoader.Builder(applicationContext)
            .components {
                if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
                add(VideoFrameDecoder.Factory())
            }
            .crossfade(false).build()
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
    }

    override fun onResume() {
        super.onResume()
        model.refresh(mediaAccess())
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(observer)
        handler.removeCallbacks(updateLibrary)
        super.onStop()
    }

    private fun granted(name: String) = ContextCompat.checkSelfPermission(this, name) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun mediaAccess(): Access {
        if (Build.VERSION.SDK_INT < 33) return Access(granted(READ_EXTERNAL_STORAGE), granted(READ_EXTERNAL_STORAGE), false)
        val images = granted(READ_MEDIA_IMAGES)
        val videos = granted(READ_MEDIA_VIDEO)
        return Access(images, videos, Build.VERSION.SDK_INT >= 34 && granted(READ_MEDIA_VISUAL_USER_SELECTED) && !(images && videos))
    }

    private fun requestMedia() {
        val permissions = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= 33 -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
            Build.VERSION.SDK_INT >= 30 -> arrayOf(READ_EXTERNAL_STORAGE)
            else -> arrayOf(READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE)
        }
        permission.launch(permissions)
    }

    private fun requestPermanentDelete(uris: List<Uri>) {
        if (Build.VERSION.SDK_INT >= 30) {
            val request = MediaStore.createDeleteRequest(contentResolver, uris)
            delete.launch(IntentSenderRequest.Builder(request.intentSender).build())
        }
    }

    private fun setViewerImmersive(value: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (value) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

internal val LocalLoader = compositionLocalOf<ImageLoader> { error("Image loader unavailable") }

@Composable
private fun CleanerRoot(
    model: CleanerModel, requestMedia: () -> Unit, immersive: (Boolean) -> Unit,
    launchDelete: (List<Uri>) -> Unit, launchTrash: (List<Uri>) -> Unit
) {
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by rememberSaveable { mutableStateOf<String?>(null) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var confirmation by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var permanent by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    val screen = model.screen
    val current = model.current
    LaunchedEffect(model.noticeVersion) {
        if (model.notice.isNotEmpty()) { delay(2700); model.notice = "" }
    }
    fun back() {
        when {
            permanent != null -> permanent = null
            confirmation != null -> confirmation = null
            sheet != null -> sheet = null
            preview != null -> preview = null
            fullscreen -> fullscreen = false
            screen == Screen.CLEAN -> sheet = "exit"
            screen == Screen.REVIEW -> model.closeReview()
            screen == Screen.BIN -> model.screen = Screen.SETTINGS
            else -> model.screen = Screen.HOME
        }
    }
    BackHandler(screen != Screen.HOME || sheet != null || confirmation != null || permanent != null, ::back)
    val hideBars = fullscreen && screen == Screen.CLEAN || preview != null
    DisposableEffect(hideBars) {
        immersive(hideBars)
        onDispose { immersive(false) }
    }

    Box(Modifier.fillMaxSize().background(colors.bg)) {
        val insets = if (hideBars) WindowInsets.displayCutout else WindowInsets.safeDrawing
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(insets).imePadding(), contentAlignment = Alignment.TopCenter) {
            val wide = maxWidth >= 600.dp
            val pageWidth = when {
                hideBars -> maxWidth
                screen == Screen.SETTINGS || screen == Screen.COMPLETE -> 720.dp
                maxWidth >= 840.dp -> 1120.dp
                maxWidth >= 600.dp -> 840.dp
                maxWidth > maxHeight -> maxWidth
                else -> 560.dp
            }
            Box(Modifier.widthIn(max = pageWidth).fillMaxSize()) {
                when (screen) {
                    Screen.HOME -> Home(model, requestMedia, { sheet = "filter" }, { sheet = "privacy" })
                    Screen.CLEAN -> Cleaning(model, fullscreen, { fullscreen = !fullscreen },
                        { sheet = "exit" }, { sheet = "filter" }, { sheet = "info" })
                    Screen.REVIEW -> Review(model, wide, { preview = it.key }) { confirmation = ArrayList(it) }
                    Screen.SETTINGS -> Settings(model) { sheet = it }
                    Screen.COMPLETE -> Completion(model)
                    Screen.BIN -> BinScreen(model, requestMedia) { permanent = ArrayList(it) }
                }
                val item = preview?.let { model.library?.byKey?.get(it) }
                if (item != null) {
                    MediaStage(item, emptyList(), Modifier.fillMaxSize(), fullscreen = true,
                        swipeEnabled = false, settings = model, fullscreenToggle = { preview = null }, decide = {})
                }
                if (model.notice.isNotEmpty()) {
                    Row(Modifier.align(Alignment.TopCenter).padding(10.dp)
                        .background(colors.elevated, CircleShape)
                        .border(1.dp, colors.line, CircleShape)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .padding(horizontal = 13.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Glyph.INFO, colors.accent, 15)
                        Label(model.notice, 12)
                    }
                }
            }
        }
        when (sheet) {
            "filter", "type", "sort" -> FilterOverlay(model, sheet.orEmpty()) { sheet = null }
            "info" -> if (current != null) InfoOverlay(current) { sheet = null }
            "exit" -> Confirmation("Leave this session?",
                if (model.enabled("Save progress automatically")) "Your progress is saved. Items marked for deletion will stay in your review queue."
                else "Items marked for deletion will stay in your review queue.",
                model.queue.size, model.totalMarked, "Keep cleaning", "Leave session", { sheet = null }) {
                fullscreen = false
                sheet = null
                model.screen = Screen.HOME
            }
            "updates" -> UpdateSheet(model) { sheet = null }
            "media-loss" -> MediaLossNotice(false) { sheet = null }
            "privacy", "licenses" -> AboutOverlay(sheet == "licenses") { sheet = null }
        }
        if (!model.noticeAccepted) MediaLossNotice(true, model::acceptNotice)
        permanent?.let { ids ->
            val selectedIds = ids.toHashSet()
            val system = Build.VERSION.SDK_INT >= 30
            val selected = if (system) model.systemRecoveries.filter { it.key in selectedIds }
                else model.recoveries.filter { it.deletionId in selectedIds }
                    .map { Mark(it.deletionId, it.original.name, it.size, null) }
            if (selected.isNotEmpty()) {
                val batch = if (system) selected.take(CleanerModel.TRASH_BATCH) else selected
                val count = batch.size
                val details = when {
                    count == 1 -> "${batch.first().name} will be permanently deleted and cannot be restored."
                    selected.size > count -> "This permanently deletes $count items in this batch. The files cannot be restored."
                    else -> "These files will be removed from your device permanently and cannot be restored."
                }
                Confirmation("Delete permanently?", details, count, batch.sumOf(Mark::size),
                    "Cancel", "Delete permanently", { permanent = null }) {
                    permanent = null
                    if (system) model.beginSystemDelete(batch.map(Mark::key), launchDelete)
                    else model.permanentlyDeleteLocal(batch.map(Mark::key))
                }
            } else {
                LaunchedEffect(ids) {
                    permanent = null
                    model.message("Selected items are no longer available")
                }
            }
        }
        confirmation?.let { keys ->
            val total = model.queue.filter { it.key in keys }.sumOf(Mark::size)
            val system = Build.VERSION.SDK_INT >= 30
            val count = if (system) keys.size.coerceAtMost(CleanerModel.TRASH_BATCH) else keys.size
            val details = if (system) "You can restore these items from the device recycle bin while they remain available."
                else "You can restore these files from BinSwipe’s local recycle bin. Files stay untouched if a reversible move is unavailable."
            Confirmation(if (system) "Move to Recycle Bin?" else "Move to local recycle bin?",
                if (count < keys.size) "$details Move up to $count items in this batch." else details,
                keys.size, total, "Cancel", "Move $count items", { confirmation = null }) {
                confirmation = null
                if (system) model.beginSystemTrash(keys, launchTrash) else model.moveLocal(keys)
            }
        }
    }
}
