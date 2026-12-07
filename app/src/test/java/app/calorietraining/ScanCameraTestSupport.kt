package app.calorietraining

import android.app.Activity
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import org.robolectric.Shadows.shadowOf

/** Ждёт, пока приложение откроет экран камеры, и отдаёт ему результат: код или отмену (null). */
internal fun AndroidComposeTestRule<*, out ComponentActivity>.deliverScan(code: String?) {
    awaitUntil(10_000) { shadowOf(activity).peekNextStartedActivityForResult() != null }
    val started = shadowOf(activity).nextStartedActivityForResult
    val data = Intent().also { if (code != null) it.putExtra("SCAN_RESULT", code) }
    runOnUiThread {
        activity.activityResultRegistry.dispatchResult(started.requestCode,
            if (code == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, data)
    }
}

internal fun AndroidComposeTestRule<*, out ComponentActivity>.grantCameraPermission() {
    shadowOf(activity.application).grantPermissions(android.Manifest.permission.CAMERA)
}
