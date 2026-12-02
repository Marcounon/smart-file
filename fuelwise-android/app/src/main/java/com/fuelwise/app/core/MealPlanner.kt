package com.fuelwise.app.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

data class MealSuggestion(
    val slot: MealSlot,
    val recipe: Recipe,
    /** Multiplier on the recipe's listed amounts, in quarter steps. */
    val servings: Double,
    val why: String,
) {
    val kcal: Int get() = (recipe.kcal * servings).roundToInt()
    val proteinG: Int get() = (recipe.proteinG * servings).roundToInt()
    val carbsG: Int get() = (recipe.carbsG * servings).roundToInt()
    val fatG: Int get() = (recipe.fatG * servings).roundToInt()
    val fiberG: Int get() = (recipe.fiberG * servings).roundToInt()
}

data class DayMeals(
    val date: LocalDate,
    /** Suggested meals for the slots that are neither skipped nor written in. */
    val meals: List<MealSuggestion>,
    /** Recipe ids for each slot, best first; "swap" walks down this list. */
    val ranked: Map<MealSlot, List<String>> = emptyMap(),
    val skipped: Set<MealSlot> = emptySet(),
    val custom: Map<MealSlot, LoggedFood> = emptyMap(),
    val extras: List<LoggedFood> = emptyList(),
    val eaten: Set<MealSlot> = emptySet(),
) {
    private val written: List<LoggedFood> get() = custom.values + extras
    private val eatenMeals: List<MealSuggestion> get() = meals.filter { it.slot in eaten }

    // The whole day as currently planned: suggestions plus everything written in.
    val kcal: Int get() = meals.sumOf { it.kcal } + written.sumOf { it.kcal }
    val proteinG: Int get() = meals.sumOf { it.proteinG } + written.sumOf { it.proteinG }
    val carbsG: Int get() = meals.sumOf { it.carbsG } + written.sumOf { it.carbsG ?: 0 }
    val fatG: Int get() = meals.sumOf { it.fatG } + written.sumOf { it.fatG ?: 0 }
    val fiberG: Int get() = meals.sumOf { it.fiberG } + written.sumOf { it.fiberG ?: 0 }

    // What has actually been eaten so far.
    val eatenKcal: Int get() = eatenMeals.sumOf { it.kcal } + written.sumOf { it.kcal }
    val eatenProteinG: Int get() = eatenMeals.sumOf { it.proteinG } + written.sumOf { it.proteinG }

    /** Number of the three meals that are eaten, written in or skipped. */
    val settled: Int get() = eaten.size + custom.size + skipped.size

    fun find(slot: MealSlot): MealSuggestion? = meals.firstOrNull { it.slot == slot }
    operator fun get(slot: MealSlot): MealSuggestion = meals.first { it.slot == slot }
}

/** Quick-add starting points; the user can edit the numbers before saving. */
object Supplements {
    val presets: List<LoggedFood> = listOf(
        LoggedFood(0, "Protein shake (water)", 120, 24, 3, 2, 0),
        LoggedFood(0, "Protein shake (milk)", 270, 33, 17, 8, 0),
        LoggedFood(0, "Protein bar", 210, 20, 22, 7, 5),
        LoggedFood(0, "Greek yogurt pot", 130, 17, 6, 4, 0),
        LoggedFood(0, "Banana", 105, 1, 27, 0, 3),
        LoggedFood(0, "Handful of nuts", 180, 6, 6, 16, 3),
    )
}

/** Calories this day's log adds up to, from frozen portions and written-in food. */
fun DayPlan.loggedKcal(): Int = loggedSum({ it.kcal }, { it.kcal })
fun DayPlan.loggedProteinG(): Int = loggedSum({ it.proteinG }, { it.proteinG })

private fun DayPlan.loggedSum(ofRecipe: (Recipe) -> Int, ofFood: (LoggedFood) -> Int): Int =
    eaten.sumOf { slot ->
        val recipe = chosen[slot]?.let(MealCatalog::find) ?: return@sumOf 0
        (ofRecipe(recipe) * (servings[slot] ?: 1.0)).roundToInt()
    } + custom.values.sumOf(ofFood) + extras.sumOf(ofFood)

object MealPlanner {

    private fun servingsFor(recipe: Recipe, kcalTarget: Double): Double =
        ((kcalTarget / recipe.kcal) * 4).roundToInt().div(4.0).coerceIn(0.5, 2.0)

    /** Stable per-day shuffle so the menu rotates but doesn't change every time the screen opens. */
    private fun jitter(date: LocalDate, id: String): Double {
        val h = (date.toEpochDay() * 31 + id.hashCode()).toInt() * -0x61c88647
        return ((h ushr 16) and 0xFF) / 255.0
    }

    /**
     * Every recipe that fits the diet for [slot], best first. The score rewards
     * hitting the protein target for the slot, carrying the food qualities the
     * goal mix favours, and not repeating what was served in the last few days.
     */
    fun rank(
        slot: MealSlot,
        kcalTarget: Double,
        proteinTarget: Double,
        targets: NutritionTargets,
        diet: DietStyle,
        date: LocalDate,
        recent: Set<String>,
    ): List<Recipe> = MealCatalog.all
        .filter { it.slot == slot && it.fits(diet) }
        .map { recipe ->
            val servings = servingsFor(recipe, kcalTarget)
            val kcalMiss = abs(recipe.kcal * servings - kcalTarget) / kcalTarget
            val proteinMiss = (proteinTarget - recipe.proteinG * servings) / proteinTarget
            val fatTarget = targets.fatG * kcalTarget / targets.kcal
            val fatOver = ((recipe.fatG * servings - fatTarget) / fatTarget).coerceAtLeast(0.0)
            val tagScore = recipe.tags.sumOf { targets.tagBoost[it] ?: 0.0 }
            val score = tagScore -
                kcalMiss * 2.0 -
                // Falling short on protein costs more than overshooting it.
                (if (proteinMiss > 0) proteinMiss * 2.5 else -proteinMiss * 0.5) -
                fatOver * 1.2 -
                (if (recipe.id in recent) 1.5 else 0.0) +
                jitter(date, recipe.id) * 0.6
            recipe to score
        }
        .sortedByDescending { it.second }
        .map { it.first }

    private fun why(recipe: Recipe, targets: NutritionTargets, goals: GoalWeights): String {
        val top = recipe.tags
            .filter { (targets.tagBoost[it] ?: 0.0) > 0.15 }
            .sortedByDescending { targets.tagBoost[it] }
            .take(2)
        val goal = goals.top().label.lowercase()
        return if (top.isEmpty()) "Fits today's calories and protein for $goal."
        else top.joinToString(" and ") { it.label }.replaceFirstChar { it.uppercase() } + ", chosen for $goal."
    }

    /**
     * Breakfast, lunch and dinner for [date]. Whatever is already fixed (meals
     * eaten, meals written in, supplements) comes off the day's budget first;
     * the remaining open meals share what is left, so skipping breakfast or
     * logging a shake reshapes lunch and dinner. [plan] holds the user's
     * choices; [recentPlans] are previous days, to avoid repeats.
     */
    fun plan(
        date: LocalDate,
        targets: NutritionTargets,
        goals: GoalWeights,
        diet: DietStyle,
        plan: DayPlan? = null,
        recentPlans: List<DayMeals> = emptyList(),
    ): DayMeals {
        val recent = recentPlans.flatMap { d -> d.meals.map { it.recipe.id } }.toSet()
        val skipped = plan?.skipped.orEmpty()
        val custom = plan?.custom.orEmpty().filterKeys { it !in skipped }
        val extras = plan?.extras.orEmpty()
        val eaten = plan?.eaten.orEmpty() - skipped - custom.keys

        // Eaten suggestions keep the recipe and portion they were ticked off with.
        val fixed = eaten.mapNotNull { slot ->
            val recipe = plan?.chosen?.get(slot)?.let(MealCatalog::find) ?: return@mapNotNull null
            val servings = plan.servings[slot] ?: return@mapNotNull null
            MealSuggestion(slot, recipe, servings, why(recipe, targets, goals))
        }.associateBy { it.slot }

        val written = custom.values + extras
        var kcalLeft = targets.kcal - written.sumOf { it.kcal } - fixed.values.sumOf { it.kcal }.toDouble()
        var proteinLeft = targets.proteinG - written.sumOf { it.proteinG } - fixed.values.sumOf { it.proteinG }.toDouble()
        val open = MealSlot.entries.filter { it !in skipped && it !in custom && it !in fixed }
        var shareLeft = open.sumOf { it.share }
        val rankedIds = mutableMapOf<MealSlot, List<String>>()
        val suggested = open.associateWith { slot ->
            // Floors keep a sensible small meal on offer even when the day is already over budget.
            val kcalTarget = (kcalLeft * slot.share / shareLeft).coerceAtLeast(200.0)
            val proteinTarget = (proteinLeft * slot.share / shareLeft).coerceAtLeast(10.0)
            val ranked = rank(slot, kcalTarget, proteinTarget, targets, diet, date, recent)
            rankedIds[slot] = ranked.map { it.id }
            val recipe = plan?.chosen?.get(slot)?.let { id -> ranked.firstOrNull { it.id == id } } ?: ranked.first()
            val meal = MealSuggestion(slot, recipe, servingsFor(recipe, kcalTarget), why(recipe, targets, goals))
            kcalLeft -= meal.kcal
            proteinLeft -= meal.proteinG
            shareLeft -= slot.share
            meal
        }
        val meals = MealSlot.entries.mapNotNull { fixed[it] ?: suggested[it] }
        return DayMeals(date, meals, rankedIds, skipped, custom, extras, eaten)
    }

    /** The recipe to show after the user taps "swap" on [slot]: next best, wrapping round. */
    fun nextAlternative(slot: MealSlot, current: DayMeals): String {
        val ranked = current.ranked[slot].orEmpty()
        val id = current[slot].recipe.id
        if (ranked.isEmpty()) return id
        return ranked[(ranked.indexOf(id) + 1) % ranked.size]
    }
}
