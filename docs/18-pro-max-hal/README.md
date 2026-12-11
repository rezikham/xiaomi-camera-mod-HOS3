# Xiaomi 18 Pro Max (`madrid`) camera HAL — reverse-engineering notes

This directory summarizes the camera hardware layer of the Xiaomi 18 Pro Max (`M154FF`, codename `madrid`, HyperOS `OS4.0.29.0.XEOCNXM`, Android 17, Xiaomi Camera `6.8.002230.0`) and what it means for HyperCameraMod.

> Detailed sections `01`–`05` were archived in git history prior to commit `3989935` (`git show 3989935~1:docs/18-pro-max-hal/<file>`).

## Result in one page

| Feature | HAL support on `madrid` | Camera 6.8 app support | Module action |
| :--- | :--- | :--- | :--- |
| Leica Essential (M3/M9) | Yes. `legendCT` + `legendST` plugins, Legend snapshot pipelines, `leica_filter_param*.bin`. | Yes, list built by `p613r2.B`. | Nothing to inject. |
| CMOS / M10R | Yes. `LegendM10R` strings, M10R filter params, M10R pipeline nodes, `mileicafilter` M10R paths, and four `styletrans_{high,low}_{m9,m10r}.minn` models (153 MB). | **Yes, native.** `ComponentConfigLegendary` adds M10R when the device profile is `C1217`; `madrid` is that profile. | Do **not** inject M10R on 6.8/madrid; it is already there. |
| `stylizationTypeMask` bit 3 (Original) | Yes, native. Mask is `14` on most cameras, `12` on two. | Yes. | The module's `CameraCharacteristics` OR is a no-op here. |
| Film filters R600, P100F, F-50, KC64, KP160 | Yes, LUT resources are shipped. | Yes, filter list includes them. | The 6.8 filter profile is already present; still needs a device log to confirm the strip order. |
| Legend bokeh 35 mm / 75 mm and aperture stops | Yes, `com.xiaomi.legendMode.capsInfo` is present with focal lengths 35 and 75 and float aperture stops. | Yes, `getLegendBokehCapsInfo` parses it. | No module work; the app reads it directly. |
| Original portrait style | Yes (`libAncHumanPreviewBokeh.so`). | Yes. | Keep the 18 Pro Max default on. |
