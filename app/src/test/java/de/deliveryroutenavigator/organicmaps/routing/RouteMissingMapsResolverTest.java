package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;
import java.util.Map;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.location.LatLon;
import de.deliveryroutenavigator.organicmaps.routing.RouteMissingMapsResolver.MapAvailability;
import de.deliveryroutenavigator.organicmaps.routing.RouteMissingMapsResolver.MissingMapsResult;

public class RouteMissingMapsResolverTest {

    private static final String REGION_KARLSRUHE = "Germany_Baden-Wurttemberg_Karlsruhe";
    private static final String REGION_STUTTGART = "Germany_Baden-Wurttemberg_Stuttgart";
    private static final String REGION_MUNICH = "Germany_Bavaria_Munich";

    private static Stop stop(final String title, final double lat, final double lon) {
        return new Stop(MapObject.createMapObject(MapObject.SEARCH, title, "", lat, lon));
    }

    private static RouteMissingMapsResolver.MapAvailabilityProvider availabilityFrom(
            final Map<String, MapAvailability> states) {
        return countryId -> {
            final MapAvailability availability = states.get(countryId);
            return availability != null ? availability : MapAvailability.AVAILABLE;
        };
    }

    @Test
    public void findMissingMaps_emptyRoute_returnsEmpty() {
        final MissingMapsResult result = RouteMissingMapsResolver.findMissingMaps(
                Route.empty(),
                List.of(),
                true,
                (lat, lon) -> REGION_KARLSRUHE,
                countryId -> MapAvailability.MISSING);

        assertTrue(result.isEmpty());
        assertFalse(result.hasDownloadableMaps());
        assertFalse(result.hasDownloadingMaps());
    }

    @Test
    public void findMissingMaps_singleStopOutsideDownloadedMaps_returnsMissingMap() {
        final Route route = new Route(null, List.of(stop("Munich", 48.1351, 11.5820)), null);

        final MissingMapsResult result = RouteMissingMapsResolver.findMissingMaps(
                route,
                List.of(),
                false,
                (lat, lon) -> REGION_MUNICH,
                countryId -> MapAvailability.MISSING);

        assertFalse(result.isEmpty());
        assertTrue(result.hasDownloadableMaps());
        assertEquals(List.of(REGION_MUNICH), result.downloadableCountryIds());
        assertEquals(List.of(), result.downloadingCountryIds());
        assertEquals(List.of(REGION_MUNICH), result.allMissingCountryIds());
    }

    @Test
    public void findMissingMaps_deduplicatesAndSeparatesDownloadableAndDownloadingMaps() {
        final Route route = new Route(
                stop("Karlsruhe", 49.0069, 8.4037),
                List.of(
                        stop("Stuttgart 1", 48.7758, 9.1829),
                        stop("Munich 1", 48.1351, 11.5820),
                        stop("Munich 2", 48.1500, 11.5700)),
                stop("Stuttgart 2", 48.7800, 9.1900));

        final Map<String, MapAvailability> states = Map.of(
                REGION_KARLSRUHE, MapAvailability.AVAILABLE,
                REGION_STUTTGART, MapAvailability.DOWNLOADING,
                REGION_MUNICH, MapAvailability.MISSING);

        final MissingMapsResult result = RouteMissingMapsResolver.findMissingMaps(
                route,
                List.of(),
                false,
                (lat, lon) -> {
                    if (lon < 8.8) {
                        return REGION_KARLSRUHE;
                    }
                    if (lon < 10.0) {
                        return REGION_STUTTGART;
                    }
                    return REGION_MUNICH;
                },
                availabilityFrom(states));

        assertEquals(List.of(REGION_MUNICH), result.downloadableCountryIds());
        assertEquals(List.of(REGION_STUTTGART), result.downloadingCountryIds());
        assertEquals(List.of(REGION_MUNICH, REGION_STUTTGART), result.allMissingCountryIds());
    }

    @Test
    public void findMissingMaps_corridorNotSampledWhenStopMapsAreAlreadyMissing() {
        final Route route = new Route(
                stop("Karlsruhe", 49.0069, 8.4037),
                List.of(),
                stop("Munich", 48.1351, 11.5820));

        final Map<String, MapAvailability> states = Map.of(
                REGION_KARLSRUHE, MapAvailability.AVAILABLE,
                REGION_STUTTGART, MapAvailability.MISSING,
                REGION_MUNICH, MapAvailability.MISSING);

        final MissingMapsResult result = RouteMissingMapsResolver.findMissingMaps(
                route,
                List.of(),
                true,
                (lat, lon) -> {
                    if (lon < 8.8) {
                        return REGION_KARLSRUHE;
                    }
                    if (lon < 10.5) {
                        return REGION_STUTTGART;
                    }
                    return REGION_MUNICH;
                },
                availabilityFrom(states));

        assertEquals(List.of(REGION_MUNICH), result.downloadableCountryIds());
    }

    @Test
    public void findMissingMaps_corridorSampledWhenAllStopMapsArePresentAndIncludeCorridorIsTrue() {
        final Route route = new Route(
                stop("Karlsruhe", 49.0069, 8.4037),
                List.of(),
                stop("Munich", 48.1351, 11.5820));

        final Map<String, MapAvailability> states = Map.of(
                REGION_KARLSRUHE, MapAvailability.AVAILABLE,
                REGION_STUTTGART, MapAvailability.MISSING,
                REGION_MUNICH, MapAvailability.AVAILABLE);

        final RouteMissingMapsResolver.CountryFinder finder = (lat, lon) -> {
            if (lon < 8.8) {
                return REGION_KARLSRUHE;
            }
            if (lon < 10.5) {
                return REGION_STUTTGART;
            }
            return REGION_MUNICH;
        };

        final MissingMapsResult withoutCorridor = RouteMissingMapsResolver.findMissingMaps(
                route,
                List.of(),
                false,
                finder,
                availabilityFrom(states));
        assertTrue(withoutCorridor.isEmpty());

        final MissingMapsResult withCorridor = RouteMissingMapsResolver.findMissingMaps(
                route,
                List.of(),
                true,
                finder,
                availabilityFrom(states));
        assertEquals(List.of(REGION_STUTTGART), withCorridor.downloadableCountryIds());
    }

    @Test
    public void findMissingMaps_skipsCorridorSamplingOnSuccessfullyRoutedLegs() {
        final Route route = new Route(
                stop("Start", 49.0069, 8.4037),
                List.of(stop("Middle", 48.1351, 11.5820)),
                stop("End", 48.1400, 11.5900));

        final List<List<LatLon>> partialLegs = List.of(
                List.of(new LatLon(49.0069, 8.4037), new LatLon(48.1351, 11.5820)),
                List.of());

        final Map<String, MapAvailability> states = Map.of(
                REGION_KARLSRUHE, MapAvailability.AVAILABLE,
                REGION_STUTTGART, MapAvailability.MISSING,
                REGION_MUNICH, MapAvailability.AVAILABLE);

        final MissingMapsResult result = RouteMissingMapsResolver.findMissingMaps(
                route,
                partialLegs,
                true,
                (lat, lon) -> {
                    if (lon < 8.8) {
                        return REGION_KARLSRUHE;
                    }
                    if (lon < 10.5) {
                        return REGION_STUTTGART;
                    }
                    return REGION_MUNICH;
                },
                availabilityFrom(states));

        assertTrue(result.isEmpty());
    }

    @Test
    public void findMissingMaps_checksNonConsecutivePairsWhenNoPerLegPolylinesAndConsecutiveLegsClear() {
        final Route route = new Route(
                stop("West", 48.0, 8.0),
                List.of(stop("North", 49.0, 9.0)),
                stop("East", 48.0, 10.0));

        final Map<String, MapAvailability> states = Map.of(
                REGION_KARLSRUHE, MapAvailability.AVAILABLE,
                REGION_STUTTGART, MapAvailability.MISSING);

        final MissingMapsResult result = RouteMissingMapsResolver.findMissingMaps(
                route,
                List.of(),
                true,
                (lat, lon) -> (lat < 48.1 && lon > 8.5 && lon < 9.5)
                        ? REGION_STUTTGART
                        : REGION_KARLSRUHE,
                availabilityFrom(states));

        assertEquals(List.of(REGION_STUTTGART), result.downloadableCountryIds());
    }

    @Test
    public void findMissingMaps_ignoresNullAndBlankCountryIds() {
        final Route route = new Route(
                stop("Ocean", 0.0, 0.0),
                List.of(stop("Blank", 1.0, 1.0)),
                null);

        final MissingMapsResult result = RouteMissingMapsResolver.findMissingMaps(
                route,
                List.of(),
                true,
                (lat, lon) -> lat == 0.0 ? null : "   ",
                countryId -> MapAvailability.MISSING);

        assertTrue(result.isEmpty());
    }

    @Test
    public void haversineDistanceKm_computesExpectedDistanceBetweenKarlsruheAndMunich() {
        final double distanceKm =
                RouteMissingMapsResolver.haversineDistanceKm(49.0069, 8.4037, 48.1351, 11.5820);
        assertEquals(253.0, distanceKm, 5.0);
    }
}
