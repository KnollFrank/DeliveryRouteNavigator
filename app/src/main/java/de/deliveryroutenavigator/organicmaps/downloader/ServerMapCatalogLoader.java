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
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.downloader.MapManager;

/**
 * Asynchronously fetches {@link ServerMapCatalog} from a custom map download server and,
 * if the server hosts a newer map data version than the locally active {@code countries.json},
 * also downloads the matching {@code countries.json} so map updates can be offered and installed.
 */
public final class ServerMapCatalogLoader {

    private static final String TAG = ServerMapCatalogLoader.class.getSimpleName();
    private static final int CONNECT_TIMEOUT_MS = 8_000;
    private static final int READ_TIMEOUT_MS = 10_000;
    static final int MAX_CATALOG_BYTES = 2 * 1024 * 1024;
    static final int MAX_COUNTRIES_BYTES = 4 * 1024 * 1024;

    public record Result(@Nullable ServerMapCatalog catalog,
                         @Nullable String updatedCountriesJson,
                         long updatedCountriesVersion,
                         @Nullable String errorMessage) {
        public boolean isSuccess() {
            return catalog != null;
        }

        public boolean hasUpdatedCountries() {
            return updatedCountriesJson != null && updatedCountriesVersion > 0L;
        }
    }

    @FunctionalInterface
    interface HttpFetcher {
        @NonNull
        HttpFetchResponse get(@NonNull String urlString, int maxBytes) throws IOException;
    }

    record HttpFetchResponse(int statusCode, @NonNull String body) {
    }

    private record UpdatedCountries(@NonNull String json, long version) {
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger generation = new AtomicInteger();
    @Nullable
    private Future<?> activeTask;

    public static long getLocalDataVersion() {
        final String formatted = new SimpleDateFormat("yyMMdd", Locale.US).format(Framework.getDataVersion());
        return Long.parseLong(formatted);
    }

    /**
     * Applies an updated {@code countries.json} payload from {@code result} to the native SDK
     * if present and no map download is currently in progress.
     * Must be called on the main thread.
     */
    public static boolean applyUpdatedCountriesIfPossible(@NonNull final Result result) {
        if (!result.hasUpdatedCountries() || result.updatedCountriesJson() == null) {
            return false;
        }
        if (MapManager.isDownloading()) {
            Log.i(TAG, "Deferring countries.json update to version "
                    + result.updatedCountriesVersion() + " while downloads are active");
            return false;
        }
        final boolean applied = MapManager.applyCountriesJson(result.updatedCountriesJson());
        if (applied) {
            Log.i(TAG, "Applied server countries.json version " + result.updatedCountriesVersion());
        } else {
            Log.w(TAG, "Did not apply server countries.json version " + result.updatedCountriesVersion());
        }
        return applied;
    }

    public void load(@NonNull final String serverBaseUrl,
                     final long localDataVersion,
                     @NonNull final Consumer<Result> callback) {
        cancel();
        final int requestGeneration = generation.incrementAndGet();
        activeTask = executor.submit(() -> {
            final Result result = fetchCatalogWithLogging(serverBaseUrl, localDataVersion);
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
    private Result fetchCatalogWithLogging(@NonNull final String serverBaseUrl,
                                           final long localDataVersion) {
        final Result result = fetchCatalog(serverBaseUrl, localDataVersion, this::httpGet);
        if (!result.isSuccess()) {
            Log.w(TAG, "Failed to load map catalog from " + serverBaseUrl + ": " + result.errorMessage());
        } else if (result.hasUpdatedCountries()) {
            Log.i(TAG, "Detected newer map version " + result.updatedCountriesVersion()
                    + " (local: " + localDataVersion + ") on " + serverBaseUrl);
        }
        return result;
    }

    @NonNull
    static Result fetchCatalog(@NonNull final String serverBaseUrl,
                               final long localDataVersion,
                               @NonNull final HttpFetcher fetcher) {
        final String localVersionStr = String.valueOf(localDataVersion);
        final String latestCatalogUrl = ServerMapCatalog.buildLatestCatalogUrl(serverBaseUrl);
        final String localCatalogUrl = ServerMapCatalog.buildVersionCatalogUrl(serverBaseUrl, localVersionStr);

        try {
            final HttpFetchResponse latestResponse = fetcher.get(latestCatalogUrl, MAX_CATALOG_BYTES);
            if (latestResponse.statusCode() == HttpURLConnection.HTTP_OK) {
                final ServerMapCatalog latestCatalog = ServerMapCatalog.parse(latestResponse.body());
                final long serverVersion = latestCatalog.getVersion();

                if (serverVersion > localDataVersion) {
                    final UpdatedCountries updated =
                            fetchNewerCountries(serverBaseUrl, serverVersion, localDataVersion, fetcher);
                    if (updated != null) {
                        return new Result(latestCatalog, updated.json(), updated.version(), null);
                    }
                    // Cannot upgrade SDK without matching countries.json; prefer catalog matching local version.
                    if (!localCatalogUrl.equals(latestCatalogUrl)) {
                        final HttpFetchResponse localResponse = fetcher.get(localCatalogUrl, MAX_CATALOG_BYTES);
                        if (localResponse.statusCode() == HttpURLConnection.HTTP_OK) {
                            return new Result(ServerMapCatalog.parse(localResponse.body()), null, 0L, null);
                        }
                    }
                    return new Result(latestCatalog, null, 0L, null);
                }

                if (serverVersion > 0L && serverVersion < localDataVersion
                        && !localCatalogUrl.equals(latestCatalogUrl)) {
                    final HttpFetchResponse localResponse = fetcher.get(localCatalogUrl, MAX_CATALOG_BYTES);
                    if (localResponse.statusCode() == HttpURLConnection.HTTP_OK) {
                        return new Result(ServerMapCatalog.parse(localResponse.body()), null, 0L, null);
                    }
                }

                return new Result(latestCatalog, null, 0L, null);
            }

            if (latestResponse.statusCode() == HttpURLConnection.HTTP_NOT_FOUND) {
                final Result fromDataVersion =
                        tryFetchViaDataVersion(serverBaseUrl, localDataVersion, fetcher);
                if (fromDataVersion != null) {
                    return fromDataVersion;
                }

                if (!localCatalogUrl.equals(latestCatalogUrl)) {
                    final HttpFetchResponse localResponse = fetcher.get(localCatalogUrl, MAX_CATALOG_BYTES);
                    if (localResponse.statusCode() == HttpURLConnection.HTTP_OK) {
                        final ServerMapCatalog localCatalog = ServerMapCatalog.parse(localResponse.body());
                        if (localCatalog.getVersion() > localDataVersion) {
                            final UpdatedCountries updated = fetchNewerCountries(
                                    serverBaseUrl, localCatalog.getVersion(), localDataVersion, fetcher);
                            if (updated != null) {
                                return new Result(localCatalog, updated.json(), updated.version(), null);
                            }
                        }
                        return new Result(localCatalog, null, 0L, null);
                    }
                    return new Result(null, null, 0L, "HTTP " + localResponse.statusCode());
                }
            }

            return new Result(null, null, 0L, "HTTP " + latestResponse.statusCode());
        } catch (final Exception exception) {
            return new Result(null, null, 0L, exception.getMessage());
        }
    }

    @Nullable
    private static Result tryFetchViaDataVersion(@NonNull final String serverBaseUrl,
                                                 final long localDataVersion,
                                                 @NonNull final HttpFetcher fetcher) throws IOException {
        final String dataVersionUrl = ServerMapCatalog.buildDataVersionUrl(serverBaseUrl);
        final HttpFetchResponse dataVersionResponse = fetcher.get(dataVersionUrl, MAX_CATALOG_BYTES);
        if (dataVersionResponse.statusCode() != HttpURLConnection.HTTP_OK) {
            return null;
        }
        final long serverVersion = ServerMapCatalog.parseDataVersion(dataVersionResponse.body());
        if (serverVersion <= localDataVersion) {
            return null;
        }
        final String versionCatalogUrl =
                ServerMapCatalog.buildVersionCatalogUrl(serverBaseUrl, String.valueOf(serverVersion));
        final HttpFetchResponse catalogResponse = fetcher.get(versionCatalogUrl, MAX_CATALOG_BYTES);
        if (catalogResponse.statusCode() != HttpURLConnection.HTTP_OK) {
            return null;
        }
        final ServerMapCatalog catalog = ServerMapCatalog.parse(catalogResponse.body());
        final UpdatedCountries updated =
                fetchNewerCountries(serverBaseUrl, serverVersion, localDataVersion, fetcher);
        if (updated != null) {
            return new Result(catalog, updated.json(), updated.version(), null);
        }
        return null;
    }

    @Nullable
    private static UpdatedCountries fetchNewerCountries(@NonNull final String serverBaseUrl,
                                                        final long expectedVersion,
                                                        final long localDataVersion,
                                                        @NonNull final HttpFetcher fetcher) throws IOException {
        final String versionCountriesUrl =
                ServerMapCatalog.buildVersionCountriesUrl(serverBaseUrl, String.valueOf(expectedVersion));
        final String latestCountriesUrl = ServerMapCatalog.buildLatestCountriesUrl(serverBaseUrl);

        HttpFetchResponse response = fetcher.get(versionCountriesUrl, MAX_COUNTRIES_BYTES);
        if (response.statusCode() == HttpURLConnection.HTTP_NOT_FOUND
                && !latestCountriesUrl.equals(versionCountriesUrl)) {
            response = fetcher.get(latestCountriesUrl, MAX_COUNTRIES_BYTES);
        }
        if (response.statusCode() != HttpURLConnection.HTTP_OK) {
            return null;
        }
        final long countriesVersion = ServerMapCatalog.parseCountriesVersion(response.body());
        if (countriesVersion <= localDataVersion || countriesVersion != expectedVersion) {
            return null;
        }
        return new UpdatedCountries(response.body(), countriesVersion);
    }

    @NonNull
    private HttpFetchResponse httpGet(@NonNull final String urlString, final int maxBytes) throws IOException {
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
                final String body = readUtf8(inputStream, maxBytes);
                return new HttpFetchResponse(statusCode, body);
            }
        } finally {
            connection.disconnect();
        }
    }

    @NonNull
    private static String readUtf8(@NonNull final InputStream inputStream, final int maxBytes) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buffer = new byte[8192];
        int totalRead = 0;
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            totalRead += read;
            if (totalRead > maxBytes) {
                throw new IOException("Server response exceeds size limit");
            }
            out.write(buffer, 0, read);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }
}
