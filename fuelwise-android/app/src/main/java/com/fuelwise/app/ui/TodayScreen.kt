package com.fuelwise.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fuelwise.app.core.DailySnapshot
import com.fuelwise.app.core.Source
import com.fuelwise.app.core.Trends
import com.fuelwise.app.core.Units
import com.fuelwise.app.core.WorkoutKind
import com.fuelwise.app.data.HealthConnectSource
import java.time.format.DateTimeFormatter

private fun openHealthConnectInStore(context: Context) {
    val uri = Uri.parse("market://details?id=${HealthConnectSource.PROVIDER}&url=healthconnect%3A%2F%2Fonboarding")
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.android.vending").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun openHealthConnect(context: Context) {
    runCatching {
        context.startActivity(Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
fun TodayScreen(state: UiState, vm: AppViewModel, connect: () -> Unit, goTo: (Int) -> Unit) {
    val data = state.data
    val imperial = data.profile.imperial
    val today = state.snapshot
    val week = Trends.window(data.snapshots, state.today.minusDays(1), 7)
    fun avg(pick: (DailySnapshot) -> Double?) = Trends.mean(week.mapNotNull(pick))
    fun latest(pick: (DailySnapshot) -> Double?) = Trends.series(data.snapshots, pick).lastOrNull()
    fun monthChange(pick: (DailySnapshot) -> Double?): Double? {
        val pts = Trends.series(Trends.window(data.snapshots, state.today, 28), pick)
        return if (pts.size >= 2) pts.last().second - pts.first().second else null
    }
    fun signed(v: Double?, decimals: Int = 1) = v?.let { (if (it >= 0) "+" else "") + it.fmt(decimals) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text("Today", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Muted(state.today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")))
        }

        ConnectionCard(state, vm, connect)

        if (!data.profileConfirmed) {
            SectionCard("Finish setting up") {
                Text("Add your height, birth year and diet so calorie estimates and meals fit you.", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { goTo(2) }) { Text("Open profile") }
            }
        }

        state.targets?.let { t ->
            SectionCard("Fuel plan", trailing = data.goals.top().label) {
                StatRow(
                    Triple("target", t.kcal.toString(), "kcal"),
                    Triple("protein", t.proteinG.toString(), "g"),
                    Triple("burn est.", t.tdee.toString(), "kcal"),
                )
                state.meals?.let { m ->
                    val menu = m.meals.map { it.recipe.name } + m.custom.values.map { it.name } + m.extras.map { it.name }
                    Muted(menu.joinToString("  •  "))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Muted("Eaten so far: ${m.eatenKcal} kcal, ${m.eatenProteinG} g protein", Modifier.weight(1f))
                        TextButton(onClick = { goTo(1) }) { Text("See meals") }
                    }
                }
            }
        }

        SectionCard("Energy out", trailing = "Garmin") {
            StatRow(
                Triple("total today", today?.totalKcal?.fmt(), "kcal"),
                Triple("active", today?.activeKcal?.fmt(), "kcal"),
                Triple("steps", today?.steps?.let { "%,d".format(it) }, ""),
            )
            Muted(
                "7-day average: ${avg { it.totalKcal }?.fmt() ?: "–"} kcal, " +
                    "${avg { it.steps?.toDouble() }?.let { "%,d".format(it.toLong()) } ?: "–"} steps" +
                    (today?.distanceM?.let {
                        if (imperial) "  •  ${(it / 1609.34).fmt(1)} mi today" else "  •  ${(it / 1000).fmt(1)} km today"
                    } ?: ""),
            )
        }

        val night = today ?: data.snapshots.lastOrNull { it.localDate == state.today.minusDays(1) }
        SectionCard("Sleep", trailing = "Garmin") {
            StatRow(
                Triple(if (today?.sleepMinutes != null) "last night" else "latest night", night?.sleepMinutes?.let(::minutesText), ""),
                Triple("deep", night?.deepSleepMinutes?.let(::minutesText), ""),
                Triple("REM", night?.remSleepMinutes?.let(::minutesText), ""),
            )
            val avgSleep = avg { it.sleepHours }
            Muted(
                "7-day average: ${avgSleep?.fmt(1) ?: "–"} h" +
                    (night?.bedtimeMinute?.let { "  •  asleep at %02d:%02d".format((it / 60 + 12) % 24, it % 60) } ?: "") +
                    (night?.awakeMinutes?.let { "  •  awake $it min" } ?: ""),
            )
            if (avgSleep != null && avgSleep < 7) {
                Text("Under 7 h on average; this is factored into today's plan.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }
        }

        SectionCard("Training", trailing = "last 7 days") {
            val all = week + listOfNotNull(today)
            StatRow(
                Triple("strength", week.sumOf { it.strengthSessions }.toString(), "sessions"),
                Triple("lifting time", week.sumOf { it.strengthMinutes }.toString(), "min"),
                Triple("cardio", week.sumOf { it.cardioMinutes }.toString(), "min"),
            )
            val recent = all.sortedByDescending { it.date }.flatMap { s -> s.workouts.map { s.localDate to it } }.take(4)
            if (recent.isEmpty()) Muted("No workouts recorded this week.")
            recent.forEach { (date, w) ->
                val mark = when (w.kind) { WorkoutKind.STRENGTH -> "🏋️"; WorkoutKind.CARDIO -> "🏃"; else -> "•" }
                Muted("$mark ${date.format(DateTimeFormatter.ofPattern("EEE"))}  ${w.title}, ${w.minutes} min")
            }
        }

        SectionCard("Heart", trailing = "Garmin") {
            StatRow(
                Triple("resting HR", latest { it.restingHr?.toDouble() }?.second?.fmt(), "bpm"),
                Triple("HRV", latest { it.hrvMs }?.second?.fmt(), "ms"),
                Triple("VO2 max", latest { it.vo2Max }?.second?.fmt(1), ""),
            )
            Muted("4-week change: resting HR ${signed(monthChange { it.restingHr?.toDouble() }, 0) ?: "–"} bpm, HRV ${signed(monthChange { it.hrvMs }, 0) ?: "–"} ms")
        }

        val weighIn = latest { it.weightKg }
        SectionCard("Body composition", trailing = weighIn?.first?.format(DateTimeFormatter.ofPattern("d MMM")) ?: "Hume") {
            val unit = Units.massLabel(imperial)
            fun mass(v: Double?) = v?.let { Units.massFromKg(it, imperial).fmt(1) }
            StatRow(
                Triple("weight", mass(weighIn?.second), unit),
                Triple("body fat", latest { it.bodyFatPct }?.second?.fmt(1), "%"),
                Triple("lean mass", mass(latest { it.leanMassKg }?.second), unit),
            )
            StatRow(
                Triple("body water", mass(latest { it.bodyWaterKg }?.second), unit),
                Triple("bone", mass(latest { it.boneMassKg }?.second), unit),
                Triple("BMR", latest { it.bmrKcal }?.second?.fmt(), "kcal"),
            )
            val dw = monthChange { it.weightKg }?.let { Units.massFromKg(it, imperial) }
            val dl = monthChange { it.leanMassKg }?.let { Units.massFromKg(it, imperial) }
            val df = monthChange { it.bodyFatPct }
            if (weighIn == null) Muted("No scale readings yet. Step on your Hume scale and let Hume Health sync.")
            else {
                Muted("4-week change: weight ${signed(dw) ?: "–"} $unit, body fat ${signed(df) ?: "–"} pts, lean ${signed(dl) ?: "–"} $unit")
                if (dw != null && dl != null && dw < -0.5 && dl < dw * 0.4) {
                    Text(
                        "More than 40% of the weight you lost was lean mass. Keep protein up and lift.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionCard(state: UiState, vm: AppViewModel, connect: () -> Unit) {
    val context = LocalContext.current
    val sample = state.data.sampleMode
    if (sample) {
        SectionCard("Sample data") {
            Text("You are looking at made-up data, not your own.", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { vm.setSampleMode(false) }) { Text("Clear sample data") }
        }
        return
    }
    when (state.link) {
        Link.CHECKING -> LinearProgressIndicator(Modifier.fillMaxWidth())
        Link.NOT_INSTALLED, Link.UPDATE_REQUIRED -> SectionCard("Health Connect needed") {
            Text(
                "FuelWise reads Garmin and Hume data through Health Connect, Android's shared health store. " +
                    if (state.link == Link.NOT_INSTALLED) "It is not available on this phone yet." else "It needs an update.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { openHealthConnectInStore(context) }) { Text("Get Health Connect") }
                OutlinedButton(onClick = { vm.setSampleMode(true) }) { Text("Try sample data") }
            }
        }
        Link.NEEDS_PERMISSION -> SectionCard("Connect your data") {
            Text(
                "Allow FuelWise to read what Garmin Connect and Hume Health share with Health Connect. " +
                    "Access is read-only and the data stays on this phone.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = connect) { Text("Connect") }
                OutlinedButton(onClick = { vm.setSampleMode(true) }) { Text("Try sample data") }
            }
        }
        Link.CONNECTED -> SectionCard("Sources", trailing = if (state.syncing) "syncing…" else null) {
            val garmin = state.seen(Source.GARMIN)
            val hume = state.seen(Source.HUME)
            Text("${if (garmin) "✅" else "⚠️"} Garmin Connect   ${if (hume) "✅" else "⚠️"} Hume Health", style = MaterialTheme.typography.bodyMedium)
            if (!garmin) Muted("No Garmin data in the last 14 days. In Garmin Connect: More > Settings > Connected Apps > Health Connect, then turn on every data type.")
            if (!hume) Muted("No Hume data in the last 14 days. In Hume Health: Profile > Settings > connected apps, enable Health Connect, then take a reading.")
            state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.dismissMessage(); vm.refresh() }, enabled = !state.syncing) { Text("Sync now") }
                TextButton(onClick = connect) { Text("Permissions") }
                TextButton(onClick = { openHealthConnect(context) }) { Text("Health Connect") }
            }
        }
    }
}
