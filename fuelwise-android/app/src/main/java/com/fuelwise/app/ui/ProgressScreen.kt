package com.fuelwise.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fuelwise.app.core.DailySnapshot
import com.fuelwise.app.core.Metric
import com.fuelwise.app.core.MilestoneStatus
import com.fuelwise.app.core.Track
import com.fuelwise.app.core.Trends
import com.fuelwise.app.core.Units
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dayMonth = DateTimeFormatter.ofPattern("d MMM")

@Composable
fun ProgressScreen(state: UiState, goTo: (Int) -> Unit) {
    val imperial = state.data.profile.imperial
    var days by rememberSaveable { mutableIntStateOf(30) }
    val window = Trends.window(state.data.snapshots, state.today, days)

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Progress", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        if (state.statuses.isEmpty()) {
            SectionCard("No milestones yet") {
                Muted("Add a target on the Goals tab to see whether you are on pace and what might be holding you back.")
                TextButton(onClick = { goTo(2) }) { Text("Add a milestone") }
            }
        }
        state.statuses.forEach { MilestoneCard(it, imperial) }

        state.habits?.let { h ->
            SectionCard("Last 4 weeks", trailing = "${h.days} days of data") {
                StatRow(
                    Triple("sleep / night", h.sleepHours?.fmt(1), "h"),
                    Triple("steps / day", h.steps?.let { "%,d".format(it.toLong()) }, ""),
                    Triple("burn / day", h.burnKcal?.fmt(), "kcal"),
                )
                StatRow(
                    Triple("strength / wk", h.strengthPerWeek.fmt(1), ""),
                    Triple("cardio / wk", h.cardioMinPerWeek.fmt(), "min"),
                    Triple("meals followed", h.mealAdherence?.let { (it * 100).fmt() }, "%"),
                )
                val slope = h.weightSlopeKgWeek
                if (slope != null) {
                    Muted(
                        "Weight trend: ${(if (slope >= 0) "+" else "") + Units.massFromKg(slope, imperial).fmt(2)} ${Units.massLabel(imperial)}/week" +
                            (h.impliedIntakeKcal?.let { ", which implies you eat about ${it.fmt()} kcal/day" } ?: "") + ".",
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(30, 90, 180).forEach { d ->
                FilterChip(selected = days == d, onClick = { days = d }, label = { Text("$d days") })
            }
        }

        @Composable
        fun chart(title: String, metric: Metric?, decimals: Int, pick: (DailySnapshot) -> Double?) {
            val target = metric?.let { m -> state.data.milestones.lastOrNull { it.metric == m }?.targetValue }
            val convert: (Double) -> Double = { v -> if (metric != null) Units.display(metric, v, imperial) else v }
            val points = Trends.series(window, pick).map { it.first to convert(it.second) }
            val unit = metric?.let { Units.unit(it, imperial) } ?: ""
            SectionCard(title, trailing = points.lastOrNull()?.let { "${it.second.fmt(decimals)} $unit".trim() }) {
                LineChart(points, target = target?.let(convert), decimals = decimals)
            }
        }
        chart("Weight", Metric.WEIGHT, 1) { it.weightKg }
        chart("Body fat", Metric.BODY_FAT, 1) { it.bodyFatPct }
        chart("Lean mass", Metric.LEAN_MASS, 1) { it.leanMassKg }
        chart("Resting heart rate", Metric.RESTING_HR, 0) { it.restingHr?.toDouble() }
        chart("Sleep (hours)", null, 1) { it.sleepHours }
        chart("Calories burned", null, 0) { s -> s.totalKcal.takeIf { s.localDate != state.today } }
    }
}

@Composable
private fun MilestoneCard(s: MilestoneStatus, imperial: Boolean) {
    val m = s.milestone
    val unit = Units.unit(m.metric, imperial)
    val decimals = if (m.metric == Metric.STEPS || m.metric == Metric.CARDIO_MINUTES) 0 else 1
    fun show(v: Double) = Units.display(m.metric, v, imperial).fmt(decimals)
    val warn = s.track == Track.BEHIND || s.track == Track.MISSED
    SectionCard(m.metric.label, trailing = "due ${LocalDate.parse(m.targetDate).format(dayMonth)}") {
        Text(
            s.track.label,
            style = MaterialTheme.typography.titleSmall,
            color = if (warn) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
        )
        Text(
            "${show(m.startValue)} → ${s.current?.let(::show) ?: "–"} now → ${show(m.targetValue)} $unit",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (s.progress != null) {
            LinearProgressIndicator(progress = { s.progress.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            val done = (s.progress * 100).coerceIn(-99.0, 100.0).fmt()
            Muted(
                (if (m.metric.habit) "$done% of target" else "$done% of the way, ${(s.expected * 100).fmt()}% of the time used") +
                    (s.projected?.let { "  •  at the current pace: ${it.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}" } ?: ""),
            )
        }
        if (s.reasons.isNotEmpty()) {
            Text(
                if (s.track == Track.NO_DATA) "What to check" else "Possible reasons",
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp),
            )
            s.reasons.forEach { r ->
                Column {
                    Text("• ${r.title}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Muted(r.detail, Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}
