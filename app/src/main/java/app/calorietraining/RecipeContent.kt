package app.calorietraining

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.math.RoundingMode

@Composable
internal fun RecipeContent(state: FoodUiState, event: (FoodEvent) -> Unit, modifier: Modifier = Modifier) {
    val recipe = state.recipe
    fun back() = event(if (recipe == null) FoodEvent.LeaveRecipes else FoodEvent.EditRecipe(null))
    BackHandler(enabled = state.addingMeal == null) { back() }
    Column(modifier.fillMaxSize().windowInsetsPadding(ScaffoldDefaults.contentWindowInsets).imePadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        ScreenHeader(if (recipe == null) "Мои рецепты" else "Рецепт", onBack = ::back)
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (recipe == null) {
            RecipeList(state.recipes.orEmpty(), event, Modifier.weight(1f))
        } else {
            fun edit(value: Recipe) = event(FoodEvent.EditRecipe(value))
            val food = recipe.food()
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { DiaryTextField(recipe.name, { edit(recipe.copy(name = it)) }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("Название блюда") }) }
                item { AmountField("Вес готового блюда без посуды, г", recipe.cooked, true) { edit(recipe.copy(cooked = it)) } }
                itemsIndexed(recipe.ingredients) { index, ingredient ->
                    NeutralGlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(ingredient.name)
                            Text("${ingredient.grams}\u00A0г", Modifier.padding(top = 2.dp),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row {
                                TextButton(onClick = { event(FoodEvent.Ingredient(index)) }) { Text("Изменить") }
                                TextButton(onClick = { edit(recipe.copy(ingredients = recipe.ingredients.filterIndexed { i, _ -> i != index })) }) { Text("Убрать", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
                item { GlassButton({ event(FoodEvent.Ingredient(null)) }, LocalDiaryAccents.current.kcal) { Text("Добавить ингредиент") } }
                if (food != null) item {
                    val kcal = food.energy.amount()?.setScale(2, RoundingMode.HALF_UP)?.display()
                    Text(nutrientSummary("$kcal ккал", prefix = "На 100 г · "))
                    Text(nutrientSummary(macros = food.copy(grams = "100").portionMacros))
                }
            }
            GlassButton({ event(FoodEvent.SaveRecipe) }, LocalDiaryAccents.current.kcal, enabled = food != null,
                style = GlassButtonStyle.Liquid) { Text("Сохранить рецепт") }
        }
    }
}

@Composable
internal fun RecipeDraftDialog(name: String?, event: (FoodEvent) -> Unit) {
    if (name == null) return
    fun cancel() = event(FoodEvent.CancelRecipeDraft)
    AlertDialog(
        onDismissRequest = ::cancel,
        title = { Text(if (name.isBlank()) "Есть несохранённый рецепт" else "Есть несохранённый рецепт «$name»") },
        confirmButton = {
            TextButton(onClick = { event(FoodEvent.UseRecipeDraft(true)) }) { Text("Продолжить черновик") }
        },
        dismissButton = {
            Column {
                TextButton(onClick = { event(FoodEvent.UseRecipeDraft(false)) }) { Text("Начать заново") }
                TextButton(onClick = ::cancel) { Text("Отмена") }
            }
        },
    )
}

@Composable
internal fun RecipeList(recipes: List<Recipe>, event: (FoodEvent) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
            if (recipes.isEmpty()) item { Text("Добавьте первое домашнее блюдо") }
            items(recipes) { item ->
                val subtitle = if (item.cooked.isBlank()) "Выход не указан" else buildString {
                    append("Выход ${item.cooked} г")
                    item.food()?.energy?.amount()?.roundedNutrition(0)?.let { append(" · $it ккал на 100 г") }
                }
                FoodChoiceRow(item.name, subtitle,
                    onClick = { event(FoodEvent.LogRecipe(item)) }, onClickLabel = "Записать порцию",
                    action = {
                        IconButton(onClick = { event(FoodEvent.EditRecipe(item)) }) {
                            Icon(painterResource(R.drawable.ic_template_edit), "Изменить")
                        }
                    })
            }
        }
        OutlinedButton(onClick = { event(FoodEvent.EditRecipe(Recipe())) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
            Text("Создать рецепт")
        }
    }
}

@Preview(locale="ru")
@Composable
private fun RecipePreview() {
    MaterialTheme { RecipeContent(FoodUiState(recipes = emptyList(), recipe = Recipe(name = "Плов")), {}) }
}
