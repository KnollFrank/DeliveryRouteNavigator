package de.deliveryroutenavigator.organicmaps.routing.management;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import de.deliveryroutenavigator.organicmaps.routing.RouteNameFormatter;
import de.deliveryroutenavigator.organicmaps.routing.RouteSummary;

public final class RouteListGrouper {

    private static final Comparator<RouteSummary> BY_CREATED_DESC_THEN_UPDATED_DESC =
            Comparator.comparingLong(RouteSummary::createdAt)
                    .reversed()
                    .thenComparing(Comparator.comparingLong(RouteSummary::updatedAt).reversed());

    private RouteListGrouper() {
    }

    @NonNull
    public static List<RouteListItem> groupAndFilter(
            @NonNull final List<RouteSummary> routes,
            @Nullable final String query,
            final long nowMillis,
            @NonNull final Locale locale,
            @NonNull final ZoneId zoneId) {
        Objects.requireNonNull(routes, "routes");
        Objects.requireNonNull(locale, "locale");
        Objects.requireNonNull(zoneId, "zoneId");

        final List<RouteSummary> activeRoutes = new ArrayList<>();
        final List<RouteSummary> todayRoutes = new ArrayList<>();
        final List<RouteSummary> pastRoutes = new ArrayList<>();

        for (final RouteSummary summary : routes) {
            if (!summary.matchesQuery(query, locale, zoneId)) {
                continue;
            }
            if (summary.isActive()) {
                activeRoutes.add(summary);
            } else if (RouteNameFormatter.isSameDay(summary.createdAt(), nowMillis, zoneId)) {
                todayRoutes.add(summary);
            } else {
                pastRoutes.add(summary);
            }
        }

        todayRoutes.sort(BY_CREATED_DESC_THEN_UPDATED_DESC);
        pastRoutes.sort(BY_CREATED_DESC_THEN_UPDATED_DESC);

        final List<RouteListItem> items = new ArrayList<>(
                activeRoutes.size() + todayRoutes.size() + pastRoutes.size() + 3);
        appendSection(items, RouteListItem.Section.ACTIVE, activeRoutes);
        appendSection(items, RouteListItem.Section.TODAY, todayRoutes);
        appendSection(items, RouteListItem.Section.PAST, pastRoutes);
        return List.copyOf(items);
    }

    private static void appendSection(@NonNull final List<RouteListItem> target,
                                      @NonNull final RouteListItem.Section section,
                                      @NonNull final List<RouteSummary> sectionRoutes) {
        if (sectionRoutes.isEmpty()) {
            return;
        }
        target.add(new RouteListItem.SectionHeader(section));
        for (final RouteSummary summary : sectionRoutes) {
            target.add(new RouteListItem.RouteItem(summary));
        }
    }
}
