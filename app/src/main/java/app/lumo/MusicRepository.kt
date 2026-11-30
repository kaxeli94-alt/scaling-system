package app.lumo

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore.Audio.Media as M

data class Track(
    val id: Long, val title: String, val artist: String,
    val album: String, val albumId: Long, val durationMs: Long, val uri: Uri,
    val dateAdded: Long = 0, val trackNo: Int = 0
)

object MusicRepository {
    fun load(ctx: Context): List<Track> {
        val out = ArrayList<Track>()
        val proj = arrayOf(M._ID, M.TITLE, M.ARTIST, M.ALBUM, M.ALBUM_ID, M.DURATION, M.DATE_ADDED, M.TRACK)
        ctx.contentResolver.query(
            M.EXTERNAL_CONTENT_URI, proj, "${M.IS_MUSIC} != 0 AND ${M.DURATION} > 30000",
            null, "${M.TITLE} COLLATE NOCASE ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                fun clean(s: String?, fb: String) = if (s.isNullOrBlank() || s == "<unknown>") fb else s
                out += Track(
                    id, clean(c.getString(1), "უსახელო"), clean(c.getString(2), "უცნობი შემსრულებელი"),
                    clean(c.getString(3), "უცნობი ალბომი"), c.getLong(4), c.getLong(5),
                    ContentUris.withAppendedId(M.EXTERNAL_CONTENT_URI, id),
                    c.getLong(6), c.getInt(7)
                )
            }
        }
        return out
    }
}
