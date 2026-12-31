package de.deliveryroutenavigator;

import android.content.Context;

import app.organicmaps.sdk.OrganicMaps;
import de.deliveryroutenavigator.organicmaps.routing.db.AddressHistoryRepository;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegCacheRepository;
import de.deliveryroutenavigator.organicmaps.routing.db.RouteDatabase;
import de.deliveryroutenavigator.organicmaps.routing.db.RouteRepository;

public class DeliveryRouteNavigatorApplication extends android.app.Application {

    private OrganicMaps organicMaps;
    private RouteDatabase routeDatabase;
    private RouteRepository routeRepository;
    private RoadLegCacheRepository roadLegCacheRepository;
    private AddressHistoryRepository addressHistoryRepository;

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
        routeDatabase = RouteDatabase.create(getApplicationContext());
        routeRepository = new RouteRepository(routeDatabase);
        roadLegCacheRepository = new RoadLegCacheRepository(routeDatabase);
        addressHistoryRepository = new AddressHistoryRepository(routeDatabase);
    }

    public OrganicMaps getOrganicMaps() {
        return organicMaps;
    }

    public RouteRepository getRouteRepository() {
        return routeRepository;
    }

    public RoadLegCacheRepository getRoadLegCacheRepository() {
        return roadLegCacheRepository;
    }

    public AddressHistoryRepository getAddressHistoryRepository() {
        return addressHistoryRepository;
    }
}
