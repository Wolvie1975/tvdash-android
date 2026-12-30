package io.github.wolvie1975.tvdash.test

import android.app.Notification
import android.content.Context
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class NoticeCounts(
    val unreadTexts: Int,
    val messengerMessages: Int?,
    val missedCalls: Int,
    val latestCaller: String?
)

internal const val MESSENGER_PACKAGE = "com.facebook.orca"
private const val NOTICE_PREFERENCES = "notice_test"
private const val INCLUDE_MESSENGER = "include_messenger"

internal fun defaultMessagesPackage(context: Context): String? =
    Telephony.Sms.getDefaultSmsPackage(context)

class NoticeWatcher : NotificationListenerService() {
    companion object {
        private val currentCounts = MutableStateFlow<NoticeCounts?>(null)
        internal val counts = currentCounts.asStateFlow()
        private var connectedService: NoticeWatcher? = null

        internal fun includesMessenger(context: Context): Boolean =
            context.getSharedPreferences(NOTICE_PREFERENCES, Context.MODE_PRIVATE)
                .getBoolean(INCLUDE_MESSENGER, false)

        internal fun setIncludesMessenger(context: Context, enabled: Boolean) {
            context.getSharedPreferences(NOTICE_PREFERENCES, Context.MODE_PRIVATE).edit()
                .putBoolean(INCLUDE_MESSENGER, enabled).apply()
            connectedService?.refresh()
        }

        internal suspend fun clearCountedNotifications(): String =
            connectedService?.dismissCountedNotifications()
                ?: "Notification access is unavailable."
    }

    override fun onListenerConnected() {
        connectedService = this
        refresh()
    }

    override fun onListenerDisconnected() {
        disconnect()
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        refresh()
    }

    private fun disconnect() {
        if (connectedService === this) {
            connectedService = null
            currentCounts.value = null
        }
    }

    private data class CountedNotifications(
        val messages: List<StatusBarNotification>,
        val messenger: List<StatusBarNotification>?,
        val calls: List<StatusBarNotification>
    )

    private fun countedNotifications(): CountedNotifications? {
        val messagesPackage = defaultMessagesPackage(this)
        val phonePackage = getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        val active = activeNotifications ?: return null
        val messages = active.filter { it.packageName == messagesPackage && it.isMessageNotice() }
        val messenger = if (includesMessenger(this)) {
            active.filter { it.packageName == MESSENGER_PACKAGE && it.isMessageNotice() }
        } else null
        val calls = active.filter {
            it.packageName == phonePackage && it.isIndividualNotice() &&
                it.notification.category == Notification.CATEGORY_MISSED_CALL
        }
        return CountedNotifications(messages, messenger, calls)
    }

    private suspend fun dismissCountedNotifications(): String {
        val notices = countedNotifications() ?: return "Could not read active notifications."
        val keys = (notices.messages + notices.calls).map { it.key }.toSet()
        if (keys.isEmpty()) {
            refresh()
            return "No text or missed-call notifications to clear."
        }
        try {
            cancelNotifications(keys.toTypedArray())
        } catch (error: SecurityException) {
            EventLog.record("Notification dismissal denied")
            return "Android denied notification dismissal."
        }

        // Android processes dismissal asynchronously and may keep some records.
        repeat(4) {
            delay(300)
            if (connectedService !== this) return "Notification access was disconnected."
            val remaining = countedNotifications() ?: return "Could not verify dismissal."
            publishCounts(remaining)
            if ((remaining.messages + remaining.calls).none { it.key in keys }) {
                EventLog.record("Cleared ${keys.size} text and missed-call notification records")
                return "Text and missed-call notifications cleared."
            }
        }
        EventLog.record("Android retained a text or missed-call notification after dismissal")
        return "Android still reports some of those notifications."
    }

    private fun refresh() {
        if (connectedService !== this) return
        countedNotifications()?.let(::publishCounts)
    }

    private fun publishCounts(notices: CountedNotifications) {
        val (messages, messenger, calls) = notices
        val latestCaller = calls.maxByOrNull { it.postTime }?.notification?.extras
            ?.getCharSequence(Notification.EXTRA_TITLE)?.toString()

        val updated = NoticeCounts(
            unreadTexts = messages.sumOf { messageCount(it.notification) },
            messengerMessages = messenger?.sumOf { messageCount(it.notification) },
            missedCalls = calls.sumOf { it.notification.number.coerceAtLeast(1) },
            latestCaller = latestCaller
        )
        if (currentCounts.value != updated) {
            currentCounts.value = updated
            val messengerCount = updated.messengerMessages?.let { ", Messenger count=$it" }.orEmpty()
            EventLog.record("Notifications: Messages count=${updated.unreadTexts}, Phone missed=${updated.missedCalls}$messengerCount")
        }
    }

    private fun StatusBarNotification.isIndividualNotice(): Boolean =
        notification.flags and Notification.FLAG_GROUP_SUMMARY == 0

    private fun StatusBarNotification.isMessageNotice(): Boolean =
        isIndividualNotice() && (notification.category == Notification.CATEGORY_MESSAGE ||
            notification.extras.containsKey(Notification.EXTRA_MESSAGES))

    private fun messageCount(notification: Notification): Int {
        if (notification.number > 0) return notification.number
        // A MessagingStyle notification can carry several messages for one chat.
        val messages = notification.extras.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Bundle::class.java)
        return (messages?.size ?: 0).coerceAtLeast(1)
    }
}
