package app.calorietraining

import android.app.Application
import android.database.SQLException
import android.net.Uri
import java.io.File
import java.io.IOException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate

sealed interface CatalogSearch {
    data object Idle : CatalogSearch
    data class Loading(val term: String, val serverFoods: List<FoodDraft>? = null) : CatalogSearch
    data class Results(val term: String, val foods: List<FoodDraft>,
        val serverFoods: List<FoodDraft>? = null) : CatalogSearch
    data class Failed(val term: String, val serverFoods: List<FoodDraft>? = null) : CatalogSearch
}

data class FoodDayPreview(val rows: List<FoodEntry>, val goals: DailyGoals)

class CopiedMeal internal constructor(val destination: LocalDate)

data class FoodUiState(
    val day: LocalDate = LocalDate.now(),
    val today: LocalDate = LocalDate.now(),
    val rows: List<FoodEntry> = emptyList(),
    val recent: List<FoodDraft> = emptyList(),
    val library: List<FoodDraft>? = null,
    val addingMeal: Meal? = null,
    val frequent: List<FoodDraft> = emptyList(),
    val myProducts: List<MyProduct> = emptyList(),
    val managingProducts: Boolean = false,
    val online: CatalogSearch = CatalogSearch.Idle,
    val goals: DailyGoals = DailyGoals(),
    val draft: FoodDraft? = null,
    val busy: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val scanning: Boolean = false,
    val hint: String = "",
    val scanOutcome: ScanOutcome? = null,
    val recipes: List<Recipe>? = null,
    val recipe: Recipe? = null,
    val ingredientIndex: Int? = null,
    val ingredientFromProducts: Boolean = false,
    val recipeDraftName: String? = null,
    val requestedRecipe: Recipe? = null,
    val confirmingDelete: Boolean = false,
    val venues: List<Venue> = emptyList(),
    val venueTab: Boolean = false,
    val openVenue: Venue? = null,
    val venueDishes: List<FoodDraft> = emptyList(),
    val favorites: List<FavoriteFood> = emptyList(),
    val portionDay: LocalDate? = null,
    val hasProfile: Boolean = false,
    val targetWeight: String? = null,
    val dayPreviews: Map<LocalDate, FoodDayPreview> = emptyMap(),
    val openingDay: Boolean = false,
    val loadingDay: LocalDate? = null,
    val goalKind: GoalKind? = null,
    val latestWeight: BigDecimal? = null,
    val copiedMeal: CopiedMeal? = null,
    /** Позиции приёма, набранные на экране «Добавить» и ещё не записанные в дневник. */
    val basket: List<FoodDraft> = emptyList(),
    val basketTime: String = "",
    /** Индекс позиции набора, чей вес сейчас правится в «Порции». */
    val basketEdit: Int? = null,
    /** Форма новой карточки продукта; пока открыта, запись в дневнике не создаётся. */
    val newProduct: MyProduct? = null,
) {
    /** Открыта «Порция» продукта, который уйдёт в набор приёма, а не сразу в дневник. */
    val addingToBasket: Boolean get() = addingMeal != null && recipe == null && portionDay != null && draft?.id == null
    val basketCalories: BigDecimal get() = basket.sumOf { it.calories ?: BigDecimal.ZERO }
}

sealed interface FoodEvent {
    data class Day(val value: LocalDate) : FoodEvent
    data class RepeatFood(val food: FoodDraft) : FoodEvent
    data class PortionDay(val day: LocalDate) : FoodEvent
    data class Edit(val value: FoodDraft, val fromProducts: Boolean? = null) : FoodEvent
    data object ClearFoodSearch : FoodEvent
    data class ToggleFavorite(val favorite: FavoriteFood) : FoodEvent
    data class FindFood(val term: String) : FoodEvent
    data class AddInMeal(val meal: Meal, val day: LocalDate? = null) : FoodEvent
    data class AddNextMeal(val day: LocalDate) : FoodEvent
    data object Venues : FoodEvent
    data object LeaveVenues : FoodEvent
    data class OpenVenue(val venue: Venue) : FoodEvent
    data object BackFromVenue : FoodEvent
    data class VenuePhoto(val uri: Uri, val capture: File? = null, val venueId: Long? = null) : FoodEvent
    data object VenuePhotoFailed : FoodEvent
    data object Recipes : FoodEvent
    data object LeaveRecipes : FoodEvent
    data class EditRecipe(val value: Recipe?) : FoodEvent
    data class UseRecipeDraft(val resume: Boolean) : FoodEvent
    data object CancelRecipeDraft : FoodEvent
    data class LogRecipe(val value: Recipe) : FoodEvent
    data class Ingredient(val index: Int?) : FoodEvent
    data object SaveRecipe : FoodEvent
    data object BrowseFoods : FoodEvent
    data object ManageProducts : FoodEvent
    data object LeaveProducts : FoodEvent
    data class SaveProduct(val product: MyProduct) : FoodEvent
    data class DeleteProduct(val id: Long) : FoodEvent
    data object BackToEditor : FoodEvent
    data object Scan : FoodEvent
    data class Barcode(val code: String) : FoodEvent
    /** Камера вернула код, который не похож на товарный штрихкод. */
    data object BadBarcode : FoodEvent
    data class Goal(
        val kcal: Int?, val macros: MacroGoals, val targetWeight: String? = null, val updateTargetWeight: Boolean = false,
        val goalKind: GoalKind? = null,
    ) : FoodEvent
    data class CopyMeal(val source: LocalDate, val destination: LocalDate, val meal: Meal) : FoodEvent
    data class ClearCopiedMeal(val value: CopiedMeal) : FoodEvent
    data object NewProduct : FoodEvent
    data class EditNewProduct(val value: MyProduct) : FoodEvent
    data object CloseNewProduct : FoodEvent
    data object SaveNewProduct : FoodEvent
    data class BasketTime(val value: String) : FoodEvent
    data class BasketEdit(val index: Int) : FoodEvent
    data class BasketRemove(val index: Int) : FoodEvent
    data object SaveBasket : FoodEvent
    data object DiscardBasket : FoodEvent
    data object Close : FoodEvent
    data object Save : FoodEvent
    data object AskDelete : FoodEvent
    data object CancelDelete : FoodEvent
    data object Delete : FoodEvent
}

class FoodViewModel internal constructor(
    application: Application,
    private val io: CoroutineDispatcher,
    private val searchServer: (ProductServerSettings) -> ProductServer?,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val catalogSearch: suspend (String) -> List<FoodDraft>
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, Dispatchers.IO,
        ProductServerSettings::client, Clock.systemDefaultZone(), ::searchCatalog)

    /** Поиск товара по штрихкоду в каталоге; тесты подменяют, чтобы не ходить в сеть. */
    internal var fetchProduct: suspend (String) -> Product? = ::fetchProductAsync

    private val state = MutableStateFlow(LocalDate.now(clock).let { FoodUiState(day = it, today = it) })
    val uiState = state.asStateFlow()
    private val daySwipes = Mutex()
    private var previewsJob: Job? = null

    private var unsavedPhoto: String? = null
    // Фото, снятые в текущем наборе: только их можно удалять, остальные файлы принадлежат сохранённым записям.
    private val basketPhotos = mutableSetOf<String>()

    private val productServer = ProductServerSettings(application)

    init {
        refresh(state.value.day)
        ProductServerSettings.queueChanged()
        syncProducts()
    }

    private fun syncProducts() {
        viewModelScope.launch { productServer.send() }
    }

    internal fun swipeDay(days: Long) {
        viewModelScope.launch {
            daySwipes.withLock {
                val current = state.first { !it.busy }
                if (current.recipes == null) refresh(current.day.plusDays(days), showDayWhileLoading = true)
            }
        }
    }

    internal fun openDay(day: LocalDate) {
        if (!state.value.busy) refresh(day, showDayWhileLoading = true)
    }

    fun onEvent(event: FoodEvent) {
        val current = state.value
        if (current.busy && event !is FoodEvent.FindFood && event != FoodEvent.ClearFoodSearch &&
            event !is FoodEvent.ClearCopiedMeal) {
            if (event is FoodEvent.VenuePhoto) event.capture?.delete()
            return
        }
        when (event) {
            is FoodEvent.AddInMeal -> openMeal(event.meal, event.day ?: current.day)
            is FoodEvent.AddNextMeal -> openMeal(null, event.day)
            FoodEvent.Venues -> state.value = current.copy(venueTab = true, recipes = null, error = null)
            FoodEvent.LeaveVenues -> state.value = current.copy(venueTab = false, openVenue = null, error = null)
            is FoodEvent.OpenVenue -> openVenue(current, event.venue)
            FoodEvent.BackFromVenue -> state.value = current.copy(openVenue = null, venueDishes = emptyList(), error = null)
            is FoodEvent.VenuePhoto -> importVenuePhoto(current, event)
            FoodEvent.VenuePhotoFailed -> state.value = current.copy(error = "Не удалось открыть камеру или галерею")
            FoodEvent.Recipes -> if (current.addingMeal != null) openMealRecipes() else refresh(current.day, showRecipes = true)
            FoodEvent.LeaveRecipes -> state.value = current.copy(recipes = null, recipe = null, error = null)
            is FoodEvent.EditRecipe -> editRecipe(current, event.value)
            is FoodEvent.UseRecipeDraft -> updateRecipe(current) {
                val recipe = if (event.resume) recipeDraft() ?: current.requestedRecipe
                    else current.requestedRecipe.also { clearRecipeDraft() }
                current.copy(recipe = recipe, recipeDraftName = null, requestedRecipe = null, error = null)
            }
            FoodEvent.CancelRecipeDraft -> state.value = current.copy(recipeDraftName = null, requestedRecipe = null)
            is FoodEvent.LogRecipe -> event.value.food()?.let {
                openPortion(current.copy(recipe = null), it)
            }
            is FoodEvent.Ingredient -> {
                val item = event.index?.let { current.recipe?.ingredients?.getOrNull(it) } ?: FoodDraft(weighted = true)
                state.value = current.copy(draft = withPortions(item), scanOutcome = null, ingredientIndex = event.index, ingredientFromProducts = false, error = null)
            }
            FoodEvent.SaveRecipe -> current.recipe?.takeIf { it.food() != null }?.let {
                refresh(current.day, showRecipes = true) {
                    saveRecipe(it)
                    clearRecipeDraft()
                }
            }
            is FoodEvent.Day -> refresh(event.value)
            is FoodEvent.Goal -> refresh(current.day) {
                val goals = DailyGoals(event.kcal, event.macros)
                if (!event.updateTargetWeight || goals != current.goals) setGoals(current.day, goals)
                if (event.updateTargetWeight) setWeightGoal(event.targetWeight, event.goalKind)
            }
            is FoodEvent.CopyMeal -> if (current.day == event.source && current.rows.any { it.meal == event.meal }) {
                refresh(current.day, copiedMealDay = event.destination) {
                    copyMeal(event.source, event.destination, event.meal)
                }
            }
            is FoodEvent.ClearCopiedMeal -> if (current.copiedMeal === event.value) {
                state.value = current.copy(copiedMeal = null)
            }
            is FoodEvent.RepeatFood -> openPortion(current, event.food)
            is FoodEvent.PortionDay -> if (current.portionDay != null) {
                state.value = current.copy(portionDay = event.day)
            }
            is FoodEvent.Edit -> {
                if (current.draft?.photoPath != event.value.photoPath) discardUnsavedPhoto()
                val draft = if (current.draft == null && event.value.id == null) {
                    event.value.copy(mealTime = defaultMealTime(current.day, clock))
                } else event.value
                state.value = current.copy(draft = if (current.draft == null) withPortions(draft) else draft, error = null, library = null,
                    ingredientFromProducts = event.fromProducts ?: current.ingredientFromProducts)
            }
            FoodEvent.ClearFoodSearch -> {
                searchJob?.cancel()
                state.value = current.copy(online = CatalogSearch.Idle)
            }
            is FoodEvent.ToggleFavorite -> toggleFavorite(event.favorite)
            is FoodEvent.FindFood -> findFood(event.term.trim())
            FoodEvent.BackToEditor -> state.value = current.copy(library = null)
            FoodEvent.ManageProducts -> if (current.library == null) openProducts()
                else state.value = current.copy(managingProducts = true)
            FoodEvent.LeaveProducts -> state.value = current.copy(managingProducts = false, error = null)
            is FoodEvent.SaveProduct -> changeProducts(sync = true) { saveMyProduct(event.product) }
            is FoodEvent.DeleteProduct -> changeProducts { deleteMyProduct(event.id) }
            FoodEvent.BrowseFoods -> {
                state.value = current.copy(busy = true, error = null)
                viewModelScope.launch {
                    try {
                        val foods = withContext(io) { FoodStore(getApplication(), clock = clock).use { it.myProducts() } }
                        state.value = current.copy(busy = false, library = foods.map { it.toDraft() }, myProducts = foods, draft = current.draft ?: FoodDraft(mealTime = defaultMealTime(current.day, clock)), online = CatalogSearch.Idle, error = null)
                    } catch (e: SQLException) {
                        state.value = current.copy(busy = false, error = "Не удалось загрузить список продуктов")
                    }
                }
            }
            FoodEvent.Scan -> state.value = current.copy(scanning = true, error = null)
            is FoodEvent.Barcode -> lookup(event.code)
            FoodEvent.BadBarcode -> {
                onEvent(FoodEvent.Close)
                state.value = state.value.copy(error = "Нужен штрихкод с упаковки")
            }
            FoodEvent.NewProduct -> state.value = current.copy(newProduct = MyProduct(), error = null)
            is FoodEvent.EditNewProduct -> if (current.newProduct != null) state.value = current.copy(newProduct = event.value)
            FoodEvent.CloseNewProduct -> state.value = current.copy(newProduct = null, scanOutcome = null, hint = "", error = null)
            FoodEvent.SaveNewProduct -> current.newProduct?.takeIf { it.fillsCard() }?.let { saveNewProduct(current, it) }
            is FoodEvent.BasketTime -> state.value = current.copy(basketTime = event.value)
            is FoodEvent.BasketEdit -> current.basket.getOrNull(event.index)?.let {
                state.value = current.copy(draft = it, portionDay = current.day, basketEdit = event.index,
                    scanOutcome = null, error = null)
            }
            is FoodEvent.BasketRemove -> if (event.index in current.basket.indices) {
                dropPhotos(listOf(current.basket[event.index]))
                state.value = current.copy(basket = current.basket.filterIndexed { i, _ -> i != event.index }, error = null)
            }
            FoodEvent.SaveBasket -> if (current.basket.isNotEmpty() && validMealTime(current.basketTime)) {
                val day = current.day
                val items = current.basket.map { it.copy(mealTime = current.basketTime) }
                refresh(day, sync = items.any { !it.fromRecipe }) { saveAll(day, items) }
            }
            FoodEvent.DiscardBasket -> {
                dropPhotos(current.basket)
                state.value = current.copy(basket = emptyList(), basketTime = "")
                onEvent(FoodEvent.Close)
            }
            FoodEvent.Close -> {
                val keepDraft = current.scanning && current.recipe != null
                val newEntry = current.draft != null && current.draft.id == null
                val keepMeal = current.scanning || current.recipe != null || (current.addingMeal != null && newEntry)
                if (!keepDraft) discardUnsavedPhoto()
                if (!keepMeal) searchJob?.cancel()
                val keptMeal = current.addingMeal.takeIf { keepMeal }
                if (keptMeal == null) dropPhotos(current.basket)
                state.value = current.copy(draft = current.draft.takeIf { keepDraft }, portionDay = null, scanning = false,
                    addingMeal = keptMeal, basketEdit = null, newProduct = null,
                    basket = current.basket.takeIf { keptMeal != null }.orEmpty(),
                    basketTime = current.basketTime.takeIf { keptMeal != null }.orEmpty(),
                    venueTab = keepMeal && current.venueTab,
                    openVenue = current.openVenue.takeIf { keepMeal },
                    recipes = current.recipes.takeUnless { current.addingMeal != null && !keepMeal }, hint = "",
                    scanOutcome = current.scanOutcome.takeIf { keepDraft }, confirmingDelete = false, error = null)
            }
            FoodEvent.Save -> current.draft?.takeIf { it.calories != null }?.let { draft ->
                val recipe = current.recipe
                if (current.addingToBasket) {
                    addToBasket(current, draft)
                } else if (recipe == null) {
                    // При наборе приёма новая запись в дневник напрямую не пишется: только через набор.
                    if (current.addingMeal != null && draft.id == null) return
                    val day = current.portionDay ?: current.day
                    refresh(day, sync = !draft.fromRecipe) { save(day, draft) }
                } else {
                    val ingredients = recipe.ingredients.toMutableList()
                    val index = current.ingredientIndex
                    if (index == null) ingredients.add(draft) else ingredients[index] = draft
                    val updated = recipe.copy(ingredients = ingredients)
                    var addedProduct = false
                    updateRecipe(current) {
                        writableDatabase.atomic {
                            writeRecipeDraft(updated)
                            if (index == null && !current.ingredientFromProducts) {
                                addedProduct = saveIngredientProduct(draft)
                            }
                        }
                        current.copy(recipe = updated, draft = null, scanOutcome = null, ingredientIndex = null,
                            myProducts = if (addedProduct) myProducts() else current.myProducts, error = null)
                    }
                    if (addedProduct && state.value.draft == null) {
                        ProductServerSettings.queueChanged()
                        syncProducts()
                    }
                }
            }
            FoodEvent.AskDelete -> state.value = current.copy(confirmingDelete = true)
            FoodEvent.CancelDelete -> state.value = current.copy(confirmingDelete = false)
            FoodEvent.Delete -> current.draft?.id?.let { id ->
                refresh(current.day) { delete(current.day, id) }
            }
        }
    }

    /** Кладёт порцию в набор приёма и возвращает на экран, откуда её открыли. */
    private fun addToBasket(current: FoodUiState, draft: FoodDraft) {
        val item = draft.copy(id = null, meal = current.addingMeal ?: draft.meal, mealTime = "")
        val index = current.basketEdit
        val replaced = index?.let(current.basket::getOrNull)
        if (replaced?.photoPath != null && replaced.photoPath != item.photoPath) dropPhotos(listOf(replaced))
        // Файл фото теперь принадлежит позиции набора, а не черновику.
        unsavedPhoto = null
        val basket = if (index != null && index in current.basket.indices) {
            current.basket.mapIndexed { i, old -> if (i == index) item else old }
        } else current.basket + item
        state.value = current.copy(draft = null, portionDay = null, basketEdit = null, scanOutcome = null, hint = "",
            venueTab = false, openVenue = null, venueDishes = emptyList(),
            basket = basket, basketTime = if (current.basket.isEmpty()) defaultMealTime(current.day, clock) else current.basketTime,
            error = null)
    }

    private fun saveNewProduct(current: FoodUiState, product: MyProduct) {
        state.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val card = product.copy(source = "manual", updatedAt = "")
                val products = withContext(io) {
                    FoodStore(getApplication(), clock = clock).use { store ->
                        // Форма новой карточки не знает порций уже существующей: сливаем, а не стираем.
                        store.saveMyProduct(card, keepPortions = true)
                        store.myProducts()
                    }
                }
                ProductServerSettings.queueChanged()
                syncProducts()
                val next = current.copy(busy = false, newProduct = null, myProducts = products, scanOutcome = null,
                    hint = "", error = null)
                state.value = next
                openPortion(next, card.toDraft())
            } catch (e: SQLException) {
                state.value = current.copy(busy = false, error = "Не удалось сохранить продукт")
            }
        }
    }

    private fun openPortion(current: FoodUiState, food: FoodDraft) {
        val draft = food.copy(id = null, meal = current.addingMeal ?: Meal.UNSPECIFIED,
            mealTime = defaultMealTime(current.day, clock))
        if (draft.copy(grams = "100").calories == null) {
            if (current.addingMeal != null && current.recipe == null) {
                // Карточку без калорий дозаполняют формой продукта, а не записью дневника.
                fun List<MyProduct>.find() = firstOrNull {
                    it.name == food.name && it.brand == food.brand && it.barcode == food.barcode && it.weighted == food.weighted
                }
                // Список в состоянии мог устареть, поэтому при промахе читаем карточку из базы.
                val card = current.myProducts.find() ?: try {
                    FoodStore(getApplication(), clock = clock).use { it.myProducts().find() }
                } catch (e: SQLException) { null } ?: MyProduct(name = food.name, brand = food.brand, barcode = food.barcode, weighted = food.weighted,
                    energy = food.energy, macros = food.macros)
                state.value = current.copy(newProduct = card, draft = null, scanOutcome = null, error = null)
            } else onEvent(FoodEvent.Edit(draft))
            return
        }
        state.value = current.copy(draft = withPortionDefaults(draft), portionDay = current.day, scanOutcome = null, error = null)
    }

    /** Подтягивает порции продукта из его карточки, если черновик пришёл без них. */
    private fun withPortions(draft: FoodDraft): FoodDraft {
        if (!draft.weighted || draft.name.isBlank() || draft.portions.isNotEmpty()) return draft
        return try {
            draft.copy(portions = FoodStore(getApplication(), clock = clock).use { it.portionsFor(draft) })
        } catch (e: SQLException) { draft }
    }

    /** Порции продукта и единица по умолчанию: последняя, которой его записывали, с количеством 1. */
    private fun withPortionDefaults(draft: FoodDraft): FoodDraft {
        val withUnits = withPortions(draft)
        if (!withUnits.weighted || withUnits.portionLabel != null || withUnits.grams.isNotBlank()) return withUnits
        val label = try {
            FoodStore(getApplication(), clock = clock).use { it.lastPortionLabel(withUnits) }
        } catch (e: SQLException) { null } ?: return withUnits
        return withUnits.units.firstOrNull { it.label == label }?.let { withUnits.withUnit(it) } ?: withUnits
    }

    private fun editRecipe(current: FoodUiState, value: Recipe?) {
        if (value == null) {
            state.value = current.copy(recipe = null, error = null)
            return
        }
        updateRecipe(current) {
            if (current.recipe != null) {
                writeRecipeDraft(value)
                current.copy(recipe = value, error = null)
            } else {
                val saved = recipeDraft()
                if (saved == null) current.copy(recipe = value, error = null)
                else current.copy(recipeDraftName = saved.name, requestedRecipe = value, error = null)
            }
        }
    }

    private fun updateRecipe(current: FoodUiState, change: FoodStore.() -> FoodUiState) {
        try {
            state.value = FoodStore(getApplication(), clock = clock).use(change)
        } catch (e: SQLException) {
            state.value = current.copy(error = "Не удалось открыть или сохранить черновик")
        }
    }

    /** Открывает добавление в приём пищи; без приёма выбирает первый незаполненный в указанном дне. */
    private fun openMeal(meal: Meal?, day: LocalDate = state.value.day) {
        val current = state.value
        dropPhotos(current.basket)
        state.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val snapshot = withContext(io) {
                    FoodStore(getApplication(), clock = clock).use { store ->
                        val base = if (day == current.day && meal != null) current else current.copy(day = day,
                            rows = store.entries(day), goals = store.goalsFor(day), loaded = true,
                            draft = null, recipes = null, recipe = null)
                        base.copy(addingMeal = meal ?: nextMealToFill(base.rows.map { it.meal }),
                            basket = emptyList(), basketTime = "", basketEdit = null, newProduct = null,
                            frequent = store.frequentFoods(day), recent = store.foodSuggestions(day, 12),
                            myProducts = store.myProducts(), venues = store.venues(), favorites = store.favoriteFoods(),
                            venueTab = false, openVenue = null, online = CatalogSearch.Idle, error = null)
                    }
                }
                state.value = snapshot
                if (day != current.day) loadDayPreviews(day)
            } catch (e: SQLException) {
                state.value = state.value.copy(busy = false, error = "Не удалось загрузить продукты")
            }
        }
    }

    private fun openVenue(current: FoodUiState, venue: Venue) {
        state.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val dishes = withContext(io) { FoodStore(getApplication(), clock = clock).use { it.venueDishes(venue) } }
                state.value = current.copy(openVenue = venue, venueDishes = dishes)
            } catch (e: SQLException) {
                state.value = current.copy(error = "Не удалось загрузить блюда")
            }
        }
    }

    private fun importVenuePhoto(current: FoodUiState, event: FoodEvent.VenuePhoto) {
        val draft = current.draft
        val venue = current.openVenue
        if (event.venueId == null && draft == null || event.venueId != null && venue?.id != event.venueId) {
            event.capture?.delete()
            return
        }
        state.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val path = withContext(io) {
                    try {
                        getApplication<Application>().saveVenuePhoto(event.uri, event.capture).also { photo ->
                            event.venueId?.let { id ->
                                try {
                                    FoodStore(getApplication(), clock = clock).use { it.setVenueLogo(id, photo) }
                                } catch (e: SQLException) {
                                    File(photo).delete()
                                    throw e
                                }
                            }
                        }
                    } finally {
                        event.capture?.delete()
                    }
                }
                if (event.venueId == null && draft != null) {
                    discardUnsavedPhoto()
                    unsavedPhoto = path
                    basketPhotos.add(path)
                    state.value = current.copy(draft = draft.copy(photoPath = path, photoHash = null))
                } else if (venue != null) {
                    val updated = venue.copy(logoPath = path)
                    state.value = current.copy(openVenue = updated,
                        venues = current.venues.map { if (it.id == updated.id) updated else it })
                }
            } catch (e: IOException) {
                android.util.Log.w("VenueCamera", "Не удалось обработать фото", e)
                state.value = current.copy(error = "Не удалось прочитать или сохранить фото")
            } catch (e: SecurityException) {
                state.value = current.copy(error = "Фото недоступно")
            } catch (e: SQLException) {
                state.value = current.copy(error = "Не удалось сохранить логотип")
            }
        }
    }

    private fun dropPhotos(items: List<FoodDraft>) {
        items.forEach { item ->
            item.photoPath?.takeIf(basketPhotos::remove)?.let { File(it).delete() }
        }
    }

    private fun discardUnsavedPhoto() {
        unsavedPhoto?.let { File(it).delete() }
        unsavedPhoto = null
    }

    override fun onCleared() {
        if (!state.value.busy) {
            discardUnsavedPhoto()
            dropPhotos(state.value.basket)
        }
        super.onCleared()
    }

    private fun openMealRecipes() {
        state.value = state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val recipes = withContext(io) { FoodStore(getApplication(), clock = clock).use { it.recipes() } }
                state.value = state.value.copy(busy = false, recipes = recipes)
            } catch (_: SQLException) {
                state.value = state.value.copy(busy = false, error = "Не удалось загрузить рецепты")
            }
        }
    }

    private fun openProducts() {
        state.value = state.value.copy(busy = true, managingProducts = true, error = null)
        viewModelScope.launch {
            try {
                val products = withContext(io) { FoodStore(getApplication(), clock = clock).use { it.myProducts() } }
                state.value = state.value.copy(busy = false, myProducts = products)
            } catch (_: SQLException) {
                state.value = state.value.copy(busy = false, error = "Не удалось загрузить список продуктов")
            }
        }
    }

    private fun changeProducts(sync: Boolean = false, change: FoodStore.() -> Unit) {
        val current = state.value
        state.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val products = withContext(io) {
                    FoodStore(getApplication(), clock = clock).use { store ->
                        store.change()
                        store.myProducts()
                    }
                }
                state.value = current.copy(busy = false, myProducts = products, library = current.library?.let { products.map(MyProduct::toDraft) })
                ProductServerSettings.queueChanged()
                if (sync) syncProducts()
            } catch (e: SQLException) {
                state.value = current.copy(busy = false, error = "Не удалось изменить продукт")
            }
        }
    }

    private var searchJob: kotlinx.coroutines.Job? = null

    private fun toggleFavorite(favorite: FavoriteFood) {
        state.value = state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val favorites = withContext(io) {
                    FoodStore(getApplication(), clock = clock).use { store ->
                        store.toggleFavorite(favorite)
                        store.favoriteFoods()
                    }
                }
                state.value = state.value.copy(favorites = favorites, busy = false)
            } catch (_: SQLException) {
                state.value = state.value.copy(busy = false, error = "Не удалось изменить избранное")
            }
        }
    }

    private fun findFood(term: String) {
        if (term.length < 2 || (state.value.library == null && state.value.addingMeal == null)) return
        // Экран пересоздан при том же ViewModel и повторил тот же текст: запрос уже идёт или завершён.
        val known = when (val online = state.value.online) {
            is CatalogSearch.Loading -> online.term
            is CatalogSearch.Results -> online.term
            is CatalogSearch.Failed, CatalogSearch.Idle -> null
        }
        if (known == term) return
        searchJob?.cancel()
        state.value = state.value.copy(online = CatalogSearch.Loading(term))
        var published = state.value.online
        searchJob = viewModelScope.launch {
            fun publish(result: CatalogSearch) {
                if (state.value.online === published && (state.value.library != null || state.value.addingMeal != null)) {
                    state.value = state.value.copy(online = result)
                    published = state.value.online
                }
            }

            var serverFoods: List<FoodDraft>? = null
            launch {
                serverFoods = withContext(io) {
                    try {
                        searchServer(productServer)?.search(term)?.map { it.toDraft() }
                    } catch (_: java.io.IOException) {
                        null
                    }
                }
                val foods = serverFoods ?: return@launch
                publish(when (val current = published) {
                    is CatalogSearch.Loading -> current.copy(serverFoods = foods)
                    is CatalogSearch.Results -> current.copy(serverFoods = foods)
                    is CatalogSearch.Failed -> current.copy(serverFoods = foods)
                    CatalogSearch.Idle -> return@launch
                })
            }

            val foods = try {
                withContext(io) { catalogSearch(term) }
            } catch (_: java.io.IOException) {
                null
            }
            publish(if (foods == null) CatalogSearch.Failed(term, serverFoods)
                else CatalogSearch.Results(term, foods, serverFoods))
        }
    }

    private fun lookup(code: String) {
        if (!validBarcode(code)) return
        val current = state.value
        val retry = current.draft?.takeIf {
            !current.scanning && current.scanOutcome == ScanOutcome.UNAVAILABLE && it.barcode == code
        }
        state.value = state.value.copy(busy = true)
        viewModelScope.launch {
            try {
                val product = withContext(io) { FoodStore(getApplication(), clock = clock).use { it.lookup(code, productServer.client(), fetch = fetchProduct) } }
                val found = product.draft
                if (current.addingMeal != null && current.recipe == null) {
                    if (product.outcome in packageOutcomes) {
                        val previous = current.newProduct?.takeIf { it.barcode == code }
                        val card = MyProduct(name = previous?.name?.ifBlank { found.name } ?: found.name,
                            brand = found.brand.ifBlank { previous?.brand.orEmpty() }, barcode = code, weighted = true,
                            energy = previous?.energy?.ifBlank { found.energy } ?: found.energy,
                            macros = previous?.macros?.takeIf { it != Macros() } ?: found.macros)
                        state.value = current.copy(newProduct = card, draft = null, hint = product.hint,
                            scanOutcome = product.outcome, busy = false, scanning = false, error = null)
                    } else {
                        val next = current.copy(busy = false, scanning = false, hint = product.hint, scanOutcome = null,
                            error = null)
                        state.value = next
                        openPortion(next, found)
                    }
                    return@launch
                }
                val draft = retry?.copy(
                    name = retry.name.ifBlank { found.name },
                    energy = retry.energy.ifBlank { found.energy },
                    macros = if (retry.macros == Macros()) found.macros else retry.macros,
                    brand = found.brand, origin = found.origin
                ) ?: found.copy(meal = current.draft?.meal ?: current.addingMeal.takeIf { current.recipe == null } ?: Meal.UNSPECIFIED,
                    mealTime = defaultMealTime(current.day, clock))
                state.value = current.copy(draft = draft, hint = product.hint, scanOutcome = product.outcome,
                    busy = false, scanning = false, ingredientFromProducts = product.outcome == ScanOutcome.PHONE,
                    error = null)
            } catch (e: SQLException) {
                state.value = state.value.copy(error = "Не удалось прочитать каталог", busy = false, scanning = false)
            }
        }
    }

    private fun refresh(
        day: LocalDate,
        showRecipes: Boolean = false,
        sync: Boolean = false,
        showDayWhileLoading: Boolean = false,
        copiedMealDay: LocalDate? = null,
        change: (FoodStore.() -> Unit)? = null,
    ) {
        val current = state.value
        val pendingPhoto = unsavedPhoto
        previewsJob?.cancel()
        val neighbors = previewDates(day)
        val cached = if (current.loaded && current.day in neighbors) {
            current.dayPreviews + (current.day to FoodDayPreview(current.rows, current.goals))
        } else current.dayPreviews
        val previews = cached.filterKeys { it in neighbors && it != copiedMealDay }
        state.value = if (showDayWhileLoading && day != current.day) {
            val preview = cached[day]
            current.copy(day = day, rows = preview?.rows.orEmpty(), goals = preview?.goals ?: DailyGoals(),
                loaded = preview != null, busy = true, error = null, confirmingDelete = false,
                dayPreviews = previews, openingDay = preview == null, loadingDay = day)
        } else current.copy(busy = true, error = null, confirmingDelete = false, loadingDay = day)
        viewModelScope.launch {
            try {
                val snapshot = withContext(io) {
                    FoodStore(getApplication(), clock = clock).use { store ->
                        fun snapshot(): FoodUiState {
                            val profile = store.userProfile()
                            return FoodUiState(day = day, today = LocalDate.now(clock), rows = store.entries(day),
                            goals = store.goalsFor(day), loaded = true, venues = store.venues(), favorites = store.favoriteFoods(),
                            recipes = if (showRecipes) store.recipes() else null,
                            addingMeal = current.addingMeal.takeIf { showRecipes },
                            basket = current.basket.takeIf { showRecipes }.orEmpty(),
                            basketTime = current.basketTime.takeIf { showRecipes }.orEmpty(),
                            myProducts = current.myProducts.takeIf { showRecipes }.orEmpty(),
                            frequent = current.frequent.takeIf { showRecipes }.orEmpty(),
                            recent = current.recent.takeIf { showRecipes }.orEmpty(),
                                hasProfile = profile != null, targetWeight = profile?.targetWeight, dayPreviews = previews,
                                goalKind = profile?.kind,
                                latestWeight = profile?.let { store.latestWeightMeasurement(LocalDate.now(clock))?.weight?.amount() },
                                copiedMeal = copiedMealDay?.let(::CopiedMeal))
                        }
                        if (change == null) return@use snapshot()
                        val db = store.writableDatabase
                        db.beginTransaction()
                        val updated = try {
                            store.change()
                            snapshot().also { db.setTransactionSuccessful() }
                        } finally { db.endTransaction() }
                        pendingPhoto?.let(store.unusedPhotos::add)
                        store.cleanUnusedPhotos()
                        updated
                    }
                }
                if (change == null) discardUnsavedPhoto() else {
                    unsavedPhoto = null
                    basketPhotos.clear()
                }
                state.value = snapshot
                if (state.value.day == day && state.value.loadingDay == null) loadDayPreviews(day)
                if (sync) {
                    ProductServerSettings.queueChanged()
                    syncProducts()
                }
            } catch (e: SQLException) {
                state.value = state.value.copy(busy = false, loadingDay = null,
                    error = "Не удалось открыть или сохранить дневник. Попробуйте ещё раз.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("FoodViewModel", "Сбой при обновлении дневника", e)
                state.value = state.value.copy(busy = false, loadingDay = null,
                    error = "Не удалось открыть или сохранить дневник. Попробуйте ещё раз.")
            }
        }
    }

    // Запас на второй свайп, пока после первого ещё читается выбранный день.
    private fun previewDates(day: LocalDate) = listOf(day.minusDays(1), day.plusDays(1), day.minusDays(2), day.plusDays(2))

    private fun loadDayPreviews(day: LocalDate) {
        previewsJob?.cancel()
        previewsJob = viewModelScope.launch {
            val previews = try {
                withContext(Dispatchers.IO) {
                    FoodStore(getApplication(), clock = clock).use { store ->
                        previewDates(day).associateWith { date -> FoodDayPreview(store.entries(date), store.goalsFor(date)) }
                    }
                }
            } catch (e: SQLException) {
                android.util.Log.w("FoodViewModel", "Не удалось загрузить соседние дни", e)
                return@launch
            }
            val current = state.value
            if (current.day == day) state.value = current.copy(dayPreviews = previews)
        }
    }
}

/** Первый пустой из завтрака, обеда и ужина; если все заполнены — перекус. */
internal fun nextMealToFill(filled: Collection<Meal>): Meal =
    listOf(Meal.BREAKFAST, Meal.LUNCH, Meal.DINNER).firstOrNull { it !in filled } ?: Meal.SNACK
