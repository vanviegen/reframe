package net.vanviegen.reframe

import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings.ACTION_DREAM_SETTINGS
import android.provider.Settings.ACTION_SETTINGS
import android.provider.Settings.Secure
import androidx.core.content.ContextCompat
import android.text.format.Formatter
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

val frameColors = darkColorScheme(
    primary = Color(0xFF9FA8FF), onPrimary = Color(0xFF101850), primaryContainer = Color(0xFF2E3A8C),
    onPrimaryContainer = Color(0xFFDDE0FF), secondaryContainer = Color(0xFF2A2D3E),
    background = Color(0xFF0E0F14), surface = Color(0xFF0E0F14), surfaceContainer = Color(0xFF181A22),
    surfaceContainerHigh = Color(0xFF20222C),
)

private val secondsOptions = listOf(0, 5, 10, 15, 20, 30, 45, 60, 120, 300, 600)
private val refreshOptions = listOf(0, 1, 2, 4, 8, 12, 24)
private val fadeOptions = listOf(0, 250, 500, 1000, 1500, 2000, 3000, 5000)
private val cacheOptions = listOf(1, 2, 5, 10, 25, 50, 80)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Config(initial: Settings, onStart: (Settings) -> Unit) {
    val context = LocalContext.current
    var s by remember { mutableStateOf(initial) }
    fun update(n: Settings) { s = n; n.save(context) }

    var albums by remember { mutableStateOf<List<Album>?>(null) }
    var people by remember { mutableStateOf<List<Person>?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var connected by remember { mutableStateOf(false) }
    var connectAttempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(connectAttempt) {
        if (s.server.isBlank() || s.apiKey.isBlank()) return@LaunchedEffect
        status = "Connecting…"; connected = false
        runCatching {
            withContext(Dispatchers.IO) { Immich(s.server, s.apiKey).run {
                val a = albums()
                Triple(me(), a, people()).also { a.firstNotNullOfOrNull { it.thumbId }?.let(::probeThumbnail) }
            } }
        }.onSuccess { (me, a, p) ->
            albums = a; people = p; connected = true; status = "Connected as ${me.name}"
        }.onFailure { status = it.message ?: it.toString() }
    }
    val api = remember(s.server, s.apiKey) { Immich(s.server, s.apiKey) }
    // The cache size as it was: another size would open a second cache on the same directory.
    val loader = remember(s.apiKey) { Immich.imageLoader(context, s.apiKey, initial.cachePercent) }

    val focus = LocalFocusManager.current
    val done = KeyboardActions(onDone = { focus.clearFocus() })
    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { Text("Reframe", fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = {
                    if (s.configured) Button({ onStart(s) }, Modifier.padding(end = 12.dp)) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Start slideshow")
                    }
                }
            )
        }
    ) { pad ->
        Column(
            // Tapping anywhere outside a text field hides the keyboard: frames often have no back button.
            Modifier.padding(pad).fillMaxSize().pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Section("Server", Icons.Rounded.Dns) {
                OutlinedTextField(
                    s.server, { update(s.copy(server = it)) }, Modifier.fillMaxWidth().remoteEditable(),
                    label = { Text("Immich address") }, placeholder = { Text("https://photos.example.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)
                )
                var showKey by remember { mutableStateOf(false) }
                OutlinedTextField(
                    s.apiKey, { update(s.copy(apiKey = it.trim())) }, Modifier.fillMaxWidth().remoteEditable(),
                    label = { Text("API key") }, singleLine = true,
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); connectAttempt++ }),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton({ showKey = !showKey }) {
                            Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Show key")
                        }
                    }
                )
                Text(
                    "Create a key in Immich under Account settings → API keys → New API key. " +
                        "Give it these permissions: asset.read, asset.view, album.read, person.read, face.read, user.read and userProfileImage.read.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        {
                            context.open(Intent(Intent.ACTION_VIEW, Uri.parse("${normalizeServer(s.server)}/user-settings?isOpen=api-keys")))
                        },
                        enabled = s.server.isNotBlank()
                    ) {
                        Icon(Icons.Rounded.OpenInBrowser, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text("Open API key page")
                    }
                    Button({ connectAttempt++ }, enabled = s.server.isNotBlank() && s.apiKey.isNotBlank()) { Text("Connect") }
                }
                status?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.Info, null, Modifier.size(18.dp),
                            tint = if (connected) Color(0xFF7BD88F) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Section("Photos", Icons.Rounded.PhotoLibrary) {
                Toggle("All photos", "Show the whole library", s.allPhotos) { update(s.copy(allPhotos = it)) }
                if (!s.allPhotos) {
                    if (!connected) Text("Connect to choose albums and people.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    var filter by remember { mutableStateOf("") }
                    fun matches(name: String) = name.contains(filter.trim(), ignoreCase = true)
                    if (connected) OutlinedTextField(
                        filter, { filter = it }, Modifier.fillMaxWidth().remoteEditable(), placeholder = { Text("Filter albums and people") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true, keyboardActions = done,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        trailingIcon = { if (filter.isNotEmpty()) IconButton({ filter = "" }) { Icon(Icons.Rounded.Close, "Clear") } }
                    )
                    albums?.filter { matches(it.name) }?.takeIf { it.isNotEmpty() }?.let { list ->
                        Label("Albums")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(list, { it.id }) { a ->
                                val on = a.id in s.albums
                                var failed by remember { mutableStateOf<String?>(null) }
                                Column(Modifier.width(132.dp).clip(RoundedCornerShape(16.dp))
                                    .clickable { update(s.copy(albums = if (on) s.albums - a.id else s.albums + a.id)) }
                                    .padding(bottom = 8.dp)) {
                                    Box {
                                        AsyncImage(
                                            a.thumbId?.let(api::thumbUrl), a.name, loader,
                                            Modifier.size(132.dp).clip(RoundedCornerShape(16.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier),
                                            contentScale = ContentScale.Crop,
                                            onError = { if (a.thumbId != null) failed = it.result.throwable.toString() }
                                        )
                                        if (on) Check(Modifier.align(Alignment.TopEnd).padding(8.dp))
                                    }
                                    Text(a.name, Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(failed ?: "${a.count} items", Modifier.padding(horizontal = 4.dp), maxLines = 4, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    people?.filter { matches(it.name) }?.takeIf { it.isNotEmpty() }?.let { list ->
                        Label("People")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(list, { it.id }) { p ->
                                val on = p.id in s.people
                                Column(Modifier.width(84.dp).clip(RoundedCornerShape(12.dp))
                                    .clickable { update(s.copy(people = if (on) s.people - p.id else s.people + p.id)) },
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box {
                                        AsyncImage(
                                            api.personUrl(p.id), p.name, loader,
                                            Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
                                            contentScale = ContentScale.Crop
                                        )
                                        if (on) Check(Modifier.align(Alignment.BottomEnd))
                                    }
                                    Text(p.name, Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    if (s.albums.isNotEmpty() && s.people.isNotEmpty()) Text(
                        "Photos from any selected album or person are shown.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Section("Playback", Icons.Rounded.Slideshow) {
                Choice("Order", Order.entries, s.order, { it.label }) { update(s.copy(order = it)) }
                Choice("Framing", Framing.entries, s.framing, { it.label }) { update(s.copy(framing = it)) }
                Text(
                    "Cropped photos keep the faces Immich found in view. Smart shows a photo whole when filling the screen would cut away much of it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Stepper("Time per photo", secondsOptions, s.seconds, { if (it == 0) "Off" else if (it < 60) "${it}s" else "${it / 60} min" }) {
                    update(s.copy(seconds = it))
                }
                Stepper("Transition fade", fadeOptions, s.fadeMs, { if (it == 0) "Off" else "%.2gs".format(it / 1000f) }) {
                    update(s.copy(fadeMs = it))
                }
                Stepper("Check for new photos", refreshOptions, s.refreshHours, { if (it == 0) "Off" else "Every ${it}h" }) {
                    update(s.copy(refreshHours = it))
                }
                Toggle("Ken Burns effect", "Slowly zoom in on cropped photos, drifting towards faces", s.kenBurns) { update(s.copy(kenBurns = it)) }
                Toggle("Pair up photos", "Show two portrait photos side by side on a landscape screen, or two landscape ones stacked on a portrait screen", s.pairs) { update(s.copy(pairs = it)) }
            }

            Section("Schedule", Icons.Rounded.Schedule) {
                Toggle("Only show during set hours", "Outside them the screen goes dark and turns off", s.schedule) { update(s.copy(schedule = it)) }
                if (s.schedule) {
                    val hours = (0..23).toList()
                    Stepper("From", hours, s.startHour, { "%02d:00".format(it) }) { update(s.copy(startHour = it)) }
                    Stepper("Until", hours, s.endHour, { "%02d:00".format(it) }) { update(s.copy(endHour = it)) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        java.time.DayOfWeek.values().forEach { d ->
                            val key = d.value.toString(); val on = key in s.days
                            FilterChip(on, { update(s.copy(days = if (on) s.days - key else s.days + key)) },
                                { Text(d.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())) })
                        }
                    }
                }
            }

            Section("Show", Icons.Rounded.Tune) {
                Toggle("Photo date", null, s.showDate) { update(s.copy(showDate = it)) }
                Toggle("Photo location", null, s.showLocation) { update(s.copy(showLocation = it)) }
                Toggle("Uploader", "Avatar and name of the photo's owner", s.showAvatar) { update(s.copy(showAvatar = it)) }
                Toggle("Caption", "The photo's description", s.showCaption) { update(s.copy(showCaption = it)) }
                Toggle("Current time", null, s.showClock) { update(s.copy(showClock = it)) }
                Toggle("Current date", null, s.showToday) { update(s.copy(showToday = it)) }
                Toggle("Progress bar", "A thin timer line along the bottom edge", s.showProgress) { update(s.copy(showProgress = it)) }
            }

            Section("Device", Icons.Rounded.Devices) {
                val pm = context.packageManager
                val home = ComponentName(context, "${context.packageName}.HomeAlias")
                var isHome by remember { mutableStateOf(pm.getComponentEnabledSetting(home) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) }
                Toggle("Use as home screen", "Start the slideshow instead of the launcher", isHome) {
                    pm.setComponentEnabledSetting(home,
                        if (it) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP)
                    isHome = it
                    // Newly enabled, the alias makes Android ask which home app to use (with Always / Just once).
                    if (it) context.open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
                }
                val openSystem = rememberSystemScreenOpener()
                // Some TVs have no screensaver picker. Granted WRITE_SECURE_SETTINGS (only adb can), the app sets itself.
                if (ContextCompat.checkSelfPermission(context, WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED) {
                    val resolver = context.contentResolver
                    val dream = ComponentName(context, SlideshowDream::class.java).flattenToShortString()
                    var isDream by remember { mutableStateOf(Secure.getString(resolver, "screensaver_components") == dream) }
                    Toggle("Use as screensaver", "Show the slideshow when the device is idle", isDream) {
                        Secure.putString(resolver, "screensaver_components",
                            if (it) dream else Secure.getString(resolver, "screensaver_default_component"))
                        if (it) Secure.putInt(resolver, "screensaver_enabled", 1)
                        isDream = it
                    }
                } else Link(
                    "Use as screensaver",
                    if (pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK))
                        "Pick Reframe in the system's screensaver settings. Where nothing opens, allow Reframe to set it with " +
                            "adb shell pm grant ${context.packageName} $WRITE_SECURE_SETTINGS"
                    else "Pick Reframe in the system's screensaver settings"
                ) { openSystem(Intent(ACTION_DREAM_SETTINGS)) }
                Link("Android settings", "Wi-Fi, display, date and time, default home app") { openSystem(Intent(ACTION_SETTINGS)) }
                val cacheRoom by produceState(0L) { value = withContext(Dispatchers.IO) { Immich.cacheRoom(context) } }
                Stepper("Photo cache, of free storage", cacheOptions, s.cachePercent,
                    { "$it% · ${Formatter.formatShortFileSize(context, cacheRoom / 100 * it)}" }) { update(s.copy(cachePercent = it)) }
                // Re-read whenever the app comes back, e.g. from Android's screen that grants it.
                var returnAllowed by remember { mutableStateOf(ReturnButton.allowed(context)) }
                LifecycleStartEffect(Unit) { returnAllowed = ReturnButton.allowed(context); onStopOrDispose {} }
                if (!returnAllowed) Link(
                    "Allow a return button",
                    "Without home or back buttons, Android's own screens can't be left. Allow \"display over other apps\" " +
                        "for a floating button that brings you back here; this app returns by itself once it's allowed."
                ) { ReturnButton.request(context) }
            }
        }
    }
}

fun Context.open(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/**
 * Compose opens the keyboard for any focused text field, so without a touch screen a wrapper takes the arrow keys'
 * focus, and hands it, and with it the keyboard, to the field itself only on Center.
 */
@Composable
private fun Modifier.remoteEditable(): Modifier {
    if (LocalContext.current.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)) return this
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    return onFocusChanged { selected = it.isFocused; if (!it.hasFocus) editing = false }
        .onKeyEvent {
            val open = !editing && it.type == KeyEventType.KeyDown && it.key in setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)
            if (open) { editing = true; field.requestFocus() }
            open
        }
        .focusable()
        .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, OutlinedTextFieldDefaults.shape) else Modifier)
        .focusProperties { canFocus = editing }
        .focusRequester(field)
}

@Composable
private fun Link(title: String, sub: String, onClick: () -> Unit) = ListItem(
    headlineContent = { Text(title) },
    supportingContent = { Text(sub) },
    trailingContent = { Icon(Icons.Rounded.OpenInNew, null) },
    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
)

@Composable
private fun Section(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(20.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(title: String, options: List<T>, value: T, label: (T) -> String, onChange: (T) -> Unit) {
    Label(title)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, o ->
            SegmentedButton(value == o, { onChange(o) }, SegmentedButtonDefaults.itemShape(i, options.size)) { Text(label(o), maxLines = 1) }
        }
    }
}

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Check(modifier: Modifier) = Icon(
    Icons.Rounded.CheckCircle, null,
    modifier.size(24.dp).background(MaterialTheme.colorScheme.onPrimary, CircleShape),
    tint = MaterialTheme.colorScheme.primary
)

@Composable
private fun Toggle(title: String, sub: String?, value: Boolean, onChange: (Boolean) -> Unit) = ListItem(
    headlineContent = { Text(title) },
    supportingContent = sub?.let { { Text(it) } },
    trailingContent = { Switch(value, onChange) },
    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { onChange(!value) }
)

@Composable
private fun Stepper(title: String, options: List<Int>, value: Int, format: (Int) -> String, onChange: (Int) -> Unit) {
    val i = options.indexOf(value).coerceAtLeast(0)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Text(format(options[i]), Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
        Slider(i.toFloat(), { onChange(options[it.roundToInt()]) }, valueRange = 0f..options.lastIndex.toFloat(), steps = options.size - 2)
    }
}
