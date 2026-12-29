<p align="center">
  <img src="docs/banner.jpg" alt="SoftDroid" width="480"/>
</p>

<h1 align="center">SoftDroid</h1>

<p align="center">
  <b>An all-in-one Android ecosystem — file manager, terminal, desktop, browser, and games in a single app.</b>
</p>

---

**SoftDroid** is an Android application built with Jetpack Compose and a Rust core. It started as a file manager and grew into a small ecosystem: everything you usually need several apps for, packed into one.

The main features are:

- **File manager** — browse, copy/move, batch rename, trash, archives (ZIP AES / 7z / TAR / XZ), checksums, storage analyzer & duplicate finder
- **ADB & root access** — wireless pairing in-app, reach `Android/data`, force-stop or clean up system apps, remount partitions (RO/RW), edit `build.prop`
- **Terminal** — real PTY shells (app, ADB, root) with on-demand modules: Termux `pkg`, Ubuntu, Debian, Kali, Fedora, Alpine, Arch
- **Desktop** — a full Linux desktop running inside the app, with a macOS-style look
- **sd-browser** — built-in web browser based on RustChrome
- **Game Space** — SoftEngine with built-in games (PingPong) and effects
- **Extras** — FTP server for PC access, app backup/uninstall, cleaners, file picker & DocumentsProvider, in-app updates

No ads, no trackers, no analytics. Everything runs locally on your device.

## Download

Grab the latest APK from [Releases](https://github.com/NusantaraDroid/SoftDroid/releases).

| File | Device |
|---|---|
| `*-arm64-v8a.apk` | Most modern phones (2016+) — pick this if unsure |
| `*-armeabi-v7a.apk` | Older low-end 32-bit phones |
| `*-x86_64.apk` | Emulators, Chromebooks, Intel/AMD tablets |
| `*-universal.apk` | All architectures in one |

Requires Android 8.0+. To reach `Android/data` and other restricted folders, open **Menu → ADB / root access** and follow the wireless pairing steps (Wi-Fi needed, pairing is one-time).

## Screenshots

| | | |
|---|---|---|
| ![Files](docs/berkas.jpg) | ![Home](docs/beranda.jpg) | ![Analysis](docs/analisis.jpg) |
| *Files* | *Home* | *Storage analysis* |
| ![Tools](docs/menu-alat.jpg) | ![FTP](docs/ftp.jpg) | ![ADB/root](docs/adb-root.jpg) |
| *Tools* | *FTP server* | *ADB / root* |

## Building

1. Install Android Studio, the NDK, and Rust (`rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android`, then `cargo install cargo-ndk`)
2. `sh rust/build.sh`
3. Open the folder in Android Studio, sync, and run

CI builds the APK automatically on every push — see `.github/workflows/apk.yml`.

## License

Copyright © 2026 Irul Azam (NusantaraDroid). Released under the [Apache-2.0](LICENSE) license.
