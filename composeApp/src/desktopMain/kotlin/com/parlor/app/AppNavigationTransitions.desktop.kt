package com.parlor.app

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation3.scene.Scene

private const val DESKTOP_NAVIGATION_TRANSITION_MILLIS = 200
private const val DESKTOP_UNDERLAY_ALPHA = 0.92f
private val DesktopNavigationEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

internal actual fun <T : Any> platformNavigationTransitionSpec(
    layoutDirection: LayoutDirection,
): AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform = {
    val towards = navigationForwardDirection(layoutDirection)
    val slideSpec = tween<IntOffset>(DESKTOP_NAVIGATION_TRANSITION_MILLIS, easing = DesktopNavigationEasing)
    val fadeSpec = tween<Float>(DESKTOP_NAVIGATION_TRANSITION_MILLIS, easing = DesktopNavigationEasing)
    ContentTransform(
        targetContentEnter = slideIntoContainer(
            towards = towards,
            initialOffset = { it / 5 },
            animationSpec = slideSpec,
        ) + fadeIn(animationSpec = fadeSpec),
        initialContentExit = slideOutOfContainer(
            towards = towards,
            targetOffset = { it / 10 },
            animationSpec = slideSpec,
        ) + fadeOut(targetAlpha = DESKTOP_UNDERLAY_ALPHA, animationSpec = fadeSpec),
        targetContentZIndex = 1f,
    )
}

internal actual fun <T : Any> platformNavigationPopTransitionSpec(
    layoutDirection: LayoutDirection,
): AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform = {
    val towards = navigationBackDirection(layoutDirection)
    val slideSpec = tween<IntOffset>(DESKTOP_NAVIGATION_TRANSITION_MILLIS, easing = DesktopNavigationEasing)
    val fadeSpec = tween<Float>(DESKTOP_NAVIGATION_TRANSITION_MILLIS, easing = DesktopNavigationEasing)
    ContentTransform(
        targetContentEnter = slideIntoContainer(
            towards = towards,
            initialOffset = { it / 10 },
            animationSpec = slideSpec,
        ) + fadeIn(initialAlpha = DESKTOP_UNDERLAY_ALPHA, animationSpec = fadeSpec),
        initialContentExit = slideOutOfContainer(
            towards = towards,
            targetOffset = { it / 5 },
            animationSpec = slideSpec,
        ) + fadeOut(animationSpec = fadeSpec),
        targetContentZIndex = -1f,
    )
}

internal actual fun <T : Any> platformNavigationPredictivePopTransitionSpec(
    layoutDirection: LayoutDirection,
): AnimatedContentTransitionScope<Scene<T>>.(Int) -> ContentTransform = { swipeEdge ->
    val towards = navigationPredictiveBackDirection(swipeEdge, layoutDirection)
    val slideSpec = tween<IntOffset>(DESKTOP_NAVIGATION_TRANSITION_MILLIS, easing = LinearEasing)
    val fadeSpec = tween<Float>(DESKTOP_NAVIGATION_TRANSITION_MILLIS, easing = LinearEasing)
    ContentTransform(
        targetContentEnter = slideIntoContainer(
            towards = towards,
            initialOffset = { it / 10 },
            animationSpec = slideSpec,
        ) + fadeIn(initialAlpha = DESKTOP_UNDERLAY_ALPHA, animationSpec = fadeSpec),
        initialContentExit = slideOutOfContainer(
            towards = towards,
            targetOffset = { it / 5 },
            animationSpec = slideSpec,
        ) + fadeOut(animationSpec = fadeSpec),
        targetContentZIndex = -1f,
    )
}
