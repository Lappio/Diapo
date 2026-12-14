package com.slideshow.controller;

import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.DragSession;
import com.slideshow.geometry.ResizeHandle;
import com.slideshow.geometry.ViewportTransform;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import java.awt.Cursor;

/**
 * Abstraction exposed by the canvas view/controller to {@link CanvasTool} states,
 * keeping tool behavior decoupled from concrete Swing components.
 */
public interface CanvasInteractionHost {

    DocumentSession getSession();

    ViewportTransform getViewportTransform();

    DragSession getDragSession();

    void setDragSession(DragSession dragSession);

    void requestRepaint();

    void beginInlineTextEdit(TextElement textElement);

    void switchToSelectTool();

    ShapeStyle getActiveShapeStyle();

    ShapeStyle getActiveLineStyle();

    TextStyle getActiveTextStyle();

    void setCursor(Cursor cursor);

    default void setCursorType(ResizeHandle handle) {
        setCursor(cursorForHandle(handle));
    }

    static Cursor cursorForHandle(ResizeHandle handle) {
        if (handle == null) {
            return Cursor.getDefaultCursor();
        }
        int cursorType = switch (handle) {
            case NW -> Cursor.NW_RESIZE_CURSOR;
            case N -> Cursor.N_RESIZE_CURSOR;
            case NE -> Cursor.NE_RESIZE_CURSOR;
            case E -> Cursor.E_RESIZE_CURSOR;
            case SE -> Cursor.SE_RESIZE_CURSOR;
            case S -> Cursor.S_RESIZE_CURSOR;
            case SW -> Cursor.SW_RESIZE_CURSOR;
            case W -> Cursor.W_RESIZE_CURSOR;
            case LINE_START, LINE_END -> Cursor.CROSSHAIR_CURSOR;
        };
        return Cursor.getPredefinedCursor(cursorType);
    }
}
