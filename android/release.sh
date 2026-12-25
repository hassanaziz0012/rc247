#!/usr/bin/env bash
# Builds, signs and publishes the version in app/build.gradle.kts as a GitHub release. Phones with
# the app installed update themselves from it.
#
#   android/release.sh "What changed"
set -euo pipefail
cd "$(dirname "$0")"

die() { echo "release: $*" >&2; exit 1; }

[[ $# -eq 1 ]] || die 'usage: android/release.sh "What changed"'
version="$(sed -n 's/.*getOrElse("\([0-9.]*\)").*/\1/p' app/build.gradle.kts)"
[[ "$version" =~ ^[0-9]+\.[0-9]{1,2}\.[0-9]{1,2}$ ]] || die "couldn't read the version from app/build.gradle.kts"
# Without the release key the APK would get this computer's debug key, and no phone could install it.
[[ -f keystore.properties ]] || die "android/keystore.properties is missing"
[[ -z "$(git status --porcelain)" ]] || die "commit your changes first"
git fetch -q origin master
[[ "$(git rev-parse HEAD)" == "$(git rev-parse origin/master)" ]] || die "releases are made from an up-to-date master"
if gh release view "v$version" >/dev/null 2>&1; then
  die "v$version is already released. Raise the version in app/build.gradle.kts first"
fi

./gradlew testDebugUnitTest assembleRelease
mkdir -p build
cp app/build/outputs/apk/release/app-release.apk build/rc247.apk
gh release create "v$version" build/rc247.apk --target "$(git rev-parse HEAD)" --title "rc247 $version" --notes "$1"
