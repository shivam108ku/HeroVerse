package com.roamies.screenpets.theme

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Reliable zero-asset procedural sound engine (0 KB bundled audio files!).
 * Respects phone Silent / Vibrate / DND automatically:
 *  - Silent mode -> ZERO sound for everything.
 *  - Vibrate or DND -> notification sounds completely muted (`isNotification = true`).
 *  - Ring mode -> crisp 44.1 kHz SFX padded cleanly to `AudioTrack.getMinBufferSize()`.
 */
object SoundEffects {

    private val executor = Executors.newSingleThreadExecutor()
    private const val SAMPLE_RATE = 44100
    @Volatile var enabled: Boolean = true
    @Volatile private var audioManager: AudioManager? = null
    @Volatile private var notifManager: NotificationManager? = null

    fun init(context: Context) {
        val appCtx = context.applicationContext
        if (audioManager == null) {
            audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        }
        if (notifManager == null) {
            notifManager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        }
    }

    fun play(cue: SoundCue, isNotification: Boolean = false) {
        if (!enabled) return
        val mode = audioManager?.ringerMode
        if (mode == AudioManager.RINGER_MODE_SILENT) return
        if (isNotification) {
            if (mode == AudioManager.RINGER_MODE_VIBRATE) return
            val filter = notifManager?.currentInterruptionFilter
            if (filter != null && filter != NotificationManager.INTERRUPTION_FILTER_ALL) return
        }
        executor.execute {
            var track: AudioTrack? = null
            try {
                val samples = synthesize(cue)
                val minBytes = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(samples.size * 2)

                // Pad tail with silence if hardware requires a larger buffer than the cue itself!
                val padded = if (minBytes > samples.size * 2) {
                    samples.copyOf(minBytes / 2)
                } else {
                    samples
                }

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(padded.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                val written = track.write(padded, 0, padded.size)
                if (written > 0 && track.state == AudioTrack.STATE_INITIALIZED) {
                    track.play()
                    val ms = (padded.size * 1000L / SAMPLE_RATE) + 120L
                    Thread.sleep(ms.coerceIn(180L, 650L))
                    track.stop()
                }
            } catch (_: Exception) {
            } finally {
                try { track?.release() } catch (_: Exception) {}
            }
        }
    }

    private fun synthesize(cue: SoundCue): ShortArray = when (cue) {
        SoundCue.WEB_THWIP -> {
            // Crisp web-shooter "thwip!"
            val n = (SAMPLE_RATE * 0.14).toInt()
            ShortArray(n) { i ->
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-t * 22.0) * (1.0 - exp(-t * 320.0))
                val freq = 580.0 + t * 4800.0
                val s = sin(2.0 * PI * freq * t) * 0.55 + (Random.nextDouble() - 0.5) * 0.70
                (s * env * 20000).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
        SoundCue.POP -> {
            // Snappy soft bubble pop
            val n = (SAMPLE_RATE * 0.09).toInt()
            ShortArray(n) { i ->
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-t * 38.0)
                val freq = 420.0 + (1.0 - t / 0.09) * 380.0
                (sin(2.0 * PI * freq * t) * env * 18500).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
        SoundCue.SPIDER_SENSE -> {
            // Clear metallic dual "ting!"
            val n = (SAMPLE_RATE * 0.28).toInt()
            ShortArray(n) { i ->
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-t * 11.0)
                val s = sin(2.0 * PI * 1480.0 * t) * 0.55 + sin(2.0 * PI * 2217.0 * t) * 0.45
                (s * env * 16500).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
        SoundCue.THUNDER -> {
            val n = (SAMPLE_RATE * 0.32).toInt()
            ShortArray(n) { i ->
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-t * 8.0) * (1.0 - exp(-t * 140.0))
                val rumble = sin(2.0 * PI * (95.0 - t * 85.0) * t) * 0.65 + (Random.nextDouble() - 0.5) * 0.50
                (rumble * env * 21000).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
        SoundCue.HEAVY_THUD -> {
            val n = (SAMPLE_RATE * 0.18).toInt()
            ShortArray(n) { i ->
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-t * 20.0)
                val freq = (140.0 - t * 380.0).coerceAtLeast(48.0)
                (sin(2.0 * PI * freq * t) * env * 22000).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
        SoundCue.CHIME -> {
            val n = (SAMPLE_RATE * 0.24).toInt()
            ShortArray(n) { i ->
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-t * 10.5)
                val s = sin(2.0 * PI * 880.0 * t) * 0.6 + sin(2.0 * PI * 1320.0 * t) * 0.4
                (s * env * 15500).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
    }
}
