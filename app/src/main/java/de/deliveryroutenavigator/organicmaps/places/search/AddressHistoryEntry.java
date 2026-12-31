package de.deliveryroutenavigator.organicmaps.places.search;

import androidx.annotation.NonNull;

import java.util.Objects;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.bookmarks.data.RoadWarningMarkType;

public record AddressHistoryEntry(
        @NonNull String dedupKey,
        @NonNull String title,
        @NonNull String subtitle,
        @NonNull String address,
        double lat,
        double lon,
        long lastUsedAt) {

    public AddressHistoryEntry {
        Objects.requireNonNull(dedupKey, "dedupKey");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(subtitle, "subtitle");
        Objects.requireNonNull(address, "address");
    }

    @NonNull
    public String displayTitle() {
        final String cleanTitle = title.trim();
        if (!cleanTitle.isEmpty()) {
            return cleanTitle;
        }
        return address.trim();
    }

    @NonNull
    public String displaySecondaryText() {
        final String cleanTitle = title.trim();
        final String cleanAddress = address.trim();
        final String cleanSubtitle = subtitle.trim();
        if (!cleanTitle.isEmpty()) {
            if (!cleanAddress.isEmpty() && !cleanAddress.equalsIgnoreCase(cleanTitle)) {
                return cleanAddress;
            }
            if (!cleanSubtitle.isEmpty() && !cleanSubtitle.equalsIgnoreCase(cleanTitle)) {
                return cleanSubtitle;
            }
            return "";
        }
        if (!cleanSubtitle.isEmpty() && !cleanSubtitle.equalsIgnoreCase(cleanAddress)) {
            return cleanSubtitle;
        }
        return "";
    }

    @NonNull
    public MapObject toMapObject() {
        return new MapObject(
                MapObject.SEARCH,
                title,
                "",
                subtitle,
                address,
                lat,
                lon,
                "",
                null,
                MapObject.OPENING_MODE_PREVIEW,
                "",
                "",
                RoadWarningMarkType.UNKNOWN.ordinal(),
                new String[0]);
    }
}
