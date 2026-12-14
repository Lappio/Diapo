package com.slideshow.view;

import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.SelectionListener;
import com.slideshow.editor.SelectionModel;
import com.slideshow.editor.SessionListener;
import com.slideshow.model.ImageElement;
import com.slideshow.model.LineElement;
import com.slideshow.model.Presentation;
import com.slideshow.model.PresentationListener;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.SlideElement;
import com.slideshow.model.TextElement;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.geom.Rectangle2D;
import java.util.Objects;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;

/**
 * Bottom status bar displaying current page index, selected element summary,
 * transient status feedback, alignment grid toggle, and canvas zoom controls (25%–250% + Fit).
 */
public final class StatusBarPanel extends JPanel {
    private static final int MIN_ZOOM_PCT = 25;
    private static final int MAX_ZOOM_PCT = 250;

    private final DocumentSession session;
    private final JLabel pageLabel;
    private final JLabel selectionLabel;
    private final JLabel statusMessageLabel;
    private final JCheckBox gridCheckBox;
    private final JSlider zoomSlider;
    private final JLabel zoomPercentLabel;
    private final JButton fitButton;

    private Presentation observedPresentation;
    private boolean updatingUi = false;

    private final PresentationListener presentationListener = new PresentationListener() {
        @Override
        public void onPresentationChanged(Presentation p) {
            refreshFromModel();
        }
    };

    private final SelectionListener selectionListener = new SelectionListener() {
        @Override
        public void onSelectionChanged() {
            refreshFromModel();
        }
    };

    private final SessionListener sessionListener = new SessionListener() {
        @Override
        public void onPresentationReplaced(DocumentSession s, Presentation oldP, Presentation newP) {
            attachPresentationListener(newP);
            refreshFromModel();
        }
    };

    public StatusBarPanel(DocumentSession session) {
        this.session = Objects.requireNonNull(session, "session must not be null");

        setLayout(new BorderLayout(8, 0));
        setBackground(UiTheme.STATUS_BG);
        setPreferredSize(new Dimension(800, 36));
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_COLOR),
                BorderFactory.createEmptyBorder(5, 12, 3, 12)));

        // Left info group
        JPanel leftPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        leftPanel.setOpaque(false);

        pageLabel = new JLabel("第 1 / 1 页");
        pageLabel.setFont(UiTheme.UI_FONT_BOLD);
        pageLabel.setForeground(UiTheme.TEXT_PRIMARY);

        JLabel sep1 = new JLabel("·");
        sep1.setForeground(UiTheme.BORDER_COLOR);

        selectionLabel = new JLabel("未选中元素");
        selectionLabel.setFont(UiTheme.UI_FONT_SMALL);
        selectionLabel.setForeground(UiTheme.TEXT_SECONDARY);

        JLabel sep2 = new JLabel("·");
        sep2.setForeground(UiTheme.BORDER_COLOR);

        statusMessageLabel = new JLabel("就绪");
        statusMessageLabel.setFont(UiTheme.UI_FONT_SMALL);
        statusMessageLabel.setForeground(UiTheme.TEXT_MUTED);

        leftPanel.add(pageLabel);
        leftPanel.add(sep1);
        leftPanel.add(selectionLabel);
        leftPanel.add(sep2);
        leftPanel.add(statusMessageLabel);

        // Right view controls
        JPanel rightPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 1));
        rightPanel.setOpaque(false);

        gridCheckBox = new JCheckBox("显示网格");
        gridCheckBox.setFont(UiTheme.UI_FONT_SMALL);
        gridCheckBox.setForeground(UiTheme.TEXT_SECONDARY);
        gridCheckBox.setOpaque(false);
        gridCheckBox.setFocusPainted(false);
        gridCheckBox.addActionListener(e -> {
            if (!updatingUi) {
                session.getSelectionModel().setGridVisible(gridCheckBox.isSelected());
            }
        });

        zoomSlider = new JSlider(MIN_ZOOM_PCT, MAX_ZOOM_PCT, 100);
        zoomSlider.setOpaque(false);
        zoomSlider.setPreferredSize(new Dimension(120, 20));
        zoomSlider.setToolTipText("画布缩放比例 (25% - 250%)");
        zoomSlider.addChangeListener(e -> {
            if (!updatingUi) {
                double scale = zoomSlider.getValue() / 100.0;
                session.getSelectionModel().setZoomScale(scale);
            }
        });

        zoomPercentLabel = new JLabel("100%");
        zoomPercentLabel.setFont(UiTheme.UI_FONT_SMALL);
        zoomPercentLabel.setForeground(UiTheme.TEXT_PRIMARY);
        zoomPercentLabel.setPreferredSize(new Dimension(40, 20));

        fitButton = new JButton("适应窗口");
        fitButton.setFont(UiTheme.UI_FONT_SMALL);
        fitButton.setFocusPainted(false);
        fitButton.setMargin(new java.awt.Insets(1, 7, 1, 7));
        fitButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        fitButton.addActionListener(e -> session.getSelectionModel().setFitToWindow(true));

        rightPanel.add(gridCheckBox);
        rightPanel.add(zoomSlider);
        rightPanel.add(zoomPercentLabel);
        rightPanel.add(fitButton);

        add(leftPanel, BorderLayout.WEST);
        add(rightPanel, BorderLayout.EAST);

        attachPresentationListener(session.getPresentation());
        session.addListener(sessionListener);
        session.getSelectionModel().addListener(selectionListener);

        refreshFromModel();
    }

    public void dispose() {
        if (observedPresentation != null) {
            observedPresentation.removeListener(presentationListener);
            observedPresentation = null;
        }
        session.removeListener(sessionListener);
        session.getSelectionModel().removeListener(selectionListener);
    }

    public void setStatusMessage(String message) {
        statusMessageLabel.setText(message == null || message.isBlank() ? "就绪" : message);
    }

    public void refreshFromModel() {
        updatingUi = true;
        try {
            Presentation presentation = session.getPresentation();
            SelectionModel selection = session.getSelectionModel();

            int current = selection.getCurrentSlideIndex() + 1;
            int total = presentation.getSlideCount();
            pageLabel.setText("第 " + current + " / " + total + " 页");

            Optional<SlideElement> selectedOpt = selection.getSelectedElement(presentation);
            if (selection.getSelectedIds().size() > 1) {
                selectionLabel.setText("已选 " + selection.getSelectedIds().size() + " 个元素");
            } else if (selectedOpt.isEmpty()) {
                selectionLabel.setText("未选中元素");
            } else {
                selectionLabel.setText(describeElement(selectedOpt.get()));
            }

            gridCheckBox.setSelected(selection.isGridVisible());
            int pct = (int) Math.round(selection.getZoomScale() * 100.0);
            int clampedPct = Math.max(MIN_ZOOM_PCT, Math.min(MAX_ZOOM_PCT, pct));
            zoomSlider.setValue(clampedPct);
            zoomPercentLabel.setText(pct + "%");
            fitButton.setForeground(selection.isFitToWindow() ? UiTheme.ACCENT : UiTheme.TEXT_PRIMARY);
        } finally {
            updatingUi = false;
        }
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

    private static String describeElement(SlideElement element) {
        if (element instanceof LineElement line) {
            return String.format(
                    "直线 (%.0f, %.0f) → (%.0f, %.0f)",
                    line.getX1(), line.getY1(), line.getX2(), line.getY2());
        }
        String typeName;
        if (element instanceof TextElement) {
            typeName = "文本框";
        } else if (element instanceof ShapeElement shape) {
            typeName = switch (shape.getShapeType()) {
                case RECTANGLE -> "矩形";
                case CIRCLE -> "正圆";
                case ELLIPSE -> "椭圆";
            };
        } else if (element instanceof ImageElement) {
            typeName = "图片";
        } else {
            typeName = "元素";
        }
        Rectangle2D b = element.getBounds();
        return String.format("%s (%.0f, %.0f | %.0f × %.0f)", typeName, b.getX(), b.getY(), b.getWidth(), b.getHeight());
    }
}
