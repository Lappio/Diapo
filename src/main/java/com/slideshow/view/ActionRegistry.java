package com.slideshow.view;

import com.slideshow.command.ChangeZOrderCommand;
import com.slideshow.command.CommandManager;
import com.slideshow.command.HistoryListener;
import com.slideshow.controller.AppController;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.SelectionListener;
import com.slideshow.editor.SelectionModel;
import com.slideshow.editor.SessionListener;
import com.slideshow.model.Presentation;
import com.slideshow.model.PresentationListener;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.awt.Color;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.Icon;
import javax.swing.JOptionPane;
import javax.swing.KeyStroke;

/**
 * Centralized registry of Swing {@link Action}s shared across the menu bar, toolbar,
 * context menus, and keyboard shortcuts. Automatically synchronizes enabled states and
 * Undo/Redo descriptions from {@link DocumentSession}, {@link CommandManager}, and {@link SelectionModel}.
 */
public final class ActionRegistry {
    private static final Map<String, String> COMMAND_LABELS = Map.ofEntries(
            Map.entry("Add Element", "添加元素"),
            Map.entry("Delete Element", "删除元素"),
            Map.entry("Move Element", "移动元素"),
            Map.entry("Resize Element", "调整大小"),
            Map.entry("Edit Text", "编辑文字"),
            Map.entry("Update Text Style", "修改文字样式"),
            Map.entry("Update Shape Style", "修改图形样式"),
            Map.entry("Change Layer Order", "调整图层顺序"),
            Map.entry("Add Blank Slide", "新建空白页"),
            Map.entry("Add Slide", "添加页面"),
            Map.entry("Duplicate Slide", "复制页面"),
            Map.entry("Delete Slide", "删除页面"),
            Map.entry("Reorder Slide", "调整页面顺序"),
            Map.entry("Change Slide Background", "修改页面背景"));

    private final AppController controller;
    private final DocumentSession session;

    // File
    public final Action newPresentationAction;
    public final Action openPresentationAction;
    public final Action savePresentationAction;
    public final Action saveAsPresentationAction;
    public final Action exportCurrentPngAction;
    public final Action exportAllPngAction;
    public final Action exitAction;

    // Edit
    public final Action undoAction;
    public final Action redoAction;
    public final Action copyAction;
    public final Action pasteAction;
    public final Action deleteElementAction;

    // Tools / Insert
    public final Action selectToolAction;
    public final Action insertTextToolAction;
    public final Action drawLineToolAction;
    public final Action drawRectToolAction;
    public final Action drawCircleToolAction;
    public final Action drawEllipseToolAction;
    public final Action insertImageAction;

    // Format
    public final Action bringToFrontAction;
    public final Action bringForwardAction;
    public final Action sendBackwardAction;
    public final Action sendToBackAction;
    public final Action slideBackgroundAction;

    // Slide
    public final Action newBlankSlideAction;
    public final Action duplicateSlideAction;
    public final Action deleteSlideAction;
    public final Action moveSlideUpAction;
    public final Action moveSlideDownAction;

    // Playback
    public final Action playFromStartAction;
    public final Action playFromCurrentAction;

    // Help
    public final Action shortcutsHelpAction;
    public final Action aboutAction;

    private Presentation observedPresentation;

    private final PresentationListener presentationListener = new PresentationListener() {
        @Override
        public void onPresentationChanged(Presentation presentation) {
            refreshActionStates();
        }
    };

    private final HistoryListener historyListener = manager -> refreshActionStates();

    private final SelectionListener selectionListener = new SelectionListener() {
        @Override
        public void onSelectionChanged() {
            refreshActionStates();
        }
    };

    private final SessionListener sessionListener = new SessionListener() {
        @Override
        public void onPresentationReplaced(DocumentSession s, Presentation oldP, Presentation newP) {
            attachPresentationListener(newP);
            refreshActionStates();
        }

        @Override
        public void onSessionChanged(DocumentSession s) {
            refreshActionStates();
        }
    };

    private final Runnable clipboardListener = this::refreshActionStates;

    public ActionRegistry(AppController controller) {
        this.controller = Objects.requireNonNull(controller, "controller must not be null");
        this.session = controller.getSession();

        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();

        // File actions
        this.newPresentationAction = createAction(
                "新建",
                UiTheme.createIcon(UiTheme.IconKind.NEW_FILE),
                "新建空白演示文稿 (Ctrl+N)",
                KeyStroke.getKeyStroke(KeyEvent.VK_N, menuMask),
                e -> controller.newPresentation(ownerWindow()));

        this.openPresentationAction = createAction(
                "打开...",
                UiTheme.createIcon(UiTheme.IconKind.OPEN_FILE),
                "打开 .ssp 演示文稿 (Ctrl+O)",
                KeyStroke.getKeyStroke(KeyEvent.VK_O, menuMask),
                e -> controller.openPresentation(ownerWindow()));

        this.savePresentationAction = createAction(
                "保存",
                UiTheme.createIcon(UiTheme.IconKind.SAVE_FILE),
                "保存演示文稿 (Ctrl+S)",
                KeyStroke.getKeyStroke(KeyEvent.VK_S, menuMask),
                e -> controller.savePresentation(ownerWindow()));

        this.saveAsPresentationAction = createAction(
                "另存为...",
                null,
                "将演示文稿另存为新的 .ssp 文件 (Ctrl+Shift+S)",
                KeyStroke.getKeyStroke(KeyEvent.VK_S, menuMask | InputEvent.SHIFT_DOWN_MASK),
                e -> controller.savePresentationAs(ownerWindow()));

        this.exportCurrentPngAction = createAction(
                "导出当前页为 PNG...",
                null,
                "将当前幻灯片导出为高分辨率 PNG 图片",
                null,
                e -> controller.exportCurrentSlidePng(ownerWindow()));

        this.exportAllPngAction = createAction(
                "导出全部页为 PNG...",
                null,
                "将全部幻灯片批量导出为 PNG 图片",
                null,
                e -> controller.exportAllSlidesPng(ownerWindow()));

        this.exitAction = createAction(
                "退出",
                null,
                "退出演示文稿编辑器",
                KeyStroke.getKeyStroke(KeyEvent.VK_Q, menuMask),
                e -> controller.exitApplication(ownerWindow()));

        // Edit actions (guarded during inline text editing so shortcuts never hijack JTextArea)
        this.undoAction = createAction(
                "撤销",
                UiTheme.createIcon(UiTheme.IconKind.UNDO),
                "撤销上一步操作 (Ctrl+Z)",
                KeyStroke.getKeyStroke(KeyEvent.VK_Z, menuMask),
                e -> {
                    if (!controller.isInlineEditing()) {
                        controller.undo();
                    }
                });

        this.redoAction = createAction(
                "重做",
                UiTheme.createIcon(UiTheme.IconKind.REDO),
                "重做上一步操作 (Ctrl+Y)",
                KeyStroke.getKeyStroke(KeyEvent.VK_Y, menuMask),
                e -> {
                    if (!controller.isInlineEditing()) {
                        controller.redo();
                    }
                });

        this.copyAction = createAction(
                "复制",
                UiTheme.createIcon(UiTheme.IconKind.COPY),
                "复制选中元素 (Ctrl+C)",
                KeyStroke.getKeyStroke(KeyEvent.VK_C, menuMask),
                e -> {
                    if (!controller.isInlineEditing()) {
                        controller.copySelectedElement();
                    }
                });

        this.pasteAction = createAction(
                "粘贴",
                UiTheme.createIcon(UiTheme.IconKind.PASTE),
                "粘贴剪贴板中的元素 (Ctrl+V)",
                KeyStroke.getKeyStroke(KeyEvent.VK_V, menuMask),
                e -> {
                    if (!controller.isInlineEditing()) {
                        controller.pasteElement();
                    }
                });

        this.deleteElementAction = createAction(
                "删除",
                UiTheme.createIcon(UiTheme.IconKind.DELETE),
                "删除选中元素 (Delete)",
                KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0),
                e -> {
                    if (!controller.isInlineEditing()) {
                        controller.deleteSelectedElement();
                    }
                });

        // Tool & Insert actions
        this.selectToolAction = createAction(
                "选择",
                UiTheme.createIcon(UiTheme.IconKind.SELECT),
                "选择、移动与缩放元素",
                null,
                e -> controller.setToolMode(AppController.ToolMode.SELECT));

        this.insertTextToolAction = createAction(
                "文本框",
                UiTheme.createIcon(UiTheme.IconKind.TEXT),
                "点击或拖拽插入文本框",
                null,
                e -> controller.setToolMode(AppController.ToolMode.TEXT));

        this.drawLineToolAction = createAction(
                "直线",
                UiTheme.createIcon(UiTheme.IconKind.LINE),
                "拖拽绘制直线",
                null,
                e -> controller.setToolMode(AppController.ToolMode.LINE));

        this.drawRectToolAction = createAction(
                "矩形",
                UiTheme.createIcon(UiTheme.IconKind.RECTANGLE),
                "拖拽绘制矩形",
                null,
                e -> controller.setToolMode(AppController.ToolMode.RECTANGLE));

        this.drawCircleToolAction = createAction(
                "正圆",
                UiTheme.createIcon(UiTheme.IconKind.CIRCLE),
                "拖拽绘制正圆",
                null,
                e -> controller.setToolMode(AppController.ToolMode.CIRCLE));

        this.drawEllipseToolAction = createAction(
                "椭圆",
                UiTheme.createIcon(UiTheme.IconKind.ELLIPSE),
                "拖拽绘制椭圆",
                null,
                e -> controller.setToolMode(AppController.ToolMode.ELLIPSE));

        this.insertImageAction = createAction(
                "图片...",
                UiTheme.createIcon(UiTheme.IconKind.IMAGE),
                "插入本地图片 (PNG/JPG/GIF/BMP)",
                null,
                e -> controller.insertImage(ownerWindow()));

        // Format actions
        this.bringToFrontAction = createAction(
                "置于顶层",
                null,
                "将选中元素移至最顶层",
                null,
                e -> controller.changeSelectedZOrder(ChangeZOrderCommand.Operation.BRING_TO_FRONT));

        this.bringForwardAction = createAction(
                "上移一层",
                null,
                "将选中元素上移一层",
                null,
                e -> controller.changeSelectedZOrder(ChangeZOrderCommand.Operation.BRING_FORWARD));

        this.sendBackwardAction = createAction(
                "下移一层",
                null,
                "将选中元素下移一层",
                null,
                e -> controller.changeSelectedZOrder(ChangeZOrderCommand.Operation.SEND_BACKWARD));

        this.sendToBackAction = createAction(
                "置于底层",
                null,
                "将选中元素移至最底层",
                null,
                e -> controller.changeSelectedZOrder(ChangeZOrderCommand.Operation.SEND_TO_BACK));

        this.slideBackgroundAction = createAction(
                "幻灯片背景色...",
                null,
                "设置当前幻灯片背景颜色",
                null,
                e -> controller.chooseCurrentSlideBackground(ownerWindow()));

        // Slide actions
        this.newBlankSlideAction = createAction(
                "新建空白页",
                UiTheme.createIcon(UiTheme.IconKind.NEW_SLIDE),
                "在当前页之后新建空白幻灯片 (Ctrl+M)",
                KeyStroke.getKeyStroke(KeyEvent.VK_M, menuMask),
                e -> controller.addBlankSlide());

        this.duplicateSlideAction = createAction(
                "复制当前页",
                UiTheme.createIcon(UiTheme.IconKind.DUPLICATE_SLIDE),
                "复制当前幻灯片及其所有元素",
                null,
                e -> controller.duplicateCurrentSlide());

        this.deleteSlideAction = createAction(
                "删除当前页",
                UiTheme.createIcon(UiTheme.IconKind.DELETE),
                "删除当前幻灯片（至少保留 1 页）",
                null,
                e -> controller.deleteCurrentSlide());

        this.moveSlideUpAction = createAction(
                "上移一页",
                UiTheme.createIcon(UiTheme.IconKind.MOVE_UP),
                "将当前页向上移动一位",
                null,
                e -> controller.moveCurrentSlideUp());

        this.moveSlideDownAction = createAction(
                "下移一页",
                UiTheme.createIcon(UiTheme.IconKind.MOVE_DOWN),
                "将当前页向下移动一位",
                null,
                e -> controller.moveCurrentSlideDown());

        // Playback actions
        this.playFromStartAction = createAction(
                "开始放映",
                UiTheme.createIcon(UiTheme.IconKind.PLAY, 14, Color.WHITE),
                "从第 1 页开始全屏放映 (F5)",
                KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0),
                e -> controller.playFromBeginning(ownerWindow()));

        this.playFromCurrentAction = createAction(
                "从当前页开始放映",
                UiTheme.createIcon(UiTheme.IconKind.PLAY),
                "从当前页开始全屏放映 (Shift+F5)",
                KeyStroke.getKeyStroke(KeyEvent.VK_F5, InputEvent.SHIFT_DOWN_MASK),
                e -> controller.playFromCurrentSlide(ownerWindow()));

        // Help actions
        this.shortcutsHelpAction = createAction(
                "快捷键说明",
                null,
                "查看常用快捷键",
                null,
                e -> showShortcutsDialog());

        this.aboutAction = createAction(
                "关于 SlideShow",
                null,
                "关于本软件",
                null,
                e -> showAboutDialog());

        // Wire observers
        attachPresentationListener(session.getPresentation());
        session.addListener(sessionListener);
        session.getCommandManager().addListener(historyListener);
        session.getSelectionModel().addListener(selectionListener);
        controller.addClipboardListener(clipboardListener);

        refreshActionStates();
    }

    public void dispose() {
        if (observedPresentation != null) {
            observedPresentation.removeListener(presentationListener);
            observedPresentation = null;
        }
        session.removeListener(sessionListener);
        session.getCommandManager().removeListener(historyListener);
        session.getSelectionModel().removeListener(selectionListener);
        controller.removeClipboardListener(clipboardListener);
    }

    public void refreshActionStates() {
        CommandManager cm = session.getCommandManager();
        Presentation presentation = session.getPresentation();
        SelectionModel selection = session.getSelectionModel();

        // Undo / Redo dynamic labels & tooltips
        boolean canUndo = cm.canUndo();
        undoAction.setEnabled(canUndo);
        String undoDesc = cm.getUndoDescription().map(ActionRegistry::localizeCommandDesc).orElse("");
        undoAction.putValue(Action.NAME, canUndo && !undoDesc.isEmpty() ? "撤销 " + undoDesc : "撤销");
        undoAction.putValue(Action.SHORT_DESCRIPTION,
                canUndo && !undoDesc.isEmpty() ? "撤销 " + undoDesc + " (Ctrl+Z)" : "撤销 (Ctrl+Z)");

        boolean canRedo = cm.canRedo();
        redoAction.setEnabled(canRedo);
        String redoDesc = cm.getRedoDescription().map(ActionRegistry::localizeCommandDesc).orElse("");
        redoAction.putValue(Action.NAME, canRedo && !redoDesc.isEmpty() ? "重做 " + redoDesc : "重做");
        redoAction.putValue(Action.SHORT_DESCRIPTION,
                canRedo && !redoDesc.isEmpty() ? "重做 " + redoDesc + " (Ctrl+Y)" : "重做 (Ctrl+Y)");

        // Slide actions
        int slideCount = presentation.getSlideCount();
        int currentSlideIndex = selection.getCurrentSlideIndex();
        deleteSlideAction.setEnabled(presentation.canRemoveSlide());
        moveSlideUpAction.setEnabled(currentSlideIndex > 0);
        moveSlideDownAction.setEnabled(currentSlideIndex < slideCount - 1);

        // Element & clipboard actions
        Optional<SlideElement> selectedOpt = selection.getSelectedElement(presentation);
        boolean hasSelection = !selection.getSelectedIds().isEmpty();
        copyAction.setEnabled(hasSelection);
        deleteElementAction.setEnabled(hasSelection);
        pasteAction.setEnabled(session.getClipboardModel().hasContent());

        boolean canMoveForward = false;
        boolean canMoveBackward = false;
        if (selectedOpt.isPresent()) {
            Slide slide = session.getCurrentSlide();
            int idx = slide.indexOfElement(selectedOpt.get());
            int last = slide.getElementCount() - 1;
            canMoveForward = idx >= 0 && idx < last;
            canMoveBackward = idx > 0;
        }
        bringToFrontAction.setEnabled(canMoveForward);
        bringForwardAction.setEnabled(canMoveForward);
        sendBackwardAction.setEnabled(canMoveBackward);
        sendToBackAction.setEnabled(canMoveBackward);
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

    private Window ownerWindow() {
        return controller.getOwnerWindow();
    }

    private void showShortcutsDialog() {
        String text = """
                常用快捷键说明：

                • 文件操作
                  Ctrl + F            在开始界面搜索文稿
                  Ctrl + N            新建演示文稿
                  Ctrl + O            打开 .ssp 演示文稿
                  Ctrl + S            保存演示文稿
                  Ctrl + Shift + S    另存为

                • 编辑与画布
                  Ctrl + Z / Ctrl + Y 撤销 / 重做
                  Ctrl + C / Ctrl + V 复制 / 粘贴选中元素
                  Delete / Backspace  删除选中元素
                  方向键 / Shift+方向键 微调选中元素 (1 / 10 单位)
                  拖动空白处 / Shift + 单击  框选 / 增减选中元素
                  Ctrl / ⌘ + A         全选当前页元素
                  Alt + 拖动           暂停智能吸附
                  Shift + 拖拽控制点   锁定图片原始宽高比 / 绘制正圆
                  Esc                 取消拖拽或返回选择工具

                • 文本内联编辑（双击文本框进入）
                  Ctrl + Enter / 失焦  提交文字修改
                  Esc                 取消编辑并恢复原文本
                  Ctrl + C/V/Z/Y      仅作用于当前文本框内容

                • 页面与放映
                  Ctrl + M            新建空白幻灯片页面
                  F5                  从头开始全屏放映
                  Shift + F5          从当前页开始全屏放映
                """;
        if (Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() == InputEvent.META_DOWN_MASK) {
            text = text.replace("Ctrl / ⌘", "⌘").replace("Ctrl", "⌘").replace("Alt", "Option");
        }
        JOptionPane.showMessageDialog(ownerWindow(), text, "快捷键说明", JOptionPane.INFORMATION_MESSAGE);
    }

    private void showAboutDialog() {
        String text = """
                SlideShow 幻灯片制作与播放软件 v1.0.0

                • 基于 Java 25 (Swing + Java2D) 打造，运行时零第三方依赖
                • 16:9 固定逻辑画布 (960 × 540)，编辑 / 缩略图 / 放映 / 导出统一渲染
                • 支持文本（5 种样式与对齐）、直线与基本图形、图片去重导入、
                  撤销/重做历史栈、.ssp 安全归档格式、高清 PNG 导出与全屏放映
                """;
        JOptionPane.showMessageDialog(ownerWindow(), text, "关于 SlideShow", JOptionPane.INFORMATION_MESSAGE);
    }

    private static String localizeCommandDesc(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return COMMAND_LABELS.getOrDefault(raw, raw);
    }

    private static Action createAction(
            String name,
            Icon icon,
            String tooltip,
            KeyStroke accelerator,
            java.util.function.Consumer<ActionEvent> handler) {
        AbstractAction action = new AbstractAction(name, icon) {
            @Override
            public void actionPerformed(ActionEvent e) {
                handler.accept(e);
            }
        };
        if (tooltip != null) {
            action.putValue(Action.SHORT_DESCRIPTION, tooltip);
        }
        if (accelerator != null) {
            action.putValue(Action.ACCELERATOR_KEY, accelerator);
        }
        return action;
    }
}
