package com.arc.app.core.domain

/**
 * One-off UI effects shared by every screen ViewModel (docs/06-architecture.md §4).
 * State lives in UiState; events are fire-and-forget (snackbar, navigation).
 */
sealed interface ScreenEvent {
    data class ShowMessage(val text: String) : ScreenEvent
    data class Navigate(val route: String) : ScreenEvent
}
