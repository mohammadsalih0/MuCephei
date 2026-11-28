package com.mucephei.app.ui.intro

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Looping ambience of the three places. */
enum class Ambience { WIND, HEARTH, WATER }

/** Short one-off sounds tied to things you see in the scenes. */
enum class Cue { LID_HISS, LATCH, PAPER, WOOD_CREAK, PEBBLES, EMBER_POP, FOOTSTEPS }

/**
 * Natural sounds for the introduction, made from filtered noise at runtime: wind, a crackling hearth, trickling
 * water, a latch, paper, creaking wood. There are no instruments and no music, and no audio files in the APK.
 *
 * Everything is quiet, silent when the phone is on silent or vibrate, and can be muted from the dialog.
 */
object IntroSounds {
    private const val SR = 16000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = HashMap<String, ShortArray>()
    private val loops = HashMap<Ambience, AudioTrack>()
    private val fades = HashMap<Ambience, Job>()
    private val lock = Any()

    @Volatile
    var muted: Boolean = false
        private set

    /** Call when the introduction opens. Respects the ringer mode: silent or vibrate means no sound at all. */
    fun start(context: Context) {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        muted = am == null || am.ringerMode != AudioManager.RINGER_MODE_NORMAL
    }

    fun setMuted(value: Boolean) {
        muted = value
        if (value) stopAll()
    }

    // ---- playback ----------------------------------------------------------------------------------------------

    fun loop(sound: Ambience, volume: Float) {
        if (muted) return
        scope.launch {
            try {
                val existing = synchronized(lock) { loops[sound] }
                if (existing != null) {
                    fadeTo(sound, existing, volume)
                    return@launch
                }
                val data = buffer("loop_${sound.name}") {
                    when (sound) {
                        Ambience.WIND -> wind()
                        Ambience.HEARTH -> hearth()
                        Ambience.WATER -> water()
                    }
                }
                val track = makeTrack(data, loop = true)
                track.setVolume(0f)
                track.play()
                synchronized(lock) { loops[sound] = track }
                fadeTo(sound, track, volume)
            } catch (_: Exception) {
            }
        }
    }

    fun stopLoop(sound: Ambience) {
        scope.launch {
            val track = synchronized(lock) { loops[sound] } ?: return@launch
            fadeTo(sound, track, 0f)
            synchronized(lock) { loops.remove(sound) }
            release(track)
        }
    }

    fun cue(cue: Cue, volume: Float = 0.6f) {
        if (muted) return
        scope.launch {
            try {
                val data = buffer("cue_${cue.name}") {
                    when (cue) {
                        Cue.LID_HISS -> lidHiss()
                        Cue.LATCH -> latch()
                        Cue.PAPER -> paper()
                        Cue.WOOD_CREAK -> woodCreak()
                        Cue.PEBBLES -> pebbles()
                        Cue.EMBER_POP -> emberPops()
                        Cue.FOOTSTEPS -> footsteps()
                    }
                }
                val track = makeTrack(data, loop = false)
                track.setVolume(volume)
                track.play()
                delay(data.size * 1000L / SR + 300L)
                release(track)
            } catch (_: Exception) {
            }
        }
    }

    fun stopAll() {
        val all = synchronized(lock) { loops.values.toList().also { loops.clear() } }
        fades.values.forEach { it.cancel() }
        fades.clear()
        all.forEach { release(it) }
    }

    private suspend fun fadeTo(sound: Ambience, track: AudioTrack, target: Float) {
        fades[sound]?.cancel()
        val job = scope.launch {
            try {
                var current = target.coerceAtLeast(0f) // start point is refined below
                val steps = 20
                // Ramp from the current value; AudioTrack has no getter, so ramp relative to the last target.
                val from = lastVolume[sound] ?: 0f
                for (i in 1..steps) {
                    current = from + (target - from) * i / steps
                    track.setVolume(current.coerceIn(0f, 1f))
                    delay(70)
                }
                lastVolume[sound] = target
            } catch (_: Exception) {
            }
        }
        fades[sound] = job
        job.join()
    }

    private val lastVolume = HashMap<Ambience, Float>()

    private fun makeTrack(data: ShortArray, loop: Boolean): AudioTrack {
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SR)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(data.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(data, 0, data.size)
        if (loop) track.setLoopPoints(0, data.size, -1)
        return track
    }

    private fun release(track: AudioTrack) {
        try {
            track.stop()
        } catch (_: Exception) {
        }
        try {
            track.release()
        } catch (_: Exception) {
        }
    }

    private fun buffer(key: String, make: () -> ShortArray): ShortArray =
        synchronized(cache) { cache.getOrPut(key, make) }

    // ---- synthesis ---------------------------------------------------------------------------------------------

    private fun toPcm(x: FloatArray, peak: Float): ShortArray {
        var max = 1e-6f
        for (v in x) if (kotlin.math.abs(v) > max) max = kotlin.math.abs(v)
        val g = peak / max
        return ShortArray(x.size) { (x[it] * g * 32767f).toInt().coerceIn(-32768, 32767).toShort() }
    }

    /** Wind: low-passed noise whose brightness and strength swell slowly. Whole cycles per buffer, so it loops cleanly. */
    private fun wind(): ShortArray {
        val n = SR * 8
        val rnd = Random(11)
        val out = FloatArray(n)
        var lp = 0f
        var lp2 = 0f
        for (i in 0 until n) {
            val ph = 2.0 * PI * i / n
            val a = (0.015 + 0.035 * (0.5 + 0.5 * sin(ph * 2 + 0.7))).toFloat()
            val env = (0.35 + 0.65 * (0.5 + 0.5 * sin(ph * 3 + 1.9))).toFloat()
            lp += a * ((rnd.nextFloat() * 2f - 1f) - lp)
            lp2 += 0.2f * (lp - lp2)
            out[i] = lp2 * env
        }
        return toPcm(out, 0.55f)
    }

    /** Hearth: a soft low roar with small random pops. */
    private fun hearth(): ShortArray {
        val n = SR * 8
        val rnd = Random(5)
        val out = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            lp += 0.012f * ((rnd.nextFloat() * 2f - 1f) - lp)
            out[i] = lp * 0.9f
        }
        repeat(70) {
            val p = rnd.nextInt(n)
            val len = 60 + rnd.nextInt(260)
            val amp = 0.15f + rnd.nextFloat() * 0.5f
            var prev = 0f
            for (j in 0 until len) {
                val x = rnd.nextFloat() * 2f - 1f
                val hp = x - prev
                prev = x
                out[(p + j) % n] += hp * amp * exp(-j / (len / 4f))
            }
        }
        return toPcm(out, 0.5f)
    }

    /** Water: a quiet hush with small rising bubbles. */
    private fun water(): ShortArray {
        val n = SR * 8
        val rnd = Random(21)
        val out = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            lp += 0.16f * ((rnd.nextFloat() * 2f - 1f) - lp)
            out[i] = lp * 0.12f
        }
        repeat(44) {
            val p = rnd.nextInt(n)
            val len = SR / 14 + rnd.nextInt(SR / 12)
            val f0 = 500f + rnd.nextFloat() * 800f
            var phase = 0.0
            for (j in 0 until len) {
                val f = f0 * (1f + 1.6f * j / len)
                phase += 2.0 * PI * f / SR
                out[(p + j) % n] += (sin(phase) * exp(-j / (len / 3.0)) * 0.22).toFloat()
            }
        }
        return toPcm(out, 0.45f)
    }

    private fun lidHiss(): ShortArray {
        val n = (SR * 0.8f).toInt()
        val rnd = Random(2)
        val out = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val env = (sin(PI * t).toFloat()) * (1f - t * 0.4f)
            lp += 0.35f * ((rnd.nextFloat() * 2f - 1f) - lp)
            out[i] = lp * env
        }
        return toPcm(out, 0.35f)
    }

    private fun latch(): ShortArray {
        val n = (SR * 0.5f).toInt()
        val rnd = Random(3)
        val out = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / SR
            out[i] += (sin(2.0 * PI * 80.0 * t) * exp(-t * 18.0) * 0.9).toFloat()
        }
        fun click(at: Int, amp: Float) {
            var prev = 0f
            for (j in 0 until 220) {
                val x = rnd.nextFloat() * 2f - 1f
                val idx = at + j
                if (idx < n) out[idx] += (x - prev) * amp * exp(-j / 40f)
                prev = x
            }
        }
        click(0, 0.6f)
        click((SR * 0.12f).toInt(), 0.35f)
        return toPcm(out, 0.7f)
    }

    private fun paper(): ShortArray {
        val n = (SR * 0.9f).toInt()
        val rnd = Random(4)
        val out = FloatArray(n)
        listOf(0.02f, 0.22f, 0.41f).forEach { start ->
            val s = (start * SR).toInt()
            val len = (SR * 0.09f).toInt()
            var lp = 0f
            for (j in 0 until len) {
                if (s + j >= n) break
                val x = rnd.nextFloat() * 2f - 1f
                lp += 0.5f * (x - lp)
                out[s + j] += (x - lp) * sin(PI * j / len).toFloat()
            }
        }
        return toPcm(out, 0.3f)
    }

    private fun woodCreak(): ShortArray {
        val n = (SR * 0.7f).toInt()
        val rnd = Random(6)
        val out = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / SR
            lp += 0.08f * ((rnd.nextFloat() * 2f - 1f) - lp)
            val pulse = (0.5 + 0.5 * sin(2.0 * PI * (38.0 - 14.0 * t) * t)).toFloat()
            out[i] = lp * pulse * sin(PI * i / n).toFloat()
        }
        return toPcm(out, 0.35f)
    }

    private fun pebbles(): ShortArray {
        val n = (SR * 0.9f).toInt()
        val rnd = Random(8)
        val out = FloatArray(n)
        listOf(0.02f, 0.11f, 0.19f, 0.34f, 0.5f).forEach { start ->
            val s = (start * SR).toInt()
            var prev = 0f
            for (j in 0 until 160) {
                if (s + j >= n) break
                val x = rnd.nextFloat() * 2f - 1f
                out[s + j] += (x - prev) * exp(-j / 30f) * (0.4f + rnd.nextFloat() * 0.4f)
                prev = x
            }
        }
        return toPcm(out, 0.3f)
    }

    private fun emberPops(): ShortArray {
        val n = (SR * 0.6f).toInt()
        val rnd = Random(9)
        val out = FloatArray(n)
        listOf(0.03f, 0.14f, 0.3f).forEach { start ->
            val s = (start * SR).toInt()
            var prev = 0f
            for (j in 0 until 140) {
                if (s + j >= n) break
                val x = rnd.nextFloat() * 2f - 1f
                out[s + j] += (x - prev) * exp(-j / 24f)
                prev = x
            }
        }
        return toPcm(out, 0.3f)
    }

    /** Soft steps in sand. */
    private fun footsteps(): ShortArray {
        val n = (SR * 3.2f).toInt()
        val rnd = Random(12)
        val out = FloatArray(n)
        var s = (0.1f * SR).toInt()
        while (s < n) {
            val len = (SR * 0.13f).toInt()
            var lp = 0f
            for (j in 0 until len) {
                if (s + j >= n) break
                lp += 0.12f * ((rnd.nextFloat() * 2f - 1f) - lp)
                out[s + j] += lp * sin(PI * j / len).toFloat()
            }
            s += (SR * 0.46f).toInt()
        }
        return toPcm(out, 0.4f)
    }
}
