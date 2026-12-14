package com.slideshow.view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.UIManager;
import javax.swing.border.Border;

/**
 * Centralized modern light-theme visual tokens, Chinese-friendly font resolution,
 * and DPI-independent Java2D vector icons for the SlideShow desktop UI.
 */
public final class UiTheme {
    public static final Color CANVAS_BG = new Color(0xECEEF1);
    public static final Color PANEL_BG = new Color(0xFAFAFB);
    public static final Color SURFACE_BG = Color.WHITE;
    public static final Color TOOLBAR_BG = Color.WHITE;
    public static final Color STATUS_BG = Color.WHITE;

    public static final Color BORDER_COLOR = new Color(0xDADCE1);
    public static final Color BORDER_SUBTLE = new Color(0xE8E9ED);

    public static final Color ACCENT = new Color(0xC54124);
    public static final Color ACCENT_HOVER = new Color(0xAA331B);
    public static final Color ACCENT_LIGHT = new Color(0xFDEAE4);
    public static final Color ACCENT_BORDER = new Color(0xF7B6A4);

    public static final Color TEXT_PRIMARY = new Color(0x24252B);
    public static final Color TEXT_SECONDARY = new Color(0x52565F);
    public static final Color TEXT_MUTED = new Color(0x6D727D);
    public static final Color DANGER = new Color(0xC32D29);
    public static final Color ICON_COLOR = new Color(0x41454F);

    public static final Color[] QUICK_PALETTE = {
            Color.WHITE,
            new Color(0xF1, 0xF5, 0xF9),
            new Color(0xCB, 0xD5, 0xE1),
            new Color(0x64, 0x74, 0x8B),
            new Color(0x1E, 0x29, 0x3B),
            new Color(0x0F, 0x17, 0x2A),
            new Color(0xEF, 0x44, 0x44),
            new Color(0xF9, 0x73, 0x16),
            new Color(0xEA, 0xB3, 0x08),
            new Color(0x22, 0xC5, 0x5E),
            new Color(0x06, 0xB6, 0xD4),
            new Color(0x25, 0x63, 0xEB),
            new Color(0x4F, 0x46, 0xE5),
            new Color(0x93, 0x33, 0xEA),
            new Color(0xEC, 0x48, 0x99),
            new Color(0xFE, 0xF3, 0xC7)
    };

    public static final String UI_FONT_FAMILY = resolveUiFontFamily();
    public static final Font UI_FONT = new Font(UI_FONT_FAMILY, Font.PLAIN, 13);
    public static final Font UI_FONT_BOLD = new Font(UI_FONT_FAMILY, Font.BOLD, 13);
    public static final Font UI_FONT_SMALL = new Font(UI_FONT_FAMILY, Font.PLAIN, 12);
    public static final Font UI_FONT_SECTION = new Font(UI_FONT_FAMILY, Font.BOLD, 13);

    public enum IconKind {
        LOGO,
        HOME,
        PLUS,
        CLOCK,
        STAR,
        SAVED,
        SEARCH,
        BACK,
        NEXT,
        DOWN,
        HELP,
        MORE,
        NEW_FILE,
        OPEN_FILE,
        SAVE_FILE,
        UNDO,
        REDO,
        SELECT,
        TEXT,
        LINE,
        RECTANGLE,
        CIRCLE,
        ELLIPSE,
        IMAGE,
        NEW_SLIDE,
        DUPLICATE_SLIDE,
        DELETE,
        PLAY,
        MOVE_UP,
        MOVE_DOWN,
        COPY,
        PASTE
    }

    private UiTheme() {
    }

    public static void installGlobalDefaults() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Keep default Swing LookAndFeel if system LAF is unavailable.
        }

        String[] fontKeys = {
                "Button.font", "ToggleButton.font", "RadioButton.font", "CheckBox.font",
                "ComboBox.font", "Label.font", "List.font", "MenuBar.font", "MenuItem.font",
                "Menu.font", "PopupMenu.font", "OptionPane.font", "Panel.font",
                "ScrollPane.font", "Spinner.font", "TabbedPane.font", "TextField.font",
                "TextArea.font", "TitledBorder.font", "ToolBar.font", "ToolTip.font"
        };
        for (String key : fontKeys) {
            UIManager.put(key, UI_FONT);
        }
        UIManager.put("ToolTip.background", new Color(0x1E, 0x29, 0x3B));
        UIManager.put("ToolTip.foreground", Color.WHITE);
        UIManager.put("ToolTip.border", BorderFactory.createEmptyBorder(4, 8, 4, 8));
        UIManager.put("SplitPane.border", BorderFactory.createEmptyBorder());
        UIManager.put("SplitPaneDivider.border", BorderFactory.createEmptyBorder());
    }

    public static Border createSectionBorder(String title) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(13, 14, 14, 14));
    }

    public static String toHexString(Color color) {
        if (color == null) {
            return "#000000";
        }
        return String.format("#%02X%02X%02X", color.getRed(), color.getGreen(), color.getBlue());
    }

    public static Icon createIcon(IconKind kind) {
        return createIcon(kind, 16, ICON_COLOR);
    }

    public static Icon createIcon(IconKind kind, int size, Color color) {
        return new VectorIcon(kind, size, color);
    }

    public static Icon createColorSwatchIcon(Color color, int size) {
        return new ColorSwatchIcon(color == null ? Color.WHITE : color, size);
    }

    private static String resolveUiFontFamily() {
        Set<String> available = new HashSet<>();
        try {
            GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
            for (String f : ge.getAvailableFontFamilyNames()) {
                available.add(f.toLowerCase(Locale.ROOT));
            }
            for (String f : ge.getAvailableFontFamilyNames(Locale.ROOT)) {
                available.add(f.toLowerCase(Locale.ROOT));
            }
        } catch (Throwable ignored) {
            return Font.SANS_SERIF;
        }
        for (String candidate : Arrays.asList("Microsoft YaHei UI", "Microsoft YaHei", "PingFang SC", "Noto Sans CJK SC", "Segoe UI")) {
            if (available.contains(candidate.toLowerCase(Locale.ROOT))) {
                return candidate;
            }
        }
        return Font.SANS_SERIF;
    }

    private static final class ColorSwatchIcon implements Icon {
        private final Color color;
        private final int size;

        private ColorSwatchIcon(Color color, int size) {
            this.color = color;
            this.size = size;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D rect = new RoundRectangle2D.Double(x + 1, y + 1, size - 2, size - 2, 4, 4);
                g2.setColor(color);
                g2.fill(rect);
                g2.setColor(BORDER_COLOR);
                g2.setStroke(new BasicStroke(1.0f));
                g2.draw(rect);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }

    private static final class VectorIcon implements Icon {
        private final IconKind kind;
        private final int size;
        private final Color color;

        private VectorIcon(IconKind kind, int size, Color color) {
            this.kind = kind;
            this.size = size;
            this.color = color;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.translate(x, y);
                double scale = size / 16.0;
                g2.scale(scale, scale);
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                Color drawColor = (c != null && !c.isEnabled()) ? new Color(0x94, 0xA3, 0xB8) : color;
                g2.setColor(drawColor);
                g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                paintVector(g2, drawColor);
            } finally {
                g2.dispose();
            }
        }

        private void paintVector(Graphics2D g2, Color drawColor) {
            switch (kind) {
                case LOGO -> {
                    g2.setColor(new Color(0xFFAD72));
                    g2.fill(new RoundRectangle2D.Double(4, 1, 12, 10, 2.5, 2.5));
                    g2.setColor(new Color(0xF36438));
                    g2.fill(new RoundRectangle2D.Double(2, 3, 12, 10, 2.5, 2.5));
                    g2.setColor(ACCENT);
                    g2.fill(new RoundRectangle2D.Double(0, 5, 12, 10, 2.5, 2.5));
                    g2.setColor(Color.WHITE);
                    g2.fillPolygon(new int[] { 5, 9, 5 }, new int[] { 7, 10, 13 }, 3);
                }
                case HOME -> {
                    Path2D roof = new Path2D.Double();
                    roof.moveTo(2, 7);
                    roof.lineTo(8, 1.8);
                    roof.lineTo(14, 7);
                    roof.lineTo(14, 14);
                    roof.lineTo(10, 14);
                    roof.lineTo(10, 9.5);
                    roof.lineTo(6, 9.5);
                    roof.lineTo(6, 14);
                    roof.lineTo(2, 14);
                    roof.closePath();
                    g2.draw(roof);
                }
                case PLUS -> {
                    g2.drawLine(8, 2, 8, 14);
                    g2.drawLine(2, 8, 14, 8);
                }
                case CLOCK -> {
                    g2.draw(new Ellipse2D.Double(1.5, 1.5, 13, 13));
                    g2.drawLine(8, 4, 8, 8);
                    g2.drawLine(8, 8, 11, 10);
                }
                case STAR, SAVED -> {
                    Path2D star = new Path2D.Double();
                    star.moveTo(8, 1);
                    for (int i = 1; i < 10; i++) {
                        double angle = i * Math.PI / 5;
                        double radius = i % 2 == 0 ? 7 : 3.6;
                        star.lineTo(8 + radius * Math.sin(angle), 8 - radius * Math.cos(angle));
                    }
                    star.closePath();
                    if (kind == IconKind.SAVED) {
                        g2.fill(star);
                    } else {
                        g2.draw(star);
                    }
                }
                case SEARCH -> {
                    g2.draw(new Ellipse2D.Double(1.8, 1.8, 9.8, 9.8));
                    g2.drawLine(10, 10, 14, 14);
                }
                case BACK -> {
                    g2.drawLine(2, 8, 14, 8);
                    g2.drawLine(2, 8, 7, 3);
                    g2.drawLine(2, 8, 7, 13);
                }
                case DOWN -> {
                    g2.drawLine(3, 6, 8, 11);
                    g2.drawLine(8, 11, 13, 6);
                }
                case NEXT -> {
                    g2.drawLine(6, 3, 11, 8);
                    g2.drawLine(11, 8, 6, 13);
                }
                case HELP -> {
                    g2.draw(new Ellipse2D.Double(1.5, 1.5, 13, 13));
                    g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
                    g2.drawString("?", 5, 12);
                }
                case MORE -> {
                    for (int x = 2; x <= 12; x += 5) {
                        g2.fill(new Ellipse2D.Double(x, 7, 2.2, 2.2));
                    }
                }
                case NEW_FILE -> {
                    Path2D doc = new Path2D.Double();
                    doc.moveTo(3, 1.5);
                    doc.lineTo(9.5, 1.5);
                    doc.lineTo(13, 5);
                    doc.lineTo(13, 14.5);
                    doc.lineTo(3, 14.5);
                    doc.closePath();
                    g2.draw(doc);
                    g2.draw(new Line2D.Double(9.5, 1.5, 9.5, 5));
                    g2.draw(new Line2D.Double(9.5, 5, 13, 5));
                }
                case OPEN_FILE -> {
                    Path2D folder = new Path2D.Double();
                    folder.moveTo(1.5, 4);
                    folder.lineTo(6, 4);
                    folder.lineTo(7.5, 5.8);
                    folder.lineTo(14.5, 5.8);
                    folder.lineTo(13.2, 13.5);
                    folder.lineTo(2.2, 13.5);
                    folder.closePath();
                    g2.draw(folder);
                }
                case SAVE_FILE -> {
                    g2.draw(new RoundRectangle2D.Double(2, 2, 12, 12, 2, 2));
                    g2.draw(new Rectangle2D.Double(4.5, 2, 7, 4.2));
                    g2.draw(new Rectangle2D.Double(4.5, 9, 7, 5));
                }
                case UNDO -> {
                    Path2D p = new Path2D.Double();
                    p.moveTo(6, 4.5);
                    p.lineTo(2.5, 7.5);
                    p.lineTo(6, 10.5);
                    g2.draw(p);
                    Path2D arc = new Path2D.Double();
                    arc.moveTo(3, 7.5);
                    arc.lineTo(9.5, 7.5);
                    arc.quadTo(13.5, 7.5, 13.5, 11);
                    arc.quadTo(13.5, 13.5, 10.5, 13.5);
                    g2.draw(arc);
                }
                case REDO -> {
                    Path2D p = new Path2D.Double();
                    p.moveTo(10, 4.5);
                    p.lineTo(13.5, 7.5);
                    p.lineTo(10, 10.5);
                    g2.draw(p);
                    Path2D arc = new Path2D.Double();
                    arc.moveTo(13, 7.5);
                    arc.lineTo(6.5, 7.5);
                    arc.quadTo(2.5, 7.5, 2.5, 11);
                    arc.quadTo(2.5, 13.5, 5.5, 13.5);
                    g2.draw(arc);
                }
                case SELECT -> {
                    Path2D arrow = new Path2D.Double();
                    arrow.moveTo(3.5, 2);
                    arrow.lineTo(3.5, 13.5);
                    arrow.lineTo(6.8, 10.2);
                    arrow.lineTo(9.5, 14.2);
                    arrow.lineTo(11.3, 13.2);
                    arrow.lineTo(8.6, 9.2);
                    arrow.lineTo(12.8, 9.2);
                    arrow.closePath();
                    g2.fill(arrow);
                }
                case TEXT -> {
                    g2.draw(new Line2D.Double(3, 3, 13, 3));
                    g2.draw(new Line2D.Double(8, 3, 8, 13.5));
                    g2.draw(new Line2D.Double(5.5, 13.5, 10.5, 13.5));
                }
                case LINE -> {
                    g2.draw(new Line2D.Double(2.5, 13.5, 13.5, 2.5));
                    g2.fill(new Ellipse2D.Double(1.3, 12.3, 2.5, 2.5));
                    g2.fill(new Ellipse2D.Double(12.2, 1.3, 2.5, 2.5));
                }
                case RECTANGLE -> {
                    g2.setColor(new Color(drawColor.getRed(), drawColor.getGreen(), drawColor.getBlue(), 38));
                    g2.fill(new Rectangle2D.Double(2, 3.5, 12, 9));
                    g2.setColor(drawColor);
                    g2.draw(new Rectangle2D.Double(2, 3.5, 12, 9));
                }
                case CIRCLE -> {
                    g2.setColor(new Color(drawColor.getRed(), drawColor.getGreen(), drawColor.getBlue(), 38));
                    g2.fill(new Ellipse2D.Double(2.5, 2.5, 11, 11));
                    g2.setColor(drawColor);
                    g2.draw(new Ellipse2D.Double(2.5, 2.5, 11, 11));
                }
                case ELLIPSE -> {
                    g2.setColor(new Color(drawColor.getRed(), drawColor.getGreen(), drawColor.getBlue(), 38));
                    g2.fill(new Ellipse2D.Double(1.5, 4, 13, 8));
                    g2.setColor(drawColor);
                    g2.draw(new Ellipse2D.Double(1.5, 4, 13, 8));
                }
                case IMAGE -> {
                    g2.draw(new RoundRectangle2D.Double(1.5, 2.5, 13, 11, 2, 2));
                    g2.fill(new Ellipse2D.Double(4.2, 4.8, 2.2, 2.2));
                    Path2D mt = new Path2D.Double();
                    mt.moveTo(2.5, 12.5);
                    mt.lineTo(6.2, 8.5);
                    mt.lineTo(9, 11);
                    mt.lineTo(11.3, 8.8);
                    mt.lineTo(13.8, 12.5);
                    g2.draw(mt);
                }
                case NEW_SLIDE -> {
                    g2.draw(new RoundRectangle2D.Double(1.5, 2.5, 13, 11, 2, 2));
                    g2.draw(new Line2D.Double(8, 5.2, 8, 10.8));
                    g2.draw(new Line2D.Double(5.2, 8, 10.8, 8));
                }
                case DUPLICATE_SLIDE -> {
                    g2.draw(new Rectangle2D.Double(4.5, 2, 9.5, 9));
                    g2.draw(new Rectangle2D.Double(2, 5, 9.5, 9));
                }
                case DELETE -> {
                    g2.draw(new Line2D.Double(3, 4.2, 13, 4.2));
                    g2.draw(new Line2D.Double(6, 2.2, 10, 2.2));
                    g2.draw(new Rectangle2D.Double(4.2, 4.2, 7.6, 9.8));
                    g2.draw(new Line2D.Double(6.6, 6.8, 6.6, 11.6));
                    g2.draw(new Line2D.Double(9.4, 6.8, 9.4, 11.6));
                }
                case PLAY -> {
                    Path2D tri = new Path2D.Double();
                    tri.moveTo(4, 2.5);
                    tri.lineTo(13.5, 8);
                    tri.lineTo(4, 13.5);
                    tri.closePath();
                    g2.fill(tri);
                }
                case MOVE_UP -> {
                    g2.draw(new Line2D.Double(8, 3, 8, 13));
                    Path2D up = new Path2D.Double();
                    up.moveTo(4.5, 6.5);
                    up.lineTo(8, 3);
                    up.lineTo(11.5, 6.5);
                    g2.draw(up);
                }
                case MOVE_DOWN -> {
                    g2.draw(new Line2D.Double(8, 3, 8, 13));
                    Path2D down = new Path2D.Double();
                    down.moveTo(4.5, 9.5);
                    down.lineTo(8, 13);
                    down.lineTo(11.5, 9.5);
                    g2.draw(down);
                }
                case COPY -> {
                    g2.draw(new Rectangle2D.Double(5, 2, 8.5, 10));
                    g2.draw(new Rectangle2D.Double(2.5, 4.5, 8.5, 10));
                }
                case PASTE -> {
                    g2.draw(new RoundRectangle2D.Double(3, 3.5, 10, 11, 2, 2));
                    g2.draw(new Rectangle2D.Double(5.5, 1.8, 5, 2.5));
                }
            }
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }
}
