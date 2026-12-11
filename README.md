# HyperCameraMod

[![CI](https://github.com/rezikham/xiaomi-camera-mod-HOS3/actions/workflows/build.yml/badge.svg)](https://github.com/rezikham/xiaomi-camera-mod-HOS3/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/rezikham/xiaomi-camera-mod-HOS3?include_prereleases&label=latest%20release)](https://github.com/rezikham/xiaomi-camera-mod-HOS3/releases)
[![License](https://img.shields.io/github/license/rezikham/xiaomi-camera-mod-HOS3)](LICENSE)
[![API](https://img.shields.io/badge/libxposed%20API-101%2F102-blue)](https://github.com/LSPosed/libxposed)
[![Android](https://img.shields.io/badge/Android-8.0%2B-green)](https://developer.android.com/about/versions)

**HyperCameraMod** (`io.rezikham.hypercameramod`) is an LSPosed/Vector module (libxposed API 101–102) for Xiaomi Camera on HyperOS 3/4.

## Features

- **Palette & Parameters:** Enables the panel, plus **inline app-side `CandySDK` GPU capture rendering** (`IMG_*.jpg` & `MVIMG_*.jpg`) on devices without HAL `com.xiaomi.plugin.filter.so` (`thor`, `ishtar`).
- **Original Colour & Portrait:** Enables `LEICA ORIG` in Photo (and Portrait where supported); provides a software depth-map + GLES 3.1 bokeh pipeline (`liboriginal_portrait_bokeh.so`) on 14 Ultra.
- **Leica Essential (`M3`, `M9`, `M10R`):** Live GPU viewfinder preview + **Moment App** post-capture pipeline (`libm9base.so` + `libmialgo_monopan.so`), exposed in Leica Looks or the `FILTER` strip.
- **12 Film Filters:** `600F`, `BF70`, `R600`, `P100F`, `F-50`, `KC64`, `V250`, `H400`, `KP160`, `FC400`, `C-50D`, `KG200`.
- **Gallery & Media Editor:** Enables `Essential Moment` / `Leica Essential` cloud UI in `com.miui.mediaeditor`, `LEICA` badge EXIF recognition in `com.miui.gallery`, and 14 Ultra portrait refocus routing.

## Compatibility

| Device | OS | Camera | Notes |
| :--- | :--- | :--- | :--- |
| **12S Ultra** (`thor`) | HyperOS `3.0.6.0` (A15) | `6.1`, `6.7` | `6.1`: 12 film filters + M3/M9/M10R. `6.7`: `Ishtar`→`Thor` fallback (3 rear sensors, SAT `cameraId=4`, Display P3), `HIDL_DEVICE_3_5` `setStreamUseCase` fix, `ORIG` Photo/Portrait, dual-bokeh Portrait, inline `CandySDK` Palette |
| **13 Ultra** (`ishtar`) | HyperOS `3.0.308.0` (A16) | `6.7` | All features; `ORIG` Photo via unified `camera-mod-ksu` HAL fix; inline `CandySDK` Palette; tap-to-focus & swipe-down Aperture fixes |
| **14 Pro Ti** (`shennong`) | HyperOS `3.0.310.0` (A16) | `6.4`, `6.7` | `6.4`: film filters only. `6.7`: all features including swipe-down Aperture (`F1.42–F4.0`) |
| **14 Ultra** (`aurora`) | HyperOS `3.0.304.0` (A16) | `6.7` | Native Original Portrait freezes preview, so use the opt-in **Original Portrait Style** software toggle |
| **17 Ultra** (`nezha`) | HyperOS 4 | `6.7` | Upstream baseline (native features; `M10R` experimental) |
| **18 Pro Max** (`madrid`) | HyperOS `4.0.29.0` (A17) | `6.8` | Film filters (static layout); Legend/M10R & Palette native |

> **Note for `ishtar`:** Do not set `camera.debug.mivi3.output.jpeg=true` (MIVI3 outputs raw non-JPEG buffers; `camera-mod-ksu` skips it automatically).

## Installation

Requires **HyperOS 3/4**, **Magisk / KernelSU / APatch**, and **LSPosed / Vector** (API 102 for the settings bridge; API 101 falls back to defaults + system properties below).

1. **Camera:** Install **`17U_camera_v6.7.000280.0.apk`** from [Releases](https://github.com/rezikham/xiaomi-camera-mod-HOS3/releases) (if not already on 6.7), flash **`camera-mod-ksu-v*.zip`** and reboot (stages 17U LUTs, Original Portrait bypass, and auto-applies the `ishtar` Original Photo HAL fix on `ishtar` only).
2. **Module:** Install **`HyperCameraMod-*.apk`**, enable it in LSPosed/Vector for **Camera** (`com.android.camera`), **Gallery** (`com.miui.gallery`), and **Media Editor** (`com.miui.mediaeditor`), then configure toggles and tap **Force Stop Camera**.
3. **Gallery & Media Editor (Optional):** Flash **`gallery-18pm-module.zip`**, reboot, install **`MIUIGallery.apk`**, **`MiMediaEditor.apk`**, and **`HyperGalleryPluginCn_5.4.2.9.apk`**, then tap **Force Stop Gallery & Editor** in HyperCameraMod.

## System Properties (API 101 Fallback)

```bash
su -c "setprop camera.feature.m10r 1"                # CMOS (M10R) style
su -c "setprop camera.feature.original_portrait 1"   # Original portrait (software on 14U)
su -c "setprop camera.feature.essential_std 1"       # M3/M9 in standard UI
su -c "setprop camera.feature.essential_pipeline 1"  # Moment App post-capture pipeline
su -c "setprop debug.hyperlegend.mode xm"            # Media Editor Cloud UI: xm | leica | off
```

## Logs & Build

- **Logcat:** `su -c "logcat -d -s HyperCameraMod:* HCM-Palette:*"` (or use [`tools/hcm-log.sh`](tools/hcm-log.sh) / [`tools/pull_camera_log.sh`](tools/pull_camera_log.sh)).
- **Build:** Requires Android SDK (`compileSdk 37`, `build-tools 37.0.0`, `sdk.dir` in `local.properties`) and JDK 21:
  ```bash
  ./gradlew assembleRelease -PCI=true
  ```

## Docs

[`CHANGELOG.md`](CHANGELOG.md) · [`docs/original-portrait-implementation-spec.md`](docs/original-portrait-implementation-spec.md) · [`docs/hal-backport/README.md`](docs/hal-backport/README.md) · [`docs/18-pro-max-hal/README.md`](docs/18-pro-max-hal/README.md)

---
Unofficial community module, not affiliated with Xiaomi or Leica. Provided as-is for personal use at your own risk.
