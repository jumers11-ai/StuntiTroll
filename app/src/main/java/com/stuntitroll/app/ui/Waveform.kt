package com.stuntitroll.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

@Composable
fun Waveform(peaks: FloatArray, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.fillMaxWidth().height(40.dp)) {
        if (peaks.isEmpty()) return@Canvas
        val barWidth = size.width / peaks.size
        val midY = size.height / 2f
        peaks.forEachIndexed { i, p ->
            val barHeight = (p * size.height).coerceAtLeast(2f)
            val x = i * barWidth + barWidth / 2f
            drawLine(
                color = color,
                start = Offset(x, midY - barHeight / 2f),
                end = Offset(x, midY + barHeight / 2f),
                strokeWidth = (barWidth * 0.6f).coerceAtLeast(2f)
            )
        }
    }
}
