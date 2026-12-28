# tvdash for Android: workspace rules

## Two separate apps
- This is the Android app. The desktop TV app is in the `tvdash` repo. **Never merge one into the other.** Copy over single changes instead.
- Work on `development`, or on a feature branch from it.

## Builds and tests
- **Don't run Cargo builds, checks or tests.** Give the user the commands to run, one at a time.
- **Every Cargo command goes in a memory-capped scope with `-j 1`.** Without it, a build can use up this machine's memory and take VS Code down. Always show the full command:
  ```bash
  systemd-run --user --scope -p MemoryMax=6G -p MemorySwapMax=14G choom -n 1000 -- nice -n 10 \
    cargo test -j 1 -p tvdash-core
  ```
- **Test one crate at a time**, only the ones that changed, never `--workspace`: `tvdash-core`, `tvdash-media`, `tvdash-discover`, `tvdash-widgets`, `tvdash-events`.
- Give the user the Gradle and `adb` commands too. Run one build at a time.
- For Android builds, run `source scripts/android-env.sh` first. It affects only that terminal.

## TV screen design
- **Design the TV screens at 1920 × 1080, and send 4K to the TV when it's available** at 60 Hz, else 1080p. Scale the one layout up; don't make a separate 4K one. Video goes in a full-resolution `SurfaceView`. Details are in section 4 of the build spec.

## Testing on the phone and TV
- You can't see the phone or the TV. Never report something as working on them; ask the user to check.
- Stop after each milestone in the build spec so the user can test it.

## Commits
- Never commit APKs, build output, signing keys or passwords.
- Keep `docs/android-progress.md` up to date. The user runs `git push`.

## End of a session
- When the user is done for the night, run `du -sh target`. Over 15 GB: run `cargo clean`. Don't use `rm -rf`.
