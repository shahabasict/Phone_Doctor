package com.example.phonedoctor.diagnostics.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Generates test tones in memory and plays them with AudioTrack (no audio files). */
class TonePlayer @Inject constructor(@ApplicationContext private val context: Context) {
    enum class Channel { LEFT, RIGHT, BOTH }

    private val sampleRate = 48_000
    private val audio = context.getSystemService(AudioManager::class.java)

    fun mediaVolumePct(): Int {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
    }

    suspend fun tone(freqHz: Double, durationMs: Int, channel: Channel, amplitude: Double = 0.5) {
        var phase = 0.0
        val step = 2 * PI * freqHz / sampleRate
        play(durationMs, channel) { phase += step; amplitude * sin(phase) }
    }

    /** Logarithmic sweep, e.g. 100 Hz → 15 kHz. */
    suspend fun sweep(startHz: Double, endHz: Double, durationMs: Int, amplitude: Double = 0.4) {
        val frames = sampleRate * durationMs / 1000
        var phase = 0.0
        var i = 0
        play(durationMs, Channel.BOTH) {
            val f = startHz * (endHz / startHz).pow(i.toDouble() / frames)
            phase += 2 * PI * f / sampleRate
            i++
            amplitude * sin(phase)
        }
    }

    private suspend fun play(durationMs: Int, channel: Channel, next: () -> Double) = withContext(Dispatchers.IO) {
        val frames = sampleRate * durationMs / 1000
        val fade = sampleRate / 50 // 20 ms fade avoids clicks
        val pcm = ShortArray(frames * 2)
        for (f in 0 until frames) {
            val env = min(1.0, min(f.toDouble() / fade, (frames - f).toDouble() / fade))
            val s = (next() * env * Short.MAX_VALUE).toInt().toShort()
            pcm[2 * f] = if (channel != Channel.RIGHT) s else 0
            pcm[2 * f + 1] = if (channel != Channel.LEFT) s else 0
        }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(sampleRate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            delay(durationMs + 150L)
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }
}

/** Records the microphone and reports RMS levels in dBFS (0 = digital full scale). */
class MicMeter @Inject constructor(@ApplicationContext private val context: Context) {
    data class Result(val avgDbfs: Double, val floorDbfs: Double, val peakDbfs: Double, val windows: Int, val source: String)

    @SuppressLint("MissingPermission") // the screen requests RECORD_AUDIO before calling this
    suspend fun measure(durationMs: Long, onLevel: (Double) -> Unit): Result = withContext(Dispatchers.IO) {
        val audio = context.getSystemService(AudioManager::class.java)
        val unprocessed = audio.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val source = if (unprocessed) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val rate = intArrayOf(48_000, 44_100, 16_000).first {
            AudioRecord.getMinBufferSize(it, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) > 0
        }
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(minBuf, rate / 5 * 2))
        check(rec.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }
        val window = rate / 10
        val buf = ShortArray(window)
        val levels = mutableListOf<Double>()
        val start = System.currentTimeMillis()
        try {
            rec.startRecording()
            var idx = 0
            while (System.currentTimeMillis() - start < durationMs) {
                ensureActive()
                var read = 0
                while (read < window) {
                    val n = rec.read(buf, read, window - read)
                    if (n <= 0) break
                    read += n
                }
                if (read == 0) continue
                var sum = 0.0
                for (i in 0 until read) sum += buf[i].toDouble() * buf[i]
                val rms = sqrt(sum / read)
                val db = if (rms < 1e-9) -120.0 else 20 * log10(rms / 32768.0)
                if (idx++ >= 3) levels += db // skip the first 300 ms while the input settles
                onLevel(db)
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
        }
        check(levels.isNotEmpty()) { "No audio captured" }
        val sorted = levels.sorted()
        val energyAvg = 10 * log10(levels.map { 10.0.pow(it / 10) }.average())
        Result(
            avgDbfs = energyAvg,
            floorDbfs = sorted[(sorted.size * 0.1).toInt().coerceIn(0, sorted.size - 1)],
            peakDbfs = sorted.last(),
            windows = levels.size,
            source = if (unprocessed) "Unprocessed" else "Voice recognition",
        )
    }
}

class HapticTester @Inject constructor(@ApplicationContext context: Context) {
    enum class Pattern(val label: String) {
        CLICK("Short click"),
        HEAVY("Heavy click"),
        LONG("Long buzz (0.6 s)"),
        RAMP("Strength ramp"),
    }

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    val hasVibrator: Boolean get() = vibrator?.hasVibrator() == true
    val hasAmplitudeControl: Boolean get() = vibrator?.hasAmplitudeControl() == true

    fun capabilities(): Map<String, String> = buildMap {
        put("Vibrator", if (hasVibrator) "Present" else "Missing")
        put("Strength control", if (hasAmplitudeControl) "Yes" else "No")
        if (Build.VERSION.SDK_INT >= 30) {
            val rich = vibrator?.areAllPrimitivesSupported(
                VibrationEffect.Composition.PRIMITIVE_CLICK,
                VibrationEffect.Composition.PRIMITIVE_TICK,
                VibrationEffect.Composition.PRIMITIVE_THUD,
            ) == true
            put("Rich haptics", if (rich) "Yes" else "No")
        }
    }

    fun play(p: Pattern) {
        val v = vibrator ?: return
        val effect = when (p) {
            Pattern.CLICK -> if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK) else VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE)
            Pattern.HEAVY -> if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK) else VibrationEffect.createOneShot(60, 255)
            Pattern.LONG -> VibrationEffect.createOneShot(600, VibrationEffect.DEFAULT_AMPLITUDE)
            Pattern.RAMP -> if (hasAmplitudeControl) {
                VibrationEffect.createWaveform(LongArray(8) { 120 }, IntArray(8) { 30 + it * 32 }, -1)
            } else {
                VibrationEffect.createWaveform(longArrayOf(0, 120, 80, 120, 80, 240), -1)
            }
        }
        v.vibrate(effect)
    }
}
