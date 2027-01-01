package com.skycast.weather

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import kotlin.math.*
import kotlin.random.Random

fun describe(c: Int) = when (c) {
    0 -> "Clear"; 1 -> "Mostly clear"; 2 -> "Partly cloudy"; 3 -> "Overcast"; 45, 48 -> "Fog"
    in 51..57 -> "Drizzle"; in 61..67 -> "Rain"; in 71..77 -> "Snow"; in 80..82 -> "Showers"
    85, 86 -> "Snow showers"; in 95..99 -> "Thunderstorm"; else -> "Unknown"
}
private fun rainy(c: Int) = c in 51..67 || c in 80..82 || c >= 95
private fun snowy(c: Int) = c in 71..77 || c in 85..86
fun minutes(iso: String) = if (iso.length >= 16) iso.substring(11, 13).toInt() * 60 + iso.substring(14, 16).toInt() else 0

@Composable
private fun clock(ms: Int) = rememberInfiniteTransition(label = "clock")
    .animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing)), label = "t")

@Composable
fun Sky(w: Weather?, dark: Boolean) {
    val code = w?.code ?: 1
    val day = w?.isDay ?: true
    val twilight = w != null && listOf(w.days[0].rise, w.days[0].set).any { abs(minutes(it) - minutes(w.local)) <= 45 }
    val (a, b) = when {
        twilight -> 0xFF3B3B7A to 0xFFE8875A
        !day -> 0xFF070B24 to 0xFF29386B
        rainy(code) -> 0xFF2B3A4F to 0xFF6B7F95
        snowy(code) || code >= 3 -> 0xFF4A6078 to 0xFF9DB0C4
        else -> 0xFF1759B5 to 0xFF78BDF0
    }
    val dim = if (dark) .35f else 0f
    val top by animateColorAsState(lerp(Color(a), Color.Black, dim), tween(1500), label = "top")
    val bottom by animateColorAsState(lerp(Color(b), Color.Black, dim), tween(1500), label = "bottom")
    val t by clock(30000)
    val dots = remember { List(100) { Offset(Random.nextFloat(), Random.nextFloat()) } }
    Canvas(Modifier.fillMaxSize()) {
        val (x, y) = size.width to size.height
        drawRect(Brush.verticalGradient(listOf(top, bottom)))
        if (!day && code <= 2) dots.forEachIndexed { i, p ->
            val glow = .3f + .6f * abs(sin((t * 10 + p.x) * PI)).toFloat()
            drawCircle(Color.White.copy(glow), 1f + i % 3, Offset(p.x * x, p.y * y * .6f))
        }
        if (day && code <= 2) {
            val pulse = sin(t * 12 * PI).toFloat() * 20
            listOf(360f, 240f, 130f).forEach { drawCircle(Color(0x28FFE082), it + pulse, Offset(x * .85f, y * .12f)) }
        }
        if (code >= 2) repeat(6) { i ->
            val cx = ((i * .19f + t) % 1f) * (x + 700) - 350
            val cy = y * (.07f + i * .12f)
            val c = Color.White.copy(if (day) .14f else .07f)
            drawCircle(c, 90f, Offset(cx, cy))
            drawCircle(c, 130f, Offset(cx + 100, cy - 40))
            drawCircle(c, 95f, Offset(cx + 210, cy))
        }
        if (rainy(code)) dots.forEach { p ->
            val fall = ((p.y + t * 30) % 1f) * y
            drawLine(Color(0x66CFE8FF), Offset(p.x * x, fall), Offset(p.x * x - 8, fall + 38), 3f)
        }
        if (snowy(code)) dots.forEachIndexed { i, p ->
            val sway = sin((t * 8 + p.y) * 2 * PI).toFloat() * 20
            drawCircle(Color.White.copy(.8f), 3f + i % 4, Offset(p.x * x + sway, ((p.y + t * 4) % 1f) * y))
        }
        if (code >= 95 && (t * 5) % 1f < .015f) drawRect(Color.White.copy(.25f))
    }
}

@Composable
fun WxIcon(code: Int, day: Boolean, side: Dp) {
    val t by clock(2400)
    Canvas(Modifier.size(side)) {
        val s = size.minDimension
        fun at(x: Float, y: Float) = Offset(x * s, y * s)
        val wave = sin(t * 2 * PI).toFloat()
        val sun = Color(0xFFFFC83D)
        val cloud = Color(0xFFB9CBE0)
        if (code <= 2) {
            val c = if (code == 2) at(.4f, .36f) else at(.5f, .5f)
            val r = s * if (code == 2) .18f else .25f
            if (day) {
                rotate(t * 45, c) {
                    repeat(8) { rotate(it * 45f, c) {
                        drawLine(sun, c - Offset(0f, r * 1.35f), c - Offset(0f, r * 1.7f), s * .045f, StrokeCap.Round)
                    } }
                }
                drawCircle(sun, r, c)
            } else {
                val full = Path().apply { addOval(Rect(c, r * 1.3f)) }
                val bite = Path().apply { addOval(Rect(c + Offset(r * (.7f + wave * .05f), -r * .5f), r * 1.1f)) }
                drawPath(Path.combine(PathOperation.Difference, full, bite), Color(0xFFD7DEF5))
            }
        }
        if (code >= 2) {
            val dx = wave * s * .025f
            drawCircle(cloud, s * .16f, at(.36f, .52f) + Offset(dx, 0f))
            drawCircle(cloud, s * .22f, at(.56f, .45f) + Offset(dx, 0f))
            drawRoundRect(cloud, at(.18f, .48f) + Offset(dx, 0f), Size(s * .68f, s * .2f), CornerRadius(s * .1f))
        }
        repeat(3) { i ->
            val x = .32f + i * .19f
            val fall = (t * 2 + i * .33f) % 1f
            val p = at(x, .72f + fall * .2f)
            if (rainy(code)) drawLine(Color(0xFF4DA3FF), p, p + at(-.025f, .07f), s * .045f, StrokeCap.Round)
            if (snowy(code)) drawCircle(Color(0xFF8FD0FF), s * .035f, p)
            if (code == 45 || code == 48) drawLine(cloud, at(.18f + wave * .04f, .74f + i * .09f),
                at(.82f + wave * .04f, .74f + i * .09f), s * .045f, StrokeCap.Round)
        }
        if (code >= 95) {
            val bolt = Path().apply {
                moveTo(s * .55f, s * .55f); lineTo(s * .42f, s * .78f); lineTo(s * .52f, s * .78f)
                lineTo(s * .45f, s * .98f); lineTo(s * .68f, s * .7f); lineTo(s * .56f, s * .7f); close()
            }
            drawPath(bolt, sun.copy(.6f + .4f * abs(wave)))
        }
    }
}
