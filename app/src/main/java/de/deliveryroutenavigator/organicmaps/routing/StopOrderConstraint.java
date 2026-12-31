package de.deliveryroutenavigator.organicmaps.routing;

import com.graphhopper.jsprit.core.problem.AbstractJob;
import com.graphhopper.jsprit.core.problem.constraint.HardActivityConstraint;
import com.graphhopper.jsprit.core.problem.job.Job;
import com.graphhopper.jsprit.core.problem.misc.JobInsertionContext;
import com.graphhopper.jsprit.core.problem.solution.route.VehicleRoute;
import com.graphhopper.jsprit.core.problem.solution.route.activity.TourActivity;

/**
 * Enforces that delivery stops respect their configured {@link StopOrder} tiers
 * ({@link StopOrder#FIRST} before {@link StopOrder#AUTO} before {@link StopOrder#LAST})
 * while letting jsprit optimize the order freely within each tier.
 */
final class StopOrderConstraint implements HardActivityConstraint {

    @Override
    public ConstraintsStatus fulfilled(final JobInsertionContext context,
                                       final TourActivity prevAct,
                                       final TourActivity newAct,
                                       final TourActivity nextAct,
                                       final double prevActDepTime) {
        final int newOrder = getSequenceOrder(context.getJob());
        final VehicleRoute route = context.getRoute();
        boolean pastInsertionPoint = false;
        boolean hasLowerOrderAfter = false;
        for (final TourActivity act : route.getActivities()) {
            if (act == nextAct) {
                pastInsertionPoint = true;
            }
            if (act instanceof final TourActivity.JobActivity jobAct) {
                final int existingOrder = getSequenceOrder(jobAct.getJob());
                if (!pastInsertionPoint) {
                    if (existingOrder > newOrder) {
                        return ConstraintsStatus.NOT_FULFILLED_BREAK;
                    }
                } else if (existingOrder < newOrder) {
                    hasLowerOrderAfter = true;
                }
            }
        }
        return hasLowerOrderAfter
                ? ConstraintsStatus.NOT_FULFILLED
                : ConstraintsStatus.FULFILLED;
    }

    private static int getSequenceOrder(final Job job) {
        if (job instanceof final AbstractJob abstractJob
                && abstractJob.getUserData() instanceof final StopOrder stopOrder) {
            return stopOrder.sequenceOrder();
        }
        return StopOrder.AUTO.sequenceOrder();
    }
}
