package com.slideshow.command;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import java.util.Objects;

/**
 * Deletes a {@link Slide} from a {@link Presentation} (guarding against removing the last slide)
 * and restores the exact slide and its elements at the original index on undo.
 */
public final class DeleteSlideCommand implements Command {
    private final Presentation presentation;
    private final int requestedIndex;
    private Slide deletedSlide;
    private int actualIndex = -1;

    public DeleteSlideCommand(Presentation presentation, int slideIndex) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.requestedIndex = slideIndex;
    }

    public DeleteSlideCommand(Presentation presentation, Slide slide) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        Objects.requireNonNull(slide, "slide must not be null");
        int idx = presentation.indexOfSlide(slide);
        if (idx < 0) {
            throw new IllegalArgumentException("Slide does not belong to presentation: " + slide.getId());
        }
        this.requestedIndex = idx;
    }

    @Override
    public void execute() {
        if (!presentation.canRemoveSlide()) {
            throw new IllegalStateException("Cannot delete the last remaining slide");
        }
        if (deletedSlide == null) {
            this.actualIndex = requestedIndex;
            this.deletedSlide = presentation.removeSlide(requestedIndex);
        } else {
            int idx = presentation.indexOfSlide(deletedSlide);
            this.actualIndex = idx >= 0 ? idx : requestedIndex;
            this.deletedSlide = presentation.removeSlide(this.actualIndex);
        }
    }

    @Override
    public void undo() {
        if (deletedSlide != null && actualIndex >= 0) {
            int clamped = Math.max(0, Math.min(actualIndex, presentation.getSlideCount()));
            presentation.addSlide(clamped, deletedSlide);
        }
    }

    public Slide getDeletedSlide() {
        return deletedSlide;
    }

    public int getOriginalIndex() {
        return actualIndex;
    }

    @Override
    public String getDescription() {
        return "Delete Slide";
    }
}
