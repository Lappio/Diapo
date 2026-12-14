package com.slideshow.command;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import java.util.Objects;

/**
 * Updates the {@link TextStyle} of a {@link TextElement}.
 */
public final class UpdateTextStyleCommand implements Command {
    private final Presentation presentation;
    private final Slide slide;
    private final TextElement element;
    private final TextStyle oldStyle;
    private final TextStyle newStyle;

    public UpdateTextStyleCommand(
            Presentation presentation,
            Slide slide,
            TextElement element,
            TextStyle newStyle) {
        this(
                presentation,
                slide,
                element,
                Objects.requireNonNull(element, "element must not be null").getTextStyle(),
                newStyle);
    }

    public UpdateTextStyleCommand(
            Presentation presentation,
            Slide slide,
            TextElement element,
            TextStyle oldStyle,
            TextStyle newStyle) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.element = Objects.requireNonNull(element, "element must not be null");
        this.oldStyle = Objects.requireNonNull(oldStyle, "oldStyle must not be null");
        this.newStyle = Objects.requireNonNull(newStyle, "newStyle must not be null");
    }

    @Override
    public void execute() {
        element.setTextStyle(newStyle);
        presentation.notifyElementChanged(slide, element);
    }

    @Override
    public void undo() {
        element.setTextStyle(oldStyle);
        presentation.notifyElementChanged(slide, element);
    }

    @Override
    public String getDescription() {
        return "Update Text Style";
    }
}
