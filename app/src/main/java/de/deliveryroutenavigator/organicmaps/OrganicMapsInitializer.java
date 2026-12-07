package de.deliveryroutenavigator.organicmaps;

import java.io.IOException;
import java.util.function.Consumer;

import app.organicmaps.sdk.OrganicMaps;

public class OrganicMapsInitializer {

    private OrganicMapsInitializer() {
    }

    public static void initializeOrganicMapsAndThen(final OrganicMaps organicMaps,
                                                    final Consumer<OrganicMaps> runWhenReady) {
        try {
            organicMaps.init();
        } catch (final IOException exception) {
            throw new RuntimeException(exception);
        }
        organicMaps.getMapsReadiness().runWhenReady(() -> runWhenReady.accept(organicMaps));
    }
}
