package com.deskclock.oled;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.util.Objects;

final class ClockView extends View {
    private static final Typeface[] FONTS = {
            Typeface.create("sans-serif-condensed", Typeface.BOLD),
            Typeface.create("sans-serif-medium", Typeface.NORMAL),
            Typeface.create("monospace", Typeface.NORMAL),
            Typeface.create("serif", Typeface.BOLD)
    };
    private static final Typeface LABEL_FONT = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final int SOFT_WHITE = 0xffc1cbd2;
    private static final int BRIGHT_TEXT = 0xffeff4f8;
    private static final int DARK_TEXT = 0xff0a1118;
    private static final long TIME_ANIMATION_MS = 480L;
    private static final float MEASURE_TEXT_SIZE = 256f;
    private static final float MIN_TEXT_SCALE_X = .82f;
    private static final float MAX_TEXT_SCALE_X = 1.12f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Path iconPath = new Path();
    private final Rect textBounds = new Rect();
    private String time = "";
    private String previousTime;
    private String period = "";
    private String date = "";
    private ClockModel.Weather weather;
    private int position;
    private int driftPosition;
    private int background = Color.BLACK;
    private int font;
    private boolean resting;
    private long timeAnimationStarted;
    private int measuredFont = -1;
    private float digitAdvance;
    private float colonAdvance;
    private float digitOverhang;
    private float glyphTop;
    private float glyphBottom;

    ClockView(Context context) {
        super(context);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    void show(String time, String period, String date, ClockModel.Weather weather, int position, int driftPosition,
              int background, int font, boolean resting) {
        if (this.time.equals(time) && this.period.equals(period) && this.date.equals(date)
                && Objects.equals(this.weather, weather) && this.position == position
                && this.driftPosition == driftPosition
                && this.background == background && this.font == font && this.resting == resting) {
            return;
        }
        if (!this.time.isEmpty() && !this.time.equals(time)) {
            previousTime = this.time;
            timeAnimationStarted = SystemClock.uptimeMillis();
        }
        this.time = time;
        this.period = period;
        this.date = date;
        this.weather = weather;
        this.position = position;
        this.driftPosition = driftPosition;
        this.background = background;
        this.font = font;
        this.resting = resting;

        var resources = getResources();
        String description = resting ? resources.getString(R.string.resting) : (period + " " + time).trim();
        if (!resting && !date.isEmpty()) {
            description += ", " + date;
        }
        if (!resting && weather != null) {
            int skyLabel = switch (weather.sky()) {
                case CLEAR -> R.string.sky_clear;
                case PARTLY_CLOUDY -> R.string.sky_partly_cloudy;
                case CLOUDY -> R.string.sky_cloudy;
                case FOG -> R.string.sky_fog;
                case RAIN -> R.string.sky_rain;
                case SNOW -> R.string.sky_snow;
                case THUNDER -> R.string.sky_thunder;
                case UNKNOWN -> R.string.sky_unknown;
            };
            description += ", " + resources.getString(skyLabel) + ", "
                    + resources.getString(R.string.temperature_spoken, Math.round(weather.celsius()));
        }
        description += ". " + resources.getString(R.string.open_settings_suffix);
        if (!Objects.equals(description, getContentDescription())) {
            setContentDescription(description);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(resting ? Color.BLACK : background);
        if (resting || time.isEmpty()) {
            return;
        }

        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        float height = getHeight() - getPaddingTop() - getPaddingBottom();
        if (width <= 0 || height <= 0) {
            return;
        }

        float left = getPaddingLeft();
        float top = getPaddingTop();
        float shortSide = Math.min(width, height);
        float screenScale = Math.max(1f, Math.min(1.65f, shortSide / dp(480)));
        float edge = Math.min(dp(8) * screenScale, shortSide * .03f);
        float labelSize = Math.min(dp(18) * screenScale, Math.min(width * .055f, height * .065f));
        boolean hasHeader = !period.isEmpty() || !date.isEmpty() || weather != null;
        float clockTop = top + edge + (hasHeader ? labelSize * 2f : 0f);
        float clockHeight = top + height - edge - clockTop;
        boolean stacked = height > width;
        float rowGap = stacked ? Math.min(dp(14) * screenScale, clockHeight * .04f) : 0f;
        float travelX = Math.min(dp(10) * screenScale, width * .028f);
        float travelY = Math.min(dp(12) * screenScale, clockHeight * .035f);
        float slide = Math.min(dp(10) * screenScale, clockHeight * .023f);
        float offsetX = travelX * (.8f * ClockModel.shiftX(position) + .2f * ClockModel.driftX(driftPosition));
        float offsetY = travelY * (.8f * ClockModel.shiftY(position) + .2f * ClockModel.driftY(driftPosition));

        measureTimeFont();
        paint.setColor(textColor(background));
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(FONTS[font]);

        int rows = stacked ? 2 : 1;
        float wordWidth = stacked ? 2 * digitAdvance : 4 * digitAdvance + colonAdvance;
        float widthLimit = (width - 2 * (edge + travelX)) / (wordWidth + 2 * digitOverhang);
        float lineHeight = glyphBottom - glyphTop;
        float heightLimit = (clockHeight - rowGap - 2 * (travelY + slide)) / (rows * lineHeight);
        float scale = Math.min(heightLimit, widthLimit / MIN_TEXT_SCALE_X);
        paint.setTextSize(MEASURE_TEXT_SIZE * scale);
        paint.setTextScaleX(Math.min(MAX_TEXT_SCALE_X, widthLimit / scale));

        float glyphHeight = lineHeight * scale;
        float numberHeight = rows * glyphHeight + rowGap;
        float centerX = left + width / 2f + offsetX;
        float baseline = clockTop + (clockHeight - numberHeight) / 2f - glyphTop * scale + offsetY;
        drawChangingTime(canvas, stacked, centerX, baseline, glyphHeight + rowGap, slide);

        if (hasHeader) {
            drawHeader(canvas, left, top, width, edge, labelSize, offsetX, offsetY);
        }
    }

    private void drawChangingTime(Canvas canvas, boolean stacked, float centerX, float baseline,
                                  float rowStep, float slide) {
        long elapsed = SystemClock.uptimeMillis() - timeAnimationStarted;
        if (elapsed >= TIME_ANIMATION_MS) {
            previousTime = null;
        }
        if (previousTime == null) {
            drawTime(canvas, time, stacked, centerX, baseline, rowStep);
            return;
        }
        float progress = Math.max(0f, elapsed / (float) TIME_ANIMATION_MS);
        float eased = progress * progress * (3f - 2f * progress);
        paint.setAlpha(Math.round((1f - eased) * 255f));
        drawTime(canvas, previousTime, stacked, centerX, baseline - slide * eased, rowStep);
        paint.setAlpha(Math.round(eased * 255f));
        drawTime(canvas, time, stacked, centerX, baseline + slide * (1f - eased), rowStep);
        paint.setAlpha(255);
        postInvalidateOnAnimation();
    }

    private void drawTime(Canvas canvas, String value, boolean stacked, float x, float y, float rowStep) {
        if (!stacked) {
            drawCenteredText(canvas, value, 0, value.length(), x, y);
            return;
        }
        int colon = value.indexOf(':');
        drawCenteredText(canvas, value, 0, colon, x, y);
        drawCenteredText(canvas, value, colon + 1, value.length(), x, y + rowStep);
    }

    private void drawCenteredText(Canvas canvas, String value, int start, int end, float x, float y) {
        paint.getTextBounds(value, start, end, textBounds);
        canvas.drawText(value, start, end, x - (textBounds.left + textBounds.right) / 2f, y, paint);
    }

    private void measureTimeFont() {
        if (measuredFont == font) {
            return;
        }
        measuredFont = font;
        paint.setTypeface(FONTS[font]);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextScaleX(1f);
        paint.setTextSize(MEASURE_TEXT_SIZE);
        digitAdvance = 0f;
        digitOverhang = 1f;
        glyphTop = 0f;
        glyphBottom = 0f;

        String glyphs = "0123456789:";
        for (int i = 0; i < glyphs.length(); i++) {
            float advance = paint.measureText(glyphs, i, i + 1);
            if (glyphs.charAt(i) == ':') {
                colonAdvance = advance;
            } else {
                digitAdvance = Math.max(digitAdvance, advance);
            }
            paint.getTextBounds(glyphs, i, i + 1, textBounds);
            digitOverhang = Math.max(digitOverhang, Math.max(-textBounds.left, textBounds.right - advance));
            glyphTop = Math.min(glyphTop, textBounds.top);
            glyphBottom = Math.max(glyphBottom, textBounds.bottom);
        }
    }

    private void drawHeader(Canvas canvas, float left, float top, float width, float edge,
                            float size, float offsetX, float offsetY) {
        paint.setTypeface(LABEL_FONT);
        paint.setTextSize(size);
        paint.setTextScaleX(1f);
        paint.setAlpha(215);
        float inset = edge + size * .5f;
        float centerY = top + inset + size * .56f + offsetY * .24f;
        float baseline = centerY - (paint.ascent() + paint.descent()) / 2f;
        float shiftX = offsetX * .24f;
        float leftEdge = left + inset + shiftX;
        float rightEdge = left + width - inset + shiftX;
        float periodEnd = leftEdge;
        float weatherStart = rightEdge;
        if (!period.isEmpty()) {
            canvas.drawText(period, leftEdge, baseline, paint);
            periodEnd += paint.measureText(period);
        }
        if (weather != null) {
            weatherStart = drawWeather(canvas, rightEdge, centerY, baseline, size);
        }
        if (!date.isEmpty()) {
            float centerX = left + width / 2f + shiftX;
            float availableWidth = 2 * Math.min(centerX - periodEnd, weatherStart - centerX) - size;
            if (availableWidth > 0f) {
                paint.getTextBounds(date, 0, date.length(), textBounds);
                float dateWidth = textBounds.right - textBounds.left;
                if (dateWidth > availableWidth) {
                    paint.setTextSize(size * availableWidth / dateWidth);
                }
                float dateBaseline = centerY - (paint.ascent() + paint.descent()) / 2f;
                drawCenteredText(canvas, date, 0, date.length(), centerX, dateBaseline);
            }
        }
        paint.setAlpha(255);
    }

    private float drawWeather(Canvas canvas, float right, float centerY, float baseline, float labelSize) {
        String label = weather.label();
        float iconSize = labelSize * 1.17f;
        float gap = labelSize * .34f;
        float textStart = right - paint.measureText(label);
        float iconStart = textStart - gap - iconSize;
        canvas.drawText(label, textStart, baseline, paint);
        drawWeatherIcon(canvas, iconStart, centerY - iconSize / 2f,
                iconSize, weather.sky(), weather.day());
        return iconStart;
    }

    private void drawWeatherIcon(Canvas canvas, float x, float y, float size, ClockModel.Sky sky, boolean day) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(size / 28f, size / 28f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.65f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        switch (sky) {
            case CLEAR -> drawLuminary(canvas, 14, 14, day);
            case PARTLY_CLOUDY -> {
                canvas.save();
                canvas.scale(.63f, .63f, 8, 9);
                drawLuminary(canvas, 8, 9, day);
                canvas.restore();
                canvas.translate(1.5f, 4f);
                drawCloud(canvas, true);
            }
            case CLOUDY -> drawCloud(canvas, false);
            case FOG -> {
                canvas.drawLine(5, 10, 23, 10, paint);
                canvas.drawLine(8, 14, 25, 14, paint);
                canvas.drawLine(3, 18, 20, 18, paint);
            }
            case RAIN, SNOW, THUNDER -> {
                canvas.save();
                canvas.translate(0, -3);
                drawCloud(canvas, false);
                canvas.restore();
                if (sky == ClockModel.Sky.RAIN) {
                    for (int i = 8; i <= 22; i += 7) {
                        canvas.drawLine(i, 20, i - 2, 24, paint);
                    }
                } else if (sky == ClockModel.Sky.SNOW) {
                    for (int i = 8; i <= 20; i += 6) {
                        canvas.drawLine(i - 1, 20, i + 1, 24, paint);
                        canvas.drawLine(i + 1, 20, i - 1, 24, paint);
                    }
                } else {
                    iconPath.rewind();
                    iconPath.moveTo(15, 17);
                    iconPath.lineTo(11, 22);
                    iconPath.lineTo(16, 22);
                    iconPath.lineTo(13, 27);
                    canvas.drawPath(iconPath, paint);
                }
            }
            case UNKNOWN -> {
                canvas.drawCircle(14, 14, 9, paint);
                canvas.drawLine(11, 14, 17, 14, paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    private void drawCloud(Canvas canvas, boolean hideBehindCloud) {
        iconPath.rewind();
        iconPath.moveTo(8, 19);
        iconPath.cubicTo(1, 19, 2, 10, 8, 11);
        iconPath.cubicTo(10, 4, 19, 5, 21, 12);
        iconPath.cubicTo(27, 11, 28, 19, 22, 19);
        iconPath.close();
        if (hideBehindCloud) {
            int foreground = paint.getColor();
            paint.setColor(background);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawPath(iconPath, paint);
            paint.setColor(foreground);
            paint.setStyle(Paint.Style.STROKE);
        }
        canvas.drawPath(iconPath, paint);
    }

    private void drawLuminary(Canvas canvas, float x, float y, boolean day) {
        if (day) {
            canvas.drawCircle(x, y, 5, paint);
            for (int angle = 0; angle < 360; angle += 45) {
                double radians = Math.toRadians(angle);
                float dx = (float) Math.cos(radians);
                float dy = (float) Math.sin(radians);
                canvas.drawLine(x + 8 * dx, y + 8 * dy, x + 11 * dx, y + 11 * dy, paint);
            }
        } else {
            iconPath.rewind();
            iconPath.moveTo(x + 2, y - 10);
            iconPath.cubicTo(x - 5, y - 5, x, y + 5, x + 10, y + 3);
            iconPath.cubicTo(x + 5, y + 14, x - 9, y + 10, x - 9, y + 1);
            iconPath.cubicTo(x - 9, y - 6, x - 4, y - 10, x + 2, y - 10);
            iconPath.close();
            canvas.drawPath(iconPath, paint);
        }
    }

    private static int textColor(int background) {
        if (background == Color.BLACK) {
            return SOFT_WHITE;
        }
        double luminance = Color.luminance(background);
        double lightContrast = (Color.luminance(BRIGHT_TEXT) + .05) / (luminance + .05);
        double darkContrast = (luminance + .05) / (Color.luminance(DARK_TEXT) + .05);
        return lightContrast >= darkContrast ? BRIGHT_TEXT : DARK_TEXT;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
