package com.slideshow.model;

/**
 * Image element referencing a deduplicated media asset stored in {@link MediaStore}.
 */
public final class ImageElement extends SlideElement {
    private final String mediaId;
    private final int naturalWidth;
    private final int naturalHeight;

    public ImageElement(
            String mediaId,
            double x,
            double y,
            double width,
            double height,
            int naturalWidth,
            int naturalHeight) {
        this(generateId(), mediaId, x, y, width, height, naturalWidth, naturalHeight);
    }

    public ImageElement(
            String id,
            String mediaId,
            double x,
            double y,
            double width,
            double height,
            int naturalWidth,
            int naturalHeight) {
        super(id, x, y, width, height);
        if (mediaId == null || mediaId.isBlank()) {
            throw new IllegalArgumentException("mediaId must not be null or blank");
        }
        if (naturalWidth <= 0 || naturalHeight <= 0) {
            throw new IllegalArgumentException(
                    "natural dimensions must be positive: " + naturalWidth + "x" + naturalHeight);
        }
        this.mediaId = mediaId;
        this.naturalWidth = naturalWidth;
        this.naturalHeight = naturalHeight;
    }

    public String getMediaId() {
        return mediaId;
    }

    public int getNaturalWidth() {
        return naturalWidth;
    }

    public int getNaturalHeight() {
        return naturalHeight;
    }

    public double getNaturalAspectRatio() {
        return (double) naturalWidth / (double) naturalHeight;
    }

    @Override
    public ImageElement snapshotCopy() {
        return new ImageElement(id, mediaId, x, y, width, height, naturalWidth, naturalHeight);
    }

    @Override
    public ImageElement duplicateWithNewId() {
        return new ImageElement(generateId(), mediaId, x, y, width, height, naturalWidth, naturalHeight);
    }
}
