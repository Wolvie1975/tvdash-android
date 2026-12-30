package io.github.wolvie1975.tvdash.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import java.io.File
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.data.StreamingApps
import io.github.wolvie1975.tvdash.phone.PhoneActivity

internal data class WidgetSnapshot(
    val signedIn: Boolean = false,
    val upNextTitle: String = "",
    val upNextMeta: String = "",
    val infoLine: String = "Weather loading…",
    val leafCharging: Boolean = false,
    val gamesLine: String = "games"
)

/** Persists last good data so the Home Screen widget is never blank after restart or exit. */
internal object TvdashWidgetStore {
    private const val PREFS = "tvdash_widget"

    fun save(context: Context, snap: WidgetSnapshot) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("signed_in", snap.signedIn)
            .putString("up_next_title", snap.upNextTitle)
            .putString("up_next_meta", snap.upNextMeta)
            .putString("info_line", snap.infoLine)
            .putBoolean("leaf_charging", snap.leafCharging)
            .putString("games_line", snap.gamesLine)
            .apply()
        TvdashWidgetProvider.refreshAll(context)
    }

    fun load(context: Context): WidgetSnapshot {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WidgetSnapshot(
            signedIn = p.getBoolean("signed_in", false),
            upNextTitle = p.getString("up_next_title", "") ?: "",
            upNextMeta = p.getString("up_next_meta", "") ?: "",
            infoLine = p.getString("info_line", "Weather & Leaf") ?: "Weather & Leaf",
            leafCharging = p.getBoolean("leaf_charging", false),
            gamesLine = p.getString("games_line", "games") ?: "games"
        )
    }
}

class TvdashWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateOne(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        newOptions: Bundle
    ) {
        updateOne(context, manager, id)
    }

    companion object {
        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val cn = ComponentName(context, TvdashWidgetProvider::class.java)
            mgr.getAppWidgetIds(cn).forEach { updateOne(context, mgr, it) }
        }

        private fun openIntent(context: Context, reqCode: Int, route: String): PendingIntent {
            val intent = Intent(context, PhoneActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("tvdash_route", route)
            }
            return PendingIntent.getActivity(
                context, reqCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun updateOne(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val options = manager.getAppWidgetOptions(widgetId)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 160)
            val tall = minHeight >= 250
            val layoutId = if (tall) R.layout.widget_tall else R.layout.widget_wide

            val snap = TvdashWidgetStore.load(context)
            val liveWeather = InfoStore.shortWeatherText()
            val liveLeaf = InfoStore.shortLeafText()
            val infoText = when {
                liveLeaf.isNotBlank() -> liveLeaf
                liveWeather.isNotBlank() -> liveWeather
                else -> snap.infoLine
            }

            val views = RemoteViews(context.packageName, layoutId)
            if (!snap.signedIn && snap.upNextTitle.isBlank()) {
                views.setTextViewText(R.id.widget_title, "Open tvdash to sign in")
                views.setTextViewText(R.id.widget_meta, "Plex disconnected")
            } else {
                views.setTextViewText(R.id.widget_title, snap.upNextTitle.ifBlank { "tvdash" })
                views.setTextViewText(R.id.widget_meta, snap.upNextMeta.ifBlank { "Tap to resume" })
            }
            val bgFile = File(context.filesDir, "widget_bg.jpg")
            if (snap.signedIn && bgFile.isFile) {
                val bmp = runCatching { BitmapFactory.decodeFile(bgFile.absolutePath) }.getOrNull()
                if (bmp != null) {
                    // Crop from the top so faces/heads stay framed instead of ImageView centerCrop.
                    val targetRatio = if (tall) 0.56f else 0.42f
                    val cropH = (bmp.width * targetRatio).toInt().coerceIn(1, bmp.height)
                    val cropped = if (cropH < bmp.height) {
                        android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, cropH)
                    } else bmp
                    views.setImageViewBitmap(R.id.widget_bg_image, cropped)
                }
            }
            views.setTextViewText(R.id.widget_info, infoText)
            views.setTextViewText(R.id.widget_games_text, snap.gamesLine.ifBlank { "games" })
            views.setOnClickPendingIntent(R.id.widget_resume, openIntent(context, 1, "start"))
            views.setOnClickPendingIntent(R.id.widget_info_tile, openIntent(context, 2, "info"))
            views.setOnClickPendingIntent(R.id.widget_sports, openIntent(context, 5, "sports"))
            views.setOnClickPendingIntent(R.id.widget_library, openIntent(context, 3, "library"))

            if (tall) {
                views.setOnClickPendingIntent(R.id.widget_apps, openIntent(context, 4, "apps"))
                val recent = StreamingApps.ordered(context).take(3)
                val appSlots = listOf(
                    R.id.widget_app_1_tile to R.id.widget_app_1_img,
                    R.id.widget_app_2_tile to R.id.widget_app_2_img,
                    R.id.widget_app_3_tile to R.id.widget_app_3_img
                )
                appSlots.forEachIndexed { i, (tileId, imgId) ->
                    val app = recent.getOrNull(i)
                    val logo = app?.logoRes
                    if (app != null && logo != null) {
                        views.setViewVisibility(tileId, View.VISIBLE)
                        views.setInt(tileId, "setBackgroundColor", app.bgColor.toArgb())
                        views.setImageViewResource(imgId, logo)
                        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                        if (launchIntent != null) {
                            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            views.setOnClickPendingIntent(
                                tileId,
                                PendingIntent.getActivity(
                                    context, 20 + i, launchIntent,
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                        } else {
                            views.setOnClickPendingIntent(tileId, openIntent(context, 10 + i, "apps"))
                        }
                    } else {
                        views.setViewVisibility(tileId, View.GONE)
                    }
                }
            }

            manager.updateAppWidget(widgetId, views)
        }
    }
}
