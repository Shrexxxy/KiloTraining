package app.calorietraining

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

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
fun DiaryApp(mode: ThemeMode, onThemeChange: (ThemeMode) -> Unit) {
    var tab by rememberSaveable { mutableStateOf("Главная") }
    // Вкладки «История» больше нет: сохранённое значение с неё ведёт на Главную.
    if (tab !in setOf("Главная", "Питание", "Тренировки", "Профиль")) tab = "Главная"
    val training = tab == "Тренировки"
    var choosingWorkoutStart by rememberSaveable { mutableStateOf(false) }
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as android.app.Application
    val backup: BackupViewModel = viewModel { BackupViewModel(app) }
    val backupState by backup.uiState.collectAsStateWithLifecycle()
    var showingSettings by rememberSaveable { mutableStateOf(false) }
    var copying by rememberSaveable { mutableStateOf(false) }
    var appliedPhotoRevision by rememberSaveable(backupState.revision) { mutableIntStateOf(backupState.photoRevision) }
    if (copying) {
        DiaryBackground { BackupScreen(backup) { copying = false } }
        return
    }
    val settings = remember(app) { OnboardingSettings(app) }
    var onboardingRevision by rememberSaveable { mutableIntStateOf(0) }
    val revision = "${backupState.revision}-$onboardingRevision"
    val onboardingData = remember(revision) {
        FoodStore(app).use { it.onboardingData(LocalDate.now()) }
    }
    var questionnaire by rememberSaveable(backupState.revision) {
        mutableStateOf(!settings.skipped && onboardingData.profile == null && !onboardingData.hasGoals)
    }
    var questionnaireWeight by remember { mutableStateOf<Measurement?>(null) }
    if (questionnaire) {
        val formData = remember(revision) { FoodStore(app).use { it.onboardingData(LocalDate.now()) } }
        OnboardingScreen(
            formData.copy(measurement = questionnaireWeight ?: formData.measurement),
            save = { profile, measurement, goals ->
                FoodStore(app).use { it.saveOnboarding(profile, measurement, goals) }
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
    val food: FoodViewModel = viewModel(key = "food-$revision") { FoodViewModel(app) }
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
    val workout: WorkoutViewModel = viewModel(key = "workout-${backupState.revision}") { WorkoutViewModel(app) }
    val workoutState by workout.uiState.collectAsStateWithLifecycle()
    var showingDeficit by rememberSaveable { mutableStateOf(false) }
    val editing = when (tab) {
        "Тренировки" -> workoutState.draft != null
        "Питание" -> foodState.draft != null || foodState.scanning || foodState.recipes != null || foodState.addingMeal != null
        else -> showingDeficit
    }
    var refreshWeightGoal by rememberSaveable { mutableStateOf(false) }
    var requestedDay by rememberSaveable { mutableStateOf<String?>(null) }
    // Питание пропускает события во время загрузки, поэтому запрос ждёт, пока оно освободится.
    var requestedMeal by rememberSaveable { mutableStateOf<Meal?>(null) }
    fun selectTab(title: String) {
        requestedDay = null
        requestedMeal = null
        tab = title
    }
    LaunchedEffect(requestedDay, requestedMeal, tab, foodState.busy, refreshWeightGoal) {
        if (tab == "Питание" && !foodState.busy) {
            val day = requestedDay?.let(LocalDate::parse)
                ?: foodState.day.takeIf { refreshWeightGoal } ?: return@LaunchedEffect
            val meal = requestedMeal
            food.onEvent(if (meal == null) FoodEvent.Day(day) else FoodEvent.AddInMeal(meal, day))
            requestedMeal = null
            requestedDay = null
        }
    }
    if (showingSettings) {
        DiaryBackground {
            val model: ProfileViewModel = viewModel(key = "profile-" + revision) { ProfileViewModel(app) }
            SettingsScreen(model, mode, onThemeChange,
                onBackup = { copying = true }, onBack = { showingSettings = false },
                photoProgress = backupState.photoProgress)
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
                else if (tab == "Профиль") ProfileScreen(
                    viewModel(key = "profile-$revision") { ProfileViewModel(app) }, { showingSettings = true },
                    onboardingData.profile, onboardingData.measurement,
                    onRecalculate = { measurement ->
                        questionnaireWeight = measurement
                        questionnaire = true
                    }
                )
                else if (tab == "Главная") HomeScreen(app, workoutState, home = home,
                    showingDeficit = showingDeficit,
                    openDeficit = { showingDeficit = true },
                    closeDeficit = { showingDeficit = false },
                    onWeightGoalApplied = { refreshWeightGoal = true },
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
                else FoodContent(foodState, food::onEvent)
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

@Composable
fun ScannerScreen(state: FoodUiState, onEvent: (FoodEvent)->Unit) {
    var digits by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val code = result.contents
        if(code != null && validBarcode(code)) onEvent(FoodEvent.Barcode(code))
        else message = if(code == null) "Сканирование закрыто. Можно ввести цифры вручную." else "Нужен товарный штрихкод с упаковки."
    }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { padding ->
        Column(Modifier.padding(padding).imePadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)) {
            ScreenHeader("Штрихкод продукта", onBack = { onEvent(FoodEvent.Close) })
            GlassButton({
                launcher.launch(ScanOptions().setDesiredBarcodeFormats(listOf("EAN_8","EAN_13","UPC_A","UPC_E","ITF"))
                    .setBeepEnabled(false).setOrientationLocked(true).setPrompt("Наведите камеру на штрихкод"))
            }, LocalDiaryAccents.current.kcal, Modifier.fillMaxWidth(), style = GlassButtonStyle.Liquid) { Text("Открыть камеру") }
            DiaryTextField(digits,{ digits=it },Modifier.fillMaxWidth(),singleLine=true,label={Text("Цифры штрихкода")},
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled=validBarcode(digits),onClick={ onEvent(FoodEvent.Barcode(digits)) }) { Text("Найти продукт") }
            if(state.busy) Text("Ищем продукт…")
            if(message.isNotBlank()) Text(message)
            state.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            Text("Каталог: Open Food Facts · ODbL",style=MaterialTheme.typography.bodySmall)
        }
    }
}
