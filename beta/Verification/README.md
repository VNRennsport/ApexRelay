# Reproducing B2.1

Use Linux with Bash and a private scratch directory. Run these commands from the extracted package root. The first two check stored evidence. Cloning and rebuilding are separate operations. No signing credentials are included.

```bash
sha256sum -c --quiet SHA256SUMS.txt
python3 Verification/verify.py
git clone -b b21-release-safety Source/ApexRelay-B2.1.bundle ApexRelay
git -C ApexRelay fsck --full
git -C ApexRelay worktree add --detach ../restore b2-checkpoint
git -C restore apply --index ../Source/production.patch ../Source/verification.patch
test "$(git -C restore write-tree)" = "$(git -C ApexRelay rev-parse 'b21-checkpoint^{tree}')"
```

The development run used JDK 21.0.13, Gradle 8.11.1, AGP 8.9.2, Android SDK 35, build tools 35.0.0, Robolectric 4.14.1, Python 3, Go 1.24.6 and a C compiler for race testing. Make the tools and SDK available on PATH and set ANDROID_HOME. Populate dependency caches before offline Gradle, including Robolectric native test runtimes. Leave UDP 40193 free. Run the timed suites sequentially. The APK from a new build is unsigned. Use the delivered signed APK for installation.

```bash
mkdir -p check/wire
(cd ApexRelay/android && gradle --offline --no-daemon --no-build-cache --rerun-tasks clean testDebugUnitTest lintDebug assembleRelease --continue)
(cd ApexRelay && python3 tests/baseline/check.py ../check/matrix)
(cd ApexRelay && javac -d ../check/wire android/app/src/main/java/dev/apexrelay/{Link,UsbTether,UsbPairing}.java tests/baseline/ExpiryLoop.java && java -cp ../check/wire dev.apexrelay.ExpiryLoop)
(
 set -e
 cd ApexRelay/bridge
 test -z "$(gofmt -l *.go packaging/*.go)"
 go mod verify
 go vet ./...
 GOOS=windows GOARCH=amd64 go vet ./...
 APEX_INTEGRATION=1 go test -race -count=1 -v ./...
 GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -buildvcs=false -trimpath -ldflags='-H=windowsgui -s -w' -o ../../check/bridge.exe .
 sha256sum ../../check/bridge.exe
)
apksigner verify --verbose --print-certs ApexRelay-B2.1-Checkpoint.apk
zipalign -c -p 4 ApexRelay-B2.1-Checkpoint.apk
bash Verification/replay.sh ApexRelay
```

## Audit controls and adverse evidence

- Run `bash Verification/independent.sh ApexRelay` to compare original fixtures on disposable copies. The script displays evidence including expected failures. Read the XML, not just the exit status. B2 fails four safety assertions. B2.1 contradicts six old assertions that require the former failures. The original wire probe checks packet validity and prints throttle counts. The normal candidate suite also asserts neutral and no reappearance. The candidate rerun of the untouched BoundaryTest is stored separately to isolate these intentional contradictions.
- Review/Original holds byte-identical reviewer fixtures. Review/Reviewer-results holds selected supplied records. Review/input-sha256.txt identifies all three inputs. Evidence/independent holds fresh runs from Git tags. Evidence/red was run at 4291c84 with exactly B2 production. The focused, expanded and clock subdirectories document successive test runs. clock/historical-V1 contains historical diagnostics. The purpose of the inherited 225 ms stall inside the independent probe is to force expiry. The corrected production test suite uses an explicit expired offer.
- To repeat the optional legacy and startup tests, copy only LegacyTouchTest.java and StartupObservationTest.java from Verification into a fresh candidate copy under android/app/src/test/java/dev/apexrelay. Run the same clean Gradle test task with `--tests '*LegacyTouchTest' --tests '*StartupObservationTest'`. The supplemental API 26 and 32 Robolectric test images are identified in Evidence/legacy/sdk.txt. The startup trace records the cutoff and checks a safe armed zero. It does not require or claim a fix for IR-03.
- Evidence/probes contains direct JVM observations. Compile Review/Original/GravityOrder.java alongside each revision's GravityFilter.java. Compile Verification/ReuseProbe.java alongside Drive.java and SwipeControls.java. Run each as dev.apexrelay followed by a dot and its class name. The duplicate-begin assertion fails on B2 and passes on B2.1. Compile OutputRace.java and SendWindow.java with the three Link-related sources shown above. Run in separate JVMs on the B2 checkout, including SendWindow once without arguments and once with `expiry`. These are observations about a copied input. They cannot certify a change to packet handoff.
- Evidence/full and clean-rebuild contain clean test logs, JUnit and lint. Evidence/comparisons.txt covers image, warning, prior-test and source checks. Evidence/matrix contains the golden traces, real authenticated socket expiry and Go tests. Evidence/haptics holds the B1 oracle and five generated groups. The replay helper instruments only a disposable copy. See tests/haptics/README.md in the clone. Fixed schedules and requested Android API calls cannot establish physical vibration.
- Verification/replay.sh uses the archived command oracle. The original reviewer generator is retained for provenance. Use left_right.py through replay.sh to run its contact variants. No diagnostic code is packaged in the testing APK. Evidence/signature.txt uses Checkpoint.apk as its temporary filename.
