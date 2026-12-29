package de.deliveryroutenavigator.organicmaps.routing.management;

import androidx.annotation.NonNull;

import java.util.Objects;

import de.deliveryroutenavigator.organicmaps.routing.RouteSummary;

public sealed interface RouteListItem permits RouteListItem.SectionHeader, RouteListItem.RouteItem {

    enum Section {
        ACTIVE,
        TODAY,
        PAST
    }

    record SectionHeader(@NonNull Section section) implements RouteListItem {
        public SectionHeader {
            Objects.requireNonNull(section, "section");
        }
    }

    record RouteItem(@NonNull RouteSummary summary) implements RouteListItem {
        public RouteItem {
            Objects.requireNonNull(summary, "summary");
        }
    }
}
