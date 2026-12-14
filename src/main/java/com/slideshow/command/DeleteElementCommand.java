package com.slideshow.command;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.util.Objects;

/**
 * Removes a {@link SlideElement} from a {@link Slide} and restores it at its exact Z-order index on undo.
 */
public final class DeleteElementCommand implements Command {
    private final Presentation presentation;
    private final Slide slide;
    private final SlideElement element;
    private int removedIndex = -1;

    public DeleteElementCommand(Presentation presentation, Slide slide, SlideElement element) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.element = Objects.requireNonNull(element, "element must not be null");
    }

    @Override
    public void execute() {
        int index = slide.indexOfElement(element);
        if (index < 0) {
            throw new IllegalStateException("Element not found on slide: " + element.getId());
        }
        this.removedIndex = index;
        presentation.removeElement(slide, index);
    }

    @Override
    public void undo() {
        int insertAt = Math.max(0, Math.min(removedIndex, slide.getElementCount()));
        presentation.addElement(slide, insertAt, element);
    }

    public SlideElement getElement() {
        return element;
    }

    @Override
    public String getDescription() {
        return "Delete Element";
    }
}
