package com.slideshow.editor;

import com.slideshow.geometry.Alignment;
import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.geometry.ResizeHandle;
import com.slideshow.model.LineElement;
import com.slideshow.model.ShapeType;
import com.slideshow.model.SlideElement;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Objects;

/**
 * Transient interaction preview state during pointer drags (move, 8-handle resize,
 * line-endpoint resize, or interactive shape/line/text creation).
 *
 * <p>Updating a {@code DragSession} never mutates the formal {@link com.slideshow.model.Slide}
 * model; changes are only committed as a single atomic {@link com.slideshow.command.Command}
 * on release, or discarded with zero side effects on {@link #cancel()}.
 */
public final class DragSession {
    private static final double EPS = 1e-6;
    private static final double DRAW_DRAG_THRESHOLD = 3.0;

    public enum Mode {
        MARQUEE,
        MOVE,
        RESIZE_BOX,
        RESIZE_LINE,
        DRAW_SHAPE,
        DRAW_LINE,
        DRAW_TEXT
    }

    private final Mode mode;
    private final String targetElementId;
    private final SlideElement originalSnapshot;
    private final ResizeHandle activeHandle;
    private final ShapeType drawShapeType;
    private final Point2D startWorldPoint;

    private Point2D currentWorldPoint;
    private Rectangle2D previewBounds;
    private ResizeCalculator.LineEndpoints previewLineEndpoints;
    private Alignment.Snap snap;
    private boolean additive;
    private boolean moved;
    private boolean cancelled;

    private DragSession(
            Mode mode,
            String targetElementId,
            SlideElement originalSnapshot,
            ResizeHandle activeHandle,
            ShapeType drawShapeType,
            Point2D startWorldPoint,
            Rectangle2D initialPreviewBounds,
            ResizeCalculator.LineEndpoints initialLineEndpoints) {
        this.mode = Objects.requireNonNull(mode, "mode must not be null");
        this.targetElementId = targetElementId;
        this.originalSnapshot = originalSnapshot;
        this.activeHandle = activeHandle;
        this.drawShapeType = drawShapeType;
        this.startWorldPoint = copyPoint(Objects.requireNonNull(startWorldPoint, "startWorldPoint must not be null"));
        this.currentWorldPoint = copyPoint(this.startWorldPoint);
        this.previewBounds = initialPreviewBounds == null ? null : copyRect(initialPreviewBounds);
        this.previewLineEndpoints = initialLineEndpoints;
        this.moved = false;
        this.cancelled = false;
    }

    public static DragSession marquee(Point2D start, boolean additive) {
        DragSession drag = new DragSession(Mode.MARQUEE, null, null, null, null, start, null, null);
        drag.additive = additive;
        return drag;
    }

    public boolean isAdditive() {
        return additive;
    }

    public Alignment.Snap getSnap() {
        return snap;
    }

    public void updateMove(Point2D point, Alignment.Snap snap) {
        this.snap = snap;
        updateMove(snap == null ? point : new Point2D.Double(point.getX() + snap.dx(), point.getY() + snap.dy()));
    }

    public static DragSession forMove(SlideElement element, Point2D startWorldPoint) {
        Objects.requireNonNull(element, "element must not be null");
        SlideElement snapshot = element.snapshotCopy();
        ResizeCalculator.LineEndpoints endpoints = snapshot instanceof LineElement line
                ? new ResizeCalculator.LineEndpoints(line.getX1(), line.getY1(), line.getX2(), line.getY2())
                : null;
        return new DragSession(
                Mode.MOVE,
                element.getId(),
                snapshot,
                null,
                null,
                startWorldPoint,
                snapshot.getBounds(),
                endpoints);
    }

    public static DragSession forBoxResize(SlideElement element, ResizeHandle handle, Point2D startWorldPoint) {
        Objects.requireNonNull(element, "element must not be null");
        Objects.requireNonNull(handle, "handle must not be null");
        if (element instanceof LineElement || !handle.isBoxHandle()) {
            throw new IllegalArgumentException("forBoxResize requires a non-line element and a box handle");
        }
        SlideElement snapshot = element.snapshotCopy();
        return new DragSession(
                Mode.RESIZE_BOX,
                element.getId(),
                snapshot,
                handle,
                null,
                startWorldPoint,
                snapshot.getBounds(),
                null);
    }

    public static DragSession forLineResize(LineElement line, ResizeHandle handle, Point2D startWorldPoint) {
        Objects.requireNonNull(line, "line must not be null");
        Objects.requireNonNull(handle, "handle must not be null");
        if (!handle.isLineHandle()) {
            throw new IllegalArgumentException("forLineResize requires LINE_START or LINE_END");
        }
        LineElement snapshot = line.snapshotCopy();
        ResizeCalculator.LineEndpoints endpoints = new ResizeCalculator.LineEndpoints(
                snapshot.getX1(), snapshot.getY1(), snapshot.getX2(), snapshot.getY2());
        return new DragSession(
                Mode.RESIZE_LINE,
                line.getId(),
                snapshot,
                handle,
                null,
                startWorldPoint,
                snapshot.getBounds(),
                endpoints);
    }

    public static DragSession forDrawShape(ShapeType shapeType, Point2D startWorldPoint) {
        Objects.requireNonNull(shapeType, "shapeType must not be null");
        Rectangle2D initial = new Rectangle2D.Double(startWorldPoint.getX(), startWorldPoint.getY(), 0.0, 0.0);
        return new DragSession(
                Mode.DRAW_SHAPE,
                null,
                null,
                null,
                shapeType,
                startWorldPoint,
                initial,
                null);
    }

    public static DragSession forDrawLine(Point2D startWorldPoint) {
        ResizeCalculator.LineEndpoints initial = new ResizeCalculator.LineEndpoints(
                startWorldPoint.getX(), startWorldPoint.getY(),
                startWorldPoint.getX(), startWorldPoint.getY());
        Rectangle2D initialBounds = new Rectangle2D.Double(
                startWorldPoint.getX(), startWorldPoint.getY(), 0.0, 0.0);
        return new DragSession(
                Mode.DRAW_LINE,
                null,
                null,
                null,
                null,
                startWorldPoint,
                initialBounds,
                initial);
    }

    public static DragSession forDrawText(Point2D startWorldPoint) {
        Rectangle2D initial = new Rectangle2D.Double(startWorldPoint.getX(), startWorldPoint.getY(), 0.0, 0.0);
        return new DragSession(
                Mode.DRAW_TEXT,
                null,
                null,
                null,
                null,
                startWorldPoint,
                initial,
                null);
    }

    public void updateMove(Point2D worldPoint) {
        if (cancelled) {
            return;
        }
        if (mode != Mode.MOVE) {
            throw new IllegalStateException("Expected MOVE mode, got " + mode);
        }
        Objects.requireNonNull(worldPoint, "worldPoint must not be null");
        this.currentWorldPoint = copyPoint(worldPoint);
        double dx = currentWorldPoint.getX() - startWorldPoint.getX();
        double dy = currentWorldPoint.getY() - startWorldPoint.getY();
        if (originalSnapshot instanceof LineElement line) {
            double x1 = line.getX1() + dx;
            double y1 = line.getY1() + dy;
            double x2 = line.getX2() + dx;
            double y2 = line.getY2() + dy;
            this.previewLineEndpoints = new ResizeCalculator.LineEndpoints(x1, y1, x2, y2);
            this.previewBounds = boundsFromEndpoints(previewLineEndpoints);
        } else {
            Rectangle2D orig = originalSnapshot.getBounds();
            this.previewBounds = new Rectangle2D.Double(
                    orig.getX() + dx, orig.getY() + dy, orig.getWidth(), orig.getHeight());
        }
        this.moved = Math.hypot(dx, dy) > EPS;
    }

    public void updateBoxResize(Point2D worldPoint, boolean keepAspect) {
        if (cancelled) {
            return;
        }
        if (mode != Mode.RESIZE_BOX) {
            throw new IllegalStateException("Expected RESIZE_BOX mode, got " + mode);
        }
        Objects.requireNonNull(worldPoint, "worldPoint must not be null");
        this.currentWorldPoint = copyPoint(worldPoint);
        this.previewBounds = ResizeCalculator.calculateElementResize(
                originalSnapshot, activeHandle, currentWorldPoint, keepAspect);
        this.moved = !rectsNearlyEqual(originalSnapshot.getBounds(), this.previewBounds);
    }

    public void updateLineResize(Point2D worldPoint) {
        if (cancelled) {
            return;
        }
        if (mode != Mode.RESIZE_LINE) {
            throw new IllegalStateException("Expected RESIZE_LINE mode, got " + mode);
        }
        Objects.requireNonNull(worldPoint, "worldPoint must not be null");
        this.currentWorldPoint = copyPoint(worldPoint);
        LineElement line = (LineElement) originalSnapshot;
        this.previewLineEndpoints = ResizeCalculator.calculateLineResize(line, activeHandle, currentWorldPoint);
        this.previewBounds = boundsFromEndpoints(this.previewLineEndpoints);
        this.moved = Math.abs(line.getX1() - previewLineEndpoints.x1()) > EPS
                || Math.abs(line.getY1() - previewLineEndpoints.y1()) > EPS
                || Math.abs(line.getX2() - previewLineEndpoints.x2()) > EPS
                || Math.abs(line.getY2() - previewLineEndpoints.y2()) > EPS;
    }

    public void updateDraw(Point2D worldPoint, boolean squareConstraint) {
        if (cancelled) {
            return;
        }
        if (mode != Mode.DRAW_SHAPE && mode != Mode.DRAW_LINE
                && mode != Mode.DRAW_TEXT && mode != Mode.MARQUEE) {
            throw new IllegalStateException("Expected DRAW_* mode, got " + mode);
        }
        Objects.requireNonNull(worldPoint, "worldPoint must not be null");
        this.currentWorldPoint = copyPoint(worldPoint);
        if (mode == Mode.DRAW_LINE) {
            this.previewLineEndpoints = new ResizeCalculator.LineEndpoints(
                    startWorldPoint.getX(), startWorldPoint.getY(),
                    currentWorldPoint.getX(), currentWorldPoint.getY());
            this.previewBounds = boundsFromEndpoints(this.previewLineEndpoints);
        } else {
            boolean forceSquare = mode == Mode.DRAW_SHAPE && (squareConstraint || drawShapeType == ShapeType.CIRCLE);
            this.previewBounds = ResizeCalculator.calculateBoxFromDrag(
                    startWorldPoint, currentWorldPoint, forceSquare);
        }
        this.moved = mode == Mode.MARQUEE || startWorldPoint.distance(currentWorldPoint) >= DRAW_DRAG_THRESHOLD;
    }

    public void cancel() {
        this.cancelled = true;
    }

    public Mode getMode() {
        return mode;
    }

    public String getTargetElementId() {
        return targetElementId;
    }

    public SlideElement getOriginalSnapshot() {
        return originalSnapshot;
    }

    public ResizeHandle getActiveHandle() {
        return activeHandle;
    }

    public ShapeType getDrawShapeType() {
        return drawShapeType;
    }

    public Point2D getStartWorldPoint() {
        return copyPoint(startWorldPoint);
    }

    public Point2D getCurrentWorldPoint() {
        return copyPoint(currentWorldPoint);
    }

    public double getDeltaX() {
        return currentWorldPoint.getX() - startWorldPoint.getX();
    }

    public double getDeltaY() {
        return currentWorldPoint.getY() - startWorldPoint.getY();
    }

    public Rectangle2D getPreviewBounds() {
        return previewBounds == null ? null : copyRect(previewBounds);
    }

    public ResizeCalculator.LineEndpoints getPreviewLineEndpoints() {
        return previewLineEndpoints;
    }

    public boolean hasMoved() {
        return moved;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    private static Point2D copyPoint(Point2D p) {
        return new Point2D.Double(p.getX(), p.getY());
    }

    private static Rectangle2D copyRect(Rectangle2D r) {
        return new Rectangle2D.Double(r.getX(), r.getY(), r.getWidth(), r.getHeight());
    }

    private static Rectangle2D boundsFromEndpoints(ResizeCalculator.LineEndpoints ep) {
        return new Rectangle2D.Double(
                Math.min(ep.x1(), ep.x2()),
                Math.min(ep.y1(), ep.y2()),
                Math.abs(ep.x2() - ep.x1()),
                Math.abs(ep.y2() - ep.y1()));
    }

    private static boolean rectsNearlyEqual(Rectangle2D a, Rectangle2D b) {
        return Math.abs(a.getX() - b.getX()) <= EPS
                && Math.abs(a.getY() - b.getY()) <= EPS
                && Math.abs(a.getWidth() - b.getWidth()) <= EPS
                && Math.abs(a.getHeight() - b.getHeight()) <= EPS;
    }
}
