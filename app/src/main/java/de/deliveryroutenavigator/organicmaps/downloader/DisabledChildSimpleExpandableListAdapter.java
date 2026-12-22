package de.deliveryroutenavigator.organicmaps.downloader;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SimpleExpandableListAdapter;

import java.util.List;
import java.util.Map;

/**
 * Disables child selections and works around {@link SimpleExpandableListAdapter}
 * not switching expanded/collapsed group layouts reliably.
 */
public class DisabledChildSimpleExpandableListAdapter extends SimpleExpandableListAdapter {

    public DisabledChildSimpleExpandableListAdapter(
            final Context context,
            final List<? extends Map<String, ?>> groupData,
            final int expandedGroupLayout,
            final int collapsedGroupLayout,
            final String[] groupFrom,
            final int[] groupTo,
            final List<? extends List<? extends Map<String, ?>>> childData,
            final int childLayout,
            final String[] childFrom,
            final int[] childTo) {
        super(context, groupData, expandedGroupLayout, collapsedGroupLayout, groupFrom, groupTo,
                childData, childLayout, childFrom, childTo);
    }

    @Override
    public boolean isChildSelectable(final int groupPosition, final int childPosition) {
        return false;
    }

    @Override
    public View getGroupView(final int groupPosition,
                             final boolean isExpanded,
                             final View convertView,
                             final ViewGroup parent) {
        return super.getGroupView(groupPosition, isExpanded, null, parent);
    }
}
