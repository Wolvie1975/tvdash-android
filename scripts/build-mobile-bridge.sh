#!/usr/bin/env bash
# Run from a terminal. Android Gradle packages these outputs but never invokes Cargo.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/android-env.sh

mobile_generated="$PWD/android/mobile/build/generated/uniffi"
mobile_native="$PWD/android/mobile/build/native"
mobile_library="$mobile_native/arm64-v8a/libtvdash_mobile.so"
mkdir -p "$mobile_generated" "$mobile_native"

mobile_capped=(systemd-run --user --scope -p MemoryMax=6G -p MemorySwapMax=14G
    choom -n 1000 -- nice -n 10)
# UniFFI needs its embedded metadata symbols. Package stripping happens at the APK step.
export CARGO_PROFILE_RELEASE_STRIP=none
"${mobile_capped[@]}" cargo ndk -t arm64-v8a -P 37 -o "$mobile_native" \
    build -j 1 --release -p tvdash-mobile --lib
"${mobile_capped[@]}" cargo run -j 1 -p tvdash-mobile --features bindgen --bin tvdash-bindgen -- \
    generate --language kotlin --no-format --out-dir "$mobile_generated" "$mobile_library"
