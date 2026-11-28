package com.jt.naicenotes.ui.voice

import android.content.Context
import android.media.MediaRecorder
import java.io.File
import kotlin.math.sqrt

/**
 * One voice memo from the microphone: AAC in an MPEG-4 container, which the voice-notes function
 * takes as `m4a` (the same thing Safari records for the PWA). Mono at 16 kHz and 32 kbps is plenty
 * for speech and keeps the two-minute cap at about half a megabyte.
 *
 * The memo lives in the cache directory until the review sheet that sent it closes; starting a new
 * one sweeps up any a killed process left behind.
 */
class VoiceRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var file: File? = null

    /** When recording started, for the composer's timer and the two-minute cap. */
    var startedAt: Long = 0L
        private set

    /** Throws if the microphone can't be opened (held by another app, say); nothing is left behind. */
    fun start() {
        context.cacheDir.listFiles { f -> f.name.startsWith(PREFIX) }?.forEach { it.delete() }
        val out = File(context.cacheDir, "$PREFIX${System.currentTimeMillis()}.m4a")
        val r = MediaRecorder(context)
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(SAMPLE_RATE)
            r.setAudioEncodingBitRate(BITRATE)
            r.setOutputFile(out)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            out.delete()
            throw e
        }
        recorder = r
        file = out
        startedAt = System.currentTimeMillis()
    }

    /** Loudness since the last call, 0–1, for the level bars. The square root lifts quiet speech. */
    fun level(): Float {
        val amplitude = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        return sqrt(amplitude / 32_767f).coerceIn(0f, 1f)
    }

    /** Stops and hands back the memo; null if nothing usable was recorded (stopped too soon). */
    fun finish(): File? {
        val r = recorder ?: return null
        recorder = null
        // stop() throws when no audio frames arrived yet, which is "nothing recorded".
        val stopped = runCatching { r.stop() }.isSuccess
        r.release()
        val f = file
        file = null
        if (!stopped || f == null || f.length() == 0L) {
            f?.delete()
            return null
        }
        return f
    }

    /** Stops and throws the memo away. Safe to call at any point. */
    fun cancel() {
        recorder?.let { r ->
            runCatching { r.stop() }
            r.release()
        }
        recorder = null
        file?.delete()
        file = null
    }

    private companion object {
        const val PREFIX = "voice-"
        const val SAMPLE_RATE = 16_000
        const val BITRATE = 32_000
    }
}
