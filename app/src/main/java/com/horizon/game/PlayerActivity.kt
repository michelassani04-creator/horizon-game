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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.material3.Slider
import android.content.SharedPreferences
import android.view.HapticFeedbackConstants
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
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
                    PlayerUi(r, platform, getSharedPreferences("player", MODE_PRIVATE)) { finish() }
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

private const val UP = KeyEvent.KEYCODE_DPAD_UP
private const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
private const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
private const val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT

/** Manette à l'écran + menu de pause. Les réglages sont mémorisés. */
@Composable
private fun PlayerUi(r: GLRetroView, platform: Platform, prefs: SharedPreferences, onQuit: () -> Unit) {
    var alpha by remember { mutableStateOf(prefs.getFloat("alpha", 0.55f)) }
    var haptic by remember { mutableStateOf(prefs.getBoolean("haptic", true)) }
    var touchOn by remember { mutableStateOf(prefs.getBoolean("touch", true)) }
    // Par défaut : stick pour PSP/PS1/DS, croix pour les consoles 2D.
    val stickDefault = platform == Platform.PSP || platform == Platform.PS1
    var useStick by remember { mutableStateOf(prefs.getBoolean("stick_${platform.name}", stickDefault)) }
    var menu by remember { mutableStateOf(false) }
    fun save() = prefs.edit().putFloat("alpha", alpha).putBoolean("haptic", haptic).putBoolean("touch", touchOn)
        .putBoolean("stick_${platform.name}", useStick).apply()

    Box(Modifier.fillMaxSize()) {
        if (touchOn) {
            val a = alpha
            val dual = platform == Platform.PS1
            val hasShoulders = platform != Platform.NES
            val b = 54.dp
            Box(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 16.dp)) {
                if (hasShoulders) {
                    PadButton("L", KeyEvent.KEYCODE_BUTTON_L1, r, Modifier.align(Alignment.TopStart), 48.dp, a, haptic, pill = true)
                    PadButton("R", KeyEvent.KEYCODE_BUTTON_R1, r, Modifier.align(Alignment.TopEnd), 48.dp, a, haptic, pill = true)
                    if (dual) {
                        PadButton("L2", KeyEvent.KEYCODE_BUTTON_L2, r, Modifier.align(Alignment.TopStart).padding(start = 64.dp), 48.dp, a, haptic, pill = true)
                        PadButton("R2", KeyEvent.KEYCODE_BUTTON_R2, r, Modifier.align(Alignment.TopEnd).padding(end = 64.dp), 48.dp, a, haptic, pill = true)
                    }
                }
                // Gauche : stick analogique ou croix
                Box(Modifier.align(Alignment.BottomStart)) {
                    if (useStick) Stick(r, GLRetroView.MOTION_SOURCE_ANALOG_LEFT, 150.dp, a, haptic)
                    else DPad(r, 150.dp, a, haptic)
                }
                // Droite : boutons d'action en losange
                Box(Modifier.align(Alignment.BottomEnd).size(b * 3 + 6.dp)) {
                    PadButton("△", KeyEvent.KEYCODE_BUTTON_Y, r, Modifier.align(Alignment.TopCenter), b, a, haptic)
                    PadButton("×", KeyEvent.KEYCODE_BUTTON_A, r, Modifier.align(Alignment.BottomCenter), b, a, haptic)
                    PadButton("□", KeyEvent.KEYCODE_BUTTON_X, r, Modifier.align(Alignment.CenterStart), b, a, haptic)
                    PadButton("○", KeyEvent.KEYCODE_BUTTON_B, r, Modifier.align(Alignment.CenterEnd), b, a, haptic)
                }
                // PS1 : deuxième stick, au-dessus des boutons d'action
                if (dual) {
                    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)) {
                        Stick(r, GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, 110.dp, a, haptic)
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = if (dual) 124.dp else 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PadButton("Select", KeyEvent.KEYCODE_BUTTON_SELECT, r, Modifier, 34.dp, a, haptic, pill = true)
                    PadButton("Start", KeyEvent.KEYCODE_BUTTON_START, r, Modifier, 34.dp, a, haptic, pill = true)
                }
            }
        }
        // Menu
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = 6.dp).clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.18f)).clickable { menu = true }
                .padding(horizontal = 18.dp, vertical = 6.dp)
        ) { Text("Menu", color = Color.White, fontSize = 13.sp) }

        if (menu) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable { menu = false; save() }) {
                Column(
                    Modifier.align(Alignment.Center).width(340.dp).clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF14181F)).clickable(enabled = false) {}.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Pause", color = Color.White, fontSize = 20.sp)
                    MenuItem("Reprendre") { menu = false; save() }
                    MenuItem(if (touchOn) "Commandes tactiles : activées" else "Commandes tactiles : masquées") { touchOn = !touchOn }
                    MenuItem(if (useStick) "Gauche : stick analogique (toucher pour la croix)" else "Gauche : croix (toucher pour le stick)") { useStick = !useStick }
                    MenuItem(if (haptic) "Vibration : activée" else "Vibration : désactivée") { haptic = !haptic }
                    Text("Transparence des commandes", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                    Slider(value = alpha, onValueChange = { alpha = it }, valueRange = 0.15f..0.9f)
                    MenuItem("Redémarrer le jeu") { runCatching { r.reset() }; menu = false; save() }
                    MenuItem("Quitter le jeu") { save(); onQuit() }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp)
    ) { Text(label, color = Color.White, fontSize = 14.sp) }
}

/** Stick analogique : le doigt glisse depuis n'importe quel point du cercle, la valeur va de -1 à 1. */
@Composable
private fun Stick(r: GLRetroView, source: Int, size: Dp, alpha: Float, haptic: Boolean) {
    val view = LocalView.current
    var knob by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.size(size)
            .pointerInput(source) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val c = Offset(this.size.width / 2f, this.size.height / 2f)
                    val radius = this.size.width / 2f * 0.62f
                    fun move(p: Offset) {
                        var v = p - c
                        val len = v.getDistance()
                        if (len > radius) v = v * (radius / len)
                        knob = v
                        r.sendMotionEvent(source, v.x / radius, v.y / radius, 0)
                    }
                    if (haptic) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    move(down.position)
                    while (true) {
                        val ch = awaitPointerEvent().changes.firstOrNull() ?: break
                        if (!ch.pressed) break
                        move(ch.position)
                        ch.consume()
                    }
                    knob = Offset.Zero
                    r.sendMotionEvent(source, 0f, 0f, 0)
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val rad = this.size.width / 2f
            drawCircle(Color.White.copy(alpha = alpha * 0.30f), rad * 0.96f)
            drawCircle(Color.White.copy(alpha = alpha * 0.8f), rad * 0.96f, style = Stroke(3f))
            drawCircle(Color.White.copy(alpha = alpha * 1.1f), rad * 0.36f, c + knob)
        }
    }
}

/** Croix directionnelle : on peut glisser d'une direction à l'autre sans lever le doigt, diagonales comprises. */
@Composable
private fun DPad(r: GLRetroView, size: Dp, alpha: Float, haptic: Boolean) {
    val view = LocalView.current
    var mask by remember { mutableStateOf(0) }
    val keys = intArrayOf(UP, DOWN, LEFT, RIGHT)
    fun apply(m: Int) {
        if (m == mask) return
        for (i in 0..3) {
            val bit = 1 shl i
            val was = (mask and bit) != 0
            val now = (m and bit) != 0
            if (was != now) r.sendKeyEvent(if (now) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, keys[i], 0)
        }
        if (m != 0 && haptic) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        mask = m
    }
    Box(
        Modifier.size(size).pointerInput(Unit) {
            fun toMask(p: Offset): Int {
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                val v = p - c
                val d = v.getDistance()
                if (d < this.size.width * 0.08f) return 0
                val nx = v.x / d
                val ny = v.y / d
                var m = 0
                if (ny < -0.38f) m = m or 1
                if (ny > 0.38f) m = m or 2
                if (nx < -0.38f) m = m or 4
                if (nx > 0.38f) m = m or 8
                return m
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                apply(toMask(down.position))
                while (true) {
                    val ch = awaitPointerEvent().changes.firstOrNull() ?: break
                    if (!ch.pressed) break
                    apply(toMask(ch.position))
                    ch.consume()
                }
                apply(0)
            }
        }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val arm = w * 0.34f
            val c = Offset(w / 2f, w / 2f)
            fun bar(horizontal: Boolean, active: Boolean) {
                val col = Color.White.copy(alpha = if (active) alpha * 1.6f else alpha * 0.5f)
                if (horizontal) drawRoundRect(col, Offset(0f, c.y - arm / 2), androidx.compose.ui.geometry.Size(w, arm), androidx.compose.ui.geometry.CornerRadius(arm / 3))
                else drawRoundRect(col, Offset(c.x - arm / 2, 0f), androidx.compose.ui.geometry.Size(arm, w), androidx.compose.ui.geometry.CornerRadius(arm / 3))
            }
            bar(true, (mask and 12) != 0)
            bar(false, (mask and 3) != 0)
        }
    }
}

@Composable
private fun PadButton(
    label: String,
    key: Int,
    r: GLRetroView,
    modifier: Modifier,
    size: Dp,
    alpha: Float,
    haptic: Boolean,
    pill: Boolean = false
) {
    var down by remember { mutableStateOf(false) }
    val view = LocalView.current
    val shape = if (pill) RoundedCornerShape(50) else CircleShape
    Box(
        modifier
            .then(if (pill) Modifier.size(width = if (label.length > 2) 72.dp else 64.dp, height = size) else Modifier.size(size))
            .clip(shape)
            .background(Color.White.copy(alpha = if (down) (alpha + 0.30f).coerceAtMost(1f) else alpha * 0.45f))
            .pointerInput(key) {
                awaitEachGesture {
                    awaitFirstDown()
                    down = true
                    if (haptic) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    r.sendKeyEvent(KeyEvent.ACTION_DOWN, key, 0)
                    waitForUpOrCancellation()
                    down = false
                    r.sendKeyEvent(KeyEvent.ACTION_UP, key, 0)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White.copy(alpha = 0.9f), fontSize = if (pill) 12.sp else 20.sp)
    }
}
