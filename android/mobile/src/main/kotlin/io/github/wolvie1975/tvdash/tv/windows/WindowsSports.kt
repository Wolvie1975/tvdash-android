package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.data.StreamingApps
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val sportsDateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

@Composable
internal fun WindowsSportsPage(
    displayId: Int,
    focusedKey: String,
    onFocusKey: (String) -> Unit
) {
    val context = LocalContext.current
    var dayOffset by remember { mutableIntStateOf(0) }
    var launchError by remember { mutableStateOf<String?>(null) }
    val dateLabel = remember(dayOffset) {
        LocalDate.now().plusDays(dayOffset.toLong()).format(sportsDateFmt)
    }
    val watchServices = remember {
        StreamingApps.watchRules.mapNotNull { rule ->
            StreamingApps.catalog.firstOrNull { it.id == rule.appId }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        // Top line: Scoreboard · date ‹ ›
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                WinText("Scoreboard", size = 44, weight = FontWeight.Bold, letterSpacingSp = -1.5f)
                WinTabButton("‹", active = false, focused = focusedKey == "sp:prev",
                    onFocus = { onFocusKey("sp:prev") }) { dayOffset-- }
                WinText(dateLabel, size = 24, color = Win.Sub, weight = FontWeight.Medium)
                WinTabButton("›", active = false, focused = focusedKey == "sp:next",
                    onFocus = { onFocusKey("sp:next") }) { dayOffset++ }
            }
            WinText("Watch services (spec 9.3)", size = 20, color = Win.Muted)
        }

        launchError?.let { WinText(it, size = 20, color = Win.Live) }

        // Empty-feed notice until Postgres events DB is configured in Settings (Milestone 12).
        Column(
            Modifier.fillMaxWidth().winGlass(18).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WinText("Live scoreboard feed not configured yet", size = 28, weight = FontWeight.SemiBold)
            WinText(
                "Connect your sports events database in Settings (Milestone 12) to show live scores, channels, and automatic watch buttons.",
                size = 20,
                color = Win.Sub
            )
        }

        // Five streaming watch services (spec 9.3) so each can be tested on the TV.
        Column(
            Modifier.fillMaxWidth().winGlass(18).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            WinText("Watch services", size = 22, color = Win.Sub, weight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                watchServices.forEachIndexed { idx, app ->
                    val installed = StreamingApps.isInstalled(context, app)
                    val k = "ws:${app.id}"
                    Column(
                        Modifier.weight(1f)
                            .height(140.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (installed) app.bgColor else Win.Window)
                            .winFocusRing(focusedKey == k, radiusDp = 14)
                            .winInteractive(
                                key = k,
                                onFocus = { onFocusKey(k) },
                                onClick = { launchError = StreamingApps.launchOnDisplay(context, app, displayId) }
                            )
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        WinText("${idx + 1}", size = 16, color = if (installed) app.fgColor.copy(alpha = 0.7f) else Win.Muted)
                        val logo = app.logoRes
                        if (logo != null) {
                            Image(
                                painter = painterResource(logo),
                                contentDescription = app.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().height(48.dp).alpha(if (installed) 1f else 0.5f)
                            )
                        } else {
                            WinText(app.name, size = 24, color = if (installed) app.fgColor else Win.Text, weight = FontWeight.Bold)
                        }
                        WinText(
                            if (installed) "Open on TV" else "Install",
                            size = 16,
                            color = if (installed) app.fgColor.copy(alpha = 0.85f) else Win.Focus
                        )
                    }
                }
            }
        }
    }
}
