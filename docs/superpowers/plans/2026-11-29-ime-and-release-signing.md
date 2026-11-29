# IME and Release Signing Implementation Plan

> **For agentic workers:** Use superpowers:executing-plans to implement the authorized follow-up fixes with regression tests and a final independent review.

**Goal:** Make the viewer usable with Android software keyboards and remove debug-key signing from release builds.

**Architecture:** A SurfaceView subclass supplies a BaseInputConnection, buffers composing text until commit, and forwards text and editing keys to InputEngine. ASCII text uses bounded scrcpy text packets; Unicode uses scrcpy v3.1 clipboard-and-paste packets. Signing comes from external environment variables or Gradle properties; credential-free release builds remain unsigned for F-Droid/local builds, while publication requires credentials.

**Spec:** Remaining soft-keyboard and release-signing findings in this conversation; the user instructed us to continue.

## Constraints and Review Focus

- Preserve previous uncommitted transport/lifecycle fixes, foreground service behavior, and Back forwarding.
- Keep scrcpy-server v3.1 and its checksum unchanged; add no dependencies.
- Composing updates must not duplicate text. Commit, finish, Enter, Backspace, forward delete, and raw IME key events need coverage.
- Unicode clipboard fallback changes the device clipboard; explain this limitation in the viewer documentation.
- Keep local IME context limited to uncommitted text; the viewer cannot read the remote editor's text or selection.
- Match v3.1 wire identifiers, UTF-8 lengths, and packet size limits.
- Never commit keys/passwords, publish an unsigned artifact, or fall back to debug signing for release.
- Missing signing credentials allow unsigned builds; partial credentials fail with a clear message.
- Keep debug builds working without release credentials. Do not publish or push during this task.

## Task 1: Software keyboard

- [x] Reproduce the viewer's missing editor/input connection in Robolectric.
- [x] Test IME commit/composition, deletion, actions, raw key events, and rejected input.
- [x] Add scrcpy Unicode clipboard framing and bounded ASCII text forwarding with tests.
- [x] Attach the input-aware surface to the existing viewer, restore focus for keyboard display, and reset IME context after external desktop interaction.
- [x] Run focused keyboard/protocol tests.

## Task 2: Release signing

- [x] Reproduce release APK debug signing using the existing artifact/build configuration.
- [x] Read signing credentials externally; configure unsigned output when absent and reject partial input.
- [x] Add a signing preflight for release publication; update the APK workflow to stage a secret keystore and verify the signed artifact.
- [x] Verify unsigned builds and a signed build with a temporary test-only keystore; never generate a production identity.
- [x] Update source documentation, F-Droid output metadata, and generated website docs.

## Final Verification

- [x] Independent review and regression tests for any important findings.
- [x] Full Android unit suite, debug lint/build, release signing checks, documentation sync, and diff checks.
- [x] Record observed results, remaining device validation, and required production secret names.

## Progress

- Baseline reused from the preceding completed batch: 84 debug unit tests passed, plus `test lintDebug assembleDebug`. Existing changes were preserved.
- The existing viewer editor test failed on `onCheckIsTextEditor`; the IME/protocol regression set now passes. The pre-existing release APK was verified as carrying an Android Debug certificate.
- All five release-signing setup script tests were observed failing before implementation and pass afterward. Credential-free publication preflight fails with the intended signing-required diagnostic.
- Resumed after the preceding session hit its turn limit. The existing Gradle workflow reports a completed test-signed release build (sequence 8) followed by five reproduced IME review regressions (sequence 9); no build was left running.
- Fixed IME selection notifications with nested batch support, selected-draft Backspace, Backspace before a draft, and committing the draft before forwarding Back. The first verification passed four of the five new cases; the remaining expectation incorrectly omitted the Left key needed to restore the caret between the remaining letters. Corrected that expectation while preserving the asserted text and key ordering.
- Independent final review found two further important issues: raw Forward Delete mishandled a selected draft, and cursor restoration counted code points instead of grapheme clusters. Three Forward Delete regressions failed before the fix and passed afterward. The cursor regression uses a real EditText and Robolectric native text shaping; it passed with grapheme navigation, then failed when that change was deliberately reverted, demonstrating that it detects the original bug. The fix has been restored for the full validation run.
- Device follow-up: consecutive Unicode clipboard pastes may race with scrcpy v3.1's asynchronous paste injection. The reviewer did not reproduce a failure, so no speculative protocol change was made. Test rapid Unicode commits on a Galaxy device alongside the already-required physical keyboard/IME and decoder checks.
- Following the original session plan, the existing checkout and all uncommitted changes were preserved. No push, release publication, or production signing identity was part of this task.

## Final Evidence

- "Do all Android unit tests, debug lint, debug APK, and test-signed release build pass?" Yes: gradle-run workflow `00c845e3225568c83365860f32893ceb`, sequence 20, exited 0 for `./gradlew test lintDebug assembleDebug :app:requireReleaseSigning :app:assembleRelease` with a temporary test-only signing identity. Debug test reports: app 36, ADB 20, scrcpy 49; total 105 with zero failures, errors, or skips. Release-variant report files were not used in this count.
- The first aggregate run found `GestureBackNavigation` lint's false positive on the hardware-key handler, which explicitly excludes Back. Added a method-scoped suppression with an explanation; Back remains handled by the registered dispatcher callback, covered by `forwardedBack_commitsTheDraftBeforeDesktopFocusCanChange`.
- "Does a release build without credentials produce an unsigned APK?" Yes: sequence 21 exited 0 for `./gradlew :app:assembleRelease`. The resulting `LocalDeX-v1.0.0-universal-unsigned.apk` has no JAR signature and is rejected by `apksigner verify` as unsigned. The preceding configured APK passed `apksigner verify` and carried `CN=LocalDeX Build Test`.
- Missing credentials, partial credentials, and an explicitly configured Android Debug certificate were rejected in recovered workflow sequences 5, 6, and 7 respectively; each failed with its intended configuration diagnostic. The signing setup script's five behavioral tests pass, including publication refusal and private keystore staging.
- Documentation synchronization, `bash -n scripts/prepare-release-signing.sh`, `git diff --check`, and the unchanged bundled scrcpy SHA-256 all pass. No new dependencies were introduced.
- Final artifacts: debug APK at `app/build/outputs/apk/debug/LocalDeX-v1.0.0-debug-universal.apk`; unsigned release at `app/build/outputs/apk/release/LocalDeX-v1.0.0-universal-unsigned.apk`. Temporary signing keys and test-signed APK copies from both sessions were deleted.
- Production GitHub secret names: `LOCALDEX_KEYSTORE_BASE64`, `LOCALDEX_KEYSTORE_PASSWORD`, `LOCALDEX_KEY_ALIAS`, `LOCALDEX_KEY_PASSWORD`. Local signing uses `LOCALDEX_KEYSTORE_PATH` instead of the base64 secret; full instructions are in `docs/guide/building-from-source.md`.
- Physical Galaxy validation remains: real software keyboards/desktop editors, rapid Unicode pastes, hardware peripherals, and decoder surface switching. Unicode paste replaces the device clipboard, and remote text/selection cannot be read by the viewer, as documented.
