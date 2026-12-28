package de.deliveryroutenavigator.organicmaps.downloader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class ServerMapCatalogTest {

    @Test
    public void parsesAvailableMapsCatalogWithAncestorsAndSize() {
        final String json = """
                {
                  "version": 261226,
                  "maps": [
                    {
                      "id": "Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen",
                      "ancestors": [
                        "Germany",
                        "Germany_Baden-Wurttemberg"
                      ],
                      "size": 87087247
                    }
                  ]
                }
                """;

        final ServerMapCatalog catalog = ServerMapCatalog.parse(json);

        assertEquals(261226L, catalog.getVersion());
        assertFalse(catalog.isEmpty());

        assertTrue(catalog.isHostedLeaf("Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen"));
        assertFalse(catalog.isHostedLeaf("Germany"));
        assertFalse(catalog.isHostedLeaf("Algeria"));

        assertTrue(catalog.isVisibleNode("Germany"));
        assertTrue(catalog.isVisibleNode("Germany_Baden-Wurttemberg"));
        assertTrue(catalog.isVisibleNode("Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen"));
        assertFalse(catalog.isVisibleNode("Algeria"));
        assertFalse(catalog.isVisibleNode("Germany_Bavaria"));
        assertFalse(catalog.isVisibleNode(null));

        assertEquals(
                List.of("Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen"),
                catalog.getHostedLeafIds("Germany"));
        assertEquals(
                List.of("Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen"),
                catalog.getHostedLeafIds("Germany_Baden-Wurttemberg"));
        assertEquals(
                List.of("Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen"),
                catalog.getHostedLeafIds("Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen"));
        assertEquals(List.of(), catalog.getHostedLeafIds("Algeria"));
        assertEquals(
                List.of("Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen"),
                catalog.getAllHostedLeafIds());

        assertEquals(87087247L, catalog.getSizeForNode("Germany"));
        assertEquals(87087247L, catalog.getSizeForNode("Germany_Baden-Wurttemberg"));
        assertEquals(87087247L, catalog.getSizeForNode("Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen"));
        assertEquals(-1L, catalog.getSizeForNode("Algeria"));
    }

    @Test
    public void ignoresWorldMapsAndCountriesRootInAvailableMapsCatalog() {
        final String json = """
                {
                  "version": 261226,
                  "maps": [
                    { "id": "World", "ancestors": ["Countries"], "size": 1000 },
                    { "id": "WorldCoasts", "ancestors": ["Countries"], "size": 2000 },
                    {
                      "id": "Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen",
                      "ancestors": ["Countries", "Germany"],
                      "size": 87087247
                    }
                  ]
                }
                """;

        final ServerMapCatalog catalog = ServerMapCatalog.parse(json);

        assertFalse(catalog.isHostedLeaf("World"));
        assertFalse(catalog.isHostedLeaf("WorldCoasts"));
        assertFalse(catalog.isVisibleNode("World"));
        assertFalse(catalog.isVisibleNode("WorldCoasts"));
        assertFalse(catalog.isVisibleNode("Countries"));
        assertTrue(catalog.isVisibleNode("Germany"));
        assertEquals(
                List.of("Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen"),
                catalog.getAllHostedLeafIds());
    }

    @Test
    public void aggregatesMultipleHostedMapsUnderSharedAncestors() {
        final String json = """
                {
                  "version": 261226,
                  "maps": [
                    {
                      "id": "Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen",
                      "ancestors": ["Germany", "Germany_Baden-Wurttemberg"],
                      "size": 100
                    },
                    {
                      "id": "Germany_Baden-Wurttemberg_Regierungsbezirk Stuttgart",
                      "ancestors": ["Germany", "Germany_Baden-Wurttemberg"],
                      "size": 250
                    },
                    {
                      "id": "Germany_Bavaria_Upper Bavaria",
                      "ancestors": ["Germany", "Germany_Bavaria"],
                      "size": 400
                    }
                  ]
                }
                """;

        final ServerMapCatalog catalog = ServerMapCatalog.parse(json);

        assertEquals(3, catalog.getHostedLeafIds("Germany").size());
        assertEquals(2, catalog.getHostedLeafIds("Germany_Baden-Wurttemberg").size());
        assertEquals(1, catalog.getHostedLeafIds("Germany_Bavaria").size());
        assertEquals(750L, catalog.getSizeForNode("Germany"));
        assertEquals(350L, catalog.getSizeForNode("Germany_Baden-Wurttemberg"));
        assertEquals(400L, catalog.getSizeForNode("Germany_Bavaria"));
    }

    @Test
    public void parsesCountriesJsonTreeFormat() {
        final String json = """
                {
                  "id": "Countries",
                  "v": 261226,
                  "g": [
                    { "id": "World", "s": 500 },
                    { "id": "WorldCoasts", "s": 600 },
                    {
                      "id": "Germany",
                      "g": [
                        {
                          "id": "Germany_Baden-Wurttemberg",
                          "g": [
                            {
                              "id": "Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen",
                              "s": 87087247
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;

        final ServerMapCatalog catalog = ServerMapCatalog.parse(json);

        assertEquals(261226L, catalog.getVersion());
        assertFalse(catalog.isVisibleNode("Countries"));
        assertFalse(catalog.isVisibleNode("World"));
        assertTrue(catalog.isVisibleNode("Germany"));
        assertTrue(catalog.isVisibleNode("Germany_Baden-Wurttemberg"));
        assertTrue(catalog.isHostedLeaf("Germany_Baden-Wurttemberg_Regierungsbezirk Tubingen"));
        assertEquals(87087247L, catalog.getSizeForNode("Germany"));
    }

    @Test
    public void handlesEmptyAvailableMapsCatalog() {
        final ServerMapCatalog catalog = ServerMapCatalog.parse("{\"version\": 261226, \"maps\": []}");

        assertTrue(catalog.isEmpty());
        assertEquals(261226L, catalog.getVersion());
        assertEquals(List.of(), catalog.getAllHostedLeafIds());
        assertFalse(catalog.isVisibleNode("Germany"));
    }

    @Test
    public void handlesUnicodeAndEscapedStringsInJson() {
        final String json = """
                {
                  "version": 261226,
                  "maps": [
                    {
                      "id": "Cote d\\u0027Ivoire",
                      "ancestors": ["Africa\\/West"],
                      "size": 1234
                    }
                  ]
                }
                """;

        final ServerMapCatalog catalog = ServerMapCatalog.parse(json);

        assertTrue(catalog.isHostedLeaf("Cote d'Ivoire"));
        assertTrue(catalog.isVisibleNode("Africa/West"));
        assertEquals(1234L, catalog.getSizeForNode("Africa/West"));
    }

    @Test
    public void rejectsMalformedOrUnsupportedJson() {
        assertThrows(IllegalArgumentException.class, () -> ServerMapCatalog.parse(""));
        assertThrows(IllegalArgumentException.class, () -> ServerMapCatalog.parse("[]"));
        assertThrows(IllegalArgumentException.class, () -> ServerMapCatalog.parse("{\"version\": 1}"));
        assertThrows(IllegalArgumentException.class, () -> ServerMapCatalog.parse("{\"maps\": {}}"));
        assertThrows(IllegalArgumentException.class, () -> ServerMapCatalog.parse("{invalid}"));
    }

    @Test
    public void buildsCatalogUrlsWithNormalizedTrailingSlash() {
        assertEquals(
                "http://localhost:8080/maps/261226/available_maps.json",
                ServerMapCatalog.buildVersionCatalogUrl("http://localhost:8080/", "261226"));
        assertEquals(
                "http://localhost:8080/maps/261226/available_maps.json",
                ServerMapCatalog.buildVersionCatalogUrl("http://localhost:8080", "261226"));
        assertEquals(
                "http://localhost:8080/maps/available_maps.json",
                ServerMapCatalog.buildFallbackCatalogUrl("http://localhost:8080/"));
        assertEquals(
                "http://localhost:8080/maps/available_maps.json",
                ServerMapCatalog.buildFallbackCatalogUrl("http://localhost:8080"));
    }

    @Test
    public void buildsGitHubReleasesCatalogUrls() {
        assertEquals(
                "https://github.com/myuser/my-maps/releases/download/maps-261226/available_maps.json",
                ServerMapCatalog.buildVersionCatalogUrl(
                        "https://github.com/myuser/my-maps/releases/download/", "261226"));
        assertEquals(
                "https://github.com/myuser/my-maps/releases/latest/download/available_maps.json",
                ServerMapCatalog.buildFallbackCatalogUrl(
                        "https://github.com/myuser/my-maps/releases/download/"));
        assertEquals(
                "https://github.com/myuser/my-maps/releases/download/maps-261226/available_maps.json",
                ServerMapCatalog.buildVersionCatalogUrl(
                        "https://github.com/myuser/my-maps/releases/download/maps-261226/", "261226"));
        assertEquals(
                "https://github.com/myuser/my-maps/releases/download/maps-261226/available_maps.json",
                ServerMapCatalog.buildFallbackCatalogUrl(
                        "https://github.com/myuser/my-maps/releases/download/maps-261226"));
    }

    @Test
    public void buildsCountriesAndDataVersionUrls() {
        assertEquals(
                "http://localhost:8080/maps/261228/countries.json",
                ServerMapCatalog.buildVersionCountriesUrl("http://localhost:8080", "261228"));
        assertEquals(
                "http://localhost:8080/maps/countries.json",
                ServerMapCatalog.buildLatestCountriesUrl("http://localhost:8080/"));
        assertEquals(
                "http://localhost:8080/data_version.json",
                ServerMapCatalog.buildDataVersionUrl("http://localhost:8080"));

        assertEquals(
                "https://github.com/myuser/my-maps/releases/download/maps-261228/countries.json",
                ServerMapCatalog.buildVersionCountriesUrl(
                        "https://github.com/myuser/my-maps/releases/download/", "261228"));
        assertEquals(
                "https://github.com/myuser/my-maps/releases/latest/download/countries.json",
                ServerMapCatalog.buildLatestCountriesUrl(
                        "https://github.com/myuser/my-maps/releases/download/"));
        assertEquals(
                "https://github.com/myuser/my-maps/releases/latest/download/data_version.json",
                ServerMapCatalog.buildDataVersionUrl(
                        "https://github.com/myuser/my-maps/releases/download/"));

        assertEquals(
                "https://github.com/myuser/my-maps/releases/download/maps-261228/countries.json",
                ServerMapCatalog.buildVersionCountriesUrl(
                        "https://github.com/myuser/my-maps/releases/download/maps-261228/", "261228"));
        assertEquals(
                "https://github.com/myuser/my-maps/releases/download/maps-261228/countries.json",
                ServerMapCatalog.buildLatestCountriesUrl(
                        "https://github.com/myuser/my-maps/releases/download/maps-261228"));
        assertEquals(
                "https://github.com/myuser/my-maps/releases/download/maps-261228/data_version.json",
                ServerMapCatalog.buildDataVersionUrl(
                        "https://github.com/myuser/my-maps/releases/download/maps-261228"));
    }

    @Test
    public void parsesDataVersionJson() {
        assertEquals(261227L, ServerMapCatalog.parseDataVersion("[{\"0\": 261227}]"));
        assertEquals(261229L, ServerMapCatalog.parseDataVersion("[{\"0\": 261227}, {\"21041001\": 261229}]"));
        assertEquals(0L, ServerMapCatalog.parseDataVersion("[]"));
        assertEquals(0L, ServerMapCatalog.parseDataVersion("[{\"not_a_number\": 261227}]"));
        assertEquals(0L, ServerMapCatalog.parseDataVersion("{invalid}"));
    }

    @Test
    public void parsesCountriesVersion() {
        assertEquals(
                261228L,
                ServerMapCatalog.parseCountriesVersion(
                        "{\"v\": 261228, \"id\": \"Countries\", \"g\": [{\"id\": \"Germany\", \"s\": 123}]}"));
        assertEquals(0L, ServerMapCatalog.parseCountriesVersion("{\"v\": 261228, \"id\": \"Countries\", \"g\": []}"));
        assertEquals(0L, ServerMapCatalog.parseCountriesVersion("{\"version\": 261228, \"maps\": []}"));
        assertEquals(0L, ServerMapCatalog.parseCountriesVersion("{invalid}"));
    }
}
