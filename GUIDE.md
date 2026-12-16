# Echo

Echo is a local music and podcast player for Android 8.0 and newer. The app has no Internet permission. Room stores the library and playback state in the app sandbox. Preferences live in DataStore. No accounts or streaming services are involved.

## Build and run

Use JDK 17, Android SDK Platform 35, Build Tools 34.0.0 and platform-tools. Set ANDROID_HOME or specify sdk.dir in local.properties. The checked-in Gradle 8.10.2 wrapper resolves build plugins and app libraries from Google Maven and Maven Central. Open this directory in Android Studio or run the following commands.

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug build uses Android's development signing key. Keep a separate private signing key for distribution. Review the decoder license below before redistributing binaries.

## Updating from 1.0, 1.1 or 1.2

Install the signed 1.3 APK over the existing installation. Keep the existing app installed. Android requires the same signing certificate for an update. A build on a different development machine typically uses a different debug key. Versions 1.1 through 1.3 use the same schema. Updating from 1.0 adds a monthly listening-time table and leaves the existing tables intact. Existing seven-band custom curves are interpolated onto the ten new frequencies.

## Library setup

1. Use **Allow device audio** for audio indexed by MediaStore. On Android 13 and later this requests READ_MEDIA_AUDIO. Earlier versions request READ_EXTERNAL_STORAGE.
2. In **Settings → Local library**, use **Add folder** to grant access to local folders. This is especially important for .lrc files, external covers, editing files on removable storage and audio missing from MediaStore. A system picker can offer read-only providers.
3. Set a folder to Auto, Music, Podcasts / Audiobooks, or Exclude. The most specific rule wins. Enable **Only include selected folders** for a whitelist. Auto checks folder names and a duration threshold of 20 minutes.
4. App startup and content changes while the library observer is running trigger incremental scans when automatic scanning is enabled. **Rescan library** checks source and sidecar timestamps. Unavailable entries keep their play counts, playlists and resume data. Moving a file to a new path gives it a new identity.
5. The Home feed uses only actual library data. Sections appear as matching content becomes available. Tap an item to play or open it, or long-press for options.

## Mixes and local radio

- Tap **Play mix** on Home for up to 30 songs. Echo rotates through artists before picking another song by the same artist. The order stays consistent for the same library and date.
- Tap the sparkles on Home to build a mix. Select genres, artists or both. **Favorites** uses hearts, **Replay** favors songs with more plays and **Unplayed** finds songs you haven't heard. Set a limit from 10 to 100 songs. Tap the refresh icon for another order, then play or save the selection.
- Long-press a song and choose **Start local radio**. Echo starts with that track, prioritizes others by the same artist or in the same genre and fills any remaining space from your library. The queue holds up to 30 distinct tracks. Mixes and radio exclude podcasts and unavailable files.
- Browse genres from Search or **Library → Genres**. Search also matches filenames and years. Use the song menu to go straight to an album or artist.

## Cover art

Echo checks the audio file for embedded art, including ID3 APIC frames, FLAC pictures, Opus and Vorbis picture comments, and M4A cover atoms. It can display thumbnails saved by download tools without contacting YouTube.

For a separate image, put `Song.jpg`, `Song.jpeg`, `Song.png` or `Song.webp` beside `Song.opus`. A matching image takes priority over shared `cover.jpg` or `folder.jpg`. On Android devices that restrict image access, choose **Settings → Local library → Add folder** for the parent music folder and rescan. The audio permission alone may hide sidecar images. Files without accessible art get a color and symbol based on their album or artist.

## Personalize Echo

Search Settings for a term like “vinyl”, “crossfade” or “folders” to find its category. Under **Home & library**, choose the opening tab, hide individual Home sections or turn on compact track rows.

In **Settings → Appearance**, choose Dynamic artwork, Light, Dark or AMOLED black. Artwork mode derives its palette from the playing track. A fixed accent changes the highlights. Choose a layout under **Settings → Player → Now Playing layout**. The blurred backdrop applies to the player and lyrics. Liquid Glass always uses blur.

| Player style | What changes |
| --- | --- |
| Expressive | A large rounded cover, spring-loaded controls and a progress wave that settles on pause |
| Liquid Glass | Blurred cover art, centered titles and translucent buttons |
| Waveform scrubber | A seekable waveform derived from PCM samples on the device |
| Classic | A compact Material 3 transport with a conventional slider |

Under **Player**, preview rounded, square or rotating vinyl artwork with a Flow, Gradient, Blur or Solid background. Flow moves during playback. Choose a floating, docked or compact mini-player. Toggle haptics, scrolling titles, quality badges and the Up next card individually. **Appearance → Reduce motion** limits transitions, animated backgrounds, record rotation and title scrolling.

Under **Lyrics**, adjust font size, alignment, inactive line contrast and whether the screen stays awake. Scroll away from the current verse to suspend automatic scrolling. Tap **Follow** to resume.

The waveform appears after Android decodes the audio locally. For files longer than ten minutes Echo samples short windows across the track. The ordinary slider stays available while loading and for formats unsupported by the device's waveform decoder. Playback may still work through the bundled FFmpeg extension.

## Controls

- Swipe the mini-player or artwork sideways to change tracks. Tap the mini-player or swipe up to expand. Drag the top of the player down to minimize.
- Double-tap the artwork to toggle a favorite. Hold to open the queue. Change either gesture or turn it off under **Settings → Player**.
- To loop a passage, tap the sliders in Now Playing and choose **Set A**. Play or seek forward at least half a second and choose **Set B**. Echo repeats that section until you tap **Clear loop** or change tracks. Setting a marker suspends crossfading.
- Under **Playback**, choose a fade-in of 250, 500 or 1000 ms, or leave it off. Under **Podcasts**, set **Resume rewind** to hear up to 30 seconds of context when reopening a saved episode.
- Tap the sliders icon in Now Playing for speed, pitch (±12 semitones), silence skipping and **Equalizer & ReplayGain**. Music speed and per-folder spoken-word speed range from 0.5× to 3×. Pitch applies across the library. DynamicsProcessing provides ten bands on supported devices. Older devices map the curve to their available hardware bands.
- Set crossfade from 0 to 12 seconds. Equal power balances both tracks, DJ keeps each track louder toward its end of the transition, and Linear changes both volumes at a constant rate. Podcast episodes and gapless album transitions skip the overlap.
- Open lyrics and tap Share to select up to eight lines. **Share PNG** opens the Android share sheet with a locally generated image. Echo grants the chosen app temporary access to that image.
- Open **Echo Wrapped** using the chart on Home. Select a month or All time to see the top ten tracks and artists ranked by plays. The total counts actual playback time, excluding pauses, buffering and skipped sections. Listening minutes start with version 1.1. Older play counts still contribute to rankings.
- Add **Echo Turntable** from the Android widget picker. The arm moves onto the record during playback. Tap the cover to open Echo.
- Open the queue below the transport controls. Drag the handle to reorder, swipe a row to remove, or tap a row to play. Long-press tracks or album tiles for Play next and Add to queue.
- Playing an episode queues the remaining unplayed episodes in the same folder in filename order, wrapping to earlier unplayed episodes. Speed is stored by folder. Playback that reaches 95% marks a show episode complete.
- The lyric view uses the matching .lrc file before embedded text. Positive offsets delay highlighting. Tap timed lines to seek. Sidecars continue to override embedded edits.
- In Library → Playlists, the open-file icon imports UTF-8 M3U/M3U8 playlists. Unmatched entries are reported. Export through a playlist's options. Relative export uses the local directory of a document selected through Android's external storage provider. Other providers may expose only opaque identifiers, so Echo falls back to absolute paths.
- Long-press an album and choose **Edit album tracks** to select a track. The editor rewrites MP3 ID3v2.3/2.4, FLAC, Ogg Vorbis and Opus. Other formats are read-only. Extended or unsynchronized ID3 tags and unusual multiplexed or chained Ogg layouts can be refused. Album art is converted to JPEG up to 1600 px. Editing needs free space for the original and a working copy. Keep independent backups. Android document providers cannot guarantee atomic writes across crashes or power loss.

## Design references

Echo adapts these interaction ideas to a local library. The app builds queues on the phone and uses local tags and artwork.

| Project reviewed | Adaptation in Echo |
| --- | --- |
| [Metrolist](https://github.com/MetrolistGroup/Metrolist) | Independent artwork, background and mini-player choices |
| [SimpMusic](https://github.com/maxrave-dev/SimpMusic) | Animated lyric presentation, title scrolling and a mix builder |
| [Namida](https://github.com/namidaco/namida) | Searchable settings, artwork gestures and playback fade-in |
| [Auxio](https://github.com/OxygenCobalt/Auxio) | Local genre browsing and links between songs, albums and artists |

## Code map

- `data/local` contains the Room schema, folder scanner, binary tag codecs, settings and Coil artwork fetcher.
- `data/repository` provides library flows, tag transactions, playlist I/O and the playback interface.
- `domain/usecase` handles browsing, search, lyrics, library mutations and queue selection.
- `playback` owns the Media3 library service, Android Auto callbacks, audio effects, crossfading and transport state.
- `viewmodel`, `ui` and `widget` contain the activity state, Material 3 screens and Glance widget.

## Verification

Run `scripts/verify-tags.sh` with FFmpeg and FFprobe installed for generated audio fixtures and decoded SHA-256 comparisons. It exercises MP3, Vorbis, Opus and FLAC edits as well as ALAC and WAV format parsing. The regular unit test task includes Robolectric Android 15 tests. The first run downloads the instrumented Android platform from Maven Central.

Before a release, check the following on target devices.

- Deny and grant library permission, connect removable storage, select nested folder rules, change a sidecar, edit a backed-up track and validate it with a second player.
- Listen across adjacent album tracks and unrelated tracks, change audio routes during overlap, try EQ with the device's supported effects, and check media volume and sleep fade behavior.
- Pause an episode and restart the app. Check the saved time, speed, completion, queue order and lock-screen controls.
- Verify wired and Bluetooth clicks, noisy route disconnection, foreground notifications, widget updates after process death and Android Auto through a car or Desktop Head Unit.
- Verify scrolling, gestures, large fonts, OLED mode and accessibility on small and large displays.

## Decoder license

The binary includes Jellyfin's **org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1** fallback for devices without suitable platform decoders, including ALAC. Its Maven publication specifies GNU GPL version 3. See [the upstream project](https://github.com/jellyfin/jellyfin-androidx-media) and [the included license](app/src/main/assets/GPL-3.txt). Distribution of a combined application may require GPL-compatible licensing, notices and provision of the complete corresponding source, including the decoder. Review these obligations before publishing. The project does not include release signing credentials.
