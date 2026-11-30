package net.vanviegen.immichframe

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * A floating button over other apps that brings the frame back. Photo frames often have neither a home nor a
 * back button, so without it Android's own screens (settings, the home app chooser) can't be left.
 */
object ReturnButton {
    private var view: View? = null

    fun allowed(context: Context) = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(context)

    private fun bringBack(context: Context) = context.startActivity(
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
    )

    fun show(context: Context) {
        val c = context.applicationContext
        if (view != null || !allowed(c)) return
        val size = (56 * c.resources.displayMetrics.density).toInt()
        val v = ImageView(c).apply {
            setImageResource(R.mipmap.ic_launcher)
            alpha = .85f
            setOnClickListener { bringBack(c) }
            setOnLongClickListener { hide(c); true } // For when it's in the way of another app.
        }
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(size, size, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.BOTTOM or Gravity.START; x = size / 2; y = size / 2 }
        runCatching { (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(v, params); view = v }
    }

    fun hide(context: Context) {
        view?.let { runCatching { (context.applicationContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(it) } }
        view = null
    }

    /** Opens Android's "display over other apps" screen, and returns from it by itself once that is allowed. */
    fun request(context: Context) {
        val c = context.applicationContext
        c.open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))
        val handler = Handler(Looper.getMainLooper())
        var tries = 300
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (allowed(c)) bringBack(c) else if (--tries > 0) handler.postDelayed(this, 1000)
            }
        }, 1000)
    }
}

/** Opens one of Android's own screens; where no return button could bring the frame back from it, asks first. */
@Composable
fun rememberSystemScreenOpener(): (Intent) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<Intent?>(null) }
    pending?.let { intent ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Allow a way back first?") },
            text = {
                Text(
                    "Without home or back buttons, Android's own screens can't be left again. A return button floating " +
                        "over them brings you back here. It needs \"display over other apps\"; this app returns by itself " +
                        "once that is allowed."
                )
            },
            confirmButton = { TextButton({ pending = null; ReturnButton.request(context) }) { Text("Allow return button") } },
            dismissButton = { TextButton({ pending = null; context.open(intent) }) { Text("Open anyway") } },
        )
    }
    return { intent -> if (ReturnButton.allowed(context)) context.open(intent) else pending = intent }
}
