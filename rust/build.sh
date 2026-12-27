#!/bin/sh
# Bangun libsdcore.so (JNI) dan libsdd.so (helper ADB/root).
set -e
cd "$(dirname "$0")"
OUT=../app/src/main/jniLibs
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 --platform 26 -o "$OUT" build --release
cp target/aarch64-linux-android/release/sdd "$OUT/arm64-v8a/libsdd.so"
cp target/armv7-linux-androideabi/release/sdd "$OUT/armeabi-v7a/libsdd.so"
cp target/x86_64-linux-android/release/sdd "$OUT/x86_64/libsdd.so"
echo "Selesai: $OUT"
