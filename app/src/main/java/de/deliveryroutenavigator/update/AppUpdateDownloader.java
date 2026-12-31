package de.deliveryroutenavigator.update;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import de.deliveryroutenavigator.BuildConfig;

/**
 * Downloads a release APK into the app's private update cache directory, reports progress,
 * and verifies its SHA-256 digest before exposing the file for installation.
 */
public final class AppUpdateDownloader {

    private static final String TAG = AppUpdateDownloader.class.getSimpleName();
    private static final String UPDATES_CACHE_SUBDIR = "app_updates";
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int MAX_REDIRECTS = 5;
    private static final long PROGRESS_THROTTLE_MS = 100L;

    public interface Listener {
        void onProgress(long downloadedBytes, long totalBytes);

        void onComplete(@NonNull File apkFile);

        void onError(@NonNull String errorMessage);

        void onCancelled();
    }

    private final File updatesDir;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger generation = new AtomicInteger();
    private final AtomicBoolean cancelled = new AtomicBoolean();
    @Nullable
    private Future<?> activeTask;

    public AppUpdateDownloader(@NonNull final Context context) {
        this(new File(context.getApplicationContext().getCacheDir(), UPDATES_CACHE_SUBDIR));
    }

    AppUpdateDownloader(@NonNull final File updatesDir) {
        this.updatesDir = updatesDir;
    }

    public void download(@NonNull final AppUpdateInfo updateInfo, @NonNull final Listener listener) {
        cancel();
        cancelled.set(false);
        final int requestGeneration = generation.incrementAndGet();
        activeTask = executor.submit(() -> runDownload(updateInfo, requestGeneration, listener));
    }

    public void cancel() {
        cancelled.set(true);
        generation.incrementAndGet();
        if (activeTask != null) {
            activeTask.cancel(true);
            activeTask = null;
        }
    }

    public void shutdown() {
        cancel();
        executor.shutdownNow();
    }

    @NonNull
    public static String computeSha256Hex(@NonNull final File file) throws IOException {
        final MessageDigest digest = createSha256Digest();
        final byte[] buffer = new byte[16 * 1024];
        try (InputStream in = new FileInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return toHex(digest.digest());
    }

    public static boolean verifySha256(@NonNull final File file, @NonNull final String expectedSha256)
            throws IOException {
        if (!file.isFile()) {
            return false;
        }
        final String actual = computeSha256Hex(file);
        return actual.equalsIgnoreCase(expectedSha256.trim());
    }

    private void runDownload(
            @NonNull final AppUpdateInfo updateInfo,
            final int requestGeneration,
            @NonNull final Listener listener) {
        if (!updatesDir.exists() && !updatesDir.mkdirs()) {
            postError(requestGeneration, listener, "Could not create update cache directory");
            return;
        }

        final File targetFile = new File(updatesDir, "DeliveryRouteNavigator-" + updateInfo.versionCode() + ".apk");
        try {
            if (targetFile.isFile() && verifySha256(targetFile, updateInfo.sha256())) {
                Log.i(TAG, "Reusing verified cached APK: " + targetFile.getName());
                postComplete(requestGeneration, listener, targetFile);
                return;
            }
        } catch (final IOException ignored) {
            // Re-download if cached file cannot be read.
        }

        cleanupOtherFiles(targetFile.getName());
        final File tempFile = new File(updatesDir, targetFile.getName() + ".part");
        deleteQuietly(tempFile);

        HttpURLConnection connection = null;
        try {
            connection = openConnectionFollowingRedirects(updateInfo.apkUrl());
            final int statusCode = connection.getResponseCode();
            if (statusCode != HttpURLConnection.HTTP_OK) {
                postError(requestGeneration, listener, "HTTP " + statusCode);
                return;
            }
            final long contentLength = connection.getContentLengthLong();
            final long totalBytes = contentLength > 0L ? contentLength : updateInfo.sizeBytes();
            final MessageDigest digest = createSha256Digest();

            long downloadedBytes = 0L;
            long lastProgressDispatchMs = 0L;
            postProgress(requestGeneration, listener, 0L, totalBytes);

            try (InputStream in = connection.getInputStream();
                 FileOutputStream out = new FileOutputStream(tempFile)) {
                final byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (cancelled.get() || Thread.currentThread().isInterrupted()) {
                        deleteQuietly(tempFile);
                        postCancelled(requestGeneration, listener);
                        return;
                    }
                    out.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                    downloadedBytes += read;

                    final long nowMs = System.currentTimeMillis();
                    if (nowMs - lastProgressDispatchMs >= PROGRESS_THROTTLE_MS) {
                        lastProgressDispatchMs = nowMs;
                        postProgress(requestGeneration, listener, downloadedBytes, totalBytes);
                    }
                }
                out.flush();
            }

            if (cancelled.get() || Thread.currentThread().isInterrupted()) {
                deleteQuietly(tempFile);
                postCancelled(requestGeneration, listener);
                return;
            }

            postProgress(requestGeneration, listener, downloadedBytes, totalBytes);

            final String actualSha256 = toHex(digest.digest());
            if (!actualSha256.equalsIgnoreCase(updateInfo.sha256())) {
                deleteQuietly(tempFile);
                Log.w(TAG, "SHA-256 mismatch for downloaded APK. Expected=" + updateInfo.sha256()
                        + ", actual=" + actualSha256);
                postError(requestGeneration, listener, "SHA-256 verification failed");
                return;
            }

            deleteQuietly(targetFile);
            if (!tempFile.renameTo(targetFile)) {
                deleteQuietly(tempFile);
                postError(requestGeneration, listener, "Could not finalize downloaded APK");
                return;
            }

            postComplete(requestGeneration, listener, targetFile);
        } catch (final IOException exception) {
            deleteQuietly(tempFile);
            if (cancelled.get() || Thread.currentThread().isInterrupted()) {
                postCancelled(requestGeneration, listener);
            } else {
                Log.w(TAG, "APK download failed", exception);
                postError(
                        requestGeneration,
                        listener,
                        exception.getMessage() != null ? exception.getMessage() : "Download error");
            }
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    @NonNull
    private static HttpURLConnection openConnectionFollowingRedirects(@NonNull final String initialUrl)
            throws IOException {
        String currentUrl = initialUrl;
        for (int redirectCount = 0; redirectCount <= MAX_REDIRECTS; redirectCount++) {
            final URL url = new URL(currentUrl);
            final HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", "DeliveryRouteNavigator/" + BuildConfig.VERSION_NAME);
            final int statusCode = connection.getResponseCode();
            if (statusCode == HttpURLConnection.HTTP_MOVED_PERM
                    || statusCode == HttpURLConnection.HTTP_MOVED_TEMP
                    || statusCode == HttpURLConnection.HTTP_SEE_OTHER
                    || statusCode == 307
                    || statusCode == 308) {
                final String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null || location.isBlank()) {
                    throw new IOException("Redirect without Location header");
                }
                currentUrl = new URL(url, location).toString();
                continue;
            }
            return connection;
        }
        throw new IOException("Too many redirects");
    }

    private void cleanupOtherFiles(@NonNull final String keepFileName) {
        final File[] files = updatesDir.listFiles();
        if (files == null) {
            return;
        }
        for (final File file : files) {
            if (!keepFileName.equals(file.getName())) {
                deleteQuietly(file);
            }
        }
    }

    private static void deleteQuietly(@NonNull final File file) {
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Failed to delete file: " + file.getName());
        }
    }

    @NonNull
    private static MessageDigest createSha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    @NonNull
    private static String toHex(@NonNull final byte[] bytes) {
        final StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (final byte b : bytes) {
            sb.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    private void postProgress(
            final int requestGeneration,
            @NonNull final Listener listener,
            final long downloadedBytes,
            final long totalBytes) {
        mainHandler.post(() -> {
            if (generation.get() == requestGeneration) {
                listener.onProgress(downloadedBytes, totalBytes);
            }
        });
    }

    private void postComplete(
            final int requestGeneration,
            @NonNull final Listener listener,
            @NonNull final File apkFile) {
        mainHandler.post(() -> {
            if (generation.get() == requestGeneration) {
                listener.onComplete(apkFile);
            }
        });
    }

    private void postError(
            final int requestGeneration,
            @NonNull final Listener listener,
            @NonNull final String message) {
        mainHandler.post(() -> {
            if (generation.get() == requestGeneration) {
                listener.onError(message);
            }
        });
    }

    private void postCancelled(final int requestGeneration, @NonNull final Listener listener) {
        mainHandler.post(() -> {
            if (generation.get() == requestGeneration) {
                listener.onCancelled();
            }
        });
    }
}
