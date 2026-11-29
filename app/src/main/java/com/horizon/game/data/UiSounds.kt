package com.horizon.game.data

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Petits sons d'interface (déplacement de la sélection, validation). Ils sont générés ici,
 * au premier lancement : aucun fichier audio sous licence n'est embarqué.
 */
object UiSounds {
    @Volatile
    var enabled: Boolean = true

    private var pool: SoundPool? = null
    private var tickId = 0
    private var okId = 0
    private var lastTick = 0L
    private const val RATE = 22050

    fun init(context: Context) {
        if (pool != null) return
        try {
            val dir = context.applicationContext.cacheDir
            val tick = File(dir, "ui_tick.wav")
            val ok = File(dir, "ui_ok.wav")
            if (!tick.exists()) tick.writeBytes(wav(tone(1500.0, 32, 0.30)))
            if (!ok.exists()) ok.writeBytes(wav(tone(880.0, 55, 0.38) + tone(1320.0, 95, 0.38)))
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val p = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attrs).build()
            tickId = p.load(tick.absolutePath, 1)
            okId = p.load(ok.absolutePath, 1)
            pool = p
        } catch (e: Exception) {
            pool = null
        }
    }

    /** Déplacement de la sélection. Limité à un son toutes les 60 ms. */
    fun tick() {
        if (!enabled) return
        val now = System.currentTimeMillis()
        if (now - lastTick < 60) return
        lastTick = now
        pool?.play(tickId, 0.5f, 0.5f, 1, 0, 1f)
    }

    /** Validation d'un choix. */
    fun confirm() {
        if (!enabled) return
        pool?.play(okId, 0.7f, 0.7f, 1, 0, 1f)
    }

    private fun tone(freq: Double, ms: Int, volume: Double): ShortArray {
        val n = RATE * ms / 1000
        return ShortArray(n) { i ->
            val attack = min(1.0, i / 90.0)
            val decay = exp(-3.0 * i / n)
            (sin(2.0 * PI * freq * i / RATE) * attack * decay * volume * 32767.0).toInt().toShort()
        }
    }

    private fun wav(samples: ShortArray): ByteArray {
        val dataLen = samples.size * 2
        val buf = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray())
        buf.putInt(36 + dataLen)
        buf.put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray())
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(1)
        buf.putInt(RATE)
        buf.putInt(RATE * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray())
        buf.putInt(dataLen)
        for (s in samples) buf.putShort(s)
        return buf.array()
    }
}
