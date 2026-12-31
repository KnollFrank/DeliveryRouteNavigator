package de.deliveryroutenavigator.update;

import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import de.deliveryroutenavigator.BuildConfig;

/**
 * Fetches {@code update.json} from the configured GitHub Releases endpoint and determines
 * whether a newer, compatible app release is available.
 */
public final class AppUpdateChecker {

    private static final String TAG = AppUpdateChecker.class.getSimpleName();
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 15_000;
    private static final int MAX_REDIRECTS = 5;
    static final int MAX_METADATA_BYTES = 256 * 1024;

    public enum Status {
        UPDATE_AVAILABLE,
        UP_TO_DATE,
        ERROR
    }

    public record Result(
            @NonNull Status status,
            @Nullable AppUpdateInfo updateInfo,
            @Nullable String errorMessage) {

        @NonNull
        public static Result updateAvailable(@NonNull final AppUpdateInfo updateInfo) {
            return new Result(Status.UPDATE_AVAILABLE, updateInfo, null);
        }

        @NonNull
        public static Result upToDate(@Nullable final AppUpdateInfo updateInfo) {
            return new Result(Status.UP_TO_DATE, updateInfo, null);
        }

        @NonNull
        public static Result error(@NonNull final String errorMessage) {
            return new Result(Status.ERROR, null, errorMessage);
        }
    }

    @FunctionalInterface
    interface HttpFetcher {
        @NonNull
        HttpFetchResponse get(@NonNull String urlString, int maxBytes) throws IOException;
    }

    record HttpFetchResponse(int statusCode, @NonNull String body) {
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger generation = new AtomicInteger();
    @Nullable
    private Future<?> activeTask;

    public void check(@NonNull final Consumer<Result> callback) {
        check(
                BuildConfig.APP_UPDATE_METADATA_URL,
                BuildConfig.VERSION_CODE,
                Build.VERSION.SDK_INT,
                callback);
    }

    public void check(
            @NonNull final String metadataUrl,
            final int currentVersionCode,
            final int deviceSdkInt,
            @NonNull final Consumer<Result> callback) {
        cancel();
        final int requestGeneration = generation.incrementAndGet();
        activeTask = executor.submit(() -> {
            final Result result = checkWithLogging(metadataUrl, currentVersionCode, deviceSdkInt);
            mainHandler.post(() -> {
                if (generation.get() == requestGeneration) {
                    callback.accept(result);
                }
            });
        });
    }

    public void cancel() {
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
    private static Result checkWithLogging(
            @NonNull final String metadataUrl,
            final int currentVersionCode,
            final int deviceSdkInt) {
        final Result result = checkSync(metadataUrl, currentVersionCode, deviceSdkInt, AppUpdateChecker::fetchUrl);
        if (result.status() == Status.ERROR) {
            Log.w(TAG, "App update check failed: " + result.errorMessage());
        } else if (result.status() == Status.UPDATE_AVAILABLE && result.updateInfo() != null) {
            Log.i(TAG, "App update available: " + result.updateInfo().versionName()
                    + " (" + result.updateInfo().versionCode() + ")");
        } else {
            Log.i(TAG, "App is up to date (versionCode=" + currentVersionCode + ")");
        }
        return result;
    }

    @NonNull
    static Result checkSync(
            @NonNull final String metadataUrl,
            final int currentVersionCode,
            final int deviceSdkInt,
            @NonNull final HttpFetcher fetcher) {
        final HttpFetchResponse response;
        try {
            response = fetcher.get(metadataUrl, MAX_METADATA_BYTES);
        } catch (final IOException exception) {
            return Result.error(exception.getMessage() != null ? exception.getMessage() : "Network error");
        }
        if (response.statusCode() != HttpURLConnection.HTTP_OK) {
            return Result.error("HTTP " + response.statusCode());
        }
        final AppUpdateInfo updateInfo;
        try {
            updateInfo = AppUpdateInfo.parseJson(response.body());
        } catch (final RuntimeException exception) {
            return Result.error("Invalid update metadata: " + exception.getMessage());
        }
        if (updateInfo.isNewerThan(currentVersionCode) && updateInfo.isCompatibleWithSdk(deviceSdkInt)) {
            return Result.updateAvailable(updateInfo);
        }
        return Result.upToDate(updateInfo);
    }

    @NonNull
    private static HttpFetchResponse fetchUrl(@NonNull final String initialUrl, final int maxBytes)
            throws IOException {
        String currentUrl = initialUrl;
        for (int redirectCount = 0; redirectCount <= MAX_REDIRECTS; redirectCount++) {
            final URL url = new URL(currentUrl);
            final HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "DeliveryRouteNavigator/" + BuildConfig.VERSION_NAME);
            try {
                final int statusCode = connection.getResponseCode();
                if (isRedirect(statusCode)) {
                    final String location = connection.getHeaderField("Location");
                    if (location == null || location.isBlank()) {
                        return new HttpFetchResponse(statusCode, "");
                    }
                    currentUrl = new URL(url, location).toString();
                    continue;
                }
                final InputStream stream = statusCode >= 400
                        ? connection.getErrorStream()
                        : connection.getInputStream();
                if (stream == null) {
                    return new HttpFetchResponse(statusCode, "");
                }
                try (InputStream in = stream) {
                    final String body = readUtf8(in, maxBytes);
                    return new HttpFetchResponse(statusCode, body);
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static boolean isRedirect(final int statusCode) {
        return statusCode == HttpURLConnection.HTTP_MOVED_PERM
                || statusCode == HttpURLConnection.HTTP_MOVED_TEMP
                || statusCode == HttpURLConnection.HTTP_SEE_OTHER
                || statusCode == 307
                || statusCode == 308;
    }

    @NonNull
    private static String readUtf8(@NonNull final InputStream inputStream, final int maxBytes)
            throws IOException {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IOException("Response exceeded limit of " + maxBytes + " bytes");
            }
            output.write(buffer, 0, read);
        }
        return output.toString(StandardCharsets.UTF_8.name());
    }
}
