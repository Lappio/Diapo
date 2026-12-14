package com.slideshow.view;

import com.slideshow.controller.AppController;
import com.slideshow.controller.CanvasInteractionHost;
import com.slideshow.controller.CanvasPointerEvent;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.DragSession;
import com.slideshow.editor.SelectionListener;
import com.slideshow.editor.SelectionModel;
import com.slideshow.editor.SessionListener;
import com.slideshow.geometry.HitTester;
import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.geometry.ViewportTransform;
import com.slideshow.model.LineElement;
import com.slideshow.model.Presentation;
import com.slideshow.model.PresentationListener;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import com.slideshow.render.EditorOverlayRenderer;
import com.slideshow.render.RenderContext;
import com.slideshow.render.SlideRenderer;
import com.slideshow.render.TextRenderer;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.font.TextAttribute;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.text.DefaultEditorKit;
import javax.swing.undo.UndoManager;

/**
 * Interactive center slide editing canvas implementing {@link CanvasInteractionHost}.
 *
 * <p>Uses {@link ViewportTransform} as the single coordinate source of truth, renders the slide
 * with {@link SlideRenderer}, renders editor overlays and live {@link DragSession} previews with
 * {@link EditorOverlayRenderer}, routes pointer events to the active {@link com.slideshow.controller.CanvasTool},
 * and hosts an isolated inline {@link JTextArea} editor for {@link TextElement}s.
 */
public final class SlideCanvasPanel extends JPanel implements CanvasInteractionHost {
    public static final double CANVAS_PADDING = 28.0;

    private final AppController controller;
    private final DocumentSession session;
    private final SlideRenderer slideRenderer = new SlideRenderer();
    private final EditorOverlayRenderer overlayRenderer = new EditorOverlayRenderer();
    private final HitTester hitTester = new HitTester();
    private final JPopupMenu canvasContextMenu;

    private ViewportTransform viewportTransform = ViewportTransform.identity();
    private DragSession dragSession;
    private Presentation observedPresentation;

    // Inline text editing state
    private TextElement inlineEditingElement;
    private JTextArea inlineTextArea;
    private UndoManager inlineUndoManager;
    private boolean endingInlineEdit = false;
    private boolean syncingZoom = false;

    private final PresentationListener presentationListener = new PresentationListener() {
        @Override
        public void onPresentationChanged(Presentation p) {
            repaint();
        }
    };

    private final SelectionListener selectionListener = new SelectionListener() {
        @Override
        public void onSlideSelected(int slideIndex) {
            if (isInlineEditing()) {
                commitInlineTextEdit();
            }
            cancelActiveDrag();
            repaint();
        }

        @Override
        public void onElementSelected(String elementId) {
            if (isInlineEditing()
                    && (elementId == null || !elementId.equals(inlineEditingElement.getId()))) {
                commitInlineTextEdit();
            }
            repaint();
        }

        @Override
        public void onViewSettingsChanged(double zoomScale, boolean fitToWindow, boolean gridVisible) {
            if (syncingZoom) {
                return;
            }
            updateViewportTransform();
            repositionInlineEditor();
            revalidate();
            repaint();
        }
    };

    private final SessionListener sessionListener = new SessionListener() {
        @Override
        public void onPresentationReplaced(DocumentSession s, Presentation oldP, Presentation newP) {
            cancelInlineTextEdit();
            cancelActiveDrag();
            attachPresentationListener(newP);
            updateViewportTransform();
            revalidate();
            repaint();
        }
    };

    public SlideCanvasPanel(AppController controller, ActionRegistry actions) {
        this.controller = Objects.requireNonNull(controller, "controller must not be null");
        this.session = controller.getSession();
        Objects.requireNonNull(actions, "actions must not be null");

        setLayout(null);
        setBackground(UiTheme.CANVAS_BG);
        setOpaque(true);
        setFocusable(true);
        setDoubleBuffered(true);

        this.canvasContextMenu = buildContextMenu(actions);

        installMouseHandlers();
        installKeyboardBindings();

        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                updateViewportTransform();
                repositionInlineEditor();
                repaint();
            }
        });

        controller.setInlineEditHooks(
                this::isInlineEditing,
                this::commitInlineTextEdit,
                this::beginInlineTextEdit);
        controller.setCancelActiveDragCallback(this::cancelActiveDrag);

        attachPresentationListener(session.getPresentation());
        session.addListener(sessionListener);
        session.getSelectionModel().addListener(selectionListener);
        updateViewportTransform();
    }

    public void dispose() {
        cancelInlineTextEdit();
        if (observedPresentation != null) {
            observedPresentation.removeListener(presentationListener);
            observedPresentation = null;
        }
        session.removeListener(sessionListener);
        session.getSelectionModel().removeListener(selectionListener);
    }

    // -------------------------------------------------------------------------
    // CanvasInteractionHost implementation
    // -------------------------------------------------------------------------

    @Override
    public DocumentSession getSession() {
        return session;
    }

    @Override
    public ViewportTransform getViewportTransform() {
        updateViewportTransform();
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
        repaint();
    }

    @Override
    public void switchToSelectTool() {
        controller.switchToSelectTool();
    }

    @Override
    public ShapeStyle getActiveShapeStyle() {
        return controller.getActiveShapeStyle();
    }

    @Override
    public ShapeStyle getActiveLineStyle() {
        return controller.getActiveLineStyle();
    }

    @Override
    public TextStyle getActiveTextStyle() {
        return controller.getActiveTextStyle();
    }

    // -------------------------------------------------------------------------
    // Inline Text Editing (with strict shortcut isolation)
    // -------------------------------------------------------------------------

    public boolean isInlineEditing() {
        return inlineEditingElement != null && inlineTextArea != null;
    }

    public JTextArea getInlineTextArea() {
        return inlineTextArea;
    }

    public TextElement getInlineEditingElement() {
        return inlineEditingElement;
    }

    @Override
    public void beginInlineTextEdit(TextElement textElement) {
        Objects.requireNonNull(textElement, "textElement must not be null");
        if (isInlineEditing()) {
            if (inlineEditingElement.getId().equals(textElement.getId())) {
                inlineTextArea.requestFocusInWindow();
                return;
            }
            commitInlineTextEdit();
        }

        updateViewportTransform();
        this.inlineEditingElement = textElement;
        this.endingInlineEdit = false;

        JTextArea area = new JTextArea(textElement.getText());
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(true);
        area.setBackground(new Color(255, 255, 255, 238));
        area.setCaretColor(UiTheme.TEXT_PRIMARY);
        area.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.ACCENT, 2),
                BorderFactory.createEmptyBorder(2, 4, 2, 4)));

        applyInlineFontStyle(area, textElement.getTextStyle());

        UndoManager undoManager = new UndoManager();
        area.getDocument().addUndoableEditListener(undoManager);
        this.inlineUndoManager = undoManager;

        installInlineEditorKeyBindings(area, undoManager);

        area.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                if (!endingInlineEdit && isInlineEditing()) {
                    commitInlineTextEdit();
                }
            }
        });

        this.inlineTextArea = area;
        add(area);
        repositionInlineEditor();
        revalidate();
        repaint();
        area.requestFocusInWindow();
        area.setCaretPosition(area.getText().length());
    }

    public void commitInlineTextEdit() {
        if (!isInlineEditing() || endingInlineEdit) {
            return;
        }
        endingInlineEdit = true;
        TextElement target = this.inlineEditingElement;
        String editedText = this.inlineTextArea.getText();
        teardownInlineEditor();
        controller.commitTextEdit(target, editedText);
        requestFocusInWindow();
        repaint();
    }

    public void cancelInlineTextEdit() {
        if (!isInlineEditing() || endingInlineEdit) {
            return;
        }
        endingInlineEdit = true;
        teardownInlineEditor();
        requestFocusInWindow();
        repaint();
    }

    private void teardownInlineEditor() {
        if (inlineTextArea != null) {
            remove(inlineTextArea);
            inlineTextArea = null;
        }
        inlineEditingElement = null;
        inlineUndoManager = null;
        endingInlineEdit = false;
        revalidate();
    }

    private void installInlineEditorKeyBindings(JTextArea area, UndoManager undoManager) {
        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        InputMap im = area.getInputMap(JComponent.WHEN_FOCUSED);
        javax.swing.ActionMap am = area.getActionMap();

        // Commit on Ctrl+Enter
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, menuMask), "inline-commit");
        am.put("inline-commit", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                commitInlineTextEdit();
            }
        });

        // Cancel on Escape (restores original model text with zero command history mutation)
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "inline-cancel");
        am.put("inline-cancel", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                cancelInlineTextEdit();
            }
        });

        // Isolate Ctrl+Z / Ctrl+Y so they undo/redo text inside JTextArea and NEVER trigger canvas undo/redo
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, menuMask), "inline-undo");
        am.put("inline-undo", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (undoManager.canUndo()) {
                    undoManager.undo();
                }
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_Y, menuMask), "inline-redo");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, menuMask | InputEvent.SHIFT_DOWN_MASK), "inline-redo");
        am.put("inline-redo", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (undoManager.canRedo()) {
                    undoManager.redo();
                }
            }
        });

        // Explicitly bind standard text-editing keys at WHEN_FOCUSED so menu accelerators cannot intercept them
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_C, menuMask), DefaultEditorKit.copyAction);
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_V, menuMask), DefaultEditorKit.pasteAction);
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_X, menuMask), DefaultEditorKit.cutAction);
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_A, menuMask), DefaultEditorKit.selectAllAction);
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), DefaultEditorKit.deleteNextCharAction);
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0), DefaultEditorKit.deletePrevCharAction);
    }

    private void applyInlineFontStyle(JTextArea area, TextStyle style) {
        String family = TextRenderer.resolveFontFamily(style.getFontFamily());
        float scaledSize = (float) Math.max(9.0, style.getFontSize() * viewportTransform.getZoomScale());
        Map<TextAttribute, Object> attrs = new HashMap<>();
        attrs.put(TextAttribute.FAMILY, family);
        attrs.put(TextAttribute.SIZE, scaledSize);
        attrs.put(TextAttribute.WEIGHT, style.isBold() ? TextAttribute.WEIGHT_BOLD : TextAttribute.WEIGHT_REGULAR);
        attrs.put(TextAttribute.POSTURE, style.isItalic() ? TextAttribute.POSTURE_OBLIQUE : TextAttribute.POSTURE_REGULAR);
        if (style.isUnderline()) {
            attrs.put(TextAttribute.UNDERLINE, TextAttribute.UNDERLINE_ON);
        }
        if (style.isStrikethrough()) {
            attrs.put(TextAttribute.STRIKETHROUGH, TextAttribute.STRIKETHROUGH_ON);
        }
        area.setFont(new Font(attrs));
        area.setForeground(style.getColor());
    }

    private void repositionInlineEditor() {
        if (!isInlineEditing()) {
            return;
        }
        Rectangle2D screenRect = viewportTransform.worldToScreen(inlineEditingElement.getBounds());
        int x = (int) Math.floor(screenRect.getX());
        int y = (int) Math.floor(screenRect.getY());
        int w = Math.max(80, (int) Math.ceil(screenRect.getWidth()));
        int h = Math.max(36, (int) Math.ceil(screenRect.getHeight()));
        inlineTextArea.setBounds(x, y, w, h);
        applyInlineFontStyle(inlineTextArea, inlineEditingElement.getTextStyle());
    }

    public void cancelActiveDrag() {
        if (dragSession != null) {
            controller.getActiveTool().cancel(this);
            dragSession = null;
            repaint();
        }
    }

    // -------------------------------------------------------------------------
    // Viewport sizing & painting
    // -------------------------------------------------------------------------

    @Override
    public Dimension getPreferredSize() {
        Presentation presentation = session.getPresentation();
        SelectionModel selection = session.getSelectionModel();
        if (selection.isFitToWindow()) {
            if (getParent() instanceof javax.swing.JViewport) {
                // Let the viewport fill its extent. Its previous size can force spurious
                // scrollbars when the user shrinks a fit-to-window canvas.
                return new Dimension(0, 0);
            }
            return new Dimension(720, 440);
        }
        double zoom = selection.getZoomScale();
        int w = (int) Math.ceil(presentation.getSlideWidth() * zoom + 2.0 * CANVAS_PADDING);
        int h = (int) Math.ceil(presentation.getSlideHeight() * zoom + 2.0 * CANVAS_PADDING);
        if (getParent() != null) {
            w = Math.max(w, getParent().getWidth());
            h = Math.max(h, getParent().getHeight());
        }
        return new Dimension(w, h);
    }

    private void updateViewportTransform() {
        Presentation presentation = session.getPresentation();
        SelectionModel selection = session.getSelectionModel();
        int w = getWidth() > 0 ? getWidth() : 800;
        int h = getHeight() > 0 ? getHeight() : 500;

        if (selection.isFitToWindow()) {
            ViewportTransform fitted = ViewportTransform.fitToViewport(
                    presentation.getSlideWidth(),
                    presentation.getSlideHeight(),
                    w,
                    h,
                    CANVAS_PADDING);
            this.viewportTransform = fitted;
            syncingZoom = true;
            try {
                selection.syncFittedZoomScale(fitted.getZoomScale());
            } finally {
                syncingZoom = false;
            }
        } else {
            this.viewportTransform = ViewportTransform.centeredAtZoom(
                    presentation.getSlideWidth(),
                    presentation.getSlideHeight(),
                    w,
                    h,
                    selection.getZoomScale(),
                    CANVAS_PADDING);
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        updateViewportTransform();

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            // 1. Paint subtle drop shadow + border under the slide paper
            Rectangle2D slideBounds = viewportTransform.getSlideScreenBounds();
            paintSlideDropShadow(g2, slideBounds);

            // 2. Build RenderContext, excluding actively dragged or inline-edited element
            Presentation presentation = session.getPresentation();
            Slide slide = session.getCurrentSlide();
            RenderContext ctx = RenderContext.forPresentation(presentation, RenderContext.RenderMode.EDIT);

            boolean hidingDraggedTarget = dragSession != null
                    && !dragSession.isCancelled()
                    && dragSession.getTargetElementId() != null
                    && (dragSession.getMode() == DragSession.Mode.MOVE
                    || dragSession.getMode() == DragSession.Mode.RESIZE_BOX
                    || dragSession.getMode() == DragSession.Mode.RESIZE_LINE);
            if (hidingDraggedTarget && dragSession.getMode() == DragSession.Mode.MOVE) {
                // Translate copies in place in the paint order, never the live elements.
                Slide preview = new Slide(slide.getId(), slide.getBackgroundColor());
                for (SlideElement element : slide.getElements()) {
                    if (session.getSelectionModel().getSelectedIds().contains(element.getId())) {
                        element = element.snapshotCopy();
                        element.translate(dragSession.getDeltaX(), dragSession.getDeltaY());
                    }
                    preview.addElement(element);
                }
                slide = preview;
            } else if (hidingDraggedTarget) {
                ctx = ctx.withExcludedElementId(dragSession.getTargetElementId());
            } else if (isInlineEditing()) {
                ctx = ctx.withExcludedElementId(inlineEditingElement.getId());
            }

            // 3. Render slide via unified SlideRenderer
            slideRenderer.render(g2, slide, ctx, viewportTransform);

            // Crisp border around slide edge
            g2.setColor(UiTheme.BORDER_COLOR);
            g2.setStroke(new BasicStroke(1.0f));
            g2.draw(slideBounds);

            // 4. Optional alignment grid
            if (session.getSelectionModel().isGridVisible()) {
                overlayRenderer.renderGrid(g2, viewportTransform);
            }

            // 5. Render active DragSession preview OR selection handles
            if (dragSession != null && !dragSession.isCancelled() && dragSession.getMode() != DragSession.Mode.MOVE) {
                paintDragPreview(g2, dragSession, ctx);
            } else if (!isInlineEditing()) {
                var selected = session.getSelectionModel().selectedOn(slide);
                for (SlideElement element : selected) {
                    overlayRenderer.renderSelection(g2, element, viewportTransform, selected.size() == 1);
                }
                if (dragSession != null) {
                    overlayRenderer.renderGuides(g2, viewportTransform, dragSession.getSnap());
                }
            }
        } finally {
            g2.dispose();
        }
    }

    private void paintSlideDropShadow(Graphics2D g2, Rectangle2D slideBounds) {
        int[] spreads = { 8, 5, 2 };
        int[] alphas = { 12, 18, 24 };
        for (int i = 0; i < spreads.length; i++) {
            int s = spreads[i];
            g2.setColor(new Color(15, 23, 42, alphas[i]));
            g2.fill(new Rectangle2D.Double(
                    slideBounds.getX() - s / 2.0 + 1,
                    slideBounds.getY() + 2,
                    slideBounds.getWidth() + s,
                    slideBounds.getHeight() + s));
        }
    }

    private void paintDragPreview(Graphics2D g2, DragSession drag, RenderContext ctx) {
        switch (drag.getMode()) {
            case RESIZE_BOX, RESIZE_LINE -> {
                SlideElement orig = drag.getOriginalSnapshot();
                if (orig != null) {
                    SlideElement preview = orig.snapshotCopy();
                    if (preview instanceof LineElement line && drag.getPreviewLineEndpoints() != null) {
                        ResizeCalculator.LineEndpoints ep = drag.getPreviewLineEndpoints();
                        line.setEndpoints(ep.x1(), ep.y1(), ep.x2(), ep.y2());
                    } else if (drag.getPreviewBounds() != null) {
                        preview.setBounds(drag.getPreviewBounds());
                    }
                    Graphics2D pg = (Graphics2D) g2.create();
                    try {
                        pg.clip(viewportTransform.getSlideScreenBounds());
                        pg.transform(viewportTransform.getTransform());
                        SlideRenderer.applyRenderingHints(pg, true);
                        pg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
                        slideRenderer.renderElement(pg, preview, ctx);
                    } finally {
                        pg.dispose();
                    }
                }
                if (drag.getMode() == DragSession.Mode.RESIZE_LINE) {
                    if (drag.getPreviewLineEndpoints() != null) {
                        ShapeStyle lineStyle = drag.getOriginalSnapshot() instanceof LineElement l
                                ? l.getShapeStyle() : getActiveLineStyle();
                        overlayRenderer.renderLinePreview(g2, drag.getPreviewLineEndpoints(), lineStyle, viewportTransform);
                    }
                } else if (drag.getPreviewBounds() != null) {
                    overlayRenderer.renderBoxPreview(g2, drag.getPreviewBounds(), viewportTransform);
                }
            }
            case DRAW_SHAPE -> {
                if (drag.getDrawShapeType() != null && drag.getPreviewBounds() != null) {
                    overlayRenderer.renderShapePreview(
                            g2, drag.getDrawShapeType(), drag.getPreviewBounds(), getActiveShapeStyle(), viewportTransform);
                }
            }
            case DRAW_LINE -> {
                if (drag.getPreviewLineEndpoints() != null) {
                    overlayRenderer.renderLinePreview(
                            g2, drag.getPreviewLineEndpoints(), getActiveLineStyle(), viewportTransform);
                }
            }
            case MARQUEE, DRAW_TEXT -> {
                if (drag.getPreviewBounds() != null) {
                    overlayRenderer.renderBoxPreview(g2, drag.getPreviewBounds(), viewportTransform);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Input handlers
    // -------------------------------------------------------------------------

    private void installMouseHandlers() {
        MouseAdapter mouseHandler = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (isInlineEditing()) {
                    commitInlineTextEdit();
                }
                requestFocusInWindow();

                if (e.isPopupTrigger()) {
                    showCanvasPopup(e);
                    return;
                }
                if (SwingUtilities.isLeftMouseButton(e)) {
                    controller.getActiveTool().mousePressed(
                            SlideCanvasPanel.this, CanvasPointerEvent.fromMouseEvent(e));
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragSession != null) {
                    controller.getActiveTool().mouseDragged(
                            SlideCanvasPanel.this, CanvasPointerEvent.fromMouseEvent(e));
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showCanvasPopup(e);
                    return;
                }
                if (dragSession != null) {
                    controller.getActiveTool().mouseReleased(
                            SlideCanvasPanel.this, CanvasPointerEvent.fromMouseEvent(e));
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                if (!isInlineEditing()) {
                    controller.getActiveTool().mouseMoved(
                            SlideCanvasPanel.this, CanvasPointerEvent.fromMouseEvent(e));
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    controller.getActiveTool().mouseClicked(
                            SlideCanvasPanel.this, CanvasPointerEvent.fromMouseEvent(e));
                }
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                if (e.isControlDown()) {
                    double current = session.getSelectionModel().getZoomScale();
                    double factor = e.getWheelRotation() < 0 ? 1.1 : 1.0 / 1.1;
                    double next = Math.max(0.25, Math.min(2.5, current * factor));
                    session.getSelectionModel().setZoomScale(next);
                }
            }
        };

        addMouseListener(mouseHandler);
        addMouseMotionListener(mouseHandler);
        addMouseWheelListener(mouseHandler);
    }

    private void showCanvasPopup(MouseEvent e) {
        updateViewportTransform();
        Slide slide = session.getCurrentSlide();
        Optional<SlideElement> hit = hitTester.hitTestElement(
                slide, new Point2D.Double(e.getX(), e.getY()), viewportTransform);
        if (hit.isPresent()) {
            if (!session.getSelectionModel().getSelectedIds().contains(hit.get().getId())) {
                session.getSelectionModel().selectElement(hit.get());
            }
        } else {
            session.getSelectionModel().clearElementSelection();
        }
        canvasContextMenu.show(this, e.getX(), e.getY());
    }

    private void installKeyboardBindings() {
        InputMap im = getInputMap(JComponent.WHEN_FOCUSED);
        javax.swing.ActionMap am = getActionMap();

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_A, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()),
                "canvas-select-all");
        am.put("canvas-select-all", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                cancelActiveDrag();
                session.getSelectionModel().selectIds(session.getCurrentSlide().getElements().stream()
                        .map(SlideElement::getId).collect(Collectors.toSet()));
            }
        });

        bindNudge(im, am, KeyEvent.VK_LEFT, 0, -1, 0, "nudge-left");
        bindNudge(im, am, KeyEvent.VK_RIGHT, 0, 1, 0, "nudge-right");
        bindNudge(im, am, KeyEvent.VK_UP, 0, 0, -1, "nudge-up");
        bindNudge(im, am, KeyEvent.VK_DOWN, 0, 0, 1, "nudge-down");

        bindNudge(im, am, KeyEvent.VK_LEFT, InputEvent.SHIFT_DOWN_MASK, -10, 0, "nudge-left-fast");
        bindNudge(im, am, KeyEvent.VK_RIGHT, InputEvent.SHIFT_DOWN_MASK, 10, 0, "nudge-right-fast");
        bindNudge(im, am, KeyEvent.VK_UP, InputEvent.SHIFT_DOWN_MASK, 0, -10, "nudge-up-fast");
        bindNudge(im, am, KeyEvent.VK_DOWN, InputEvent.SHIFT_DOWN_MASK, 0, 10, "nudge-down-fast");

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "canvas-delete");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0), "canvas-delete");
        am.put("canvas-delete", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!isInlineEditing()) {
                    controller.deleteSelectedElement();
                }
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "canvas-escape");
        am.put("canvas-escape", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (isInlineEditing()) {
                    cancelInlineTextEdit();
                } else if (dragSession != null) {
                    cancelActiveDrag();
                } else if (controller.getActiveToolMode() != AppController.ToolMode.SELECT) {
                    controller.switchToSelectTool();
                } else {
                    session.getSelectionModel().clearElementSelection();
                }
            }
        });
    }

    private void bindNudge(
            InputMap im,
            javax.swing.ActionMap am,
            int keyCode,
            int modifiers,
            double dx,
            double dy,
            String key) {
        im.put(KeyStroke.getKeyStroke(keyCode, modifiers), key);
        am.put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!isInlineEditing()) {
                    controller.nudgeSelectedElement(dx, dy);
                }
            }
        });
    }

    private void attachPresentationListener(Presentation presentation) {
        if (observedPresentation != null) {
            observedPresentation.removeListener(presentationListener);
        }
        observedPresentation = presentation;
        if (observedPresentation != null) {
            observedPresentation.addListener(presentationListener);
        }
    }

    private static JPopupMenu buildContextMenu(ActionRegistry actions) {
        JPopupMenu menu = new JPopupMenu();
        menu.add(new JMenuItem(actions.copyAction));
        menu.add(new JMenuItem(actions.pasteAction));
        menu.add(new JMenuItem(actions.deleteElementAction));
        menu.addSeparator();
        menu.add(new JMenuItem(actions.bringToFrontAction));
        menu.add(new JMenuItem(actions.bringForwardAction));
        menu.add(new JMenuItem(actions.sendBackwardAction));
        menu.add(new JMenuItem(actions.sendToBackAction));
        menu.addSeparator();
        menu.add(new JMenuItem(actions.slideBackgroundAction));
        return menu;
    }
}
