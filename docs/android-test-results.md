# Pixel 11 and Vizio V4K55C-0801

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

Physical mouse hover, keyboard routing, Back and focus after tapping the phone still require observation.
