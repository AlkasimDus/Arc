package com.arc.app.feature.chat.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.io.File

/** Single-player adapter. Public methods and callbacks must run on the main thread. */
class MediaPlayerAudioEngine(context: Context) : AudioPlayerEngine {
    private val app = context.applicationContext
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())
    override var onInterruption: (() -> Unit)? = null
    private var player: MediaPlayer? = null
    private var prepared = false
    private var pausedWhilePreparing = false
    private var pendingSeek: Int? = null
    private var registered = false
    private var focusHeld = false
    private var generation = 0L
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            val token = generation
            handler.post { if (token == generation && player != null) onInterruption?.invoke() }
        }
    }
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest: AudioFocusRequest? = if (Build.VERSION.SDK_INT >= 26) {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(focusListener, handler)
            .build()
    } else null
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onInterruption?.invoke()
        }
    }

    @Suppress("DEPRECATION")
    override fun play(file: File, onComplete: () -> Unit, onError: () -> Unit) {
        stop()
        val result = if (Build.VERSION.SDK_INT >= 26) audio.requestAudioFocus(checkNotNull(focusRequest))
        else audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        check(result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { "Audio focus denied" }
        focusHeld = true
        val token = ++generation
        try {
            ContextCompat.registerReceiver(app, noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
            registered = true
            val active = MediaPlayer()
            player = active
            active.setAudioAttributes(attributes)
            active.setDataSource(file.absolutePath)
            active.setOnPreparedListener {
                if (token == generation) {
                    try {
                        prepared = true
                        pendingSeek?.let { position -> it.seekTo(position) }
                        pendingSeek = null
                        if (!pausedWhilePreparing) it.start()
                    } catch (_: Exception) { stop(); onError() }
                }
            }
            active.setOnCompletionListener {
                if (token == generation) { stop(); onComplete() }
            }
            active.setOnErrorListener { _, _, _ ->
                if (token == generation) { stop(); onError() }
                true
            }
            active.prepareAsync()
        } catch (error: Exception) {
            stop()
            throw error
        }
    }

    override fun pause() {
        if (!prepared) pausedWhilePreparing = true else player?.pause()
        abandonFocus()
    }

    @Suppress("DEPRECATION")
    override fun resume() {
        val result = if (Build.VERSION.SDK_INT >= 26) audio.requestAudioFocus(checkNotNull(focusRequest))
        else audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        check(result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { "Audio focus denied" }
        focusHeld = true
        if (prepared) player?.start() else pausedWhilePreparing = false
    }

    override fun seekTo(positionMs: Int) {
        if (prepared) player?.seekTo(positionMs) else pendingSeek = positionMs
    }

    @Suppress("DEPRECATION")
    private fun abandonFocus() {
        if (!focusHeld) return
        focusHeld = false
        if (Build.VERSION.SDK_INT >= 26) audio.abandonAudioFocusRequest(checkNotNull(focusRequest))
        else audio.abandonAudioFocus(focusListener)
    }

    override fun stop() {
        generation++
        val old = player
        player = null
        prepared = false
        pausedWhilePreparing = false
        pendingSeek = null
        runCatching { old?.release() }
        if (registered) { registered = false; app.unregisterReceiver(noisyReceiver) }
        abandonFocus()
    }

    override fun release() { stop(); onInterruption = null }
}
