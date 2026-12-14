package com.slideshow.editor;

import com.slideshow.model.SlideElement;
import java.util.Objects;
import java.util.Optional;

/**
 * In-memory element clipboard storing a snapshot on copy and producing fresh-ID clones
 * with cascading paste offsets on paste.
 */
public final class ClipboardModel {
    public static final double DEFAULT_PASTE_OFFSET = 16.0;

    private SlideElement copiedSnapshot;
    private int pasteCount;

    public void copy(SlideElement element) {
        Objects.requireNonNull(element, "element must not be null");
        this.copiedSnapshot = element.snapshotCopy();
        this.pasteCount = 0;
    }

    public boolean hasContent() {
        return copiedSnapshot != null;
    }

    public Optional<SlideElement> paste() {
        if (copiedSnapshot == null) {
            return Optional.empty();
        }
        pasteCount++;
        double offset = DEFAULT_PASTE_OFFSET * pasteCount;
        return paste(offset, offset);
    }

    public Optional<SlideElement> paste(double offsetX, double offsetY) {
        if (copiedSnapshot == null) {
            return Optional.empty();
        }
        SlideElement duplicate = copiedSnapshot.duplicateWithNewId();
        duplicate.translate(offsetX, offsetY);
        return Optional.of(duplicate);
    }

    public void clear() {
        this.copiedSnapshot = null;
        this.pasteCount = 0;
    }
}
