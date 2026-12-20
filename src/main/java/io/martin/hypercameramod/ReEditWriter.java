package io.martin.hypercameramod;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Builds Xiaomi re-edit data ({@code ReEditDataBeanMsg}) for JPEGs so Gallery/MediaEditor can
 * reopen the adjustment non-destructively. Layout mirrors camera 6.8
 * ({@code jpegrAggrPlugin::processFullLinkEditableJpeg}, docs/hal-backport/28 section 3):
 *
 * <pre>
 * ReEditDataBeanMsg { f3 presetData { f1 images[0] = clean JPEG, f2 opList[0] = BizOpBeanMsg } }
 * BizOpBeanMsg { f1 "filter", f2 "1.0", f3 FilterBeanMsg, f11 "micamera" }
 * FilterBeanMsg { f1 filterId, f2 progress, f3 renderType, f4 colorParam, f5 "APPLY_FILTER",
 *                 f8 miCamStyle }
 * </pre>
 *
 * The payload is inserted right after the primary JPEG's EOI ({@code FF D9}) and before any
 * trailing subimages / MotionPhoto MP4 bytes; XMP gets {@code micamedit:version/offset/len} where
 * {@code offset = payload.length + trailerLen} (EOF-relative distance to the payload start) and
 * {@code len = payload.length}, matching {@code MiMediaEditor 2.10.40.7} ({@code o5.a},
 * {@code r5.d}, {@code r5.h}).
 */
public final class ReEditWriter {
    private static final String TAG = "HCM-ReEdit";
    private static final String NS = "http://ns.xiaomi.com/photos/1.0/camera/reedit";
    private static final byte[] XMP_HEADER =
            "http://ns.adobe.com/xap/1.0/\0".getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] EXIF_HEADER = {'E', 'x', 'i', 'f', 0, 0};

    private ReEditWriter() {}

    /** Enabled by default; disable with {@code setprop camera.feature.reedit 0}. */
    public static boolean enabled() {
        try {
            Class<?> c = Class.forName("android.os.SystemProperties");
            String val = (String) c.getMethod("get", String.class, String.class)
                    .invoke(null, "camera.feature.reedit", "1");
            return !"0".equals(val);
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * Returns the byte offset immediately after the primary JPEG's EOI marker ({@code FF D9}),
     * properly skipping stuffed bytes ({@code FF 00}), restart markers ({@code D0..D7}), and
     * fill bytes ({@code FF FF ...}). Falls back to {@code jpeg.length} if not found.
     */
    public static int findPrimaryEoiEnd(byte[] jpeg) {
        if (jpeg == null || jpeg.length < 4
                || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
            return jpeg == null ? 0 : jpeg.length;
        }
        int i = 2;
        int sosDataStart = -1;
        while (i + 1 < jpeg.length) {
            if ((jpeg[i] & 0xFF) != 0xFF) {
                return jpeg.length;
            }
            while (i + 1 < jpeg.length && (jpeg[i + 1] & 0xFF) == 0xFF) {
                i++;
            }
            if (i + 1 >= jpeg.length) {
                return jpeg.length;
            }
            int marker = jpeg[i + 1] & 0xFF;
            if (marker == 0xD9) {
                return i + 2;
            }
            if (marker == 0xD8 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                i += 2;
                continue;
            }
            if (i + 4 > jpeg.length) {
                return jpeg.length;
            }
            int len = ((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF);
            if (len < 2 || i + 2 + len > jpeg.length) {
                return jpeg.length;
            }
            if (marker == 0xDA) {
                sosDataStart = i + 2 + len;
                break;
            }
            i += 2 + len;
        }
        if (sosDataStart < 0) {
            return jpeg.length;
        }
        int p = sosDataStart;
        while (p + 1 < jpeg.length) {
            if ((jpeg[p] & 0xFF) == 0xFF) {
                int next = jpeg[p + 1] & 0xFF;
                if (next == 0xFF) {
                    p++;
                    continue;
                }
                if (next == 0xD9) {
                    return p + 2;
                }
                p += 2;
                continue;
            }
            p++;
        }
        return jpeg.length;
    }

    /** Script describing the Legendary look so MediaEditor can re-render it. */
    public static String scriptFor(int legend) {
        return "@CubeLutEffect;cube_strength=1.0;lut_type=0;"
                + "@@StyleAdjustEffect;Algos=0;SharpenIntensity=0.0;ContrastIntensity=0.0;"
                + "SaturationIntensity=" + (legend == 2 ? "-1.0" : "0.0") + ";Temperature=0.0;"
                + "Tint=0.0;Grain=0.0;VignetteIntensity=0.0";
    }

    public static String styleName(int legend) {
        return legend == 1 ? "M9" : legend == 2 ? "M3" : legend == 3 ? "M10R" : "";
    }

    /**
     * @param processed JPEG with EXIF/XMP already finalised (may include trailing MotionPhoto /
     *                  depthmap data after the primary EOI)
     * @param clean     the unprocessed capture, stored (primary JPEG only) as {@code images[0]}
     */
    public static byte[] append(byte[] processed, byte[] clean, int filterId, String script,
                                String style) {
        if (processed == null || clean == null || processed.length < 4 || clean.length < 4
                || (processed[0] & 0xFF) != 0xFF || (processed[1] & 0xFF) != 0xD8
                || (clean[0] & 0xFF) != 0xFF || (clean[1] & 0xFF) != 0xD8) {
            return processed;
        }
        try {
            int cleanEnd = findPrimaryEoiEnd(clean);
            byte[] cleanPrimary = (cleanEnd < clean.length)
                    ? Arrays.copyOf(clean, cleanEnd) : clean;

            int primaryEnd = findPrimaryEoiEnd(processed);
            byte[] primary = (primaryEnd < processed.length)
                    ? Arrays.copyOf(processed, primaryEnd) : processed;
            int trailerLen = processed.length - primaryEnd;

            String safeStyle = style == null ? "" : style;
            byte[] filter = cat(
                    varint(1, filterId), varint(2, 100), str(3, "513"), str(4, script),
                    str(5, "APPLY_FILTER"), safeStyle.isEmpty() ? new byte[0] : str(8, safeStyle));
            byte[] op = cat(str(1, "filter"), str(2, "1.0"), bytes(3, filter), str(11, "micamera"));
            byte[] preset = cat(bytes(1, cleanPrimary), bytes(2, op));
            byte[] payload = bytes(3, preset);

            int offset = payload.length + trailerLen;
            int len = payload.length;
            byte[] xmpd = ("  <rdf:Description rdf:about=\"\" xmlns:micamedit=\"" + NS + "\"\n"
                    + "    micamedit:version=\"1\" micamedit:offset=\"" + offset
                    + "\" micamedit:len=\"" + len + "\"/>\n")
                    .getBytes(StandardCharsets.UTF_8);
            byte[] withXmp = upsertXmp(primary, xmpd);
            if (withXmp == null) {
                return processed;
            }
            byte[] flagged = ExifUtils.setReEditFlag(withXmp);
            ByteArrayOutputStream out =
                    new ByteArrayOutputStream(flagged.length + payload.length + trailerLen);
            out.write(flagged, 0, flagged.length);
            out.write(payload, 0, payload.length);
            if (trailerLen > 0) {
                out.write(processed, primaryEnd, trailerLen);
            }
            return out.toByteArray();
        } catch (Throwable t) {
            Log.w(TAG, "re-edit append failed: " + t);
            return processed;
        }
    }

    private static byte[] upsertXmp(byte[] jpeg, byte[] desc) {
        int insertAfterExif = 2;
        int i = 2;
        while (i + 4 <= jpeg.length && (jpeg[i] & 0xFF) == 0xFF) {
            int marker = jpeg[i + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) {
                break;
            }
            int len = ((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF);
            if (len < 2 || i + len + 2 > jpeg.length) {
                break;
            }
            if (marker == 0xE1 && hasPrefix(jpeg, i + 4, EXIF_HEADER, len - 2)) {
                insertAfterExif = i + len + 2;
            } else if (marker == 0xE1 && hasPrefix(jpeg, i + 4, XMP_HEADER, len - 2)) {
                int ps = i + 4 + XMP_HEADER.length;
                String x = new String(jpeg, ps, len - 2 - XMP_HEADER.length, StandardCharsets.UTF_8);
                if (x.contains(NS)) {
                    return jpeg;
                }
                int end = x.lastIndexOf("</rdf:RDF>");
                if (end < 0) {
                    return null;
                }
                byte[] np = (x.substring(0, end) + new String(desc, StandardCharsets.UTF_8)
                        + x.substring(end)).getBytes(StandardCharsets.UTF_8);
                int nl = 2 + XMP_HEADER.length + np.length;
                if (nl > 0xFFFF) {
                    return null;
                }
                ByteArrayOutputStream o = new ByteArrayOutputStream(jpeg.length + desc.length);
                o.write(jpeg, 0, i);
                o.write(0xFF);
                o.write(0xE1);
                o.write((nl >> 8) & 0xFF);
                o.write(nl & 0xFF);
                o.write(XMP_HEADER, 0, XMP_HEADER.length);
                o.write(np, 0, np.length);
                int after = i + 2 + len;
                o.write(jpeg, after, jpeg.length - after);
                return o.toByteArray();
            }
            i += len + 2;
        }

        // No existing XMP APP1 — create one right after EXIF APP1 (or after SOI).
        String fullXmp = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"Adobe XMP Core 5.1.2\">\n"
                + " <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n"
                + new String(desc, StandardCharsets.UTF_8)
                + " </rdf:RDF>\n"
                + "</x:xmpmeta>";
        byte[] payload = fullXmp.getBytes(StandardCharsets.UTF_8);
        int segLen = 2 + XMP_HEADER.length + payload.length;
        if (segLen > 0xFFFF) {
            return null;
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream(jpeg.length + segLen + 2);
        o.write(jpeg, 0, insertAfterExif);
        o.write(0xFF);
        o.write(0xE1);
        o.write((segLen >> 8) & 0xFF);
        o.write(segLen & 0xFF);
        o.write(XMP_HEADER, 0, XMP_HEADER.length);
        o.write(payload, 0, payload.length);
        o.write(jpeg, insertAfterExif, jpeg.length - insertAfterExif);
        return o.toByteArray();
    }

    private static boolean hasPrefix(byte[] data, int off, byte[] prefix, int avail) {
        if (avail < prefix.length || off + prefix.length > data.length) {
            return false;
        }
        for (int k = 0; k < prefix.length; k++) {
            if (data[off + k] != prefix[k]) {
                return false;
            }
        }
        return true;
    }

    private static byte[] varint(int field, long v) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        writeVar(o, (long) field << 3);
        writeVar(o, v);
        return o.toByteArray();
    }

    private static byte[] str(int field, String s) {
        return bytes(field, s.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] bytes(int field, byte[] b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(b.length + 8);
        writeVar(o, ((long) field << 3) | 2);
        writeVar(o, b.length);
        o.write(b, 0, b.length);
        return o.toByteArray();
    }

    private static void writeVar(ByteArrayOutputStream o, long v) {
        while ((v & ~0x7FL) != 0) {
            o.write((int) ((v & 0x7F) | 0x80));
            v >>>= 7;
        }
        o.write((int) v);
    }

    private static byte[] cat(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) {
            o.write(p, 0, p.length);
        }
        return o.toByteArray();
    }
}
