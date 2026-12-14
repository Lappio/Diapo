package com.slideshow.command;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.util.Objects;

/**
 * Adds a {@link SlideElement} to a {@link Slide} at a given Z-order index (or top of stack).
 */
public final class AddElementCommand implements Command {
    private final Presentation presentation;
    private final Slide slide;
    private final SlideElement element;
    private final int requestedIndex;
    private int insertedIndex = -1;

    public AddElementCommand(Presentation presentation, Slide slide, SlideElement element) {
        this(presentation, slide, element, -1);
    }

    public AddElementCommand(Presentation presentation, Slide slide, SlideElement element, int index) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.element = Objects.requireNonNull(element, "element must not be null");
        this.requestedIndex = index;
    }

    @Override
    public void execute() {
        int index = requestedIndex < 0 ? slide.getElementCount() : Math.min(requestedIndex, slide.getElementCount());
        this.insertedIndex = index;
        presentation.addElement(slide, index, element);
    }

    @Override
    public void undo() {
        if (insertedIndex >= 0 && insertedIndex < slide.getElementCount()
                && slide.getElement(insertedIndex) == element) {
            presentation.removeElement(slide, insertedIndex);
        } else {
            presentation.removeElement(slide, element);
        }
    }

    public SlideElement getElement() {
        return element;
    }

    @Override
    public String getDescription() {
        return "Add Element";
    }
}
