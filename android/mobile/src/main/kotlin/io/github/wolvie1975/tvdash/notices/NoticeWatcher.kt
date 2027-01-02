package io.github.wolvie1975.tvdash.notices

import android.app.ActivityOptions
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.session.MediaSessionManager
import android.provider.Settings
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.util.Log
import android.view.Display
import io.github.wolvie1975.tvdash.widget.TvdashWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class NoticeCounts(
    val connected: Boolean = false,
    val unreadTexts: Int = 0,
    val latestTextSender: String? = null,
    val latestTextTime: String? = null,
    val missedCalls: Int = 0,
    val latestCaller: String? = null,
    val latestCallTime: String? = null
)

internal data class NoticeBannerEvent(
    val id: Long,
    val isCall: Boolean,
    val senderName: String,
    val count: Int,
    val subtitle: String
)

private val noticeTimeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/**
 * Spec 9.4: NotificationListenerService counting unread texts (default Messages app)
 * and missed calls (default Phone app). Keeps only sender name, time, and count in
 * memory — never saves or logs message text.
 */
class NoticeWatcher : NotificationListenerService() {
    companion object {
        private val _counts = MutableStateFlow(NoticeCounts())
        internal val counts = _counts.asStateFlow()

        private val _bannerEvent = MutableStateFlow<NoticeBannerEvent?>(null)
        internal val bannerEvent = _bannerEvent.asStateFlow()

        private var instance: NoticeWatcher? = null
        private var eventSeq = 0L

        internal fun clearBanner() {
            _bannerEvent.value = null
        }

        internal fun openNotificationAccessSettings(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }

        internal fun openMessagesApp(context: Context, displayId: Int = Display.DEFAULT_DISPLAY) {
            val pkg = Telephony.Sms.getDefaultSmsPackage(context) ?: return
            openPackage(context, pkg, displayId)
        }

        internal fun openPhoneApp(context: Context, displayId: Int = Display.DEFAULT_DISPLAY) {
            val pkg = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage ?: return
            openPackage(context, pkg, displayId)
        }

        private fun openPackage(context: Context, pkg: String, displayId: Int) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val opts = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
            val launched = runCatching { context.startActivity(intent, opts.toBundle()) }.isSuccess
            if (!launched && displayId != Display.DEFAULT_DISPLAY) {
                runCatching { context.startActivity(intent) }
            }
        }

        /** Uses MediaSessionManager (when notification access is granted) to pause external media. */
        internal fun pauseExternalSessions(context: Context) {
            val mgr = context.getSystemService(MediaSessionManager::class.java) ?: return
            val comp = ComponentName(context, NoticeWatcher::class.java)
            runCatching {
                mgr.getActiveSessions(comp)
                    .filter { it.packageName != context.packageName }
                    .forEach { it.transportControls.pause() }
            }
        }
    }

    override fun onListenerConnected() {
        instance = this
        refresh(emitBannerFor = null)
    }

    override fun onListenerDisconnected() {
        disconnect()
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        refresh(emitBannerFor = sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        refresh(emitBannerFor = null)
    }

    private fun disconnect() {
        if (instance === this) {
            instance = null
            _counts.value = NoticeCounts(connected = false)
            TvdashWidgetProvider.refreshAll(this)
        }
    }

    private fun refresh(emitBannerFor: StatusBarNotification?) {
        if (instance !== this) return
        val messagesPkg = Telephony.Sms.getDefaultSmsPackage(this)
        val phonePkg = getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        val active = activeNotifications ?: return

        val messages = active.filter { it.packageName == messagesPkg && it.isMessageNotice() }
        val calls = active.filter {
            it.packageName == phonePkg && it.isIndividualNotice() &&
                it.notification.category == Notification.CATEGORY_MISSED_CALL
        }

        val latestMsg = messages.maxByOrNull { it.postTime }
        val latestCall = calls.maxByOrNull { it.postTime }

        val updated = NoticeCounts(
            connected = true,
            unreadTexts = messages.sumOf { messageCount(it.notification) },
            latestTextSender = latestMsg?.notification?.senderName(),
            latestTextTime = latestMsg?.postTime?.let(::formatTime),
            missedCalls = calls.sumOf { it.notification.number.coerceAtLeast(1) },
            latestCaller = latestCall?.notification?.senderName(),
            latestCallTime = latestCall?.postTime?.let(::formatTime)
        )

        val previous = _counts.value
        _counts.value = updated
        // The widget shows these too, with tvdash closed.
        if (previous != updated) TvdashWidgetProvider.refreshAll(this)

        if (previous.unreadTexts != updated.unreadTexts || previous.missedCalls != updated.missedCalls) {
            // Log counts only — never sender text or message bodies.
            Log.i("tvdash-notices", "texts=${updated.unreadTexts}, missed=${updated.missedCalls}")
        }

        if (emitBannerFor != null) {
            when {
                emitBannerFor.packageName == messagesPkg && emitBannerFor.isMessageNotice() &&
                    updated.unreadTexts > previous.unreadTexts -> {
                    val sender = updated.latestTextSender ?: "Someone"
                    _bannerEvent.value = NoticeBannerEvent(
                        id = ++eventSeq,
                        isCall = false,
                        senderName = sender,
                        count = updated.unreadTexts,
                        subtitle = "sent a text · ${updated.unreadTexts} unread"
                    )
                }
                emitBannerFor.packageName == phonePkg && emitBannerFor.isIndividualNotice() &&
                    emitBannerFor.notification.category == Notification.CATEGORY_MISSED_CALL &&
                    updated.missedCalls > previous.missedCalls -> {
                    val caller = updated.latestCaller ?: "Unknown"
                    _bannerEvent.value = NoticeBannerEvent(
                        id = ++eventSeq,
                        isCall = true,
                        senderName = caller,
                        count = updated.missedCalls,
                        subtitle = "missed call · ${updated.missedCalls}"
                    )
                }
            }
        }
    }

    private fun StatusBarNotification.isIndividualNotice(): Boolean =
        notification.flags and Notification.FLAG_GROUP_SUMMARY == 0

    private fun StatusBarNotification.isMessageNotice(): Boolean =
        isIndividualNotice() && (notification.category == Notification.CATEGORY_MESSAGE ||
            notification.extras.containsKey(Notification.EXTRA_MESSAGES))

    /** Null when blank: Android can hide the sender of a text it thinks holds a one-time code. */
    private fun Notification.senderName(): String? =
        extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() }

    private fun messageCount(notification: Notification): Int {
        if (notification.number > 0) return notification.number
        val messages = notification.extras.getParcelableArray(
            Notification.EXTRA_MESSAGES,
            android.os.Bundle::class.java
        )
        return (messages?.size ?: 0).coerceAtLeast(1)
    }

    private fun formatTime(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(noticeTimeFmt)
}
