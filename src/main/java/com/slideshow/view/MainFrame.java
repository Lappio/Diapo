package com.slideshow.view;

import com.slideshow.command.HistoryListener;
import com.slideshow.controller.AppController;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.RecentDocuments;
import com.slideshow.editor.RecoveryManager;
import com.slideshow.editor.SessionListener;
import com.slideshow.model.Presentation;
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
import javax.swing.JMenuBar;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.Timer;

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
    private final Path recoveryDir;
    private final RecentDocuments documents;
    private final JPanel editor = new JPanel(new BorderLayout());
    private final JMenuBar editorMenu;
    private final StartPanel start;
    private final RecoveryManager recovery;
    private final Timer autosave;

    private final SessionListener titleSessionListener = new SessionListener() {
        @Override
        public void onPresentationReplaced(DocumentSession s, Presentation oldDeck, Presentation newDeck) {
            showEditor();
        }

        @Override
        public void onFilePathChanged(DocumentSession s, Path oldPath, Path path) {
            updateWindowTitle();
            if (path != null) {
                try {
                    documents.record(path);
                } catch (IOException ex) {
                    showStatus("无法更新最近使用：" + ex.getMessage());
                }
            }
        }
    };

    private final HistoryListener titleHistoryListener = manager -> updateWindowTitle();

    public MainFrame(AppController controller) {
        this(controller, Path.of(System.getProperty("user.home"), ".slideshow"));
    }

    public MainFrame(AppController controller, Path dataDirectory) {
        recoveryDir = dataDirectory.resolve("recovery");
        documents = new RecentDocuments(dataDirectory.resolve("recent.properties"));
        this.controller = Objects.requireNonNull(controller, "controller must not be null");
        this.session = controller.getSession();

        this.controller.setOwnerWindow(this);

        this.actionRegistry = new ActionRegistry(controller);
        this.toolBarPanel = new ToolBarPanel(controller, actionRegistry, () -> showStartScreen(true));
        this.slideListPanel = new SlideListPanel(controller, actionRegistry);
        this.slideCanvasPanel = new SlideCanvasPanel(controller, actionRegistry);
        this.propertyInspectorPanel = new PropertyInspectorPanel(controller, actionRegistry);
        this.statusBarPanel = new StatusBarPanel(session);

        start = new StartPanel(controller, actionRegistry, documents, this::showEditor);
        this.controller.setStatusMessageHandler(this::showStatus);
        try {
            documents.load();
        } catch (IOException ex) {
            showStatus("无法读取最近使用：" + ex.getMessage());
        }

        recovery = new RecoveryManager(session, controller.getStorage(), recoveryDir, this::showStatus);
        autosave = new Timer(30_000, e -> checkpoint());
        autosave.start();

        editorMenu = MenuBarBuilder.build(actionRegistry);
        setJMenuBar(editorMenu);
        editor.add(toolBarPanel, BorderLayout.NORTH);
        editor.add(buildWorkspaceSplitPanes(), BorderLayout.CENTER);
        editor.add(statusBarPanel, BorderLayout.SOUTH);
        setContentPane(editor);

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

    public void showStartScreen(boolean editing) {
        controller.cancelPendingOpen();
        controller.commitInlineEditIfActive();
        slideCanvasPanel.cancelActiveDrag();
        start.enter(editing);
        setJMenuBar(null);
        setContentPane(start);
        updateWindowTitle();
        revalidate();
        repaint();
    }

    public boolean isStartScreen() {
        return getContentPane() == start;
    }

    private void showEditor() {
        if (isStartScreen()) {
            controller.cancelPendingOpen();
            setContentPane(editor);
            setJMenuBar(editorMenu);
            revalidate();
            repaint();
            slideCanvasPanel.requestFocusInWindow();
        }
        updateWindowTitle();
    }

    private void showStatus(String message) {
        if (isStartScreen()) {
            start.setStatus(message);
        } else {
            statusBarPanel.setStatusMessage(message);
        }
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
            showStatus("无法处理恢复副本：" + ex.getMessage());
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
        setTitle(isStartScreen() ? "SlideShow" : "SlideShow - " + name + dirtySuffix);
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
