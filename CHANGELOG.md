# Changelog

## 1.6.0 — 2026-12-17

### Added
- **Swipe like Apple Music.**
  - Swipe a song right to play it next, or left to add it to the queue. Inside a playlist,
    swiping left removes the song; in the queue, it removes the entry.
  - On the mini player, swipe left or right to skip, and swipe up to open Now Playing.
  - On Now Playing, drag down anywhere to close it, and swipe the cover to change songs.
- **Select several songs at once.** Long-press a song (or tap the checklist icon) to start
  selecting. From the bar at the bottom you can add the songs to a playlist, play them next,
  queue them, favourite them, remove them from the playlist or delete them.
- **Add songs to a playlist from your library.** A playlist has *Add songs* (the + at the top and
  a row above the list). It lists your whole library with search; tick as many songs as you like
  and add them in one go. Songs already in the playlist are marked.
- **Calibrate audio sync by ear** (Arcade → Audio sync). Tap along to clicks for about 15 seconds
  and Tokkie measures how late your headphones or speakers play sound. This is the usual cause of
  games feeling laggy with Bluetooth earbuds.
- Arcade → Audio sync also has **Steady 60 fps** (on by default) and **Show frame rate**.

### Changed
- **Now Playing is always dark**, over a blurred wash of the cover's colours. The cover shrinks
  slightly while paused, and a filled heart is red.
- Games on 90/120 Hz screens run at a steady 60 fps by default: they ask the display for 60 Hz and
  draw every other frame, which halves the work. The player position is now read as one sample,
  so a frame can't mix a new position with an old timestamp. Beat Drop and Wave Rider no longer
  build new gradient shaders every frame.

### Fixed
- **Black on black and white on white.** Now Playing and the games drew their text and icons in
  the default black, because nothing set the text colour there, so they were invisible in dark
  mode. Every screen now sets its own text colour. The games' colour scheme was also only
  partly dark: on a phone in light mode, game cards and buttons kept light backgrounds under
  white text. It is now fully dark.

## 1.5.0 — 2026-12-08

### Added
- **Music from your phone.** Add → *From your phone*: pick one or many audio files, or a whole
  folder (subfolders included, up to 2,000 files). Tokkie copies them into its library and reads
  their tags and embedded cover art; untagged files use their name ("Artist - Song.mp3").
  Importing a folder also makes a playlist with the folder's name. Picking the same file again
  is skipped.
- **Playback settings** (Settings → Playback):
  - Crossfade (off to 12 s): the end of a track fades into the next one.
  - Playback speed (0.5×–2×).
  - Skip silence.
  - The phone's equalizer presets, and bass boost.
- **New touch controls in the Arcade:**
  - *Beat Drop* has hold notes (keep your finger down until the tail ends) and swipe notes
    (arrows: flick in any direction).
  - *Wave Rider*: swipe down in mid-air to slam back to the ground, so you can jump again
    sooner.
  - *Pulse Dodge*: hold the left or right side to spin, or drag as before.
  - *Beat Snake*: tap the left or right side to turn that way, or swipe as before.

### Changed
- **Track games run on their own render thread.** The game is drawn straight into a surface by
  a dedicated thread with its own vsync. The UI thread only handles touches and the score
  overlay. Recomposition, layout or garbage collection in the rest of the app can't drop game
  frames any more. The player's position is sampled once per frame on the main thread, and
  extrapolated in between.
- **New look for the games.** They are always dark, with an accent colour taken from the
  track's cover. Playfields glow and beat with the music; perfect hits, fever mode, trails,
  orbs and particles use the accent.

## 1.4.0 — 2026-12-07

### Added
- **Not just TikTok any more.** Tokkie saves audio from any site yt-dlp supports: YouTube and
  YouTube Music, SoundCloud, Instagram, X, Facebook, Bandcamp, Vimeo, Reddit, Twitch,
  Mixcloud, Audiomack, Bilibili and many more. Share from any app or paste any link.
- **Playlists and albums**: a YouTube/YouTube Music playlist, SoundCloud set, or Bandcamp,
  Mixcloud or Audiomack album/playlist link queues every track (up to 300). If you're saving to
  "Library only", it also becomes a Tokkie playlist with the same name.
- "Open with Tokkie" now appears for links from the common media sites, and the clipboard
  prompt offers links from them too ("YouTube link on your clipboard").
- Download rows say which site a link is from.

### Changed
- When a site has no proper track metadata, video titles are tidied: "Artist - Song (Official
  Video)" becomes *Song* by *Artist*; "(Lyrics)", "[Official Audio]" and the like are dropped,
  and channel names lose " - Topic" and "VEVO". TikTok sounds work as before.
- Track ids are now kept per site (except TikTok's, unchanged), so two sites can't collide.
- Live streams are refused with a clear message instead of downloading forever.

## 1.3.1 — 2026-12-07

### Fixed
- **App updates said "No published release found".** No release had ever been published: the
  CI workflow's unit tests failed (the Robolectric library tests crashed on WorkManager, which
  isn't initialized there), and the release-signing secrets weren't set, so CI never reached
  the publish step. The tests now run against a plain Application.
- The update check now works with a **private** repository: GitHub answers 404 for a private
  repo's releases without a token, which looked exactly like "no release". Settings → App
  updates → GitHub token takes a read-only fine-grained token; the check and the APK download
  then go through the API with it. The error message now says when a token is likely needed.

## 1.3.0 — 2026-12-07

### Fixed
- **Games no longer lag.** Every track game now runs on one vsync-locked frame loop that only
  redraws the game canvas; before, the whole screen recomposed every frame and the falling
  notes followed the player's coarse position updates, so they stuttered. Song time is now
  extrapolated smoothly from the frame clock and gently corrected toward the player.
- Taps are judged at the moment your finger touched the screen, not at the next frame.
- Beat analysis decodes faster (bulk PCM reads).
- Guess the Tok no longer recomposes its screen every frame for the countdown bar.

### Added
- **Audio sync** (Arcade → Audio sync): shifts every rhythm game to make up for headphone or
  Bluetooth delay. After a Beat Drop run, Tokkie tells you if you were tapping early or late
  on average and offers to set it for you.
- **Tempo detection**: each track's BPM and beat grid are estimated from its onsets, so games
  can pulse, scroll and move in time with the music.
- **Five new games**:
  - **Beat Stack**: a slab sweeps edge to edge, touching each edge on the beat. Drop it to
    build a tower; perfect drops keep their width (and every third one grows it back), drops
    on the beat score double. It speeds up from floor 12.
  - **Pulse Dodge**: rings burst out of the centre and sweep over you exactly on the song's
    strong beats; drag to slide around the circle into each gap. Close calls score extra.
  - **Beat Snake**: snake that moves one cell per beat (or half beat), speeds up every 12
    food, and gives bonus points for turns made on the beat. Swipe to turn.
  - **Cover Match**: memory with your track covers; every match plays a few seconds of it.
  - **Title Scramble**: unscramble a word from the title of the track that's playing, against
    a 30-second clock, with a hint after 12 seconds.

### Changed
- **Beat Drop**: beat lines scroll with the notes, the hit line pulses on the beat, lanes
  flash when tapped, EARLY/LATE with milliseconds under each judgement, "combo broken" and a
  Fever mode from a 30 combo, and the results show the track's tempo.
- **Wave Rider**: the song's own onsets scroll by as a skyline, the ground ticks on the beat,
  the rider spins through jumps with a ghost trail, orbs burst when caught, crashes shake
  the screen, and a run ends with a short wipeout instead of cutting away.
- The Arcade lists track games and library games separately, with all eight games.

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
