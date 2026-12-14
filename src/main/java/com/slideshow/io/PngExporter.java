package com.slideshow.io;

import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import com.slideshow.render.RenderContext;
import com.slideshow.render.SlideRenderer;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.stream.IntStream;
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
        writeSlide(presentation, slide, outputFile, width, height, true);
    }

    private boolean writeSlide(Presentation presentation, Slide slide, Path file, int width, int height,
            boolean overwrite) throws IOException {
        Path target = file.toAbsolutePath().normalize();
        Files.createDirectories(target.getParent());
        if (!overwrite && Files.exists(target)) {
            return false;
        }
        BufferedImage rendered = renderSlide(presentation, slide, width, height);
        Path temp = Files.createTempFile(target.getParent(), ".slide-", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(temp)) {
                if (!ImageIO.write(rendered, "png", out)) {
                    throw new IOException("No PNG ImageWriter available to write " + file);
                }
            }
            if (overwrite) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            } else {
                try {
                    Files.move(temp, target);
                } catch (FileAlreadyExistsException ex) {
                    return false;
                }
            }
            return true;
        } finally {
            Files.deleteIfExists(temp);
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
        return exportAllSlides(presentation, outputDirectory, filePrefix, width, height, true);
    }

    public static List<Path> targets(int count, Path directory, String prefix) {
        String name = prefix == null || prefix.isBlank() ? "slide" : prefix.trim();
        int digits = Math.max(2, Integer.toString(count).length());
        String pattern = "%s_%0" + digits + "d.png";
        return IntStream.rangeClosed(1, count)
                .mapToObj(i -> directory.resolve(String.format(pattern, name, i))).toList();
    }

    public List<Path> exportAllSlides(Presentation presentation, Path outputDirectory, String filePrefix,
            int width, int height, boolean overwrite) throws IOException {
        validateDimensions(width, height);
        List<Path> files = targets(presentation.getSlideCount(), outputDirectory, filePrefix);
        List<Path> written = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            Path target = files.get(i);
            if (writeSlide(presentation, presentation.getSlide(i), target, width, height, overwrite)) {
                written.add(target);
            }
        }
        return List.copyOf(written);
    }

    private static void validateDimensions(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException(
                    "Export dimensions must be positive: " + width + "x" + height);
        }
    }
}
