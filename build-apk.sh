#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"

if ! command -v java >/dev/null && [[ -z "${JAVA_HOME:-}" ]]; then
    echo "Install JDK 17 and set JAVA_HOME or put java on PATH." >&2
    exit 1
fi

if [[ -z "${ANDROID_HOME:-}" && -z "${ANDROID_SDK_ROOT:-}" && ! -f local.properties ]]; then
    for sdk_dir in "$HOME/Android/Sdk" "$HOME/Library/Android/sdk"; do
        if [[ -d "$sdk_dir" ]]; then
            export ANDROID_HOME="$sdk_dir"
            break
        fi
    done
    if [[ -z "${ANDROID_HOME:-}" ]]; then
        echo "Install Android SDK Platform 35 and Build Tools 34.0.0, then set ANDROID_HOME." >&2
        exit 1
    fi
fi

./gradlew --no-daemon assembleDebug lintDebug
apk=app/build/outputs/apk/debug/ham-contest-quicklog-debug.apk
test -s "$apk"
printf '\nAPK: %s/%s\n' "$PWD" "$apk"
