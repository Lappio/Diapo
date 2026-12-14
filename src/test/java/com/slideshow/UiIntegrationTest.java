package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import com.slideshow.command.AddElementCommand;
import com.slideshow.command.ChangeZOrderCommand;
import com.slideshow.controller.AppController;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.DragSession;
import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.model.ElementFactory;
import com.slideshow.model.ImageElement;
import com.slideshow.model.LineElement;
import com.slideshow.model.Presentation;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.Slide;
import com.slideshow.model.StrokeStyle;
import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import com.slideshow.view.ActionRegistry;
import com.slideshow.view.MainFrame;
import com.slideshow.view.PropertyInspectorPanel;
import com.slideshow.view.SlideCanvasPanel;
import com.slideshow.view.SlideListPanel;
import com.slideshow.view.UiTheme;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.event.ListDataEvent;
import javax.swing.event.ListDataListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Integration tests covering {@link AppController} workflows, Swing view instantiation and
 * off-screen painting, dynamic inspector switching, inline text editing commit/cancel,
 * and shortcut isolation during inline text editing.
 */
class UiIntegrationTest {

    @Test
    void appControllerSlideAndElementWorkflowsAndPersistence(@TempDir Path tempDir) throws Exception {
        DocumentSession session = new DocumentSession(new Presentation("Test Deck"), null);
        AppController controller = new AppController(session);

        // Slide operations & last-slide guard
        assertEquals(1, session.getPresentation().getSlideCount());
        controller.deleteCurrentSlide();
        assertEquals(1, session.getPresentation().getSlideCount(), "Last slide must not be deleted");

        controller.addBlankSlide();
        assertEquals(2, session.getPresentation().getSlideCount());
        assertEquals(1, session.getSelectionModel().getCurrentSlideIndex());

        controller.changeCurrentSlideBackground(new Color(0xF8, 0xFA, 0xFC));
        assertEquals(new Color(0xF8, 0xFA, 0xFC), session.getCurrentSlide().getBackgroundColor());

        controller.duplicateCurrentSlide();
        assertEquals(3, session.getPresentation().getSlideCount());
        assertEquals(2, session.getSelectionModel().getCurrentSlideIndex());

        controller.moveCurrentSlideUp();
        assertEquals(1, session.getSelectionModel().getCurrentSlideIndex());

        controller.moveCurrentSlideDown();
        assertEquals(2, session.getSelectionModel().getCurrentSlideIndex());

        // Element operations: add, copy/paste, nudge, style, z-order, image import
        Slide slide = session.getCurrentSlide();
        ShapeElement rect = ElementFactory.createRectangle(100, 100, 160, 100);
        session.getCommandManager().execute(new AddElementCommand(session.getPresentation(), slide, rect));
        session.getSelectionModel().selectElement(rect);

        controller.copySelectedElement();
        assertTrue(session.getClipboardModel().hasContent());
        controller.pasteElement();
        assertEquals(2, slide.getElementCount());
        String pastedId = session.getSelectionModel().getSelectedElementId();
        assertNotNull(pastedId);
        assertNotEquals(rect.getId(), pastedId);

        double beforeX = slide.findElementById(pastedId).orElseThrow().getX();
        controller.nudgeSelectedElement(10, 0);
        assertEquals(beforeX + 10.0, slide.findElementById(pastedId).orElseThrow().getX(), 1e-6);

        ShapeStyle dashed = ShapeStyle.defaultShapeStyle()
                .withFillColor(Color.ORANGE)
                .withStrokeStyle(StrokeStyle.DASHED)
                .withStrokeWidth(4.0);
        controller.updateSelectedShapeStyle(dashed);
        assertEquals(dashed, ((ShapeElement) slide.findElementById(pastedId).orElseThrow()).getShapeStyle());

        controller.changeSelectedZOrder(ChangeZOrderCommand.Operation.SEND_TO_BACK);
        assertEquals(pastedId, slide.getElement(0).getId());

        // Import image bytes synchronously
        byte[] pngBytes = createTinyPngBytes(64, 32);
        ImageElement img = controller.importImageBytesSync(pngBytes, "sample.png");
        assertNotNull(img);
        assertEquals(3, slide.getElementCount());

        // Synchronous save & dirty tracking
        assertTrue(session.isDirty());
        Path savedPath = tempDir.resolve("workflow-test.ssp");
        assertTrue(controller.savePresentationSync(savedPath, null));
        assertFalse(session.isDirty());
        assertTrue(Files.exists(savedPath));
        assertEquals(savedPath, session.getFilePath());

        // Undo makes it dirty again, redo returns to saved state
        controller.undo();
        assertTrue(session.isDirty());
        controller.redo();
        assertFalse(session.isDirty());

        session.close();
    }

    @Test
    void mainFramePanelsPaintCleanlyAndInspectorSwitchesContext() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires non-headless AWT environment");

        runOnEdt(() -> {
            UiTheme.installGlobalDefaults();
            DocumentSession session = new DocumentSession(new Presentation("UI Render Test"), null);
            AppController controller = new AppController(session);
            MainFrame frame = new MainFrame(controller);
            try {
                assertEquals("SlideShow - UI Render Test", frame.getTitle());

                Slide slide = session.getCurrentSlide();
                TextElement text = ElementFactory.createText(60, 40, 300, 80, "Hello 幻灯片", TextStyle.defaultStyle());
                ShapeElement shape = ElementFactory.createRectangle(120, 160, 180, 100);
                LineElement line = ElementFactory.createLine(400, 160, 620, 260);
                ImageElement img = controller.importImageBytesSync(createTinyPngBytes(40, 40), "icon.png");

                session.getCommandManager().execute(new AddElementCommand(session.getPresentation(), slide, text));
                session.getCommandManager().execute(new AddElementCommand(session.getPresentation(), slide, shape));
                session.getCommandManager().execute(new AddElementCommand(session.getPresentation(), slide, line));
                assertTrue(frame.getTitle().endsWith(" *"));

                PropertyInspectorPanel inspector = frame.getPropertyInspectorPanel();
                session.getSelectionModel().clearElementSelection();
                assertEquals(PropertyInspectorPanel.CARD_SLIDE, inspector.getActiveCardName());

                session.getSelectionModel().selectElement(text);
                assertEquals(PropertyInspectorPanel.CARD_TEXT, inspector.getActiveCardName());

                session.getSelectionModel().selectElement(shape);
                assertEquals(PropertyInspectorPanel.CARD_SHAPE, inspector.getActiveCardName());

                session.getSelectionModel().selectElement(line);
                assertEquals(PropertyInspectorPanel.CARD_LINE, inspector.getActiveCardName());

                session.getSelectionModel().selectElement(img);
                assertEquals(PropertyInspectorPanel.CARD_IMAGE, inspector.getActiveCardName());

                // ActionRegistry enabled states
                ActionRegistry actions = frame.getActionRegistry();
                assertFalse(actions.deleteSlideAction.isEnabled(), "Delete slide disabled when only 1 slide");
                assertTrue(actions.undoAction.isEnabled());
                assertTrue(String.valueOf(actions.undoAction.getValue(Action.NAME)).startsWith("撤销"));
                assertTrue(actions.copyAction.isEnabled());
                assertTrue(actions.deleteElementAction.isEnabled());

                session.getSelectionModel().toggle(shape);
                assertEquals(PropertyInspectorPanel.CARD_GROUP, inspector.getActiveCardName());
                assertTrue(actions.copyAction.isEnabled());
                assertTrue(actions.deleteElementAction.isEnabled());
                assertFalse(actions.bringToFrontAction.isEnabled());
                paintComponentToImage(inspector, 245, 560);
                var buttons = new java.util.ArrayList<javax.swing.JButton>();
                collectButtons(inspector, buttons);
                var alignButtons = buttons.stream().filter(button -> java.util.Set.of(
                        "左对齐", "水平居中", "右对齐", "顶对齐", "垂直居中", "底对齐")
                        .contains(String.valueOf(button.getText()))).toList();
                assertEquals(6, alignButtons.size());
                for (var button : alignButtons) {
                    var bounds = SwingUtilities.convertRectangle(button.getParent(), button.getBounds(), inspector);
                    assertTrue(bounds.x >= 0 && bounds.getMaxX() <= inspector.getWidth(), button.getText());
                }
                alignButtons.getFirst().doClick();
                assertEquals(shape.getX(), img.getX());
                controller.undo();

                controller.addBlankSlide();
                assertTrue(actions.deleteSlideAction.isEnabled(), "Delete slide enabled when >= 2 slides");
                assertEquals(2, frame.getSlideListPanel().getDisplayedSlideCount());
                controller.selectSlide(0);

                // Paint canvas (with grid + selection + drag preview), slide list, and inspector onto BufferedImages
                SlideCanvasPanel canvas = frame.getSlideCanvasPanel();
                session.getSelectionModel().setGridVisible(true);
                session.getSelectionModel().selectElement(shape);
                paintComponentToImage(canvas, 900, 560);

                // Paint while DragSession is active (verifying excluded element + preview rendering)
                DragSession moveDrag = DragSession.forMove(shape, new Point2D.Double(150, 180));
                moveDrag.updateMove(new Point2D.Double(210, 220));
                canvas.setDragSession(moveDrag);
                paintComponentToImage(canvas, 900, 560);
                canvas.setDragSession(null);

                SlideListPanel slideList = frame.getSlideListPanel();
                paintComponentToImage(slideList, 214, 560);
                assertAllButtonsVisibleWithin(slideList, 5);
                paintComponentToImage(slideList, 180, 560);
                assertAllButtonsVisibleWithin(slideList, 5);
                paintComponentToImage(inspector, 280, 560);
            } finally {
                frame.dispose();
                session.close();
            }
        });
    }

    @Test
    void sidebarAppliesLocalChangesAndTracksSelectionAcrossUndoAndOpen(@TempDir Path tempDir) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires non-headless AWT environment");
        runOnEdt(() -> {
            var original = new Presentation();
            for (int i = 1; i < 1000; i++) {
                original.addBlankSlide();
            }
            try (var session = new DocumentSession(original, null)) {
                var controller = new AppController(session);
                var frame = new MainFrame(controller, tempDir);
                try {
                    var sidebar = frame.getSlideListPanel();
                    var scroll = (JScrollPane) ((java.awt.BorderLayout) sidebar.getLayout())
                            .getLayoutComponent(java.awt.BorderLayout.CENTER);
                    var list = (JList<?>) scroll.getViewport().getView();
                    var events = new java.util.ArrayList<ListDataEvent>();
                    list.getModel().addListDataListener(new ListDataListener() {
                        public void intervalAdded(ListDataEvent e) { events.add(e); }
                        public void intervalRemoved(ListDataEvent e) { events.add(e); }
                        public void contentsChanged(ListDataEvent e) { events.add(e); }
                    });
                    controller.selectSlide(500);
                    controller.addBlankSlide();
                    assertEquals(1, events.size());
                    assertEquals(501, events.getFirst().getIndex0());
                    assertEquals(501, events.getFirst().getIndex1());
                    Slide inserted = session.getCurrentSlide();
                    assertEquals(inserted, list.getSelectedValue());
                    controller.moveCurrentSlideUp();
                    assertEquals(500, list.getSelectedIndex());
                    assertEquals(inserted, list.getSelectedValue());
                    controller.deleteCurrentSlide();
                    assertEquals(session.getCurrentSlide(), list.getSelectedValue());
                    controller.undo();
                    assertEquals(inserted, list.getSelectedValue());
                    assertTrue(events.size() <= 5);
                    session.replacePresentation(new Presentation(), null);
                    original.addBlankSlide();
                    assertEquals(1, list.getModel().getSize());
                    assertEquals(session.getCurrentSlide(), list.getSelectedValue());
                } finally {
                    frame.dispose();
                }
            }
        });
    }

    @Test
    void inlineTextEditCommitCancelAndShortcutIsolation() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires non-headless AWT environment");

        runOnEdt(() -> {
            DocumentSession session = new DocumentSession(new Presentation("Inline Edit Test"), null);
            AppController controller = new AppController(session);
            MainFrame frame = new MainFrame(controller);
            try {
                Slide slide = session.getCurrentSlide();
                TextElement textEl = ElementFactory.createText(
                        80, 80, 320, 90, "Original Text", TextStyle.defaultStyle());
                session.getCommandManager().execute(new AddElementCommand(session.getPresentation(), slide, textEl));
                session.getSelectionModel().selectElement(textEl);

                SlideCanvasPanel canvas = frame.getSlideCanvasPanel();
                canvas.setSize(800, 500);
                canvas.doLayout();
                ActionRegistry actions = frame.getActionRegistry();

                int undoCountBeforeEdit = session.getCommandManager().getUndoCount();

                // 1. Begin inline edit and verify shortcut isolation
                canvas.beginInlineTextEdit(textEl);
                assertTrue(canvas.isInlineEditing());
                assertTrue(controller.isInlineEditing());
                JTextArea editor = canvas.getInlineTextArea();
                assertNotNull(editor);

                // Verify WHEN_FOCUSED bindings exist on the inline JTextArea
                int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
                assertNotNull(editor.getInputMap(JComponent.WHEN_FOCUSED)
                        .get(KeyStroke.getKeyStroke(KeyEvent.VK_Z, menuMask)));
                assertNotNull(editor.getInputMap(JComponent.WHEN_FOCUSED)
                        .get(KeyStroke.getKeyStroke(KeyEvent.VK_Y, menuMask)));
                assertNotNull(editor.getInputMap(JComponent.WHEN_FOCUSED)
                        .get(KeyStroke.getKeyStroke(KeyEvent.VK_C, menuMask)));
                assertNotNull(editor.getInputMap(JComponent.WHEN_FOCUSED)
                        .get(KeyStroke.getKeyStroke(KeyEvent.VK_V, menuMask)));
                assertNotNull(editor.getInputMap(JComponent.WHEN_FOCUSED)
                        .get(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0)));
                assertNotNull(editor.getInputMap(JComponent.WHEN_FOCUSED)
                        .get(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0)));
                assertNotNull(editor.getInputMap(JComponent.WHEN_FOCUSED)
                        .get(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, menuMask)));

                // Triggering canvas/global actions while inline editing must NOT delete/copy/undo the canvas element
                actions.deleteElementAction.actionPerformed(new ActionEvent(frame, ActionEvent.ACTION_PERFORMED, "del"));
                actions.copyAction.actionPerformed(new ActionEvent(frame, ActionEvent.ACTION_PERFORMED, "copy"));
                actions.undoAction.actionPerformed(new ActionEvent(frame, ActionEvent.ACTION_PERFORMED, "undo"));
                assertEquals(1, slide.getElementCount(), "Element must not be deleted during inline text edit");
                assertFalse(session.getClipboardModel().hasContent(), "Canvas clipboard must not be touched");
                assertEquals(undoCountBeforeEdit, session.getCommandManager().getUndoCount(),
                        "Canvas undo stack must not be touched during inline edit");

                // 2. Typing and triggering inline undo only affects JTextArea text, not canvas CommandManager
                editor.setText("Temporary Draft");
                Action inlineUndo = editor.getActionMap().get("inline-undo");
                assertNotNull(inlineUndo);
                inlineUndo.actionPerformed(new ActionEvent(editor, ActionEvent.ACTION_PERFORMED, "inline-undo"));
                assertEquals(undoCountBeforeEdit, session.getCommandManager().getUndoCount());

                // 3. Esc cancels edit and preserves original model text with zero command history mutation
                editor.setText("Should Be Discarded");
                Action inlineCancel = editor.getActionMap().get("inline-cancel");
                assertNotNull(inlineCancel);
                inlineCancel.actionPerformed(new ActionEvent(editor, ActionEvent.ACTION_PERFORMED, "inline-cancel"));
                assertFalse(canvas.isInlineEditing());
                assertEquals("Original Text", textEl.getText());
                assertEquals(undoCountBeforeEdit, session.getCommandManager().getUndoCount());

                // 4. Re-open, edit, and commit via Ctrl+Enter -> creates 1 reversible UpdateTextCommand
                canvas.beginInlineTextEdit(textEl);
                JTextArea editor2 = canvas.getInlineTextArea();
                editor2.setText("Committed 新文本");
                Action inlineCommit = editor2.getActionMap().get("inline-commit");
                assertNotNull(inlineCommit);
                inlineCommit.actionPerformed(new ActionEvent(editor2, ActionEvent.ACTION_PERFORMED, "inline-commit"));
                assertFalse(canvas.isInlineEditing());
                assertEquals("Committed 新文本", textEl.getText());
                assertEquals(undoCountBeforeEdit + 1, session.getCommandManager().getUndoCount());

                // Undo restores original text
                controller.undo();
                assertEquals("Original Text", textEl.getText());
                controller.redo();
                assertEquals("Committed 新文本", textEl.getText());
            } finally {
                frame.dispose();
                session.close();
            }
        });
    }

    private static void paintComponentToImage(JComponent component, int width, int height) {
        component.setSize(width, height);
        layoutRecursively(component);
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            component.printAll(g2);
        } finally {
            g2.dispose();
        }
    }

    private static void layoutRecursively(java.awt.Container container) {
        container.doLayout();
        for (java.awt.Component child : container.getComponents()) {
            if (child instanceof java.awt.Container childContainer) {
                layoutRecursively(childContainer);
            }
        }
    }

    private static void assertAllButtonsVisibleWithin(JComponent root, int expectedButtonCount) {
        java.util.List<javax.swing.JButton> buttons = new java.util.ArrayList<>();
        collectButtons(root, buttons);
        assertEquals(expectedButtonCount, buttons.size(), "Unexpected quick-action button count");
        for (javax.swing.JButton btn : buttons) {
            java.awt.Rectangle inRoot = SwingUtilities.convertRectangle(
                    btn.getParent(), btn.getBounds(), root);
            assertTrue(inRoot.width > 16 && inRoot.height > 16,
                    "Button too small: " + btn.getText() + " -> " + inRoot);
            assertTrue(inRoot.x >= 0 && inRoot.y >= 0
                            && inRoot.x + inRoot.width <= root.getWidth()
                            && inRoot.y + inRoot.height <= root.getHeight(),
                    "Button clipped outside root (" + root.getWidth() + "x" + root.getHeight() + "): "
                            + btn.getToolTipText() + " -> " + inRoot);
        }
    }

    private static void collectButtons(java.awt.Container container, java.util.List<javax.swing.JButton> out) {
        for (java.awt.Component c : container.getComponents()) {
            if (c instanceof javax.swing.JScrollBar) {
                continue;
            }
            if (c instanceof javax.swing.JButton btn) {
                out.add(btn);
            } else if (c instanceof java.awt.Container child) {
                collectButtons(child, out);
            }
        }
    }

    private static byte[] createTinyPngBytes(int width, int height) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setColor(new Color(0x25, 0x63, 0xEB));
            g2.fillRect(0, 0, width, height);
        } finally {
            g2.dispose();
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void runOnEdt(ThrowingRunnable task) throws Exception {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        if (failure.get() != null) {
            if (failure.get() instanceof Exception e) {
                throw e;
            }
            if (failure.get() instanceof Error err) {
                throw err;
            }
            throw new RuntimeException(failure.get());
        }
    }
}
