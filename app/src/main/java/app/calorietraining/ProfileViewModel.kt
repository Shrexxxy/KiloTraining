package app.calorietraining

import android.app.Application
import android.database.SQLException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

internal data class ProfileState(
    val period: ProfilePeriod = ProfilePeriod.DAYS_30,
    val offset: Int = 0,
    val calendar: ProfileCalendarStats? = null,
    val draft: Measurement? = null,
    val fatOnly: Boolean = false,
    val original: Measurement? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val weeklyMuscles: MuscleLoad? = null,
) {
    val stats get() = calendar?.stats
}

sealed interface ProfileEvent {
    data class Period(val value: ProfilePeriod) : ProfileEvent
    data class Move(val direction: Int) : ProfileEvent
    data object Retry : ProfileEvent
    data class Open(val day: LocalDate) : ProfileEvent
    data class OpenFat(val day: LocalDate) : ProfileEvent
    data class Edit(val value: Measurement) : ProfileEvent
    data object Close : ProfileEvent
    data object Save : ProfileEvent
    data object Delete : ProfileEvent
}

internal data class ProductServerState(
    val address: String,
    val key: String,
    val status: String? = null,
    val pending: Int? = null,
    val lastSent: Instant? = null,
    val busy: Boolean = false,
    val unsuitable: Int = 0
)

class ProfileViewModel internal constructor(
    application: Application,
    serverFactory: (String, String) -> ProductServer,
    private val clock: Clock = Clock.systemDefaultZone(),
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, ::HttpProductServer)

    internal constructor(application: Application, clock: Clock) : this(application, ::HttpProductServer, clock)

    internal fun today(): LocalDate = LocalDate.now(clock)

    internal suspend fun openWeek(weeksBack: Int) {
        uiState.first { !it.busy }
        refresh(ProfilePeriod.WEEK, weeksBack)
    }

    private val settings = ProductServerSettings(application, serverFactory)
    private val serverState = MutableStateFlow(ProductServerState(settings.address, settings.key, lastSent = settings.lastSent))
    internal val productServerState = serverState.asStateFlow()

    init {
        viewModelScope.launch {
            ProductServerSettings.changes.collect {
                val pending = withContext(Dispatchers.IO) {
                    try {
                        FoodStore(application).use { it.pendingSyncCount() }
                    } catch (_: SQLException) {
                        null
                    }
                }
                serverState.update { it.copy(pending = pending, lastSent = settings.lastSent) }
            }
        }
    }

    internal fun changeServerAddress(value: String) {
        settings.setAddress(value)
        serverState.update { it.copy(address = value, status = null, unsuitable = 0) }
    }

    internal fun changeServerKey(value: String) {
        settings.setKey(value)
        serverState.update { it.copy(key = value, status = null, unsuitable = 0) }
    }

    internal fun checkProductServer() = serverAction {
        val status = try {
            val client = checkNotNull(settings.client())
            if (client.health()) {
                client.search("те", limit = 1)
                "Связь есть"
            } else "Сервер не отвечает"
        } catch (error: ProductServerException) {
            error.failure.connectionStatus()
        }
        serverState.update { it.copy(status = status) }
    }

    internal fun sendProducts() = serverAction {
        val report = settings.send() ?: return@serverAction
        serverState.update {
            it.copy(status = report.failure?.connectionStatus() ?: if (report.sent > 0) "Связь есть" else it.status,
                lastSent = settings.lastSent, unsuitable = report.unsuitable)
        }
    }

    private fun serverAction(action: suspend () -> Unit) {
        if (serverState.value.busy || serverState.value.address.isBlank()) return
        serverState.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                action()
            } finally {
                serverState.update { it.copy(busy = false) }
            }
        }
    }

    private fun ServerFailure.connectionStatus() =
        if (this == ServerFailure.UNAUTHORIZED) "Неверный ключ" else "Сервер не отвечает"

    private val state = MutableStateFlow(ProfileState())
    internal val uiState = state.asStateFlow()

    fun event(event: ProfileEvent) {
        val s = state.value
        if (s.busy) return
        when (event) {
            is ProfileEvent.Period -> if (event.value != s.period) refresh(event.value, 0) else Unit
            is ProfileEvent.Move -> when (event.direction) {
                1 -> if (s.calendar?.canGoBack == true) refresh(s.period, s.offset + 1) else Unit
                -1 -> if (s.offset > 0) refresh(s.period, s.offset - 1) else Unit
                else -> Unit
            }
            ProfileEvent.Retry -> refresh()
            is ProfileEvent.Open -> {
                val saved = s.stats?.measurements?.find { it.day == event.day } ?: Measurement(event.day)
                state.value = s.copy(draft = saved, original = saved, fatOnly = false, error = null)
            }
            is ProfileEvent.OpenFat -> {
                val saved = s.stats?.measurements?.find { it.day == event.day }
                state.value = s.copy(draft = Measurement(event.day, fat = saved?.fat.orEmpty()),
                    original = Measurement(event.day, fat = saved?.fat.orEmpty()), fatOnly = true, error = null)
            }
            is ProfileEvent.Edit -> state.value = s.copy(draft = event.value)
            ProfileEvent.Close -> state.value = s.copy(draft = null, original = null, fatOnly = false, error = null)
            ProfileEvent.Save -> s.draft?.takeIf { it.valid }?.let { draft ->
                refresh { if (s.fatOnly) saveFat(draft.day, draft.fat) else saveEdited(draft, s.original) }
            }
            ProfileEvent.Delete -> s.draft?.let { record -> refresh {
                writableDatabase.delete("measurement","day=?",arrayOf(record.day.toString()))
            } }
        }
    }

    fun refresh() = refresh(state.value.period, state.value.offset)

    private fun refresh(
        period: ProfilePeriod = state.value.period,
        offset: Int = state.value.offset,
        change: (FoodStore.() -> Unit)? = null,
    ) {
        if (state.value.busy) return
        state.value = state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                state.value = withContext(Dispatchers.IO) {
                    FoodStore(getApplication()).use { store ->
                        fun readProfile(): ProfileState {
                            val today = today()
                            val calendar = store.profileStats(period, offset, today)
                            val workouts = store.workouts(today.minusDays(MUSCLE_LOAD_DAYS - 1), today)
                            val custom = store.customMuscles()
                            val load = muscleLoad(workouts, today) { name ->
                                photoForExercise(name)?.technique ?: custom[name.searchKey()]
                            }
                            return ProfileState(period = period, offset = offset, calendar = calendar, weeklyMuscles = load)
                        }

                        if (change == null) return@use readProfile()
                        val db = store.writableDatabase
                        db.beginTransaction()
                        try {
                            store.change()
                            readProfile().also { db.setTransactionSuccessful() }
                        } finally { db.endTransaction() }
                    }
                }
            } catch (e: SQLException) {
                state.value = state.value.copy(busy = false, error = "Не удалось прочитать или сохранить данные профиля.")
            }
        }
    }
}
