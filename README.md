# StashPaper for Android

A live wallpaper that rotates images from your [Stash](https://github.com/stashapp/stash) server. It is the phone counterpart of desktop [StashPaper](https://github.com/carrotwaxr/stashpaper) and takes the same query filter JSON. Needs Android 13 or newer.

## What it does

- Shows a new picture on every unlock, on a timer, or on a double tap of empty home screen space.
- Keeps a set of images (20 by default) on the phone, so it works away from home.
- Pulls a new set every 6 hours when the phone is on WiFi and Stash answers. Images don't repeat until the query's pool runs out. If a sync fails, the old set stays.
- SFW mode swaps in one picture of your choice. Toggle it from the Quick Settings tile, the home screen widget or the app. The tile can turn it on from the lock screen; turning it off needs an unlock.

Set the SFW picture in the app, or share an image to "Set as SFW wallpaper". With none set, SFW mode shows a plain dark background.

## Query filter

```json
{
  "filter": { "sort": "random", "direction": "DESC" },
  "image_filter": {
    "orientation": { "value": ["PORTRAIT"] },
    "rating100": { "value": 90, "modifier": "GREATER_THAN" }
  }
}
```

A filter with a mistake in it is an error, never "no filter". An empty one means the whole library.

## Install

1. On your phone, download `stashpaper-android-<version>.apk` from the [latest release](https://github.com/carrotwaxr/stashpaper-android/releases/latest) and open it. Android asks you to allow your browser to install apps.
2. Open StashPaper and enter your server's address, such as `http://192.168.1.10:9999`. Stash's API key is under Settings > Security in Stash; leave it blank if your Stash has no login.
3. Tap **Save and sync**, then **Set as live wallpaper**.

To update, install the newer APK over the old one; your settings stay. There are no automatic updates.

Away from home, a VPN such as Tailscale keeps Stash reachable. The app also works in a secondary user profile, with its own settings. Pick **Home screen** only when setting the wallpaper if the lock screen should stay clean.

### Check the download

Each release has a `.sha256` file. The APK is signed with a certificate whose SHA-256 fingerprint is:

```
581b2c9452dab2e5a2064a6d8812b1d89d7eac2f0b9a4539d299731a5c9be987
```

`apksigner verify --print-certs <apk>` shows it. Android refuses an update signed with any other key.

## Build

`scripts/build.sh` needs only Docker. It runs the tests and lint, and writes `app/build/outputs/apk/release/app-release.apk`.

The APK is signed if `~/.config/stashpaper-android` holds `release.jks` (key alias `stashpaper`) and `keystore.properties` (`password=...`), and is unsigned otherwise.

## Privacy

The API key and images live in the app's private storage and are excluded from backups. The key is only sent to the server you enter. Over plain `http://` it travels unencrypted, so use HTTPS or a VPN outside a network you trust.

## License

MIT
