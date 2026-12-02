package com.fuelwise.app.ui

import android.app.Application
import androidx.health.connect.client.HealthConnectClient
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fuelwise.app.core.AppData
import com.fuelwise.app.core.DayMeals
import com.fuelwise.app.core.DayPlan
import com.fuelwise.app.core.Goal
import com.fuelwise.app.core.Habits
import com.fuelwise.app.core.InsightEngine
import com.fuelwise.app.core.LoggedFood
import com.fuelwise.app.core.MealPlanner
import com.fuelwise.app.core.MealSlot
import com.fuelwise.app.core.Metric
import com.fuelwise.app.core.Milestone
import com.fuelwise.app.core.MilestoneStatus
import com.fuelwise.app.core.NutritionEngine
import com.fuelwise.app.core.NutritionTargets
import com.fuelwise.app.core.Profile
import com.fuelwise.app.core.SampleData
import com.fuelwise.app.core.Source
import com.fuelwise.app.core.Trends
import com.fuelwise.app.data.HealthConnectSource
import com.fuelwise.app.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class Link { CHECKING, NOT_INSTALLED, UPDATE_REQUIRED, NEEDS_PERMISSION, CONNECTED }

data class UiState(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val data: AppData = AppData(),
    val link: Link = Link.CHECKING,
    val syncing: Boolean = false,
    val message: String? = null,
    val targets: NutritionTargets? = null,
    val meals: DayMeals? = null,
    val statuses: List<MilestoneStatus> = emptyList(),
    val habits: Habits? = null,
) {
    /** Whether a source delivered anything in the last two weeks. */
    fun seen(source: String): Boolean =
        Trends.window(data.snapshots, today, 14).any { source in it.sources }

    val snapshot get() = data.snapshots.firstOrNull { it.localDate == today }
    val plan get() = data.plans.firstOrNull { it.date == today.toString() }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val health = HealthConnectSource(app)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    init {
        viewModelScope.launch {
            val data = store.load()
            _state.update { derive(it.copy(loaded = true, data = data)) }
            refresh()
        }
    }

    private fun derive(s: UiState): UiState {
        val d = s.data
        val targets = NutritionEngine.targets(d.profile, d.goals, d.snapshots, s.today)
        fun stored(date: LocalDate) = d.plans.firstOrNull { it.date == date.toString() }
        // Rebuild the two previous days' menus so today's avoids repeating them.
        val recent = (2 downTo 1).map { s.today.minusDays(it.toLong()) }.map { date ->
            MealPlanner.plan(date, targets, d.goals, d.profile.diet, stored(date))
        }
        return s.copy(
            targets = targets,
            meals = MealPlanner.plan(s.today, targets, d.goals, d.profile.diet, stored(s.today), recent),
            statuses = d.milestones.map { InsightEngine.status(it, d.snapshots, d.plans, targets, s.today) },
            habits = InsightEngine.habits(d.snapshots, d.plans, s.today),
        )
    }

    private fun edit(change: (AppData) -> AppData) {
        _state.update { derive(it.copy(data = change(it.data))) }
        val data = _state.value.data
        viewModelScope.launch { store.save(data) }
    }

    /** Re-checks Health Connect and pulls new data. Safe to call on every resume. */
    fun refresh() {
        val s = _state.value
        if (!s.loaded || s.syncing) return
        val today = LocalDate.now()
        if (today != s.today) _state.update { derive(it.copy(today = today)) }
        when (health.availability()) {
            HealthConnectClient.SDK_UNAVAILABLE -> { _state.update { it.copy(link = Link.NOT_INSTALLED) }; return }
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                _state.update { it.copy(link = Link.UPDATE_REQUIRED) }; return
            }
        }
        viewModelScope.launch {
            val granted = runCatching { health.granted() }.getOrDefault(emptySet())
            if ((granted - HealthConnectSource.historyPermission).isEmpty()) {
                _state.update { it.copy(link = Link.NEEDS_PERMISSION) }
                return@launch
            }
            _state.update { it.copy(link = Link.CONNECTED) }
            if (!_state.value.data.sampleMode) sync(HealthConnectSource.historyPermission in granted)
        }
    }

    private suspend fun sync(hasHistory: Boolean) {
        _state.update { it.copy(syncing = true) }
        val today = _state.value.today
        val firstSync = _state.value.data.snapshots.isEmpty()
        // Health Connect only serves 30 days before the grant unless history access was given.
        val from = today.minusDays(if (!firstSync) 14 else if (hasHistory) 120 else 30)
        runCatching { health.read(from, today) }
            .onSuccess { fresh ->
                edit { d ->
                    val kept = d.snapshots.filter { it.localDate.isBefore(from) }
                    d.copy(snapshots = (kept + fresh).sortedBy { it.date }, lastSyncEpochMs = System.currentTimeMillis())
                }
                _state.update { it.copy(syncing = false, message = if (fresh.isEmpty()) NO_DATA else null) }
            }
            .onFailure { e -> _state.update { it.copy(syncing = false, message = "Sync failed: ${e.message ?: e.javaClass.simpleName}") } }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun setSampleMode(on: Boolean) {
        val today = _state.value.today
        edit { d ->
            if (on) d.copy(sampleMode = true, snapshots = SampleData.history(today), milestones = SampleData.milestones(today), plans = emptyList())
            else d.copy(sampleMode = false, snapshots = emptyList(), milestones = emptyList(), plans = emptyList())
        }
        if (!on) refresh()
    }

    fun setGoal(goal: Goal, level: Int) = edit { it.copy(goals = it.goals.with(goal, level)) }

    fun setProfile(profile: Profile) = edit { it.copy(profile = profile, profileConfirmed = true) }

    /** Starts a milestone from where the metric stands today; [target] is in stored (metric) units. */
    fun addMilestone(metric: Metric, target: Double, weeks: Int) {
        val s = _state.value
        val start = Trends.current(s.data.snapshots, metric, s.today) ?: target
        edit { d ->
            val m = Milestone(
                id = (d.milestones.maxOfOrNull { it.id } ?: 0) + 1,
                metric = metric, startValue = start, targetValue = target,
                startDate = s.today.toString(), targetDate = s.today.plusWeeks(weeks.toLong()).toString(),
            )
            d.copy(milestones = d.milestones + m)
        }
    }

    fun deleteMilestone(id: Long) = edit { d -> d.copy(milestones = d.milestones.filter { it.id != id }) }

    private fun editPlan(change: (DayPlan) -> DayPlan) {
        val date = _state.value.today.toString()
        edit { d ->
            val current = d.plans.firstOrNull { it.date == date } ?: DayPlan(date)
            // Old days are only needed for the two-week adherence figure.
            val keep = d.plans.filter { it.date != date }.sortedBy { it.date }.takeLast(60)
            d.copy(plans = keep + change(current))
        }
    }

    fun swap(slot: MealSlot) {
        val meals = _state.value.meals ?: return
        if (meals.find(slot) == null) return
        val next = MealPlanner.nextAlternative(slot, meals)
        editPlan { it.copy(chosen = it.chosen + (slot to next), eaten = it.eaten - slot, servings = it.servings - slot) }
    }

    fun toggleEaten(slot: MealSlot) {
        val meals = _state.value.meals ?: return
        val meal = meals.find(slot) ?: return
        editPlan { p ->
            if (slot in p.eaten) p.copy(eaten = p.eaten - slot, servings = p.servings - slot)
            // Freeze the recipe and portion on screen so later changes can't rewrite what was eaten.
            else p.copy(
                chosen = p.chosen + (slot to meal.recipe.id),
                servings = p.servings + (slot to meal.servings),
                eaten = p.eaten + slot,
            )
        }
    }

    /** Skipping hands the meal's calories and protein to the meals still open. */
    fun setSkipped(slot: MealSlot, skipped: Boolean) = editPlan { p ->
        if (skipped) p.copy(skipped = p.skipped + slot, eaten = p.eaten - slot, servings = p.servings - slot, custom = p.custom - slot)
        else p.copy(skipped = p.skipped - slot)
    }

    private fun nextFoodId(p: DayPlan) = ((p.custom.values + p.extras).maxOfOrNull { it.id } ?: 0) + 1

    /** Replaces the suggestion for [slot] with a meal the user wrote in. */
    fun logOwnMeal(slot: MealSlot, food: LoggedFood) = editPlan { p ->
        p.copy(
            custom = p.custom + (slot to food.copy(id = nextFoodId(p))),
            skipped = p.skipped - slot, eaten = p.eaten - slot, servings = p.servings - slot,
        )
    }

    fun clearOwnMeal(slot: MealSlot) = editPlan { it.copy(custom = it.custom - slot) }

    fun addExtra(food: LoggedFood) = editPlan { p -> p.copy(extras = p.extras + food.copy(id = nextFoodId(p))) }

    fun removeExtra(id: Long) = editPlan { p -> p.copy(extras = p.extras.filter { it.id != id }) }

    companion object {
        const val NO_DATA = "Health Connect is linked but has no data yet. Turn on Health Connect sharing " +
            "inside Garmin Connect and Hume Health, open each app once, then sync again."
        val sources = listOf(Source.GARMIN, Source.HUME)
    }
}
