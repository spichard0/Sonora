package com.saulpichardo.sonora

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import androidx.media3.common.Player

/** Widget de pantalla de inicio con la canción actual y los controles. */
class SonoraWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        push(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val p = Engine.player
        when (intent.action) {
            ACTION_TOGGLE -> {
                if (p != null && p.mediaItemCount > 0) {
                    if (p.isPlaying) {
                        p.pause()
                    } else {
                        if (p.playbackState == Player.STATE_IDLE) p.prepare()
                        p.play()
                    }
                } else {
                    openApp(context)
                }
            }
            ACTION_NEXT -> if (p != null) p.seekToNext() else openApp(context)
            ACTION_PREV -> if (p != null) p.seekToPrevious() else openApp(context)
        }
    }

    companion object {
        private const val ACTION_TOGGLE = "com.saulpichardo.sonora.widget.TOGGLE"
        private const val ACTION_NEXT = "com.saulpichardo.sonora.widget.NEXT"
        private const val ACTION_PREV = "com.saulpichardo.sonora.widget.PREV"

        private var lastCoverPath: String? = null
        private var lastCover: Bitmap? = null

        private fun openApp(context: Context) {
            val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        }

        private fun action(context: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, code,
                Intent(context, SonoraWidget::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        private fun loadCover(path: String?): Bitmap? {
            if (path == null) return null
            if (path == lastCoverPath) return lastCover
            val bmp = try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 200) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            } catch (_: Throwable) {
                null
            }
            lastCoverPath = path
            lastCover = bmp
            return bmp
        }

        fun push(context: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(context)
                val cn = ComponentName(context, SonoraWidget::class.java)
                if (mgr.getAppWidgetIds(cn).isEmpty()) return

                val p = Engine.player
                val meta = p?.mediaMetadata
                val views = RemoteViews(context.packageName, R.layout.widget_player)
                views.setTextViewText(R.id.widget_title, meta?.title ?: "Sonora")
                views.setTextViewText(R.id.widget_artist, meta?.artist ?: "Toca para abrir tu música")
                views.setImageViewResource(
                    R.id.widget_play,
                    if (p?.isPlaying == true) R.drawable.ic_w_pause else R.drawable.ic_w_play,
                )
                val coverPath = meta?.artworkUri?.takeIf { it.scheme == "file" }?.path
                val cover = loadCover(coverPath)
                if (cover != null) {
                    views.setImageViewBitmap(R.id.widget_cover, cover)
                } else {
                    views.setImageViewResource(R.id.widget_cover, R.drawable.widget_cover_placeholder)
                }

                val open = PendingIntent.getActivity(
                    context, 10,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                views.setOnClickPendingIntent(R.id.widget_root, open)
                if (p != null) {
                    views.setOnClickPendingIntent(R.id.widget_play, action(context, ACTION_TOGGLE, 11))
                    views.setOnClickPendingIntent(R.id.widget_next, action(context, ACTION_NEXT, 12))
                    views.setOnClickPendingIntent(R.id.widget_prev, action(context, ACTION_PREV, 13))
                } else {
                    // Sin reproductor activo los botones abren la app directamente: Android 10+
                    // no deja abrirla desde un receptor en segundo plano.
                    views.setOnClickPendingIntent(R.id.widget_play, open)
                    views.setOnClickPendingIntent(R.id.widget_next, open)
                    views.setOnClickPendingIntent(R.id.widget_prev, open)
                }
                mgr.updateAppWidget(cn, views)
            } catch (_: Throwable) {
            }
        }
    }
}
