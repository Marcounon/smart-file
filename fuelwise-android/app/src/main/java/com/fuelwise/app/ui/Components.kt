package com.fuelwise.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fuelwise.app.core.Point
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

private val Light = lightColorScheme(
    primary = Color(0xFF1B6B52), onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBDD), onPrimaryContainer = Color(0xFF05291D),
    secondary = Color(0xFF7A5A00), secondaryContainer = Color(0xFFFFE8A8), onSecondaryContainer = Color(0xFF2B1F00),
    tertiary = Color(0xFFB3261E),
    background = Color(0xFFF6F8F5), surface = Color(0xFFF6F8F5),
    surfaceVariant = Color(0xFFE3E9E4), onSurfaceVariant = Color(0xFF4C5650),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8FD6B8), onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF12503D), onPrimaryContainer = Color(0xFFCDEBDD),
    secondary = Color(0xFFF2C94C), secondaryContainer = Color(0xFF5A4300), onSecondaryContainer = Color(0xFFFFE8A8),
    tertiary = Color(0xFFFFB4AB),
    background = Color(0xFF111512), surface = Color(0xFF111512),
    surfaceVariant = Color(0xFF28302B), onSurfaceVariant = Color(0xFFBFC9C2),
)

@Composable
fun FuelWiseTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)

@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, trailing: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}

/** A big number with a caption under it; shows a dash when the value is missing. */
@Composable
fun Stat(label: String, value: String?, modifier: Modifier = Modifier, unit: String = "") {
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value ?: "–", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            if (value != null && unit.isNotEmpty()) {
                Text(" $unit", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(bottom = 3.dp))
            }
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun StatRow(vararg stats: Triple<String, String?, String>) {
    Row(Modifier.fillMaxWidth()) {
        stats.forEach { (label, value, unit) -> Stat(label, value, Modifier.weight(1f), unit) }
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

fun Double.fmt(decimals: Int = 0): String = if (decimals == 0) roundToInt().toString() else "%.${decimals}f".format(this)

fun minutesText(min: Int): String = "${min / 60}h ${"%02d".format(min % 60)}m"

/** Line chart of dated readings with an optional dashed target line. */
@Composable
fun LineChart(points: List<Point>, modifier: Modifier = Modifier, target: Double? = null, decimals: Int = 1) {
    if (points.size < 2) {
        Muted("Not enough readings in this period to draw a trend.", modifier.padding(vertical = 12.dp))
        return
    }
    val line = MaterialTheme.colorScheme.primary
    val goal = MaterialTheme.colorScheme.secondary
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    // Labels describe the readings; the axis also has to fit the target line.
    val lo = points.minOf { it.second }
    val hi = points.maxOf { it.second }
    val axisLo = minOf(lo, target ?: lo)
    val axisHi = maxOf(hi, target ?: hi)
    val pad = ((axisHi - axisLo) * 0.1).coerceAtLeast(0.5)
    val min = axisLo - pad
    val max = axisHi + pad
    val first = points.first().first
    val span = ChronoUnit.DAYS.between(first, points.last().first).coerceAtLeast(1).toFloat()
    val dates = DateTimeFormatter.ofPattern("d MMM")
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Muted("high ${hi.fmt(decimals)}")
            if (target != null) Text("target ${target.fmt(decimals)}", style = MaterialTheme.typography.bodySmall, color = goal)
        }
        Canvas(Modifier.fillMaxWidth().height(120.dp).padding(vertical = 4.dp)) {
            fun x(i: Int) = ChronoUnit.DAYS.between(first, points[i].first) / span * size.width
            fun y(v: Double) = (size.height - (v - min) / (max - min) * size.height).toFloat()
            drawLine(grid, Offset(0f, 0f), Offset(size.width, 0f))
            drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height))
            if (target != null) {
                drawLine(
                    goal, Offset(0f, y(target)), Offset(size.width, y(target)), strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)),
                )
            }
            val path = Path()
            points.indices.forEach { i -> if (i == 0) path.moveTo(x(i), y(points[i].second)) else path.lineTo(x(i), y(points[i].second)) }
            drawPath(path, line, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(line, 4.dp.toPx(), Offset(x(points.lastIndex), y(points.last().second)))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Muted(first.format(dates))
            Muted("low ${lo.fmt(decimals)}")
            Muted(points.last().first.format(dates))
        }
    }
}
