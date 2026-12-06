package app.calorietraining

import org.junit.Assert.assertEquals
import org.junit.Test

class FoodCategoryTest {
    @Test fun categoryIsDetectedFromName() {
        val cases = listOf(
            "Рис басмати" to FoodCategory.GRAINS, "Сыр Российский" to FoodCategory.CHEESE,
            "Молоко 3,2%" to FoodCategory.DAIRY, "Куриное филе" to FoodCategory.CHICKEN,
            "Помидоры черри" to FoodCategory.TOMATO, "Шоколад горький" to FoodCategory.SWEETS,
            "Хлеб Бородинский" to FoodCategory.BAKERY, "Яйцо С1" to FoodCategory.EGGS,
            "Кофе латте" to FoodCategory.DRINKS, "Кускус по-мароккански" to FoodCategory.OTHER,
            "Конфеты «Ромашка»" to FoodCategory.SWEETS, "Мёд липовый" to FoodCategory.SWEETS,
            "Творожный сыр" to FoodCategory.CHEESE, "Лосось слабосолёный" to FoodCategory.FISH,
            "Говядина тушёная" to FoodCategory.MEAT, "Огурцы солёные" to FoodCategory.CUCUMBER,
            "Морковь по-корейски" to FoodCategory.CARROT, "Картофель отварной" to FoodCategory.POTATO,
            "Яблоко зелёное" to FoodCategory.FRUIT, "Лук репчатый" to FoodCategory.VEGETABLES,
            "Греча" to FoodCategory.GRAINS, "Курага" to FoodCategory.FRUIT, "Лимонад" to FoodCategory.DRINKS,
            "Чай с лимоном" to FoodCategory.DRINKS, "Кофе с молоком" to FoodCategory.DRINKS,
            "Апельсиновый сок" to FoodCategory.DRINKS, "Томатный сок" to FoodCategory.DRINKS,
            "Куриная печень" to FoodCategory.CHICKEN, "Печень говяжья" to FoodCategory.MEAT,
            "Печенье овсяное" to FoodCategory.SWEETS,
        )
        for ((name, expected) in cases) assertEquals(name, expected, foodCategory(name, ""))
    }

    @Test fun brandIsUsedOnlyWhenNameIsUnknown() {
        assertEquals(FoodCategory.DAIRY, foodCategory("Продукт", "Простоквашино"))
        assertEquals(FoodCategory.GRAINS, foodCategory("Рис", "Простоквашино"))
    }
}
