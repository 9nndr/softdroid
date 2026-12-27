# Bangun libsdcore.so (JNI) dan libsdd.so (helper ADB/root) di Windows.
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$out = "../app/src/main/jniLibs"
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 --platform 26 -o $out build --release
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Copy-Item target/aarch64-linux-android/release/sdd "$out/arm64-v8a/libsdd.so" -Force
Copy-Item target/armv7-linux-androideabi/release/sdd "$out/armeabi-v7a/libsdd.so" -Force
Copy-Item target/x86_64-linux-android/release/sdd "$out/x86_64/libsdd.so" -Force
Write-Host "Selesai: $out"
