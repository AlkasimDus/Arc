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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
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
import com.arc.app.feature.home.ui.theme.HomeSpacing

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
 * Loading skeleton for the Home feed area with the HOMEPAGE-SPEC v1 render geometry:
 * hero block (300dp, r24), chip row (88dp tile + 48dp pills), featured card (152dp, r20),
 * the three-card live rail (268dp cards clipped at the right edge, never wrapped) and the
 * quick 2x2 tiles (72dp, r16) — all on [HomeColors.Canvas] with [HomeColors.Track] blocks.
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
    val progress = rememberHomeShimmerProgress()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(HomeColors.Canvas)
            .testTag(HomeComponentTags.Skeleton),
        verticalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics { contentDescription = "Loading home" },
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
        ) {
            // (4) Hero block
            ShimmerBlock(
                progress = progress,
                shape = HomeShape.Hero,
                modifier = Modifier
                    .padding(horizontal = HomeSpacing.Horizontal)
                    .fillMaxWidth()
                    .height(300.dp)
                    .testTag(HomeComponentTags.SkeletonHero),
            )
            // (5) Chip row: tile + pills clip at the screen edge, exactly like the render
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
                        shape = HomeShape.AllTile,
                        modifier = Modifier.size(88.dp),
                    )
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Pill,
                        modifier = Modifier
                            .width(110.dp)
                            .height(48.dp),
                    )
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Pill,
                        modifier = Modifier
                            .width(96.dp)
                            .height(48.dp),
                    )
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Pill,
                        modifier = Modifier
                            .width(88.dp)
                            .height(48.dp),
                    )
                }
            }
            // (6) Featured card
            ShimmerBlock(
                progress = progress,
                shape = HomeShape.Card,
                modifier = Modifier
                    .padding(horizontal = HomeSpacing.Horizontal)
                    .fillMaxWidth()
                    .height(152.dp),
            )
            // (7) Live rail: exactly three cards, third clips at the right edge (no wrap)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(134.dp)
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
            // (8) Quick actions 2x2, h72 r16 gap12
            Column(
                modifier = Modifier.padding(horizontal = HomeSpacing.Horizontal),
                verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Tile,
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp),
                    )
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Tile,
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Tile,
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp),
                    )
                    ShimmerBlock(
                        progress = progress,
                        shape = HomeShape.Tile,
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp),
                    )
                }
            }
        }
    }
}
