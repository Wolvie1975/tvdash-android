package io.github.wolvie1975.tvdash.test

import android.app.Notification
import android.content.Context
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class NoticeCounts(
    val unreadTexts: Int,
    val missedCalls: Int,
    val latestCaller: String?
)

internal fun defaultMessagesPackage(context: Context): String? =
    Telephony.Sms.getDefaultSmsPackage(context)

class NoticeWatcher : NotificationListenerService() {
    companion object {
        private val currentCounts = MutableStateFlow<NoticeCounts?>(null)
        internal val counts = currentCounts.asStateFlow()
    }

    override fun onListenerConnected() {
        refresh()
    }

    override fun onListenerDisconnected() {
        currentCounts.value = null
    }

    override fun onDestroy() {
        currentCounts.value = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        refresh()
    }

    private fun refresh() {
        val messagesPackage = defaultMessagesPackage(this)
        val phonePackage = getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        val active = activeNotifications ?: return
        val messages = active.filter { it.packageName == messagesPackage && it.isIndividualNotice() }
            .map { it.notification }
            .filter { it.category == Notification.CATEGORY_MESSAGE || it.extras.containsKey(Notification.EXTRA_MESSAGES) }
        val calls = active.filter {
            it.packageName == phonePackage && it.isIndividualNotice() &&
                it.notification.category == Notification.CATEGORY_MISSED_CALL
        }
        val latestCaller = calls.maxByOrNull { it.postTime }?.notification?.extras
            ?.getCharSequence(Notification.EXTRA_TITLE)?.toString()

        val updated = NoticeCounts(
            unreadTexts = messages.sumOf { messageCount(it) },
            missedCalls = calls.sumOf { it.notification.number.coerceAtLeast(1) },
            latestCaller = latestCaller
        )
        if (currentCounts.value != updated) {
            currentCounts.value = updated
            EventLog.record("Notifications: Messages count=${updated.unreadTexts}, Phone missed=${updated.missedCalls}")
        }
    }

    private fun StatusBarNotification.isIndividualNotice(): Boolean =
        notification.flags and Notification.FLAG_GROUP_SUMMARY == 0

    private fun messageCount(notification: Notification): Int {
        if (notification.number > 0) return notification.number
        // A MessagingStyle notification can carry several messages for one chat.
        val messages = notification.extras.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Bundle::class.java)
        return (messages?.size ?: 0).coerceAtLeast(1)
    }
}
