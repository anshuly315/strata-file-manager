#!/usr/bin/env bash
# Builds liberrno-lib.so and libusb-lib.so for 16 KB pages. See README.md beside this file.
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"
ndk="$(ls -d "$sdk"/ndk/* | sort -V | tail -1)"
bin="$(ls -d "$ndk"/toolchains/llvm/prebuilt/*/bin | head -1)"
out=../../app/src/main/jniLibs
for pair in arm64-v8a:aarch64-linux-android x86_64:x86_64-linux-android; do
  abi=${pair%%:*}; triple=${pair##*:}
  mkdir -p "$out/$abi"
  for lib in errno:errno.c: usb:usb.c:-llog; do
    IFS=: read -r name src link <<<"$lib"
    # Built for Android 8 (API 26) and later; Strata itself needs Android 11. No build id or paths, so the same source gives the same file.
    "$bin/clang" --target="${triple}26" -shared -fPIC -O2 -g0 -ffile-prefix-map="$PWD"=. \
      -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 -Wl,--build-id=none -Wl,-soname,"lib$name-lib.so" \
      -o "$out/$abi/lib$name-lib.so" "$src" $link
    "$bin/llvm-strip" --strip-unneeded "$out/$abi/lib$name-lib.so"
  done
done
ls -la "$out"/*/
