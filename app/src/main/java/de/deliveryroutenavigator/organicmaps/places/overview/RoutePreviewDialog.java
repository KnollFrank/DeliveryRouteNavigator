package de.deliveryroutenavigator.organicmaps.places.overview;

import android.app.Activity;
import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.WindowManager;

import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.function.Consumer;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.DialogRoutePreviewBinding;
import de.deliveryroutenavigator.organicmaps.routing.Route;

public class RoutePreviewDialog {

    public static void show(final Route route,
                            final OptimizationType optimizationType,
                            final Consumer<Route> onOk,
                            final Context context) {
        final ContextThemeWrapper themeContext = new ContextThemeWrapper(context, R.style.Theme_ExtensionsForMaps_Dialog);
        final DialogRoutePreviewBinding binding = DialogRoutePreviewBinding.inflate(LayoutInflater.from(themeContext));
        final StopsAdapter stopsAdapter = new StopsAdapter();
        stopsAdapter.setRoute(route, optimizationType);
        binding.recyclerViewStops.setLayoutManager(new LinearLayoutManager(themeContext));
        binding.recyclerViewStops.setAdapter(stopsAdapter);
        final AlertDialog routePreviewDialog =
                new MaterialAlertDialogBuilder(themeContext)
                        .setTitle(R.string.route_preview_title)
                        .setCancelable(false)
                        .setView(binding.getRoot())
                        .setPositiveButton(
                                R.string.ok,
                                (dialog, which) -> stopsAdapter.getRoute().ifPresent(onOk))
                        .setNegativeButton(
                                R.string.cancel,
                                (dialog, which) -> {
                                    dialog.dismiss();
                                    if (context instanceof final Activity activity) {
                                        activity.finish();
                                    }
                                })
                        .create();
        if (routePreviewDialog.getWindow() != null) {
            routePreviewDialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION);
        }
        routePreviewDialog.show();
        if (routePreviewDialog.getWindow() != null) {
            routePreviewDialog.getWindow().setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }
    }
}
