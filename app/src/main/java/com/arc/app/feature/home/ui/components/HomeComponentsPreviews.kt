package com.arc.app.feature.home.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.theme.HomeColors

/** Render checks for the state components; open in Android Studio's split view. */

@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
private fun SkeletonHomePreview() {
    Box(modifier = Modifier.background(HomeColors.Canvas)) {
        SkeletonHome()
    }
}

@Preview(showBackground = true, widthDp = 412)
@Composable
private fun EmptyPitchPreview() {
    Box(
        modifier = Modifier
            .background(HomeColors.Canvas)
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        EmptyPitch(onRetry = {})
    }
}

@Preview(showBackground = true, widthDp = 412)
@Composable
private fun ErrorHomePreview() {
    Box(
        modifier = Modifier
            .background(HomeColors.Canvas)
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        ErrorHome(onRetry = {})
    }
}

@Preview(showBackground = true, widthDp = 412)
@Composable
private fun OfflineRetryBannerPreview() {
    Box(
        modifier = Modifier
            .background(HomeColors.Canvas)
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        OfflineRetryBanner(onRetry = {})
    }
}
