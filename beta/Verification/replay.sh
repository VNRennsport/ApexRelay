#!/usr/bin/env bash
# Run with the path to a clone of the enclosed bundle.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
cd "${1:?path to B2.1 clone}"
d=$(mktemp -d)
python3 tests/haptics/prepare.py b21-checkpoint "$d/probe"
python3 "$here/extra.py" "$d/probe"
python3 "$here/left_right.py" "$d/probe"
cd "$d/probe/android"
gradle --offline --no-daemon --rerun-tasks --no-build-cache clean testDebugUnitTest --tests '*ReplayTest'
for group in effects Full Dash Left Right; do
  for name in trials frames packets api; do
    file="app/build/$group/$name.csv"
    cmp "$file" "$here/../Evidence/haptics/B1/$name.csv"
    sha256sum "$file"
  done
done
echo "Results at $d/probe/android/app/build"
