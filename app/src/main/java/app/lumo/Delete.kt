package app.lumo

import android.app.Activity
import android.app.RecoverableSecurityException
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

val LocalDeleter = staticCompositionLocalOf<(Track) -> Unit> { { } }
val LocalTracks = staticCompositionLocalOf<List<Track>> { emptyList() }

/**
 * Deletes a song from the device. Android always asks the user to confirm
 * (system dialog on Android 11+, per-file permission on Android 10).
 */
@Composable
fun rememberDeleter(onDeleted: (Track) -> Unit): (Track) -> Unit {
    val ctx = LocalContext.current
    val done by rememberUpdatedState(onDeleted)
    var pending by remember { mutableStateOf<Track?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val t = pending
        pending = null
        if (r.resultCode == Activity.RESULT_OK && t != null) {
            if (Build.VERSION.SDK_INT < 30) {
                try { ctx.contentResolver.delete(t.uri, null, null) } catch (e: Exception) { }
            }
            done(t)
        }
    }
    return remember {
        { t: Track ->
            pending = t
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    val pi = MediaStore.createDeleteRequest(ctx.contentResolver, listOf(t.uri))
                    launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else {
                    val n = ctx.contentResolver.delete(t.uri, null, null)
                    pending = null
                    if (n > 0) done(t)
                }
            } catch (e: RecoverableSecurityException) {
                launcher.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } catch (e: Exception) {
                pending = null
            }
            Unit
        }
    }
}
