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
    val meals: List<MealSuggestion>,
    /** Recipe ids for each slot, best first; "swap" walks down this list. */
    val ranked: Map<MealSlot, List<String>> = emptyMap(),
) {
    val kcal: Int get() = meals.sumOf { it.kcal }
    val proteinG: Int get() = meals.sumOf { it.proteinG }
    val carbsG: Int get() = meals.sumOf { it.carbsG }
    val fatG: Int get() = meals.sumOf { it.fatG }
    val fiberG: Int get() = meals.sumOf { it.fiberG }
    operator fun get(slot: MealSlot) = meals.first { it.slot == slot }
}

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
     * Breakfast, lunch and dinner for [date]. Meals are picked in order and the
     * later ones absorb whatever calories and protein the earlier ones left over.
     * [plan] holds any swaps the user made; [recentPlans] are previous days.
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
        var kcalLeft = targets.kcal.toDouble()
        var proteinLeft = targets.proteinG.toDouble()
        var shareLeft = 1.0
        val rankedIds = mutableMapOf<MealSlot, List<String>>()
        val meals = MealSlot.entries.map { slot ->
            val kcalTarget = kcalLeft * slot.share / shareLeft
            val proteinTarget = proteinLeft * slot.share / shareLeft
            val ranked = rank(slot, kcalTarget, proteinTarget, targets, diet, date, recent)
            rankedIds[slot] = ranked.map { it.id }
            val recipe = plan?.chosen?.get(slot)?.let { id -> ranked.firstOrNull { it.id == id } } ?: ranked.first()
            val meal = MealSuggestion(slot, recipe, servingsFor(recipe, kcalTarget), why(recipe, targets, goals))
            kcalLeft -= meal.kcal
            proteinLeft -= meal.proteinG
            shareLeft -= slot.share
            meal
        }
        return DayMeals(date, meals, rankedIds)
    }

    /** The recipe to show after the user taps "swap" on [slot]: next best, wrapping round. */
    fun nextAlternative(slot: MealSlot, current: DayMeals): String {
        val ranked = current.ranked[slot].orEmpty()
        val id = current[slot].recipe.id
        if (ranked.isEmpty()) return id
        return ranked[(ranked.indexOf(id) + 1) % ranked.size]
    }
}
