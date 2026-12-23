package com.nexusforge.studio.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The assistant's mark: eight rays that turn only while it is working. */
@Composable
fun SparkMark(size: Dp, animated: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val turn = if (animated) {
        val t = rememberInfiniteTransition(label = "spark")
        val v by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "turn")
        v
    } else 0f
    Canvas(Modifier.size(size).graphicsLayer { rotationZ = turn }) {
        val r = this.size.minDimension / 2f
        for (i in 0 until 8) {
            val a = i * PI / 4 - PI / 2
            val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
            drawLine(color, center + dir * (r * 0.2f), center + dir * (if (i % 2 == 0) r else r * 0.72f), r * 0.26f, StrokeCap.Round)
        }
    }
}
