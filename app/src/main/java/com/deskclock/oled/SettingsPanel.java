package com.deskclock.oled;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

final class SettingsPanel {
    private static final int[] COLORS = {0xff000000, 0xff10182a, 0xff10201c, 0xff251a14, 0xff21242a};

    private final String[] TIME_FORMATS;
    private final String[] FONTS;
    private final String[] ORIENTATIONS;
    private final String[] COLOR_NAMES;
    private final MainActivity activity;
    private final ClockSettings settings;
    private AlertDialog dialog;
    private AlertDialog child;
    private AlertDialog cityMatches;

    SettingsPanel(MainActivity activity, ClockSettings settings) {
        this.activity = activity;
        this.settings = settings;
        TIME_FORMATS = activity.getResources().getStringArray(R.array.time_formats);
        FONTS = activity.getResources().getStringArray(R.array.clock_fonts);
        ORIENTATIONS = activity.getResources().getStringArray(R.array.orientations);
        COLOR_NAMES = activity.getResources().getStringArray(R.array.colors);
    }

    void show() {
        LinearLayout items = column();
        items.setPadding(dp(17), dp(8), dp(17), dp(10));
        row(items, tr(R.string.time_format), timeFormat(), value -> choose(tr(R.string.time_format), TIME_FORMATS,
                settings.is24Hour() ? 0 : 1, choice -> {
                    settings.set24Hour(choice == 0);
                    value.setText(timeFormat());
                    activity.updateClock();
                }));

        String[] languages = activity.getResources().getStringArray(R.array.languages);
        String[] languageTags = {"", "ko", "en"};
        int languageIndex = switch (settings.language()) {
            case "ko" -> 1;
            case "en" -> 2;
            default -> 0;
        };
        row(items, tr(R.string.language), languages[languageIndex],
                value -> choose(tr(R.string.language), languages, languageIndex,
                        choice -> activity.applyLanguage(languageTags[choice])));

        Switch showDate = toggle(tr(R.string.show_date), settings.showDate());
        Switch showWeekday = toggle(tr(R.string.show_weekday), settings.showWeekday());
        showWeekday.setPadding(dp(21), 0, dp(7), 0);
        showWeekday.setEnabled(showDate.isChecked());
        showDate.setOnCheckedChangeListener((view, checked) -> {
            settings.setShowDate(checked);
            showWeekday.setEnabled(checked);
            activity.updateClock();
        });
        showWeekday.setOnCheckedChangeListener((view, checked) -> {
            settings.setShowWeekday(checked);
            activity.updateClock();
        });
        items.addView(showDate);
        items.addView(showWeekday);

        row(items, tr(R.string.font), FONTS[settings.font()], value -> choose(tr(R.string.font), FONTS,
                settings.font(), choice -> {
                    settings.setFont(choice);
                    value.setText(FONTS[choice]);
                    activity.updateClock();
                }));

        row(items, tr(R.string.background), colorName(), value -> choose(tr(R.string.background),
                COLOR_NAMES, colorIndex(), choice -> {
                    if (choice == COLORS.length) {
                        chooseHex(value);
                    } else {
                        setColor(COLORS[choice], value);
                    }
                }));

        row(items, tr(R.string.orientation), orientationName(settings.orientation()), value -> choose(tr(R.string.orientation),
                ORIENTATIONS, settings.orientation(), choice -> {
                    settings.setOrientation(choice);
                    value.setText(orientationName(choice));
                    activity.applyOrientation();
                }));

        addBrightness(items);
        Switch rest = toggle(tr(R.string.screen_rest), settings.screenRest());
        rest.setOnCheckedChangeListener((view, checked) -> {
            settings.setScreenRest(checked);
            activity.updateClock();
        });
        items.addView(rest);
        TextView restHelp = label(tr(R.string.rest_help), 13);
        restHelp.setPadding(dp(7), 0, dp(7), dp(12));
        items.addView(restHelp);
        row(items, tr(R.string.burn_in), tr(R.string.view_details), value -> showBurnInHelp());

        row(items, tr(R.string.weather_location), cityName(), this::chooseWeatherLocation);
        TextView attribution = label(tr(R.string.weather_credits), 13);
        attribution.setPadding(dp(7), dp(6), dp(7), dp(8));
        attribution.setMinimumHeight(dp(42));
        attribution.setGravity(Gravity.CENTER_VERTICAL);
        attribution.setOnClickListener(view -> {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/")));
            } catch (ActivityNotFoundException failure) {
                Toast.makeText(activity, "open-meteo.com", Toast.LENGTH_SHORT).show();
            }
        });
        items.addView(attribution);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(items);
        dialog = new AlertDialog.Builder(activity)
                .setTitle(tr(R.string.settings_title))
                .setView(scroll)
                .setPositiveButton(tr(R.string.close), null)
                .create();
        dialog.setOnDismissListener(closed -> activity.closeSettings());
        dialog.show();
        int widthDp = activity.getResources().getConfiguration().screenWidthDp;
        if (widthDp >= 600 && dialog.getWindow() != null) {
            dialog.getWindow().setLayout(dp(Math.min(widthDp - 56, 560)), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        applyBrightness();
    }

    void dismiss() {
        if (cityMatches != null) {
            cityMatches.dismiss();
        }
        if (child != null) {
            child.dismiss();
        }
        if (dialog != null) {
            dialog.dismiss();
        }
    }

    private void addBrightness(LinearLayout items) {
        TextView brightness = label(brightnessName(), 16);
        brightness.setPadding(dp(7), dp(12), dp(7), 0);
        items.addView(brightness);
        Switch systemBrightness = toggle(tr(R.string.use_device_brightness), settings.useSystemBrightness());
        items.addView(systemBrightness);

        SeekBar slider = new SeekBar(activity);
        slider.setContentDescription(tr(R.string.brightness_slider));
        slider.setMax(ClockSettings.MAX_BRIGHTNESS - ClockSettings.MIN_BRIGHTNESS);
        slider.setProgress(settings.brightness() - ClockSettings.MIN_BRIGHTNESS);
        slider.setEnabled(!settings.useSystemBrightness());
        slider.setMinimumHeight(dp(45));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && !settings.useSystemBrightness()) {
                    settings.setBrightness(ClockSettings.MIN_BRIGHTNESS + progress);
                    brightness.setText(brightnessName());
                    activity.applyBrightness();
                    applyBrightness();
                }
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        items.addView(slider);
        systemBrightness.setOnCheckedChangeListener((view, useSystemBrightness) -> {
            settings.setUseSystemBrightness(useSystemBrightness);
            slider.setEnabled(!useSystemBrightness);
            brightness.setText(brightnessName());
            activity.applyBrightness();
            applyBrightness();
        });
    }

    private Switch toggle(String text, boolean checked) {
        Switch control = new Switch(activity);
        control.setText(text);
        control.setTextSize(16);
        control.setMinimumHeight(dp(48));
        control.setPadding(dp(7), 0, dp(7), 0);
        control.setChecked(checked);
        return control;
    }

    private void showBurnInHelp() {
        child = new AlertDialog.Builder(activity)
                .setTitle(tr(R.string.burn_in))
                .setMessage(R.string.burn_in_help)
                .setPositiveButton(tr(R.string.close), null)
                .show();
    }

    private String brightnessName() {
        if (settings.useSystemBrightness()) {
            return tr(R.string.brightness_device);
        }
        return activity.getString(R.string.brightness_value, settings.brightness());
    }

    private void applyBrightness() {
        if (dialog == null) {
            return;
        }
        if (dialog.getWindow() != null) {
            WindowManager.LayoutParams attributes = dialog.getWindow().getAttributes();
            attributes.screenBrightness = settings.useSystemBrightness()
                    ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : settings.brightness() / 100f;
            dialog.getWindow().setAttributes(attributes);
        }
    }

    private void chooseWeatherLocation(TextView cityValue) {
        String[] choices = activity.getResources().getStringArray(R.array.weather_sources);
        child = new AlertDialog.Builder(activity)
                .setTitle(tr(R.string.weather_location))
                .setItems(choices, (selection, choice) -> {
                    if (choice == 0) {
                        activity.enableCurrentWeather(cityValue);
                    } else if (choice == 1) {
                        chooseCity(cityValue);
                    } else {
                        activity.setWeatherPlace(null);
                        cityValue.setText(cityName());
                    }
                })
                .setNegativeButton(tr(R.string.cancel), null)
                .show();
    }

    private void choose(String title, String[] options, int current, IntConsumer picked) {
        child = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setSingleChoiceItems(options, current, (selection, choice) -> {
                    selection.dismiss();
                    picked.accept(choice);
                })
                .setNegativeButton(tr(R.string.cancel), null)
                .show();
    }

    private void chooseHex(TextView backgroundValue) {
        EditText field = field("#RRGGBB", 7);
        field.setText(hexColor());
        field.setSelectAllOnFocus(true);
        AlertDialog picker = new AlertDialog.Builder(activity)
                .setTitle(tr(R.string.custom_background))
                .setMessage(tr(R.string.hex_example))
                .setView(inputBox(field))
                .setPositiveButton(tr(R.string.apply), null)
                .setNegativeButton(tr(R.string.cancel), null)
                .create();
        child = picker;
        picker.show();
        picker.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            String text = field.getText().toString().trim();
            if (!text.matches("#?[0-9a-fA-F]{6}")) {
                field.setError(tr(R.string.hex_error));
                return;
            }
            setColor(Color.parseColor(text.startsWith("#") ? text : "#" + text), backgroundValue);
            picker.dismiss();
        });
        showKeyboard(picker, field);
    }

    private void chooseCity(TextView cityValue) {
        EditText field = field(tr(R.string.city_hint), 80);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        LinearLayout box = inputBox(field);
        TextView status = label(tr(R.string.city_help), 13);
        status.setPadding(0, dp(8), 0, dp(7));
        box.addView(status);
        AlertDialog search = new AlertDialog.Builder(activity)
                .setTitle(tr(R.string.city_search))
                .setView(box)
                .setPositiveButton(tr(R.string.search), null)
                .setNegativeButton(tr(R.string.cancel), null)
                .setNeutralButton(tr(R.string.hide_weather), (closed, button) -> {
                    activity.setWeatherPlace(null);
                    cityValue.setText(cityName());
                })
                .create();
        child = search;
        Future<?>[] request = new Future<?>[1];
        search.setOnDismissListener(closed -> {
            if (request[0] != null) {
                request[0].cancel(true);
            }
        });
        search.show();

        Runnable startSearch = () -> {
            if (!search.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled()) {
                return;
            }
            String name = field.getText().toString().trim();
            if (name.length() < 2) {
                field.setError(tr(R.string.city_short));
                return;
            }
            status.setText(tr(R.string.searching));
            search.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            request[0] = activity.searchCity(name, results -> {
                if (!search.isShowing()) {
                    return;
                }
                search.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                if (results == null) {
                    status.setText(tr(R.string.search_failed));
                } else if (results.isEmpty()) {
                    status.setText(tr(R.string.city_no_results));
                } else {
                    status.setText(tr(R.string.city_pick_help));
                    String[] labels = results.stream().map(WeatherClient.Place::label).toArray(String[]::new);
                    cityMatches = new AlertDialog.Builder(activity)
                            .setTitle(tr(R.string.city_pick))
                            .setItems(labels, (matches, index) -> {
                                activity.setWeatherPlace(results.get(index));
                                cityValue.setText(cityName());
                                search.dismiss();
                            })
                            .setNegativeButton(tr(R.string.back), null)
                            .show();
                }
            });
        };
        search.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> startSearch.run());
        field.setOnEditorActionListener((view, action, key) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                startSearch.run();
                return true;
            }
            return false;
        });
        showKeyboard(search, field);
    }

    private String cityName() {
        if (settings.useCurrentLocation()) {
            return tr(R.string.current_location);
        }
        WeatherClient.Place current = settings.place();
        return current == null ? tr(R.string.hidden) : current.label();
    }

    private String orientationName(int orientation) {
        return ORIENTATIONS[Math.max(0, Math.min(orientation, ORIENTATIONS.length - 1))];
    }

    private String timeFormat() {
        return TIME_FORMATS[settings.is24Hour() ? 0 : 1];
    }

    private int colorIndex() {
        for (int index = 0; index < COLORS.length; index++) {
            if (COLORS[index] == settings.background()) {
                return index;
            }
        }
        return COLORS.length;
    }

    private String colorName() {
        int index = colorIndex();
        return index < COLORS.length ? COLOR_NAMES[index] : hexColor();
    }

    private String hexColor() {
        return String.format(java.util.Locale.ROOT, "#%06X", settings.background() & 0xffffff);
    }

    private void setColor(int color, TextView colorValue) {
        settings.setBackground(color);
        colorValue.setText(colorName());
        activity.updateClock();
    }

    private EditText field(String hint, int maxLength) {
        EditText field = new EditText(activity);
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_TEXT);
        field.setFilters(new InputFilter[] { new InputFilter.LengthFilter(maxLength) });
        field.setHint(hint);
        return field;
    }

    private void showKeyboard(AlertDialog target, EditText field) {
        field.requestFocus();
        if (target.getWindow() != null) {
            target.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private LinearLayout inputBox(EditText field) {
        LinearLayout box = column();
        box.setPadding(dp(24), dp(6), dp(24), 0);
        box.addView(field);
        return box;
    }

    private void row(LinearLayout items, String name, String value, Consumer<TextView> action) {
        LinearLayout button = new LinearLayout(activity);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setMinimumHeight(dp(49));
        button.setPadding(dp(7), dp(4), dp(7), dp(4));
        TypedValue selectable = new TypedValue();
        if (activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectable, true)) {
            button.setBackgroundResource(selectable.resourceId);
        }
        button.setFocusable(true);

        TextView title = label(name, 16);
        button.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView selected = label(value, 14);
        selected.setPadding(dp(8), 0, 0, 0);
        selected.setGravity(Gravity.END);
        selected.setMaxLines(2);
        selected.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.addView(selected, new LinearLayout.LayoutParams(0, -2, 1.2f));
        button.setOnClickListener(view -> action.accept(selected));
        items.addView(button);
    }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(activity);
        view.setTextSize(size);
        view.setText(text);
        return view;
    }

    private String tr(int id) {
        return activity.getString(id);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
