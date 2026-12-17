# Release Setup Checklist (`daily-apk`)

Use this checklist to graduate any Android repository (including **KozoPlayStore** itself) into the **Daily** tab with signed APKs, CI-generated `meta.json`, and SHA-256 verification.

## 1. Tag the repository for Daily discovery
- Open the repository on GitHub → **About** (gear icon) → add the topic **`daily-apk`**.
- Keep the repository **public** (KozoPlayStore uses only the public unauthenticated GitHub REST API).

## 2. Configure the 4 GitHub Actions signing secrets
Generate or reuse a dedicated release keystore locally (never commit `*.jks` / `*.keystore`):

```bash
keytool -genkeypair -v \
  -keystore release.jks \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -alias release-key
base64 -w 0 release.jks   # macOS: base64 -i release.jks | tr -d '\n'
```

Add these 4 repository (or organization) secrets under **Settings → Secrets and variables → Actions**:
1. `KEYSTORE_BASE64` — single-line Base64 output of your `.jks` keystore
2. `KEYSTORE_PASSWORD` — keystore store password
3. `KEY_ALIAS` — signing key alias (e.g. `release-key`)
4. `KEY_PASSWORD` — signing key password

## 3. Configure `app/build.gradle.kts` signing
- Read `RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` from environment variables (or untracked local `secrets.properties`).
- **Never** fall back to `signingConfigs.getByName("debug")` for release builds. Leave release unsigned only when all four signing variables are absent (for `ci.yml` R8 checks).

## 4. Add the release caller workflow
Create `.github/workflows/release.yml` in the app repository:

```yaml
name: Release APK

on:
  push:
    tags:
      - 'v*'

permissions:
  contents: write

jobs:
  release:
    uses: kozo-apps/KozoPlayStore/.github/workflows/reusable-android-release.yml@main
    with:
      java_version: '21'
      gradle_task: ':app:assembleRelease'
      apk_glob: 'app/build/outputs/apk/release/*.apk'
    secrets:
      KEYSTORE_BASE64: ${{ secrets.KEYSTORE_BASE64 }}
      KEYSTORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
      KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
      KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
```

*(Inside `kozo-apps/KozoPlayStore` itself, `.github/workflows/release.yml` references `./.github/workflows/reusable-android-release.yml`.)*

## 5. Ship a release (Branch → PR → CI → Tag)
1. Increment `versionCode` strictly (integer, strictly greater than every previous release) and update `versionName`.
2. Push to a feature branch, open a PR, verify CI passes, and merge to `main`.
3. Tag `main` with `v<versionName>` (for example `v1.0.0`) and push the tag.
4. CI signs the APK in `$RUNNER_TEMP/release.jks`, extracts `packageName`, `versionCode`, and `versionName` via `aapt2 dump badging`, computes `sha256sum`, writes `meta.json`, publishes both assets to the GitHub Release, and deletes the temporary keystore.

## 6. First-time migration from a debug build
- Android forbids updating an app signed with a debug key using a release-signed APK (`STATUS_FAILURE_CONFLICT`).
- Uninstall any old debug build on your device **once**, then install the signed release from KozoPlayStore. All subsequent signed releases will update in place.
