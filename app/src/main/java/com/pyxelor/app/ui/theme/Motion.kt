package com.pyxelor.app.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

object PyxelorMotion {
    fun <T> softSpring() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMedium
    )
}
