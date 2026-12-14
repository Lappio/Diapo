package com.slideshow.command;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.util.Objects;

/**
 * Reorders an element's Z-order position on a {@link Slide}.
 */
public final class ChangeZOrderCommand implements Command {

    public enum Operation {
        BRING_TO_FRONT,
        SEND_TO_BACK,
        BRING_FORWARD,
        SEND_BACKWARD
    }

    private final Presentation presentation;
    private final Slide slide;
    private final SlideElement element;
    private final Operation operation;
    private final Integer explicitTargetIndex;

    private int oldIndex = -1;
    private int newIndex = -1;

    public ChangeZOrderCommand(
            Presentation presentation,
            Slide slide,
            SlideElement element,
            Operation operation) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.element = Objects.requireNonNull(element, "element must not be null");
        this.operation = Objects.requireNonNull(operation, "operation must not be null");
        this.explicitTargetIndex = null;
    }

    public ChangeZOrderCommand(
            Presentation presentation,
            Slide slide,
            SlideElement element,
            int targetIndex) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.element = Objects.requireNonNull(element, "element must not be null");
        this.operation = null;
        this.explicitTargetIndex = targetIndex;
    }

    @Override
    public void execute() {
        int current = slide.indexOfElement(element);
        if (current < 0) {
            throw new IllegalStateException("Element not found on slide: " + element.getId());
        }
        int lastIndex = slide.getElementCount() - 1;
        int target;
        if (explicitTargetIndex != null) {
            target = Math.max(0, Math.min(explicitTargetIndex, lastIndex));
        } else {
            target = switch (operation) {
                case BRING_TO_FRONT -> lastIndex;
                case SEND_TO_BACK -> 0;
                case BRING_FORWARD -> Math.min(lastIndex, current + 1);
                case SEND_BACKWARD -> Math.max(0, current - 1);
            };
        }
        this.oldIndex = current;
        this.newIndex = target;
        if (oldIndex != newIndex) {
            slide.moveElement(oldIndex, newIndex);
            presentation.notifySlideChanged(slide);
        }
    }

    @Override
    public void undo() {
        if (oldIndex >= 0 && newIndex >= 0 && oldIndex != newIndex) {
            slide.moveElement(newIndex, oldIndex);
            presentation.notifySlideChanged(slide);
        }
    }

    @Override
    public String getDescription() {
        return "Change Layer Order";
    }
}
