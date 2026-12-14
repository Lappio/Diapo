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
import java.text.AttributedCharacterIterator;
import java.text.AttributedString;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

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

        String resolvedFamily = resolveFontFamily(style.getFontFamily());
        Map<TextAttribute, Object> attributes = buildTextAttributes(style, resolvedFamily);

        double padX = Math.min(HORIZONTAL_PADDING, bounds.getWidth() / 4.0);
        double padY = Math.min(VERTICAL_PADDING, bounds.getHeight() / 4.0);
        double contentX = bounds.getX() + padX;
        double contentY = bounds.getY() + padY;
        float wrappingWidth = (float) Math.max(1.0, bounds.getWidth() - 2.0 * padX);
        double maxY = bounds.getMaxY();

        String normalizedText = rawText.replace("\r\n", "\n").replace('\r', '\n');
        String[] paragraphs = normalizedText.split("\n", -1);

        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.clip(bounds);
            FontRenderContext frc = g.getFontRenderContext();
            double emptyLineHeight = computeDefaultLineHeight(attributes, frc);
            double penY = contentY;

            for (String paragraph : paragraphs) {
                if (penY > maxY) {
                    break;
                }
                if (paragraph.isEmpty()) {
                    penY += emptyLineHeight;
                    continue;
                }

                AttributedString attributed = new AttributedString(paragraph, attributes);
                AttributedCharacterIterator iterator = attributed.getIterator();
                LineBreakMeasurer measurer = new LineBreakMeasurer(iterator, frc);
                int endIndex = iterator.getEndIndex();

                while (measurer.getPosition() < endIndex) {
                    int prevPos = measurer.getPosition();
                    TextLayout layout = measurer.nextLayout(wrappingWidth);
                    if (layout == null) {
                        break;
                    }

                    double ascent = layout.getAscent();
                    double descent = layout.getDescent();
                    double leading = layout.getLeading();
                    double baselineY = penY + ascent;

                    if (penY > maxY) {
                        break;
                    }

                    float drawX = computeAlignedX(contentX, wrappingWidth, layout, style.getAlignment());
                    layout.draw(g, drawX, (float) baselineY);

                    penY = baselineY + descent + leading;

                    if (measurer.getPosition() <= prevPos) {
                        break;
                    }
                }
            }
        } finally {
            g.dispose();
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

    private static float computeAlignedX(
            double contentX,
            float wrappingWidth,
            TextLayout layout,
            TextStyle.TextAlignment alignment) {
        float visibleAdvance = layout.getVisibleAdvance();
        return switch (alignment) {
            case LEFT -> (float) contentX;
            case CENTER -> (float) (contentX + Math.max(0.0, (wrappingWidth - visibleAdvance) / 2.0));
            case RIGHT -> (float) (contentX + Math.max(0.0, wrappingWidth - visibleAdvance));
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
