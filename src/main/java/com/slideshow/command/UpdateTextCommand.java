package com.slideshow.command;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.model.TextElement;
import java.util.Objects;

/**
 * Updates the text content of a {@link TextElement}.
 */
public final class UpdateTextCommand implements Command {
    private final Presentation presentation;
    private final Slide slide;
    private final TextElement element;
    private final String oldText;
    private final String newText;

    public UpdateTextCommand(Presentation presentation, Slide slide, TextElement element, String newText) {
        this(presentation, slide, element, Objects.requireNonNull(element, "element must not be null").getText(), newText);
    }

    public UpdateTextCommand(
            Presentation presentation,
            Slide slide,
            TextElement element,
            String oldText,
            String newText) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.element = Objects.requireNonNull(element, "element must not be null");
        this.oldText = oldText == null ? "" : oldText;
        this.newText = newText == null ? "" : newText;
    }

    @Override
    public void execute() {
        element.setText(newText);
        presentation.notifyElementChanged(slide, element);
    }

    @Override
    public void undo() {
        element.setText(oldText);
        presentation.notifyElementChanged(slide, element);
    }

    @Override
    public String getDescription() {
        return "Edit Text";
    }
}
