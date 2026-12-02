@file:OptIn(ExperimentalLayoutApi::class)

package com.fuelwise.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fuelwise.app.core.DietStyle
import com.fuelwise.app.core.Goal
import com.fuelwise.app.core.GoalWeights
import com.fuelwise.app.core.Metric
import com.fuelwise.app.core.Profile
import com.fuelwise.app.core.Sex
import com.fuelwise.app.core.Trends
import com.fuelwise.app.core.Units
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val presets: List<Pair<String, GoalWeights>> = listOf(
    "Balanced" to GoalWeights(Goal.entries.associateWith { 50 }),
    "Cut" to GoalWeights(mapOf(Goal.FAT_LOSS to 100, Goal.MUSCLE_GAIN to 20, Goal.RECOVERY to 20)),
    "Lean bulk" to GoalWeights(mapOf(Goal.MUSCLE_GAIN to 100, Goal.RECOVERY to 30)),
    "Recomp" to GoalWeights(mapOf(Goal.MUSCLE_GAIN to 60, Goal.FAT_LOSS to 60)),
    "Heart & long life" to GoalWeights(mapOf(Goal.CARDIO to 80, Goal.LONGEVITY to 80, Goal.RECOVERY to 30)),
)

@Composable
fun GoalsScreen(state: UiState, vm: AppViewModel) {
    val data = state.data
    val shares = data.goals.normalized()
    var adding by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Goals", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        SectionCard("Goal mix") {
            Muted("Slide each goal up or down. Only the balance between them matters; your targets and meals update as you move them.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { (name, weights) ->
                    FilterChip(
                        selected = Goal.entries.all { data.goals.level(it) == weights.level(it) },
                        onClick = { Goal.entries.forEach { g -> vm.setGoal(g, weights.level(g)) } },
                        label = { Text(name) },
                    )
                }
            }
            Goal.entries.forEach { goal ->
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(goal.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (data.goals.level(goal) == 0) "off" else "${((shares[goal] ?: 0.0) * 100).roundToInt()}% of plan",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Slider(
                        value = data.goals.level(goal).toFloat(),
                        onValueChange = { vm.setGoal(goal, (it / 5).roundToInt() * 5) },
                        valueRange = 0f..100f,
                    )
                    Muted(goal.blurb)
                }
            }
            state.targets?.let { t ->
                val pct = (t.adjustment * 100).roundToInt()
                Text(
                    "Result: ${t.kcal} kcal/day (" + (if (pct == 0) "maintenance" else if (pct < 0) "${-pct}% deficit" else "$pct% surplus") +
                        "), ${t.proteinG} g protein, ${t.carbsG} g carbs, ${t.fatG} g fat, ${t.fiberG} g fibre.",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                )
            }
        }

        SectionCard("Milestones") {
            if (state.statuses.isEmpty()) Muted("Set a measurable target with a date, like a weight, body-fat % or weekly strength sessions. Progress and likely blockers show on the Progress tab.")
            state.statuses.forEach { s ->
                val m = s.milestone
                val imperial = data.profile.imperial
                val unit = Units.unit(m.metric, imperial)
                val decimals = if (m.metric == Metric.STEPS || m.metric == Metric.CARDIO_MINUTES) 0 else 1
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${m.metric.label}: ${Units.display(m.metric, m.targetValue, imperial).fmt(decimals)} $unit", style = MaterialTheme.typography.titleSmall)
                        Muted("by ${LocalDate.parse(m.targetDate).format(DateTimeFormatter.ofPattern("d MMM yyyy"))}  •  ${s.track.label}")
                    }
                    TextButton(onClick = { vm.deleteMilestone(m.id) }) { Text("Remove") }
                }
            }
            if (adding) {
                MilestoneForm(state, onCancel = { adding = false }) { metric, target, weeks ->
                    vm.addMilestone(metric, target, weeks)
                    adding = false
                }
            } else {
                Button(onClick = { adding = true }) { Text("Add milestone") }
            }
        }

        ProfileCard(data.profile, data.profileConfirmed) { vm.setProfile(it) }
    }

}

@Composable
private fun MilestoneForm(state: UiState, onCancel: () -> Unit, onAdd: (Metric, Double, Int) -> Unit) {
    val imperial = state.data.profile.imperial
    var metric by rememberSaveable { mutableStateOf(Metric.WEIGHT) }
    var target by rememberSaveable { mutableStateOf("") }
    var weeks by rememberSaveable { mutableStateOf("12") }
    val current = Trends.current(state.data.snapshots, metric, state.today)
    val unit = Units.unit(metric, imperial)
    val targetValue = target.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val weeksValue = weeks.toIntOrNull()?.takeIf { it in 1..104 }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("New milestone", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Metric.entries.forEach { m ->
                FilterChip(selected = metric == m, onClick = { metric = m; target = "" }, label = { Text(m.label) })
            }
        }
        Muted(
            if (current != null) "Now: ${Units.display(metric, current, imperial).fmt(1)} $unit. The milestone starts from here."
            else "No reading for this yet; progress will start once data arrives.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = target, onValueChange = { target = it }, singleLine = true, modifier = Modifier.weight(1f),
                label = { Text("Target" + if (unit.isNotEmpty()) " ($unit)" else "") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            OutlinedTextField(
                value = weeks, onValueChange = { weeks = it }, singleLine = true, modifier = Modifier.weight(1f),
                label = { Text("Weeks from now") }, isError = weeksValue == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = targetValue != null && weeksValue != null,
                onClick = { onAdd(metric, Units.store(metric, targetValue!!, imperial), weeksValue!!) },
            ) { Text("Save milestone") }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun ProfileCard(profile: Profile, confirmed: Boolean, onSave: (Profile) -> Unit) {
    var sex by remember(profile) { mutableStateOf(profile.sex) }
    var diet by remember(profile) { mutableStateOf(profile.diet) }
    var imperial by remember(profile) { mutableStateOf(profile.imperial) }
    var year by remember(profile) { mutableStateOf(profile.birthYear.toString()) }
    var height by remember(profile) {
        mutableStateOf((if (profile.imperial) profile.heightCm / 2.54 else profile.heightCm).fmt(1))
    }
    val yearValue = year.toIntOrNull()?.takeIf { it in 1920..LocalDate.now().year - 14 }
    val heightCm = height.replace(',', '.').toDoubleOrNull()?.let { if (imperial) it * 2.54 else it }?.takeIf { it in 120.0..230.0 }

    SectionCard("Profile", trailing = if (confirmed) null else "not saved yet") {
        Muted("Used to estimate resting energy when your scale has not reported BMR, and to filter meals.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Sex.entries.forEach { s ->
                FilterChip(selected = sex == s, onClick = { sex = s }, label = { Text(s.name.lowercase().replaceFirstChar { it.uppercase() }) })
            }
            FilterChip(selected = imperial, onClick = {
                if (!imperial) height = height.replace(',', '.').toDoubleOrNull()?.let { (it / 2.54).fmt(1) } ?: height
                imperial = true
            }, label = { Text("lb / in") })
            FilterChip(selected = !imperial, onClick = {
                if (imperial) height = height.replace(',', '.').toDoubleOrNull()?.let { (it * 2.54).fmt(1) } ?: height
                imperial = false
            }, label = { Text("kg / cm") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = year, onValueChange = { year = it }, singleLine = true, isError = yearValue == null,
                label = { Text("Birth year") }, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                value = height, onValueChange = { height = it }, singleLine = true, isError = heightCm == null,
                label = { Text(if (imperial) "Height (in)" else "Height (cm)") }, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        }
        Text("Diet", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DietStyle.entries.forEach { d -> FilterChip(selected = diet == d, onClick = { diet = d }, label = { Text(d.label) }) }
        }
        val edited = Profile(sex, yearValue ?: profile.birthYear, heightCm ?: profile.heightCm, diet, imperial)
        if (!confirmed || edited != profile) {
            Button(enabled = yearValue != null && heightCm != null, onClick = { onSave(edited) }) { Text("Save profile") }
        } else {
            OutlinedButton(onClick = {}, enabled = false) { Text("Saved") }
        }
    }
}
