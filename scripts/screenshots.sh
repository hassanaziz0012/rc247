#!/usr/bin/env bash
# Saves PNGs of the phone app's screens, light and dark, on a made-up computer. Needs no phone or
# emulator.
#
#   scripts/screenshots.sh [NAME]     only the ones with NAME in their name, such as "home" or "dark"
#
# They go in android/app/build/screenshots/. What there is: android/app/src/test/.../Screenshots.kt
set -euo pipefail
cd "$(dirname "$(realpath "$0")")/../android"

[ -n "${ANDROID_HOME:-}" ] || export ANDROID_HOME=$HOME/Android/Sdk
export SHOTS_DIR=$PWD/app/build/screenshots SHOTS_ONLY=${1:-}
rm -f app/build/screenshots/*.png
mkdir -p app/build/screenshots
# One Gradle build at a time on this machine, whichever app it's for.
lock=$HOME/.cache/phantom-android-gradle.lock
mkdir -p "$(dirname "$lock")"
flock "$lock" ./gradlew :app:testDebugUnitTest --tests '*.Screenshots' --rerun -q
ls "$SHOTS_DIR"/*.png
