package de.deliveryroutenavigator.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class AppUpdateTest {

    private static final String SAMPLE_SHA256 =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void parseValidUpdateJsonExtractsAllFieldsAndIgnoresUnknownFields() {
        final String json = """
                {
                  "versionCode": 5,
                  "versionName": "1.2.0",
                  "minSdk": 26,
                  "apkUrl": "https://github.com/KnollFrank/DeliveryRouteNavigator-Releases/releases/download/v1.2.0/DeliveryRouteNavigator.apk",
                  "sha256": "0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF",
                  "sizeBytes": 42000000,
                  "changelog": "- Faster routing\\n- Bug fixes",
                  "extraNested": { "ignored": [1, true, null, "x"] }
                }
                """;

        final AppUpdateInfo info = AppUpdateInfo.parseJson(json);

        assertEquals(5, info.versionCode());
        assertEquals("1.2.0", info.versionName());
        assertEquals(26, info.minSdk());
        assertEquals(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Releases/releases/download/v1.2.0/DeliveryRouteNavigator.apk",
                info.apkUrl());
        assertEquals(SAMPLE_SHA256, info.sha256());
        assertEquals(42_000_000L, info.sizeBytes());
        assertEquals("- Faster routing\n- Bug fixes", info.changelog());
        assertTrue(info.isNewerThan(4));
        assertFalse(info.isNewerThan(5));
        assertTrue(info.isCompatibleWithSdk(26));
        assertFalse(info.isCompatibleWithSdk(25));
    }

    @Test
    public void rejectsInsecureRemoteHttpApkUrl() {
        final String json = """
                {
                  "versionCode": 2,
                  "versionName": "1.1.0",
                  "apkUrl": "http://example.com/DeliveryRouteNavigator.apk",
                  "sha256": "%s"
                }
                """.formatted(SAMPLE_SHA256);

        assertThrows(IllegalArgumentException.class, () -> AppUpdateInfo.parseJson(json));
    }

    @Test
    public void allowsLocalhostHttpApkUrlForTesting() {
        final String json = """
                {
                  "versionCode": 2,
                  "versionName": "1.1.0",
                  "apkUrl": "http://localhost:8080/DeliveryRouteNavigator.apk",
                  "sha256": "%s"
                }
                """.formatted(SAMPLE_SHA256);

        final AppUpdateInfo info = AppUpdateInfo.parseJson(json);
        assertEquals("http://localhost:8080/DeliveryRouteNavigator.apk", info.apkUrl());
        assertNull(info.changelog());
    }

    @Test
    public void rejectsInvalidSha256() {
        final String json = """
                {
                  "versionCode": 2,
                  "versionName": "1.1.0",
                  "apkUrl": "https://github.com/KnollFrank/DeliveryRouteNavigator-Releases/releases/download/v1.1.0/DeliveryRouteNavigator.apk",
                  "sha256": "not-a-valid-hash"
                }
                """;

        assertThrows(IllegalArgumentException.class, () -> AppUpdateInfo.parseJson(json));
    }

    @Test
    public void checkSyncDetectsNewerCompatibleRelease() {
        final String body = """
                {
                  "versionCode": 3,
                  "versionName": "1.2.0",
                  "minSdk": 26,
                  "apkUrl": "https://github.com/KnollFrank/DeliveryRouteNavigator-Releases/releases/download/v1.2.0/DeliveryRouteNavigator.apk",
                  "sha256": "%s"
                }
                """.formatted(SAMPLE_SHA256);

        final AppUpdateChecker.Result result = AppUpdateChecker.checkSync(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Releases/releases/latest/download/update.json",
                2,
                34,
                (url, maxBytes) -> new AppUpdateChecker.HttpFetchResponse(HttpURLConnection.HTTP_OK, body));

        assertEquals(AppUpdateChecker.Status.UPDATE_AVAILABLE, result.status());
        assertNotNull(result.updateInfo());
        assertEquals(3, result.updateInfo().versionCode());
    }

    @Test
    public void checkSyncReturnsUpToDateWhenVersionNotNewerOrIncompatibleSdk() {
        final String body = """
                {
                  "versionCode": 3,
                  "versionName": "1.2.0",
                  "minSdk": 35,
                  "apkUrl": "https://github.com/KnollFrank/DeliveryRouteNavigator-Releases/releases/download/v1.2.0/DeliveryRouteNavigator.apk",
                  "sha256": "%s"
                }
                """.formatted(SAMPLE_SHA256);

        final AppUpdateChecker.Result sameVersion = AppUpdateChecker.checkSync(
                "https://example.org/update.json",
                3,
                36,
                (url, maxBytes) -> new AppUpdateChecker.HttpFetchResponse(HttpURLConnection.HTTP_OK, body));
        assertEquals(AppUpdateChecker.Status.UP_TO_DATE, sameVersion.status());

        final AppUpdateChecker.Result tooOldSdk = AppUpdateChecker.checkSync(
                "https://example.org/update.json",
                1,
                34,
                (url, maxBytes) -> new AppUpdateChecker.HttpFetchResponse(HttpURLConnection.HTTP_OK, body));
        assertEquals(AppUpdateChecker.Status.UP_TO_DATE, tooOldSdk.status());
    }

    @Test
    public void checkSyncReturnsErrorOnHttpOrNetworkFailure() {
        final AppUpdateChecker.Result http404 = AppUpdateChecker.checkSync(
                "https://example.org/update.json",
                1,
                34,
                (url, maxBytes) -> new AppUpdateChecker.HttpFetchResponse(HttpURLConnection.HTTP_NOT_FOUND, ""));
        assertEquals(AppUpdateChecker.Status.ERROR, http404.status());
        assertEquals("HTTP 404", http404.errorMessage());

        final AppUpdateChecker.Result ioFailure = AppUpdateChecker.checkSync(
                "https://example.org/update.json",
                1,
                34,
                (url, maxBytes) -> {
                    throw new IOException("Connection refused");
                });
        assertEquals(AppUpdateChecker.Status.ERROR, ioFailure.status());
        assertEquals("Connection refused", ioFailure.errorMessage());
    }

    @Test
    public void verifySha256DetectsMatchingAndTamperedFiles() throws IOException {
        final File file = temporaryFolder.newFile("sample.apk");
        Files.writeString(file.toPath(), "delivery-route-navigator-apk-content", StandardCharsets.UTF_8);

        final String expected = AppUpdateDownloader.computeSha256Hex(file);
        assertEquals(64, expected.length());
        assertTrue(AppUpdateDownloader.verifySha256(file, expected));
        assertTrue(AppUpdateDownloader.verifySha256(file, expected.toUpperCase()));
        assertFalse(AppUpdateDownloader.verifySha256(file, SAMPLE_SHA256));
    }
}
