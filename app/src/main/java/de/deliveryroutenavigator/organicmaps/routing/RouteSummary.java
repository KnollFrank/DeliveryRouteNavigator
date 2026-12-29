package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import de.deliveryroutenavigator.organicmaps.routing.db.RouteEntity;
import de.deliveryroutenavigator.organicmaps.routing.db.RouteStopEntity;
import de.deliveryroutenavigator.organicmaps.routing.db.RouteWithStops;

public record RouteSummary(
        long id,
        @NonNull String name,
        long createdAt,
        long updatedAt,
        boolean isActive,
        int deliveryStopCount,
        int deliveredCount,
        int notDeliveredCount,
        int pendingCount,
        boolean hasStart,
        boolean hasEnd,
        @Nullable String startTitle,
        @Nullable String endTitle,
        @NonNull List<String> searchableTexts) {

    public RouteSummary {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(searchableTexts, "searchableTexts");
        searchableTexts = List.copyOf(searchableTexts);
    }

    public boolean isEmpty() {
        return !hasStart && !hasEnd && deliveryStopCount == 0;
    }

    public boolean hasOpenStops() {
        return pendingCount > 0 || notDeliveredCount > 0;
    }

    public boolean isCompleted() {
        return deliveryStopCount > 0 && pendingCount == 0 && notDeliveredCount == 0;
    }

    public int progressPercent() {
        if (deliveryStopCount <= 0) {
            return 0;
        }
        return Math.round((deliveredCount * 100f) / deliveryStopCount);
    }

    @NonNull
    public String displayName(@NonNull final Locale locale, @NonNull final ZoneId zoneId) {
        return RouteNameFormatter.displayName(name, createdAt, locale, zoneId);
    }

    public boolean matchesQuery(@Nullable final String query,
                                @NonNull final Locale locale,
                                @NonNull final ZoneId zoneId) {
        if (query == null) {
            return true;
        }
        final String normalizedQuery = query.trim().toLowerCase(locale);
        if (normalizedQuery.isEmpty()) {
            return true;
        }
        if (displayName(locale, zoneId).toLowerCase(locale).contains(normalizedQuery)) {
            return true;
        }
        for (final String text : searchableTexts) {
            if (text.toLowerCase(locale).contains(normalizedQuery)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    public static RouteSummary from(@NonNull final RouteWithStops routeWithStops) {
        Objects.requireNonNull(routeWithStops, "routeWithStops");
        final RouteEntity entity = routeWithStops.route;
        final List<RouteStopEntity> sortedStops = new ArrayList<>(routeWithStops.stops);
        sortedStops.sort(Comparator.comparingInt(stop -> stop.position));

        boolean hasStart = false;
        boolean hasEnd = false;
        String startTitle = null;
        String endTitle = null;
        int deliveryStopCount = 0;
        int deliveredCount = 0;
        int notDeliveredCount = 0;
        int pendingCount = 0;
        final List<String> searchableTexts = new ArrayList<>();

        for (final RouteStopEntity stop : sortedStops) {
            addIfNotBlank(searchableTexts, stop.title);
            addIfNotBlank(searchableTexts, stop.subtitle);
            addIfNotBlank(searchableTexts, stop.address);

            switch (stop.stopRole) {
                case START -> {
                    if (!hasStart) {
                        hasStart = true;
                        startTitle = bestStopLabel(stop);
                    } else {
                        deliveryStopCount++;
                        switch (stop.deliveryStatus) {
                            case DELIVERED -> deliveredCount++;
                            case NOT_DELIVERED -> notDeliveredCount++;
                            case PENDING -> pendingCount++;
                        }
                    }
                }
                case END -> {
                    if (!hasEnd) {
                        hasEnd = true;
                        endTitle = bestStopLabel(stop);
                    } else {
                        deliveryStopCount++;
                        switch (stop.deliveryStatus) {
                            case DELIVERED -> deliveredCount++;
                            case NOT_DELIVERED -> notDeliveredCount++;
                            case PENDING -> pendingCount++;
                        }
                    }
                }
                case STOP -> {
                    deliveryStopCount++;
                    switch (stop.deliveryStatus) {
                        case DELIVERED -> deliveredCount++;
                        case NOT_DELIVERED -> notDeliveredCount++;
                        case PENDING -> pendingCount++;
                    }
                }
            }
        }

        return new RouteSummary(
                entity.id,
                entity.name,
                entity.createdAt,
                entity.updatedAt,
                entity.isActive,
                deliveryStopCount,
                deliveredCount,
                notDeliveredCount,
                pendingCount,
                hasStart,
                hasEnd,
                startTitle,
                endTitle,
                searchableTexts);
    }

    private static void addIfNotBlank(@NonNull final List<String> target, @Nullable final String value) {
        if (value != null) {
            final String trimmed = value.trim();
            if (!trimmed.isEmpty()) {
                target.add(trimmed);
            }
        }
    }

    @Nullable
    private static String bestStopLabel(@NonNull final RouteStopEntity stop) {
        if (!stop.title.trim().isEmpty()) {
            return stop.title.trim();
        }
        if (!stop.address.trim().isEmpty()) {
            return stop.address.trim();
        }
        return null;
    }
}
