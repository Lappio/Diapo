package com.slideshow.io;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.render.RenderContext;
import com.slideshow.render.SlideRenderer;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import javax.imageio.ImageIO;

/**
 * Exports individual slides or an entire {@link Presentation} to high-resolution PNG images
 * by reusing the unified {@link SlideRenderer} without any editor overlays.
 */
public final class PngExporter {
    public static final int DEFAULT_EXPORT_WIDTH = 1920;
    public static final int DEFAULT_EXPORT_HEIGHT = 1080;

    private final SlideRenderer slideRenderer;

    public PngExporter() {
        this(new SlideRenderer());
    }

    public PngExporter(SlideRenderer slideRenderer) {
        this.slideRenderer = Objects.requireNonNull(slideRenderer, "slideRenderer must not be null");
    }

    public BufferedImage renderSlide(Presentation presentation, Slide slide) {
        return renderSlide(presentation, slide, DEFAULT_EXPORT_WIDTH, DEFAULT_EXPORT_HEIGHT);
    }

    public BufferedImage renderSlide(Presentation presentation, Slide slide, int width, int height) {
        Objects.requireNonNull(presentation, "presentation must not be null");
        Objects.requireNonNull(slide, "slide must not be null");
        validateDimensions(width, height);

        RenderContext context = RenderContext.forPresentation(presentation, RenderContext.RenderMode.EXPORT);
        return slideRenderer.renderToImage(slide, context, width, height);
    }

    public void exportSlide(Presentation presentation, Slide slide, Path outputFile) throws IOException {
        exportSlide(presentation, slide, outputFile, DEFAULT_EXPORT_WIDTH, DEFAULT_EXPORT_HEIGHT);
    }

    public void exportSlide(
            Presentation presentation,
            Slide slide,
            Path outputFile,
            int width,
            int height) throws IOException {
        Objects.requireNonNull(outputFile, "outputFile must not be null");
        BufferedImage rendered = renderSlide(presentation, slide, width, height);

        Path normalized = outputFile.toAbsolutePath().normalize();
        Path parent = normalized.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (OutputStream out = Files.newOutputStream(normalized)) {
            boolean written = ImageIO.write(rendered, "png", out);
            if (!written) {
                throw new IOException("No PNG ImageWriter available to write " + outputFile);
            }
        }
    }

    public List<Path> exportAllSlides(
            Presentation presentation,
            Path outputDirectory,
            String filePrefix) throws IOException {
        return exportAllSlides(
                presentation,
                outputDirectory,
                filePrefix,
                DEFAULT_EXPORT_WIDTH,
                DEFAULT_EXPORT_HEIGHT);
    }

    public List<Path> exportAllSlides(
            Presentation presentation,
            Path outputDirectory,
            String filePrefix,
            int width,
            int height) throws IOException {
        Objects.requireNonNull(presentation, "presentation must not be null");
        Objects.requireNonNull(outputDirectory, "outputDirectory must not be null");
        validateDimensions(width, height);

        String safePrefix = (filePrefix == null || filePrefix.isBlank()) ? "slide" : filePrefix.trim();
        Files.createDirectories(outputDirectory);

        List<Slide> slides = presentation.getSlides();
        int digits = Math.max(2, Integer.toString(slides.size()).length());
        String pattern = "%s_%0" + digits + "d.png";

        List<Path> exportedPaths = new ArrayList<>(slides.size());
        for (int i = 0; i < slides.size(); i++) {
            Path target = outputDirectory.resolve(String.format(pattern, safePrefix, i + 1));
            exportSlide(presentation, slides.get(i), target, width, height);
            exportedPaths.add(target);
        }
        return Collections.unmodifiableList(exportedPaths);
    }

    private static void validateDimensions(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException(
                    "Export dimensions must be positive: " + width + "x" + height);
        }
    }
}
