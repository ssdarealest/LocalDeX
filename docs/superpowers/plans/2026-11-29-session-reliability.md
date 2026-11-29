# Session Reliability Implementation Plan

> **For agentic workers:** Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking.

**Goal:** Correct the post-pairing ADB transport and preserve the running desktop across viewer surface recreation.

**Architecture:** Negotiate TLS through ADB STLS before upgrading the socket. Gate each stream's writes on A_OKAY and respect the peer's payload limit. The foreground service owns video, optional audio, and control connections; the viewer attaches and detaches its rendering surface without reopening the server sockets.

**Tech Stack:** Existing Kotlin, coroutines, Android MediaCodec, JUnit, MockK, and Robolectric; no additional dependencies.

**Spec:** The source-review findings and user's instruction to proceed in this conversation.

## Global Constraints

- Preserve loopback-only defaults and existing legacy authentication support.
- Preserve scrcpy-server v3.1 and its existing verified SHA-256.
- Open video, optional audio, and control sockets in that order.
- Keep networking and decoding off the main thread.
- Preserve foreground-service types and Back forwarding.
- Work in the existing checkout; leave changes available for review without committing.

## Review Focus

- TLS-only connections must reject an unencrypted fallback and close partially initialized sockets.
- Stream closure must unblock writers waiting for acknowledgements.
- Concurrent writes must preserve packet boundaries and honor negotiated payload sizes.
- A stale surface callback must not detach a newer viewer's surface.
- Stop and transport failure must clean up resources and prevent stale startup completion.

## Task 1: Negotiate ADB TLS

- [x] Add a real loopback TLS regression test, including client certificate authentication.
- [x] Run it against the existing implementation and confirm failure.
- [x] Send CNXN in plaintext, exchange STLS, upgrade, and validate the encrypted CNXN.
- [x] Test rejection of plaintext fallback and run the ADB tests.

## Task 2: Respect stream acknowledgements

- [x] Add delayed-ACK, remote-close, and small-payload peer tests.
- [x] Confirm failures before implementation.
- [x] Add per-stream write credits, serialization, closure handling, and payload splitting.
- [x] Run the ADB tests, including existing shell and sync transfer coverage.

## Task 3: Keep streaming alive across viewer recreation

- [x] Add regression coverage for stream ownership, surface attachment, and shutdown.
- [x] Confirm failing cases before implementation.
- [x] Move stream ownership into the foreground service and bind the viewer to it.
- [x] Keep the decoder connected while switching to a non-rendering fallback surface in the background.
- [x] Propagate terminal transport failures and cancel startup on Stop.
- [x] Run the affected tests, full Android unit suite, and debug lint/build checks.

## Evidence and Decisions

- Baseline: `./gradlew test --stacktrace` completed successfully through gradle-run after access to the existing Gradle cache was granted; all 73 tasks were up to date.
- Task 1: corrected the test's JUnit return type, observed the connection assertion fail, then observed all ADB debug tests pass after STLS negotiation was implemented.
- Task 2: all three new tests failed on the intended protocol violations, then the complete ADB debug suite passed with the fixes.
- Task 3: new ownership APIs were initially absent; after adding them, stream/surface tests passed. Separate runtime regressions reproduced lost errors, an unclosed pending connection, and a stale session after server EOF; all passed after service integration.
- Pre-flight: Task 2 consumes Task 1's negotiated CNXN; Task 3 consumes the corrected ADB stream transport. Existing constructor call sites remain compatible.
- Independent review found two residual shutdown races: socket publication after closure and audio track publication after Stop. Both were reproduced by `ScrcpyStreamShutdownTest`, then fixed with synchronized publication and disposal of late allocations. The complete scrcpy debug suite passed afterward.
- Final validation question: "Do all Android unit tests, debug lint, and the debug APK build pass after both review findings are fixed?" Answer: yes; `./gradlew test lintDebug assembleDebug --stacktrace --continue` exited 0 through gradle-run.
- The current debug-suite reports contain 84 tests, zero failures, zero errors, and zero skipped tests. Thirteen regression cases were added. Counts exclude pre-existing release reports that were not refreshed by the aggregate test task.
- `git diff --check` passed. The bundled scrcpy SHA-256 remains `958f0944a62f23b1f33a16e9eb14844c1a04b882ca175a738c16d23cb22b86c0`.
- Debug APK produced at `app/build/outputs/apk/debug/LocalDeX-v1.0.0-debug-universal.apk`.
- Remaining validation: physical Galaxy hardware, particularly MediaCodec output-surface switching and One UI desktop behavior. Soft-keyboard text input and release-signing configuration remain outside this first reliability batch.
- Implementation is authorized by the user's approval of the review and instruction to proceed. No additional design approval is needed for these corrections.
