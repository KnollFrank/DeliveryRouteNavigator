package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.util.Config;

/**
 * Computes a deterministic SHA-256 fingerprint over all locally installed {@code .mwm} map files
 * (relative path, byte length, and last-modified timestamp) so cached road leg distances and
 * polylines are reliably invalidated whenever any map file is added, updated, replaced, or deleted.
 */
public final class MwmFingerprintCalculator {

    private static final String MWM_SUFFIX = ".mwm";
    private static final String EMPTY_FINGERPRINT = "mwm:empty";

    private MwmFingerprintCalculator() {
    }

    @Nullable
    public static File resolveActiveWritableDir() {
        String path = null;
        if (Map.isEngineCreated()) {
            try {
                path = Framework.nativeGetWritableDir();
            } catch (final RuntimeException ignored) {
                path = null;
            }
        }
        if (path == null || path.isEmpty()) {
            try {
                path = Config.getStoragePath();
            } catch (final RuntimeException ignored) {
                path = null;
            }
        }
        if (path == null || path.isEmpty()) {
            return null;
        }
        return new File(path);
    }

    @NonNull
    public static String compute(@Nullable final File rootDir) {
        if (rootDir == null || !rootDir.exists() || !rootDir.isDirectory()) {
            return EMPTY_FINGERPRINT;
        }
        final List<String> entries = new ArrayList<>();
        collectMwmEntries(rootDir, "", entries);
        if (entries.isEmpty()) {
            return EMPTY_FINGERPRINT;
        }
        Collections.sort(entries);
        final MessageDigest digest = newSha256();
        for (final String entry : entries) {
            digest.update(entry.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) '\n');
        }
        return toHex(digest.digest());
    }

    private static void collectMwmEntries(@NonNull final File dir,
                                          @NonNull final String relativePrefix,
                                          @NonNull final List<String> out) {
        final File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (final File child : children) {
            final String relPath = relativePrefix.isEmpty()
                    ? child.getName()
                    : relativePrefix + "/" + child.getName();
            if (child.isDirectory()) {
                collectMwmEntries(child, relPath, out);
            } else if (child.isFile() && child.getName().toLowerCase(Locale.ROOT).endsWith(MWM_SUFFIX)) {
                out.add(relPath + "|" + child.length() + "|" + child.lastModified());
            }
        }
    }

    @NonNull
    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    @NonNull
    private static String toHex(@NonNull final byte[] bytes) {
        final char[] hexChars = new char[bytes.length * 2];
        final char[] digits = "0123456789abcdef".toCharArray();
        for (int i = 0; i < bytes.length; i++) {
            final int v = bytes[i] & 0xFF;
            hexChars[i * 2] = digits[v >>> 4];
            hexChars[i * 2 + 1] = digits[v & 0x0F];
        }
        return new String(hexChars);
    }
}
