package com.slideshow.command;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import java.util.Objects;

/**
 * Inserts a new blank or duplicated {@link Slide} into a {@link Presentation}.
 */
public final class AddSlideCommand implements Command {
    private final Presentation presentation;
    private final Slide slide;
    private final int insertIndex;
    private final String description;

    public AddSlideCommand(Presentation presentation, int insertIndex) {
        this(presentation, new Slide(), insertIndex, "Add Slide");
    }

    public AddSlideCommand(Presentation presentation, Slide slide, int insertIndex) {
        this(presentation, slide, insertIndex, "Add Slide");
    }

    private AddSlideCommand(Presentation presentation, Slide slide, int insertIndex, String description) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.insertIndex = Math.max(0, insertIndex);
        this.description = description;
    }

    public static AddSlideCommand blank(Presentation presentation, int insertIndex) {
        return new AddSlideCommand(presentation, new Slide(), insertIndex, "Add Blank Slide");
    }

    public static AddSlideCommand duplicate(Presentation presentation, int sourceIndex) {
        Objects.requireNonNull(presentation, "presentation must not be null");
        Slide copy = presentation.getSlide(sourceIndex).duplicateWithNewId();
        return new AddSlideCommand(presentation, copy, sourceIndex + 1, "Duplicate Slide");
    }

    @Override
    public void execute() {
        int clamped = Math.max(0, Math.min(insertIndex, presentation.getSlideCount()));
        presentation.addSlide(clamped, slide);
    }

    @Override
    public void undo() {
        presentation.removeSlide(slide);
    }

    public Slide getAddedSlide() {
        return slide;
    }

    @Override
    public String getDescription() {
        return description;
    }
}
