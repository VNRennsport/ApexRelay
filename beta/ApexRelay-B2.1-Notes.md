# Apex Relay B2.1 • Android touch safety

**Candidate 34f8b8a** is ready for independent verification and owner testing. B2 at **606cb56** is the unchanged rollback point. Its 24/24 owner checks remain valid for normal driving. Technical acceptance reopened for AR-01. The incidence of this constructed sequence on the Xperia is unknown. B0 stays accepted. B1 retains its normal-operation acceptance with the AR-04 qualification. No B3 or later work is included.

## Release gate

Astra exercised an earlier release after a batched MOVE. Claude's successful normal ownership cases did not cover that ordering. I ran the supplied fixtures on the actual Git trees. For the early case, delivery was later but the lift timestamp was 1 ms behind the last movement. The brake stayed held while throttle lifted, then the brake lifted. Motion and frames continued for one second.

| Independent local run | Original safety cases, APIs 34/35 | Gas at one second, early lift | Full throttle in authenticated packets 12–41, API 35 |
|---|---:|---:|---:|
| B1 bf351b5 | 12/12 | Zero per safety assertions | 0/30 |
| B2 606cb56 | 8/12 | 65,535 in both layouts | 30/30 |
| B2.1 34f8b8a | 12/12 | 0 in both layouts | 0/30 |

Equal and later releases passed on all three trees. On B2 a single earlier final lift also left throttle held at 600 ms. The strengthened B2.1 UDP test verified the peer's packet authentication, session and sequence, an initial full throttle, then zero pedals and buttons from packet 2 through 41 for both −1 ms and +1 ms. It asserts a prompt transition and rejects reappearance from the first neutral packet onward. It allows a bounded handoff window because a previously copied sample is a separate issue. These are real local UDP tests with a simulated Android UI. They do not measure vJoy application or a physical USB path.

## Findings and decisions

| Finding | Result and action |
|---|---|
| AR-01 | Confirmed B2 regression. MotionSource rejected lifts at the MOVE watermark. It now checks the active registration, stream, active ID and contact start. A matching early lift retires only, leaving the watermark unchanged. Neither surface consumes its coordinates, creates taps or confirms actions. POINTER_UP preserves surviving owners. A matching final UP retires all remaining touch owners. During inhibition only the contact barrier changes. Stale DOWN and MOVE stay rejected. |
| AR-02 | Reproduced. A departing cancelled finger could win steering during classification. Full Screen excludes it from historical and current motion, then releases it without tapping. Survivor steering in the probe went from 0 to +0.6. Existing owners and pedals remain independent. |
| AR-03 / IR-01 | Both reviewers' order dependence reproduced. With reversed indices the same sample gave −0.4 instead of +0.6. Full Screen visits chronological samples in order, breaking a simultaneous tie by begin sequence using preallocated storage. An idle older finger cannot defeat an earlier qualifying movement. Losing fingers remain pedal eligible. |
| IR-02 | The direct duplicate-begin probe returned 0 instead of −0.4 on B2. SwipeControls now drops the obsolete wheel reference before reuse. A duplicate live POINTER_DOWN is ignored. Conventional platform reachability is unproven. |
| AR-07 / IR-04 • V1 | Supported clock mechanism. The supplied 225 ms stall left the host deadline 45.7–45.8 ms overdue at Android age 31 ms. The original two uninstrumented failures cannot be attributed retrospectively. Tests now service a frame before timed samples and compress the warning image after recovery. Deliberately expired offers still fail closed, including after three good samples. No timeout was changed. |
| AR-08 • V3 | Reproduced a state-dependent screenshot. The fixture sets the mock age before each capture and verifies live or expired state on both sides of the draw. Fresh and 220 ms images match their respective B2 controls. |
| IR-05 | Added batched and equal-time contacts, release permutations, reused IDs, stale stream and focus tests, inhibited release, controls held through other lifts, no navigation, no false shifts, and continued heartbeat, frame and sensor activity. Supplemental API 26/32 early lift and whole-stream cancel checks passed. Per-pointer FLAG_CANCELED requires API 33+. |
| AR-04 | Confirmed B1 raw-fusion regression. With gyro first and acceleration 1, 2, 5 or 9 ms older, the stationary probe accepted 100/100 accelerometer readings on 0.4.0 and 0/100 on B1 and B2. B2 reproduced MISSING at startup and ALIGN after loss. The preferred game rotation vector bypasses this path. See proposal below. |
| AR-05 | A paused handoff let one previously sampled nonzero packet escape after invalidation or expiry. The next was neutral. Retain for B3/B5 coordinated verification. Recheck generation and freshness immediately before handoff. Software cannot retract an OS-queued datagram. |
| AR-06 | Confirmed. A 90 ms tap survived to 360 ms without a draw, and a +86 ms event could restore the bit after a +95 ms draw. Defer to B4 for generation-bound monotonic send deadlines with immediate first response. |
| IR-03 | Touch startup arms before initialising UI time. At simulated uptime 605 ms the cutoff was 606 ms, armed and neutral. This supports immediate rearming. Defer to B5 or an approved micro-fix. |

**AR-04 proposal, separate approval required.** Keep per-stream ordering and distinguish last accepted absolute acceleration, actual gyro prediction time and monotonic integration horizon. Test bounded alignment of a fresh delayed absolute anchor to that horizon using only supported gyro intervals. Never rewind, integrate twice, invent freshness or simply drop the guards. Where alignment is unreliable, require a fresh usable anchor. Compare both delivery orders, equal times, lag sweeps, stationary noise, rapid turns, dropouts and recovery. Require real raw-sensor hardware before broader compatibility acceptance. Keep preferred vector and accelerometer-only baselines separate.

## Verification record

- Production edits are confined to MotionSource, FullScreen, Dashboard and SwipeControls. Test-first commit 4291c84 retained exactly B2 production and failed 14 of 23 targeted assertions. All 23 passed after correction. The extended suite added 24 tests including 192 paired lift combinations. The original reviewer BoundaryTest intentionally expects three former adverse outcomes on two APIs. Its six contradictions on B2.1 are archived separately. The corrected suite asserts the intended outcomes. The original wire probe only prints counts.
- Clean Android runs retained all 125 prior tests within 175 passing cases. Lint reported the same 13 warnings and zero errors. All 32 images matched same-state controls. The 15 Go tests passed with race detection and integration enabled. Formatting, module verification, Linux and Windows vet passed. The Windows rebuild matched the original executable byte for byte. Separate real socket expiry runs each verified 12 neutral packets with live feedback.
- Byte matches against B2 and the supplied audit baselines cover 1,488 settled and 14,928 dynamic steering readings, 14 steps, 18 noise cases, 1,200 gestures and 36 mixer outputs. No protected golden data changed. The only intentional output differences concern abnormal touch sequences and the separately labelled expired screenshot.
- Five controlled replay variants each matched all four reference CSVs across 42 trials including variable-power and fixed-power requests. Each produced 18,840 frames, 18,824 apply calls, 4,205 emissions and 388 cancellations. No scheduler, motion gate, gain mapping, vibration, bridge or protocol changes. **F7 stays open** for the owner-reported physical difference without an established B1 cause. B2 felt no worse than B1 in owner testing. **F8 stays deferred** as the shared 22 ms minimum-spacing limitation. Simulated command parity cannot establish motor feel.
- A whole-stream CANCEL still releases everything even if Android supplies a different down time. Two same-stream events with an indistinguishable ID and timestamp carry no unique historical contact token. Earlier starts and foreign streams are rejected. No claim is made for arbitrary fabricated event identities or every Android device.

## Focused owner check

1. With the game paused, install ApexRelay-B2.1-Checkpoint.apk over B2. Keep the unchanged 0.4.0 Windows bridge. Both APKs retain dev.apexrelay, version 0.4.0 code 4 and the same signer. Distinguish them by filename and SHA-256. Avoid uninstalling or clearing data. Use Rollback/ApexRelay-B2-Checkpoint.apk to restore B2 in place.
2. On Xperia 1 V with Android 15, Windows 11 Enterprise and vJoy 2.1.9, verify USB pairing and retained Full Screen, gyro, 170° lock, zero dead zone and **100%** gain. The supported range stays 0–150%.
3. Watch bridge axes before driving. Hold both pedals, move quickly, lift throttle first, then brake. Reverse the order. Repeat on Dashboard and in Touch mode. The lifted axis must clear immediately, the other must stay responsive and both must remain zero for at least one second after release. Check for unintended shifts.
4. In Full Screen Touch, try near-simultaneous opposing drags, reverse finger order and hold a pedal while releasing steering. Check no takeover. Replace a finger quickly. Confirm an ordinary deliberate tap still shifts.
5. On Dashboard, press then slide off Settings, Pairing and Recenter. None should commit. Check normal deliberate releases. Interrupt focus and release controls while inhibited. Verify neutral recovery, a fresh gesture and USB reconnection with controls released.
6. Only after neutral checks pass, try a short Assetto Corsa run with fine corrections, downshifts under braking, a kerb and a bump. Compare against B2. Stop on stuck axes or unwanted actions. Record layout, mode, lift order and bridge readings. Exact timestamp injection belongs to the host suite.

See Verification/README.md for reproduction, Evidence for executed runs, Review for supplied fixtures and selected reviewer records, and Source for the bundle and split patches. B3–B4 remain on hold pending independent verification and explicit owner acceptance.
