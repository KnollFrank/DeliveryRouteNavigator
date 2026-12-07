package de.deliveryroutenavigator.organicmaps;

import app.organicmaps.sdk.downloader.MapManager;

class RegisteredStorageCallback {

    private final int slot;

    private RegisteredStorageCallback(final int slot) {
        this.slot = slot;
    }

    public static RegisteredStorageCallback register(final MapManager.StorageCallback storageCallback) {
        final int slot = MapManager.nativeSubscribe(storageCallback);
        return new RegisteredStorageCallback(slot);
    }

    public void unregister() {
        MapManager.nativeUnsubscribe(slot);
    }
}
