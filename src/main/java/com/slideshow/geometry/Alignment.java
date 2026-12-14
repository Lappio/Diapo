package com.slideshow.geometry;

import com.slideshow.model.SlideElement;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/** Use the same six anchors for explicit alignment and magnetic drag guides. */
public enum Alignment {
    LEFT(true, Rectangle2D::getMinX),
    CENTER_X(true, Rectangle2D::getCenterX),
    RIGHT(true, Rectangle2D::getMaxX),
    TOP(false, Rectangle2D::getMinY),
    CENTER_Y(false, Rectangle2D::getCenterY),
    BOTTOM(false, Rectangle2D::getMaxY);

    private final boolean horizontal;
    private final ToDoubleFunction<Rectangle2D> coordinate;

    Alignment(boolean horizontal, ToDoubleFunction<Rectangle2D> coordinate) {
        this.horizontal = horizontal;
        this.coordinate = coordinate;
    }

    public boolean horizontal() {
        return horizontal;
    }

    public double offset(Rectangle2D group, SlideElement element) {
        return coordinate.applyAsDouble(group) - coordinate.applyAsDouble(element.getBounds());
    }

    public static Rectangle2D bounds(List<SlideElement> elements) {
        return elements.stream().map(SlideElement::getBounds).reduce(Rectangle2D::createUnion).orElseThrow();
    }

    public record Snap(double dx, double dy, Double guideX, Double guideY) {
    }

    /** Independent nearest match per axis, at most four screen pixels regardless of zoom. */
    public static Snap snap(Rectangle2D moving, List<SlideElement> elements, Set<String> excluded,
            ViewportTransform viewport) {
        double tolerance = viewport.screenDistanceToWorld(4.0);
        Axis x = new Axis(tolerance);
        Axis y = new Axis(tolerance);
        x.consider(moving.getCenterX(), viewport.getSlideWidth() / 2);
        y.consider(moving.getCenterY(), viewport.getSlideHeight() / 2);
        x.consider(moving.getMinX(), 0);
        x.consider(moving.getMaxX(), viewport.getSlideWidth());
        y.consider(moving.getMinY(), 0);
        y.consider(moving.getMaxY(), viewport.getSlideHeight());
        for (SlideElement element : elements) {
            if (excluded.contains(element.getId())) {
                continue;
            }
            Rectangle2D target = element.getBounds();
            x.match(moving.getMinX(), moving.getMaxX(), target.getMinX(), target.getMaxX());
            y.match(moving.getMinY(), moving.getMaxY(), target.getMinY(), target.getMaxY());
        }
        return new Snap(x.delta, y.delta, x.guide, y.guide);
    }

    private static final class Axis {
        private final double tolerance;
        private Double guide;
        private double delta;

        Axis(double tolerance) {
            this.tolerance = tolerance;
        }

        void match(double start, double end, double min, double max) {
            consider((start + end) / 2, (min + max) / 2);
            consider(start, min);
            consider(end, max);
            consider(start, max);
            consider(end, min);
        }

        void consider(double from, double to) {
            double distance = Math.abs(to - from);
            if (distance <= tolerance && (guide == null || distance < Math.abs(delta))) {
                guide = to;
                delta = to - from;
            }
        }
    }
}
