package app.calorietraining

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput

private fun ComposeTestRule.await(label: String) =
    awaitUntil(10_000) { onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }

/**
 * С экрана «Добавить»: «+» → карточка продукта → «Порция» → «Добавить».
 * Продукт на 100 г, если указан вес, иначе «за порцию». Позиция попадает в набор приёма, записи в дневнике нет.
 */
internal fun ComposeTestRule.addNewProduct(title: String, name: String, kcal: String, grams: String? = null,
    brand: String = "") {
    onNodeWithContentDescription("Новый продукт").performClick()
    onNodeWithText("Название").performTextInput(name)
    if (brand.isNotEmpty()) onNodeWithText("Производитель").performTextInput(brand)
    if (grams == null) {
        onNodeWithText("За порцию").performClick()
        onNodeWithText("Ккал на порцию").performTextInput(kcal)
    } else {
        onNodeWithText("Ккал на 100 г").performTextInput(kcal)
    }
    onNodeWithText("Сохранить").performClick()
    await("Порция")
    grams?.let { onNodeWithText("Вес порции, г").performTextInput(it) }
    onNodeWithText("Добавить").performClick()
    await(title)
}
