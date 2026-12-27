package com.arc.app.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Frozen v1 tokens (design-system.md §1). No raw hexes in feature code. */
val ArcCanvas: Color = Color(0xFFF3F5F9)
val ArcCard: Color = Color(0xFFFFFFFF)
val ArcWhite: Color = Color(0xFFFFFFFF)

/** The ONLY divider/border treatment: 1dp in [ArcHairlineColor]. */
val ArcHairlineWidth: Dp = 1.dp
val ArcHairline: Color = Color(0xFFE9EDF5)
val ArcTrack: Color = Color(0xFFE9EDF5)

val ArcInk: Color = Color(0xFF091326)
val ArcInk2: Color = Color(0xFF475569)
val ArcInk3: Color = Color(0xFF7A8BA8)

/** ONLY brand accent — active nav, CTA, user-path. Never general decoration. */
val ArcOrange: Color = Color(0xFFFF6B00)
val ArcPeach: Color = Color(0xFFFBE8D8)

/** Chat unread badge only (status, not accent). */
val ArcBadgeRed: Color = Color(0xFFEF4444)

val ArcRadiusCard: Dp = 16.dp
val ArcRadiusButton: Dp = 14.dp

/** NO shadows anywhere; separation is hairline + surface tint only. */
val ArcElevation: Dp = 0.dp

/** Shared shell metrics (frozen heights / touch floors). */
val ArcTopBarHeight: Dp = 56.dp
val ArcBottomNavHeight: Dp = 80.dp
val ArcSearchFieldHeight: Dp = 48.dp
val ArcButtonHeight: Dp = 52.dp
val ArcMinTouchTarget: Dp = 48.dp
