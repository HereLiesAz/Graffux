#!/usr/bin/env bash
# Builds and runs the host-side (no GPU, no Android) native tests under core/nativebridge/src/test/cpp.
# Needs g++ and the GLES3 headers (Debian/Ubuntu: apt-get install libgles-dev). GL calls are stubbed
# by the tests themselves. Also syntax-checks heatmap_helper.c.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
cpp="$root/core/nativebridge/src/main/cpp"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
stub="$out/stub/android"
mkdir -p "$stub"
cat > "$stub/log.h" <<'H'
#pragma once
#define ANDROID_LOG_ERROR 6
#define ANDROID_LOG_INFO 4
inline int __android_log_print(int, const char*, const char*, ...) { return 0; }
H
gcc -fsyntax-only -Wall -Werror "$cpp/heatmap/heatmap_helper.c"
g++ -std=c++20 -O0 -g -Wall -Dprivate=public -I"$out/stub" -I"$cpp" -I"$root/core/nativebridge/libs/glm" \
  "$root/core/nativebridge/src/test/cpp/ImageWarperHostTest.cpp" "$cpp/ImageWarper.cpp" -o "$out/imagewarper_test"
"$out/imagewarper_test"
