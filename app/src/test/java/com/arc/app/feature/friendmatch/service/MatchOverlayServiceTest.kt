package com.arc.app.feature.friendmatch.service

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.DisposableEffect
import com.arc.app.core.config.FriendMatchFlags
import com.arc.app.core.config.FriendMatchFlagsProvider
import com.arc.app.core.lifecycle.AppForegroundMonitor
import com.arc.app.feature.friendmatch.data.session.FakeGateway
import com.arc.app.feature.friendmatch.data.session.FakeRealtime
import com.arc.app.feature.friendmatch.data.session.GameCodeVault
import com.arc.app.feature.friendmatch.data.session.HOST_ID
import com.arc.app.feature.friendmatch.data.session.SESSION_ID
import com.arc.app.feature.friendmatch.data.session.ServerClock
import com.arc.app.feature.friendmatch.data.session.SharedSessionRepository
import com.arc.app.feature.friendmatch.data.session.session
import com.arc.app.feature.friendmatch.domain.session.SessionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSettings
import java.util.concurrent.TimeUnit

/**
 * ARC-33 — the real service with a real Compose window. Its collaborators are set by hand, because
 * the Hilt graph would open the production Supabase client.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MatchOverlayServiceTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gateway = FakeGateway()
    private val realtime = FakeRealtime()
    private val vault = GameCodeVault(scope)
    private val foreground = AppForegroundMonitor()
    private val flags = object : FriendMatchFlagsProvider {
        override val flags = MutableStateFlow(FriendMatchFlags(overlayEnabled = true, overlayKillSwitch = false))
    }
    private val clock = ServerClock(monotonicMs = { SystemClock.uptimeMillis() }, deviceWallMs = 0L)
    private val repository = SharedSessionRepository(
        gateway = gateway,
        realtime = realtime,
        vault = vault,
        clock = clock,
        scope = scope,
        identity = MutableStateFlow(HOST_ID),
        recovery = emptyFlow(),
    )
    private lateinit var arc: Activity
    private var visibleContents = 0

    private val content = OverlayContent { _, _ ->
        DisposableEffect(Unit) {
            visibleContents++
            onDispose { visibleContents-- }
        }
    }

    @Before
    fun openArc() {
        ShadowSettings.setCanDrawOverlays(true)
        arc = Robolectric.buildActivity(Activity::class.java).get()
        foreground.onActivityStarted(arc)
    }

    @After
    fun tearDown() = scope.cancel()

    /** A few frames at least: attaching and composing a window takes more than one. */
    private fun idle(seconds: Long = 0) =
        shadowOf(Looper.getMainLooper()).idleFor(seconds * 1_000 + 100, TimeUnit.MILLISECONDS)

    private fun service(content: OverlayContent = this.content) =
        // Attached but not created: onCreate is where Hilt would inject.
        Robolectric.buildService(MatchOverlayService::class.java).get().also {
            it.repository = repository
            it.vault = vault
            it.flags = flags
            it.foreground = foreground
            it.launcher = EfootballLauncher(app, flags)
            it.content = content
        }

    private fun MatchOverlayService.command(intent: Intent?) = onStartCommand(intent, 0, 1).also { idle() }

    private fun MatchOverlayService.start() = command(MatchOverlayService.startIntent(app, SESSION_ID))

    private fun leaveArc() = foreground.onActivityStopped(arc).also { idle() }

    private fun end() = serverSays(SessionStatus.COMPLETED)

    private fun serverSays(status: SessionStatus) {
        val updatedAt = gateway.server.updatedAtMicros + 1
        gateway.server = session(status = status, updatedAt = updatedAt)
        realtime.emit(updatedAt)
        idle()
    }

    private fun starter() = OverlayServiceStarter(app, repository, flags, foreground)

    private fun openInArc() = scope.launch { repository.observe(SESSION_ID).collect {} }.also { idle() }

    @Test
    fun `fifty start-stop cycles leave no window, code, subscription or service`() {
        repeat(50) { cycle ->
            val service = service()
            assertEquals(Service.START_NOT_STICKY, service.start())
            assertEquals("hidden while Arc is in front", 0, visibleContents)
            leaveArc()
            assertEquals("cycle $cycle", 1, visibleContents)
            scope.launch { repository.revealCode(SESSION_ID) }
            idle()
            assertNotNull(vault.revealed.value)

            service.onDestroy()
            assertNull("the code is gone when onDestroy returns", vault.revealed.value)
            assertEquals("and so is the window", 0, visibleContents)
            idle(seconds = 6)
            assertEquals(0, realtime.open)
            foreground.onActivityStarted(arc)
        }
        assertEquals(1, realtime.maxOpen)
    }

    @Test
    fun `starting again keeps the one window`() {
        val service = service()
        service.start()
        leaveArc()
        repeat(5) { service.start() }
        assertEquals(1, visibleContents)
        assertEquals(1, realtime.attempts)
        service.onDestroy()
    }

    @Test
    fun `it shows how the match ended for a minute and stops itself`() {
        val service = service()
        service.start()
        leaveArc()
        end()
        assertFalse(shadowOf(service).isStoppedBySelf)
        assertEquals(1, visibleContents)
        idle(seconds = 60)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertEquals(0, visibleContents)
        service.onDestroy()
    }

    @Test
    fun `it stops itself at once when the match ends inside Arc`() {
        val service = service()
        service.start()
        end()
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertEquals(0, visibleContents)
        service.onDestroy()
    }

    @Test
    fun `it stops itself within a second of losing the permission`() {
        val service = service()
        service.start()
        leaveArc()
        ShadowSettings.setCanDrawOverlays(false)
        idle(seconds = 1)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertEquals(0, visibleContents)
        service.onDestroy()
    }

    @Test
    fun `a restart without an intent stops and shows nothing`() {
        val service = service()
        assertEquals(Service.START_NOT_STICKY, service.command(null))
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertEquals(0, gateway.fetches)
        service.onDestroy()
    }

    @Test
    fun `the real overlay follows a match from the ready check to its end`() {
        val service = service(OverlayContentModule.provideOverlayContent(repository, vault, clock))
        service.start()
        leaveArc()
        for (status in listOf(
            SessionStatus.CODE_EXCHANGE,
            SessionStatus.IN_GAME,
            SessionStatus.RESULT_PENDING,
            SessionStatus.NEXT_GAME_READY,
            SessionStatus.COMPLETED,
        )) {
            serverSays(status)
            idle(seconds = 2)
            assertFalse("$status", shadowOf(service).isStoppedBySelf)
        }
        idle(seconds = 60)
        assertTrue(shadowOf(service).isStoppedBySelf)
        service.onDestroy()
    }

    @Test
    fun `the notification is the same for every session and names nothing`() {
        val service = service()
        service.start()
        leaveArc()
        scope.launch { repository.revealCode(SESSION_ID) }
        idle()
        val notification = shadowOf(service).lastForegroundNotification
        val extras = notification.extras
        val text = extras.keySet().joinToString { "$it=${extras.getCharSequence(it)}" }
        listOf("01234567", "Amina", "Bello", SESSION_ID).forEach { assertFalse(text, text.contains(it)) }
        assertEquals("Match overlay is on", extras.getCharSequence(Notification.EXTRA_TITLE))
        assertEquals("Tap to return to Arc.", extras.getCharSequence(Notification.EXTRA_TEXT))
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        val channel = app.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(MatchOverlayService.CHANNEL_ID)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        service.onDestroy()
    }

    @Test
    fun `the starter needs Arc in front and an open session`() {
        assertEquals(OverlayGate.NO_ACTIVE_SESSION, starter().start(SESSION_ID))
        openInArc()
        ShadowSettings.setCanDrawOverlays(false)
        assertEquals(OverlayGate.PERMISSION_MISSING, starter().start(SESSION_ID))
        ShadowSettings.setCanDrawOverlays(true)
        leaveArc()
        assertEquals(OverlayGate.ARC_NOT_IN_FOREGROUND, starter().start(SESSION_ID))
        assertNull("nothing was started so far", shadowOf(app).nextStartedService)

        foreground.onActivityStarted(arc)
        assertEquals(OverlayGate.ALLOWED, starter().start(SESSION_ID))
        val started = shadowOf(app).nextStartedService
        assertEquals(MatchOverlayService::class.java.name, started.component?.className)
        assertEquals(setOf(MatchOverlayService.EXTRA_SESSION_ID), started.extras?.keySet())
    }

    @Test
    fun `the game opens only when a valid configured package is installed`() {
        val launcher = EfootballLauncher(app, flags)
        fun configure(id: String) {
            flags.flags.value = flags.flags.value.copy(efootballPackageId = id)
        }
        listOf("", "  ", "not a package", "game", app.packageName).forEach {
            configure(it)
            assertEquals(it, GameLaunchResult.NOT_CONFIGURED, launcher.launch())
            assertEquals(it, GameAvailability.NOT_CONFIGURED, launcher.availability())
        }
        configure("com.example.game")
        assertEquals(GameLaunchResult.NOT_INSTALLED, launcher.launch())
        assertNull(shadowOf(app).nextStartedActivity)

        val main = ComponentName("com.example.game", "com.example.game.Main")
        shadowOf(app.packageManager).apply {
            addActivityIfNotPresent(main)
            addIntentFilterForActivity(
                main,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
            )
        }
        assertEquals(GameAvailability.READY, launcher.availability())
        assertEquals(GameLaunchResult.LAUNCHED, launcher.launch())
        val opened = shadowOf(app).nextStartedActivity
        assertEquals("com.example.game", opened.component?.packageName)
        assertNull("nothing is passed to the game", opened.extras)
    }
}
