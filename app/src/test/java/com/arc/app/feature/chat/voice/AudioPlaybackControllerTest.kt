package com.arc.app.feature.chat.voice

import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AudioPlaybackControllerTest {
    private class FakePlayer : AudioPlayerEngine {
        override var onInterruption: (() -> Unit)? = null
        val completions = mutableListOf<() -> Unit>()
        val errors = mutableListOf<() -> Unit>()
        var stops = 0
        var pauses = 0
        var resumes = 0
        var seeks = mutableListOf<Int>()
        var released = false
        var fail = false
        override fun play(file: File, onComplete: () -> Unit, onError: () -> Unit) {
            if (fail) error("play failed")
            completions += onComplete; errors += onError
        }
        override fun stop() { stops++ }
        override fun pause() { pauses++ }
        override fun resume() { resumes++ }
        override fun seekTo(positionMs: Int) { seeks += positionMs }
        override fun release() { released = true }
    }
    private val file = File("unused-local-file")
    @Test fun `no autoplay and explicit playback`() {
        val engine = FakePlayer(); val controller = AudioPlaybackController(engine)
        assertEquals(PlaybackState.Idle, controller.state); assertTrue(engine.completions.isEmpty())
        controller.play("one", file); assertEquals(PlaybackState.Playing("one"), controller.state)
    }
    @Test fun `old completion cannot replace new playback state`() {
        val engine = FakePlayer(); val controller = AudioPlaybackController(engine)
        controller.play("one", file); controller.play("two", file); engine.completions[0]()
        assertEquals(PlaybackState.Playing("two"), controller.state); assertEquals(2, engine.stops)
        engine.completions[1](); assertEquals(PlaybackState.Idle, controller.state)
    }
    @Test fun `interruption pauses active playback`() {
        val engine = FakePlayer(); val controller = AudioPlaybackController(engine)
        controller.play("one", file); engine.onInterruption?.invoke()
        assertEquals(PlaybackState.Paused("one"), controller.state); assertEquals(1, engine.pauses)
    }
    @Test fun `pause can resume the same message and publishes state flow changes`() {
        val engine = FakePlayer(); val controller = AudioPlaybackController(engine)
        val observed = mutableListOf<PlaybackState>()
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            controller.stateFlow.collect { observed += it }
        }
        controller.play("one", file)
        controller.pause()
        controller.resume()
        assertEquals(PlaybackState.Playing("one"), controller.state)
        assertEquals(1, engine.resumes)
        assertTrue(observed.contains(PlaybackState.Paused("one")))
        job.cancel()
    }
    @Test fun `stop invalidates callbacks without releasing the singleton engine`() {
        val engine = FakePlayer(); val controller = AudioPlaybackController(engine)
        controller.play("one", file)
        controller.stop()
        engine.completions.single()()
        assertEquals(PlaybackState.Idle, controller.state)
        assertFalse(engine.released)
    }
    @Test fun `seek clamps negative position`() {
        val engine = FakePlayer(); val controller = AudioPlaybackController(engine)
        controller.play("one", file); controller.seekTo(-4)
        assertEquals(listOf(0), engine.seeks)
    }
    @Test fun `play failure and callback are exposed`() {
        val engine = FakePlayer().apply { fail = true }; val controller = AudioPlaybackController(engine)
        controller.play("one", file); assertEquals(PlaybackState.Failed("one"), controller.state)
        engine.fail = false; controller.play("two", file); engine.errors.last()()
        assertEquals(PlaybackState.Failed("two"), controller.state)
    }
    @Test fun `release invalidates callbacks`() {
        val engine = FakePlayer(); val controller = AudioPlaybackController(engine)
        controller.play("one", file); controller.release(); engine.errors.single()()
        assertTrue(engine.released); assertEquals(PlaybackState.Idle, controller.state)
    }
}
