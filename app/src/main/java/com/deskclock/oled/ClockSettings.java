package com.deskclock.oled;

import android.content.SharedPreferences;

final class ClockSettings {
    static final String PREFERENCES_NAME = "desk_clock";
    static final int DEFAULT_BRIGHTNESS = 18;
    static final int MIN_BRIGHTNESS = 5;
    static final int MAX_BRIGHTNESS = 60;
    static final int ORIENTATION_AUTO = 0;
    static final int ORIENTATION_0 = 1;
    static final int ORIENTATION_90 = 2;
    static final int ORIENTATION_180 = 3;
    static final int ORIENTATION_270 = 4;
    private final SharedPreferences preferences;

    ClockSettings(SharedPreferences preferences) {
        this.preferences = preferences;
    }

    String language() {
        return switch (preferences.getString("language", "")) {
            case "en" -> "en";
            case "ko" -> "ko";
            default -> "";
        };
    }

    void setLanguage(String language) {
        preferences.edit().putString("language", language).apply();
    }

    boolean is24Hour() {
        return preferences.getBoolean("24_hour", true);
    }

    void set24Hour(boolean enabled) {
        preferences.edit().putBoolean("24_hour", enabled).apply();
    }

    boolean showDate() {
        return preferences.getBoolean("show_date", false);
    }

    void setShowDate(boolean enabled) {
        preferences.edit().putBoolean("show_date", enabled).apply();
    }

    boolean showWeekday() {
        return preferences.getBoolean("show_weekday", false);
    }

    void setShowWeekday(boolean enabled) {
        preferences.edit().putBoolean("show_weekday", enabled).apply();
    }

    int font() {
        return Math.min(3, Math.max(0, preferences.getInt("font", 0)));
    }

    void setFont(int font) {
        preferences.edit().putInt("font", font).apply();
    }

    int background() {
        return preferences.getInt("background", 0xff000000);
    }

    void setBackground(int color) {
        preferences.edit().putInt("background", color).apply();
    }

    int brightness() {
        return Math.min(MAX_BRIGHTNESS, Math.max(MIN_BRIGHTNESS,
                preferences.getInt("brightness", DEFAULT_BRIGHTNESS)));
    }

    void setBrightness(int brightness) {
        preferences.edit().putInt("brightness", brightness).apply();
    }

    boolean useSystemBrightness() {
        return preferences.getBoolean("system_brightness", false);
    }

    void setUseSystemBrightness(boolean useSystemBrightness) {
        preferences.edit().putBoolean("system_brightness", useSystemBrightness).apply();
    }

    boolean screenRest() {
        return preferences.getBoolean("screen_rest", false);
    }

    void setScreenRest(boolean enabled) {
        preferences.edit().putBoolean("screen_rest", enabled).apply();
    }

    int orientation() {
        int stored = preferences.getInt("orientation_mode", -1);
        if (stored >= ORIENTATION_AUTO && stored <= ORIENTATION_270) {
            return stored;
        }
        // Preserve the prior 1.0 preference values, where 1 meant portrait and 2 landscape.
        return switch (preferences.getInt("orientation", ORIENTATION_AUTO)) {
            case 1 -> ORIENTATION_0;
            case 2 -> ORIENTATION_90;
            default -> ORIENTATION_AUTO;
        };
    }

    void setOrientation(int orientation) {
        preferences.edit().putInt("orientation_mode", orientation).apply();
    }

    boolean useCurrentLocation() {
        return preferences.getBoolean("current_weather", false);
    }

    void setUseCurrentLocation(boolean enabled) {
        SharedPreferences.Editor editor = preferences.edit().putBoolean("current_weather", enabled)
                .remove("weather_at").remove("weather_temp").remove("weather_sky").remove("weather_day");
        if (enabled) {
            editor.remove("city").remove("latitude").remove("longitude");
        }
        editor.apply();
    }

    boolean firstOpen() {
        if (preferences.getBoolean("opened", false)) {
            return false;
        }
        preferences.edit().putBoolean("opened", true).apply();
        return true;
    }

    WeatherClient.Place place() {
        String name = preferences.getString("city", null);
        if (name == null) {
            return null;
        }
        return new WeatherClient.Place(name,
                Double.longBitsToDouble(preferences.getLong("latitude", 0)),
                Double.longBitsToDouble(preferences.getLong("longitude", 0)));
    }

    void setPlace(WeatherClient.Place place) {
        SharedPreferences.Editor editor = preferences.edit()
                .putBoolean("current_weather", false)
                .remove("weather_at").remove("weather_temp").remove("weather_sky").remove("weather_day");
        if (place == null) {
            editor.remove("city").remove("latitude").remove("longitude");
        } else {
            editor.putString("city", place.label())
                    .putLong("latitude", Double.doubleToLongBits(place.latitude()))
                    .putLong("longitude", Double.doubleToLongBits(place.longitude()));
        }
        editor.apply();
    }

    ClockModel.Weather weather() {
        long receivedAt = preferences.getLong("weather_at", 0);
        if (receivedAt == 0) {
            return null;
        }
        return new ClockModel.Weather(Double.longBitsToDouble(preferences.getLong("weather_temp", 0)),
                ClockModel.Sky.valueOf(preferences.getString("weather_sky", "UNKNOWN")),
                preferences.getBoolean("weather_day", true), receivedAt);
    }

    void setWeather(ClockModel.Weather weather) {
        preferences.edit()
                .putLong("weather_at", weather.receivedAt())
                .putLong("weather_temp", Double.doubleToLongBits(weather.celsius()))
                .putString("weather_sky", weather.sky().name())
                .putBoolean("weather_day", weather.day())
                .apply();
    }
}
