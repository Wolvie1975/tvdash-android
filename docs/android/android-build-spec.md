# tvdash v2 for Android: build spec

Written 2026-12-24, monitor part rewritten 2026-12-31, for a coding agent. Branch `development`, folder `android/`.

**What it is:** one Android app for one phone (Pixel 11, Android 17). Plugged into the TV, everything is on the TV, in a look called **Material**. The phone only runs it, and its own screen is black. Unplugged, the phone is a full touch app in a **Metro** style.

"TV" and "monitor" mean the same thing in this spec: the screen the phone is plugged into.

> **Changed 2026-12-30 and 31:**
> - **The phone is just the engine.** While it's plugged in, everything is on the monitor. The small windows on the phone are gone (7).
> - **The TV gets a new look, Material: a dock on the left, and Home as a timeline of the evening** (4, 5). It's **light by day and dark after sunset** (4.1). It replaces Windows, with its top bar, previews, All sections and zoom.
> - **tvdash is one normal Android window on the monitor** instead of a projected layer (2). This rests on tests that haven't been run: milestone 15 starts with them.
> - A video keeps playing in the corner while you browse (4.4), and a glance panel shows what the phone's screen used to (4.5).
>
> The unplugged phone app is unchanged. The app as built still has the Windows look and the projected layer.

**What is ready to build**

| Part | State |
|---|---|
| Test app (0.2), phone app, widget, playback, rules for texts, calls and the Leaf alarm | Ready. Built, except the ringing alarm |
| One window on the monitor (2) | **Test first**: milestone 15 |
| TV in the Material look (4, 5) | Ready: milestone 16 |
| Opening and screensaver in the Material look | Not drawn yet (10). Keep the built ones, with the new colors |

**Files that go with this spec**

| File | What it holds |
|---|---|
| [`screens/`](screens/) | TV: `tv-01` to `tv-25`, 1920 × 1080, each dark and as `-light`. Phone: drawn at 390 × 844 dp, saved at 2× |
| [`screensavers.html`](screensavers.html) | Both screensavers, moving. The TV's is in the old colors |
| [`measurements.csv`](measurements.csv) | Position, size, font, color and corner radius of everything on the **phone** screens. **Use it for exact numbers there.** For the TV, the numbers are in sections 4 and 5 |
| [`../android-test-app-spec.md`](../android-test-app-spec.md) | The test app that comes first |
| [`../android-progress.md`](../android-progress.md) | Tools, versions and phone pairing |

This spec replaces `docs/android-plan.md` wherever they differ. The biggest changes: the phone is **not** a remote while connected, a Bluetooth keyboard and mouse control the TV, and there is no companion mode.

Where a picture and the text disagree, **the text wins**. Section 13 lists the known differences. Movie art and scores in the pictures are placeholders.

---

## 0. Before you start

### 0.1 Phase 0 — Environment setup and validation

Before starting the external-display test app, follow the [Phase 0 checklist](../android-progress.md).
Repeat it on a new machine or after changing toolchains. A previous machine's build does not validate this one.

1. Review available disk space, RAM and swap. Verify JDK, Gradle, SDK, build tools, NDK, ADB and ARM64 Rust with `./scripts/check-android-environment.sh`.
2. Run `./scripts/smoke-android.sh` to compile Compose and Rust together and verify the signed debug APK contains the ARM64 library.
3. Pair the phone and run `./scripts/check-android-environment.sh --device`. Record the results in the progress document.

### 0.2 External-display test app

Don't start this spec until `docs/android-test-results.md` exists. It records how the TV screen opens (`TvActivity` or `Presentation`), whether it can fill the TV without a title bar, and where the keyboard goes. The screens here don't depend on the answer. Section 2 does.

### 0.3 Rules

- Follow `GEMINI.md`. **Don't run Cargo.** Give Jason the commands, one crate at a time.
- You can't see the phone or the TV. Never report something as working on them; ask Jason to check.
- The desktop app is a separate project in the `tvdash` repo. Never merge the two. `crates/app` and `crates/player` in this spec mean the ones there.
- The crates in `crates/` began as copies of the desktop app's. Change them freely here. If a fix would help the desktop app too, tell Jason.
- No other dashboards, no tablets, no Play Store, no Jellyfin, no Brave, **no search**. Browse all and its letters are how you find a title.
- Commit one milestone (section 12) at a time, and stop for Jason to test.

---

## 1. Project

| Setting | Value |
|---|---|
| Application ID | `io.github.wolvie1975.tvdash` |
| App name | `tvdash` |
| `compileSdk`, `minSdk`, `targetSdk` | 37 |
| ABI | `arm64-v8a` only |
| Tools | As in `docs/android-progress.md`. Set `ndkVersion` |
| Libraries | Compose (BOM), `activity-compose`, `lifecycle-runtime-compose`, `core-splashscreen`, Media3 `exoplayer`, `session`, `ui-compose`, `glance-appwidget` and `work-runtime-ktx` (widget only). Ask before adding others |
| Fonts | **Outfit** (TV) and **Open Sans** (phone app), bundled in `res/font`. Both use the SIL Open Font License; include the license files |

### 1.1 Layout

```text
android/mobile/src/main/kotlin/io/github/wolvie1975/tvdash/
  playback/   PlaybackService, stream choice, progress reports
  display/    DisplayWatcher, TvState
  data/       repositories over the Rust bridge, settings
  tv/         TvActivity, material/ (shared drawing), one file per screen
  engine/     the phone's black screen while it's plugged in
  phone/      PhoneActivity, metro/ (shared tiles), one file per screen
  widget/     the Home Screen widget
crates/mobile/  Rust library for Android, exposed through UniFFI
```

`crates/mobile` joins the workspace by itself (`members = ["crates/*"]`).

### 1.2 Rust bridge (`crates/mobile`)

Keep it thin: small plain types, no UI text. Kotlin formats what people read.

| Need | Existing code |
|---|---|
| Sign in, find the server | `plex.rs`: `create_pin`, `check_pin`, `discover` |
| Continue watching, just added | `continue_watching`, `recently_added` |
| New releases | `recently_released` |
| Browse all | `random_movies`, `unstarted_random_shows` (the 10 picks); `section_letter_counts`, `section_letter` (letters) |
| Movie, extras, cast | `movie_detail`, `extras` |
| Show, seasons, episodes, next episode | `show_seasons`, `season_episodes`, `show_on_deck`, `adjacent_episode` |
| Collections | `collections`, `collection_entries` |
| Skip intro and credits | `markers` |
| Images | `poster`, `backdrop` |
| Resume points | `report_progress`, `scrobble` |
| Weather and advisories | `widgets`: `weather::fetch`, `nws::fetch` |
| Leaf | `widgets`: `my_dashboard::fetch_charge` |
| Scores | `events`: `fetch_scoreboard` |

Missing, to be added in `crates/media`: a stream call that takes the formats the phone can play and a maximum bitrate, and returns either the original file or a converted stream. See section 3.

Pass the app's private folder in for files. Keep tokens and the database password in storage backed by the Android Keystore. Never write them to the log.

### 1.3 Permissions and setup

- `ACCESS_LOCAL_NETWORK`: ask on first run, before the first server call. If refused, say what won't work and offer to open Android's settings.
- `<queries>` lines for every streaming app, or Android hides them.
- **Notification access** for texts and calls (9.4): optional, and off until Jason turns it on. Android only lets the app open the right settings page. If the switch there is greyed out, he first allows restricted settings on tvdash's App info page.
- **Leaf alarm** (9.6): `USE_EXACT_ALARM`, notifications, and full-screen alerts (`USE_FULL_SCREEN_INTENT`). Ask the first time the bell is turned on, not before.
- `rustls-platform-verifier` needs its small Kotlin part set up before the first HTTPS request.

---

## 2. Two screens

### 2.1 Parts

| Part | Job |
|---|---|
| `PlaybackService` | A Media3 `MediaSessionService`. **Owns the only ExoPlayer.** No screen creates or releases a player |
| `DisplayWatcher` | Watches for the TV and holds one shared `StateFlow<TvState>` |
| `TvActivity` | tvdash on the TV: **one normal activity, full screen**, in Android's desktop. Always there while connected, also behind Netflix |
| `PhoneActivity` | Always on the phone. A **black screen** (7) when the TV is connected, else the **Metro** app |

**Opening it on the TV:**

1. On connecting, tvdash tries to open `TvActivity` on the external display by itself. Android refused this on reconnecting (`BAL_BLOCK`, 2026-12-28), so don't count on it.
2. Otherwise Jason clicks **tvdash in the TV's taskbar**, where it's pinned. The icon opens the launcher activity, `PhoneActivity`, on that display. When it finds itself on an external display, it starts `TvActivity` there and closes.
3. `TvActivity` asks for full screen (`requestFullscreenMode`), hides the system bars, and starts `PhoneActivity` on the phone for the black screen.

One task each, `singleTask`, so a second click brings back the same window and never makes another.

**If the tests in milestone 15 fail,** keep the built `TvPresentation` as the window. Sections 4 and 5 stay the same. The differences are in 7.4.

Use the external display connection to detect the TV. Ignore keyboard and mouse pairing. Unplugging always pauses playback and saves the position.

### 2.2 What happens when

| When | TV | Phone |
|---|---|---|
| Plugged in, nothing playing | tvdash opens by itself or with one click (2.1). Opening (6.1), then Home | Black (7) |
| Plugged in while a video plays on the phone | The same video carries on once the window is there, without a restart or an opening | Black |
| Unplugged during a video | – | Video pauses, place saved. Start screen with the paused video as the big tile ([picture](screens/phone-18-start-unplugged.png)) |
| Unplugged, nothing playing | – | Start screen |
| **TV turned off**, phone still in the adapter | – | Video pauses, place saved. 30 seconds later **tvdash quits** (2.4) |
| Plugged back in after that | Home, with that video selected. It doesn't start by itself | Black |

Android **moves** an activity to the phone when its display goes away. `TvActivity` must close itself when `TvState` is `None` or when it finds itself on the default display. Handle both orders.

The "unplugged · paused" label goes away once the video is resumed, or after 12 hours. The tile itself stays, as normal Continue watching.

### 2.3 Keyboard and mouse (TV)

Jason primarily uses the mouse on the TV. Design and test mouse navigation first. Every action must remain accessible with either the mouse alone or the keyboard alone. The one exception is leaving a streaming app, which has the keyboard (7.3).

- **Hover is focus.** Moving the mouse over something selects it. Clicking is the same as Enter.
- Hide the mouse pointer after 3 seconds without movement.
- Only one thing has focus. It always shows the focus ring (4.6).

| Key | Does |
|---|---|
| Arrows | Move. Each screen in section 5 says how |
| Enter | Open, play or change |
| Esc or Back | See 4.7 |
| Home | Home |
| G | Opens and closes the glance panel (4.5) |
| Space, media play/pause | Play or pause, when a video is loaded |
| 1 to 7 | The seven sections, in dock order |

**Use Android's Desktop choice, not Mirror**, when the phone asks how to connect. In Mirror the mouse went to the phone instead of the TV (test results, 2026-12-28).

### 2.4 The TV is turned off

Jason's TV drops the connection when it's turned off (checked 2026-12-27), so to Android it looks like unplugging. **The charger tells them apart:**

| Display gone, and | It means | Do |
|---|---|---|
| The phone still has power from the adapter | The TV was turned off, or changed input | Wait 30 seconds, then quit as in 9.5 |
| No power | The phone was unplugged | Start screen, as in 2.2. Don't quit |

1. Display gone: **pause and save at once**, whatever the reason. The phone shows the Start screen.
2. Wait 2 seconds for the power to settle, then read it (`BatteryManager.EXTRA_PLUGGED`, not whether the battery is charging, because it may be full).
3. Still powered: count 30 seconds, with "TV is off · closing" under the clock.
4. **Stop counting** when the TV comes back, the power goes, the screen is touched, or a video is resumed. If the TV comes back within the 30 seconds, go on where it was, once the window is open again: same page, or the same video, paused.
5. Otherwise quit.

- **Plugged in without a charger on the adapter:** both cases have no power, so tvdash shows the Start screen and doesn't quit.
- **A streaming app was on the TV:** Android moves it to the phone, where it might keep playing. With notification access, pause it with `MediaSessionManager.getActiveSessions` before quitting. Try this in the test app.
- After quitting, a set Leaf alarm still rings, and Android's screen saver (8.10) can start, since the phone is charging.
- **Turning the TV back on doesn't open tvdash by itself**, as after any exit. Android doesn't let a closed app open its own screen.

---

## 3. Playback

1. Ask Plex for the file's formats. If the phone can decode the picture, sound and chosen subtitles, play the original.
2. If not, ask Plex to convert only what's needed. DTS and TrueHD sound and picture-based subtitles are the likely cases.
3. Away from home, use the "Quality away from home" limit.

- Report progress every 10 seconds, and on pause, seek, stop and unplug.
- Mark watched at 90%, or when the credits marker starts.
- Remember subtitle and audio choices per show.
- **Up next:** at the credits, offer the next episode. Play it after 10 seconds if "Play the next episode by itself" is on.
- **Skip intro:** a button during the intro marker. If "Skip intros by itself" is on, skip and show "Intro skipped" for 3 seconds.
- **Sleep:** 15, 30, 45, 60 minutes, end of episode. Pauses, saves the place, and fades the sound over 5 seconds.

Streaming apps use their own players. tvdash only opens them.

---

## 4. Material: shared drawing for the TV

Big rounded shapes, one dock on the left, light by day and dark by night. Drawn in Compose, for a mouse first and a keyboard second.

**Design at 1920 × 1080. Send 4K to the TV when it's available, else 1080p.** There is one layout, not a separate one for 4K.

- Every TV size in this spec is a pixel on a 1920 × 1080 screen.
- **Choosing the output:** look in `Display.getSupportedModes()` for the TV. Use 3840 × 2160 at about 60 Hz (59.94 counts) if it's there, else 1920 × 1080 at about 60 Hz. Don't pick 4K at 30 Hz, because moving things would stutter. If neither is there, keep Android's current mode.
- If that mode isn't already in use, set it as the `TvActivity` window's `preferredDisplayModeId`. Android may ignore the request, so log the mode actually in use. If the app can't change it, Jason chooses it in Android's display settings.
- **Menus:** scale the layout evenly to the window, `min(width / 1920, height / 1080)`: 1× at 1080p, 2× at 4K. Use the window's size in pixels, not Android's density, or everything comes out the wrong size. This also works if Android gives the app a 1080p window on a 4K output.
- **Video:** give it its own `SurfaceView`, not a `TextureView`, sized to fill the window. Only a `SurfaceView` can show video at the TV's full resolution when the window is smaller. Draw the player's controls over it.
- Don't change the mode when a video starts or stops. The screen can go black during a switch.
- Load pictures at the size they are drawn on the TV, so posters are sharp at 4K.
- Test both 4K and 1080p. The layout must be the same in both.


### 4.1 Light, dark and the artwork

| Light | Dark |
|---|---|
| <img src="screens/tv-01-home-light.png" width="400"> | <img src="screens/tv-01-home.png" width="400"> |

**The time decides: light from sunrise to sunset, dark after that.** Only colors change. Layout, type and sizes are the same.

- Work out sunrise and sunset on the phone from the weather's location, so it needs no network. No location: 7 AM to 7 PM.
- Check once a minute, on opening, and when the time zone changes. The change is an 800 ms fade. **It never happens while a video fills the screen**: it waits until the next page.
- **Settings › Display › Light and dark:** By time (default), Always light, Always dark.
- The dock is dark in both. Videos, artwork and the screensaver don't change.

**Light**, the same for every title:

| Role | Value | Use |
|---|---|---|
| `bg` | `#F3F1EC` | Behind everything, and panels over a video |
| `box` | `#FFFFFF` | Cards, rows, the timeline |
| `box-high` | `#E4E0D7` | Second buttons, the open row |
| `primary` / `on-primary` | `#16181D` / `#FFFFFF` | Main button, chosen tab |
| `text` / `sub` | `#16181D` / `#4D5058` | |
| Dock | The dark colors below | |
| Buttons on a picture | Main: white with `#16181D`. Second: `#16181D` at 74%, white text | Text on a picture is always white |

**Dark** takes its colors from the title in the page's big picture. Only the **hue** comes from the artwork. The lightness is fixed, so text is always readable whatever the picture.

| Role | Tone (0 black, 100 white) | Dune | Kitchen blue | Forest green | Use |
|---|---|---|---|---|---|
| `bg` | 6 | `#1D1011` | `#0C171F` | `#0D1A1C` | Behind everything, and panels over a video |
| `box` | 14 | `#321F1F` | `#182A35` | `#1D3134` | Dock (also in light), cards, rows |
| `box-high` | 22 | `#4A2F2D` | `#24404F` | `#2B464A` | Second buttons, the open row |
| `primary` | 80 | `#FFB59D` | `#9FD4F5` | `#A5E6DC` | Main button, open section, chosen tab |
| `on-primary` | 20 | `#5B1A08` | `#04344B` | `#063732` | Text and icons on `primary` |
| `text` | 93 | `#FBE9E4` | `#E4F2FA` | `#E8F6F3` | |
| `sub` | 80, less color | `#DCBFB7` | `#B3CBD8` | `#B9D2D0` | |

- **How:** make the art small (64 px wide) on a background thread, take the hue that covers the most of it and isn't grey, and build the seven roles from it in HCT or OKLCH. Save the result with the title, so it's there at once next time. Art without a clear hue, or no art: Kitchen blue.
- **When it changes:** 250 ms after focus rests on another title, a 400 ms fade. Pages without artwork (Information, Sports, Settings) keep the colors they were opened with.
- Off in Settings › Display: always Kitchen blue.

**The same for every title:**

| Role | Dark | Light | Use |
|---|---|---|---|
| `leaf` | `#16382B`, fill `#285C45`, bright `#8FE0B4` with `#063823` on it, text `#E2FFEE` | `#C4EAD2`, fill `#9FD9B8`, bright `#1F7A4D` with white on it, text `#16181D` | Everything about the Leaf |
| `live` | `#FFB3B0` | `#C22418` | The word Live, and Quit |
| `sun` / `rain` | `#FFD58A` / `#3F6FB5` | `#C77700` / `#3F6FB5` | Weather |
| `focus` | `#FFFFFF` | `#E8382B` | Focus ring |
| `texts` | `#24405C`, text `#DCEBFF` | The same in the dock, `#D6E4FF` in glance | Unread texts |
| `calls` | `#6B2430`, text `#FFDADB` | The same in the dock, `#FFD9DC` in glance | Missed calls |
| Playing now | `#28604A` | `#1F5A50`, white text | Timeline and glance (5.1) |
| The title that's ready | `primary` | `#E8382B`, white text | Timeline |
| A live game / a later one | `#E9B949` / `#5C4A22` | `#FFD23E` / `#FFF3C4` | Timeline and glance |

**Type and shape**

- **Outfit**, bundled with its license file, weights 400 to 700. Numbers use tabular figures. Page title 60 / 700, Home's clock 172 / 600, big titles 68 to 104 / 700, headings 26 to 28 / 600, names 23 to 28 / 600, small text 20 to 22. **Nothing under 18.**
- Radius: big pictures and panels 48, cards 32 to 40, second buttons 20 to 26. **The main button and the selected thing are full pills**, so shape says it as well as color. In a row of posters the selected one is a pill too.
- No blur, no shadows, no lines between things.
- A title that doesn't fit gets smaller first, then ends in "…". Movie names may take two lines.
- Text over a picture always has the dark layer under it: `bg`'s hue at 90% on the text's side, to 0 at 75% of the width.

### 4.2 Frame of every page

| Part | Place |
|---|---|
| Dock | 20, 32, 136 × 1016 |
| Page title, tabs beside it | x 196, y 32, 84 high |
| Status pill | Ends at 1888, y 32, 84 high: `41°, cloudy`, `Leaf 82%`, time 38 / 600. A click opens glance (4.5) |
| Page area | 180, 140, 1708 × 908 |
| Gaps | 16 to 24 |

Home has no page title and no status pill, because its header has the clock.

Leaf not charging: it leaves the status pill. The charge is known only while it charges (9.1).

### 4.3 Dock

Home · Apps · Information · Library · Collections · Sports · Settings, spread evenly over what the counts below leave. Icon 30, name 18 under it. The open one has its icon on an 84 × 48 pill in `primary`.

- It's on every page, and gone while a video fills the screen.
- **Unread texts and missed calls** are at the bottom, on every page (9.4): two tiles of 108 × 80, radius 26, in `texts` and `calls`, with an icon, the number at 30 / 700, and `texts` or `missed` at 18. A click opens Messages or Phone. A tile is there only when its count isn't zero, and the sections spread out when both are gone.
- It has no previews and never collapses. Sports switched off in Settings: gone, and the others spread out.
- While games are live, Sports has a dot in `live` on its icon.
- From section to section: the page fades in 200 ms. The dock's pill slides to its new place in 300 ms.

### 4.4 Video in the corner

<img src="screens/tv-05-library-video.png" width="720">

**Leaving a video doesn't stop it.** Esc from the player, or picking a section, shrinks it to the corner and it keeps playing, with sound.

- **Place:** top right on every page, Home too, so it never jumps: 1400, 32, 488 × 274, radius 40, an outline of 5 px in `primary`. On it: **Pause**, **Close**, the title and the time left. Close stops it and saves the place.
- **The page makes room.** Its area is 1196 wide (x 180 to 1376) instead of 1708. The column on the right holds the video, then the clock (circle of 232) and the weather at y 330, the Leaf at 586, 212 high, and the live or next game at 822, 226 high. The status pill goes. Home already has the place, so nothing moves there. **The video never covers anything.**
- **What gives way:** rows and grids show fewer across (Browse all 6 instead of 9, the Library's groups 2 titles instead of 3, apps 3, games 3, people 5). Pages in two parts: the left one gets 380 wide and the right one 792. Information leaves out its Leaf and texts panels, because the column shows the Leaf and the dock the counts. A click on the Leaf there turns the alarm on.
- A click on the video, or **V**, makes it full screen again: 300 ms, `cubic-bezier(0.3, 0.7, 0.2, 1)`.
- **It's the same player and the same `SurfaceView`**, moved and resized. Never make a second one, and never restart the video. A `SurfaceView` can't be clipped, so draw the round corners over it in `bg`.
- Playing something else replaces it, and saves the old one's place.
- Paused in the corner: it stays, for 30 minutes at most.
- Opening Netflix or another streaming app **pauses** it. Messages and Autel don't.
- Space and the media keys work on it from any page.

### 4.5 Glance

<img src="screens/tv-02-watch.png" width="720">

One panel for everything the phone's screen used to show. It opens over a video or a page, on the right, 24 from the edges, 440 wide, `bg`, radius 48.

At the top the clock, 104 / 600, and the weather. Under it **what's happening, in order**, with the time on the left and a block of 328 wide, 88 high, radius 28:

| Block | A click |
|---|---|
| Texts: the newest name and the count | Opens Messages (9.4) |
| Missed calls: the newest name and the count | Opens Phone (9.4) |
| A live game, with its clock in place of the time | Opens Sports |
| When this video ends, with the minutes left | Closes glance |
| The title that's ready next, 132 high with its art | Plays it |
| The next game, the next change in the weather, when the Leaf is done | Opens that page |

Eight blocks fit. More than that: leave out the latest ones, never texts or calls.

- **Opens** when the mouse rests at the right edge for 200 ms, or with **G**. It slides in from the right in 250 ms.
- **Closes** when the mouse leaves it for 600 ms, with G, or with Esc. It never pauses the video, and takes focus only when opened with G.
- Leave out what there isn't. The rest keeps its height and moves up.
- Not over a streaming app.

### 4.6 Focus

- A 4 px ring in `focus`, 4 px away from the item, in the item's own shape.
- Give every item a name (`game:<id>`, `ep:<key>`), never a number, so a refresh keeps focus on the same thing.

| Going into | Lands on |
|---|---|
| The dock | The open section |
| Tabs or seasons | The selected one, not the nearest |
| The episodes | The one last focused, else the next one |
| The movies of a collection | The one last focused, else the next one |

### 4.7 Back and arrows

| On | Esc or Back |
|---|---|
| Glance | Closes it |
| A video, full screen | Shelf, then controls, then the page it started from, with the video in the corner |
| Movie, Show, one collection, letter, game | Goes to where you came from |
| A section | Home |
| Home | Nothing |

- ← from the first column goes to the dock. → goes back to the item you left. ↑ from the top row goes to the tabs.
- → from the last column goes to the right column, when it's there.
- The Home key opens Home from anywhere.
- Lists only scroll up and down. The mouse wheel turns rows too.
- Every movie shows its year. Time is the time **left**.

---

## 5. Material: the screens

Places are on the whole 1920 × 1080 screen. The pictures are the dark ones. Each has a light one, with `-light` in its name. They show each page without a video in the corner, except Home and 4.4.

### 5.1 Home: the evening as a timeline

<img src="screens/tv-01-home.png" width="720">

**Header**

| Part | Place | Shows |
|---|---|---|
| Clock | 196, 62 | Time 172 / 600. Under it, y 262, day and weather, 26 |
| Ready | 640, 58, 740 wide | "Ready after Grimm", or "Continue watching" when nothing plays. Title 88 / 600, **Resume now**, **Change what's next**, 76 high |
| Corner | 1400, 32, 488 × 274 | The video (4.4). None: the ready title's art, a click plays it |

**Timeline**, 180, 336, 1708 × 712, `box`, radius 48:

- **Now** is a line at x 325 with a label. The hours go on from there, 415 px each, with a thin line every half hour. The wheel or → goes later, up to 24 hours, and ← goes back to now. It moves along by itself, once a minute.
- Four rows of 158, each with its name at x 216. Blocks are 144 high, radius 32, 6 apart, title 28 / 600 and one line of 20:

| Row | Blocks |
|---|---|
| Playing | The video that plays, to its end. Then the ready title as a pill with its art, then the rest of Continue watching, as if watched one after the other, 4 at most |
| Sports | Today's games on Jason's services. A live one starts at now, a later one at its start, each to its likely end (2 h 30 m) |
| House | The Leaf from now to its target time. Rain as a strip of 52 on it, or on its own |
| Apps | Not on the timeline: the 5 last used, 122 high, and **All apps** |

- **Nothing starts by itself.** The row shows what fits in the evening. Only "Play the next episode by itself" (3) plays on.
- A click: a title opens its page, a game does what a Watch button does (9.3) or opens its page in Sports, the Leaf and rain open Information.
- **Change what's next** opens a list of Continue watching, Recently added and the rest of the season. The choice stays until it's watched.
- A block too narrow for its text shows a smaller title, then only its art. Under 40 px: only color. The accessible name is always complete.
- The page starts on **Resume now**. ↑↓ go between rows, to the block nearest in time.
- A row with nothing in it goes, and the others get taller. No Leaf and no rain: House goes. Empty library: a button to the Library in the header.

### 5.2 Apps

<img src="screens/tv-12-apps.png" width="720">

Only a launcher: no games, news or suggestions. Games are in Sports, on Home and in glance.

- **The apps** of 9.2 and YouTube Music, 4 across and 3 down, each 412 × 289, radius 48, 20 apart, last used first. More than 12: it scrolls.
- **Real logos** from `assets/logos`, centered, on the app's own color from `StreamingApps.kt`. A near-black color becomes `#2A2A2D`, so the tile shows on the dark page. A logo that is only a symbol (Netflix, YouTube, Fandango at Home, YouTube Music) has its name under it, 25 / 600. All have accessible names.
- The page opens on the last used app, so Enter opens it.
- **Opening an app** starts the real Android app on the TV, full screen, with tvdash behind it. A video in the corner pauses. The way back is in 7.3. If the app can't open there, stay on the page and say so.
- **Not installed:** a `box` tile that says **Install** and opens its store page.
- **Choose apps**, a button beside the title, opens Settings › Apps.

### 5.3 Information

<img src="screens/tv-13-information.png" width="720">

- **Tonight**, 1196 × 600: a headline of 52 with what the weather does, one line of 26, then a chart of 9 hours. Temperature line in `sun`, 8 px, with its number at each hour. Rain bars in `rain`, with the chance under the hour in `#A9C8F5`. No bar at 0%.
- **Five days**, 284 high, starting with Today, which is in `box-high`.
- **Texts and calls**, 1400, 140, 488 × 484 in `box`, from 9.4:
  - One row for each person with unread texts (`Sam`, `2 texts`, the time) or missed calls (`Alex`, `Missed call`), newest first, 86 high, radius 30, in `texts` and `calls`. Three fit, then it scrolls. **Never the text of a message.**
  - A row opens that conversation, by sending the notification's own intent to the TV as a small window (7.3). If it can't, it opens Messages or Phone.
  - **Messages** and **Phone** under the rows open the apps, also with nothing new. Then the rows give way to "Nothing new".
  - "Count only" in Settings: two rows, `3 unread texts` and `1 missed call`, with no names. No notification access: no panel.
  - `NoticeCounts` holds only the newest name of each kind today. It has to hold the list: name, kind, count and time.
- **Leaf**, 1400, 644, 488 × 404 in `leaf`: a ring of 214 with the charge, beside it `85% by 12:10 AM` and the time to go, and two buttons of 88:
  - **Turn alarm on / Turn alarm off** (9.6). On: a filled bell and "Alarm 12:10 AM" in place of the target time.
  - **Open Autel**, as a small window (7.3). Not installed: leave it out.
- **Not charging:** no Leaf panel, and texts and calls get the whole 908. No texts panel: the Leaf gets it. Neither: the chart gets the whole width and 12 hours.
- Target reached, still plugged in: full ring, "85% · done", no alarm button. **No miles**, and no "Check the car now", because this app only reads a charge that is running (9.1).
- Weather advisory: a bar above the headline. A click opens its full text. No weather: "Weather unavailable".
- The page starts on the alarm button, else on the current hour.

### 5.4 Library and Browse all

<img src="screens/tv-06-library.png" width="480"> <img src="screens/tv-18-library-movies.png" width="480"> <img src="screens/tv-07-browse-all.png" width="480"> <img src="screens/tv-19-browse-tv.png" width="480">

**Library**

- Tabs beside the title: **TV series** · Movies · Browse all.
- **TV series and Movies are one screen each, with a fixed set of titles. Nothing scrolls.**
- Big picture 1708 × 576: the highlighted title at 112, its facts, a bar of 560 × 12 when it's started, **Resume** or Play, and Episodes or Movie page. It changes 250 ms after focus rests on a poster.
- **Three groups beside each other**, 529 wide and 60 apart, headings at y 742, posters at y 797. **Three titles each**, 167 × 251, radius 26, 14 apart.
  - TV series: Continue watching · Start watching (numbered 1 to 3) · Recently released.
  - Movies: Continue watching · Recently added · Recently released.
- No names under the posters. The poster has its own, and the big picture names the highlighted one. Without a poster: `box-high` with the title. A started title has a bar at the bottom, 6 high.
- **A click on a group's heading** opens all of it, in Browse all's layout. The heading takes focus with ↑ from its posters.
- Fewer than three: leave the places empty. An empty group goes, and the others keep their size and move left.
- ←→ go through all nine, ↑ from a heading goes to Resume. A click on a poster opens its page.
- With a video in the corner: each group has two titles, and the groups are 76 apart. The picture is 1196 wide, its title 96.

**Browse all**

- One screen, the same for **Movies** and **TV series**, the tabs beside the title. Then the letter and its range, `B, 1 to 27 of 63`, or `S, 21 shows` when all of it fits.
- **Letters:** a bar at 180, 140, 1708 × 64, radius 32: All, #, A to Z, at 26 / 600. The open one is a pill in `primary`. A letter without titles is at 35% and is skipped. A click, or ←→ while the bar has focus, opens a letter: the posters fade in 200 ms.
- **Posters:** 9 across and 3 down from y 224, 175 × 264, radius 26, 16 apart. No names under them. Watched: a check in a dark circle of 36 at the top right. Started: a bar at the bottom.
- **More than 27:** the wheel, or ↓ from the last row, turns to the next 27, and ↑ goes back. It turns whole pages and never stops halfway.
- **All** is 27 random titles in A to Z order, new on every visit. The page opens on the letter used last, and on All the first time.
- With a video in the corner: 6 across, so 18 titles, and the letters are in two rows. The posters then start at y 292 and are 175 × 241.
- A click on a poster opens its page. Back from there returns to the same poster.
- Typing a letter opens it. Here and on Collections that includes G, V and T, so glance and the video need the mouse on those pages. Ignore "The", "A" and "An" when sorting, as Plex does (`titleSort`).
- **A group's full list** (from its heading in the Library) uses the same page without the letters: the posters start at y 140, and the title is the group's name.

### 5.5 Movie

<img src="screens/tv-08-movie.png" width="720">

- Big picture 1708 × 520: title 104, facts and time left, two lines of summary, bar, **Resume** · From start · Trailer · Mark watched.
- Tabs at y 688: Cast and crew (8 across) · Trailers and extras (5) · the collection's name. A tab with nothing in it isn't there. Tabs switch as focus moves along them.
- The collection's tab is one card: its first posters, `Movie 3 of 5` and what's next. A click opens the collection on this movie.
- People show Plex's photo, else initials. A click on them does nothing, here and on the Show page.

### 5.6 Show

<img src="screens/tv-09-show.png" width="720">

- Left, 760 × 908: the show's art, `Season 2, Episode 5`, its name 68, time left, bar, **Resume** · From start · Trailer. The show's name is the page title.
- Right, 924 wide: a tab for each season, then Cast and crew, Extras. Many seasons: the tabs scroll sideways with the wheel, and a dropdown **All seasons** is at the end. It must work for a show with 20.
- Episodes 125 high every 139, six in view: its own picture 180 × 101, number and name, length, **Watched** or **Next**. The next one is a pill in `box-high`.
- Opens with the next episode in view, two from the top. A season loads 250 ms after focus lands on it.
- After the last episode: the next season's button. Specials last.

### 5.7 Collections

<img src="screens/tv-10-collections.png" width="480"> <img src="screens/tv-11-collection.png" width="480">

**All**

- Tabs: **In progress** · A to Z. Cards 3 across, 289 high, three in view downwards. Each has three posters over each other, starting with the next to watch, the name, `4 of 11 watched`, and a bar.
- More than nine: the wheel, or ↓ from the last row, turns to the next nine, as in Browse all.
- Nothing in progress: opens on A to Z. Typing a letter turns to the page it's on.

**One**

- Beside the title: **Back**, the order (collection, release date, A to Z), **Hide watched**. Both are remembered per collection.
- Left, 560 × 908: the highlighted movie, 250 ms after focus, with `Next, 3 of 7 watched`, title 72, year and length, **Play** (Resume if started) · Movie page.
- Right: posters 4 across, 350 high, with year. **Watched** as a label on the poster, the next one as a pill. Two rows, 8 movies, in view. More turn a page at a time, as in Browse all.
- Opens on the next movie to watch, or on the movie you came from. The next movie is the one in progress, else the first unwatched, else the first.
- More than 24 movies, by release date: decade buttons above them.

### 5.8 Sports

<img src="screens/tv-14-sports.png" width="720">

- Tabs: **Today** · one per league with games. The date with ‹ › sits after them.
- **Large cards**, 420 high, 842 wide: live games, up to 2, else the next 2. `Live, Q3 8:12`, league and channel (`NBA, on NBC`), teams 46 with their logos, score 68, **Open YouTube TV** (9.3) and **Details**. A third live game is first in the grid below, with its clock in `live`.
- **A service Jason doesn't have:** no Open button, only the channel and Details.
- **Later and finished:** 4 across, 196 high, with the start time and channel, or `Final` and the league. More than eight turn a page at a time, as in Browse all. A click opens the game's page, which has the same Open button and the place.
- The page opens on the first Open button.
- The leading score is 700, the other 400. Tied or not started: both 600.
- Team colors come from the team's logo. No logo: `box-high`.
- One day at a time. Refresh every 60 seconds while a game is live, else every 10 minutes. Focus stays on the same game.

### 5.9 Player

The picture is in 4.5. A video fills the screen, with no dock.

<img src="screens/tv-16-player.png" width="720">

- **Controls:** a bar at 56 from the left and 48 from the bottom, 1808 wide, radius 56, padding 30 / 44, dark in both looks. From the top: name 36 / 600 and episode 22, with `17 min in, 26 min left, ends 9:08` on the right; the timeline, 14 high; then the buttons, 84 high, each with its name under it at 21.
- **Buttons, in order:** From start · Back 10 · **Pause** · Forward 30 · Next episode · Episodes · Subtitles · Audio · Sleep · Ticker · Stop. Pause is a wider pill in `primary`. The others share the rest of the width.
- **Subtitles and Audio** have the current choice as their name, `English`, else `Off`. Sleep shows the time left while it's on. Ticker shows `Ticker on` or `Ticker off` (5.12).
- A movie has no Next episode or Episodes. The last episode has no Next episode. With the ticker switched off in Settings there's no Ticker button.
- **Stop** saves the place and goes back to the page the video started from, with nothing in the corner. Esc leaves it playing there (4.4).
- **Timeline:** click or drag to move. The time under the mouse shows above it.
- **Shelf:** Subtitles, Audio, Sleep and Episodes open one above the timeline, in the same bar. The chosen one is a pill in `primary`. Sleep, as in v1: 15, 30, 45 minutes, 1 h, 1 h 30, 2 h, the end of the episode or movie, Off.
- Any key or mouse movement shows the controls. They hide after 4 seconds while playing, and stay while paused or while a shelf is open.
- Controls hidden: ←→ seek −10 and +30 seconds, Enter or Space pauses. Showing: ←→ moves between buttons, ↑ goes to the timeline.
- **With glance open** (picture in 4.5), the bar is 1388 wide with Back 10, Pause, Forward 30, Subtitles and Episodes. The rest are back when glance closes.
- Esc: 4.7.
- **Next episode card**, as in v1: when the credits start, a card at the bottom right, 600 wide, `bg`, radius 48: the episode's picture, name and number, `Playing in 10 s`, **Play now** and **Watch credits**. It counts down 10 seconds, then plays. No credits marker in Plex: the card shows when the episode ends, with no countdown. "Play the next episode by itself" off: no countdown either.

### 5.10 Settings

<img src="screens/tv-15-settings.png" width="480"> <img src="screens/tv-20-settings-ticker.png" width="480">

Ten pages on the left, 520 wide and 80 high every 92, each with one line on its state. The open one shows on the right at once, 1164 wide.

| Page | Rows (default) |
|---|---|
| Display | **Light and dark** (By time) · Screensaver (after 10 min), with **Preview** · Dim the screensaver at night, 10 PM to 6 AM (on) · **Colors from the artwork**, for dark (on) · Opening animation (on), with **Preview** · Time format (12-hour) · Text size (Normal) · Picture size (Fit to TV) · Resolution, opens Android's display settings |
| Accounts | Plex · Nissan Leaf · Leaf alarm rings early (Off, 5, 10, 15 min; Off) · MyNewsFeed scores · Weather place · Temperature (Fahrenheit). See **Changing an account** below |
| Apps | A switch per app (on), last used first. Not installed: Install |
| Sports | Show Sports (on) · a switch per service: YouTube TV, ESPN, Prime Video, Netflix, Apple TV (on), Peacock, Paramount+ (off) |
| Ticker | **Ticker over Plex** (on) · What it shows: Live scores, News, Kansas City, Sports, Entertainment (on), Your topics, Tech (off) · Headlines from the last 3, 6, 12 or 24 hours (6) · Ticker speed (Normal) · **A live preview** at the top |
| Playback | **Keep playing in the corner** (on; off pauses instead) · Quality at home (Original) · Quality away from home (1080p) · Skip intros by itself (off) · Play the next episode by itself (on) |
| Server | Load now · **Scan all** and a Scan per library · who's watching, with Stop. See **Server** below |
| Texts and calls | On the TV (Name, Count only, Off; Name) · Notification access · Show over other apps, for 9.4 and 9.6. The last two open Android's settings |
| About | Status of each account · Version · What's new · Save a log |
| Quit tvdash | Quits straight away and saves the place (9.5). Text in `live` |

- **Nothing scrolls:** every page fits on the screen. Apps is in two columns.
- **Rows:** 83 high every 87, name 26 / 600, help 20, value 24 in `primary`. Switches 88 × 50. The focused row is `box-high`.
- A click opens, flips a switch, or goes to the next choice. ←→ also changes a choice. Changes apply and save straight away. On Ticker every choice is a button of 60, the ones that are on in `primary`.
- **Changing an account**, as in v1's Settings › Accounts. All of it works on the monitor, nothing sends Jason to the phone:

  <img src="screens/tv-21-settings-accounts.png" width="480"> <img src="screens/tv-22-settings-accounts-change.png" width="480">

  - Each account is a row of 96: its state in words, one line of detail, and its buttons in view, 60 high. Working: state in green, plain buttons. Needs attention: state in amber, and the button that fixes it in `primary`.
  - **Plex:** Sign in, **Reconnect** (also while it works), Sign out. Signing in shows the code in the row with "On any device, go to plex.tv/link and enter this code." and Cancel. It finishes by itself. A failure says why, with Try again. Can't reach the server: Retry.
  - **Nissan Leaf** (web address) and **MyNewsFeed scores** (password): Set up, or **Change** and Remove. **Weather:** Change, with Search and up to four places to pick from. Above the field is **Use this phone's location**.
  - **Phone location:** ask for `ACCESS_COARSE_LOCATION` only, while the app is in use, when that button is first clicked. Android's prompt may open on the phone: say "Allow it on the phone" until it's answered. Read it when tvdash opens or is plugged in, and at most once an hour after that. The row then says "Kansas City, from this phone". No answer or refused: the last place stays, with the reason in the row. A picked city turns it off. The place goes only to the weather service, and never in the log.
  - Change opens the field **under that row**, already focused, with a hint. The Leaf's address is filled in to edit, the password starts empty with **Show**. Enter or Save, Esc or Cancel. One field at a time. Focus goes back to the row's button.
  - **It's tested before it's saved.** Wrong: the reason is under the field in amber, the typed text stays, and the old value keeps working. Can't be reached, such as away from home: the same, with **Save anyway**. A new value works at once, without a restart. Never say "Connected" for something only saved.
  - Remove and Sign out ask once: the button turns into **Press again**, for 5 seconds.
  - A page that can't load because of an account, such as Sports with a rejected password, has a button **Fix in Settings** that opens Accounts with that field open.
  - **Today's app is not there yet:** Plex can only be signed in on the phone, and the password is saved without a check.
- **Server**, v1's page for the Plex server:

  <img src="screens/tv-23-settings-server.png" width="480">

  - Five boxes: watching, converting (transcodes), Mb/s sent, processor, memory. Refresh every 10 seconds while the page is open, and not after.
  - Libraries two across, 96 high, with the count and the last scan. A scan shows its progress in the box. **Scan all** does every library. New titles show in the Library without a restart.
  - Watching now: title, device and quality. **Stop** ends someone else's stream and asks once with **Press again**, as in v1. The phone's own video has no Stop here.
  - Four libraries and three streams in view, more turn a page at a time.
  - Only the server's owner can do this. Not the owner: "Only the server's owner can see this", and no buttons.
  - **The code:** `scan`, `terminate`, `activities`, `resources` and `bandwidth` are in `crates/media/src/plex.rs`. `crates/mobile` doesn't export them yet.
- **Ticker's preview**, as in v1: the real bar of 5.12, fitted to the page's width and running, with the newest live scores and headlines. Every change shows in it at once. With Ticker over Plex off it's dimmed to 40%. It fetches when the page opens and stops when it closes. Nothing yet: "Nothing to show yet".
- **The phone (8.8) keeps its own eight pages**, without Ticker and Server, with the same settings and stored values.

### 5.11 Screensaver: windows trade places

<img src="screens/tv-25-screensaver.png" width="720">

Five shapes on black, radius 48, no title bars. The same by day and by night. Jason chose the movement earlier ([`screensavers.html`](screensavers.html) shows it in the old colors). Jason approved the new colors on 2026-12-31. Backgrounds: large `box` of the dark look, Leaf `#1F5038`, weather `#24506B`, game `#5C4A22`, up next its own art under a dark wash.

| Window | Size | Side A | Side B | Shows |
|---|---|---|---|---|
| Large | 860 × 650 | 90, 200 | 970, 240 | Date, clock 330, unread texts and missed calls as counts. None: the line is empty |
| Small 1 | 400 × 320 | 1010, 190 | 90, 190 | Leaf: charge 110, target time, bar. Not charging: tonight's low |
| Small 2 | 400 × 320 | 1430, 190 | 510, 190 | Weather: temperature 130, sky |
| Small 3 | 400 × 320 | 1010, 540 | 90, 540 | A live game, changing every 30 seconds with more than one. None: the next game. None today: tomorrow's weather |
| Small 4 | 400 × 320 | 1430, 540 | 510, 540 | Up next: title 48, episode and time left, bar. Nothing: the newest title |

- **Every 5 minutes they swap sides**, in 1.8 seconds, `cubic-bezier(0.6, 0, 0.2, 1)`. The large one goes first and passes in front, the small ones follow 0.3 seconds apart.
- In between, everything drifts by up to 14 px, slowly, to protect the TV. Dim to 60% from 10 PM to 6 AM, unless that's off in Settings › Display.
- **Starts** after the time set in Settings › Display (10 min; choices 5, 10, 20, 30, Off) without a key or mouse movement, on any page and in a paused video. Never while a video plays or a streaming app is on the TV.
- **Any key or mouse movement closes it** and does nothing else. You're back where you were. Ignore mouse movement in the first second.
- **Texts, calls and the Leaf alarm** still open their card at the top right (9.4, 9.6), and its keys still work. They don't close it.
- The phone stays black.
- **A video playing in the corner** counts as playing.
- It's a layer inside `TvActivity`, not Android's own screen saver.

### 5.12 News and sports ticker

<img src="screens/tv-17-ticker.png" width="720">

Live scores and headlines, moving along the bottom of a full-screen Plex video. It's v1's, in its floating style only.

- **Place:** 56 from the left, 24 from the bottom, 1808 × 80, radius 40, dark in both looks. The time is a fixed cell of 142 at the right end. With glance open the bar is 1388 wide.
- **An item:** a label (the league in the live game yellow of 4.1, a section in `box-high`), then the two teams with logo and score and the game's clock, or the headline at 27 and its age. 52 between items. No logo: the team's letters.
- **Order:** scores and headlines take turns, at most 30 items a round. New data comes in at the end of a round, so the text never jumps.
- **Scores:** live games, and a game that ends while you watch, for 30 minutes. Fetch every 60 seconds, headlines every 5 minutes.
- **Speed:** 80, 120 (Normal) or 170 px a second.
- **It hides** while the controls or the next episode card show, and when the video goes to the corner. Subtitles move up by 80 while it shows. It never takes focus, and a click on it does nothing.
- **On and off:** the Ticker button, or **T**. Off lasts for this video, and for the next episode of the same show if it starts within 15 minutes.
- **It fetches only while it can show.** It reads the same database as Sports, so it works where Sports does. No answer for 10 minutes, or nothing to show: no bar.
- **The code:** the queries are in `crates/events/src/ticker.rs`, but `crates/mobile` doesn't export them yet. The rules for order, finished games and hiding are in v1's `crates/app/src/ticker.rs`, in the `tvdash` repo. Copy what's needed, with its tests.

**Over streaming apps: later, and only after a test.** It would use "Display over other apps", like the cards in 9.4.

- The test app's label showed over Netflix, YouTube TV, YouTube and Apple TV for a few seconds (2026-12-29). A moving bar for a whole show is untested.
- **Test:** the bar over each app for a full episode on the Vizio. Good when the video stays smooth, the bar doesn't stop or vanish, clicks and keys still reach the app, and the app's own subtitles can be read.
- **Then** add **Ticker over streaming apps**, off by default, with a switch per app. It can't see the app's controls or move its subtitles, so a click on the bar hides it until the app is opened again.

---

## 6. Openings

A moving version of the phone's is on Jason's preview page, "tvdash v2 openings". The TV version there is Beam's, so ignore it. Times are in milliseconds.

### 6.1 TV: the evening unrolls (2.5 s)

<img src="screens/tv-24-opening.png" width="480">

On `bg`, in the look of the hour. Jason approved it on 2026-12-31. The clock is the only thing on screen, then it takes its place and the evening rolls out from Now:

| Start | Length | What |
|---|---|---|
| 60 | 360 | The time fades in at the middle of the screen, at 1.8 times its size on Home, growing to 2 |
| 580 | 720 | It moves to its place in Home's header, `cubic-bezier(0.6, 0, 0.15, 1)` |
| 650 | 550 | The dock slides in from the left. Its items follow from 800, 55 apart, 380 each, 14 px from the left |
| 1000 | 450 | The Now line draws downwards. Its label fades in |
| 1000 | 800 | The timeline's panel opens from left to right |
| 1120 to 1770 | 550 each | Hours and blocks open from left to right, each when the time reaches its left edge |
| 1300 | 350 | Day and weather |
| 1350 | 450 each | "Continue watching", the title and the buttons come up 26 px, 90 apart |
| 1500 | 500 | The picture comes in 60 px from the right |
| 2250 | 250 | The focus ring |

- `cubic-bezier(0.15, 0.7, 0.25, 1)` where nothing else is named. Only position, size, clip and opacity change.
- **Waits** with only the clock, until Home is ready, 6 seconds at most.
- Any key or click jumps to the end once Home is ready.
- It plays when tvdash opens on the TV with nothing playing, not when it comes back from another app.

### 6.2 Phone: tiles flip in (0.9 s)

Plays on a **fresh start** only. Coming back from another app goes straight to where you were. Skip it when the app opens with the TV connected.

Use Android's splash screen with a black background and the app icon, and take over from it without a gap:

| Start | Length | What |
|---|---|---|
| 180 | 170 | Icon shrinks to 60% and fades out |
| 250 | 300 | Clock and date slide in 40 dp from the right |
| 270 + 38 per tile | 290 | Each Start tile turns from −90° to 0° around its vertical center line, in reading order |

Ease-out (cubic) for all. Data still loading: flip the tiles in with their plain color and fill them when it arrives.

### 6.3 Both

- Off when "Opening animation" is off, or when Android's own "Remove animations" is on.
- **App icon:** not decided. The lens went with Beam. Show Jason a proposal.

---

## 7. The phone while it's plugged in: just the engine

The phone runs tvdash, plays the video, and makes the connections. **Everything Jason sees or uses is on the TV.**

### 7.1 The phone's screen

- **Black (`#000000`), full screen, at the lowest brightness** (`screenBrightness = 0f` on that window only), with the system bars hidden. No clock, no video information, no Leaf, no texts. The Pixel's screen is OLED, so black pixels are off.
- **It's black, not switched off.** The phone and the monitor share one screen timeout, and locking the phone is reported to lock the desktop too ([review](https://tech.yahoo.com/phones/articles/android-desktop-mode-almost-made-190010637.html), not checked here). Keep the screen on (`FLAG_KEEP_SCREEN_ON`) while connected and only then.
- Whichever way it lies: don't turn the screen or lock it sideways.
- On unplugging, put brightness and system bars back **before** the Start screen shows.

### 7.2 A tap on the black screen

A tap does nothing to the TV. It shows two things for 5 seconds, in the middle, at normal brightness: "Running on the TV" and one button, **Show on TV**, which opens tvdash there again. Then black.

Tapping a button is something Android accepts, so this is the way out when the TV shows nothing. Normally the taskbar's icon on the TV does it (2.1). After 10 seconds without a window on the TV, they show by themselves and stay.

### 7.3 Other apps, and the way back

**Untested. Try these first (milestone 15).** tvdash uses Android's desktop instead of building its own.

- **Streaming apps** open full screen on the TV. tvdash stays open behind them, on its page.
- **Back to tvdash:** move the mouse to the bottom edge, and click tvdash in Android's taskbar. With the keyboard, Android's own app switching keys.
- When tvdash is in front again, it pauses the streaming app's video if notification access allows it.
- **Messages, Phone and Autel** open as a small window over tvdash, 720 × 860 on the right (`ActivityOptions.setLaunchBounds` on the TV's display). A video keeps playing. Closing the window is enough to be back.
- If Android ignores the size and opens one full screen, the way back is the same as from a streaming app.

### 7.4 If tvdash has to stay a projected layer

The fallback when milestone 15's tests fail. `PhoneActivity` holds the `Presentation`, as built:

- The layer has to close when another app opens on the TV, so nothing can sit over tvdash. Messages and Autel take the whole TV, and a video pauses.
- **The way back** is then a small bar at the top center of the TV, **Back to tvdash**, over the other app: 64 high, 24 from the top, `box`, radius 32. It shows for 5 seconds, and again when the mouse touches a strip of 480 × 6 at the top edge. It needs "Display over other apps". The test app's label showed over Netflix, YouTube TV, YouTube and Apple TV (2026-12-29), but a click on it is untested.
- Everything else in 4 and 5 stays, with the corner video and glance.

### 7.5 Where everything from the old phone screen went

| It was on the phone | Now |
|---|---|
| Minutes left, end time, clock, weather, Leaf | Glance (4.5) |
| Play / Pause on a tap | The TV only |
| Texts and calls, 10 seconds | The card on the TV (9.4) |
| Leaf alarm's Stop, Snooze, Open Autel | The alarm's card on the TV (9.6) |
| Connecting to Plex, errors, **Retry** | On the TV, as in 9.7 |
| Show on TV | The taskbar on the TV (7.3), and the tap (7.2) |

### 7.6 What still shows on the phone

Android puts these there, not tvdash: its Desktop or Mirror question on connecting, permission questions, the lock screen, and a ringing call. First run is there too (10).

---

## 8. Metro: the phone app

### 8.1 Style

| Token | Value |
|---|---|
| Background | `#000000` |
| Accent / accent tile | `#1BA1E2` / `#0E70A0` |
| Tiles | `#222222`, `#262626`, `#333333` |
| Purple / live / advisory | `#6A3FA0` / `#A20025` / `#F09609` |
| Text / soft text | `#FFFFFF` / `#A0A0A0` |
| Font | Open Sans: 300 for titles and big numbers, 400 text, 600 for the "‹ LIBRARY" back line |

- 20 dp side margins, 8 dp between tiles, **square corners**, no shadows. Titles in lower case, except names of movies, shows and apps.
- Tiles fill the width in equal columns, so they stretch to the real screen. The pictures are 390 dp wide.
- Bottom bar: **home · library · apps · info**, 78 dp, `#1A1A1A`, plus the system's own bottom space. The current one is white with an accent line. Not shown on Start or in the player.
- **Exit:** a power icon at the top right of **every page**, 28 dp drawn, 48 dp to tap, in the same place each time: 20 dp from the right, just below Android's status bar. In the upright player it sits on the video's top right corner. Sideways it is right of the clock and hides with the controls. What it does: 9.5.
- Pressing a tile tilts it slightly. Everything tappable is at least 48 dp.
- Tiles with a counter ("1/4") change item every 6 seconds.
- Upright only, except the player.

### 8.2 Start, Apps, Information

| Start | Apps | Information |
|---|---|---|
| <img src="screens/phone-01-start.png" width="240"> | <img src="screens/phone-02-apps.png" width="240"> | <img src="screens/phone-03-information.png" width="240"> |

**Start:** clock, date, weather. Then the Resume tile, continue watching, Leaf (opens Information), library, three last used apps and all apps, games, settings.

- **Games tile:** red with a count while games are live, cycling through them. Grey with "next 6:00" when there are games today but none live. No games: gone, and settings takes the row.

- **Texts and calls:** a row under the big tile, **only while there is something new**. Texts `#00756B`, missed calls `#333333`: the count, the newest name and when. If there is only one of the two, its tile fills the row. Start scrolls when it doesn't fit. [Picture](screens/phone-19-start-texts.png)
- tvdash shows **no pop-up of its own on the phone**; Android already does.

**Apps:** the last used app large on top, the rest three across by last use. Logos only.

**Information:** advisory when there is one, weather now, Leaf with **check now** (loads it again) and a **bell** for the alarm (9.6), tonight, 5 days, next hours.

### 8.3 Library

| Library | Browse all | Letters | A letter |
|---|---|---|---|
| <img src="screens/phone-05-library.png" width="200"> | <img src="screens/phone-06-browse-all.png" width="200"> | <img src="screens/phone-07-letters.png" width="200"> | <img src="screens/phone-08-letter-open.png" width="200"> |

- **movies** and **tv series** open Browse all: 10 random picks, A–Z, new every visit.
- The blue **all** tile opens the letters. Empty letters are grey.

### 8.4 Movie, show and season

| Movie | Show | Season |
|---|---|---|
| <img src="screens/phone-09-movie.png" width="240"> | <img src="screens/phone-10-show.png" width="240"> | <img src="screens/phone-11-season.png" width="240"> |

- **Movie:** poster beside a big Resume tile, then from start, trailer, summary, cast, collection, extras.
- **Show:** the same, with a tile per season showing how much is watched.
- **Season:** the list opens with the next episode highlighted and in view.

### 8.5 Collections

| All | One |
|---|---|
| <img src="screens/phone-12-collections.png" width="240"> | <img src="screens/phone-13-collection.png" width="240"> |

- **All:** the collection in progress on top, then two across, A–Z, with the same letter tile.
- **One:** play next, order, hide watched, then posters three across with the full title and year.

### 8.6 Scoreboard

<img src="screens/phone-04-scoreboard.png" width="240">

- The day in start order, with a line at the current time. Opens with that line in view.
- Red = live, blue = later, grey = final. The tile on the right is the watch button (9.3).

### 8.7 Player

<img src="screens/phone-14-player-upright.png" width="240"> <img src="screens/phone-15-player-sideways.png" width="480">

- Upright: video on top, tiles below, next episodes under them. Sideways: video full screen, tiles along the bottom, hidden after 4 seconds.
- Turning the phone switches between them **without restarting the video**.
- **mini** uses Android's picture-in-picture.

### 8.8 Settings

| Settings | Sports |
|---|---|
| <img src="screens/phone-16-settings.png" width="240"> | <img src="screens/phone-17-settings-sports.png" width="240"> |

Eight settings: Accounts, Playback, Apps, Sports, TV screen, Texts and calls, Look, About. Same options and stored values as the TV (5.10). Phone only: **Look** also has the accent color, and **Sports** has "Show games tile". Sub-pages without a picture follow the Sports page: title, one line of help, rows.

### 8.9 Home Screen widget

| Wide | Tall |
|---|---|
| <img src="screens/phone-20-widget-wide.png" width="240"> | <img src="screens/phone-21-widget-tall.png" width="240"> |

**One widget, "tvdash", that changes layout as it's resized.** Build it with Glance and `SizeMode.Responsive`. No single-tile widgets.

| Layout | Size when drawn | Shows |
|---|---|---|
| **Wide** (default when added) | 350 × 190 dp, about 2 rows | Poster, title, time left and play. Under it: Leaf, games, library |
| **Tall** | 350 × 430 dp, about 4 to 5 rows | The big resume tile, Leaf, games, three last used apps, all apps |

Use the largest layout that fits, and stretch the tiles to the space. Full width only. The wallpaper and icons in the pictures are only there for scale.

| Tap | Opens |
|---|---|
| Resume, or anywhere on the poster | The video, playing from the saved place |
| Leaf | Information |
| Games | Scoreboard |
| Library, all apps | That page |
| An app's logo | That app |

- **Looks:** Metro colors. Tiles are square inside, but Android rounds the outside. Text uses Android's own font, since widgets can't load the app's.
- **Refresh:** right away when a video pauses or stops, and when the app loads new data. Otherwise every 30 minutes, or every 15 while a followed or shown game is live. Don't run it when no widget is placed.
- **Games** always say when the score was loaded: "as of 2:58". None live: grey, with the next game. None today: library takes the space.
- **Leaf** follows 9.1. Not charging: the weather is there instead.
- Nothing to continue: the newest just added movie, with play. Signed out: one tile, "Open tvdash to sign in".
- Keep the last good data, so it's never blank after a restart.
- After an exit (9.5) the widget stays and keeps refreshing.

### 8.10 Screen saver: big type

<img src="screens/phone-27-screensaver.png" width="240">

A real Android screen saver (`DreamService`), so the phone can show it while it charges, with tvdash closed. **Moving version, sped up:** [`screensavers.html`](screensavers.html).

- Black, Open Sans 300, three lines much wider than the screen: the **day** in the accent color, 190 dp · the **time** in white, 440 dp · the **weather** in `#6B6B6B`, 130 dp. Tops at 90, 230 and 610 on an 844 dp screen.
- Each line drifts slowly from one end to the other and back, eased at both ends, the middle one against the others. About 60 seconds each way.
- At the bottom one line, 22 dp, that changes every 8 seconds: it slides out to the left over 0.6 seconds and the next comes in from the right. In turn: Leaf, a live or the next game, unread texts, up next. Leave out what there isn't.
- **It can show over the lock screen, so texts are a count only**, "3 unread", never a name. 
- `isInteractive = false`: any touch ends it. `isFullscreen = true`. `isScreenBright = false` from 10 PM to 6 AM.
- Refresh the Leaf every 60 seconds, scores every 60 seconds while a game is live, weather every 30 minutes. No network: the time and day only.
- **Turning it on:** Android's Settings › Display › Screen saver, then tvdash. Add a row in tvdash's Settings › Look, "Screen saver", that opens that page (`Settings.ACTION_DREAM_SETTINGS`).
- It doesn't run while the phone is plugged into the TV, because that black screen stays on by itself (7).

---

## 9. Shared rules

### 9.1 Text

- Time left: `26 min left`, `1 h 12 m left`. End time: `ends 9:08`. The TV uses AM and PM only where it could be unclear.
- Leaf: `85% by 12:10 AM`. The target is `target_pct` and the time is the session's `stop_at`; don't fix it at 85.
- **The Leaf's charge is worked out, not read from the car:** start charge + minutes since plugging in ÷ `minutes_per_pct`, up to the target. My-Dashboard only has it while a charging session exists. Copy the rules and states (charging, done, idle, offline) from `crates/app/src/leaf.rs`; best is to move that logic to `core` so both apps share it. Refresh every 60 seconds.
- **Target reached, still plugged in:** `85% · done`, until the session ends.
- **Not charging: the weather takes the Leaf's place** on the phone's Start tile and in the widget, in `#3D5161`. The tile still opens Information. The Leaf comes back by itself when a session starts.

| Where | Shows when not charging | Picture |
|---|---|---|
| Start tile | What's coming, not the temperature, which is already under the date: "drizzle, at 11 pm · low 33°". Nothing coming: tomorrow, "friday, 39° · rain" | [22](screens/phone-22-start-not-charging.png) |
| Widget, wide | "41° cloudy" | [23](screens/phone-23-widget-wide-not-charging.png) |
| Widget, tall | Temperature, icon, sky now and what's coming | [24](screens/phone-24-widget-tall-not-charging.png) |
| Phone Information page | "leaf · not charging", no number | |
| TV | Left out of the status pill, glance, the timeline and the column beside a video (4.4). Information has no Leaf panel | |
- Episodes: `S3 E10` when short, `Season 3 · Episode 10` when there's room.

### 9.2 Apps

YouTube TV, Netflix, YouTube, ESPN, Apple TV, Disney+, Hulu, Prime Video, Crunchyroll, Tubi, Fandango at Home. Use the package names confirmed by the test app.

Logos are in `assets/logos` and colors in [`brand.rs`](https://github.com/Wolvie1975/tvdash/blob/development/crates/app/src/brand.rs) in the `tvdash` repo. Near-black tiles are lightened so they show on black.

### 9.3 Watch buttons

1. Read the game's channels from `Broadcasts`.
2. Go through the services Jason has on, in this order. The first match gets the button.

| Order | Service | Carries |
|---|---|---|
| 1 | YouTube TV | ESPN, ESPN2, TNT, TBS, ABC, CBS, FOX, FS1, NBC, NFL Network and other normal channels |
| 2 | ESPN | Games only in the ESPN app |
| 3 | Prime Video | Thursday NFL, its NBA games |
| 4 | Netflix | Its NFL games |
| 5 | Apple TV | MLS |

3. The button opens the service's app, not the game or the channel: the schedule has channel names but no links for watching. The game's channel is shown on the card, so Jason knows what to pick.
4. **No match: no button.** Show "On Paramount+, which you don't have", or just the channel.

Keep this table in one data file, easy to change. Check the channel list with Jason; rights change every season.

### 9.4 Texts and calls

<img src="screens/tv-03-text.png" width="720">

tvdash tells you about them and opens the real apps. It never shows a message's text, and has no reading or replying.

**Where it comes from:** a `NotificationListenerService`, looking only at the default Messages app (`Telephony.Sms.getDefaultSmsPackage`) and Phone app (`TelecomManager.getDefaultDialerPackage`).

| Count | How |
|---|---|
| Unread texts | Messages still waiting in the Messages app's notifications. Leave out group summaries, or each text counts twice |
| Missed calls | The Phone app's missed call notifications |

- It counts what still has a notification. One that's swiped away unread leaves the count. That's expected.
- Keep only the name, time and count, in memory. **Never save or log message text.** Android hides the text of login codes; the name and count still work.
- No access given: no tiles, no counts, no reminders to turn it on, except in Settings › Texts and calls.

**On the TV, when a text arrives:** a card slides in from the right, over the show: 440 wide, 24 from the top and right, `bg`, radius 48. An icon with `3 unread` and the time, "Sam sent a text" at 40 / 600, and **Open**. It takes 250 ms to come in and goes after 5 seconds. With glance open, its texts part changes instead.

- **The card's color says what it is:** the page's own for texts and calls, green for the Leaf.
- It **never takes focus** and never pauses the video. Click it, or press **M**, to open Messages while it shows.
- Several within 5 seconds share one card: "Sam and 2 more".
- **Incoming call:** the same card with "Alex is calling", for as long as it rings. M opens the Phone app.
- "Count only" shows "New text · 3 unread", with no name. "Off" shows no card. The counts in the dock and glance stay.
- **Over Netflix, YouTube TV and other apps**, this needs Android's "Display over other apps". The test app's label worked over Netflix, YouTube TV, YouTube and Apple TV (2026-12-29). Without the permission, nothing shows until you're back in tvdash.

**The buttons and tiles** open the real app, on the TV as a small window (7.3) when connected and on the phone when not. If the app won't open on the TV, say so on the TV.

### 9.5 Exit

The phone's power icon, the TV's Settings › **Quit tvdash** and turning the TV off (2.4) do the same thing:

1. Pause, save the place and report it to Plex. Wait 2 seconds at most.
2. Stop `PlaybackService` and release the player.
3. Close both screens and remove tvdash from recent apps (`finishAndRemoveTask`). The TV goes back to Android's desktop or the mirrored phone.

- Don't ask "are you sure?". The place is saved.
- Don't kill the process. Android keeps the notification listener (9.4) running if access is on, but it shows nothing until tvdash is opened again.
- **While connected, the phone has no exit.** Use the TV's.
- Alarms that were set still ring (9.6).
- After an exit, plugging into the TV doesn't open tvdash by itself. Opening it again is a fresh start, with the opening.

### 9.6 Leaf alarm

| Turned on | Ringing |
|---|---|
| <img src="screens/phone-25-leaf-alarm-on.png" width="240"> | <img src="screens/phone-26-leaf-alarm-ringing.png" width="240"> |

When the Leaf reaches its target there is **always a quiet notification**, "Leaf reached 85%", with an **Open Autel** button. An **alarm rings only if the bell is on for that charge**.

- The bell is on the Leaf tile in Information on the phone, and a button in the Leaf panel on the TV, only while charging. Outline = off, filled = on, with "alarm 12:10 am" in place of the target time.
- **It turns itself off** when the alarm is stopped or the session ends. The next charge starts with it off.
- Schedule both with `AlarmManager`: `setAlarmClock` for the alarm, so it works in deep sleep and Android shows it as the next alarm. Schedule again after a restart.
- **The time is an estimate** from the charging speed, `stop_at`. While the bell is on, check the session every 15 minutes and move the alarm if it changed.
- **When it's due, check the session once more**, 5 seconds at most. Ended: don't ring. Later than thought: move it. No answer: ring anyway.
- It rings on the phone's alarm volume with the phone's alarm sound, over the lock screen, with three choices:
  - **stop** ends the alarm.
  - **snooze** rings again in 10 minutes.
  - **open autel** ends the alarm and opens the Autel Charge app. On a locked phone, ask for the unlock first (`requestDismissKeyguard`).
- After 10 minutes unanswered it stops and leaves the notification.
- "Ring early" in Settings › Accounts › Nissan Leaf: off (default), 5, 10 or 15 minutes.
- It works after an exit (9.5). That's the point of it.
- **tvdash only opens the Autel app.** It doesn't control the charger. Find Autel Charge's package name on the phone (`adb shell pm list packages | grep -i autel`), add it to `<queries>`, and open its launch intent. Not installed: leave the button out.

**While connected**, the sound comes from the phone and the choices are on the TV. The video keeps playing.

<img src="screens/tv-04-alarm.png" width="720">

- The card of 9.4 in `leaf`, 440 × 474, for as long as it rings: "Leaf reached 85%", **Stop** (S), **Snooze** (Z), **Open Autel** (O). Click or press the key. Nothing takes focus.
- **Open Autel** opens it as a small window on the TV (7.3). The video keeps playing. If it won't open on the TV, say so there.
- **Over a streaming app** the card needs "Display over other apps" (9.4), and only the mouse works on it, because the app has the keyboard.
- **An alarm must always have a way to stop it.** If the card can't show on the TV, the phone shows its own ringing screen, as when it isn't connected. It's the one exception to the black screen.
- Without the alarm, the card shows for 5 seconds with no sound, with **O** Open Autel.

### 9.7 When something is missing

| Problem | Do |
|---|---|
| Plex unreachable | Show what's saved from last time, with "Plex isn't answering" and **Try again**. Apps, Information and Sports keep working |
| Weather, Leaf or scores fail | Keep the last value with its time ("as of 8:10"). After 6 hours, hide it |
| No artwork | `box-high` with the title |
| A list is empty | One plain sentence and one button. No blank pages |
| Signed out of Plex | Straight to sign-in |

Keep the last good lists and posters on the phone, so the TV and the phone app open with something at once.

---

## 10. Not designed yet

These have no picture. Build a plain version in the page's own style, and show it to Jason before polishing.

| Missing | Plain version |
|---|---|
| **First run** | On the phone, before plugging in: one step per page (network permission, Plex code, Leaf, scores, weather place), because Android asks for permissions there. Plugged in too early: the phone keeps showing it, and the TV says "Finish setup on the phone" |
| **Signed out of Plex later, while connected** | On the TV: the code, "Enter this at plex.tv/link", and **New code** |
| Cast & crew, Extras | A list or grid in the movie page's style |
| Game details | The score by period, place and channel |
| TV pages with a video in the corner, other than Home and Library | The rule in 4.4 |
| **Change what's next** (5.1) | A list like the Library's Continue watching |
| Settings pages other than Display, Accounts, Ticker and Server | Same frame and rows as Display |
| Collection letters on the phone | Same as 8.3 |

---

## 11. Quality

- Smooth: no dropped frames you can see in lists, or when the video moves to the corner and back, on the TV at the output it uses (section 4).
- Load images at the size shown, on a background thread. Never hold every poster in memory.
- Compose previews for each screen with sample data, so a design can be checked without a TV.
- Unit tests for the plain logic: up next, watch button choice, letters and sorting, time text, sunrise and sunset, where the timeline's blocks go, the colors from a picture and their contrast, which games are large, `TvState` changes. For Rust, tests in `crates/mobile`.
- Every button has an accessible name. "Remove animations" is respected.

---

## 12. Milestones

Stop after each one. Jason tests a **release** build.

| # | Build | Done when |
|---|---|---|
| 1 | Project, `crates/mobile`, Plex sign-in, Continue watching as a plain list | A real title plays on the phone and resumes at the right place |
| 2 | Two screens: service, `DisplayWatcher`, plain TV and phone pages | Every row of 2.2 is right, five times in a row |
| 3 | Stream choice and conversion | A list of Jason's difficult files plays, including DTS and picture subtitles |
| 4 | Metro style, Start, Library, movie, show, season, collections | A film started on v1 resumes on the phone, and the other way round |
| 5 | Phone player, upright and sideways | Turning the phone never restarts the video |
| 6 | ~~Windows look~~ Built, and replaced by 16: Home, player | An evening of TV works with keyboard and mouse |
| 7 | ~~Windows look~~ Built, and replaced by 16: Library, Browse all, Movie, Show, Collections | Every title can be reached with the keyboard alone, and with the mouse alone |
| 8 | ~~Phone under the TV~~ Built, and replaced by 15 | – |
| 9 | Information on both, Leaf, weather | The Leaf shows while charging, on every TV page. The alarm rings with the phone locked and tvdash closed |
| 10 | Apps and Sports on both, watch buttons | Each of the five services opens on the TV |
| 11 | Texts and calls on both | A text shows on the TV, and the count drops when it's read in Messages |
| 12 | Settings on both | A change on one screen shows on the other |
| 13 | Widget, both screensavers | Resizing switches between wide and tall, and resume starts the right video. The TV's screensaver runs all night without a frozen picture, and the phone's shows while charging with tvdash closed |
| 14 | Openings, icon, first run, missing states, signed build | A clean install needs no help from a computer |
| 15 | One window on the TV, the phone as the engine (2, 7), still in the old look | An evening of TV without touching or looking at the phone, including Netflix and back. Then unplug: the phone app is as before |
| 16 | The Material look (4, 5) | Every page looks like its picture, and every title can be reached with the mouse alone and with the keyboard alone |

### Milestone 15, in order

**1. Test first**, in the test app (`:app`). Jason does each on the Pixel and the Vizio, in Desktop mode, and the results go in `docs/android-test-results.md`:

| | Test | Good when |
|---|---|---|
| a | Open it from the TV's taskbar | It fills the TV, with no title bar or taskbar. The test app was granted full screen on 2026-12-28 |
| b | Open Netflix, then go back | One click brings back the same page |
| c | Open Messages during a video | A small window, and the video keeps playing |
| d | Unplug during a video, plug in again, five times | Paused each time, and the phone shows the same place |
| e | An evening with the phone's screen black | The TV stays on |
| f | Move a playing video from full screen to the corner and back | No restart, no black flash |

**If a or d fails,** keep the projected layer (7.4) and go on from step 3. If only c fails, Messages opens full screen. If f fails, stop and tell Jason, because the corner video needs it.

2. `TvActivity` as the window, and the launcher icon's way to it (2.1). Remove `tvHiddenByApp` and closing the layer when an app opens.
3. Put Plex's connecting, errors, Retry and sign-in code on the TV. **Before step 4**, because today Retry is only on the phone.
4. Replace `under/UnderTvScreen.kt` with the black screen and its tap (7.1, 7.2). In `PhoneActivity`: lowest brightness, no sideways lock, put both back on unplugging.
5. Settings on both: **Texts and calls** in place of Phone under the TV. Move Dim at night to Display, and drop `dimWhilePlaying` and `showLeafCharging`. The screensaver already uses `dimAtNight`, so keep its stored value.

### Milestone 16, in order

Stop after each, so Jason can see it on the TV. The old look stays until step 6, behind a switch in Settings › About, so there's always a working TV.

1. Light and dark, colors from the artwork, type, shapes, focus ring, dock with the counts, frame (4.1 to 4.3, 4.6), and **Home**.
2. Player with all its controls, the next episode card, the corner video and glance (4.4, 4.5, 5.9). Today, going to another section calls `PlaybackService.stopPlayback()`: that has to go.
3. Library, Browse all, Movie, Show, Collections.
4. Apps, Information, Sports, Settings with every account changeable on the TV (5.10) and the Server page. Then the **ticker over Plex** (5.12), and its test over streaming apps.
5. The cards for texts and calls, and the Leaf alarm once the ringing alarm itself is built (9.6). As of 2026-12-30 the app has only its "ring early" setting.
6. Opening (6.1) and screensaver (5.11). Then remove `tv/windows/`, the switch and Inter.

### Milestone 1 build and test

The production app is the Gradle `:mobile` module. The hardware test app remains
in `:app` so both can be installed on the same Pixel.

Run from the repository root, one build at a time. The bridge script runs the
ARM64 Rust build and the host UniFFI generator in memory-capped scopes.
It puts the generated Kotlin and ARM64 library under the production module’s
ignored build directory. The first run also updates `Cargo.lock`.

```bash
bash scripts/build-mobile-bridge.sh
source scripts/android-env.sh
android/gradlew -p android :mobile:assembleRelease
adb install -r android/mobile/build/outputs/apk/release/mobile-release.apk
```

Open **tvdash** on the Pixel. Allow local network access, link the displayed
code at `plex.tv/link`, then select a Direct Play title in **Continue Watching**.
Play long enough to make progress, pause, and reopen the app. Select the same
title and compare the resume time. The server must provide a reachable HTTPS
connection. The release is signed with the local debug key for phone testing.

---

## 13. Where the pictures differ from this spec

| Picture | Difference |
|---|---|
| All | Titles, scores and the Leaf's numbers are samples. **The light ones are the same evening moved to 2:42 PM.** **The TV's artwork is drawn by hand as a stand-in** for Plex's posters and art |
| TV Home | App names stand in for the real logos |
| TV Show | Every episode has the same picture. The app uses each one's own |
| TV player | Drawn with a video, so the light one differs only in its panels. Shown with glance open. Closed, it's `tv-16` |
| TV ticker | Letters stand in for the team logos, and the headlines are made up |
| TV Sports | Letters stand in for the team logos, and the date with its arrows is left out |
| Phone Apps | ESPN is missing. It belongs there |
| Phone pages | Drawn at 3:02 PM; the TV at 8:42 PM |

## 14. Confirmed, and assumed

**Chosen by Jason:** everything on the monitor with the phone as just the engine, one screen made for Android, and **the Material dock on the left with the evening's timeline beside it, the counts of texts and missed calls in view, and light and dark by the time of day (2026-12-30 and 31)**. **Every main page, the opening and the screensaver in the new look, one at a time (2026-12-31).** Within those: less scrolling, a Watch button that only opens the app as long as the box names the channel, accounts that are easy to change, v1's Server page, and weather by city or by the phone's location. **v1's ticker over Plex, and over streaming apps later if a test passes, off by default (2026-12-31).** From before: the watch buttons in Sports, the Leaf's own panel in Information, the TV's Apps page as only a launcher (2026-12-31), how both screensavers move, the phone screens and their opening, what happens on plugging in and unplugging, quitting when the TV is turned off, the list of sports services, the options and defaults in Settings, having no search, texts and calls as in 9.4, the power icon on every phone page, the widget in its wide and tall sizes, weather in the Leaf's place when it isn't charging, and a Leaf alarm when it reaches its target.

**Not confirmed by Jason, and they matter:** one click after plugging in when Android won't let tvdash open by itself (2.1), and a video that keeps playing in the corner (4.4).

**Assumed, and easy to change:** sunrise and sunset as the times, the same font in light and dark, the counts' place in the dock, how the timeline fills and scrolls, glance and its G key, V for the corner video, the player's buttons and their order, T and the ticker's size and defaults, only one ticker style, the black phone screen and its tap, Z for Snooze, the Texts and calls page, no previews and no All sections, the 30 seconds before quitting when the TV is off, exit without asking, how often the widget refreshes, the Leaf alarm being off until turned on for a charge, its snooze and early choices, the refresh and hide times, the grey games tile, jumping to a letter by typing, and for texts and calls: the M key, the times, incoming calls, and the setting with its three choices.
