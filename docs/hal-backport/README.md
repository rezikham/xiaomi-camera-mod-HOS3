# Backporting Legendary HAL features

This directory summarizes the reverse engineering of Xiaomi's Legendary / Leica Essential pipeline across `aurora` (14 Ultra), `nezha` (17 Ultra), and `madrid` (18 Pro Max).

> Older numbered RE reports (`01`–`26`, `28`) were archived in git history prior to commit `3989935` (`git show 3989935~1:docs/hal-backport/<file>`).

## Result at a glance

| Capability | Aurora stock | Aurora + HyperCameraMod | Nezha 17 Ultra | Madrid 18 Pro Max |
| :--- | :--- | :--- | :--- | :--- |
| M3/M9 picker in Camera 6.7 | app-side only | app + Moment App / LUT slot | native | native |
| M3/M9 look rendered | no | yes (Moment App / `src/main/assets/leica_luts/`) | native | native |
| `mileicafilter` plugin | no | yes (`camera-mod-ksu`) | yes | yes |
| `legendST` + style-transfer models | no | yes (Nezha models) | yes | yes (M9/M10R models) |
| `legendCT` / M10R HAL | no | Moment App / LUT fallback | no | yes |

## Active Documents

| File | Contents |
| :--- | :--- |
| [27-18pm-palette-and-essential-re.md](27-18pm-palette-and-essential-re.md) | 18 Pro Max Palette, Parameters, and Essential Moments RE (`lux_idx`, M3 OpenCL, M10R) |
| [29-gallery-mediaeditor-legend-ui.md](29-gallery-mediaeditor-legend-ui.md) | Gallery capability cache, `Leica Essential` vs `Essential Moment` UI toggle, `rt.a.g()`, M3/M9/M10R rendering, and cloud enhancement server investigation |
