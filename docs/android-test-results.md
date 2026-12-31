# Pixel 11 and Vizio V4K55C-0801

## December 31, 2026 · Step A1 (UI update) · Desktop · Activity

| Test | Result | Notes |
|---|---|---|
| **a** Open from TV taskbar | **Pass** | Confirmed by Jason on Pixel + Vizio in Desktop mode. |
| **b** Open Netflix, then back | **Pass** | One click on **tvdash test** in the TV taskbar returned to the same screen. |
| **c** Messages as small window over video | **Fail** | Android 17 Desktop mode ignored `setLaunchBounds(Rect(1160, 80, 1880, 940))` and launched `com.google.android.apps.messaging` in `mode=fullscreen` with `visible=false` behind `TvActivity`. Per spec section 3, Messages will open full screen. |
| **d** Unplug / plug in 5× during video | **Pass** | Video paused and phone showed the same position. |
| **e** Black phone screen keeps TV on | *Pending* | Verify during evening / prolonged session. |
| **f** Full screen ↔ Corner video | **Pass** | Moved/resized the same `SurfaceView` smoothly with no restart or black flash. |
| **2.4** Pause active streaming media | *Pending* | Test `MediaSessionManager.getActiveSessions` pause button in Test menu. |

**Decision:** Because **a**, **b**, and **d** passed (and **f** passed), proceed with **`TvActivity` as one normal Android window** (Step A2). Messages opens full screen.

## December 28, 2026 · Step 3 release · Desktop

- Connecting HDMI while the app was open produced separate screens but a black TV picture. The media session reported a MediaCodecVideoRenderer error at 00:00.
- Launching with HDMI already connected showed the test pattern. Jason confirmed motion, sound from the TV and an advancing phone counter. A later ADB sample showed paused playback at 32,738 ms without a session error.
- Android reported 1920 × 1080 at 60 Hz with a 1382 × 777 window. The taskbar was visible. No 3840 × 2160 mode appeared in the reported list.
- The ten-minute run, repeated reconnects and mirror mode are still unverified.

## Step 4 release · Desktop

With HDMI connected, the app reported `fullscreen granted`, a 1920 × 1080 window at 60 Hz, one player and a first frame on display 2 at 0 ms. Visual confirmation and unplug/reconnect testing remain open.

Jason resumed on the phone after unplugging. Exact position continuity was uncertain. On reconnect the TV window disappeared. The original process (5149) and phone activity remained active with one player paused at 11,469 ms and no media error. Android assigned display 4. ActivityTaskManager recorded BAL_BLOCK, result 102, for TvActivity at 14:58:45 and again at 15:00:28 after Reopen TV screen. The activity approach failed this reconnect.

## Presentation comparison · Desktop

The updated release reported no activity on display 4 after the launch request. Selecting Presentation in the test menu and reopening the TV screen reported a first frame at 0 ms, 1920 × 1080 at 60 Hz and a 1920 × 1080 window. The media session was paused without error. This check used an already connected TV. Reconnect and input testing remain open.

### First measured Presentation handoff

The test menu showed one player after reconnect. The first TV launch attempt raised `WindowManager.InvalidDisplayException` at 15:06:13. A second request at 15:06:21 displayed the video. Automatic reopening remains unverified.

| Time | Event | Saved position | First frame position |
|---|---|---:|---:|
| 15:05:54 | TV 5 to phone 0 | 24,306 ms | 24,312 ms |
| 15:06:12 | Phone 0 to TV 6 | 38,890 ms | 38,902 ms |

The media session reported paused at 38,890 ms without an error. The visible TV window was 1920 × 1080 at 60 Hz.

### Timed Presentation retries · Desktop

Jason selected **Desktop** on the Android connection prompt and waited the full 10 seconds before reporting that the TV window did not appear. The log does not establish how many retries remained when he selected Desktop.

On reconnect the Vizio became display 7. PhoneActivity lost focus at 15:11:18. Android rejected all eight attempts by 15:11:29. The phone still showed one player and playback stayed paused. After opening the phone menu, display 0 held focus. Reopen TV screen at 15:13:46 showed the first frame on display 7 at the saved 26,178 ms. Focus and elapsed time both changed, so this does not isolate the cause.

The immediate-launch build opened display 7 on the first attempt at startup with HDMI attached, even with phoneFocus=false. It reported a first frame and a full 1920 × 1080 window. Phone focus alone is not a universal prerequisite. A physical reconnect remains untested on this build.

### Immediate launch · Desktop reconnect

On display 8 the system rejected five attempts as a non-suitable display. The second rejection at 15:20:25.886 fell inside the brief phone focus interval from 15:20:25.876 to 15:20:25.939. Focus alone does not explain the failure.

At 15:21:37 an ADB tap on a blank area of the phone triggered the focus retry. The app attached at 35,000 ms and reported a frame. The TV capture was black and Android reported the external display OFF. A targeted wake event on display 8 changed it to ON, and the TV capture showed the paused pattern at 00:00:35.067. No power settings changed. This was a manual recovery. Test Mirror next.

### Mirror comparison · Presentation on display 11

Jason confirmed selecting Mirror. Android reported the Vizio in display group 0. At 15:26:25 the app moved from display 0 to 11, saved 35,000 ms and opened Presentation on attempt 1. It logged the first frame at 35,000 ms. The TV was ON at 1920 × 1080, 60 Hz. Captures showed the full-screen pattern with embedded timecode 00:00:35.200 and separate phone information with the counter advancing from 611 to 613. The media session was paused at 34,994 ms. This was one observed reconnect with the player paused. Repeat while playing.

### Mouse routing · Mirror and Desktop

Jason reported that the mouse did not work on the monitor in Mirror mode. On the next Mirror connection, Android reported pointer display 0 (phone) while the Presentation was on display 13 (Vizio). The TV window covered 1920 × 1080 and the player logged a first frame at 35,000 ms. The previous Desktop connection had pointer display 12 matching the Vizio display ID. This establishes the routing difference. TV clicks and keyboard control still need separate checks.

### Step 5 · Desktop and Presentation on display 14

The pointer targeted the Vizio. After the phone regained focus, Presentation attached at 35,000 ms. The controls release installed afterwards opened a 1920 × 1080 window. ADB input directed at display 14 clicked +30 s and advanced the position to 00:30. The first arrow immediately after the click was not logged. Once focused, the window accepted arrows, Escape, Enter and Space. After five seconds of playback, Left sought back ten seconds instead of moving the selection. The player was left paused at about 00:50.

Jason reported that the physical mouse worked well in Desktop mode with Presentation. Keyboard routing, Back and focus after tapping the phone still need separate checks.

### Physical mouse after touching the phone

Jason confirmed that the controls hid and tapping the information screen caused no visible action. At 15:46:06 focus moved to the phone. The TV received a press at (77, 734) at 15:46:12 and regained focus, then received a press on Pause at (952, 1017) at 15:46:14. Playback was paused at 01:13.024 with no error. Jason deliberately clicked outside Pause to reveal the controls. This run did not test whether moving the mouse alone reveals them or whether Pause works as the first click.

On the next run the phone gained focus at 15:48:29. The only subsequent TV press at 15:48:37 landed on Pause (948, 1023). The TV regained focus and the session paused at 01:31.233. No extra focus click was needed. Jason confirmed that mouse movement alone revealed the controls before the click.

### Ten-minute playback · Desktop and Presentation

From 15:51:11 to 16:01:17, all 11 ADB samples showed the same app process playing at 1× with no media-session error. Playback made two loops. The Vizio remained on at every sample. The Pixel stayed at 100% on external power, with battery temperature between 25.2 °C and 25.6 °C. The phone counter rose from 730 to 1,335 between captures. The app was paused after the run at 02:02.651. Jason reported no visible stutter or audio dropouts.

### Desktop reconnect after the stability run

At 16:06:44 the app paused on the phone at 02:42.425 as the Vizio became display 15. Presentation opened on attempt 5 about six seconds later. The first TV frame was at 02:42.432, within 7 ms of the saved position. The session stayed paused with no reported error, and the test menu showed one player. The exact phone-side position at unplug was not recovered for this cycle.

On the next Desktop cycle, the video was reset to 00:00 before playback. The same process (27974) opened Presentation on display 16 on attempt 5. The saved position was 00:42.253, and the first TV frame was at 00:42.261. The media session stayed paused at the saved position with no error. This confirms the phone-to-TV handoff. Jason reported 00:22 next to Resume on the phone after unplugging. The exact TV position at disconnect was not captured for this cycle.

For the following cycle, Jason reported 00:22.630 at unplug. At 16:18:59 the same process paused at 00:22.545 and showed the first phone frame at exactly that saved player position. The phone remained paused with no media-session error. At 16:19:36, Presentation reopened on display 17 on attempt 4. The first TV frame was at 00:22.545, and the media session stayed paused at that position. The same app process handled both moves. The reported position did not advance while detached, so this verifies a paused round trip.

On the next Desktop cycle, Jason noted about 00:22 at unplug and 00:35 when plugging back in. The same process opened Presentation on display 18 on attempt 5. The app saved 00:38.262, and the first TV frame was at 00:38.266. The TV stayed paused at the saved position with no media-session error. The precise phone-side first-frame position was unavailable in logcat.

After the display 18 cycle, Jason reported that the app disappeared. Android showed the launcher in front and no TV Presentation window. The original app process and paused media session were still alive at 00:38.262. Bringing the existing phone task forward reopened Presentation on attempt 1 and produced a TV frame at 00:38.266. The reason the phone task left the foreground is unknown. This recovery was not a new cable cycle.

### Fifth Desktop reconnect in this session

The video started at 00:00. Jason reported about 00:22 at unplug and 00:34 when reconnecting. On display 19 Android rejected an initial window request. The next request sequence opened Presentation on its first attempt at 16:29:10. The app saved 00:38.371, and the first TV frame appeared at 00:38.375. The media session stayed paused without error, and the original process (27974) was still running. This was the fifth cable cycle in the display 15–19 series. The TV-side positions matched the saved positions within 8 ms across all five cycles. The exact TV-to-phone position was unavailable for some cycles.

### Step 7 · YouTube TV launch

The signed Other apps build installed on the Pixel 11 and all seven catalog packages resolved a launcher activity. Selecting **Open on TV** for YouTube TV requested display 4. Android reported YouTube TV focused on the Vizio (display 4, Desktop) and tvdash active on the phone (display 0). YouTube TV reported no active playback at the time of the check. This first check preceded the playback tests below.

During YouTube TV playback, Jason heard audio from the Pixel. Android attributed the active media track to YouTube TV and routed it to the built-in speaker. HDMI was connected but listed as non-default for the media strategy. After Jason switched to external audio, he confirmed playback on the TV. Android reported the active YouTube TV track on HDMI port 61, and the app remained on Vizio display 4.

### Step 7 · Netflix launch

Jason reported Netflix was open. Android confirmed Netflix on the Vizio (display 4) while tvdash remained on the phone (display 0). The follow-up check showed Netflix PlayerActivity on the Vizio, its media session playing at 1×, and its active movie audio routed to HDMI port 61.

Jason confirmed Netflix video was visible but looked dim and washed out. Android reported the Vizio at 1080p/60 Hz and advertised HDR support, while the sampled external composition reported BT.709/sRGB. The source title format and the TV's picture settings were not verified. Jason confirmed that YouTube TV looked normal on the same HDMI input. Jason reported that several Netflix titles looked dim and washed out. Turning off **HDR Playback** in the Pixel Netflix app improved the picture on the Vizio. The underlying cause was not isolated.

### Step 7 · YouTube color check

Jason reported that a YouTube color test looked good on the Vizio. Android confirmed YouTube on display 4 and its active audio track on HDMI port 61. YouTube and YouTube TV both looked normal on this HDMI input. The dim picture persisted across several Netflix titles.

### Step 7 · Remaining streaming apps

Initial feedback on the remaining streaming apps was positive, but Jason flagged an issue on further testing. Jason identified visible artifacting in Disney+ on the Vizio. In follow-up testing, he identified Captain America: Civil War as the affected title and reported that Ahsoka looked fine. Jason confirmed that Civil War looked good on the Pixel with HDMI disconnected, while the artifacting was visible on the Vizio. Android reported active playback on the Vizio at 1080p/60 Hz, HDMI audio, and use of the secure AVC decoder. The brief decoder log sample did not show an explicit error. Jason replayed Civil War on the Vizio in Mirror mode and did not see the artifacting. For this title and setup, the artifacting reproduced in Desktop mode. Playback was clean on the Pixel and in Mirror mode on the same TV. The underlying cause remains unverified. Per-app audio routing and input checks for the remaining services remain open.

### Step 7 · YouTube TV channel-link check

After Jason submitted the link test, YouTube TV was focused on the Vizio (display 9), with an active audio track on HDMI port 293. The sampled media session reported STOPPED despite the active track. The app log no longer showed the link request, and the current task did not expose a matching VIEW intent. Jason confirmed that the link opened the intended channel on the Vizio.


## Streaming app test summary

All seven catalog apps were installed on the Pixel and resolved a launch
activity. The table records observations from the TV session.

| App | TV picture or launch | Audio |
|---|---|---|
| YouTube TV | Opened on the Vizio and looked normal. A copied link opened the intended channel. | HDMI verified after selecting external audio on the Pixel. |
| YouTube | Color test looked normal on the Vizio. | HDMI verified. |
| Netflix | Played on the Vizio. Turning off HDR Playback improved the dim, washed-out picture. | HDMI verified. |
| Disney+ | Played on the Vizio. *Captain America: Civil War* showed artifacts in Desktop and looked clean in Mirror and on the disconnected Pixel. *Ahsoka* looked fine in follow-up testing. | HDMI verified in Desktop. |
| ESPN | Installed and launchable. Individual TV playback result unverified. | Unverified. |
| Prime Video | Installed and launchable. Individual TV playback result unverified. | Unverified. |
| Apple TV | Installed and launchable. Individual TV playback result unverified. | Unverified. |

A full app-by-app mouse and keyboard pass remains open.

### Step 8 · Notification access

On December 29 Jason enabled notification access. Android listed NoticeWatcher as granted, and the listener logged an initial snapshot of one unread text and zero missed calls. Live count changes and the TV overlay remain unverified.

After the test text arrived, the listener reported two unread texts and zero missed calls, up from one unread text.

After Jason read the text, tvdash still displayed two unread texts. Android still held one Google Messages notification with a count of two and two message entries. The listener count matched that notification. Reading the chat did not clear or reduce the notification during this check. Dismissing the specific Messages notification is the next check for removal handling.

Jason confirmed that the phone notification shade was empty and the test count remained at two. Android still listed one active Google Messages record with category message and number two. The discrepancy between the shade and the active list remains open. The test page label now says **Texts in notifications** to identify its data source.

The updated release rebuilt and installed successfully. The newly connected listener still reported two texts from the one active Messages record, confirming that the count survived an app restart because Android retained the record. This does not establish why the record was absent from the shade.

The Clear notifications release built and installed. On startup the listener still saw two texts and zero missed calls. The new button requests dismissal of the active text and missed-call records counted by tvdash and checks whether Android removed them. The on-device dismissal is pending a user tap.

Jason tapped Clear notifications. The app reported that Android retained the record after the dismissal request. Android still listed one Google Messages record, flagged as a conversation bubble, and tvdash correctly retained the count of two. No Messages cancellation or repost appeared at the time of the tap. Next, dismiss the bubble on the Pixel and recheck the active record and count.

The Pixel display was off while the monitor was active. After waking the Pixel, Jason saw no conversation bubbles. Android still listed the two-text Messages record, but now reported `isBubble=false`. The next dismissal attempt will test the record without bubble status.

After the bubble status cleared, Jason used Clear notifications again. At 10:36:22 the count changed from two texts to zero. Tvdash confirmed one record cleared and Android listed zero active Messages records. This verifies the button on an ordinary Messages notification. The first attempt while the record was a bubble did not clear it.

### Step 8 · Bubble settings and Messenger

The signed update built, installed and opened on the Pixel. Android resolved the default Messages app’s bubble settings activity and the Facebook Messenger launcher. Messenger is opt-in and starts off. Its count is separate from texts and missed calls, and Clear notifications is still scoped to texts and missed calls. The Messenger read test is documented below.

Jason confirmed that receiving a Facebook Messenger message raised the Messenger count and reading that same message lowered it. Both changes were verified visually. Exact counts were not captured in the aggregate log.

A later aggregate log confirmed Messenger count 1 at 10:54:24 and 0 at 10:54:30. Texts and missed calls both stayed at 0. Android reported no active Google Phone notification before the missed-call test.

### Step 8 · Missed-call receipt

Google Phone had no active records before the call. After it rang through, tvdash first logged one missed call, then two. Android showed two individual missed-call records with different call timestamps. One matched the test call and the other was from December 28. Both notifications were posted within the same second after the test call. The third Google Phone record had no missed-call category and was excluded. The count of two matched the records Google Phone posted. Jason confirmed the expected caller appeared under **Latest missed call**. Jason then used **Clear notifications** and confirmed the caller name disappeared. At 10:59:08 the count dropped to zero, tvdash confirmed two records cleared, and Android listed no active Google Phone records.

### Step 8 · First TV label attempts

Android granted overlay access and accepted the test label twice on Vizio display 3. Jason did not see it. The built-in screen was off and PhoneActivity was running on the Vizio at the time of diagnosis, so the intended two-screen setup was not established. Waking the built-in display and bringing the existing tvdash task forward on display 0 restored tvdash on the phone and YouTube on the Vizio. The label still needs visual confirmation in that setup.

A live retest on display 3 showed that the label had a surface and a top-right frame but was marked invisible for the sampled interval. Android reported visible Settings and System UI windows with `HIDE_NON_SYSTEM_OVERLAY_WINDOWS`. Bringing YouTube forward left two Settings windows drawn on the Desktop. Close the Settings window on the Vizio and repeat with YouTube visible. The ability to display the label over streaming playback is still unverified.

After closing Settings, Jason confirmed seeing the label. At 11:07:32 Android logged it on Vizio display 3. YouTube was on display 3 and tvdash was on the Pixel. Playback continuity was not confirmed. Test with YouTube TV and Netflix next.

Jason also saw the label over Apple TV. Android logged the overlay at 11:08:42 on Vizio display 3. Apple TV was on that display and reported its media session playing when checked afterward. tvdash remained on the Pixel. Jason confirmed that the Apple TV video kept playing smoothly while the label was visible.

Jason reported that YouTube TV passed the overlay check. The label appeared on the Vizio while playback continued. Android logged a label added to display 3 at 11:11:09. YouTube TV was no longer the foreground activity when checked afterward.

Jason reported that Netflix passed the overlay check. The label appeared on the Vizio and playback continued. Android logged a label added to display 3 at 11:12:09. Netflix was no longer the foreground activity when checked afterward. The timed label passed over both streaming apps named in test 20.

Jason clarified that he had been using the Vizio for both Messages and the call tests. Android had already reported Google Messages running on the Vizio. Jason confirmed that physical keyboard typing worked in Messages on the Vizio. Jason uses vibration and confirmed that the incoming call vibrated the Pixel. The audible ringtone and caller audio during an answered call were not verified.

Jason confirmed that the audible ringtone came from the Pixel with the Vizio connected. During the answered call, he could not hear the caller. After the call, Android's policy showed the earpiece selected for calls and the phone speaker for ringtones. There was no live route capture during the answered call. Jason repeated the answered-call test with **Speaker** selected in Google Phone. He confirmed the caller was audible through the Pixel with the Vizio still connected.

### Step 8 · Multi-chat text check at pause

Jason reported completing the test. The available log showed the Google Messages count rise from zero to one, with one active Google Messages record at the final check. The log did not capture a total of four or a subsequent drop after reading a chat. Keep those two checks open.

### Prototype wrap-up · Power, lock and multi-chat

Jason reported that playback stopped during a combined TV-off and phone lock-screen check and resumed at the same position. The available log did not capture the handoff, so the effects of TV power and phone lock were not isolated and exact timing and charging state were not measured.

Jason also confirmed the Google Messages two-chat test worked. The count reached four and dropped after reading one chat. This result is based on his observation. Aggregate transitions were unavailable in the device log when checked.
