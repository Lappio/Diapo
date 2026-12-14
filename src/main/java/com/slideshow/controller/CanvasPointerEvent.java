package com.slideshow.controller;

import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.util.Objects;

/**
 * View-agnostic pointer event passed into {@link CanvasTool} implementations,
 * enabling Swing panels and headless unit tests to drive the exact same tool logic.
 */
public record CanvasPointerEvent(
        Point2D screenPoint,
        int clickCount,
        boolean shiftDown,
        boolean primaryButton,
        boolean altDown) {

    public CanvasPointerEvent(Point2D screenPoint, int clickCount, boolean shiftDown, boolean primaryButton) {
        this(screenPoint, clickCount, shiftDown, primaryButton, false);
    }

    public CanvasPointerEvent {
        Objects.requireNonNull(screenPoint, "screenPoint must not be null");
        screenPoint = new Point2D.Double(screenPoint.getX(), screenPoint.getY());
    }

    public static CanvasPointerEvent of(double screenX, double screenY) {
        return new CanvasPointerEvent(new Point2D.Double(screenX, screenY), 1, false, true);
    }

    public static CanvasPointerEvent of(double screenX, double screenY, boolean shiftDown) {
        return new CanvasPointerEvent(new Point2D.Double(screenX, screenY), 1, shiftDown, true);
    }

    public static CanvasPointerEvent doubleClick(double screenX, double screenY) {
        return new CanvasPointerEvent(new Point2D.Double(screenX, screenY), 2, false, true);
    }

    public static CanvasPointerEvent fromMouseEvent(MouseEvent e) {
        Objects.requireNonNull(e, "MouseEvent must not be null");
        boolean primary = e.getButton() == MouseEvent.BUTTON1
                || (e.getModifiersEx() & MouseEvent.BUTTON1_DOWN_MASK) != 0;
        return new CanvasPointerEvent(
                new Point2D.Double(e.getX(), e.getY()),
                e.getClickCount(),
                e.isShiftDown(),
                primary, e.isAltDown());
    }
}
