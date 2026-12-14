package com.slideshow.controller;

import com.slideshow.command.AddElementCommand;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.DragSession;
import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.model.ElementFactory;
import com.slideshow.model.Presentation;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.ShapeType;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.awt.Cursor;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Objects;

/**
 * Interactive creation tool supporting {@code RECTANGLE}, {@code CIRCLE}, {@code ELLIPSE}, and {@code LINE}.
 * Renders a transient {@link DragSession} preview during drag and commits a single {@link AddElementCommand} on release.
 */
public final class DrawShapeTool implements CanvasTool {
    public static final double DEFAULT_LINE_LENGTH = 160.0;

    public enum DrawKind {
        RECTANGLE,
        CIRCLE,
        ELLIPSE,
        LINE
    }

    private final DrawKind drawKind;

    public DrawShapeTool(DrawKind drawKind) {
        this.drawKind = Objects.requireNonNull(drawKind, "drawKind must not be null");
    }

    public static DrawShapeTool forShape(ShapeType shapeType) {
        Objects.requireNonNull(shapeType, "shapeType must not be null");
        return switch (shapeType) {
            case RECTANGLE -> new DrawShapeTool(DrawKind.RECTANGLE);
            case CIRCLE -> new DrawShapeTool(DrawKind.CIRCLE);
            case ELLIPSE -> new DrawShapeTool(DrawKind.ELLIPSE);
        };
    }

    public static DrawShapeTool forLine() {
        return new DrawShapeTool(DrawKind.LINE);
    }

    public DrawKind getDrawKind() {
        return drawKind;
    }

    @Override
    public void mousePressed(CanvasInteractionHost host, CanvasPointerEvent event) {
        Objects.requireNonNull(host, "host must not be null");
        Objects.requireNonNull(event, "event must not be null");
        if (!event.primaryButton()) {
            return;
        }
        Point2D worldPt = host.getViewportTransform().screenToWorld(event.screenPoint());
        DragSession drag = drawKind == DrawKind.LINE
                ? DragSession.forDrawLine(worldPt)
                : DragSession.forDrawShape(toShapeType(drawKind), worldPt);
        host.setDragSession(drag);
        host.setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        host.requestRepaint();
    }

    @Override
    public void mouseDragged(CanvasInteractionHost host, CanvasPointerEvent event) {
        Objects.requireNonNull(host, "host must not be null");
        Objects.requireNonNull(event, "event must not be null");
        DragSession drag = host.getDragSession();
        if (drag == null || drag.isCancelled()) {
            return;
        }
        Point2D worldPt = host.getViewportTransform().screenToWorld(event.screenPoint());
        drag.updateDraw(worldPt, event.shiftDown());
        host.requestRepaint();
    }

    @Override
    public void mouseReleased(CanvasInteractionHost host, CanvasPointerEvent event) {
        Objects.requireNonNull(host, "host must not be null");
        Objects.requireNonNull(event, "event must not be null");
        DragSession drag = host.getDragSession();
        if (drag == null) {
            return;
        }
        host.setDragSession(null);
        if (drag.isCancelled()) {
            host.requestRepaint();
            return;
        }

        SlideElement created = buildElement(host, drag);
        DocumentSession session = host.getSession();
        Presentation presentation = session.getPresentation();
        Slide slide = session.getCurrentSlide();

        session.getCommandManager().execute(new AddElementCommand(presentation, slide, created));
        session.getSelectionModel().selectElement(created);
        host.switchToSelectTool();
        host.requestRepaint();
    }

    @Override
    public void mouseMoved(CanvasInteractionHost host, CanvasPointerEvent event) {
        Objects.requireNonNull(host, "host must not be null");
        host.setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
    }

    @Override
    public void cancel(CanvasInteractionHost host) {
        Objects.requireNonNull(host, "host must not be null");
        DragSession drag = host.getDragSession();
        if (drag != null) {
            drag.cancel();
            host.setDragSession(null);
            host.requestRepaint();
        }
    }

    @Override
    public String getToolName() {
        return switch (drawKind) {
            case RECTANGLE -> "Draw Rectangle";
            case CIRCLE -> "Draw Circle";
            case ELLIPSE -> "Draw Ellipse";
            case LINE -> "Draw Line";
        };
    }

    private SlideElement buildElement(CanvasInteractionHost host, DragSession drag) {
        Point2D start = drag.getStartWorldPoint();
        if (drawKind == DrawKind.LINE) {
            ShapeStyle lineStyle = host.getActiveLineStyle();
            if (drag.hasMoved() && drag.getPreviewLineEndpoints() != null) {
                ResizeCalculator.LineEndpoints ep = drag.getPreviewLineEndpoints();
                return ElementFactory.createLine(ep.x1(), ep.y1(), ep.x2(), ep.y2(), lineStyle);
            }
            return ElementFactory.createLine(
                    start.getX(), start.getY(),
                    start.getX() + DEFAULT_LINE_LENGTH, start.getY(),
                    lineStyle);
        }

        ShapeStyle shapeStyle = host.getActiveShapeStyle();
        ShapeType shapeType = toShapeType(drawKind);
        if (drag.hasMoved() && drag.getPreviewBounds() != null) {
            Rectangle2D rect = drag.getPreviewBounds();
            if (shapeType == ShapeType.CIRCLE) {
                double diameter = Math.max(ResizeCalculator.MIN_SIZE, Math.max(rect.getWidth(), rect.getHeight()));
                return ElementFactory.createCircle(rect.getX(), rect.getY(), diameter, shapeStyle);
            }
            double w = Math.max(ResizeCalculator.MIN_SIZE, rect.getWidth());
            double h = Math.max(ResizeCalculator.MIN_SIZE, rect.getHeight());
            return ElementFactory.createShape(shapeType, rect.getX(), rect.getY(), w, h, shapeStyle);
        }

        if (shapeType == ShapeType.CIRCLE) {
            return ElementFactory.createCircle(
                    start.getX(), start.getY(), ElementFactory.DEFAULT_CIRCLE_DIAMETER, shapeStyle);
        }
        return ElementFactory.createShape(
                shapeType,
                start.getX(),
                start.getY(),
                ElementFactory.DEFAULT_SHAPE_WIDTH,
                ElementFactory.DEFAULT_SHAPE_HEIGHT,
                shapeStyle);
    }

    private static ShapeType toShapeType(DrawKind kind) {
        return switch (kind) {
            case RECTANGLE -> ShapeType.RECTANGLE;
            case CIRCLE -> ShapeType.CIRCLE;
            case ELLIPSE -> ShapeType.ELLIPSE;
            case LINE -> throw new IllegalStateException("LINE is not a ShapeType");
        };
    }
}
