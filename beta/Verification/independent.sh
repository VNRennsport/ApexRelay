#!/usr/bin/env bash
# Copy only fixtures into temporary trees. Never edit the clone.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "${1:?clone}" && pwd)
root=$(mktemp -d)
echo "Scratch data: $root"
for ref in b1-checkpoint b2-checkpoint b21-checkpoint; do
  d="$root/$ref"
  mkdir -p "$d"
  git -C "$repo" archive "$ref" android | tar x -C "$d"
  t="$d/android/app/src/test/java/dev/apexrelay"
  cp "$here/../Review/Original/"{ReleaseSafetyTest,WireReleaseTest,BoundaryTest,VisualStateTest}.java "$t"
  args=(--tests '*ReleaseSafetyTest' --tests '*WireReleaseTest' --tests '*VisualStateTest')
  if [ "$ref" != b1-checkpoint ];then args+=(--tests '*BoundaryTest');fi
  rc=0
  (cd "$d/android" && gradle --offline --no-daemon --no-build-cache --rerun-tasks clean testDebugUnitTest "${args[@]}") > "$d/run.log" 2>&1 || rc=$?
  echo "$ref exit $rc"
  grep -hE 'UP offset|<testsuite |wireGas=' "$d/android/app/build/test-results/testDebugUnitTest/"*.xml
done
echo 'Inspect XML. B2 should fail 4 safety expectations. B2.1 should contradict 6 old adverse characterisations only.'
