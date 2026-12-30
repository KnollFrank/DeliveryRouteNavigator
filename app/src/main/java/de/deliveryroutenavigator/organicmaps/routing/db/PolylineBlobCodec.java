package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

import app.organicmaps.sdk.location.LatLon;

/**
 * Compact binary encoder/decoder for road leg polylines using delta-encoded 1e-7 degree integers
 * (approx. 1.1 cm precision) with zigzag varint encoding.
 * <p>
 * Preserves the distinction between {@code null} (polyline not cached) and an empty list
 * (polyline cached as empty, e.g. for identical endpoints).
 */
public final class PolylineBlobCodec {

    private static final int FORMAT_VERSION = 1;
    private static final double SCALE_E7 = 10_000_000.0;

    private PolylineBlobCodec() {
    }

    @Nullable
    public static byte[] encode(@Nullable final List<LatLon> points) {
        if (points == null) {
            return null;
        }
        final ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(4, points.size() * 6 + 4));
        out.write(FORMAT_VERSION);
        writeUnsignedVarLong(out, points.size());
        long prevLatE7 = 0L;
        long prevLonE7 = 0L;
        for (final LatLon pt : points) {
            final long latE7 = Math.round(pt.lat() * SCALE_E7);
            final long lonE7 = Math.round(pt.lon() * SCALE_E7);
            writeSignedVarLong(out, latE7 - prevLatE7);
            writeSignedVarLong(out, lonE7 - prevLonE7);
            prevLatE7 = latE7;
            prevLonE7 = lonE7;
        }
        return out.toByteArray();
    }

    @Nullable
    public static List<LatLon> decode(@Nullable final byte[] blob) {
        if (blob == null || blob.length < 2) {
            return null;
        }
        final int version = blob[0] & 0xFF;
        if (version != FORMAT_VERSION) {
            return null;
        }
        final Cursor cursor = new Cursor(blob, 1);
        final long rawCount = readUnsignedVarLong(cursor);
        if (rawCount < 0 || rawCount > Integer.MAX_VALUE) {
            return null;
        }
        final int count = (int) rawCount;
        final List<LatLon> points = new ArrayList<>(count);
        long latE7 = 0L;
        long lonE7 = 0L;
        for (int i = 0; i < count; i++) {
            final Long dLat = readSignedVarLong(cursor);
            final Long dLon = readSignedVarLong(cursor);
            if (dLat == null || dLon == null) {
                return null;
            }
            latE7 += dLat;
            lonE7 += dLon;
            points.add(new LatLon(latE7 / SCALE_E7, lonE7 / SCALE_E7));
        }
        return List.copyOf(points);
    }

    private static void writeSignedVarLong(@NonNull final ByteArrayOutputStream out, final long value) {
        final long zigzag = (value << 1) ^ (value >> 63);
        writeUnsignedVarLong(out, zigzag);
    }

    private static void writeUnsignedVarLong(@NonNull final ByteArrayOutputStream out, long value) {
        while ((value & ~0x7FL) != 0L) {
            out.write((int) ((value & 0x7FL) | 0x80L));
            value >>>= 7;
        }
        out.write((int) value);
    }

    private static long readUnsignedVarLong(@NonNull final Cursor cursor) {
        long result = 0L;
        int shift = 0;
        while (cursor.offset < cursor.data.length && shift < 64) {
            final int b = cursor.data[cursor.offset++] & 0xFF;
            result |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return result;
            }
            shift += 7;
        }
        return -1L;
    }

    @Nullable
    private static Long readSignedVarLong(@NonNull final Cursor cursor) {
        long result = 0L;
        int shift = 0;
        while (cursor.offset < cursor.data.length && shift < 64) {
            final int b = cursor.data[cursor.offset++] & 0xFF;
            result |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return (result >>> 1) ^ -(result & 1L);
            }
            shift += 7;
        }
        return null;
    }

    private static final class Cursor {
        final byte[] data;
        int offset;

        Cursor(@NonNull final byte[] data, final int offset) {
            this.data = data;
            this.offset = offset;
        }
    }
}
