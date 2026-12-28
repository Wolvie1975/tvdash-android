# Pixel 11 and Vizio V4K55C-0801

## December 28, 2026 · Step 3 release · Desktop

- Connecting HDMI while the app was open produced separate screens but a black TV picture. The media session reported a MediaCodecVideoRenderer error at 00:00.
- Launching with HDMI already connected showed the test pattern. Jason confirmed motion, sound from the TV and an advancing phone counter. A later ADB sample showed paused playback at 32,738 ms without a session error.
- Android reported 1920 × 1080 at 60 Hz with a 1382 × 777 window. The taskbar was visible. No 3840 × 2160 mode appeared in the reported list.
- The ten-minute run, repeated reconnects and mirror mode are still unverified.

## Step 4 release · Desktop

With HDMI connected, the app reported `fullscreen granted`, a 1920 × 1080 window at 60 Hz, one player and a first frame on display 2 at 0 ms. Visual confirmation and unplug/reconnect testing remain open.
