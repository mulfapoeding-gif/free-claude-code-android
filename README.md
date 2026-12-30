# Free Claude Code Android

An Android chat client for a [Free Claude Code (FCC)](https://github.com/Alishahryar1/free-claude-code)
server. It talks to the FCC proxy with the Anthropic Messages API and shows
streamed replies on your phone.

- Built with **Android SDK 36** (`compileSdk 36`, `targetSdk 36`), `minSdk 26`.
- Plain Java and Android framework views. No AndroidX or third-party libraries.
- Package: `com.mulfapoeding.fcc`.

## What you need

1. A computer that runs the FCC server (`fcc-server`) and has at least one
   provider configured. FCC listens on port `8082`.
2. A phone or emulator connected to the same network, or a reachable FCC URL.
3. If the phone is not the same computer as FCC, allow other devices in FCC:
   set **Server Host** to `0.0.0.0` and, if you want auth, enable **Require API
   Authentication** and set a token. See FCC's "Allow Other Devices" section.

## Build the APK

Run the build agent script. It works on Linux, macOS, and Windows (Git Bash or
MSYS2). It downloads the matching JDK 17, Android command line tools, Gradle
8.14.9, and Android SDK platform 36 when needed, then builds the debug APK:

```bash
bash scripts/build-android.sh
```

On Windows you can also run it from PowerShell or CMD:

```powershell
"C:\Program Files\Git\bin\bash.exe" scripts/build-android.sh
```

The APK is written to:

```
app/build/outputs/apk/debug/app-debug.apk
```

Install it on a device with "install unknown apps" enabled:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or copy the APK to the phone and open it.

> This repository holds the Android client and its coding-agent build
> instructions. The FCC server itself lives in
> [Alishahryar1/free-claude-code](https://github.com/Alishahryar1/free-claude-code).

## Use the app

1. Open the app and tap **Settings**.
2. Set **Server URL**. For an Android emulator, use `http://10.0.2.2:8082`. On a
   real phone, use the LAN address of the FCC computer, for example
   `http://192.168.1.20:8082`.
3. If FCC requires auth, enter the **API token**.
4. Tap **Models** to load model ids from the server and pick one. You can also
   type a model id such as `nvidia_nim/nvidia/nemotron-3.5-super-vl-120b-a12b`.
5. Tap **Save settings**, type a message, and tap **Send**.

Replies stream into the chat. The app sends `POST /v1/messages` with
`stream: true` and reads the Anthropic SSE events.

## Coding agent

See [AGENTS.md](AGENTS.md) for the build-agent instructions, protocol summary,
and definition of done.

## License

AGPL-3.0-only, like the upstream Free Claude Code project. See the upstream
repository for the LICENSE file. Not affiliated with or endorsed by Anthropic.
Claude and Claude Code are trademarks of Anthropic.
