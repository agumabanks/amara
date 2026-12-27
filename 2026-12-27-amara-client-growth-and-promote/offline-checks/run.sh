#!/bin/bash
set -eu
: "${APP_CLASSES:?Provide path to build 554 app/build/tmp/kotlin-classes/debug}"
cache="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
kotlin=$(find "$cache/org.jetbrains.kotlin/kotlin-stdlib/2.1.0" -name kotlin-stdlib-2.1.0.jar -print -quit)
json=$(find "$cache/org.json/json/20180813" -name json-20180813.jar -print -quit)
cp="$APP_CLASSES:$kotlin:$json:${ANDROID_HOME:-/usr/lib/android-sdk}/platforms/android-36/android.jar"
src=$(dirname "$0")
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac -proc:none -cp "$cp" -d "$out" "$src/PromoteProbe.java" "$src/RevenueStore.java"
java -cp "$out:$cp" PromoteProbe
