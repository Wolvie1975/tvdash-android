package io.github.wolvie1975.tvdash.test

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.net.Uri
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun NoticeTestScreen(
    tvDisplayId: Int?,
    overlayStatus: String?,
    scheduleOverlay: (Int) -> Unit,
    onTvLaunchRequested: (Int) -> Unit,
    back: () -> Unit
) {
    val context = LocalContext.current
    val component = ComponentName(context, NoticeWatcher::class.java)
    val counts by NoticeWatcher.counts.collectAsStateWithLifecycle()
    var includeMessenger by remember(context) { mutableStateOf(NoticeWatcher.includesMessenger(context)) }
    var messengerInstalled by remember { mutableStateOf(false) }
    var messagesPackage by remember { mutableStateOf<String?>(null) }
    var notificationAccess by remember { mutableStateOf(false) }
    var overlayAccess by remember { mutableStateOf(false) }
    var launchError by remember { mutableStateOf<String?>(null) }
    var clearStatus by remember { mutableStateOf<String?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(context) {
        notificationAccess = context.getSystemService(NotificationManager::class.java)
            ?.isNotificationListenerAccessGranted(component) == true
        overlayAccess = Settings.canDrawOverlays(context)
        messagesPackage = defaultMessagesPackage(context)
        messengerInstalled = context.packageManager.getLaunchIntentForPackage(MESSENGER_PACKAGE) != null
        onPauseOrDispose { }
    }

    fun openSetting(intent: Intent) {
        launchError = null
        runCatching { context.startActivity(intent) }.onFailure {
            launchError = "Android could not open this settings page."
            EventLog.record("Settings launch failed: ${it.javaClass.simpleName}")
        }
    }

    BackHandler(onBack = back)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Action("Back to test menu", back)
        Label("Texts and calls", 24)
        Action("Notification access") {
            openSetting(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        messagesPackage?.let { packageName ->
            Action("Messages bubble settings") {
                openSetting(Intent(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }
        if (messengerInstalled) {
            Action(if (includeMessenger) "Exclude Facebook Messenger" else "Include Facebook Messenger") {
                includeMessenger = !includeMessenger
                NoticeWatcher.setIncludesMessenger(context, includeMessenger)
            }
        }
        val current = counts
        when {
            !notificationAccess -> Label("Enable notification access for tvdash test.", 16)
            current == null -> Label("Waiting for Android to connect the listener.", 16)
            else -> {
                Label("Texts in notifications: ${current.unreadTexts}")
                if (includeMessenger) current.messengerMessages?.let {
                    Label("Messenger messages in notifications: $it")
                }
                Label("Missed calls: ${current.missedCalls}")
                current.latestCaller?.let { Label("Latest missed call: $it", 16) }
                if (!clearing && (current.unreadTexts > 0 || current.missedCalls > 0)) {
                    Action("Clear notifications") {
                        if (!clearing) {
                            clearing = true
                            clearStatus = null
                            scope.launch {
                                try {
                                    clearStatus = NoticeWatcher.clearCountedNotifications()
                                } finally {
                                    clearing = false
                                }
                            }
                        }
                    }
                    Label("Dismisses text and missed-call notifications in Android.", 14)
                }
                if (clearing) Label("Clearing notifications…", 16)
                clearStatus?.let { Label(it, 16) }
            }
        }

        Action("Display over other apps") {
            openSetting(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
        }
        if (!overlayAccess) Label("Enable overlay access to run the TV label test.", 16)
        if (tvDisplayId == null) Label("Connect a TV to test the label and Messages.", 16)
        if (tvDisplayId != null) {
            if (overlayAccess) Action("Show a label on the TV in 10 seconds") {
                scheduleOverlay(tvDisplayId)
            }
            Action("Open Messages on TV") {
                val intent = defaultMessagesPackage(context)?.let(context.packageManager::getLaunchIntentForPackage)
                launchError = launchOtherApp(context, "Messages", tvDisplayId, intent)
                if (launchError == null) onTvLaunchRequested(tvDisplayId)
            }
        }
        overlayStatus?.let { Label(it, 16) }
        launchError?.let { Label(it, 16) }
    }
}

internal suspend fun showNoticeTestLabel(context: Context, displayId: Int): String {
    val disconnected = DisplayWatcher.state.firstDifferentDisplayWithin(displayId, 10_000)
    if (disconnected || DisplayWatcher.outputId != displayId || displayId == Display.DEFAULT_DISPLAY) {
        return "TV disconnected before the label test."
    }
    if (!Settings.canDrawOverlays(context)) return "Overlay access is off."
    val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(displayId)
    if (display?.isValid != true) return "TV is unavailable."

    val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    val windowContext = context.createDisplayContext(display).createWindowContext(type, null)
    val wm = windowContext.getSystemService(WindowManager::class.java) ?: return "TV window manager is unavailable."
    val padding = (16 * windowContext.resources.displayMetrics.density).toInt()
    val view = TextView(windowContext).apply {
        text = "tvdash notification test"
        textSize = 24f
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.rgb(15, 20, 32))
        setPadding(padding, padding, padding, padding)
    }
    val layout = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        type,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.END
        x = padding
        y = padding
        alpha = windowContext.getSystemService(InputManager::class.java)
            ?.maximumObscuringOpacityForTouch?.coerceAtMost(0.8f) ?: 0.8f
        title = "tvdash notification test"
    }
    try {
        wm.addView(view, layout)
    } catch (error: RuntimeException) {
        EventLog.record("TV label rejected on display $displayId: ${error.javaClass.simpleName}")
        return "Android could not show the label on the TV."
    }
    EventLog.record("TV test label added on display $displayId")
    try {
        DisplayWatcher.state.firstDifferentDisplayWithin(displayId, 5_000)
    } finally {
        if (view.isAttachedToWindow) wm.removeViewImmediate(view)
    }
    return "TV label test finished."
}

private suspend fun kotlinx.coroutines.flow.StateFlow<TvState>.firstDifferentDisplayWithin(
    displayId: Int,
    timeoutMillis: Long
): Boolean = withTimeoutOrNull(timeoutMillis) {
    first { (it as? TvState.Connected)?.displayId != displayId }
    true
} ?: false
