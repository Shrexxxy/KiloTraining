package app.calorietraining

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun WithKiloKitGallery(content: @Composable (openGallery: (() -> Unit)?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (open) KiloKitGallery { open = false }
    else content { open = true }
}

internal enum class KiloKitSection(val title: String) {
    Palette("Палитра"),
    Typography("Типографика"),
    Cards("Карточки"),
    Buttons("Кнопки"),
    Fields("Поля"),
    Chips("Чипы"),
    Switch("Переключатель"),
    Header("Шапка"),
    Menu("Меню"),
    Backgrounds("Фоны"),
    Calendars("Календари"),
}

@Composable
private fun KiloKitGallery(onBack: () -> Unit) {
    Scaffold(containerColor = Color.Transparent) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp)) {
            ScreenHeader("Витрина элементов", onBack = onBack)
            LazyColumn(
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                items(KiloKitSection.entries, key = { it.name }) { KiloKitSectionContent(it) }
            }
        }
    }
}

@Composable
internal fun KiloKitSectionContent(section: KiloKitSection) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(section.title, style = MaterialTheme.typography.titleLarge)
        when (section) {
            KiloKitSection.Palette -> GalleryPalette()
            KiloKitSection.Typography -> GalleryTypography()
            KiloKitSection.Cards -> GalleryCards()
            KiloKitSection.Buttons -> GalleryButtons()
            KiloKitSection.Fields -> GalleryFields()
            KiloKitSection.Chips -> GalleryChips()
            KiloKitSection.Switch -> GallerySwitch()
            KiloKitSection.Header -> ScreenHeader("Дневник", onBack = {}, subtitle = "Сегодня", handleSystemBack = false)
            KiloKitSection.Menu -> GalleryMenu()
            KiloKitSection.Backgrounds -> GalleryBackgrounds()
            KiloKitSection.Calendars -> GalleryCalendars()
        }
    }
}

@Composable
private fun GalleryPalette() {
    val colors = MaterialTheme.colorScheme
    val accents = LocalDiaryAccents.current
    val nutrients = LocalNutrientColors.current
    val workout = diaryAccents(LocalDiaryDark.current, training = true).workout
    ColorSwatches("Тема", listOf(
        "Фон" to colors.background, "Поверхность" to colors.surfaceContainer, "Текст" to colors.onSurface,
        "Вторичный текст" to colors.onSurfaceVariant, "Граница" to colors.outline, "Ошибка" to colors.error,
        "Основной" to colors.primary, "Вторичный" to colors.secondary, "Третичный" to colors.tertiary,
    ))
    ColorSwatches("Акценты разделов", listOf("Главная" to accents.kcal, "Питание" to accents.kcal,
        "Тренировки" to workout, "Профиль" to accents.workout))
    ColorSwatches("КБЖУ", listOf(
        "Калории" to nutrients.kcal, "Белки" to nutrients.protein,
        "Жиры" to nutrients.fat, "Углеводы" to nutrients.carbs,
    ))
}

@Composable
private fun ColorSwatches(title: String, colors: List<Pair<String, Color>>) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    for (row in colors.chunked(3)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, color) in row) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val shape = MaterialTheme.shapes.small
                    Box(Modifier.fillMaxWidth().height(24.dp).background(color, shape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape))
                    Text(label, style = MaterialTheme.typography.labelMedium)
                    Text("#%06X".format(color.toArgb() and 0xFFFFFF), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun GalleryTypography() {
    val styles = MaterialTheme.typography
    val samples = listOf(
        "displayLarge" to styles.displayLarge, "displayMedium" to styles.displayMedium,
        "displaySmall" to styles.displaySmall, "headlineLarge" to styles.headlineLarge,
        "headlineMedium" to styles.headlineMedium, "headlineSmall" to styles.headlineSmall,
        "titleLarge" to styles.titleLarge, "titleMedium" to styles.titleMedium, "titleSmall" to styles.titleSmall,
        "bodyLarge" to styles.bodyLarge, "bodyMedium" to styles.bodyMedium, "bodySmall" to styles.bodySmall,
        "labelLarge" to styles.labelLarge, "labelMedium" to styles.labelMedium, "labelSmall" to styles.labelSmall,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((label, style) in samples) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.width(110.dp), style = styles.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Дневник", Modifier.weight(1f), style = style)
            }
        }
    }
}

@Composable
private fun GalleryCards() {
    val width = Modifier.fillMaxWidth()
    KiloCard(width) { CardSample("Обычная") }
    var selected by rememberSaveable { mutableStateOf(false) }
    KiloCard(width, onClick = { selected = !selected }) {
        CardSample(if (selected) "Выбрана" else "Нажимаемая")
    }
    KiloCard(width, onClick = {}, enabled = false) { CardSample("Выключена", enabled = false) }
}

@Composable
private fun CardSample(label: String, enabled: Boolean = true) {
    val textColor = MaterialTheme.colorScheme.onSurface
    Text(label, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium,
        color = if (enabled) textColor else textColor.copy(alpha = .38f))
}

@Composable
private fun GalleryButtons() {
    val accent = MaterialTheme.colorScheme.primary
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassButton({}, accent) { Text("Дымчатая") }
        GlassButton({}, accent, style = GlassButtonStyle.Liquid) { Text("Жидкая") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {}) { Text("С обводкой") }
        TextButton(onClick = {}) { Text("Текстовая") }
    }
}

@Composable
private fun GalleryFields() {
    var name by rememberSaveable { mutableStateOf("Овсяная каша") }
    var grams by rememberSaveable { mutableStateOf("125") }
    DiaryTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Название") }, singleLine = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Вес, г", style = MaterialTheme.typography.bodyLarge)
        NumberField(grams, MaterialTheme.colorScheme.primary, "gallery-grams", "Вес, г", Modifier.width(88.dp),
            MaterialTheme.typography.titleMedium, TextAlign.End, ImeAction.Done) { grams = it }
    }
}

@Composable
private fun GalleryChips() {
    var selected by rememberSaveable { mutableStateOf("Все") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (label in listOf("Все", "Избранное")) {
            DiaryFilterChip(label == selected, { selected = label }, { Text(label) })
        }
        DiaryFilterChip(false, {}, { Text("Выключен") }, enabled = false)
    }
}

@Composable
private fun GallerySwitch() {
    var selected by rememberSaveable { mutableStateOf(0) }
    KiloSegmentedSwitch(listOf("Эта неделя", "Прошлая неделя"), selected, { selected = it })
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Кнопка-стрелка", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        KiloArrowButton("Открыть", {})
    }
}

@Composable
private fun GalleryMenu() {
    var open by rememberSaveable { mutableStateOf(false) }
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("Открыть меню") }
        KiloMenu(open, { open = false }) {
            fun select(label: String) { choice = label; open = false }
            KiloMenuItem("Дата и время", { select("Дата и время") }, value = "18:00")
            KiloMenuItem("Повторить тренировку", {}, enabled = false)
            KiloMenuItem("Сохранить как шаблон", { select("Сохранить как шаблон") },
                icon = painterResource(R.drawable.ic_template_edit))
            KiloMenuDivider()
            KiloMenuItem("Удалить тренировку", { select("Удалить тренировку") }, destructive = true)
        }
    }
    choice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun GalleryBackgrounds() {
    BackgroundSample("Главная") { content -> DiaryBackground(home = true, content = content) }
    BackgroundSample("Питание") { content -> DiaryBackground(food = true, content = content) }
    BackgroundSample("Тренировки") { content -> DiaryBackground(training = true, content = content) }
    BackgroundSample("Профиль") { content -> DiaryBackground(profile = true, content = content) }
}

@Composable
private fun BackgroundSample(title: String, background: @Composable (@Composable BoxScope.() -> Unit) -> Unit) {
    Box(Modifier.fillMaxWidth().height(86.dp).clip(MaterialTheme.shapes.medium)) {
        background {
            Text(title, Modifier.align(Alignment.BottomStart).padding(10.dp), style = MaterialTheme.typography.titleSmall)
        }
    }
}


@Composable
private fun GalleryCalendars() {
    val today = LocalDate.of(2026, 12, 10)
    val color = LocalNutrientColors.current.kcal
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    for (period in ProfilePeriod.entries) {
        Text(period.label, style = MaterialTheme.typography.titleMedium)
        PeriodCalendar(period, period.window(today, 0), today) { day ->
            when {
                day == today -> PeriodCalendarCell("день не завершён", Color.Transparent)
                day.dayOfMonth % 3 == 0 -> PeriodCalendarCell("дефицит", color)
                else -> PeriodCalendarCell("нет записей еды", empty)
            }
        }
    }
}

