package com.fuelwise.app.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Track(val label: String) {
    ACHIEVED("Achieved"),
    AHEAD("Ahead of schedule"),
    ON_TRACK("On track"),
    BEHIND("Behind schedule"),
    MISSED("Target date passed"),
    NO_DATA("Not enough data yet"),
}

data class Reason(val title: String, val detail: String)

data class MilestoneStatus(
    val milestone: Milestone,
    val current: Double?,
    /** Fraction of the start-to-target distance covered so far; can be negative or above 1. */
    val progress: Double?,
    /** Fraction of the time between start and target date that has elapsed. */
    val expected: Double,
    val track: Track,
    /** When the current 4-week trend would reach the target, if it is heading that way. */
    val projected: LocalDate?,
    val reasons: List<Reason>,
)

/** Four-week summary of the behaviours that drive every body goal. */
data class Habits(
    val days: Int,
    val sleepHours: Double?,
    val bedtimeSpreadMin: Double?,
    val steps: Double?,
    val strengthPerWeek: Double,
    val cardioMinPerWeek: Double,
    val burnKcal: Double?,
    val burnChange: Double?,
    val weightSlopeKgWeek: Double?,
    val leanSlopeKgWeek: Double?,
    val weighIns: Int,
    val loggedIntakeKcal: Double?,
    val loggedProteinG: Double?,
    val mealAdherence: Double?,
    val restingHrSlopeWeek: Double?,
    val hrvSlopeWeek: Double?,
    val weeksWithoutCardio: Int,
) {
    /**
     * Intake implied by energy balance: what you burned plus what your weight
     * trend says you stored (about 7700 kcal per kg of body mass).
     */
    val impliedIntakeKcal: Double?
        get() = if (burnKcal != null && weightSlopeKgWeek != null) burnKcal + weightSlopeKgWeek / 7 * 7700 else null
}

object InsightEngine {

    const val KCAL_PER_KG = 7700.0

    fun habits(history: List<DailySnapshot>, plans: List<DayPlan>, today: LocalDate, days: Int = 28): Habits {
        val end = today.minusDays(1)
        val w = Trends.window(history, end, days)
        val weeks = days / 7.0
        val recent = Trends.window(history, end, days / 2).mapNotNull { it.totalKcal }
        val earlier = Trends.window(history, end.minusDays(days / 2L), days / 2).mapNotNull { it.totalKcal }
        val planWindow = plans.filter {
            val d = LocalDate.parse(it.date)
            !d.isBefore(end.minusDays(13)) && !d.isAfter(end)
        }
        // Days where every meal was ticked, written in or skipped count as a food
        // log, used when no nutrition app has shared intake for that day.
        val fullDays = plans.filter { it.complete }.associateBy { it.date }
        fun slopeWeek(pick: (DailySnapshot) -> Double?) = Trends.slopePerDay(Trends.series(w, pick))?.times(7)
        val cardioFreeWeeks = (0 until (days / 7)).count { i ->
            val wk = Trends.window(history, end.minusDays(i * 7L), 7)
            wk.isNotEmpty() && wk.sumOf { it.cardioMinutes } == 0
        }
        return Habits(
            days = w.size,
            sleepHours = Trends.mean(w.mapNotNull { it.sleepHours }),
            bedtimeSpreadMin = Trends.stdDev(w.mapNotNull { it.bedtimeMinute?.toDouble() }),
            steps = Trends.mean(w.mapNotNull { it.steps?.toDouble() }),
            strengthPerWeek = w.sumOf { it.strengthSessions } / weeks,
            cardioMinPerWeek = w.sumOf { it.cardioMinutes } / weeks,
            burnKcal = Trends.mean(w.mapNotNull { it.totalKcal }),
            burnChange = if (recent.size >= 4 && earlier.size >= 4) recent.average() - earlier.average() else null,
            weightSlopeKgWeek = slopeWeek { it.weightKg },
            leanSlopeKgWeek = slopeWeek { it.leanMassKg },
            weighIns = w.count { it.weightKg != null },
            loggedIntakeKcal = w.mapNotNull { it.intakeKcal ?: fullDays[it.date]?.loggedKcal()?.toDouble() }
                .takeIf { it.size >= 7 }?.average(),
            loggedProteinG = w.mapNotNull { it.intakeProteinG ?: fullDays[it.date]?.loggedProteinG()?.toDouble() }
                .takeIf { it.size >= 7 }?.average(),
            mealAdherence = if (planWindow.size >= 5) planWindow.sumOf { it.eaten.size } / (planWindow.size * 3.0) else null,
            restingHrSlopeWeek = slopeWeek { it.restingHr?.toDouble() },
            hrvSlopeWeek = slopeWeek { it.hrvMs },
            weeksWithoutCardio = cardioFreeWeeks,
        )
    }

    fun status(
        m: Milestone,
        history: List<DailySnapshot>,
        plans: List<DayPlan>,
        targets: NutritionTargets,
        today: LocalDate,
    ): MilestoneStatus {
        val start = LocalDate.parse(m.startDate)
        val due = LocalDate.parse(m.targetDate)
        val total = ChronoUnit.DAYS.between(start, due).coerceAtLeast(1)
        val elapsed = ChronoUnit.DAYS.between(start, today).coerceAtLeast(0)
        val expected = (elapsed.toDouble() / total).coerceIn(0.0, 1.0)
        val current = Trends.current(history, m.metric, today)
        val h = habits(history, plans, today)

        if (current == null) {
            return MilestoneStatus(
                m, null, null, expected, Track.NO_DATA, null,
                listOf(Reason("No ${m.metric.label.lowercase()} readings", missingDataHint(m.metric))),
            )
        }

        val span = m.targetValue - m.startValue
        val progress = if (span == 0.0) 1.0 else (current - m.startValue) / span
        val reached = if (span >= 0) current >= m.targetValue else current <= m.targetValue

        val slope = Trends.slopePerDay(
            Trends.series(Trends.window(history, today, 28), Trends.picker(m.metric)),
        )
        val projected = if (!m.metric.habit && !reached && slope != null && slope != 0.0) {
            val daysNeeded = (m.targetValue - current) / slope
            if (daysNeeded > 0 && daysNeeded < 3650) today.plusDays(daysNeeded.roundToInt().toLong()) else null
        } else null

        val track = when {
            reached -> Track.ACHIEVED
            today.isAfter(due) -> Track.MISSED
            // Habit targets are judged against the target itself, not a ramp.
            m.metric.habit -> if (progress >= 0.9) Track.ON_TRACK else Track.BEHIND
            // Too early to judge: one week of scale noise outweighs the plan.
            elapsed < 10 -> Track.ON_TRACK
            progress < expected - 0.15 -> Track.BEHIND
            // A stall: overall progress still looks fine, but the last four weeks
            // are flat, reversing, or would land well after the target date.
            slope != null && (projected == null || projected.isAfter(due.plusDays(maxOf(14, total / 5)))) ->
                Track.BEHIND
            progress > expected + 0.15 -> Track.AHEAD
            else -> Track.ON_TRACK
        }

        val reasons = if (track == Track.BEHIND || track == Track.MISSED) {
            diagnose(m, current, h, targets, today, due).ifEmpty {
                listOf(
                    Reason(
                        "Nothing obvious in your data",
                        "Sleep, training and energy balance all look consistent with this goal. Progress is rarely " +
                            "linear, and impedance scales swing with hydration; give it another two weeks " +
                            "before changing the plan.",
                    ),
                )
            }
        } else emptyList()

        return MilestoneStatus(m, current, progress, expected, track, projected, reasons)
    }

    private fun missingDataHint(metric: Metric): String = when (metric) {
        Metric.WEIGHT, Metric.BODY_FAT, Metric.LEAN_MASS ->
            "Step on your Hume scale and check that Hume Health is allowed to write to Health Connect."
        Metric.VO2_MAX ->
            "Garmin only estimates VO2 max after outdoor runs or rides with GPS and heart rate, and may not " +
                "share it with Health Connect on every device."
        else -> "Check that Garmin Connect is syncing this data type to Health Connect."
    }

    private fun kcal(v: Double) = "${v.roundToInt()} kcal"

    /** Rule-based look for the most likely causes, most specific first. */
    private fun diagnose(
        m: Milestone,
        current: Double,
        h: Habits,
        targets: NutritionTargets,
        today: LocalDate,
        due: LocalDate,
    ): List<Reason> {
        val out = mutableListOf<Reason>()
        val losing = m.targetValue < m.startValue
        val weeksLeft = (ChronoUnit.DAYS.between(today, due) / 7.0).coerceAtLeast(0.5)
        val neededPerWeek = (m.targetValue - current) / weeksLeft

        val fatLoss = (m.metric == Metric.WEIGHT || m.metric == Metric.BODY_FAT) && losing
        val muscle = m.metric == Metric.LEAN_MASS && !losing || m.metric == Metric.WEIGHT && !losing
        val cardio = m.metric == Metric.RESTING_HR || m.metric == Metric.VO2_MAX

        if (h.days < 10) {
            out += Reason(
                "Not enough history",
                "Only ${h.days} of the last 28 days have synced data. Open Garmin Connect and Hume Health so " +
                    "they push to Health Connect, then sync here.",
            )
        }

        if (fatLoss) {
            if (h.weighIns < 4) out += Reason(
                "Too few weigh-ins to see a trend",
                "${h.weighIns} weigh-ins in four weeks. Daily weight swings 1-2 kg with water and food; weigh " +
                    "at the same time on at least 3 mornings a week.",
            )
            val implied = h.impliedIntakeKcal
            val burn = h.burnKcal
            if (implied != null && burn != null) {
                val actualDeficit = burn - implied
                val plannedDeficit = burn - targets.kcal
                if (plannedDeficit > 150 && actualDeficit < plannedDeficit * 0.6) out += Reason(
                    "You are eating more than the plan assumes",
                    "Your weight trend and ${kcal(burn)}/day burn imply an intake near ${kcal(implied)}/day, " +
                        "a deficit of about ${kcal(actualDeficit.coerceAtLeast(0.0))} against the " +
                        "${kcal(plannedDeficit)} planned. Unlogged snacks, drinks, cooking oil and weekend " +
                        "meals are the usual gap.",
                )
            }
            if (h.loggedIntakeKcal != null && h.loggedIntakeKcal > targets.kcal * 1.08) out += Reason(
                "Logged food is above target",
                "Your food log averages ${kcal(h.loggedIntakeKcal)}/day against a ${targets.kcal} kcal target.",
            )
            if (m.metric == Metric.WEIGHT && abs(neededPerWeek) > current * 0.01) out += Reason(
                "The deadline is very aggressive",
                "Hitting it needs ${"%.1f".format(abs(neededPerWeek))} kg/week, more than 1% of body weight. " +
                    "That pace usually costs muscle and is hard to sustain; consider moving the date.",
            )
            if (h.burnChange != null && h.burnChange < -120) out += Reason(
                "You are burning less than you were",
                "Daily burn fell by about ${kcal(-h.burnChange)} in the last two weeks versus the two before. " +
                    "Movement often drops unconsciously while dieting.",
            )
            if (h.steps != null && h.steps < 7000) out += Reason(
                "Low everyday movement",
                "You average ${h.steps.roundToInt()} steps. Getting to 8-10k adds roughly 100-200 kcal/day " +
                    "without adding training stress.",
            )
            if (h.leanSlopeKgWeek != null && h.leanSlopeKgWeek < -0.1 && h.strengthPerWeek < 2) out += Reason(
                "You are losing lean mass",
                "Lean mass is falling ${"%.2f".format(-h.leanSlopeKgWeek)} kg/week with " +
                    "${"%.1f".format(h.strengthPerWeek)} strength sessions a week. Less muscle lowers your " +
                    "resting burn; two to three sessions a week protects it.",
            )
            if (m.metric == Metric.BODY_FAT && h.weightSlopeKgWeek != null && h.weightSlopeKgWeek < -0.2) out += Reason(
                "Weight is dropping but body-fat % is not",
                "Either part of the loss is muscle (check protein and strength training) or the reading is " +
                    "hydration noise: impedance scales read fat higher when you are dehydrated.",
            )
        }

        if (muscle) {
            if (h.strengthPerWeek < 2.5) out += Reason(
                "Not enough strength training",
                "You average ${"%.1f".format(h.strengthPerWeek)} strength sessions a week. Muscle gain " +
                    "generally needs each muscle group trained about twice weekly, so 3 or more sessions.",
            )
            if (h.weightSlopeKgWeek != null && h.weightSlopeKgWeek < 0.05) {
                val implied = h.impliedIntakeKcal
                out += Reason(
                    "You are not in a calorie surplus",
                    "Body weight is " + (if (h.weightSlopeKgWeek < -0.05) "falling" else "flat") +
                        (implied?.let { ", which implies an intake near ${kcal(it)}/day" } ?: "") +
                        ". The plan calls for ${targets.kcal} kcal; without a surplus new muscle is slow " +
                        "to build unless you are new to lifting.",
                )
            }
            if (h.loggedProteinG != null && h.loggedProteinG < targets.proteinG * 0.85) out += Reason(
                "Protein is below target",
                "Your food log averages ${h.loggedProteinG.roundToInt()} g against a ${targets.proteinG} g target.",
            )
            if (h.cardioMinPerWeek > 300) out += Reason(
                "High cardio volume",
                "${h.cardioMinPerWeek.roundToInt()} minutes of cardio a week burns the surplus and competes " +
                    "for recovery. Keep it, but eat for it.",
            )
            if (m.metric == Metric.LEAN_MASS && neededPerWeek > 0.25) out += Reason(
                "The deadline is very aggressive",
                "It needs ${"%.2f".format(neededPerWeek)} kg of lean mass per week. Trained lifters gain " +
                    "nearer 0.1-0.25 kg; consider moving the date.",
            )
            if (m.metric == Metric.LEAN_MASS) out += Reason(
                "Scale lean-mass readings are noisy",
                "Impedance estimates shift with hydration, glycogen and time of day. Measure first thing " +
                    "in the morning and judge by the 4-week trend.",
            )
        }

        if (cardio) {
            if (h.cardioMinPerWeek < 150) out += Reason(
                "Cardio volume is under the guideline",
                "You average ${h.cardioMinPerWeek.roundToInt()} minutes a week; 150 moderate or 75 vigorous " +
                    "minutes is the baseline for heart-health adaptations.",
            )
            if (h.weeksWithoutCardio >= 1) out += Reason(
                "Inconsistent weeks",
                "${h.weeksWithoutCardio} of the last 4 weeks had no cardio sessions. Aerobic fitness " +
                    "responds to regular stimulus more than to occasional big efforts.",
            )
            val rhrUp = h.restingHrSlopeWeek != null && h.restingHrSlopeWeek > 0.4
            val hrvDown = h.hrvSlopeWeek != null && h.hrvSlopeWeek < -1.0
            if (rhrUp || hrvDown) out += Reason(
                "Signs of under-recovery",
                (if (rhrUp) "Resting heart rate is climbing. " else "") +
                    (if (hrvDown) "HRV is trending down. " else "") +
                    "This pattern points to accumulated fatigue, illness, alcohol or stress rather than lost " +
                    "fitness. An easier week often brings both back.",
            )
            if (m.metric == Metric.VO2_MAX) out += Reason(
                "VO2 max moves slowly",
                "Expect changes over 6-12 weeks, and mostly from one or two harder interval sessions a " +
                    "week on top of easy volume.",
            )
        }

        if (m.metric.habit) {
            when (m.metric) {
                Metric.SLEEP_HOURS -> {
                    if (h.bedtimeSpreadMin != null && h.bedtimeSpreadMin > 60) out += Reason(
                        "Irregular bedtime",
                        "Your bedtime varies by about ${h.bedtimeSpreadMin.roundToInt()} minutes night to " +
                            "night. A fixed wind-down time is the most reliable way to add sleep.",
                    )
                    out += Reason(
                        "Time in bed",
                        "You are ${"%.1f".format(m.targetValue - current)} h short per night. Sleep trackers " +
                            "count time asleep, so allow about 30 minutes more in bed than the target.",
                    )
                }
                Metric.STEPS -> out += Reason(
                    "Daily movement gap",
                    "${(m.targetValue - current).roundToInt()} steps short on average; a 10-minute walk " +
                        "is roughly 1,000 steps.",
                )
                else -> out += Reason(
                    "Sessions not happening",
                    "You are at ${"%.0f".format(current)} against a target of ${"%.0f".format(m.targetValue)}. " +
                        "Scheduling fixed days tends to work better than fitting sessions in.",
                )
            }
        }

        // Behaviours that undermine every body-composition and fitness goal.
        if (!m.metric.habit) {
            if (h.sleepHours != null && h.sleepHours < 6.5) out += Reason(
                "Short sleep",
                "You average ${"%.1f".format(h.sleepHours)} h. Under 7 h raises hunger, shifts weight loss " +
                    "from fat toward muscle and blunts training adaptation.",
            )
            if (h.mealAdherence != null && h.mealAdherence < 0.6 && (fatLoss || muscle)) out += Reason(
                "Meal plan followed about ${(h.mealAdherence * 100).roundToInt()}% of the time",
                "You ticked off fewer than 6 in 10 suggested meals over the last two weeks. If the " +
                    "suggestions do not suit you, swap them rather than skipping the plan.",
            )
        }
        return out
    }
}
