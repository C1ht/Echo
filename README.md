<p align="center">
  <img src="docs/media/echo.svg" alt="Echo — Music and podcasts, offline. Android 8.0 and up." width="100%">
</p>

<h3 align="center">Remember one line from a song? That’s enough.</h3>

<p align="center">
  Search your saved lyrics, tap the line, and hear it again.<br>
  Switch back to your podcast and pick up right where you left off.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-b4f59d?style=flat-square&logo=android&logoColor=white&labelColor=151a19" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Internet%20permission-none-b4f59d?style=flat-square&labelColor=151a19" alt="No Internet permission">
  <img src="https://img.shields.io/badge/account-not%20needed-b4f59d?style=flat-square&labelColor=151a19" alt="No account needed">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-d0beff?style=flat-square&logo=kotlin&logoColor=white&labelColor=151a19" alt="Kotlin and Jetpack Compose">
</p>

<p align="center">
  <a href="https://github.com/xyroxxXD/Echo/raw/refs/heads/main/Echo-debug.apk"><img src="docs/media/download.svg" width="260" alt="Download Echo APK"></a><br>
  <sub>Version 1.0 · Android 8.0+ · 28.8 MiB · Debug build for testing</sub>
</p>

<p align="center">
  <a href="#a-quick-tour">Tour</a> &nbsp; · &nbsp;
  <a href="#get-started">Get started</a> &nbsp; · &nbsp;
  <a href="GUIDE.md">Player guide</a> &nbsp; · &nbsp;
  <a href="GUIDE.md#build-and-run">Build from source</a>
</p>

<br>

<p align="center">
  <img src="docs/media/hero.png" width="100%" alt="Three Echo screens: Home with a podcast to continue, synced lyrics with the current line highlighted, and search results across songs, albums and episodes.">
</p>

<br>

## Your collection, on your phone

Echo plays music, podcasts, and audiobooks from the folders you choose. It works in airplane mode, needs no account, and doesn’t request Android’s Internet permission.

| When you want to… | Try this in Echo |
| --- | --- |
| 🎧 **Hear an album all the way through** | Keep the tracks gapless, then crossfade between albums for up to 12 seconds. |
| 🔎 **Find that one verse** | Search embedded lyrics or matching `.lrc` files. Tap a timed line to jump to it, or adjust the sync in half-second steps. |
| 🎙️ **Catch up on a show** | Set a speed for each podcast folder, skip silence, and let Echo queue the next unplayed episode. |
| 🌙 **Fall asleep to a book** | Set a timer or stop at the end of the current file. The volume fades over the final ten seconds. |
| 🏷️ **Tidy up your collection** | Fix tags, replace cover art, and bring your M3U or M3U8 playlists along. |

<p align="center">
  <b>Plays</b> &nbsp; <code>FLAC</code> · <code>MP3</code> · <code>M4A</code> · <code>AAC</code> · <code>Opus</code> · <code>Ogg Vorbis</code> · <code>WAV</code> · <code>ALAC</code>
</p>

## A quick tour

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/media/screens/search-lyrics.png" width="240" alt="Search for 'a borrowed tune' finds Porch Light under Lyrics."><br>
      <b>Type the line you remember</b><br>
      <sub>Search reaches inside lyrics, not just titles.</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/media/screens/lyrics.png" width="240" alt="Full-screen synced lyrics with the current line in white and sync offset buttons."><br>
      <b>Follow along, line by line</b><br>
      <sub>Tap any line to jump there. Nudge the sync ±0.5 s.</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/media/screens/home.png" width="240" alt="Home with albums and a podcast episode under Continue Listening."><br>
      <b>Pick up where you left off</b><br>
      <sub>Half-finished episodes wait on Home.</sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="docs/media/screens/speed.png" width="240" alt="Speed sheet set to 1.25x for the podcast folder."><br>
      <b>A speed for every show</b><br>
      <sub>Saved per podcast folder, in 0.05× steps.</sub>
    </td>
    <td align="center">
      <img src="docs/media/screens/sleep.png" width="240" alt="Sleep timer sheet with 5 to 60 minutes or end of episode."><br>
      <b>Drift off on time</b><br>
      <sub>Stop after a set time or at the end of the episode.</sub>
    </td>
    <td align="center">
      <img src="docs/media/screens/tags.png" width="240" alt="Tag editor with title, artist, album, track number, year and genre fields."><br>
      <b>Fix the tags yourself</b><br>
      <sub>Edit titles, artists, numbering, and cover art.</sub>
    </td>
  </tr>
</table>

<details>
<summary><b>More screens</b></summary>
<br>
<p align="center">
  <img src="docs/media/screens/album.png" width="240" alt="Album page for Glass Harbor with Play and Shuffle buttons and a track list.">
  &nbsp;&nbsp;
  <img src="docs/media/screens/library.png" width="240" alt="Library sorted by Recently Added, showing four albums.">
</p>
</details>

<sub>Screenshots use a sample library of invented artists and generated audio.</sub>

## Get started

1. **Install.** [Download the debug APK](https://github.com/xyroxxXD/Echo/raw/refs/heads/main/Echo-debug.apk) on your Android device and open it to install. This is a development build.
2. **Add your audio.** Open Echo and tap **Allow device audio**, or choose **Set up library → Add folder** to pick individual folders.
3. **Sort it out.** Mark spoken-word folders as **Podcasts / Audiobooks**. For synced lyrics, place `Song.lrc` beside `Song.flac` and grant access to that folder.

<details>
<summary>Preview the first launch</summary>
<br>
<p align="center">
  <img src="docs/media/home.png" width="288" alt="Echo Home with All, Music, and Podcasts filters and buttons to set up the library or allow device audio.">
</p>

</details>

<details>
<summary>Verify the download</summary>

The SHA-256 checksum for the version 1.0 debug APK is

```text
2c3c1ecd8c3d12d117429847cc17163681bcbf5c31f83a95739a587216d7a8d7
```

</details>

## Build and contribute

Echo uses **Kotlin**, **Jetpack Compose**, **Room**, and **Media3**. The [developer guide](GUIDE.md#build-and-run) covers the Android toolchain, project structure, tests, and [decoder licensing](GUIDE.md#decoder-license).

[Report a bug](https://github.com/xyroxxXD/Echo/issues/new) with your Android version, audio format, and steps to reproduce it. Please leave private file paths and personal recordings out of public reports.

<p align="center">
  <a href="docs/media/share.png">Share Echo</a> &nbsp; · &nbsp; <a href="docs/announcement.txt">Short announcement</a>
</p>
