package io.martin.hypercameramod;

import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Appends a standard {@code ExifIFD} ({@code 0x8769}) sub-IFD to DNG files written by
 * {@link android.hardware.camera2.DngCreator}, copying EXIF tags that Android writes flatly into
 * {@code IFD0} so MediaStore ({@code datetaken}) and MIUI Gallery's EXIF sheet can read them.
 *
 * <p>Uses zero-copy {@link FileChannel} appends at EOF and updates only the 4-byte {@code IFD0}
 * header offset at byte 4, leaving all existing image/tag offsets untouched.
 */
public final class DngExifFixer {

    private static final String TAG = "HCM-DngExif";
    private static final int TAG_EXIF_IFD = 0x8769;
    private static final int TYPE_LONG = 4;

    private static final Set<Integer> EXIF_SUBIFD_TAGS = new HashSet<>();

    static {
        int[] tags = {
                0x829A, // ExposureTime
                0x829D, // FNumber
                0x8822, // ExposureProgram
                0x8824, // SpectralSensitivity
                0x8827, // ISOSpeedRatings / PhotographicSensitivity
                0x882A, // TimeZoneOffset
                0x8830, // SensitivityType
                0x8832, // RecommendedExposureIndex
                0x9000, // ExifVersion
                0x9003, // DateTimeOriginal
                0x9004, // DateTimeDigitized
                0x9010, // OffsetTime
                0x9011, // OffsetTimeOriginal
                0x9012, // OffsetTimeDigitized
                0x9201, // ShutterSpeedValue
                0x9202, // ApertureValue
                0x9203, // BrightnessValue
                0x9204, // ExposureBiasValue
                0x9205, // MaxApertureValue
                0x9206, // SubjectDistance
                0x9207, // MeteringMode
                0x9208, // LightSource
                0x9209, // Flash
                0x920A, // FocalLength
                0x9214, // SubjectArea
                0x9290, // SubSecTime
                0x9291, // SubSecTimeOriginal
                0x9292, // SubSecTimeDigitized
                0xA001, // ColorSpace
                0xA20E, // FocalPlaneXResolution
                0xA20F, // FocalPlaneYResolution
                0xA210, // FocalPlaneResolutionUnit
                0xA215, // ExposureIndex
                0xA217, // SensingMethod
                0xA300, // FileSource
                0xA301, // SceneType
                0xA401, // CustomRendered
                0xA402, // ExposureMode
                0xA403, // WhiteBalance
                0xA404, // DigitalZoomRatio
                0xA405, // FocalLengthIn35mmFilm
                0xA406, // SceneCaptureType
                0xA407, // GainControl
                0xA408, // Contrast
                0xA409, // Saturation
                0xA40A, // Sharpness
                0xA430, // CameraOwnerName
                0xA431, // BodySerialNumber
                0xA432, // LensSpecification
                0xA433, // LensMake
                0xA434, // LensModel
                0xA435, // LensSerialNumber
        };
        for (int t : tags) {
            EXIF_SUBIFD_TAGS.add(t);
        }
    }

    private static volatile Field filterOutField;

    private DngExifFixer() {}

    /**
     * Pass-through {@link OutputStream} that captures only the leading TIFF/IFD0 header bytes
     * while streaming the full DNG payload to {@code delegate} with zero extra buffering.
     */
    public static final class HeaderCaptureOutputStream extends OutputStream {
        private static final int HEADER_CAP = 8192;
        private final OutputStream delegate;
        private final byte[] header = new byte[HEADER_CAP];
        private int headerLen;
        private long totalBytes;

        public HeaderCaptureOutputStream(OutputStream delegate) {
            this.delegate = delegate;
        }

        @Override
        public void write(int b) throws IOException {
            delegate.write(b);
            if (headerLen < HEADER_CAP) {
                header[headerLen++] = (byte) b;
            }
            totalBytes++;
        }

        @Override
        public void write(byte[] b) throws IOException {
            write(b, 0, b.length);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            delegate.write(b, off, len);
            if (len > 0) {
                if (headerLen < HEADER_CAP) {
                    int copy = Math.min(len, HEADER_CAP - headerLen);
                    System.arraycopy(b, off, header, headerLen, copy);
                    headerLen += copy;
                }
                totalBytes += len;
            }
        }

        @Override
        public void flush() throws IOException {
            delegate.flush();
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }

        public byte[] getHeader() {
            return header;
        }

        public int getHeaderLen() {
            return headerLen;
        }

        public long getTotalBytes() {
            return totalBytes;
        }
    }

    public static boolean appendExifIfd(
            OutputStream origOut, byte[] header, int headerLen, long totalBytes) {
        if (origOut == null || header == null || headerLen < 16) {
            return false;
        }
        try {
            FileOutputStream fos = unwrapFileOutputStream(origOut);
            if (fos == null) {
                return false;
            }
            return appendExifIfd(fos.getChannel(), header, headerLen);
        } catch (Throwable t) {
            Log.w(TAG, "appendExifIfd(OutputStream) failed: " + t);
            return false;
        }
    }

    public static boolean appendExifIfdToFile(File dngFile) {
        if (dngFile == null || !dngFile.isFile()) {
            return false;
        }
        try (RandomAccessFile raf = new RandomAccessFile(dngFile, "rw")) {
            byte[] header = new byte[HeaderCaptureOutputStream.HEADER_CAP];
            int n = raf.read(header);
            if (n < 16) {
                return false;
            }
            return appendExifIfd(raf.getChannel(), header, n);
        } catch (Throwable t) {
            Log.w(TAG, "appendExifIfdToFile(" + dngFile.getName() + ") failed: " + t);
            return false;
        }
    }

    private static FileOutputStream unwrapFileOutputStream(OutputStream out) throws Exception {
        OutputStream cur = out;
        for (int depth = 0; depth < 8 && cur != null; depth++) {
            cur.flush();
            if (cur instanceof FileOutputStream) {
                return (FileOutputStream) cur;
            }
            if (cur instanceof FilterOutputStream) {
                Field f = filterOutField;
                if (f == null) {
                    f = FilterOutputStream.class.getDeclaredField("out");
                    f.setAccessible(true);
                    filterOutField = f;
                }
                cur = (OutputStream) f.get(cur);
            } else {
                return null;
            }
        }
        return null;
    }

    private static boolean appendExifIfd(FileChannel ch, byte[] header, int headerLen)
            throws Exception {
        long size = ch.size();
        if (size < 16 || size >= 0xFFFFFF00L || header == null || headerLen < 16) {
            return false;
        }

        byte b0 = header[0];
        byte b1 = header[1];
        ByteOrder order;
        if (b0 == 'I' && b1 == 'I') {
            order = ByteOrder.LITTLE_ENDIAN;
        } else if (b0 == 'M' && b1 == 'M') {
            order = ByteOrder.BIG_ENDIAN;
        } else {
            return false;
        }

        ByteBuffer hdrBuf = ByteBuffer.wrap(header, 0, headerLen).order(order);
        if ((hdrBuf.getShort(2) & 0xFFFF) != 0x002A) {
            return false;
        }
        long ifd0Offset = hdrBuf.getInt(4) & 0xFFFFFFFFL;
        if (ifd0Offset < 8 || ifd0Offset + 6 > headerLen) {
            return false;
        }

        int count = hdrBuf.getShort((int) ifd0Offset) & 0xFFFF;
        long ifd0BodyLen = (long) count * 12L + 4L;
        if (count == 0 || count > 256 || ifd0Offset + 2 + ifd0BodyLen > headerLen) {
            return false;
        }

        int entriesStart = (int) ifd0Offset + 2;
        List<byte[]> origEntries = new ArrayList<>(count);
        List<byte[]> exifEntries = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            byte[] entry = new byte[12];
            System.arraycopy(header, entriesStart + i * 12, entry, 0, 12);
            int tag = readU16(entry, 0, order);
            if (tag == TAG_EXIF_IFD) {
                return false; // Already has ExifIFD
            }
            origEntries.add(entry);
            if (EXIF_SUBIFD_TAGS.contains(tag)) {
                exifEntries.add(entry);
            }
        }
        if (exifEntries.isEmpty()) {
            return false;
        }
        int nextIfd0Offset = hdrBuf.getInt(entriesStart + count * 12);

        exifEntries.sort(Comparator.comparingInt(e -> readU16(e, 0, order)));

        long eof = (size + 1L) & ~1L;
        int exifIfdLen = 2 + exifEntries.size() * 12 + 4;
        int newIfd0Len = 2 + (origEntries.size() + 1) * 12 + 4;
        if (eof + exifIfdLen + newIfd0Len >= 0xFFFFFF00L) {
            return false;
        }
        int exifIfdOffset = (int) eof;
        int newIfd0Offset = (int) (eof + exifIfdLen);

        byte[] exifPtrEntry = new byte[12];
        ByteBuffer ptrBuf = ByteBuffer.wrap(exifPtrEntry).order(order);
        ptrBuf.putShort((short) TAG_EXIF_IFD);
        ptrBuf.putShort((short) TYPE_LONG);
        ptrBuf.putInt(1);
        ptrBuf.putInt(exifIfdOffset);

        List<byte[]> newIfd0Entries = new ArrayList<>(origEntries.size() + 1);
        newIfd0Entries.addAll(origEntries);
        newIfd0Entries.add(exifPtrEntry);
        newIfd0Entries.sort(Comparator.comparingInt(e -> readU16(e, 0, order)));

        int pad = (int) (eof - size);
        ByteBuffer outBuf = ByteBuffer.allocate(pad + exifIfdLen + newIfd0Len).order(order);
        if (pad > 0) {
            outBuf.put((byte) 0);
        }
        outBuf.putShort((short) exifEntries.size());
        for (byte[] entry : exifEntries) {
            outBuf.put(entry);
        }
        outBuf.putInt(0);

        outBuf.putShort((short) newIfd0Entries.size());
        for (byte[] entry : newIfd0Entries) {
            outBuf.put(entry);
        }
        outBuf.putInt(nextIfd0Offset);
        outBuf.flip();

        writeFully(ch, outBuf, size);

        ByteBuffer newPtr = ByteBuffer.allocate(4).order(order);
        newPtr.putInt(newIfd0Offset);
        newPtr.flip();
        writeFully(ch, newPtr, 4);
        ch.position(ch.size());

        Log.i(TAG, "appended ExifIFD (" + exifEntries.size() + " tags) to DNG (size=" + ch.size() + ")");
        return true;
    }

    private static int readU16(byte[] b, int off, ByteOrder order) {
        if (order == ByteOrder.LITTLE_ENDIAN) {
            return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
        }
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    private static void writeFully(FileChannel ch, ByteBuffer buf, long pos) throws Exception {
        long p = pos;
        while (buf.hasRemaining()) {
            p += ch.write(buf, p);
        }
    }
}
