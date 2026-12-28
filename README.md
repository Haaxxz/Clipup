# ClipUp

A persistent clipboard board for Android. Every copy is stored locally,
and the board pops up as a small window when you paste — about five
recent entries visible, older ones on scroll.

## What it does

- **Stores every copy** in a local SQLite database (newest 500 kept,
  pinned entries never trimmed). Survives reboot; capture restarts on
  boot.
- **Pops up when you paste**: long-press inside a text field, or tap
  Paste, and the board appears over the app. Tap an entry and it is
  pasted into the focused field via accessibility `ACTION_PASTE`
  (fallback: copied to clipboard with a toast).
- **Small overlay window**, ~85% wide, ~5 rows tall, scrollable.
  Dismiss with outside tap or Back. Long-press an entry to pin it.
- **Fallback triggers**: slim edge bubble (draggable), persistent
  notification action, Quick Settings tile.
- Search, pin, delete, clear-history (pinned kept) in the main app.
- Dark-glass UI, follows system day/night.

## Privacy

Local only. The app declares **no INTERNET permission** — nothing can
leave the device. Clips flagged sensitive by the source app
(`IS_SENSITIVE`, e.g. password managers) are not stored, and copies
made inside password fields are skipped where detectable. That
detection is best-effort, not a guarantee: treat the board like the
clipboard itself.

## Honest Android limits

Since Android 10, an app may only read the clipboard when it has input
focus or is the default IME. ClipUp works around this the standard
way — an accessibility service that notices Copy/Paste taps plus a
foreground service listening for clip changes — which works on most
devices, but some OEM builds still block some background reads. Every
trigger retries, and opening the app always captures the latest copy,
so in the worst case an entry appears slightly late rather than never.

The accessibility service only watches for Copy/Paste taps, long-press
in text fields, and selection changes. It does not read screen content
beyond the tapped control's label, and nothing is transmitted anywhere.

## Setup

1. Install the APK.
2. Open ClipUp and complete the setup card:
   - **Accessibility service** → enable "ClipUp capture and paste popup"
   - **Display over other apps** → allow
   - **Notifications** → allow
   - **Battery: unrestricted** → allow (on Samsung also set
     Settings → Battery → Background usage limits → ClipUp →
     Unrestricted, or One UI may stop capture)
3. Copy something in any app, then long-press a text field — the board
   pops up. Optionally add the ClipUp Quick Settings tile.

## Build

Kotlin + Jetpack Compose, minSdk 26, target/compile SDK 35.
CI (`.github/workflows/android.yml`) builds `app-debug.apk` and uploads
it as the `ClipUp-debug-apk` artifact. Debug signing: a CI build may
not install over a differently-signed copy — export nothing (the board
is local), uninstall first if Android refuses.

## License

MIT — see [LICENSE](LICENSE).
