#!/bin/bash
set -eu
mkdir -p .tools
if ! test -f .tools/voice.aar; then
  curl -fL --retry 4 https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.14/sherpa-onnx-1.12.14.aar -o .tools/voice.aar
fi
echo '5a629a899888cb2760e245d9d5340858b15591aee7fa13644cf57199ff2829b9  .tools/voice.aar' | shasum -a 256 -c -
git submodule update --init --depth 1
git -C native/ct submodule update --init --depth 1 third_party/{cpu_features,spdlog,ruy,thrust}
git -C native/ct/third_party/ruy submodule update --init --depth 1 third_party/cpuinfo
mkdir -p .tools/vad
if ! test -f .tools/vad/silero.onnx; then
  curl -fL --retry 4 https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx -o .tools/vad/silero.onnx
fi
echo '2623a2953f6ff3d2c1e61740c6cdb7168133479b267dfef114a4a3cc5bdd788f  .tools/vad/silero.onnx' | shasum -a 256 -c -
