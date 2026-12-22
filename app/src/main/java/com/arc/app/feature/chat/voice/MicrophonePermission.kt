package com.arc.app.feature.chat.voice

/** Screen-owned permission decisions; Android's launcher and Settings UI are wired separately. */
enum class MicrophonePermissionAction { START_RECORDING, REQUEST_PERMISSION, SHOW_RATIONALE }

fun microphonePermissionAction(granted: Boolean, previouslyDenied: Boolean): MicrophonePermissionAction =
    when {
        granted -> MicrophonePermissionAction.START_RECORDING
        previouslyDenied -> MicrophonePermissionAction.SHOW_RATIONALE
        else -> MicrophonePermissionAction.REQUEST_PERMISSION
    }
