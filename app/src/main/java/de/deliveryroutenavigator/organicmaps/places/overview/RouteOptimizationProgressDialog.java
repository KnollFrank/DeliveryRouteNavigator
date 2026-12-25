package de.deliveryroutenavigator.organicmaps.places.overview;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.DialogRouteOptimizationProgressBinding;

final class RouteOptimizationProgressDialog {

    @Nullable
    private AlertDialog dialog;
    @Nullable
    private DialogRouteOptimizationProgressBinding binding;

    void show(@NonNull final Context context,
              @NonNull final String statusMessage,
              @NonNull final Runnable onCancel) {
        dismiss();
        binding = DialogRouteOptimizationProgressBinding.inflate(LayoutInflater.from(context));
        binding.tvStatus.setText(statusMessage);
        binding.tvPercentage.setVisibility(View.INVISIBLE);
        binding.progressBar.setIndeterminate(true);

        dialog = new MaterialAlertDialogBuilder(context)
                .setView(binding.getRoot())
                .setCancelable(false)
                .setNegativeButton(android.R.string.cancel, (_dialog, _which) -> onCancel.run())
                .create();
        dialog.show();
    }

    void updateProgress(@NonNull final Context context,
                        @NonNull final String statusMessage,
                        final int progressPercentage) {
        if (binding == null) {
            return;
        }
        binding.tvStatus.setText(statusMessage);
        final int clamped = Math.max(0, Math.min(100, progressPercentage));
        binding.tvPercentage.setVisibility(View.VISIBLE);
        binding.tvPercentage.setText(context.getString(R.string.route_sort_progress_percent, clamped));
        if (binding.progressBar.isIndeterminate()) {
            binding.progressBar.setIndeterminate(false);
        }
        binding.progressBar.setProgressCompat(clamped, false);
    }

    void dismiss() {
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
        dialog = null;
        binding = null;
    }
}
