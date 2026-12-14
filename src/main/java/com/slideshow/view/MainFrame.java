package com.slideshow.view;

import com.slideshow.command.HistoryListener;
import com.slideshow.controller.AppController;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.SessionListener;
import com.slideshow.editor.RecoveryManager;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DateFormat;
import java.util.Date;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.Timer;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;

/**
 * Primary desktop application window arranged as a modern 3-pane PowerPoint-inspired workspace:
 * top menu bar & grouped toolbar, left slide thumbnails ({@link SlideListPanel}),
 * center interactive canvas ({@link SlideCanvasPanel}), right dynamic inspector
 * ({@link PropertyInspectorPanel}), and bottom status bar ({@link StatusBarPanel}).
 */
public final class MainFrame extends JFrame {
    private static final int DEFAULT_WIDTH = 1280;
    private static final int DEFAULT_HEIGHT = 800;
    private static final int LEFT_PANE_WIDTH = 214;
    private static final int RIGHT_PANE_WIDTH = 280;

    private final AppController controller;
    private final DocumentSession session;
    private final ActionRegistry actionRegistry;
    private final ToolBarPanel toolBarPanel;
    private final SlideListPanel slideListPanel;
    private final SlideCanvasPanel slideCanvasPanel;
    private final PropertyInspectorPanel propertyInspectorPanel;
    private final StatusBarPanel statusBarPanel;
    private final Path recoveryDir = Path.of(System.getProperty("user.home"), ".slideshow", "recovery");
    private final RecoveryManager recovery;
    private final Timer autosave;

    private final SessionListener titleSessionListener = new SessionListener() {
        @Override
        public void onSessionChanged(DocumentSession s) {
            updateWindowTitle();
        }
    };

    private final HistoryListener titleHistoryListener = manager -> updateWindowTitle();

    public MainFrame(AppController controller) {
        this.controller = Objects.requireNonNull(controller, "controller must not be null");
        this.session = controller.getSession();

        this.controller.setOwnerWindow(this);

        this.actionRegistry = new ActionRegistry(controller);
        this.toolBarPanel = new ToolBarPanel(controller, actionRegistry);
        this.slideListPanel = new SlideListPanel(controller, actionRegistry);
        this.slideCanvasPanel = new SlideCanvasPanel(controller, actionRegistry);
        this.propertyInspectorPanel = new PropertyInspectorPanel(controller, actionRegistry);
        this.statusBarPanel = new StatusBarPanel(session);

        this.controller.setStatusMessageHandler(statusBarPanel::setStatusMessage);

        recovery = new RecoveryManager(session, controller.getStorage(), recoveryDir, statusBarPanel::setStatusMessage);
        autosave = new Timer(30_000, e -> checkpoint());
        autosave.start();

        setJMenuBar(MenuBarBuilder.build(actionRegistry));
        setLayout(new BorderLayout());
        add(toolBarPanel, BorderLayout.NORTH);
        add(buildWorkspaceSplitPanes(), BorderLayout.CENTER);
        add(statusBarPanel, BorderLayout.SOUTH);

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                controller.exitApplication(MainFrame.this);
            }
        });

        session.addListener(titleSessionListener);
        session.getCommandManager().addListener(titleHistoryListener);
        updateWindowTitle();

        setPreferredSize(new Dimension(DEFAULT_WIDTH, DEFAULT_HEIGHT));
        setMinimumSize(new Dimension(960, 620));
        setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        setLocationRelativeTo(null);
    }

    private void checkpoint() {
        RecoveryManager.Draft draft = null;
        if (slideCanvasPanel.isInlineEditing()) {
            var element = slideCanvasPanel.getInlineEditingElement();
            String text = slideCanvasPanel.getInlineTextArea().getText();
            if (!text.equals(element.getText())) {
                draft = new RecoveryManager.Draft(element.getId(), text);
            }
        }
        recovery.checkpoint(draft);
    }

    public void offerRecovery() {
        try {
            Path candidate = RecoveryManager.latest(recoveryDir).orElse(null);
            if (candidate == null) {
                return;
            }
            String date = DateFormat.getDateTimeInstance()
                    .format(new Date(Files.getLastModifiedTime(candidate).toMillis()));
            int choice = JOptionPane.showOptionDialog(this, "发现未正常关闭的文稿（" + date + "）。\n恢复后可另存为新文件。",
                    "恢复文稿", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                    new String[] { "恢复", "稍后", "删除副本" }, "恢复");
            if (choice == 0) {
                controller.openPresentationFile(candidate, this, recovery);
            } else if (choice == 2 && JOptionPane.showConfirmDialog(this, "永久删除此恢复副本？",
                    "确认删除", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                Files.deleteIfExists(candidate);
            }
        } catch (IOException ex) {
            statusBarPanel.setStatusMessage("无法处理恢复副本：" + ex.getMessage());
        }
    }

    private JSplitPane buildWorkspaceSplitPanes() {
        JScrollPane canvasScrollPane = new JScrollPane(slideCanvasPanel);
        canvasScrollPane.setBorder(BorderFactory.createEmptyBorder());
        canvasScrollPane.getViewport().setBackground(UiTheme.CANVAS_BG);
        canvasScrollPane.getVerticalScrollBar().setUnitIncrement(16);
        canvasScrollPane.getHorizontalScrollBar().setUnitIncrement(16);

        JSplitPane centerRightSplit = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                canvasScrollPane,
                propertyInspectorPanel);
        centerRightSplit.setResizeWeight(1.0);
        centerRightSplit.setDividerSize(4);
        centerRightSplit.setContinuousLayout(true);
        centerRightSplit.setBorder(BorderFactory.createEmptyBorder());
        centerRightSplit.setDividerLocation(DEFAULT_WIDTH - LEFT_PANE_WIDTH - RIGHT_PANE_WIDTH);

        JSplitPane mainSplit = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                slideListPanel,
                centerRightSplit);
        mainSplit.setResizeWeight(0.0);
        mainSplit.setDividerSize(4);
        mainSplit.setContinuousLayout(true);
        mainSplit.setBorder(BorderFactory.createEmptyBorder());
        mainSplit.setDividerLocation(LEFT_PANE_WIDTH);
        return mainSplit;
    }

    public void updateWindowTitle() {
        String name = session.getDisplayName();
        String dirtySuffix = session.isDirty() ? " *" : "";
        setTitle("SlideShow - " + name + dirtySuffix);
    }

    public AppController getController() {
        return controller;
    }

    public ActionRegistry getActionRegistry() {
        return actionRegistry;
    }

    public SlideListPanel getSlideListPanel() {
        return slideListPanel;
    }

    public SlideCanvasPanel getSlideCanvasPanel() {
        return slideCanvasPanel;
    }

    public PropertyInspectorPanel getPropertyInspectorPanel() {
        return propertyInspectorPanel;
    }

    public StatusBarPanel getStatusBarPanel() {
        return statusBarPanel;
    }

    @Override
    public void dispose() {
        autosave.stop();
        recovery.close();
        session.removeListener(titleSessionListener);
        session.getCommandManager().removeListener(titleHistoryListener);
        actionRegistry.dispose();
        toolBarPanel.dispose();
        slideListPanel.dispose();
        slideCanvasPanel.dispose();
        propertyInspectorPanel.dispose();
        statusBarPanel.dispose();
        super.dispose();
    }
}
