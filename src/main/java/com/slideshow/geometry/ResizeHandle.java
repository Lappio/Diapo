package com.slideshow.geometry;

import com.slideshow.model.LineElement;
import com.slideshow.model.SlideElement;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Objects;

/**
 * Interactive resize handles for rectangular elements (8 handles) and lines (2 endpoint handles).
 */
public enum ResizeHandle {
    NW,
    N,
    NE,
    E,
    SE,
    S,
    SW,
    W,
    LINE_START,
    LINE_END;

    private static final List<ResizeHandle> BOX_HANDLES = List.of(NW, N, NE, E, SE, S, SW, W);
    private static final List<ResizeHandle> LINE_HANDLES = List.of(LINE_START, LINE_END);

    public boolean isLineHandle() {
        return this == LINE_START || this == LINE_END;
    }

    public boolean isBoxHandle() {
        return !isLineHandle();
    }

    public boolean isCorner() {
        return this == NW || this == NE || this == SE || this == SW;
    }

    public boolean isEdge() {
        return this == N || this == E || this == S || this == W;
    }

    public static List<ResizeHandle> getHandlesFor(SlideElement element) {
        Objects.requireNonNull(element, "element must not be null");
        return element instanceof LineElement ? LINE_HANDLES : BOX_HANDLES;
    }

    public Point2D getScreenCenter(SlideElement element, ViewportTransform viewport) {
        Objects.requireNonNull(element, "element must not be null");
        Objects.requireNonNull(viewport, "viewport must not be null");
        if (isLineHandle()) {
            if (!(element instanceof LineElement line)) {
                throw new IllegalArgumentException(this + " is only valid for LineElement");
            }
            return this == LINE_START
                    ? viewport.worldToScreen(line.getX1(), line.getY1())
                    : viewport.worldToScreen(line.getX2(), line.getY2());
        }
        Rectangle2D screenBounds = viewport.worldToScreen(element.getBounds());
        double minX = screenBounds.getMinX();
        double midX = screenBounds.getCenterX();
        double maxX = screenBounds.getMaxX();
        double minY = screenBounds.getMinY();
        double midY = screenBounds.getCenterY();
        double maxY = screenBounds.getMaxY();
        return switch (this) {
            case NW -> new Point2D.Double(minX, minY);
            case N -> new Point2D.Double(midX, minY);
            case NE -> new Point2D.Double(maxX, minY);
            case E -> new Point2D.Double(maxX, midY);
            case SE -> new Point2D.Double(maxX, maxY);
            case S -> new Point2D.Double(midX, maxY);
            case SW -> new Point2D.Double(minX, maxY);
            case W -> new Point2D.Double(minX, midY);
            case LINE_START, LINE_END -> throw new AssertionError("Unreachable");
        };
    }

    public Rectangle2D getScreenBounds(SlideElement element, ViewportTransform viewport, double handleSizePx) {
        Point2D center = getScreenCenter(element, viewport);
        double half = handleSizePx / 2.0;
        return new Rectangle2D.Double(center.getX() - half, center.getY() - half, handleSizePx, handleSizePx);
    }
}
