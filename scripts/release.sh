#!/usr/bin/env bash
# Build and sign the version in app/build.gradle.kts and upload it as a draft
# release. Runs on the maintainer's machine, where the signing key is.
# Publishing the draft on GitHub creates the tag and is left to a person.
set -euo pipefail
cd "$(dirname "$0")/.."
die() { echo "Error: $*" >&2; exit 1; }

version=$(sed -n 's/^ *versionName = "\(.*\)"/\1/p' app/build.gradle.kts)
[ -n "$version" ] || die "no versionName found"
tag="v$version"

[ "$(git branch --show-current)" = main ] || die "not on main"
[ -z "$(git status --porcelain)" ] || die "there are uncommitted changes"
git fetch -q origin main
commit=$(git rev-parse HEAD)
[ "$commit" = "$(git rev-parse origin/main)" ] || die "main differs from origin/main"
if gh release view "$tag" >/dev/null 2>&1; then die "$tag already exists: bump the version"; fi
ci=$(gh run list --workflow ci.yml --commit "$commit" --limit 1 --json conclusion --jq '.[0].conclusion')
[ "$ci" = success ] || die "CI hasn't passed on this commit (${ci:-no run})"

scripts/build.sh clean testDebugUnitTest lintRelease assembleRelease

out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
apk="stashpaper-android-$version.apk"
cp app/build/outputs/apk/release/app-release.apk "$out/$apk" || die "the build isn't signed"

# The README's fingerprint is what users check against
signer=$(docker run --rm -v "$out:/out:ro" stashpaper-android-sdk \
  /opt/sdk/build-tools/36.0.0/apksigner verify --print-certs "/out/$apk" |
  sed -n 's/.*certificate SHA-256 digest: //p')
[ -n "$signer" ] && grep -qx "$signer" README.md || die "signed with an unexpected key"

(cd "$out" && sha256sum "$apk" >"$apk.sha256")
gh release create "$tag" --draft --target "$commit" --title "StashPaper for Android $tag" \
  --notes "${NOTES:-See the README to install.}" "$out/$apk" "$out/$apk.sha256"
