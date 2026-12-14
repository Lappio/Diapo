package com.slideshow.geometry;

import com.slideshow.model.Presentation;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Objects;

/**
 * Single source of truth for bidirectional coordinate transforms between the logical slide
 * space (default 960x540) and screen/image pixel coordinates.
 */
public final class ViewportTransform {
    private final double slideWidth;
    private final double slideHeight;
    private final double zoomScale;
    private final double offsetX;
    private final double offsetY;

    private ViewportTransform(
            double slideWidth,
            double slideHeight,
            double zoomScale,
            double offsetX,
            double offsetY) {
        if (!Double.isFinite(slideWidth) || slideWidth <= 0.0) {
            throw new IllegalArgumentException("slideWidth must be finite and positive: " + slideWidth);
        }
        if (!Double.isFinite(slideHeight) || slideHeight <= 0.0) {
            throw new IllegalArgumentException("slideHeight must be finite and positive: " + slideHeight);
        }
        if (!Double.isFinite(zoomScale) || zoomScale <= 0.0) {
            throw new IllegalArgumentException("zoomScale must be finite and positive: " + zoomScale);
        }
        if (!Double.isFinite(offsetX) || !Double.isFinite(offsetY)) {
            throw new IllegalArgumentException("offsets must be finite: (" + offsetX + ", " + offsetY + ")");
        }
        this.slideWidth = slideWidth;
        this.slideHeight = slideHeight;
        this.zoomScale = zoomScale;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
    }

    public static ViewportTransform of(
            double slideWidth,
            double slideHeight,
            double zoomScale,
            double offsetX,
            double offsetY) {
        return new ViewportTransform(slideWidth, slideHeight, zoomScale, offsetX, offsetY);
    }

    public static ViewportTransform identity() {
        return new ViewportTransform(
                Presentation.DEFAULT_SLIDE_WIDTH,
                Presentation.DEFAULT_SLIDE_HEIGHT,
                1.0,
                0.0,
                0.0);
    }

    public static double computeFitZoomScale(
            double slideWidth,
            double slideHeight,
            double viewportWidth,
            double viewportHeight,
            double padding) {
        if (!Double.isFinite(slideWidth) || slideWidth <= 0.0
                || !Double.isFinite(slideHeight) || slideHeight <= 0.0) {
            throw new IllegalArgumentException("Slide dimensions must be finite and positive");
        }
        if (!Double.isFinite(padding) || padding < 0.0) {
            throw new IllegalArgumentException("padding must be finite and >= 0: " + padding);
        }
        double availableWidth = Math.max(1.0, viewportWidth - 2.0 * padding);
        double availableHeight = Math.max(1.0, viewportHeight - 2.0 * padding);
        return Math.min(availableWidth / slideWidth, availableHeight / slideHeight);
    }

    public static ViewportTransform fitToViewport(
            double slideWidth,
            double slideHeight,
            double viewportWidth,
            double viewportHeight) {
        return fitToViewport(slideWidth, slideHeight, viewportWidth, viewportHeight, 0.0);
    }

    public static ViewportTransform fitToViewport(
            double slideWidth,
            double slideHeight,
            double viewportWidth,
            double viewportHeight,
            double padding) {
        double scale = computeFitZoomScale(slideWidth, slideHeight, viewportWidth, viewportHeight, padding);
        double offsetX = (viewportWidth - slideWidth * scale) / 2.0;
        double offsetY = (viewportHeight - slideHeight * scale) / 2.0;
        return new ViewportTransform(slideWidth, slideHeight, scale, offsetX, offsetY);
    }

    /**
     * Builds a transform at an explicit {@code zoomScale}, centering the slide when it fits inside
     * the viewport or pinning its top-left edge to {@code padding} when larger than the viewport.
     */
    public static ViewportTransform centeredAtZoom(
            double slideWidth,
            double slideHeight,
            double viewportWidth,
            double viewportHeight,
            double zoomScale,
            double padding) {
        if (!Double.isFinite(padding) || padding < 0.0) {
            throw new IllegalArgumentException("padding must be finite and >= 0: " + padding);
        }
        double scaledW = slideWidth * zoomScale;
        double scaledH = slideHeight * zoomScale;
        double offsetX = viewportWidth >= scaledW + 2.0 * padding
                ? (viewportWidth - scaledW) / 2.0
                : padding;
        double offsetY = viewportHeight >= scaledH + 2.0 * padding
                ? (viewportHeight - scaledH) / 2.0
                : padding;
        return new ViewportTransform(slideWidth, slideHeight, zoomScale, offsetX, offsetY);
    }

    public double getSlideWidth() {
        return slideWidth;
    }

    public double getSlideHeight() {
        return slideHeight;
    }

    public double getZoomScale() {
        return zoomScale;
    }

    public double getOffsetX() {
        return offsetX;
    }

    public double getOffsetY() {
        return offsetY;
    }

    public Point2D screenToWorld(Point2D screenPoint) {
        Objects.requireNonNull(screenPoint, "screenPoint must not be null");
        return screenToWorld(screenPoint.getX(), screenPoint.getY());
    }

    public Point2D screenToWorld(double screenX, double screenY) {
        return new Point2D.Double(
                (screenX - offsetX) / zoomScale,
                (screenY - offsetY) / zoomScale);
    }

    public Rectangle2D screenToWorld(Rectangle2D screenRect) {
        Objects.requireNonNull(screenRect, "screenRect must not be null");
        return new Rectangle2D.Double(
                (screenRect.getX() - offsetX) / zoomScale,
                (screenRect.getY() - offsetY) / zoomScale,
                screenRect.getWidth() / zoomScale,
                screenRect.getHeight() / zoomScale);
    }

    public Point2D worldToScreen(Point2D worldPoint) {
        Objects.requireNonNull(worldPoint, "worldPoint must not be null");
        return worldToScreen(worldPoint.getX(), worldPoint.getY());
    }

    public Point2D worldToScreen(double worldX, double worldY) {
        return new Point2D.Double(
                offsetX + worldX * zoomScale,
                offsetY + worldY * zoomScale);
    }

    public Rectangle2D worldToScreen(Rectangle2D worldRect) {
        Objects.requireNonNull(worldRect, "worldRect must not be null");
        return new Rectangle2D.Double(
                offsetX + worldRect.getX() * zoomScale,
                offsetY + worldRect.getY() * zoomScale,
                worldRect.getWidth() * zoomScale,
                worldRect.getHeight() * zoomScale);
    }

    public Rectangle2D getSlideScreenBounds() {
        return new Rectangle2D.Double(offsetX, offsetY, slideWidth * zoomScale, slideHeight * zoomScale);
    }

    public double worldDistanceToScreen(double worldDistance) {
        return worldDistance * zoomScale;
    }

    public double screenDistanceToWorld(double screenDistance) {
        return screenDistance / zoomScale;
    }

    public AffineTransform getTransform() {
        AffineTransform transform = new AffineTransform();
        transform.translate(offsetX, offsetY);
        transform.scale(zoomScale, zoomScale);
        return transform;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ViewportTransform that)) {
            return false;
        }
        return Double.compare(that.slideWidth, slideWidth) == 0
                && Double.compare(that.slideHeight, slideHeight) == 0
                && Double.compare(that.zoomScale, zoomScale) == 0
                && Double.compare(that.offsetX, offsetX) == 0
                && Double.compare(that.offsetY, offsetY) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(slideWidth, slideHeight, zoomScale, offsetX, offsetY);
    }

    @Override
    public String toString() {
        return "ViewportTransform{"
                + "slide=" + slideWidth + "x" + slideHeight
                + ", zoomScale=" + zoomScale
                + ", offset=(" + offsetX + ", " + offsetY + ")"
                + '}';
    }
}
