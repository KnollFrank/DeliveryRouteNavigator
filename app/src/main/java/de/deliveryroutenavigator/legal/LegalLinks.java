package de.deliveryroutenavigator.legal;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;

import de.deliveryroutenavigator.R;

/**
 * Central legal, attribution, policy, and tip-jar URLs used across the app.
 */
public final class LegalLinks {

    private static final String TAG = LegalLinks.class.getSimpleName();

    /**
     * Base URL where {@code index.html}, {@code impressum.html}, and {@code datenschutz.html} are hosted.
     * Change this single constant if you move the website (e.g. to Cloudflare Pages or a custom domain).
     */
    public static final String WEBSITE_BASE_URL =
            "https://knollfrank.github.io/DeliveryRouteNavigator-Releases/";

    public static final String IMPRESSUM_URL = WEBSITE_BASE_URL + "impressum.html";
    public static final String PRIVACY_POLICY_URL = WEBSITE_BASE_URL + "datenschutz.html";
    public static final String PAYPAL_COFFEE_URL = "https://paypal.me/KnollFrank";

    public static final String SOURCE_CODE_URL = "https://github.com/KnollFrank/DeliveryRouteNavigator";
    public static final String GPL_3_LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html";
    public static final String OSM_COPYRIGHT_URL = "https://www.openstreetmap.org/copyright";
    public static final String ODBL_LICENSE_URL = "https://opendatacommons.org/licenses/odbl/";
    public static final String ORGANIC_MAPS_URL = "https://organicmaps.app";
    public static final String JSPRIT_URL = "https://github.com/graphhopper/jsprit";
    public static final String APACHE_2_LICENSE_URL = "https://www.apache.org/licenses/LICENSE-2.0";

    private LegalLinks() {
    }

    public static void openUrl(@NonNull final Context context, @NonNull final String url) {
        if (url.trim().isEmpty()) {
            return;
        }
        final Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        if (!(context instanceof android.app.Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            context.startActivity(intent);
        } catch (final ActivityNotFoundException exception) {
            Log.w(TAG, "No browser available to open URL: " + url, exception);
            Toast.makeText(context, R.string.legal_open_link_error, Toast.LENGTH_LONG).show();
            final ClipboardManager clipboardManager =
                    (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboardManager != null) {
                clipboardManager.setPrimaryClip(ClipData.newPlainText("URL", url));
                Toast.makeText(context, R.string.url_copied_to_clipboard, Toast.LENGTH_SHORT).show();
            }
        }
    }
}
