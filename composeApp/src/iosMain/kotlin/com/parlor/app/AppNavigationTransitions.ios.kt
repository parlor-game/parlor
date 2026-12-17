package com.parlor.app

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation3.scene.Scene

private const val IOS_NAVIGATION_TRANSITION_MILLIS = 300
private const val IOS_UNDERLAY_ALPHA = 0.88f
private val IosNavigationEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Crisp iOS-style push/pop transition with RTL mirroring, explicit z-ordering
 * so popping routes slide off on top without flashing, and subtle parallax.
 */
@OptIn(ExperimentalAnimationApi::class)
internal actual fun <T : Any> platformNavigationTransitionSpec(
    layoutDirection: LayoutDirection,
): AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform = {
    val towards = navigationForwardDirection(layoutDirection)
    val spec = tween<androidx.compose.ui.unit.IntOffset>(IOS_NAVIGATION_TRANSITION_MILLIS, easing = IosNavigationEasing)
    val fadeSpec = tween<Float>(IOS_NAVIGATION_TRANSITION_MILLIS, easing = IosNavigationEasing)
    ContentTransform(
        targetContentEnter = slideIntoContainer(
            towards = towards,
            animationSpec = spec,
        ),
        initialContentExit = slideOutOfContainer(
            towards = towards,
            targetOffset = { it / 4 },
            animationSpec = spec,
        ) + fadeOut(targetAlpha = IOS_UNDERLAY_ALPHA, animationSpec = fadeSpec),
        targetContentZIndex = 1f,
    )
}

@OptIn(ExperimentalAnimationApi::class)
internal actual fun <T : Any> platformNavigationPopTransitionSpec(
    layoutDirection: LayoutDirection,
): AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform = {
    val towards = navigationBackDirection(layoutDirection)
    val spec = tween<androidx.compose.ui.unit.IntOffset>(IOS_NAVIGATION_TRANSITION_MILLIS, easing = IosNavigationEasing)
    val fadeSpec = tween<Float>(IOS_NAVIGATION_TRANSITION_MILLIS, easing = IosNavigationEasing)
    ContentTransform(
        targetContentEnter = slideIntoContainer(
            towards = towards,
            initialOffset = { it / 4 },
            animationSpec = spec,
        ) + fadeIn(initialAlpha = IOS_UNDERLAY_ALPHA, animationSpec = fadeSpec),
        initialContentExit = slideOutOfContainer(
            towards = towards,
            animationSpec = spec,
        ),
        targetContentZIndex = -1f,
    )
}

@OptIn(ExperimentalAnimationApi::class)
internal actual fun <T : Any> platformNavigationPredictivePopTransitionSpec(
    layoutDirection: LayoutDirection,
): AnimatedContentTransitionScope<Scene<T>>.(Int) -> ContentTransform = { swipeEdge ->
    val towards = navigationPredictiveBackDirection(swipeEdge, layoutDirection)
    val spec = tween<androidx.compose.ui.unit.IntOffset>(IOS_NAVIGATION_TRANSITION_MILLIS, easing = LinearEasing)
    val fadeSpec = tween<Float>(IOS_NAVIGATION_TRANSITION_MILLIS, easing = LinearEasing)
    ContentTransform(
        targetContentEnter = slideIntoContainer(
            towards = towards,
            initialOffset = { it / 4 },
            animationSpec = spec,
        ) + fadeIn(initialAlpha = IOS_UNDERLAY_ALPHA, animationSpec = fadeSpec),
        initialContentExit = slideOutOfContainer(
            towards = towards,
            animationSpec = spec,
        ),
        targetContentZIndex = -1f,
    )
}
