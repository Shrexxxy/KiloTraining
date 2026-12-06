package app.calorietraining

import androidx.annotation.DrawableRes

/** Категория продукта для иконки в строке списка; определяется только по названию. */
internal enum class FoodCategory(val tag: String, @DrawableRes val icon: Int) {
    GRAINS("grains", R.drawable.ic_food_grains),
    DAIRY("dairy", R.drawable.ic_food_dairy),
    CHEESE("cheese", R.drawable.ic_food_cheese),
    SWEETS("sweets", R.drawable.ic_food_sweets),
    BAKERY("bakery", R.drawable.ic_food_bakery),
    MEAT("meat", R.drawable.ic_food_meat),
    CHICKEN("chicken", R.drawable.ic_food_chicken),
    FISH("fish", R.drawable.ic_food_fish),
    EGGS("eggs", R.drawable.ic_food_eggs),
    VEGETABLES("vegetables", R.drawable.ic_food_vegetables),
    TOMATO("tomato", R.drawable.ic_food_tomato),
    CUCUMBER("cucumber", R.drawable.ic_food_cucumber),
    CARROT("carrot", R.drawable.ic_food_carrot),
    POTATO("potato", R.drawable.ic_food_potato),
    FRUIT("fruit", R.drawable.ic_food_fruit),
    DRINKS("drinks", R.drawable.ic_food_drinks),
    OTHER("other", R.drawable.ic_food_other),
}

// Основа со знаком «=» должна совпасть со словом целиком: иначе «мед» ловил бы «медальоны».
// Порядок важен: напитки раньше фруктов и молочного, сыр раньше молочного, частные овощи и птица раньше своих групп.
private val categoryStems = listOf(
    FoodCategory.DRINKS to listOf("кофе", "чай", "сок", "вода", "напит", "лимонад", "компот"),
    FoodCategory.CHEESE to listOf("сыр", "моцарелл", "пармезан", "брынз", "=фет", "=фета", "чеддер"),
    FoodCategory.SWEETS to listOf("шоколад", "конфет", "печенье", "печенья", "печеньк", "торт", "пирожн", "вафл", "мармелад", "зефир",
        "сахар", "=мед", "варень", "мороженое", "пломбир"),
    FoodCategory.BAKERY to listOf("хлеб", "батон", "булк", "лаваш", "багет", "круассан", "сухар", "булочк"),
    FoodCategory.CHICKEN to listOf("курин", "курица", "=кура", "индейк", "цыпл"),
    FoodCategory.MEAT to listOf("говядин", "свинин", "баранин", "телятин", "фарш", "котлет", "колбас", "сосиск",
        "ветчин", "бекон", "мяс", "=печень", "=печени", "говяж"),
    FoodCategory.FISH to listOf("рыб", "лосос", "семг", "тунец", "треск", "минта", "сельд", "кревет", "форел"),
    FoodCategory.EGGS to listOf("яйц", "яичн", "омлет"),
    FoodCategory.GRAINS to listOf("рис", "греч", "овсян", "пшен", "булгур", "киноа", "перлов", "манн", "макарон",
        "=паста", "=пасты", "лапш", "круп", "мюсли", "хлопья"),
    FoodCategory.DAIRY to listOf("молок", "кефир", "йогурт", "творог", "сметан", "ряженк", "простокваш", "сливк"),
    FoodCategory.TOMATO to listOf("помидор", "томат"),
    FoodCategory.CUCUMBER to listOf("огур"),
    FoodCategory.CARROT to listOf("морков"),
    FoodCategory.POTATO to listOf("картоф", "картошк"),
    FoodCategory.VEGETABLES to listOf("капуст", "лук", "перец", "кабач", "баклажан", "свекл", "брокколи", "салат",
        "шпинат", "тыкв", "редис"),
    FoodCategory.FRUIT to listOf("яблок", "банан", "апельсин", "груш", "виноград", "мандарин", "ягод", "клубник",
        "лимон", "персик", "киви", "курага", "изюм", "чернослив"),
)

private val nonLetters = Regex("""[^\p{L}]+""")

private fun String.categoryWords() = lowercase().replace('ё', 'е').split(nonLetters).filter(String::isNotEmpty)

private fun List<String>.categoryOrNull(): FoodCategory? = categoryStems.firstOrNull { (_, stems) ->
    any { word -> stems.any { if (it.startsWith("=")) word == it.drop(1) else word.startsWith(it.replace('ё', 'е')) } }
}?.first

/** Категория по названию; бренд учитывается, только если по названию ничего не подошло. */
internal fun foodCategory(name: String, brand: String): FoodCategory =
    name.categoryWords().categoryOrNull() ?: brand.categoryWords().categoryOrNull() ?: FoodCategory.OTHER
