package com.fuelwise.app.core

import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Made-up history for exploring the app before Health Connect is linked.
 * It models someone whose fat loss went well for seven weeks and then stalled as
 * activity and sleep slipped, so the progress screen has something to explain.
 */
object SampleData {

    fun history(today: LocalDate, days: Int = 70): List<DailySnapshot> {
        val rnd = Random(42)
        var weight = 88.0
        return (days - 1 downTo 0).map { ago ->
            val date = today.minusDays(ago.toLong())
            val i = days - 1 - ago
            val stalled = ago < 21
            val dow = date.dayOfWeek.value
            val strength = if (stalled) dow == 2 else dow == 1 || dow == 3 || dow == 5
            val cardio = if (stalled) dow == 6 && ago % 14 < 7 else dow == 2 || dow == 6
            val steps = ((if (stalled) 6200 else 9800) + rnd.nextInt(-1500, 1500)).toLong()
            val active = steps * 0.045 + (if (strength) 280 else 0) + (if (cardio) 420 else 0)
            val bmr = 1780.0 - i * 0.6
            weight += (if (stalled) 0.004 else -0.075) + rnd.nextDouble(-0.05, 0.05)
            val scaleDay = ago % 2 == 0
            val shown = weight + sin(i * 1.7) * 0.4
            val fat = 26.0 - (88.0 - weight) * 0.75 + rnd.nextDouble(-0.3, 0.3)
            val sleep = ((if (stalled) 372 else 436) + rnd.nextInt(-45, 45))
            DailySnapshot(
                date = date.toString(),
                steps = steps,
                distanceM = steps * 0.76,
                activeKcal = active,
                totalKcal = bmr + active,
                sleepMinutes = sleep,
                deepSleepMinutes = (sleep * 0.17).roundToInt(),
                remSleepMinutes = (sleep * 0.21).roundToInt(),
                awakeMinutes = rnd.nextInt(15, 50),
                bedtimeMinute = (if (stalled) 715 else 660) + rnd.nextInt(if (stalled) -80 else -20, if (stalled) 80 else 20),
                restingHr = (if (stalled) 61 else 58) + rnd.nextInt(-2, 3),
                hrvMs = (if (stalled) 44.0 else 52.0) + rnd.nextDouble(-5.0, 5.0),
                vo2Max = if (cardio) 43.0 + i * 0.01 else null,
                workouts = buildList {
                    if (strength) add(Workout("Strength training", WorkoutKind.STRENGTH, 55))
                    if (cardio) add(Workout("Running", WorkoutKind.CARDIO, 42))
                },
                weightKg = if (scaleDay) shown else null,
                bodyFatPct = if (scaleDay) fat else null,
                leanMassKg = if (scaleDay) shown * (1 - fat / 100) else null,
                boneMassKg = if (scaleDay) 3.4 else null,
                bodyWaterKg = if (scaleDay) shown * 0.55 else null,
                bmrKcal = if (scaleDay) bmr else null,
                sources = if (scaleDay) listOf(Source.GARMIN, Source.HUME) else listOf(Source.GARMIN),
            )
        }
    }

    fun milestones(today: LocalDate): List<Milestone> = listOf(
        Milestone(1, Metric.WEIGHT, 88.0, 80.0, today.minusDays(69).toString(), today.plusDays(49).toString()),
        Milestone(2, Metric.STRENGTH_SESSIONS, 1.0, 3.0, today.minusDays(69).toString(), today.plusDays(49).toString()),
    )
}
