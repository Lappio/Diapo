package com.slideshow.editor;

/**
 * Observer notified when slide selection, element selection, or canvas view settings change.
 */
public interface SelectionListener {

    default void onSlideSelected(int slideIndex) {
        onSelectionChanged();
    }

    default void onElementSelected(String elementId) {
        onSelectionChanged();
    }

    default void onViewSettingsChanged(double zoomScale, boolean fitToWindow, boolean gridVisible) {
        onSelectionChanged();
    }

    default void onSelectionChanged() {
    }
}
