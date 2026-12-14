package com.slideshow.model;

/**
 * Observer interface notified when a {@link Presentation}, its {@link Slide}s, or its {@link SlideElement}s change.
 */
public interface PresentationListener {

    default void onSlideAdded(Presentation presentation, Slide slide, int index) {
        onPresentationChanged(presentation);
    }

    default void onSlideRemoved(Presentation presentation, Slide slide, int oldIndex) {
        onPresentationChanged(presentation);
    }

    default void onSlideMoved(Presentation presentation, Slide slide, int oldIndex, int newIndex) {
        onPresentationChanged(presentation);
    }

    default void onSlideChanged(Presentation presentation, Slide slide) {
        onPresentationChanged(presentation);
    }

    default void onElementAdded(Presentation presentation, Slide slide, SlideElement element, int index) {
        onSlideChanged(presentation, slide);
    }

    default void onElementRemoved(Presentation presentation, Slide slide, SlideElement element, int oldIndex) {
        onSlideChanged(presentation, slide);
    }

    default void onElementChanged(Presentation presentation, Slide slide, SlideElement element) {
        onSlideChanged(presentation, slide);
    }

    default void onPresentationChanged(Presentation presentation) {
    }
}
