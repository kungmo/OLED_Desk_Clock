package com.deskclock.oled;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class MainActivity extends Activity {
    private static final int REQUEST_COARSE_LOCATION = 401;
    private static final long LOCATION_TIMEOUT_MS = 18_000L;
    private static final long FRESH_LOCATION_MS = 8 * 60_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newFixedThreadPool(2);
    private final Runnable tick = this::updateClock;
    private final Runnable locationTimeout = this::onLocationTimeout;
    private final BroadcastReceiver timeChanges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateClock();
        }
    };

    private ClockSettings settings;
    private Locale clockLocale;
    private ClockView clock;
    private SettingsPanel settingsPanel;
    private WeatherClient.Place place;
    private ClockModel.Weather weather;
    private Future<?> weatherRequest;
    private LocationListener locationListener;
    private CancellationSignal currentLocationSignal;
    private TextView pendingCurrentLocationStatus;
    private long weatherGeneration;
    private long locationGeneration;
    private long nextWeatherAttempt;
    private long restOverrideUntil;
    private boolean locationLookupInProgress;
    private boolean promptedForLocationSettings;
    private boolean started;

    @Override
    protected void attachBaseContext(Context base) {
        ClockSettings preferences = new ClockSettings(
                base.getSharedPreferences(ClockSettings.PREFERENCES_NAME, MODE_PRIVATE));
        String language = preferences.language();
        if (!language.isEmpty()) {
            Configuration override = new Configuration();
            override.setLocale(Locale.forLanguageTag(language));
            base = base.createConfigurationContext(override);
        }
        super.attachBaseContext(base);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        settings = new ClockSettings(getSharedPreferences(ClockSettings.PREFERENCES_NAME, MODE_PRIVATE));
        Locale preferred = getResources().getConfiguration().getLocales().get(0);
        clockLocale = "ko".equals(getString(R.string.ui_language)) ? Locale.KOREA
                : "en".equals(preferred.getLanguage()) ? preferred : Locale.US;
        place = settings.place();
        weather = settings.weather();

        clock = new ClockView(this);
        clock.setOnClickListener(view -> openSettings());
        clock.setOnApplyWindowInsetsListener((view, insets) -> {
            DisplayCutout cutout = insets.getDisplayCutout();
            if (cutout == null) {
                view.setPadding(0, 0, 0, 0);
            } else {
                view.setPadding(cutout.getSafeInsetLeft(), cutout.getSafeInsetTop(),
                        cutout.getSafeInsetRight(), cutout.getSafeInsetBottom());
            }
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }
        setContentView(clock);
        clock.requestApplyInsets();
        applyOrientation();
        applyBrightness();
        hideSystemBars();

        if (settings.firstOpen()) {
            Toast.makeText(this, getString(R.string.open_settings), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        if (settings.useCurrentLocation()) {
            nextWeatherAttempt = 0;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_DATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(timeChanges, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(timeChanges, filter);
        }
        updateClock();
    }

    @Override
    protected void onStop() {
        started = false;
        handler.removeCallbacks(tick);
        cancelLocationRequest();
        unregisterReceiver(timeChanges);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (settingsPanel != null) {
            settingsPanel.dismiss();
        }
        network.shutdownNow();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemBars();
        }
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.systemBars());
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    private void openSettings() {
        if (settingsPanel == null) {
            restOverrideUntil = SystemClock.elapsedRealtime() + 45_000L;
            settingsPanel = new SettingsPanel(this, settings);
            settingsPanel.show();
            updateClock();
        }
    }

    void closeSettings() {
        settingsPanel = null;
        hideSystemBars();
        updateClock();
    }

    void applyBrightness() {
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.screenBrightness = settings.useSystemBrightness()
                ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : settings.brightness() / 100f;
        getWindow().setAttributes(attributes);
    }

    void applyOrientation() {
        int orientation = switch (settings.orientation()) {
            case ClockSettings.ORIENTATION_0 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
            case ClockSettings.ORIENTATION_90 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
            case ClockSettings.ORIENTATION_180 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT;
            case ClockSettings.ORIENTATION_270 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE;
            default -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER;
        };
        if (getRequestedOrientation() != orientation) {
            setRequestedOrientation(orientation);
        }
    }

    void applyLanguage(String language) {
        if (!settings.language().equals(language)) {
            settings.setLanguage(language);
            recreate();
        }
    }

    void updateClock() {
        handler.removeCallbacks(tick);
        if (!started) {
            return;
        }
        long now = System.currentTimeMillis();
        long elapsed = SystemClock.elapsedRealtime();
        ZonedDateTime localTime = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault());
        boolean is24Hour = settings.is24Hour();
        boolean resting = ClockModel.resting(localTime, settings.screenRest(),
                settingsPanel != null || elapsed < restOverrideUntil);
        ClockModel.Weather visibleWeather = weather != null && ClockModel.weatherUsable(now, weather.receivedAt())
                ? weather : null;
        int driftPosition = resting ? 0 : ClockModel.driftPosition(elapsed);
        String date = settings.showDate() ? ClockModel.date(localTime, clockLocale, settings.showWeekday()) : "";
        clock.show(ClockModel.time(localTime, is24Hour), ClockModel.period(localTime, is24Hour, clockLocale), date,
                visibleWeather, ClockModel.position(now), driftPosition,
                settings.background(), settings.font(), resting);
        refreshWeather(now, elapsed);

        long delay = ClockModel.frameDelay(localTime, resting);
        if (!resting) {
            long untilDrift = ClockModel.DRIFT_INTERVAL_MS - elapsed % ClockModel.DRIFT_INTERVAL_MS;
            delay = Math.min(delay, untilDrift);
        }
        if (visibleWeather != null) {
            delay = Math.min(delay, visibleWeather.receivedAt() + ClockModel.WEATHER_MAX_AGE_MS - now);
        }
        handler.postDelayed(tick, Math.max(1L, delay));
    }

    void enableCurrentWeather(TextView status) {
        pendingCurrentLocationStatus = status;
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.ACCESS_COARSE_LOCATION}, REQUEST_COARSE_LOCATION);
            return;
        }
        selectCurrentLocationWeather();
    }

    private void selectCurrentLocationWeather() {
        weatherGeneration++;
        cancelWeatherRequest();
        cancelLocationRequest();
        place = null;
        weather = null;
        settings.setUseCurrentLocation(true);
        nextWeatherAttempt = 0;
        promptedForLocationSettings = false;
        if (pendingCurrentLocationStatus != null) {
            pendingCurrentLocationStatus.setText(getString(R.string.current_location));
            pendingCurrentLocationStatus = null;
        }
        updateClock();
    }

    void setWeatherPlace(WeatherClient.Place selection) {
        if (Objects.equals(place, selection) && !settings.useCurrentLocation()) {
            return;
        }
        weatherGeneration++;
        cancelWeatherRequest();
        cancelLocationRequest();
        settings.setPlace(selection);
        place = selection;
        weather = null;
        nextWeatherAttempt = 0;
        updateClock();
    }

    private void refreshWeather(long now, long elapsed) {
        if (weatherRequest != null || elapsed < nextWeatherAttempt) {
            return;
        }
        if (weather != null && ClockModel.weatherUsable(now, weather.receivedAt())
                && now - weather.receivedAt() < ClockModel.WEATHER_REFRESH_MS) {
            return;
        }
        if (settings.useCurrentLocation()) {
            requestCurrentLocation();
        } else if (place != null) {
            fetchWeather(place);
        }
    }

    private void requestCurrentLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED || locationLookupInProgress) {
            return;
        }

        LocationManager locationManager = getSystemService(LocationManager.class);
        if (locationManager == null || !locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            nextWeatherAttempt = SystemClock.elapsedRealtime() + ClockModel.WEATHER_RETRY_MS;
            if (!promptedForLocationSettings && started) {
                promptedForLocationSettings = true;
                new AlertDialog.Builder(this)
                        .setTitle(getString(R.string.enable_location))
                        .setMessage(R.string.location_message)
                        .setPositiveButton(getString(R.string.location_settings), (dialog, button) -> {
                            try {
                                startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                            } catch (RuntimeException failure) {
                                Toast.makeText(this, getString(R.string.location_settings_error), Toast.LENGTH_LONG).show();
                            }
                        })
                        .setNegativeButton(getString(R.string.later), null)
                        .show();
            }
            return;
        }

        locationLookupInProgress = true;
        long requestGeneration = ++locationGeneration;
        try {
            Location lastKnown = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            long age = lastKnown == null ? Long.MAX_VALUE : System.currentTimeMillis() - lastKnown.getTime();
            if (lastKnown != null && age >= 0 && age <= FRESH_LOCATION_MS) {
                locationLookupInProgress = false;
                fetchWeather(currentLocation(lastKnown));
                return;
            }

            handler.postDelayed(locationTimeout, LOCATION_TIMEOUT_MS);
            if (Build.VERSION.SDK_INT >= 30) {
                currentLocationSignal = new CancellationSignal();
                locationManager.getCurrentLocation(LocationManager.NETWORK_PROVIDER,
                        currentLocationSignal, getMainExecutor(),
                        location -> onCurrentLocationResult(location, requestGeneration));
            } else {
                locationListener = new LocationListener() {
                    @Override
                    public void onLocationChanged(Location location) {
                        onCurrentLocationResult(location, requestGeneration);
                    }

                    @Override public void onProviderEnabled(String name) { }
                    @Override public void onProviderDisabled(String name) { }
                };
                locationManager.requestSingleUpdate(LocationManager.NETWORK_PROVIDER,
                        locationListener, handler.getLooper());
            }
        } catch (SecurityException | IllegalArgumentException failure) {
            cancelLocationRequest();
            nextWeatherAttempt = SystemClock.elapsedRealtime() + ClockModel.WEATHER_RETRY_MS;
            if (started) {
                Toast.makeText(this, getString(R.string.no_approx_location),
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private WeatherClient.Place currentLocation(Location location) {
        return new WeatherClient.Place(getString(R.string.current_location), location.getLatitude(), location.getLongitude());
    }

    private void onCurrentLocationResult(Location location, long requestGeneration) {
        if (requestGeneration != locationGeneration) {
            return;
        }
        cancelLocationRequest();
        if (!settings.useCurrentLocation() || !started) {
            return;
        }
        if (location != null) {
            fetchWeather(currentLocation(location));
            return;
        }
        nextWeatherAttempt = SystemClock.elapsedRealtime() + ClockModel.WEATHER_RETRY_MS;
        Toast.makeText(this, getString(R.string.no_location),
                Toast.LENGTH_LONG).show();
        updateClock();
    }

    private void onLocationTimeout() {
        cancelLocationRequest();
        nextWeatherAttempt = SystemClock.elapsedRealtime() + ClockModel.WEATHER_RETRY_MS;
        if (started && settings.useCurrentLocation()) {
            Toast.makeText(this, getString(R.string.no_location),
                    Toast.LENGTH_LONG).show();
            updateClock();
        }
    }

    private void cancelLocationRequest() {
        locationGeneration++;
        handler.removeCallbacks(locationTimeout);
        LocationListener listener = locationListener;
        locationListener = null;
        locationLookupInProgress = false;
        CancellationSignal signal = currentLocationSignal;
        currentLocationSignal = null;
        if (signal != null) {
            signal.cancel();
        }
        if (listener != null) {
            LocationManager locationManager = getSystemService(LocationManager.class);
            if (locationManager != null) {
                try {
                    locationManager.removeUpdates(listener);
                } catch (SecurityException ignored) {
                    // The user may revoke the location permission while the clock is open.
                }
            }
        }
    }

    private void cancelWeatherRequest() {
        if (weatherRequest != null) {
            weatherRequest.cancel(true);
            weatherRequest = null;
        }
    }

    private void fetchWeather(WeatherClient.Place requestedPlace) {
        long generation = weatherGeneration;
        weatherRequest = network.submit(() -> {
            ClockModel.Weather result;
            try {
                result = WeatherClient.fetch(requestedPlace);
            } catch (IOException | JSONException failure) {
                result = null;
            }
            ClockModel.Weather fetched = result;
            handler.post(() -> {
                if (isDestroyed() || generation != weatherGeneration) {
                    return;
                }
                weatherRequest = null;
                if (fetched == null) {
                    nextWeatherAttempt = SystemClock.elapsedRealtime() + ClockModel.WEATHER_RETRY_MS;
                } else {
                    weather = fetched;
                    settings.setWeather(fetched);
                    nextWeatherAttempt = 0;
                }
                updateClock();
            });
        });
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_COARSE_LOCATION) {
            return;
        }
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            selectCurrentLocationWeather();
        } else {
            pendingCurrentLocationStatus = null;
            Toast.makeText(this, getString(R.string.location_required),
                    Toast.LENGTH_LONG).show();
        }
    }

    interface CitySearch {
        void finish(List<WeatherClient.Place> places);
    }

    Future<?> searchCity(String city, CitySearch callback) {
        String language = getString(R.string.ui_language);
        return network.submit(() -> {
            List<WeatherClient.Place> result;
            try {
                result = WeatherClient.search(city, language);
            } catch (IOException | JSONException failure) {
                result = null;
            }
            List<WeatherClient.Place> matches = result;
            handler.post(() -> {
                if (!isDestroyed()) {
                    callback.finish(matches);
                }
            });
        });
    }
}
