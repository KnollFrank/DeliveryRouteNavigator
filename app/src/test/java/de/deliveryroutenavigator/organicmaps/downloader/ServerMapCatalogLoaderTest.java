package de.deliveryroutenavigator.organicmaps.downloader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ServerMapCatalogLoaderTest {

    private static final String GITHUB_SERVER =
            "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/download/";
    private static final String LOCAL_SERVER = "http://localhost:8080/";

    private static String availableMapsJson(final long version) {
        return """
                {
                  "version": %d,
                  "maps": [
                    {
                      "id": "Germany_Baden-Wurttemberg_Regierungsbezirk Freiburg",
                      "ancestors": ["Germany", "Germany_Baden-Wurttemberg"],
                      "size": 110594996
                    }
                  ]
                }
                """.formatted(version);
    }

    private static String countriesJson(final long version) {
        return """
                {
                  "v": %d,
                  "id": "Countries",
                  "g": [
                    {
                      "id": "Germany_Baden-Wurttemberg_Regierungsbezirk Freiburg",
                      "s": 110594996,
                      "h": "abc123def456"
                    }
                  ]
                }
                """.formatted(version);
    }

    @Test
    public void upToDateGitHubReleaseRequiresSingleRequestAndNoCountriesUpdate() {
        final Map<String, String> responses = Map.of(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/latest/download/available_maps.json",
                availableMapsJson(261227));
        final List<String> requestedUrls = new ArrayList<>();

        final ServerMapCatalogLoader.Result result = ServerMapCatalogLoader.fetchCatalog(
                GITHUB_SERVER, 261227L, recordingFetcher(responses, requestedUrls));

        assertTrue(result.isSuccess());
        assertFalse(result.hasUpdatedCountries());
        assertNull(result.updatedCountriesJson());
        assertNotNull(result.catalog());
        assertEquals(261227L, result.catalog().getVersion());
        assertEquals(
                List.of("https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/latest/download/available_maps.json"),
                requestedUrls);
    }

    @Test
    public void newerGitHubReleaseFetchesMatchingCountriesJson() {
        final String newCountries = countriesJson(261228);
        final Map<String, String> responses = new HashMap<>();
        responses.put(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/latest/download/available_maps.json",
                availableMapsJson(261228));
        responses.put(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/download/maps-261228/countries.json",
                newCountries);
        final List<String> requestedUrls = new ArrayList<>();

        final ServerMapCatalogLoader.Result result = ServerMapCatalogLoader.fetchCatalog(
                GITHUB_SERVER, 261227L, recordingFetcher(responses, requestedUrls));

        assertTrue(result.isSuccess());
        assertTrue(result.hasUpdatedCountries());
        assertEquals(261228L, result.updatedCountriesVersion());
        assertEquals(newCountries, result.updatedCountriesJson());
        assertNotNull(result.catalog());
        assertEquals(261228L, result.catalog().getVersion());
        assertEquals(
                List.of(
                        "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/latest/download/available_maps.json",
                        "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/download/maps-261228/countries.json"),
                requestedUrls);
    }

    @Test
    public void newerGitHubReleaseFallsBackToLatestCountriesJsonOn404() {
        final String newCountries = countriesJson(261228);
        final Map<String, String> responses = new HashMap<>();
        responses.put(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/latest/download/available_maps.json",
                availableMapsJson(261228));
        responses.put(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/latest/download/countries.json",
                newCountries);
        final List<String> requestedUrls = new ArrayList<>();

        final ServerMapCatalogLoader.Result result = ServerMapCatalogLoader.fetchCatalog(
                GITHUB_SERVER, 261227L, recordingFetcher(responses, requestedUrls));

        assertTrue(result.isSuccess());
        assertTrue(result.hasUpdatedCountries());
        assertEquals(261228L, result.updatedCountriesVersion());
        assertEquals(newCountries, result.updatedCountriesJson());
    }

    @Test
    public void newerServerWithoutMatchingCountriesFallsBackToLocalVersionCatalog() {
        final Map<String, String> responses = new HashMap<>();
        responses.put(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/latest/download/available_maps.json",
                availableMapsJson(261228));
        responses.put(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/download/maps-261227/available_maps.json",
                availableMapsJson(261227));
        final List<String> requestedUrls = new ArrayList<>();

        final ServerMapCatalogLoader.Result result = ServerMapCatalogLoader.fetchCatalog(
                GITHUB_SERVER, 261227L, recordingFetcher(responses, requestedUrls));

        assertTrue(result.isSuccess());
        assertFalse(result.hasUpdatedCountries());
        assertNotNull(result.catalog());
        assertEquals(261227L, result.catalog().getVersion());
    }

    @Test
    public void rejectsCountriesJsonWhoseVersionDoesNotMatchCatalog() {
        final Map<String, String> responses = new HashMap<>();
        responses.put(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/latest/download/available_maps.json",
                availableMapsJson(261228));
        responses.put(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/download/maps-261228/countries.json",
                countriesJson(261227));
        final List<String> requestedUrls = new ArrayList<>();

        final ServerMapCatalogLoader.Result result = ServerMapCatalogLoader.fetchCatalog(
                GITHUB_SERVER, 261227L, recordingFetcher(responses, requestedUrls));

        assertTrue(result.isSuccess());
        assertFalse(result.hasUpdatedCountries());
    }

    @Test
    public void discoversNewerVersionViaDataVersionJsonWhenRootCatalogMissing() {
        final String newCountries = countriesJson(261228);
        final Map<String, String> responses = new HashMap<>();
        responses.put("http://localhost:8080/data_version.json", "[{\"0\": 261228}]");
        responses.put("http://localhost:8080/maps/261228/available_maps.json", availableMapsJson(261228));
        responses.put("http://localhost:8080/maps/261228/countries.json", newCountries);
        final List<String> requestedUrls = new ArrayList<>();

        final ServerMapCatalogLoader.Result result = ServerMapCatalogLoader.fetchCatalog(
                LOCAL_SERVER, 261227L, recordingFetcher(responses, requestedUrls));

        assertTrue(result.isSuccess());
        assertTrue(result.hasUpdatedCountries());
        assertEquals(261228L, result.updatedCountriesVersion());
        assertEquals(newCountries, result.updatedCountriesJson());
        assertNotNull(result.catalog());
        assertEquals(261228L, result.catalog().getVersion());
    }

    @Test
    public void fallsBackToLocalVersionedCatalogWhenRootCatalogAndDataVersionReturn404() {
        final Map<String, String> responses = Map.of(
                "http://localhost:8080/maps/261227/available_maps.json",
                availableMapsJson(261227));
        final List<String> requestedUrls = new ArrayList<>();

        final ServerMapCatalogLoader.Result result = ServerMapCatalogLoader.fetchCatalog(
                LOCAL_SERVER, 261227L, recordingFetcher(responses, requestedUrls));

        assertTrue(result.isSuccess());
        assertFalse(result.hasUpdatedCountries());
        assertNotNull(result.catalog());
        assertEquals(261227L, result.catalog().getVersion());
    }

    @Test
    public void prefersLocalVersionCatalogWhenLocalIsAheadOfLatest() {
        final Map<String, String> responses = new HashMap<>();
        responses.put(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/latest/download/available_maps.json",
                availableMapsJson(261226));
        responses.put(
                "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/download/maps-261227/available_maps.json",
                availableMapsJson(261227));
        final List<String> requestedUrls = new ArrayList<>();

        final ServerMapCatalogLoader.Result result = ServerMapCatalogLoader.fetchCatalog(
                GITHUB_SERVER, 261227L, recordingFetcher(responses, requestedUrls));

        assertTrue(result.isSuccess());
        assertFalse(result.hasUpdatedCountries());
        assertNotNull(result.catalog());
        assertEquals(261227L, result.catalog().getVersion());
    }

    @Test
    public void returnsErrorOnHttpServerFailure() {
        final ServerMapCatalogLoader.Result result = ServerMapCatalogLoader.fetchCatalog(
                GITHUB_SERVER,
                261227L,
                (url, maxBytes) -> new ServerMapCatalogLoader.HttpFetchResponse(
                        HttpURLConnection.HTTP_INTERNAL_ERROR, ""));

        assertFalse(result.isSuccess());
        assertFalse(result.hasUpdatedCountries());
        assertEquals("HTTP 500", result.errorMessage());
    }

    private static ServerMapCatalogLoader.HttpFetcher recordingFetcher(
            final Map<String, String> responses,
            final List<String> requestedUrls) {
        return (url, maxBytes) -> {
            requestedUrls.add(url);
            final String body = responses.get(url);
            if (body != null) {
                return new ServerMapCatalogLoader.HttpFetchResponse(HttpURLConnection.HTTP_OK, body);
            }
            return new ServerMapCatalogLoader.HttpFetchResponse(HttpURLConnection.HTTP_NOT_FOUND, "");
        };
    }
}
