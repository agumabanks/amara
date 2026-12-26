#!/usr/bin/env bash
# Preview by default. Keep APKs, mappings, reports, test results and Flutter setup.
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
[[ "$(git rev-parse --show-toplevel)" == "$PWD" ]] || exit 1

case "${1:-}" in
    '') apply=false ;;
    --apply) apply=true ;;
    *) echo "Usage: bash scripts/clean-workspace.sh [--apply]" >&2; exit 2 ;;
esac
[[ $# -le 1 ]] || exit 2

paths=(
    .gradle .kotlin/sessions app/.cxx
    app/build/{generated,intermediates,kotlin,kotlinToolingMetadata,tmp}
    flutter_ui/.android/Flutter/{build,.cxx}
    flutter_ui/.android/plugins_build_output
    flutter_ui/.dart_tool/flutter_build
    flutter_ui/build
)
targets=()
for path in "${paths[@]}"; do
    [[ -d "$path" ]] || continue
    visible=$(git ls-files --cached --others --exclude-standard -- "$path/")
    if [[ -n "$visible" || "$(realpath -- "$path")" != "$PWD/$path" ]] ||
        ! git check-ignore -q -- "$path/"; then
        echo "Skipping linked directory or non-ignored content in $path" >&2
        continue
    fi
    targets+=("$path")
done

if (( ${#targets[@]} == 0 )); then
    echo "No build caches to clean."
    exit 0
fi
du -sh -- "${targets[@]}"
# git clean can widen a nested path to the ignored parent, including APKs.
if [[ "$apply" == true ]]; then
    rm -rf --one-file-system -- "${targets[@]}"
else
    echo "Preview only. Run with --apply to delete these cache directories."
fi
