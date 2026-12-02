package com.fuelwise.app.core

import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Tag(val label: String) {
    HIGH_PROTEIN("high protein"),
    HIGH_FIBER("high fibre"),
    OMEGA3("omega-3"),
    LOW_SAT_FAT("low saturated fat"),
    MEDITERRANEAN("Mediterranean"),
    COMPLEX_CARBS("slow carbs"),
    LOW_CARB("lower carb"),
    POLYPHENOLS("polyphenol-rich"),
    MAGNESIUM("magnesium-rich"),
    POST_WORKOUT("recovery fuel"),
    LEAN("low calorie density"),
    QUICK("quick"),
}

data class NutritionTargets(
    val kcal: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val fiberG: Int,
    /** Estimated daily energy expenditure the target was built from. */
    val tdee: Int,
    val tdeeSource: String,
    /** Planned surplus (+) or deficit (-) as a fraction of expenditure. */
    val adjustment: Double,
    /** How strongly each food quality should be favoured today. */
    val tagBoost: Map<Tag, Double>,
    /** Plain-language explanation of how today's numbers were reached. */
    val notes: List<String>,
)

object NutritionEngine {

    private val affinities: Map<Goal, Map<Tag, Double>> = mapOf(
        Goal.MUSCLE_GAIN to mapOf(Tag.HIGH_PROTEIN to 1.0, Tag.POST_WORKOUT to 0.6, Tag.COMPLEX_CARBS to 0.4),
        Goal.FAT_LOSS to mapOf(Tag.HIGH_PROTEIN to 0.8, Tag.HIGH_FIBER to 0.7, Tag.LEAN to 0.8, Tag.LOW_CARB to 0.3),
        Goal.CARDIO to mapOf(
            Tag.OMEGA3 to 0.9, Tag.LOW_SAT_FAT to 0.8, Tag.HIGH_FIBER to 0.6,
            Tag.COMPLEX_CARBS to 0.4, Tag.MEDITERRANEAN to 0.5,
        ),
        Goal.LONGEVITY to mapOf(
            Tag.MEDITERRANEAN to 0.9, Tag.POLYPHENOLS to 0.8, Tag.HIGH_FIBER to 0.6, Tag.OMEGA3 to 0.6,
        ),
        Goal.RECOVERY to mapOf(
            Tag.MAGNESIUM to 0.8, Tag.COMPLEX_CARBS to 0.5, Tag.OMEGA3 to 0.4, Tag.HIGH_PROTEIN to 0.4,
        ),
    )

    fun age(profile: Profile, today: LocalDate) = (today.year - profile.birthYear).coerceIn(14, 100)

    /** Resting energy: Hume's own BMR if synced, else Katch-McArdle from lean mass, else Mifflin-St Jeor. */
    fun restingKcal(profile: Profile, history: List<DailySnapshot>, today: LocalDate): Pair<Double, String>? {
        val recent = Trends.window(history, today, 30)
        Trends.mean(Trends.series(recent, { it.bmrKcal }).takeLast(5).map { it.second })
            ?.let { return it to "BMR from your scale" }
        val lean = Trends.current(history, Metric.LEAN_MASS, today)
        if (lean != null) return (370 + 21.6 * lean) to "BMR estimated from lean mass"
        val weight = Trends.current(history, Metric.WEIGHT, today) ?: return null
        val base = 10 * weight + 6.25 * profile.heightCm - 5 * age(profile, today)
        return (base + if (profile.sex == Sex.MALE) 5 else -161) to "BMR estimated from weight, height and age"
    }

    /**
     * Average total burn over the last complete week if the watch reported it on
     * at least three days; otherwise resting energy times a step-based activity factor.
     */
    fun expenditure(profile: Profile, history: List<DailySnapshot>, today: LocalDate): Pair<Double, String> {
        val week = Trends.window(history, today.minusDays(1), 7)
        val measured = week.mapNotNull { it.totalKcal }.filter { it > 800 }
        if (measured.size >= 3) return measured.average() to "7-day average burn from your watch"
        val resting = restingKcal(profile, history, today)
            ?: return (if (profile.sex == Sex.MALE) 2400.0 else 2000.0) to "typical value (no data yet)"
        val steps = Trends.mean(week.mapNotNull { it.steps?.toDouble() }) ?: 6000.0
        val factor = 1.2 + min(steps, 15000.0) / 15000.0 * 0.5
        return resting.first * factor to "${resting.second} x activity from steps"
    }

    fun targets(
        profile: Profile,
        goals: GoalWeights,
        history: List<DailySnapshot>,
        today: LocalDate,
    ): NutritionTargets {
        val w = goals.normalized()
        fun share(g: Goal) = w[g] ?: 0.0
        val notes = mutableListOf<String>()

        val (tdee, tdeeSource) = expenditure(profile, history, today)
        notes += "You burn about ${tdee.roundToInt()} kcal/day ($tdeeSource)."

        // Fat loss pulls toward a 22% deficit, muscle gain toward a 12% surplus.
        // Setting both lands near maintenance: a recomposition.
        var adjustment = share(Goal.FAT_LOSS) * -0.22 + share(Goal.MUSCLE_GAIN) * 0.12
        val yesterday = history.firstOrNull { it.localDate == today.minusDays(1) }
        val todaySnap = history.firstOrNull { it.localDate == today }
        val lastNight = todaySnap?.sleepHours ?: yesterday?.sleepHours
        val trainedHard = (yesterday?.strengthSessions ?: 0) > 0 || (todaySnap?.strengthSessions ?: 0) > 0
        val poorSleep = lastNight != null && lastNight < 6.0

        if (poorSleep && adjustment < -0.10) {
            adjustment = -0.10
            notes += "Only ${"%.1f".format(lastNight)} h of sleep: the deficit is eased today, since hunger and " +
                "muscle loss both rise when dieting hard on short sleep."
        }

        // Shift calories toward days that follow unusually active ones.
        val weekActive = Trends.mean(
            Trends.window(history, today.minusDays(1), 7).mapNotNull { it.activeKcal },
        )
        var dayShift = 0.0
        if (weekActive != null && yesterday?.activeKcal != null) {
            dayShift = ((yesterday.activeKcal - weekActive) / tdee * 0.5).coerceIn(-0.05, 0.08)
            if (dayShift > 0.02) notes += "Yesterday was more active than your average, so today refuels a little more."
            if (dayShift < -0.02) notes += "Yesterday was a lighter day, so today is trimmed slightly."
        }

        val resting = restingKcal(profile, history, today)?.first
        val floor = max(resting?.times(1.05) ?: 0.0, if (profile.sex == Sex.MALE) 1500.0 else 1200.0)
        val kcal = max(tdee * (1 + adjustment + dayShift), floor)
        when {
            adjustment < -0.03 -> notes += "Target is ${(-adjustment * 100).roundToInt()}% under expenditure for fat loss."
            adjustment > 0.03 -> notes += "Target is ${(adjustment * 100).roundToInt()}% over expenditure to build muscle."
            else -> notes += "Target is close to maintenance."
        }

        // Protein per kg of a reference mass that doesn't over-count body fat.
        val weight = Trends.current(history, Metric.WEIGHT, today) ?: if (profile.sex == Sex.MALE) 80.0 else 65.0
        val lean = Trends.current(history, Metric.LEAN_MASS, today)
        val refMass = if (lean != null) min(weight, lean / 0.78) else weight
        val perKg = (1.2 + share(Goal.MUSCLE_GAIN) * 1.0 + share(Goal.FAT_LOSS) * 1.0 +
            share(Goal.RECOVERY) * 0.4 + share(Goal.CARDIO) * 0.3 + share(Goal.LONGEVITY) * 0.2 +
            if (trainedHard) 0.1 else 0.0).coerceIn(1.2, 2.4)
        val proteinG = min(refMass * perKg, kcal * 0.40 / 4)

        val fatShare = 0.30 - share(Goal.FAT_LOSS) * 0.04 + share(Goal.LONGEVITY) * 0.03
        val fatG = max(kcal * fatShare / 9, refMass * 0.6)
        val carbsG = max((kcal - proteinG * 4 - fatG * 9) / 4, 50.0)
        val fiberG = max(25.0, kcal / 1000 * 14 * (1 + 0.3 * (share(Goal.CARDIO) + share(Goal.LONGEVITY))))
        notes += "Protein is ${"%.1f".format(perKg)} g per kg for your goal mix."

        val boost = mutableMapOf<Tag, Double>()
        for ((goal, tags) in affinities) for ((tag, v) in tags) {
            boost[tag] = (boost[tag] ?: 0.0) + v * share(goal)
        }
        if (trainedHard) {
            boost[Tag.POST_WORKOUT] = (boost[Tag.POST_WORKOUT] ?: 0.0) + 0.4
            boost[Tag.HIGH_PROTEIN] = (boost[Tag.HIGH_PROTEIN] ?: 0.0) + 0.2
            notes += "Strength training in the last day: meals lean toward protein and recovery carbs."
        }
        if (poorSleep) {
            boost[Tag.MAGNESIUM] = (boost[Tag.MAGNESIUM] ?: 0.0) + 0.4
            boost[Tag.COMPLEX_CARBS] = (boost[Tag.COMPLEX_CARBS] ?: 0.0) + 0.3
            if (adjustment >= -0.10) notes += "Short sleep last night: meals favour magnesium and slow carbs."
        }

        return NutritionTargets(
            kcal = kcal.roundToInt(),
            proteinG = proteinG.roundToInt(),
            carbsG = carbsG.roundToInt(),
            fatG = fatG.roundToInt(),
            fiberG = fiberG.roundToInt(),
            tdee = tdee.roundToInt(),
            tdeeSource = tdeeSource,
            adjustment = adjustment,
            tagBoost = boost,
            notes = notes,
        )
    }
}
