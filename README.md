# Time Tracker

A personal time logger for a Samsung phone and a Galaxy Watch. To record a moment, press the watch's Home key twice (or the phone's side button twice). That stores a timestamp and nothing else: no category is picked at capture time. Later, on the phone, you label the blocks of time between the recorded points. Everything stays on your devices: no account and no cloud sync; data exports to CSV.

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/timeline.jpg" width="230" alt="Day timeline"><br><sub>Day timeline</sub></td>
    <td align="center"><img src="docs/screenshots/label-sheet.jpg" width="230" alt="Label sheet"><br><sub>Label sheet</sub></td>
    <td align="center"><img src="docs/screenshots/week.jpg" width="230" alt="Week overview"><br><sub>Week overview</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/month.jpg" width="230" alt="Month overview"><br><sub>Month overview</sub></td>
    <td align="center"><img src="docs/screenshots/settings.jpg" width="230" alt="Settings"><br><sub>Settings</sub></td>
    <td align="center"><img src="docs/screenshots/watch.jpg" width="190" alt="Watch confirm screen"><br><sub>Watch confirm screen</sub></td>
  </tr>
</table>

## Features

- **Zero-decision capture.** Double-press the watch Home key or the phone side button. A confirm screen shows the time and the previous block's length; the phone shows a brief overlay.
- **Label blocks later.** On the phone, open a block to pick a tag, add a note, adjust its start or end time (±5m steppers or tap a time), insert a point in the middle, or delete the start point. Tags are ordered by what is usual at that time of day.
- **Day, week and month overviews.** Week and month show coloured bars per day, total time per tag, and the change against the previous period. The **Label** button jumps to unlabeled time.
- **Themes and languages.** Five themes (Rail, Dose, Dusk, Sticker, Dial) with System/Light/Dark, in English, 简体中文, 繁體中文, 日本語, 한국어 and Bahasa Melayu.
- **Backup and restore.** Export CSV / Restore from CSV in Settings, a daily local backup in `Download/TimeTracker` (last 3 days), and Android Auto Backup. Restore only adds what is missing, so it can safely seed a new phone.
- **Watch face complication.** Shows the time since the last mark and refreshes about every 5 minutes. Tapping it records a mark.

## Modules

- `core/`: pure JVM domain code (points to blocks, overview aggregation, CSV formatting and parsing) with unit tests.
- `phone/`: Room database, day/week/month timeline, label sheet, settings, themes, CSV export/restore and backup, side-button capture, Data Layer listener.
- `wear/`: mark activity, confirm screen, complication.

```text
watch:  Home x2 -> MarkActivity -> DataItem /point/<uuid> --Data Layer--> phone
phone:  PointListenerService -> Room -> /latest written back to watch
phone:  side button x2 -> MarkPointActivity -> Room (directly)
```

## Requirements

- Phone: Samsung phone on Android 8.0 or later (`minSdk` 26).
- Watch: Galaxy Watch6 or later, Wear OS 4 (`minSdk` 33).
- To build from source: JDK 17, Android SDK with `platforms;android-35` and `platform-tools`, and either `ANDROID_HOME` set or a git-ignored `local.properties` in the repo root with `sdk.dir=/path/to/Android/sdk`.

## Download and install

Grab the latest signed APKs from [Releases](https://github.com/wallwallfacer/time-tracker/releases):

- `time-tracker-phone-vX.Y.Z.apk` installs on the phone.
- `time-tracker-wear-vX.Y.Z.apk` installs on the watch.

On the phone, open the release page in a browser, download the phone APK, and allow installing from that source when prompted. Install the watch APK the same way from a file manager on the watch, or over wireless debugging:

```bash
adb connect <watch-ip>:<connect-port>
adb -s <watch-ip>:<connect-port> install -r time-tracker-wear-vX.Y.Z.apk
```

Both apps share the `applicationId` `dev.timetracker.app` and are signed with the same stable release key, so newer releases install over older ones and keep your data. Release APKs cannot install over a debug build from source: if you previously sideloaded a debug build, export a CSV first (or let the daily backup run), uninstall the debug app, install the release APK, then use **Restore from CSV** in Settings.

## Build and test

```bash
./gradlew test
./gradlew :phone:assembleDebug :wear:assembleDebug
```

Debug APKs:

- `phone/build/outputs/apk/debug/phone-debug.apk`
- `wear/build/outputs/apk/debug/wear-debug.apk`

To build signed release APKs locally, point the build at a keystore:

```bash
RELEASE_KEYSTORE_FILE=/path/to/release.jks \
RELEASE_KEYSTORE_PASSWORD=... RELEASE_KEY_ALIAS=... RELEASE_KEY_PASSWORD=... \
./gradlew :phone:assembleRelease :wear:assembleRelease -PversionName=0.1.0 -PversionCode=1
```

## Install via adb (debug builds)

Both debug apps are signed with the debug key, so no extra setup is needed. Both devices can use wireless debugging (Android 11+ / Wear OS 4+): open Developer options → **Wireless debugging** → pair with a pairing code, then:

```bash
adb pair <device-ip>:<pairing-port> <code>
adb connect <device-ip>:<connect-port>
adb -s <device-ip>:<connect-port> install -r phone/build/outputs/apk/debug/phone-debug.apk
```

Install `wear/build/outputs/apk/debug/wear-debug.apk` on the watch the same way. The phone usually reconnects by itself after pairing. The watch's connect port changes whenever its Wi-Fi sleeps, so read it again from the watch's Wireless debugging screen. A USB cable works for the phone too: `adb install -r phone/build/outputs/apk/debug/phone-debug.apk`.

## Bind the keys

**Watch Home key.** Settings → Advanced features → Customize keys → Home key → Double press → **Time Tracker**.

**Phone side button.** Settings → Advanced features → Side button → Double press → Open app, then pick one:

- **Mark**, if the picker lists it. This records a point and closes right away.
- **Time Tracker**, if it does not. This opens the timeline; tap the **● Mark** button at the bottom to record a point.

The separate **Mark** home-screen icon can be hidden in Settings → Side button → **Show Mark icon**; turning it off also removes it from the side-button picker.

**Watch face complication.** Long-press the watch face, add a complication, and choose **Time Tracker**. It shows the time since the last mark. Tapping it records a mark.

**Phone battery (Samsung).** Open the phone app once after installing, then set Settings → Apps → Time Tracker → Battery → **Unrestricted**. A freshly installed app that has not been opened is blocked from running in the background, so watch marks wait on the phone until the app opens. They are not lost: opening the app imports them.

## Using the phone app

- **Day** lists one row per block: start time, tag (or "Unlabeled"), and duration. The last row is the current block and ticks live; long blocks are compressed to fit. Long-press a row to delete its start point; the snackbar offers **Undo**.
- **Week** and **Month** show one colour bar per day, percentage labeled, and totals per tag with the change from the previous period. Tap **Label** to jump to unlabeled time, or tap a day bar to open that day.
- Tap a row to open the label sheet: pick a tag, add an optional note, change the start or end time, insert a point in the middle of the block, or delete the start point. Tapping the current tag clears it.
- The arrows at the top move between periods; tap the title to jump back to today.
- The gear icon opens Settings: appearance (theme, light/dark), language, **Show Mark icon**, tag management (rename, delete, change colour), **Export CSV** and **Restore from CSV**.

## CSV columns

Exports and daily backups share one format, one row per block, with this header:

```csv
start_iso,end_iso,duration_sec,tag,note,source,point_id,created_at_ms,tag_id,tag_last_used_ms
```

- `start_iso`, `end_iso`: ISO 8601 timestamps; each carries its own UTC offset in the device's current time zone (so rows on either side of a DST change show different offsets). `end_iso` is empty for the current (open) block, which is the last row.
- `duration_sec`: whole seconds.
- `tag`, `note`: empty when unset. Values containing a comma, quote or line break are wrapped in double quotes.
- `source`: `WATCH`, `PHONE` or `MANUAL`.
- `point_id`, `created_at_ms`, `tag_id`, `tag_last_used_ms`: IDs and times that **Restore from CSV** needs to rebuild points and tags. Tag colours are not stored in the CSV; a restore keeps this phone's colours and gives new tags palette colours. Unused tags follow as tag-only rows so a restore keeps them.

The first six columns read well in a spreadsheet. Real excerpt from a phone export, with the open block last:

```csv
start_iso,end_iso,duration_sec,tag,note,source,point_id,created_at_ms,tag_id,tag_last_used_ms
2026-12-20T00:50:23.279+08:00,2026-12-20T09:38:45.114+08:00,31701,Sleep,,WATCH,92fb4462-5158-4199-a98e-ee44c4afc552,1797733705620,d7f65c35-1bb1-4c32-a975-0edfa560cea2,1797737417292
2026-12-20T09:38:45.114+08:00,2026-12-20T10:30:40.606+08:00,3115,Rest,,WATCH,90dc5934-2be3-48a1-a51e-b181ed834526,1797733705556,c0c26219-bc08-46f9-95b2-d6a0accec2a1,1797737423425
2026-12-20T10:30:40.606+08:00,2026-12-20T12:00:00+08:00,5359,Dinner,,PHONE,8df95d04-97fb-4fe5-b5e7-4a35e3b15bce,1797733840607,b54bafc1-a70c-44fa-8576-83283d7750db,1797737427443
2026-12-20T12:00:00+08:00,2026-12-20T13:06:42.566+08:00,4002,Nap,,PHONE,fef90212-c4a9-494b-b1ab-fd0b667ae53d,1797739942556,654d5dae-f115-4aa1-80f6-37bf2947da0a,1797743801011
2026-12-20T13:06:42.566+08:00,,3207,,,WATCH,74d4de7b-cd04-4fde-8e86-ab25f782b766,1797743794801,,
```

## Releasing

Pushing a `v*` tag runs the `Release` workflow, which builds signed release APKs (`versionName` from the tag, `versionCode` from the workflow run number) and attaches them to a GitHub Release:

```bash
git tag v0.1.0
git push origin v0.1.0
```

The workflow reads the keystore from repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Keep a backup of that keystore: future releases must be signed with the same key to install over earlier ones.
