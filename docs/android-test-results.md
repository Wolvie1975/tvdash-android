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

On reconnect the Vizio became display 7. PhoneActivity lost focus at 15:11:18. Android rejected all eight attempts by 15:11:29. The phone still showed one player and playback stayed paused. After opening the phone menu, display 0 held focus. Reopen TV screen at 15:13:46 showed the first frame on display 7 at the saved 26,178 ms. Focus and elapsed time both changed, so this does not isolate the cause.

The immediate-launch build opened display 7 on the first attempt at startup with HDMI attached, even with phoneFocus=false. It reported a first frame and a full 1920 × 1080 window. Phone focus alone is not a universal prerequisite. A physical reconnect remains untested on this build.
