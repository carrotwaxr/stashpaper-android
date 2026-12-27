# StashPaper for Android

Live wallpaper fed from Stash. Kotlin, framework APIs only: no androidx and no runtime dependencies.

## Commands
- All checks and a signed APK: `scripts/build.sh` (Gradle in Docker)
- Lint treats warnings as errors.
- Tests only: `scripts/build.sh testDebugUnitTest`

## Conventions
- `Query.kt` mirrors `parse_query_filter`, `build_variables`, `normalize_stash_url` and `MinResolution` in desktop StashPaper (`../stashpaper/src-tauri/src/stash.rs`, `settings.rs`). Change both together.
- Changes go through a PR; CI must pass. Actions are pinned by commit, the toolchain in `docker/Dockerfile` by version.
- Release: bump the version in a PR, merge, then run `scripts/release.sh` on an up to date `main`. It builds and signs here and makes a draft release; publishing is a manual step.
- Bump `versionCode` and `versionName` in `app/build.gradle.kts` for every APK that gets installed.
- The signing key is in `~/.config/stashpaper-android`, never in the repo or in GitHub secrets. Losing it means users must reinstall.
- `Store` owns all state. After changing it, call `PaperService.update()` on the main thread.

## Pitfalls
- SFW mode fails closed: `PaperEngine.paint` draws only the SFW picture or the plain background while it's on. Keep it that way.
- The screen receiver must be `RECEIVER_EXPORTED`: SystemUI sends `USER_PRESENT`, and a non-exported receiver silently never gets it.
- The picture changes at screen off, not at unlock, so the old one never flashes.
- Android runs a new periodic job immediately, so `SyncJob` checks whether a sync is due.
- WiFi is checked across all networks: with Tailscale up, the active network is the VPN.
- `targetSdk` 37 adds the `ACCESS_LOCAL_NETWORK` runtime permission. Request it before raising the target.
