# X-Men Origins: Wolverine — Android Port (ARM64 / Vulkan)

An Android ARM64 Vulkan port of **X-Men Origins: Wolverine (Xbox 360)** built with [ReXGlue SDK v0.11.0](https://github.com/rexglue/rexglue-sdk), featuring native Vulkan Xenos GPU translation, 60 FPS UE3 tuning, custom Weapon-X touch controls, and a Scoped-Storage game importer for modern Android devices.

> **Legal Notice:** This repository contains **source code, build configuration, Android launcher UI, platform shims, and ReXGlue SDK patches only**. No copyrighted Xbox 360 game assets, `default.xex`, or retail binaries are included. You must supply your own legally dumped Xbox 360 copy of the game.

---

## Features

- **Stable 60 FPS Pacing & Native 720p**
  - **Pre-Game Blocking Shader & Pipeline Compiler**: Compiles bundled seed `.xsh` / `.xpso` caches before gameplay starts (`ShaderLoadingView`) to eliminate in-game shader stutter.
  - **UE3 Graphics Presets (`Ue3ConfigPatcher`)**: `60 FPS`, `BALANCED`, and `ORIGINAL` profiles patch `Coalesced_int.bin` cleanly while keeping `.orig` backup intact (disables expensive extra Xbox 360 EDRAM resolves like distortion, motion blur, and DOF while preserving dynamic shadows and blue fog).
  - **1x Native Vulkan + FP32 Shaders**: Clean presentation without MSAA overhead, backed by a 4-thread `AdpfBooster`.
- **Visual Accuracy Fixes**
  - **Blue `HeightFog` Preserved**: Fixed Float24 `oDepth` handling in the Vulkan pipeline cache so atmospheric blue fog renders accurately.
  - **Hi-Z Occlusion & Foliage Stability**: Hi-Z downsample compute pass + camera-relative `bbox_hash` eliminates foliage flicker.
- **Mobile Lifecycle & Smooth Background Pause**
  - **Clean Minimize / Resume**: Safe Vulkan surface & swapchain detach/reattach on `surfaceDestroyed` / `surfaceCreated` prevents resume crashes.
  - **True Background Pause**: Suspends `CommandProcessor`, GPU VSync, `AAudio` output, and worker thread priority when minimized so the Android phone UI stays responsive.
- **Weapon-X Minimal Launcher, On-Screen Toggle & Universal External Gamepad Support**
  - Minimal single-screen launcher with **PLAY WOLVERINE**, **IMPORT FILES**, **CONTROLS**, FPS preset pills, camera sensitivity (`0.50x–5.00x`, `2.20x` default), and collapsible advanced settings.
  - **On-Screen Touch Controls Toggle** (`on_screen_controls`) to completely enable/disable the touch overlay & Controls pill from the launcher.
  - **Universal USB & Bluetooth External Gamepad Support (`UniversalGamepadManager`)**: supports Xbox, PS3/PS4/DualSense, Switch Pro/Joy-Con, 8BitDo, GameSir, Backbone/Kishi, and generic HID pads (`KEYCODE_BUTTON_1..16` + hat + analog/digital trigger fallback with resting-zero guard), radial stick deadzone (`0.08`) & rescaling, multi-controller Player 1 merge, hot-plug disconnect cleanup, **Auto-Hide on Gamepad** (with wake-on-touch), and **Swap A/B & X/Y (Nintendo)** layout toggle.
  - Swipe-to-look touchscreen camera with DPI + delta-time velocity curve and deadzone compensation.
  - Customizable on-screen layout editor (`ControlsEditorActivity`) with **14 custom Weapon-X vector icons** (`WolverineIcons`), `Text Only` option, custom extra buttons, combo sequencing (`LB+X/Y/B/A`, `LT+RB`, `RT+A`), and conflict-free merged touch + gamepad input routing.
- **Scoped-Storage Game File Importer (`GameFileImporter`)**
  - Built-in pure Android SDK importer (`IMPORT FILES`) supporting **Folder**, **`.zip` archive**, or **Individual File(s)** on Android 11–15+ devices where `Android/data` file managers are restricted.

---

## Installation (APK + Your Game Files)

1. Download **`Wolverine_arm64.apk`** from the [Releases](../../releases) page and install it on an ARM64 Android device (**Android 10 / API 29+** with Vulkan support).
2. Prepare your legally dumped Xbox 360 game folder containing `default.xex` and `WGame/`.
3. Open **Wolverine** and tap **IMPORT FILES → Import Game Folder** (or `.zip`), then select the folder containing `default.xex`.
   - *(Optional manual method on rooted/ADB devices)*: copy `default.xex`, `nxeart`, and `WGame/` into `/sdcard/Android/data/com.wolverine.files/files/`.
4. Choose **`60 FPS`** (recommended), **`BALANCED`**, or **`ORIGINAL`**, wait for the one-time shader pre-compilation to finish, and play.

---

## Repository Structure

```text
├── android/          # Android Studio / Gradle app (Weapon-X launcher, controls, JNI runtime, assets)
├── platform/         # Android ARM64 NDK platform shims (ADPF, AAudio, fibers, touch input)
├── config/           # ReXGlue project manifest (wolverine_manifest.toml), CMake config, and hooks
└── patches/
    ├── rexglue-sdk-v0.11.0-android-wolverine.patch   # Diff on top of rexglue-sdk v0.11.0 (ebac1cf0)
    └── rexglue_shaders/                              # Custom GLSL & compiled SPIR-V compute shaders
```

---

## Building from Source

### Prerequisites
- **ReXGlue SDK `v0.11.0`** (commit `ebac1cf0`)
- **Android SDK (API 35)** & **Android NDK `29.0.14206865`**
- **JDK 17+** & **CMake 3.25+**
- **Plume contrib headers** (`DX360_PLUME_CONTRIB`) & `libucontext` (Android AArch64) in your template directory (`DX360_TPL_DIR`)
- Your own dumped `default.xex` to run ReXGlue codegen (`config/wolverine_manifest.toml` → `generated/default/`)

### 1. Apply the ReXGlue SDK Patch & Shaders
```bash
git clone https://github.com/rexglue/rexglue-sdk.git
cd rexglue-sdk
git checkout ebac1cf0
git apply /path/to/XMen-Origins-Wolverine-Android/patches/rexglue-sdk-v0.11.0-android-wolverine.patch
cp -r /path/to/XMen-Origins-Wolverine-Android/patches/rexglue_shaders/src/* src/
```

### 2. Recompile Guest Code & Bypass Retail `Coalesced_int.bin` SHA-1 Check
Generate the guest C++ sources using `rexglue` with `config/wolverine_manifest.toml`. Note that `Ue3ConfigPatcher` modifies `Coalesced_int.bin` at launch for UE3 graphics tuning, which requires bypassing the retail `Coalesced_int.bin` SHA-1 verification in the generated guest code (`wolverine_recomp.51.cpp`).

### 3. Build the Android APK
```bash
cd android
./gradlew assembleDebug \
  -PrexglueRoot=/path/to/rexglue-sdk \
  -Px360GameDir=/path/to/generated/default \
  -Px360TplDir=/path/to/universal_android_template \
  -Px360PlumeContrib=/path/to/plume/contrib
```
*(Or `assembleRelease`; `android/app/build.gradle` uses Gradle properties `rexglueRoot`, `x360GameDir`, `x360TplDir`, and `x360PlumeContrib`.)*
