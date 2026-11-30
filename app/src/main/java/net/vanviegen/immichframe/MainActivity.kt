package net.vanviegen.immichframe

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(frameColors) {
                var settings by remember { mutableStateOf(Settings.load(this)) }
                var playing by remember { mutableStateOf(settings.configured) }
                var awake by remember { mutableStateOf(true) }
                // A sleep asked for lasts until a tap, or with a schedule until its next window starts.
                var sleepUntil by remember { mutableStateOf<LocalDateTime?>(null) }
                LaunchedEffect(settings) {
                    while (true) {
                        val now = LocalDateTime.now()
                        awake = settings.awake(now)
                        if (sleepUntil?.let { now >= it } == true) sleepUntil = null
                        if (!awake) settings.nextStart(now)?.let { WakeReceiver.schedule(this@MainActivity, it) }
                        delay(30_000)
                    }
                }
                // Powering off: what the screen says instead of the slideshow, kept lit to be read until unplugged.
                var off by remember { mutableStateOf<String?>(null) }
                var confirmOff by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                if (confirmOff) AlertDialog(
                    onDismissRequest = { confirmOff = false },
                    title = { Text("Power off?") },
                    text = { Text("The frame stops and makes its storage read-only, so that it can be unplugged safely. Plugging it back in starts it again.") },
                    confirmButton = {
                        TextButton({
                            confirmOff = false
                            off = "Powering off…"
                            scope.launch {
                                runCatching { withContext(Dispatchers.IO) { PowerOff.halt() } }
                                    .onSuccess { off = "You can unplug the frame now." }
                                    .onFailure {
                                        off = null
                                        Toast.makeText(this@MainActivity, "Can't power off: ${it.message}", Toast.LENGTH_LONG).show()
                                    }
                            }
                        }) { Text("Power off") }
                    },
                    dismissButton = { TextButton({ confirmOff = false }) { Text("Cancel") } },
                )
                val dark = playing && off == null && (sleepUntil != null || !awake)
                LaunchedEffect(playing, dark) { immersive(playing, dark) }
                if (off != null) Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
                    Text(off!!, color = Color.White.copy(alpha = .8f), fontSize = 24.sp)
                }
                else if (playing) {
                    BackHandler { playing = false }
                    // Asleep: a black screen, which the system's screen timeout turns off. A tap ends a sleep
                    // asked for; outside the schedule's hours it opens the settings.
                    if (!dark) Slideshow(settings, { playing = false }, {
                        val end = if (settings.schedule) settings.nextStart(LocalDateTime.now()) else null
                        end?.let { WakeReceiver.schedule(this@MainActivity, it) }
                        sleepUntil = end ?: LocalDateTime.MAX
                    }, if (PowerOff.available) ({ confirmOff = true }) else null)
                    else Box(Modifier.fillMaxSize().background(Color.Black).clickable { if (sleepUntil != null) sleepUntil = null else playing = false })
                } else {
                    Config(settings) { settings = it; playing = true }
                }
            }
        }
    }

    private fun immersive(on: Boolean, dark: Boolean) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (on) c.hide(WindowInsetsCompat.Type.systemBars()) else c.show(WindowInsetsCompat.Type.systemBars())
        if (on && !dark) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            screenBrightness = if (dark) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }

    // While another app covers the frame, float a button that brings it back.
    override fun onStart() { super.onStart(); ReturnButton.hide(this) }
    override fun onStop() { super.onStop(); ReturnButton.show(this) }
}
