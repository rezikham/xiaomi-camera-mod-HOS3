# 29 — Gallery & MediaEditor Legendary UI Toggle (`Leica Essential` vs `Essential Moment`) and M3 / M9 / M10R Rendering

Reverse-engineering analysis of how `com.miui.gallery` (`MIUIGallery.apk` `5.4.2.23-0920-cn`) and `com.miui.mediaeditor` (`MiMediaEditor.apk` `2.10.40.7` / 17U `2.10.43.0.6`) gate, cache, and render the **17 Ultra `Leica Essential`** (`h.LEICA`) and **18 Pro / 17U Standard `Essential Moment`** (`h.XM_LEGEND`) interfaces, and how `M3`, `M9`, and `M10R` are detected and displayed.

---

## 1. Analyzed APKs & Architecture

- `[observed]` **`MIUIGallery.apk` (`5.4.2.23-0920-cn`, `versionCode 5040223`):** Flutter + Rust (`libapp.so`, `libapp_gallery.so`, `libhyper_image.so`, `libheifrust.so`, `libHyperMediaSDK.so`, `libretriever_phone.so`), with zero DEX files. Gallery queries `com.miui.mediaeditor.provider.MediaEditorProviderForGallery` over Binder `ContentProvider.call` and caches the returned booleans in SharedPreferences.
- `[observed]` **`MiMediaEditor.apk` (`2.10.40.7`, `versionCode 210994070`, 18 Pro donor) & `17U-MediaEditor.apk` (`2.10.43.0.6`, `versionCode 210994306`):** Standard Android/Kotlin DEX builds. Both APKs ship **both** cloud edit UIs inside `com.miui.mediaeditor.legendary.LegendaryActivity`; only obfuscated class/field names differ between builds.

---

## 2. Gallery Capability Cache (`media_editor_capabilities.xml`)

- `[observed]` In `libapp_gallery.so`, Gallery reads `MediaEditorProviderForGallery.call(...)` for capability keys including `method_is_legend_available` and `method_is_xm_legend_available` (via both single calls returning `key_common_is_available` and bulk `getGalleryDeviceCapabilities`).
- `[observed]` Gallery persists the capability flags to:
  ```
  /data/data/com.miui.gallery/shared_prefs/media_editor_capabilities.xml
  ```
  Example observed on Xiaomi 14 Ultra (`aurora`):
  ```xml
  <map>
    <long name="editor_version_code" value="210994070"/>
    <int name="editor_api_version" value="21"/>
    <string name="locale">en-GB</string>
    <int name="schema_version" value="2"/>
    <long name="keys_fingerprint" value="-8535725125115454381"/>
    <boolean name="is_xm_legend_available" value="true"/>
    <boolean name="is_legend_available" value="true"/>
    ...
  </map>
  ```
- `[observed]` `libapp_gallery.so` only invalidates this cache when `editor_version_code`, `locale`, `schema_version`, or `keys_fingerprint` changes (`capabilities SP schema mismatch` / `capabilities SP keys fingerprint mismatch`).
- **Why force-stopping alone fails:** When switching `HyperCameraMod` between `xm` (`Essential Moment`) and `leica` (`Leica Essential`), `editor_version_code` stays `210994070`, so Gallery keeps reading stale `is_legend_available` / `is_xm_legend_available` values from disk.
- **Required invalidation order:** Force-stop `com.miui.mediaeditor` and `com.miui.gallery` **first** (so Gallery does not flush its in-memory prefs back on exit), then remove `media_editor_capabilities.xml`:
  ```bash
  am force-stop com.miui.mediaeditor && am force-stop com.miui.gallery && rm -f /data/data/com.miui.gallery/shared_prefs/media_editor_capabilities.xml
  ```

---

## 3. Dual Cloud Edit UI (`LegendaryActivity`)

`com.miui.mediaeditor.legendary.LegendaryActivity` switches theme, fragment, dialogs, and recent-tasks tab using `com.miui.mediaeditor.legendary.h$a.a()`:

| Component | **17U Leica Edition (`h.LEICA`, ordinal `0`)** | **18PM / 17U Standard (`h.XM_LEGEND`, ordinal `1`)** |
|---|---|---|
| **`h$a.a()` condition** | `!ft.t.a()` (18P) / `!ft.s.a()` (17U) | `ft.t.a()` (18P) / `ft.s.a()` (17U): `Build.DEVICE ∈ {"madrid", "hongkong", "nezha"} && !rt.a.g() && isCnRegion()` |
| **Gallery button (`libapp.so`)** | `Leica Essential` (`SpecialType.essentialPhoto`, gated on `is_legend_available`) | `Essential Moment` (`SpecialType.xiaomiEssential`, gated on `is_xm_legend_available`) |
| **Fragment (18P `2.10.40.7`)** | `zv.m` (`activity_legendary.xml`) | `zv.r` (`activity_legendary_mi.xml`) |
| **Fragment (17U `2.10.43.0.6`)** | `xv.o` (`activity_legendary.xml`) | `xv.t` (`activity_legendary_mi.xml`) |
| **Mode / lens UI** | `R.id.legend_mode_icon` (`zv.m.p1(e)`) + `R.id.legend_summicron_35_icon` (`zv.m.n1(a)`) | `HdrDimMarqueeTextView` (`R.id.title`) + AI-Points bar (`FloatingImageView`, `GradientProgressBar`) |
| **Recent Tasks tab** | `u50.j.LEGENDARY` (`hw.d.a()` / `c90.d(1)` on 18P; `s50.i.LEGENDARY` / `fw.b(0)` on 17U) | `u50.j.LEGENDARY_MI` (`hw.d.a()`) |
| **Analytics / display names (`xv.a`)** | `M3monopan`, `M9`, `M10R`, `Leica 35mm`, `Leica 75mm` | `黑白经典`, `传奇CCD`, `当代经典`, `35mm`, `75mm` |

---

## 4. Per-Photo M3 / M9 / M10R Detection & Rendering

### 4.1 Detection Order (`lv.t0` / `LegendaryVersionResolver` & `legendary.j.f0()`)

1. `[observed]` **V2 MakerNote (`pc.g`, highest priority in `lv.t0.a(pc.b)`):**
   - Requires `MomentVersion >= 2` (MakerNote tag `48`).
   - `MomentSubMode` (tag `50`):
     - `1` → `e.M9` (`"Legend.M9"`)
     - `2` → `e.M3` (`"Legend.MONOPAN"`)
     - `3` → `e.M10R` (`"Legend.M10R"`)
   - EXIF `depthMapVersion >= 4` sets `_BOKEH` (`M3_BOKEH`, `M9_BOKEH`, `M10R_BOKEH`).
2. `[observed]` **V1 EXIF Fallback (`0x88b0` `legendmode`):**
   - `1` → `e.M9`
   - `2` → `e.M3`
   - **Cannot** trigger `e.M10R` (`lv.t0.a` only checks `== 1` and `== 2`).
3. `[observed]` **XMP / ReEdit Fallback (`legendary.j.f0()`):**
   - If `q0().f38252b` is null, `e.a.a(gVar.f21769e)` matches `"Legend.MONOPAN"`, `"Legend.M9"`, `"Legend.M10R"`, or `"Legend.TELEPHOTO_CLOUD"`; otherwise defaults to `e.M9`.

### 4.2 How M3 / M9 / M10R Appear in the Editor

- `[observed]` In **`h.LEICA` (`zv.m`)**, `zv.m.p1(com.miui.mediaeditor.legendary.e)` maps the detected enum to `R.id.legend_mode_icon`:
  - `e.M3` → `R.drawable.legend_mode_m3`
  - `e.M9` → `R.drawable.legend_mode_m9`
  - `e.M10R` → `R.drawable.legend_mode_m10`
  - `e.TELEPHOTO_CLOUD` → `R.drawable.legend_mode_m9`
- `[observed]` In **`h.XM_LEGEND` (`zv.r`)**, `legend_mode_icon` is not part of `activity_legendary_mi.xml`.
- `[observed]` In the **standard Photo Editor filter strip** (`xz.k.a()` / `b00.d` / `mediaeditor_filter_config_v2`), M3/M9/M10R are **not** exposed as regular filter entries in `MiMediaEditor.apk`; they live exclusively inside `LegendaryActivity`.

---

## 5. MediaEditor 17U `LCC` Gate (`rt.a.g()`)

- `[observed]` In `rt.a` (`rt.a$i`, backing field `rt.a.G`):
  ```java
  Build.DEVICE.equals("nezha") && SystemProperties.get("ro.theme_customize", "").equals("LCC")
  ```
  (`"nezha"` and `"LCC"` are XOR-obfuscated via `dw.b.a(...)`.)
- `[observed]` Hooking `rt.a.g() -> true` when `LEICA_ESSENTIAL` mode is active switches all 17U Leica Edition gates inside MediaEditor without spoofing global `ro.miui.build.region` or `Build.DEVICE`:
  - **`xz.k.a()`:** Exposes 17U LCC Leica filters (`filter_LCC_VIV`, `filter_LCC_NAT`, `filter_LCC_HC`, `filter_LCC_BLU`) instead of the standard Leica set (`ch0.f.a()`).
  - **`b00.d.i()` & `ye0.f.a()`:** Matches `"lcc_support_devices"` in cloud Photo/Video filter configs (`mediaeditor_filter_config_v2`).
  - **`y60.s0.a()`:** Matches `"lcc_devices"` in cloud watermark configs.
  - **`cf.y.a()`:** Uses `R.string.photo_watermark_tab_name_picture_frame` when `iz0.b.f32389b` is set.
  - **`LegendCloudManager`:** Sets `deviceType = rt.a.g() ? 1 : 0` in `CreateLegendV2TaskParams` and `PreCheckBillingProcessParam`.

---

## 6. HyperCameraMod Implementation & Verification

- **Implementation:**
  - [LegendCloudHooks.java](../../src/main/java/io/martin/hypercameramod/LegendCloudHooks.java) hooks `MediaEditorProviderForGallery.call` (always preserving `method_is_refocus_support -> false` for 14U Portrait refocus), `com.miui.mediaeditor.legendary.h$a.a()`, `ft.s` / `ft.t`, `fw.d.a()` / `hw.d.a()` (`LEGENDARY` recent-tasks tab), and `rt.a.g()` (when `LEICA_ESSENTIAL` is active).
  - **Why both `method_is_legend_available` and `method_is_xm_legend_available` must be `true` when active (`mode != OFF`):** 18PM Flutter `MIUIGallery` maps MakerNote V2 captures (written by `ExifUtils.finalizeLegend()` for M3/M9/M10R) to `SpecialType.xiaomiEssential` and blocks taps if `is_xm_legend_available` is `false`, while V1-only (`0x88b0`) captures map to `SpecialType.essentialPhoto` gated on `is_legend_available`. Setting both flags to `true` makes all Essential capsules clickable in Gallery regardless of tag version, while `h$a.a()`, `ft.t.a()`, `hw.d.a()`, and `rt.a.g()` independently control whether `LegendaryActivity` opens in 17U `Leica Essential` (`h.LEICA`, `zv.m`) or 18PM `Essential Moment` (`h.XM_LEGEND`, `zv.r`).
  - Mode resolution order: `debug.hyperlegend.mode` (`xm` | `leica` | `off`) → remote preference `legend_cloud_mode` → default `xm`.
  - [SettingsActivity.java](../../src/main/java/io/martin/hypercameramod/SettingsActivity.java) exposes **Media Editor Cloud UI** and **Force Stop Gallery & Editor**, which stops both packages before deleting `/data/data/com.miui.gallery/shared_prefs/media_editor_capabilities.xml`.
- **On-device verification (`aurora` / `1c4e4dec`, `MIUIGallery` `5.4.2.23-0920-cn`, `MiMediaEditor` `2.10.40.7`):**
  - `leica` mode (`LEICA_ESSENTIAL`):
    - Logcat confirmed `legend-cloud: hooked MediaEditorProviderForGallery.call`, `legend-cloud: hooked com.miui.mediaeditor.legendary.h$a.a() -> LEICA`, `legend-cloud: hooked ft.t.a() -> false`, `legend-cloud: hooked hw.d.a() for LEICA recent-tasks (18P-2.10.40.7)`, `legend-cloud: registered LEGENDARY recent-tasks tab (18P-2.10.40.7)`, `legend-cloud: hooked rt.a.g() -> true (17U LCC filters/watermarks & deviceType=1)`, and `MediaEditor portrait refocus enabled (jt.a.a = haotian)`.
    - After clearing `media_editor_capabilities.xml` and opening a photo in `com.miui.gallery`, Gallery regenerated the cache with both `is_legend_available="true"` and `is_xm_legend_available="true"`. Tapping the Essential capsule on both M9 and M10R photos launched `LegendaryActivity` in 17U `Leica Essential` (`zv.m`) UI.
  - `xm` mode (`ESSENTIAL_MOMENT`):
    - After setting `debug.hyperlegend.mode xm`, clearing `media_editor_capabilities.xml`, and opening a photo in `com.miui.gallery`, Gallery regenerated the cache with both `is_legend_available="true"` and `is_xm_legend_available="true"`, and tapping the capsule launched `LegendaryActivity` in 18PM `Essential Moment` (`zv.r`) UI.

---

## 7. Cloud Enhancement Server Connection Investigation (`20090002` / `20096001` / `errCode=21`)

### 7.1 Request Path & Regional Host Routing (`MiMediaEditor` `2.10.40.7`)

- `[observed]` `nm.c.f44799b` initializes the AI Cloud base URL via `nm.d.a(nm.d, nm.d$a.AI_AVATAR, "https://avatar-ai.sec.miui.com", "https://avatar-ai.engine.intl.mi.com")` (strings XOR-obfuscated via `dw.b.a`, key `-636110852` / `0xB7FC`).
- `[observed]` `nm.d.a(...)` checks `iz0.b.f32389b` (`isGlobal`) and `cloud_ai_config` (`AIConfig` → `UrlConfig("ai_avatar")`, keyed by `ro.miui.region` / `Locale`).
- `[observed]` On Xiaomi 14 Ultra Global ROM (`ro.miui.build.region=global`, `ro.miui.region=VN`, `ro.product.mod_device=aurora_global`), this resolves to **`https://sgp-ai-photo.engine.intl.miui.com`** (Singapore International cluster, `matrix-pri-alisgp.alb.xiaomi.com`).
- `[observed]` Both file upload (`wm.c`, `POST /aiPhotoCloud/api/file/upload`) and Retrofit AI services (`nm.i<T>`, including `LegendCloudManager` (`pn.a`) and `PointsCloudManager` (`dm.a`)) use `nm.c.f44799b`.
- `[observed]` `go.e` (`StsCookieUtils`) retrieves the `hyperos_sec_common` STS cookie from `AccountManager` (`com.xiaomi`), and `nm.g` attaches it as `Cookie`.

### 7.2 V1 vs V2 Pipeline Dispatch & Billing Pre-Check

- `[observed]` Because `ExifUtils.finalizeLegend()` writes MakerNote V2 (`MomentVersion >= 2`, `MomentSubMode = 1/2/3`), `lv.t0.a` (`LegendaryVersionResolver`) resolves `version = lv.s0.V2` (`s0.f38282b`).
- `[observed]` `tv.h$a.a(com.miui.mediaeditor.legendary.e, boolean, lv.s0)` dispatches:
  - `M3` (non-bokeh): local `tv.o` (no cloud request).
  - `M9` / `M10R` (`V2`): `tv.r` / `tv.k` (`extends tv.a0`, `V2RefineRenderProcess` → `EdgeCloudLegendV2Algorithm`) → `POST /aiPhotoCloud/api/legendV2/create` with `CreateLegendV2TaskParams(oaid, requestId, imgUrl, androidId, deviceName=Build.DEVICE ("aurora"), deviceType=rt.a.g()?1:0, aperture, focusX, focusY)`.
  - `M9` / `M10R` (`V1`): `tv.q` / `tv.j` (`extends tv.i`, `EdgeCloudLegendAlgorithm`) → `POST /aiPhotoCloud/api/legend/create` with `CreateLegendTaskParams(miId, oaid, requestId, imgUrl)` (no `androidId` / `deviceName` / `deviceType`).
- `[observed]` In `XM_LEGEND` (`Essential Moment`) UI, opening `LegendaryActivity` also runs `AiPointsRepository.fetchStatus()` (`am.g`) → `PointsCloudManager.preCheckBilling()` (`bm.g`) → `POST /aiPhotoCloud/api/billing/preCheck` (`PreCheckBillingParam(androidId, deviceName, deviceType, taskType="legendV2")`).

### 7.3 Root Cause of Global ROM Server Error (`errorCode: 20090002`)

- `[observed]` On `https://sgp-ai-photo.engine.intl.miui.com`, Xiaomi Account STS auth and `/aiPhotoCloud/api/file/upload` succeed (`uploadFile: result = Success(resultParams=img/legend/6725774653/...)`).
- `[observed]` Calling `POST /aiPhotoCloud/api/legendV2/create` (or `POST /aiPhotoCloud/api/billing/preCheck`) on the Singapore cluster immediately fails server-side with **`errorCode: 20090002`** and returns a raw MyBatis/MySQL exception:
  ```sql
  com.mysql.jdbc.exceptions.jdbc4.MySQLSyntaxErrorException:
  Table 'ai_platform.ai_billing_record' doesn't exist
  ### The error may exist in com/xiaomi/hyperos/aise/aiphotocloudservicecore/mapper/billing/AiBillingRecordMapper.java
  ### SQL: SELECT COUNT( * ) AS total FROM ai_billing_record
           WHERE (android_id = ? AND biz_type = ? AND deduct_type = ? AND refund_status = ? AND create_time >= ?)
  ```
- `[observed]` The Singapore international AI cluster simply does not have the `ai_platform.ai_billing_record` schema migrated/deployed yet for `legendV2` and `billing/preCheck`.

### 7.4 Empirical Live Test Matrix (`aurora` / `1c4e4dec`, `MiMediaEditor 2.10.40.7`)

Live tests performed using temporary `debug.hyperlegend.cloud` debug hooks (reverted after testing so no experimental hooks remain in production code):

| Test | Server | Endpoint / Mode | Auth & Upload | Result / Observed Error & UI |
|---|---|---|---|---|
| **Baseline (stock Global)** | `sgp-ai-photo.engine.intl.miui.com` | V2 (`legendV2/create`, M9, `LEICA`) | OK | `errorCode=20090002` — server MySQL crash: `Table 'ai_platform.ai_billing_record' doesn't exist` |
| **Option 1 (`V1` on SGP via `tv.h$a.a`)** | `sgp-ai-photo.engine.intl.miui.com` | V1 (`legend/create`, M10R) | OK | Task created (`isV2=false`), then worker returned `errCode=21`: `This photo isn't supported` |
| **Option 2 (`CN` cluster via `nm.d.a`, `LEICA`)** | `avatar-ai.sec.miui.com` | V2 (`legendV2/create`, M9) | Global Xiaomi Account STS auth & upload OK (~53 ms) | `ai_billing_record` exists; returned `errorCode=20096001`: `Your free quota has been used up` (`deviceName=aurora`, `deviceType=1`) |
| **Option 2 (`CN` cluster via `nm.d.a`, `XM_LEGEND`)** | `avatar-ai.sec.miui.com` | `billing/preCheck` (M9) | OK | Succeeded cleanly (no server crash); UI showed **"This will cost 100 points"** under **Enhance** |
| **Combo (`CN` + `V1`)** | `avatar-ai.sec.miui.com` | V1 (`legend/create`, M9) | OK | Task created, polled to `progress: 0.92`, then failed with `errCode=21`: `This photo isn't supported` |

### 7.5 Key Conclusions

- Global Xiaomi Accounts authenticate cleanly against CN (`https://avatar-ai.sec.miui.com`), eliminating the SGP `20090002` database crash and making `billing/preCheck` work cleanly.
- On CN V2, Xiaomi enforces server-side quota/billing (`20096001: Your free quota has been used up` / `100 points`) tied to `android_id` / `deviceName` (`aurora` has no free V2 entitlement) and CN AI-Points balance. `HyperCameraMod` intentionally does **not** spoof device identity or bypass server-side billing/entitlement checks.
- On V1 (`legend/create`), both SGP and CN accept task creation (CN reaches `progress: 0.92`), then fail with `errCode=21` (`This photo isn't supported`) — `[inferred]` likely server-side EXIF/MakerNote validation (e.g. V2 MakerNote tags, EXIF `Model`, or missing V1-specific subimage/metadata layout expected by the V1 worker).
- On-device capture already renders the authentic 17U/18PM M3/M9/M10R look locally via `EssentialProcessor` at capture time; cloud enhancement is only needed for optional post-capture cloud refinement.

---

## 8. Follow-Up Reminder — Revisit Cloud Enhancement Later

> [!IMPORTANT]
> **Reminder to revisit this issue later:** MediaEditor cloud enhancement (`M9` / `M10R`) currently fails on Global ROMs (`20090002`) because Xiaomi's Singapore cluster lacks `ai_platform.ai_billing_record`, while CN (`avatar-ai.sec.miui.com`) enforces `20096001` / 100 AI-Points on V2 and rejects our captures with `errCode=21` on V1.

- [ ] **Re-test Singapore cluster (`sgp-ai-photo.engine.intl.miui.com`)** in future HyperOS / MediaEditor updates to check whether Xiaomi deploys `ai_platform.ai_billing_record` and enables global `legendV2` / `billing/preCheck`.
- [x] **Optional CN AI-Cloud routing toggle in Settings** (`static-verified`, pending live device test): `legend_cloud_cn_host` (prop fallback `debug.hyperlegend.cn_host=1`) hooks `nm.d.a` (`AI_AVATAR`) in `LegendCloudHooks.java` to route to `https://avatar-ai.sec.miui.com` for users who hold CN AI-Points and want to avoid SGP's `20090002` SQL crash. Note: CN V2 entitlement is still server-checked against `deviceName`/`androidId` (e.g. `nezha`/`madrid` vs `aurora` — device spoofing might allow V2 entitlement, though `HyperCameraMod` intentionally does not spoof device identity or bypass billing).
- [ ] **Investigate V1 worker `errCode=21` (`This photo isn't supported`)** on `/aiPhotoCloud/api/legend/create` (which reached `progress: 0.92` on CN): compare a real 17U V1 Essential capture's EXIF/MakerNote/XMP/subimage structure against `EssentialProcessor` output (note that 18P/17U MakerNote V2 vs V1 `0x88b0`-only files may differ).
- [ ] **Test hooks reference:** Keep `LegendCloudHooks.java` clean in production for now; when revisiting, the hook points in `MiMediaEditor 2.10.40.7` are `nm.d.a(nm.d, nm.d$a, String, String)` (for CN host) and `tv.h$a.a(com.miui.mediaeditor.legendary.e, boolean, lv.s0)` (for V1 dispatch).
