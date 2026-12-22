package de.deliveryroutenavigator.organicmaps.routing;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Optional;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.DialogDeliveryConfirmationBinding;

public class DeliveryConfirmationDialogFragment extends DialogFragment {

    public static final String TAG = DeliveryConfirmationDialogFragment.class.getSimpleName();
    public static final String REQUEST_KEY = "request_key_delivery_confirmation";

    private static final String ARG_STOP_INDEX = "arg_stop_index";
    private static final String ARG_STOP_TITLE = "arg_stop_title";
    private static final String ARG_STOP_SUBTITLE = "arg_stop_subtitle";
    private static final String ARG_IS_DESTINATION = "arg_is_destination";

    private static final String RESULT_STOP_INDEX = "result_stop_index";
    private static final String RESULT_DELIVERY_STATUS = "result_delivery_status";

    private boolean resultSent;

    public static DeliveryConfirmationDialogFragment newInstance(@NonNull final StopArrivalEvent stopArrivalEvent) {
        final Bundle args = new Bundle();
        args.putInt(ARG_STOP_INDEX, stopArrivalEvent.stopIndex());
        args.putString(ARG_STOP_TITLE, stopArrivalEvent.title());
        args.putString(ARG_STOP_SUBTITLE, stopArrivalEvent.subtitle());
        args.putBoolean(ARG_IS_DESTINATION, stopArrivalEvent.isDestination());
        final DeliveryConfirmationDialogFragment fragment = new DeliveryConfirmationDialogFragment();
        fragment.setArguments(args);
        return fragment;
    }

    public static int extractStopIndex(@NonNull final Bundle result) {
        return result.getInt(RESULT_STOP_INDEX, -1);
    }

    public static Optional<DeliveryStatus> extractDeliveryStatus(@NonNull final Bundle result) {
        final String statusName = result.getString(RESULT_DELIVERY_STATUS);
        if (TextUtils.isEmpty(statusName)) {
            return Optional.empty();
        }
        try {
            return Optional.of(DeliveryStatus.valueOf(statusName));
        } catch (final IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable final Bundle savedInstanceState) {
        final Bundle args = requireArguments();
        final int stopIndex = args.getInt(ARG_STOP_INDEX, -1);
        final String stopTitle = args.getString(ARG_STOP_TITLE, "");
        final String stopSubtitle = args.getString(ARG_STOP_SUBTITLE, "");
        final boolean isDestination = args.getBoolean(ARG_IS_DESTINATION, false);

        final DialogDeliveryConfirmationBinding binding =
                DialogDeliveryConfirmationBinding.inflate(getLayoutInflater());

        if (TextUtils.isEmpty(stopTitle)) {
            binding.tvStopTitle.setVisibility(View.GONE);
        } else {
            binding.tvStopTitle.setText(stopTitle);
            binding.tvStopTitle.setVisibility(View.VISIBLE);
        }

        if (TextUtils.isEmpty(stopSubtitle) || stopSubtitle.equals(stopTitle)) {
            binding.tvStopSubtitle.setVisibility(View.GONE);
        } else {
            binding.tvStopSubtitle.setText(stopSubtitle);
            binding.tvStopSubtitle.setVisibility(View.VISIBLE);
        }

        binding.btnDelivered.setOnClickListener(view -> {
            dismiss();
            sendResult(stopIndex, DeliveryStatus.DELIVERED);
        });
        binding.btnNotDelivered.setOnClickListener(view -> {
            dismiss();
            sendResult(stopIndex, DeliveryStatus.NOT_DELIVERED);
        });

        final String dialogTitle =
                isDestination ?
                        getString(R.string.delivery_dialog_title_destination) :
                        getString(R.string.delivery_dialog_title_stop, stopIndex);

        return new MaterialAlertDialogBuilder(requireContext())
                .setTitle(dialogTitle)
                .setView(binding.getRoot())
                .setNeutralButton(R.string.later, (dialog, which) -> sendResult(stopIndex, null))
                .create();
    }

    @Override
    public void onCancel(@NonNull final DialogInterface dialog) {
        super.onCancel(dialog);
        final Bundle args = getArguments();
        final int stopIndex = args != null ? args.getInt(ARG_STOP_INDEX, -1) : -1;
        sendResult(stopIndex, null);
    }

    private void sendResult(final int stopIndex, @Nullable final DeliveryStatus deliveryStatus) {
        if (resultSent) {
            return;
        }
        resultSent = true;
        final Bundle result = new Bundle();
        result.putInt(RESULT_STOP_INDEX, stopIndex);
        if (deliveryStatus != null) {
            result.putString(RESULT_DELIVERY_STATUS, deliveryStatus.name());
        }
        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
    }
}
