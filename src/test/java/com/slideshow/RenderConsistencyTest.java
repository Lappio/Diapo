package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.geometry.ViewportTransform;
import com.slideshow.model.ElementFactory;
import com.slideshow.model.ImageElement;
import com.slideshow.model.LineElement;
import com.slideshow.model.MediaStore;
import com.slideshow.model.Presentation;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.ShapeType;
import com.slideshow.model.Slide;
import com.slideshow.model.StrokeStyle;
import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import com.slideshow.render.EditorOverlayRenderer;
import com.slideshow.render.RenderContext;
import com.slideshow.render.SlideRenderer;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class RenderConsistencyTest {
    private final SlideRenderer slideRenderer = new SlideRenderer();
    private final EditorOverlayRenderer overlayRenderer = new EditorOverlayRenderer();

    @Test
    void sameSlideRendersConsistentlyAcrossThumbnailEditFullscreenAndExportSizes() throws IOException {
        Presentation presentation = buildRichPresentation();
        Slide slide = presentation.getSlide(0);

        int[][] targets = {
            { 192, 108 },   // Thumbnail
            { 960, 540 },   // Edit 100%
            { 1280, 720 },  // Fullscreen
            { 1920, 1080 }  // High-res export
        };
        RenderContext.RenderMode[] modes = {
            RenderContext.RenderMode.THUMBNAIL,
            RenderContext.RenderMode.EDIT,
            RenderContext.RenderMode.FULLSCREEN,
            RenderContext.RenderMode.EXPORT
        };

        for (int i = 0; i < targets.length; i++) {
            int w = targets[i][0];
            int h = targets[i][1];
            RenderContext ctx = RenderContext.forPresentation(presentation, modes[i]);
            BufferedImage image = slideRenderer.renderToImage(slide, ctx, w, h);

            assertEquals(w, image.getWidth());
            assertEquals(h, image.getHeight());
            assertTrue(
                    countPixelsDifferentFrom(image, slide.getBackgroundColor()) > 100,
                    "Expected rendered content pixels for mode " + modes[i]);

            // Top-left corner of rectangle at (60, 60, 220, 140) should sample red fill color consistently.
            int sampleX = (int) Math.round((60.0 + 110.0) / 960.0 * w);
            int sampleY = (int) Math.round((60.0 + 70.0) / 540.0 * h);
            Color sampled = new Color(image.getRGB(sampleX, sampleY), true);
            assertTrue(
                    sampled.getRed() > 180 && sampled.getGreen() < 80,
                    "Expected red rectangle interior at scaled coords for mode " + modes[i] + ", got " + sampled);
        }
    }

    @Test
    void slideRendererNeverDrawsEditorSelectionOverlayAndSupportsExcludedElementId() throws IOException {
        Presentation presentation = buildRichPresentation();
        Slide slide = presentation.getSlide(0);
        ShapeElement rect = (ShapeElement) slide.getElement(0);

        RenderContext cleanCtx = RenderContext.forPresentation(presentation, RenderContext.RenderMode.EXPORT);
        BufferedImage cleanA = slideRenderer.renderToImage(slide, cleanCtx, 960, 540);
        BufferedImage cleanB = slideRenderer.renderToImage(
                slide, RenderContext.forPresentation(presentation, RenderContext.RenderMode.EDIT), 960, 540);
        assertEquals(0, countDifferingPixels(cleanA, cleanB), "EDIT and EXPORT clean renders must be pixel-identical");

        // Drawing EditorOverlayRenderer on top of a copy must produce visibly different pixels (selection + handles).
        BufferedImage withOverlay = new BufferedImage(960, 540, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = withOverlay.createGraphics();
        try {
            ViewportTransform vt = ViewportTransform.identity();
            slideRenderer.render(g2, slide, cleanCtx, vt);
            overlayRenderer.renderGrid(g2, vt);
            overlayRenderer.renderSelection(g2, rect, vt);
            overlayRenderer.renderBoxPreview(g2, new Rectangle2D.Double(10, 10, 100, 60), vt);
            overlayRenderer.renderShapePreview(
                    g2, ShapeType.ELLIPSE, new Rectangle2D.Double(400, 300, 120, 80), ShapeStyle.defaultShapeStyle(), vt);
            overlayRenderer.renderLinePreview(
                    g2, new ResizeCalculator.LineEndpoints(50, 480, 250, 500), ShapeStyle.defaultLineStyle(), vt);
        } finally {
            g2.dispose();
        }
        assertTrue(countDifferingPixels(cleanA, withOverlay) > 200, "Overlay should draw distinct editor chrome");

        // Verify excludedElementId hides the target element during inline editing/dragging.
        BufferedImage excludedRender = slideRenderer.renderToImage(
                slide, cleanCtx.withExcludedElementId(rect.getId()), 960, 540);
        Color atRectCenter = new Color(excludedRender.getRGB(170, 130), true);
        assertEquals(slide.getBackgroundColor().getRGB(), atRectCenter.getRGB());
        assertNotEquals(cleanA.getRGB(170, 130), excludedRender.getRGB(170, 130));
    }

    @Test
    void editorOverlayRendersLineSelectionSafely() {
        LineElement line = ElementFactory.createLine(100, 100, 350, 240);
        BufferedImage canvas = new BufferedImage(600, 400, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = canvas.createGraphics();
        try {
            ViewportTransform vt = ViewportTransform.fitToViewport(960, 540, 600, 400);
            assertDoesNotThrow(() -> overlayRenderer.renderSelection(g2, line, vt));
        } finally {
            g2.dispose();
        }
        assertTrue(countPixelsDifferentFrom(canvas, new Color(0, 0, 0, 0)) > 50);
    }

    private static Presentation buildRichPresentation() throws IOException {
        Presentation presentation = new Presentation("Consistency Deck");
        Slide slide = presentation.getSlide(0);
        slide.setBackgroundColor(new Color(248, 250, 252));

        ShapeElement rect = ElementFactory.createRectangle(
                60,
                60,
                220,
                140,
                ShapeStyle.defaultShapeStyle()
                        .withFillColor(new Color(220, 40, 40))
                        .withStrokeColor(new Color(30, 30, 30))
                        .withStrokeWidth(3.0)
                        .withStrokeStyle(StrokeStyle.SOLID));
        ShapeElement circle = ElementFactory.createCircle(
                320,
                70,
                120,
                ShapeStyle.defaultShapeStyle()
                        .withFillColor(new Color(40, 160, 80))
                        .withStrokeStyle(StrokeStyle.DASHED));
        ShapeElement ellipse = ElementFactory.createEllipse(
                480,
                70,
                180,
                110,
                ShapeStyle.defaultShapeStyle()
                        .withFillEnabled(false)
                        .withStrokeColor(new Color(40, 90, 200))
                        .withStrokeWidth(4.0)
                        .withStrokeStyle(StrokeStyle.DOTTED));
        LineElement line = ElementFactory.createLine(
                60,
                250,
                660,
                290,
                ShapeStyle.defaultLineStyle()
                        .withStrokeColor(new Color(120, 40, 180))
                        .withStrokeWidth(4.0)
                        .withStrokeStyle(StrokeStyle.DASH_DOT));
        TextElement text = ElementFactory.createText(
                60,
                320,
                500,
                120,
                "统一渲染一致性测试\nUnified SlideRenderer Check",
                TextStyle.defaultStyle().withFontSize(26.0).withBold(true).withColor(Color.BLACK));

        MediaStore.MediaEntry media = presentation.getMediaStore().addImage(createSamplePngBytes(64, 64), "sample.png");
        ImageElement image = ElementFactory.createImage(media.mediaId(), 700, 80, 180, 180, 64, 64);

        slide.addElement(rect);
        slide.addElement(circle);
        slide.addElement(ellipse);
        slide.addElement(line);
        slide.addElement(text);
        slide.addElement(image);
        return presentation;
    }

    private static byte[] createSamplePngBytes(int width, int height) throws IOException {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setColor(new Color(30, 120, 220));
            g2.fillRect(0, 0, width, height);
            g2.setColor(Color.YELLOW);
            g2.fillOval(8, 8, width - 16, height - 16);
        } finally {
            g2.dispose();
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    private static int countPixelsDifferentFrom(BufferedImage img, Color background) {
        int bgRgb = background.getRGB();
        int count = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (img.getRGB(x, y) != bgRgb) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int countDifferingPixels(BufferedImage a, BufferedImage b) {
        int diff = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    diff++;
                }
            }
        }
        return diff;
    }
}
