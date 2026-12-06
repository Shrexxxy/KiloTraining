package app.calorietraining

import android.app.Application
import android.database.SQLException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Clock

/** Состояние карточек одной идущей тренировки. Живёт в модели экрана до завершения тренировки. */
data class ActiveWorkoutExercises(
    val pinned: Set<String> = emptySet(),
    val expanded: Map<String, Boolean> = emptyMap(),
    val planned: Set<String> = emptySet(),
    val lastRecordedGroup: String? = null,
)

data class WorkoutState(val day:LocalDate=LocalDate.now(), val list:List<Workout> = emptyList(),
    val session:Long?=null, val draft:SetDraft?=null, val busy:Boolean=false,val error:String?=null,
    val previous: PreviousExercise? = null, val templates: List<WorkoutTemplate> = emptyList(),
    val opened: Long? = null, val editing: Long? = null, val clock: Clock = Clock.systemDefaultZone(),
    val editingToComplete: Boolean = false, val history: WorkoutHistory? = null,
    val activeExercises: ActiveWorkoutExercises = ActiveWorkoutExercises(),
) {
    val activeWorkout get() = list.firstOrNull { it.active }

    /** Подходы завершённой тренировки вне режима правки только читаются. */
    internal fun isLocked(session: Long) =
        list.firstOrNull { it.id == session }?.let { it.completed && editing != it.id } == true
}
sealed interface WorkoutEvent {
    data class Edit(val session: Long, val draft: SetDraft, val toComplete: Boolean = false) : WorkoutEvent
    data class Remove(val session:Long):WorkoutEvent
    data class Duration(val session: Long, val minutes: Int?) : WorkoutEvent
    data class Rename(val session: Long, val title: String) : WorkoutEvent
    data class Move(val session: Long, val date: LocalDate) : WorkoutEvent
    data class StartTemplate(val id: Long) : WorkoutEvent
    data class DeleteTemplate(val id: Long) : WorkoutEvent
    data class RenameTemplate(val id: Long, val title: String) : WorkoutEvent
    data class ReplaceTemplate(val id: Long, val session: Long) : WorkoutEvent
    data class SaveTemplate(val session: Long, val title: String) : WorkoutEvent
    data class Repeat(val session: Long, val date: LocalDate) : WorkoutEvent
    data object StartLive : WorkoutEvent
    data class Record(val start: LocalDateTime) : WorkoutEvent
    data class Open(val id: Long) : WorkoutEvent
    data object BackToList : WorkoutEvent
    data class StartEdit(val id: Long) : WorkoutEvent
    data object StopEdit : WorkoutEvent
    data object Refresh : WorkoutEvent
    data class Finish(val id: Long) : WorkoutEvent
    data class SetExerciseExpanded(val session: Long, val group: String, val expanded: Boolean) : WorkoutEvent
    data class ToggleExercisePin(val session: Long, val group: String) : WorkoutEvent
    data class ChangeStart(val id: Long, val start: LocalDateTime) : WorkoutEvent
    data object Close:WorkoutEvent
    data class Save(val planned: Boolean = false) : WorkoutEvent
    data class Complete(val session: Long, val setId: Long) : WorkoutEvent
    data object DeleteSet : WorkoutEvent
}

class WorkoutViewModel(
    app: Application,
    private val clock: Clock = Clock.systemDefaultZone(),
    /** Подмена выборки прошлых подходов; по умолчанию читает базу. */
    private val historyLoader: (suspend (LocalDate, Long, List<String>) -> Map<String, PreviousExercise>)? = null,
) : AndroidViewModel(app) {
    private val state = MutableStateFlow(WorkoutState(day = LocalDate.now(clock), clock = clock))
    val uiState=state.asStateFlow()
    private var historyLookup: Job? = null
    private var screenHistory: Job? = null
    private var navigationDuringUpdate: WorkoutEvent? = null
    init { update(state.value.day) }
    fun event(event:WorkoutEvent) {
        val s=state.value
        if (event is WorkoutEvent.Open || event == WorkoutEvent.BackToList) {
            val opened = (event as? WorkoutEvent.Open)?.id
            val editing = opened?.takeIf { id -> s.list.any { it.id == id && !it.completed } }
            if (s.busy) navigationDuringUpdate = event
            state.value = s.copy(opened = opened, editing = editing, draft = null, session = null, editingToComplete = false)
            if (!s.busy && event == WorkoutEvent.BackToList) update(s.day) else loadHistory()
            return
        }
        if (event is WorkoutEvent.StartEdit) {
            if (s.opened == event.id) {
                if (s.busy) navigationDuringUpdate = event
                state.value = s.copy(editing = event.id)
            }
            return
        }
        if (event == WorkoutEvent.StopEdit) {
            if (s.busy) navigationDuringUpdate = event
            state.value = s.copy(editing = null, draft = null, session = null, error = null, editingToComplete = false)
            return
        }
        if(s.busy) return
        val target = when (event) {
            is WorkoutEvent.Edit -> event.session
            is WorkoutEvent.Complete -> event.session
            is WorkoutEvent.Save, WorkoutEvent.DeleteSet -> s.session
            else -> null
        }
        if (target != null && s.isLocked(target)) return
        when(event) {
            is WorkoutEvent.StartTemplate -> update(s.day, openCreated = true) { startTemplate(event.id, LocalDateTime.now(clock)) }
            is WorkoutEvent.DeleteTemplate -> update(s.day) { deleteTemplate(event.id) }
            is WorkoutEvent.RenameTemplate -> if (event.title.isNotBlank()) update(s.day) { renameTemplate(event.id, event.title) }
            is WorkoutEvent.ReplaceTemplate -> update(s.day) { replaceTemplate(event.id, event.session) }
            is WorkoutEvent.SaveTemplate -> if (event.title.isNotBlank()) update(s.day) { saveTemplate(event.session, event.title) }
            is WorkoutEvent.Repeat -> s.list.find { it.id == event.session && it.sets.any { set -> !set.planned } }?.let { source ->
                update(event.date, openCreated = true) { repeatWorkout(source, event.date) }
            }
            is WorkoutEvent.Move -> if (s.list.any { it.id == event.session && it.day != event.date }) {
                update(event.date) { moveWorkout(event.session, event.date) }
            }
            is WorkoutEvent.Duration -> if (event.minutes == null || event.minutes in workoutMinutesRange) update(s.day) {
                setDuration(event.session, event.minutes)
            }
            is WorkoutEvent.Rename -> update(s.day) {
                writableDatabase.execSQL("UPDATE workout SET title=? WHERE id=?",
                    arrayOf<Any>(event.title.trim(), event.session))
            }
            WorkoutEvent.StartLive -> update(s.day, openCreated = true) { newWorkout(LocalDateTime.now(clock), live = true) }
            is WorkoutEvent.Record -> update(event.start.toLocalDate(), openCreated = true) { newWorkout(event.start, live = false) }
            is WorkoutEvent.Open, WorkoutEvent.BackToList -> Unit
            is WorkoutEvent.StartEdit, WorkoutEvent.StopEdit -> Unit
            WorkoutEvent.Refresh -> update(s.day)
            is WorkoutEvent.Finish -> update(s.day, resetEditing = true) { finishWorkout(event.id) }
            is WorkoutEvent.SetExerciseExpanded -> if (s.activeWorkout?.id == event.session) {
                val cards = s.activeExercises
                state.value = s.copy(activeExercises = cards.copy(expanded = cards.expanded + (event.group to event.expanded)))
            }
            is WorkoutEvent.ToggleExercisePin -> if (s.activeWorkout?.id == event.session) {
                val cards = s.activeExercises
                val group = event.group
                state.value = s.copy(activeExercises = if (group in cards.pinned) {
                    cards.copy(pinned = cards.pinned - group)
                } else {
                    cards.copy(pinned = cards.pinned + group, expanded = cards.expanded + (group to true))
                })
            }
            is WorkoutEvent.ChangeStart -> update(event.start.toLocalDate()) { changeWorkoutStart(event.id, event.start) }
            is WorkoutEvent.Edit -> {
                val changed = s.session != event.session || s.draft?.exercise != event.draft.exercise || s.draft.id != event.draft.id
                state.value = s.copy(session = event.session, draft = event.draft, error = null, editingToComplete = event.toComplete,
                    previous = if (changed) null else s.previous)
                if (changed) loadPrevious(s.list.firstOrNull { it.id == event.session }?.day ?: s.day,
                    event.session, event.draft)
            }
            WorkoutEvent.Close -> state.value = s.copy(draft = null, error = null, editingToComplete = false)
            WorkoutEvent.DeleteSet -> {
                val id = s.draft?.id
                if (s.session != null && id != null) update(s.day) {
                    writableDatabase.delete("lifting", "session=? AND id=?", arrayOf(s.session.toString(), id.toString()))
                }
            }
            is WorkoutEvent.Save -> if(s.session!=null && s.draft?.valid == true) update(s.day) {
                saveSet(s.session, s.draft, planned = event.planned)
            }
            is WorkoutEvent.Complete -> update(s.day) { completeSet(event.session, event.setId) }
            is WorkoutEvent.Remove -> update(s.day) {
                val args=arrayOf(event.session.toString())
                writableDatabase.delete("lifting","session=?",args)
                writableDatabase.delete("workout","id=?",args)
            }
        }
    }
    /** Одна выборка на состояние экрана: все упражнения открытой тренировки сразу, вне главного потока. */
    private fun loadHistory() {
        screenHistory?.cancel()
        val s = state.value
        val workout = s.list.firstOrNull { it.id == s.opened } ?: return
        val names = workout.exerciseNames()
        val session = workout.id
        val day = workout.day
        screenHistory = viewModelScope.launch {
            val found = try {
                historyLoader?.invoke(day, session, names) ?: withContext(Dispatchers.IO) {
                    FoodStore(getApplication(), clock = clock).use { store ->
                        names.mapNotNull { name -> store.previousExercise(day, session, name)?.let { name to it } }.toMap()
                    }
                }
            } catch (_: SQLException) { return@launch }
            val current = state.value
            val actual = current.list.firstOrNull { it.id == current.opened }
            if (actual != null && actual.id == session && actual.day == day && actual.exerciseNames() == names) {
                state.value = current.copy(history = WorkoutHistory(session, day, found))
            }
        }
    }

    private fun Workout.exerciseNames() = sets.map { it.exercise.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun loadPrevious(day: LocalDate, session: Long, draft: SetDraft) {
        historyLookup?.cancel()
        if ((!draft.planned && draft.id != null) || draft.exercise.isBlank()) return
        historyLookup = viewModelScope.launch {
            val previous = try {
                withContext(Dispatchers.IO) {
                    FoodStore(getApplication(), clock = clock).use { it.previousExercise(day, session, draft.exercise.trim()) }
                }
            } catch (e: SQLException) { null }
            val current = state.value
            if (current.session == session && current.draft?.exercise == draft.exercise && current.draft.id == draft.id) {
                state.value = current.copy(previous = previous)
            }
        }
    }
    private fun update(
        day: LocalDate,
        openCreated: Boolean = false,
        resetEditing: Boolean = false,
        change: (FoodStore.() -> Any?)? = null,
    ) {
        val opened = state.value.opened
        val editing = state.value.editing
        navigationDuringUpdate = null
        state.value=state.value.copy(busy=true,error=null)
        viewModelScope.launch {
            try {
                val rows=withContext(Dispatchers.IO) {
                    FoodStore(getApplication(), clock = clock).use { store ->
                        val db=store.writableDatabase
                        db.beginTransaction()
                        try {
                            store.finishInactiveWorkouts()
                            val created = change?.invoke(store)
                            val list = store.workouts()
                            val selected = if (openCreated) created as Long else opened
                            val keepEditing = if (openCreated) selected else editing.takeUnless { resetEditing }
                            WorkoutState(day = day, list = list, templates = store.templates(),
                                opened = selected, editing = keepEditing, clock = clock)
                                .also { db.setTransactionSuccessful() }
                        } finally { db.endTransaction() }
                    }
                }
                val navigation = navigationDuringUpdate
                val current = state.value
                val selected = if (navigation == null) rows.opened else current.opened
                val workout = rows.list.firstOrNull { it.id == selected }
                val editing = when (navigation) {
                    null -> rows.editing
                    is WorkoutEvent.Open -> workout?.takeUnless { it.completed }?.id
                    else -> current.editing
                }
                val previousWorkout = current.list.firstOrNull { it.id == selected }
                val history = current.history?.takeIf { previousWorkout?.exerciseNames() == workout?.exerciseNames() }
                state.value = rows.copy(opened = workout?.id,
                    editing = editing?.takeIf { it == workout?.id }, history = history,
                    activeExercises = updatedActiveExercises(current, rows.activeWorkout))
                loadHistory()
            } catch(e:SQLException) {state.value=state.value.copy(busy=false,error="Не удалось открыть или сохранить тренировку")}
        }
    }

    private fun updatedActiveExercises(before: WorkoutState, after: Workout?): ActiveWorkoutExercises {
        if (after == null) return ActiveWorkoutExercises()
        val planned = after.sets.filter { it.planned }.map { it.group }.toSet()
        val previous = before.activeWorkout
        if (previous?.id != after.id) return ActiveWorkoutExercises(planned = planned)
        val ui = before.activeExercises
        val completed = previous.sets.filterNot { it.planned }.map { it.id }.toSet()
        val recorded = after.sets.filterNot { it.planned || it.id in completed }.inExecutionOrder().lastOrNull()
        val oldGroup = previous.lastRecordedSet(ui.lastRecordedGroup)?.group
        val changedExercise = recorded != null && after.exerciseCards().none { sets ->
            sets.any { it.group == oldGroup } && sets.any { it.group == recorded.group }
        }
        return ui.copy(
            planned = ui.planned + planned,
            lastRecordedGroup = recorded?.group ?: ui.lastRecordedGroup,
            expanded = if (changedExercise) ui.expanded.filterKeys { it in ui.pinned } else ui.expanded,
        )
    }
}
