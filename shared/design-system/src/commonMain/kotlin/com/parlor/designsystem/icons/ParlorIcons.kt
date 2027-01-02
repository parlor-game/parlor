/*
 * Copyright 2020 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.parlor.designsystem.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Small, dependency-free vector set used by Parlor controls.
 *
 * Keeping the reviewed icons here avoids font-dependent Unicode glyphs and the
 * binary cost of the full Material Icons artifact. Directional vectors opt in
 * to Compose's automatic RTL mirroring.
 */
object ParlorIcons {
    val Lantern: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder("Parlor.Lantern", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9f, 5f)
                horizontalLineTo(15f)
                moveTo(8f, 8f)
                horizontalLineTo(16f)
                lineTo(17f, 17f)
                quadTo(17f, 20f, 14f, 20f)
                horizontalLineTo(10f)
                quadTo(7f, 20f, 7f, 17f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 11.5f)
                quadTo(15.3f, 16.4f, 12f, 16.4f)
                quadTo(8.7f, 16.4f, 12f, 11.5f)
                close()
            }
        }.build()
    }

    val GamesGrid: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("GamesGrid") {
            for (top in listOf(3f, 13f)) {
                for (left in listOf(3f, 13f)) {
                    moveTo(left, top)
                    lineTo(left + 8f, top)
                    lineTo(left + 8f, top + 8f)
                    lineTo(left, top + 8f)
                    close()
                    moveTo(left + 2f, top + 2f)
                    lineTo(left + 2f, top + 6f)
                    lineTo(left + 6f, top + 6f)
                    lineTo(left + 6f, top + 2f)
                    close()
                }
            }
        }
    }

    val Profile: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("Profile") {
            moveTo(12f, 3.5f)
            curveTo(6.5f, 3.5f, 6.5f, 12f, 12f, 12f)
            curveTo(17.5f, 12f, 17.5f, 3.5f, 12f, 3.5f)
            close()
            moveTo(12f, 5.3f)
            curveTo(15.2f, 5.3f, 15.2f, 10.2f, 12f, 10.2f)
            curveTo(8.8f, 10.2f, 8.8f, 5.3f, 12f, 5.3f)
            close()
            moveTo(4f, 20.5f)
            curveTo(4f, 11.3f, 20f, 11.3f, 20f, 20.5f)
            lineTo(18f, 20.5f)
            curveTo(18f, 13.8f, 6f, 13.8f, 6f, 20.5f)
            close()
        }
    }

    val Settings: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("Settings") {
            moveTo(19.14f, 12.94f)
            curveToRelative(0.04f, -0.3f, 0.06f, -0.61f, 0.06f, -0.94f)
            curveToRelative(0.0f, -0.32f, -0.02f, -0.64f, -0.07f, -0.94f)
            lineToRelative(2.03f, -1.58f)
            curveToRelative(0.18f, -0.14f, 0.23f, -0.41f, 0.12f, -0.61f)
            lineToRelative(-1.92f, -3.32f)
            curveToRelative(-0.12f, -0.22f, -0.37f, -0.29f, -0.59f, -0.22f)
            lineToRelative(-2.39f, 0.96f)
            curveToRelative(-0.5f, -0.38f, -1.03f, -0.7f, -1.62f, -0.94f)
            lineTo(14.4f, 2.81f)
            curveToRelative(-0.04f, -0.24f, -0.24f, -0.41f, -0.48f, -0.41f)
            horizontalLineToRelative(-3.84f)
            curveToRelative(-0.24f, 0.0f, -0.43f, 0.17f, -0.47f, 0.41f)
            lineTo(9.25f, 5.35f)
            curveTo(8.66f, 5.59f, 8.12f, 5.92f, 7.63f, 6.29f)
            lineTo(5.24f, 5.33f)
            curveToRelative(-0.22f, -0.08f, -0.47f, 0.0f, -0.59f, 0.22f)
            lineTo(2.74f, 8.87f)
            curveTo(2.62f, 9.08f, 2.66f, 9.34f, 2.86f, 9.48f)
            lineToRelative(2.03f, 1.58f)
            curveTo(4.84f, 11.36f, 4.8f, 11.69f, 4.8f, 12.0f)
            reflectiveCurveToRelative(0.02f, 0.64f, 0.07f, 0.94f)
            lineToRelative(-2.03f, 1.58f)
            curveToRelative(-0.18f, 0.14f, -0.23f, 0.41f, -0.12f, 0.61f)
            lineToRelative(1.92f, 3.32f)
            curveToRelative(0.12f, 0.22f, 0.37f, 0.29f, 0.59f, 0.22f)
            lineToRelative(2.39f, -0.96f)
            curveToRelative(0.5f, 0.38f, 1.03f, 0.7f, 1.62f, 0.94f)
            lineToRelative(0.36f, 2.54f)
            curveToRelative(0.05f, 0.24f, 0.24f, 0.41f, 0.48f, 0.41f)
            horizontalLineToRelative(3.84f)
            curveToRelative(0.24f, 0.0f, 0.44f, -0.17f, 0.47f, -0.41f)
            lineToRelative(0.36f, -2.54f)
            curveToRelative(0.59f, -0.24f, 1.13f, -0.56f, 1.62f, -0.94f)
            lineToRelative(2.39f, 0.96f)
            curveToRelative(0.22f, 0.08f, 0.47f, 0.0f, 0.59f, -0.22f)
            lineToRelative(1.92f, -3.32f)
            curveToRelative(0.12f, -0.22f, 0.07f, -0.47f, -0.12f, -0.61f)
            lineTo(19.14f, 12.94f)
            close()
            moveTo(12.0f, 15.6f)
            curveToRelative(-1.98f, 0.0f, -3.6f, -1.62f, -3.6f, -3.6f)
            reflectiveCurveToRelative(1.62f, -3.6f, 3.6f, -3.6f)
            reflectiveCurveToRelative(3.6f, 1.62f, 3.6f, 3.6f)
            reflectiveCurveTo(13.98f, 15.6f, 12.0f, 15.6f)
            close()
        }
    }

    val Back: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("Back", autoMirror = true) {
            moveTo(15.4f, 3f)
            lineTo(17.2f, 4.8f)
            lineTo(10f, 12f)
            lineTo(17.2f, 19.2f)
            lineTo(15.4f, 21f)
            lineTo(6.4f, 12f)
            close()
        }
    }

    val ChevronNext: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("ChevronNext", autoMirror = true) {
            moveTo(9f, 6f)
            lineTo(15f, 12f)
            lineTo(9f, 18f)
            lineTo(7.6f, 16.6f)
            lineTo(12.2f, 12f)
            lineTo(7.6f, 7.4f)
            close()
        }
    }

    val Play: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("Play", autoMirror = true) {
            moveTo(8f, 5f)
            lineTo(19f, 12f)
            lineTo(8f, 19f)
            close()
        }
    }

    val Forward: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("Forward", autoMirror = true) {
            moveTo(12.0f, 4.0f)
            lineToRelative(-1.41f, 1.41f)
            lineTo(16.17f, 11.0f)
            horizontalLineTo(4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(12.17f)
            lineToRelative(-5.58f, 5.59f)
            lineTo(12.0f, 20.0f)
            lineToRelative(8.0f, -8.0f)
            close()
        }
    }

    val Pause: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("Pause") {
            moveTo(6.0f, 19.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(5.0f)
            horizontalLineTo(6.0f)
            verticalLineToRelative(14.0f)
            close()
            moveTo(14.0f, 5.0f)
            verticalLineToRelative(14.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(5.0f)
            horizontalLineToRelative(-4.0f)
            close()
        }
    }

    val Add: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("Add") {
            moveTo(19.0f, 13.0f)
            horizontalLineToRelative(-6.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(-6.0f)
            horizontalLineTo(5.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(6.0f)
            verticalLineTo(5.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(6.0f)
            verticalLineToRelative(2.0f)
            close()
        }
    }

    val Remove: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("Remove") {
            moveTo(19.0f, 13.0f)
            horizontalLineTo(5.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(2.0f)
            close()
        }
    }

    val MoveDown: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("MoveDown", "M12 3v18m-7-7 7 7 7-7")
    }
    val Award: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Award", "M19 9a7 7 0 1 1-14 0 7 7 0 0 1 14 0 M7 15l-2 7 6-3m5-4 3 7-6-3")
    }
    val Check: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Check", "M4 12l5 5L20 6")
    }
    val Eye: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Eye", "M2 12q10-15 20 0-10 15-20 0z M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0")
    }
    val Lock: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Lock", "M5 10h14v11H5z M8 10V7a4 4 0 0 1 8 0v3")
    }
    val Share: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Share", "M12 16V2m-5 5 5-5 5 5 M4 12v9h16v-9")
    }
    val Copy: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Copy", "M8 8h12v13H8z M4 16V3h11")
    }
    val Shuffle: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon(
            name = "Shuffle",
            data = "M3 6h2c6 0 7 12 13 12h3m-3-3 3 3-3 3 M3 18h2q3 0 5-4m4-5q2-3 4-3h3m-3-3 3 3-3 3",
            autoMirror = true,
        )
    }
    val Delete: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Delete", "M3 6h18M9 6V3h6v3M5 6l1 13q0 2 2 2h8q2 0 2-2l1-13M10 10v7m4-7v7")
    }
    val Edit: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Edit", "M4 16L17 3q1-1 2 0l2 2q1 1 0 2L8 20l-5 1zM14 6l4 4")
    }
    val Paste: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Paste", "M8 5H5v16h14V5h-3M8 3h8v4H8zM9 12h6m-6 4h4")
    }
    val Trophy: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Trophy", "M6 3h12v6a6 6 0 0 1-12 0zM6 5H2q0 7 5 7M18 5h4q0 7-5 7M12 15v5m-5 1h10")
    }
    // Three concentric quarter circles around (12, 18.5), with a solid hub.
    val Wifi: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder("Parlor.Wifi", 24.dp, 24.dp, ICON_VIEWPORT, ICON_VIEWPORT).apply {
            addPath(
                pathData = addPathNodes(
                    "M2.1 8.6a14 14 0 0 1 19.8 0 M5.28 11.78a9.5 9.5 0 0 1 13.44 0 M8.46 14.96a5 5 0 0 1 7.08 0",
                ),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
            )
            addPath(
                pathData = addPathNodes("M10.3 18.5a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0-3.4 0"),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }
    val Phone: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Phone", "M7 2h10q2 0 2 2v16q0 2-2 2H7q-2 0-2-2V4q0-2 2-2z M10 18h4")
    }
    val Home: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outlineIcon("Home", "M3 20V8l9-5 9 5v12H3z M9 20v-7h6v7")
    }

    val FolderOpen: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parlorIcon("FolderOpen") {
            moveTo(20.0f, 6.0f)
            horizontalLineToRelative(-8.0f)
            lineToRelative(-2.0f, -2.0f)
            horizontalLineTo(4.0f)
            curveToRelative(-1.11f, 0.0f, -1.99f, 0.89f, -1.99f, 2.0f)
            lineTo(2.0f, 18.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(16.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(8.0f)
            curveToRelative(0.0f, -1.11f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
            moveTo(20.0f, 18.0f)
            horizontalLineTo(4.0f)
            verticalLineTo(8.0f)
            horizontalLineToRelative(16.0f)
            verticalLineToRelative(10.0f)
            close()
        }
    }
}

private fun parlorIcon(
    name: String,
    autoMirror: Boolean = false,
    pathBuilder: PathBuilder.() -> Unit,
): ImageVector = ImageVector.Builder(
    name = "Parlor.$name",
    defaultWidth = ICON_VIEWPORT.dp,
    defaultHeight = ICON_VIEWPORT.dp,
    viewportWidth = ICON_VIEWPORT,
    viewportHeight = ICON_VIEWPORT,
    autoMirror = autoMirror,
).apply {
    path(
        fill = SolidColor(Color.Black),
        pathBuilder = pathBuilder,
    )
}.build()

private const val ICON_VIEWPORT = 24f

private fun outlineIcon(
    name: String,
    data: String,
    autoMirror: Boolean = false,
): ImageVector = ImageVector.Builder(
    name = "Parlor.$name",
    defaultWidth = ICON_VIEWPORT.dp,
    defaultHeight = ICON_VIEWPORT.dp,
    viewportWidth = ICON_VIEWPORT,
    viewportHeight = ICON_VIEWPORT,
    autoMirror = autoMirror,
).apply {
    addPath(
        pathData = addPathNodes(data),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}.build()
