package com.arc.app.feature.home.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeShape
import com.arc.app.feature.home.ui.theme.HomeSizeClass
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.LocalHomeMetrics

/** Shimmer band shared by every skeleton block; allocated once per process, never per frame. */
private val ShimmerBand = Brush.horizontalGradient(
    listOf(
        Color.Transparent,
        HomeColors.Card.copy(alpha = 0.65f),
        Color.Transparent,
    ),
)

/**
 * Single infinite transition driving all skeleton blocks. Read only inside `graphicsLayer`
 * lambdas, so the shimmer never recomposes the skeleton.
 */
@Composable
private fun rememberHomeShimmerProgress(): State<Float> {
    val transition = rememberInfiniteTransition(label = "home_skeleton_shimmer")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "home_skeleton_shimmer_progress",
    )
}

@Composable
private fun ShimmerBlock(
    progress: State<Float>,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(HomeColors.Track),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Sweep the band left -> right. The state read happens in the layer block,
                    // so a frame tick updates the layer only: no recomposition, no allocation.
                    translationX = (progress.value * 2f - 1f) * size.width
                }
                .background(ShimmerBand),
        )
    }
}

/**
 * Loading skeleton for the Home feed area with DEC-004v2 scale-aware vertical geometry and
 * DEC-005 chips row (no All tile): hero block ([LocalHomeMetrics.heroHeight], r24), chip row
 * starting with the Tournaments pill (48dp touch floor, fixed), featured card (152dp scaled,
 * min 128dp, r20), three-card live rail (container 134dp scaled, min 130dp; fixed 268dp card
 * width with 3rd clipped at the right edge) and quick 2x2 tiles (72dp scaled, min 48dp, r16)
 * — all on [HomeColors.Canvas] with [HomeColors.Track] blocks.
 *
 * Horizontal spacing/padding and touch-target floors stay fixed; content is centered and capped
 * at 600dp on [HomeSizeClass.Medium]/[HomeSizeClass.Expanded].
 *
 * TalkBack gets exactly one node, "Loading home": the whole block subtree is collapsed with
 * [clearAndSetSemantics]. The shimmer runs from one infinite transition and each block sweeps a
 * remembered [Brush] inside its `graphicsLayer` lambda, so no frame recomposes the skeleton and
 * nothing is allocated per frame.
 *
 * Meant for the scrollable feed area — render the static top bar, greeting and search above it.
 */
@Composable
fun SkeletonHome(modifier: Modifier = Modifier) {
    val metrics = LocalHomeMetrics.current
    val sectionGap = metrics.vs(HomeSpacing.SectionGap)
    val itemGap = metrics.vs(HomeSpacing.ItemGap)
    val heroHeight = metrics.heroHeight
    val featuredHeight = maxOf(metrics.vs(152.dp), 128.dp)
    val railHeight = maxOf(metrics.vs(134.dp), 130.dp)
    val quickTileHeight = maxOf(metrics.vs(72.dp), HomeSpacing.TouchTarget)
    val progress = rememberHomeShimmerProgress()
    val columnModifier = if (metrics.sizeClass != HomeSizeClass.Compact) {
        Modifier
            .widthIn(max = metrics.contentMaxWidth ?: 600.dp)
            .fillMaxWidth()
    } else {
        Modifier.fillMaxWidth()
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(HomeColors.Canvas)
            .testTag(HomeComponentTags.Skeleton),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = columnModifier
                .clearAndSetSemantics { contentDescription = "Loading home" },
            verticalArrangement = Arrangement.spacedBy(sectionGap),
        ) {
            // (4) Hero block — elastic heroHeight (DEC-004v2 §2)
            ShimmerBlock(
                progress = progress,
                shape = HomeShape.Hero,
                modifier = Modifier
                    .padding(horizontal = HomeSpacing.Horizontal)
                    .fillMaxWidth()
                    .height(heroHeight)
                    .testTag(HomeComponentTags.SkeletonHero),
            )
            // (5) Chip row (DEC-005): Tournaments pill first, 48dp touch floor; no All tile.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clipToBounds(),
            ) {
                Row(
                    modifier = Modifier.padding(start = HomeSpacing.Horizontal),
                    horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
                ) {
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Pill,
                        modifier = Modifier
                            .width(110.dp)
                            .height(HomeSpacing.TouchTarget),
                    )
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Pill,
                        modifier = Modifier
                            .width(96.dp)
                            .height(HomeSpacing.TouchTarget),
                    )
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Pill,
                        modifier = Modifier
                            .width(88.dp)
                            .height(HomeSpacing.TouchTarget),
                    )
                }
            }
            // (6) Featured card — scaled vertical height, min 128dp floor
            ShimmerBlock(
                progress = progress,
                shape = HomeShape.Card,
                modifier = Modifier
                    .padding(horizontal = HomeSpacing.Horizontal)
                    .fillMaxWidth()
                    .height(featuredHeight),
            )
            // (7) Live rail: scaled container height (>=130dp), fixed 268dp card width with 3rd clip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(railHeight)
                    .clipToBounds(),
            ) {
                Row(
                    modifier = Modifier.padding(start = HomeSpacing.Horizontal),
                    horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
                ) {
                    repeat(3) {
                        ShimmerBlock(
                            progress = progress,
                            shape = HomeShape.Card,
                            modifier = Modifier
                                .width(268.dp)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
            // (8) Quick actions 2x2: scaled height (>=48dp touch floor), fixed h-gap/h-pad
            Column(
                modifier = Modifier.padding(horizontal = HomeSpacing.Horizontal),
                verticalArrangement = Arrangement.spacedBy(itemGap),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Tile,
                        modifier = Modifier
                            .weight(1f)
                            .height(quickTileHeight),
                    )
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Tile,
                        modifier = Modifier
                            .weight(1f)
                            .height(quickTileHeight),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Tile,
                        modifier = Modifier
                            .weight(1f)
                            .height(quickTileHeight),
                    )
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Tile,
                        modifier = Modifier
                            .weight(1f)
                            .height(quickTileHeight),
                    )
                }
            }
        }
    }
}
