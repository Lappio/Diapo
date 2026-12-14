package com.slideshow.controller;

import com.slideshow.command.AddElementCommand;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.DragSession;
import com.slideshow.model.ElementFactory;
import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import java.awt.Cursor;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Objects;

/**
 * Interactive tool for creating a {@link TextElement} via click or drag-box,
 * selecting it, returning to the select tool, and immediately entering inline text edit mode.
 */
public final class InsertTextTool implements CanvasTool {
    private static final double MIN_DRAG_TEXT_WIDTH = 40.0;
    private static final double MIN_DRAG_TEXT_HEIGHT = 24.0;

    @Override
    public void mousePressed(CanvasInteractionHost host, CanvasPointerEvent event) {
        Objects.requireNonNull(host, "host must not be null");
        Objects.requireNonNull(event, "event must not be null");
        if (!event.primaryButton()) {
            return;
        }
        Point2D worldPt = host.getViewportTransform().screenToWorld(event.screenPoint());
        host.setDragSession(DragSession.forDrawText(worldPt));
        host.setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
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
        drag.updateDraw(worldPt, false);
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

        Point2D start = drag.getStartWorldPoint();
        TextStyle style = host.getActiveTextStyle();
        TextElement created;
        if (drag.hasMoved() && drag.getPreviewBounds() != null
                && drag.getPreviewBounds().getWidth() >= MIN_DRAG_TEXT_WIDTH
                && drag.getPreviewBounds().getHeight() >= MIN_DRAG_TEXT_HEIGHT) {
            Rectangle2D rect = drag.getPreviewBounds();
            created = ElementFactory.createText(rect.getX(), rect.getY(), rect.getWidth(), rect.getHeight(), "", style);
        } else {
            created = ElementFactory.createText(
                    start.getX(),
                    start.getY(),
                    ElementFactory.DEFAULT_TEXT_WIDTH,
                    ElementFactory.DEFAULT_TEXT_HEIGHT,
                    "",
                    style);
        }

        DocumentSession session = host.getSession();
        Presentation presentation = session.getPresentation();
        Slide slide = session.getCurrentSlide();

        session.getCommandManager().execute(new AddElementCommand(presentation, slide, created));
        session.getSelectionModel().selectElement(created);
        host.switchToSelectTool();
        host.requestRepaint();
        host.beginInlineTextEdit(created);
    }

    @Override
    public void mouseMoved(CanvasInteractionHost host, CanvasPointerEvent event) {
        Objects.requireNonNull(host, "host must not be null");
        host.setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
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
        return "Insert Text";
    }
}
