package com.slideshow.geometry;

import com.slideshow.model.ImageElement;
import com.slideshow.model.LineElement;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeType;
import com.slideshow.model.SlideElement;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Objects;

/**
 * Pure geometry calculator for 8-handle box resizing (with reverse-drag flipping, minimum size
 * clamping, circle square constraint, and image aspect-ratio locking) and 2-endpoint line resizing.
 */
public final class ResizeCalculator {
    public static final double MIN_SIZE = 12.0;

    public record LineEndpoints(double x1, double y1, double x2, double y2) {
    }

    private ResizeCalculator() {
    }

    /**
     * Calculates resized bounds for a non-line {@link SlideElement}, automatically enforcing:
     * <ul>
     *   <li>1:1 square constraint for {@link ShapeType#CIRCLE}</li>
     *   <li>natural aspect ratio lock for {@link ImageElement} when {@code keepAspect} is {@code true}</li>
     *   <li>current aspect ratio lock for other elements when {@code keepAspect} is {@code true}</li>
     * </ul>
     */
    public static Rectangle2D calculateElementResize(
            SlideElement element,
            ResizeHandle handle,
            Point2D targetWorldPoint,
            boolean keepAspect) {
        Objects.requireNonNull(element, "element must not be null");
        if (element instanceof LineElement) {
            throw new IllegalArgumentException("Use calculateLineResize for LineElement");
        }
        Rectangle2D bounds = element.getBounds();
        boolean lockAspect = keepAspect;
        double aspectRatio = bounds.getHeight() > 0.0 ? bounds.getWidth() / bounds.getHeight() : 1.0;
        if (element instanceof ShapeElement shape && shape.getShapeType() == ShapeType.CIRCLE) {
            lockAspect = true;
            aspectRatio = 1.0;
        } else if (element instanceof ImageElement image && keepAspect) {
            lockAspect = true;
            aspectRatio = image.getNaturalAspectRatio();
        }
        return calculateBoxResize(bounds, handle, targetWorldPoint, lockAspect, aspectRatio, MIN_SIZE);
    }

    public static Rectangle2D calculateBoxResize(
            Rectangle2D originalBounds,
            ResizeHandle handle,
            Point2D targetWorldPoint,
            boolean keepAspect,
            double aspectRatio) {
        return calculateBoxResize(originalBounds, handle, targetWorldPoint, keepAspect, aspectRatio, MIN_SIZE);
    }

    public static Rectangle2D calculateBoxResize(
            Rectangle2D originalBounds,
            ResizeHandle handle,
            Point2D targetWorldPoint,
            boolean keepAspect,
            double aspectRatio,
            double minSize) {
        Objects.requireNonNull(originalBounds, "originalBounds must not be null");
        Objects.requireNonNull(handle, "handle must not be null");
        Objects.requireNonNull(targetWorldPoint, "targetWorldPoint must not be null");
        if (!handle.isBoxHandle()) {
            throw new IllegalArgumentException("Box resize requires a box handle, got: " + handle);
        }
        if (!Double.isFinite(minSize) || minSize <= 0.0) {
            throw new IllegalArgumentException("minSize must be finite and positive: " + minSize);
        }
        if (keepAspect && (!Double.isFinite(aspectRatio) || aspectRatio <= 0.0)) {
            throw new IllegalArgumentException("aspectRatio must be finite and positive: " + aspectRatio);
        }

        double tx = targetWorldPoint.getX();
        double ty = targetWorldPoint.getY();
        if (!Double.isFinite(tx) || !Double.isFinite(ty)) {
            throw new IllegalArgumentException("targetWorldPoint must be finite");
        }

        if (keepAspect) {
            return calculateAspectLockedResize(originalBounds, handle, tx, ty, aspectRatio, minSize);
        }
        return calculateFreeResize(originalBounds, handle, tx, ty, minSize);
    }

    public static LineEndpoints calculateLineResize(
            LineElement line,
            ResizeHandle handle,
            Point2D targetWorldPoint) {
        Objects.requireNonNull(line, "line must not be null");
        return calculateLineResize(line.getX1(), line.getY1(), line.getX2(), line.getY2(), handle, targetWorldPoint);
    }

    public static LineEndpoints calculateLineResize(
            double x1,
            double y1,
            double x2,
            double y2,
            ResizeHandle handle,
            Point2D targetWorldPoint) {
        Objects.requireNonNull(handle, "handle must not be null");
        Objects.requireNonNull(targetWorldPoint, "targetWorldPoint must not be null");
        if (!handle.isLineHandle()) {
            throw new IllegalArgumentException("Line resize requires LINE_START or LINE_END, got: " + handle);
        }
        double tx = targetWorldPoint.getX();
        double ty = targetWorldPoint.getY();
        if (!Double.isFinite(tx) || !Double.isFinite(ty)) {
            throw new IllegalArgumentException("targetWorldPoint must be finite");
        }
        return handle == ResizeHandle.LINE_START
                ? new LineEndpoints(tx, ty, x2, y2)
                : new LineEndpoints(x1, y1, tx, ty);
    }

    /**
     * Computes a normalized bounding box from a drag start point to a current drag point,
     * supporting dragging in any quadrant and optional 1:1 square constraint (e.g. for circles).
     */
    public static Rectangle2D calculateBoxFromDrag(
            Point2D startWorld,
            Point2D currentWorld,
            boolean squareConstraint) {
        Objects.requireNonNull(startWorld, "startWorld must not be null");
        Objects.requireNonNull(currentWorld, "currentWorld must not be null");
        double sx = startWorld.getX();
        double sy = startWorld.getY();
        double cx = currentWorld.getX();
        double cy = currentWorld.getY();
        double dx = cx - sx;
        double dy = cy - sy;
        if (squareConstraint) {
            double side = Math.max(Math.abs(dx), Math.abs(dy));
            double x = dx >= 0.0 ? sx : sx - side;
            double y = dy >= 0.0 ? sy : sy - side;
            return new Rectangle2D.Double(x, y, side, side);
        }
        double x = Math.min(sx, cx);
        double y = Math.min(sy, cy);
        return new Rectangle2D.Double(x, y, Math.abs(dx), Math.abs(dy));
    }

    private static Rectangle2D calculateFreeResize(
            Rectangle2D orig,
            ResizeHandle handle,
            double tx,
            double ty,
            double minSize) {
        double left = orig.getMinX();
        double right = orig.getMaxX();
        double top = orig.getMinY();
        double bottom = orig.getMaxY();

        double newLeft = left;
        double newRight = right;
        double newTop = top;
        double newBottom = bottom;

        boolean movesLeft = handle == ResizeHandle.NW || handle == ResizeHandle.W || handle == ResizeHandle.SW;
        boolean movesRight = handle == ResizeHandle.NE || handle == ResizeHandle.E || handle == ResizeHandle.SE;
        boolean movesTop = handle == ResizeHandle.NW || handle == ResizeHandle.N || handle == ResizeHandle.NE;
        boolean movesBottom = handle == ResizeHandle.SW || handle == ResizeHandle.S || handle == ResizeHandle.SE;

        if (movesLeft) {
            double[] range = resolveAxis(right, tx, -1, minSize);
            newLeft = range[0];
            newRight = range[1];
        } else if (movesRight) {
            double[] range = resolveAxis(left, tx, 1, minSize);
            newLeft = range[0];
            newRight = range[1];
        }

        if (movesTop) {
            double[] range = resolveAxis(bottom, ty, -1, minSize);
            newTop = range[0];
            newBottom = range[1];
        } else if (movesBottom) {
            double[] range = resolveAxis(top, ty, 1, minSize);
            newTop = range[0];
            newBottom = range[1];
        }

        return new Rectangle2D.Double(newLeft, newTop, newRight - newLeft, newBottom - newTop);
    }

    private static Rectangle2D calculateAspectLockedResize(
            Rectangle2D orig,
            ResizeHandle handle,
            double tx,
            double ty,
            double aspectRatio,
            double minSize) {
        double left = orig.getMinX();
        double right = orig.getMaxX();
        double top = orig.getMinY();
        double bottom = orig.getMaxY();
        double centerX = orig.getCenterX();
        double centerY = orig.getCenterY();

        // Guarantee both width >= minSize and height >= minSize while preserving width/height == aspectRatio.
        double minWidth = Math.max(minSize, minSize * aspectRatio);
        double minHeight = minWidth / aspectRatio;

        if (handle.isCorner()) {
            double anchorX = (handle == ResizeHandle.NW || handle == ResizeHandle.SW) ? right : left;
            double anchorY = (handle == ResizeHandle.NW || handle == ResizeHandle.NE) ? bottom : top;
            int defaultDirX = (handle == ResizeHandle.NW || handle == ResizeHandle.SW) ? -1 : 1;
            int defaultDirY = (handle == ResizeHandle.NW || handle == ResizeHandle.NE) ? -1 : 1;

            double dx = tx - anchorX;
            double dy = ty - anchorY;
            int dirX = dx == 0.0 ? defaultDirX : (dx > 0.0 ? 1 : -1);
            int dirY = dy == 0.0 ? defaultDirY : (dy > 0.0 ? 1 : -1);

            double widthFromX = Math.abs(dx);
            double widthFromY = Math.abs(dy) * aspectRatio;
            double width = Math.max(minWidth, Math.max(widthFromX, widthFromY));
            double height = width / aspectRatio;

            double newX = dirX > 0 ? anchorX : anchorX - width;
            double newY = dirY > 0 ? anchorY : anchorY - height;
            return new Rectangle2D.Double(newX, newY, width, height);
        }

        if (handle == ResizeHandle.E || handle == ResizeHandle.W) {
            double anchorX = handle == ResizeHandle.W ? right : left;
            int defaultDirX = handle == ResizeHandle.W ? -1 : 1;
            double dx = tx - anchorX;
            int dirX = dx == 0.0 ? defaultDirX : (dx > 0.0 ? 1 : -1);
            double width = Math.max(minWidth, Math.abs(dx));
            double height = width / aspectRatio;
            double newX = dirX > 0 ? anchorX : anchorX - width;
            double newY = centerY - height / 2.0;
            return new Rectangle2D.Double(newX, newY, width, height);
        }

        // N or S
        double anchorY = handle == ResizeHandle.N ? bottom : top;
        int defaultDirY = handle == ResizeHandle.N ? -1 : 1;
        double dy = ty - anchorY;
        int dirY = dy == 0.0 ? defaultDirY : (dy > 0.0 ? 1 : -1);
        double height = Math.max(minHeight, Math.abs(dy));
        double width = height * aspectRatio;
        double newX = centerX - width / 2.0;
        double newY = dirY > 0 ? anchorY : anchorY - height;
        return new Rectangle2D.Double(newX, newY, width, height);
    }

    private static double[] resolveAxis(double anchor, double target, int defaultDir, double minSize) {
        double delta = target - anchor;
        int dir = delta == 0.0 ? defaultDir : (delta > 0.0 ? 1 : -1);
        double extent = Math.max(minSize, Math.abs(delta));
        return dir > 0
                ? new double[] { anchor, anchor + extent }
                : new double[] { anchor - extent, anchor };
    }
}
