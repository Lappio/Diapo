package com.slideshow.view;

import java.awt.event.KeyEvent;
import java.util.Objects;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;

/**
 * Builds the application's top {@link JMenuBar} backed by shared {@link ActionRegistry} actions.
 */
public final class MenuBarBuilder {

    private MenuBarBuilder() {
    }

    public static JMenuBar build(ActionRegistry actions) {
        Objects.requireNonNull(actions, "actions must not be null");

        JMenuBar menuBar = new JMenuBar();
        menuBar.setBackground(UiTheme.SURFACE_BG);
        menuBar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.BORDER_SUBTLE));

        // 文件(F)
        JMenu fileMenu = createMenu("文件", KeyEvent.VK_F);
        fileMenu.add(createItem(actions.newPresentationAction, "新建演示文稿"));
        fileMenu.add(createItem(actions.openPresentationAction, "打开..."));
        fileMenu.add(createItem(actions.savePresentationAction, "保存"));
        fileMenu.add(createItem(actions.saveAsPresentationAction, "另存为..."));
        fileMenu.addSeparator();
        fileMenu.add(createItem(actions.exportCurrentPngAction, "导出当前页为 PNG..."));
        fileMenu.add(createItem(actions.exportAllPngAction, "导出全部页为 PNG..."));
        fileMenu.addSeparator();
        fileMenu.add(createItem(actions.exitAction, "退出"));
        menuBar.add(fileMenu);

        // 编辑(E)
        JMenu editMenu = createMenu("编辑", KeyEvent.VK_E);
        editMenu.add(new JMenuItem(actions.undoAction));
        editMenu.add(new JMenuItem(actions.redoAction));
        editMenu.addSeparator();
        editMenu.add(createItem(actions.copyAction, "复制"));
        editMenu.add(createItem(actions.pasteAction, "粘贴"));
        editMenu.add(createItem(actions.deleteElementAction, "删除"));
        menuBar.add(editMenu);

        // 插入(I)
        JMenu insertMenu = createMenu("插入", KeyEvent.VK_I);
        insertMenu.add(createItem(actions.insertTextToolAction, "文本框"));
        insertMenu.add(createItem(actions.drawLineToolAction, "直线"));
        insertMenu.add(createItem(actions.drawRectToolAction, "矩形"));
        insertMenu.add(createItem(actions.drawCircleToolAction, "正圆"));
        insertMenu.add(createItem(actions.drawEllipseToolAction, "椭圆"));
        insertMenu.addSeparator();
        insertMenu.add(createItem(actions.insertImageAction, "图片..."));
        menuBar.add(insertMenu);

        // 格式(O)
        JMenu formatMenu = createMenu("格式", KeyEvent.VK_O);
        formatMenu.add(createItem(actions.bringToFrontAction, "置于顶层"));
        formatMenu.add(createItem(actions.bringForwardAction, "上移一层"));
        formatMenu.add(createItem(actions.sendBackwardAction, "下移一层"));
        formatMenu.add(createItem(actions.sendToBackAction, "置于底层"));
        formatMenu.addSeparator();
        formatMenu.add(createItem(actions.slideBackgroundAction, "幻灯片背景色..."));
        menuBar.add(formatMenu);

        // 幻灯片(S)
        JMenu slideMenu = createMenu("幻灯片", KeyEvent.VK_S);
        slideMenu.add(createItem(actions.newBlankSlideAction, "新建空白页"));
        slideMenu.add(createItem(actions.duplicateSlideAction, "复制当前页"));
        slideMenu.add(createItem(actions.deleteSlideAction, "删除当前页"));
        slideMenu.addSeparator();
        slideMenu.add(createItem(actions.moveSlideUpAction, "上移一页"));
        slideMenu.add(createItem(actions.moveSlideDownAction, "下移一页"));
        menuBar.add(slideMenu);

        // 放映(P)
        JMenu playMenu = createMenu("放映", KeyEvent.VK_P);
        JMenuItem fromStart = createItem(actions.playFromStartAction, "从头开始");
        fromStart.setIcon(UiTheme.createIcon(UiTheme.IconKind.PLAY));
        playMenu.add(fromStart);
        playMenu.add(createItem(actions.playFromCurrentAction, "从当前页开始"));
        menuBar.add(playMenu);

        // 帮助(H)
        JMenu helpMenu = createMenu("帮助", KeyEvent.VK_H);
        helpMenu.add(createItem(actions.shortcutsHelpAction, "快捷键说明"));
        helpMenu.add(createItem(actions.aboutAction, "关于 SlideShow"));
        menuBar.add(helpMenu);

        return menuBar;
    }

    private static JMenu createMenu(String title, int mnemonic) {
        JMenu menu = new JMenu(title);
        menu.setMnemonic(mnemonic);
        menu.setFont(UiTheme.UI_FONT);
        menu.setBorder(BorderFactory.createEmptyBorder(5, 11, 5, 11));
        return menu;
    }

    private static JMenuItem createItem(Action action, String labelOverride) {
        JMenuItem item = new JMenuItem(action);
        if (labelOverride != null) {
            item.setText(labelOverride);
        }
        item.setFont(UiTheme.UI_FONT);
        return item;
    }
}
