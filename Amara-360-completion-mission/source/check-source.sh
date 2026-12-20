#!/usr/bin/env bash
# Run in a local canonical checkout containing build 544. Use a disposable index.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
base=5633292a00a0900fd50bd5af0cb960302ebb47f2
head=670d16bc643bdad866c706aba8bc378d246166d9
git cat-file -e "$base^{commit}"
git bundle verify "$here/mission.bundle"
test "$(git bundle list-heads "$here/mission.bundle" HEAD)" = "$head HEAD"
scratch=$(mktemp -d)
trap 'rm -f "$scratch/index" "$scratch/index.lock"; rmdir "$scratch"' EXIT
export GIT_INDEX_FILE="$scratch/index"
git read-tree "$base"
git apply --cached --whitespace=error-all "$here/544-to-547.patch"
test "$(git write-tree)" = 1f325c59b22ad0be1e8b927d8e50b794b08d8f00
git apply --cached --whitespace=error-all "$here/547-to-548.patch"
test "$(git write-tree)" = 3d6b938c037a627870fc7f325693405556528411
git apply --cached --whitespace=error-all "$here/548-to-549.patch"
test "$(git write-tree)" = 677f3b586b2aabbc9a93732be51a9c66762cc9cb
git apply --cached --whitespace=error-all "$here/549-to-550.patch"
test "$(git write-tree)" = 5c022834c9bb7b70ad85c78e6b55f3dec5c33c73
echo "All four release trees reproduced."
