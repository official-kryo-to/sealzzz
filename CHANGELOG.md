# Changelog

## 1.2.0 — 2026-12-07

### Added
- **Arcade tab** with three original games built from your own library:
  - **Beat Drop**: a four-lane rhythm game. Tokkie decodes the track, finds its beats (energy
    and bass onset detection), and turns them into notes. Chill, Groove and Frenzy difficulty,
    Perfect/Great/Good timing windows, combo multiplier, S–D grades.
  - **Wave Rider**: a one-tap runner. Strong beats become blocks you must jump on the beat;
    the rest of the rhythm becomes orbs to catch mid-air. Three lives, streak bonus.
  - **Guess the Tok**: ten 8-second snippets from your library, four choices, faster answers
    score more, streak bonus.
  - Best scores per game, beat maps cached per track.
- **Tokkie Wrapped**: a full-screen, tap-through story of your listening for this month, this
  year or all time: minutes, top track, top five, top artist, your listening clock (hour
  histogram and Early Bird / Night Owl type), listening style, streaks and biggest day, and
  your Arcade records. Ends on a card you can share as an image.
- Listening history: plays are now recorded locally (a play counts after 30 seconds or half
  the track). Settings → Wrapped & Arcade → Clear listening history resets it and all scores.

## 1.1.0 — 2026-12-07

### Added
- **Tokkie updates itself.** Settings → App updates checks this repository's GitHub Releases,
  downloads the APK for your phone's ABI, verifies it against the release's `SHA256SUMS.txt`
  and the installed app's signing certificate, then hands it to Android's installer. An
  automatic check runs at most once a day when the app opens (can be turned off); a newer
  release shows a one-time "Update" prompt.

### Changed
- New look: monochrome black/white design, Geist and Geist Mono typefaces (SIL OFL 1.1),
  hairline borders instead of tinted surfaces, small corner radii, outlined line icons,
  flat app bars, solid/outlined rectangular buttons, a thin custom seek bar, and neutral
  grayscale glass on the mini player and Now Playing. Wallpaper colors (dynamic color) are
  now off by default and remain a Settings option.
- New flat launcher icon: a white geometric note on black, with no gradient. Themed
  (monochrome) icon and notification icon match it.
- Settings sections use small monospace headers; versions and timings use Geist Mono.

## 1.0.0 — 2026-12-07

First release of Tokkie, a fork of [Seal](https://github.com/JunkFood02/Seal) turned into an
offline TikTok-audio music app.

### Added
- Share a TikTok link to Tokkie, paste one or several links, or accept the clipboard
  prompt. Audio is saved as M4A (default) or MP3, best quality, with title, artist and cover
  embedded. Several links can be queued.
- Automatic yt-dlp updates: on first launch, on app start when the last check is more than
  12 hours old, and every 24 hours on Wi-Fi. Stable or nightly channel. Settings shows the
  version and has an "Update now" button.
- An extractor error during a download triggers one yt-dlp update and one retry.
- A built-in player on Media3: background playback with notification, lock-screen controls,
  headset and Bluetooth buttons, and a heart in the notification. Mini player, Now Playing
  screen, shuffle, repeat off/all/one, a reorderable queue and a sleep timer.
- Queue, position, shuffle and repeat are restored after process death.
- Library with search and sort (recent, title, artist), favourites, and edit title/artist.
- Playlists: create, rename, delete, drag to reorder, remove tracks, and put one track in
  several playlists. Covers come from the photo picker or a 2×2 grid of the first four tracks.
  A built-in Favourites playlist always sits on top.
- Square track covers from the TikTok thumbnail, with optional custom covers.
- Deleting a track (after confirmation) removes its file, covers and playlist entries.
- Material 3 with dynamic color, light and dark, and a subtle glass mini player and Now
  Playing screen.
- About screen with Seal attribution, credits and the full GPLv3 text.
- GitHub Actions workflow that builds and tests, signs, and publishes releases.

### Changed (compared with Seal)
- New name, application id `app.tokkie`, package and icon.
- Removed video downloads, subtitles, cookies, command templates, custom commands, the app
  self-updater (updates come from GitHub Releases) and translations.
- minSdk 26, targetSdk 37, AGP 9.5, Kotlin 2.5, youtubedl-android 0.18.1.
