# README refresh and GitHub Releases — design

Date: 2026-12-20

## Intent

Make the public repo (`github.com/wallwallfacer/time-tracker`) presentable and installable without a local build: a README that matches the current app with real phone demos, and signed release APKs attached to GitHub Releases from a tag push.

## Goals

- README covers the current app (day/week/month overview, themes, 5 languages, backup/restore, 10-column restorable CSV) and has readable demos built from real phone screens and real exported data.
- Pushing a `v*` tag builds signed phone + watch APKs and publishes a GitHub Release with both APKs.
- First release `v0.1.0` published from current `main`.

## Non-goals

- No app behavior changes.
- No Play Store / F-Droid distribution.
- No signing of pull-request builds; releases only.

## Constraints

- Phone and watch APKs share `applicationId` `dev.timetracker.app` and must be signed with the same key.
- Release keystore must be stable across releases so installs upgrade in place; it lives in GitHub Actions secrets and locally at `~/.android/time-tracker-release.jks` (password file `~/.android/time-tracker-release/keystore.properties`, chmod 600).
- Repo is public: phones screenshots must not expose personal notes/notifications; CSV excerpt must be trimmed/sanitized.
- The user's phone currently has a debug-signed build; release-signed APK requires one uninstall + restore from CSV (documented in README).

## Approaches

1. **Debug-signed CI APKs** — no secrets, but signatures vary by build host, so upgrades break and it is not a real release. Rejected.
2. **Release-signed APKs via GitHub Actions secrets, tag-triggered** — chosen. Stable key, `versionName` from tag, `versionCode` from `github.run_number`.

## How it is built

- `.github/workflows/release.yml`: on `push` tags `v*`; checkout, JDK 17, Gradle cache, decode `KEYSTORE_BASE64` to a temp file, `./gradlew :phone:assembleRelease :wear:assembleRelease -PversionName=<tag without v> -PversionCode=<run_number>`, rename APKs to `time-tracker-phone-<tag>.apk` / `time-tracker-wear-<tag>.apk`, `gh release create <tag> --generate-notes` with both assets. `permissions: contents: write`.
- `phone/build.gradle.kts`, `wear/build.gradle.kts`: optional `release` signing config driven by env vars `RELEASE_KEYSTORE_FILE`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`; `versionName`/`versionCode` overridable by `-P` props with current defaults.
- `docs/screenshots/`: real phone captures (timeline day, label sheet, week, month, settings) cropped to remove status/navigation bars, compressed JPEG; watch confirm screen from the existing Robolectric render.
- README: refreshed feature/usage/CSV sections, demo screenshots, real-data CSV excerpt, "Download & install" from Releases, debug→release reinstall note, maintainer release instructions. Watch render included.

## Verification

- `./gradlew :core:test :phone:test :wear:test` (or full `./gradlew test`) green.
- Local signed release build: `RELEASE_KEYSTORE_FILE=... ./gradlew :phone:assembleRelease :wear:assembleRelease -PversionName=0.1.0-test`; both APKs pass `apksigner verify --print-certs` with the same certificate.
- Push `v0.1.0`; release workflow succeeds; `gh release view v0.1.0` lists both assets; downloaded APKs pass `apksigner verify` with the same cert.
