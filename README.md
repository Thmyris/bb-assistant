# BarkBark Assistant

![BarkBark Assistant](docs/logo.png)

An Android app for shopping lists and to-do lists. Sign in with Google to sync them across your
devices; without signing in it works as a list on the phone only. Dark, the BarkBark way.

- Kotlin, Jetpack Compose (Material 3), Room for the phone's database.
- Firebase Auth (Google sign-in through Android's Credential Manager) and Cloud Firestore for sync.
- Min Android 8.0 (API 26), compiled against Android 17 (37.2).

## BarkBark suite

The suite's standard (`C:\work\barkbark suite assets`) is written for desktop apps; this app takes
it over the way BarkBark Shopping List's design (`C:\work\android apps\bb-shopping-list\DESIGN.md`)
does:

| | |
|---|---|
| Name | **BarkBark Assistant** (launcher label: "Assistant", since launchers cut longer names) |
| Short name | `BBAssistant`; the release file is `BBAssistant.apk` |
| Package | `com.barkbark.assistant` |
| Version | `versionName` in `app/build.gradle.kts`, `major.minor`; shown as `v0.1` on the account sheet. `versionCode` is worked out from it (`1.2` → 1002), since Android only installs an update with a higher one |
| Release notes | `CHANGELOG.md` |
| Repository | GitHub `Thmyris/bb-assistant`; its releases are what the app updates from |
| Updates | the suite's offer (`update/UpdateManager.kt`): a look 5 s after the app opens and then at most once a day, "Check for updates" on the account sheet, **Update now** / **Later** / **Skip this version**, "Check for updates automatically". Update now downloads `BBAssistant.apk` from the release and hands it to Android's installer, which asks first. The phone asks GitHub without signing in, so it sees the releases of a public repository only |
| Icon | `tools/make_icon.py` draws it with the suite's `paw_badge.py` and `apps/make_app_icon.py`: orange tile `#E8710A`, a white ticked checkbox cut around the paw badge. Android's adaptive icon puts the tile in the background layer and the badged glyph in the foreground, small enough that no launcher mask clips the badge. Rerun it after changing the glyph or colour. |
| Look | dark, from the badge's greys (`#1A1A1A` background, `#262626` rows, `#606060` lines, `#D8D8D8` text), the tile's orange as the one accent; the paw badge left of the title |
| Data | the app's private storage |

## Build the APK and make a release

```powershell
.\release\make_release.ps1
```

This writes `release\out\BBAssistant.apk` (about 3 MB): the release build, shrunk by R8, signed with
this PC's debug key (so the one SHA-1 below covers Google sign-in for both builds). Then it asks
before publishing the APK as GitHub release `v<version>`, with the version's `CHANGELOG.md` section
as the notes. `-NoPublish` only builds.

To make a release: raise `versionName` with its `CHANGELOG.md` section, commit and push, run the
script. It refuses to publish without `app\google-services.json` (that build would have no sync),
when the release exists, or when the commit isn't on GitHub yet.

Every update must be signed with the same key as the installed app, or Android refuses it. Build
releases on this PC, or copy `%USERPROFILE%\.android\debug.keystore` to the other one.

## Run it on Windows (emulator)

The Android SDK is in `%USERPROFILE%\Android\Sdk` (set in `local.properties`, which is not in git)
and there is an emulator named
`Android17_Pixel` (Pixel 8, Android 17 with Google Play). From the project folder:

```powershell
.\tools\emulator.ps1 -Build
```

This builds the app, starts the emulator if it isn't running (the first boot takes about a minute),
installs the app and opens it. Leave out `-Build` to reinstall the last build.

Double-click shortcuts in the project folder: `Try on emulator.bat` (the command above),
`Lists on PC.bat` (`tools\pc.ps1`), `Restart website.bat` (`tools\pc.ps1 -Restart`) and
`Copy APK.bat` (puts `release\out\BBAssistant.apk` on the clipboard).

To try Google sign-in in the emulator, the emulator needs a Google account: tap
"Sign in with Google" in the app and it offers to add one, or add it in the emulator's
Settings (search for "accounts").

## Install on a phone

Copy `release\out\BBAssistant.apk` to the phone and open it (allow installing from that app when
Android asks), or with USB debugging on:

```powershell
& "$env:USERPROFILE\Android\Sdk\platform-tools\adb.exe" -d install -r release\out\BBAssistant.apk
```

## Set up cloud sync (once, about 5 minutes)

Sync needs your own Firebase project. The free Spark plan is enough. Until
`app\google-services.json` exists, the app builds without sync and says so on the account sheet.

1. Open <https://console.firebase.google.com> → **Create a project**. Google Analytics is not needed.
2. **Authentication** → Get started → Sign-in method → **Google** → Enable → pick your support
   email → Save.
3. **Firestore Database** → Create database → pick a location near you (e.g. `eur3`) →
   **Start in production mode**. Then the **Rules** tab: replace the rules with the contents of
   [`firestore.rules`](firestore.rules) → Publish. (Each user can only read and write their own
   lists.)
4. Project settings (gear icon) → Your apps → **Add app → Android**:
   - Package name: `com.barkbark.assistant`
   - Debug signing certificate SHA-1 (this PC's debug key):
     `84:51:4C:1C:0C:BE:50:F4:13:A8:2C:E5:A6:7E:37:04:27:6D:F7:C2`
5. Download **google-services.json** and put it at `app\google-services.json`.
   Download it *after* step 2: enabling Google sign-in adds the web client ID the app needs.
   The file is in `.gitignore`.
6. Rebuild and run: `.\tools\emulator.ps1 -Build`.

Google sign-in only works for APKs signed with a key whose SHA-1 is registered in step 4. If you
build on another PC, add that PC's debug SHA-1 too. Print it with:

```powershell
& "$env:JAVA_HOME\bin\keytool.exe" -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android
```

## How sync works

- The phone's Room database is what the screen shows, so the app opens at once and works offline.
- Every list and item has `updatedAt`, a `deleted` flag (so deletes reach other devices) and a
  `dirty` flag (changed here, not yet in the cloud).
- Signed in, the app listens to `users/{uid}/lists` and `users/{uid}/items` in Firestore. For each
  incoming change the newer `updatedAt` wins (`sync/Merge.kt`). An edit always gets a later time than
  the version it edited, so a phone with a slow clock can't lose its own edits.
- Dirty rows upload once the first cloud snapshot is merged, so a phone that was offline for a while
  can't overwrite newer changes made elsewhere. A row is marked clean when the server confirms it.
- Pulling a screen down syncs now: it fetches everything from the server, merges it the same way,
  and waits until the server has this phone's changes (`CloudSync.syncNow`).
- Signing in the first time uploads what's already on the phone. Signing out keeps the lists on the
  phone.

## Voice input (home PC)

Speech is turned into items on the home PC, by BarkBark Jarvis's speech server (whisper-key), never
on the phone and never by a cloud service. If the PC can't be reached, voice input just doesn't work.

- The phone reaches the PC over Tailscale: `tailscale serve` on the PC publishes the server at
  `https://<pc>.<tailnet>.ts.net`. Tailscale must be on on the phone too.
- In the app: account sheet → **Voice input (home PC)** → on, type the PC's address, then **Test**.
- The mic works like a messenger's voice notes: hold to record, slide left to throw it away, slide
  up to lock it (then the bin or Send). The mic is excluded from Android's back swipe at the right
  edge, so sliding left from it can't go Back.
- It records 16 kHz mono audio (up to 60 s, then sends by itself). Sending posts it as WAV to
  `POST /v1/items` with an `X-List-Kind: shopping|todo` header. The reply is
  `{"text": "...", "items": [...]}`. `GET /v1/health` answers `{"ok", "ready", "version"}`.
  The code is in `voice/VoiceClient.kt` and `ui/Voice.kt`.
- A "These items?" dialog shows what was heard and adds it after 3 s, unless you touch the dialog
  to fix or drop items first.

## Tests

```powershell
.\gradlew.bat testDebugUnitTest
```

Unit tests cover the merge rules and the cloud document format, and the update lookup and download
against a stand-in for GitHub on 127.0.0.1 (`app/src/test`).

To try the whole update in the emulator, serve a fake release API on the PC (port 8765, with a newer
`BBAssistant.apk` built from a higher `versionName`), then open a debug build pointed at it:

```powershell
& "$env:USERPROFILE\Android\Sdk\platform-tools\adb.exe" -e reverse tcp:8765 tcp:8765
```

```powershell
& "$env:USERPROFILE\Android\Sdk\platform-tools\adb.exe" -e shell am start -n com.barkbark.assistant/.ui.MainActivity --es update_api http://127.0.0.1:8765
```

Only debug builds take `update_api` (and allow plain HTTP to 127.0.0.1); an empty value points them
back at GitHub.
