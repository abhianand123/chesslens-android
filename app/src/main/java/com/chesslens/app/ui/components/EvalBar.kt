package com.chesslens.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chesslens.app.engine.ChessUtils

@Composable
fun EvalBar(
    scoreCp: Int,
    mate: Int?,
    winPercentWhite: Double,
    flipped: Boolean,
    modifier: Modifier = Modifier
) {
    val isMate0 = mate == 0
    val targetFraction = if (isMate0) {
        (winPercentWhite / 100.0).toFloat()
    } else {
        (winPercentWhite / 100.0).toFloat().coerceIn(0.03f, 0.97f)
    }
    val whiteFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 380),
        label = "evalBarFill"
    )

    val whiteAhead = if (mate != null) mate > 0 || (mate == 0 && scoreCp > 0) else scoreCp >= 0
    val label = ChessUtils.formatEvalScore(scoreCp, mate)
    val labelOnTop = if (!flipped) !whiteAhead else whiteAhead
    val labelColor = if (whiteAhead) Color(0xFF262421) else Color(0xFFF2F0EC)

    Box(
        modifier = modifier
            .width(26.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF262421))
            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(4.dp))
    ) {
        // White fill portion
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(whiteFraction)
                .align(if (!flipped) Alignment.BottomCenter else Alignment.TopCenter)
                .background(Color(0xFFF5F3EF))
        )

        // Equality midline tick
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .align(Alignment.Center)
                .background(Color(0x40000000))
        )

        // Numeric eval label
        Text(
            text = label,
            color = labelColor,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            modifier = Modifier
                .align(if (labelOnTop) Alignment.TopCenter else Alignment.BottomCenter)
                .padding(vertical = 4.dp)
        )
    }
}
