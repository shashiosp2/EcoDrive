package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RashEventType
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.EmeraldEco
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SlateSurface
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min

fun ecoScoreColor(score: Int): Color = when {
    score >= 80 -> EmeraldEco
    score >= 60 -> AmberCaution
    else -> CoralAlert
}

@Composable
fun LiveGForceGauge(
    longitudinalG: Float,
    lateralG: Float,
    ecoScore: Int,
    speedValue: Double,
    speedUnit: String,
    tracking: Boolean,
    activeAlert: RashEventType?,
    calibrating: Boolean,
    modifier: Modifier = Modifier
) {
    val totalG = hypot(longitudinalG, lateralG)
    val targetRingColor = when {
        activeAlert != null -> CoralAlert
        !tracking -> BorderSubtle
        totalG > 0.36f -> AmberCaution
        else -> ecoScoreColor(ecoScore)
    }

    val ringColor by animateColorAsState(
        targetValue = targetRingColor,
        animationSpec = tween(durationMillis = 220),
        label = "gauge_ring_color"
    )
    val animatedScoreSweep by animateFloatAsState(
        targetValue = if (tracking) (ecoScore / 100f) * 260f else 260f,
        animationSpec = spring(stiffness = 220f),
        label = "eco_sweep"
    )
    val animatedLat by animateFloatAsState(
        targetValue = lateralG.coerceIn(-0.75f, 0.75f),
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 360f),
        label = "lat_g"
    )
    val animatedLong by animateFloatAsState(
        targetValue = longitudinalG.coerceIn(-0.75f, 0.75f),
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 360f),
        label = "long_g"
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val side = min(size.width, size.height)
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerRadius = side * 0.45f
            val innerTargetRadius = side * 0.31f

            // Subtle ambient radial glow
            if (tracking) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(ringColor.copy(alpha = 0.16f), Color.Transparent),
                        center = center,
                        radius = outerRadius * 1.18f
                    ),
                    radius = outerRadius * 1.18f,
                    center = center
                )
            }

            // Outer eco score track
            val arcTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
            val arcSize = Size(outerRadius * 2f, outerRadius * 2f)
            drawArc(
                color = SlateSurface,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = side * 0.042f, cap = StrokeCap.Round)
            )

            // Active eco score arc
            drawArc(
                color = if (tracking) ringColor else EmeraldEco.copy(alpha = 0.3f),
                startAngle = 140f,
                sweepAngle = animatedScoreSweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = side * 0.042f, cap = StrokeCap.Round)
            )

            // Concentric G-force reference rings
            drawCircle(
                color = BorderSubtle.copy(alpha = 0.55f),
                radius = innerTargetRadius,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawCircle(
                color = BorderSubtle.copy(alpha = 0.35f),
                radius = innerTargetRadius * 0.55f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            // Crosshair guides
            drawLine(
                color = BorderSubtle.copy(alpha = 0.3f),
                start = Offset(center.x - innerTargetRadius, center.y),
                end = Offset(center.x + innerTargetRadius, center.y),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = BorderSubtle.copy(alpha = 0.3f),
                start = Offset(center.x, center.y - innerTargetRadius),
                end = Offset(center.x, center.y + innerTargetRadius),
                strokeWidth = 1.dp.toPx()
            )

            // Live G-force puck
            val maxGDisplay = 0.65f
            val dotX = center.x + (animatedLat / maxGDisplay).coerceIn(-1f, 1f) * innerTargetRadius * 0.9f
            val dotY = center.y - (animatedLong / maxGDisplay).coerceIn(-1f, 1f) * innerTargetRadius * 0.9f
            val puckCenter = Offset(dotX, dotY)

            if (tracking) {
                drawLine(
                    color = ringColor.copy(alpha = 0.45f),
                    start = center,
                    end = puckCenter,
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = ringColor.copy(alpha = 0.28f),
                    radius = 16.dp.toPx(),
                    center = puckCenter
                )
                drawCircle(
                    color = ringColor,
                    radius = 7.dp.toPx(),
                    center = puckCenter
                )
            }
        }

        // Center telemetry readout
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = when {
                    calibrating -> "CALIBRATING"
                    tracking -> "LIVE SPEED"
                    else -> "READY"
                },
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    calibrating -> CyanTelemetry
                    activeAlert != null -> CoralAlert
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                letterSpacing = 1.6.sp
            )

            Text(
                text = String.format(Locale.US, "%.0f", speedValue),
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 52.sp,
                color = MaterialTheme.colorScheme.onBackground,
                lineHeight = 56.sp
            )

            Text(
                text = speedUnit,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = if (tracking) {
                    String.format(Locale.US, "%.2f G", totalG)
                } else {
                    "ECO ${ecoScore}"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (tracking) ringColor else EmeraldEco
            )
        }
    }
}

@Composable
fun EcoScoreRing(
    score: Int,
    size: Dp = 56.dp,
    strokeWidth: Dp = 5.dp,
    modifier: Modifier = Modifier
) {
    val color = ecoScoreColor(score)
    val sweep by animateFloatAsState(
        targetValue = (score.coerceIn(0, 100) / 100f) * 360f,
        animationSpec = spring(stiffness = 220f),
        label = "score_ring"
    )
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            drawArc(
                color = SlateSurface,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(
                    this.size.width - strokePx,
                    this.size.height - strokePx
                ),
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(
                    this.size.width - strokePx,
                    this.size.height - strokePx
                ),
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Text(
            text = "$score",
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = if (size >= 64.dp) 20.sp else 15.sp,
            color = color
        )
    }
}

@Composable
fun EcoTrendSparkline(
    scores: List<Int>,
    modifier: Modifier = Modifier
) {
    if (scores.isEmpty()) return
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val paddingY = 8.dp.toPx()
        val usableH = (h - paddingY * 2f).coerceAtLeast(1f)

        // Subtle target line at Eco 80
        val y80 = paddingY + usableH * (1f - 0.8f)
        drawLine(
            color = EmeraldEco.copy(alpha = 0.22f),
            start = Offset(0f, y80),
            end = Offset(w, y80),
            strokeWidth = 1.dp.toPx()
        )

        if (scores.size == 1) {
            val y = paddingY + usableH * (1f - (scores[0].coerceIn(0, 100) / 100f))
            drawRoundRect(
                color = ecoScoreColor(scores[0]),
                topLeft = Offset(w / 2f - 4.dp.toPx(), y - 4.dp.toPx()),
                size = Size(8.dp.toPx(), 8.dp.toPx()),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
            return@Canvas
        }

        val stepX = w / (scores.size - 1).coerceAtLeast(1)
        val path = Path()
        val points = scores.mapIndexed { idx, value ->
            val x = idx * stepX
            val y = paddingY + usableH * (1f - (value.coerceIn(0, 100) / 100f))
            Offset(x, y)
        }
        points.forEachIndexed { i, pt ->
            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
        }

        val fillPath = Path().apply {
            addPath(path)
            lineTo(points.last().x, h)
            lineTo(points.first().x, h)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(EmeraldEco.copy(alpha = 0.26f), Color.Transparent)
            )
        )
        drawPath(
            path = path,
            color = EmeraldEco,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )
        points.forEachIndexed { i, pt ->
            drawCircle(
                color = ecoScoreColor(scores[i]),
                radius = 4.dp.toPx(),
                center = pt
            )
        }
    }
}
