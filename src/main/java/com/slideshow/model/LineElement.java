package com.slideshow.model;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Objects;

/**
 * Independent straight-line element whose single source of truth is its endpoints {@code (x1, y1)} and {@code (x2, y2)}.
 * Bounding box coordinates are always derived from these endpoints.
 */
public final class LineElement extends SlideElement {
    private double x1;
    private double y1;
    private double x2;
    private double y2;
    private ShapeStyle shapeStyle;

    public LineElement(double x1, double y1, double x2, double y2, ShapeStyle shapeStyle) {
        this(generateId(), x1, y1, x2, y2, shapeStyle);
    }

    public LineElement(String id, double x1, double y1, double x2, double y2, ShapeStyle shapeStyle) {
        super(
                id,
                Math.min(x1, x2),
                Math.min(y1, y2),
                Math.abs(x2 - x1),
                Math.abs(y2 - y1));
        validateFinite(x1, "x1");
        validateFinite(y1, "y1");
        validateFinite(x2, "x2");
        validateFinite(y2, "y2");
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        this.shapeStyle = shapeStyle == null ? ShapeStyle.defaultLineStyle() : shapeStyle;
    }

    private void syncBoundsFromEndpoints() {
        this.x = Math.min(x1, x2);
        this.y = Math.min(y1, y2);
        this.width = Math.abs(x2 - x1);
        this.height = Math.abs(y2 - y1);
    }

    public double getX1() {
        return x1;
    }

    public double getY1() {
        return y1;
    }

    public double getX2() {
        return x2;
    }

    public double getY2() {
        return y2;
    }

    public Point2D getStartPoint() {
        return new Point2D.Double(x1, y1);
    }

    public Point2D getEndPoint() {
        return new Point2D.Double(x2, y2);
    }

    public double getLength() {
        return Math.hypot(x2 - x1, y2 - y1);
    }

    public void setEndpoints(double x1, double y1, double x2, double y2) {
        validateFinite(x1, "x1");
        validateFinite(y1, "y1");
        validateFinite(x2, "x2");
        validateFinite(y2, "y2");
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        syncBoundsFromEndpoints();
    }

    public void setStartPoint(double x1, double y1) {
        setEndpoints(x1, y1, this.x2, this.y2);
    }

    public void setEndPoint(double x2, double y2) {
        setEndpoints(this.x1, this.y1, x2, y2);
    }

    public ShapeStyle getShapeStyle() {
        return shapeStyle;
    }

    public void setShapeStyle(ShapeStyle shapeStyle) {
        this.shapeStyle = Objects.requireNonNull(shapeStyle, "shapeStyle must not be null");
    }

    public double getStrokeWidth() {
        return shapeStyle.getStrokeWidth();
    }

    @Override
    public Rectangle2D getBounds() {
        return new Rectangle2D.Double(
                Math.min(x1, x2),
                Math.min(y1, y2),
                Math.abs(x2 - x1),
                Math.abs(y2 - y1));
    }

    @Override
    public void translate(double dx, double dy) {
        validateFinite(dx, "dx");
        validateFinite(dy, "dy");
        this.x1 += dx;
        this.y1 += dy;
        this.x2 += dx;
        this.y2 += dy;
        syncBoundsFromEndpoints();
    }

    @Override
    public void setBounds(double x, double y, double width, double height) {
        validateFinite(x, "x");
        validateFinite(y, "y");
        validateNonNegativeFinite(width, "width");
        validateNonNegativeFinite(height, "height");
        boolean xAscending = x2 >= x1;
        boolean yAscending = y2 >= y1;
        double newX1 = xAscending ? x : x + width;
        double newX2 = xAscending ? x + width : x;
        double newY1 = yAscending ? y : y + height;
        double newY2 = yAscending ? y + height : y;
        setEndpoints(newX1, newY1, newX2, newY2);
    }

    @Override
    public LineElement snapshotCopy() {
        return new LineElement(id, x1, y1, x2, y2, shapeStyle.copy());
    }

    @Override
    public LineElement duplicateWithNewId() {
        return new LineElement(generateId(), x1, y1, x2, y2, shapeStyle.copy());
    }
}
