package com.slideshow.controller;

/**
 * State pattern interface representing the active interactive mouse tool on the slide canvas.
 */
public interface CanvasTool {

    default void mousePressed(CanvasInteractionHost host, CanvasPointerEvent event) {
    }

    default void mouseDragged(CanvasInteractionHost host, CanvasPointerEvent event) {
    }

    default void mouseReleased(CanvasInteractionHost host, CanvasPointerEvent event) {
    }

    default void mouseMoved(CanvasInteractionHost host, CanvasPointerEvent event) {
    }

    default void mouseClicked(CanvasInteractionHost host, CanvasPointerEvent event) {
    }

    void cancel(CanvasInteractionHost host);

    String getToolName();
}
