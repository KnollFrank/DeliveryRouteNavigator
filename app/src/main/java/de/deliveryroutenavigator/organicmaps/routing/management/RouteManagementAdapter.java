package de.deliveryroutenavigator.organicmaps.routing.management;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

import java.time.ZoneId;
import java.util.Locale;
import java.util.Objects;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.databinding.ItemRouteSectionHeaderBinding;
import de.deliveryroutenavigator.databinding.ItemSavedRouteBinding;
import de.deliveryroutenavigator.organicmaps.routing.RouteNameFormatter;
import de.deliveryroutenavigator.organicmaps.routing.RouteSummary;

public class RouteManagementAdapter extends ListAdapter<RouteListItem, RecyclerView.ViewHolder> {

    private static final int VIEW_TYPE_SECTION_HEADER = 0;
    private static final int VIEW_TYPE_ROUTE = 1;

    public interface RouteActionListener {

        void onRouteClicked(@NonNull RouteSummary summary);

        void onRenameRoute(@NonNull RouteSummary summary);

        void onDuplicateRoute(@NonNull RouteSummary summary);

        void onCopyOpenStops(@NonNull RouteSummary summary);

        void onDeleteRoute(@NonNull RouteSummary summary);
    }

    private static final DiffUtil.ItemCallback<RouteListItem> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<>() {

                @Override
                public boolean areItemsTheSame(@NonNull final RouteListItem oldItem,
                                               @NonNull final RouteListItem newItem) {
                    if (oldItem instanceof RouteListItem.SectionHeader oldHeader
                            && newItem instanceof RouteListItem.SectionHeader newHeader) {
                        return oldHeader.section() == newHeader.section();
                    }
                    if (oldItem instanceof RouteListItem.RouteItem oldRoute
                            && newItem instanceof RouteListItem.RouteItem newRoute) {
                        return oldRoute.summary().id() == newRoute.summary().id();
                    }
                    return false;
                }

                @Override
                public boolean areContentsTheSame(@NonNull final RouteListItem oldItem,
                                                  @NonNull final RouteListItem newItem) {
                    if (oldItem instanceof RouteListItem.SectionHeader oldHeader
                            && newItem instanceof RouteListItem.SectionHeader newHeader) {
                        return oldHeader.equals(newHeader);
                    }
                    if (oldItem instanceof RouteListItem.RouteItem oldRoute
                            && newItem instanceof RouteListItem.RouteItem newRoute) {
                        return oldRoute.equals(newRoute);
                    }
                    return false;
                }
            };

    private final RouteActionListener listener;

    public RouteManagementAdapter(@NonNull final RouteActionListener listener) {
        super(DIFF_CALLBACK);
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    @Override
    public int getItemViewType(final int position) {
        final RouteListItem item = getItem(position);
        return item instanceof RouteListItem.SectionHeader
                ? VIEW_TYPE_SECTION_HEADER
                : VIEW_TYPE_ROUTE;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                                      final int viewType) {
        final LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_SECTION_HEADER) {
            return new SectionHeaderViewHolder(
                    ItemRouteSectionHeaderBinding.inflate(inflater, parent, false));
        }
        return new RouteViewHolder(
                ItemSavedRouteBinding.inflate(inflater, parent, false),
                listener);
    }

    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder, final int position) {
        final RouteListItem item = getItem(position);
        if (item instanceof RouteListItem.SectionHeader header
                && holder instanceof SectionHeaderViewHolder headerHolder) {
            headerHolder.bind(header.section());
        } else if (item instanceof RouteListItem.RouteItem routeItem
                && holder instanceof RouteViewHolder routeHolder) {
            routeHolder.bind(routeItem.summary());
        }
    }

    private static final class SectionHeaderViewHolder extends RecyclerView.ViewHolder {

        private final ItemRouteSectionHeaderBinding binding;

        SectionHeaderViewHolder(@NonNull final ItemRouteSectionHeaderBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull final RouteListItem.Section section) {
            final int titleRes = switch (section) {
                case ACTIVE -> R.string.routes_section_active;
                case TODAY -> R.string.routes_section_today;
                case PAST -> R.string.routes_section_past;
            };
            binding.tvSectionTitle.setText(titleRes);
        }
    }

    private static final class RouteViewHolder extends RecyclerView.ViewHolder {

        private final ItemSavedRouteBinding binding;
        private final RouteActionListener listener;
        private final PixelConverter pixelConverter;

        RouteViewHolder(@NonNull final ItemSavedRouteBinding binding,
                        @NonNull final RouteActionListener listener) {
            super(binding.getRoot());
            this.binding = binding;
            this.listener = listener;
            this.pixelConverter = PixelConverter.of(binding.getRoot().getResources().getDisplayMetrics());
        }

        void bind(@NonNull final RouteSummary summary) {
            final Context context = binding.getRoot().getContext();
            final Locale locale = Locale.getDefault();
            final ZoneId zoneId = ZoneId.systemDefault();

            binding.tvRouteName.setText(summary.displayName(locale, zoneId));
            binding.tvRouteDate.setText(RouteNameFormatter.formatRouteDate(summary.createdAt(), locale, zoneId));
            binding.tvActiveBadge.setVisibility(summary.isActive() ? View.VISIBLE : View.GONE);

            bindCardHighlight(summary.isActive());
            bindEndpoints(context, summary);
            bindProgress(context, summary);

            binding.cardRoute.setOnClickListener(_view -> listener.onRouteClicked(summary));
            binding.btnRouteMore.setOnClickListener(anchor -> showActionsMenu(anchor, summary));
        }

        private void bindCardHighlight(final boolean active) {
            final View root = binding.getRoot();
            if (active) {
                binding.cardRoute.setStrokeWidth(pixelConverter.dpToPx(2));
                binding.cardRoute.setStrokeColor(
                        MaterialColors.getColor(root, androidx.appcompat.R.attr.colorPrimary));
                binding.cardRoute.setCardBackgroundColor(
                        MaterialColors.getColor(root, com.google.android.material.R.attr.colorSurfaceContainerLow));
            } else {
                binding.cardRoute.setStrokeWidth(pixelConverter.dpToPx(1));
                binding.cardRoute.setStrokeColor(
                        MaterialColors.getColor(root, com.google.android.material.R.attr.colorOutlineVariant));
                binding.cardRoute.setCardBackgroundColor(
                        MaterialColors.getColor(root, com.google.android.material.R.attr.colorSurfaceContainerLowest));
            }
        }

        private void bindEndpoints(@NonNull final Context context, @NonNull final RouteSummary summary) {
            final String start = summary.startTitle();
            final String end = summary.endTitle();
            if (start != null && end != null) {
                binding.tvRouteEndpoints.setText(
                        context.getString(R.string.routes_endpoints_format, start, end));
                binding.tvRouteEndpoints.setVisibility(View.VISIBLE);
            } else if (start != null) {
                binding.tvRouteEndpoints.setText(start);
                binding.tvRouteEndpoints.setVisibility(View.VISIBLE);
            } else if (end != null) {
                binding.tvRouteEndpoints.setText(end);
                binding.tvRouteEndpoints.setVisibility(View.VISIBLE);
            } else {
                binding.tvRouteEndpoints.setVisibility(View.GONE);
            }
        }

        private void bindProgress(@NonNull final Context context, @NonNull final RouteSummary summary) {
            final int onSurfaceColor =
                    MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorOnSurface);
            final int onSurfaceVariantColor =
                    MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorOnSurfaceVariant);
            final int primaryColor =
                    MaterialColors.getColor(binding.getRoot(), androidx.appcompat.R.attr.colorPrimary);
            final int deliveredColor = ContextCompat.getColor(context, R.color.delivery_status_delivered);

            if (summary.deliveryStopCount() == 0) {
                binding.tvRouteProgress.setText(
                        summary.isEmpty() ? R.string.routes_no_stops : R.string.routes_only_endpoints);
                binding.tvRouteProgress.setTextColor(onSurfaceVariantColor);
                binding.tvRouteNotDelivered.setVisibility(View.GONE);
                binding.progressDelivery.setVisibility(View.GONE);
                return;
            }

            if (summary.isCompleted()) {
                binding.tvRouteProgress.setText(
                        context.getString(R.string.routes_progress_completed_all, summary.deliveryStopCount()));
                binding.tvRouteProgress.setTextColor(deliveredColor);
                binding.progressDelivery.setIndicatorColor(deliveredColor);
            } else {
                binding.tvRouteProgress.setText(
                        context.getString(
                                R.string.routes_progress_summary,
                                summary.deliveredCount(),
                                summary.deliveryStopCount()));
                binding.tvRouteProgress.setTextColor(onSurfaceColor);
                binding.progressDelivery.setIndicatorColor(primaryColor);
            }

            if (summary.notDeliveredCount() > 0) {
                binding.tvRouteNotDelivered.setText(
                        context.getString(R.string.routes_progress_not_delivered, summary.notDeliveredCount()));
                binding.tvRouteNotDelivered.setVisibility(View.VISIBLE);
            } else {
                binding.tvRouteNotDelivered.setVisibility(View.GONE);
            }

            binding.progressDelivery.setVisibility(View.VISIBLE);
            binding.progressDelivery.setProgress(summary.progressPercent());
        }

        private void showActionsMenu(@NonNull final View anchor, @NonNull final RouteSummary summary) {
            final PopupMenu popupMenu = new PopupMenu(anchor.getContext(), anchor);
            popupMenu.getMenuInflater().inflate(R.menu.menu_saved_route_actions, popupMenu.getMenu());
            final Menu menu = popupMenu.getMenu();
            menu.findItem(R.id.action_duplicate_route).setVisible(!summary.isEmpty());
            menu.findItem(R.id.action_copy_open_stops).setVisible(summary.hasOpenStops());
            popupMenu.setOnMenuItemClickListener(item -> {
                final int itemId = item.getItemId();
                if (itemId == R.id.action_rename_route) {
                    listener.onRenameRoute(summary);
                    return true;
                }
                if (itemId == R.id.action_duplicate_route) {
                    listener.onDuplicateRoute(summary);
                    return true;
                }
                if (itemId == R.id.action_copy_open_stops) {
                    listener.onCopyOpenStops(summary);
                    return true;
                }
                if (itemId == R.id.action_delete_route) {
                    listener.onDeleteRoute(summary);
                    return true;
                }
                return false;
            });
            popupMenu.show();
        }
    }
}
