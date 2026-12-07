package de.deliveryroutenavigator.organicmaps;

import java.util.Objects;

public record CountryId(String value) {

    public CountryId {
        Objects.requireNonNull(value, "value must not be null");
    }
}

