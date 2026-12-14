package com.slideshow.command;

import com.slideshow.model.LineElement;
import com.slideshow.model.Presentation;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.util.Objects;

/**
 * Updates the {@link ShapeStyle} of a {@link ShapeElement} or {@link LineElement}.
 */
public final class UpdateShapeStyleCommand implements Command {
    private final Presentation presentation;
    private final Slide slide;
    private final SlideElement element;
    private final ShapeStyle oldStyle;
    private final ShapeStyle newStyle;

    public UpdateShapeStyleCommand(
            Presentation presentation,
            Slide slide,
            SlideElement element,
            ShapeStyle newStyle) {
        this(presentation, slide, element, extractStyle(element), newStyle);
    }

    public UpdateShapeStyleCommand(
            Presentation presentation,
            Slide slide,
            SlideElement element,
            ShapeStyle oldStyle,
            ShapeStyle newStyle) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        Objects.requireNonNull(element, "element must not be null");
        if (!(element instanceof ShapeElement) && !(element instanceof LineElement)) {
            throw new IllegalArgumentException(
                    "UpdateShapeStyleCommand requires ShapeElement or LineElement, got " + element.getClass().getSimpleName());
        }
        this.element = element;
        this.oldStyle = Objects.requireNonNull(oldStyle, "oldStyle must not be null");
        this.newStyle = Objects.requireNonNull(newStyle, "newStyle must not be null");
    }

    private static ShapeStyle extractStyle(SlideElement element) {
        Objects.requireNonNull(element, "element must not be null");
        if (element instanceof ShapeElement shape) {
            return shape.getShapeStyle();
        }
        if (element instanceof LineElement line) {
            return line.getShapeStyle();
        }
        throw new IllegalArgumentException(
                "UpdateShapeStyleCommand requires ShapeElement or LineElement, got " + element.getClass().getSimpleName());
    }

    @Override
    public void execute() {
        applyStyle(newStyle);
        presentation.notifyElementChanged(slide, element);
    }

    @Override
    public void undo() {
        applyStyle(oldStyle);
        presentation.notifyElementChanged(slide, element);
    }

    private void applyStyle(ShapeStyle style) {
        if (element instanceof ShapeElement shape) {
            shape.setShapeStyle(style);
        } else if (element instanceof LineElement line) {
            line.setShapeStyle(style);
        }
    }

    @Override
    public String getDescription() {
        return "Update Shape Style";
    }
}
