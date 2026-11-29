package com.horizon.game

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.horizon.game.data.Platform
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import java.io.File
import java.security.MessageDigest

/**
 * Lecteur de jeux intégré à HORIZON. Charge le cœur libretro de la console (PSP, PS1, NES…)
 * et affiche le jeu dans l'application, avec commandes tactiles ou manette.
 * Les jeux sont ceux du joueur : HORIZON n'en fournit aucun.
 */
class PlayerActivity : ComponentActivity() {
    private var retro by mutableStateOf<GLRetroView?>(null)
    private var status by mutableStateOf("Préparation du jeu…")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val uri = Uri.parse(intent.getStringExtra("uri") ?: "")
        val title = intent.getStringExtra("title") ?: "Jeu"
        val platform = runCatching { Platform.valueOf(intent.getStringExtra("platform") ?: "") }.getOrNull()
        val coreLib = platform?.coreLib
        if (coreLib == null) { finish(); return }

        setContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                val r = retro
                if (r == null) {
                    Text(status, color = Color.White, fontSize = 16.sp, modifier = Modifier.align(Alignment.Center))
                } else {
                    AndroidView(factory = { r }, modifier = Modifier.fillMaxSize())
                    Controls(r, platform)
                    PadButton("✕", 0, null, Modifier.align(Alignment.TopCenter).padding(top = 6.dp), 36.dp) { finish() }
                }
            }
        }

        Thread {
            try {
                val rom = prepareRom(uri, title)
                val system = File(filesDir, "system").apply { mkdirs() }
                val saves = File(filesDir, "saves").apply { mkdirs() }
                runOnUiThread {
                    try {
                        val data = GLRetroViewData(this).apply {
                            coreFilePath = coreLib
                            gameFilePath = rom.absolutePath
                            systemDirectory = system.absolutePath
                            savesDirectory = saves.absolutePath
                        }
                        val view = GLRetroView(this, data)
                        lifecycle.addObserver(view)
                        retro = view
                    } catch (e: Throwable) {
                        status = "Impossible de démarrer ce jeu : ${e.message ?: "erreur du lecteur"}"
                    }
                }
            } catch (e: Throwable) {
                runOnUiThread { status = "Impossible de lire ce fichier : ${e.message ?: "erreur"}" }
            }
        }.start()
    }

    /** Copie le fichier choisi dans le stockage de l'application (une seule fois) : les cœurs lisent un vrai chemin. */
    private fun prepareRom(uri: Uri, title: String): File {
        var name = title
        var size = -1L
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) {
                it.getString(0)?.let { n -> name = n }
                size = it.getLong(1)
            }
        }
        val ext = name.substringAfterLast('.', "")
        val key = MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray())
            .take(6).joinToString("") { "%02x".format(it) }
        val dir = File(filesDir, "roms").apply { mkdirs() }
        val out = File(dir, if (ext.isNotEmpty()) "$key.$ext" else key)
        if (out.exists() && (size <= 0 || out.length() == size)) return out
        val tmp = File(dir, "$key.part")
        contentResolver.openInputStream(uri)!!.use { input ->
            tmp.outputStream().use { o ->
                val buf = ByteArray(1 shl 16)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    total += n
                    if (size > 0) {
                        val pct = (total * 100 / size).toInt()
                        runOnUiThread { status = "Préparation du jeu… $pct %" }
                    }
                }
            }
        }
        tmp.renameTo(out)
        return out
    }

    // Manette Bluetooth / USB
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val r = retro
        if (r != null && event.source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD &&
            event.keyCode != KeyEvent.KEYCODE_BACK
        ) {
            if (event.repeatCount == 0) r.sendKeyEvent(event.action, event.keyCode, 0)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val r = retro
        if (r != null && event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK) {
            r.sendMotionEvent(GLRetroView.MOTION_SOURCE_DPAD, event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y), 0)
            r.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_LEFT, event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y), 0)
            r.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ), 0)
            return true
        }
        return super.onGenericMotionEvent(event)
    }
}

@Composable
private fun Controls(r: GLRetroView, platform: Platform) {
    val b = 52.dp
    Box(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp)) {
        // Épaules
        PadButton("L", KeyEvent.KEYCODE_BUTTON_L1, r, Modifier.align(Alignment.TopStart), 46.dp)
        PadButton("R", KeyEvent.KEYCODE_BUTTON_R1, r, Modifier.align(Alignment.TopEnd), 46.dp)
        // Croix directionnelle
        Box(Modifier.align(Alignment.BottomStart).size(b * 3)) {
            PadButton("▲", KeyEvent.KEYCODE_DPAD_UP, r, Modifier.align(Alignment.TopCenter), b)
            PadButton("▼", KeyEvent.KEYCODE_DPAD_DOWN, r, Modifier.align(Alignment.BottomCenter), b)
            PadButton("◀", KeyEvent.KEYCODE_DPAD_LEFT, r, Modifier.align(Alignment.CenterStart), b)
            PadButton("▶", KeyEvent.KEYCODE_DPAD_RIGHT, r, Modifier.align(Alignment.CenterEnd), b)
        }
        // Boutons d'action
        Box(Modifier.align(Alignment.BottomEnd).size(b * 3)) {
            PadButton("△", KeyEvent.KEYCODE_BUTTON_Y, r, Modifier.align(Alignment.TopCenter), b)
            PadButton("×", KeyEvent.KEYCODE_BUTTON_A, r, Modifier.align(Alignment.BottomCenter), b)
            PadButton("□", KeyEvent.KEYCODE_BUTTON_X, r, Modifier.align(Alignment.CenterStart), b)
            PadButton("○", KeyEvent.KEYCODE_BUTTON_B, r, Modifier.align(Alignment.CenterEnd), b)
        }
        // Select / Start
        PadButton("Select", KeyEvent.KEYCODE_BUTTON_SELECT, r, Modifier.align(Alignment.BottomCenter).padding(end = 80.dp), 40.dp, wide = true)
        PadButton("Start", KeyEvent.KEYCODE_BUTTON_START, r, Modifier.align(Alignment.BottomCenter).padding(start = 80.dp), 40.dp, wide = true)
    }
}

@Composable
private fun PadButton(
    label: String,
    key: Int,
    r: GLRetroView?,
    modifier: Modifier,
    size: Dp,
    wide: Boolean = false,
    onTap: (() -> Unit)? = null
) {
    var down by remember { mutableStateOf(false) }
    val shape = if (wide) RoundedCornerShape(20.dp) else CircleShape
    Box(
        modifier
            .then(if (wide) Modifier.size(width = 72.dp, height = size) else Modifier.size(size))
            .clip(shape)
            .background(Color.White.copy(alpha = if (down) 0.40f else 0.16f))
            .pointerInput(key, r) {
                awaitPointerEventScope {
                    while (true) {
                        awaitFirstDown()
                        down = true
                        r?.sendKeyEvent(KeyEvent.ACTION_DOWN, key, 0)
                        waitForUpOrCancellation()
                        down = false
                        r?.sendKeyEvent(KeyEvent.ACTION_UP, key, 0)
                        onTap?.invoke()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = if (wide) 12.sp else 18.sp)
    }
}
