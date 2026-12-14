package com.slideshow.view;

import com.slideshow.controller.AppController;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.SelectionListener;
import com.slideshow.editor.SessionListener;
import com.slideshow.model.Presentation;
import com.slideshow.model.PresentationListener;
import com.slideshow.model.Slide;
import com.slideshow.render.RenderCache;
import com.slideshow.render.RenderContext;
import com.slideshow.render.SlideRenderer;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.Objects;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

/**
 * Left sidebar displaying cached live slide thumbnails rendered via {@link SlideRenderer}
 * ({@link RenderContext.RenderMode#THUMBNAIL}), slide numbers, active highlight border,
 * right-click context menu, and quick slide management buttons.
 */
public final class SlideListPanel extends JPanel {
    public static final int THUMB_WIDTH = 152;
    public static final int THUMB_HEIGHT = 86;

    private final AppController controller;
    private final DocumentSession session;
    private final SlideRenderer slideRenderer = new SlideRenderer();
    // Each 2x ARGB preview is ~204 KiB. Keep less than 10 MiB of thumbnail pixels.
    private final RenderCache<Slide, BufferedImage> thumbnailCache = new RenderCache<>(48);

    private final DefaultListModel<Slide> listModel = new DefaultListModel<>();
    private final JList<Slide> slideList;
    private final JLabel headerCountLabel;
    private final JPopupMenu contextMenu;

    private Presentation observedPresentation;
    private boolean updatingSelection = false;

    private final PresentationListener presentationListener = new PresentationListener() {
        @Override
        public void onSlideAdded(Presentation p, Slide slide, int index) {
            updateList(() -> listModel.add(index, slide));
        }

        @Override
        public void onSlideRemoved(Presentation p, Slide slide, int oldIndex) {
            thumbnailCache.invalidate(slide);
            updateList(() -> listModel.remove(oldIndex));
        }

        @Override
        public void onSlideMoved(Presentation p, Slide slide, int oldIndex, int newIndex) {
            updateList(() -> {
                listModel.remove(oldIndex);
                listModel.add(newIndex, slide);
            });
        }

        @Override
        public void onSlideChanged(Presentation p, Slide slide) {
            thumbnailCache.invalidate(slide);
            int first = slideList.getFirstVisibleIndex();
            int last = slideList.getLastVisibleIndex();
            for (int row = first; row >= 0 && row <= last; row++) {
                if (listModel.get(row) == slide) {
                    slideList.repaint(slideList.getCellBounds(row, row));
                }
            }
        }

        @Override
        public void onPresentationChanged(Presentation p) {
            rebuildSlideList();
        }
    };

    private final SelectionListener selectionListener = new SelectionListener() {
        @Override
        public void onSlideSelected(int slideIndex) {
            syncListSelection(slideIndex);
        }
    };

    private final SessionListener sessionListener = new SessionListener() {
        @Override
        public void onPresentationReplaced(DocumentSession s, Presentation oldP, Presentation newP) {
            attachPresentationListener(newP);
            rebuildSlideList();
        }
    };

    public SlideListPanel(AppController controller, ActionRegistry actions) {
        this.controller = Objects.requireNonNull(controller, "controller must not be null");
        this.session = controller.getSession();
        Objects.requireNonNull(actions, "actions must not be null");

        setLayout(new BorderLayout());
        setBackground(UiTheme.PANEL_BG);
        setPreferredSize(new Dimension(214, 600));
        setMinimumSize(new Dimension(180, 200));
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, UiTheme.BORDER_COLOR));

        // Header
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(UiTheme.PANEL_BG);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(12, 16, 12, 16)));
        JLabel titleLabel = new JLabel("幻灯片");
        titleLabel.setFont(UiTheme.UI_FONT_BOLD);
        titleLabel.setForeground(UiTheme.TEXT_PRIMARY);
        headerCountLabel = new JLabel("1 页");
        headerCountLabel.setFont(UiTheme.UI_FONT_SMALL);
        headerCountLabel.setForeground(UiTheme.TEXT_MUTED);
        header.add(titleLabel, BorderLayout.WEST);
        header.add(headerCountLabel, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        // Context menu
        this.contextMenu = buildContextMenu(actions);

        // Slide list
        this.slideList = new JList<>(listModel);
        this.slideList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.slideList.setBackground(UiTheme.PANEL_BG);
        this.slideList.setCellRenderer(new SlideThumbnailRenderer());
        // The viewport supplies the width. Avoid measuring (and rendering) every slide on insert.
        this.slideList.setFixedCellWidth(1);
        this.slideList.setFixedCellHeight(THUMB_HEIGHT + 24);
        this.slideList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || updatingSelection) {
                return;
            }
            int idx = slideList.getSelectedIndex();
            if (idx >= 0) {
                controller.selectSlide(idx);
            }
        });
        this.slideList.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                handlePopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                handlePopup(e);
            }

            private void handlePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) {
                    return;
                }
                int idx = slideList.locationToIndex(e.getPoint());
                if (idx >= 0 && idx < listModel.size()) {
                    if (idx == slideList.getSelectedIndex()) {
                        controller.selectSlide(idx);
                    } else {
                        slideList.setSelectedIndex(idx);
                    }
                }
                contextMenu.show(slideList, e.getX(), e.getY());
            }
        });

        JScrollPane scrollPane = new JScrollPane(slideList);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.getViewport().setBackground(UiTheme.PANEL_BG);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        add(scrollPane, BorderLayout.CENTER);

        // Bottom quick buttons (2-row responsive GridLayout so all 5 actions stay fully visible even at min width 180px)
        JPanel bottomBar = new JPanel(new GridLayout(2, 1, 0, 4));
        bottomBar.setBackground(UiTheme.SURFACE_BG);
        bottomBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(9, 9, 9, 9)));

        JPanel row1 = new JPanel(new GridLayout(1, 2, 4, 0));
        row1.setOpaque(false);
        row1.add(createQuickButton(actions.newBlankSlideAction, "+ 新建", "新建空白页 (Ctrl+M)"));
        row1.add(createQuickButton(actions.duplicateSlideAction, "复制", "复制当前页"));

        JPanel row2 = new JPanel(new GridLayout(1, 3, 4, 0));
        row2.setOpaque(false);
        row2.add(createQuickButton(actions.deleteSlideAction, "删除", "删除当前页"));
        row2.add(createIconOnlyQuickButton(actions.moveSlideUpAction, "上移一页"));
        row2.add(createIconOnlyQuickButton(actions.moveSlideDownAction, "下移一页"));

        bottomBar.add(row1);
        bottomBar.add(row2);
        add(bottomBar, BorderLayout.SOUTH);

        attachPresentationListener(session.getPresentation());
        session.addListener(sessionListener);
        session.getSelectionModel().addListener(selectionListener);

        rebuildSlideList();
    }

    public void dispose() {
        if (observedPresentation != null) {
            observedPresentation.removeListener(presentationListener);
            observedPresentation = null;
        }
        session.removeListener(sessionListener);
        session.getSelectionModel().removeListener(selectionListener);
        thumbnailCache.clear();
    }

    public int getDisplayedSlideCount() {
        return listModel.getSize();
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

    private void rebuildSlideList() {
        thumbnailCache.clear();
        updateList(() -> {
            listModel.clear();
            listModel.addAll(session.getPresentation().getSlides());
        });
    }

    private void updateList(Runnable change) {
        // JList adjusts selection during inserts and removals. Never send those
        // intermediate indices back to the controller as user navigation.
        updatingSelection = true;
        try {
            change.run();
            headerCountLabel.setText(listModel.size() + " 页");
        } finally {
            updatingSelection = false;
        }
        syncListSelection(session.getSelectionModel().getCurrentSlideIndex());
    }

    private void syncListSelection(int slideIndex) {
        if (slideIndex < 0 || slideIndex >= listModel.size()) {
            return;
        }
        if (slideList.getSelectedIndex() == slideIndex) {
            return;
        }
        updatingSelection = true;
        try {
            slideList.setSelectedIndex(slideIndex);
            slideList.ensureIndexIsVisible(slideIndex);
        } finally {
            updatingSelection = false;
        }
    }

    private BufferedImage getOrRenderThumbnail(Slide slide) {
        return thumbnailCache.get(slide, target -> {
            RenderContext ctx = RenderContext.forPresentation(
                    session.getPresentation(), RenderContext.RenderMode.THUMBNAIL);
            return slideRenderer.renderToImage(target, ctx, THUMB_WIDTH * 2, THUMB_HEIGHT * 2);
        });
    }

    private static JPopupMenu buildContextMenu(ActionRegistry actions) {
        JPopupMenu menu = new JPopupMenu();
        menu.add(new JMenuItem(actions.newBlankSlideAction));
        menu.add(new JMenuItem(actions.duplicateSlideAction));
        menu.add(new JMenuItem(actions.deleteSlideAction));
        menu.addSeparator();
        menu.add(new JMenuItem(actions.moveSlideUpAction));
        menu.add(new JMenuItem(actions.moveSlideDownAction));
        menu.addSeparator();
        menu.add(new JMenuItem(actions.slideBackgroundAction));
        return menu;
    }

    private static JButton createQuickButton(Action action, String label, String tooltip) {
        JButton btn = new JButton(action);
        btn.setText(label);
        btn.setIcon(null);
        btn.setFont(UiTheme.UI_FONT_SMALL);
        btn.setToolTipText(tooltip);
        btn.setFocusPainted(false);
        btn.setMargin(new java.awt.Insets(3, 6, 3, 6));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private static JButton createIconOnlyQuickButton(Action action, String tooltip) {
        JButton btn = new JButton(action);
        btn.setText("");
        btn.setToolTipText(tooltip);
        btn.setFocusPainted(false);
        btn.setMargin(new java.awt.Insets(3, 4, 3, 4));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private final class SlideThumbnailRenderer extends JPanel implements ListCellRenderer<Slide> {
        private int slideNumber;
        private boolean selected;
        private BufferedImage thumbnail;

        private SlideThumbnailRenderer() {
            setOpaque(true);
            setPreferredSize(new Dimension(196, THUMB_HEIGHT + 24));
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends Slide> list,
                Slide value,
                int index,
                boolean isSelected,
                boolean cellHasFocus) {
            this.slideNumber = index + 1;
            this.selected = isSelected;
            this.thumbnail = value == null ? null : getOrRenderThumbnail(value);
            setBackground(UiTheme.PANEL_BG);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                int width = Math.min(THUMB_WIDTH, getWidth() - 46);
                int height = width * 9 / 16;
                int thumbX = (getWidth() - width + 18) / 2;
                int thumbY = (getHeight() - height) / 2;
                if (selected) {
                    g2.setColor(UiTheme.ACCENT_LIGHT);
                    g2.fillRoundRect(6, 3, getWidth() - 12, getHeight() - 6, 14, 14);
                }
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

                // Slide number
                g2.setFont(selected ? UiTheme.UI_FONT_BOLD : UiTheme.UI_FONT_SMALL);
                g2.setColor(selected ? UiTheme.ACCENT : UiTheme.TEXT_MUTED);
                String num = Integer.toString(slideNumber);
                int strW = g2.getFontMetrics().stringWidth(num);
                g2.drawString(num, thumbX - 10 - strW, thumbY + 14);

                // Subtle shadow behind thumbnail
                g2.setColor(new Color(15, 23, 42, 22));
                g2.fillRoundRect(thumbX + 1, thumbY + 2, width, height, 4, 4);

                // Thumbnail image
                g2.setColor(Color.WHITE);
                g2.fillRect(thumbX, thumbY, width, height);
                if (thumbnail != null) {
                    g2.drawImage(thumbnail, thumbX, thumbY, width, height, null);
                }

                // Active / inactive border
                if (selected) {
                    g2.setColor(UiTheme.ACCENT);
                    g2.setStroke(new BasicStroke(2.4f));
                    g2.drawRoundRect(thumbX - 1, thumbY - 1, width + 2, height + 2, 4, 4);
                } else {
                    g2.setColor(UiTheme.BORDER_COLOR);
                    g2.setStroke(new BasicStroke(1.0f));
                    g2.drawRect(thumbX, thumbY, width, height);
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
