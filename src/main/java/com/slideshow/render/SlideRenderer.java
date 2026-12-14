package com.slideshow.render;

import com.slideshow.geometry.ViewportTransform;
import com.slideshow.model.ImageElement;
import com.slideshow.model.LineElement;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import com.slideshow.model.TextElement;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Objects;

/**
 * Unified rendering entry point shared across the editing canvas, slide thumbnails,
 * fullscreen player, and PNG exporter.
 *
 * <p>Never renders editor selection boxes, resize handles, grids, or drag previews.
 */
public final class SlideRenderer {
    private final TextRenderer textRenderer;
    private final ShapeRenderer shapeRenderer;
    private final ImageRenderer imageRenderer;

    public SlideRenderer() {
        this(new TextRenderer(), new ShapeRenderer(), new ImageRenderer());
    }

    public SlideRenderer(TextRenderer textRenderer, ShapeRenderer shapeRenderer, ImageRenderer imageRenderer) {
        this.textRenderer = Objects.requireNonNull(textRenderer, "textRenderer must not be null");
        this.shapeRenderer = Objects.requireNonNull(shapeRenderer, "shapeRenderer must not be null");
        this.imageRenderer = Objects.requireNonNull(imageRenderer, "imageRenderer must not be null");
    }

    /**
     * Renders {@code slide} in logical slide coordinates {@code [0, 0, slideWidth, slideHeight]}.
     * Caller is responsible for applying any {@link ViewportTransform} beforehand, or using
     * {@link #render(Graphics2D, Slide, RenderContext, ViewportTransform)}.
     */
    public void render(Graphics2D g2, Slide slide, RenderContext context) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(slide, "slide must not be null");
        Objects.requireNonNull(context, "context must not be null");

        Graphics2D g = (Graphics2D) g2.create();
        try {
            applyRenderingHints(g, context.isHighQuality());

            Rectangle2D slideRect = new Rectangle2D.Double(
                    0.0, 0.0, context.getSlideWidth(), context.getSlideHeight());
            g.clip(slideRect);

            g.setColor(slide.getBackgroundColor());
            g.fill(slideRect);

            for (SlideElement element : slide.getElements()) {
                if (context.isExcluded(element)) {
                    continue;
                }
                renderElement(g, element, context);
            }
        } finally {
            g.dispose();
        }
    }

    /**
     * Renders {@code slide} into screen/target coordinates transformed via {@code viewport}.
     */
    public void render(Graphics2D g2, Slide slide, RenderContext context, ViewportTransform viewport) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(slide, "slide must not be null");
        Objects.requireNonNull(context, "context must not be null");
        Objects.requireNonNull(viewport, "viewport must not be null");

        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.transform(viewport.getTransform());
            render(g, slide, context);
        } finally {
            g.dispose();
        }
    }

    /**
     * Renders a single {@link SlideElement} in logical slide coordinates.
     */
    public void renderElement(Graphics2D g2, SlideElement element, RenderContext context) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(element, "element must not be null");
        Objects.requireNonNull(context, "context must not be null");

        if (element instanceof TextElement textElement) {
            textRenderer.renderText(g2, textElement);
        } else if (element instanceof ShapeElement shapeElement) {
            shapeRenderer.renderShape(g2, shapeElement);
        } else if (element instanceof LineElement lineElement) {
            shapeRenderer.renderLine(g2, lineElement);
        } else if (element instanceof ImageElement imageElement) {
            imageRenderer.renderImage(g2, imageElement, context);
        }
    }

    /**
     * Convenience helper that renders {@code slide} onto a new off-screen {@link BufferedImage}
     * using {@link ViewportTransform#fitToViewport(double, double, double, double)}.
     */
    public BufferedImage renderToImage(Slide slide, RenderContext context, int targetWidth, int targetHeight) {
        Objects.requireNonNull(slide, "slide must not be null");
        Objects.requireNonNull(context, "context must not be null");
        if (targetWidth <= 0 || targetHeight <= 0) {
            throw new IllegalArgumentException(
                    "Target dimensions must be positive: " + targetWidth + "x" + targetHeight);
        }

        BufferedImage image = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        try {
            ViewportTransform viewport = ViewportTransform.fitToViewport(
                    context.getSlideWidth(), context.getSlideHeight(), targetWidth, targetHeight);
            render(g2, slide, context, viewport);
        } finally {
            g2.dispose();
        }
        return image;
    }

    public static void applyRenderingHints(Graphics2D g2, boolean highQuality) {
        if (highQuality) {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        } else {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        }
    }
}
