package com.slideshow.model;

import java.awt.Color;
import java.util.Objects;

/**
 * Immutable styling specification for shapes and lines.
 */
public final class ShapeStyle {
    public static final Color DEFAULT_FILL_COLOR = new Color(91, 155, 213);
    public static final Color DEFAULT_STROKE_COLOR = new Color(47, 82, 143);
    public static final double DEFAULT_STROKE_WIDTH = 2.0;

    private final Color fillColor;
    private final boolean fillEnabled;
    private final Color strokeColor;
    private final boolean strokeEnabled;
    private final double strokeWidth;
    private final StrokeStyle strokeStyle;

    public ShapeStyle(
            Color fillColor,
            boolean fillEnabled,
            Color strokeColor,
            boolean strokeEnabled,
            double strokeWidth,
            StrokeStyle strokeStyle) {
        this.fillColor = Objects.requireNonNull(fillColor, "fillColor must not be null");
        this.fillEnabled = fillEnabled;
        this.strokeColor = Objects.requireNonNull(strokeColor, "strokeColor must not be null");
        this.strokeEnabled = strokeEnabled;
        if (!Double.isFinite(strokeWidth) || strokeWidth <= 0.0) {
            throw new IllegalArgumentException("strokeWidth must be finite and positive: " + strokeWidth);
        }
        this.strokeWidth = strokeWidth;
        this.strokeStyle = Objects.requireNonNull(strokeStyle, "strokeStyle must not be null");
    }

    public static ShapeStyle defaultShapeStyle() {
        return new ShapeStyle(
                DEFAULT_FILL_COLOR,
                true,
                DEFAULT_STROKE_COLOR,
                true,
                DEFAULT_STROKE_WIDTH,
                StrokeStyle.SOLID);
    }

    public static ShapeStyle defaultLineStyle() {
        return new ShapeStyle(
                DEFAULT_FILL_COLOR,
                false,
                DEFAULT_STROKE_COLOR,
                true,
                DEFAULT_STROKE_WIDTH,
                StrokeStyle.SOLID);
    }

    public Color getFillColor() {
        return fillColor;
    }

    public boolean isFillEnabled() {
        return fillEnabled;
    }

    public Color getStrokeColor() {
        return strokeColor;
    }

    public boolean isStrokeEnabled() {
        return strokeEnabled;
    }

    public double getStrokeWidth() {
        return strokeWidth;
    }

    public StrokeStyle getStrokeStyle() {
        return strokeStyle;
    }

    public ShapeStyle withFillColor(Color newFillColor) {
        return new ShapeStyle(newFillColor, fillEnabled, strokeColor, strokeEnabled, strokeWidth, strokeStyle);
    }

    public ShapeStyle withFillEnabled(boolean newFillEnabled) {
        return new ShapeStyle(fillColor, newFillEnabled, strokeColor, strokeEnabled, strokeWidth, strokeStyle);
    }

    public ShapeStyle withStrokeColor(Color newStrokeColor) {
        return new ShapeStyle(fillColor, fillEnabled, newStrokeColor, strokeEnabled, strokeWidth, strokeStyle);
    }

    public ShapeStyle withStrokeEnabled(boolean newStrokeEnabled) {
        return new ShapeStyle(fillColor, fillEnabled, strokeColor, newStrokeEnabled, strokeWidth, strokeStyle);
    }

    public ShapeStyle withStrokeWidth(double newStrokeWidth) {
        return new ShapeStyle(fillColor, fillEnabled, strokeColor, strokeEnabled, newStrokeWidth, strokeStyle);
    }

    public ShapeStyle withStrokeStyle(StrokeStyle newStrokeStyle) {
        return new ShapeStyle(fillColor, fillEnabled, strokeColor, strokeEnabled, strokeWidth, newStrokeStyle);
    }

    public ShapeStyle copy() {
        return this;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ShapeStyle that)) {
            return false;
        }
        return fillEnabled == that.fillEnabled
                && strokeEnabled == that.strokeEnabled
                && Double.compare(that.strokeWidth, strokeWidth) == 0
                && Objects.equals(fillColor, that.fillColor)
                && Objects.equals(strokeColor, that.strokeColor)
                && strokeStyle == that.strokeStyle;
    }

    @Override
    public int hashCode() {
        return Objects.hash(fillColor, fillEnabled, strokeColor, strokeEnabled, strokeWidth, strokeStyle);
    }

    @Override
    public String toString() {
        return "ShapeStyle{"
                + "fillColor=" + fillColor
                + ", fillEnabled=" + fillEnabled
                + ", strokeColor=" + strokeColor
                + ", strokeEnabled=" + strokeEnabled
                + ", strokeWidth=" + strokeWidth
                + ", strokeStyle=" + strokeStyle
                + '}';
    }
}
