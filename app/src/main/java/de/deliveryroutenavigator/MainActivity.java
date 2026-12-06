package de.deliveryroutenavigator;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapController;
import app.organicmaps.sdk.MapRenderingListener;

public class MainActivity extends AppCompatActivity implements MapRenderingListener {

    private MapController mapController;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        OrganicMapsHelper.initializeOrganicMapsAndThen(
                DeliveryRouteNavigatorApplication
                        .getInstance(this)
                        .getOrganicMaps(),
                organicMaps -> {
                    setContentView(R.layout.activity_main);
                    ViewCompat.setOnApplyWindowInsetsListener(
                            findViewById(R.id.main),
                            (view, insets) -> {
                                final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                                view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                                return insets;
                            });
                    mapController =
                            new MapController(
                                    findViewById(R.id.map),
                                    organicMaps.getLocationHelper(),
                                    this,
                                    new Map.CallbackUnsupported() {

                                        @Override
                                        public void report() {
                                        }
                                    },
                                    false);
                    getLifecycle().addObserver(mapController);
                });
    }
}