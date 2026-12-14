package com.slideshow.geometry;

import com.slideshow.model.LineElement;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.ShapeType;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Hit-testing utility for slide elements (top-most Z-order first) and screen-space resize handles.
 * Uses a constant screen-pixel tolerance converted to world space via {@link ViewportTransform}.
 */
public final class HitTester {
    public static final double DEFAULT_SCREEN_TOLERANCE_PX = 6.0;
    public static final double DEFAULT_HANDLE_SIZE_PX = 8.0;

    private final double screenTolerancePx;
    private final double handleSizePx;

    public HitTester() {
        this(DEFAULT_SCREEN_TOLERANCE_PX, DEFAULT_HANDLE_SIZE_PX);
    }

    public HitTester(double screenTolerancePx, double handleSizePx) {
        if (!Double.isFinite(screenTolerancePx) || screenTolerancePx <= 0.0) {
            throw new IllegalArgumentException("screenTolerancePx must be finite and positive: " + screenTolerancePx);
        }
        if (!Double.isFinite(handleSizePx) || handleSizePx <= 0.0) {
            throw new IllegalArgumentException("handleSizePx must be finite and positive: " + handleSizePx);
        }
        this.screenTolerancePx = screenTolerancePx;
        this.handleSizePx = handleSizePx;
    }

    public double getScreenTolerancePx() {
        return screenTolerancePx;
    }

    public double getHandleSizePx() {
        return handleSizePx;
    }

    /**
     * Finds the top-most element on {@code slide} hit by {@code screenPoint}.
     */
    public Optional<SlideElement> hitTestElement(Slide slide, Point2D screenPoint, ViewportTransform viewport) {
        Objects.requireNonNull(slide, "slide must not be null");
        Objects.requireNonNull(screenPoint, "screenPoint must not be null");
        Objects.requireNonNull(viewport, "viewport must not be null");

        Point2D worldPoint = viewport.screenToWorld(screenPoint);
        double worldTolerance = screenTolerancePx / viewport.getZoomScale();
        List<SlideElement> elements = slide.getElements();
        for (int i = elements.size() - 1; i >= 0; i--) {
            SlideElement element = elements.get(i);
            if (hitTestElementWorld(element, worldPoint.getX(), worldPoint.getY(), worldTolerance)) {
                return Optional.of(element);
            }
        }
        return Optional.empty();
    }

    public boolean hitTestElement(SlideElement element, Point2D screenPoint, ViewportTransform viewport) {
        Objects.requireNonNull(element, "element must not be null");
        Objects.requireNonNull(screenPoint, "screenPoint must not be null");
        Objects.requireNonNull(viewport, "viewport must not be null");

        Point2D worldPoint = viewport.screenToWorld(screenPoint);
        double worldTolerance = screenTolerancePx / viewport.getZoomScale();
        return hitTestElementWorld(element, worldPoint.getX(), worldPoint.getY(), worldTolerance);
    }

    public boolean hitTestElementWorld(SlideElement element, double wx, double wy, double worldTolerance) {
        Objects.requireNonNull(element, "element must not be null");
        if (element instanceof LineElement line) {
            double threshold = Math.max(worldTolerance, line.getStrokeWidth() / 2.0);
            return Line2D.ptSegDist(line.getX1(), line.getY1(), line.getX2(), line.getY2(), wx, wy) <= threshold;
        }
        if (element instanceof ShapeElement shape) {
            return hitTestShapeWorld(shape, wx, wy, worldTolerance);
        }
        Rectangle2D bounds = element.getBounds();
        if (bounds.getWidth() == 0.0 || bounds.getHeight() == 0.0) {
            return wx >= bounds.getMinX() - worldTolerance
                    && wx <= bounds.getMaxX() + worldTolerance
                    && wy >= bounds.getMinY() - worldTolerance
                    && wy <= bounds.getMaxY() + worldTolerance;
        }
        return wx >= bounds.getMinX()
                && wx <= bounds.getMaxX()
                && wy >= bounds.getMinY()
                && wy <= bounds.getMaxY();
    }

    /**
     * Hit-tests the resize handles of {@code element} in screen coordinates using a fixed pixel handle size.
     */
    public Optional<ResizeHandle> hitTestHandle(SlideElement element, Point2D screenPoint, ViewportTransform viewport) {
        return hitTestHandle(element, screenPoint, viewport, handleSizePx);
    }

    public Optional<ResizeHandle> hitTestHandle(
            SlideElement element,
            Point2D screenPoint,
            ViewportTransform viewport,
            double targetHandleSizePx) {
        Objects.requireNonNull(element, "element must not be null");
        Objects.requireNonNull(screenPoint, "screenPoint must not be null");
        Objects.requireNonNull(viewport, "viewport must not be null");
        if (!Double.isFinite(targetHandleSizePx) || targetHandleSizePx <= 0.0) {
            throw new IllegalArgumentException(
                    "targetHandleSizePx must be finite and positive: " + targetHandleSizePx);
        }

        double half = targetHandleSizePx / 2.0;
        for (ResizeHandle handle : ResizeHandle.getHandlesFor(element)) {
            Point2D center = handle.getScreenCenter(element, viewport);
            if (Math.abs(screenPoint.getX() - center.getX()) <= half
                    && Math.abs(screenPoint.getY() - center.getY()) <= half) {
                return Optional.of(handle);
            }
        }
        return Optional.empty();
    }

    private static boolean hitTestShapeWorld(ShapeElement shape, double wx, double wy, double worldTolerance) {
        Rectangle2D bounds = shape.getBounds();
        ShapeStyle style = shape.getShapeStyle();
        double strokeHalf = style.isStrokeEnabled() ? style.getStrokeWidth() / 2.0 : 0.0;
        double edgeTolerance = Math.max(worldTolerance, strokeHalf);

        if (shape.getShapeType() == ShapeType.RECTANGLE) {
            double x1 = bounds.getMinX();
            double y1 = bounds.getMinY();
            double x2 = bounds.getMaxX();
            double y2 = bounds.getMaxY();
            if (style.isFillEnabled()) {
                double pad = (bounds.getWidth() == 0.0 || bounds.getHeight() == 0.0) ? edgeTolerance : strokeHalf;
                return wx >= x1 - pad && wx <= x2 + pad && wy >= y1 - pad && wy <= y2 + pad;
            }
            return Line2D.ptSegDist(x1, y1, x2, y1, wx, wy) <= edgeTolerance
                    || Line2D.ptSegDist(x2, y1, x2, y2, wx, wy) <= edgeTolerance
                    || Line2D.ptSegDist(x2, y2, x1, y2, wx, wy) <= edgeTolerance
                    || Line2D.ptSegDist(x1, y2, x1, y1, wx, wy) <= edgeTolerance;
        }

        // CIRCLE or ELLIPSE
        double cx = bounds.getCenterX();
        double cy = bounds.getCenterY();
        double rx = bounds.getWidth() / 2.0;
        double ry = bounds.getHeight() / 2.0;
        if (rx <= 0.0 || ry <= 0.0) {
            return Line2D.ptSegDist(bounds.getMinX(), bounds.getMinY(), bounds.getMaxX(), bounds.getMaxY(), wx, wy)
                    <= edgeTolerance;
        }

        if (style.isFillEnabled()) {
            double outerRx = rx + strokeHalf;
            double outerRy = ry + strokeHalf;
            double norm = normalizedEllipseDistanceSq(wx - cx, wy - cy, outerRx, outerRy);
            return norm <= 1.0;
        }

        double outerRx = rx + edgeTolerance;
        double outerRy = ry + edgeTolerance;
        if (normalizedEllipseDistanceSq(wx - cx, wy - cy, outerRx, outerRy) > 1.0) {
            return false;
        }
        double innerRx = rx - edgeTolerance;
        double innerRy = ry - edgeTolerance;
        if (innerRx <= 0.0 || innerRy <= 0.0) {
            return true;
        }
        return normalizedEllipseDistanceSq(wx - cx, wy - cy, innerRx, innerRy) >= 1.0;
    }

    private static double normalizedEllipseDistanceSq(double dx, double dy, double rx, double ry) {
        double nx = dx / rx;
        double ny = dy / ry;
        return nx * nx + ny * ny;
    }
}
