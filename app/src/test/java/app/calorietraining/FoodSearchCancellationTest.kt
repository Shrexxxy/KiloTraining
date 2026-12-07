package app.calorietraining

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FoodSearchCancellationTest {
    private val application get() = RuntimeEnvironment.getApplication()

    /** Поддельные источники: ответ на каждый запрос выдаётся вручную, вызовы считаются по термину. */
    private class Sources {
        val catalog = mutableMapOf<String, CompletableDeferred<List<FoodDraft>>>()
        val server = mutableMapOf<String, CompletableDeferred<List<ServerProduct>>>()
        val catalogCalls = mutableListOf<String>()
        val serverCalls = mutableListOf<String>()

        val serverClient = object : FakeProductServer() {
            override suspend fun search(query: String, limit: Int): List<ServerProduct> {
                serverCalls += query
                return server.getOrPut(query) { CompletableDeferred() }.await()
            }
        }

        suspend fun searchCatalog(term: String): List<FoodDraft> {
            catalogCalls += term
            return catalog.getOrPut(term) { CompletableDeferred() }.await()
        }
    }

    private fun dish(name: String) = FoodDraft(name = name, energy = "50")
    private fun card(name: String) = ServerProduct(name, 100.0, null)

    private fun withModel(test: suspend TestScope.(FoodViewModel, Sources) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val sources = Sources()
        val model = FoodViewModel(application, dispatcher, { sources.serverClient }, catalogSearch = sources::searchCatalog)
        try {
            runCurrent()
            model.onEvent(FoodEvent.AddInMeal(Meal.LUNCH))
            runCurrent()
            test(model, sources)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private fun FoodViewModel.search(term: String) = onEvent(FoodEvent.FindFood(term))

    @Test fun lateAnswersOfOldQueryNeverReplaceNewQuery() = withModel { model, s ->
        model.search("сыр")
        runCurrent()
        model.onEvent(FoodEvent.ClearFoodSearch)
        model.search("мол")
        runCurrent()
        s.catalog.getValue("мол").complete(listOf(dish("Молоко")))
        s.server.getValue("мол").complete(listOf(card("Молоко с сервера")))
        runCurrent()
        s.catalog.getValue("сыр").complete(listOf(dish("Сыр")))
        s.server.getValue("сыр").complete(listOf(card("Сыр с сервера")))
        runCurrent()
        assertEquals(CatalogSearch.Results("мол", listOf(dish("Молоко")), listOf(card("Молоко с сервера").toDraft())),
            model.uiState.value.online)
    }

    @Test fun lateServerAnswerOfOldQueryDoesNotMixIntoNewQuery() = withModel { model, s ->
        model.search("сыр")
        runCurrent()
        model.search("мол")
        runCurrent()
        s.catalog.getValue("мол").complete(listOf(dish("Молоко")))
        runCurrent()
        s.server.getValue("сыр").complete(listOf(card("Сыр с сервера")))
        runCurrent()
        assertEquals(CatalogSearch.Results("мол", listOf(dish("Молоко"))), model.uiState.value.online)
        s.server.getValue("мол").complete(listOf(card("Молоко с сервера")))
        runCurrent()
        assertEquals(CatalogSearch.Results("мол", listOf(dish("Молоко")), listOf(card("Молоко с сервера").toDraft())),
            model.uiState.value.online)
    }

    @Test fun oldQueryDoesNotLeakAfterLeavingAndReopeningAdding() = withModel { model, s ->
        model.search("сыр")
        runCurrent()
        model.onEvent(FoodEvent.Close)
        runCurrent()
        model.onEvent(FoodEvent.AddInMeal(Meal.LUNCH))
        runCurrent()
        model.search("мол")
        runCurrent()
        s.catalog.getValue("мол").complete(listOf(dish("Молоко")))
        runCurrent()
        s.catalog.getValue("сыр").complete(listOf(dish("Сыр")))
        s.server.getValue("сыр").complete(listOf(card("Сыр с сервера")))
        runCurrent()
        assertEquals(CatalogSearch.Results("мол", listOf(dish("Молоко"))), model.uiState.value.online)
    }

    @Test fun sameTermWhileLoadingAsksEachChannelOnce() = withModel { model, s ->
        model.search("сыр")
        runCurrent()
        model.search("сыр")
        runCurrent()
        assertEquals(listOf("сыр"), s.catalogCalls)
        assertEquals(listOf("сыр"), s.serverCalls)
    }

    @Test fun sameTermAfterFinishKeepsStateAndAsksEachChannelOnce() = withModel { model, s ->
        model.search("сыр")
        runCurrent()
        s.catalog.getValue("сыр").complete(listOf(dish("Сыр")))
        s.server.getValue("сыр").complete(listOf(card("Сыр с сервера")))
        runCurrent()
        val finished = model.uiState.value.online
        model.search("сыр")
        runCurrent()
        assertEquals(finished, model.uiState.value.online)
        assertEquals(listOf("сыр"), s.catalogCalls)
        assertEquals(listOf("сыр"), s.serverCalls)
    }

    @Test fun sameTermAfterFailureIsAskedAgain() = withModel { model, s ->
        model.search("сыр")
        runCurrent()
        s.server.getValue("сыр").complete(emptyList())
        s.catalog.getValue("сыр").completeExceptionally(java.io.IOException())
        runCurrent()
        assertEquals(CatalogSearch.Failed("сыр", emptyList()), model.uiState.value.online)
        s.catalog.remove("сыр")
        s.server.remove("сыр")
        model.search("сыр")
        runCurrent()
        s.catalog.getValue("сыр").complete(listOf(dish("Сыр")))
        s.server.getValue("сыр").complete(emptyList())
        runCurrent()
        assertEquals(listOf("сыр", "сыр"), s.catalogCalls)
        assertEquals(CatalogSearch.Results("сыр", listOf(dish("Сыр")), emptyList()), model.uiState.value.online)
    }

    @Test fun editedAndRetypedTermIsAskedAgain() = withModel { model, s ->
        model.search("сыр")
        runCurrent()
        s.catalog.getValue("сыр").complete(listOf(dish("Сыр")))
        s.server.getValue("сыр").complete(emptyList())
        runCurrent()
        model.onEvent(FoodEvent.ClearFoodSearch)
        s.catalog.remove("сыр")
        s.server.remove("сыр")
        model.search("сыр")
        runCurrent()
        assertEquals(listOf("сыр", "сыр"), s.catalogCalls)
        assertEquals(listOf("сыр", "сыр"), s.serverCalls)
    }

    @Test fun newViewModelMakesItsOwnRequest() = withModel { _, s ->
        val dispatcher = StandardTestDispatcher(testScheduler)
        val other = FoodViewModel(application, dispatcher, { s.serverClient }, catalogSearch = s::searchCatalog)
        try {
            runCurrent()
            other.onEvent(FoodEvent.AddInMeal(Meal.LUNCH))
            runCurrent()
            other.search("сыр")
            runCurrent()
            assertEquals(listOf("сыр"), s.catalogCalls)
        } finally {
            other.viewModelScope.cancel()
        }
    }

    @Test fun shortInputDoesNotSearch() = withModel { model, s ->
        model.search("с")
        model.search("")
        runCurrent()
        assertEquals(emptyList<String>(), s.catalogCalls)
        assertEquals(emptyList<String>(), s.serverCalls)
        assertEquals(CatalogSearch.Idle, model.uiState.value.online)
    }

    @Test fun catalogFailureKeepsServerResult() = withModel { model, s ->
        model.search("сыр")
        runCurrent()
        s.server.getValue("сыр").complete(listOf(card("Сыр с сервера")))
        s.catalog.getValue("сыр").completeExceptionally(java.io.IOException())
        runCurrent()
        assertEquals(CatalogSearch.Failed("сыр", listOf(card("Сыр с сервера").toDraft())), model.uiState.value.online)
    }

    @Test fun serverFailureKeepsCatalogResult() = withModel { model, s ->
        model.search("сыр")
        runCurrent()
        s.server.getValue("сыр").completeExceptionally(java.io.IOException())
        s.catalog.getValue("сыр").complete(listOf(dish("Сыр")))
        runCurrent()
        assertEquals(CatalogSearch.Results("сыр", listOf(dish("Сыр"))), model.uiState.value.online)
    }
}
