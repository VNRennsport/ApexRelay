# B0 • repeatable protections for M1–M5 (R1, P5)

Run `python3 tests/baseline/check.py /path/to/empty-results` from the extracted project with JDK 21.0.13, Go 1.24.6, installed build dependencies and Python 3. Run from the bridge directory for `APEX_INTEGRATION=1 go test -race -count=1 ./...` on Linux. Gradle 8.11.1, AGP 8.9.2, SDK/build tools 35/35.0.0. Run `gradle clean testDebugUnitTest lintDebug assembleRelease --offline --no-build-cache --rerun-tasks` in android with dependencies provisioned. For the B0 red cases alone use `gradle testDebugUnitTest --tests dev.apexrelay.MotionFaultTest`. The B0 checkpoint deliberately fails these assertions on the original production sources. No production changes belong in B0.

The trace runner compiles production Java equations and runs a test-only Go overlay. Original evidence supplies 1,488 settled rows, 14 step observations and 36 mixer bytes. B0 adds 14,928 rows from the same Drive equations for both landscape sides, both filter constants and twelve traces. The 170°/0° gyro-enabled case is the primary reference. Small corrections, a 7° manual centre, changing grip, reversals, dead zone, wrap crossings, both directions to 1080°, and seeded stationary disturbance are represented. Interruption rows record the historical mathematical state when no sample is applied. They are not a command to transmit it. B1 separately tests actual output inhibition and recovery. The traces are synthetic and do not model the Xperia sensor or motor transfer function.

The recovery sensitivity sweep uses independent zero-mean Gaussian errors in degrees at 100 Hz, 1,000 deterministic trials per setting. It counts runs of three observations within 2% of lock at zero dead zone. Errors are scenario parameters, not measurements. At 1° and 0.08° sigma, only 443/1000 succeeded in one second. Do not widen normal dead zones. Keep auto-recovery conditional and offer deliberate level restart if a stable neutral cannot be verified. No automatic 120 ms grip or warning switch is justified by this sweep.

The 1,200 shift-mask traces freeze existing prepared-state behaviour with two through five taps, all ten sampling phases, five intervals, alternating and same-direction shifts, and brake or throttle held. This is a drift check, including the known R5 merge, not a B4 pass criterion. Future B3/B4 must measure recognition to send, send to bridge and bridge to device separately, including long holds, simultaneous Dashboard shifts, overload and cancellation. Preserve AR1 and first-press timing. A lost UDP transition cannot be guaranteed.

## Owner-supplied physical reference, version 0.4.0 only

Sony Xperia 1 V, Android 15, Windows 11 Enterprise, vJoy 2.1.9, Assetto Corsa, USB, Full Screen, gyro enabled, 170° lock, 0° dead zone and gain 100%. The owner reports smooth steering, fine correction with gyro, good downshifts with a slow-shifting manual car, working USB recovery and distinct kerb and bump vibration. The actual selected force source was not recorded. AC shared memory and the vJoy constant-force callback are distinct paths. Success with AC does not certify the callback ABI. Keep 2.1.9. Verify its exact SDK, DLL layout and stop semantics before any B6/B7 correction. The available 2.2.2.0 header alone does not suffice.

## Generation contract

1. Only the Android main thread mutates Drive, sensor state, gestures and lifecycle. One registration identity per drive. A drive begins inhibited until usable motion, or immediately for touch-only steering. Transport state is orthogonal.
2. A frame must belong to the current generation, focused foreground drive and unexpired UI heartbeat. Motion mode also requires a valid projection younger than 180 ms. Gyro prediction cannot outlive its absolute gravity reference. Refresh only the evidence an event actually supplies. A stationary hold needs no movement. Sensor time uses Android elapsed realtime. Clock domains must never be subtracted directly.
3. Invalidate first. Zero the entire command. Drop pending touch pulses, clear ownership and suppress old contacts through release. A late producer or redraw cannot re-open a retired generation. Freeze calibration and branch on loss. Require trustworthy new evidence and released contacts. Ambiguous multi-turn recovery needs a deliberate level restart. A continuously measured turn survives a transport-only fault.
4. B5 later adds a separate session gate. Enter neutral on a new session, require an authenticated echo of a fresh neutral in that session, all contacts up and valid steering. A PC reply only proves communication progress. B3 independently requires a completed neutral write before nonzero output in a new generation. Receive time excludes upstream and kernel queues. A blocked driver call cannot be interrupted by a software timer. No new owner may race it.
5. Transport rearming, deliberate Disconnect persistence, PC intake and driver changes are outside B1. The existing replug test stays unchanged until B5, when D2 requires a documented change in expected behaviour. B3 and B4 must pass a combined gate. No new crypto, version, dependency or signing key.

## B1 checks

The Android unit suite now includes MotionFaultTest, MotionRecoveryTest and OutputTest. Two FlowTest fixtures supply advancing Android time and a valid face-up startup measurement. All original assertions are retained. The simulated clock is independent of JVM nanoTime. Expiry tests pass explicit socket read times, while the local socket exercise below uses real time.

Run from the project root on Linux with both loopback addresses available and port 40193 free. Run separately from the Go integration suite.

```sh
src=android/app/src/main/java/dev/apexrelay
dest=$(mktemp -d)
javac -d "$dest" "$src/Link.java" "$src/UsbTether.java" "$src/UsbPairing.java" tests/baseline/ExpiryLoop.java
java -cp "$dest" dev.apexrelay.ExpiryLoop
```

ExpiryLoop checks authenticated 40-byte input on a real Java Link against a local test peer while feedback is live. One deadline stays fixed while the other advances. Each run requires nonzero input followed by twelve neutral frames. Exact packet counts and timings are scheduler-dependent. This test does not exercise vJoy. Use Go integration for Java to Go, manual and simulated USB sessions. B5 transport rearming is still pending.

After motion expiry, release the controls and return to the existing calibrated centre. The first recovered snapshot is neutral. The recovery-only limits are provisional. Above 180° lock, at or beyond 175° of accumulated angle or stored centre, or following a display-side change during measured driving, use Back, hold level and select Start Playing. This also provides a deliberate way out if noise prevents rearming. No new steering dead zone is applied.
