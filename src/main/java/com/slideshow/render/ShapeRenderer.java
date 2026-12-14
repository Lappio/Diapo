package com.slideshow.render;

import com.slideshow.model.LineElement;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.StrokeStyle;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.Objects;

/**
 * Renders {@link ShapeElement} (rectangle, circle, ellipse) and {@link LineElement}
 * in logical slide coordinates with support for fill, stroke, stroke width, and 4 dash styles.
 */
public final class ShapeRenderer {

    public void renderShape(Graphics2D g2, ShapeElement element) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(element, "element must not be null");

        ShapeStyle style = element.getShapeStyle();
        Shape geometry = buildGeometry(element);

        Graphics2D g = (Graphics2D) g2.create();
        try {
            if (style.isFillEnabled() && hasVisibleAlpha(style.getFillColor())) {
                g.setColor(style.getFillColor());
                g.fill(geometry);
            }
            if (style.isStrokeEnabled() && hasVisibleAlpha(style.getStrokeColor())) {
                g.setColor(style.getStrokeColor());
                g.setStroke(createStroke(style.getStrokeWidth(), style.getStrokeStyle()));
                g.draw(geometry);
            }
        } finally {
            g.dispose();
        }
    }

    public void renderLine(Graphics2D g2, LineElement line) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(line, "line must not be null");

        ShapeStyle style = line.getShapeStyle();
        if (!style.isStrokeEnabled() || !hasVisibleAlpha(style.getStrokeColor())) {
            return;
        }

        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.setColor(style.getStrokeColor());
            g.setStroke(createStroke(style.getStrokeWidth(), style.getStrokeStyle()));
            g.draw(new Line2D.Double(line.getX1(), line.getY1(), line.getX2(), line.getY2()));
        } finally {
            g.dispose();
        }
    }

    public static Shape buildGeometry(ShapeElement element) {
        double x = element.getX();
        double y = element.getY();
        double width = element.getWidth();
        double height = element.getHeight();
        return switch (element.getShapeType()) {
            case RECTANGLE -> new Rectangle2D.Double(x, y, width, height);
            case CIRCLE, ELLIPSE -> new Ellipse2D.Double(x, y, width, height);
        };
    }

    public static BasicStroke createStroke(double strokeWidth, StrokeStyle strokeStyle) {
        Objects.requireNonNull(strokeStyle, "strokeStyle must not be null");
        float width = (float) Math.max(0.5, strokeWidth);
        return switch (strokeStyle) {
            case SOLID -> new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER);
            case DASHED -> new BasicStroke(
                    width,
                    BasicStroke.CAP_BUTT,
                    BasicStroke.JOIN_MITER,
                    10.0f,
                    new float[] { Math.max(4.0f, width * 4.0f), Math.max(2.5f, width * 2.5f) },
                    0.0f);
            case DOTTED -> new BasicStroke(
                    width,
                    BasicStroke.CAP_BUTT,
                    BasicStroke.JOIN_ROUND,
                    10.0f,
                    new float[] { Math.max(1.5f, width), Math.max(2.0f, width * 2.0f) },
                    0.0f);
            case DASH_DOT -> new BasicStroke(
                    width,
                    BasicStroke.CAP_BUTT,
                    BasicStroke.JOIN_MITER,
                    10.0f,
                    new float[] {
                        Math.max(5.0f, width * 4.5f),
                        Math.max(2.0f, width * 2.0f),
                        Math.max(1.5f, width * 1.2f),
                        Math.max(2.0f, width * 2.0f)
                    },
                    0.0f);
        };
    }

    private static boolean hasVisibleAlpha(Color color) {
        return color != null && color.getAlpha() > 0;
    }
}
