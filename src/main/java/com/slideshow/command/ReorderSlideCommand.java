package com.slideshow.command;

import com.slideshow.model.Presentation;
import java.util.Objects;

/**
 * Reorders a slide from {@code fromIndex} to {@code toIndex} within a {@link Presentation}.
 */
public final class ReorderSlideCommand implements Command {
    private final Presentation presentation;
    private final int fromIndex;
    private final int toIndex;

    public ReorderSlideCommand(Presentation presentation, int fromIndex, int toIndex) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.fromIndex = fromIndex;
        this.toIndex = toIndex;
    }

    @Override
    public void execute() {
        presentation.moveSlide(fromIndex, toIndex);
    }

    @Override
    public void undo() {
        presentation.moveSlide(toIndex, fromIndex);
    }

    @Override
    public String getDescription() {
        return "Reorder Slide";
    }
}
