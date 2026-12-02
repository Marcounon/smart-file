package com.fuelwise.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fuelwise.app.core.MealSuggestion

@Composable
private fun MacroBar(label: String, planned: Int, target: Int, unit: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(64.dp), style = MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(
            progress = { (planned.toFloat() / target.coerceAtLeast(1)).coerceIn(0f, 1f) },
            modifier = Modifier.weight(1f),
        )
        Text("$planned / $target $unit", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun MealsScreen(state: UiState, vm: AppViewModel) {
    val targets = state.targets ?: return
    val meals = state.meals ?: return
    var showWhy by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text("Meals", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Muted("Built for: " + state.data.goals.normalized().filterValues { it >= 0.1 }.entries
                .sortedByDescending { it.value }.joinToString(", ") { "${it.key.label} ${(it.value * 100).fmt()}%" })
        }
        SectionCard("Today's targets", trailing = "menu vs target") {
            MacroBar("Energy", meals.kcal, targets.kcal, "kcal")
            MacroBar("Protein", meals.proteinG, targets.proteinG, "g")
            MacroBar("Carbs", meals.carbsG, targets.carbsG, "g")
            MacroBar("Fat", meals.fatG, targets.fatG, "g")
            MacroBar("Fibre", meals.fiberG, targets.fiberG, "g")
            Text(
                if (showWhy) "Hide the reasoning" else "Why these numbers?",
                Modifier.clickable { showWhy = !showWhy }.padding(vertical = 4.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
            if (showWhy) targets.notes.forEach { Muted("• $it") }
        }
        meals.meals.forEach { meal ->
            MealCard(
                meal,
                eaten = meal.slot in (state.plan?.eaten ?: emptySet()),
                onSwap = { vm.swap(meal.slot) },
                onEaten = { vm.toggleEaten(meal.slot) },
            )
        }
        Muted(
            "Suggestions are general nutrition guidance from your activity and body data, not medical advice. " +
                "Macros are estimates; check ingredients against your own allergies and conditions.",
        )
    }
}

@Composable
private fun MealCard(meal: MealSuggestion, eaten: Boolean, onSwap: () -> Unit, onEaten: () -> Unit) {
    SectionCard(meal.slot.label, trailing = "${meal.kcal} kcal") {
        Text(meal.recipe.name, style = MaterialTheme.typography.titleMedium)
        Text(
            "P ${meal.proteinG} g   C ${meal.carbsG} g   F ${meal.fatG} g   fibre ${meal.fiberG} g",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )
        Muted(meal.why)
        val portion = if (meal.servings == 1.0) "As listed" else "Make ${meal.servings.fmt(2).trimEnd('0').trimEnd('.')}x these amounts"
        Text("$portion: ${meal.recipe.ingredients}", style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (eaten) Button(onClick = onEaten) { Text("✓ Eaten") }
            else OutlinedButton(onClick = onEaten) { Text("Mark eaten") }
            OutlinedButton(onClick = onSwap) { Text("Swap") }
        }
    }
}
