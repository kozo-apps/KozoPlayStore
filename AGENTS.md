# AGENTS.md — KozoPlayStore Engineering & Security Invariants

This repository contains **KozoPlayStore**, a single-module Kotlin + Jetpack Compose + Material 3 Android app that discovers public GitHub APK releases, separates Daily apps (`daily-apk` topic) from Lab experiments, verifies SHA-256 checksums, installs updates via Android's `PackageInstaller` session API, and supports self-updates.

All automated coding agents and human contributors MUST preserve the invariants below.

## 1. Pinned Identity & SDK Contract
- **`applicationId` / `namespace`**: `io.github.kozoapps.kozoplaystore` — **DO NOT CHANGE** after the first signed release (changing it breaks in-place updates and self-updates).
- **SDK Levels**: `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`.
- **Self-Update Repo**: `BuildConfig.SELF_REPO` defaults to `kozo-apps/KozoPlayStore` (configurable via Gradle property `kozo.selfRepo`, `GITHUB_REPOSITORY` env var, or runtime Settings override).
- **Auth Model**: Public unauthenticated GitHub REST API only (`https://api.github.com`). **Never** add PAT input fields, OAuth flows, or auth token storage.

## 2. `versionCode` Monotonicity & Forward-Only Rollback
- Increment integer `versionCode` **strictly** on every release (`new > previous`). Never reuse or lower `versionCode`.
- **Forward-only rollback rule**: Android does not allow downgrading `versionCode`. To roll back a bad release, revert the offending commit(s) on a feature branch, bump `versionCode` strictly **higher** than the bad release (e.g. `4 -> 5`), merge after CI passes, and cut a new `v*` tag.

## 3. Gradle Release Signing & Secret Hygiene
- Release signing in `app/build.gradle.kts` reads **exclusively** from environment variables (`RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`) or untracked local `secrets.properties`.
- **Never** fall back to debug signing (`signingConfigs.getByName("debug")`) for `release` builds.
- Leave `release` unsigned **only** when all four signing variables are absent (for `ci.yml` R8 verification). Fail fast if signing config is partial or the keystore file is missing.
- **Never** commit, echo, print, or log keystores (`*.jks`, `*.keystore`), passwords, Base64 secrets, or tokens.
- In GitHub Actions, decode `KEYSTORE_BASE64` strictly to `$RUNNER_TEMP/release.jks` (outside the git workspace) and remove it in an `if: always()` step.

### Antigravity Agent Tool-Permission Note
- `.aiexclude` governs IDE / Code Assist context indexing only.
- **Antigravity Agent's built-in file and command tools require explicit Deny permission rules** (configured in workspace/user Antigravity settings) to block reading or modifying secret files (`*.jks`, `*.keystore`, `secrets.properties`, `local.properties`). Do not rely solely on `.aiexclude` for agent tool enforcement.

## 4. `meta.json` Contract (CI-Generated Only)
`meta.json` MUST be generated automatically by `.github/workflows/reusable-android-release.yml` from the signed APK using `aapt2 dump badging` and `sha256sum` — **never hand-edit `meta.json`**.

Required schema:
```json
{
  "packageName": "io.github.kozoapps.kozoplaystore",
  "versionCode": 1,
  "versionName": "1.0.0",
  "apkFileName": "app-release.apk",
  "sha256": "<64-char lowercase hex SHA-256>",
  "changelog": "Optional release notes"
}
```
- `changelog` is optional (`String?`).
- Daily apps compare `PackageManager` installed `longVersionCode` strictly against `meta.json.versionCode`.
- Lab repos without `meta.json` (or with malformed `meta.json`) MUST still degrade gracefully to direct `.apk` download/install using `tag_name`.

## 5. Permissions & Installation Safety
- Required manifest permissions:
  - `android.permission.INTERNET`
  - `android.permission.REQUEST_INSTALL_PACKAGES`
  - `android.permission.QUERY_ALL_PACKAGES` (explain in-app why it is needed)
- **Prohibited**: NEVER add `UPDATE_PACKAGES_WITHOUT_USER_ACTION` (no silent background installs). All installs must use standard user-confirmed `PackageInstaller` sessions with an explicit mutable `PendingIntent` (`FLAG_MUTABLE` on API 31+, explicit `InstallStatusReceiver` component).
- Always stream APKs to `context.cacheDir/apks/`, verify SHA-256 when `meta.json` is present, **delete the file immediately and abort on mismatch**, and clean up staged APK files on completion or failure.

## 6. Storage & Schema Migrations
- Preferences DataStore (`SettingsStore`) and local JSON cache (`LocalCacheStore` at `filesDir/kozo_cache_v1.json`) both carry explicit `schemaVersion` integers and corruption/mismatch fallback handling.
- Any breaking change to DataStore keys or `AppCacheSnapshot` MUST increment the schema version and include an explicit migration path or safe reset fallback so existing installations never crash on upgrade.

## 7. R8 / ProGuard Rules
- Keep `isMinifyEnabled = true` and `isShrinkResources = true` on `release`.
- Maintain explicit R8 keep rules in `app/proguard-rules.pro` for `kotlinx.serialization`, `io.github.kozoapps.kozoplaystore.data.model.**` (GitHub API, `meta.json`, and cache DTOs), and `InstallStatusReceiver`.
- Verify every change with `./gradlew testDebugUnitTest assembleDebug assembleRelease`.

## 8. Branch, PR, and Tag Workflow
- Always develop on a feature branch and open a pull request targeting `main`. Never push directly to `main`.
- Never use `pull_request_target` in workflows.
- Never create or push a `v*` release tag until PR diffs are reviewed, CI passes on `main`, and the 4 Actions signing secrets are configured.
