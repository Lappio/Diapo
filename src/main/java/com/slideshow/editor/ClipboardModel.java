package com.slideshow.editor;

import com.slideshow.model.ImageElement;
import com.slideshow.model.MediaStore;
import com.slideshow.model.SlideElement;
import java.util.List;
import java.util.Optional;

/** Z-ordered snapshots plus only the image assets needed after switching documents. */
public final class ClipboardModel {
    public static final double DEFAULT_PASTE_OFFSET = 16.0;

    private final MediaStore media = new MediaStore();
    private List<SlideElement> snapshots = List.of();
    private int pasteCount;

    public void copy(SlideElement element) {
        copy(List.of(element), null);
    }

    public void copy(List<SlideElement> elements, MediaStore source) {
        clear();
        snapshots = elements.stream().map(SlideElement::snapshotCopy).toList();
        for (SlideElement element : snapshots) {
            if (source != null && element instanceof ImageElement image) {
                source.transferTo(image.getMediaId(), media);
            }
        }
    }

    public boolean hasContent() {
        return !snapshots.isEmpty();
    }

    public Optional<SlideElement> paste() {
        return pasteInto(media).stream().findFirst();
    }

    public Optional<SlideElement> paste(double offsetX, double offsetY) {
        return snapshots.stream().findFirst().map(e -> duplicate(e, media, offsetX, offsetY));
    }

    public List<SlideElement> pasteInto(MediaStore destination) {
        if (!hasContent()) {
            return List.of();
        }
        double offset = DEFAULT_PASTE_OFFSET * ++pasteCount;
        return snapshots.stream().map(e -> duplicate(e, destination, offset, offset)).toList();
    }

    private SlideElement duplicate(SlideElement element, MediaStore destination, double dx, double dy) {
        if (element instanceof ImageElement image) {
            String id = media.transferTo(image.getMediaId(), destination);
            return new ImageElement(id, image.getX() + dx, image.getY() + dy, image.getWidth(), image.getHeight(),
                    image.getNaturalWidth(), image.getNaturalHeight());
        }
        SlideElement result = element.duplicateWithNewId();
        result.translate(dx, dy);
        return result;
    }

    public void clear() {
        media.clear();
        snapshots = List.of();
        pasteCount = 0;
    }
}
