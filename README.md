# KozoPlayStore

A lightweight Kotlin + Jetpack Compose (Material 3) Android app that discovers public GitHub APK releases for a user's repositories, separates **Daily** apps (`daily-apk` topic) from on-demand **Lab** experiments, verifies SHA-256 checksums against CI-generated `meta.json`, installs updates via Android's `PackageInstaller` session API, and supports self-updates.

## Highlights
- **Unauthenticated Public GitHub REST API only**: Zero PATs, zero OAuth, zero token storage.
- **Rate-Limit Safe**: Per-URL HTTP `ETag` / `If-None-Match` (`304 Not Modified` does not consume GitHub's 60 req/hr unauthenticated quota), `Link` header pagination, live `x-ratelimit-*` reporting, offline local cache, and on-demand Lab scanning.
- **Strict Version Detection & Verification**: Compares installed `longVersionCode` via `PackageManager` against `meta.json.versionCode`, streams APKs to `cacheDir/apks/`, and verifies SHA-256 (deleting immediately on mismatch).
- **Standard User-Confirmed Installs**: Uses `REQUEST_INSTALL_PACKAGES` + `PackageInstaller` with an explicit mutable `PendingIntent` and dedicated `InstallStatusReceiver` (no silent background installs).
- **Self-Update**: Checks `BuildConfig.SELF_REPO` (overridable in Settings) using the same `/releases/latest` + `meta.json` + SHA-256 + `PackageInstaller` pipeline.
- **Reusable Signed Release CI**: Ships with `.github/workflows/ci.yml`, `.github/workflows/reusable-android-release.yml`, and `.github/workflows/release.yml` generating `meta.json` automatically via `aapt2 dump badging`.

## Local Development & Verification
```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

See [docs/RELEASE_SETUP.md](docs/RELEASE_SETUP.md) for graduating repositories into `daily-apk` signed releases and [AGENTS.md](AGENTS.md) for pinned project invariants.
