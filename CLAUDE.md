@AGENTS.md

## Claude Code notes

- Check UI changes on a device or emulator. Echo finds no songs until MediaStore has indexed
  the pushed files:
  `adb shell content call --method scan_volume --uri content://media --arg external_primary`
  (the old `MEDIA_SCANNER_SCAN_FILE` broadcast does not work on Android 14).
- Install updates with `adb install -r` over the previous build. A plain uninstall and
  reinstall skips the Room migration path that real users take.
- Emulators usually run without audio. Effects can be confirmed with
  `adb shell dumpsys media.audio_flinger` (look for the effect chain on Echo's session),
  but not judged by ear. Say so when reporting audio work.
