package net.vanviegen.reframe

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import kotlin.math.min
import android.content.Intent
import kotlin.random.Random

private val shadowed = TextStyle(color = Color.White, shadow = Shadow(Color.Black.copy(alpha = .6f), Offset(0f, 2f), 8f))

/** Full-screen slideshow. [onSettings], [onSleep] and [onPowerOff] are null in the screensaver, which can do none of them. */
@Composable
fun Slideshow(s: Settings, onSettings: (() -> Unit)?, onSleep: (() -> Unit)?, onPowerOff: (() -> Unit)?) {
    val context = LocalContext.current
    val api = remember(s.server, s.apiKey) { Immich(s.server, s.apiKey) }
    val loader = remember(s.apiKey, s.cachePercent) { Immich.imageLoader(context, s.apiKey, s.cachePercent) }
    // Up here, not in the auto-hiding controls, so its dialog outlives them.
    val openSystem = rememberSystemScreenOpener()
    var photos by remember { mutableStateOf<List<Photo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableIntStateOf(0) }
    // Until photos arrive, retry with growing pauses: after a boot, Wi-Fi and the clock (which TLS needs) take a
    // while. After that, reload every few hours so photos added in Immich show up; a failed reload keeps the old list.
    LaunchedEffect(s) {
        var failures = 0
        while (true) {
            runCatching { withContext(Dispatchers.IO) { api.photos(s) { loaded = it } } }
                .onSuccess { if (it.isEmpty()) error = "No photos found in the selected albums or people." else { photos = it; error = null } }
                .onFailure { error = it.message ?: it.toString() }
            if (photos == null) delay(min(5_000L * ++failures, 30_000L))
            else if (s.refreshHours == 0) break
            else delay(s.refreshHours * 3_600_000L)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val list = photos
        if (list != null) Player(s, api, loader, list, onSettings, onSleep, onPowerOff, openSystem)
        else {
            Column(Modifier.align(Alignment.Center).padding(32.dp).widthIn(max = 520.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Color.White.copy(alpha = .7f), strokeWidth = 3.dp)
                Spacer(Modifier.height(20.dp))
                Text(
                    when { error != null -> "Can't load photos yet, retrying…"; loaded == 0 -> "Loading photos…"; else -> "Loading photos… %,d".format(loaded) },
                    color = Color.White.copy(alpha = .8f), fontSize = 18.sp
                )
                error?.let { Text(it, Modifier.padding(top = 8.dp), color = Color.White.copy(alpha = .5f), fontSize = 14.sp, textAlign = TextAlign.Center) }
            }
            Actions(onSettings, onSleep, onPowerOff, openSystem, Modifier.align(Alignment.TopStart).padding(24.dp))
        }
    }
}

private val navigationKeys = setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown, Key.DirectionCenter, Key.Enter)

@Composable
private fun Player(s: Settings, api: Immich, loader: coil.ImageLoader, photos: List<Photo>, onSettings: (() -> Unit)?, onSleep: (() -> Unit)?, onPowerOff: (() -> Unit)?, openSystem: (Intent) -> Unit) {
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(false) }
    var controlsTouched by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(0f) }
    val users = remember { mutableStateMapOf<String, User>() }
    val faces = remember { mutableStateMapOf<String, Rect?>() }
    val config = LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    val slides = remember(photos, s.pairs, landscape) { slides(photos, s.pairs, landscape) }
    val slide = slides[index.mod(slides.size)]
    fun go(delta: Int) { index += delta; controlsTouched++ }

    // Preload the next slide (and faces) so the transition never shows an empty frame.
    LaunchedEffect(index, slides) {
        val next = slides[(index + 1).mod(slides.size)].map { it.id }
        for (id in next) loader.enqueue(ImageRequest.Builder(context).data(api.previewUrl(id)).build())
        if (s.framing != Framing.WHOLE) for (id in slide.map { it.id } + next) if (id !in faces) {
            // No faces where the key may not read them (face.read) or the server can't be reached.
            val found = runCatching { withContext(Dispatchers.IO) { api.faces(id) } }.getOrNull()
            ensureActive() // A lookup cut short by a swipe found nothing: leave it to the next one.
            faces[id] = found
        }
        if (s.showAvatar) for (owner in slide.map { it.ownerId }) if (owner !in users) runCatching {
            users[owner] = withContext(Dispatchers.IO) { api.user(owner) }
        }
    }
    LaunchedEffect(index, paused) {
        progress.snapTo(0f)
        if (s.seconds > 0 && !paused) {
            progress.animateTo(1f, tween(s.seconds * 1000, easing = LinearEasing))
            index++
        }
    }
    LaunchedEffect(controls, controlsTouched) { if (controls) { delay(5000); controls = false } }

    val focus = remember { FocusRequester() }
    // Controls opened with a remote's keys get focus, for the keys to move through them; Back closes them.
    var byKeys by remember { mutableStateOf(false) }
    val controlsFocus = remember { FocusRequester() }
    LaunchedEffect(controls) { if (!controls) focus.requestFocus() else if (byKeys) controlsFocus.requestFocus() }
    BackHandler(controls && byKeys) { controls = false }
    Box(
        Modifier.fillMaxSize()
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { if (controls) controlsTouched++; false }
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                // While the controls show, the arrow keys and Center are theirs, to move between and press them.
                if (controls && e.key in navigationKeys) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionLeft, Key.MediaPrevious -> go(-1)
                    Key.DirectionRight, Key.MediaNext -> go(1)
                    Key.DirectionCenter, Key.Enter, Key.DirectionUp, Key.DirectionDown -> { byKeys = true; controls = true }
                    Key.MediaPlayPause, Key.Spacebar -> paused = !paused
                    Key.Menu -> onSettings?.invoke()
                    else -> return@onKeyEvent false
                }
                true
            }
            .pointerInput(Unit) { detectTapGestures { byKeys = false; controls = !controls; controlsTouched++ } }
            .pointerInput(Unit) {
                var dx = 0f
                detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
                    if (abs(dx) > 60.dp.toPx()) go(if (dx < 0) 1 else -1)
                }) { _, d -> dx += d }
            }
    ) {
        val fade = if (s.fadeMs > 0) tween<Float>(s.fadeMs) else snap()
        Crossfade(index, animationSpec = fade, label = "photo") { i ->
            val shown = slides[i.mod(slides.size)]
            if (shown.size == 1) Slide(s, api, loader, shown[0], faces, users)
            else {
                // Ken Burns would zoom the halves out of step, so pairs stand still.
                val still = s.copy(kenBurns = false)
                if (landscape) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (p in shown) Box(Modifier.weight(1f)) { Slide(still, api, loader, p, faces, users) }
                }
                else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (p in shown) Box(Modifier.weight(1f)) { Slide(still, api, loader, p, faces, users) }
                }
            }
        }

        if (s.showClock || s.showToday) Clock(s, Modifier.align(Alignment.TopEnd).padding(32.dp))

        if (s.showProgress && s.seconds > 0) Box(
            Modifier.align(Alignment.BottomStart).fillMaxWidth(progress.value).height(3.dp)
                .background(Color.White.copy(alpha = .55f))
        )

        AnimatedVisibility(controls, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .35f))) {
                Row(Modifier.align(Alignment.TopStart).padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Actions(onSettings, onSleep, onPowerOff, openSystem, Modifier.padding(end = 16.dp))
                    Text("${index.mod(slides.size) + 1} / ${slides.size}", style = shadowed, fontSize = 16.sp)
                }
                RoundButton(Icons.Rounded.ChevronLeft, "Previous", { go(-1) }, Modifier.align(Alignment.CenterStart).padding(24.dp))
                RoundButton(Icons.Rounded.ChevronRight, "Next", { go(1) }, Modifier.align(Alignment.CenterEnd).padding(24.dp))
                RoundButton(
                    if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (paused) "Play" else "Pause",
                    { paused = !paused; controlsTouched++ }, Modifier.align(Alignment.Center).focusRequester(controlsFocus), big = true
                )
            }
        }
    }
}

@Composable
private fun Slide(s: Settings, api: Immich, loader: coil.ImageLoader, photo: Photo, faces: Map<String, Rect?>, users: Map<String, User>) {
    val url = api.previewUrl(photo.id)
    var imageSize by remember(photo.id) { mutableStateOf<Size?>(null) }
    var failed by remember(photo.id) { mutableStateOf<String?>(null) }
    // Wait for the face data where cropping needs it, so the crop doesn't jump once it arrives.
    val facesKnown = s.framing == Framing.WHOLE || photo.id in faces
    val t = remember { Animatable(0f) }
    LaunchedEffect(photo.id, imageSize != null && facesKnown) {
        if (s.kenBurns && imageSize != null && facesKnown) {
            t.animateTo(1f, tween((if (s.seconds > 0) s.seconds * 1000 else 30_000) + s.fadeMs * 2, easing = LinearEasing))
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val frame = imageSize?.takeIf { facesKnown }?.let { frame(s.framing, it, screen, faces[photo.id], photo.id) }
        // Blurred (where Android can blur), cropped copy fills the bars beside photos shown whole.
        if (frame?.fill == false && android.os.Build.VERSION.SDK_INT >= 31) {
            AsyncImage(url, null, loader, Modifier.fillMaxSize().blur(48.dp).graphicsLayer { alpha = .55f }, contentScale = ContentScale.Crop)
        }
        AsyncImage(
            url, photo.caption.ifEmpty { null }, loader,
            Modifier.fillMaxSize().graphicsLayer {
                alpha = if (frame == null) 0f else 1f
                // Ken Burns only on cropped photos: zooming a whole one would scale its borders too.
                if (frame?.fill == true && s.kenBurns) {
                    scaleX = 1f + (ZOOM - 1f) * t.value; scaleY = scaleX
                    transformOrigin = frame.origin
                }
            },
            alignment = frame?.alignment ?: Alignment.Center,
            contentScale = if (frame?.fill == true) ContentScale.Crop else ContentScale.Fit,
            onSuccess = { imageSize = it.painter.intrinsicSize },
            onError = {
                val e = it.result.throwable
                failed = if ((e as? coil.network.HttpException)?.response?.code == 403)
                    "The server refused it (403): the API key probably lacks the asset.view permission." else e.toString()
            }
        )
        failed?.let { Text("Couldn't load this photo:\n$it", Modifier.align(Alignment.Center).padding(32.dp), color = Color.White.copy(alpha = .6f), fontSize = 14.sp, textAlign = TextAlign.Center) }
        val user = users[photo.ownerId]
        val date = photo.date?.takeIf { s.showDate }?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
        val details = listOfNotNull(date, photo.location.takeIf { s.showLocation && it.isNotEmpty() }).joinToString("  ·  ")
        val caption = photo.caption.takeIf { s.showCaption && it.isNotBlank() }
        if (details.isNotEmpty() || caption != null || (s.showAvatar && user != null)) {
            Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .6f))))
                    .padding(start = 40.dp, end = 40.dp, top = 80.dp, bottom = 36.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s.showAvatar && user != null) {
                        AsyncImage(
                            api.avatarUrl(user.id), user.name, loader,
                            Modifier.padding(end = 16.dp).size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = .2f)),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Column {
                        if (caption != null) Text(
                            caption, style = shadowed, fontSize = 26.sp, fontWeight = FontWeight.Medium,
                            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.dp)
                        )
                        val sub = listOfNotNull(user?.name?.takeIf { s.showAvatar }, details.ifEmpty { null }).joinToString("  ·  ")
                        if (sub.isNotEmpty()) Text(sub, style = shadowed, fontSize = 17.sp, color = Color.White.copy(alpha = .85f), letterSpacing = .3.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Clock(s: Settings, modifier: Modifier) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(1000L - System.currentTimeMillis() % 1000) } }
    Column(modifier, horizontalAlignment = Alignment.End) {
        if (s.showClock) Text(
            now.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)), style = shadowed,
            fontSize = 64.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp
        )
        if (s.showToday) Text(
            now.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), style = shadowed,
            fontSize = 20.sp, color = Color.White.copy(alpha = .85f)
        )
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, big: Boolean = false) {
    // A ring shows where a remote's keys are, as the focus highlight barely shows over a photo.
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    FilledIconButton(
        onClick, modifier.size(if (big) 80.dp else 56.dp).then(if (focused) Modifier.border(3.dp, Color.White, CircleShape) else Modifier),
        colors = IconButtonDefaults.filledIconButtonColors(Color.Black.copy(alpha = .45f), Color.White),
        interactionSource = interaction
    ) { Icon(icon, label, Modifier.size(if (big) 44.dp else 30.dp)) }
}

/** Settings, Android's settings, sleep and power off, where the slideshow runs as an app rather than a screensaver. */
@Composable
private fun Actions(onSettings: (() -> Unit)?, onSleep: (() -> Unit)?, onPowerOff: (() -> Unit)?, openSystem: (Intent) -> Unit, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onSettings != null) RoundButton(Icons.Rounded.Settings, "Settings", onSettings)
        if (onSleep != null) RoundButton(Icons.Rounded.Bedtime, "Sleep", onSleep)
        if (onSettings != null) RoundButton(Icons.Rounded.Android, "Android settings", {
            openSystem(Intent(android.provider.Settings.ACTION_SETTINGS))
        })
        if (onPowerOff != null) RoundButton(Icons.Rounded.PowerSettingsNew, "Power off", onPowerOff)
    }
}

/**
 * Groups [photos] into slides. With [pairs], a photo in the wrong orientation for the screen (portrait on a
 * [landscape] one, or the other way round) takes the next such photo along, which is then skipped where it was.
 */
private fun slides(photos: List<Photo>, pairs: Boolean, landscape: Boolean): List<List<Photo>> {
    if (!pairs) return photos.map { listOf(it) }
    fun wrong(p: Photo) = p.aspect != null && if (landscape) p.aspect < 1 else p.aspect > 1
    val taken = BooleanArray(photos.size)
    var partner = 0
    return photos.indices.mapNotNull { i ->
        if (taken[i]) return@mapNotNull null
        if (!wrong(photos[i])) return@mapNotNull listOf(photos[i])
        // Partners are found in order, so the search can resume where the last one ended.
        partner = maxOf(partner, i + 1)
        while (partner < photos.size && !wrong(photos[partner])) partner++
        if (partner == photos.size) return@mapNotNull listOf(photos[i])
        taken[partner] = true
        listOf(photos[i], photos[partner++])
    }
}

/** How far Ken Burns zooms in over a photo's time on screen. */
private const val ZOOM = 1.25f

private class Frame(val fill: Boolean, val alignment: Alignment, val origin: TransformOrigin)

/**
 * Where a photo of [image] size goes on [screen]. A cropped photo is aligned to keep [faces] (fractions of the
 * image) in view, and gets a zoom origin that makes them drift towards the middle as Ken Burns zooms in.
 */
private fun frame(framing: Framing, image: Size, screen: Size, faces: Rect?, id: String): Frame {
    val aspect = image.width / image.height
    val screenAspect = screen.width / screen.height
    val fill = when (framing) {
        Framing.WHOLE -> false
        Framing.FILL -> true
        Framing.SMART -> min(aspect / screenAspect, screenAspect / aspect) >= .6f
    }
    if (!fill) return Frame(false, Alignment.Center, TransformOrigin.Center)
    val rnd = Random(id.hashCode())
    val focus = faces?.center ?: Offset(.5f, .4f)
    // Per axis: the alignment bias that centers the focus as far as the crop allows, and the zoom origin.
    fun axis(focus: Float, visible: Float): Pair<Float, Float> {
        val start = (focus - visible / 2).coerceIn(0f, 1 - visible)
        val bias = if (visible < 1) 2 * start / (1 - visible) - 1 else 0f
        val onScreen = (focus - start) / visible
        // Zooming about origin o by ZOOM moves screen point p to o + ZOOM * (p - o): solve for p ending mid-screen.
        val origin = if (faces == null) .2f + .6f * rnd.nextFloat() else ((ZOOM * onScreen - .5f) / (ZOOM - 1)).coerceIn(0f, 1f)
        return bias to origin
    }
    // The visible part of the image per axis, from the aspects: exactly 1 on the axis that fits.
    val (bx, ox) = axis(focus.x, min(1f, screenAspect / aspect))
    val (by, oy) = axis(focus.y, min(1f, aspect / screenAspect))
    return Frame(true, BiasAlignment(bx, by), TransformOrigin(ox, oy))
}
