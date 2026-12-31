package de.deliveryroutenavigator.organicmaps.routing;

public enum StopOrder {

    FIRST(0),
    AUTO(1),
    LAST(2);

    private final int sequenceOrder;

    StopOrder(final int sequenceOrder) {
        this.sequenceOrder = sequenceOrder;
    }

    public int sequenceOrder() {
        return sequenceOrder;
    }
}
