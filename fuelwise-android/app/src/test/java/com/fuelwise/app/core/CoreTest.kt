package com.fuelwise.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs

class CoreTest {
    private val today = LocalDate.of(2026, 12, 2)
    private val profile = Profile()

    private fun flat(days: Int = 40, build: (Int, LocalDate) -> DailySnapshot) =
        (days - 1 downTo 0).map { build(it, today.minusDays(it.toLong())) }

    private fun steady(weight: (Int) -> Double = { 80.0 }, burn: Double = 2500.0, strengthDow: Set<Int> = emptySet()) =
        flat { ago, d ->
            DailySnapshot(
                date = d.toString(), steps = 9000, activeKcal = burn - 1750, totalKcal = burn,
                sleepMinutes = 450, weightKg = weight(ago), leanMassKg = 62.0, bmrKcal = 1750.0,
                workouts = if (d.dayOfWeek.value in strengthDow) listOf(Workout("Strength", WorkoutKind.STRENGTH, 50)) else emptyList(),
            )
        }

    private fun only(goal: Goal) = GoalWeights(mapOf(goal to 100))

    @Test fun slopeRecoversLinearTrend() {
        val pts = (0..20).map { today.minusDays(20L - it) to 80.0 - it * 0.1 }
        assertEquals(-0.1, Trends.slopePerDay(pts)!!, 1e-9)
        assertNull(Trends.slopePerDay(pts.take(2)))
    }

    @Test fun goalsNormalizeAndFallBack() {
        val w = GoalWeights(mapOf(Goal.FAT_LOSS to 75, Goal.CARDIO to 25)).normalized()
        assertEquals(0.75, w[Goal.FAT_LOSS]!!, 1e-9)
        assertEquals(1.0, GoalWeights(emptyMap()).normalized().values.sum(), 1e-9)
    }

    @Test fun fatLossIsDeficitAndMuscleGainIsSurplus() {
        val h = steady()
        val cut = NutritionEngine.targets(profile, only(Goal.FAT_LOSS), h, today)
        val bulk = NutritionEngine.targets(profile, only(Goal.MUSCLE_GAIN), h, today)
        val live = NutritionEngine.targets(profile, only(Goal.LONGEVITY), h, today)
        assertEquals(2500, cut.tdee)
        assertEquals(2500 * 0.78, cut.kcal.toDouble(), 2.0)
        assertEquals(2500 * 1.12, bulk.kcal.toDouble(), 2.0)
        assertEquals(2500.0, live.kcal.toDouble(), 2.0)
        assertTrue(cut.proteinG > live.proteinG)
        assertTrue(live.fiberG > cut.fiberG)
    }

    @Test fun macrosAddUpToCalories() {
        for (g in Goal.entries) {
            val t = NutritionEngine.targets(profile, only(g), steady(), today)
            val kcal = t.proteinG * 4 + t.carbsG * 4 + t.fatG * 9
            assertTrue("$g macros $kcal vs ${t.kcal}", abs(kcal - t.kcal) < 25)
        }
    }

    @Test fun blendedGoalsLandBetweenExtremes() {
        val t = NutritionEngine.targets(
            profile, GoalWeights(mapOf(Goal.FAT_LOSS to 50, Goal.MUSCLE_GAIN to 50)), steady(), today,
        )
        assertEquals(-0.05, t.adjustment, 1e-9)
    }

    @Test fun poorSleepEasesTheDeficit() {
        val h = steady().map { if (it.localDate == today) it.copy(sleepMinutes = 300) else it }
        val t = NutritionEngine.targets(profile, only(Goal.FAT_LOSS), h, today)
        assertEquals(-0.10, t.adjustment, 1e-9)
        assertTrue((t.tagBoost[Tag.MAGNESIUM] ?: 0.0) > 0.3)
    }

    @Test fun worksWithNoDataAtAll() {
        val t = NutritionEngine.targets(profile, GoalWeights(), emptyList(), today)
        assertTrue(t.kcal in 1500..3000)
        assertEquals(3, MealPlanner.plan(today, t, GoalWeights(), DietStyle.OMNIVORE).meals.size)
    }

    @Test fun catalogCoversEveryDietAndSlot() {
        assertEquals(MealCatalog.all.size, MealCatalog.all.map { it.id }.toSet().size)
        for (diet in DietStyle.entries) for (slot in MealSlot.entries) {
            assertTrue("$diet $slot", MealCatalog.all.count { it.slot == slot && it.fits(diet) } >= 4)
        }
        for (r in MealCatalog.all) {
            val kcal = r.proteinG * 4 + r.carbsG * 4 + r.fatG * 9
            assertTrue("${r.id} macros $kcal vs ${r.kcal}", abs(kcal - r.kcal) <= r.kcal * 0.12)
        }
    }

    @Test fun planHitsTargetsAndRespectsDiet() {
        for (g in Goal.entries) for (diet in DietStyle.entries) {
            val t = NutritionEngine.targets(profile, only(g), steady(), today)
            val plan = MealPlanner.plan(today, t, only(g), diet)
            assertTrue("$g $diet kcal ${plan.kcal} vs ${t.kcal}", abs(plan.kcal - t.kcal) < t.kcal * 0.10)
            assertTrue(plan.meals.all { it.recipe.fits(diet) })
            assertTrue("$g $diet fat ${plan.fatG} vs ${t.fatG}", plan.fatG < t.fatG * 1.3)
            if (diet == DietStyle.OMNIVORE) {
                assertTrue("$g protein ${plan.proteinG} vs ${t.proteinG}", plan.proteinG > t.proteinG * 0.8)
            }
        }
    }

    @Test fun goalMixChangesTheMenu() {
        val h = steady()
        fun menu(g: Goal) = MealPlanner.plan(today, NutritionEngine.targets(profile, only(g), h, today), only(g), DietStyle.OMNIVORE)
        val cut = menu(Goal.FAT_LOSS)
        val heart = menu(Goal.CARDIO)
        assertNotEquals(cut.meals.map { it.recipe.id }, heart.meals.map { it.recipe.id })
        assertTrue(heart.meals.count { Tag.OMEGA3 in it.recipe.tags || Tag.LOW_SAT_FAT in it.recipe.tags } >= 2)
    }

    @Test fun planIsStableWithinADayAndAvoidsRepeats() {
        val t = NutritionEngine.targets(profile, GoalWeights(), steady(), today)
        val a = MealPlanner.plan(today, t, GoalWeights(), DietStyle.OMNIVORE)
        assertEquals(a, MealPlanner.plan(today, t, GoalWeights(), DietStyle.OMNIVORE))
        val next = MealPlanner.plan(today.plusDays(1), t, GoalWeights(), DietStyle.OMNIVORE, recentPlans = listOf(a))
        assertTrue(next.meals.none { m -> a.meals.any { it.recipe.id == m.recipe.id } })
    }

    @Test fun swapCyclesThroughEveryAlternative() {
        val t = NutritionEngine.targets(profile, GoalWeights(), steady(), today)
        var dayPlan = DayPlan(today.toString())
        val seen = mutableListOf<String>()
        repeat(16) {
            val meals = MealPlanner.plan(today, t, GoalWeights(), DietStyle.OMNIVORE, dayPlan)
            seen += meals[MealSlot.LUNCH].recipe.id
            dayPlan = dayPlan.copy(chosen = dayPlan.chosen + (MealSlot.LUNCH to MealPlanner.nextAlternative(MealSlot.LUNCH, meals)))
        }
        assertEquals(16, seen.toSet().size)
    }

    private fun weightGoal(target: Double) =
        Milestone(1, Metric.WEIGHT, 85.0, target, today.minusDays(39).toString(), today.plusDays(40).toString())

    @Test fun onTrackWeightLossHasNoReasonsAndAProjection() {
        val h = steady(weight = { ago -> 85.0 - (39 - ago) * 0.1 })
        val t = NutritionEngine.targets(profile, only(Goal.FAT_LOSS), h, today)
        val s = InsightEngine.status(weightGoal(77.0), h, emptyList(), t, today)
        assertEquals(Track.ON_TRACK, s.track)
        assertTrue(s.reasons.isEmpty())
        assertNotNull(s.projected)
        assertTrue(abs(s.projected!!.toEpochDay() - today.plusDays(41).toEpochDay()) <= 4)
    }

    @Test fun stalledWeightLossIsExplainedByEnergyBalance() {
        val h = steady()
        val t = NutritionEngine.targets(profile, only(Goal.FAT_LOSS), h, today)
        val s = InsightEngine.status(weightGoal(77.0).copy(startValue = 80.0, targetValue = 74.0), h, emptyList(), t, today)
        assertEquals(Track.BEHIND, s.track)
        assertTrue(s.reasons.any { "eating more" in it.title })
    }

    @Test fun muscleGoalFlagsTrainingAndSurplus() {
        val h = steady(strengthDow = setOf(3))
        val t = NutritionEngine.targets(profile, only(Goal.MUSCLE_GAIN), h, today)
        val m = Milestone(1, Metric.LEAN_MASS, 62.0, 64.0, today.minusDays(39).toString(), today.plusDays(40).toString())
        val titles = InsightEngine.status(m, h, emptyList(), t, today).reasons.map { it.title }
        assertTrue(titles.toString(), "Not enough strength training" in titles && "You are not in a calorie surplus" in titles)
    }

    @Test fun habitAndMissingDataMilestones() {
        val h = steady(strengthDow = setOf(1, 3, 5))
        val t = NutritionEngine.targets(profile, GoalWeights(), h, today)
        fun m(metric: Metric, from: Double, to: Double) =
            Milestone(1, metric, from, to, today.minusDays(20).toString(), today.plusDays(20).toString())
        assertEquals(Track.ACHIEVED, InsightEngine.status(m(Metric.STRENGTH_SESSIONS, 1.0, 3.0), h, emptyList(), t, today).track)
        assertEquals(Track.BEHIND, InsightEngine.status(m(Metric.SLEEP_HOURS, 7.0, 8.5), h, emptyList(), t, today).track)
        assertEquals(Track.NO_DATA, InsightEngine.status(m(Metric.VO2_MAX, 40.0, 45.0), h, emptyList(), t, today).track)
    }

    @Test fun sampleScenarioStallsForTheReasonsItWasBuiltWith() {
        val h = SampleData.history(today)
        val goals = GoalWeights(mapOf(Goal.FAT_LOSS to 70, Goal.MUSCLE_GAIN to 30))
        val t = NutritionEngine.targets(profile, goals, h, today)
        val s = InsightEngine.status(SampleData.milestones(today)[0], h, emptyList(), t, today)
        assertEquals(Track.BEHIND, s.track)
        val titles = s.reasons.map { it.title }
        assertTrue(titles.toString(), titles.any { "burning less" in it } && "Short sleep" in titles && titles.any { "eating more" in it })
    }
}
