<p align="center">
  <img src="docs/media/echo.svg" alt="Echo — Music and podcasts, offline. Android 8.0 and up." width="100%">
</p>

<p align="center">
  <strong>Remember one line from a song? That’s enough.</strong><br>
  Search your saved lyrics, tap the line, and hear it again.<br>
  Switch back to your podcast and pick up right where you left off.
</p>

<p align="center">
  <a href="https://github.com/xyroxxXD/Echo/raw/refs/heads/main/Echo-debug.apk"><img src="docs/media/download.svg" width="260" alt="Download Echo APK"></a><br>
  <sub>Version 1.3 · Android 8.0+ · 28.0 MiB · Debug build for testing</sub>
</p>

<p align="center">
  <a href="#get-started">Get started</a> &nbsp; · &nbsp;
  <a href="docs/media/home.png">See the app</a> &nbsp; · &nbsp;
  <a href="GUIDE.md">Player guide</a> &nbsp; · &nbsp;
  <a href="GUIDE.md#build-and-run">Build from source</a>
</p>

## Your collection, on your phone

Echo plays music, podcasts, and audiobooks from the folders you choose. It works in airplane mode, requires no account, and doesn’t request Android’s Internet permission.

| When you want to… | Try this in Echo |
| --- | --- |
| **Hear something different** | Try the [Daily mix](GUIDE.md#mixes-and-local-radio) on Home, or make and save a mix of unplayed songs by genre and artist. |
| **Start with one song** | Long-press it and choose **Start local radio** for a queue drawn from the rest of your music. |
| **Choose a player** | Open [Settings → Player → Now Playing layout](GUIDE.md#personalize-echo) for Material 3 Expressive, Liquid Glass, Waveform scrubber or Classic. |
| **Make it yours** | Search Settings for “vinyl” to preview a spinning record. Choose a background, customize gestures and decide which sections appear on Home. |
| **Practice a chorus** | In Now Playing, tap the sliders icon and set A and B to repeat a section. |
| **See your covers** | Echo reads embedded art and local thumbnails. [Grant folder access](GUIDE.md#cover-art) for sidecar images. |
| **Share a lyric** | Select lines and send a PNG with the song title, artist and cover. |
| **Revisit your month** | Open Echo Wrapped from Home for listening minutes, top artists and tracks. |
| **Shape the sound** | Adjust ten EQ bands, choose a genre preset, or change speed and pitch independently. |
| **Hear an album all the way through** | Keep the tracks gapless, then crossfade between albums for up to 12 seconds. |
| **Find that one verse** | Search embedded lyrics or matching `.lrc` files. Tap a timed line to jump to it, or adjust the sync in half-second steps. |
| **Catch up on a show** | Resume an episode from Home, see time left, and let Echo queue the next unplayed episode. |
| **Fall asleep to a book** | Set a timer or stop at the end of the current file. The volume fades over the final ten seconds. |
| **Tidy up your collection** | Fix tags, replace cover art, and bring your M3U or M3U8 playlists along. |

**Audio formats** &nbsp; FLAC · MP3 · M4A · AAC · Opus · Ogg Vorbis · WAV · ALAC

## Get started

1. [Download the debug APK](https://github.com/xyroxxXD/Echo/raw/refs/heads/main/Echo-debug.apk) on your Android device and open it to install. This is a development build.
2. Open Echo and tap **Allow device audio**, or choose **Set up library → Add folder** to pick individual folders.
3. Mark spoken-word folders as **Podcasts / Audiobooks**. For synced lyrics, place `Song.lrc` beside `Song.flac` and grant access to that folder.

## A look inside Echo

<p align="center">
  <img src="docs/media/mix.png" width="30%" alt="Home shows a Daily mix with a stack of three covers and a play button.">
  <img src="docs/media/settings.png" width="30%" alt="Seven searchable settings categories, from appearance to folder access.">
  <img src="docs/media/library.png" width="30%" alt="Library with four color-coded smart playlists and a playlist collage.">
</p>

<details>
<summary>First launch and Continue Listening</summary>

<p align="center">
  <img src="docs/media/home.png" width="30%" alt="Echo Home with All, Music, and Podcasts filters and buttons to set up the library or allow device audio.">
  <img src="docs/media/featured.png" width="30%" alt="A podcast resume card with remaining time and a play button.">
</p>

</details>

<details>
<summary>Verify the download</summary>

The SHA-256 checksum for the version 1.3 debug APK is

```text
f8d5026abadc9e4b3bcf6725c9feffda71f425a9c1573f7e07712e48d5162695
```

</details>

## Build and contribute

Echo uses Kotlin, Jetpack Compose, Room, and Media3. The [developer guide](GUIDE.md#build-and-run) covers the Android toolchain, project structure, tests, and [decoder licensing](GUIDE.md#decoder-license).

[Report a bug](https://github.com/xyroxxXD/Echo/issues/new) with your Android version, audio format, and steps to reproduce it. Please leave private file paths and personal recordings out of public reports.

[Share Echo](docs/media/share.png) · [Short announcement](docs/announcement.txt)
