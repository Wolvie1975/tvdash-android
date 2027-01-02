package io.github.wolvie1975.tvdash.widget

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.text.format.DateFormat
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.data.StreamingApps
import io.github.wolvie1975.tvdash.data.TileCounts
import io.github.wolvie1975.tvdash.data.WeatherIcons
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import io.github.wolvie1975.tvdash.phone.PhoneActivity
import java.io.File
import java.time.ZoneId
import java.util.Locale

internal data class WidgetSnapshot(
    val signedIn: Boolean = false,
    val upNextTitle: String = "",
    val upNextMeta: String = "",
    // Info tile: Leaf
    val leafCharging: Boolean = false,
    val leafPct: Int? = null,
    val leafFetchedAtMs: Long = 0L,
    // Info tile: Weather
    val weatherTemp: Int? = null,
    val weatherLabel: String = "",
    val weatherGlyph: String? = null,
    val weatherFetchedAtMs: Long = 0L,
    // Sports tile
    val liveGamesCount: Int = 0,
    val todayGamesCount: Int = 0,
    val gamesDayIso: String = "",
    val gamesFetchedAtMs: Long = 0L,
    // Library tile
    val libraryNewCount: Int = 0,
    val libraryFetchedAtMs: Long = 0L
)

/** Persists last good data so the Home Screen widget is never blank after restart or exit. */
internal object TvdashWidgetStore {
    private const val PREFS = "tvdash_widget"

    fun save(context: Context, snap: WidgetSnapshot) {
        val edit = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("signed_in", snap.signedIn)
            .putString("up_next_title", snap.upNextTitle)
            .putString("up_next_meta", snap.upNextMeta)
            .putBoolean("leaf_charging", snap.leafCharging)
            .putLong("leaf_fetched_at_ms", snap.leafFetchedAtMs)
            .putString("weather_label", snap.weatherLabel)
            .putString("weather_glyph", snap.weatherGlyph)
            .putLong("weather_fetched_at_ms", snap.weatherFetchedAtMs)
            .putInt("live_games_count", snap.liveGamesCount)
            .putInt("today_games_count", snap.todayGamesCount)
            .putString("games_day_iso", snap.gamesDayIso)
            .putLong("games_fetched_at_ms", snap.gamesFetchedAtMs)
            .putInt(TileCounts.LIBRARY_COUNT_KEY, snap.libraryNewCount)
            .putLong(TileCounts.LIBRARY_COUNT_AT_KEY, snap.libraryFetchedAtMs)
            // Drop legacy fields when saving the new schema.
            .remove("info_line")
            .remove("games_line")
            .remove("library_new_count")
            .remove("library_fetched_at_ms")
            .remove("more_titles")
        if (snap.leafPct != null) edit.putInt("leaf_pct", snap.leafPct) else edit.remove("leaf_pct")
        if (snap.weatherTemp != null) edit.putInt("weather_temp", snap.weatherTemp) else edit.remove("weather_temp")
        edit.apply()
        TvdashWidgetProvider.refreshAll(context)
    }

    fun load(context: Context): WidgetSnapshot {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WidgetSnapshot(
            signedIn = p.getBoolean("signed_in", false),
            upNextTitle = p.getString("up_next_title", "") ?: "",
            upNextMeta = p.getString("up_next_meta", "") ?: "",
            leafCharging = p.getBoolean("leaf_charging", false),
            leafPct = if (p.contains("leaf_pct")) p.getInt("leaf_pct", 0) else null,
            leafFetchedAtMs = p.getLong("leaf_fetched_at_ms", 0L),
            weatherTemp = if (p.contains("weather_temp")) p.getInt("weather_temp", 0) else null,
            weatherLabel = p.getString("weather_label", "") ?: "",
            weatherGlyph = p.getString("weather_glyph", null),
            weatherFetchedAtMs = p.getLong("weather_fetched_at_ms", 0L),
            liveGamesCount = p.getInt("live_games_count", 0),
            todayGamesCount = p.getInt("today_games_count", 0),
            gamesDayIso = p.getString("games_day_iso", "") ?: "",
            gamesFetchedAtMs = p.getLong("games_fetched_at_ms", 0L),
            libraryNewCount = p.getInt(TileCounts.LIBRARY_COUNT_KEY, 0),
            libraryFetchedAtMs = p.getLong(TileCounts.LIBRARY_COUNT_AT_KEY, 0L)
        )
    }
}

class TvdashWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            // Android sends these even when tvdash is closed. TIME_SET covers 12/24-hour changes too.
            AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> refreshAll(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        scheduleRefreshJob(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ensureRefreshJobScheduled(context)
        // Posters an earlier version of the widget saved.
        File(context.filesDir, "widget_posters").deleteRecursively()
        ids.forEach { updateOne(context, manager, it) }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        cancelRefreshJob(context)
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
        const val REFRESH_JOB_ID = 41001
        private const val REFRESH_PERIOD_MS = 30L * 60L * 1000L
        // Start's colors for these tiles, and a darker one when nothing is waiting.
        private const val TEXTS_COLOR = 0xFF00756B.toInt()
        private const val CALLS_COLOR = 0xFF333333.toInt()
        private const val QUIET_COLOR = 0xFF222222.toInt()

        fun scheduleRefreshJob(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            val info = JobInfo.Builder(
                REFRESH_JOB_ID,
                ComponentName(context, WidgetRefreshJobService::class.java)
            )
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(REFRESH_PERIOD_MS)
                .build()
            scheduler.schedule(info)
        }

        fun ensureRefreshJobScheduled(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(REFRESH_JOB_ID) == null) {
                scheduleRefreshJob(context)
            }
        }

        fun cancelRefreshJob(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            scheduler.cancel(REFRESH_JOB_ID)
        }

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
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 160)
            val tall = minHeight >= 250
            val background = loadBackground(context, tall)

            val views = if (tall) {
                // The launcher picks the biggest one that fits, so the extra rows need the real height.
                val width = minWidth.coerceAtMost(250).toFloat()
                RemoteViews(
                    mapOf(
                        SizeF(width, 1f) to buildViews(context, minWidth, true, background),
                        SizeF(width, WidgetTileRules.CLOCK_ROW_MIN_HEIGHT_DP.toFloat()) to
                            buildViews(context, minWidth, true, background, clockRow = true),
                        SizeF(width, WidgetTileRules.NOTICE_ROW_MIN_HEIGHT_DP.toFloat()) to
                            buildViews(context, minWidth, true, background, clockRow = true, noticeRow = true)
                    )
                )
            } else {
                buildViews(context, minWidth, false, background)
            }
            manager.updateAppWidget(widgetId, views)
        }

        private fun loadBackground(context: Context, tall: Boolean): Bitmap? {
            val bgFile = File(context.filesDir, "widget_bg.jpg")
            if (!bgFile.isFile) return null
            val bmp = runCatching { BitmapFactory.decodeFile(bgFile.absolutePath) }.getOrNull() ?: return null
            val targetRatio = if (tall) 0.56f else 0.42f
            val cropH = (bmp.width * targetRatio).toInt().coerceIn(1, bmp.height)
            return if (cropH < bmp.height) Bitmap.createBitmap(bmp, 0, 0, bmp.width, cropH) else bmp
        }

        private fun buildViews(
            context: Context,
            minWidth: Int,
            tall: Boolean,
            background: Bitmap?,
            clockRow: Boolean = false,
            noticeRow: Boolean = false
        ): RemoteViews {
            val layoutId = if (tall) R.layout.widget_tall else R.layout.widget_wide

            val snap = TvdashWidgetStore.load(context)
            val nowMs = System.currentTimeMillis()
            val todayIso = TileCounts.todayIso()

            val infoTile = WidgetTileRules.resolveInfo(snap, nowMs, minWidth)
            val sportsTile = WidgetTileRules.resolveSports(snap, nowMs, todayIso)
            val libraryTile = WidgetTileRules.resolveLibrary(snap, nowMs)

            val views = RemoteViews(context.packageName, layoutId)
            if (!snap.signedIn && snap.upNextTitle.isBlank()) {
                views.setTextViewText(R.id.widget_title, "Open tvdash to sign in")
                views.setTextViewText(R.id.widget_meta, "Plex disconnected")
            } else {
                views.setTextViewText(R.id.widget_title, snap.upNextTitle.ifBlank { "tvdash" })
                views.setTextViewText(R.id.widget_meta, snap.upNextMeta.ifBlank { "Tap to resume" })
            }
            if (snap.signedIn && background != null) {
                views.setImageViewBitmap(R.id.widget_bg_image, background)
            }
            if (clockRow) bindClockRow(context, views, minWidth, nowMs)
            if (noticeRow) bindNoticeRow(context, views)

            // Info tile
            bindTile(views, R.id.widget_info_number, R.id.widget_info_label, infoTile)
            val iconRes = infoTile.iconGlyph?.let(WeatherIcons::drawableOrNull)
            if (iconRes != null) {
                views.setViewVisibility(R.id.widget_info_icon, View.VISIBLE)
                views.setImageViewResource(R.id.widget_info_icon, iconRes)
            } else {
                views.setViewVisibility(R.id.widget_info_icon, View.GONE)
            }

            // Sports & Library tiles
            bindTile(views, R.id.widget_sports_number, R.id.widget_sports_label, sportsTile)
            bindTile(views, R.id.widget_library_number, R.id.widget_library_label, libraryTile)

            views.setOnClickPendingIntent(R.id.widget_resume, openIntent(context, 1, "start"))
            views.setOnClickPendingIntent(R.id.widget_info_tile, openIntent(context, 2, "info"))
            views.setOnClickPendingIntent(R.id.widget_sports, openIntent(context, 5, "sports"))
            views.setOnClickPendingIntent(R.id.widget_library, openIntent(context, 3, "library"))

            if (tall) {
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

            return views
        }

        private fun bindClockRow(context: Context, views: RemoteViews, minWidth: Int, nowMs: Long) {
            views.setViewVisibility(R.id.widget_clock_row, View.VISIBLE)
            val next = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock
            val showIcon = minWidth >= WidgetTileRules.ALARM_ICON_MIN_WIDGET_WIDTH_DP
            val tile = WidgetTileRules.resolveAlarm(
                triggerAtMs = next?.triggerTime,
                nowMs = nowMs,
                zone = ZoneId.systemDefault(),
                locale = Locale.getDefault(),
                is24Hour = DateFormat.is24HourFormat(context),
                showIcon = showIcon
            )
            bindTile(views, R.id.widget_alarm_number, R.id.widget_alarm_label, tile)
            // "10:30" is a digit wider than "7:00" and would run into the icon at full size.
            val numberSp = if ((tile.number?.length ?: 0) >= 5) 26f else 34f
            views.setTextViewTextSize(R.id.widget_alarm_number, TypedValue.COMPLEX_UNIT_SP, numberSp)
            views.setViewVisibility(R.id.widget_alarm_icon, if (showIcon) View.VISIBLE else View.GONE)

            val showAlarms = PendingIntent.getActivity(
                context, 6,
                Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_clock_tile, showAlarms)
            // The app that set the alarm says what to open for it.
            views.setOnClickPendingIntent(R.id.widget_alarm_tile, next?.showIntent ?: showAlarms)
        }

        /** Texts and missed calls, as on Start. Read live from [NoticeWatcher] and never saved. */
        private fun bindNoticeRow(context: Context, views: RemoteViews) {
            views.setViewVisibility(R.id.widget_notice_row, View.VISIBLE)
            // On top of its weighted share, so the resume picture gets most of a tall widget.
            views.setViewLayoutHeight(
                R.id.widget_resume, WidgetTileRules.RESUME_EXTRA_HEIGHT_DP, TypedValue.COMPLEX_UNIT_DIP
            )
            val allowed = context.getSystemService(NotificationManager::class.java)
                ?.isNotificationListenerAccessGranted(ComponentName(context, NoticeWatcher::class.java)) == true
            val notices = NoticeWatcher.counts.value
            val texts = WidgetTileRules.resolveTexts(notices, allowed)
            val calls = WidgetTileRules.resolveCalls(notices, allowed)

            bindTile(views, R.id.widget_texts_number, R.id.widget_texts_label, texts)
            bindDetail(views, R.id.widget_texts_detail, texts.detail)
            views.setInt(
                R.id.widget_texts_tile, "setBackgroundColor",
                if (texts.number != null) TEXTS_COLOR else QUIET_COLOR
            )
            bindTile(views, R.id.widget_calls_number, R.id.widget_calls_label, calls)
            bindDetail(views, R.id.widget_calls_detail, calls.detail)
            views.setInt(
                R.id.widget_calls_tile, "setBackgroundColor",
                if (calls.number != null) CALLS_COLOR else QUIET_COLOR
            )

            val settings = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            val packages = context.packageManager
            val messagesApp = Telephony.Sms.getDefaultSmsPackage(context)
                ?.let(packages::getLaunchIntentForPackage)
                ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)
            val phoneApp = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
                ?.let(packages::getLaunchIntentForPackage)
                ?: Intent(Intent.ACTION_DIAL)
            bindNoticeTap(context, views, R.id.widget_texts_tile, 30, if (allowed) messagesApp else settings)
            bindNoticeTap(context, views, R.id.widget_calls_tile, 31, if (allowed) phoneApp else settings)
        }

        private fun bindDetail(views: RemoteViews, id: Int, detail: String?) {
            views.setViewVisibility(id, if (detail == null) View.GONE else View.VISIBLE)
            views.setTextViewText(id, detail.orEmpty())
        }

        private fun bindNoticeTap(context: Context, views: RemoteViews, tileId: Int, reqCode: Int, intent: Intent?) {
            val tap = if (intent == null) {
                openIntent(context, reqCode, "start")
            } else {
                PendingIntent.getActivity(
                    context, reqCode, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            views.setOnClickPendingIntent(tileId, tap)
        }

        private fun bindTile(views: RemoteViews, numberId: Int, labelId: Int, tile: WidgetTileContent) {
            if (!tile.number.isNullOrBlank()) {
                views.setViewVisibility(numberId, View.VISIBLE)
                views.setTextViewText(numberId, tile.number)
            } else {
                views.setViewVisibility(numberId, View.GONE)
            }
            views.setTextViewText(labelId, tile.label)
        }
    }
}
