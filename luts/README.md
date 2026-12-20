# Extracted LUTs

Organized copies of all LUTs tracked in this repository. The originals remain in `src/main/assets/` and `camera-mod-ksu/data/vendor/camera/` for the APK build and KSU module.

## Folders

- **`leica-moment/`** — Most accurate capture LUTs for Leica Moment / Essential modes:
  - `M9_Ccd.png` — authentic 18PM M9 CCD LUT
  - `M10R_Cmos.png` — authentic 18PM M10R CMOS LUT
  - `M3_Monopan.png` — M3 Monopan LUT
- **`leica-moment-preview/`** — Live-viewfinder preview LUTs for Leica Essential:
  - `M3_Essential_Preview.png`
  - `M9_Essential_Preview.png`
- **`film-filters/`** — Film simulation LUTs (12 files):
  - `lut_600f.png`, `lut_bf70.png`, `lut_c50d.png`, `lut_f50.png`, `lut_fc400.png`, `lut_h400.png`, `lut_kc64.png`, `lut_kg200.png`, `lut_kp160.png`, `lut_p100f.png`, `lut_r600.png`, `lut_v250.png`
- **`normal-filters/`** — Standard camera filter LUTs:
  - `130_LeicaNatural.png`
- **`portrait/`** — Portrait mode LUTs:
  - `original_portrait_lut.png`
- **`gallery-editor/`** — Extracted from Xiaomi 14 Ultra (`aurora`) `MiMediaEditor` `2.10.40.7`:
  - `filter_table/` — 127 runtime/cloud filter LUT PNGs pulled from `/data/user/0/com.miui.mediaeditor/files/filter_resource/filter_table/`
  - `bundled/` — 38 bundled filter LUT PNGs extracted from `MiMediaEditor` APK `assets/filter/`
