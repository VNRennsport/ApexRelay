#!/usr/bin/env bash
# Run from a clone containing b0-verified and b1-checkpoint. Use an empty results directory.
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(realpath -m "${1:?supply a new results directory}")
mkdir "$out"
d=$(mktemp -d)
for pair in 'b0-verified ref' 'b1-checkpoint b1'; do
  read -r tag name <<< "$pair"
  target="$out/$name"
  mkdir "$target"
  python3 tests/haptics/prepare.py "$tag" "$d/$name"
  (cd "$d/$name/android"
   gradle --offline --no-build-cache testDebugUnitTest --tests dev.apexrelay.ReplayTest >"$target/gradle.log" 2>&1
   cp app/build/effects/*.csv app/build/test-results/testDebugUnitTest/*ReplayTest.xml "$target")
  mkdir "$d/$name-work"
  git archive "$tag" android | tar x -C "$d/$name-work"
  cp tests/haptics/WorkloadTest.java "$d/$name-work/android/app/src/test/java/dev/apexrelay"
  (cd "$d/$name-work/android"
   gradle --offline --no-build-cache testDebugUnitTest --tests dev.apexrelay.WorkloadTest >"$target/workload.log" 2>&1
   cp app/build/workload.csv app/build/test-results/testDebugUnitTest/*WorkloadTest.xml "$target")
done
python3 tests/haptics/wire.py "$out" > "$out/wire.log" 2>&1
python3 tests/haptics/cost.py "$out"
python3 tests/haptics/analyse.py "$out"
echo "Temporary work trees remain under $d"
