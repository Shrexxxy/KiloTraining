package app.calorietraining

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
internal fun FoodLibrary(foods: List<FoodDraft>, onChoose: (FoodDraft) -> Unit, onClose: () -> Unit,
    modifier: Modifier = Modifier, search: (String) -> Unit, online: CatalogSearch, onManage: (() -> Unit)? = null,
    meal: Meal? = null, onScan: () -> Unit = {}, onManual: () -> Unit = {},
    onChooseLocal: (FoodDraft) -> Unit = onChoose, favorites: List<FavoriteFood> = emptyList(),
    toggleFavorite: (FavoriteFood) -> Unit = {}, onQueryChanged: () -> Unit = {},
    whenEmpty: @Composable (Modifier) -> Unit = {}) {
    var query by rememberSaveable { mutableStateOf("") }
    val favoriteKeys = remember(favorites) { favorites.map { it.food.favoriteKey() }.toSet() }
    fun FoodDraft.isFavorite() = favoriteKey() in favoriteKeys
    val matches = remember(foods, query, favoriteKeys) {
        val words = query.searchableName().split(Regex("""\s+"""))
        foods.filter { food -> words.all("${food.name} ${food.brand}".searchableName()::contains) }
            .sortedByDescending { it.isFavorite() }
    }
    val term = query.trim()
    val currentSearch by rememberUpdatedState(search)
    LaunchedEffect(query) {
        if (term.length >= 2) {
            delay(500)
            currentSearch(term)
        }
    }
    val results = (online as? CatalogSearch.Results)?.takeIf { it.term == term }
    val failed = (online as? CatalogSearch.Failed)?.takeIf { it.term == term }
    val pending = (online as? CatalogSearch.Loading)?.takeIf { it.term == term }
    val serverFoods = results?.serverFoods ?: failed?.serverFoods ?: pending?.serverFoods
    val (serverMatches, catalogMatches) = remember(matches, serverFoods, results, favoriteKeys) {
        val barcodes = matches.mapNotNull { it.barcode }.toMutableSet()
        fun distinct(foods: List<FoodDraft>) = foods.filter { it.barcode?.let(barcodes::add) ?: true }.sortedByDescending { it.isFavorite() }
        serverFoods?.let(::distinct) to results?.foods?.let(::distinct).orEmpty()
    }
    val loading = pending != null
    Scaffold(modifier = modifier, containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = 20.dp)) {
            ScreenHeader(if (meal == null) "Поиск продуктов" else "Добавить · ${meal.label}", onBack = onClose) {
                if (meal != null) {
                    IconButton(onClick = onScan) { Icon(painterResource(R.drawable.ic_barcode), "Сканировать штрихкод") }
                }
            }
            if (meal == null) onManage?.let { TextButton(onClick = it) { Text("Мои продукты") } }
            DiaryTextField(query, {
                if (query != it) onQueryChanged()
                query = it
            }, Modifier.fillMaxWidth(),
                label = { Text("Название продукта или блюда") }, singleLine = true)
            if (meal != null && term.isEmpty()) {
                whenEmpty(Modifier.weight(1f))
            } else {
                DelayedProgress(loading)
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp)) {
                    if (matches.isNotEmpty()) item { Text("Мои продукты", style = MaterialTheme.typography.labelLarge) }
                    items(matches) { food -> ProductRow(food, onChooseLocal, food.isFavorite()) { toggleFavorite(FavoriteFood(food, true)) } }
                    if (serverMatches != null) {
                        item { Text("Ваша база", style = MaterialTheme.typography.labelLarge) }
                        items(serverMatches) { food -> ProductRow(food, onChoose, food.isFavorite()) { toggleFavorite(FavoriteFood(food, false)) } }
                    }
                    if (failed != null) item {
                        Text("Каталог недоступен. Попробуйте ещё раз или введите продукт вручную.")
                    }
                    if (results != null) {
                        item { Text("Open Food Facts · ODbL", style = MaterialTheme.typography.labelLarge) }
                        if (results.foods.isEmpty()) item { Text("В каталоге нет совпадений с калорийностью") }
                        items(catalogMatches) { food -> ProductRow(food, onChoose, food.isFavorite()) { toggleFavorite(FavoriteFood(food, false)) } }
                    }
                }
            }
            if (meal != null) OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
                Text("Новый продукт")
            }
        }
    }
}


@Composable
internal fun AddMealFood(meal: Meal, state: FoodUiState, event: (FoodEvent) -> Unit, modifier: Modifier) {
    var foodTab by rememberSaveable { mutableIntStateOf(if (state.favorites.isEmpty()) 1 else 0) }
    val active = when {
        state.venueTab -> 4
        state.recipes != null -> 3
        else -> foodTab
    }
    val favoriteKeys = remember(state.favorites) { state.favorites.map { it.food.favoriteKey() }.toSet() }
    fun toggle(favorite: FavoriteFood) = event(FoodEvent.ToggleFavorite(favorite))
    state.openVenue?.let {
        VenueScreen(it, state, event, modifier)
        return
    }
    val cards = remember(state.myProducts) { state.myProducts.map(MyProduct::toDraft) }
    val diary = remember(state.frequent, state.recent) {
        (state.frequent + state.recent).distinctBy { foodSuggestionKey(it.name, it.weighted) }
    }
    fun choose(food: FoodDraft) = event(FoodEvent.Edit(food.copy(meal = meal)))
    fun repeat(food: FoodDraft) = event(FoodEvent.RepeatFood(food))
    FoodLibrary(cards, ::choose, { event(FoodEvent.Close) }, modifier,
        search = { event(FoodEvent.FindFood(it)) }, online = state.online, meal = meal,
        onScan = { event(FoodEvent.Scan) }, onManual = { choose(FoodDraft()) }, onChooseLocal = ::repeat,
        favorites = state.favorites, toggleFavorite = ::toggle,
        onQueryChanged = { event(FoodEvent.ClearFoodSearch) }) { content ->
        Column(content.fillMaxWidth()) {
            SecondaryScrollableTabRow(
                selectedTabIndex = active, containerColor = Color.Transparent, edgePadding = 0.dp, minTabWidth = 48.dp,
            ) {
                listOf("Избранное", "Из дневника", "Мои продукты", "Рецепты", "Заведения").forEachIndexed { index, label ->
                    Tab(selected = index == active, onClick = {
                        if (index <= 2) foodTab = index
                        if (index == 4) event(FoodEvent.Venues)
                        else if (state.venueTab) event(FoodEvent.LeaveVenues)
                        if (index == 3 && state.recipes == null) event(FoodEvent.Recipes)
                        if (index != 3 && state.recipes != null) event(FoodEvent.LeaveRecipes)
                    }) {
                        Text(label, Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.labelMedium, maxLines = 1,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            when (active) {
                4 -> VenuesList(state.venues, { event(FoodEvent.OpenVenue(it)) }, Modifier.weight(1f))
                3 -> RecipeList(state.recipes.orEmpty(), event, Modifier.weight(1f))
                else -> {
                    if (active == 2) TextButton(onClick = { event(FoodEvent.ManageProducts) }) {
                        Text("Управлять продуктами")
                    }
                    val foods = when (active) {
                        0 -> state.favorites
                        2 -> cards.map { FavoriteFood(it, true) }
                        else -> diary.map { FavoriteFood(it, true) }
                    }
                    val emptyText = when (active) {
                        0 -> "Отметьте продукт звёздочкой, и он появится здесь"
                        2 -> "Пока нет сохранённых продуктов"
                        else -> "Пока нет продуктов из дневника"
                    }
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                        if (foods.isEmpty() && !state.busy) item {
                            Text(emptyText,
                                Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(foods) { favorite ->
                            val onChoose = if (favorite.repeat) ::repeat else ::choose
                            ProductRow(favorite.food, onChoose, favorite.food.favoriteKey() in favoriteKeys) {
                                toggle(favorite)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val floatingPointTail = Regex("""[.,]\d*(?:0{8,}|9{8,})\d?$""")

private fun String.cleanNutrition(scale: Int): String =
    if (floatingPointTail.containsMatchIn(this)) amount()?.roundedNutrition(scale) ?: this else this

@Composable
private fun ProductRow(food: FoodDraft, onChoose: (FoodDraft) -> Unit, favorite: Boolean, toggle: () -> Unit) {
    val energy = "${food.energy.amount()?.roundedNutrition(0) ?: food.energy} ккал " + if (food.weighted) "на 100 г" else "за порцию"
    FoodChoiceRow(food.name, listOf(food.brand, energy).filter(String::isNotBlank).joinToString(" · "),
        onClick = {
            onChoose(food.copy(energy = food.energy.cleanNutrition(0), macros = food.macros.run {
                Macros(protein.cleanNutrition(1), fat.cleanNutrition(1), carbs.cleanNutrition(1))
            }))
        }, thumbnail = food.photoPath?.let { path ->
            { VenueThumbnail(path, 44.dp, description = "Фото блюда") }
        }, action = {
            IconButton(onClick = toggle) {
                val icon = if (favorite) R.drawable.ic_exercise_favorite else R.drawable.ic_exercise_favorite_outline
                Icon(painterResource(icon), if (favorite) "Убрать из избранного" else "Добавить в избранное")
            }
        })
}

@Composable
internal fun FoodChoiceRow(title: String, subtitle: String, onClick: () -> Unit,
    enabled: Boolean = true, onClickLabel: String? = null,
    thumbnail: (@Composable () -> Unit)? = null, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClickLabel = onClickLabel, onClick = onClick)
        .heightIn(min = 48.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        thumbnail?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action?.invoke()
    }
    HorizontalDivider()
}
