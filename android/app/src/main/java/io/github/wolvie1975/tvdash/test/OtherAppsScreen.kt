package io.github.wolvie1975.tvdash.test

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.net.Uri
import android.provider.Telephony
import android.view.Display
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val streamingApps = listOf(
    "YouTube TV" to "com.google.android.apps.youtube.unplugged",
    "YouTube" to "com.google.android.youtube",
    "Netflix" to "com.netflix.mediaclient",
    "ESPN" to "com.espn.score_center",
    "Prime Video" to "com.amazon.avod.thirdpartyclient",
    "Apple TV" to "com.apple.atve.androidtv.appletv",
    "Disney+" to "com.disney.disneyplus"
)

@Composable
internal fun OtherAppsScreen(
    tvDisplayId: Int?,
    onTvLaunchRequested: (Int) -> Unit,
    back: () -> Unit
) {
    val context = LocalContext.current
    val apps = remember(context) {
        streamingApps.filter { (_, packageName) ->
            context.packageManager.getLaunchIntentForPackage(packageName) != null
        }
    }
    var link by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

    fun requestLaunch(label: String, displayId: Int, intent: Intent?) {
        status = launchOtherApp(context, label, displayId, intent)
        if (status == null) {
            if (displayId != Display.DEFAULT_DISPLAY) onTvLaunchRequested(displayId)
            status = "Launch requested on " + if (displayId == Display.DEFAULT_DISPLAY) "phone." else "TV."
        }
    }

    fun openLink(displayId: Int) {
        val uri = Uri.parse(link.trim()).normalizeScheme()
        if (uri.scheme !in listOf("http", "https") || uri.host.isNullOrBlank()) {
            status = "Enter a full HTTP or HTTPS link."
            return
        }
        requestLaunch("web link", displayId, Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
    }

    BackHandler(onBack = back)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Action("Back to test menu", back)
        Label("Other apps", 24)
        status?.let { Label(it, 16) }
        if (tvDisplayId == null) Label("Connect a TV to test external launches.", 16)
        if (apps.isEmpty()) Label("No supported streaming apps are installed.", 16)

        for ((name, packageName) in apps) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label(name)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (tvDisplayId != null) Action("Open on TV") {
                        requestLaunch(name, tvDisplayId, context.packageManager.getLaunchIntentForPackage(packageName))
                    }
                    Action("Open on phone") {
                        requestLaunch(name, Display.DEFAULT_DISPLAY, context.packageManager.getLaunchIntentForPackage(packageName))
                    }
                }
            }
        }

        Label("Small window over video (A1-c)")
        if (tvDisplayId != null) {
            Action("Messages (small window, keep video)") {
                val pkg = Telephony.Sms.getDefaultSmsPackage(context)
                val smsIntent = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
                val err = launchOtherApp(
                    context,
                    "Messages (bounds)",
                    tvDisplayId,
                    smsIntent,
                    bounds = Rect(1160, 80, 1880, 940)
                )
                status = err ?: "Messages requested in small window (720×860). Check if video keeps playing."
            }
        }
        Label("Streaming link")
        BasicTextField(
            value = link,
            onValueChange = { link = it },
            modifier = Modifier.fillMaxWidth().border(1.dp, Color.Gray).background(Color.DarkGray).padding(12.dp),
            textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
            singleLine = true,
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        if (tvDisplayId != null) Action("Open link on TV") { openLink(tvDisplayId) }
        Action("Open link on phone") { openLink(Display.DEFAULT_DISPLAY) }
    }
}

internal fun launchOtherApp(
    context: Context,
    label: String,
    displayId: Int,
    intent: Intent?,
    bounds: Rect? = null
): String? {
    if (intent == null) {
        EventLog.record("No launch intent for $label")
        return "$label is unavailable."
    }
    if (displayId != Display.DEFAULT_DISPLAY) {
        val tv = context.getSystemService(DisplayManager::class.java)?.getDisplay(displayId)
        if (tv?.isValid != true || DisplayWatcher.outputId != displayId) {
            EventLog.record("Launch skipped for $label: display $displayId disconnected")
            return "The TV disconnected. Reconnect it and try again."
        }
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS)) {
            EventLog.record("Launch skipped for $label: secondary activities unsupported")
            return "This device cannot launch apps on the TV."
        }
    }

    val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
    if (bounds != null) options.setLaunchBounds(bounds)
    return try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options.toBundle())
        EventLog.record("Requested $label on display $displayId${if (bounds != null) " bounds=$bounds" else ""}")
        null
    } catch (error: RuntimeException) {
        EventLog.record("Launch failed for $label on display $displayId: ${error.javaClass.simpleName}")
        when (error) {
            is ActivityNotFoundException -> "No app can open $label."
            is SecurityException -> "Android blocked opening $label on this display."
            else -> "Unable to open $label."
        }
    }
}
