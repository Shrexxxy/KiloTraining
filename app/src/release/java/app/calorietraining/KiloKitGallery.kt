package app.calorietraining

import androidx.compose.runtime.Composable

@Composable
internal fun WithKiloKitGallery(content: @Composable (openGallery: (() -> Unit)?) -> Unit) {
    content(null)
}
