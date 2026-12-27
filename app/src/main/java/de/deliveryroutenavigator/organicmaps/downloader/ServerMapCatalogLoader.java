package de.deliveryroutenavigator.organicmaps.downloader;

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

/**
 * Asynchronously fetches {@link ServerMapCatalog} from a custom map download server.
 */
final class ServerMapCatalogLoader {

    private static final String TAG = ServerMapCatalogLoader.class.getSimpleName();
    private static final int CONNECT_TIMEOUT_MS = 8_000;
    private static final int READ_TIMEOUT_MS = 10_000;
    private static final int MAX_CATALOG_BYTES = 2 * 1024 * 1024;

    record Result(@Nullable ServerMapCatalog catalog, @Nullable String errorMessage) {
        boolean isSuccess() {
            return catalog != null;
        }
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger generation = new AtomicInteger();
    @Nullable
    private Future<?> activeTask;

    void load(@NonNull final String serverBaseUrl,
              @NonNull final String dataVersion,
              @NonNull final Consumer<Result> callback) {
        cancel();
        final int requestGeneration = generation.incrementAndGet();
        activeTask = executor.submit(() -> {
            final Result result = fetchCatalog(serverBaseUrl, dataVersion);
            mainHandler.post(() -> {
                if (generation.get() == requestGeneration) {
                    callback.accept(result);
                }
            });
        });
    }

    void cancel() {
        generation.incrementAndGet();
        if (activeTask != null) {
            activeTask.cancel(true);
            activeTask = null;
        }
    }

    void shutdown() {
        cancel();
        executor.shutdownNow();
    }

    @NonNull
    private Result fetchCatalog(@NonNull final String serverBaseUrl,
                                @NonNull final String dataVersion) {
        final String versionedUrl = ServerMapCatalog.buildVersionCatalogUrl(serverBaseUrl, dataVersion);
        final String fallbackUrl = ServerMapCatalog.buildFallbackCatalogUrl(serverBaseUrl);

        try {
            HttpFetchResponse response = httpGet(versionedUrl);
            if (response.statusCode == HttpURLConnection.HTTP_NOT_FOUND && !fallbackUrl.equals(versionedUrl)) {
                response = httpGet(fallbackUrl);
            }
            if (response.statusCode != HttpURLConnection.HTTP_OK) {
                final String message = "HTTP " + response.statusCode;
                Log.w(TAG, "Failed to load map catalog from " + serverBaseUrl + ": " + message);
                return new Result(null, message);
            }
            final ServerMapCatalog catalog = ServerMapCatalog.parse(response.body);
            return new Result(catalog, null);
        } catch (final Exception exception) {
            Log.w(TAG, "Failed to load map catalog from " + serverBaseUrl, exception);
            return new Result(null, exception.getMessage());
        }
    }

    @NonNull
    private HttpFetchResponse httpGet(@NonNull final String urlString) throws IOException {
        final HttpURLConnection connection = (HttpURLConnection) new URL(urlString).openConnection();
        connection.setRequestMethod("GET");
        connection.setInstanceFollowRedirects(true);
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setUseCaches(false);
        connection.setRequestProperty("Cache-Control", "no-cache");

        try {
            final int statusCode = connection.getResponseCode();
            if (statusCode != HttpURLConnection.HTTP_OK) {
                return new HttpFetchResponse(statusCode, "");
            }
            try (InputStream inputStream = connection.getInputStream()) {
                final String body = readUtf8(inputStream);
                return new HttpFetchResponse(statusCode, body);
            }
        } finally {
            connection.disconnect();
        }
    }

    @NonNull
    private static String readUtf8(@NonNull final InputStream inputStream) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buffer = new byte[8192];
        int totalRead = 0;
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            totalRead += read;
            if (totalRead > MAX_CATALOG_BYTES) {
                throw new IOException("Catalog response exceeds size limit");
            }
            out.write(buffer, 0, read);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }

    private record HttpFetchResponse(int statusCode, @NonNull String body) {
    }
}
