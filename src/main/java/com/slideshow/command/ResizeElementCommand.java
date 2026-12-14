package com.slideshow.command;

import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.model.LineElement;
import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.awt.geom.Rectangle2D;
import java.util.Objects;

/**
 * Resizes either a rectangular {@link SlideElement} (updating bounds) or a {@link LineElement}
 * (updating exact start/end endpoints).
 */
public final class ResizeElementCommand implements Command {
    private final Presentation presentation;
    private final Slide slide;
    private final SlideElement element;
    private final Rectangle2D oldBounds;
    private final Rectangle2D newBounds;
    private final ResizeCalculator.LineEndpoints oldEndpoints;
    private final ResizeCalculator.LineEndpoints newEndpoints;

    public ResizeElementCommand(
            Presentation presentation,
            Slide slide,
            SlideElement element,
            Rectangle2D oldBounds,
            Rectangle2D newBounds) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.element = Objects.requireNonNull(element, "element must not be null");
        if (element instanceof LineElement) {
            throw new IllegalArgumentException("Use LineEndpoints constructor for LineElement");
        }
        Objects.requireNonNull(oldBounds, "oldBounds must not be null");
        Objects.requireNonNull(newBounds, "newBounds must not be null");
        this.oldBounds = new Rectangle2D.Double(
                oldBounds.getX(), oldBounds.getY(), oldBounds.getWidth(), oldBounds.getHeight());
        this.newBounds = new Rectangle2D.Double(
                newBounds.getX(), newBounds.getY(), newBounds.getWidth(), newBounds.getHeight());
        this.oldEndpoints = null;
        this.newEndpoints = null;
    }

    public ResizeElementCommand(
            Presentation presentation,
            Slide slide,
            LineElement line,
            ResizeCalculator.LineEndpoints oldEndpoints,
            ResizeCalculator.LineEndpoints newEndpoints) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.slide = Objects.requireNonNull(slide, "slide must not be null");
        this.element = Objects.requireNonNull(line, "line must not be null");
        this.oldBounds = null;
        this.newBounds = null;
        this.oldEndpoints = Objects.requireNonNull(oldEndpoints, "oldEndpoints must not be null");
        this.newEndpoints = Objects.requireNonNull(newEndpoints, "newEndpoints must not be null");
    }

    @Override
    public void execute() {
        if (element instanceof LineElement line) {
            line.setEndpoints(newEndpoints.x1(), newEndpoints.y1(), newEndpoints.x2(), newEndpoints.y2());
        } else {
            element.setBounds(newBounds);
        }
        presentation.notifyElementChanged(slide, element);
    }

    @Override
    public void undo() {
        if (element instanceof LineElement line) {
            line.setEndpoints(oldEndpoints.x1(), oldEndpoints.y1(), oldEndpoints.x2(), oldEndpoints.y2());
        } else {
            element.setBounds(oldBounds);
        }
        presentation.notifyElementChanged(slide, element);
    }

    @Override
    public String getDescription() {
        return "Resize Element";
    }
}
