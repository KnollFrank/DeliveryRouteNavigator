package de.deliveryroutenavigator.organicmaps.routing.management;

import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.SearchView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.databinding.FragmentRouteManagementBinding;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RouteNameFormatter;
import de.deliveryroutenavigator.organicmaps.routing.RouteSummary;
import de.deliveryroutenavigator.organicmaps.routing.RoutingStateViewModel;

public class RouteManagementFragment extends Fragment {

    public static final String TAG = "RouteManagementFragment";
    private static final String STATE_SEARCH_QUERY = "state_search_query";

    private FragmentRouteManagementBinding binding;
    private RoutingStateViewModel routingViewModel;
    private RouteManagementAdapter adapter;
    private List<RouteSummary> allRoutes = List.of();
    @NonNull
    private String searchQuery = "";

    @NonNull
    public static RouteManagementFragment newInstance() {
        return new RouteManagementFragment();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        binding = FragmentRouteManagementBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull final View view, @Nullable final Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (savedInstanceState != null) {
            searchQuery = savedInstanceState.getString(STATE_SEARCH_QUERY, "");
        }
        routingViewModel = RoutingStateViewModel.of(requireActivity());

        applyInsets();
        setupToolbar();
        setupRecyclerView();

        binding.fabNewRoute.setOnClickListener(_view -> showCreateRouteDialog());

        routingViewModel
                .getSavedRoutesLiveData()
                .observe(
                        getViewLifecycleOwner(),
                        routes -> {
                            allRoutes = routes != null ? routes : List.of();
                            renderRoutes();
                        });
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_SEARCH_QUERY, searchQuery);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void applyInsets() {
        final int baseRecyclerBottomPadding = binding.recyclerRoutes.getPaddingBottom();
        final ViewGroup.MarginLayoutParams fabParams =
                (ViewGroup.MarginLayoutParams) binding.fabNewRoute.getLayoutParams();
        final int baseFabBottomMargin = fabParams.bottomMargin;
        final int baseFabEndMargin = fabParams.getMarginEnd();

        ViewCompat.setOnApplyWindowInsetsListener(binding.routeManagementRoot, (view, insets) -> {
            final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.appBar.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
            binding.recyclerRoutes.setPadding(
                    binding.recyclerRoutes.getPaddingLeft(),
                    binding.recyclerRoutes.getPaddingTop(),
                    binding.recyclerRoutes.getPaddingRight(),
                    baseRecyclerBottomPadding + systemBars.bottom);
            final ViewGroup.MarginLayoutParams updatedFabParams =
                    (ViewGroup.MarginLayoutParams) binding.fabNewRoute.getLayoutParams();
            updatedFabParams.bottomMargin = baseFabBottomMargin + systemBars.bottom;
            updatedFabParams.setMarginEnd(baseFabEndMargin + systemBars.right);
            binding.fabNewRoute.setLayoutParams(updatedFabParams);
            return insets;
        });
        ViewCompat.requestApplyInsets(binding.routeManagementRoot);
    }

    private void setupToolbar() {
        binding.toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        binding.toolbar.setNavigationOnClickListener(_view -> closeScreen());

        final MenuItem searchItem = binding.toolbar.getMenu().findItem(R.id.action_search_routes);
        if (searchItem != null && searchItem.getActionView() instanceof final SearchView searchView) {
            searchView.setQueryHint(getString(R.string.routes_search_hint));
            if (!searchQuery.isEmpty()) {
                searchItem.expandActionView();
                searchView.setQuery(searchQuery, false);
            }
            searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {

                @Override
                public boolean onQueryTextSubmit(final String query) {
                    updateSearchQuery(query);
                    return true;
                }

                @Override
                public boolean onQueryTextChange(final String newText) {
                    updateSearchQuery(newText);
                    return true;
                }
            });
            searchItem.setOnActionExpandListener(new MenuItem.OnActionExpandListener() {

                @Override
                public boolean onMenuItemActionExpand(@NonNull final MenuItem item) {
                    return true;
                }

                @Override
                public boolean onMenuItemActionCollapse(@NonNull final MenuItem item) {
                    updateSearchQuery("");
                    return true;
                }
            });
        }
    }

    private void setupRecyclerView() {
        adapter = new RouteManagementAdapter(new RouteManagementAdapter.RouteActionListener() {

            @Override
            public void onRouteClicked(@NonNull final RouteSummary summary) {
                handleRouteSelected(summary);
            }

            @Override
            public void onRenameRoute(@NonNull final RouteSummary summary) {
                showRenameRouteDialog(summary);
            }

            @Override
            public void onDuplicateRoute(@NonNull final RouteSummary summary) {
                showDuplicateRouteDialog(summary, false);
            }

            @Override
            public void onCopyOpenStops(@NonNull final RouteSummary summary) {
                showDuplicateRouteDialog(summary, true);
            }

            @Override
            public void onDeleteRoute(@NonNull final RouteSummary summary) {
                showDeleteRouteDialog(summary);
            }
        });
        binding.recyclerRoutes.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recyclerRoutes.setAdapter(adapter);
    }

    private void updateSearchQuery(@Nullable final String query) {
        final String safeQuery = query != null ? query : "";
        if (!searchQuery.equals(safeQuery)) {
            searchQuery = safeQuery;
            renderRoutes();
        }
    }

    private void renderRoutes() {
        if (binding == null) {
            return;
        }
        final List<RouteListItem> items = RouteListGrouper.groupAndFilter(
                allRoutes,
                searchQuery,
                System.currentTimeMillis(),
                Locale.getDefault(),
                ZoneId.systemDefault());
        adapter.submitList(items);

        final boolean isEmpty = items.isEmpty();
        binding.layoutEmptyRoutes.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        if (isEmpty) {
            final boolean isSearching = !searchQuery.trim().isEmpty();
            binding.tvEmptyTitle.setText(
                    isSearching ? R.string.routes_search_empty_title : R.string.routes_empty_title);
            binding.tvEmptyMessage.setText(
                    isSearching ? R.string.routes_search_empty_message : R.string.routes_empty_message);
        }
    }

    private void handleRouteSelected(@NonNull final RouteSummary summary) {
        if (summary.isActive()) {
            closeScreen();
            return;
        }
        confirmStopNavigationIfNeeded(() ->
                routingViewModel.switchRoute(summary.id(), switchedRoute -> {
                    notifyHostRouteChanged(switchedRoute, !switchedRoute.isEmpty());
                    closeScreen();
                }));
    }

    private void showCreateRouteDialog() {
        final String suggestedName = RouteNameFormatter.defaultRouteName(System.currentTimeMillis());
        showRouteNameDialog(
                R.string.routes_dialog_create_title,
                R.string.routes_dialog_create_action,
                suggestedName,
                enteredName -> confirmStopNavigationIfNeeded(() ->
                        routingViewModel.createNewRoute(enteredName, () -> {
                            notifyHostRouteChanged(Route.empty(), false);
                            closeScreen();
                        })));
    }

    private void showRenameRouteDialog(@NonNull final RouteSummary summary) {
        final String currentName = summary.displayName(Locale.getDefault(), ZoneId.systemDefault());
        showRouteNameDialog(
                R.string.routes_dialog_rename_title,
                R.string.routes_dialog_save_action,
                currentName,
                enteredName -> routingViewModel.renameRoute(summary.id(), enteredName));
    }

    private void showDuplicateRouteDialog(@NonNull final RouteSummary summary,
                                          final boolean onlyOpenStops) {
        final Locale locale = Locale.getDefault();
        final ZoneId zoneId = ZoneId.systemDefault();
        final String sourceName = summary.displayName(locale, zoneId);
        final String todayName = RouteNameFormatter.defaultRouteName(System.currentTimeMillis(), locale, zoneId);
        final String suggestedName;
        if (onlyOpenStops) {
            suggestedName = todayName.equals(sourceName)
                    ? getString(R.string.routes_open_stops_suffix, sourceName)
                    : todayName;
        } else {
            suggestedName = todayName.equals(sourceName)
                    ? getString(R.string.routes_copy_suffix, sourceName)
                    : todayName;
        }

        showRouteNameDialog(
                onlyOpenStops
                        ? R.string.routes_dialog_copy_open_title
                        : R.string.routes_dialog_duplicate_title,
                R.string.routes_dialog_create_action,
                suggestedName,
                enteredName -> confirmStopNavigationIfNeeded(() ->
                        routingViewModel.duplicateRoute(
                                summary.id(),
                                enteredName,
                                onlyOpenStops,
                                duplicatedRoute -> {
                                    notifyHostRouteChanged(duplicatedRoute, !duplicatedRoute.isEmpty());
                                    closeScreen();
                                })));
    }

    private void showDeleteRouteDialog(@NonNull final RouteSummary summary) {
        final String routeName = summary.displayName(Locale.getDefault(), ZoneId.systemDefault());
        final RouteManagementHost host = getHostOrNull();
        final boolean stopsActiveNavigation = summary.isActive() && host != null && host.isNavigationActive();
        final String message = getString(
                stopsActiveNavigation
                        ? R.string.routes_dialog_delete_active_nav_message
                        : R.string.routes_dialog_delete_message,
                routeName);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.routes_dialog_delete_title)
                .setMessage(message)
                .setNegativeButton(R.string.routes_dialog_cancel_action, null)
                .setPositiveButton(R.string.routes_action_delete, (_dialog, _which) -> {
                    if (stopsActiveNavigation) {
                        host.stopNavigationForRouteChange();
                    }
                    routingViewModel.deleteRoute(summary.id(), result -> {
                        if (result.activeRouteChanged()) {
                            notifyHostRouteChanged(
                                    result.activeRoute(),
                                    !result.activeRoute().isEmpty());
                        }
                    });
                })
                .show();
    }

    private void showRouteNameDialog(@StringRes final int titleRes,
                                     @StringRes final int positiveLabelRes,
                                     @NonNull final String initialText,
                                     @NonNull final Consumer<String> onConfirmed) {
        final Context context = requireContext();
        final PixelConverter pixelConverter = PixelConverter.of(getResources().getDisplayMetrics());
        final FrameLayout container = new FrameLayout(context);
        final int horizontalPadding = pixelConverter.dpToPx(24);
        final int topPadding = pixelConverter.dpToPx(12);
        container.setPadding(horizontalPadding, topPadding, horizontalPadding, 0);

        final TextInputLayout inputLayout = new TextInputLayout(context);
        inputLayout.setHint(getString(R.string.routes_dialog_name_hint));
        final TextInputEditText editText = new TextInputEditText(inputLayout.getContext());
        editText.setSingleLine(true);
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editText.setText(initialText);
        editText.selectAll();
        inputLayout.addView(editText);
        container.addView(inputLayout);

        new MaterialAlertDialogBuilder(context)
                .setTitle(titleRes)
                .setView(container)
                .setNegativeButton(R.string.routes_dialog_cancel_action, null)
                .setPositiveButton(positiveLabelRes, (_dialog, _which) -> {
                    final String text = editText.getText() != null
                            ? editText.getText().toString()
                            : "";
                    onConfirmed.accept(text);
                })
                .show();
    }

    private void confirmStopNavigationIfNeeded(@NonNull final Runnable action) {
        final RouteManagementHost host = getHostOrNull();
        if (host == null || !host.isNavigationActive()) {
            action.run();
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.routes_dialog_stop_nav_title)
                .setMessage(R.string.routes_dialog_stop_nav_message)
                .setNegativeButton(R.string.routes_dialog_cancel_action, null)
                .setPositiveButton(R.string.routes_dialog_stop_nav_confirm, (_dialog, _which) -> {
                    host.stopNavigationForRouteChange();
                    action.run();
                })
                .show();
    }

    private void notifyHostRouteChanged(@NonNull final Route route, final boolean zoomToRoute) {
        final RouteManagementHost host = getHostOrNull();
        if (host != null) {
            host.onActiveRouteChangedFromManagement(route, zoomToRoute);
        }
    }

    @Nullable
    private RouteManagementHost getHostOrNull() {
        return getActivity() instanceof final RouteManagementHost host ? host : null;
    }

    private void closeScreen() {
        if (!isAdded()) {
            return;
        }
        final var fragmentManager = getParentFragmentManager();
        if (!fragmentManager.isStateSaved() && fragmentManager.getBackStackEntryCount() > 0) {
            fragmentManager.popBackStack();
        }
    }
}
