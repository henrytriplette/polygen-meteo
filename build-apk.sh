#!/usr/bin/env sh
set -eu
if ! command -v gradle >/dev/null 2>&1; then
  echo "Gradle non trovato. Apri il progetto in Android Studio, oppure installa Gradle e configura Android SDK Platform 35." >&2
  exit 2
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -z "${ANDROID_SDK_ROOT:-}" ]; then
  echo "ANDROID_HOME/ANDROID_SDK_ROOT non configurato. Installa Android SDK Platform 35 e configura la variabile." >&2
  exit 2
fi
gradle --no-daemon assembleDebug
printf '\nAPK generato in: app/build/outputs/apk/debug/app-debug.apk\n'
