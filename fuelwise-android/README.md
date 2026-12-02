# FuelWise (Android)

Reads your Garmin and Hume Health data, turns it into daily calorie and macro
targets, suggests breakfast, lunch and dinner for your goal mix, and tracks
milestones with likely reasons when you fall behind.

| Today | Meals | Goals | Progress |
|---|---|---|---|
| ![Today](docs/1-today.png) | ![Meals](docs/2-meals.png) | ![Goals](docs/3-goals.png) | ![Progress](docs/4-progress.png) |

(Screenshots show the built-in sample data.)

## How it connects to Garmin and Hume

Neither Garmin Connect nor Hume Health has an API that a personal app can call.
Both can sync into **Health Connect**, Android's on-device health store, and
FuelWise reads from there. It is read-only, has no internet permission, and
keeps everything in a private file on the phone.

One-time setup on the phone:

1. Health Connect is built into Android 14+. On Android 9-13 install it from the Play Store.
2. Garmin Connect: More > Settings > Connected Apps > Health Connect; turn on all data types.
3. Hume Health: in settings, connect Health Connect and allow it to write body measurements.
4. Open FuelWise, tap **Connect**, and allow the read permissions (include "past data" for more than 30 days of history).

The Today screen shows a tick per source once data from it has arrived, and
tells you which app to check if not. Menu wording in the Garmin and Hume apps
changes between versions.

What is read, when the source app shares it:

| From | Data |
|---|---|
| Garmin | steps, distance, active and total calories, sleep and sleep stages, workouts (strength / cardio), resting HR, HRV, VO2 max |
| Hume | weight, body fat %, lean mass, bone mass, body water, BMR |
| Any food logger | calories and protein eaten (optional; sharpens the diagnostics) |

Metrics that exist only inside the vendor apps (Garmin Body Battery and
training status, Hume visceral fat and metabolic age) are not exposed to Health
Connect and are not available.

## What it does with the data

- **Targets** — expenditure is the 7-day average burn from the watch (falling back to BMR x a step-based factor). The goal sliders (muscle gain, fat loss, cardiovascular health, longevity, energy & recovery) are blended by ratio into a surplus or deficit, protein per kg, fat and fibre. Short sleep, a strength session or an unusually active day adjust that day's numbers. "Why these numbers?" on the Meals tab lists each step.
- **Meals** — 48 recipes scored against the day's calories, protein and fat plus the food qualities your goals favour (omega-3, fibre, Mediterranean and so on), scaled to portion, rotated daily, and filtered by diet. For each meal you can swap it, tick it off as eaten, **skip** it, or **log your own** (name, calories and protein required; carbs, fat and fibre optional).
- **Supplements & extras** — one-tap presets (protein shake, bar, yogurt and so on) whose calories and protein you can edit before saving, or a fully manual entry.
- **Rebalancing** — whatever is eaten, written in or skipped comes off the day's budget, and the meals still open are re-portioned around it. The Meals tab shows eaten-so-far and what is left. Days where all three meals are accounted for also act as a food log for the diagnostics.
- **Milestones** — a target value and date for weight, body fat, lean mass, resting HR, VO2 max, sleep, weekly strength sessions, weekly cardio minutes or steps.
- **Why you're behind** — rule-based checks over the last four weeks: intake implied by your weight trend versus the plan, falling calorie burn, low steps, short or irregular sleep, too little strength or cardio work, lean-mass loss, signs of under-recovery, unrealistic deadlines, sparse weigh-ins, and how often you followed the meals.

This is general fitness guidance, not medical advice.

## Build

Open this folder in Android Studio (Ladybug or newer) and run, or:

```
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # engine tests + a UI walk-through on sample data
./gradlew testDebugUnitTest -Pscreens   # also writes app/build/screens/*.png
```

Requires JDK 17+ and Android SDK platform 36. Min Android version is 8.0 (API 26).

## Layout

- `core/` — plain Kotlin, no Android: models, `NutritionEngine`, `MealCatalog`, `MealPlanner`, `InsightEngine`, `Trends`, `SampleData`
- `data/` — `HealthConnectSource` (reads and merges per-day snapshots), `Store` (JSON file)
- `ui/` — Compose screens and `AppViewModel`
