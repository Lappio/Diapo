package com.slideshow.view;

import com.slideshow.geometry.ViewportTransform;
import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.render.RenderContext;
import com.slideshow.render.SlideRenderer;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.Objects;
import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;

/**
 * Full-screen presentation player rendering slides via the unified {@link SlideRenderer}
 * on a pure black 16:9 letterboxed stage with keyboard/mouse navigation, context menu,
 * and an auto-hiding floating bottom control bar.
 */
public class FullScreenPlayerFrame extends JFrame {
    private static final int CONTROL_BAR_AUTO_HIDE_MS = 2500;
    private static final int TOAST_DURATION_MS = 1800;

    private final Presentation presentation;
    private final SlideRenderer slideRenderer;
    private final RenderContext renderContext;
    private final StagePanel stagePanel;
    private final FloatingControlBar controlBar;
    private final Timer hideBarTimer;
    private final Timer toastTimer;

    private int currentSlideIndex;
    private String toastMessage;
    private boolean pointerOverControlBar;
    private GraphicsDevice activeFullScreenDevice;
    private boolean exited;

    public FullScreenPlayerFrame(Presentation presentation, int startSlideIndex) {
        super(Objects.requireNonNull(presentation, "presentation must not be null").getTitle());
        this.presentation = presentation;
        this.slideRenderer = new SlideRenderer();
        this.renderContext = RenderContext.forPresentation(presentation, RenderContext.RenderMode.FULLSCREEN);
        this.currentSlideIndex = clampSlideIndex(startSlideIndex, presentation.getSlideCount());

        setUndecorated(true);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setBackground(Color.BLACK);
        getContentPane().setBackground(Color.BLACK);

        this.controlBar = new FloatingControlBar();
        this.stagePanel = new StagePanel(controlBar);
        setContentPane(stagePanel);

        this.hideBarTimer = new Timer(CONTROL_BAR_AUTO_HIDE_MS, e -> {
            if (!pointerOverControlBar) {
                controlBar.setVisible(false);
            }
        });
        this.hideBarTimer.setRepeats(false);

        this.toastTimer = new Timer(TOAST_DURATION_MS, e -> {
            toastMessage = null;
            stagePanel.repaint();
        });
        this.toastTimer.setRepeats(false);

        registerKeyBindings();
        registerWindowCleanup();
        updateControls();
        showControlBarTemporarily();
    }

    /**
     * Creates and displays a {@link FullScreenPlayerFrame} covering the screen of {@code owner}
     * (or the default screen if {@code owner} is {@code null}).
     */
    public static FullScreenPlayerFrame launch(Window owner, Presentation presentation, int startSlideIndex) {
        Objects.requireNonNull(presentation, "presentation must not be null");
        FullScreenPlayerFrame frame = new FullScreenPlayerFrame(presentation, startSlideIndex);
        frame.enterFullScreen(resolveTargetDevice(owner));
        return frame;
    }

    /**
     * Clamps {@code index} safely into {@code [0, slideCount - 1]}.
     */
    public static int clampSlideIndex(int index, int slideCount) {
        if (slideCount <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(index, slideCount - 1));
    }

    public int getCurrentSlideIndex() {
        return currentSlideIndex;
    }

    public void nextSlide() {
        int lastIndex = presentation.getSlideCount() - 1;
        if (currentSlideIndex < lastIndex) {
            currentSlideIndex++;
            clearToast();
            updateControls();
            stagePanel.repaint();
        } else {
            showToast("已是最后一页（按 Esc 退出）");
        }
    }

    public void previousSlide() {
        if (currentSlideIndex > 0) {
            currentSlideIndex--;
            clearToast();
            updateControls();
            stagePanel.repaint();
        } else {
            showToast("已是第一页");
        }
    }

    public void goToSlide(int index) {
        int clamped = clampSlideIndex(index, presentation.getSlideCount());
        if (clamped != currentSlideIndex) {
            currentSlideIndex = clamped;
            clearToast();
            updateControls();
            stagePanel.repaint();
        }
    }

    public void exitPresentation() {
        if (exited) {
            return;
        }
        exited = true;
        stopTimers();
        releaseFullScreenDevice();
        dispose();
    }

    @Override
    public void dispose() {
        exited = true;
        stopTimers();
        releaseFullScreenDevice();
        super.dispose();
    }

    /**
     * Renders the currently selected slide centered on a pure black background into {@code g2}.
     * Used by the full-screen stage and available for off-screen verification tests.
     */
    public void renderCurrentSlide(Graphics2D g2, int viewportWidth, int viewportHeight) {
        Objects.requireNonNull(g2, "g2 must not be null");
        renderSlideOnBlackStage(
                g2,
                presentation,
                currentSlideIndex,
                slideRenderer,
                renderContext,
                viewportWidth,
                viewportHeight);
    }

    /**
     * Stateless helper that renders slide {@code slideIndex} onto a pure black letterboxed stage.
     */
    public static void renderSlideOnBlackStage(
            Graphics2D g2,
            Presentation presentation,
            int slideIndex,
            SlideRenderer renderer,
            RenderContext context,
            int viewportWidth,
            int viewportHeight) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(presentation, "presentation must not be null");
        Objects.requireNonNull(renderer, "renderer must not be null");
        Objects.requireNonNull(context, "context must not be null");
        if (viewportWidth <= 0 || viewportHeight <= 0) {
            return;
        }

        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, viewportWidth, viewportHeight);

        int clamped = clampSlideIndex(slideIndex, presentation.getSlideCount());
        Slide slide = presentation.getSlide(clamped);
        ViewportTransform viewport = ViewportTransform.fitToViewport(
                presentation.getSlideWidth(),
                presentation.getSlideHeight(),
                viewportWidth,
                viewportHeight);
        renderer.render(g2, slide, context, viewport);
    }

    private void enterFullScreen(GraphicsDevice device) {
        boolean enteredExclusive = false;
        if (device != null && device.isFullScreenSupported()) {
            try {
                device.setFullScreenWindow(this);
                activeFullScreenDevice = device;
                enteredExclusive = true;
            } catch (Throwable ignored) {
                activeFullScreenDevice = null;
            }
        }
        if (!enteredExclusive) {
            Rectangle screenBounds = resolveScreenBounds(device);
            setBounds(screenBounds);
            setExtendedState(JFrame.MAXIMIZED_BOTH);
            setVisible(true);
        }
        toFront();
        requestFocusInWindow();
    }

    private void releaseFullScreenDevice() {
        GraphicsDevice device = activeFullScreenDevice;
        activeFullScreenDevice = null;
        if (device != null) {
            try {
                if (device.getFullScreenWindow() == this) {
                    device.setFullScreenWindow(null);
                }
            } catch (Throwable ignored) {
                // Ignore display teardown issues on virtual/headless transitions.
            }
        }
    }

    private void stopTimers() {
        if (hideBarTimer != null && hideBarTimer.isRunning()) {
            hideBarTimer.stop();
        }
        if (toastTimer != null && toastTimer.isRunning()) {
            toastTimer.stop();
        }
    }

    private void registerWindowCleanup() {
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                exitPresentation();
            }

            @Override
            public void windowClosed(WindowEvent e) {
                stopTimers();
                releaseFullScreenDevice();
            }
        });
    }

    private void registerKeyBindings() {
        InputMap inputMap = getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap actionMap = getRootPane().getActionMap();

        bindKey(inputMap, actionMap, KeyEvent.VK_RIGHT, "nextSlide", this::nextSlide);
        bindKey(inputMap, actionMap, KeyEvent.VK_DOWN, "nextSlide", this::nextSlide);
        bindKey(inputMap, actionMap, KeyEvent.VK_SPACE, "nextSlide", this::nextSlide);
        bindKey(inputMap, actionMap, KeyEvent.VK_ENTER, "nextSlide", this::nextSlide);
        bindKey(inputMap, actionMap, KeyEvent.VK_PAGE_DOWN, "nextSlide", this::nextSlide);

        bindKey(inputMap, actionMap, KeyEvent.VK_LEFT, "prevSlide", this::previousSlide);
        bindKey(inputMap, actionMap, KeyEvent.VK_UP, "prevSlide", this::previousSlide);
        bindKey(inputMap, actionMap, KeyEvent.VK_PAGE_UP, "prevSlide", this::previousSlide);

        bindKey(inputMap, actionMap, KeyEvent.VK_HOME, "firstSlide", () -> goToSlide(0));
        bindKey(inputMap, actionMap, KeyEvent.VK_END, "lastSlide", () -> goToSlide(presentation.getSlideCount() - 1));
        bindKey(inputMap, actionMap, KeyEvent.VK_ESCAPE, "exitShow", this::exitPresentation);
    }

    private static void bindKey(
            InputMap inputMap,
            ActionMap actionMap,
            int keyCode,
            String actionName,
            Runnable handler) {
        inputMap.put(KeyStroke.getKeyStroke(keyCode, 0), actionName);
        if (actionMap.get(actionName) == null) {
            actionMap.put(actionName, new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    handler.run();
                }
            });
        }
    }

    private void updateControls() {
        int count = presentation.getSlideCount();
        controlBar.updateState(currentSlideIndex, count);
    }

    private void showControlBarTemporarily() {
        if (!controlBar.isVisible()) {
            controlBar.setVisible(true);
        }
        if (hideBarTimer != null) {
            hideBarTimer.restart();
        }
    }

    private void showToast(String message) {
        this.toastMessage = message;
        stagePanel.repaint();
        if (toastTimer != null) {
            toastTimer.restart();
        }
    }

    private void clearToast() {
        if (toastMessage != null) {
            toastMessage = null;
            if (toastTimer != null && toastTimer.isRunning()) {
                toastTimer.stop();
            }
        }
    }

    private void showContextMenu(JComponent invoker, int x, int y) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem prevItem = new JMenuItem("上一页");
        prevItem.setEnabled(currentSlideIndex > 0);
        prevItem.addActionListener(e -> previousSlide());
        menu.add(prevItem);

        JMenuItem nextItem = new JMenuItem("下一页");
        nextItem.setEnabled(currentSlideIndex < presentation.getSlideCount() - 1);
        nextItem.addActionListener(e -> nextSlide());
        menu.add(nextItem);

        JMenu jumpMenu = new JMenu("跳转到幻灯片");
        int count = presentation.getSlideCount();
        for (int i = 0; i < count; i++) {
            final int target = i;
            String label = (i == currentSlideIndex ? "● " : "   ") + "第 " + (i + 1) + " 页";
            JMenuItem slideItem = new JMenuItem(label);
            slideItem.addActionListener(e -> goToSlide(target));
            jumpMenu.add(slideItem);
        }
        menu.add(jumpMenu);

        menu.addSeparator();

        JMenuItem exitItem = new JMenuItem("退出放映 (Esc)");
        exitItem.addActionListener(e -> exitPresentation());
        menu.add(exitItem);

        menu.show(invoker, x, y);
    }

    private static GraphicsDevice resolveTargetDevice(Window owner) {
        try {
            if (owner != null) {
                GraphicsConfiguration gc = owner.getGraphicsConfiguration();
                if (gc != null && gc.getDevice() != null) {
                    return gc.getDevice();
                }
            }
            return GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Rectangle resolveScreenBounds(GraphicsDevice device) {
        if (device != null && device.getDefaultConfiguration() != null) {
            return device.getDefaultConfiguration().getBounds();
        }
        Dimension size = Toolkit.getDefaultToolkit().getScreenSize();
        return new Rectangle(0, 0, size.width, size.height);
    }

    private final class StagePanel extends JPanel {
        private final FloatingControlBar bar;

        private StagePanel(FloatingControlBar bar) {
            super(null);
            this.bar = bar;
            setBackground(Color.BLACK);
            setOpaque(true);
            add(bar);

            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    showControlBarTemporarily();
                }
            });

            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (e.isPopupTrigger()) {
                        showContextMenu(StagePanel.this, e.getX(), e.getY());
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (e.isPopupTrigger()) {
                        showContextMenu(StagePanel.this, e.getX(), e.getY());
                    }
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() >= 1) {
                        nextSlide();
                    }
                }
            });
        }

        @Override
        public void doLayout() {
            Dimension barSize = bar.getPreferredSize();
            int x = Math.max(12, (getWidth() - barSize.width) / 2);
            int y = Math.max(12, getHeight() - barSize.height - 24);
            bar.setBounds(x, y, barSize.width, barSize.height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                renderCurrentSlide(g2, getWidth(), getHeight());
                if (toastMessage != null && !toastMessage.isEmpty()) {
                    paintToast(g2, toastMessage, getWidth(), getHeight());
                }
            } finally {
                g2.dispose();
            }
        }

        private void paintToast(Graphics2D g2, String message, int width, int height) {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
            FontMetrics fm = g2.getFontMetrics();
            int textW = fm.stringWidth(message);
            int textH = fm.getHeight();
            int padX = 18;
            int padY = 9;
            int pillW = textW + padX * 2;
            int pillH = textH + padY * 2;
            int pillX = (width - pillW) / 2;
            int pillY = Math.max(20, height - pillH - 86);

            g2.setColor(new Color(18, 22, 30, 210));
            g2.fill(new RoundRectangle2D.Double(pillX, pillY, pillW, pillH, 16, 16));
            g2.setColor(new Color(255, 255, 255, 70));
            g2.draw(new RoundRectangle2D.Double(pillX, pillY, pillW, pillH, 16, 16));
            g2.setColor(Color.WHITE);
            g2.drawString(message, pillX + padX, pillY + padY + fm.getAscent());
        }
    }

    private final class FloatingControlBar extends JPanel {
        private final JButton prevButton;
        private final JButton nextButton;
        private final JButton exitButton;
        private final JLabel pageLabel;

        private FloatingControlBar() {
            super(new FlowLayout(FlowLayout.CENTER, 10, 8));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 10));

            prevButton = createBarButton("◀ 上一页");
            prevButton.addActionListener(e -> {
                previousSlide();
                showControlBarTemporarily();
            });

            pageLabel = new JLabel("第 1 / 1 页");
            pageLabel.setForeground(new Color(241, 245, 249));
            pageLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            pageLabel.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));

            nextButton = createBarButton("下一页 ▶");
            nextButton.addActionListener(e -> {
                nextSlide();
                showControlBarTemporarily();
            });

            exitButton = createBarButton("退出放映");
            exitButton.addActionListener(e -> exitPresentation());

            add(prevButton);
            add(pageLabel);
            add(nextButton);
            add(exitButton);

            MouseAdapter hoverWatcher = new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    pointerOverControlBar = true;
                    if (hideBarTimer != null && hideBarTimer.isRunning()) {
                        hideBarTimer.stop();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    pointerOverControlBar = false;
                    showControlBarTemporarily();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    // Consume clicks on the floating bar so they do not advance the slide behind it.
                    e.consume();
                }
            };
            addMouseListener(hoverWatcher);
            prevButton.addMouseListener(hoverWatcher);
            nextButton.addMouseListener(hoverWatcher);
            exitButton.addMouseListener(hoverWatcher);
        }

        private void updateState(int index, int count) {
            prevButton.setEnabled(index > 0);
            nextButton.setEnabled(index < count - 1);
            pageLabel.setText("第 " + (index + 1) + " / " + count + " 页");
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(20, 24, 34, 200));
                g2.fill(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 22, 22));
                g2.setColor(new Color(255, 255, 255, 55));
                g2.draw(new RoundRectangle2D.Double(0.5, 0.5, getWidth() - 1.0, getHeight() - 1.0, 22, 22));
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }

        private JButton createBarButton(String text) {
            JButton button = new JButton(text);
            button.setFocusable(false);
            button.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
            button.setForeground(Color.WHITE);
            button.setBackground(new Color(45, 55, 72));
            button.setOpaque(true);
            button.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(255, 255, 255, 50), 1),
                    BorderFactory.createEmptyBorder(5, 12, 5, 12)));
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            return button;
        }
    }
}
