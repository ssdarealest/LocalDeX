# PENDING.md: LocalDeX Engineering Backlog & Execution Plan

This document tracks **everything remaining to make LocalDeX production-ready end-to-end on physical Samsung Galaxy hardware**, along with code fixes, test coverage, website/docs polish, CI improvements, and FOSS store submission steps.

---

## 1. Critical Runtime & Protocol Blockers

The following sections record completed protocol fixes. Physical-device validation is still required before treating pairing, streaming, and desktop interaction as verified on Galaxy hardware (section 4.1).

### 1.1 Implement Real Android 11+ SPAKE2+ Wireless Debugging Pairing (`:core:adb`) — ✅ Implemented (Unit-Tested; Hardware Validation in 4.1)
- **Completed:**
  - [x] Enabled Conscrypt TLS 1.3 on the pairing `SSLSocket` and exported 64-byte keying material (`Conscrypt.exportKeyingMaterial(sslSocket, "adb-label\u0000", null, 64)`).
  - [x] Implemented pure-Kotlin BoringSSL-compatible SPAKE2+ over Edwards25519 (`Spake25519.kt`) and AOSP `PairingAuth.kt` / `PairingPacket.kt` (HKDF-SHA256 + sequenced 12-byte-nonce AES-128-GCM `PeerInfo` exchange carrying `adbCrypto.getAdbPublicKeyString()`).
  - [x] Verified against local TLS 1.3 mock pairing server tests (`Spake25519Test.kt`, `AdbPairingClientTest.kt`).

### 1.2 Align `scrcpy-server` Socket Transport & Connection Order (`:core:scrcpy`, `:core:adb`, `:app`) — ✅ Implemented
- **Completed:**
  - [x] Updated `ScrcpyServerManager.buildServerCommand()` to pass `scid`, `tunnel_forward=true`, `send_dummy_byte=true` (removing invalid `port=27183`) and added `ScrcpyServerManager.socketDestination()`.
  - [x] Added `ScrcpyLoopbackBridge.kt` listening on an ephemeral `127.0.0.1` TCP port and forwarding bidirectionally in FIFO accept order to `AdbConnection.openStream("localabstract:scrcpy...")` (`ScrcpyLoopbackBridgeTest.kt`).
  - [x] Fixed `AdbConnection` to fail pending `openStream()` calls immediately on `A_CLSE` rejection and always clean up sockets in `close()` (`AdbConnectionTest.kt`).
  - [x] Split `VideoStreamDecoder.connect()` (dummy byte consumption) from `startStreaming()` and fixed startup cleanup. `DexSessionService` now owns `ScrcpyStreamSession`, which opens Video -> Audio (if enabled) -> Control once before decoding headers concurrently (`VideoStreamDecoderTest.kt`, `ScrcpyStreamSessionTest.kt`).
  - [x] Enforced `EXPECTED_SERVER_SHA256` verification in `ScrcpyServerManager.ensureServerDeployed()` (`ScrcpyServerManagerTest.kt`).

### 1.3 Fix `ControlMessage.Scroll` Wire Encoding (`:core:scrcpy`) — ✅ Implemented
- **Completed:**
  - [x] Updated `ControlMessage.Scroll.toByteArray()` to write a `21`-byte `ByteBuffer` with 16-bit signed fixed-point `hScroll` / `vScroll` clamped to `[-1f, 1f]`.
  - [x] Added serialization and clamping unit tests in `ControlMessageTest.kt`.

### 1.4 Enforce Freeform Windowing & Display ID Detection on Launch (`:core:adb`, `:core:scrcpy`, `:app`) — ✅ Implemented
- **Completed:**
  - [x] Improved `ScrcpyServerManager.monitorServerStdout()` display ID parsing (avoiding false matches against `WIDTHxHEIGHT`) with `dumpsys display` fallback and live `DexSessionService` state/notification updates.
  - [x] Executed `wm set-display-windowing-mode -d <displayId> 5` (`WINDOWING_MODE_FREEFORM`) automatically once the virtual display is created (`ScrcpyServerManagerTest.kt`).
  - [x] Wired `AdbPermissionManager.setFreeformSupport`, `setForceResizableActivities`, and `setDesktopModeDebug` into `SetupWizardSheet` / `MainActivity` off the main thread (`Dispatchers.IO`) with `SecurityException` guards and post-write state refreshes.

### 1.5 Implement Loopback Audio Stream Consumer (`:core:scrcpy`, `:app`) — ✅ Implemented
- **Completed:**
  - [x] Created `AudioStreamDecoder` in `:core:scrcpy` reading the 4-byte scrcpy audio codec ID (`OPUS`, `AAC`, `FLAC`, `RAW`, plus disabled/error handling), decoding compressed streams via `MediaCodec` and writing low-latency PCM (48 kHz stereo) to `AudioTrack` (`AudioStreamDecoderTest.kt`).
  - [x] Wired `AudioStreamDecoder` connect/stream/teardown lifecycle into the service-owned `ScrcpyStreamSession` whenever the profile enables audio.

### 1.6 Negotiate ADB TLS & Enforce Stream Flow Control (`:core:adb`) — ✅ Implemented
- **Completed:**
  - [x] Negotiated plaintext `CNXN` -> `STLS` -> TLS 1.3 before reading encrypted `CNXN`; reject plaintext fallback for Wireless Debugging (`AdbTlsConnectionTest.kt`).
  - [x] Serialized per-stream writes, waited for `OKAY` credits, honored the peer payload limit, and unblocked pending writers on closure (`AdbFlowControlTest.kt`).

---

## 2. Input Engine, Lifecycle & UI Fixes

### 2.1 Complete Trackpad Gestures & Button Metadata (`:core:scrcpy`) — ✅ Implemented
- **Completed:**
  - [x] Added double-tap-and-hold drag transition (`isDragging = true`, `BUTTON_PRIMARY` press/move/release) and multi-finger tap suppression in `InputEngine.handleTrackpadTouch()`.
  - [x] Enabled simultaneous two-finger horizontal (`hScroll`) and vertical (`vScroll`) scroll deltas on swipe.
  - [x] Populated `ControlMessage.Touch.actionButton` across trackpad clicks, stylus presses/releases, hardware mouse buttons, and gamepad Button A (`InputEngineTest.kt`).

### 2.2 Harden `PairingReplyReceiver`, `DexSessionService` & Port Discovery (`:app`) — ✅ Implemented
- **Completed:**
  - [x] Wrapped `PairingReplyReceiver.onReceive()` in `goAsync()` with `pendingResult.finish()` inside `finally`.
  - [x] Guarded `SessionState.Starting` duplicate starts in `DexSessionService`, switched to `ServiceCompat.startForeground(...)` with explicit `connectedDevice | specialUse` types on API 34+, cleaned up foreground state on startup failures, and moved `DexViewerActivity` launch to `MainActivity` observing `SessionState.Running` via `LaunchedEffect` (plus `ContextCompat.startForegroundService`).
  - [x] Replaced the hardcoded `5555` port fallback in `MainActivity` with resolved mDNS `connectEndpoint?.port` lookup (3s discovery wait + Toast/Setup Wizard fallback if unavailable).

### 2.3 Fix Home/Viewer UI State Gaps, Icons & Dead Code (`:app`) — ✅ Implemented
- **Completed:**
  - [x] Added dedicated `SessionState.Error` UI rendering and setup/retry trigger in `HomeScreen.HeroStatusCard`.
  - [x] Added a `LifecycleEventObserver` (`ON_RESUME`) in `MainActivity` to refresh notification permission, Developer Options, Wireless Debugging, `WRITE_SECURE_SETTINGS`, and desktop flag toggles cleanly.
  - [x] Exposed saved custom profiles in `DisplayProfileRepository.customProfileFlow` and included them in `HomeScreen`'s `allProfiles` list.
  - [x] Persisted `InputMode` across viewer sessions via `DisplayProfileRepository.inputModeFlow` / `saveInputMode` and implemented `DexViewerActivity.surfaceChanged()` to sync dimensions and keep immersive system bars hidden.
  - [x] Removed unused `Navigation.kt` and added custom adaptive vector launcher icons (`mipmap-anydpi-v26/ic_launcher*.xml`) plus monochrome `@drawable/ic_dex_notification`.

### 2.4 Preserve Sessions Across Viewer Recreation & Cancel Startup (`:app`, `:core:scrcpy`) — ✅ Implemented
- **Completed:**
  - [x] Kept streaming sockets in `DexSessionService` / `ScrcpyStreamSession`; attach/detach viewer surfaces without reconnecting scrcpy, with a fallback decoding surface while minimized.
  - [x] Made Stop cancel startup, retained terminal errors on the Home screen, propagated server/video/control failure, and cleaned up late socket/audio allocations.
  - [x] Added `DexSessionServiceTest`, `VideoSurfaceLifecycleTest`, `ScrcpyStreamSessionTest`, and `ScrcpyStreamShutdownTest` regressions.

### 2.5 Software Keyboard Input (`:app`, `:core:scrcpy`) — ✅ Implemented
- **Completed:**
  - [x] Added `DexSurfaceView` input connection with composing drafts, batch selection notifications, local Backspace/Forward Delete, grapheme-aware caret restoration, and draft completion before external desktop interaction or Back.
  - [x] Added bounded ASCII text packets and Unicode clipboard-paste framing for scrcpy v3.1, with the clipboard replacement and remote-editor context limitations documented.
  - [x] Added `DexInputConnectionTest`, `DexViewerImeTest`, and `TextInputProtocolTest`; native Android text shaping covers combining-character cursor movement.

---

## 3. Testing, CI/CD & Documentation Sync

### 3.1 Expand Automated Test Suite (`:core:adb`, `:core:scrcpy`, `:app`) — ✅ Implemented
- **Completed:**
  - [x] Added loopback socket / mock stream tests across `:core:adb` and `:core:scrcpy`: `Spake25519Test`, `AdbPairingClientTest`, `AdbConnectionTest`, `ScrcpyLoopbackBridgeTest`, `ScrcpyServerManagerTest`, `VideoStreamDecoderTest`, `AudioStreamDecoderTest`, `ControlSocketWriterTest`, and `InputEngineTest`.
  - [x] Added `:app` tests for `DisplayProfileRepository` (`PreferenceDataStoreFactory` serialization) and Compose UI state rendering (`HeroStatusCardTest` and `SetupWizardSheetTest` with Robolectric).
  - [x] After the session reliability, IME, and signing changes on 2026-11-29: 105 debug Android unit tests passed with zero failures, errors, or skips; `test lintDebug assembleDebug` and signed/unsigned release builds passed. Release signing setup has five passing Python behavioral tests. See the implementation records in `docs/superpowers/plans/` for evidence and device follow-ups.

### 3.2 Add Continuous Integration for PRs & Website (`/.github/workflows/`) — ✅ Implemented
- **Completed:**
  - [x] Added `.github/workflows/ci.yml` running `./gradlew test --stacktrace` + `./gradlew lintDebug --stacktrace` and `website/` `pnpm install --frozen-lockfile && pnpm sync:docs:check && pnpm types:check && pnpm build` on every `push` to `main` and `pull_request`.
  - [x] Added release signing setup tests to Android CI and the APK build workflow.

### 3.3 Website Assets & Docs Synchronization (`website/`, `docs/`) — ✅ Implemented
- **Completed:**
  - [x] Added `website/scripts/sync-docs.mjs` (`sync:docs`, `sync:docs:check`, `prebuild`) keeping `docs/guide/` + `docs/TECHNICAL.md` synchronized into `website/content/docs/` while skipping cleanly on standalone `website/` builds where `../docs` is absent, enforced via CI.
  - [x] Replaced the hero placeholder with an interactive desktop illustration in `website/app/(home)/desktop-preview.tsx`. The preview supports dragging, keyboard movement, side-by-side placement and reset.

### 3.4 Release Signing & Publication Guards (`:app`, `scripts/`, `.github/workflows/`) — ✅ Implemented
- **Completed:**
  - [x] Read signing credentials from environment variables or Gradle properties; absent credentials produce an explicitly unsigned release, partial configuration fails, and publication preflight rejects Android Debug certificates.
  - [x] Staged GitHub signing secrets in a private temporary keystore, verified signed APKs before publication, and removed the staged key afterward. Confirmed signed/unsigned output behavior locally using a temporary test-only identity.
- **Remaining:**
  - [ ] Supply and securely retain the maintainer's production signing identity and configure the four repository secrets documented in `docs/guide/building-from-source.md` before publishing a release.

---

## 4. Physical Device Validation & FOSS Distribution

### 4.1 Samsung Galaxy Hardware Verification Matrix
- **Plan / Approach:**
  1. Test on physical Samsung Galaxy devices across **One UI 6 (Android 14)**, **One UI 7 (Android 15)**, and **One UI 8+ (Android 16)**:
     - **Galaxy S Series (S21–S25):** Verify virtual display DeX launch, `WINDOWING_MODE_FREEFORM`, H.264/H.265 `MediaCodec` (`KEY_LOW_LATENCY = 1`) latency on Snapdragon vs. Exynos, and `WRITE_SECURE_SETTINGS` reboot persistence.
     - **Galaxy Z Fold Series (Z Fold 3–6):** Verify `FoldablePostureTracker` Cover/Inner banner switching and `TABLETOP` Flex Mode layout above `hingeBounds.top`.
     - **Galaxy Note / S Ultra / Tab S:** Verify S-Pen 4096-level pressure, air hover, eraser/side button right-click, USB/BT mouse Pointer Capture, and gamepad navigation.
     - **Galaxy Z Flip & Non-DeX Devices:** Verify AOSP Freeform Desktop fallback via `force_desktop_mode_on_external_displays`.
  2. Verify Home/resume, surface recreation during orientation/folding, decoder output-surface switching on real hardware, Stop during startup, and recovery from Wireless Debugging/server failure.
  3. Test Samsung Keyboard and other IMEs against desktop editors: composing candidates, selected-draft deletion, Enter/Tab, combining marks/emoji, Back, and rapid consecutive Unicode clipboard pastes. Confirm clipboard replacement and target-app paste restrictions match the guide.

### 4.2 F-Droid & IzzyOnDroid Store Inclusion
- **Plan / Approach:**
  1. Run F-Droid's `fdroid build` / reproducible-build verification container locally against `metadata/org.localdex.yml` and `fastlane/metadata/android/en-US/`.
  2. Submit merge request to upstream `fdroiddata` and register releases (`v*` tags) with IzzyOnDroid.
