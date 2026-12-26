#!/usr/bin/env bash
# Run on VPS; no installation, device operation or publication.
set -euo pipefail
TASK_REPO=$(cd "$(dirname "$0")/../.." && pwd)
cd "$TASK_REPO"
if test -n "$(git status --porcelain)"; then echo 'Refusing validation of dirty source'; exit 1; fi
TASK_COMMIT=$(git rev-parse HEAD)
TASK_OUTPUT=$(mktemp -d "${TMPDIR:-/tmp}/amara-validation-${TASK_COMMIT:0:12}.XXXXXX")
export ANDROID_HOME=${ANDROID_HOME:-/usr/lib/android-sdk}
export ANDROID_SDK_ROOT=$ANDROID_HOME
export PATH=/opt/flutter/bin:$PATH
printf 'Validation output: %s\n' "$TASK_OUTPUT"
java -version > "$TASK_OUTPUT/java.txt" 2>&1
php --version > "$TASK_OUTPUT/php.txt"
# Pure offline learning evidence checks; no model/device/promotion authority.
python3 -m unittest discover -s scripts/learning -p 'test_*.py' -v > "$TASK_OUTPUT/learning-offline-tests.log" 2>&1
# Staged coordinator tests use only the tracked minimal app and in-memory DB.
# This never deploys the controller or executes a production migration.
/var/www/cards.sanaa.ug/vendor/bin/phpunit -c backend/publication/phpunit.xml --log-junit "$TASK_OUTPUT/backend.xml" > "$TASK_OUTPUT/backend.log" 2>&1
/var/www/cards.sanaa.ug/vendor/bin/phpunit -c backend/learning/phpunit.xml --log-junit "$TASK_OUTPUT/learning-backend.xml" > "$TASK_OUTPUT/learning-backend.log" 2>&1
(cd /var/www/cards.sanaa.ug && vendor/bin/phpunit --do-not-cache-result --log-junit "$TASK_OUTPUT/promote-backend.xml" "$TASK_REPO/backend/promote/tests") > "$TASK_OUTPUT/promote-backend.log" 2>&1
flutter --version --machine > "$TASK_OUTPUT/flutter.json" 2>&1
(cd flutter_ui && flutter pub get --offline && flutter analyze --no-pub && flutter test --no-pub --machine) > "$TASK_OUTPUT/flutter-tests.jsonl" 2> "$TASK_OUTPUT/flutter-tests.stderr"
# Both variants must actually execute. Known test defects may make Gradle return 1.
set +e
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug --continue --no-daemon --no-build-cache --rerun-tasks --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process -PamaraTestForks=2 > "$TASK_OUTPUT/android.log" 2>&1
TASK_GRADLE_EXIT=$?
set -e
printf '%s\n' "$TASK_GRADLE_EXIT" > "$TASK_OUTPUT/gradle.exit"
rg -q '^> Task :app:testDebugUnitTest' "$TASK_OUTPUT/android.log"
rg -q '^> Task :app:testReleaseUnitTest' "$TASK_OUTPUT/android.log"
python3 scripts/release/summarize_android.py > "$TASK_OUTPUT/android-summary.json"
# A compile/build failure must not be hidden by stale XML.
if rg -q 'FAILED' "$TASK_OUTPUT/android.log"; then
  if rg '^> Task .* FAILED' "$TASK_OUTPUT/android.log" | rg -v '^> Task :app:test(Debug|Release)UnitTest FAILED$'; then exit 1; fi
fi
rg -q '^> Task :app:assembleDebug' "$TASK_OUTPUT/android.log"
bash mission/amara-complete-employee/scripts/check_side_effect_boundary.sh > "$TASK_OUTPUT/boundary.log"
bash mission/amara-complete-employee/scripts/check_evidence_redaction.sh > "$TASK_OUTPUT/redaction.log"
bash mission/amara-complete-employee/scripts/check_evidence_redaction.sh negative-fixture > "$TASK_OUTPUT/redaction-negative.log"
g++ -std=c++17 -O1 -g -fsanitize=address,undefined -fno-omit-frame-pointer -I app/src/main/cpp app/src/test/amara-native186-test.cpp app/src/main/cpp/argb_yuv420.cpp -o "$TASK_OUTPUT/native-test"
ASAN_OPTIONS=detect_leaks=1 UBSAN_OPTIONS=halt_on_error=1 "$TASK_OUTPUT/native-test" > "$TASK_OUTPUT/native.log"
python3 scripts/release/artifact_manifest.py app/build/outputs/apk/debug/app-debug.apk > "$TASK_OUTPUT/artifact.json"
APKSIGNER=$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -1)
"$APKSIGNER" verify --print-certs app/build/outputs/apk/debug/app-debug.apk > "$TASK_OUTPUT/certificate.txt"
cp app/build/outputs/apk/debug/app-debug.apk "$TASK_OUTPUT/candidate.apk"
echo "Validation complete for $TASK_COMMIT. No installation authorized. Artifacts: $TASK_OUTPUT"
