package com.slideshow.model;

/**
 * Simple Factory for creating {@link SlideElement} instances with consistent default dimensions and styles.
 */
public final class ElementFactory {
    public static final double DEFAULT_TEXT_WIDTH = 260.0;
    public static final double DEFAULT_TEXT_HEIGHT = 72.0;
    public static final double DEFAULT_SHAPE_WIDTH = 160.0;
    public static final double DEFAULT_SHAPE_HEIGHT = 110.0;
    public static final double DEFAULT_CIRCLE_DIAMETER = 120.0;
    public static final double DEFAULT_IMAGE_MAX_WIDTH = 480.0;
    public static final double DEFAULT_IMAGE_MAX_HEIGHT = 320.0;

    private ElementFactory() {
    }

    public static TextElement createText(double x, double y) {
        return createText(x, y, DEFAULT_TEXT_WIDTH, DEFAULT_TEXT_HEIGHT, "", TextStyle.defaultStyle());
    }

    public static TextElement createText(double x, double y, String text) {
        return createText(x, y, DEFAULT_TEXT_WIDTH, DEFAULT_TEXT_HEIGHT, text, TextStyle.defaultStyle());
    }

    public static TextElement createText(double x, double y, double width, double height, String text) {
        return createText(x, y, width, height, text, TextStyle.defaultStyle());
    }

    public static TextElement createText(
            double x, double y, double width, double height, String text, TextStyle style) {
        return new TextElement(x, y, width, height, text, style == null ? TextStyle.defaultStyle() : style);
    }

    public static ShapeElement createRectangle(double x, double y, double width, double height) {
        return createRectangle(x, y, width, height, ShapeStyle.defaultShapeStyle());
    }

    public static ShapeElement createRectangle(double x, double y, double width, double height, ShapeStyle style) {
        return new ShapeElement(
                ShapeType.RECTANGLE, x, y, width, height, style == null ? ShapeStyle.defaultShapeStyle() : style);
    }

    public static ShapeElement createCircle(double x, double y, double diameter) {
        return createCircle(x, y, diameter, ShapeStyle.defaultShapeStyle());
    }

    public static ShapeElement createCircle(double x, double y, double diameter, ShapeStyle style) {
        return new ShapeElement(
                ShapeType.CIRCLE, x, y, diameter, diameter, style == null ? ShapeStyle.defaultShapeStyle() : style);
    }

    public static ShapeElement createEllipse(double x, double y, double width, double height) {
        return createEllipse(x, y, width, height, ShapeStyle.defaultShapeStyle());
    }

    public static ShapeElement createEllipse(double x, double y, double width, double height, ShapeStyle style) {
        return new ShapeElement(
                ShapeType.ELLIPSE, x, y, width, height, style == null ? ShapeStyle.defaultShapeStyle() : style);
    }

    public static ShapeElement createShape(ShapeType type, double x, double y, double width, double height) {
        return createShape(type, x, y, width, height, ShapeStyle.defaultShapeStyle());
    }

    public static ShapeElement createShape(
            ShapeType type, double x, double y, double width, double height, ShapeStyle style) {
        ShapeStyle effectiveStyle = style == null ? ShapeStyle.defaultShapeStyle() : style;
        if (type == ShapeType.CIRCLE) {
            double side = Math.min(width, height);
            return new ShapeElement(ShapeType.CIRCLE, x, y, side, side, effectiveStyle);
        }
        return new ShapeElement(type, x, y, width, height, effectiveStyle);
    }

    public static LineElement createLine(double x1, double y1, double x2, double y2) {
        return createLine(x1, y1, x2, y2, ShapeStyle.defaultLineStyle());
    }

    public static LineElement createLine(double x1, double y1, double x2, double y2, ShapeStyle style) {
        return new LineElement(x1, y1, x2, y2, style == null ? ShapeStyle.defaultLineStyle() : style);
    }

    public static ImageElement createImage(
            String mediaId, double x, double y, int naturalWidth, int naturalHeight) {
        double scale = Math.min(
                1.0,
                Math.min(DEFAULT_IMAGE_MAX_WIDTH / naturalWidth, DEFAULT_IMAGE_MAX_HEIGHT / naturalHeight));
        double width = Math.max(12.0, naturalWidth * scale);
        double height = Math.max(12.0, naturalHeight * scale);
        return new ImageElement(mediaId, x, y, width, height, naturalWidth, naturalHeight);
    }

    public static ImageElement createImage(
            String mediaId,
            double x,
            double y,
            double width,
            double height,
            int naturalWidth,
            int naturalHeight) {
        return new ImageElement(mediaId, x, y, width, height, naturalWidth, naturalHeight);
    }

    /**
     * Creates an {@link ImageElement} centered on the slide and scaled proportionally to fit within 60% of the slide.
     */
    public static ImageElement createImageFitted(
            String mediaId,
            double slideWidth,
            double slideHeight,
            int naturalWidth,
            int naturalHeight) {
        double maxW = slideWidth * 0.6;
        double maxH = slideHeight * 0.6;
        double scale = Math.min(1.0, Math.min(maxW / naturalWidth, maxH / naturalHeight));
        double width = Math.max(12.0, naturalWidth * scale);
        double height = Math.max(12.0, naturalHeight * scale);
        double x = (slideWidth - width) / 2.0;
        double y = (slideHeight - height) / 2.0;
        return new ImageElement(mediaId, x, y, width, height, naturalWidth, naturalHeight);
    }
}
