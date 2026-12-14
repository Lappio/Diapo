package com.slideshow.editor;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Tracks active slide index, selected element IDs, canvas zoom/fit mode, and grid visibility.
 */
public final class SelectionModel {
    public static final double MIN_ZOOM = 0.25;
    public static final double MAX_ZOOM = 4.0;
    public static final double DEFAULT_ZOOM = 1.0;

    private int currentSlideIndex = 0;
    private Set<String> ids = Set.of();
    private double zoomScale = DEFAULT_ZOOM;
    private boolean fitToWindow = true;
    private boolean gridVisible = false;
    private final List<SelectionListener> listeners = new CopyOnWriteArrayList<>();

    public int getCurrentSlideIndex() {
        return currentSlideIndex;
    }

    public void setCurrentSlideIndex(int index) {
        int clamped = Math.max(0, index);
        boolean slideChanged = clamped != this.currentSlideIndex;
        boolean selectionCleared = slideChanged && !ids.isEmpty();
        if (!slideChanged) {
            return;
        }
        this.currentSlideIndex = clamped;
        if (selectionCleared) {
            ids = Set.of();
        }
        notifySlideSelected();
        if (selectionCleared) {
            notifyElementSelected();
        }
    }

    public void setCurrentSlideIndex(int index, int slideCount) {
        int maxIndex = Math.max(0, slideCount - 1);
        int clamped = Math.max(0, Math.min(index, maxIndex));
        setCurrentSlideIndex(clamped);
    }

    /** Single-element controls are deliberately inactive for a group. */
    public String getSelectedElementId() {
        return ids.size() == 1 ? ids.iterator().next() : null;
    }

    public Set<String> getSelectedIds() {
        return ids;
    }

    public List<SlideElement> selectedOn(Slide slide) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return slide.getElements().stream().filter(e -> ids.contains(e.getId())).toList();
    }

    public void setSelectedElementId(String elementId) {
        selectIds(elementId == null ? Set.of() : Set.of(elementId));
    }

    public void selectIds(Set<String> selection) {
        if (!ids.equals(selection)) {
            ids = Set.copyOf(selection);
            notifyElementSelected();
        }
    }

    public void toggle(SlideElement element) {
        Set<String> next = new HashSet<>(ids);
        if (!next.add(element.getId())) {
            next.remove(element.getId());
        }
        selectIds(next);
    }

    public void selectElement(SlideElement element) {
        setSelectedElementId(element == null ? null : element.getId());
    }

    public void clearElementSelection() {
        setSelectedElementId(null);
    }

    public Optional<Slide> getCurrentSlide(Presentation presentation) {
        Objects.requireNonNull(presentation, "presentation must not be null");
        if (presentation.getSlideCount() == 0) {
            return Optional.empty();
        }
        int safeIndex = Math.max(0, Math.min(currentSlideIndex, presentation.getSlideCount() - 1));
        return Optional.of(presentation.getSlide(safeIndex));
    }

    public Optional<SlideElement> getSelectedElement(Presentation presentation) {
        String selectedElementId = getSelectedElementId();
        if (selectedElementId == null) {
            return Optional.empty();
        }
        return getCurrentSlide(presentation).flatMap(slide -> slide.findElementById(selectedElementId));
    }

    /**
     * Clamps {@link #currentSlideIndex} and validates selected IDs against {@code presentation}.
     */
    public void clampToPresentation(Presentation presentation) {
        Objects.requireNonNull(presentation, "presentation must not be null");
        int maxIndex = Math.max(0, presentation.getSlideCount() - 1);
        int clamped = Math.max(0, Math.min(currentSlideIndex, maxIndex));
        boolean slideChanged = clamped != currentSlideIndex;
        currentSlideIndex = clamped;

        if (slideChanged) {
            notifySlideSelected();
        }
        if (ids.size() == 1) {
            if (presentation.getSlide(currentSlideIndex).findElementById(getSelectedElementId()).isEmpty()) {
                clearElementSelection();
            }
        } else if (!ids.isEmpty()) {
            Set<String> valid = new HashSet<>();
            for (SlideElement element : presentation.getSlide(currentSlideIndex).getElements()) {
                if (ids.contains(element.getId())) {
                    valid.add(element.getId());
                }
            }
            selectIds(valid);
        }
    }

    public double getZoomScale() {
        return zoomScale;
    }

    public void setZoomScale(double zoomScale) {
        if (!Double.isFinite(zoomScale)) {
            throw new IllegalArgumentException("zoomScale must be finite: " + zoomScale);
        }
        double clamped = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoomScale));
        if (Double.compare(this.zoomScale, clamped) == 0 && !this.fitToWindow) {
            return;
        }
        this.zoomScale = clamped;
        this.fitToWindow = false;
        notifyViewSettingsChanged();
    }

    public boolean isFitToWindow() {
        return fitToWindow;
    }

    public void setFitToWindow(boolean fitToWindow) {
        if (this.fitToWindow == fitToWindow) {
            return;
        }
        this.fitToWindow = fitToWindow;
        notifyViewSettingsChanged();
    }

    /**
     * Updates the cached zoom scale while keeping {@link #fitToWindow} enabled (used by canvas layout).
     */
    public void syncFittedZoomScale(double fittedZoomScale) {
        if (!Double.isFinite(fittedZoomScale) || fittedZoomScale <= 0.0) {
            return;
        }
        if (Double.compare(this.zoomScale, fittedZoomScale) == 0) {
            return;
        }
        this.zoomScale = fittedZoomScale;
        notifyViewSettingsChanged();
    }

    public boolean isGridVisible() {
        return gridVisible;
    }

    public void setGridVisible(boolean gridVisible) {
        if (this.gridVisible == gridVisible) {
            return;
        }
        this.gridVisible = gridVisible;
        notifyViewSettingsChanged();
    }

    public void reset() {
        boolean slideChanged = this.currentSlideIndex != 0;
        boolean elementChanged = !ids.isEmpty();
        this.currentSlideIndex = 0;
        ids = Set.of();
        if (slideChanged) {
            notifySlideSelected();
        }
        if (elementChanged) {
            notifyElementSelected();
        }
        if (!slideChanged && !elementChanged) {
            for (SelectionListener listener : listeners) {
                listener.onSelectionChanged();
            }
        }
    }

    public void addListener(SelectionListener listener) {
        Objects.requireNonNull(listener, "listener must not be null");
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(SelectionListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifySlideSelected() {
        for (SelectionListener listener : listeners) {
            listener.onSlideSelected(currentSlideIndex);
        }
    }

    private void notifyElementSelected() {
        for (SelectionListener listener : listeners) {
            listener.onElementSelected(getSelectedElementId());
        }
    }

    private void notifyViewSettingsChanged() {
        for (SelectionListener listener : listeners) {
            listener.onViewSettingsChanged(zoomScale, fitToWindow, gridVisible);
        }
    }
}
