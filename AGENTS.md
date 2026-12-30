# Coding Agent Instructions: Free Claude Code Android APK (SDK 36)

You are the build agent for this repository. Your job is to build an installable
debug APK of the Free Claude Code Android client with **Android SDK 36**.

## Goal

- Package: `com.mulfapoeding.fcc` (app label: `Free Claude Code`)
- `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`
- Output file: `app/build/outputs/apk/debug/app-debug.apk`
- Language: Java 17, plain Android framework (no AndroidX, no third-party libraries)

## Fast path (one command)

Run the helper script. It downloads a private JDK 17, Gradle 8.14.9, and Android
SDK command line tools into `$HOME/.cache/fcc-android` when they are missing,
installs platform 36, and builds the APK:

```bash
bash scripts/build-android.sh
```

On success the last line prints the APK path. Check that the file exists and is
not empty:

```bash
ls -l app/build/outputs/apk/debug/app-debug.apk
```

## Manual build (if the script fails)

1. Install JDK 17 and set `JAVA_HOME`.
2. Install Android SDK command line tools and set `ANDROID_HOME`.
3. Accept licenses and install SDK 36 packages:
   ```bash
   yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses
   "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" \
     "platforms;android-36" "build-tools;36.0.0" "platform-tools"
   ```
4. Install Gradle 8.13 or newer (8.14.9 is tested) and build:
   ```bash
   gradle :app:assembleDebug
   ```

Android Gradle Plugin is 8.13.2. A JDK 17 or newer is required.

## Required SDK check

After a build, confirm the APK targets SDK 36. The Android build tools ship
`aapt2`:

```bash
"$ANDROID_HOME/build-tools/36.0.0/aapt2" dump badging \
  app/build/outputs/apk/debug/app-debug.apk | grep -E "package:|sdkVersion|targetSdkVersion"
```

Expected output includes `targetSdkVersion:'36'`.

## What the app does

The app is a chat client for a running Free Claude Code (FCC) server.

- Settings (stored in `SharedPreferences` named `fcc_prefs`):
  - `server_url`: FCC base URL. Default `http://10.0.2.2:8082` (Android emulator
    host loopback). On a phone, use the LAN address of the computer that runs
    `fcc-server`, for example `http://192.168.1.20:8082`.
  - `api_token`: optional FCC proxy auth token. Sent as `x-api-key` and as
    `Authorization: Bearer <token>` when not empty.
  - `model`: FCC model id, for example `nvidia_nim/nvidia/nemotron-3.5-super-vl-120b-a12b`.
    The **Models** button loads ids from `GET /v1/models?view=messages`.
- Chat: `POST /v1/messages` with `stream: true`. The client reads Anthropic SSE
  events and appends `content_block_delta` text to the reply. It also accepts a
  non-streaming JSON reply.
- Cleartext HTTP is enabled in the manifest so the app can reach a local FCC
  server.

## Repository layout

```
app/                         Android app module (Java, plain framework views)
  build.gradle.kts           compileSdk 36 / targetSdk 36 / minSdk 26
  src/main/AndroidManifest.xml
  src/main/java/com/mulfapoeding/fcc/MainActivity.java
  src/main/java/com/mulfapoeding/fcc/FccClient.java
  src/main/java/com/mulfapoeding/fcc/ChatMessage.java
  src/main/res/layout/activity_main.xml
  src/main/res/values/*.xml
scripts/build-android.sh     Toolchain bootstrap + debug APK build
```

## Rules

- Keep `applicationId`, `namespace`, `compileSdk = 36`, and `targetSdk = 36`
  unless the user asks to change them.
- Do not add third-party dependencies for small changes. The app builds with
  the Android framework only.
- Do not commit a keystore, token, or `local.properties`.
- Do not change the FCC wire protocol. It is the Anthropic Messages API:
  `x-api-key` / `Authorization: Bearer`, `anthropic-version: 2023-06-01`,
  body `{model, max_tokens, stream, messages:[{role, content}]}`.
- If a build fails, read the Gradle error, fix the cause, and run the same
  command again. Do not hide errors or skip checks.

## Definition of done

- `bash scripts/build-android.sh` exits with code 0.
- `app/build/outputs/apk/debug/app-debug.apk` exists.
- `aapt2 dump badging` shows `targetSdkVersion:'36'`.
- Report the APK path. Say clearly if the app was not run on a device or emulator.
