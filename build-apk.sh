#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT"

# Detect Android SDK from common Linux locations or environment variables.
if [[ -z "${ANDROID_HOME:-}" && -n "${ANDROID_SDK_ROOT:-}" ]]; then
  export ANDROID_HOME="$ANDROID_SDK_ROOT"
fi
if [[ -z "${ANDROID_HOME:-}" ]]; then
  for candidate in "$HOME/Android/Sdk" "$HOME/Android/sdk" "$HOME/AndroidSDK"; do
    if [[ -d "$candidate" ]]; then
      export ANDROID_HOME="$candidate"
      break
    fi
  done
fi
if [[ -z "${ANDROID_HOME:-}" || ! -d "$ANDROID_HOME" ]]; then
  echo "ERROR: Android SDK not found. Install Android Studio/SDK, then set ANDROID_HOME." >&2
  echo 'Example: export ANDROID_HOME="$HOME/Android/Sdk"' >&2
  exit 1
fi
export ANDROID_SDK_ROOT="$ANDROID_HOME"

# Use JDK 17. Android Gradle Plugin 8.13 requires Java 17 or newer.
if ! command -v java >/dev/null 2>&1; then
  echo "ERROR: Java not found. Install JDK 17 and set JAVA_HOME." >&2
  exit 1
fi
JAVA_VERSION="$(java -version 2>&1 | awk -F '"' '/version/ {print $2; exit}')"
JAVA_MAJOR="${JAVA_VERSION%%.*}"
if [[ "$JAVA_MAJOR" == "1" ]]; then JAVA_MAJOR="$(echo "$JAVA_VERSION" | cut -d. -f2)"; fi
if [[ -z "$JAVA_MAJOR" || "$JAVA_MAJOR" -lt 17 ]]; then
  echo "ERROR: JDK 17 or newer is required. Detected Java: ${JAVA_VERSION:-unknown}" >&2
  exit 1
fi

if ! command -v gradle >/dev/null 2>&1; then
  echo "ERROR: Gradle is not installed. Install Gradle 8.13, then rerun this script." >&2
  echo 'You can also open this folder in Android Studio and use its Gradle sync/build tools.' >&2
  exit 1
fi

# Generate a project-local wrapper if this source archive does not include one.
if [[ ! -x "$ROOT/gradlew" ]]; then
  gradle wrapper --gradle-version 8.13 --distribution-type bin
fi

# Create local.properties for Android Studio/Gradle SDK discovery.
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$ROOT/local.properties"
chmod +x "$ROOT/gradlew"

./gradlew --no-daemon assembleDebug
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
if [[ ! -f "$APK" ]]; then
  echo "ERROR: Build finished but APK was not found: $APK" >&2
  exit 1
fi
cp -f "$APK" "$ROOT/StepRestore9282-debug.apk"
echo
echo "SUCCESS: APK created at: $ROOT/StepRestore9282-debug.apk"
