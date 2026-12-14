package com.slideshow.view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.plaf.basic.BasicButtonUI;

/** Consistent rounded buttons across native Swing look and feels. */
final class FlatButton extends JButton {
    enum Style { PLAIN, OUTLINE, PRIMARY, TAB }

    private final Style style;

    FlatButton(String text, Style style, Runnable action) {
        super(text);
        this.style = style;
        setUI(new BasicButtonUI());
        setOpaque(false);
        setContentAreaFilled(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        setFont(UiTheme.UI_FONT);
        setIconTextGap(8);
        setForeground(style == Style.PRIMARY ? Color.WHITE : UiTheme.TEXT_PRIMARY);
        addActionListener(e -> action.run());
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean hovered = getModel().isPressed() || getModel().isRollover();
            if (style == Style.PRIMARY) {
                g.setColor(hovered ? UiTheme.ACCENT_HOVER : UiTheme.ACCENT);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            } else if (style == Style.TAB && isSelected()) {
                g.setColor(UiTheme.ACCENT);
                g.fillRoundRect(0, getHeight() - 3, getWidth(), 3, 3, 3);
            } else if (isSelected() || hovered) {
                g.setColor(isSelected() ? UiTheme.ACCENT_LIGHT : new Color(0xEEEFF2));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            }
            if (style == Style.OUTLINE || hasFocus()) {
                g.setStroke(new BasicStroke(hasFocus() ? 1.8f : 1));
                g.setColor(hasFocus() ? UiTheme.ACCENT_BORDER : UiTheme.BORDER_COLOR);
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 14, 14);
            }
        } finally {
            g.dispose();
        }
        super.paintComponent(graphics);
    }
}
