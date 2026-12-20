package io.martin.hypercameramod;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaScannerConnection;
import android.os.SystemClock;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * App-side Palette & Parameters (@StyleAdjustEffect) capture renderer using Camera's bundled
 * {@code com.xiaomi.milab.filtersdk.CandySDK} ({@code libMiFilterSDK.so}).
 *
 * <p>Used on devices without HAL {@code com.xiaomi.plugin.filter.so} (e.g. {@code thor},
 * {@code ishtar}) so saved JPEGs match the live viewfinder preview 1:1.
 */
public final class PaletteProcessor {

    private static final String TAG = "HCM-Palette";
    /** VideoFormat enum value for RGBA_8888 Bitmap (CreateIOTarget w3=4 -> AHardwareBuffer format 1 R8G8B8A8_UNORM). */
    private static final int VIDEO_FORMAT_RGBA = 5;

    public static final ThreadLocal<Boolean> IN_APP_CANDY = new ThreadLocal<>();

    private static final ExecutorService GL_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "hcm-palette-gl");
        t.setDaemon(true);
        return t;
    });

    // Accessed exclusively on GL_EXECUTOR.
    private static Object cachedCandy;
    private static boolean cachedCandyConfigured;
    private static Method cachedConfigMethod;
    private static Method cachedUpdateMethod;
    private static Method cachedProcessMethod;
    private static Method cachedReleaseMethod;

    private PaletteProcessor() {}

    public static byte[] applyStyleAdjustBytes(
            byte[] srcBytes, String styleClause, ClassLoader cameraLoader) {
        if (srcBytes == null || srcBytes.length < 50_000
                || (srcBytes[0] & 0xFF) != 0xFF || (srcBytes[1] & 0xFF) != 0xD8
                || styleClause == null || styleClause.isEmpty() || cameraLoader == null) {
            return null;
        }
        long startMs = SystemClock.elapsedRealtime();
        Bitmap bm = null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inMutable = true;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            bm = BitmapFactory.decodeByteArray(srcBytes, 0, srcBytes.length, opts);
            if (bm == null) {
                Log.w(TAG, "decodeByteArray returned null");
                return null;
            }
            if (!bm.isMutable() || bm.getConfig() != Bitmap.Config.ARGB_8888) {
                Bitmap copy = bm.copy(Bitmap.Config.ARGB_8888, true);
                bm.recycle();
                bm = copy;
                if (bm == null) {
                    Log.w(TAG, "ARGB_8888 mutable copy failed");
                    return null;
                }
            }

            final Bitmap targetBm = bm;
            final int w = targetBm.getWidth();
            final int h = targetBm.getHeight();
            GL_EXECUTOR.submit(() -> {
                IN_APP_CANDY.set(Boolean.TRUE);
                try {
                    if (cachedCandy == null) {
                        Class<?> candyCls = Class.forName("com.xiaomi.milab.filtersdk.CandySDK",
                                false, cameraLoader);
                        Constructor<?> ctor = candyCls.getConstructor(int.class);
                        cachedConfigMethod = candyCls.getMethod("a", String.class);
                        cachedUpdateMethod = candyCls.getMethod("i", String.class);
                        cachedProcessMethod = candyCls.getMethod("c", Object.class, float[].class);
                        cachedReleaseMethod = candyCls.getMethod("e");
                        cachedCandy = ctor.newInstance(VIDEO_FORMAT_RGBA);
                        cachedCandyConfigured = false;
                    }
                    if (!cachedCandyConfigured) {
                        cachedConfigMethod.invoke(cachedCandy, styleClause);
                        cachedCandyConfigured = true;
                    } else {
                        cachedUpdateMethod.invoke(cachedCandy, styleClause);
                    }
                    cachedProcessMethod.invoke(cachedCandy, targetBm,
                            new float[]{0f, 0f, (float) w, (float) h});
                } catch (Throwable t) {
                    if (cachedCandy != null && cachedReleaseMethod != null) {
                        try {
                            cachedReleaseMethod.invoke(cachedCandy);
                        } catch (Throwable ignored) {
                        }
                    }
                    cachedCandy = null;
                    cachedCandyConfigured = false;
                    throw new RuntimeException(t);
                } finally {
                    IN_APP_CANDY.remove();
                }
                return null;
            }).get();

            byte[] newThumbBytes = null;
            int[] thumbSlot = ExifUtils.findExifThumbnailSlot(srcBytes);
            if (thumbSlot != null) {
                Bitmap thumbBm = null;
                try {
                    thumbBm = Bitmap.createScaledBitmap(bm, thumbSlot[4], thumbSlot[5], true);
                    for (int q : new int[]{85, 70, 55, 40}) {
                        ByteArrayOutputStream tBaos = new ByteArrayOutputStream(thumbSlot[1]);
                        if (thumbBm.compress(Bitmap.CompressFormat.JPEG, q, tBaos)
                                && tBaos.size() <= thumbSlot[1]) {
                            newThumbBytes = tBaos.toByteArray();
                            break;
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (thumbBm != null && thumbBm != bm && !thumbBm.isRecycled()) {
                        thumbBm.recycle();
                    }
                }
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream(srcBytes.length);
            if (!bm.compress(Bitmap.CompressFormat.JPEG, 96, baos)) {
                Log.w(TAG, "JPEG compress failed");
                return null;
            }
            bm.recycle();
            bm = null;

            byte[] outBytes = preserveJpegMetadata(srcBytes, baos.toByteArray());
            if (newThumbBytes != null) {
                int[] outSlot = ExifUtils.findExifThumbnailSlot(outBytes);
                ExifUtils.overwriteExifThumbnailInPlace(outBytes, outSlot, newThumbBytes);
            }
            if (ReEditWriter.enabled()) {
                outBytes = ReEditWriter.append(outBytes, srcBytes, 1, styleClause, "");
            }
            Log.i(TAG, "applied " + styleClause + " (" + w + "x" + h + ") in "
                    + (SystemClock.elapsedRealtime() - startMs) + " ms");
            return outBytes;
        } catch (Throwable t) {
            Log.w(TAG, "applyStyleAdjustBytes failed: " + t);
            return null;
        } finally {
            if (bm != null && !bm.isRecycled()) {
                bm.recycle();
            }
        }
    }

    public static boolean applyStyleAdjust(
            File file, String styleClause, ClassLoader cameraLoader, Context ctx) {
        if (file == null || !file.isFile() || styleClause == null || styleClause.isEmpty()
                || cameraLoader == null) {
            return false;
        }
        try {
            byte[] srcBytes = Files.readAllBytes(file.toPath());
            byte[] outBytes = applyStyleAdjustBytes(srcBytes, styleClause, cameraLoader);
            if (outBytes == null) {
                return false;
            }
            File tmp = new File(file.getParentFile(), ".hcm-palette-" + file.getName());
            Files.write(tmp.toPath(), outBytes);
            if (!tmp.renameTo(file)) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            if (ctx != null) {
                MediaScannerConnection.scanFile(
                        ctx,
                        new String[]{file.getAbsolutePath()},
                        new String[]{"image/jpeg"},
                        null);
            }
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "applyStyleAdjust failed for " + file.getName() + ": " + t);
            return false;
        }
    }

    /**
     * Copies APP1 (EXIF, XMP) and APP2 (ICC_PROFILE, if absent in encoded) segments from
     * {@code src} into {@code encoded}, and preserves any trailing bytes after {@code src}'s
     * primary EOI ({@code FF D9}) (e.g. Xiaomi watermark / portrait depth container).
     */
    private static byte[] preserveJpegMetadata(byte[] src, byte[] encoded) {
        if (src.length < 4 || encoded.length < 4
                || (encoded[0] & 0xFF) != 0xFF || (encoded[1] & 0xFF) != 0xD8) {
            return encoded;
        }

        boolean encodedHasApp2 = false;
        int k = 2;
        while (k + 4 <= encoded.length && (encoded[k] & 0xFF) == 0xFF) {
            int marker = encoded[k + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) {
                break;
            }
            int length = ((encoded[k + 2] & 0xFF) << 8) | (encoded[k + 3] & 0xFF);
            if (length < 2 || k + length + 2 > encoded.length) {
                break;
            }
            if (marker == 0xE2) {
                encodedHasApp2 = true;
            }
            k += length + 2;
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(encoded.length + 16384);
        out.write(encoded, 0, 2); // FF D8

        int i = 2;
        int sosOffset = -1;
        while (i + 4 <= src.length && (src[i] & 0xFF) == 0xFF) {
            int marker = src[i + 1] & 0xFF;
            if (marker == 0xD9) {
                break;
            }
            int length = ((src[i + 2] & 0xFF) << 8) | (src[i + 3] & 0xFF);
            if (length < 2 || i + length + 2 > src.length) {
                break;
            }
            if (marker == 0xDA) {
                sosOffset = i + length + 2;
                break;
            }
            if (marker == 0xE1 || (marker == 0xE2 && !encodedHasApp2)) {
                out.write(src, i, length + 2);
            }
            i += length + 2;
        }

        // Write encoded body (skipping its SOI FF D8)
        out.write(encoded, 2, encoded.length - 2);

        // Preserve any trailing data after primary EOI in src
        int primaryEnd = ReEditWriter.findPrimaryEoiEnd(src);
        if (primaryEnd < src.length) {
            out.write(src, primaryEnd, src.length - primaryEnd);
        }
        return out.toByteArray();
    }
}
