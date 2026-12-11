# HyperCameraMod

[![CI](https://github.com/rezikham/xiaomi-camera-mod-HOS3/actions/workflows/build.yml/badge.svg)](https://github.com/rezikham/xiaomi-camera-mod-HOS3/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/rezikham/xiaomi-camera-mod-HOS3?include_prereleases&label=latest%20release)](https://github.com/rezikham/xiaomi-camera-mod-HOS3/releases)
[![License](https://img.shields.io/github/license/rezikham/xiaomi-camera-mod-HOS3)](LICENSE)
[![API](https://img.shields.io/badge/libxposed%20API-101%2F102-blue)](https://github.com/LSPosed/libxposed)
[![Android](https://img.shields.io/badge/Android-8.0%2B-green)](https://developer.android.com/about/versions)

**HyperCameraMod** (`io.rezikham.hypercameramod`) is an LSPosed/Vector module (libxposed API 101–102) for Xiaomi Camera on HyperOS. It unlocks hidden camera features, brings back Leica Essential & Film Simulation styles, and provides app-side GPU/native fallbacks where older HALs lack the corresponding plugins.

## Features

- **Palette & Parameters:** Enables the Palette/Parameters panel, plus **inline app-side `CandySDK` GPU capture rendering** on devices without HAL `com.xiaomi.plugin.filter.so` (`thor`, `ishtar`) so saved JPEGs (`IMG_*.jpg` and `MVIMG_*.jpg`) match the live viewfinder preview.
- **Original Colour Style (`LEICA ORIG`):** Enables Original style in Photo mode (and Portrait mode on supported devices).
- **Original Portrait Style:** Native on 17 Ultra / 18 Pro Max / 12S Ultra; software depth-map + OpenGL ES 3.1 bokeh renderer (`liboriginal_portrait_bokeh.so`) on 14 Ultra (opt-in toggle, off by default).
- **Leica Essential (`M3`, `M9`, `M10R`):** Accurate live GPU viewfinder preview + **Moment App pipeline** (`libm9base.so` + `libmialgo_monopan.so`) post-capture processing, exposed in Leica Looks or the standard `FILTER` strip.
- **12 Film Simulation Filters:** `600F`, `BF70`, `R600`, `P100F`, `F-50`, `KC64`, `V250`, `H400`, `KP160`, `FC400`, `C-50D`, `KG200` (existing stock entries are reused and renamed to the film code).
- **Gallery & Media Editor Hooks:** Enables `Essential Moment` or `Leica Essential` cloud UI in `com.miui.mediaeditor` (CN & Global/EEA), `LEICA` badge EXIF recognition in `com.miui.gallery`, and 14 Ultra portrait refocus routing.
- **Settings App:** Per-feature toggles, **Force Stop Camera**, **Force Stop Gallery & Editor**, and **Hide launcher icon**.

## Requirements

- **OS:** HyperOS 3 or HyperOS 4 (Android 15–17).
- **Camera:** Xiaomi Camera `6.1`, `6.4`, `6.7`, or `6.8` (recommended: `6.7.000280.0` from releases).
- **Root:** Magisk, KernelSU, or APatch (for the unified `camera-mod-ksu` module and **Force Stop Camera**).
- **Xposed:** LSPosed or Vector with libxposed API 101/102 (API 102 required for the settings-to-camera bridge; API 101 uses defaults + system-property fallbacks).
- **Module Scope:**
  - **Camera** (`com.android.camera`) — required
  - **Gallery** (`com.miui.gallery`) & **Media Editor** (`com.miui.mediaeditor`) — required for Essential recognition, portrait refocus, and Media Editor Cloud UI

## Tested Devices

| Device | Model / Codename | OS | Camera | Verified Features |
| :--- | :--- | :--- | :--- | :--- |
| **Xiaomi 12S Ultra** | `2203121C` / `thor` | HyperOS `3.0.6.0.VLACNXM` (A15) | `6.1.000610.0`, `6.7.000280.0` | `6.1`: 12 film filters + M3/M9/M10R in `FILTER` strip. `6.7`: all 3 rear sensors (`0.5x`/`1x`/`5x` SAT `cameraId=4`, Display P3), Pro, Video SAT, Photo (`ORIG`), **Palette/Parameters (inline `CandySDK` capture)**, Leica Looks, Film filters, Moment App (`M3`/`M9`/`M10R`), Portrait (`1x`/`2x` dual-bokeh `shotType=6`, face/eye overlay) |
| **Xiaomi 13 Ultra** | `2304FPN6DC` / `ishtar` | HyperOS `3.0.308.0.WMACNXM` (A16) | `6.7.000280.0` | Leica Looks (`M3`/`M9`/`M10R`, `POS`/`NEG`), Film filters, Moment App + tap-to-focus, Portrait, Original Photo (via unified `camera-mod-ksu` HAL fix), **Palette/Parameters (inline `CandySDK` capture)** |
| **Xiaomi 14 Pro Ti** | `23116PN5BC` / `shennong` | HyperOS `3.0.310.0.WNBCNXM` (A16) | `6.4.000430.0`, `6.7.000280.0` | `6.4`: film filters. `6.7`: Photo (`ORIG`/`VIBR`), Palette, Leica Looks, Film filters, Moment App (`M3`/`M9`/`M10R`) + tap-to-focus, Portrait (`ORIG`), swipe-down Aperture (`F1.42–F4.0`) |
| **Xiaomi 14 Ultra** | `24031PN0DC` / `aurora` | HyperOS `3.0.304.0.WNAMIXM` (A16) | `6.7.000280.0` | Palette, Film filters, Moment App (`M3`/`M9`), Original Photo, Software Original Portrait (depth map + GLES 3.1 bokeh) |
| **Xiaomi 17 Ultra** | `nezha` | HyperOS 4 | `6.7.000280.0` | Upstream baseline: all native features (`M10R` experimental) |
| **Xiaomi 18 Pro Max** | `M154FF` / `madrid` | HyperOS `4.0.29.0.XEOCNXM` (A17) | `6.8.002230.0` | Film filters (static layout), native Legend/M10R & Palette |

### Camera Version Coverage

| Camera | Coverage |
| :--- | :--- |
| **6.7** | Full feature set (recommended). |
| **6.8** | Film filters (experimental, static layout). Legend M3/M9/M10R are native on 18 Pro Max. |
| **6.1** | 12 film filters (`600F`–`KG200`, renaming matching stock entries) + `M3`/`M9`/`M10R` in `FILTER` strip. |
| **6.4** | Film filters only (no style lists, mode order, or `styleVersion` property). |

## Installation

### 1. Camera Setup
1. Install **`17U_camera_v6.7.000280.0.apk`** from [Releases](https://github.com/rezikham/xiaomi-camera-mod-HOS3/releases) (if your device is not already on Camera 6.7).
2. Flash **`camera-mod-ksu-v*.zip`** in KernelSU / Magisk / APatch and reboot.
   - Stages 17U `M3`/`M9`/`M10R` + film-filter LUTs to `/data/vendor/camera/`.
   - Enables Original Portrait beauty/bokeh bypass.
   - Automatically bind-mounts the patched `com.qti.chi.override.so` **only on `ishtar`** (Xiaomi 13 Ultra) to fix Original Photo (`GetbokehFallbackLuxThreshold` UBSan `SIGABRT`).
3. Install **`HyperCameraMod-*.apk`**, enable it in LSPosed / Vector with scope **Camera** (`com.android.camera`), **Gallery** (`com.miui.gallery`), and **Media Editor** (`com.miui.mediaeditor`).
4. Open **HyperCameraMod**, configure your toggles, and tap **Force Stop Camera**.

### 2. Gallery & Media Editor Essential Setup (Optional)
For the 18 Pro Max Gallery & Media Editor Essential UI:
1. Flash **`gallery-18pm-module.zip`** in KernelSU / Magisk / APatch and reboot.
2. Install **`MIUIGallery.apk`**, **`MiMediaEditor.apk`**, and **`HyperGalleryPluginCn_5.4.2.9.apk`**.
3. Open **HyperCameraMod** → set **Media Editor Cloud UI** → tap **Force Stop Gallery & Editor**.

## Device Notes

- **Xiaomi 12S Ultra (`thor`):**
  - Redirects missing `com.mi.device.Thor` to `Ishtar` with 10 Thor-exact overrides (`3` rear sensors, `0.5x`/`1x`/`2x`/`5x` SAT, `12S Ultra` watermark, 48MP UW/UT UltraPixel sizes), bypasses `Te.c.L()`, and no-ops non-zero `OutputConfiguration.setStreamUseCase(long)` for `HIDL_DEVICE_3_5`.
  - Hooks `n9.d.J0(int)` for Original style in Photo (`163`) & Portrait (`171`), enables AlgoUp (`R7()`) + dual-bokeh `shotType=6` (`U7()`), and uses `SCALER_CROP_REGION` in Portrait `cameraId=4` while keeping `CONTROL_ZOOM_RATIO` in Photo/Video SAT.
  - Palette/Parameters captures are rendered inline via `CandySDK(5)` (`PaletteProcessor`) because `thor` has no HAL `com.xiaomi.plugin.filter.so`.
- **Xiaomi 13 Ultra (`ishtar`):**
  - `camera.debug.mivi3.output.jpeg=true` must **not** be enabled on `ishtar` (`camera-mod-ksu` skips it automatically).
  - Palette/Parameters captures are rendered inline via `CandySDK(5)` (`PaletteProcessor`).
  - Strips `bokehRole` in Essential Moment (`256`) so tap-to-focus locks normally, and guards `F9.f.f(View)` against tagless `TopConfigItem` NPEs when expanding swipe-down Aperture.
- **Xiaomi 14 Ultra (`aurora`):**
  - Native Original Portrait freezes the preview (`libmialgo_mc_bokeh_cdsp_skel.so` semaphore timeout), so native Original Portrait is hidden by default; enable **Original Portrait Style** in settings for the software post-capture depth-map + GLES 3.1 bokeh pipeline.

## Settings & System Properties

Open **HyperCameraMod** from the app drawer or LSPosed/Vector. On API 101 setups without the settings bridge, equivalent system properties can be set as root:

```bash
su -c "setprop camera.feature.m10r 1"                  # CMOS (M10R) style
su -c "setprop camera.feature.original_portrait 1"     # Original portrait (software on 14U)
su -c "setprop camera.feature.essential_std 1"         # M3/M9 in standard UI
su -c "setprop camera.feature.essential_pipeline 1"    # Moment App post-capture pipeline
su -c "setprop debug.hyperlegend.mode xm"              # Media Editor Cloud UI: xm | leica | off
```

## Logs & Diagnostics

Filter logcat by `HyperCameraMod` (and `HCM-Palette` for inline Palette rendering):

```bash
su -c "logcat -c"
su -c "logcat -d -s HyperCameraMod:* HCM-Palette:*"
```

Diagnostic helpers in [`tools/`](tools):
- [`tools/hcm-log.sh`](tools/hcm-log.sh) — on-device log collector (`/sdcard/Download/hcm-log-*.txt`)
- [`tools/pull_camera_log.sh`](tools/pull_camera_log.sh) — ADB log collector (`tools/pull_camera_log.sh -s <serial>`)
- [`tools/dump-hal.sh`](tools/dump-hal.sh) / [`tools/hcm-hal.sh`](tools/hcm-hal.sh) — HAL library/config dumper for new device ports

## Build

Requires Android SDK (`compileSdk 37`, `build-tools 37.0.0`) and JDK 21 (`sdk.dir=...` in `local.properties`):

```bash
./gradlew assembleRelease -PCI=true
```

## Documentation

- [`CHANGELOG.md`](CHANGELOG.md) — release history (latest: **`1.3.2-413`**)
- [`docs/mount-hiding.md`](docs/mount-hiding.md) — KernelSU/Magisk mount hiding notes
- [`docs/original-portrait-implementation-spec.md`](docs/original-portrait-implementation-spec.md) — Software Original Portrait specification
- [`docs/hal-backport/README.md`](docs/hal-backport/README.md) — HAL backport overview, [18PM Palette/Essential RE](docs/hal-backport/27-18pm-palette-and-essential-re.md), and [Gallery/MediaEditor UI](docs/hal-backport/29-gallery-mediaeditor-legend-ui.md)
- [`docs/18-pro-max-hal/README.md`](docs/18-pro-max-hal/README.md) — Xiaomi 18 Pro Max (`madrid`) HAL summary

## Disclaimer

Unofficial community module, not affiliated with Xiaomi or Leica. Provided as-is for personal use at your own risk.
