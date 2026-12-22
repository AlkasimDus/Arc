package com.arc.app.feature.chat.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/** Android capture engine. The caller supplies a private app-owned output file. */
class MediaRecorderVoiceEngine(private val context: Context) : VoiceRecorderEngine {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recorder: MediaRecorder? = null
    private var output: File? = null
    private var startedAt = 0L

    @Suppress("DEPRECATION")
    override fun start(file: File, onLimit: () -> Unit) {
        check(recorder == null) { "Recorder already active" }
        check(file.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
        val instance = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        recorder = instance
        output = file
        try {
            instance.setAudioSource(MediaRecorder.AudioSource.MIC)
            instance.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            instance.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            instance.setOutputFile(file.absolutePath)
            instance.setMaxDuration(60_000)
            instance.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    mainHandler.post { onLimit() }
                }
            }
            instance.prepare()
            instance.start()
            startedAt = SystemClock.elapsedRealtime()
        } catch (error: Exception) {
            cancel()
            throw error
        }
    }

    override fun stop(): CapturedRecording {
        val active = checkNotNull(recorder)
        val file = checkNotNull(output)
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        recorder = null
        output = null
        try {
            active.stop()
        } catch (error: Exception) {
            file.delete()
            throw error
        } finally {
            active.release()
        }
        return CapturedRecording(file, elapsed)
    }

    override fun cancel() {
        val active = recorder
        recorder = null
        runCatching { active?.reset() }
        runCatching { active?.release() }
        output?.delete()
        output = null
    }

    override fun amplitude(): Int = recorder?.maxAmplitude ?: 0
}
