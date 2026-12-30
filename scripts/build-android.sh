#!/usr/bin/env bash
# Build the Free Claude Code Android debug APK with Android SDK 36.
# Works on Linux, macOS, and Windows (Git Bash / MSYS2).
# Downloads the matching JDK 17, Android command line tools, and Gradle
# when they are missing.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOOLCHAIN="${FCC_TOOLCHAIN_DIR:-$HOME/.cache/fcc-android}"
SDK_ROOT="$TOOLCHAIN/sdk"
JDK_DIR="$TOOLCHAIN/jdk"

UNAME_S="$(uname -s)"
UNAME_M="$(uname -m)"

case "$UNAME_S" in
  Linux*) PLATFORM="linux" ;;
  Darwin*) PLATFORM="mac" ;;
  MINGW*|MSYS*|CYGWIN*) PLATFORM="windows" ;;
  *)
    echo "[fcc-android] Unsupported OS: $UNAME_S" >&2
    exit 1
    ;;
esac

case "$UNAME_M" in
  x86_64|amd64|AMD64) ARCH="x64" ;;
  arm64|aarch64|ARM64) ARCH="aarch64" ;;
  *)
    echo "[fcc-android] Unsupported CPU: $UNAME_M" >&2
    exit 1
    ;;
esac

# Temurin has no JDK 17 for Windows on ARM. Use the x64 JDK there; Windows
# runs it under emulation. The Android command line tools are x64 too.
JDK_ARCH="$ARCH"
if [ "$PLATFORM" = "windows" ] && [ "$ARCH" = "aarch64" ]; then
  JDK_ARCH="x64"
fi

CMDLINE_ZIP_URL="https://dl.google.com/android/repository/commandlinetools-${PLATFORM}-13114758_latest.zip"
JDK_URL="https://api.adoptium.net/v3/binary/latest/17/ga/${PLATFORM}/${JDK_ARCH}/jdk/hotspot/normal/eclipse"

if [ "$PLATFORM" = "windows" ]; then
  to_native() { cygpath -w "$1"; }
  EXE_SUFFIX=".exe"
  BAT_SUFFIX=".bat"
else
  to_native() { printf '%s\n' "$1"; }
  EXE_SUFFIX=""
  BAT_SUFFIX=""
fi

# Extract a zip file into a directory. Uses unzip, tar, python3, or PowerShell.
extract_zip() {
  local archive="$1" dest="$2"
  mkdir -p "$dest"
  if command -v unzip >/dev/null 2>&1; then
    unzip -q -o "$archive" -d "$dest"
  elif tar -tf "$archive" >/dev/null 2>&1; then
    tar -xf "$archive" -C "$dest"
  elif command -v python3 >/dev/null 2>&1; then
    python3 -m zipfile -e "$archive" "$dest"
  elif command -v powershell.exe >/dev/null 2>&1; then
    powershell.exe -NoProfile -Command \
      "Expand-Archive -LiteralPath '$(cygpath -w "$archive")' -DestinationPath '$(cygpath -w "$dest")' -Force"
  else
    echo "[fcc-android] Need unzip, tar, python3, or PowerShell to extract $archive" >&2
    exit 1
  fi
}

echo "[fcc-android] Host: $PLATFORM/$ARCH"
mkdir -p "$TOOLCHAIN"

if [ -z "${JAVA_HOME:-}" ]; then
  if [ ! -f "$JDK_DIR/bin/javac$EXE_SUFFIX" ]; then
    echo "[fcc-android] Downloading Temurin JDK 17 for $PLATFORM/$JDK_ARCH ..."
    rm -rf "$TOOLCHAIN/jdk-extract" "$JDK_DIR"
    if [ "$PLATFORM" = "windows" ]; then
      curl -fsSL -o "$TOOLCHAIN/jdk.zip" "$JDK_URL"
      extract_zip "$TOOLCHAIN/jdk.zip" "$TOOLCHAIN/jdk-extract"
      rm -f "$TOOLCHAIN/jdk.zip"
    else
      curl -fsSL -o "$TOOLCHAIN/jdk.tar.gz" "$JDK_URL"
      mkdir -p "$TOOLCHAIN/jdk-extract"
      tar -xzf "$TOOLCHAIN/jdk.tar.gz" -C "$TOOLCHAIN/jdk-extract"
      rm -f "$TOOLCHAIN/jdk.tar.gz"
    fi
    JDK_INNER="$(find "$TOOLCHAIN/jdk-extract" -mindepth 1 -maxdepth 1 -type d | head -n 1)"
    if [ -z "$JDK_INNER" ]; then
      echo "[fcc-android] JDK archive did not contain a directory." >&2
      exit 1
    fi
    mv "$JDK_INNER" "$JDK_DIR"
    rm -rf "$TOOLCHAIN/jdk-extract"
  fi
  export JAVA_HOME="$(to_native "$JDK_DIR")"
fi
export PATH="$JDK_DIR/bin:$PATH"

SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager$BAT_SUFFIX"
if [ ! -f "$SDKMANAGER" ]; then
  echo "[fcc-android] Downloading Android command line tools for $PLATFORM ..."
  curl -fsSL -o "$TOOLCHAIN/cmdline-tools.zip" "$CMDLINE_ZIP_URL"
  rm -rf "$SDK_ROOT/cmdline-tools"
  mkdir -p "$SDK_ROOT/cmdline-tools"
  extract_zip "$TOOLCHAIN/cmdline-tools.zip" "$SDK_ROOT/cmdline-tools"
  mv "$SDK_ROOT/cmdline-tools/cmdline-tools" "$SDK_ROOT/cmdline-tools/latest"
  rm -f "$TOOLCHAIN/cmdline-tools.zip"
fi

SDK_ROOT_ARG="$(to_native "$SDK_ROOT")"
export ANDROID_HOME="$SDK_ROOT_ARG"
export ANDROID_SDK_ROOT="$SDK_ROOT_ARG"

GRADLE_BIN="${GRADLE_BIN:-}"
if [ -z "$GRADLE_BIN" ]; then
  if [ -f "$TOOLCHAIN/gradle-8.14.9/bin/gradle$BAT_SUFFIX" ]; then
    GRADLE_BIN="$TOOLCHAIN/gradle-8.14.9/bin/gradle$BAT_SUFFIX"
  elif command -v gradle >/dev/null 2>&1; then
    GRADLE_BIN="$(command -v gradle)"
  else
    echo "[fcc-android] Downloading Gradle 8.14.9 ..."
    curl -fsSL -o "$TOOLCHAIN/gradle.zip" "https://services.gradle.org/distributions/gradle-8.14.9-bin.zip"
    extract_zip "$TOOLCHAIN/gradle.zip" "$TOOLCHAIN"
    rm -f "$TOOLCHAIN/gradle.zip"
    GRADLE_BIN="$TOOLCHAIN/gradle-8.14.9/bin/gradle$BAT_SUFFIX"
  fi
fi

echo "[fcc-android] Accepting Android SDK licenses ..."
yes | "$SDKMANAGER" --sdk_root="$SDK_ROOT_ARG" --licenses >/dev/null 2>&1 || true

if [ ! -d "$SDK_ROOT/platforms/android-36" ] || [ ! -d "$SDK_ROOT/build-tools/36.0.0" ]; then
  echo "[fcc-android] Installing platform 36 and build tools 36.0.0 ..."
  "$SDKMANAGER" --sdk_root="$SDK_ROOT_ARG" "platforms;android-36" "build-tools;36.0.0" "platform-tools"
fi

cd "$ROOT"
echo "[fcc-android] Building debug APK ..."
"$GRADLE_BIN" :app:assembleDebug

APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
test -s "$APK"
echo
echo "APK: $APK"
