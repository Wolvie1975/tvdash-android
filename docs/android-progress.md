# Android development progress

Updated 2026-12-28. The project moved out of the `tvdash` repo on 2026-12-27. Earlier commits named below are in that repo. See the [build spec](android/android-build-spec.md)
and [external-display test plan](android-test-app-spec.md).

## Resume here

**Phase 0** — On 2026-12-28, all 15 host checks and three device checks passed over USB.
The rebuilt smoke APK installed and launched on the Pixel 11. A screen capture confirmed
`Rust returned 42` in large white text on black. The verified APK is at
`~/Android/smoke.gvTSnjON/build/outputs/apk/debug/smoke-debug.apk`.

Wireless ADB was verified by reading the Pixel 11 model over Wi-Fi. Phase 0 is complete.

## External display test app

Jason accepts manual dual-screen startup after connecting a monitor. Automatic opening remains optional. Next, test Desktop with Presentation and **Show on TV** on the phone. Verify mouse clicks and keyboard control on the TV. The five reconnect cycles can include manual startup.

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
- [ ] Step 4. Retest unplug and reconnect with Presentation. Compare positions and verify the player count across five cycles.
- [x] Added the Presentation option early because Android blocked Activity launches on reconnect. The Pixel has Presentation selected. See [test observations](android-test-results.md).
- [x] Step 5. Install TV controls and check mouse clicks and keys via ADB on Desktop.
- [ ] Verify physical mouse hover, keyboard input and focus after touching the phone.
- [ ] Resolve mouse routing. Mirror sent the pointer to the phone while the video was on the TV. Desktop routed the pointer to the Vizio.
- [ ] Run the full ten-minute playback test.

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
