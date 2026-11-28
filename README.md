# Archive Downloader

An Android application built with Kotlin and Jetpack Compose for browsing, previewing, and downloading files from the [Internet Archive](https://archive.org).

## Features

- **Search & URL Validation**: `ArchiveSearchBar` accepts full Internet Archive URLs (`https://archive.org/details/<id>`, `/download/<id>`, `/stream/<id>`) or raw item identifiers, validates input in real time, and retrieves item metadata via Retrofit + Moshi.
- **Room Search History & Favorites**: Stores recent Archive.org searches in a local Room database with an inline dropdown for instant re-access, plus a Favorites panel for saved items.
- **ExoPlayer Media Preview & Thumbnails**: `MediaPreviewContainer` uses Media3 `ExoPlayer` to stream audio and video previews with play/pause/seek controls, displays Internet Archive item thumbnails (`https://archive.org/services/img/<id>`) via Coil, and supports full-resolution image and e-book previews.
- **WorkManager Download Manager & Foreground Service**: `ArchiveDownloadManager` schedules `ArchiveDownloadWorker` transfers with persistent foreground service progress notifications (`dataSync`), completion/error status notifications, per-task cancellation via `cancelWorkById`, and Wi-Fi / charging constraints for scheduled transfers.
- **Multi-Select, Batch Rename & ZIP Bundling**: Toggle checkboxes on individual files or all filtered results, clean filenames in batch, download multiple files directly in bulk, or bundle them into a ZIP archive saved to Device Downloads, Internal Storage, SD Card, or a custom SAF folder.
- **Material 3 Dynamic Theming**: Supports System Default, Light, and Dark modes with smooth color transitions and Android 12+ dynamic color palettes.

## Tech Stack

- **Language & UI**: Kotlin, Jetpack Compose, Material Design 3
- **Networking & Parsing**: Retrofit 2, OkHttp, Moshi (codegen)
- **Media & Images**: AndroidX Media3 (`media3-exoplayer`, `media3-ui`), Coil Compose
- **Background Work**: AndroidX WorkManager + Foreground Service notifications
- **Local Storage**: Room Database, Storage Access Framework (SAF)
- **Testing**: JUnit 4, Robolectric, Jetpack Compose UI Test

## Building & Testing Locally

```bash
# Run Android Lint & static analysis
gradle :app:lintDebug

# Run unit and Robolectric tests
gradle :app:testDebugUnitTest

# Build Debug APK
gradle :app:assembleDebug

# Build Release APK
gradle :app:assembleRelease
```

## GitHub Actions APK Workflow

The workflow at `.github/workflows/build.yml` runs independent parallel jobs for linting/static analysis (`:app:lintDebug`), unit & Robolectric tests (`:app:testDebugUnitTest`), and Debug/Release APK builds on every push, pull request, or manual dispatch—so test failures do not block lint checks or APK artifacts—producing:

- `apk-debug.apk`
- `apk-release.apk`

### Optional Release Signing Secrets

If you want `apk-release.apk` signed with your own upload keystore instead of an ephemeral CI keystore, configure the following GitHub repository secrets:

- `KEYSTORE_BASE64`: Base64-encoded `.jks` keystore file (key alias `upload`)
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Key password
