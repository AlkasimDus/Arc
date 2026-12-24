package com.arc.app.feature.friendmatch.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.arc.app.MainActivity
import com.arc.app.R
import com.arc.app.core.config.FriendMatchFlagsProvider
import com.arc.app.core.lifecycle.AppForegroundMonitor
import com.arc.app.feature.friendmatch.data.session.FriendMatchSessionRepository
import com.arc.app.feature.friendmatch.data.session.GameCodeVault
import com.arc.app.feature.friendmatch.overlay.ui.OverlayTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps the match overlay alive while the player is inside eFootball (ARC-33).
 *
 * Start it through [OverlayServiceStarter] only. It is not sticky: after a process death nothing
 * comes back until the player asks again, and the session is then read from the server.
 */
@AndroidEntryPoint
class MatchOverlayService : Service() {

    @Inject lateinit var repository: FriendMatchSessionRepository
    @Inject lateinit var vault: GameCodeVault
    @Inject lateinit var flags: FriendMatchFlagsProvider
    @Inject lateinit var foreground: AppForegroundMonitor
    @Inject lateinit var launcher: EfootballLauncher
    @Inject lateinit var content: OverlayContent

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var window: SecureOverlayWindow? = null
    private var sessionId: String? = null
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android kills the app when a foreground start is not answered, so this comes first, even
        // for a command that turns out to be useless.
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            overlayNotification(this),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        val requested = intent?.getStringExtra(EXTRA_SESSION_ID)
        when {
            intent?.action == ACTION_STOP || requested == null -> stopSelf()
            requested != sessionId || job?.isActive != true -> open(requested)
        }
        return START_NOT_STICKY
    }

    private fun open(id: String) {
        closeOverlay()
        sessionId = id
        lateinit var controller: OverlaySessionController
        lateinit var controls: OverlayControls
        val window = SecureOverlayWindow(this, OverlayPositionStore(this)) { context ->
            composeOverlayView(context) {
                OverlayTheme { content.Content(controller.state, controls) }
            }
        }
        controller = OverlaySessionController(
            sessionId = id,
            repository = repository,
            vault = vault,
            flags = flags.flags,
            canDrawOverlays = canDrawOverlays(this),
            isArcInForeground = foreground.isForeground,
            window = window,
        )
        controls = Controls(controller)
        this.window = window
        job = scope.launch {
            controller.run()
            stopSelf()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        window?.keepOnScreen()
    }

    override fun onDestroy() {
        closeOverlay()
        scope.cancel()
        super.onDestroy()
    }

    /** Synchronous on purpose: a cancelled coroutine may only clean up after the caller returned. */
    private fun closeOverlay() {
        job?.cancel()
        job = null
        window?.hide()
        window = null
        sessionId = null
        vault.clear()
    }

    private inner class Controls(private val controller: OverlaySessionController) : OverlayControls {
        override fun startDrag() {
            window?.startDrag()
            controller.onUserInteraction()
        }

        override fun setExpanded(expanded: Boolean) {
            window?.setExpanded(expanded)
            controller.onUserInteraction()
        }

        override fun setTextInputActive(active: Boolean) {
            window?.setFocusable(active)
            controller.onUserInteraction()
        }

        override fun launchGame(): GameLaunchResult {
            controller.onUserInteraction()
            return launcher.launch()
        }

        override fun openArc() {
            startActivity(arcIntent(this@MatchOverlayService))
        }

        override fun hide() = stopSelf()
    }

    companion object {
        internal const val NOTIFICATION_ID = 4_101
        internal const val CHANNEL_ID = "fm_overlay"
        internal const val ACTION_STOP = "com.arc.app.friendmatch.overlay.STOP"
        internal const val EXTRA_SESSION_ID = "session_id"

        internal fun startIntent(context: Context, sessionId: String): Intent =
            Intent(context, MatchOverlayService::class.java).putExtra(EXTRA_SESSION_ID, sessionId)
    }
}

/** Android has no callback for a revoked overlay permission, so it is checked every second. */
private fun canDrawOverlays(context: Context): Flow<Boolean> = flow {
    while (true) {
        emit(Settings.canDrawOverlays(context))
        delay(PERMISSION_POLL_MS)
    }
}.distinctUntilChanged()

private const val PERMISSION_POLL_MS = 1_000L

private fun arcIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

/**
 * Fixed text for every session. It takes no session argument, so an opponent name, a score or a
 * room code cannot end up on the lock screen (contract §3/§8).
 */
internal fun overlayNotification(context: Context): Notification {
    ensureChannel(context)
    return NotificationCompat.Builder(context, MatchOverlayService.CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_overlay_notification)
        .setContentTitle(context.getString(R.string.fm_overlay_notification_title))
        .setContentText(context.getString(R.string.fm_overlay_notification_body))
        .setOngoing(true)
        .setSilent(true)
        .setShowWhen(false)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setContentIntent(
            PendingIntent.getActivity(context, 0, arcIntent(context), PendingIntent.FLAG_IMMUTABLE),
        )
        .addAction(
            0,
            context.getString(R.string.fm_overlay_notification_stop),
            PendingIntent.getService(
                context,
                0,
                Intent(context, MatchOverlayService::class.java).setAction(MatchOverlayService.ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()
}

private fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val channel = NotificationChannel(
        MatchOverlayService.CHANNEL_ID,
        context.getString(R.string.fm_overlay_channel_name),
        NotificationManager.IMPORTANCE_LOW,
    ).apply { setShowBadge(false) }
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
}

/** The only way to start or stop the overlay from the app. Call [start] from a tap handler. */
class OverlayServiceStarter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: FriendMatchSessionRepository,
    private val flags: FriendMatchFlagsProvider,
    private val foreground: AppForegroundMonitor,
) {
    /** What onboarding and the lobby should offer right now, without starting anything. */
    fun gate(sessionId: String): OverlayGate = overlayGate(
        flags = flags.flags.value,
        canDrawOverlays = Settings.canDrawOverlays(context),
        // An open, server-confirmed session: the lobby the player is tapping in holds it.
        hasActiveSession = repository.peek(sessionId)?.isActive == true,
    )

    fun start(sessionId: String): OverlayGate {
        if (!foreground.isForeground.value) return OverlayGate.ARC_NOT_IN_FOREGROUND
        val gate = gate(sessionId)
        if (gate != OverlayGate.ALLOWED) return gate
        return try {
            ContextCompat.startForegroundService(context, MatchOverlayService.startIntent(context, sessionId))
            OverlayGate.ALLOWED
        } catch (_: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: Arc left the foreground during the tap.
            OverlayGate.REFUSED_BY_SYSTEM
        } catch (_: SecurityException) {
            OverlayGate.REFUSED_BY_SYSTEM
        }
    }

    fun stop() {
        context.stopService(Intent(context, MatchOverlayService::class.java))
    }
}
