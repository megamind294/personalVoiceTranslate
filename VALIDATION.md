# Verification report and Redmi acceptance procedure

## Executed locally

- ARM64 debug APK assembled with Gradle 8.10.2, AGP 8.7.3, NDK r27c and JDK 17. APK Signature Scheme v2 verified with apksigner. The packaged permissions have no INTERNET entry. Lint completed with 0 errors and 10 warnings, including version suggestions, launcher metadata and intentional ARM64-only targeting.
- Six JVM tests passed. They exercise pre-roll, silence, brief hesitation, adjustable pause endpoints, five minutes of continuous frame accounting and 3,600 alternating synthetic turns over two hours of accelerated samples. These tests bypass model quality and wall-clock thermal effects.
- Android 12 API 31 ARM64 emulator, 3 GB guest memory, airplane mode enabled and checked. Both profiles passed OfflineTest independently. Each test imported the ZIP, rejected a non-ZIP, loaded and unloaded the models twice, fed synthetic audio in 20 ms frames through Silero and the segmenter, required one clip, checked automatic language, checked a translated station keyword and absence of stray SentencePiece markers, generated Piper samples above an amplitude and duration threshold, and checked a zero PCM buffer. The zero buffer exits before Whisper. No real conversations or private recordings were used.
- Launched the Compose app and checked the foreground notification, mic-on state, stats and stopping on the emulator. One Base listening snapshot reported 374 MiB app PSS. AEC, NS and AGC were unavailable there. This is not a peak-memory test. The emulator had audio output disabled, so listening quality was not evaluated.

### Android emulator timings in milliseconds

Each input is the train station question in README. ASR includes language scoring. TTS includes switching Piper models. These are elapsed times from instrumentation with two ASR threads and one run per row. The UI normally allows three ASR threads. Queue delay, VAD, silence timeout, disk import and AudioTrack playback are excluded.

| Profile | Spoken | Repeat | ASR | Translation | Synthesis | Sum |
|---|---|---:|---:|---:|---:|---:|
| Tiny | EN | 1 | 1049 | 117 | 1227 | 2393 |
| Tiny | PL | 1 | 1030 | 134 | 1263 | 2427 |
| Tiny | EN | 2 | 1014 | 136 | 1144 | 2294 |
| Tiny | PL | 2 | 1020 | 107 | 1413 | 2540 |
| Base | EN | 1 | 2424 | 93 | 1077 | 3594 |
| Base | PL | 1 | 2509 | 192 | 1341 | 4042 |
| Base | EN | 2 | 2401 | 95 | 1154 | 3650 |
| Base | PL | 2 | 2463 | 167 | 1459 | 4089 |

The same C++ recognizer and translator also ran on the ARM64 Mac. In one run Tiny took 692/63 ms for EN recognition/translation and 737/66 ms for PL. Base took 1769/73 and 1942/79 ms. Both recognized the words in both samples correctly ignoring punctuation. Tiny turned the Polish question into a statement in punctuation. Both directions preserved the station request. Two synthetic sentences cannot establish representative WER, translation quality, emotional fidelity or accent robustness. The 1–3 second end-to-end target remains unverified.

### Repeat on a disposable emulator

Use the build instructions in README and a Mac with the Zosia and Samantha system voices. Set ANDROID_SERIAL to the test emulator from adb devices. The test replaces private models and stages synthetic files. Do not run against a valued installation.

```sh
bash scripts/fixtures.sh
adb shell cmd connectivity airplane-mode enable
adb shell settings get global airplane_mode_on
bash scripts/device.sh
BUNDLE=PVT-base.zip bash scripts/device.sh
adb logcat -d -s PvtTiming
```

## Physical device gate — outstanding

Keep results separate for each MIUI version and profile. Get explicit consent. Use a written reference script without private data. Record only counts and timing in reports.

1. Note model, Android/MIUI, storage, charge, case, charger and room temperature. Install Tiny. Disable network and Wi-Fi, reboot and reopen. Check both voices, microphone light, notification, pause, stop and replay. Check broken ZIP rejection, missing models, reinstall and replacement by Base.
2. With two native reviewers, prepare at least 50 distinct numbered sentences per language. Include short replies, fast and slow accents, code-switches, hesitation, names, slang, dates, amounts, negation, travel, work and relationships. Randomize direction. Repeat in quiet and with moderate background noise. Tally direction errors, omissions, duplication and fabricated silent turns. Calculate WER as substitutions plus deletions plus insertions divided by reference word count after applying the same case and punctuation rules to both texts. Have reviewers independently score meaning, tone and pronunciation on a 1–5 scale and flag critical misunderstandings.
3. Speak numbered clauses with 0.3, 0.7, 1.5, 3 and 5 second gaps, then a five-minute monologue. Compare Auto, Long, Manual and Silent. Verify first and last words, ordering, bounded queue and explicit overload warnings. Apply processing pressure with Base and eco mode.
4. Test tabletop, wired output, Bluetooth disconnect/reconnect, speaker playback at several volumes, rapid replies and deliberate overlap. Check for self-triggering over 100 turns. Expect overlap loss during the documented gate. Count it separately. Test calls, alarms, audio focus, rotation, screen lock, backgrounding, microphone revocation, low battery, low storage and process termination. Confirm there is no covert restart and that unsaved data stays local.
5. Run one hour alternating turns and a separate two-hour session. Sample Stats and battery every five minutes and export diagnostics before stopping or restarting. The export includes only the last 500 timing rows. Compare cold and warm P50/P95 latency, CPU-time deltas divided by wall time, queue, PSS and thermal state. Use an external stopwatch for end of human speech to first audible output. Stop if MIUI issues a temperature warning. Count crashes, restarts and lost/duplicated numbers. Repeat for Base and compare offline Android voices against Piper.
6. Confirm history defaults off, explicit saving, search, replay, individual deletion, clear-all and local export. Delete test exports. Report results separately from emulator data. Do not promote the build until device reliability, accuracy, routing, privacy and endurance have been reviewed.
