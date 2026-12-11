package app.calorietraining

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.Dispatchers
import java.time.Clock
import java.time.LocalDate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

private val NavigationFadeHeight = 24.dp

private fun Modifier.navigationContentFade(navigationHeight: () -> Int): Modifier =
    // Маска открывает фон текущей вкладки вместе с его градиентом.
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val height = navigationHeight()
        if (height == 0 || size.height == 0f) return@drawWithCache onDrawWithContent { drawContent() }

        val panelTop = (size.height - height).coerceAtLeast(0f)
        val fadeStart = panelTop - NavigationFadeHeight.toPx()
        val fade = Brush.verticalGradient(
            listOf(Color.Transparent, Color.Black), startY = fadeStart, endY = panelTop,
        )
        onDrawWithContent {
            drawContent()
            val top = fadeStart.coerceAtLeast(0f)
            drawRect(fade, Offset(0f, top), Size(size.width, size.height - top), blendMode = BlendMode.DstOut)
        }
    }

/** Показывает разделы дневника и открывает настройки из профиля. */
@Composable
fun DiaryApp(mode: ThemeMode, onThemeChange: (ThemeMode) -> Unit) =
    DiaryApp(mode, remember { Clock.systemDefaultZone() }, onThemeChange)

@Composable
internal fun DiaryApp(mode: ThemeMode, clock: Clock, onThemeChange: (ThemeMode) -> Unit) {
    var tab by rememberSaveable { mutableStateOf("Главная") }
    // Вкладки «История» больше нет: сохранённое значение с неё ведёт на Главную.
    if (tab !in setOf("Главная", "Питание", "Тренировки", "Профиль")) tab = "Главная"
    val training = tab == "Тренировки"
    var choosingWorkoutStart by rememberSaveable { mutableStateOf(false) }
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as android.app.Application
    val backup: BackupViewModel = viewModel { BackupViewModel(app) }
    val backupState by backup.uiState.collectAsStateWithLifecycle()
    var showingSettings by rememberSaveable { mutableStateOf(false) }
    var showingDeficitHistory by rememberSaveable { mutableStateOf(false) }
    var profileSection by rememberSaveable { mutableStateOf<ProfileSection?>(null) }
    val profilePages = rememberSaveableStateHolder()
    var copying by rememberSaveable { mutableStateOf(false) }
    var appliedPhotoRevision by rememberSaveable(backupState.revision) { mutableIntStateOf(backupState.photoRevision) }
    if (copying) {
        DiaryBackground { BackupScreen(backup, { copying = false }, clock) }
        return
    }
    val settings = remember(app) { OnboardingSettings(app) }
    var onboardingRevision by rememberSaveable { mutableIntStateOf(0) }
    val revision = "${backupState.revision}-$onboardingRevision"
    val onboardingData = remember(revision) {
        FoodStore(app, clock = clock).use { it.onboardingData(LocalDate.now(clock)) }
    }
    var questionnaire by rememberSaveable(backupState.revision) {
        mutableStateOf(!settings.skipped && onboardingData.profile == null && !onboardingData.hasGoals)
    }
    var questionnaireWeight by remember { mutableStateOf<Measurement?>(null) }
    if (questionnaire) {
        val formData = remember(revision) { FoodStore(app, clock = clock).use { it.onboardingData(LocalDate.now(clock)) } }
        OnboardingScreen(
            formData.copy(measurement = questionnaireWeight ?: formData.measurement), LocalDate.now(clock),
            save = { profile, measurement, goals ->
                FoodStore(app, clock = clock).use { it.saveOnboarding(profile, measurement, goals) }
            },
            onSaved = {
                onboardingRevision++
                questionnaire = false
                tab = "Главная"
            },
            onBack = { questionnaire = false },
            onSkip = {
                settings.skipped = true
                questionnaire = false
            },
        )
        return
    }
    val food: FoodViewModel = viewModel(key = "food-$revision") {
        FoodViewModel(app, Dispatchers.IO, ProductServerSettings::client, clock, ::searchCatalog)
    }
    val foodState by food.uiState.collectAsStateWithLifecycle()
    val canRefreshPhotos = foodState.loaded && !foodState.busy && foodState.draft == null &&
        !foodState.scanning && !foodState.managingProducts && foodState.recipes == null &&
        foodState.addingMeal == null && !foodState.venueTab
    if (canRefreshPhotos && appliedPhotoRevision != backupState.photoRevision) {
        LaunchedEffect(food, backupState.photoRevision) {
            appliedPhotoRevision = backupState.photoRevision
            food.onEvent(FoodEvent.Day(foodState.day))
        }
    }
    val workout: WorkoutViewModel = viewModel(key = "workout-${backupState.revision}") { WorkoutViewModel(app, clock) }
    val workoutState by workout.uiState.collectAsStateWithLifecycle()
    val editing = when (tab) {
        "Тренировки" -> workoutState.draft != null
        "Питание" -> foodState.draft != null || foodState.scanning || foodState.recipes != null || foodState.addingMeal != null
        "Профиль" -> profileSection != null
        else -> false
    }
    var refreshWeightGoal by rememberSaveable { mutableStateOf(false) }
    var requestedDay by rememberSaveable { mutableStateOf<String?>(null) }
    // Питание пропускает события во время загрузки, поэтому запрос ждёт, пока оно освободится.
    var requestedMeal by rememberSaveable { mutableStateOf<Meal?>(null) }
    var profileAnchor by rememberSaveable { mutableStateOf<ProfileAnchor?>(null) }
    var profileWeeksBack by rememberSaveable { mutableIntStateOf(0) }
    fun selectTab(title: String) {
        profileAnchor = null
        profileSection = null
        requestedDay = null
        requestedMeal = null
        tab = title
    }
    LaunchedEffect(requestedDay, requestedMeal, tab, foodState.busy, foodState.day, refreshWeightGoal) {
        if (tab == "Питание" && !foodState.busy) {
            val day = requestedDay?.let(LocalDate::parse) ?: foodState.day.takeIf { refreshWeightGoal }
                ?: return@LaunchedEffect
            val meal = requestedMeal
            if (meal == null && day != foodState.day) {
                refreshWeightGoal = false
                food.openDay(day)
                return@LaunchedEffect
            }
            if (meal != null) food.onEvent(FoodEvent.AddInMeal(meal, day))
            else if (refreshWeightGoal) food.onEvent(FoodEvent.Day(day))
            refreshWeightGoal = false
            requestedMeal = null
            requestedDay = null
        }
    }
    if (showingSettings) {
        DiaryBackground {
            val model: ProfileViewModel = viewModel(key = "profile-" + revision) { ProfileViewModel(app, clock) }
            SettingsScreen(model, mode, onThemeChange,
                onBackup = { copying = true }, onBack = { showingSettings = false },
                photoProgress = backupState.photoProgress)
        }
        return
    }
    if (showingDeficitHistory) {
        DiaryBackground(profile = true) {
            DeficitHistoryScreen(app, LocalDate.now(clock)) { showingDeficitHistory = false }
        }
        return
    }
    val home = remember(app, revision) { HomeData() }
    val navScheme = navigationScheme(tab)
    var navigationHeight by remember { mutableIntStateOf(0) }
    val backdrop = if (editing) null else rememberFrostedBackdrop()
    DiaryBackground(
        training, food = tab == "Питание", home = tab == "Главная", profile = tab == "Профиль",
        backdrop = backdrop,
        overlay = {
            if (!editing) {
                DiaryNavigationBar(
                    tab, workoutState, navScheme,
                    Modifier.align(Alignment.BottomCenter).onSizeChanged { navigationHeight = it.height },
                    backdrop,
                ) { title ->
                    val again = tab == title && title == "Тренировки"
                    selectTab(title)
                    if (again) workout.event(WorkoutEvent.BackToList)
                }
            }
        },
    ) {
        Box(if (!editing && backdrop == null) Modifier.navigationContentFade { navigationHeight } else Modifier) {
            CompositionLocalProvider(LocalDiaryNavigationClearance provides if (editing) 0.dp else DiaryNavigationClearance) {
                if (training) {
                    LaunchedEffect(workout) {
                        if (workout.uiState.value.draft == null) workout.event(WorkoutEvent.Refresh)
                    }
                    WorkoutContent(workoutState, workout::event)
                }
                else if (tab == "Профиль") profilePages.SaveableStateProvider("profile") {
                    ProfileScreen(
                        viewModel(key = "profile-$revision") { ProfileViewModel(app, clock) }, { showingSettings = true },
                        onOpenDeficitHistory = { showingDeficitHistory = true },
                        personalData = onboardingData.profile, lastMeasurement = onboardingData.measurement,
                        anchor = profileAnchor, anchorWeeksBack = profileWeeksBack, onAnchorReached = { profileAnchor = null },
                        onRecalculate = { measurement ->
                            questionnaireWeight = measurement
                            questionnaire = true
                        },
                        section = profileSection,
                        onSectionChange = {
                            profileAnchor = null
                            profileSection = it
                        },
                    )
                }
                else if (tab == "Главная") HomeScreen(app, workoutState, home = home,
                    onWeightGoalApplied = { refreshWeightGoal = true },
                    openProfile = { anchor, weeksBack ->
                        selectTab("Профиль")
                        profileAnchor = anchor
                        profileSection = anchor.section
                        profileWeeksBack = weeksBack
                    },
                    openNutrition = { day ->
                        selectTab("Питание")
                        requestedDay = day.toString()
                    },
                    addFood = { day, meal ->
                        selectTab("Питание")
                        requestedDay = day.toString()
                        requestedMeal = meal
                    },
                    openWorkout = { active ->
                        if (active == null) choosingWorkoutStart = true
                        else {
                            selectTab("Тренировки")
                            workout.event(WorkoutEvent.Open(active.id))
                        }
                    },
                )
                else {
                    val targetDay = requestedDay?.takeIf { requestedMeal == null }?.let(LocalDate::parse)
                    val visibleFood = if (targetDay != null && targetDay != foodState.day) {
                        FoodUiState(day = targetDay, today = foodState.today, busy = true, openingDay = true)
                    } else foodState
                    FoodContent(visibleFood, food::onEvent, onDaySwipe = food::swipeDay)
                }
            }
        }
    }
    if (choosingWorkoutStart) TrainingPalette {
        WorkoutStartSheet(workoutState, onClose = { choosingWorkoutStart = false }, onStart = {
            choosingWorkoutStart = false
            workout.event(it)
            selectTab("Тренировки")
        })
    }
}
