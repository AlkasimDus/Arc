package com.arc.app.feature.friendmatch.service

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.arc.app.core.config.FriendMatchFlagsProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

enum class GameAvailability {
    /** No verified package id is configured, so the action stays disabled (contract §8/§9). */
    NOT_CONFIGURED,
    NOT_INSTALLED,
    READY,
}

enum class GameLaunchResult { LAUNCHED, NOT_CONFIGURED, NOT_INSTALLED, FAILED }

/**
 * Opens eFootball, and does nothing else to it: no extras, no automation, no reading of its screen.
 *
 * Call [launch] from a tap handler only. Pushes, realtime events and timers must never reach it
 * (contract §8/§10); `ManifestPrivacyAuditTest` checks who does.
 */
class EfootballLauncher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val flags: FriendMatchFlagsProvider,
) {
    fun availability(): GameAvailability = when {
        configuredPackage() == null -> GameAvailability.NOT_CONFIGURED
        launchIntent() == null -> GameAvailability.NOT_INSTALLED
        else -> GameAvailability.READY
    }

    fun launch(): GameLaunchResult {
        if (configuredPackage() == null) return GameLaunchResult.NOT_CONFIGURED
        val intent = launchIntent() ?: return GameLaunchResult.NOT_INSTALLED
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            GameLaunchResult.LAUNCHED
        } catch (_: ActivityNotFoundException) {
            // Uninstalled or disabled between the lookup and the tap.
            GameLaunchResult.NOT_INSTALLED
        } catch (_: SecurityException) {
            GameLaunchResult.FAILED
        }
    }

    /** Null for a blank or malformed value, and never a guessed replacement for one. */
    private fun configuredPackage(): String? =
        flags.flags.value.efootballPackageId.takeIf { PACKAGE_ID.matches(it) && it != context.packageName }

    private fun launchIntent(): Intent? =
        configuredPackage()?.let(context.packageManager::getLaunchIntentForPackage)

    private companion object {
        val PACKAGE_ID = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    }
}
