package de.deliveryroutenavigator.organicmaps.places;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class PhotonSearchHelper {

    public interface PhotonCallback {

        void onResults(List<PhotonPlace> results);

        void onError(String errorMessage);
    }

    private static final OkHttpClient client =
            new OkHttpClient
                    .Builder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(5, TimeUnit.SECONDS)
                    .build();

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static Call activeCall = null;

    public static synchronized void search(final String query, final PhotonCallback callback) {
        if (activeCall != null) {
            activeCall.cancel();
            activeCall = null;
        }

        if (query == null || query.trim().isEmpty()) {
            callback.onResults(List.of());
            return;
        }

        final String encodedQuery = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8);
        final String urlString = "https://photon.komoot.io/api/?q=" + encodedQuery + "&lang=de&limit=8";

        final Request request =
                new Request
                        .Builder()
                        .url(urlString)
                        .header("User-Agent", "OpenDeliveryRouteNavigator/1.0")
                        .get()
                        .build();

        activeCall = client.newCall(request);
        activeCall.enqueue(
                new Callback() {

                    @Override
                    public void onFailure(final @NonNull Call call, final @NonNull IOException exception) {
                        if (call.isCanceled()) {
                            return;
                        }
                        mainHandler.post(() -> callback.onError("Fehler bei der Adresssuche: " + exception.getMessage()));
                    }

                    @Override
                    public void onResponse(final @NonNull Call call, final @NonNull Response response) throws IOException {
                        if (call.isCanceled()) {
                            return;
                        }
                        if (!response.isSuccessful()) {
                            mainHandler.post(() -> callback.onError("HTTP-Fehler " + response.code() + " von Photon"));
                            return;
                        }

                        try (final ResponseBody responseBody = response.body()) {
                            if (responseBody == null) {
                                mainHandler.post(() -> callback.onResults(List.of()));
                                return;
                            }

                            final String jsonString = responseBody.string();
                            final List<PhotonPlace> places = parsePhotonJson(jsonString);
                            mainHandler.post(() -> callback.onResults(places));
                        } catch (final Exception exception) {
                            mainHandler.post(() -> callback.onError("Fehler beim Verarbeiten der Ergebnisse: " + exception.getMessage()));
                        }
                    }
                });
    }

    private static List<PhotonPlace> parsePhotonJson(final String jsonString) throws Exception {
        final List<PhotonPlace> places = new ArrayList<>();
        final JSONObject root = new JSONObject(jsonString);
        if (!root.has("features")) {
            return places;
        }

        final JSONArray features = root.getJSONArray("features");
        for (int i = 0; i < features.length(); i++) {
            final JSONObject feature = features.getJSONObject(i);
            final JSONObject geometry = feature.optJSONObject("geometry");
            final JSONObject properties = feature.optJSONObject("properties");

            if (geometry == null || properties == null) {
                continue;
            }

            final JSONArray coordinates = geometry.optJSONArray("coordinates");
            if (coordinates == null || coordinates.length() < 2) {
                continue;
            }

            places.add(
                    new PhotonPlace(
                            properties.optString("name", null),
                            properties.optString("street", null),
                            properties.optString("housenumber", null),
                            properties.optString("postcode", null),
                            properties.optString("city", null),
                            properties.optString("state", null),
                            properties.optString("country", null),
                            coordinates.getDouble(1),
                            coordinates.getDouble(0)));
        }
        return places;
    }
}