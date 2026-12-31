package com.chesslens.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.chesslens.app.model.MoveClassification
import com.chesslens.app.model.MoveNode
import com.chesslens.app.model.PositionEvaluation
import kotlin.math.roundToInt

private val KEY_BADGES = setOf(
    MoveClassification.BRILLIANT,
    MoveClassification.GREAT,
    MoveClassification.MISTAKE,
    MoveClassification.MISS,
    MoveClassification.BLUNDER
)

@Composable
fun EvalGraph(
    totalPlies: Int,
    evalByPly: Map<Int, PositionEvaluation>,
    mainLineNodes: List<MoveNode>,
    currentPly: Int,
    onSelectPly: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val denom = totalPlies.coerceAtLeast(1)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1A1916))
            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(8.dp))
            .pointerInput(totalPlies) {
                detectTapGestures { offset ->
                    val rel = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSelectPly((rel * totalPlies).roundToInt())
                }
            }
            .pointerInput(totalPlies) {
                detectHorizontalDragGestures { change, _ ->
                    val rel = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSelectPly((rel * totalPlies).roundToInt())
                }
            }
    ) {
        val w = size.width
        val h = size.height

        // Midline equality dashed line
        drawLine(
            color = Color(0x7081B64C),
            start = Offset(0f, h / 2f),
            end = Offset(w, h / 2f),
            strokeWidth = 1.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
        )

        val evaluatedPlies = (0..totalPlies).filter { it == 0 || evalByPly.containsKey(it) }
        if (evaluatedPlies.isNotEmpty()) {
            val areaPath = Path()
            val linePath = Path()
            evaluatedPlies.forEachIndexed { idx, p ->
                val winPct = evalByPly[p]?.winPercentWhite ?: 50.0
                val x = (p.toFloat() / denom) * w
                val y = h - ((winPct / 100.0).toFloat() * h)
                if (idx == 0) {
                    areaPath.moveTo(x, y)
                    linePath.moveTo(x, y)
                } else {
                    areaPath.lineTo(x, y)
                    linePath.lineTo(x, y)
                }
            }
            val lastX = (evaluatedPlies.last().toFloat() / denom) * w
            areaPath.lineTo(lastX, h)
            areaPath.lineTo(0f, h)
            areaPath.close()

            drawPath(areaPath, color = Color(0xEAECE9E1))
            drawPath(linePath, color = Color(0xFF8B8880), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
        }

        // Key move classification dots
        for (m in mainLineNodes) {
            val cls = m.classification ?: continue
            if (cls !in KEY_BADGES) continue
            val ev = evalByPly[m.ply] ?: continue
            val x = (m.ply.toFloat() / denom) * w
            val y = (h - ((ev.winPercentWhite / 100.0).toFloat() * h)).coerceIn(6f, h - 6f)
            drawCircle(color = Color(0xFF1A1916), radius = 6f, center = Offset(x, y))
            drawCircle(color = cls.color, radius = 4.2f, center = Offset(x, y))
        }

        // Current ply vertical cursor
        val cx = (currentPly.coerceIn(0, totalPlies).toFloat() / denom) * w
        drawLine(
            color = Color(0xFF81B64C),
            start = Offset(cx, 0f),
            end = Offset(cx, h),
            strokeWidth = 3f
        )
        val cy = evalByPly[currentPly]?.let {
            (h - ((it.winPercentWhite / 100.0).toFloat() * h)).coerceIn(5f, h - 5f)
        } ?: (h / 2f)
        drawCircle(color = Color(0xFF1B1A17), radius = 6.5f, center = Offset(cx, cy))
        drawCircle(color = Color(0xFF81B64C), radius = 4.5f, center = Offset(cx, cy))
    }
}
