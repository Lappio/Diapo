package com.slideshow.model;

import java.awt.Color;
import java.util.Objects;

/**
 * Immutable text styling specification applied to a {@link TextElement}.
 */
public final class TextStyle {
    public static final String DEFAULT_FONT_FAMILY = "SansSerif";
    public static final double DEFAULT_FONT_SIZE = 24.0;
    public static final Color DEFAULT_COLOR = new Color(31, 35, 40);

    public enum TextAlignment {
        LEFT,
        CENTER,
        RIGHT
    }

    private final String fontFamily;
    private final double fontSize;
    private final Color color;
    private final boolean bold;
    private final boolean italic;
    private final boolean underline;
    private final boolean strikethrough;
    private final TextAlignment alignment;

    public TextStyle(
            String fontFamily,
            double fontSize,
            Color color,
            boolean bold,
            boolean italic,
            boolean underline,
            boolean strikethrough,
            TextAlignment alignment) {
        if (fontFamily == null || fontFamily.isBlank()) {
            this.fontFamily = DEFAULT_FONT_FAMILY;
        } else {
            this.fontFamily = fontFamily;
        }
        if (!Double.isFinite(fontSize) || fontSize <= 0.0) {
            throw new IllegalArgumentException("fontSize must be finite and positive: " + fontSize);
        }
        this.fontSize = fontSize;
        this.color = Objects.requireNonNull(color, "color must not be null");
        this.bold = bold;
        this.italic = italic;
        this.underline = underline;
        this.strikethrough = strikethrough;
        this.alignment = Objects.requireNonNull(alignment, "alignment must not be null");
    }

    public static TextStyle defaultStyle() {
        return new TextStyle(
                DEFAULT_FONT_FAMILY,
                DEFAULT_FONT_SIZE,
                DEFAULT_COLOR,
                false,
                false,
                false,
                false,
                TextAlignment.LEFT);
    }

    public String getFontFamily() {
        return fontFamily;
    }

    public double getFontSize() {
        return fontSize;
    }

    public Color getColor() {
        return color;
    }

    public boolean isBold() {
        return bold;
    }

    public boolean isItalic() {
        return italic;
    }

    public boolean isUnderline() {
        return underline;
    }

    public boolean isStrikethrough() {
        return strikethrough;
    }

    public TextAlignment getAlignment() {
        return alignment;
    }

    public TextStyle withFontFamily(String newFontFamily) {
        return new TextStyle(newFontFamily, fontSize, color, bold, italic, underline, strikethrough, alignment);
    }

    public TextStyle withFontSize(double newFontSize) {
        return new TextStyle(fontFamily, newFontSize, color, bold, italic, underline, strikethrough, alignment);
    }

    public TextStyle withColor(Color newColor) {
        return new TextStyle(fontFamily, fontSize, newColor, bold, italic, underline, strikethrough, alignment);
    }

    public TextStyle withBold(boolean newBold) {
        return new TextStyle(fontFamily, fontSize, color, newBold, italic, underline, strikethrough, alignment);
    }

    public TextStyle withItalic(boolean newItalic) {
        return new TextStyle(fontFamily, fontSize, color, bold, newItalic, underline, strikethrough, alignment);
    }

    public TextStyle withUnderline(boolean newUnderline) {
        return new TextStyle(fontFamily, fontSize, color, bold, italic, newUnderline, strikethrough, alignment);
    }

    public TextStyle withStrikethrough(boolean newStrikethrough) {
        return new TextStyle(fontFamily, fontSize, color, bold, italic, underline, newStrikethrough, alignment);
    }

    public TextStyle withAlignment(TextAlignment newAlignment) {
        return new TextStyle(fontFamily, fontSize, color, bold, italic, underline, strikethrough, newAlignment);
    }

    public TextStyle copy() {
        return this;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof TextStyle that)) {
            return false;
        }
        return Double.compare(that.fontSize, fontSize) == 0
                && bold == that.bold
                && italic == that.italic
                && underline == that.underline
                && strikethrough == that.strikethrough
                && Objects.equals(fontFamily, that.fontFamily)
                && Objects.equals(color, that.color)
                && alignment == that.alignment;
    }

    @Override
    public int hashCode() {
        return Objects.hash(fontFamily, fontSize, color, bold, italic, underline, strikethrough, alignment);
    }

    @Override
    public String toString() {
        return "TextStyle{"
                + "fontFamily='" + fontFamily + '\''
                + ", fontSize=" + fontSize
                + ", color=" + color
                + ", bold=" + bold
                + ", italic=" + italic
                + ", underline=" + underline
                + ", strikethrough=" + strikethrough
                + ", alignment=" + alignment
                + '}';
    }
}
