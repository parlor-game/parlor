package com.parlor.designsystem.components

/**
 * True on platforms whose [io.github.nativra.ui.navigation.AdaptiveNavigationBar]
 * already renders a native floating capsule (iOS 26+ Liquid Glass `UITabBar`),
 * so Compose must not wrap it in a second floating pill surface underneath.
 */
internal expect val usesNativeFloatingTabBar: Boolean
