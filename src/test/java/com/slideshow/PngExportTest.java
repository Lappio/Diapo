package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slideshow.io.PngExporter;
import com.slideshow.model.ElementFactory;
import com.slideshow.model.Presentation;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.Slide;
import com.slideshow.model.TextStyle;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PngExportTest {
    private final PngExporter exporter = new PngExporter();

    @TempDir
    Path tempDir;

    @Test
    void exportsSingleSlideAtDefaultAndCustomResolutionsWithVisiblePixels() throws IOException {
        Presentation presentation = new Presentation("Export Deck");
        Slide slide = presentation.getSlide(0);
        slide.setBackgroundColor(new Color(240, 244, 248));
        slide.addElement(ElementFactory.createRectangle(
                100,
                80,
                300,
                200,
                ShapeStyle.defaultShapeStyle().withFillColor(new Color(45, 125, 210))));
        slide.addElement(ElementFactory.createText(
                120,
                320,
                400,
                100,
                "PNG 导出测试 Export Test",
                TextStyle.defaultStyle().withFontSize(32.0).withBold(true).withColor(Color.BLACK)));

        Path highRes = tempDir.resolve("slide_hd.png");
        exporter.exportSlide(presentation, slide, highRes);
        assertTrue(Files.exists(highRes));
        BufferedImage hdImage = ImageIO.read(highRes.toFile());
        assertNotNull(hdImage);
        assertEquals(PngExporter.DEFAULT_EXPORT_WIDTH, hdImage.getWidth());
        assertEquals(PngExporter.DEFAULT_EXPORT_HEIGHT, hdImage.getHeight());
        assertTrue(countNonBackgroundPixels(hdImage, slide.getBackgroundColor()) > 10_000);

        Path customRes = tempDir.resolve("sub/slide_custom.png");
        exporter.exportSlide(presentation, slide, customRes, 960, 540);
        BufferedImage customImage = ImageIO.read(customRes.toFile());
        assertNotNull(customImage);
        assertEquals(960, customImage.getWidth());
        assertEquals(540, customImage.getHeight());
        assertTrue(countNonBackgroundPixels(customImage, slide.getBackgroundColor()) > 2_000);
    }

    @Test
    void exportsAllSlidesInPresentationOrder() throws IOException {
        Presentation presentation = new Presentation("Multi Export");
        Slide s1 = presentation.getSlide(0);
        s1.setBackgroundColor(Color.WHITE);
        s1.addElement(ElementFactory.createCircle(120, 120, 180));

        Slide s2 = presentation.addBlankSlide();
        s2.setBackgroundColor(new Color(25, 30, 40));
        s2.addElement(ElementFactory.createText(
                100,
                100,
                400,
                100,
                "Slide Two 第二页",
                TextStyle.defaultStyle().withColor(Color.WHITE).withFontSize(36.0)));

        Path outDir = tempDir.resolve("exported");
        List<Path> paths = exporter.exportAllSlides(presentation, outDir, "deck", 640, 360);

        assertEquals(2, paths.size());
        assertEquals("deck_01.png", paths.get(0).getFileName().toString());
        assertEquals("deck_02.png", paths.get(1).getFileName().toString());

        for (int i = 0; i < paths.size(); i++) {
            BufferedImage img = ImageIO.read(paths.get(i).toFile());
            assertNotNull(img);
            assertEquals(640, img.getWidth());
            assertEquals(360, img.getHeight());
            assertTrue(countNonBackgroundPixels(img, presentation.getSlide(i).getBackgroundColor()) > 100);
        }
    }

    private static int countNonBackgroundPixels(BufferedImage img, Color bg) {
        int bgRgb = bg.getRGB();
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
}
