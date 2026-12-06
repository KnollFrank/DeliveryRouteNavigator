package de.deliveryroutenavigator;

import android.content.Context;

import app.organicmaps.sdk.OrganicMaps;

public class DeliveryRouteNavigatorApplication extends android.app.Application {

    private OrganicMaps organicMaps;

    public static DeliveryRouteNavigatorApplication getInstance(final Context context) {
        return (DeliveryRouteNavigatorApplication) context.getApplicationContext();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        organicMaps =
                new OrganicMaps(
                        getApplicationContext(),
                        "example",
                        BuildConfig.APPLICATION_ID,
                        BuildConfig.VERSION_CODE,
                        BuildConfig.VERSION_NAME);
    }

    public OrganicMaps getOrganicMaps() {
        return organicMaps;
    }
}
