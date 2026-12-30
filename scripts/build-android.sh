#!/usr/bin/env bash
# Build the Free Claude Code Android debug APK with Android SDK 36.
# Downloads a private JDK 17, Gradle 8.14.9, and Android command line tools when they are missing.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOOLCHAIN="${FCC_TOOLCHAIN_DIR:-$HOME/.cache/fcc-android}"
SDK_ROOT="$TOOLCHAIN/sdk"
JDK_DIR="$TOOLCHAIN/jdk"
CMDLINE_ZIP_URL="https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip"
JDK_URL="https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse"

mkdir -p "$TOOLCHAIN"

if [ -z "${JAVA_HOME:-}" ]; then
  if [ ! -x "$JDK_DIR/bin/javac" ]; then
    echo "[fcc-android] Downloading Temurin JDK 17 ..."
    curl -fsSL -o "$TOOLCHAIN/jdk.tar.gz" "$JDK_URL"
    mkdir -p "$JDK_DIR"
    tar -xzf "$TOOLCHAIN/jdk.tar.gz" -C "$JDK_DIR" --strip-components=1
  fi
  export JAVA_HOME="$JDK_DIR"
fi
export PATH="$JAVA_HOME/bin:$PATH"

SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
if [ ! -x "$SDKMANAGER" ]; then
  echo "[fcc-android] Downloading Android command line tools ..."
  curl -fsSL -o "$TOOLCHAIN/cmdline-tools.zip" "$CMDLINE_ZIP_URL"
  mkdir -p "$SDK_ROOT/cmdline-tools"
  unzip -q -o "$TOOLCHAIN/cmdline-tools.zip" -d "$SDK_ROOT/cmdline-tools"
  rm -rf "$SDK_ROOT/cmdline-tools/latest"
  mv "$SDK_ROOT/cmdline-tools/cmdline-tools" "$SDK_ROOT/cmdline-tools/latest"
fi

export ANDROID_HOME="$SDK_ROOT"
export ANDROID_SDK_ROOT="$SDK_ROOT"

GRADLE_BIN="${GRADLE_BIN:-}"
if [ -z "$GRADLE_BIN" ]; then
  if [ -x "$TOOLCHAIN/gradle-8.14.9/bin/gradle" ]; then
    GRADLE_BIN="$TOOLCHAIN/gradle-8.14.9/bin/gradle"
  elif command -v gradle >/dev/null 2>&1; then
    GRADLE_BIN="$(command -v gradle)"
  else
    echo "[fcc-android] Downloading Gradle 8.14.9 ..."
    curl -fsSL -o "$TOOLCHAIN/gradle.zip" "https://services.gradle.org/distributions/gradle-8.14.9-bin.zip"
    unzip -q -o "$TOOLCHAIN/gradle.zip" -d "$TOOLCHAIN"
    GRADLE_BIN="$TOOLCHAIN/gradle-8.14.9/bin/gradle"
  fi
fi

echo "[fcc-android] Accepting Android SDK licenses ..."
yes | "$SDKMANAGER" --sdk_root="$SDK_ROOT" --licenses >/dev/null 2>&1 || true

if [ ! -d "$SDK_ROOT/platforms/android-36" ] || [ ! -d "$SDK_ROOT/build-tools/36.0.0" ]; then
  echo "[fcc-android] Installing platform 36 and build tools 36.0.0 ..."
  "$SDKMANAGER" --sdk_root="$SDK_ROOT" "platforms;android-36" "build-tools;36.0.0" "platform-tools"
fi

cd "$ROOT"
echo "[fcc-android] Building debug APK ..."
"$GRADLE_BIN" :app:assembleDebug

APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
test -s "$APK"
echo
echo "APK: $APK"
