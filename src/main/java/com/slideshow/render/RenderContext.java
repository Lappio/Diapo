package com.slideshow.render;

import com.slideshow.model.MediaStore;
import com.slideshow.model.Presentation;
import com.slideshow.model.SlideElement;
import java.util.Objects;

/**
 * Immutable rendering configuration passed to {@link SlideRenderer} and element renderers.
 */
public final class RenderContext {
    public enum RenderMode {
        EDIT,
        THUMBNAIL,
        FULLSCREEN,
        EXPORT
    }

    private final MediaStore mediaStore;
    private final double slideWidth;
    private final double slideHeight;
    private final boolean highQuality;
    private final RenderMode mode;
    private final String excludedElementId;

    private RenderContext(
            MediaStore mediaStore,
            double slideWidth,
            double slideHeight,
            boolean highQuality,
            RenderMode mode,
            String excludedElementId) {
        if (!Double.isFinite(slideWidth) || slideWidth <= 0.0) {
            throw new IllegalArgumentException("slideWidth must be finite and positive: " + slideWidth);
        }
        if (!Double.isFinite(slideHeight) || slideHeight <= 0.0) {
            throw new IllegalArgumentException("slideHeight must be finite and positive: " + slideHeight);
        }
        this.mediaStore = mediaStore;
        this.slideWidth = slideWidth;
        this.slideHeight = slideHeight;
        this.highQuality = highQuality;
        this.mode = Objects.requireNonNull(mode, "mode must not be null");
        this.excludedElementId = (excludedElementId == null || excludedElementId.isBlank())
                ? null
                : excludedElementId;
    }

    public static RenderContext forPresentation(Presentation presentation) {
        return forPresentation(presentation, RenderMode.EDIT);
    }

    public static RenderContext forPresentation(Presentation presentation, RenderMode mode) {
        Objects.requireNonNull(presentation, "presentation must not be null");
        Objects.requireNonNull(mode, "mode must not be null");
        boolean hq = mode != RenderMode.THUMBNAIL;
        return new RenderContext(
                presentation.getMediaStore(),
                presentation.getSlideWidth(),
                presentation.getSlideHeight(),
                hq,
                mode,
                null);
    }

    public static RenderContext of(MediaStore mediaStore, double slideWidth, double slideHeight) {
        return new RenderContext(mediaStore, slideWidth, slideHeight, true, RenderMode.EDIT, null);
    }

    public static RenderContext of(
            MediaStore mediaStore,
            double slideWidth,
            double slideHeight,
            boolean highQuality,
            RenderMode mode,
            String excludedElementId) {
        return new RenderContext(mediaStore, slideWidth, slideHeight, highQuality, mode, excludedElementId);
    }

    public static RenderContext defaultContext() {
        return new RenderContext(
                null,
                Presentation.DEFAULT_SLIDE_WIDTH,
                Presentation.DEFAULT_SLIDE_HEIGHT,
                true,
                RenderMode.EDIT,
                null);
    }

    public MediaStore getMediaStore() {
        return mediaStore;
    }

    public double getSlideWidth() {
        return slideWidth;
    }

    public double getSlideHeight() {
        return slideHeight;
    }

    public boolean isHighQuality() {
        return highQuality;
    }

    public RenderMode getMode() {
        return mode;
    }

    public boolean isEditing() {
        return mode == RenderMode.EDIT;
    }

    public boolean isThumbnail() {
        return mode == RenderMode.THUMBNAIL;
    }

    public String getExcludedElementId() {
        return excludedElementId;
    }

    public boolean isExcluded(SlideElement element) {
        return excludedElementId != null
                && element != null
                && excludedElementId.equals(element.getId());
    }

    public RenderContext withHighQuality(boolean newHighQuality) {
        return new RenderContext(mediaStore, slideWidth, slideHeight, newHighQuality, mode, excludedElementId);
    }

    public RenderContext withMode(RenderMode newMode) {
        return new RenderContext(mediaStore, slideWidth, slideHeight, highQuality, newMode, excludedElementId);
    }

    public RenderContext withExcludedElementId(String newExcludedElementId) {
        return new RenderContext(mediaStore, slideWidth, slideHeight, highQuality, mode, newExcludedElementId);
    }
}
