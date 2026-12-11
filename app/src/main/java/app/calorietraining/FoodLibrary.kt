package app.calorietraining

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun FoodLibrary(foods: List<FoodDraft>, onChoose: (FoodDraft) -> Unit, onClose: () -> Unit,
    modifier: Modifier = Modifier, search: (String) -> Unit, online: CatalogSearch, onManage: (() -> Unit)? = null,
    meal: Meal? = null, onScan: () -> Unit = {}, onManual: () -> Unit = {},
    onChooseLocal: (FoodDraft) -> Unit = onChoose, favorites: List<FavoriteFood> = emptyList(),
    toggleFavorite: (FavoriteFood) -> Unit = {}, onQueryChanged: () -> Unit = {},
    onVenue: (() -> Unit)? = null, basketKeys: Set<String> = emptySet(),
    bottomBar: @Composable () -> Unit = {}, whenEmpty: @Composable (Modifier) -> Unit = {}) {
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
    Scaffold(modifier = modifier, containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface,
        bottomBar = bottomBar) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = 20.dp)) {
            ScreenHeader(if (meal == null) "Поиск продуктов" else "Добавить · ${meal.label}", onBack = onClose, singleLine = meal != null) {
                if (meal != null) {
                    onVenue?.let {
                        IconButton(onClick = it) { Icon(painterResource(R.drawable.ic_venue), "Из заведения") }
                    }
                    IconButton(onClick = onScan) { Icon(painterResource(R.drawable.ic_barcode), "Сканировать штрихкод") }
                }
            }
            if (meal == null) onManage?.let { TextButton(onClick = it) { Text("Мои продукты") } }
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiaryTextField(query, {
                    if (query != it) onQueryChanged()
                    query = it
                }, Modifier.weight(1f),
                    label = { Text("Продукт или блюдо", maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true,
                    trailingIcon = { SearchProgress(loading) })
                if (meal != null) {
                    FilledTonalIconButton(onClick = onManual, Modifier.size(56.dp),
                        shape = RoundedCornerShape(14.dp)) {
                        Icon(painterResource(R.drawable.ic_add), "Новый продукт")
                    }
                }
            }
            if (meal != null && query.isEmpty()) {
                whenEmpty(Modifier.weight(1f))
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp)) {
                    if (matches.isNotEmpty()) item { Text("Мои продукты", style = MaterialTheme.typography.labelLarge) }
                    items(matches) { food -> ProductRow(food, onChooseLocal, food.isFavorite(), food.favoriteKey() in basketKeys) { toggleFavorite(FavoriteFood(food, true)) } }
                    if (serverMatches != null) {
                        item { Text("Ваша база", style = MaterialTheme.typography.labelLarge) }
                        items(serverMatches) { food -> ProductRow(food, onChoose, food.isFavorite(), food.favoriteKey() in basketKeys) { toggleFavorite(FavoriteFood(food, false)) } }
                    }
                    if (failed != null) item {
                        Text("Каталог недоступен. Попробуйте ещё раз или введите продукт вручную.")
                    }
                    if (results != null) {
                        item { Text("Open Food Facts · ODbL", style = MaterialTheme.typography.labelLarge) }
                        if (results.foods.isEmpty()) item { Text("В каталоге нет совпадений с калорийностью") }
                        items(catalogMatches) { food -> ProductRow(food, onChoose, food.isFavorite(), food.favoriteKey() in basketKeys) { toggleFavorite(FavoriteFood(food, false)) } }
                    }
                }
            }
        }
    }
}

private enum class MealFoodTab(val label: String) {
    ALL("Всё"), FAVORITES("Избранное"), DIARY("Из дневника"), PRODUCTS("Мои продукты"),
    RECIPES("Рецепты"), VENUES("Заведения")
}

private val mealFoodTabs = listOf(MealFoodTab.ALL, MealFoodTab.FAVORITES, MealFoodTab.RECIPES)
private const val diaryDescription = "Недавние и частые продукты из ваших записей"
private const val diaryPreviewLimit = 5

@Composable
internal fun AddMealFood(meal: Meal, state: FoodUiState, event: (FoodEvent) -> Unit, modifier: Modifier) {
    // Старые значения сохраняются в enum для десериализации, а скрытые вкладки открываются как «Всё».
    var foodTab by rememberSaveable { mutableStateOf(MealFoodTab.ALL) }
    val startTab = if (state.recipes != null) MealFoodTab.RECIPES else foodTab
    val pager = rememberPagerState(initialPage = mealFoodTabs.indexOf(startTab).coerceAtLeast(0)) { mealFoodTabs.size }
    val scope = rememberCoroutineScope()
    val allScroll = rememberLazyListState()
    val libraryState = rememberSaveableStateHolder()
    var showDiary by rememberSaveable { mutableStateOf(false) }
    val currentState by rememberUpdatedState(state)
    val sendEvent by rememberUpdatedState(event)
    LaunchedEffect(pager.settledPage, state.venueTab) {
        if (state.venueTab) return@LaunchedEffect
        val tab = mealFoodTabs[pager.settledPage]
        foodTab = tab
        snapshotFlow { currentState.busy }.first { !it }
        if (tab == MealFoodTab.RECIPES && currentState.recipes == null) sendEvent(FoodEvent.Recipes)
        if (tab != MealFoodTab.RECIPES && currentState.recipes != null) sendEvent(FoodEvent.LeaveRecipes)
    }
    state.openVenue?.let {
        VenueScreen(it, state, event, modifier)
        return
    }
    if (state.venueTab) {
        FoodSelectionPage("Заведения", { event(FoodEvent.LeaveVenues) }, modifier) {
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            VenuesList(state.venues, { event(FoodEvent.OpenVenue(it)) }, Modifier.weight(1f))
        }
        return
    }

    val favoriteKeys = remember(state.favorites) { state.favorites.map { it.food.favoriteKey() }.toSet() }
    fun toggle(favorite: FavoriteFood) = event(FoodEvent.ToggleFavorite(favorite))
    val cards = remember(state.myProducts) { state.myProducts.map(MyProduct::toDraft) }
    val diary = remember(state.frequent, state.recent) {
        (state.frequent + state.recent).distinctBy { foodSuggestionKey(it.name, it.weighted) }
    }
    fun choose(food: FoodDraft) = event(FoodEvent.RepeatFood(food))
    val basketKeys = remember(state.basket) { state.basket.map { it.favoriteKey() }.toSet() }
    val product: @Composable (FavoriteFood) -> Unit = { favorite ->
        ProductRow(favorite.food, ::choose, favorite.food.favoriteKey() in favoriteKeys,
            favorite.food.favoriteKey() in basketKeys) { toggle(favorite) }
    }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var basketOpen by rememberSaveable { mutableStateOf(false) }
    if (leaving && state.basket.isNotEmpty()) LeaveBasketDialog(state, event) { leaving = false }
    if (showDiary) {
        FoodSelectionPage("Из дневника", { showDiary = false }, modifier) {
            FoodSectionDescription(diaryDescription)
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(diary) { product(FavoriteFood(it, true)) }
            }
        }
        return
    }

    val recent = remember(state.recent) { state.recent.take(5).map { FavoriteFood(it, true) } }
    val historyPreview = remember(recent, diary, favoriteKeys) {
        val shown = favoriteKeys + recent.map { it.food.favoriteKey() }
        diary.filterNot { it.favoriteKey() in shown }.map { FavoriteFood(it, true) }
    }
    val shownHistory = historyPreview.take(diaryPreviewLimit)
    val savedProducts = remember(cards, recent, shownHistory, favoriteKeys) {
        val shownKeys = favoriteKeys + (recent + shownHistory).map { it.food.favoriteKey() }
        cards.filterNot { it.favoriteKey() in shownKeys }.map { FavoriteFood(it, true) }
    }
    libraryState.SaveableStateProvider("library") {
        FoodLibrary(cards, ::choose, { if (state.basket.isEmpty()) event(FoodEvent.Close) else leaving = true }, modifier,
            search = { event(FoodEvent.FindFood(it)) }, online = state.online, meal = meal,
            onScan = { event(FoodEvent.Scan) }, onManual = { event(FoodEvent.NewProduct) }, onChooseLocal = ::choose,
            favorites = state.favorites, toggleFavorite = ::toggle,
            onQueryChanged = { event(FoodEvent.ClearFoodSearch) }, onVenue = { event(FoodEvent.Venues) },
            basketKeys = basketKeys, bottomBar = {
                if (state.basket.isNotEmpty()) BasketBar(state, basketOpen, { basketOpen = it }, event)
            }) { content ->
            Column(content.fillMaxWidth()) {
                SecondaryTabRow(selectedTabIndex = pager.currentPage, containerColor = Color.Transparent) {
                    mealFoodTabs.forEachIndexed { index, tab ->
                        Tab(selected = index == pager.currentPage, modifier = Modifier.heightIn(min = 48.dp),
                            onClick = { scope.launch { pager.animateScrollToPage(index) } }) {
                            CompactControlLabel {
                                Text(tab.label, Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1)
                            }
                        }
                    }
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                HorizontalPager(
                    state = pager, modifier = Modifier.weight(1f),
                    flingBehavior = PagerDefaults.flingBehavior(state = pager, snapPositionalThreshold = .25f),
                ) { page ->
                    when (mealFoodTabs[page]) {
                        MealFoodTab.RECIPES -> state.recipes?.let { RecipeList(it, event, Modifier.fillMaxSize()) }
                        MealFoodTab.FAVORITES -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                            if (state.favorites.isEmpty() && !state.busy) {
                                item { EmptyFoodList("Отметьте продукт звёздочкой, и он появится здесь") }
                            }
                            items(state.favorites) { product(it) }
                        }
                        else -> LazyColumn(Modifier.fillMaxSize(), state = allScroll,
                            contentPadding = PaddingValues(vertical = 8.dp)) {
                            if (recent.isEmpty() && state.favorites.isEmpty() && historyPreview.isEmpty()
                                && savedProducts.isEmpty() && !state.busy) {
                                item { EmptyFoodList("Найдите продукт поиском, отсканируйте штрихкод или отметьте звёздочкой.") }
                            }
                            section("Недавние", recent, product, keyPrefix = "recent:")
                            section("Избранное", state.favorites, product)
                            section("Из дневника", shownHistory, product, description = diaryDescription)
                            if (historyPreview.size > diaryPreviewLimit) {
                                item(key = "full-diary") {
                                    TextButton(onClick = { showDiary = true }) { Text("Показать все") }
                                }
                            }
                            section("Мои продукты", savedProducts, product, keyPrefix = "products:")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodSelectionPage(title: String, back: () -> Unit, modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit) {
    Scaffold(modifier = modifier, containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 20.dp)) {
            ScreenHeader(title, onBack = back)
            content()
        }
    }
}

private fun LazyListScope.section(
    title: String, foods: List<FavoriteFood>, row: @Composable (FavoriteFood) -> Unit, keyPrefix: String = "",
    description: String? = null,
) {
    if (foods.isEmpty()) return
    item(key = "heading:$title") {
        Column {
            Text(title, Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.labelLarge)
            description?.let { FoodSectionDescription(it) }
        }
    }
    items(foods, key = { keyPrefix + it.food.favoriteKey() }) { row(it) }
}

@Composable
private fun FoodSectionDescription(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun EmptyFoodList(text: String) {
    Text(text, Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val floatingPointTail = Regex("""[.,]\d*(?:0{8,}|9{8,})\d?$""")

private fun String.cleanNutrition(scale: Int): String =
    if (floatingPointTail.containsMatchIn(this)) amount()?.roundedNutrition(scale) ?: this else this

@Composable
private fun ProductRow(food: FoodDraft, onChoose: (FoodDraft) -> Unit, favorite: Boolean, added: Boolean,
    toggle: () -> Unit) {
    val category = remember(food.name, food.brand) { foodCategory(food.name, food.brand) }
    FoodChoiceRow(food.name, food.brand,
        onClick = {
            onChoose(food.copy(energy = food.energy.cleanNutrition(0), macros = food.macros.run {
                Macros(protein.cleanNutrition(1), fat.cleanNutrition(1), carbs.cleanNutrition(1))
            }))
        }, thumbnail = {
            VenueThumbnail(food.photoPath, 44.dp, description = "Фото блюда", fallback = { CategoryIcon(category) })
        }, value = "${food.energy.amount()?.roundedNutrition(0) ?: food.energy} ккал", action = {
            if (added) Icon(painterResource(R.drawable.ic_check), "Добавлено в приём",
                tint = MaterialTheme.colorScheme.primary)
            IconButton(onClick = toggle) {
                val icon = if (favorite) R.drawable.ic_exercise_favorite else R.drawable.ic_exercise_favorite_outline
                Icon(painterResource(icon), if (favorite) "Убрать из избранного" else "Добавить в избранное")
            }
        })
}

@Composable
private fun CategoryIcon(category: FoodCategory) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.onSurface.copy(alpha = .06f)), Alignment.Center) {
        Icon(painterResource(category.icon), null, Modifier.size(24.dp).testTag("food-icon-${category.tag}"),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Крутилка внутри поля поиска: место под неё занято всегда, поэтому поле не меняет размер. */
@Composable
private fun SearchProgress(busy: Boolean) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        visible = false
        if (busy) {
            delay(300)
            visible = true
        }
    }
    Box(Modifier.size(18.dp)) {
        if (visible) CircularProgressIndicator(Modifier.fillMaxSize().semantics { contentDescription = "Идёт поиск" },
            strokeWidth = 2.dp)
    }
}

@Composable
internal fun FoodChoiceRow(title: String, subtitle: String, onClick: () -> Unit,
    enabled: Boolean = true, onClickLabel: String? = null,
    thumbnail: (@Composable () -> Unit)? = null, action: (@Composable () -> Unit)? = null, value: String? = null) {
    FoodChoiceRow(title, AnnotatedString(subtitle), onClick, enabled, onClickLabel, thumbnail, action, value)
}

@Composable
internal fun FoodChoiceRow(title: String, subtitle: AnnotatedString, onClick: () -> Unit,
    enabled: Boolean = true, onClickLabel: String? = null,
    thumbnail: (@Composable () -> Unit)? = null, action: (@Composable () -> Unit)? = null, value: String? = null) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClickLabel = onClickLabel, onClick = onClick)
        .heightIn(min = 48.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        thumbnail?.invoke()
        Column(Modifier.weight(1f)) {
            if (value != null && LocalDensity.current.fontScale > 1.4f) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = if (value == null) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                    if (value != null) Text(value, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                }
            }
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action?.invoke()
    }
    HorizontalDivider()
}
