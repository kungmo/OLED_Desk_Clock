package com.deskclock.oled;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

final class ClockModel {
    static final long DRIFT_INTERVAL_MS = 12_000L;
    static final long WEATHER_REFRESH_MS = 30 * 60_000L;
    static final long WEATHER_RETRY_MS = 5 * 60_000L;
    static final long WEATHER_MAX_AGE_MS = 90 * 60_000L;
    private static final DateTimeFormatter TWENTY_FOUR = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter TWELVE = DateTimeFormatter.ofPattern("h:mm", Locale.ROOT);
    private static final DateTimeFormatter KOREAN_DATE = DateTimeFormatter.ofPattern("uuuu년 M월 d일", Locale.KOREAN);
    private static final DateTimeFormatter KOREAN_DATE_WITH_WEEKDAY =
            DateTimeFormatter.ofPattern("uuuu년 M월 d일 (EEE)", Locale.KOREAN);
    private static final DateTimeFormatter ENGLISH_DATE = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG);
    private static final DateTimeFormatter ENGLISH_WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH);

    // The offsets change on both axes and revisit the center only near the end of the sequence.
    private static final float[] X = {0f, .85f, -.85f, .48f, -1f, 1f, -.48f, .65f, -.68f,
            .28f, -.28f, .94f, -.94f, .38f, -.38f, .14f, -.14f};
    private static final float[] Y = {.22f, -.85f, .92f, -.34f, -.94f, .83f, -.69f, 1f, .52f,
            -.18f, -.99f, .45f, .17f, -.56f, .74f, -.46f, 0f};
    private static final float[] DRIFT_X = {0f, .7f, 1f, .5f, -.3f, -.9f, -.8f, -.2f};
    private static final float[] DRIFT_Y = {-.6f, -.95f, -.2f, .8f, 1f, .25f, -.75f, -.55f};

    static String time(ZonedDateTime now, boolean is24Hour) {
        return (is24Hour ? TWENTY_FOUR : TWELVE).format(now);
    }

    static String period(ZonedDateTime now, boolean is24Hour, Locale locale) {
        if (is24Hour) {
            return "";
        }
        boolean pm = now.getHour() >= 12;
        return "ko".equals(locale.getLanguage()) ? (pm ? "오후" : "오전") : (pm ? "PM" : "AM");
    }

    static String date(ZonedDateTime now, Locale locale, boolean showWeekday) {
        if ("ko".equals(locale.getLanguage())) {
            return (showWeekday ? KOREAN_DATE_WITH_WEEKDAY : KOREAN_DATE).format(now);
        }
        String formattedDate = ENGLISH_DATE.withLocale(locale).format(now);
        return showWeekday ? ENGLISH_WEEKDAY.format(now) + ", " + formattedDate : formattedDate;
    }

    static int position(long epochMillis) {
        return (int) Math.floorMod(Math.floorDiv(epochMillis, 60_000L), (long) X.length);
    }

    static float shiftX(int position) {
        return X[position];
    }

    static float shiftY(int position) {
        return Y[position];
    }

    static int driftPosition(long elapsedMillis) {
        return (int) ((elapsedMillis / DRIFT_INTERVAL_MS) % DRIFT_X.length);
    }

    static float driftX(int position) {
        return DRIFT_X[position];
    }

    static float driftY(int position) {
        return DRIFT_Y[position];
    }

    static boolean resting(ZonedDateTime now, boolean enabled, boolean overridden) {
        return enabled && !overridden && now.getMinute() % 30 == 0 && now.getSecond() < 30;
    }

    static long frameDelay(ZonedDateTime now, boolean resting) {
        long millis = now.getNano() / 1_000_000L;
        return (resting ? 30 : 60) * 1_000L - now.getSecond() * 1_000L - millis;
    }

    static boolean weatherUsable(long now, long receivedAt) {
        return receivedAt > 0 && now >= receivedAt && now - receivedAt < WEATHER_MAX_AGE_MS;
    }

    enum Sky {
        CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, RAIN, SNOW, THUNDER, UNKNOWN;

        static Sky fromWmo(int code) {
            return switch (code) {
                case 0 -> CLEAR;
                case 1, 2 -> PARTLY_CLOUDY;
                case 3 -> CLOUDY;
                case 45, 48 -> FOG;
                case 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> RAIN;
                case 71, 73, 75, 77, 85, 86 -> SNOW;
                case 95, 96, 99 -> THUNDER;
                default -> UNKNOWN;
            };
        }
    }

    record Weather(double celsius, Sky sky, boolean day, long receivedAt) {
        String label() {
            return Math.round(celsius) + " °C";
        }
    }
}
