package com.slideshow.model;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Single presentation slide holding a background color and an ordered Z-order list of {@link SlideElement}s
 * (index 0 is bottom-most, last index is top-most).
 */
public final class Slide {
    public static final Color DEFAULT_BACKGROUND_COLOR = Color.WHITE;

    private final String id;
    private Color backgroundColor;
    private final List<SlideElement> elements = new ArrayList<>();

    public Slide() {
        this(UUID.randomUUID().toString(), DEFAULT_BACKGROUND_COLOR);
    }

    public Slide(String id, Color backgroundColor) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Slide id must not be null or blank");
        }
        this.id = id;
        this.backgroundColor = backgroundColor == null ? DEFAULT_BACKGROUND_COLOR : backgroundColor;
    }

    public String getId() {
        return id;
    }

    public Color getBackgroundColor() {
        return backgroundColor;
    }

    public void setBackgroundColor(Color backgroundColor) {
        this.backgroundColor = Objects.requireNonNull(backgroundColor, "backgroundColor must not be null");
    }

    public List<SlideElement> getElements() {
        return Collections.unmodifiableList(elements);
    }

    public int getElementCount() {
        return elements.size();
    }

    public SlideElement getElement(int index) {
        return elements.get(index);
    }

    public Optional<SlideElement> findElementById(String elementId) {
        if (elementId == null) {
            return Optional.empty();
        }
        for (SlideElement element : elements) {
            if (element.getId().equals(elementId)) {
                return Optional.of(element);
            }
        }
        return Optional.empty();
    }

    public int indexOfElement(SlideElement element) {
        if (element == null) {
            return -1;
        }
        return elements.indexOf(element);
    }

    public int indexOfElementById(String elementId) {
        if (elementId == null) {
            return -1;
        }
        for (int i = 0; i < elements.size(); i++) {
            if (elements.get(i).getId().equals(elementId)) {
                return i;
            }
        }
        return -1;
    }

    public void addElement(SlideElement element) {
        Objects.requireNonNull(element, "element must not be null");
        elements.add(element);
    }

    public void addElement(int index, SlideElement element) {
        Objects.requireNonNull(element, "element must not be null");
        elements.add(index, element);
    }

    public boolean removeElement(SlideElement element) {
        if (element == null) {
            return false;
        }
        return elements.remove(element);
    }

    public SlideElement removeElement(int index) {
        return elements.remove(index);
    }

    public Optional<SlideElement> removeElementById(String elementId) {
        int index = indexOfElementById(elementId);
        if (index < 0) {
            return Optional.empty();
        }
        return Optional.of(elements.remove(index));
    }

    public void moveElement(int fromIndex, int toIndex) {
        if (fromIndex < 0 || fromIndex >= elements.size()) {
            throw new IndexOutOfBoundsException("fromIndex out of bounds: " + fromIndex);
        }
        if (toIndex < 0 || toIndex >= elements.size()) {
            throw new IndexOutOfBoundsException("toIndex out of bounds: " + toIndex);
        }
        if (fromIndex == toIndex) {
            return;
        }
        SlideElement element = elements.remove(fromIndex);
        elements.add(toIndex, element);
    }

    public boolean bringToFront(SlideElement element) {
        int index = indexOfElement(element);
        if (index < 0 || index == elements.size() - 1) {
            return false;
        }
        moveElement(index, elements.size() - 1);
        return true;
    }

    public boolean sendToBack(SlideElement element) {
        int index = indexOfElement(element);
        if (index <= 0) {
            return false;
        }
        moveElement(index, 0);
        return true;
    }

    public boolean bringForward(SlideElement element) {
        int index = indexOfElement(element);
        if (index < 0 || index >= elements.size() - 1) {
            return false;
        }
        moveElement(index, index + 1);
        return true;
    }

    public boolean sendBackward(SlideElement element) {
        int index = indexOfElement(element);
        if (index <= 0) {
            return false;
        }
        moveElement(index, index - 1);
        return true;
    }

    /**
     * Deep-copies this slide while preserving its {@link #id} and every element's id.
     */
    public Slide snapshotCopy() {
        Slide copy = new Slide(id, backgroundColor);
        for (SlideElement element : elements) {
            copy.addElement(element.snapshotCopy());
        }
        return copy;
    }

    /**
     * Deep-copies this slide with a new unique slide id and new unique ids for all elements.
     */
    public Slide duplicateWithNewId() {
        Slide copy = new Slide(UUID.randomUUID().toString(), backgroundColor);
        for (SlideElement element : elements) {
            copy.addElement(element.duplicateWithNewId());
        }
        return copy;
    }
}
