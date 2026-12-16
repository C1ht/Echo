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
  <sub>Version 1.2 · Android 8.0+ · 27.8 MiB · Debug build for testing</sub>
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
| **Choose a player** | Open [Settings → Now Playing layout](GUIDE.md#personalize-echo) for Material 3 Expressive, Liquid Glass, Waveform scrubber or Classic. |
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

<details>
<summary>Preview Home, Continue Listening and Library</summary>

<p align="center">
  <img src="docs/media/home.png" width="30%" alt="Echo Home with All, Music, and Podcasts filters and buttons to set up the library or allow device audio.">
  <img src="docs/media/featured.png" width="30%" alt="A podcast resume card with remaining time and a play button.">
  <img src="docs/media/library.png" width="30%" alt="Library with four color-coded smart playlists and a playlist collage.">
</p>

</details>

<details>
<summary>Verify the download</summary>

The SHA-256 checksum for the version 1.2 debug APK is

```text
a6bf0f76ca4c34dfd96b9edab48bfa02d054bfc984b238207fc21e1ea4511215
```

</details>

## Build and contribute

Echo uses Kotlin, Jetpack Compose, Room, and Media3. The [developer guide](GUIDE.md#build-and-run) covers the Android toolchain, project structure, tests, and [decoder licensing](GUIDE.md#decoder-license).

[Report a bug](https://github.com/xyroxxXD/Echo/issues/new) with your Android version, audio format, and steps to reproduce it. Please leave private file paths and personal recordings out of public reports.

[Share Echo](docs/media/share.png) · [Short announcement](docs/announcement.txt)
