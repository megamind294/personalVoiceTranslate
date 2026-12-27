# Personal Voice Translate

An offline, ARM64 Polish ↔ English interpreter for Android 9 and newer. This is a debug build for supervised device trials. Physical Redmi Note 8 Pro validation is outstanding.

## Install on the phone

1. Copy the APK and **one unopened ZIP** to Downloads via USB. Start with PVT-tiny.zip. PVT-base.zip replaces it with a larger recognition model. Both include translation and Piper voices. Allow 1 GB free including the transfer files.
2. Open the APK in Files. Android may ask to allow this installation source. Return that permission to its previous value afterward. A different debug signing key requires uninstalling the previous build first, which removes private data. Export any wanted history first.
3. Launch Personal Voice Translate. Tap **Import model bundle**, choose the ZIP and wait for Ready. Allow at least 320 MB free before import. Import checks every file against the APK's allowlist and SHA-256 manifest. The previous installation remains usable after a failed verification. Setup → Delete models removes installed weights. Remove downloaded ZIPs separately.
4. Switch on airplane mode and disable Wi-Fi. Leave both voices set to Piper. With both participants' consent, tap Start microphone and grant microphone access and notifications. Keep the notification enabled. Wait for **Mic on / Listening** before speaking.
5. Say “Good morning, where is the nearest train station?” Wait until playback finishes before answering “Dzień dobry, gdzie jest najbliższa stacja kolejowa?”. Use Skip voice to interrupt output. Pause releases the recorder. Stop drains pending recognition to text. Scroll down for Replay after stopping.
6. If MIUI suspends a session, allow unrestricted battery use for this app in its battery settings. Keep the app visible and avoid direct sun while charging. Pin app uses Android screen pinning when available. It does not configure device ownership. Reopen and start explicitly after a reboot, force-stop or crash.

### Controls and limitations

- Auto detects one dominant language per clip. Setup → Spoken language forces the source for short or ambiguous turns. Listen fixes the target. Tabletop rotates Polish. Long uses a three-second default delay. Manual requires starting the session first, then holding while speaking. Silent suppresses automatic voice. Headphones requests a connected media output for Piper. Verify the route with non-sensitive text first. Bluetooth input and fallback after unplugging depend on Android.
- This is turn-taking audio. Capture runs during recognition, translation and neural synthesis. Frames during actual playback and the following 450 ms are excluded. Android system voice selection also gates its synthesis period. No simultaneous speaker separation or reference-based echo subtraction. Avoid speaking over output.
- Piper is built in. Optional Android voices are filtered by installed and offline flags. They run in a separate system engine. Only use a trusted engine, and verify it in airplane mode. Keep Piper selected for the independent pipeline.
- History is off by default. Up to 100 recent turns stay in RAM and up to 500 can be saved in app-private preferences. Export is plaintext JSON or diagnostics text via the Android file picker. Choose local storage. Deleting history does not remove exports. No audio files are saved in ordinary use. Most controls reset after process exit.
- Recognition and translation can be wrong, especially on mixed language, names, figures, slang and noise. A warning is a heuristic, not a probability of correctness. Verify critical statements with the speakers.

## Build from Git

Install JDK 17, Git, Bash, curl, shasum and Android SDK with platform 35, build-tools 34.0.0, NDK 27.2.12479018 and CMake 3.22.1. Set ANDROID_HOME and put platform-tools on PATH. Use a Git checkout so the submodule revisions are available.

```sh
git clone https://github.com/megamind294/personalVoiceTranslate.git
cd personalVoiceTranslate
bash scripts/dependencies.sh
./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
python3 scripts/models.py tiny
python3 scripts/models.py base
```

Open the root in Android Studio after running dependencies.sh. APK output is app/build/outputs/apk/debug/app-debug.apk. Local and CI builds use development signatures. Use a private, persistent signing key and Android Studio's signed APK wizard for an owner-signed build. Review the [third-party obligations](NOTICE.md) before distribution. No release key is supplied.

The desktop builder resumes interrupted downloads via curl and verifies pinned artifact hashes in models.sha256. It repackages ready-to-run INT8 Argos and Piper files without training or reconverting weights. Run only the chosen profile command. The app has no INTERNET permission and imports locally. Upgrades require a matching bundle and APK manifest.

## Troubleshooting

| Symptom | Action |
|---|---|
| Import fails | Use the PVT ZIP unchanged, check available space and regenerate from the same commit. Remove a bad cached file from .tools before retrying. |
| No microphone | Check microphone privacy controls, recording and notification permissions, then close other recorders. After permanent focus loss, stop and restart in the foreground. |
| No sound | Check media volume, selected output, mode and model installation. Try Piper and disconnect Bluetooth. |
| Long delay | Use Tiny, quiet surroundings and shorter phrases. Check Stats for queue pressure and thermal status. Single-thread recognition reduces concurrency but can increase latency. |
| Echo or clipped replies | Reduce volume, use headphones, wait for the mic indicator and increase Pause. |
| Repeated errors | Export Stats, record Android and MIUI versions and reproduction steps. Avoid sending conversation exports or audio. |

See [architecture and alternatives](ARCHITECTURE.md) and [measured results and device protocol](VALIDATION.md).
