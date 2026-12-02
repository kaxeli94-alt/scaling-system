package app.lumo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class LumoWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        update(context)
    }

    companion object {
        const val ACT_PLAY = "app.lumo.widget.PLAY"
        const val ACT_NEXT = "app.lumo.widget.NEXT"
        const val ACT_PREV = "app.lumo.widget.PREV"

        private fun action(ctx: Context, a: String): PendingIntent =
            PendingIntent.getBroadcast(
                ctx, a.hashCode(), Intent(ctx, WidgetActionReceiver::class.java).setAction(a),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

        fun update(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, LumoWidget::class.java))
            if (ids.isEmpty()) return
            val p = PlaybackService.player
            val item = p?.currentMediaItem
            val rv = RemoteViews(ctx.packageName, R.layout.widget_player)
            rv.setTextViewText(R.id.w_title, item?.mediaMetadata?.title?.toString() ?: "Lumo")
            rv.setTextViewText(R.id.w_artist, item?.mediaMetadata?.artist?.toString() ?: "Nothing playing")
            rv.setImageViewResource(
                R.id.w_play,
                if (p?.isPlaying == true) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            rv.setOnClickPendingIntent(R.id.w_play, action(ctx, ACT_PLAY))
            rv.setOnClickPendingIntent(R.id.w_next, action(ctx, ACT_NEXT))
            rv.setOnClickPendingIntent(R.id.w_prev, action(ctx, ACT_PREV))
            rv.setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(
                    ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            mgr.updateAppWidget(ids, rv)
        }
    }
}

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val p = PlaybackService.player ?: return
        when (intent.action) {
            LumoWidget.ACT_PLAY -> if (p.isPlaying) p.pause() else p.play()
            LumoWidget.ACT_NEXT -> p.seekToNext()
            LumoWidget.ACT_PREV -> p.seekToPreviousMediaItem()
        }
    }
}
