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

    public ViewHolder(final ItemStopBinding binding) {
        super(binding.getRoot());
        this.binding = binding;
    }

    public void setDots(final int position, final int numStops) {
        binding.tvDotsTop.setVisibility(position == 0 ? View.INVISIBLE : View.VISIBLE);
        binding.tvDotsBottom.setVisibility(position == numStops - 1 ? View.INVISIBLE : View.VISIBLE);
    }

    public void setIndexLetterForPosition(final int position) {
        binding.tvIndexLetter.setVisibility(View.VISIBLE);
        binding.tvIndexLetter.setText(getIndexLetter(position));
    }

    public void setDeliveryStatus(@NonNull final DeliveryStatus deliveryStatus) {
        final Context context = itemView.getContext();
        switch (deliveryStatus) {
            case PENDING -> binding.ivDeliveryStatus.setVisibility(View.GONE);
            case DELIVERED -> {
                binding.ivDeliveryStatus.setVisibility(View.VISIBLE);
                binding.ivDeliveryStatus.setImageResource(R.drawable.ic_check_circle);
                ImageViewCompat.setImageTintList(
                        binding.ivDeliveryStatus,
                        ContextCompat.getColorStateList(context, R.color.delivery_status_delivered));
                binding.ivDeliveryStatus.setContentDescription(
                        context.getString(R.string.delivery_status_delivered));
            }
            case NOT_DELIVERED -> {
                binding.ivDeliveryStatus.setVisibility(View.VISIBLE);
                binding.ivDeliveryStatus.setImageResource(R.drawable.ic_close_rounded);
                ImageViewCompat.setImageTintList(
                        binding.ivDeliveryStatus,
                        ContextCompat.getColorStateList(context, R.color.delivery_status_not_delivered));
                binding.ivDeliveryStatus.setContentDescription(
                        context.getString(R.string.delivery_status_not_delivered));
            }
        }
    }

    private static String getIndexLetter(final int position) {
        final StringBuilder sb = new StringBuilder();
        int p = position;
        do {
            sb.insert(0, (char) ('A' + (p % 26)));
            p = (p / 26) - 1;
        } while (p >= 0);
        return sb.toString();
    }
}
