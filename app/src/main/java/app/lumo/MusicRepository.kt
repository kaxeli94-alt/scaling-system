package app.lumo

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest

data class TrackItem(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val uri: Uri
)

sealed class DeleteTrackResult {
    data object Deleted : DeleteTrackResult()
    data class RequiresUserConsent(val request: IntentSenderRequest) : DeleteTrackResult()
    data class Error(val message: String) : DeleteTrackResult()
}

object MusicRepository {

    fun loadLocalTracks(context: Context): List<TrackItem> {
        val tracks = mutableListOf<TrackItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        context.contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val title = cursor.getString(titleCol) ?: "Unknown Title"
                val artist = cursor.getString(artistCol) ?: "Unknown Artist"
                val album = cursor.getString(albumCol) ?: "Unknown Album"
                val durationMs = cursor.getLong(durationCol)
                val contentUri = ContentUris.withAppendedId(collection, id)

                tracks.add(
                    TrackItem(
                        id = id,
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = durationMs,
                        uri = contentUri
                    )
                )
            }
        }
        return tracks
    }

    fun deleteTrack(context: Context, track: TrackItem): DeleteTrackResult {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pendingIntent = MediaStore.createDeleteRequest(
                    context.contentResolver,
                    listOf(track.uri)
                )
                DeleteTrackResult.RequiresUserConsent(
                    IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                )
            } else {
                val deletedRows = context.contentResolver.delete(track.uri, null, null)
                if (deletedRows > 0) {
                    DeleteTrackResult.Deleted
                } else {
                    DeleteTrackResult.Error("Could not delete \"${track.title}\" from storage.")
                }
            }
        } catch (securityException: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                securityException is RecoverableSecurityException
            ) {
                DeleteTrackResult.RequiresUserConsent(
                    IntentSenderRequest.Builder(
                        securityException.userAction.actionIntent.intentSender
                    ).build()
                )
            } else {
                DeleteTrackResult.Error("Permission denied while deleting \"${track.title}\".")
            }
        } catch (e: Exception) {
            DeleteTrackResult.Error(e.localizedMessage ?: "Failed to delete track.")
        }
    }

    fun launchDeleteIfNeeded(
        context: Context,
        track: TrackItem,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        onDeletedImmediately: () -> Unit,
        onError: (String) -> Unit
    ) {
        when (val result = deleteTrack(context, track)) {
            is DeleteTrackResult.Deleted -> onDeletedImmediately()
            is DeleteTrackResult.RequiresUserConsent -> launcher.launch(result.request)
            is DeleteTrackResult.Error -> onError(result.message)
        }
    }

    fun isDeleteResultGranted(resultCode: Int): Boolean = resultCode == Activity.RESULT_OK
}
