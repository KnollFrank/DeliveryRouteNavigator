package de.deliveryroutenavigator.organicmaps.places.detail;

public final class StopDetailNavigation {

    public static final int NO_STOP_INDEX = -1;

    private StopDetailNavigation() {
    }

    public static boolean hasPreviousStop(final int currentStopIndex, final int stopCount) {
        return previousStopIndex(currentStopIndex, stopCount) != NO_STOP_INDEX;
    }

    public static boolean hasNextStop(final int currentStopIndex, final int stopCount) {
        return nextStopIndex(currentStopIndex, stopCount) != NO_STOP_INDEX;
    }

    public static int previousStopIndex(final int currentStopIndex, final int stopCount) {
        if (currentStopIndex <= 0 || currentStopIndex >= stopCount) {
            return NO_STOP_INDEX;
        }
        return currentStopIndex - 1;
    }

    public static int nextStopIndex(final int currentStopIndex, final int stopCount) {
        if (currentStopIndex < 0 || currentStopIndex + 1 >= stopCount) {
            return NO_STOP_INDEX;
        }
        return currentStopIndex + 1;
    }

    public static int clampStopIndex(final int requestedStopIndex, final int stopCount) {
        if (stopCount <= 0) {
            return NO_STOP_INDEX;
        }
        if (requestedStopIndex < 0) {
            return 0;
        }
        return Math.min(requestedStopIndex, stopCount - 1);
    }
}
