package com.openmi.ride.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.openmi.ride.R
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// The instrument colors have specific meanings and remain distinct on monochrome Monet palettes.
internal object Instruments {
    val blue = Color(0xff33b4e5)
    val yellow = Color(0xffe5cf33)
    val purple = Color(0xff8833e5)
    val orange = Color(0xffce7d2c)
    val red = Color(0xffff3434)
    val green = Color(0xff18b749)
    val dark: Boolean @Composable get() = MaterialTheme.colorScheme.surface.luminance() < .5f
    val background: Color @Composable get() = MaterialTheme.colorScheme.surface
    val text: Color @Composable get() = if (dark) Color(0xffd7d7d7) else Color(0xff212121)
    val rim: Color @Composable get() = if (dark) Color(0xff505050) else Color(0xffc8c8c8)
}

private fun radial(angle: Float): Offset {
    val radians = Math.toRadians(angle.toDouble())
    return Offset(cos(radians).toFloat(), sin(radians).toFloat())
}

private data class Tick(val inner: Offset, val outer: Offset, val angle: Float, val width: Float)

/** The scale and the moving pointer use the same VESC angle, also for counterclockwise dials. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Gauge(
    diameter: Dp,
    scale: GaugeScale,
    title: String,
    unit: String,
    value: Float?,
    digits: String,
    modifier: Modifier = Modifier,
    accent: Color = Instruments.blue,
    average: String? = null,
    range: String? = null,
    source: String? = null,
    side: Int = 0
) {
    val available = value != null && value.isFinite()
    val angle = animateFloatAsState(scale.angle(value?.takeIf { available } ?: 0f),
        MaterialTheme.motionScheme.fastSpatialSpec(), label = title)
    val spoken = if (available) "$digits $unit" else stringResource(R.string.not_available)
    val description = listOfNotNull(title, spoken, source, average?.let { stringResource(R.string.average, it) },
        range?.let { "${stringResource(R.string.range_km)} $it km" }).joinToString(", ")
    Box(
        modifier.size(diameter).clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        ScaleFace(scale, angle, available, accent)
        if (range != null) {
            DialText(title.uppercase(), diameter, .056f, -.12f)
            DialText(range, diameter, minOf(.125f, .65f / range.length))
            DialText("KM\nRANGE", diameter, .048f, x = .295f)
            DialText(if (available) "$digits%" else "—", diameter, .084f, .15f)
        } else {
            val x = side * .018f
            val label = title.uppercase().replace("ESC TEMP", "TEMP\nESC").replace("MOTOR TEMP", "TEMP\nMOTOR")
            DialText(label, diameter, .06f, if ('\n' in label) -.16f else -.126f, x)
            val width = if (side == 0) .81f else .55f
            DialText(digits, diameter, minOf(.15f, width / digits.length), x = x)
            DialText(unit.uppercase(), diameter, .06f, .126f, x)
            if (average != null) {
                DialText(average, diameter, minOf(.14f, .64f / average.length), .256f)
                DialText("AVG", diameter, .057f, .38f)
            }
        }
    }
}

@Composable
internal fun DialText(text: String, diameter: Dp, ratio: Float, y: Float = 0f, x: Float = 0f) {
    // Dimension these as part of the face. The gauge also has a single spoken description.
    val font = with(LocalDensity.current) { (diameter * ratio).toSp() }
    Text(text, Modifier.offset(diameter * x, diameter * y),
        style = TextStyle(fontSize = font, lineHeight = font * 1.1, textAlign = TextAlign.Center,
            color = Instruments.text, fontFeatureSettings = "tnum"))
}

/** Build geometry and measure labels only when the scale, bounds or theme change. */
@Composable
private fun BoxScope.ScaleFace(scale: GaugeScale, needle: State<Float>, available: Boolean, accent: Color) {
    val measurer = rememberTextMeasurer(cacheSize = 18)
    val dark = Instruments.dark
    val rim = Instruments.rim
    val background = Instruments.background
    val foreground = Instruments.text
    val dim = if (dark) Color(0xff838383) else Color(0xff6e6e6e)
    Box(Modifier.matchParentSize().drawWithCache {
        val d = size.minDimension
        val origin = Offset(d * .5f, d * .5f)
        val zero = scale.angle(0f)
        val marks = scale.marks()
        val ticks = mutableListOf<Tick>()
        val labels = marks.mapIndexed { i, v ->
            val angle = scale.angle(v.toFloat())
            val dir = radial(angle)
            ticks += Tick(origin + dir * (d * .415f), origin + dir * (d * .465f), angle, d * .01f)
            if (i < marks.lastIndex) {
                val next = scale.angle(marks[i + 1].toFloat())
                for (j in 1..4) {
                    val theta = angle + (next - angle) * j / 5f
                    val minor = radial(theta)
                    ticks += Tick(origin + minor * (d * .43f), origin + minor * (d * .465f), theta, d * .0075f)
                }
            }
            val label = if (scale.step >= 1000) "${v / 1000}k" else v.toString()
            val layout = measurer.measure(label, TextStyle(fontSize = (d * .06f).toSp()))
            val center = origin + dir * (d * .33f)
            Triple(angle, layout, center - Offset(layout.size.width * .5f, layout.size.height * .5f))
        }
        val outer = Brush.linearGradient(.1f to rim, .7f to background, 1f to rim, start = Offset(d, 0f), end = Offset(0f, d))
        val inner = Brush.linearGradient(0f to background, .8f to rim, 1f to background, start = Offset(d, 0f), end = Offset(0f, d))
        val glow = Brush.radialGradient(.88f to accent.copy(alpha = 0f), 1f to accent.copy(alpha = .92f),
            center = origin, radius = d * .475f)
        val arrow = Path().apply {
            moveTo(d * .975f, d * .47f)
            quadraticTo(d * .946f, d * .489f, d * .87f, d * .494f)
            quadraticTo(d * .859f, d * .5f, d * .87f, d * .506f)
            quadraticTo(d * .946f, d * .511f, d * .975f, d * .53f)
            close()
        }
        val arrowColor = Brush.linearGradient(
            0f to accent, .42f to lerp(accent, Color.White, .35f), .49f to Color.White,
            .54f to Color.White, .6f to accent, 1f to lerp(accent, Color.Black, .55f),
            start = Offset(0f, d * .47f), end = Offset(0f, d * .53f)
        )
        val arcCorner = Offset(d * .06f, d * .06f)
        val arcSize = Size(d * .88f, d * .88f)
        val trace = Stroke(d * .07f)
        onDrawBehind {
            drawCircle(outer, d * .50f)
            drawCircle(inner, d * .486f)
            drawCircle(background, d * .472f)
            val angle = needle.value.coerceIn(minOf(scale.start, scale.start + scale.sweep),
                maxOf(scale.start, scale.start + scale.sweep))
            val low = minOf(angle, zero)
            val high = maxOf(angle, zero)
            fun ink(a: Float) = if (available && a in low..high) foreground else dim
            if (available && abs(angle - zero) > .01f) {
                drawArc(glow, zero, angle - zero, false, arcCorner, arcSize, style = trace)
            }
            ticks.forEach { drawLine(ink(it.angle), it.inner, it.outer, it.width) }
            labels.forEach { (a, layout, offset) -> drawText(layout, color = ink(a), topLeft = offset) }
            if (available) rotate(angle, origin) { drawPath(arrow, arrowColor) }
        }
    })
}
