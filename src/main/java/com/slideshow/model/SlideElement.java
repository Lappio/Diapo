package com.slideshow.model;

import java.awt.geom.Rectangle2D;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure domain base class for all visual elements placed on a {@link Slide}.
 * Contains no Swing dependencies and no rendering logic.
 */
public abstract class SlideElement {
    protected final String id;
    protected double x;
    protected double y;
    protected double width;
    protected double height;

    protected SlideElement(String id, double x, double y, double width, double height) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Element id must not be null or blank");
        }
        validateFinite(x, "x");
        validateFinite(y, "y");
        validateNonNegativeFinite(width, "width");
        validateNonNegativeFinite(height, "height");
        this.id = id;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    protected static String generateId() {
        return UUID.randomUUID().toString();
    }

    protected static void validateFinite(double value, String name) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite: " + value);
        }
    }

    protected static void validateNonNegativeFinite(double value, String name) {
        if (!Double.isFinite(value) || value < 0.0) {
            throw new IllegalArgumentException(name + " must be finite and >= 0: " + value);
        }
    }

    public String getId() {
        return id;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getWidth() {
        return width;
    }

    public double getHeight() {
        return height;
    }

    public Rectangle2D getBounds() {
        return new Rectangle2D.Double(x, y, width, height);
    }

    public void translate(double dx, double dy) {
        validateFinite(dx, "dx");
        validateFinite(dy, "dy");
        this.x += dx;
        this.y += dy;
    }

    public void setBounds(double x, double y, double width, double height) {
        validateFinite(x, "x");
        validateFinite(y, "y");
        validateNonNegativeFinite(width, "width");
        validateNonNegativeFinite(height, "height");
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public void setBounds(Rectangle2D bounds) {
        Objects.requireNonNull(bounds, "bounds must not be null");
        setBounds(bounds.getX(), bounds.getY(), bounds.getWidth(), bounds.getHeight());
    }

    /**
     * Creates a deep copy preserving the exact element {@link #id}, used for command snapshots and background saving.
     */
    public abstract SlideElement snapshotCopy();

    /**
     * Creates a deep copy with a newly generated unique {@link #id}, used for copy/paste and slide duplication.
     */
    public abstract SlideElement duplicateWithNewId();
}
