package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slideshow.io.SspZipXmlStorage;
import com.slideshow.model.ElementFactory;
import com.slideshow.model.ImageElement;
import com.slideshow.model.Presentation;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.Slide;
import com.slideshow.model.TextStyle;
import com.slideshow.render.RenderContext;
import com.slideshow.render.SlideRenderer;
import com.slideshow.view.FullScreenPlayerFrame;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class FullScreenPlayerTest {

    @Test
    void clampsSlideIndexAcrossAllBoundaries() {
        assertEquals(0, FullScreenPlayerFrame.clampSlideIndex(-5, 3));
        assertEquals(0, FullScreenPlayerFrame.clampSlideIndex(0, 3));
        assertEquals(1, FullScreenPlayerFrame.clampSlideIndex(1, 3));
        assertEquals(2, FullScreenPlayerFrame.clampSlideIndex(2, 3));
        assertEquals(2, FullScreenPlayerFrame.clampSlideIndex(99, 3));
        assertEquals(0, FullScreenPlayerFrame.clampSlideIndex(5, 0));
    }

    @Test
    void rendersLetterboxedSlideCenteredOnPureBlackStageWithoutOverlays() {
        Presentation presentation = createThreeSlidePresentation();
        SlideRenderer renderer = new SlideRenderer();
        RenderContext ctx = RenderContext.forPresentation(presentation, RenderContext.RenderMode.FULLSCREEN);

        // 1000x800 is taller than 16:9, so top & bottom bars must be pure black letterboxes.
        BufferedImage stage = new BufferedImage(1000, 800, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = stage.createGraphics();
        try {
            FullScreenPlayerFrame.renderSlideOnBlackStage(g2, presentation, 0, renderer, ctx, 1000, 800);
        } finally {
            g2.dispose();
        }

        assertEquals(Color.BLACK.getRGB(), stage.getRGB(500, 10), "Top letterbox bar must be pure black");
        assertEquals(Color.BLACK.getRGB(), stage.getRGB(500, 790), "Bottom letterbox bar must be pure black");

        // Center of slide 0 has a red rectangle on white background -> non-black pixels inside slide area.
        int nonBlack = 0;
        for (int y = 200; y < 600; y++) {
            for (int x = 100; x < 900; x++) {
                if (stage.getRGB(x, y) != Color.BLACK.getRGB()) {
                    nonBlack++;
                }
            }
        }
        assertTrue(nonBlack > 10_000, "Centered slide area should render visible slide content");
    }

    @Test
    void navigatesSlidesWithBoundaryClampingAndRendersOnEdt() throws Exception {
        Assumptions.assumeFalse(
                GraphicsEnvironment.isHeadless(),
                "Skipping JFrame instantiation in headless environment");

        Presentation presentation = createThreeSlidePresentation();
        SwingUtilities.invokeAndWait(() -> {
            FullScreenPlayerFrame player = new FullScreenPlayerFrame(presentation, -10);
            try {
                assertEquals(0, player.getCurrentSlideIndex(), "Negative start index must clamp to 0");

                player.previousSlide();
                assertEquals(0, player.getCurrentSlideIndex(), "Previous on first slide must clamp at 0");

                player.nextSlide();
                assertEquals(1, player.getCurrentSlideIndex());

                player.nextSlide();
                assertEquals(2, player.getCurrentSlideIndex());

                player.nextSlide();
                assertEquals(2, player.getCurrentSlideIndex(), "Next on last slide must clamp at count - 1");

                player.goToSlide(0);
                assertEquals(0, player.getCurrentSlideIndex());

                player.goToSlide(100);
                assertEquals(2, player.getCurrentSlideIndex(), "goToSlide past end must clamp to last slide");

                player.goToSlide(-3);
                assertEquals(0, player.getCurrentSlideIndex(), "goToSlide below 0 must clamp to 0");

                BufferedImage offscreen = new BufferedImage(960, 540, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = offscreen.createGraphics();
                try {
                    assertDoesNotThrow(() -> player.renderCurrentSlide(g2, 960, 540));
                } finally {
                    g2.dispose();
                }
                assertTrue(hasVisibleNonBlackPixels(offscreen));
            } finally {
                player.exitPresentation();
            }
        });
    }

    @Test
    void sampleDemoSspLoadsCleanlyWithZeroWarningsAndRendersAllSlides() throws Exception {
        Path demoPath = Path.of("samples", "demo.ssp");
        assertTrue(Files.exists(demoPath), "Expected sample presentation at " + demoPath.toAbsolutePath());

        SspZipXmlStorage storage = new SspZipXmlStorage();
        SspZipXmlStorage.LoadResult result = storage.loadWithWarnings(demoPath);
        assertFalse(result.hasWarnings(), "samples/demo.ssp must load with 0 warnings: " + result.warnings());

        Presentation demo = result.presentation();
        assertEquals(3, demo.getSlideCount(), "samples/demo.ssp must contain 3 slides");

        boolean hasEmbeddedImage = demo.getSlides().stream()
                .flatMap(s -> s.getElements().stream())
                .anyMatch(e -> e instanceof ImageElement img && demo.getMediaStore().contains(img.getMediaId()));
        assertTrue(hasEmbeddedImage, "samples/demo.ssp must include an embedded image asset");

        SlideRenderer renderer = new SlideRenderer();
        RenderContext ctx = RenderContext.forPresentation(demo, RenderContext.RenderMode.FULLSCREEN);
        for (int i = 0; i < demo.getSlideCount(); i++) {
            BufferedImage frame = new BufferedImage(640, 360, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = frame.createGraphics();
            try {
                FullScreenPlayerFrame.renderSlideOnBlackStage(g2, demo, i, renderer, ctx, 640, 360);
            } finally {
                g2.dispose();
            }
            assertTrue(hasVisibleNonBlackPixels(frame), "Slide " + i + " of demo.ssp should render visibly");
        }
    }

    private static Presentation createThreeSlidePresentation() {
        Presentation presentation = new Presentation("Player Test Deck");
        Slide s0 = presentation.getSlide(0);
        s0.setBackgroundColor(Color.WHITE);
        s0.addElement(ElementFactory.createRectangle(
                200, 120, 560, 300, ShapeStyle.defaultShapeStyle().withFillColor(new Color(220, 60, 60))));

        Slide s1 = presentation.addBlankSlide();
        s1.setBackgroundColor(new Color(240, 246, 255));
        s1.addElement(ElementFactory.createText(
                120, 180, 720, 140, "第二页 Slide 2", TextStyle.defaultStyle().withFontSize(36.0).withBold(true)));

        Slide s2 = presentation.addBlankSlide();
        s2.setBackgroundColor(new Color(245, 250, 245));
        s2.addElement(ElementFactory.createCircle(380, 170, 200));
        return presentation;
    }

    private static boolean hasVisibleNonBlackPixels(BufferedImage img) {
        int black = Color.BLACK.getRGB();
        for (int y = 0; y < img.getHeight(); y += 4) {
            for (int x = 0; x < img.getWidth(); x += 4) {
                if (img.getRGB(x, y) != black) {
                    return true;
                }
            }
        }
        return false;
    }
}
