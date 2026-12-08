package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Поле «Производитель» в «Моих продуктах»: правка существующей карточки и новая карточка. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class MyProductManufacturerTest {
    @get:Rule val ui = createComposeRule()

    private val curd = MyProduct(id = 1, name = "Творог 5%", brand = "Простоквашино", energy = "121")

    @Test fun p2EditingCardShowsAndSavesManufacturer() {
        val saved = mutableListOf<MyProduct>()
        ui.setContent { MyProductsScreen(listOf(curd), { saved += it }, {}, {}) }
        ui.onNodeWithText("Простоквашино").assertIsDisplayed()
        ui.onNodeWithText("Творог 5%").performClick()
        ui.onNode(hasText("Производитель") and hasSetTextAction()).assertTextContains("Простоквашино")
        ui.onAllNodesWithText("Бренд").assertCountEquals(0)
        ui.onNode(hasText("Производитель") and hasSetTextAction()).performTextReplacement("Савушкин")
        ui.onNodeWithText("Сохранить").performClick()
        assertEquals("Савушкин", saved.single().brand)
    }

    @Test fun p2NewCardHasManufacturerField() {
        val saved = mutableListOf<MyProduct>()
        ui.setContent { MyProductsScreen(emptyList(), { saved += it }, {}, {}) }
        ui.onNodeWithText("Новый продукт").performClick()
        ui.onNode(hasText("Название") and hasSetTextAction()).performTextInput("Кефир")
        ui.onNode(hasText("Производитель") and hasSetTextAction()).performTextInput("Простоквашино")
        ui.onNodeWithText("Сохранить").performClick()
        assertEquals("Простоквашино", saved.single().brand)
    }

    @Test fun p3EmptyManufacturerShowsNoSecondLine() {
        ui.setContent { MyProductsScreen(listOf(curd.copy(brand = "")), {}, {}, {}) }
        ui.onNodeWithText("Творог 5%").assertIsDisplayed()
        ui.onAllNodesWithText("Простоквашино").assertCountEquals(0)
    }
}
