package com.fuelwise.app.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.fuelwise.app.core.DailySnapshot
import com.fuelwise.app.core.Source
import com.fuelwise.app.core.Workout
import com.fuelwise.app.core.WorkoutKind
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.reflect.KClass

/**
 * Reads Garmin and Hume data out of Health Connect, the on-device store both
 * apps sync into. Neither vendor offers a consumer API, so this is the
 * supported route; FuelWise never writes anything back.
 */
class HealthConnectSource(private val context: Context) {

    companion object {
        const val PROVIDER = "com.google.android.apps.healthdata"

        private val recordTypes: List<KClass<out Record>> = listOf(
            StepsRecord::class, DistanceRecord::class, ActiveCaloriesBurnedRecord::class,
            TotalCaloriesBurnedRecord::class, BasalMetabolicRateRecord::class, SleepSessionRecord::class,
            ExerciseSessionRecord::class, RestingHeartRateRecord::class, HeartRateVariabilityRmssdRecord::class,
            Vo2MaxRecord::class, WeightRecord::class, BodyFatRecord::class, LeanBodyMassRecord::class,
            BoneMassRecord::class, BodyWaterMassRecord::class, NutritionRecord::class,
        )

        val historyPermission: String = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

        /** Everything requested on the consent screen. Any subset the user grants still works. */
        val permissions: Set<String> =
            recordTypes.map { HealthPermission.getReadPermission(it) }.toSet() + historyPermission

        private val strengthTypes = setOf(
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
            ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
            ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS,
        )
        private val cardioTypes: Map<Int, String> = mapOf(
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING to "Running",
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL to "Treadmill run",
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING to "Cycling",
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY to "Indoor cycling",
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL to "Pool swim",
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER to "Open-water swim",
            ExerciseSessionRecord.EXERCISE_TYPE_ROWING to "Rowing",
            ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE to "Rowing machine",
            ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL to "Elliptical",
            ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING to "Stair climbing",
            ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING_MACHINE to "Stair machine",
            ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING to "HIIT",
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING to "Hiking",
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING to "Walking",
            ExerciseSessionRecord.EXERCISE_TYPE_SKIING to "Skiing",
            ExerciseSessionRecord.EXERCISE_TYPE_BOXING to "Boxing",
            ExerciseSessionRecord.EXERCISE_TYPE_SOCCER to "Football",
            ExerciseSessionRecord.EXERCISE_TYPE_BASKETBALL to "Basketball",
            ExerciseSessionRecord.EXERCISE_TYPE_TENNIS to "Tennis",
        )
        private val awakeStages = setOf(
            SleepSessionRecord.STAGE_TYPE_AWAKE,
            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
        )
    }

    /** One of the HealthConnectClient.SDK_* constants. */
    fun availability(): Int = HealthConnectClient.getSdkStatus(context, PROVIDER)

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun granted(): Set<String> = client.permissionController.getGrantedPermissions()

    private class Day {
        var steps: Long? = null
        var distanceM: Double? = null
        var activeKcal: Double? = null
        var totalKcal: Double? = null
        var intakeKcal: Double? = null
        var intakeProteinG: Double? = null
        var sleep: SleepSummary? = null
        var restingHr: Int? = null
        var hrv: Double? = null
        var vo2: Double? = null
        var workouts: List<Workout> = emptyList()
        var weight: Double? = null
        var fat: Double? = null
        var lean: Double? = null
        var bone: Double? = null
        var water: Double? = null
        var bmr: Double? = null
        val sources = sortedSetOf<String>()
    }

    private class SleepSummary(val minutes: Int, val deep: Int, val rem: Int, val awake: Int, val bedtime: Int)

    /** One snapshot per day in [from]..[to] that has any data, using whatever was granted. */
    suspend fun read(from: LocalDate, to: LocalDate): List<DailySnapshot> {
        val zone = ZoneId.systemDefault()
        val granted = granted()
        fun can(type: KClass<out Record>) = HealthPermission.getReadPermission(type) in granted
        val days = sortedMapOf<LocalDate, Day>()
        fun day(d: LocalDate) = days.getOrPut(d) { Day() }
        val range = TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay())

        // Daily totals. Health Connect de-duplicates overlapping sources itself here.
        suspend fun <T : Any> daily(type: KClass<out Record>, metric: AggregateMetric<T>, put: (Day, T) -> Unit) {
            if (!can(type)) return
            runCatching {
                client.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(setOf(metric), range, Period.ofDays(1)))
            }.getOrNull()?.forEach { bucket ->
                val value = bucket.result[metric] ?: return@forEach
                val d = day(bucket.startTime.toLocalDate())
                put(d, value)
                bucket.result.dataOrigins.forEach { d.sources += Source.fromPackage(it.packageName) }
            }
        }
        daily(StepsRecord::class, StepsRecord.COUNT_TOTAL) { d, v -> if (v > 0) d.steps = v }
        daily(DistanceRecord::class, DistanceRecord.DISTANCE_TOTAL) { d, v -> d.distanceM = v.inMeters }
        daily(ActiveCaloriesBurnedRecord::class, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL) { d, v ->
            d.activeKcal = v.inKilocalories
        }
        daily(TotalCaloriesBurnedRecord::class, TotalCaloriesBurnedRecord.ENERGY_TOTAL) { d, v ->
            d.totalKcal = v.inKilocalories
        }
        daily(NutritionRecord::class, NutritionRecord.ENERGY_TOTAL) { d, v ->
            if (v.inKilocalories > 0) d.intakeKcal = v.inKilocalories
        }
        daily(NutritionRecord::class, NutritionRecord.PROTEIN_TOTAL) { d, v -> if (v.inGrams > 0) d.intakeProteinG = v.inGrams }

        suspend fun <T : Record> all(type: KClass<T>): List<T> {
            if (!can(type)) return emptyList()
            val out = mutableListOf<T>()
            var token: String? = null
            runCatching {
                do {
                    val page = client.readRecords(ReadRecordsRequest(type, range, pageToken = token))
                    out += page.records
                    token = page.pageToken
                } while (token != null)
            }
            return out
        }
        fun origin(r: Record) = Source.fromPackage(r.metadata.dataOrigin.packageName)
        fun date(t: Instant, offset: ZoneOffset?) = t.atZone(offset ?: zone).toLocalDate()

        /**
         * When two apps record the same thing (say a watch and a phone both
         * tracking sleep), keep one app's records per day instead of adding them.
         */
        fun <T : Record> oneSourcePerDay(records: List<T>, dateOf: (T) -> LocalDate, prefer: String) =
            records.groupBy(dateOf).mapValues { (_, list) ->
                val bySource = list.groupBy { it.metadata.dataOrigin.packageName }
                bySource.entries.firstOrNull { Source.fromPackage(it.key) == prefer }?.value
                    ?: bySource.values.maxBy { it.size }
            }

        // Sleep is filed under the morning it ended.
        oneSourcePerDay(all(SleepSessionRecord::class), { date(it.endTime, it.endZoneOffset) }, Source.GARMIN)
            .forEach { (d, sessions) ->
                fun stageMinutes(s: SleepSessionRecord, match: (Int) -> Boolean) =
                    s.stages.filter { match(it.stage) }.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }.toInt()
                val asleep = sessions.sumOf { s ->
                    if (s.stages.isEmpty()) Duration.between(s.startTime, s.endTime).toMinutes().toInt()
                    else stageMinutes(s) { it !in awakeStages }
                }
                val main = sessions.maxBy { Duration.between(it.startTime, it.endTime) }
                val bed = main.startTime.atZone(main.startZoneOffset ?: zone).toLocalTime()
                val target = day(d)
                target.sleep = SleepSummary(
                    minutes = asleep,
                    deep = sessions.sumOf { s -> stageMinutes(s) { it == SleepSessionRecord.STAGE_TYPE_DEEP } },
                    rem = sessions.sumOf { s -> stageMinutes(s) { it == SleepSessionRecord.STAGE_TYPE_REM } },
                    awake = sessions.sumOf { s -> stageMinutes(s) { it in awakeStages } },
                    bedtime = ((bed.hour + 12) % 24) * 60 + bed.minute,
                )
                target.sources += origin(main)
            }

        oneSourcePerDay(all(ExerciseSessionRecord::class), { date(it.startTime, it.startZoneOffset) }, Source.GARMIN)
            .forEach { (d, sessions) ->
                val target = day(d)
                target.workouts = sessions.sortedBy { it.startTime }.map { s ->
                    val kind = when (s.exerciseType) {
                        in strengthTypes -> WorkoutKind.STRENGTH
                        in cardioTypes -> WorkoutKind.CARDIO
                        else -> WorkoutKind.OTHER
                    }
                    val title = s.title?.takeIf { it.isNotBlank() }
                        ?: if (kind == WorkoutKind.STRENGTH) "Strength training" else cardioTypes[s.exerciseType] ?: "Workout"
                    Workout(title, kind, Duration.between(s.startTime, s.endTime).toMinutes().toInt())
                }
                target.sources += origin(sessions.first())
            }

        // Point readings: the day's last value, from the preferred device if it reported.
        suspend fun <T : Record> latest(
            type: KClass<T>, prefer: String, time: (T) -> Instant, offset: (T) -> ZoneOffset?, put: (Day, T) -> Unit,
        ) = oneSourcePerDay(all(type), { date(time(it), offset(it)) }, prefer).forEach { (d, list) ->
            val r = list.maxBy(time)
            put(day(d), r)
            day(d).sources += origin(r)
        }
        latest(WeightRecord::class, Source.HUME, { it.time }, { it.zoneOffset }) { d, r -> d.weight = r.weight.inKilograms }
        latest(BodyFatRecord::class, Source.HUME, { it.time }, { it.zoneOffset }) { d, r -> d.fat = r.percentage.value }
        latest(LeanBodyMassRecord::class, Source.HUME, { it.time }, { it.zoneOffset }) { d, r -> d.lean = r.mass.inKilograms }
        latest(BoneMassRecord::class, Source.HUME, { it.time }, { it.zoneOffset }) { d, r -> d.bone = r.mass.inKilograms }
        latest(BodyWaterMassRecord::class, Source.HUME, { it.time }, { it.zoneOffset }) { d, r -> d.water = r.mass.inKilograms }
        latest(BasalMetabolicRateRecord::class, Source.HUME, { it.time }, { it.zoneOffset }) { d, r ->
            d.bmr = r.basalMetabolicRate.inKilocaloriesPerDay
        }
        latest(RestingHeartRateRecord::class, Source.GARMIN, { it.time }, { it.zoneOffset }) { d, r ->
            d.restingHr = r.beatsPerMinute.toInt()
        }
        latest(HeartRateVariabilityRmssdRecord::class, Source.GARMIN, { it.time }, { it.zoneOffset }) { d, r ->
            d.hrv = r.heartRateVariabilityMillis
        }
        latest(Vo2MaxRecord::class, Source.GARMIN, { it.time }, { it.zoneOffset }) { d, r ->
            d.vo2 = r.vo2MillilitersPerMinuteKilogram
        }

        return days.filterKeys { !it.isBefore(from) && !it.isAfter(to) }.map { (date, d) ->
            val fat = d.fat
            val weight = d.weight
            DailySnapshot(
                date = date.toString(),
                steps = d.steps, distanceM = d.distanceM, activeKcal = d.activeKcal, totalKcal = d.totalKcal,
                sleepMinutes = d.sleep?.minutes,
                deepSleepMinutes = d.sleep?.deep?.takeIf { it > 0 },
                remSleepMinutes = d.sleep?.rem?.takeIf { it > 0 },
                awakeMinutes = d.sleep?.awake?.takeIf { it > 0 },
                bedtimeMinute = d.sleep?.bedtime,
                restingHr = d.restingHr, hrvMs = d.hrv, vo2Max = d.vo2,
                workouts = d.workouts,
                weightKg = weight, bodyFatPct = fat,
                // Some scales share weight and fat % but not lean mass; derive it.
                leanMassKg = d.lean ?: if (weight != null && fat != null) weight * (1 - fat / 100) else null,
                boneMassKg = d.bone, bodyWaterKg = d.water, bmrKcal = d.bmr,
                intakeKcal = d.intakeKcal, intakeProteinG = d.intakeProteinG,
                sources = d.sources.toList(),
            )
        }
    }
}
