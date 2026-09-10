package com.simplesubscriptionmanager

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.atan2
import kotlin.math.sqrt

internal data class DonutSlice(
    val key: String,
    val label: String,
    val amount: Double,
    val color: Color,
    val accessibilityLabel: String = label,
)

internal fun summaryCenterAmountFontSizeSp(text: String): Float = when {
    text.length <= 5 -> 24f
    text.length <= 9 -> 18f
    text.length <= 13 -> 15f
    else -> 12f
}

internal fun summaryCenterAmountText(amountText: String, annual: Boolean): String =
    "$amountText/${if (annual) "年" else "月"}"

internal fun donutSeparatorAngles(values: List<Number>): List<Float> {
    val positiveTotal = values.sumOf { value -> value.toDouble().coerceAtLeast(0.0) }
    if (positiveTotal <= 0.0) return emptyList()
    var start = -90.0
    return buildList {
        values.forEach { value ->
            if (value.toDouble() > 0.0) {
                add(start.toFloat())
                start += value.toDouble() / positiveTotal * 360.0
            }
        }
    }
}

/** Returns the index of the clockwise segment at [angleDegrees], where 0° is twelve o'clock. */
internal fun findDonutSegment(
    angleDegrees: Float,
    radiusFraction: Float,
    values: List<Number>,
    innerRadiusFraction: Float = 0.58f,
): Int? {
    if (radiusFraction < innerRadiusFraction || radiusFraction > 1f) return null
    val total = values.map(Number::toDouble).filter { it > 0.0 }.sum()
    if (total <= 0.0) return null

    val normalizedAngle = ((angleDegrees % 360f) + 360f) % 360f
    var endAngle = 0.0
    values.forEachIndexed { index, value ->
        if (value.toDouble() > 0.0) {
            endAngle += value.toDouble() / total * 360.0
            if (normalizedAngle < endAngle || endAngle >= 360.0) return index
        }
    }
    return null
}

@Composable
internal fun SummaryDonutChart(
    slices: List<DonutSlice>,
    selectedKey: String?,
    onSliceClick: (DonutSlice) -> Unit,
    onCenterClick: () -> Unit,
    centerDescription: String,
    centerActionLabel: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 180.dp,
    backgroundColor: Color,
    centerContent: @Composable BoxScope.() -> Unit,
) {
    val values = slices.map(DonutSlice::amount)
    val fadedAlpha by animateFloatAsState(
        targetValue = if (selectedKey == null) 1f else 0.28f,
        animationSpec = tween(durationMillis = 150),
        label = "summary selection",
    )
    val actions = slices.filter { it.amount > 0.0 }.map { slice ->
        CustomAccessibilityAction(slice.accessibilityLabel) {
            onSliceClick(slice)
            true
        }
    }
    Box(
        modifier = modifier
            .size(diameter)
            .semantics { customActions = actions },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(values, selectedKey) {
                    detectTapGestures { point ->
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val dx = point.x - center.x
                        val dy = point.y - center.y
                        val radiusFraction = sqrt(dx * dx + dy * dy) / (minOf(size.width, size.height) / 2f)
                        val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                        findDonutSegment(angle, radiusFraction, values)?.let { onSliceClick(slices[it]) }
                    }
                },
        ) {
            val positiveTotal = slices.filter { it.amount > 0.0 }.sumOf { it.amount }
            val radius = size.minDimension / 2f
            val ringWidth = radius * (1f - 0.58f)
            val arcRadius = radius - ringWidth / 2f
            if (positiveTotal <= 0.0) {
                drawCircle(
                    color = backgroundColor.copy(alpha = 0.45f),
                    radius = arcRadius,
                    style = Stroke(width = ringWidth),
                )
            } else {
                var start = -90f
                slices.forEach { slice ->
                    if (slice.amount > 0.0) {
                        val sweep = (slice.amount / positiveTotal * 360.0).toFloat()
                        drawArc(
                            color = slice.color.copy(alpha = if (selectedKey == null || selectedKey == slice.key) 1f else fadedAlpha),
                            startAngle = start,
                            sweepAngle = sweep,
                            useCenter = false,
                            style = Stroke(width = ringWidth, cap = StrokeCap.Butt),
                        )
                        start += sweep
                    }
                }
                val separatorAngles = donutSeparatorAngles(values)
                if (separatorAngles.size > 1) {
                    val separatorSweep = Math.toDegrees(2.dp.toPx().toDouble() / arcRadius.toDouble()).toFloat()
                    separatorAngles.forEach { boundary ->
                        drawArc(
                            color = backgroundColor,
                            startAngle = boundary - separatorSweep / 2f,
                            sweepAngle = separatorSweep,
                            useCenter = false,
                            style = Stroke(width = ringWidth, cap = StrokeCap.Butt),
                        )
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .size(diameter * 0.58f)
                .testTag("summary_total_amount")
                .semantics { contentDescription = centerDescription }
                .clickable(onClickLabel = centerActionLabel, onClick = onCenterClick),
            contentAlignment = Alignment.Center,
            content = centerContent,
        )
    }
}
