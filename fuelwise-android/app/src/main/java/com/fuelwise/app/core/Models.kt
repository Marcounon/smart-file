package com.fuelwise.app.core

import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Where a piece of data came from, derived from the Health Connect data-origin package. */
object Source {
    const val GARMIN = "garmin"
    const val HUME = "hume"
    const val OTHER = "other"

    fun fromPackage(pkg: String): String {
        val p = pkg.lowercase()
        return when {
            "garmin" in p -> GARMIN
            "hume" in p -> HUME
            else -> OTHER
        }
    }
}

@Serializable
data class Workout(
    val title: String,
    val kind: WorkoutKind,
    val minutes: Int,
)

@Serializable
enum class WorkoutKind { STRENGTH, CARDIO, OTHER }

/** Everything known about one calendar day, merged from all sources. */
@Serializable
data class DailySnapshot(
    val date: String,
    // Activity (Garmin)
    val steps: Long? = null,
    val distanceM: Double? = null,
    val activeKcal: Double? = null,
    val totalKcal: Double? = null,
    // Sleep for the night that ended on this date
    val sleepMinutes: Int? = null,
    val deepSleepMinutes: Int? = null,
    val remSleepMinutes: Int? = null,
    val awakeMinutes: Int? = null,
    /** Minutes after noon of the day before, so 23:30 -> 690 and 00:30 -> 750 sort naturally. */
    val bedtimeMinute: Int? = null,
    // Heart
    val restingHr: Int? = null,
    val hrvMs: Double? = null,
    val vo2Max: Double? = null,
    // Training
    val workouts: List<Workout> = emptyList(),
    // Body composition (Hume)
    val weightKg: Double? = null,
    val bodyFatPct: Double? = null,
    val leanMassKg: Double? = null,
    val boneMassKg: Double? = null,
    val bodyWaterKg: Double? = null,
    val bmrKcal: Double? = null,
    // Food logged by any nutrition app that writes to Health Connect
    val intakeKcal: Double? = null,
    val intakeProteinG: Double? = null,
    val sources: List<String> = emptyList(),
) {
    val localDate: LocalDate get() = LocalDate.parse(date)
    val strengthSessions: Int get() = workouts.count { it.kind == WorkoutKind.STRENGTH }
    val strengthMinutes: Int get() = workouts.filter { it.kind == WorkoutKind.STRENGTH }.sumOf { it.minutes }
    val cardioMinutes: Int get() = workouts.filter { it.kind == WorkoutKind.CARDIO }.sumOf { it.minutes }
    val sleepHours: Double? get() = sleepMinutes?.let { it / 60.0 }
}

@Serializable
enum class Sex { MALE, FEMALE }

@Serializable
enum class DietStyle(val label: String) {
    OMNIVORE("Omnivore"),
    PESCATARIAN("Pescatarian"),
    VEGETARIAN("Vegetarian"),
    VEGAN("Vegan"),
}

@Serializable
data class Profile(
    val sex: Sex = Sex.MALE,
    val birthYear: Int = 1990,
    val heightCm: Double = 175.0,
    val diet: DietStyle = DietStyle.OMNIVORE,
    val imperial: Boolean = true,
)

@Serializable
enum class Goal(val label: String, val blurb: String) {
    MUSCLE_GAIN("Muscle gain", "Calorie surplus, high protein, carbs around training"),
    FAT_LOSS("Fat loss", "Calorie deficit, high protein and fibre to protect muscle and manage hunger"),
    CARDIO("Cardiovascular health", "Omega-3s, fibre, low saturated fat, carbs to fuel endurance work"),
    LONGEVITY("Longevity", "Mediterranean pattern, plants and polyphenols, no extreme energy balance"),
    RECOVERY("Energy & recovery", "Sleep-supportive foods, magnesium, steady carbs"),
}

/** Each goal is weighted 0..100. Only the ratio between them matters. */
@Serializable
data class GoalWeights(val levels: Map<Goal, Int> = mapOf(Goal.FAT_LOSS to 50, Goal.LONGEVITY to 50)) {
    fun level(goal: Goal): Int = (levels[goal] ?: 0).coerceIn(0, 100)

    /** Share of each goal, summing to 1. Falls back to an even "general health" mix. */
    fun normalized(): Map<Goal, Double> {
        val total = Goal.entries.sumOf { level(it) }
        if (total == 0) return Goal.entries.associateWith { 1.0 / Goal.entries.size }
        return Goal.entries.associateWith { level(it).toDouble() / total }
    }

    fun with(goal: Goal, level: Int) = copy(levels = levels + (goal to level.coerceIn(0, 100)))

    fun top(): Goal = Goal.entries.maxBy { level(it) }
}

@Serializable
enum class Metric(val label: String, val unit: String, val habit: Boolean) {
    WEIGHT("Weight", "kg", false),
    BODY_FAT("Body fat", "%", false),
    LEAN_MASS("Lean mass", "kg", false),
    RESTING_HR("Resting heart rate", "bpm", false),
    VO2_MAX("VO2 max", "ml/kg/min", false),
    SLEEP_HOURS("Sleep (7-day avg)", "h", true),
    STRENGTH_SESSIONS("Strength sessions / week", "", true),
    CARDIO_MINUTES("Cardio minutes / week", "min", true),
    STEPS("Steps (7-day avg)", "", true);

    val isMass: Boolean get() = this == WEIGHT || this == LEAN_MASS
}

@Serializable
data class Milestone(
    val id: Long,
    val metric: Metric,
    val startValue: Double,
    val targetValue: Double,
    val startDate: String,
    val targetDate: String,
)

@Serializable
enum class MealSlot(val label: String, val share: Double) {
    BREAKFAST("Breakfast", 0.28),
    LUNCH("Lunch", 0.34),
    DINNER("Dinner", 0.38),
}

/**
 * Food the user typed in themselves: a supplement, a snack, or a whole meal
 * that replaces a suggestion. Calories and protein are required because they
 * drive every goal; the other macros count as zero when left blank.
 */
@Serializable
data class LoggedFood(
    val id: Long,
    val name: String,
    val kcal: Int,
    val proteinG: Int,
    val carbsG: Int? = null,
    val fatG: Int? = null,
    val fiberG: Int? = null,
)

/** The user's choices for one day: swaps, skips, their own entries, and what they actually ate. */
@Serializable
data class DayPlan(
    val date: String,
    val chosen: Map<MealSlot, String> = emptyMap(),
    /** Suggested meals ticked off as eaten. */
    val eaten: Set<MealSlot> = emptySet(),
    /** Portion of each eaten suggestion, frozen so later edits can't rewrite it. */
    val servings: Map<MealSlot, Double> = emptyMap(),
    val skipped: Set<MealSlot> = emptySet(),
    /** A written-in meal that replaces the suggestion for that slot. */
    val custom: Map<MealSlot, LoggedFood> = emptyMap(),
    /** Supplements and anything else eaten outside the three meals. */
    val extras: List<LoggedFood> = emptyList(),
) {
    /** True once every meal is accounted for, so the day's logged total is a full day. */
    val complete: Boolean get() = MealSlot.entries.all { it in eaten || it in skipped || it in custom }
}

@Serializable
data class AppData(
    val profile: Profile = Profile(),
    val profileConfirmed: Boolean = false,
    val goals: GoalWeights = GoalWeights(),
    val milestones: List<Milestone> = emptyList(),
    val snapshots: List<DailySnapshot> = emptyList(),
    val plans: List<DayPlan> = emptyList(),
    val sampleMode: Boolean = false,
    val lastSyncEpochMs: Long = 0,
)

object Units {
    const val LB_PER_KG = 2.2046226

    fun massLabel(imperial: Boolean) = if (imperial) "lb" else "kg"
    fun massFromKg(kg: Double, imperial: Boolean) = if (imperial) kg * LB_PER_KG else kg
    fun massToKg(v: Double, imperial: Boolean) = if (imperial) v / LB_PER_KG else v

    /** Converts a stored metric value into what the user sees. */
    fun display(metric: Metric, value: Double, imperial: Boolean): Double =
        if (metric.isMass) massFromKg(value, imperial) else value

    fun store(metric: Metric, shown: Double, imperial: Boolean): Double =
        if (metric.isMass) massToKg(shown, imperial) else shown

    fun unit(metric: Metric, imperial: Boolean): String =
        if (metric.isMass) massLabel(imperial) else metric.unit
}
