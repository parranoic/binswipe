package com.speedycleaner.app

import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import android.view.LayoutInflater
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

internal val LocalPlayer = compositionLocalOf<ExoPlayer> { error("Video player unavailable") }
private val stageBackground = Color(0xff070708)
private val stageEase = CubicBezierEasing(.2f, .8f, .2f, 1f)

@Composable
internal fun Thumbnail(media: Media, modifier: Modifier, fit: Boolean = false, details: Boolean = false) {
    val context = LocalContext.current
    var error by remember(media.key) { mutableStateOf(false) }
    val request = remember(context, media.key, fit) {
        ImageRequest.Builder(context).data(media.uri)
            .memoryCacheKey(media.key + if (fit) ":fit" else ":thumb")
            .allowHardware(true).build()
    }
    Box(modifier.background(if (fit) stageBackground else colors.elevated), contentAlignment = Alignment.Center) {
        if (error) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
                Icon(if (media.video) Glyph.VIDEO else Glyph.IMAGE, colors.secondary, 23)
                if (details) Label("This file can’t be displayed", 12, Color.LightGray, align = TextAlign.Center)
            }
        }
        AsyncImage(request, if (details) media.name else null, LocalLoader.current,
            Modifier.matchParentSize(), contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
            onError = { error = true }, onSuccess = { error = false })
    }
}

@Composable
internal fun Cleaning(
    model: CleanerModel, fullscreen: Boolean, fullscreenToggle: () -> Unit,
    back: () -> Unit, filter: () -> Unit, info: () -> Unit
) {
    val media = model.current
    val haptics = LocalHapticFeedback.current
    val decide: (Decision) -> Unit = {
        if (media != null) {
            if (model.enabled("Haptic feedback") && it != Decision.SKIP) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            model.decide(media.key, it)
        }
    }
    if (fullscreen && media != null) {
        MediaStage(media, model.next, Modifier.fillMaxSize(), true, false, model, fullscreenToggle, decide)
        return
    }
    val actions: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (media != null) {
                if (model.enabled("Media information")) Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 5.dp)) {
                    Label(media.name, 12, weight = 600, lines = 1)
                    Label(media.dateLabel, 10, colors.secondary, lines = 1)
                    Label("${media.dimensions} · ${bytes(LocalContext.current, media.size)}", 10, colors.secondary)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Action("Undo", Modifier, Glyph.UNDO, fill = Color.Transparent, tint = colors.secondary, height = 45, action = model::undo)
                    Action("Skip", Modifier, Glyph.SKIP, fill = Color.Transparent, tint = colors.secondary, height = 45) { decide(Decision.SKIP) }
                    Action("Info", Modifier, Glyph.INFO, fill = Color.Transparent, tint = colors.secondary, height = 45, action = info)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center) {
                    IconAction(Glyph.TRASH, "Mark for deletion", tint = Color(0xffff848e), fill = Color(0xff311c20),
                        outline = Color(0xff632c35), size = 25, hit = 56) { decide(Decision.MARK) }
                    Column(Modifier.widthIn(max = 132.dp).padding(horizontal = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Label("Not worth keeping?", 9, colors.secondary, align = TextAlign.Center)
                        Label(if (model.enabled("Reverse swipe directions")) "Swipe right" else "Swipe left", 10, weight = 600, align = TextAlign.Center)
                    }
                    IconAction(Glyph.CHECK, "Keep this media", tint = Color(0xff72e1b3), fill = Color(0xff142a22),
                        outline = Color(0xff275744), size = 29, hit = 56) { decide(Decision.KEEP) }
                }
            }
            Action("Review ${model.queue.size} items · ${bytes(LocalContext.current, model.totalMarked)}",
                glyph = Glyph.TRASH, fill = colors.surface, outline = colors.line, height = 44, action = model::openReview)
        }
    }
    val header: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Glyph.BACK, "Back", action = back)
            Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = filter)
                .padding(horizontal = 5.dp, vertical = 4.dp)) {
                Label(model.folderName, 15, weight = 700, lines = 1)
                Label(if (media == null) "0 / ${model.candidates.size}" else "${model.currentIndex + 1} / ${model.candidates.size}",
                    11, colors.secondary)
            }
            IconAction(Glyph.FILTER, "Filter", action = filter)
            if (media != null) IconAction(Glyph.MORE, "More options", action = info)
        }
        Progress(model.currentIndex.toFloat() / model.candidates.size.coerceAtLeast(1), height = 3)
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Glyph.CHECK, green, 13)
            Label("${model.kept} kept", 10, colors.secondary)
            Icon(Glyph.TRASH, red, 13)
            Label("${model.queue.size} marked", 10, colors.secondary)
            Spacer(Modifier.weight(1f))
            Action("Review queue →", Modifier, tint = colors.accent, fill = Color.Transparent, height = 40, action = model::openReview)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 17.dp, vertical = 5.dp)) {
        if (media == null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                header()
                Spacer(Modifier.height(20.dp))
                Label(if (model.library == null) "Loading media…" else "No media matches these filters", 16, weight = 700)
                Spacer(Modifier.height(10.dp))
                Action("Filters & sorting", glyph = Glyph.FILTER, action = filter)
                actions(Modifier.padding(top = 8.dp))
            }
        } else if (maxWidth >= 600.dp || (maxWidth >= 480.dp && maxWidth > maxHeight)) {
            val controlsWidth = (maxWidth * .34f).coerceIn(250.dp, 350.dp)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MediaStage(media, model.next, Modifier.weight(1f).fillMaxHeight(), false, true, model, fullscreenToggle, decide)
                Column(Modifier.width(controlsWidth).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    header()
                    actions(Modifier.fillMaxWidth())
                }
            }
        } else if (maxHeight < 560.dp || LocalDensity.current.fontScale > 1.3f) {
            val stageHeight = (maxHeight * .48f).coerceIn(145.dp, 310.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                header()
                MediaStage(media, model.next, Modifier.fillMaxWidth().height(stageHeight), false, true, model, fullscreenToggle, decide)
                actions(Modifier.fillMaxWidth())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                header()
                MediaStage(media, model.next, Modifier.fillMaxWidth().weight(1f), false, true, model, fullscreenToggle, decide)
                actions(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun MediaStage(
    media: Media, next: List<Media>, modifier: Modifier, fullscreen: Boolean, swipeEnabled: Boolean,
    settings: CleanerModel, fullscreenToggle: () -> Unit, decide: (Decision) -> Unit
) {
    val loader = LocalLoader.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val onToggle by rememberUpdatedState(fullscreenToggle)
    val onDecision by rememberUpdatedState(decide)
    val reversed = settings.enabled("Reverse swipe directions")
    key(media.key) {
        var zoom by rememberSaveable { mutableFloatStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        var drag by remember { mutableFloatStateOf(0f) }
        var settling by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        BoxWithConstraints(modifier.clip(RoundedCornerShape(if (fullscreen) 0.dp else 15.dp)).background(stageBackground)) {
            val width = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
            val height = with(density) { maxHeight.roundToPx() }.coerceAtLeast(1)
            val swipeThreshold = with(density) { 90.dp.toPx() }
            LaunchedEffect(next, width, height) {
                val requests = next.map {
                    loader.enqueue(ImageRequest.Builder(context).data(it.uri).size(width, height)
                        .memoryCacheKey(it.key + ":fit").build())
                }
                try { kotlinx.coroutines.awaitCancellation() } finally { requests.forEach { it.dispose() } }
            }
            val inDrag = drag != 0f
            if (inDrag && next.isNotEmpty()) {
                Thumbnail(next.first(), Modifier.fillMaxSize().graphicsLayer { alpha = .52f }, fit = true)
            }
            fun settle(target: Float, decision: Decision?) {
                settling = true
                scope.launch {
                    Animatable(drag).animateTo(target, tween(240, easing = stageEase)) { drag = value }
                    if (decision != null) onDecision(decision)
                    drag = 0f
                    settling = false
                }
            }
            val gesture = Modifier.pointerInput(fullscreen, swipeEnabled, reversed) {
                detectTapGestures(onTap = { if (!settling && zoom == 1f) onToggle() }, onDoubleTap = {
                    if (!settling) { zoom = if (zoom == 1f) 2.5f else 1f; pan = Offset.Zero }
                })
            }.pointerInput(fullscreen, swipeEnabled, reversed, width, height) {
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    var mode = 0
                    var position = first.position
                    var usedPinch = false
                    var finished = false
                    while (!finished) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) { finished = true; continue }
                        if (settling) continue
                        if (event.changes.any { it.isConsumed } && mode == 0) { finished = true; continue }
                        val active = pressed.first()
                        val delta = active.position - position
                        if (pressed.size > 1 || zoom > 1.01f || usedPinch) {
                            usedPinch = true
                            mode = 2
                            drag = 0f
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                            if (zoom < 1.01f) zoom = 1f
                            val bounds = Offset(width * (zoom - 1f) / 2f, height * (zoom - 1f) / 2f)
                            val nextPan = pan + event.calculatePan()
                            pan = Offset(nextPan.x.coerceIn(-bounds.x, bounds.x), nextPan.y.coerceIn(-bounds.y, bounds.y))
                            event.changes.forEach { it.consume() }
                        } else if (swipeEnabled && pressed.size == 1) {
                            val distance = active.position - first.position
                            if (mode == 0 && abs(distance.x) > viewConfiguration.touchSlop && abs(distance.x) > abs(distance.y)) {
                                mode = 1
                                drag = distance.x
                                active.consume()
                            } else if (mode == 1) {
                                drag += delta.x
                                active.consume()
                            }
                        }
                        position = active.position
                    }
                    if (mode == 1) {
                        val decision = if (abs(drag) > swipeThreshold) {
                            if ((drag > 0) != reversed) Decision.KEEP else Decision.MARK
                        } else null
                        settle(if (decision == null) 0f else if (drag > 0) width * 1.2f else -width * 1.2f, decision)
                    }
                }
            }
            Box(Modifier.fillMaxSize().then(gesture)) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    translationX = drag
                    rotationZ = drag / density.density * .025f
                }) {
                    val image = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y
                    }
                    if (media.video) Video(media, image, settings, showHint = !fullscreen && settings.enabled("Swipe labels"))
                    else Thumbnail(media, image, fit = true, details = true)
                    Row(Modifier.align(Alignment.TopStart).padding(10.dp).background(Color(0xb3101014), CircleShape)
                        .border(1.dp, Color(0x33ffffff), CircleShape).padding(horizontal = 9.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (media.video) Glyph.VIDEO else Glyph.IMAGE, Color.White, 13)
                        Label(if (media.video) "Video" else "Photo", 10, Color.White)
                    }
                    if (abs(drag) > 10f && settings.enabled("Swipe labels")) {
                        val keep = (drag > 0) != reversed
                        val tint = if (keep) Color(0xff8ef0c2) else Color(0xffff8e98)
                        Box(Modifier.fillMaxSize().background((if (keep) green else red).copy(alpha = (abs(drag) / 650).coerceAtMost(.28f))),
                            contentAlignment = Alignment.Center) {
                            Row(Modifier.graphicsLayer { rotationZ = -8f; alpha = (abs(drag) / (swipeThreshold * 1.7f)).coerceAtMost(.92f) }
                                .border(3.dp, tint, RoundedCornerShape(12.dp)).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(if (keep) Glyph.DOUBLE else Glyph.TRASH, tint, 25)
                                Label(if (keep) "KEEP" else "DELETE", 21, tint, 800)
                            }
                        }
                    }
                }
                if (!fullscreen && !media.video && settings.enabled("Swipe labels")) {
                    Label("Swipe to sort", 10, Color(0xaaffffff), modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(9.dp).background(Color(0x73111111), CircleShape).padding(horizontal = 9.dp, vertical = 4.dp))
                }
            }
            if (fullscreen) IconAction(Glyph.CLOSE, "Close fullscreen", Modifier.align(Alignment.TopEnd).padding(12.dp),
                tint = Color.White, fill = Color(0xc017171b), outline = Color(0x55ffffff), action = onToggle)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Video(media: Media, image: Modifier, settings: CleanerModel, showHint: Boolean) {
    val player = LocalPlayer.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var playing by remember(media.key) { mutableStateOf(false) }
    var muted by rememberSaveable(media.key) { mutableStateOf(settings.enabled("Start muted")) }
    var error by remember(media.key) { mutableStateOf(false) }
    var position by rememberSaveable(media.key) { mutableLongStateOf(0L) }
    var duration by remember(media.key) { mutableLongStateOf(media.duration) }
    var scrubbing by remember { mutableStateOf(false) }
    val auto = settings.enabled("Autoplay videos")
    val loop = settings.enabled("Loop videos")
    DisposableEffect(media.key, player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlayerError(failure: PlaybackException) { error = true }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
        }
        lifecycle.addObserver(observer)
        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(media.uri), position)
        player.volume = if (muted) 0f else 1f
        player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        player.prepare()
        player.playWhenReady = auto
        onDispose {
            position = player.currentPosition
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.stop()
            player.clearMediaItems()
        }
    }
    LaunchedEffect(muted, loop) {
        player.volume = if (muted) 0f else 1f
        player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }
    LaunchedEffect(player, media.key) {
        while (true) {
            if (!scrubbing) position = player.currentPosition
            if (player.duration > 0) duration = player.duration
            delay(180)
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (error) Thumbnail(media, image, fit = true, details = true)
        else AndroidView(
            factory = { context -> (LayoutInflater.from(context).inflate(R.layout.player, null) as PlayerView).apply {
                this.player = player
                isClickable = false
                isFocusable = false
                setKeepContentOnPlayerReset(false)
            } },
            modifier = image,
            onRelease = { it.player = null }
        )
        if (error) Label("This video can’t be played", 12, Color.White, modifier = Modifier.align(Alignment.Center)
            .background(Color(0xc017171b), RoundedCornerShape(10.dp)).padding(8.dp))
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(11.dp)) {
            if (showHint) Label("Swipe to sort", 10, Color(0xaaffffff), modifier = Modifier.align(Alignment.CenterHorizontally)
                .padding(bottom = 3.dp).background(Color(0x73111111), CircleShape).padding(4.dp))
            Row(Modifier.fillMaxWidth().background(Color(0xc0101014), RoundedCornerShape(12.dp)).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconAction(if (playing) Glyph.PAUSE else Glyph.PLAY, if (playing) "Pause video" else "Play video",
                    tint = Color(0xff111111), fill = Color.White, size = 18, hit = 39) {
                    if (!error) { if (playing) player.pause() else player.play() }
                }
                Label(timeLabel(position), 9, Color.White)
                Slider(position.coerceIn(0, duration.coerceAtLeast(1)).toFloat(), {
                    scrubbing = true
                    position = it.toLong()
                }, Modifier.weight(1f).semantics { contentDescription = "Video timeline" },
                    enabled = !error && duration > 0, valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                    onValueChangeFinished = { player.seekTo(position); scrubbing = false },
                    colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent))
                Label(timeLabel(duration), 9, Color.White)
                IconAction(if (muted) Glyph.MUTE else Glyph.VOLUME, if (muted) "Unmute" else "Mute",
                    tint = Color.White, size = 17, hit = 40) { muted = !muted }
            }
        }
    }
}
