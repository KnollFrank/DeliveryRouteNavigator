package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Objects;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public record SingleStopNavigationSession(
        int stopIndex,
        @NonNull Stop stop,
        boolean simulated,
        @NonNull Phase phase) {

    public enum Phase {
        AWAITING_LOCATION,
        AWAITING_BUILD,
        NAVIGATING
    }

    public SingleStopNavigationSession {
        Objects.requireNonNull(stop, "stop");
        Objects.requireNonNull(phase, "phase");
    }

    @NonNull
    public static SingleStopNavigationSession awaitingLocation(
            final int stopIndex,
            @NonNull final Stop stop,
            final boolean simulated) {
        return new SingleStopNavigationSession(stopIndex, stop, simulated, Phase.AWAITING_LOCATION);
    }

    @NonNull
    public static SingleStopNavigationSession awaitingBuild(
            final int stopIndex,
            @NonNull final Stop stop,
            final boolean simulated) {
        return new SingleStopNavigationSession(stopIndex, stop, simulated, Phase.AWAITING_BUILD);
    }

    @NonNull
    public SingleStopNavigationSession asNavigating() {
        return new SingleStopNavigationSession(stopIndex, stop, simulated, Phase.NAVIGATING);
    }

    public boolean isPreparing() {
        return phase == Phase.AWAITING_LOCATION || phase == Phase.AWAITING_BUILD;
    }

    public boolean isAwaitingBuild() {
        return phase == Phase.AWAITING_BUILD;
    }

    public boolean isNavigating() {
        return phase == Phase.NAVIGATING;
    }

    public int resolveStopIndex(@Nullable final Route currentRoute) {
        if (currentRoute == null) {
            return stopIndex;
        }
        final List<Stop> stops = currentRoute.stops();
        if (stopIndex >= 0
                && stopIndex < stops.size()
                && MapObject.same(stops.get(stopIndex).mapObject(), stop.mapObject())) {
            return stopIndex;
        }
        for (int i = 0; i < stops.size(); i++) {
            if (MapObject.same(stops.get(i).mapObject(), stop.mapObject())) {
                return i;
            }
        }
        return stopIndex;
    }

    public boolean isConsideredDestination(final int resolvedStopIndex, @Nullable final Route currentRoute) {
        if (currentRoute == null || currentRoute.stops().isEmpty()) {
            return true;
        }
        return resolvedStopIndex <= 0 || resolvedStopIndex >= currentRoute.stops().size() - 1;
    }
}
