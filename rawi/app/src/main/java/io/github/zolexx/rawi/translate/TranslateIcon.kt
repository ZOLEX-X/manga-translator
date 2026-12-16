// From https://github.com/google/material-design-icons (Material Symbols Rounded "translate")
// Copyright Google LLC, Apache-2.0
package io.github.zolexx.rawi.translate

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

val TranslateIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Rounded.Translate",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 960f,
        viewportHeight = 960f,
    )
        // The source SVG uses a viewBox starting at y = -960.
        .addGroup(translationY = 960f)
        .addPath(
            pathData = addPathNodes(
                "m584-197-38 98q-3 8-10.5 13.5T519-80q-16 0-25-13t-3-28l160-415q4-11 13.5-17.5T685-560h29q1" +
                    "1 0 20.5 6.5T748-536l160 415q6 15-3 28t-25 13q-10 0-17.5-5.5T852-100l-38-97H584ZM363-401 1" +
                    "83-222q-9 8-21 8.5t-21-8.5q-9-9-9-21t9-21l180-180q-51-53-85.5-107.5T183-660h65q16 43 43.5 " +
                    "85t72.5 88q46-48 85-117.5T505-740H70q-13 0-21.5-8.5T40-770q0-13 8.5-21.5T70-800h260v-50q0-" +
                    "13 8.5-21.5T360-880q13 0 21.5 8.5T390-850v50h260q13 0 21.5 8.5T680-770q0 13-8.5 21.5T650-7" +
                    "40h-83q-17 78-61.5 159.5T406-443l102 104-24 63-121-125Zm242 149h188l-94-248-94 248Z",
            ),
            fill = SolidColor(androidx.compose.ui.graphics.Color.Black),
        )
        .clearGroup()
        .build()
}
