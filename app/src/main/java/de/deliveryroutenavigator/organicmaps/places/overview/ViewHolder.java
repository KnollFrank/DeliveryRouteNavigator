package de.deliveryroutenavigator.organicmaps.places.overview;

import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import de.deliveryroutenavigator.databinding.ItemStopBinding;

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
