package com.arc.app.feature.chat.voice

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RecorderControllerTest {
    private class FakeEngine : VoiceRecorderEngine {
        var duration = 1_000L
        var starts = 0
        var stops = 0
        var cancels = 0
        var failStart = false
        var failStop = false
        lateinit var file: File
        lateinit var onLimit: () -> Unit
        override fun start(file: File, onLimit: () -> Unit) {
            starts++
            this.file = file
            this.onLimit = onLimit
            if (failStart) error("start failed")
        }
        override fun stop(): CapturedRecording {
            stops++
            if (failStop) error("stop failed")
            return CapturedRecording(file, duration)
        }
        override fun cancel() { cancels++ }
        override fun amplitude() = 0
    }
    private fun file() = File.createTempFile("voice-test", ".m4a").apply { deleteOnExit() }
    private fun start(controller: RecorderController, file: File) {
        controller.requestRecording()
        controller.permissionResult(true, file)
    }

    @Test fun `denied permission never starts engine`() {
        val engine = FakeEngine(); val controller = RecorderController(engine)
        controller.requestRecording(); controller.permissionResult(false, file())
        assertEquals(RecorderState.PermissionDenied, controller.state)
        assertEquals(0, engine.starts)
    }
    @Test fun `grant starts and lock stays recording`() {
        val engine = FakeEngine(); val controller = RecorderController(engine)
        start(controller, file()); controller.lock()
        assertEquals(RecorderState.Recording(locked = true), controller.state)
        assertEquals(1, engine.starts)
    }
    @Test fun `short capture is deleted silently`() {
        val engine = FakeEngine().apply { duration = 999 }; val controller = RecorderController(engine)
        val f = file(); start(controller, f); controller.stop()
        assertEquals(RecorderState.Idle, controller.state); assertFalse(f.exists())
    }
    @Test fun `minimum and maximum duration produce drafts`() {
        for (duration in listOf(1_000L, 60_000L)) {
            val engine = FakeEngine().apply { this.duration = duration }; val controller = RecorderController(engine)
            start(controller, file()); controller.stop()
            assertEquals(duration, (controller.state as RecorderState.Draft).recording.durationMs)
        }
    }
    @Test fun `overlong capture is deleted`() {
        val engine = FakeEngine().apply { duration = 60_001 }; val controller = RecorderController(engine)
        val f = file(); start(controller, f); controller.stop()
        assertEquals(RecorderState.Idle, controller.state); assertFalse(f.exists())
    }
    @Test fun `limit callback stops only once`() {
        val engine = FakeEngine().apply { duration = 60_000 }; val controller = RecorderController(engine)
        start(controller, file()); engine.onLimit(); engine.onLimit()
        assertEquals(1, engine.stops); assertTrue(controller.state is RecorderState.Draft)
    }
    @Test fun `late limit callback from cancelled capture cannot stop a new capture`() {
        val engine = FakeEngine(); val controller = RecorderController(engine)
        start(controller, file()); val oldLimit = engine.onLimit
        controller.cancel(); start(controller, file())
        oldLimit()
        assertTrue(controller.state is RecorderState.Recording)
        assertEquals(0, engine.stops)
        engine.onLimit()
        assertEquals(1, engine.stops)
        assertTrue(controller.state is RecorderState.Draft)
    }
    @Test fun `late limit callback from finished capture cannot stop a new capture`() {
        val engine = FakeEngine(); val controller = RecorderController(engine)
        start(controller, file()); val oldLimit = engine.onLimit
        controller.stop(); controller.cancel(); start(controller, file())
        oldLimit()
        assertTrue(controller.state is RecorderState.Recording)
        assertEquals(1, engine.stops)
    }
    @Test fun `cancel recording calls engine and reset`() {
        val engine = FakeEngine(); val controller = RecorderController(engine)
        start(controller, file()); controller.cancel()
        assertEquals(1, engine.cancels); assertEquals(RecorderState.Idle, controller.state)
    }
    @Test fun `take draft transfers file without deleting it`() {
        val engine = FakeEngine(); val controller = RecorderController(engine)
        val f = file(); start(controller, f); controller.stop()
        assertEquals(f, controller.takeDraft()?.file)
        assertTrue(f.exists())
        assertEquals(RecorderState.Idle, controller.state)
    }
    @Test fun `cancel draft deletes file`() {
        val engine = FakeEngine(); val controller = RecorderController(engine)
        val f = file(); start(controller, f); controller.stop(); controller.cancel()
        assertFalse(f.exists()); assertEquals(RecorderState.Idle, controller.state)
    }
    @Test fun `start and stop failures are surfaced and cleaned up`() {
        val engine = FakeEngine().apply { failStart = true }; val controller = RecorderController(engine)
        start(controller, file()); assertTrue(controller.state is RecorderState.Failed)
        assertEquals(1, engine.cancels)
        controller.cancel(); engine.failStart = false; engine.failStop = true
        start(controller, file()); controller.stop(); assertTrue(controller.state is RecorderState.Failed)
        assertEquals(2, engine.cancels)
    }
}
