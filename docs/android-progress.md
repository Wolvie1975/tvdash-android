# Android development progress

Updated 2026-12-31. The project moved out of the `tvdash` repo on 2026-12-27. Earlier commits named below are in that repo. See the [build spec](android/android-build-spec.md)
and [external-display test plan](android-test-app-spec.md).

## Resume here

**Active: UI update (`Feature/ui-update`).** Building from
[`ui-update/ui-update-build-spec.md`](ui-update/ui-update-build-spec.md), one step of section 3 at a time.
Starting with **Part C (phone-only updates)**.

- **Phone Collections page (not yet tried on the Pixel):** each tile has its Plex collection poster at the
  right, 72 × 108 dp, with the name at 15 sp on up to three lines. Watched counts were always 0 because Plex
  leaves them out of the collection list. `PlexSession::collection_watched_count` now reads each collection's titles.
  Until a count is in, the tile shows only the total. The monitor's Collections page still shows 0 and can use the same call.
- **Step C1 (committed `2bf1518`, verified on Pixel):**
  - Rust bridge (`crates/media/src/plex.rs`, `crates/mobile/src/lib.rs`): added
    `PlexClient::recently_added_count(since_epoch)` (movie `type=1` `totalSize` with
    `X-Plex-Container-Size=0` + show `type=4` paginated distinct `grandparentRatingKey`s,
    skipping music/photos) with unit test `recently_added_count_dedupes_seasons_and_skips_music`;
    exported `PlexSession::recently_added_count`; added `glyph` to `WeatherInfo`,
    `HourForecast`, and `DayForecast` using `weather::weather_glyph` (days always day-mode).
  - Phone Start counts (`data/TileCounts.kt`, `data/SportsStore.kt`,
    `phone/metro/MetroStyle.kt`, `phone/PhoneModel.kt`, `phone/metro/StartScreen.kt`,
    `phone/metro/ScoreboardScreen.kt`, `phone/PhoneActivity.kt`):
    added optional `count` (44 sp light, top right) and merged TalkBack `contentDescription`
    to `MetroTile`; added `SportsStore.today` flow and shared `SportsStore.isLive`;
    persisted cached `libraryNewCount` and refreshed at most every 15 min on Start;
    refreshed today's scores on Start with `repeatOnLifecycle(STARTED)` (60 s live / 10 min idle)
    with 5-min live / midnight today expiry after failures.
- **Step C2 (committed `0138ef5`, verified on Pixel):**
  - Copied all 11 white weather vector drawables into `res/drawable/ic_weather_*.xml`.
  - Added `data/WeatherIcons.kt` mapping `weather_glyph` ids to drawables and short labels.
  - Updated `InformationScreen.kt` (72 dp icon under **check now**; 26 dp icon in 40 dp column
    between 92 dp time/day and temperature on **next hours** and **5 days**) and
    `StartScreen.kt` (`41° · cloudy` subtitle + 42 dp icon at bottom right on **information**).
- **Step C3 (verified on Pixel):**
  - Updated `widget_wide.xml` and `widget_tall.xml` row of three using `FrameLayout` +
    `layout_gravity` (number top left, label bottom left, 30 dp weather icon top right on Info).
  - Added `widget/WidgetTileRules.kt` with age/expiry rules (45 min live, midnight today, 24 h
    library, 45 min Leaf, 6 h weather), worked-out Leaf %, and narrow-width icon hiding.
  - Replaced `WidgetSnapshot`'s legacy `infoLine`/`gamesLine` fields with per-source values and
    timestamps in `TvdashWidgetProvider.kt`.
  - Added `widget/WidgetRefreshJobService.kt` (periodic 30 min `JobScheduler`, 20 s timeout,
    reads accounts from storage without starting `PhoneActivity`/`PlaybackService`), registered
    in `AndroidManifest.xml`, and scheduled in `onEnabled`/`onUpdate` (cancelled in `onDisabled`).
  - Wired `PhoneActivity.kt` to save the new snapshot fields.
- **Widget clock and alarm row (built, not yet tested on the Pixel):** top row of the tall widget from
  470 dp high, in `widget_tall.xml`, `TvdashWidgetProvider.kt` and `WidgetTileRules.resolveAlarm` (spec 11.5).
- **Part C complete.**
- **Step A1 (in progress, paused):**
  - Updated `android/app` test app for checks `a` (taskbar forward to `TvActivity`), `c` (Messages `setLaunchBounds` small window), `e` (black screen toggle), `f` (full screen ↔ corner `SurfaceView` animation), and `2.4` (`MediaSessionManager.getActiveSessions` pause button).
  - Results logged in [android-test-results.md](android-test-results.md):
    - **a** (open from TV taskbar): **Pass**
    - **b** (Netflix then back via taskbar): **Pass**
    - **c** (Messages small window over video): **Fail** — Android 17 Desktop mode ignored `setLaunchBounds` and opened Messages in `mode=fullscreen` with `visible=false` behind `TvActivity`. Per spec section 3, Messages will open full screen.
    - **d** (unplug / plug in 5× during video): **Pass**
    - **e** (black phone screen keeps TV on): **Pending**
    - **f** (full screen ↔ corner `SurfaceView`): **Pass**
    - **2.4** (pause active streaming media): **Pending**
  - **Decision:** Since **a**, **b**, **d**, and **f** passed, proceed with **`TvActivity` as one normal Android window** in **Step A2**.
  - **Step A2 (committed `e613aff`, verified on Pixel + Vizio, 2027-01-01):**
    - `AndroidManifest.xml`: switched `TvActivity` to `launchMode="singleTask"` and added `POST_NOTIFICATIONS`.
    - `tv/TvActivity.kt`: promoted `TvActivity` to the single normal Android window on the TV (calls `requestFullscreenMode`, hides system bars, initializes `AppSettings`/`InfoStore`/`PlaybackService`, brings up `PhoneActivity` on `Display.DEFAULT_DISPLAY`, closes when `TvState` drops or moves to the phone). Removed `TvPresentation`.
    - `phone/PhoneActivity.kt` & `under/UnderTvScreen.kt`: forwarded launcher icon opens on an external display straight to `TvActivity` (then `finish()`), replaced `TvPresentation` calls with `openTvActivity`, removed `tvHiddenByApp` and dismissing the TV layer when a streaming app launches (still pauses Plex playback cleanly).
    - `display/TvReturnNotification.kt`: added a low-importance ongoing notification (`"tvdash is on the TV"`) with a **"Back to tvdash"** action (`PendingIntent` with `setLaunchDisplayId`, exempt from `BAL_BLOCK`) shown while connected and cancelled on disconnect/quit.
    - **TV player overlay fix (verified on Pixel + Vizio):** `TvScaledSurface` in `tv/windows/WindowsTheme.kt` always painted an opaque `Win.Bg` background over the `SurfaceView` even when `WindowsTvPlayer` passed `Color.Transparent`, hiding the video whenever the dock was visible; and `WindowsTvPlayer`'s 4 s auto-hide timer was a stub so the dock never hid. Added `backgroundColor` param to `TvScaledSurface` and wired `onHideDock` in `TvActivity.kt`.
  - **Direction change (2027-01-01):** Improve the existing Desktop/TV app (`tv/windows/`) instead of replacing it with the Material rewrite. Overarching goal: **make the phone part of the dual screen actually work better.**
  - **Polish queue (in order):**
    1. **Player startup & controls (committed `6d2e900`):** added `PlaybackService.isBuffering`, centered `BufferingIndicator` showing `"Loading…"` / `"Buffering…"` + stream mode (`Direct Play` / `Converting`), kept dock visible while buffering, and added Left/Right + Enter keyboard navigation across dock buttons in `WindowsPlayer.kt` / `TvActivity.kt`.
    2. **TV Collections watched counts (committed `968e6a5`, verified on Pixel + Vizio):** `WindowsCollections.kt` now fetches `PlexSession::collectionWatchedCount` concurrently (`Semaphore(4)`), shows `"N titles"` until each count arrives, updates tiles/hero/detail `CollectionRecord`, and fixes progress bars.
    3. **Easier return to `tvdash` (committed `6652205`, verified on Pixel + Vizio):** `PhoneActivity` now requests `POST_NOTIFICATIONS` once on TV connect so the ongoing **"Back to tvdash"** notification posts automatically without digging into App Info.
    4. **Weather icons & visual polish (verified on Pixel + Vizio, 2027-01-01):** added `WeatherIcons` drawables to `WindowsInformation.kt` headline, hourly row, and 5-day strip, and switched the Leaf charging ring to `WidgetTileRules.estimateLeafPct`.
    5. **Reliability & security (committed `a621ec4`):**
       - Moved the MyNewsFeed scores SQL password out of plain-text `tvdash_settings` into AES-256-GCM encrypted storage in `PlexCredentials.kt` (auto-migrating and deleting legacy `sports_db_url` in `AppSettings.init`, and updating `WidgetRefreshJobService.kt` to read from `PlexCredentials`).
       - Exposed `PlaybackService.plexBusy`, `plexError`, and `onRequestRetry` from `PhoneModel`, and updated `WindowsHome.kt` to show connecting/error status and a focusable **Retry** button directly on the TV when Plex isn't connected.
    6. **All Sections grid & animation (committed `eb7d976`, verified on Pixel + Vizio, 2027-01-01):** replaced the empty icon cards with v1-style 4-over-3 live mini-previews (`WindowsAllSections.kt`) over the dimmed backdrop, with centered titles + live subtitles (`Home`, `Apps`, `Information`, `Library`, `Collections`, `Sports`, `Settings`), thick white focus ring + `1.04×` scale animation, and smooth open/close fade+scale transition in `TvActivity.kt`.
    7. **Accessible under-TV phone (verified on Pixel + Vizio, 2027-01-01):** kept system bars visible (`setImmersiveBars(false)` + `systemBarsPadding()`) while connected so the phone stays freely usable without pausing the TV, added companion remote controls (**-10s / Play-Pause / +30s / Stop / TV**) on tap in `UnderTvScreen.kt`, added weather icon, and switched the Leaf card to `WidgetTileRules.estimateLeafPct`.
    8. **Flip board screensaver (built, not tested on the Pixel + Vizio yet):** the TV's trading windows are replaced by a station board, and the phone under it turns into a flip clock (`saver/`, UI spec 5.11). The mouse now restarts the idle wait, a key that closes the screensaver does nothing else, it also shows over a paused video, and it stays off while another app is on the TV.
    9. **Under-TV phone layout adjustment (verified on Pixel + Vizio, 2027-01-01):** moved Leaf charging into the main left window (green bar/label when idle, compact pill in the **Now playing** header while playing) and turned the entire lower-right card into a large, high-contrast **"Show on TV"** button.
  - **Next (resume here):** item 9 is verified and committed on `Feature/ui-update`. Item 8 (flip board screensaver) still needs Jason's check on the Pixel + Vizio when convenient.

**Milestone 14 (final milestone) is built and verified on the Pixel + TV.**
Added:
- **tvdash adaptive launcher icon** (`ic_launcher.xml`, `ic_launcher_round.xml`,
  `ic_launcher_background.xml`, `ic_launcher_foreground.xml`): midnight navy
  circle glow with a blue media pane + play glyph and two small teal/mint panes
  echoing the TV/under-TV windows layout. Wired into `AndroidManifest.xml`.
- `WindowsOpeningOverlay.kt` — TV startup animation faithful to spec 6.1
  (3.4 s single clock: radial glow, rising/filling clock ring, 7 tinted section
  windows flying into a 4-over-3 grid, Home expanding while ring flies to the
  top-right clock; any key/click skips) + **Preview opening** row in TV Settings › Display.
- Phone `StartScreen.kt` subtle flip-in entrance on fresh start (respects
  `AppSettings.startupAnimation`).
- Inline TV **Settings → Accounts** editors for **Nissan Leaf** URL (defaulting
  to `https://616home.tailbf31bc.ts.net/dashboard/` with `leaf_url_v2` key, live
  `leafStatus`, and `HttpURLConnection` JSON fallback) and **MyNewsFeed scores**
  SQL Server password (ready for wiring `tvdash-events`).
On 2026-12-30, Jason confirmed the TV opening animation and live Leaf charging
data both work on hardware. All 14 milestones are complete.

**Live sports (`tvdash-events` SQL Server) is built and verified on the Pixel + TV.**
Added `tvdash-events` to `crates/mobile/Cargo.toml`, exported
`fetch_scoreboard_games(password, day_iso)` in `crates/mobile/src/lib.rs`
using `EventsConfig::default()` (`192.168.1.100:1433`, `WebScraper`,
`mynewspaper_web`, `trust_cert: true`), added `data/SportsStore.kt`, and
upgraded `WindowsSports.kt` and `ScoreboardScreen.kt` to display live scores,
broadcast channels, and automatic **Watch on …** buttons. On 2026-12-30, Jason
rebuilt the Rust bridge and confirmed live sports display on hardware.

**Signed release build note:** release builds currently sign with the debug
keystore so nothing secret lives in git. To create a personal release keystore
later (never commit `.jks` or passwords), generate it outside the repo with
`keytool -genkeypair -v -keystore ~/.android/tvdash-release.jks -alias tvdash -keyalg RSA -keysize 2048 -validity 10000`.

**Milestone 13 is built and verified on the Pixel + TV.** Added:
- `WindowsScreensaver.kt` — TV idle screensaver inside `TvPresentation` /
  `TvActivity` (5 floating windows swapping sides every 5 min with ±14 dp
  drift, night dimming, key/mouse dismiss ignoring first 1 s, plus **Preview
  screensaver** row in TV Settings › Display).
- `TvdashDreamService.kt` — Android `DreamService` phone screen saver (big
  drifting day/time/weather on pure black, night dim, rotating bottom ticker
  showing count-only unread texts, openable from Settings › Look › Screen saver).
- `TvdashWidgetProvider.kt` + `widget_wide.xml` / `widget_tall.xml` +
  `widget_scrim.xml` + `tvdash_widget_info.xml` — responsive Home Screen widget
  (`tvdash`) switching between Wide and Tall layouts when resized, preserving
  its last good Plex snapshot, with top-cropped backdrop + dark scrim, **games**
  tile, direct-launch **app logo tiles**, and deep-link routing into `PhoneActivity`.
- Also wired the **sports** tile on phone `StartScreen.kt` (respecting
  `Settings › Sports › Show games tile`).
On 2026-12-30, Jason confirmed Milestone 13 looks good. Next: **Milestone 14**
(Openings, app icon, first run, missing states, signed build).

**Milestone 12 is built and verified on the Pixel + TV.** Added shared
persisted `AppSettings.kt` (no UI switcher — Windows is always TV, Metro is
always phone), `WindowsSettings.kt` (glass frame with 8 colored cards: Display,
Accounts, Apps, Sports, Playback, Phone under the TV, About, Quit tvdash with
confirm dialog, plus inline TV weather city search), and `SettingsScreens.kt`
(`MetroSettingsScreen` with 8 pages: Accounts, Playback, Apps, Sports, TV
screen, Under the TV, Look, About — including weather city search handling
`"City, ST"`, Leaf URL, MyNewsFeed scores URL, accent color presets, Screen
saver shortcut, and Show games tile toggle). Wired `onQuit` from `TvPresentation`
to `PhoneActivity.exitApp()`. On 2026-12-30, Jason confirmed Milestone 12 works.
Next: **Milestone 13** (Home Screen widget + both screensavers).

**Milestone 11 is built and verified on the Pixel + TV.** Ported the
hardware-tested `NoticeWatcher` (`NotificationListenerService` for default
Messages and Phone apps, never storing or logging message text) into
`:mobile`, registered it in `AndroidManifest.xml`, and added:
- TV top nav unread pills + blue clock ring + 5 s non-focusable slide-in bar
  (`M` or click opens Messages/Phone).
- `UnderTvScreen` `"N unread"` clock title badge + 10 s text/call takeover
  showing `"[count] unread message(s)"` / `"[count] missed call(s)"`.
- Phone **Start** `#00756B` texts and `#333333` missed-calls row under the big
  Resume tile (only shown when > 0).
- **Settings → Texts and calls** row to open Android's Notification Access page.
- `NoticeWatcher.pauseExternalSessions` wired into `Show on TV`.
- Added transparent PNG **streaming app logos** for all 12 apps (including
  Jason's **ESPN** logo and **YouTube Music**) in `res/drawable-nodpi/`, wired
  them into TV **Home**, **Apps** (with large faded background logo on hover),
  **Sports**, and phone **Apps**, and adjusted Hulu / Fandango / ESPN / Prime
  tile backgrounds for crisp contrast.
On 2026-12-30, Jason enabled Notification Access in Android 17 and confirmed
Milestone 11, the app logos, YouTube Music, and the hover background logo all
look good. Next: **Milestone 12** (Settings on both).

**Milestone 10 is built and verified on the Pixel + TV.** Added `<queries>`
entries for all 11 streaming apps in `AndroidManifest.xml`,
`StreamingApps.kt` (confirmed Pixel 11 package names, last-used tracking,
Play Store fallback, and spec 9.3 watch-service priority rules),
`WindowsApps.kt` (6×2 TV shelf with brand glow), `AppsScreen.kt` (Metro phone
Apps with large last-used tile + 3-across grid), `WindowsSports.kt` and
`ScoreboardScreen.kt` (date switcher + all 5 watch services launchable on TV;
live scoreboard DB config lands in Milestone 12). Launching an external app on
the TV pauses playback and dismisses `TvPresentation`; **`Show on TV`** is
integrated beside the date on `UnderTvScreen.kt` and sends
`KEYCODE_MEDIA_STOP` + `AUDIOFOCUS_GAIN` to stop external media. Wired `Apps`,
`Sports`, and real `Last used` 2×2 launcher tiles on TV **Home**. On
2026-12-30, Jason confirmed Milestone 10 works. Next: **Milestone 11**
(Texts and calls on both).

**Milestone 9 is built and verified on the Pixel + TV.** Added `tvdash-widgets`
and `reqwest` to `crates/mobile/Cargo.toml` and exported `geocode_place`,
`fetch_weather` (Open-Meteo), `fetch_alerts` (NWS), and `fetch_leaf_charge`
(`my_dashboard`). Added shared `InfoStore.kt` (10 min refresh from
`PhoneActivity`), `WindowsInformation.kt` (advisory banner, headline,
temperature/rain chart with dotted now line, hourly boxes, 5-day strip, and
`Leaf · charging` ring/alarm window), `InformationScreen.kt` (Metro phone info
with `check now` and `alarm on/off`), and wired live weather + Leaf into the
TV top nav bar and `UnderTvScreen.kt` (showing `Tonight` when Leaf is not
charging). On 2026-12-30, Jason confirmed Milestone 9 looks good. Next:
**Milestone 10** (Apps and Sports on both, watch buttons).

**Milestone 8 is built and verified on the Pixel + TV.** Rebuilt
`UnderTvScreen.kt` as the sideways **small windows** display (spec 7):
large `Now playing` (138 sp minutes left, end time / paused, title, bar) or
`Date` (112 sp 12-hour `h:mm a` clock) window on the left, `Now` (44 sp
`h:mm a`) / `Weather` and `Leaf` windows on the right, 38 dp tinted title
bars with 12 dp squares, tap-to-reveal 5 s Play/Pause overlay, and ±6 dp
burn-in shift every 3 min. Wired landscape lock, immersive system bars, and
`FLAG_KEEP_SCREEN_ON` (only while connected) in `PhoneActivity.kt`. On
2026-12-30, Jason confirmed Milestone 8 looks good. Next: **Milestone 9**
(Information on both, Leaf, weather).

**Milestone 7 is built and verified on the Pixel + TV.** Added
`winInteractive` (`PointerEventPass.Initial` hover + `pressed && !previousPressed`
click with `rememberUpdatedState`), `heroTitleSize` scaling, `AvatarImage`
circular cast/crew headshots (`fetch_person_thumb` / `person_thumb_bytes`),
`LibraryItem.backdrop`, and `Semaphore(4)` concurrency cap in `PosterImage.kt`.
Built `WindowsLibrary.kt` (Movies / TV Series tabs with Continue Watching
first, remembered tab across navigation, yellow active tabs, **Browse all**
7×4 grid, 8-across letter items), `WindowsDetails.kt` (v1-matched Movie page
with `1920×1080` widescreen `art` backdrop, 400 ms auto-retry + `Retry` button,
and Show page with mouse-wheel scrollable Seasons and Episodes), and
`WindowsCollections.kt` (6×4 Collections grid + Collection detail). Replaced
`Crossfade` and alpha zoom overlay with direct swaps to eliminate frozen
layers in `TvPresentation`, suppressed nav preview on active/clicked tab, and
guarded `startService` in `PhoneActivity` against
`BackgroundServiceStartNotAllowedException`. On 2026-12-30, Jason confirmed
Milestone 7 looks good on the monitor. Next: **Milestone 8** (Phone under the TV).

**Milestone 6 is built and verified on the Pixel + TV.** Added the Windows TV
dashboard under `tv/windows/` (`WindowsTheme.kt` with 1920×1080 even scaler for
1080p/4K, `WindowsNav.kt` with 104 px top nav, active pill, hover previews,
reliable `PointerEventPass.Initial` press handling, and 4+3 **All sections**
grid, `WindowsHome.kt` matching v1 with hero + Resume / Movie page / From start
and 3-column bottom glass panel for Continue watching 5, Just added 2, and Last
used 2×2 placeholder, and `WindowsPlayer.kt` with full-resolution `SurfaceView`,
1240-wide dock, and clock ring). Added widescreen `art` backdrop loading
(`fetch_backdrop_path` / `backdrop_bytes`) and `recently_added` in the Rust
bridge, `Retry Plex` / error display on `UnderTvScreen`, and fixed
`BackHandler` crash inside `TvPresentation`. On 2026-12-30, Jason confirmed
Milestone 6 looks good on the monitor. Next: **Milestone 7** (Windows Library,
Browse all, Movie, Show, Collections).

**Milestone 5 is built and verified on the Pixel.** Built `MetroPlayerScreen`
with upright (video on top below status bar, tappable seek bar, Metro control
tiles including **mini** PiP, and up-next list) and sideways (full-screen
immersive video, auto-hiding controls after 4 s, clock and Exit icon) layouts
sharing one persistent `SurfaceView` via `movableContentOf` so rotating never
restarts playback. Locked non-player screens upright, enabled
`supportsPictureInPicture` in `AndroidManifest.xml`, added `durationMs` /
`seekTo` to `PlaybackService`, and defaulted `Metro.Accent` tile subtitles to
`#E0F4FC` for crisp contrast. On 2026-12-30, Jason confirmed Milestone 5 looks
great on the Pixel. Next: **Milestone 6** (Windows drawing on the TV, nav,
zoom test, All sections, Home, player).

**Milestone 4 is built and verified on the Pixel.** Added library, movie,
show, season, episode, collection, poster, and scrobble bindings in
`crates/mobile/src/lib.rs` (plus `fetch_poster_path` in
`crates/media/src/plex.rs`, removed unused `Stream.id` so string IDs don't
break deserialization, and added `tvdash-core` in `crates/mobile/Cargo.toml`).
Built the Metro phone UI under `phone/metro/` (`MetroStyle.kt`,
`PosterImage.kt`, `StartScreen.kt`, `LibraryScreens.kt`, `DetailScreens.kt`,
`CollectionScreens.kt`, `PlaceholderScreens.kt`) and wired full route
navigation, bottom bar, and Canvas Exit icon in `PhoneActivity.kt` and
`PhoneModel.kt`. On 2026-12-30, Jason verified Start, Library, Browse all,
Letters, Movie detail, Show → Season (*2 Broke Girls*, fixed Compose
`scrollToItem` deadlock), and Collections (*Anne Hathaway collection → Love &
Other Drugs*). Cross-device resume check with v1 can be confirmed anytime.
Next: **Milestone 5** (phone player, upright and sideways).

**Milestone 3 is built and verified on the Pixel.** Added stream codec/profile
deserialization and `plan_stream` / `stop_transcode` in
`crates/media/src/plex.rs`, exposed them through `crates/mobile/src/lib.rs`,
added `androidx.media3:media3-exoplayer-hls:1.11.0`, added `DeviceCodecs`
(`MediaCodecList` probe), and updated `PlaybackService`, `PhoneModel`, and
`PhoneActivity` to choose Direct Play vs. Plex HLS transcoding (and show
`Direct Play` or `Converting (...)` under the player title). Added
`X-Plex-Client-Profile-Extra` (`video.profile=baseline|main|high`, 8-bit,
level 4.1) to prevent Plex from emitting unsupported `avc1.F40028` High 4:4:4
streams, `force_transcode` fallback on Direct Play HTTP 416, `offset=<seconds>`
for mid-stream HLS resumes, `DefaultLoadControl` (`15–50 s` buffer, `2 s`
playback / `4 s` rebuffer), and generation-based cancellation in `PhoneModel`.
HLS targets `8000 kbps` (`videoQuality=75`) on the phone and `12000 kbps`
(`videoQuality=80`) on the TV while keeping local Direct Play unrestricted. On
2026-12-30, normal titles (`Meg 2: The Trench`, `Douglas Is Cancelled`,
`The 33`, `Little Women`, `Chuck`, `The Assessment`) played as Direct Play.
*The Wandering Earth* (`sub:pgs`) and *Digger* (HTTP 416 → HLS fallback) both
start and play at their resume positions, with periodic play/pause buffering
to investigate on the Plex server dashboard (transcode speed / hardware accel /
segment duration). Next: **Milestone 4** (Metro style, Start, Library, movie,
show, season, collections).

**Milestone 2 is built and verified on the Pixel + TV.** Added
`DisplayWatcher`, `PlaybackService` (single `ExoPlayer` + `MediaSessionService`
owning Plex timeline reporting and synchronous surface handoff), `TvActivity`
and `TvPresentation` (plain Home and player), `UnderTvScreen`, and the 2 s
settle + 30 s TV-off countdown (`BatteryManager.EXTRA_PLUGGED`). `PhoneModel`
and `PhoneActivity` now use `PlaybackService` instead of `PhonePlayback`
(removed). Added `androidx.media3:media3-session:1.11.0` to `:mobile`. On
2026-12-29, Jason confirmed `:mobile` builds, runs, and reacts as expected on
the Pixel and TV. Next: **Milestone 3** (stream choice and conversion for DTS,
TrueHD, and picture subtitles).

**Milestone 1 is complete and verified on the Pixel.** Jason built the ARM64
Rust library and generated the UniFFI Kotlin bindings. Gradle compiled the real
bindings and assembled the signed ARM64 release. The Pixel accepted the APK
and started `io.github.wolvie1975.tvdash`. Jason granted local network access
and linked Plex at `plex.tv/link` using a computer browser. The phone's
browser had handed the link off to the Plex app. The production app then showed
Continue Watching with six visible resume indicators. The initial HTTP 500 on
Direct Play was traced to `discover_secure` skipping the local LAN HTTP
fallback (`http://192.168.1.100:32400`) and falling through to Plex Relay
(`104-237-133-7.<hash>.plex.direct:8443`). Allowing private/link-local LAN
HTTP fallback in `crates/media/src/plex.rs`, removing the global `https_only`
flag in `crates/media/src/lib.rs`, and overriding
`rustls-platform-verifier`'s `network_security_config.xml` (which had
`cleartextTrafficPermitted="false"`) resolved the issue: Jason confirmed the
previously failing title (`/library/parts/42768/1753583438/file.mp4`) plays
directly over `192.168.1.100:32400`. Temporary logging was removed from
`PhonePlayback.kt`. On 2026-12-29, Jason rebuilt/installed the cleaned release
and confirmed resume across pause and reopen. The hardware test app remains in
`:app`.
See [the Milestone 1 build and test instructions](android/android-build-spec.md#milestone-1-build-and-test).

**Step 8 is installed and hardware-tested.** The signed release
from commit `82df8ba` built and opened on the Pixel 11 over wireless ADB.
Android found the listener service, and Google Messages and Google Phone were
the default apps. Open **Test menu → Texts and calls**. Enable notification
access and verify the counts by receiving texts and a missed call, then reading
a chat. The counts reflect active notifications. Enable **Display over other
apps** separately to test the timed TV label over YouTube TV and Netflix.
Notification access and the initial listener snapshot were verified. Receipt raised the count. **Clear
notifications** dismissed the Messages record after it was no longer a
conversation bubble and the count returned to zero. A later two-chat test confirmed the total of four and that the count dropped after reading one chat. The missed-call test
raised the counter to one, then to two when Google Phone posted an older
missed call as well. Jason confirmed the expected caller name was displayed.
**Clear notifications** dismissed both missed-call records. The count returned
to zero and the caller name disappeared. The TV label appeared over YouTube
after closing the Android Settings window on the Vizio. It also appeared over
Apple TV, and Jason confirmed playback stayed smooth during the label. YouTube TV
and Netflix both passed the timed overlay check without interrupting playback. The installed update adds a direct
shortcut to the default Messages app’s bubble settings and an opt-in Messenger
counter. Facebook Messenger is installed on the Pixel. Jason confirmed that receiving
a message raised its count and reading it lowered the count.
See the [external-display test spec](android-test-app-spec.md#6-tests).

**Step 7.** Commit `d0f83a7` added the **Test menu → Other apps**
page for opening installed apps and web links on the phone or TV. Launching on the
TV pauses the test video and clears its window. **Show on TV** restores the test
screen.

**Preferred setup.** Use **Desktop + Presentation** for the Vizio, with the
mouse as the primary input. **Show on TV** is an accepted manual start when
needed. Select **external audio** on the Pixel if media plays through the phone
speaker.

**Verified.** The ten-minute 1080p/60 Hz playback test passed. Five Desktop
reconnects kept the same app process, and the TV first frame was within 8 ms of
the saved position each time. YouTube TV opened the intended channel from a
copied link on the Vizio. YouTube TV, YouTube, Netflix and Disney+ all had
verified HDMI audio.

**Picture exceptions.** Turning off **HDR Playback** in the Netflix app
improved its washed-out picture. Disney+ showed artifacts in *Captain America:
Civil War* in Desktop mode. The same scene looked clean on the Pixel and on the
Vizio in Mirror mode. The underlying causes remain open.

**Checks still open.** Exact phone-side handoff timing was unavailable for
some reconnects. Physical keyboard focus, active-playback reconnect in Mirror
mode, and full per-app picture, sound and input checks remain open. See the
[hardware test log](android-test-results.md#streaming-app-test-summary).

**Phase 0** — On 2026-12-28, all 15 host checks and three device checks passed over USB.
The rebuilt smoke APK installed and launched on the Pixel 11. A screen capture confirmed
`Rust returned 42` in large white text on black. The verified APK is at
`~/Android/smoke.gvTSnjON/build/outputs/apk/debug/smoke-debug.apk`.

Wireless ADB was verified by reading the Pixel 11 model over Wi-Fi. Phase 0 is complete.

## External display test app

Jason accepts manual dual-screen startup after connecting a monitor. Automatic opening remains optional. Desktop with Presentation is preferred for mouse use. Use **Show on TV** when needed.

- [x] Step 1. Build and install the separate `tvdash test` project over Wi-Fi.
- [x] Step 2. Build the phone player with one Media3 playback service.
- [x] Step 3. Build, install and launch the release APK with display detection and TvActivity.
- [x] Observe a separate TV activity and phone information screen.
- [x] Jason confirmed the phone counter advances while the TV shows the paused test pattern.
- [x] Jason confirmed moving video, TV audio and continued counter updates during playback after launching with HDMI connected.
- [x] Measured one Presentation cycle with one player. The first reconnect attempt failed and a second request restored the picture.
- [x] Installed the automatic retry build. With HDMI already attached, it showed a first frame on attempt 1.
- [x] Desktop automatic reconnect failed on display 8. A phone tap and a separate display wake restored the test picture.
- [x] Jason confirmed Mirror mode with separate screens. Display 11 opened on attempt 1 with the TV on and the phone counter advancing.
- [ ] Check Mirror reconnection during active playback.
- [x] Step 4. Observe five Desktop reconnects with Presentation and the same app process. Each TV first frame was within 8 ms of the saved position.
- [ ] Verify exact TV-to-phone positions across repeated cycles if needed. Some earlier unplug events rolled out of logcat.
- [x] Added the Presentation option early because Android blocked Activity launches on reconnect. The Pixel has Presentation selected. See [test observations](android-test-results.md).
- [x] Step 5. Install TV controls and check mouse clicks and keys via ADB on Desktop.
- [x] Jason confirmed the physical mouse worked well with Desktop and Presentation.
- [x] TV controls hid during playback. Tapping the phone had no visible effect. The TV received the next mouse press and regained focus, then Pause worked.
- [x] After tapping the phone, the first TV click on Pause worked without a separate focus click.
- [x] Jason confirmed that moving the mouse revealed the controls before clicking Pause.
- [ ] Verify keyboard navigation and focus after touching the phone.
- [x] Prefer Desktop for mouse use. Mirror routed the pointer to the phone.
- [x] Run the ten-minute playback test and record playback, battery and phone counter readings.
- [x] Jason confirmed smooth video and no audio dropouts during the ten-minute run.
- [x] Step 7. Build and install the **Other apps** page and verify launcher entries for all seven catalog apps.
- [x] Open the intended YouTube TV channel on the Vizio from a copied link.
- [ ] Complete the per-app hardware checks in the streaming test summary.
- [x] Step 8. Implement and install the text, missed-call and TV label test page.
- [x] Verify notification access, text receipt, missed calls and notification dismissal.
- [x] Verify the timed TV label over YouTube TV and Netflix during continued playback.
- [x] Confirm Google Messages opens on the Vizio and accepts physical keyboard input. The incoming call alerted on the Pixel by vibration in one test and by audible ringtone in a later test.
- [x] Verify the ringtone and answered-call audio through the Pixel. Selecting **Speaker** made the caller audible with the Vizio connected.
- [x] Jason confirmed the four-text total across two Google Messages chats and the drop after reading one chat.
- [x] Jason confirmed playback stopped during the combined TV-off and lock-screen test and resumed at the same position. Independent timing and power-state measurements remain open.

The wireless launch logged the built-in display, `player created 1` and `video 1920x1080`.

On December 28 the Vizio V4K55C-0801 appeared as display 2 at 1920×1080, 60 Hz.
Android listed no 3840×2160 mode. The photo shows desktop window decorations
and separate phone information. The TV window measured 1382×777.
Connecting with the app already open left a black picture at 00:00 with a
MediaCodecVideoRenderer error. Restarting the test app with HDMI connected
produced a paused color pattern and no session error. The cause of the first
failure is still unknown. Retest hot-plug in step 4.

From the repository root, regenerate the untracked video only if missing.

```bash
source scripts/android-env.sh
test -f android/app/src/main/res/raw/test_video.mp4 || bash android/video.sh
cd android
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell am start -n io.github.wolvie1975.tvdash.test/.PhoneActivity
adb logcat -s tvtest
```

The TV display mode, keyboard focus and unplug behavior still need hardware testing.

### Session notes for 2026-12-26

- Cleanup was committed as `9a7e4aa`. Phase 0 added the environment and smoke build scripts
  and removed the duplicate Cargo `[build]` section, retaining `jobs = 1`.
- Both smoke builds passed (2 min 42 s and 37 s). Gradle reported deprecations for a future
  major upgrade. The current build uses Gradle 9.9.4.
- Original APK was `~/Android/smoke.bQ5tIB9e/build/outputs/apk/debug/smoke-debug.apk`.
  Build logs are `~/Android/smoke-build.log` and `~/Android/smoke-recheck.log`.

## Phase 0 — Environment setup and validation

Repeat these checks on each Linux x86-64 development machine. Mark this phase complete
only after the host check, smoke build and phone check all pass.

### Current machine

- [x] Fedora 45, 15 GiB RAM, 23 GiB swap, about 307 GiB free on the project volume. Run one build at a time.
- [x] Temurin 21.0.13.1, Gradle 9.9.4 and Android command-line tools 24.0.
- [x] Rust 1.101.0, Cargo, rustup, `aarch64-linux-android` and cargo-ndk 4.1.2.
- [x] SDK platform 37.0, build tools 37.0.0, NDK 30.0.16248370 and platform tools 37.0.3 including ADB.
- [x] All 15 host checks passed, including a short FFmpeg H.264 and AAC encode.
- [x] The Compose + Rust debug APK built successfully. The signature and `lib/arm64-v8a/libsmoke.so` were verified.
- [x] Verify authorized USB ADB, API 37 and ARM64 on the Pixel 11.
- [x] Install and launch the smoke APK on the Pixel.
- [x] Confirm that Compose displays `Rust returned 42`.
- [x] Verify wireless ADB on the Pixel for TV testing.

### Prepare the host

Run commands from the repository root. The scripts use a separate toolchain under
`~/Android` by default. To use another installation with the same layout, set
`TVDASH_ANDROID_ROOT` before sourcing the environment. For manual commands in a new terminal:

```bash
source scripts/android-env.sh
```

This sets Java, SDK, NDK and Rust paths for this shell only. Leave the desktop shell unchanged.
On a new machine, extract the Linux x64 JDK into `~/Android/jdk-21`, Gradle into
`~/Android/gradle-9.9.4` and Google's command-line tools into `~/Android/Sdk/cmdline-tools/latest`.
Verify the vendor checksums before extracting. Install FFmpeg with libx264 and AAC for the display test video. Install rustup with the environment above active,
using the minimal stable profile and no shell profile changes. Then run:

```bash
rustup target add aarch64-linux-android
systemd-run --user --scope -p MemoryMax=6G -p MemorySwapMax=14G choom -n 1000 -- nice -n 10 \
  cargo install cargo-ndk --version 4.1.2 --locked -j 1
```

Review the [Android SDK license](https://developer.android.com/studio/terms) before installation.
With the SDK terms accepted, install only the required packages:

```bash
for package in platform-tools platforms/android-37.0 build-tools/37.0.0 ndk/30.0.16248370; do
  android --no-metrics --sdk="$ANDROID_HOME" sdk install "$package" || break
done
./scripts/check-android-environment.sh
```

The check prints disk and memory information for review and exits nonzero on a missing tool or version mismatch.
Allow space for the expanded NDK and Gradle caches. Use a writable home directory and a running systemd user session.

### Build a disposable APK

```bash
./scripts/smoke-android.sh
```

The script creates a fresh `smoke.*` directory under the Android tools root. It builds a small
Rust JNI library, compiles a Compose activity with Android Gradle Plugin 9.5.3 and Compose compiler
2.2.10, and checks the APK signature and ARM64 library. The first run downloads Maven dependencies.
It prints the APK path and leaves the project available for inspection. It does not install the APK.
If launched manually, the screen should say “Rust returned 42”.

### Verify the phone

On the Pixel, tap **Build number** seven times in Settings › About phone if necessary.
Enable **Wireless debugging** in Developer options. Use the same Wi-Fi network for both devices.
Choose **Pair device with pairing code** and use the pairing port first. The connection port
is shown on the main Wireless debugging screen. Replace the IP and port placeholders below with the values on the phone.
Enter the code at the prompt and keep it out of logs.

```bash
source scripts/android-env.sh
adb pair IP:PAIRING_PORT
adb connect IP:CONNECTION_PORT
adb devices -l
./scripts/check-android-environment.sh --device
```

With multiple devices, export `ANDROID_SERIAL` for the intended Pixel. Once all checks pass,
record the results above and start the [external-display test app](android-test-app-spec.md).
Record actual TV behavior in `docs/android-test-results.md` before beginning the main app.
