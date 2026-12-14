package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slideshow.io.SspZipXmlStorage;
import com.slideshow.io.StorageException;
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
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SspStorageTest {
    private final SspZipXmlStorage storage = new SspZipXmlStorage();

    @TempDir
    Path tempDir;

    @Test
    void fullRoundTripPreservesMultiSlideContentStylesTextAndEmbeddedImages() throws Exception {
        Presentation original = new Presentation("项目汇报 Demo <v1&2>");
        Slide slide1 = original.getSlide(0);
        slide1.setBackgroundColor(new Color(245, 248, 255));

        TextStyle textStyle = new TextStyle(
                "SansSerif",
                28.5,
                new Color(18, 52, 86, 230),
                true,
                true,
                true,
                true,
                TextStyle.TextAlignment.CENTER);
        TextElement text = ElementFactory.createText(
                50.5,
                40.25,
                420.0,
                120.0,
                "第一行：中文标题 & <Special>\n第二行：Multi-line \"quoted\" text\n  leading spaces",
                textStyle);
        ShapeElement rect = ElementFactory.createRectangle(
                80,
                190,
                200,
                110,
                new ShapeStyle(
                        new Color(100, 180, 240, 128),
                        true,
                        new Color(20, 40, 90, 255),
                        true,
                        3.5,
                        StrokeStyle.DASHED));
        ShapeElement circle = ElementFactory.createCircle(
                320,
                190,
                110,
                new ShapeStyle(
                        new Color(0, 0, 0, 0),
                        false,
                        new Color(200, 50, 50),
                        true,
                        2.5,
                        StrokeStyle.DOTTED));
        ShapeElement ellipse = ElementFactory.createEllipse(
                470,
                190,
                160,
                100,
                new ShapeStyle(
                        new Color(80, 200, 120),
                        true,
                        new Color(30, 80, 40),
                        false,
                        1.5,
                        StrokeStyle.SOLID));
        LineElement line = ElementFactory.createLine(
                60,
                360,
                640,
                410,
                new ShapeStyle(
                        Color.BLACK,
                        false,
                        new Color(150, 40, 190),
                        true,
                        4.0,
                        StrokeStyle.DASH_DOT));

        slide1.addElement(text);
        slide1.addElement(rect);
        slide1.addElement(circle);
        slide1.addElement(ellipse);
        slide1.addElement(line);

        Slide slide2 = original.addBlankSlide();
        slide2.setBackgroundColor(new Color(30, 35, 45));
        byte[] pngBytes = createPngBytes(48, 32, new Color(255, 140, 0));
        MediaStore.MediaEntry mediaEntry = original.getMediaStore().addImage(pngBytes, "chart.png");
        ImageElement image = ElementFactory.createImage(
                mediaEntry.mediaId(), 120.0, 90.0, 240.0, 160.0, 48, 32);
        slide2.addElement(image);

        Path sspFile = tempDir.resolve("roundtrip.ssp");
        storage.save(original, sspFile);

        SspZipXmlStorage.LoadResult result = storage.loadWithWarnings(sspFile);
        assertFalse(result.hasWarnings(), "Clean archive should produce no warnings");

        Presentation loaded = result.presentation();
        assertEquals(original.getTitle(), loaded.getTitle());
        assertEquals(original.getSlideWidth(), loaded.getSlideWidth(), 1e-6);
        assertEquals(original.getSlideHeight(), loaded.getSlideHeight(), 1e-6);
        assertEquals(2, loaded.getSlideCount());

        Slide loadedSlide1 = loaded.getSlide(0);
        assertEquals(slide1.getId(), loadedSlide1.getId());
        assertEquals(slide1.getBackgroundColor(), loadedSlide1.getBackgroundColor());
        assertEquals(5, loadedSlide1.getElementCount());

        TextElement loadedText = assertInstanceOf(TextElement.class, loadedSlide1.getElement(0));
        assertEquals(text.getId(), loadedText.getId());
        assertEquals(text.getText(), loadedText.getText());
        assertEquals(text.getTextStyle(), loadedText.getTextStyle());
        assertEquals(text.getBounds(), loadedText.getBounds());

        ShapeElement loadedRect = assertInstanceOf(ShapeElement.class, loadedSlide1.getElement(1));
        assertEquals(ShapeType.RECTANGLE, loadedRect.getShapeType());
        assertEquals(rect.getShapeStyle(), loadedRect.getShapeStyle());
        assertEquals(rect.getBounds(), loadedRect.getBounds());

        ShapeElement loadedCircle = assertInstanceOf(ShapeElement.class, loadedSlide1.getElement(2));
        assertEquals(ShapeType.CIRCLE, loadedCircle.getShapeType());
        assertEquals(circle.getShapeStyle(), loadedCircle.getShapeStyle());

        ShapeElement loadedEllipse = assertInstanceOf(ShapeElement.class, loadedSlide1.getElement(3));
        assertEquals(ShapeType.ELLIPSE, loadedEllipse.getShapeType());
        assertEquals(ellipse.getShapeStyle(), loadedEllipse.getShapeStyle());

        LineElement loadedLine = assertInstanceOf(LineElement.class, loadedSlide1.getElement(4));
        assertEquals(line.getX1(), loadedLine.getX1(), 1e-6);
        assertEquals(line.getY1(), loadedLine.getY1(), 1e-6);
        assertEquals(line.getX2(), loadedLine.getX2(), 1e-6);
        assertEquals(line.getY2(), loadedLine.getY2(), 1e-6);
        assertEquals(line.getShapeStyle(), loadedLine.getShapeStyle());

        Slide loadedSlide2 = loaded.getSlide(1);
        assertEquals(slide2.getId(), loadedSlide2.getId());
        assertEquals(slide2.getBackgroundColor(), loadedSlide2.getBackgroundColor());
        assertEquals(1, loadedSlide2.getElementCount());

        ImageElement loadedImg = assertInstanceOf(ImageElement.class, loadedSlide2.getElement(0));
        assertEquals(image.getId(), loadedImg.getId());
        assertEquals(image.getMediaId(), loadedImg.getMediaId());
        assertEquals(image.getBounds(), loadedImg.getBounds());
        assertEquals(48, loadedImg.getNaturalWidth());
        assertEquals(32, loadedImg.getNaturalHeight());

        assertTrue(loaded.getMediaStore().contains(mediaEntry.mediaId()));
        assertArrayEquals(pngBytes, loaded.getMediaStore().getRawBytes(mediaEntry.mediaId()));
        BufferedImage decoded = loaded.getMediaStore().getImage(mediaEntry.mediaId());
        assertNotNull(decoded);
        assertEquals(48, decoded.getWidth());
        assertEquals(32, decoded.getHeight());
    }

    @Test
    void atomicOverwritePreservesExistingFileAndCleansTempFileOnWriteFailure() throws Exception {
        Presentation v1 = new Presentation("Version 1");
        v1.getSlide(0).addElement(ElementFactory.createText(20, 20, "Original Safe Content"));
        Path target = tempDir.resolve("deck.ssp");
        storage.save(v1, target);
        byte[] originalBytes = Files.readAllBytes(target);

        Presentation v2 = new Presentation("Version 2 Should Fail");
        v2.getSlide(0).addElement(ElementFactory.createText(20, 20, "Uncommitted V2"));

        SspZipXmlStorage failingStorage = new SspZipXmlStorage() {
            @Override
            protected void writeArchive(Presentation presentation, OutputStream outputStream) throws IOException {
                outputStream.write(new byte[] { 0x50, 0x4B, 0x03, 0x04, 0x00 });
                outputStream.flush();
                throw new IOException("Simulated mid-write disk error");
            }
        };

        assertThrows(StorageException.class, () -> failingStorage.save(v2, target));

        // Original file bytes must remain completely untouched.
        assertArrayEquals(originalBytes, Files.readAllBytes(target));

        // No stray .tmp files left behind in target directory.
        try (var stream = Files.list(tempDir)) {
            List<Path> remaining = stream.toList();
            assertEquals(List.of(target), remaining, "Temporary .tmp files must be cleaned up on failure");
        }

        // Reloading target still yields Version 1 cleanly.
        Presentation reloaded = storage.load(target);
        assertEquals("Version 1", reloaded.getTitle());
        TextElement loadedText = assertInstanceOf(TextElement.class, reloaded.getSlide(0).getElement(0));
        assertEquals("Original Safe Content", loadedText.getText());
    }

    @Test
    void excludesUnreferencedOrphanMediaFromSavedSspArchive() throws Exception {
        Presentation presentation = new Presentation("Media GC Test");
        MediaStore store = presentation.getMediaStore();

        MediaStore.MediaEntry keptEntry = store.addImage(createPngBytes(32, 32, Color.BLUE), "kept.png");
        MediaStore.MediaEntry orphanEntry = store.addImage(createPngBytes(32, 32, Color.MAGENTA), "orphan.png");

        Slide slide = presentation.getSlide(0);
        ImageElement keptImg = ElementFactory.createImage(keptEntry.mediaId(), 10, 10, 100, 100, 32, 32);
        ImageElement deletedImg = ElementFactory.createImage(orphanEntry.mediaId(), 150, 10, 100, 100, 32, 32);
        slide.addElement(keptImg);
        slide.addElement(deletedImg);
        // Simulate deleting an image element: MediaStore retains orphanEntry for undo,
        // but saving must exclude it from the .ssp package.
        slide.removeElement(deletedImg);
        assertTrue(store.contains(orphanEntry.mediaId()), "Store retains deleted asset in memory for undo");

        Path sspFile = tempDir.resolve("pruned.ssp");
        storage.save(presentation, sspFile);

        Set<String> entryNames = new HashSet<>();
        try (ZipFile zipFile = new ZipFile(sspFile.toFile())) {
            var entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                entryNames.add(e.getName());
            }
        }

        assertTrue(entryNames.contains("presentation.xml"));
        assertTrue(entryNames.contains("media/" + keptEntry.mediaId()));
        assertFalse(
                entryNames.contains("media/" + orphanEntry.mediaId()),
                "Unreferenced media must NOT be bundled in saved .ssp");

        Presentation reloaded = storage.load(sspFile);
        assertTrue(reloaded.getMediaStore().contains(keptEntry.mediaId()));
        assertFalse(reloaded.getMediaStore().contains(orphanEntry.mediaId()));
    }

    private static byte[] createPngBytes(int width, int height, Color color) throws IOException {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setColor(color);
            g2.fillRect(0, 0, width, height);
        } finally {
            g2.dispose();
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }
}
