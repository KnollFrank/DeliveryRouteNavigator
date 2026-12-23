package de.deliveryroutenavigator;

import android.content.Context;

import app.organicmaps.sdk.OrganicMaps;
import de.deliveryroutenavigator.organicmaps.routing.db.RouteDatabase;
import de.deliveryroutenavigator.organicmaps.routing.db.RouteRepository;

public class DeliveryRouteNavigatorApplication extends android.app.Application {

    private OrganicMaps organicMaps;
    private RouteRepository routeRepository;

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
        routeRepository = new RouteRepository(RouteDatabase.create(getApplicationContext()));
    }

    public OrganicMaps getOrganicMaps() {
        return organicMaps;
    }

    public RouteRepository getRouteRepository() {
        return routeRepository;
    }
}
