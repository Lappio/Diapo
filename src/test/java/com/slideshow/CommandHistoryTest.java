package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slideshow.command.AddElementCommand;
import com.slideshow.command.AddSlideCommand;
import com.slideshow.command.ChangeZOrderCommand;
import com.slideshow.command.CommandManager;
import com.slideshow.command.DeleteElementCommand;
import com.slideshow.command.DeleteSlideCommand;
import com.slideshow.command.GroupCommand;
import com.slideshow.command.MoveElementCommand;
import com.slideshow.command.ReorderSlideCommand;
import com.slideshow.command.ResizeElementCommand;
import com.slideshow.command.UpdateShapeStyleCommand;
import com.slideshow.command.UpdateSlideBackgroundCommand;
import com.slideshow.command.UpdateTextCommand;
import com.slideshow.command.UpdateTextStyleCommand;
import com.slideshow.controller.AppController;
import com.slideshow.controller.CanvasInteractionHost;
import com.slideshow.controller.CanvasPointerEvent;
import com.slideshow.controller.DrawShapeTool;
import com.slideshow.controller.InsertTextTool;
import com.slideshow.controller.SelectTool;
import com.slideshow.editor.ClipboardModel;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.DragSession;
import com.slideshow.editor.SelectionListener;
import com.slideshow.editor.SelectionModel;
import com.slideshow.editor.SessionListener;
import com.slideshow.geometry.Alignment;
import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.geometry.ResizeHandle;
import com.slideshow.geometry.ViewportTransform;
import com.slideshow.model.ElementFactory;
import com.slideshow.model.ImageElement;
import com.slideshow.model.LineElement;
import com.slideshow.model.Presentation;
import com.slideshow.model.PresentationListener;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.ShapeType;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import com.slideshow.model.StrokeStyle;
import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CommandHistoryTest {

    private static final double EPS = 1e-6;

    @Test
    void allElementAndStyleCommandsSupportExecuteUndoRedo() {
        Presentation pres = new Presentation();
        Slide slide = pres.getSlide(0);
        CommandManager cm = new CommandManager();

        // AddElementCommand + DeleteElementCommand (with Z-order preservation)
        TextElement text = ElementFactory.createText(40.0, 50.0, 200.0, 60.0, "Initial");
        ShapeElement rect = ElementFactory.createRectangle(100.0, 120.0, 140.0, 80.0);
        LineElement line = ElementFactory.createLine(10.0, 20.0, 110.0, 70.0);

        cm.execute(new AddElementCommand(pres, slide, text));
        cm.execute(new AddElementCommand(pres, slide, rect));
        cm.execute(new AddElementCommand(pres, slide, line));
        assertEquals(3, slide.getElementCount());

        cm.execute(new DeleteElementCommand(pres, slide, rect));
        assertEquals(2, slide.getElementCount());
        assertEquals(-1, slide.indexOfElement(rect));
        assertTrue(cm.undo());
        assertEquals(1, slide.indexOfElement(rect));
        assertTrue(cm.redo());
        assertEquals(-1, slide.indexOfElement(rect));
        assertTrue(cm.undo()); // restore rect at index 1

        // MoveElementCommand (box & line)
        cm.execute(new MoveElementCommand(pres, slide, rect, 25.0, -15.0));
        assertEquals(125.0, rect.getX(), EPS);
        assertEquals(105.0, rect.getY(), EPS);
        assertTrue(cm.undo());
        assertEquals(100.0, rect.getX(), EPS);
        assertEquals(120.0, rect.getY(), EPS);
        assertTrue(cm.redo());
        assertEquals(125.0, rect.getX(), EPS);

        cm.execute(new MoveElementCommand(pres, slide, line, 10.0, 20.0));
        assertEquals(20.0, line.getX1(), EPS);
        assertEquals(40.0, line.getY1(), EPS);
        assertEquals(120.0, line.getX2(), EPS);
        assertEquals(90.0, line.getY2(), EPS);
        assertTrue(cm.undo());
        assertEquals(10.0, line.getX1(), EPS);
        assertEquals(70.0, line.getY2(), EPS);

        // ResizeElementCommand (box & line endpoints)
        Rectangle2D oldRectBounds = rect.getBounds();
        Rectangle2D newRectBounds = new Rectangle2D.Double(125.0, 105.0, 260.0, 150.0);
        cm.execute(new ResizeElementCommand(pres, slide, rect, oldRectBounds, newRectBounds));
        assertEquals(260.0, rect.getWidth(), EPS);
        assertEquals(150.0, rect.getHeight(), EPS);
        assertTrue(cm.undo());
        assertEquals(140.0, rect.getWidth(), EPS);
        assertTrue(cm.redo());
        assertEquals(260.0, rect.getWidth(), EPS);

        ResizeCalculator.LineEndpoints oldEp = new ResizeCalculator.LineEndpoints(10.0, 20.0, 110.0, 70.0);
        ResizeCalculator.LineEndpoints newEp = new ResizeCalculator.LineEndpoints(30.0, 40.0, 210.0, 170.0);
        cm.execute(new ResizeElementCommand(pres, slide, line, oldEp, newEp));
        assertEquals(30.0, line.getX1(), EPS);
        assertEquals(210.0, line.getX2(), EPS);
        assertTrue(cm.undo());
        assertEquals(10.0, line.getX1(), EPS);
        assertEquals(110.0, line.getX2(), EPS);

        // UpdateTextCommand + UpdateTextStyleCommand
        cm.execute(new UpdateTextCommand(pres, slide, text, "Updated 中文"));
        assertEquals("Updated 中文", text.getText());
        assertTrue(cm.undo());
        assertEquals("Initial", text.getText());
        assertTrue(cm.redo());
        assertEquals("Updated 中文", text.getText());

        TextStyle boldStyle = text.getTextStyle().withBold(true).withFontSize(36.0).withColor(Color.RED);
        cm.execute(new UpdateTextStyleCommand(pres, slide, text, boldStyle));
        assertTrue(text.getTextStyle().isBold());
        assertEquals(36.0, text.getTextStyle().getFontSize(), EPS);
        assertTrue(cm.undo());
        assertFalse(text.getTextStyle().isBold());
        assertTrue(cm.redo());
        assertTrue(text.getTextStyle().isBold());

        // UpdateShapeStyleCommand (ShapeElement & LineElement)
        ShapeStyle dashedGreen = rect.getShapeStyle()
                .withFillColor(Color.GREEN)
                .withStrokeStyle(StrokeStyle.DASHED)
                .withStrokeWidth(4.0);
        cm.execute(new UpdateShapeStyleCommand(pres, slide, rect, dashedGreen));
        assertEquals(StrokeStyle.DASHED, rect.getShapeStyle().getStrokeStyle());
        assertTrue(cm.undo());
        assertEquals(StrokeStyle.SOLID, rect.getShapeStyle().getStrokeStyle());

        ShapeStyle dottedLine = line.getShapeStyle().withStrokeStyle(StrokeStyle.DOTTED).withStrokeWidth(5.0);
        cm.execute(new UpdateShapeStyleCommand(pres, slide, line, dottedLine));
        assertEquals(StrokeStyle.DOTTED, line.getShapeStyle().getStrokeStyle());
        assertTrue(cm.undo());
        assertEquals(StrokeStyle.SOLID, line.getShapeStyle().getStrokeStyle());

        // ChangeZOrderCommand (front, back, forward, backward)
        // Current order: [text(0), rect(1), line(2)]
        cm.execute(new ChangeZOrderCommand(pres, slide, text, ChangeZOrderCommand.Operation.BRING_TO_FRONT));
        assertEquals(2, slide.indexOfElement(text));
        assertTrue(cm.undo());
        assertEquals(0, slide.indexOfElement(text));

        cm.execute(new ChangeZOrderCommand(pres, slide, line, ChangeZOrderCommand.Operation.SEND_TO_BACK));
        assertEquals(0, slide.indexOfElement(line));
        cm.execute(new ChangeZOrderCommand(pres, slide, line, ChangeZOrderCommand.Operation.BRING_FORWARD));
        assertEquals(1, slide.indexOfElement(line));
        cm.execute(new ChangeZOrderCommand(pres, slide, line, ChangeZOrderCommand.Operation.SEND_BACKWARD));
        assertEquals(0, slide.indexOfElement(line));
        assertTrue(cm.undo());
        assertEquals(1, slide.indexOfElement(line));
    }

    @Test
    void slideCommandsSupportUndoRestoreAndLastSlideGuard() {
        Presentation pres = new Presentation();
        CommandManager cm = new CommandManager();
        Slide firstSlide = pres.getSlide(0);
        TextElement marker = ElementFactory.createText(10.0, 10.0, "Slide 1 Marker");
        firstSlide.addElement(marker);

        // Cannot delete last remaining slide; CommandManager stays clean
        assertThrows(IllegalStateException.class, () -> cm.execute(new DeleteSlideCommand(pres, 0)));
        assertFalse(cm.canUndo());
        assertEquals(1, pres.getSlideCount());

        // Add blank slide + duplicate slide
        AddSlideCommand addBlank = AddSlideCommand.blank(pres, 1);
        cm.execute(addBlank);
        assertEquals(2, pres.getSlideCount());

        AddSlideCommand duplicateFirst = AddSlideCommand.duplicate(pres, 0);
        cm.execute(duplicateFirst);
        assertEquals(3, pres.getSlideCount());
        assertNotEquals(firstSlide.getId(), duplicateFirst.getAddedSlide().getId());
        assertEquals(1, duplicateFirst.getAddedSlide().getElementCount());

        // UpdateSlideBackgroundCommand
        cm.execute(new UpdateSlideBackgroundCommand(pres, firstSlide, Color.YELLOW));
        assertEquals(Color.YELLOW, firstSlide.getBackgroundColor());
        assertTrue(cm.undo());
        assertEquals(Color.WHITE, firstSlide.getBackgroundColor());
        assertTrue(cm.redo());
        assertEquals(Color.YELLOW, firstSlide.getBackgroundColor());

        // ReorderSlideCommand
        String originalFirstId = pres.getSlide(0).getId();
        cm.execute(new ReorderSlideCommand(pres, 0, 2));
        assertEquals(originalFirstId, pres.getSlide(2).getId());
        assertTrue(cm.undo());
        assertEquals(originalFirstId, pres.getSlide(0).getId());

        // DeleteSlideCommand -> undo restores exact slide & elements at original index
        String deletedId = firstSlide.getId();
        cm.execute(new DeleteSlideCommand(pres, 0));
        assertEquals(2, pres.getSlideCount());
        assertNotEquals(deletedId, pres.getSlide(0).getId());

        assertTrue(cm.undo());
        assertEquals(3, pres.getSlideCount());
        assertEquals(deletedId, pres.getSlide(0).getId());
        assertEquals(1, pres.getSlide(0).getElementCount());
        assertEquals("Slide 1 Marker", ((TextElement) pres.getSlide(0).getElement(0)).getText());
    }

    @Test
    void stateIdDirtyTrackingHandlesUndoBranchAndAsyncSnapshotSaves() {
        Presentation pres = new Presentation();
        Slide slide = pres.getSlide(0);
        CommandManager cm = new CommandManager();
        TextElement text = ElementFactory.createText(10.0, 10.0, "v0");
        slide.addElement(text);

        assertFalse(cm.isDirty());

        // 1. Edit -> Save -> Edit -> Undo => becomes clean again
        cm.execute(new UpdateTextCommand(pres, slide, text, "v1"));
        assertTrue(cm.isDirty());
        cm.markSaved();
        assertFalse(cm.isDirty());

        cm.execute(new UpdateTextCommand(pres, slide, text, "v2"));
        assertTrue(cm.isDirty());
        assertTrue(cm.undo());
        assertEquals("v1", text.getText());
        assertFalse(cm.isDirty());

        // 2. From saved state "v1": Undo to "v0" -> New branch edit "v1-alt" (same undo stack depth = 1!)
        assertTrue(cm.undo());
        assertTrue(cm.isDirty());
        assertEquals(0, cm.getUndoCount());

        cm.execute(new UpdateTextCommand(pres, slide, text, "v1-alt"));
        assertEquals(1, cm.getUndoCount());
        assertTrue(cm.isDirty(), "New branch at identical stack depth must remain dirty");

        // 3. Async save: capture snapshotStateId, do another edit, then markSaved(snapshotStateId)
        long snapshotStateId = cm.getCurrentStateId();
        cm.execute(new UpdateTextCommand(pres, slide, text, "v2-after-snapshot"));
        cm.markSaved(snapshotStateId);
        assertTrue(cm.isDirty(), "Edits made after snapshot capture must remain dirty");

        // Undoing back to the saved snapshot state makes the document clean again
        assertTrue(cm.undo());
        assertEquals("v1-alt", text.getText());
        assertFalse(cm.isDirty());
    }

    @Test
    void marqueeShiftToggleAndGroupMoveSnapAsOneCommand() {
        DocumentSession session = new DocumentSession();
        var slide = session.getCurrentSlide();
        var a = ElementFactory.createRectangle(100, 100, 60, 60);
        var b = ElementFactory.createLine(220, 160, 180, 160);
        var c = ElementFactory.createRectangle(400, 330, 80, 50);
        slide.addElement(a);
        slide.addElement(b);
        slide.addElement(c);
        var host = new TestHost(session, ViewportTransform.identity());
        var tool = new SelectTool();
        tool.mousePressed(host, CanvasPointerEvent.of(245, 180));
        tool.mouseDragged(host, CanvasPointerEvent.of(90, 80));
        tool.mouseReleased(host, CanvasPointerEvent.of(90, 80));
        assertEquals(List.of(a, b), session.selection());
        tool.mousePressed(host, CanvasPointerEvent.of(200, 160, true));
        assertEquals(List.of(a), session.selection());
        tool.mousePressed(host, CanvasPointerEvent.of(200, 160, true));
        assertEquals(List.of(a, b), session.selection());
        tool.mousePressed(host, CanvasPointerEvent.of(120, 120));
        tool.mouseDragged(host, CanvasPointerEvent.of(298, 292));
        assertEquals(400, host.getDragSession().getSnap().guideX(), EPS);
        assertEquals(330, host.getDragSession().getSnap().guideY(), EPS);
        assertEquals(100, a.getX());
        tool.mouseReleased(host, CanvasPointerEvent.of(298, 292));
        assertEquals(280, a.getX());
        assertEquals(400, b.getX1());
        assertEquals(330, b.getY2());
        assertEquals(1, session.getCommandManager().getUndoCount());
        session.getCommandManager().undo();
        assertEquals(100, a.getX());
        assertEquals(220, b.getX1());
        session.getCommandManager().redo();
        assertEquals(400, b.getX1());
    }

    @Test
    void centerSnapUsesScreenToleranceAndAltBypassesGuides() {
        var viewport = ViewportTransform.of(960, 540, 2, 0, 0);
        var snap = Alignment.snap(new Rectangle2D.Double(428, 247, 100, 40), List.of(), Set.of(), viewport);
        assertEquals(2, snap.dx());
        assertEquals(480, snap.guideX(), EPS);
        assertNull(snap.guideY());

        var session = new DocumentSession();
        var rect = ElementFactory.createRectangle(100, 100, 100, 40);
        session.getCurrentSlide().addElement(rect);
        var host = new TestHost(session, ViewportTransform.identity());
        var tool = new SelectTool();
        tool.mousePressed(host, CanvasPointerEvent.of(150, 120));
        tool.mouseDragged(host, CanvasPointerEvent.of(478, 267));
        assertEquals(430, host.getDragSession().getPreviewBounds().getX());
        var free = new CanvasPointerEvent(new Point2D.Double(478, 267), 1, false, true, true);
        tool.mouseDragged(host, free);
        assertNull(host.getDragSession().getSnap());
        tool.mouseReleased(host, free);
        assertEquals(428, rect.getX());
        assertEquals(247, rect.getY());
    }

    @Test
    void groupEditsRefreshOncePerSlideButKeepDetailedElementEvents() {
        try (var session = new DocumentSession()) {
            var controller = new AppController(session);
            var slide = session.getCurrentSlide();
            var a = ElementFactory.createRectangle(10, 10, 40, 30);
            var b = ElementFactory.createRectangle(50, 10, 40, 30);
            slide.addElement(a);
            slide.addElement(b);
            session.getSelectionModel().selectIds(Set.of(a.getId(), b.getId()));
            var updates = new ArrayList<Integer>();
            var moved = new ArrayList<SlideElement>();
            session.getPresentation().addListener(new PresentationListener() {
                @Override
                public void onSlideChanged(Presentation p, Slide s) {
                    updates.add(s.getElementCount());
                }
            });
            session.getPresentation().addListener(new PresentationListener() {
                @Override
                public void onElementChanged(Presentation p, Slide s, SlideElement element) {
                    moved.add(element);
                }
            });
            controller.nudgeSelectedElement(1, 0);
            controller.undo();
            controller.redo();
            assertEquals(List.of(a, b, b, a, a, b), moved);
            controller.copySelectedElement();
            controller.pasteElement();
            controller.deleteSelectedElement();
            controller.undo();
            assertEquals(List.of(2, 2, 2, 4, 2, 4), updates);
        }
    }

    @Test
    void failedGroupRefreshesOnlyAfterRollbackAndDoesNotSuppressLaterEdits() {
        var p = new Presentation();
        Slide slide = p.getSlide(0);
        var rect = ElementFactory.createRectangle(10, 10, 40, 30);
        var counts = new ArrayList<Integer>();
        p.addListener(new PresentationListener() {
            @Override
            public void onSlideChanged(Presentation presentation, Slide changed) {
                counts.add(changed.getElementCount());
            }
        });
        var group = new GroupCommand(p, List.of(
                new AddElementCommand(p, slide, rect),
                new DeleteElementCommand(p, slide, rect.duplicateWithNewId())));
        var history = new CommandManager();
        assertThrows(IllegalStateException.class, () -> history.execute(group));
        assertTrue(slide.getElements().isEmpty());
        assertFalse(history.canUndo());
        p.addElement(slide, rect);
        assertEquals(List.of(0, 1), counts);
    }

    @Test
    void alignNudgeAndDeletePreserveZOrderAndUndoInOneStepEach() {
        var session = new DocumentSession();
        var controller = new AppController(session);
        var slide = session.getCurrentSlide();
        var a = ElementFactory.createRectangle(80, 120, 40, 50);
        var b = ElementFactory.createRectangle(150, 150, 80, 60);
        var c = ElementFactory.createLine(250, 230, 290, 190);
        slide.addElement(a);
        slide.addElement(b);
        slide.addElement(c);
        session.getSelectionModel().selectIds(Set.of(a.getId(), c.getId()));
        for (Alignment alignment : Alignment.values()) {
            Rectangle2D original = Alignment.bounds(session.selection());
            controller.alignSelection(alignment);
            assertEquals(0, alignment.offset(original, a), EPS);
            assertEquals(0, alignment.offset(original, c), EPS);
            controller.undo();
            assertEquals(80, a.getX());
            assertEquals(230, c.getY1());
        }
        controller.nudgeSelectedElement(10, -1);
        assertEquals(90, a.getX());
        assertEquals(229, c.getY1());
        assertEquals(150, b.getY());
        controller.deleteSelectedElement();
        assertEquals(List.of(b), slide.getElements());
        assertTrue(session.selection().isEmpty());
        controller.undo();
        assertEquals(List.of(a, b, c), slide.getElements());
        controller.undo();
        assertEquals(80, a.getX());
        assertEquals(230, c.getY1());
        assertFalse(session.isDirty());
    }

    @Test
    void selectToolDragCancelHasZeroSideEffectsAndReleaseCommitsSingleCommand() {
        DocumentSession session = new DocumentSession();
        Presentation pres = session.getPresentation();
        Slide slide = session.getCurrentSlide();
        ShapeElement rect = ElementFactory.createRectangle(100.0, 100.0, 120.0, 80.0);
        ImageElement image = ElementFactory.createImage("img.png", 400.0, 100.0, 200.0, 100.0, 800, 400);
        TextElement text = ElementFactory.createText(100.0, 300.0, 180.0, 60.0, "Edit me");
        slide.addElement(rect);
        slide.addElement(image);
        slide.addElement(text);

        TestHost host = new TestHost(session, ViewportTransform.identity());
        SelectTool selectTool = new SelectTool();

        // Press & drag rect -> formal model MUST NOT mutate during drag
        selectTool.mousePressed(host, CanvasPointerEvent.of(150.0, 140.0));
        assertEquals(rect.getId(), session.getSelectionModel().getSelectedElementId());
        selectTool.mouseDragged(host, CanvasPointerEvent.of(210.0, 170.0));
        assertNotNull(host.getDragSession());
        assertEquals(160.0, host.getDragSession().getPreviewBounds().getX(), EPS);
        assertEquals(100.0, rect.getX(), EPS, "Formal model must remain untouched during drag");

        // Cancel drag -> zero side effects, zero commands
        selectTool.cancel(host);
        assertNull(host.getDragSession());
        assertEquals(100.0, rect.getX(), EPS);
        assertEquals(0, session.getCommandManager().getUndoCount());

        // Press, drag, release -> commits exactly 1 MoveElementCommand
        selectTool.mousePressed(host, CanvasPointerEvent.of(150.0, 140.0));
        selectTool.mouseDragged(host, CanvasPointerEvent.of(190.0, 165.0));
        selectTool.mouseReleased(host, CanvasPointerEvent.of(190.0, 165.0));
        assertNull(host.getDragSession());
        assertEquals(1, session.getCommandManager().getUndoCount());
        assertEquals(140.0, rect.getX(), EPS);
        assertEquals(125.0, rect.getY(), EPS);

        // Select image and resize SE handle with Shift -> locks 2:1 natural aspect ratio
        session.getSelectionModel().selectElement(image);
        Point2D seHandle = ResizeHandle.SE.getScreenCenter(image, host.getViewportTransform());
        selectTool.mousePressed(host, CanvasPointerEvent.of(seHandle.getX(), seHandle.getY()));
        selectTool.mouseDragged(host, CanvasPointerEvent.of(seHandle.getX() + 100.0, seHandle.getY() + 20.0, true));
        selectTool.mouseReleased(host, CanvasPointerEvent.of(seHandle.getX() + 100.0, seHandle.getY() + 20.0, true));
        assertEquals(2, session.getCommandManager().getUndoCount());
        assertEquals(2.0, image.getWidth() / image.getHeight(), EPS);

        // Double click text triggers inline edit callback
        selectTool.mouseClicked(host, CanvasPointerEvent.doubleClick(150.0, 320.0));
        assertSame(text, host.lastInlineEditedText);
    }

    @Test
    void drawShapeToolAndInsertTextToolCreateElementsAndSwitchToSelect() {
        DocumentSession session = new DocumentSession();
        TestHost host = new TestHost(session, ViewportTransform.identity());

        // Drag-create rectangle
        DrawShapeTool rectTool = DrawShapeTool.forShape(ShapeType.RECTANGLE);
        rectTool.mousePressed(host, CanvasPointerEvent.of(50.0, 60.0));
        rectTool.mouseDragged(host, CanvasPointerEvent.of(250.0, 180.0));
        assertEquals(0, session.getCurrentSlide().getElementCount(), "Model untouched during draw drag");
        rectTool.mouseReleased(host, CanvasPointerEvent.of(250.0, 180.0));
        assertEquals(1, session.getCurrentSlide().getElementCount());
        assertEquals(1, host.switchToSelectCount.get());
        SlideElement createdRect = session.getCurrentSlide().getElement(0);
        assertEquals(200.0, createdRect.getWidth(), EPS);
        assertEquals(120.0, createdRect.getHeight(), EPS);
        assertEquals(createdRect.getId(), session.getSelectionModel().getSelectedElementId());

        // Click-without-drag line creates default line
        DrawShapeTool lineTool = DrawShapeTool.forLine();
        lineTool.mousePressed(host, CanvasPointerEvent.of(100.0, 200.0));
        lineTool.mouseReleased(host, CanvasPointerEvent.of(100.0, 200.0));
        assertEquals(2, session.getCurrentSlide().getElementCount());
        assertTrue(session.getCurrentSlide().getElement(1) instanceof LineElement);

        // InsertTextTool creates text, selects it, switches to select, and begins inline edit
        InsertTextTool textTool = new InsertTextTool();
        textTool.mousePressed(host, CanvasPointerEvent.of(300.0, 100.0));
        textTool.mouseReleased(host, CanvasPointerEvent.of(300.0, 100.0));
        assertEquals(3, session.getCurrentSlide().getElementCount());
        assertTrue(session.getCurrentSlide().getElement(2) instanceof TextElement);
        assertSame(session.getCurrentSlide().getElement(2), host.lastInlineEditedText);
        assertEquals(3, host.switchToSelectCount.get());
    }

    @Test
    void documentSessionReplaceResetsStateDetachesOldListenersAndClipboardCascades() {
        Presentation oldPres = new Presentation("Old");
        oldPres.addBlankSlide();
        DocumentSession session = new DocumentSession(oldPres, Path.of("old.ssp"));
        session.getSelectionModel().setCurrentSlideIndex(1, oldPres.getSlideCount());
        ShapeElement shape = ElementFactory.createRectangle(20.0, 30.0, 100.0, 60.0);
        session.getCommandManager().execute(new AddElementCommand(oldPres, oldPres.getSlide(1), shape));
        session.getSelectionModel().selectElement(shape);

        // Clipboard copy & cascading paste
        ClipboardModel clipboard = session.getClipboardModel();
        clipboard.copy(shape);
        SlideElement paste1 = clipboard.paste().orElseThrow();
        SlideElement paste2 = clipboard.paste().orElseThrow();
        assertNotEquals(shape.getId(), paste1.getId());
        assertNotEquals(paste1.getId(), paste2.getId());
        assertEquals(36.0, paste1.getX(), EPS);
        assertEquals(52.0, paste2.getX(), EPS);

        List<String> sessionEvents = new ArrayList<>();
        session.addListener(new SessionListener() {
            @Override
            public void onPresentationReplaced(DocumentSession s, Presentation o, Presentation n) {
                sessionEvents.add("replaced:" + n.getTitle());
            }

            @Override
            public void onFilePathChanged(DocumentSession s, Path o, Path n) {
                sessionEvents.add("path:" + n.getFileName());
            }
        });

        AtomicInteger selectionNotifications = new AtomicInteger();
        session.getSelectionModel().addListener(new SelectionListener() {
            @Override
            public void onSelectionChanged() {
                selectionNotifications.incrementAndGet();
            }
        });

        Presentation newPres = new Presentation("Fresh");
        session.replacePresentation(newPres, Path.of("fresh.ssp"));

        assertSame(newPres, session.getPresentation());
        assertEquals(Path.of("fresh.ssp"), session.getFilePath());
        assertFalse(session.isDirty());
        assertFalse(session.getCommandManager().canUndo());
        assertEquals(0, session.getSelectionModel().getCurrentSlideIndex());
        assertNull(session.getSelectionModel().getSelectedElementId());
        assertEquals(List.of("replaced:Fresh", "path:fresh.ssp"), sessionEvents);

        // Mutating old presentation must NOT affect new session's SelectionModel
        int countBefore = selectionNotifications.get();
        oldPres.removeSlide(1);
        assertEquals(countBefore, selectionNotifications.get());

        session.close();
    }

    private static final class TestHost implements CanvasInteractionHost {
        private final DocumentSession session;
        private final ViewportTransform viewportTransform;
        private DragSession dragSession;
        private TextElement lastInlineEditedText;
        private final AtomicInteger switchToSelectCount = new AtomicInteger();
        private final AtomicInteger repaintCount = new AtomicInteger();
        private Cursor cursor = Cursor.getDefaultCursor();

        private TestHost(DocumentSession session, ViewportTransform viewportTransform) {
            this.session = session;
            this.viewportTransform = viewportTransform;
        }

        @Override
        public DocumentSession getSession() {
            return session;
        }

        @Override
        public ViewportTransform getViewportTransform() {
            return viewportTransform;
        }

        @Override
        public DragSession getDragSession() {
            return dragSession;
        }

        @Override
        public void setDragSession(DragSession dragSession) {
            this.dragSession = dragSession;
        }

        @Override
        public void requestRepaint() {
            repaintCount.incrementAndGet();
        }

        @Override
        public void beginInlineTextEdit(TextElement textElement) {
            this.lastInlineEditedText = textElement;
        }

        @Override
        public void switchToSelectTool() {
            switchToSelectCount.incrementAndGet();
        }

        @Override
        public ShapeStyle getActiveShapeStyle() {
            return ShapeStyle.defaultShapeStyle();
        }

        @Override
        public ShapeStyle getActiveLineStyle() {
            return ShapeStyle.defaultLineStyle();
        }

        @Override
        public TextStyle getActiveTextStyle() {
            return TextStyle.defaultStyle();
        }

        @Override
        public void setCursor(Cursor cursor) {
            this.cursor = cursor;
        }
    }
}
