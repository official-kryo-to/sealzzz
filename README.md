# Tokkie

**Paste a link from TikTok, YouTube, SoundCloud or 1,000+ other sites, get the audio, play it from your own playlists, fully offline.**

Tokkie is a small Android music app. Share a video or song to it from any app (or paste a link,
or a whole playlist or album), and it saves the
sound as an M4A or MP3 file with title, artist and cover embedded. Then play it in a clean
Material 3 player with background playback, playlists and favourites. No ads, no analytics,
no accounts.

> Tokkie is a fork of [Seal](https://github.com/JunkFood02/Seal) by JunkFood02 and
> contributors, and is licensed under the GPLv3 like Seal. It is **not** affiliated with or
> endorsed by the Seal project. As Seal's README asks of derivatives, it uses its own name,
> application id (`app.tokkie`), package and icon. The full Seal history is kept in this repository.

## Features

- **One box to add music, from almost anywhere.** Paste one or several links, share from any
  app's share sheet ("Share" → "Save audio with Tokkie"), or accept the clipboard prompt when
  Tokkie opens with a link copied. Anything [yt-dlp supports](https://github.com/yt-dlp/yt-dlp/blob/master/supportedsites.md)
  works: TikTok, YouTube and YouTube Music, SoundCloud, Instagram, X, Facebook, Bandcamp,
  Vimeo, Reddit, Twitch clips, Mixcloud, Audiomack, Bilibili and many more. Audio only, best
  quality. M4A by default, MP3 under *Advanced*.
- **Playlists and albums.** A YouTube or YouTube Music playlist, a SoundCloud set, a Bandcamp,
  Mixcloud or Audiomack album/playlist is split into one download per track (up to 300); with
  "Library only" selected it's also saved as a Tokkie playlist of the same name.
- **Music already on your phone.** Add → *From your phone* imports one or many audio files, or
  a whole folder (as a playlist named after it). Tags and embedded covers are read; untagged
  files are named from their file name.
- **Clean titles.** Real track metadata is used when the site has it (TikTok sounds, YouTube
  Music, SoundCloud). Otherwise "Artist - Song (Official Video)" becomes *Song* by *Artist*,
  and channel names lose " - Topic" and "VEVO".
- **Self-updating yt-dlp.** It updates on first launch, on any app start more than 12 hours
  after the last check, and every 24 hours on Wi-Fi (WorkManager). The stable channel is the
  default; nightly is an option. Settings shows the current version and has an *Update now*
  button. When a download fails with an extractor error, Tokkie updates yt-dlp once and
  retries once before showing the error.
- **Built-in player** (Media3 ExoPlayer and MediaSessionService). It plays in the background
  with a notification, lock-screen controls, headset and Bluetooth buttons, and a heart button
  in the notification. It has a mini player, a full Now Playing screen (cover, seek bar,
  shuffle, repeat off/all/one, favourite) and a queue you can reorder or trim. A sleep timer
  is included. Queue and position survive process death and are restored on relaunch.
  Settings → *Playback* has crossfade (up to 12 s), playback speed, skip silence, and the phone's
  equalizer presets with bass boost.
- **Gestures.**
  - Swipe a song right to play it next, or left to queue it (in a playlist, left removes it).
  - Long-press to select several songs, then add them to a playlist, queue them, favourite or
    delete them in one go.
  - On the mini player, swipe sideways to skip and up to open Now Playing.
  - On Now Playing, drag down to close it and swipe the cover to change songs.
- **Library and playlists.** Search, and sort by recent, title or artist. You can have any
  number of playlists, each with a gallery cover (photo picker) or an automatic 2×2 grid
  built from its first four tracks. Reorder by drag, add one track to several playlists, or use a playlist's *Add songs* to pick many
  songs from the library at once.
  A built-in **Favourites** playlist always sits at the top and can't be deleted.
- **Covers.** Each track uses its source thumbnail, cropped square, as its cover. You can
  replace it with your own picture.
- **Updates itself.** Settings → *App updates* checks this repository's
  [GitHub Releases](../../releases/latest), downloads the APK matching the phone's ABI,
  verifies it against the release's `SHA256SUMS.txt` and Tokkie's own signing certificate,
  and opens Android's install confirmation. An automatic check runs at most once a day on
  launch (it can be turned off). The first update asks you to allow "Install unknown apps" for
  Tokkie. The repository the app checks is the `UPDATE_REPO` build field in
  `app/build.gradle.kts`; it must be public and have a published (non-pre-release) release
  whose tag is `vX.Y.Z`, which the CI workflow creates when you push such a tag.
- **Arcade.** Eight games made from your own music. Five are played to a track you pick, with
  levels built from the beats and tempo Tokkie detects in it:
  - *Beat Drop*: four-lane rhythm with tap, hold and swipe notes.
  - *Wave Rider*: a runner where you tap to jump and swipe down to slam.
  - *Beat Stack*: stack slabs on the beat.
  - *Pulse Dodge*: slip through rings that hit on the beat; hold a side to spin, or drag.
  - *Beat Snake*: a snake that moves on the beat; swipe, or tap a side to turn. Three
  use your whole library: *Guess the Tok* (speed quiz over snippets), *Cover Match* (memory
  with your covers) and *Title Scramble* (unscramble a word from what's playing). Track games
  draw on their own render thread, straight into a surface, in a dark theme tinted by the
  track's cover. Touches are judged by their own timestamps, and an Audio sync setting covers
  Bluetooth delay.
  Best scores are kept.
- **Tokkie Wrapped.** A tap-through story of your listening (month, year or all time): minutes,
  top tracks and artists, your listening clock and style, streaks and Arcade records, ending
  on a shareable card. It is built only from plays recorded on the phone, and can be cleared
  in Settings.
- **Design.** Monochrome black and white, Geist and Geist Mono type, hairline borders, small
  radii and line icons. Light and dark follow the system; wallpaper colors are optional.
- **Offline and private.** Music, covers and the database live in the app's private storage.
  The only network traffic is yt-dlp fetching your links, and GitHub Releases for yt-dlp and
  Tokkie updates.

## Download

Signed APKs are on the [Releases](../../releases) page:

| File | For |
|---|---|
| `Tokkie-<version>-universal.apk` | Any ARM phone (arm64-v8a + armeabi-v7a) |
| `Tokkie-<version>-arm64-v8a.apk` | Almost all phones from 2017 on (smaller) |
| `Tokkie-<version>-armeabi-v7a.apk` | Older 32-bit phones |

The release signing certificate's SHA-256 is:
`d9386c97a2465d1f585ac78cb70bd5cef02682bd711092b881f5958228c06c92`

Requires Android 8.0 (API 26) or newer. It targets API 37 (Android 17).

## Build

Requirements: JDK 21, and the Android SDK with **platform 37.2** (`platforms;android-37.2`)
and **build-tools 36.1.0**.

```bash
git clone https://github.com/official-kryo-to/sealzzz.git tokkie && cd tokkie
echo "sdk.dir=$ANDROID_HOME" > local.properties          # or set ANDROID_HOME
./gradlew :app:assembleDebug                               # debug APKs, app id app.tokkie.debug
./gradlew :app:testDebugUnitTest                           # unit + Robolectric tests
./gradlew :app:assembleRelease                             # signed release (needs a keystore, see below)
```

Outputs land in `app/build/outputs/apk/<type>/`: `app-universal-*.apk`,
`app-arm64-v8a-*.apk` and `app-armeabi-v7a-*.apk`.

Toolchain: Gradle 9.9.3 (wrapper), Android Gradle Plugin 9.5.3 with built-in Kotlin, Kotlin 2.5.0,
Compose BOM 2026.12.00, Media3 1.11.1, Room 2.8.5, WorkManager 2.12.0, and youtubedl-android 0.18.1
(the same yt-dlp/Python/FFmpeg bundle Seal uses).

## Signing

### Keystore

The release keystore was generated with:

```bash
keytool -genkeypair -v -keystore keystore/tokkie-release.jks -storetype PKCS12 \
  -alias tokkie -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Tokkie, O=Tokkie, C=US"
```

It is **not** committed. Keep `tokkie-release.jks` and its password somewhere safe, such as a
password manager plus an offline backup. Every future update must be signed with the same key,
or Android refuses to install it over the old version.

### Local release builds

Create `keystore.properties` in the project root. It is git-ignored.

```properties
storeFile=keystore/tokkie-release.jks
storePassword=<password>
keyAlias=tokkie
keyPassword=<password>
```

Without it, `assembleRelease` produces unsigned APKs. You can also pass
`TOKKIE_KEYSTORE_FILE`, `TOKKIE_KEYSTORE_PASSWORD`, `TOKKIE_KEY_ALIAS` and
`TOKKIE_KEY_PASSWORD` as environment variables.

### CI signing

`.github/workflows/build.yml` runs on every push: unit tests, then release APKs, uploaded as
run artifacts. To let it publish **releases**, add these repository secrets
(Settings → Secrets and variables → Actions):

| Secret | Value |
|---|---|
| `TOKKIE_KEYSTORE_BASE64` | `base64 -w0 keystore/tokkie-release.jks` |
| `TOKKIE_KEYSTORE_PASSWORD` | store password |
| `TOKKIE_KEY_ALIAS` | `tokkie` |
| `TOKKIE_KEY_PASSWORD` | key password (the same as the store password here) |

If the repository is private, the app can't see its releases without a token: in the app, open
Settings → App updates → GitHub token and paste a fine-grained token limited to this repository
with **Contents: Read-only**. (A public repository needs no token.)

Then:

- a push to the default branch whose `versionName` has no release yet publishes **Tokkie vX.Y.Z**
  (tag included) with the three APKs and `SHA256SUMS.txt`, so bumping the version is the release
- pushing a tag `vX.Y.Z` does the same for that tag
- pushing to the default branch refreshes a rolling **latest-build** pre-release

Without the secrets, CI signs with a throwaway key and **does not publish** a release.
That way nobody installs an APK that can't be updated later.

## Testing

`./gradlew :app:testDebugUnitTest` covers:

- link extraction and site detection (known sites, clipboard offers, playlist/album pages),
  including share-sheet text
- extractor-error classification, plus the update-once, retry-once rule. A network error is
  never retried, and the second failure is shown.
- the yt-dlp schedule rules (first launch, more than 12 hours)
- the listening tracker (when a play counts, stretch splitting) and the Wrapped engine
  (rankings, listening clock, streaks, game recap, periods)
- beat detection on a synthetic kick/snare signal, chart spacing and lane rules, Beat Drop
  judgement/combo/grades, Wave Rider jumps and collisions, and Guess the Tok rounds and points
- the smooth song clock (extrapolation, resync, sync offset), tempo and beat-grid estimation,
  timing-offset suggestions, and the rules of Beat Stack, Pulse Dodge, Beat Snake, Cover Match
  and Title Scramble
- the app updater's pure logic: tag/semver parsing and ordering, the daily check rule, ABI
  APK selection, `SHA256SUMS.txt` parsing, and GitHub release JSON parsing (drafts,
  pre-releases and non-HTTPS assets are ignored)
- multi-select, swipe thresholds, "added to playlist" messages, adding many songs to a playlist
  (Robolectric), frame pacing (60 fps cap, fps/worst-frame stats) and audio-sync calibration
  (tap errors, median and spread, the click-track WAV)
- local import (audio detection, tag/file-name titles, duplicate keys), crossfade curves and
  timing, Beat Drop hold/swipe notes and charts, the Wave Rider slam, and Beat Snake's relative
  turns
- title/artist cleanup for video titles, playlist listings, and per-site ids
- the exact yt-dlp argument list, and parsing of its JSON result, including the TikTok
  "original sound" fallback to the caption and uploader
- library search and sort, the auto-cover grid and duration formatting
- Robolectric + Room: Favourites is built in and undeletable, the heart syncs with Favourites,
  one track can be in several playlists, drag reorder, remove, auto cover order, delete
  cascade and file removal, and queue resume that skips deleted tracks

`ScreenshotTest` renders the main screens (light and dark) to PNGs with Robolectric's native
graphics. It runs only when `TOKKIE_SCREENSHOTS=/output/folder` is set.

`YtDlpCommandIntegrationTest` runs the app's exact argument list with a real desktop yt-dlp
and ffmpeg, for both M4A and MP3. Set `TOKKIE_YTDLP=/path/to/yt-dlp` and
`TOKKIE_FIXTURE_INFO=/path/to/info.json`, where the info JSON is TikTok-shaped and its media
is served locally. Without them the test is skipped.

To test the auto-update-and-retry path on a phone, turn on **Settings → Troubleshooting →
Simulate an extractor failure**. The next download fails once with a fake extractor
error. The queue shows "Updating yt-dlp, then retrying once…" and the download then completes.

## Project layout

```
app/src/main/java/app/tokkie/
  TokkieApp.kt, MainActivity.kt, AppContainer.kt  startup, share intent, dependency wiring
  ytdlp/      YtDlpManager (init + all auto-updates), YtDlpUpdateWorker, ExtractorErrors + retry
  games/      BeatAnalysis (onset detection), Tempo (BPM + beat grid), SongClock, Charts, Rhythm, Rider,
              Stack, Dodge, Snake, Match, Scramble, Quiz, BeatMaps (decode + cache), GameAudio
  stats/      ListenTracker, Wrapped (pure stats engine), StatsRepository
  update/     AppUpdater (GitHub Releases check, download, verify, PackageInstaller), Releases
  download/   Links, AudioDownloader (yt-dlp command), DownloadQueue, DownloadService
  importer/   LocalImporter (files and folders from the phone)
  playback/   PlaybackService (MediaSessionService), PlayerConnection, QueueStore, SleepTimer,
              Crossfader, AudioEffects
  data/       Room (Track, Playlist, PlaylistTrack), LibraryRepository, CoverStore, Prefs
  ui/         Compose screens: library, playlists, add, player, settings/about
```

What came from Seal: the youtubedl-android integration, yt-dlp init and update channels, and
the audio download options (extract audio, embed metadata, square-cropped embedded
thumbnail). The rest is new or rewritten for a music-first app. Seal's video, subtitle,
cookie, template and custom-command features were removed.

## Releasing an update

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and add a CHANGELOG entry.
2. Commit, then tag and push: `git tag v1.2.0 && git push origin v1.2.0`.
3. CI builds and signs the APKs and publishes the GitHub release with `SHA256SUMS.txt`.
   Installed copies find it on their next daily check or via *Check for updates*.

Updates only install over a build signed with the same key, so every release must be signed
with the keystore described above.

## License

GNU General Public License v3.0. See [LICENSE](LICENSE). The app shows the license and
credits under **Settings → About**.

Copyright © Seal contributors (original work) and Tokkie contributors (modifications).

The bundled Geist and Geist Mono fonts (`app/src/main/res/font/`) are © 2023 Vercel, in
collaboration with basement.studio, under the SIL Open Font License 1.1
(`app/src/main/assets/GEIST_OFL.txt`).

Only download content you have the right to save.
