package com.deskclock.oled;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class WeatherClient {
    record Place(String label, double latitude, double longitude) { }

    static List<Place> search(String city, String language) throws IOException, JSONException {
        Uri query = Uri.parse("https://geocoding-api.open-meteo.com/v1/search").buildUpon()
                .appendQueryParameter("name", city)
                .appendQueryParameter("count", "10")
                .appendQueryParameter("language", language)
                .appendQueryParameter("format", "json")
                .build();
        JSONArray matches = get(query).optJSONArray("results");
        List<Place> places = new ArrayList<>();
        if (matches == null) {
            return places;
        }

        for (int i = 0; i < matches.length(); i++) {
            JSONObject item = matches.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String name = item.optString("name").trim();
            double latitude = item.optDouble("latitude");
            double longitude = item.optDouble("longitude");
            if (name.isEmpty() || !(latitude >= -90 && latitude <= 90)
                    || !(longitude >= -180 && longitude <= 180)) {
                continue;
            }
            List<String> label = new ArrayList<>();
            label.add(name);
            for (String part : new String[] {item.optString("admin1"), item.optString("country")}) {
                if (!part.isEmpty() && !label.contains(part)) {
                    label.add(part);
                }
            }
            places.add(new Place(String.join(" · ", label), latitude, longitude));
        }
        return places;
    }

    static ClockModel.Weather fetch(Place place) throws IOException, JSONException {
        Uri query = Uri.parse("https://api.open-meteo.com/v1/forecast").buildUpon()
                .appendQueryParameter("latitude", decimalCoordinate(place.latitude()))
                .appendQueryParameter("longitude", decimalCoordinate(place.longitude()))
                .appendQueryParameter("current", "temperature_2m,weather_code,is_day")
                .appendQueryParameter("temperature_unit", "celsius")
                .build();
        JSONObject current = get(query).getJSONObject("current");
        double temperature = current.getDouble("temperature_2m");
        if (!Double.isFinite(temperature)) {
            throw new IOException("Invalid current temperature");
        }
        return new ClockModel.Weather(temperature,
                ClockModel.Sky.fromWmo(current.getInt("weather_code")),
                current.getInt("is_day") == 1, System.currentTimeMillis());
    }

    private static String decimalCoordinate(double coordinate) {
        return String.format(Locale.ROOT, "%.5f", coordinate);
    }

    private static JSONObject get(Uri uri) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(uri.toString()).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(8_000);
        connection.setReadTimeout(8_000);
        connection.setRequestProperty("Accept", "application/json");
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("Weather service HTTP " + status);
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int length;
                while ((length = in.read(buffer)) != -1) {
                    if (output.size() + length > 128 * 1024) {
                        throw new IOException("Unexpectedly large weather response");
                    }
                    output.write(buffer, 0, length);
                }
                return new JSONObject(output.toString("UTF-8"));
            }
        } finally {
            connection.disconnect();
        }
    }
}
