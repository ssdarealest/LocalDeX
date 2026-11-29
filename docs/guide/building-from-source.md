---
title: Building from Source & Contributing
description: Build LocalDeX locally, run unit tests across all modules, verify scrcpy-server integrity, and follow FOSS packaging standards.
---

LocalDeX is structured as a multi-module Android Gradle project written in 100% Kotlin with zero proprietary dependencies.

## Project Structure

- **`:app`** (`org.localdex`) — Jetpack Compose Material 3 UI, DataStore profile repository, foreground `DexSessionService`, `DexTileService`, `PairingReplyReceiver`, `FoldablePostureTracker`, `DexViewerActivity`, and `DexSurfaceView` for software keyboard input.
- **`:core:adb`** (`org.localdex.core.adb`) — Pure-Kotlin loopback ADB over TLS 1.3 (`AdbConnection`, `AdbStream`, `AdbMessage`), BouncyCastle RSA-2048/X.509 (`AdbCrypto`), `NsdManager` discovery (`AdbDiscoveryManager`), pairing (`AdbPairingClient`), and `WRITE_SECURE_SETTINGS` automation (`AdbPermissionManager`).
- **`:core:scrcpy`** (`org.localdex.core.scrcpy`) — `scrcpy-server` v3.1 deployment/bridge (`ScrcpyServerManager`, `ScrcpyLoopbackBridge`), service-owned streaming (`ScrcpyStreamSession`), display presets (`DisplayProfile`), low-latency `MediaCodec` decoders (`VideoStreamDecoder`, `AudioStreamDecoder`), control framing (`ControlMessage`, `ControlSocketWriter`), and multi-mode `InputEngine`.

## Prerequisites

- **JDK:** OpenJDK 17 (`JAVA_HOME`)
- **Gradle:** Wrapper 9.9.2 (`./gradlew`)
- **Android SDK:** `compileSdk = 37`, minor API `2`, `build-tools;37.0.0`, `platforms;android-37.2`

## Build & Test Commands

```bash
# Run unit tests across :app, :core:adb, and :core:scrcpy
./gradlew test --stacktrace

# Run release signing setup tests and Android lint
python3 -m unittest discover -s scripts/tests -v
./gradlew lintDebug --stacktrace

# Build Universal Debug APK
./gradlew assembleDebug

# Build Universal Release APK (R8 / ProGuard minified; unsigned without credentials)
./gradlew assembleRelease
```

### Output APK Paths

- **Debug:** `app/build/outputs/apk/debug/LocalDeX-v1.0.0-debug-universal.apk`
- **Unsigned release:** `app/build/outputs/apk/release/LocalDeX-v1.0.0-universal-unsigned.apk`
- **Signed release:** `app/build/outputs/apk/release/LocalDeX-v1.0.0-universal.apk`

## Release Signing

Debug builds use the normal Android debug key. Release builds never fall back to it. With no signing credentials, `assembleRelease` produces an unsigned APK for a store to sign; it cannot be installed directly. Partial signing configuration fails rather than silently producing a different artifact.

For a developer-signed release, supply all four values outside Git:

| Environment variable | Optional Gradle property | Purpose |
| :--- | :--- | :--- |
| `LOCALDEX_KEYSTORE_PATH` | `localdex.signing.keystorePath` | Absolute path to your existing release keystore |
| `LOCALDEX_KEYSTORE_PASSWORD` | `localdex.signing.storePassword` | Keystore password |
| `LOCALDEX_KEY_ALIAS` | `localdex.signing.keyAlias` | Private key alias |
| `LOCALDEX_KEY_PASSWORD` | `localdex.signing.keyPassword` | Private key password |

Environment variables take precedence. Keep property values in a private user-level Gradle properties file, not the repository, and avoid passing production passwords on the command line. Keystores and `keystore.properties` are ignored by Git.

```bash
# After supplying the four variables securely in your shell:
./gradlew requireReleaseSigning assembleRelease
```

The preflight validates the keystore/key and rejects Android Debug certificates. Configured release signing also runs this preflight automatically before Android's signing validation. Keep the same production key for future updates; this project does not generate one for you.

For GitHub Actions, configure these repository secrets: `LOCALDEX_KEYSTORE_BASE64` (the base64-encoded keystore file), `LOCALDEX_KEYSTORE_PASSWORD`, `LOCALDEX_KEY_ALIAS`, and `LOCALDEX_KEY_PASSWORD`. The APK workflow creates a private temporary keystore, verifies the signed APK, and deletes that keystore at the end. Release publication fails when signing secrets are absent or incomplete. Non-publishing builds without secrets upload a clearly labeled unsigned release artifact.

## Bundled `scrcpy-server` Integrity

The binary at `app/src/main/assets/scrcpy-server` corresponds to `scrcpy-server` **v3.1** and is verified at runtime against its SHA-256 checksum inside `ScrcpyServerManager`:

```text
958f0944a62f23b1f33a16e9eb14844c1a04b882ca175a738c16d23cb22b86c0
```

Both the bundled asset and `EXPECTED_SERVER_SHA256` must remain aligned if upgrading `scrcpy-server`.

## FOSS & CI Standards

- **License:** GNU General Public License v3.0 (`LICENSE`).
- **Reproducible FOSS Builds:** Zero Google Play Services (GMS), Firebase, or closed-source telemetry. Metadata and build recipes live in `fastlane/metadata/android/en-US/` and `metadata/org.localdex.yml`.
- **CI Workflows:** `.github/workflows/ci.yml` runs Android unit tests, release signing setup tests, Android lint, and website sync/typecheck/build on `main` pushes and pull requests. For `.github/workflows/build-apk.yml`, push a commit to `main` whose message contains `[build-apk]` for artifact builds, or start it manually with `workflow_dispatch`. A `main` commit message containing `release: vX.Y.Z` (or `Release: vX.Y.Z`) additionally requests GitHub Release publication and requires signing secrets. Pushing a tag alone does not trigger this workflow.
- **Commit Convention:** Conventional Commits (`<type>(<scope>): <short description>`) as specified in `AGENTS.md`.
