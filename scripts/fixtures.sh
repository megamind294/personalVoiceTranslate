#!/bin/bash
# Synthetic macOS test inputs only, never included in the APK.
set -eu
mkdir -p .tools
say -v Zosia -o .tools/pl.wav --data-format=LEI16@16000 'Dzień dobry, gdzie jest najbliższa stacja kolejowa?'
say -v Samantha -o .tools/en.wav --data-format=LEI16@16000 'Good morning, where is the nearest train station?'
python3 - <<'PY'
import wave
for code in ['en','pl']:
    with wave.open('.tools/'+code+'.wav') as f, open('.tools/'+code+'.pcm','wb') as out:
        assert (f.getframerate(),f.getsampwidth(),f.getnchannels())==(16000,2,1)
        out.write(f.readframes(f.getnframes()))
PY
