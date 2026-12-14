package com.slideshow.model;

import java.util.Objects;

/**
 * Closed geometric shape element (rectangle, circle, or ellipse).
 */
public final class ShapeElement extends SlideElement {
    private ShapeType shapeType;
    private ShapeStyle shapeStyle;

    public ShapeElement(
            ShapeType shapeType,
            double x,
            double y,
            double width,
            double height,
            ShapeStyle shapeStyle) {
        this(generateId(), shapeType, x, y, width, height, shapeStyle);
    }

    public ShapeElement(
            String id,
            ShapeType shapeType,
            double x,
            double y,
            double width,
            double height,
            ShapeStyle shapeStyle) {
        super(id, x, y, width, height);
        this.shapeType = Objects.requireNonNull(shapeType, "shapeType must not be null");
        this.shapeStyle = shapeStyle == null ? ShapeStyle.defaultShapeStyle() : shapeStyle;
    }

    public ShapeType getShapeType() {
        return shapeType;
    }

    public void setShapeType(ShapeType shapeType) {
        this.shapeType = Objects.requireNonNull(shapeType, "shapeType must not be null");
    }

    public ShapeStyle getShapeStyle() {
        return shapeStyle;
    }

    public void setShapeStyle(ShapeStyle shapeStyle) {
        this.shapeStyle = Objects.requireNonNull(shapeStyle, "shapeStyle must not be null");
    }

    @Override
    public ShapeElement snapshotCopy() {
        return new ShapeElement(id, shapeType, x, y, width, height, shapeStyle.copy());
    }

    @Override
    public ShapeElement duplicateWithNewId() {
        return new ShapeElement(generateId(), shapeType, x, y, width, height, shapeStyle.copy());
    }
}
