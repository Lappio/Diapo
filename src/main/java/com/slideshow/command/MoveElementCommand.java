package com.slideshow.command;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.util.Objects;

/**
 * Translates any {@link SlideElement} (including {@link com.slideshow.model.LineElement}) by {@code (dx, dy)}.
 */
public final class MoveElementCommand implements Command {
    private final Presentation presentation;
    private final Slide slide;
    private final SlideElement element;
    private final double dx;
    private final double dy;

    public MoveElementCommand(
            Presentation presentation,
            Slide slide,
            SlideElement element,
            double dx,
            double dy) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.element = Objects.requireNonNull(element, "element must not be null");
        if (!Double.isFinite(dx) || !Double.isFinite(dy)) {
            throw new IllegalArgumentException("Translation delta must be finite: (" + dx + ", " + dy + ")");
        }
        this.dx = dx;
        this.dy = dy;
    }

    @Override
    public void execute() {
        element.translate(dx, dy);
        presentation.notifyElementChanged(slide, element);
    }

    @Override
    public void undo() {
        element.translate(-dx, -dy);
        presentation.notifyElementChanged(slide, element);
    }

    @Override
    public String getDescription() {
        return "Move Element";
    }
}
