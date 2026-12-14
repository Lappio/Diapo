package com.slideshow.view;

import com.slideshow.controller.AppController;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.RenderingHints;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.AbstractButton;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JToggleButton;

/**
 * Modern grouped application toolbar featuring File, Undo/Redo, drawing tool toggles
 * ({@link ButtonGroup}), Insert Image, New Slide, and a prominent Play button.
 */
public final class ToolBarPanel extends JPanel {
    private final AppController controller;
    private final Map<AppController.ToolMode, JToggleButton> toolButtons =
            new EnumMap<>(AppController.ToolMode.class);
    private final Consumer<AppController.ToolMode> toolListener = this::syncSelectedTool;

    public ToolBarPanel(AppController controller, ActionRegistry actions) {
        this(controller, actions, null);
    }

    public ToolBarPanel(AppController controller, ActionRegistry actions, Runnable home) {
        this.controller = Objects.requireNonNull(controller, "controller must not be null");
        Objects.requireNonNull(actions, "actions must not be null");

        setLayout(new BorderLayout());
        setBackground(UiTheme.TOOLBAR_BG);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.BORDER_COLOR),
                BorderFactory.createEmptyBorder(9, 10, 9, 12)));

        JPanel leftGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0)) {
            @Override
            public void doLayout() {
                // Keep every tool on one row, even at the minimum window width.
                boolean compact = getWidth() < 875;
                for (Component child : getComponents()) {
                    if (child instanceof JToggleButton toggle && toggle.getText().isEmpty() != compact) {
                        String label = toggle.getAccessibleContext().getAccessibleName();
                        toggle.setText(compact ? "" : label);
                        toggle.setPreferredSize(new Dimension(compact ? 38 : label.length() > 2 ? 76 : 64, 34));
                    }
                }
                super.doLayout();
            }
        };
        leftGroup.setOpaque(false);

        if (home != null) {
            FlatButton start = new FlatButton("开始", FlatButton.Style.PLAIN, home);
            start.setIcon(UiTheme.createIcon(UiTheme.IconKind.LOGO, 24, UiTheme.ACCENT));
            start.setFont(UiTheme.UI_FONT_BOLD);
            start.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 8));
            start.setToolTipText("返回开始界面");
            leftGroup.add(start);
            leftGroup.add(createDivider());
        }
        // File group
        leftGroup.add(createIconButton(actions.newPresentationAction, ""));
        leftGroup.add(createIconButton(actions.openPresentationAction, ""));
        leftGroup.add(createIconButton(actions.savePresentationAction, ""));
        leftGroup.add(createDivider());

        // History group
        leftGroup.add(createIconButton(actions.undoAction, ""));
        leftGroup.add(createIconButton(actions.redoAction, ""));
        leftGroup.add(createDivider());

        // Tool toggle group
        ButtonGroup toolGroup = new ButtonGroup();
        addToolToggle(leftGroup, toolGroup, AppController.ToolMode.SELECT, actions.selectToolAction, "选择");
        addToolToggle(leftGroup, toolGroup, AppController.ToolMode.TEXT, actions.insertTextToolAction, "文本框");
        addToolToggle(leftGroup, toolGroup, AppController.ToolMode.LINE, actions.drawLineToolAction, "直线");
        addToolToggle(leftGroup, toolGroup, AppController.ToolMode.RECTANGLE, actions.drawRectToolAction, "矩形");
        addToolToggle(leftGroup, toolGroup, AppController.ToolMode.CIRCLE, actions.drawCircleToolAction, "正圆");
        addToolToggle(leftGroup, toolGroup, AppController.ToolMode.ELLIPSE, actions.drawEllipseToolAction, "椭圆");
        leftGroup.add(createDivider());

        // Insert image & new slide
        leftGroup.add(createIconButton(actions.insertImageAction, "图片"));
        leftGroup.add(createIconButton(actions.newBlankSlideAction, "新建页"));

        // Prominent Play button on the right
        JPanel rightGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightGroup.setOpaque(false);
        rightGroup.add(createPrimaryPlayButton(actions.playFromStartAction));

        add(leftGroup, BorderLayout.CENTER);
        add(rightGroup, BorderLayout.EAST);

        controller.addToolListener(toolListener);
        syncSelectedTool(controller.getActiveToolMode());
    }

    public void dispose() {
        controller.removeToolListener(toolListener);
    }

    private void addToolToggle(
            JPanel container,
            ButtonGroup group,
            AppController.ToolMode mode,
            Action action,
            String label) {
        JToggleButton btn = new JToggleButton(action) {
            @Override
            protected void paintComponent(Graphics g) {
                paintToolButtonBackground(this, g, isSelected());
                super.paintComponent(g);
            }
        };
        configureFlatButton(btn, label);
        btn.getAccessibleContext().setAccessibleName(label);
        btn.setPreferredSize(new Dimension(label.length() > 2 ? 76 : 64, 34));
        group.add(btn);
        toolButtons.put(mode, btn);
        container.add(btn);
    }

    private JButton createIconButton(Action action, String fixedLabel) {
        JButton btn = new JButton(action) {
            @Override
            public void setText(String text) {
                // Keep toolbar button width stable even as Undo/Redo action NAME updates for the menu.
                super.setText(fixedLabel);
            }

            @Override
            protected void paintComponent(Graphics g) {
                paintToolButtonBackground(this, g, false);
                super.paintComponent(g);
            }
        };
        configureFlatButton(btn, fixedLabel);
        return btn;
    }

    private JButton createPrimaryPlayButton(Action action) {
        JButton btn = new JButton(action) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color bg = getModel().isPressed() || getModel().isRollover()
                            ? UiTheme.ACCENT_HOVER
                            : UiTheme.ACCENT;
                    g2.setColor(bg);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        btn.setText("开始放映");
        btn.setFont(UiTheme.UI_FONT_BOLD);
        btn.setForeground(Color.WHITE);
        btn.setIconTextGap(6);
        btn.setFocusPainted(false);
        btn.setContentAreaFilled(false);
        btn.setOpaque(false);
        btn.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private void configureFlatButton(AbstractButton btn, String label) {
        btn.setText(label);
        if (label.isBlank()) {
            btn.getAccessibleContext().setAccessibleName((String) btn.getAction().getValue(Action.NAME));
        }
        btn.setFont(UiTheme.UI_FONT);
        btn.setForeground(UiTheme.TEXT_PRIMARY);
        btn.setIconTextGap(5);
        btn.setFocusPainted(false);
        btn.setContentAreaFilled(false);
        btn.setOpaque(false);
        btn.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        btn.setRolloverEnabled(true);
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private void paintToolButtonBackground(AbstractButton btn, Graphics g, boolean selected) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (selected) {
                g2.setColor(UiTheme.ACCENT_LIGHT);
                g2.fillRoundRect(0, 0, btn.getWidth(), btn.getHeight(), 12, 12);
                g2.setColor(UiTheme.ACCENT_BORDER);
                g2.drawRoundRect(0, 0, btn.getWidth() - 1, btn.getHeight() - 1, 12, 12);
            } else if (btn.isEnabled() && (btn.getModel().isRollover() || btn.getModel().isPressed())) {
                g2.setColor(new Color(0xF1, 0xF5, 0xF9));
                g2.fillRoundRect(0, 0, btn.getWidth(), btn.getHeight(), 12, 12);
            }
        } finally {
            g2.dispose();
        }
    }

    private JComponent createDivider() {
        JPanel divider = new JPanel();
        divider.setBackground(UiTheme.BORDER_SUBTLE);
        divider.setPreferredSize(new Dimension(1, 20));
        JPanel wrap = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 2));
        wrap.setOpaque(false);
        wrap.add(divider);
        return wrap;
    }

    private void syncSelectedTool(AppController.ToolMode mode) {
        JToggleButton btn = toolButtons.get(mode);
        if (btn != null && !btn.isSelected()) {
            btn.setSelected(true);
        }
        toolButtons.forEach((key, button) ->
                button.setForeground(key == mode ? UiTheme.ACCENT : UiTheme.TEXT_PRIMARY));
        repaint();
    }
}
