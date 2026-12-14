package com.slideshow.command;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import java.awt.Color;
import java.util.Objects;

/**
 * Updates the background color of a {@link Slide}.
 */
public final class UpdateSlideBackgroundCommand implements Command {
    private final Presentation presentation;
    private final Slide slide;
    private final Color oldColor;
    private final Color newColor;

    public UpdateSlideBackgroundCommand(Presentation presentation, Slide slide, Color newColor) {
        this(
                presentation,
                slide,
                Objects.requireNonNull(slide, "slide must not be null").getBackgroundColor(),
                newColor);
    }

    public UpdateSlideBackgroundCommand(
            Presentation presentation,
            Slide slide,
            Color oldColor,
            Color newColor) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.oldColor = Objects.requireNonNull(oldColor, "oldColor must not be null");
        this.newColor = Objects.requireNonNull(newColor, "newColor must not be null");
    }

    @Override
    public void execute() {
        slide.setBackgroundColor(newColor);
        presentation.notifySlideChanged(slide);
    }

    @Override
    public void undo() {
        slide.setBackgroundColor(oldColor);
        presentation.notifySlideChanged(slide);
    }

    @Override
    public String getDescription() {
        return "Change Slide Background";
    }
}
