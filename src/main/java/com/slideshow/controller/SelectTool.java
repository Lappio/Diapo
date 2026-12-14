package com.slideshow.controller;

import com.slideshow.command.ResizeElementCommand;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.DragSession;
import com.slideshow.editor.SelectionModel;
import com.slideshow.geometry.Alignment;
import com.slideshow.geometry.HitTester;
import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.geometry.ResizeHandle;
import com.slideshow.geometry.ViewportTransform;
import com.slideshow.model.LineElement;
import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import com.slideshow.model.TextElement;
import java.awt.Cursor;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.HashSet;
import java.util.Set;
import java.util.Objects;
import java.util.Optional;

/**
 * Default pointer tool for selecting, moving, 8-handle / 2-endpoint resizing,
 * and triggering double-click inline text editing.
 */
public final class SelectTool implements CanvasTool {
    private final HitTester hitTester;

    public SelectTool() {
        this(new HitTester());
    }

    public SelectTool(HitTester hitTester) {
        this.hitTester = Objects.requireNonNull(hitTester, "hitTester must not be null");
    }

    @Override
    public void mousePressed(CanvasInteractionHost host, CanvasPointerEvent event) {
        Objects.requireNonNull(host, "host must not be null");
        Objects.requireNonNull(event, "event must not be null");
        if (!event.primaryButton()) {
            return;
        }

        DocumentSession session = host.getSession();
        Presentation presentation = session.getPresentation();
        SelectionModel selection = session.getSelectionModel();
        Slide slide = session.getCurrentSlide();
        ViewportTransform viewport = host.getViewportTransform();
        Point2D worldPt = viewport.screenToWorld(event.screenPoint());

        // 1. Check active resize handles on the currently selected element first
        Optional<SlideElement> currentSelected = selection.getSelectedElement(presentation);
        if (currentSelected.isPresent()) {
            SlideElement selected = currentSelected.get();
            Optional<ResizeHandle> hitHandle = hitTester.hitTestHandle(selected, event.screenPoint(), viewport);
            if (hitHandle.isPresent()) {
                ResizeHandle handle = hitHandle.get();
                DragSession drag = selected instanceof LineElement line
                        ? DragSession.forLineResize(line, handle, worldPt)
                        : DragSession.forBoxResize(selected, handle, worldPt);
                host.setDragSession(drag);
                host.setCursorType(handle);
                host.requestRepaint();
                return;
            }
        }

        // 2. Otherwise hit-test elements in top-most Z-order
        Optional<SlideElement> hitElement = hitTester.hitTestElement(slide, event.screenPoint(), viewport);
        if (hitElement.isPresent()) {
            SlideElement target = hitElement.get();
            if (event.shiftDown()) {
                selection.toggle(target);
                host.setDragSession(null);
                host.requestRepaint();
                return;
            }
            if (!selection.getSelectedIds().contains(target.getId())) {
                selection.selectElement(target);
            }
            host.setDragSession(DragSession.forMove(target, worldPt));
            host.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        } else {
            host.setDragSession(DragSession.marquee(worldPt, event.shiftDown()));
            host.setCursor(Cursor.getDefaultCursor());
        }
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
        switch (drag.getMode()) {
            case MARQUEE -> drag.updateDraw(worldPt, false);
            case MOVE -> {
                DocumentSession session = host.getSession();
                if (session.getSelectionModel().getSelectedIds().isEmpty()) {
                    cancel(host);
                    return;
                }
                Rectangle2D group = Alignment.bounds(session.selection());
                Point2D start = drag.getStartWorldPoint();
                group.setRect(group.getX() + worldPt.getX() - start.getX(),
                        group.getY() + worldPt.getY() - start.getY(), group.getWidth(), group.getHeight());
                Alignment.Snap snap = event.altDown() ? null : Alignment.snap(group,
                        session.getCurrentSlide().getElements(), session.getSelectionModel().getSelectedIds(),
                        host.getViewportTransform());
                drag.updateMove(worldPt, snap);
            }
            case RESIZE_BOX -> drag.updateBoxResize(worldPt, event.shiftDown());
            case RESIZE_LINE -> drag.updateLineResize(worldPt);
            default -> {
                return;
            }
        }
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

        if (!drag.isCancelled() && drag.getMode() == DragSession.Mode.MARQUEE) {
            SelectionModel selection = host.getSession().getSelectionModel();
            Set<String> ids = drag.isAdditive() ? new HashSet<>(selection.getSelectedIds()) : new HashSet<>();
            if (drag.hasMoved()) {
                Rectangle2D box = drag.getPreviewBounds();
                for (SlideElement element : host.getSession().getCurrentSlide().getElements()) {
                    boolean hit = element instanceof LineElement line
                            ? box.intersectsLine(line.getX1(), line.getY1(), line.getX2(), line.getY2())
                            : box.intersects(element.getBounds());
                    if (hit) {
                        ids.add(element.getId());
                    }
                }
            }
            selection.selectIds(ids);
            host.requestRepaint();
            return;
        }
        if (drag.isCancelled() || !drag.hasMoved()) {
            host.requestRepaint();
            return;
        }

        DocumentSession session = host.getSession();
        Presentation presentation = session.getPresentation();
        Slide slide = session.getCurrentSlide();
        Optional<SlideElement> targetOpt = slide.findElementById(drag.getTargetElementId());
        if (targetOpt.isEmpty()) {
            host.requestRepaint();
            return;
        }

        SlideElement target = targetOpt.get();
        switch (drag.getMode()) {
            case MOVE -> session.moveSelection(drag.getDeltaX(), drag.getDeltaY());
            case RESIZE_BOX -> {
                Rectangle2D oldBounds = drag.getOriginalSnapshot().getBounds();
                Rectangle2D newBounds = drag.getPreviewBounds();
                session.getCommandManager().execute(
                        new ResizeElementCommand(presentation, slide, target, oldBounds, newBounds));
            }
            case RESIZE_LINE -> {
                if (target instanceof LineElement line
                        && drag.getOriginalSnapshot() instanceof LineElement origLine) {
                    ResizeCalculator.LineEndpoints oldEp = new ResizeCalculator.LineEndpoints(
                            origLine.getX1(), origLine.getY1(), origLine.getX2(), origLine.getY2());
                    ResizeCalculator.LineEndpoints newEp = drag.getPreviewLineEndpoints();
                    session.getCommandManager().execute(
                            new ResizeElementCommand(presentation, slide, line, oldEp, newEp));
                }
            }
            default -> {
                // Non-select drag modes ignored
            }
        }
        host.requestRepaint();
    }

    @Override
    public void mouseMoved(CanvasInteractionHost host, CanvasPointerEvent event) {
        Objects.requireNonNull(host, "host must not be null");
        Objects.requireNonNull(event, "event must not be null");
        DocumentSession session = host.getSession();
        Presentation presentation = session.getPresentation();
        SelectionModel selection = session.getSelectionModel();
        ViewportTransform viewport = host.getViewportTransform();

        Optional<SlideElement> currentSelected = selection.getSelectedElement(presentation);
        if (currentSelected.isPresent()) {
            Optional<ResizeHandle> handle = hitTester.hitTestHandle(
                    currentSelected.get(), event.screenPoint(), viewport);
            if (handle.isPresent()) {
                host.setCursorType(handle.get());
                return;
            }
        }

        Slide slide = session.getCurrentSlide();
        Optional<SlideElement> hovered = hitTester.hitTestElement(slide, event.screenPoint(), viewport);
        host.setCursor(hovered.isPresent()
                ? Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)
                : Cursor.getDefaultCursor());
    }

    @Override
    public void mouseClicked(CanvasInteractionHost host, CanvasPointerEvent event) {
        Objects.requireNonNull(host, "host must not be null");
        Objects.requireNonNull(event, "event must not be null");
        if (!event.primaryButton() || event.shiftDown()) {
            return;
        }
        DocumentSession session = host.getSession();
        Slide slide = session.getCurrentSlide();
        Optional<SlideElement> hit = hitTester.hitTestElement(slide, event.screenPoint(), host.getViewportTransform());
        if (event.clickCount() == 1 && session.getSelectionModel().getSelectedIds().size() > 1) {
            hit.ifPresent(session.getSelectionModel()::selectElement);
        } else if (event.clickCount() >= 2 && hit.isPresent() && hit.get() instanceof TextElement textElement) {
            session.getSelectionModel().selectElement(textElement);
            host.beginInlineTextEdit(textElement);
        }
    }

    @Override
    public void cancel(CanvasInteractionHost host) {
        Objects.requireNonNull(host, "host must not be null");
        DragSession drag = host.getDragSession();
        if (drag != null) {
            drag.cancel();
            host.setDragSession(null);
            host.setCursor(Cursor.getDefaultCursor());
            host.requestRepaint();
        }
    }

    @Override
    public String getToolName() {
        return "Select";
    }
}
