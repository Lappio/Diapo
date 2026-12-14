package com.slideshow.model;

import java.util.Objects;

/**
 * Text box element containing plain text and a uniform {@link TextStyle}.
 */
public final class TextElement extends SlideElement {
    private String text;
    private TextStyle textStyle;

    public TextElement(
            double x,
            double y,
            double width,
            double height,
            String text,
            TextStyle textStyle) {
        this(generateId(), x, y, width, height, text, textStyle);
    }

    public TextElement(
            String id,
            double x,
            double y,
            double width,
            double height,
            String text,
            TextStyle textStyle) {
        super(id, x, y, width, height);
        this.text = text == null ? "" : text;
        this.textStyle = textStyle == null ? TextStyle.defaultStyle() : textStyle;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text == null ? "" : text;
    }

    public TextStyle getTextStyle() {
        return textStyle;
    }

    public void setTextStyle(TextStyle textStyle) {
        this.textStyle = Objects.requireNonNull(textStyle, "textStyle must not be null");
    }

    @Override
    public TextElement snapshotCopy() {
        return new TextElement(id, x, y, width, height, text, textStyle.copy());
    }

    @Override
    public TextElement duplicateWithNewId() {
        return new TextElement(generateId(), x, y, width, height, text, textStyle.copy());
    }
}
