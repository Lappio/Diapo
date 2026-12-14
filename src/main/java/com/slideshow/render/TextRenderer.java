package com.slideshow.render;

import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.font.FontRenderContext;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.Rectangle2D;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Renders {@link TextElement} using Java2D {@link AttributedString}, {@link TextAttribute},
 * {@link LineBreakMeasurer}, and {@link TextLayout}.
 *
 * <p>Supports multi-paragraph {@code \n} text, CJK/Latin mixed wrapping, LEFT/CENTER/RIGHT alignment,
 * bold/italic/underline/strikethrough styles, overflow clipping to the text box, and logical font
 * fallback to {@link Font#SANS_SERIF} when the requested font family is unavailable.
 */
public final class TextRenderer {
    public static final double HORIZONTAL_PADDING = 4.0;
    public static final double VERTICAL_PADDING = 4.0;

    private static final Map<String, String> AVAILABLE_FONT_FAMILIES = loadAvailableFontFamilies();

    private static final int MAX_CACHED_CHARACTERS = 1024;
    private final RenderCache<LayoutKey, List<Line>> layouts = new RenderCache<>(256);

    // Position is deliberately absent: moving a text box does not change its line breaks.
    private record LayoutKey(String text, TextStyle style, double width, double height, FontRenderContext frc) {
    }

    private record Line(TextLayout layout, double x, double baseline) {
        void draw(Graphics2D g, Rectangle2D bounds) {
            layout.draw(g, (float) (bounds.getX() + x), (float) (bounds.getY() + baseline));
        }
    }

    public void renderText(Graphics2D g2, TextElement element) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(element, "element must not be null");

        String rawText = element.getText();
        if (rawText == null || rawText.isEmpty()) {
            return;
        }
        Rectangle2D bounds = element.getBounds();
        if (bounds.getWidth() <= 0.0 || bounds.getHeight() <= 0.0) {
            return;
        }

        TextStyle style = element.getTextStyle();
        if (style.getColor().getAlpha() == 0) {
            return;
        }

        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.clip(bounds);
            LayoutKey key = new LayoutKey(rawText, style, bounds.getWidth(), bounds.getHeight(),
                    g.getFontRenderContext());
            if (rawText.length() > MAX_CACHED_CHARACTERS) {
                // Stream large boxes rather than retaining their source and glyphs.
                layout(key, line -> line.draw(g, bounds));
            } else {
                for (Line line : layouts.get(key, TextRenderer::measureLines)) {
                    line.draw(g, bounds);
                }
            }
        } finally {
            g.dispose();
        }
    }

    private static List<Line> measureLines(LayoutKey key) {
        List<Line> lines = new ArrayList<>();
        layout(key, lines::add);
        return List.copyOf(lines);
    }

    private static void layout(LayoutKey key, Consumer<Line> output) {
        TextStyle style = key.style();
        var attributes = buildTextAttributes(style, resolveFontFamily(style.getFontFamily()));
        double padX = Math.min(HORIZONTAL_PADDING, key.width() / 4.0);
        double penY = Math.min(VERTICAL_PADDING, key.height() / 4.0);
        float width = (float) Math.max(1.0, key.width() - 2.0 * padX);
        double emptyLineHeight = 0.0;
        var paragraphs = key.text().lines().iterator();
        while (penY <= key.height() && paragraphs.hasNext()) {
            String paragraph = paragraphs.next();
            if (paragraph.isEmpty()) {
                if (emptyLineHeight == 0.0) {
                    emptyLineHeight = computeDefaultLineHeight(attributes, key.frc());
                }
                penY += emptyLineHeight;
                continue;
            }
            var iterator = new AttributedString(paragraph, attributes).getIterator();
            LineBreakMeasurer measurer = new LineBreakMeasurer(iterator, key.frc());
            while (penY <= key.height() && measurer.getPosition() < iterator.getEndIndex()) {
                int previous = measurer.getPosition();
                TextLayout line = measurer.nextLayout(width);
                if (line == null || measurer.getPosition() <= previous) {
                    break;
                }
                double baseline = penY + line.getAscent();
                double x = computeAlignedX(padX, width, line, style.getAlignment());
                output.accept(new Line(line, x, baseline));
                penY = baseline + line.getDescent() + line.getLeading();
            }
        }
    }

    /**
     * Resolves a requested font family name against system fonts and Java logical fonts,
     * falling back to {@link Font#SANS_SERIF} when unavailable.
     */
    public static String resolveFontFamily(String requestedFamily) {
        if (requestedFamily == null || requestedFamily.isBlank()) {
            return Font.SANS_SERIF;
        }
        String key = requestedFamily.trim().toLowerCase(Locale.ROOT);
        String resolved = AVAILABLE_FONT_FAMILIES.get(key);
        return resolved != null ? resolved : Font.SANS_SERIF;
    }

    private static Map<TextAttribute, Object> buildTextAttributes(TextStyle style, String resolvedFamily) {
        Map<TextAttribute, Object> attrs = new HashMap<>();
        attrs.put(TextAttribute.FAMILY, resolvedFamily);
        attrs.put(TextAttribute.SIZE, (float) style.getFontSize());
        attrs.put(TextAttribute.FOREGROUND, style.getColor());
        attrs.put(
                TextAttribute.WEIGHT,
                style.isBold() ? TextAttribute.WEIGHT_BOLD : TextAttribute.WEIGHT_REGULAR);
        attrs.put(
                TextAttribute.POSTURE,
                style.isItalic() ? TextAttribute.POSTURE_OBLIQUE : TextAttribute.POSTURE_REGULAR);
        if (style.isUnderline()) {
            attrs.put(TextAttribute.UNDERLINE, TextAttribute.UNDERLINE_ON);
        }
        if (style.isStrikethrough()) {
            attrs.put(TextAttribute.STRIKETHROUGH, TextAttribute.STRIKETHROUGH_ON);
        }
        return attrs;
    }

    private static double computeDefaultLineHeight(Map<TextAttribute, Object> attributes, FontRenderContext frc) {
        AttributedString sample = new AttributedString(" ", attributes);
        TextLayout layout = new TextLayout(sample.getIterator(), frc);
        return Math.max(1.0, layout.getAscent() + layout.getDescent() + layout.getLeading());
    }

    private static double computeAlignedX(
            double contentX,
            float wrappingWidth,
            TextLayout layout,
            TextStyle.TextAlignment alignment) {
        float visibleAdvance = layout.getVisibleAdvance();
        return switch (alignment) {
            case LEFT -> contentX;
            case CENTER -> contentX + Math.max(0.0, (wrappingWidth - visibleAdvance) / 2.0);
            case RIGHT -> contentX + Math.max(0.0, wrappingWidth - visibleAdvance);
        };
    }

    private static Map<String, String> loadAvailableFontFamilies() {
        Map<String, String> map = new HashMap<>();
        registerLogicalFont(map, Font.SANS_SERIF);
        registerLogicalFont(map, Font.SERIF);
        registerLogicalFont(map, Font.MONOSPACED);
        registerLogicalFont(map, Font.DIALOG);
        registerLogicalFont(map, Font.DIALOG_INPUT);
        try {
            GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
            for (String family : ge.getAvailableFontFamilyNames(Locale.ROOT)) {
                if (family != null && !family.isBlank()) {
                    map.putIfAbsent(family.toLowerCase(Locale.ROOT), family);
                }
            }
            for (String family : ge.getAvailableFontFamilyNames()) {
                if (family != null && !family.isBlank()) {
                    map.putIfAbsent(family.toLowerCase(Locale.ROOT), family);
                }
            }
        } catch (Throwable ignored) {
            // Fall back to registered Java logical fonts in minimal headless environments.
        }
        return Map.copyOf(map);
    }

    private static void registerLogicalFont(Map<String, String> map, String logicalName) {
        map.put(logicalName.toLowerCase(Locale.ROOT), logicalName);
    }
}
