#!/usr/bin/env bash
# Custom gradlew using locally installed Gradle 8.13
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
exec /opt/gradle-8.13/bin/gradle "$@"
