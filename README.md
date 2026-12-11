# HyperCameraMod

[![CI](https://github.com/rezikham/xiaomi-camera-mod-HOS3/actions/workflows/build.yml/badge.svg)](https://github.com/rezikham/xiaomi-camera-mod-HOS3/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/rezikham/xiaomi-camera-mod-HOS3?include_prereleases&label=latest%20release)](https://github.com/rezikham/xiaomi-camera-mod-HOS3/releases)
[![License](https://img.shields.io/github/license/rezikham/xiaomi-camera-mod-HOS3)](LICENSE)
[![API](https://img.shields.io/badge/libxposed%20API-101%2F102-blue)](https://github.com/LSPosed/libxposed)
[![Android](https://img.shields.io/badge/Android-8.0%2B-green)](https://developer.android.com/about/versions)

**HyperCameraMod** is an LSPosed/Vector module for Xiaomi Camera on HyperOS 3 and 4. It unlocks hidden Leica styles, film filters, and newer Xiaomi Camera features on older flagship devices.

## What It Unlocks

- **Palette & Parameters:** Unlocks the tone/color adjustment panel and ensures saved photos match the live preview, even on older devices (like 12S Ultra and 13 Ultra).
- **Leica Original Style:** Enables `LEICA ORIG` in Photo mode, and Original Portrait bokeh (native where supported, or software-rendered on 14 Ultra).
- **Leica Essential (`M3`, `M9`, `M10R`):** Adds M3, M9, and M10R with accurate live viewfinder preview and post-capture processing.
- **12 Film Simulation Filters:** `600F`, `BF70`, `R600`, `P100F`, `F-50`, `KC64`, `V250`, `H400`, `KP160`, `FC400`, `C-50D`, `KG200`.
- **Gallery & Media Editor:** Unlocks `Essential Moment` / `Leica Essential` cloud editing, `LEICA` badge recognition in Gallery, and Portrait refocus support.

## Supported Devices

| Device | OS | Camera | What Works |
| :--- | :--- | :--- | :--- |
| **Xiaomi 12S Ultra** | HyperOS 3 (A15) | `6.1`, `6.7` | `6.1`: 12 film filters + M3/M9/M10R. `6.7`: All 3 rear cameras, Pro/Video/Portrait, Original Photo & Portrait, Palette & Parameters, Leica Looks, Moment App (`M3`/`M9`/`M10R`), 12 film filters |
| **Xiaomi 13 Ultra** | HyperOS 3 (A16) | `6.7` | Original Photo (with `camera-mod-ksu`), Palette & Parameters, Leica Looks, Moment App (`M3`/`M9`/`M10R`), Portrait, 12 film filters |
| **Xiaomi 14 Pro Ti** | HyperOS 3 (A16) | `6.4`, `6.7` | `6.4`: film filters. `6.7`: Original Photo & Portrait, Palette & Parameters, Leica Looks, Moment App, 12 film filters, swipe-down Aperture |
| **Xiaomi 14 Ultra** | HyperOS 3 (A16) | `6.7` | Original Photo, Software Original Portrait (opt-in toggle), Palette & Parameters, Moment App (`M3`/`M9`), 12 film filters |
| **Xiaomi 17 Ultra** | HyperOS 4 | `6.7` | All native features (`M10R` experimental) |
| **Xiaomi 18 Pro Max** | HyperOS 4 (A17) | `6.8` | 12 film filters (experimental); Legend/M10R & Palette work natively |

## Requirements

- **OS:** HyperOS 3 or HyperOS 4 (Android 15–17).
- **Root:** Any modern root solution:
  - **Magisk**
  - **APatch** / **FolkPatch**
  - **KernelSU** and its forks (**KernelSU Next**, **SukiSU**, **RKSU**, etc.)
- **Zygisk:** Built-in Magisk Zygisk, **Zygisk Next**, or **ReZygisk**.
- **Xposed Framework:** **LSPosed** (latest / JingMatrix) or **Vector** (libxposed API 101–102; API 102 is needed for in-app toggles).

## How to Install

1. **Install Camera & KSU Module:**
   - Install **`17U_camera_v6.7.000280.0.apk`** from [Releases](https://github.com/rezikham/xiaomi-camera-mod-HOS3/releases) (if your phone is not already on Camera 6.7).
   - Flash **`camera-mod-ksu-v*.zip`** in KernelSU / Magisk / APatch and reboot.
2. **Enable HyperCameraMod:**
   - Install **`HyperCameraMod-*.apk`** and enable it in LSPosed/Vector for **Camera**, **Gallery**, and **Media Editor**.
   - Open **HyperCameraMod**, choose your toggles, and tap **Force Stop Camera**.
3. **Gallery & Media Editor (Optional):**
   - Flash **`gallery-18pm-module.zip`**, reboot, and install **`MIUIGallery.apk`**, **`MiMediaEditor.apk`**, and **`HyperGalleryPluginCn_5.4.2.9.apk`**.
   - Open **HyperCameraMod** → set **Media Editor Cloud UI** → tap **Force Stop Gallery & Editor**.

## Troubleshooting

- After changing any toggle in **HyperCameraMod**, tap **Force Stop Camera** (or **Force Stop Gallery & Editor**) for changes to take effect.
- On **14 Ultra**, keep **Original Portrait Style** off unless you want software post-capture portrait bokeh (native Original Portrait freezes the preview on 14 Ultra).
- If you hit an issue, run [`tools/hcm-log.sh`](tools/hcm-log.sh) on your phone (or [`tools/pull_camera_log.sh`](tools/pull_camera_log.sh) via ADB) and attach the generated log file.

## Technical Docs & Build

For reverse-engineering notes, system-property fallbacks, and build instructions, see:
[`CHANGELOG.md`](CHANGELOG.md) · [`docs/original-portrait-implementation-spec.md`](docs/original-portrait-implementation-spec.md) · [`docs/hal-backport/README.md`](docs/hal-backport/README.md) · [`docs/18-pro-max-hal/README.md`](docs/18-pro-max-hal/README.md)

---
Unofficial community module, not affiliated with Xiaomi or Leica. Provided as-is for personal use at your own risk.
