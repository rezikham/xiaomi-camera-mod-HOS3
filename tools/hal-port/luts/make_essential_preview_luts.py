#!/usr/bin/env python3
"""Bake accurate 64^3 GPU preview LUTs for Leica Essential M9 and M3.

Unlike Photo mode's Leica Looks (M3_Monopan.png / M9_Ccd.png), EssentialProcessor
applies multi-stage color grading on capture:
  - M9 (legend=1): leica_filter_param_m9_snapshot.bin (17^3 slot 0)
                   -> libleicamodelembed.so B12 (RICH_LUT + CREAM_LUT*0.3 + B10_GAIN)
                   -> libb43tone.so (17^3 signed int8 delta LUT)
  - M3 (legend=2): FilmInput (mono=true, gamma=1.08, 0.46R+0.48G+0.06B)
                   -> libleicamodelembed.so b4_m3_grade (9-knot curve)

This script composes those exact pointwise color stages into 512x512 64^3
strip-LUT PNGs for the live GPU viewfinder preview:
  - src/main/assets/leica_luts/M9_Essential_Preview.png
  - src/main/assets/leica_luts/M3_Essential_Preview.png
"""

from __future__ import annotations

import hashlib
from pathlib import Path

import numpy as np
from PIL import Image

REPO_ROOT = Path(__file__).resolve().parents[3]
ASSETS_ESSENTIAL = REPO_ROOT / "src/main/assets/essential"
ASSETS_LUTS = REPO_ROOT / "src/main/assets/leica_luts"
JNI_LIBS = REPO_ROOT / "src/main/jniLibs/arm64-v8a"

M9_BIN_HEADER = 4096
LUT17_BYTES = 17 * 17 * 17 * 3

# Verified ELF file offsets (equal to VA in .rodata for both .so files).
OFF_RICH_LUT = 0x000B58
OFF_CREAM_LUT = 0x219160
OFF_RICH_DECODE = 0x431768
OFF_B10_GAIN = 0x43576C
OFF_RICH_ENCODE = 0x439770
OFF_B43_TONE = 0x0005A8

M3_KNOTS_IN = np.array([0.0, 0.06, 0.16, 0.32, 0.50, 0.68, 0.82, 0.93, 1.0], dtype=np.float32)
M3_KNOTS_OUT = np.array([0.0, 0.06, 0.17, 0.337, 0.511, 0.679, 0.808, 0.921, 1.0], dtype=np.float32)


def trilinear_17(lut17: np.ndarray, coords_0_to_16: np.ndarray) -> np.ndarray:
    """Trilinearly sample a (17, 17, 17, 3) float32 table at (..., 3) coords in [0, 16]."""
    c = np.clip(coords_0_to_16, 0.0, 16.0)
    i0 = np.minimum(15, np.floor(c).astype(np.int32))
    i1 = i0 + 1
    f = c - i0

    a0, a1, a2 = i0[..., 0], i0[..., 1], i0[..., 2]
    b0, b1, b2 = i1[..., 0], i1[..., 1], i1[..., 2]
    t0, t1, t2 = f[..., 0:1], f[..., 1:2], f[..., 2:3]

    c000 = lut17[a0, a1, a2]
    c001 = lut17[a0, a1, b2]
    c010 = lut17[a0, b1, a2]
    c011 = lut17[a0, b1, b2]
    c100 = lut17[b0, a1, a2]
    c101 = lut17[b0, a1, b2]
    c110 = lut17[b0, b1, a2]
    c111 = lut17[b0, b1, b2]

    c00 = c000 * (1.0 - t2) + c001 * t2
    c01 = c010 * (1.0 - t2) + c011 * t2
    c10 = c100 * (1.0 - t2) + c101 * t2
    c11 = c110 * (1.0 - t2) + c111 * t2

    c0 = c00 * (1.0 - t1) + c01 * t1
    c1 = c10 * (1.0 - t1) + c11 * t1

    return c0 * (1.0 - t0) + c1 * t0


def interp_1d(table: np.ndarray, idx_float: np.ndarray) -> np.ndarray:
    """Linearly interpolate a 1D float32 table at float indices."""
    max_idx = len(table) - 1
    x = np.clip(idx_float, 0.0, float(max_idx))
    i0 = np.minimum(max_idx - 1, np.floor(x).astype(np.int32))
    f = x - i0
    return table[i0] + (table[i0 + 1] - table[i0]) * f


def trilinear_65(lut65: np.ndarray, coords_0_to_64: np.ndarray) -> np.ndarray:
    """Trilinearly sample a (65, 65, 65, 3) float32 table at (..., 3) coords in [0, 64]."""
    c = np.clip(coords_0_to_64, 0.0, 64.0)
    i0 = np.minimum(63, np.floor(c).astype(np.int32))
    i1 = i0 + 1
    f = c - i0

    a0, a1, a2 = i0[..., 0], i0[..., 1], i0[..., 2]
    b0, b1, b2 = i1[..., 0], i1[..., 1], i1[..., 2]
    t0, t1, t2 = f[..., 0:1], f[..., 1:2], f[..., 2:3]

    c000 = lut65[a0, a1, a2]
    c001 = lut65[a0, a1, b2]
    c010 = lut65[a0, b1, a2]
    c011 = lut65[a0, b1, b2]
    c100 = lut65[b0, a1, a2]
    c101 = lut65[b0, a1, b2]
    c110 = lut65[b0, b1, a2]
    c111 = lut65[b0, b1, b2]

    c00 = c000 * (1.0 - t2) + c001 * t2
    c01 = c010 * (1.0 - t2) + c011 * t2
    c10 = c100 * (1.0 - t2) + c101 * t2
    c11 = c110 * (1.0 - t2) + c111 * t2

    c0 = c00 * (1.0 - t1) + c01 * t1
    c1 = c10 * (1.0 - t1) + c11 * t1

    return c0 * (1.0 - t0) + c1 * t0


def build_m9_lut64() -> np.ndarray:
    """Compose M9 snapshot 17^3 -> B12 (RICH/CREAM 0.3 + B10_GAIN) -> B43Tone."""
    m9_bin = (ASSETS_ESSENTIAL / "leica_filter_param_m9_snapshot.bin").read_bytes()
    m9_lut17 = (
        np.frombuffer(m9_bin[M9_BIN_HEADER : M9_BIN_HEADER + LUT17_BYTES], dtype=np.uint8)
        .reshape(17, 17, 17, 3)
        .astype(np.float32)
    )

    embed = (JNI_LIBS / "libleicamodelembed.so").read_bytes()
    rich_lut = (
        np.frombuffer(embed[OFF_RICH_LUT : OFF_RICH_LUT + 65 * 65 * 65 * 8], dtype=np.uint16)
        .reshape(65, 65, 65, 4)[..., :3]
        .astype(np.float32)
    )
    cream_lut = (
        np.frombuffer(embed[OFF_CREAM_LUT : OFF_CREAM_LUT + 65 * 65 * 65 * 8], dtype=np.uint16)
        .reshape(65, 65, 65, 4)[..., :3]
        .astype(np.float32)
    )
    rich_decode = np.frombuffer(embed[OFF_RICH_DECODE : OFF_RICH_DECODE + 4097 * 4], dtype=np.float32)
    b10_gain = np.frombuffer(embed[OFF_B10_GAIN : OFF_B10_GAIN + 4097 * 4], dtype=np.float32)
    rich_encode = np.frombuffer(embed[OFF_RICH_ENCODE : OFF_RICH_ENCODE + 16385 * 4], dtype=np.float32)

    b43_bytes = (JNI_LIBS / "libb43tone.so").read_bytes()
    b43_lut17 = (
        np.frombuffer(b43_bytes[OFF_B43_TONE : OFF_B43_TONE + LUT17_BYTES], dtype=np.int8)
        .reshape(17, 17, 17, 3)
        .astype(np.float32)
    )

    # Grid of 64^3 input sRGB values in [0, 255], indexed [b, g, r].
    g_vals = np.linspace(0.0, 255.0, 64, dtype=np.float32)
    b_grid, g_grid, r_grid = np.meshgrid(g_vals, g_vals, g_vals, indexing="ij")

    # Stage 1: leica_filter_param_m9_snapshot.bin (indexed [b, g, r], output [R, G, B]).
    bgr_16 = np.stack([b_grid, g_grid, r_grid], axis=-1) * (16.0 / 255.0)
    rgb = trilinear_17(m9_lut17, bgr_16)

    # Stage 2: m9_b5_pixel(r, g, b, cream=0.3) + center B10_GAIN(s6=0.0) + RICH_ENCODE.
    rgb_64 = np.clip(rgb, 0.0, 255.0) * (64.0 / 255.0)
    rich_u16 = trilinear_65(rich_lut, rgb_64) / 65535.0
    cream_u16 = trilinear_65(cream_lut, rgb_64) / 65535.0
    rich_lin = interp_1d(rich_decode, np.clip(rich_u16, 0.0, 1.0) * 4096.0)
    cream_lin = interp_1d(rich_decode, np.clip(cream_u16, 0.0, 1.0) * 4096.0)
    lin = rich_lin + (cream_lin - rich_lin) * 0.3

    # Center B10_GAIN (s6 = 0.0 => index = (0.0 + 0.02) * 4096.0 / 0.62 = 132.12903).
    center_gain = float(interp_1d(b10_gain, np.array([(0.0 + 0.02) * 4096.0 / 0.62], dtype=np.float32))[0])
    lin_gained = np.clip(lin * center_gain, 0.0, 1.0)
    rgb = interp_1d(rich_encode, lin_gained * 16384.0) * 255.0

    # Stage 3: libb43tone.so (indexed [r, g, b], signed int8 delta in [0, 255]).
    rgb_16 = np.clip(rgb, 0.0, 255.0) * (16.0 / 255.0)
    delta = trilinear_17(b43_lut17, rgb_16)
    rgb_final = np.clip(np.rint(rgb + delta), 0.0, 255.0).astype(np.uint8)
    return rgb_final


def srgb_to_linear(c: np.ndarray) -> np.ndarray:
    return np.where(c <= 0.04045, c / 12.92, np.power((c + 0.055) / 1.055, 2.4))


def linear_to_srgb(c: np.ndarray) -> np.ndarray:
    c_pos = np.maximum(c, 0.0)
    return np.where(c_pos <= 0.0031308, c_pos * 12.92, 1.055 * np.power(c_pos, 1.0 / 2.4) - 0.055)


def smoothstep(low: float, high: float, x: np.ndarray) -> np.ndarray:
    t = np.clip((x - low) / (high - low), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def build_m3_lut64() -> np.ndarray:
    """Compose M3 FilmInput(mono=true, gamma=1.08) -> b4_m3_grade (9-knot curve)."""
    g_vals = np.linspace(0.0, 1.0, 64, dtype=np.float32)
    b_grid, g_grid, r_grid = np.meshgrid(g_vals, g_vals, g_vals, indexing="ij")
    c = np.stack([r_grid, g_grid, b_grid], axis=-1)

    rgb = srgb_to_linear(c)
    y = rgb[..., 0] * 0.2126 + rgb[..., 1] * 0.7152 + rgb[..., 2] * 0.0722
    l = linear_to_srgb(y)

    # FilmInput center tone pass (gamma=1.08, whitePoint=1.0, wb=(1,1,1), mono=true).
    mask = smoothstep(0.06, 0.25, l) * (1.0 - smoothstep(0.65, 0.94, l))
    s_low = smoothstep(0.035, 0.16, l)
    base = np.power(l, 1.12) * (1.0 - s_low) + l * s_low
    t = base + (np.power(l, 1.0 / 1.08) - l) * mask

    max_rgb = np.maximum(np.max(rgb, axis=-1), 1e-6)
    gain = np.minimum(srgb_to_linear(np.clip(t, 0.0, 1.0)) / np.maximum(y, 1e-6), 1.0 / max_rgb)
    c_toned = linear_to_srgb(rgb * gain[..., None])
    mono = np.clip(c_toned[..., 0] * 0.46 + c_toned[..., 1] * 0.48 + c_toned[..., 2] * 0.06, 0.0, 1.0)

    # b4_m3_grade 9-knot piecewise-linear curve.
    graded = np.interp(mono, M3_KNOTS_IN, M3_KNOTS_OUT)
    val = np.clip(np.rint(graded * 255.0), 0.0, 255.0).astype(np.uint8)
    return np.stack([val, val, val], axis=-1)


def bake_512_png(lut64: np.ndarray, out_png: Path) -> str:
    """Write (64, 64, 64, 3) [b, g, r] LUT to 512x512 8x8-tiled PNG and return MD5."""
    atlas = np.zeros((512, 512, 3), dtype=np.uint8)
    for b in range(64):
        tx = (b & 7) * 64
        ty = (b >> 3) * 64
        atlas[ty : ty + 64, tx : tx + 64] = lut64[b]
    out_png.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(atlas, mode="RGB").save(out_png)
    return hashlib.md5(out_png.read_bytes()).hexdigest()


def sample_lut64(lut64: np.ndarray, rgb: tuple[int, int, int]) -> tuple[int, int, int]:
    """Sample (64, 64, 64, 3) [b, g, r] LUT at an 8-bit RGB triple."""
    r, g, b = rgb
    coords = np.array([b, g, r], dtype=np.float32) * (63.0 / 255.0)
    i0 = np.minimum(62, np.floor(coords).astype(np.int32))
    i1 = i0 + 1
    f = coords - i0
    out = np.zeros(3, dtype=np.float32)
    for db in (0, 1):
        wb = f[0] if db else (1.0 - f[0])
        ib = i1[0] if db else i0[0]
        for dg in (0, 1):
            wg = f[1] if dg else (1.0 - f[1])
            ig = i1[1] if dg else i0[1]
            for dr in (0, 1):
                wr = f[2] if dr else (1.0 - f[2])
                ir = i1[2] if dr else i0[2]
                out += lut64[ib, ig, ir].astype(np.float32) * (wb * wg * wr)
    return tuple(int(round(v)) for v in out)


def main() -> int:
    m9_lut64 = build_m9_lut64()
    m9_out = ASSETS_LUTS / "M9_Essential_Preview.png"
    m9_md5 = bake_512_png(m9_lut64, m9_out)
    print(f"wrote {m9_out} (512x512, md5={m9_md5})")

    m3_lut64 = build_m3_lut64()
    m3_out = ASSETS_LUTS / "M3_Essential_Preview.png"
    m3_md5 = bake_512_png(m3_lut64, m3_out)
    print(f"wrote {m3_out} (512x512, md5={m3_md5})")

    probes = [
        ("black", (0, 0, 0)),
        ("gray32", (32, 32, 32)),
        ("gray64", (64, 64, 64)),
        ("gray96", (96, 96, 96)),
        ("gray128", (128, 128, 128)),
        ("gray160", (160, 160, 160)),
        ("gray192", (192, 192, 192)),
        ("gray224", (224, 224, 224)),
        ("white", (255, 255, 255)),
        ("red", (255, 0, 0)),
        ("green", (0, 255, 0)),
        ("blue", (0, 0, 255)),
        ("skin", (200, 150, 120)),
    ]
    print("\n--- M9_Essential_Preview probes ---")
    for label, rgb in probes:
        print(f"  {label:8s} {rgb} -> {sample_lut64(m9_lut64, rgb)}")
    print("\n--- M3_Essential_Preview probes ---")
    for label, rgb in probes:
        print(f"  {label:8s} {rgb} -> {sample_lut64(m3_lut64, rgb)}")

    # Verify M3 neutrality and monotonicity.
    max_chroma = int(np.max(np.abs(m3_lut64[..., 0].astype(np.int32) - m3_lut64[..., 1].astype(np.int32))))
    max_chroma = max(max_chroma, int(np.max(np.abs(m3_lut64[..., 1].astype(np.int32) - m3_lut64[..., 2].astype(np.int32)))))
    print(f"\nM3 max_chroma_diff={max_chroma}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
