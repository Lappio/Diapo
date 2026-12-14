package com.slideshow.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Root presentation document model using a fixed logical canvas (default 960x540).
 * Guarantees that at least one slide is always present.
 */
public final class Presentation {
    public static final double DEFAULT_SLIDE_WIDTH = 960.0;
    public static final double DEFAULT_SLIDE_HEIGHT = 540.0;
    public static final String DEFAULT_TITLE = "Untitled Presentation";

    private String title;
    private final double slideWidth;
    private final double slideHeight;
    private final List<Slide> slides = new ArrayList<>();
    private final MediaStore mediaStore;
    private final List<PresentationListener> listeners = new CopyOnWriteArrayList<>();
    private Map<Slide, Set<PresentationListener>> pendingRefreshes;

    public Presentation() {
        this(DEFAULT_TITLE);
    }

    public Presentation(String title) {
        this(title, DEFAULT_SLIDE_WIDTH, DEFAULT_SLIDE_HEIGHT, List.of(new Slide()), new MediaStore());
    }

    public Presentation(
            String title,
            double slideWidth,
            double slideHeight,
            List<Slide> initialSlides,
            MediaStore mediaStore) {
        if (!Double.isFinite(slideWidth) || slideWidth <= 0.0) {
            throw new IllegalArgumentException("slideWidth must be finite and positive: " + slideWidth);
        }
        if (!Double.isFinite(slideHeight) || slideHeight <= 0.0) {
            throw new IllegalArgumentException("slideHeight must be finite and positive: " + slideHeight);
        }
        Objects.requireNonNull(initialSlides, "initialSlides must not be null");
        if (initialSlides.isEmpty()) {
            throw new IllegalArgumentException("Presentation must contain at least one slide");
        }
        this.title = (title == null || title.isBlank()) ? DEFAULT_TITLE : title;
        this.slideWidth = slideWidth;
        this.slideHeight = slideHeight;
        for (Slide slide : initialSlides) {
            this.slides.add(Objects.requireNonNull(slide, "slide must not be null"));
        }
        this.mediaStore = mediaStore == null ? new MediaStore() : mediaStore;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = (title == null || title.isBlank()) ? DEFAULT_TITLE : title;
        notifyPresentationChanged();
    }

    public double getSlideWidth() {
        return slideWidth;
    }

    public double getSlideHeight() {
        return slideHeight;
    }

    public MediaStore getMediaStore() {
        return mediaStore;
    }

    public List<Slide> getSlides() {
        return Collections.unmodifiableList(slides);
    }

    public int getSlideCount() {
        return slides.size();
    }

    public Slide getSlide(int index) {
        return slides.get(index);
    }

    public int indexOfSlide(Slide slide) {
        if (slide == null) {
            return -1;
        }
        return slides.indexOf(slide);
    }

    public Optional<Slide> findSlideById(String slideId) {
        if (slideId == null) {
            return Optional.empty();
        }
        for (Slide slide : slides) {
            if (slide.getId().equals(slideId)) {
                return Optional.of(slide);
            }
        }
        return Optional.empty();
    }

    public boolean canRemoveSlide() {
        return slides.size() > 1;
    }

    public Slide addBlankSlide() {
        Slide slide = new Slide();
        addSlide(slides.size(), slide);
        return slide;
    }

    public Slide insertBlankSlide(int index) {
        Slide slide = new Slide();
        addSlide(index, slide);
        return slide;
    }

    public void addSlide(Slide slide) {
        addSlide(slides.size(), slide);
    }

    public void addSlide(int index, Slide slide) {
        Objects.requireNonNull(slide, "slide must not be null");
        slides.add(index, slide);
        for (PresentationListener listener : listeners) {
            listener.onSlideAdded(this, slide, index);
        }
    }

    public Slide removeSlide(int index) {
        if (slides.size() <= 1) {
            throw new IllegalStateException("Cannot remove the last remaining slide in a presentation");
        }
        Slide removed = slides.remove(index);
        for (PresentationListener listener : listeners) {
            listener.onSlideRemoved(this, removed, index);
        }
        return removed;
    }

    public boolean removeSlide(Slide slide) {
        int index = indexOfSlide(slide);
        if (index < 0) {
            return false;
        }
        removeSlide(index);
        return true;
    }

    public void moveSlide(int fromIndex, int toIndex) {
        if (fromIndex < 0 || fromIndex >= slides.size()) {
            throw new IndexOutOfBoundsException("fromIndex out of bounds: " + fromIndex);
        }
        if (toIndex < 0 || toIndex >= slides.size()) {
            throw new IndexOutOfBoundsException("toIndex out of bounds: " + toIndex);
        }
        if (fromIndex == toIndex) {
            return;
        }
        Slide slide = slides.remove(fromIndex);
        slides.add(toIndex, slide);
        for (PresentationListener listener : listeners) {
            listener.onSlideMoved(this, slide, fromIndex, toIndex);
        }
    }

    public Slide duplicateSlide(int index) {
        Slide source = slides.get(index);
        Slide duplicated = source.duplicateWithNewId();
        addSlide(index + 1, duplicated);
        return duplicated;
    }

    public void addElement(Slide slide, SlideElement element) {
        Objects.requireNonNull(slide, "slide must not be null");
        addElement(slide, slide.getElementCount(), element);
    }

    public void addElement(Slide slide, int index, SlideElement element) {
        requireOwnedSlide(slide);
        Objects.requireNonNull(element, "element must not be null");
        slide.addElement(index, element);
        for (PresentationListener listener : listeners) {
            listener.onElementAdded(this, slide, element, index);
        }
    }

    public boolean removeElement(Slide slide, SlideElement element) {
        requireOwnedSlide(slide);
        int index = slide.indexOfElement(element);
        if (index < 0) {
            return false;
        }
        removeElement(slide, index);
        return true;
    }

    public SlideElement removeElement(Slide slide, int index) {
        requireOwnedSlide(slide);
        SlideElement removed = slide.removeElement(index);
        for (PresentationListener listener : listeners) {
            listener.onElementRemoved(this, slide, removed, index);
        }
        return removed;
    }

    /**
     * Element listeners still receive individual edits in order. Listeners relying on
     * the default slide-level callbacks refresh once after the outer edit or rollback.
     */
    public void batchElementChanges(Runnable edit) {
        if (pendingRefreshes != null) {
            edit.run();
            return;
        }
        var pending = new LinkedHashMap<Slide, Set<PresentationListener>>();
        pendingRefreshes = pending;
        try {
            edit.run();
        } finally {
            pendingRefreshes = null;
            pending.forEach((slide, observers) -> {
                for (PresentationListener observer : observers) {
                    if (listeners.contains(observer)) {
                        observer.onSlideChanged(this, slide);
                    }
                }
            });
        }
    }

    void forwardElementChange(PresentationListener listener, Slide slide) {
        if (pendingRefreshes == null) {
            listener.onSlideChanged(this, slide);
        } else {
            pendingRefreshes.computeIfAbsent(slide, key -> new LinkedHashSet<>()).add(listener);
        }
    }

    public void notifySlideChanged(Slide slide) {
        Objects.requireNonNull(slide, "slide must not be null");
        for (PresentationListener listener : listeners) {
            listener.onSlideChanged(this, slide);
        }
    }

    public void notifyElementChanged(Slide slide, SlideElement element) {
        Objects.requireNonNull(slide, "slide must not be null");
        Objects.requireNonNull(element, "element must not be null");
        for (PresentationListener listener : listeners) {
            listener.onElementChanged(this, slide, element);
        }
    }

    public void notifyPresentationChanged() {
        for (PresentationListener listener : listeners) {
            listener.onPresentationChanged(this);
        }
    }

    public void addListener(PresentationListener listener) {
        Objects.requireNonNull(listener, "listener must not be null");
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(PresentationListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public Set<String> getReferencedMediaIds() {
        return MediaStore.collectReferencedMediaIds(this);
    }

    /**
     * Produces an isolated deep copy of this presentation (preserving slide and element IDs)
     * together with a snapshot copy of its {@link MediaStore}. Listeners are not copied.
     */
    public Presentation snapshotCopy() {
        List<Slide> copiedSlides = new ArrayList<>(slides.size());
        for (Slide slide : slides) {
            copiedSlides.add(slide.snapshotCopy());
        }
        return new Presentation(title, slideWidth, slideHeight, copiedSlides, mediaStore.snapshotCopy());
    }

    private void requireOwnedSlide(Slide slide) {
        Objects.requireNonNull(slide, "slide must not be null");
        if (!slides.contains(slide)) {
            throw new IllegalArgumentException("Slide does not belong to this presentation: " + slide.getId());
        }
    }
}
