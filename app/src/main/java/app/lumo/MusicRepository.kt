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
    /**
     * Normal mode: every audio file except ringtones/alarms/notifications, very short clips
     * and WhatsApp / recordings folders. showAll = true returns every audio file MediaStore knows.
     */
    fun load(ctx: Context, showAll: Boolean = false): List<Track> {
        val out = ArrayList<Track>()
        val proj = arrayOf(M._ID, M.TITLE, M.ARTIST, M.ALBUM, M.ALBUM_ID, M.DURATION, M.DATE_ADDED, M.TRACK)
        val sel: String?
        val args: Array<String>?
        if (showAll) {
            sel = null
            args = null
        } else {
            sel = "${M.IS_RINGTONE} = 0 AND ${M.IS_ALARM} = 0 AND ${M.IS_NOTIFICATION} = 0 AND ${M.DURATION} > 20000 AND " +
                "(${M.RELATIVE_PATH} IS NULL OR (${M.RELATIVE_PATH} NOT LIKE ? AND ${M.RELATIVE_PATH} NOT LIKE ? AND ${M.RELATIVE_PATH} NOT LIKE ?))"
            args = arrayOf("%WhatsApp%", "%Recordings%", "%CallRecord%")
        }
        ctx.contentResolver.query(M.EXTERNAL_CONTENT_URI, proj, sel, args, "${M.TITLE} COLLATE NOCASE ASC")?.use { c ->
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
