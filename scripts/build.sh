#!/usr/bin/env bash
# Run Gradle in the Android SDK container, e.g. scripts/build.sh testDebugUnitTest
# With no arguments: tests, lint and a signed release APK.
set -euo pipefail
cd "$(dirname "$0")/.."
image=stashpaper-android-sdk
keys="${STASHPAPER_KEYS:-$HOME/.config/stashpaper-android}"
cache="$HOME/.cache/stashpaper-android"
docker image inspect "$image" >/dev/null 2>&1 || docker build -t "$image" docker
mkdir -p "$cache" "$keys"
[ $# -gt 0 ] || set -- testDebugUnitTest lintRelease assembleRelease
exec docker run --rm --user "$(id -u):$(id -g)" -e HOME=/cache -e GRADLE_USER_HOME=/cache/gradle \
  -v "$PWD:/src" -v "$cache:/cache" -v "$keys:/keys:ro" -w /src "$image" \
  gradle --no-daemon --console=plain "$@"
