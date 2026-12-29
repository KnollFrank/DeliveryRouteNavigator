package de.deliveryroutenavigator.organicmaps.places.overview;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ItemStopBinding;
import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;

class ViewHolder extends RecyclerView.ViewHolder {

    public final ItemStopBinding binding;

    public ViewHolder(@NonNull final ItemStopBinding binding) {
        super(binding.getRoot());
        this.binding = binding;
    }

    public void setIndexLetterForPosition(final int position) {
        binding.tvIndexLetter.setVisibility(View.VISIBLE);
        binding.tvIndexLetter.setText(StopIndexFormatter.getIndexLetter(position));
    }

    public void setDeliveryStatus(@NonNull final DeliveryStatus deliveryStatus) {
        final Context context = itemView.getContext();
        switch (deliveryStatus) {
            case PENDING -> binding.ivDeliveryStatus.setVisibility(View.GONE);
            case DELIVERED -> {
                binding.ivDeliveryStatus.setVisibility(View.VISIBLE);
                binding.ivDeliveryStatus.setImageResource(R.drawable.ic_overlay_package_delivered);
                ImageViewCompat.setImageTintList(
                        binding.ivDeliveryStatus,
                        ContextCompat.getColorStateList(context, R.color.delivery_status_delivered));
                binding.ivDeliveryStatus.setContentDescription(
                        context.getString(R.string.delivery_status_delivered));
            }
            case NOT_DELIVERED -> {
                binding.ivDeliveryStatus.setVisibility(View.VISIBLE);
                binding.ivDeliveryStatus.setImageResource(R.drawable.ic_overlay_package_failed);
                ImageViewCompat.setImageTintList(
                        binding.ivDeliveryStatus,
                        ContextCompat.getColorStateList(context, R.color.delivery_status_not_delivered));
                binding.ivDeliveryStatus.setContentDescription(
                        context.getString(R.string.delivery_status_not_delivered));
            }
        }
    }
}
