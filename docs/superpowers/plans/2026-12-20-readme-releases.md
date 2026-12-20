# README refresh and GitHub Releases Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Refresh the README with real phone demos and add a tag-driven GitHub Releases pipeline that builds and publishes signed phone + watch APKs.

**Architecture:** Two independent workstreams. README work captures real phone screens via adb and pulls the latest backup CSV, then rewrites the README to match the current app. Release work adds env-driven release signing to both Android modules and a `.github/workflows/release.yml` that runs on `v*` tags, builds signed APKs, and attaches them to a GitHub Release; the keystore lives only in GitHub secrets and `~/.android/`.

**Tech Stack:** Android Gradle Plugin (Kotlin DSL), GitHub Actions, `gh` CLI, adb, existing Compose app.

**Spec:** `docs/superpowers/specs/2026-12-20-readme-releases-design.md`

## Global Constraints

- Do not change app behavior, Room schema, or existing CI.
- Both APKs use applicationId `dev.timetracker.app` and the same release key.
- No secrets in the repo; keystore/password files are chmod 600 outside the repo.
- Commit subjects start with `[ai-assisted] `.
- README must not include personal notes/notifications from the phone.

## Review Focus

- Installing the release APK over an existing debug install fails with a signature mismatch — README must state the uninstall + CSV restore path.
- Releasing a second tag must reuse the same keystore and produce a higher `versionCode` — verified by `github.run_number` and the same secret.
- Locally building release without env secrets must not break `./gradlew test` or debug builds — signing config is conditional.
- Watch APK must also be attached and signed with the same key as phone.
- Screenshots and CSV excerpt must not leak personal notifications/notes.

---

### Task 1: Capture README demo assets from phone

**Files:**
- Create: `docs/screenshots/timeline.jpg`, `label-sheet.jpg`, `week.jpg`, `month.jpg`, `settings.jpg`, `watch.jpg`
- Reference: `phone` connected via adb (`192.168.3.120:35515`), backup CSV at `/sdcard/Download/TimeTracker/time-tracker-backup-2026-12-20.csv`

- [ ] **Step 1: Capture phone screens via adb**
  Use `adb exec-out screencap -p`; navigate via `uiautomator dump` bounds + `adb shell input tap` (Day timeline, a row's label sheet then back, Week, Month, Settings via gear then back). Crop status bar (top ~110px) and bottom nav gesture bar with `sips --cropToHeightWidth` / `--cropOffset`, resize to height 1200, save JPEG quality ~80 into `docs/screenshots/`.
- [ ] **Step 2: Add watch render**
  Copy `wear/build/renders/watch-recorded.png` to `docs/screenshots/watch.jpg` (JPEG).
- [ ] **Step 3: Extract real CSV excerpt**
  Pick a multi-block morning from the latest phone backup with empty `note`; record exact `start_iso,end_iso,duration_sec,tag,note,source` rows for the README example.
- [ ] **Step 4: Visual check**
  Open each image and confirm cropping/quality; no personal notifications visible.

### Task 2: Release signing config and workflow

**Files:**
- Modify: `phone/build.gradle.kts`, `wear/build.gradle.kts`
- Create: `.github/workflows/release.yml`

**Interfaces:**
- Env vars consumed by Gradle: `RELEASE_KEYSTORE_FILE`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`.
- Gradle props: `-PversionName=<x.y.z>`, `-PversionCode=<n>`.

- [ ] **Step 1: Generate keystore and upload secrets**
  `keytool -genkeypair` RSA 2048 validity 10000, alias `timetracker`, store `~/.android/time-tracker-release.jks`; write `~/.android/time-tracker-release/keystore.properties` (chmod 600); `gh secret set KEYSTORE_BASE64/KEYSTORE_PASSWORD/KEY_ALIAS/KEY_PASSWORD`.
- [ ] **Step 2: Add conditional release signing + version overrides** in both modules:
  `versionCode = providers.gradleProperty("versionCode").map(String::toInt).orElse(1).get()`; `versionName = providers.gradleProperty("versionName").orElse("0.1.0").get()`; conditional `signingConfigs.create("release")` when `RELEASE_KEYSTORE_FILE` env set.
- [ ] **Step 3: Create `.github/workflows/release.yml`**: trigger `push: tags: ['v*']`, permissions `contents: write`, decode keystore to `$RUNNER_TEMP/release.jks`, build both release APKs with `-PversionName=${GITHUB_REF_NAME#v} -PversionCode=${{ github.run_number }}`, copy to `dist/time-tracker-{phone,wear}-${GITHUB_REF_NAME}.apk`, `gh release create`.
- [ ] **Step 4: Verify locally**
  `RELEASE_KEYSTORE_FILE=... ./gradlew :phone:assembleRelease :wear:assembleRelease -PversionName=0.1.0-test`; `apksigner verify --print-certs` both APKs show identical cert SHA-256. Also run `./gradlew test`.

### Task 3: README refresh

**Files:**
- Modify: `README.md`

- [ ] **Step 1: Rewrite README** — intro, screenshots/demo table (phone 5 + watch), how it works diagram, features (timeline, label sheet, week/month overview, themes, languages, backup/restore, CSV), CSV 10-column reference + real excerpt, Requirements, Download & install from Releases (including debug→release reinstall note), Build & test, Install via adb, Bind the keys, Using the phone app, Releasing (maintainer tag steps).
- [ ] **Step 2: Proofread links/paths** — all images exist in `docs/screenshots/`, sections match app strings/features.

### Task 4: Publish and verify release

**Files:** none

- [ ] **Step 1: Commit** docs, screenshots, gradle/workflow, README with `[ai-assisted] ` subjects; push `main`.
- [ ] **Step 2: Tag and push** `v0.1.0`; watch `gh run watch`; confirm workflow success.
- [ ] **Step 3: Verify release** `gh release view v0.1.0` lists both APKs; download them, run `apksigner verify --print-certs` (same cert as local build), check sizes non-trivial and certificate matches local keystore.
