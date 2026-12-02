package com.fuelwise.app.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.sqrt

typealias Point = Pair<LocalDate, Double>

object Trends {

    /** Snapshots whose date falls in the [days]-day window ending on [end] (inclusive). */
    fun window(history: List<DailySnapshot>, end: LocalDate, days: Int): List<DailySnapshot> {
        val start = end.minusDays(days - 1L)
        return history.filter { val d = it.localDate; !d.isBefore(start) && !d.isAfter(end) }
    }

    fun series(history: List<DailySnapshot>, pick: (DailySnapshot) -> Double?): List<Point> =
        history.sortedBy { it.date }.mapNotNull { s -> pick(s)?.let { s.localDate to it } }

    fun mean(values: List<Double>): Double? = if (values.isEmpty()) null else values.average()

    fun stdDev(values: List<Double>): Double? {
        if (values.size < 3) return null
        val m = values.average()
        return sqrt(values.sumOf { (it - m) * (it - m) } / (values.size - 1))
    }

    /**
     * Least-squares slope in units per day. Needs at least three points spread
     * over five or more days, otherwise a single noisy reading dominates.
     */
    fun slopePerDay(points: List<Point>): Double? {
        if (points.size < 3) return null
        val origin = points.minOf { it.first }
        val xs = points.map { ChronoUnit.DAYS.between(origin, it.first).toDouble() }
        if (xs.max() < 5) return null
        val ys = points.map { it.second }
        val mx = xs.average()
        val my = ys.average()
        val den = xs.sumOf { (it - mx) * (it - mx) }
        if (den == 0.0) return null
        return xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / den
    }

    /** Value picker for the point-in-time metrics. */
    fun picker(metric: Metric): (DailySnapshot) -> Double? = when (metric) {
        Metric.WEIGHT -> { s -> s.weightKg }
        Metric.BODY_FAT -> { s -> s.bodyFatPct }
        Metric.LEAN_MASS -> { s -> s.leanMassKg }
        Metric.RESTING_HR -> { s -> s.restingHr?.toDouble() }
        Metric.VO2_MAX -> { s -> s.vo2Max }
        Metric.SLEEP_HOURS -> { s -> s.sleepHours }
        Metric.STRENGTH_SESSIONS -> { s -> s.strengthSessions.toDouble() }
        Metric.CARDIO_MINUTES -> { s -> s.cardioMinutes.toDouble() }
        Metric.STEPS -> { s -> s.steps?.toDouble() }
    }

    /**
     * The value of [metric] "as of" [asOf]. Body readings are smoothed over the
     * latest week that has any, because scale and HR readings jump day to day.
     * Habit metrics are a trailing 7-day average or total.
     */
    fun current(history: List<DailySnapshot>, metric: Metric, asOf: LocalDate): Double? {
        val upTo = history.filter { !it.localDate.isAfter(asOf) }
        return when (metric) {
            Metric.STRENGTH_SESSIONS, Metric.CARDIO_MINUTES -> {
                val w = window(upTo, asOf.minusDays(1), 7)
                if (w.isEmpty()) null else w.sumOf { picker(metric)(it) ?: 0.0 }
            }
            Metric.SLEEP_HOURS, Metric.STEPS ->
                mean(window(upTo, asOf, 7).mapNotNull(picker(metric)))
            else -> {
                val pts = series(upTo, picker(metric))
                val last = pts.lastOrNull()?.first ?: return null
                mean(pts.filter { !it.first.isBefore(last.minusDays(6)) }.map { it.second })
            }
        }
    }
}
