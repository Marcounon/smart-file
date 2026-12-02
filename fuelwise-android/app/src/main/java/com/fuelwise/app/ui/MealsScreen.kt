@file:OptIn(ExperimentalLayoutApi::class)

package com.fuelwise.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fuelwise.app.core.LoggedFood
import com.fuelwise.app.core.MealSlot
import com.fuelwise.app.core.MealSuggestion
import com.fuelwise.app.core.Supplements

/** Which write-in form is open: a meal slot's name, or this for a supplement. */
private const val EXTRA = "extra"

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

private fun macroLine(food: LoggedFood): String = listOfNotNull(
    "P ${food.proteinG} g",
    food.carbsG?.let { "C $it g" },
    food.fatG?.let { "F $it g" },
    food.fiberG?.let { "fibre $it g" },
).joinToString("   ")

@Composable
fun MealsScreen(state: UiState, vm: AppViewModel) {
    val targets = state.targets ?: return
    val meals = state.meals ?: return
    var showWhy by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text("Meals", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Muted("Built for: " + state.data.goals.normalized().filterValues { it >= 0.1 }.entries
                .sortedByDescending { it.value }.joinToString(", ") { "${it.key.label} ${(it.value * 100).fmt()}%" })
        }
        SectionCard("Today's targets", trailing = "day plan vs target") {
            MacroBar("Energy", meals.kcal, targets.kcal, "kcal")
            MacroBar("Protein", meals.proteinG, targets.proteinG, "g")
            MacroBar("Carbs", meals.carbsG, targets.carbsG, "g")
            MacroBar("Fat", meals.fatG, targets.fatG, "g")
            MacroBar("Fibre", meals.fiberG, targets.fiberG, "g")
            val kcalLeft = targets.kcal - meals.eatenKcal
            val proteinLeft = targets.proteinG - meals.eatenProteinG
            Text(
                "Eaten so far: ${meals.eatenKcal} kcal, ${meals.eatenProteinG} g protein  •  " +
                    (if (kcalLeft >= 0) "$kcalLeft kcal left" else "${-kcalLeft} kcal over") + ", " +
                    (if (proteinLeft > 0) "$proteinLeft g protein to go" else "protein target met"),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
            )
            Text(
                if (showWhy) "Hide the reasoning" else "Why these numbers?",
                Modifier.clickable { showWhy = !showWhy }.padding(vertical = 4.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
            if (showWhy) targets.notes.forEach { Muted("• $it") }
        }

        MealSlot.entries.forEach { slot ->
            val own = meals.custom[slot]
            val suggestion = meals.find(slot)
            val formOpen = form == slot.name
            SectionCard(
                slot.label,
                modifier = Modifier.testTag(slot.name),
                trailing = when {
                    slot in meals.skipped -> "skipped"
                    own != null -> "${own.kcal} kcal  •  your entry"
                    else -> suggestion?.let { "${it.kcal} kcal" }
                },
            ) {
                when {
                    formOpen -> FoodForm(
                        title = "Your own ${slot.label.lowercase()}",
                        namePlaceholder = "What you ate",
                        initial = own,
                        onCancel = { form = null },
                        onSave = { vm.logOwnMeal(slot, it); form = null },
                    )
                    slot in meals.skipped -> {
                        Muted("Skipped. Its calories and protein have moved to the meals still open today.")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.setSkipped(slot, false) }) { Text("Undo skip") }
                            OutlinedButton(onClick = { form = slot.name }) { Text("Log my own") }
                        }
                    }
                    own != null -> {
                        Text(own.name, style = MaterialTheme.typography.titleMedium)
                        Text(macroLine(own), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Muted("Counted as eaten. The remaining meals were rebalanced around it.")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { form = slot.name }) { Text("Edit") }
                            OutlinedButton(onClick = { vm.clearOwnMeal(slot) }) { Text("Back to suggestion") }
                        }
                    }
                    suggestion != null -> SuggestedMeal(
                        suggestion,
                        eaten = slot in meals.eaten,
                        onEaten = { vm.toggleEaten(slot) },
                        onSwap = { vm.swap(slot) },
                        onSkip = { vm.setSkipped(slot, true) },
                        onOwn = { form = slot.name },
                    )
                }
            }
        }

        SectionCard(
            "Supplements & extras",
            modifier = Modifier.testTag(EXTRA),
            trailing = meals.extras.takeIf { it.isNotEmpty() }?.let { e -> "${e.sumOf { it.kcal }} kcal" },
        ) {
            Muted("Shakes, bars and snacks outside the three meals. Tap one to add it, or enter your own numbers.")
            meals.extras.forEach { food ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(food.name, style = MaterialTheme.typography.titleSmall)
                        Muted("${food.kcal} kcal   ${macroLine(food)}")
                    }
                    TextButton(onClick = { vm.removeExtra(food.id) }) { Text("Remove") }
                }
            }
            var preset by rememberSaveable { mutableStateOf(-1) }
            if (form == EXTRA) {
                FoodForm(
                    title = "Add a supplement or snack",
                    namePlaceholder = "Name",
                    initial = Supplements.presets.getOrNull(preset),
                    onCancel = { form = null },
                    onSave = { vm.addExtra(it); form = null },
                )
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Supplements.presets.forEachIndexed { i, p ->
                        AssistChip(onClick = { preset = i; form = EXTRA }, label = { Text("${p.name}  ${p.kcal} kcal / ${p.proteinG} g") })
                    }
                }
                OutlinedButton(onClick = { preset = -1; form = EXTRA }) { Text("Enter my own") }
            }
        }

        Muted(
            "Suggestions are general nutrition guidance from your activity and body data, not medical advice. " +
                "Macros are estimates; check ingredients against your own allergies and conditions.",
        )
    }
}

@Composable
private fun SuggestedMeal(
    meal: MealSuggestion, eaten: Boolean,
    onEaten: () -> Unit, onSwap: () -> Unit, onSkip: () -> Unit, onOwn: () -> Unit,
) {
    Text(meal.recipe.name, style = MaterialTheme.typography.titleMedium)
    Text(
        "P ${meal.proteinG} g   C ${meal.carbsG} g   F ${meal.fatG} g   fibre ${meal.fiberG} g",
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
    )
    Muted(meal.why)
    val portion = if (meal.servings == 1.0) "As listed" else "Make ${meal.servings.fmt(2).trimEnd('0').trimEnd('.')}x these amounts"
    Text("$portion: ${meal.recipe.ingredients}", style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (eaten) Button(onClick = onEaten) { Text("✓ Eaten") }
        else OutlinedButton(onClick = onEaten) { Text("Mark eaten") }
        if (!eaten) OutlinedButton(onClick = onSwap) { Text("Swap") }
        OutlinedButton(onClick = onSkip) { Text("Skip") }
        OutlinedButton(onClick = onOwn) { Text("Log my own") }
    }
}

/**
 * Write-in form for a meal or supplement. Calories and protein are required;
 * carbs, fat and fibre are optional and count as zero when left blank.
 */
@Composable
private fun FoodForm(
    title: String,
    namePlaceholder: String,
    initial: LoggedFood?,
    onCancel: () -> Unit,
    onSave: (LoggedFood) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    var kcal by rememberSaveable { mutableStateOf(initial?.kcal?.toString() ?: "") }
    var protein by rememberSaveable { mutableStateOf(initial?.proteinG?.toString() ?: "") }
    var carbs by rememberSaveable { mutableStateOf(initial?.carbsG?.toString() ?: "") }
    var fat by rememberSaveable { mutableStateOf(initial?.fatG?.toString() ?: "") }
    var fiber by rememberSaveable { mutableStateOf(initial?.fiberG?.toString() ?: "") }

    fun amount(text: String, max: Int): Int? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 && it <= max }?.let { Math.round(it).toInt() }
    /** Blank is allowed for optional fields; anything typed must be a valid number. */
    fun optionalOk(text: String) = text.isBlank() || amount(text, 1000) != null
    val kcalValue = amount(kcal, 5000)
    val proteinValue = amount(protein, 500)
    val valid = name.isNotBlank() && kcalValue != null && proteinValue != null &&
        optionalOk(carbs) && optionalOk(fat) && optionalOk(fiber)

    @Composable
    fun number(value: String, label: String, error: Boolean, modifier: Modifier, onChange: (String) -> Unit) =
        OutlinedTextField(
            value = value, onValueChange = onChange, singleLine = true, isError = error, modifier = modifier,
            label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(60) }, singleLine = true,
            label = { Text(namePlaceholder) }, modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            number(kcal, "Calories *", kcal.isNotBlank() && kcalValue == null, Modifier.weight(1f)) { kcal = it }
            number(protein, "Protein g *", protein.isNotBlank() && proteinValue == null, Modifier.weight(1f)) { protein = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            number(carbs, "Carbs g", !optionalOk(carbs), Modifier.weight(1f)) { carbs = it }
            number(fat, "Fat g", !optionalOk(fat), Modifier.weight(1f)) { fat = it }
            number(fiber, "Fibre g", !optionalOk(fiber), Modifier.weight(1f)) { fiber = it }
        }
        Muted("* required. Leave carbs, fat or fibre blank if you don't know them; they then count as zero in today's totals.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = valid,
                onClick = {
                    onSave(
                        LoggedFood(
                            id = 0, name = name.trim(), kcal = kcalValue!!, proteinG = proteinValue!!,
                            carbsG = amount(carbs, 1000), fatG = amount(fat, 1000), fiberG = amount(fiber, 1000),
                        ),
                    )
                },
            ) { Text("Save entry") }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}
