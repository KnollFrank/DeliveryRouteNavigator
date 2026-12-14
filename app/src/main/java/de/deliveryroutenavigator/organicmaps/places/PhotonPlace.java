package de.deliveryroutenavigator.organicmaps.places;

import androidx.annotation.NonNull;

public record PhotonPlace(
        String name,
        String street,
        String houseNumber,
        String postcode,
        String city,
        String state,
        String country,
        double latitude,
        double longitude
) {

    public @NonNull String getDisplayName() {
        if (name != null && !name.trim().isEmpty()) {
            return name;
        }
        if (street != null && !street.trim().isEmpty()) {
            final StringBuilder sb = new StringBuilder(street);
            if (houseNumber != null && !houseNumber.trim().isEmpty()) {
                sb.append(" ").append(houseNumber);
            }
            return sb.toString();
        }
        if (city != null && !city.trim().isEmpty()) {
            return city;
        }
        return "Unbekannter Ort";
    }

    public @NonNull String getFormattedAddress() {
        final StringBuilder sb = new StringBuilder();
        if (street != null && !street.trim().isEmpty()) {
            sb.append(street);
            if (houseNumber != null && !houseNumber.trim().isEmpty()) {
                sb.append(" ").append(houseNumber);
            }
        }
        if (postcode != null && !postcode.trim().isEmpty()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(postcode);
        }
        if (city != null && !city.trim().isEmpty()) {
            if (postcode == null || postcode.trim().isEmpty()) {
                if (sb.length() > 0) sb.append(", ");
            } else {
                sb.append(" ");
            }
            sb.append(city);
        }
        if (sb.length() == 0 && country != null) {
            sb.append(country);
        }
        return sb.toString();
    }
}