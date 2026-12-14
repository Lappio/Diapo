package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slideshow.model.ElementFactory;
import com.slideshow.model.ImageElement;
import com.slideshow.model.MediaStore;
import com.slideshow.model.Presentation;
import com.slideshow.model.Slide;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class MediaStoreLifecycleTest {

    @Test
    void sha256DeduplicatesIdenticalImagesAndSeparatesDistinctImages() throws IOException {
        MediaStore store = new MediaStore();
        byte[] redPng = createSolidPng(64, 48, Color.RED);
        byte[] bluePng = createSolidPng(64, 48, Color.BLUE);

        MediaStore.MediaEntry first = store.addImage(redPng, "photo_a.png");
        MediaStore.MediaEntry duplicate = store.addImage(redPng.clone(), "copy_of_photo.PNG");
        MediaStore.MediaEntry second = store.addImage(bluePng, "other.png");

        assertEquals(first.mediaId(), duplicate.mediaId());
        assertNotEquals(first.mediaId(), second.mediaId());
        assertEquals(2, store.size());
        assertEquals(64, first.width());
        assertEquals(48, first.height());
        assertTrue(first.mediaId().endsWith(".png"));

        BufferedImage cached1 = store.getImage(first.mediaId());
        BufferedImage cached2 = store.getImage(duplicate.mediaId());
        assertNotNull(cached1);
        assertSame(cached1, cached2);
    }

    @Test
    void deletedImageElementRetainsMediaForUndoAndOmitsOrphansWhenCollectingReferencedMedia() throws IOException {
        Presentation presentation = new Presentation();
        MediaStore store = presentation.getMediaStore();

        byte[] imgABytes = createSolidPng(80, 60, Color.GREEN);
        byte[] imgBBytes = createSolidPng(100, 50, Color.ORANGE);
        MediaStore.MediaEntry entryA = store.addImage(imgABytes, "a.png");
        MediaStore.MediaEntry entryB = store.addImage(imgBBytes, "b.png");

        Slide slide1 = presentation.getSlide(0);
        Slide slide2 = presentation.addBlankSlide();
        ImageElement elA = ElementFactory.createImage(entryA.mediaId(), 10.0, 10.0, entryA.width(), entryA.height());
        ImageElement elB = ElementFactory.createImage(entryB.mediaId(), 20.0, 20.0, entryB.width(), entryB.height());
        slide1.addElement(elA);
        slide2.addElement(elB);

        assertEquals(Set.of(entryA.mediaId(), entryB.mediaId()), MediaStore.collectReferencedMediaIds(presentation));
        assertEquals(2, store.collectReferencedMedia(presentation).size());

        // Delete elB from slide2: MediaStore still retains entryB for undo
        assertTrue(slide2.removeElement(elB));
        assertTrue(store.contains(entryB.mediaId()));
        assertNotNull(store.getImage(entryB.mediaId()));

        // Saving only collects referenced media (entryA), omitting orphan entryB
        Set<String> referencedAfterDelete = MediaStore.collectReferencedMediaIds(presentation);
        assertEquals(Set.of(entryA.mediaId()), referencedAfterDelete);
        Map<String, byte[]> packaged = store.collectReferencedMedia(presentation);
        assertEquals(Set.of(entryA.mediaId()), packaged.keySet());

        // Undo re-adds elB and resolves cached image immediately
        slide2.addElement(elB);
        assertNotNull(store.getImage(elB.getMediaId()));
        assertEquals(Set.of(entryA.mediaId(), entryB.mediaId()), MediaStore.collectReferencedMediaIds(presentation));
    }

    @Test
    void rejectsOversizedImagesExceeding4096x4096PixelGuard() throws IOException {
        MediaStore store = new MediaStore();
        // 5000 x 4000 = 20,000,000 > 16,777,216 (4096 * 4096), constructed as minimal PNG header
        byte[] oversizedPngHeader = createMinimalPngHeader(5000, 4000);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> store.addImage(oversizedPngHeader, "huge.png"));
        assertTrue(ex.getMessage().contains("exceed maximum allowed"));
        assertEquals(0, store.size());
    }

    @Test
    void snapshotCopyIsolatesFromClearAndRejectsUnsafeMediaIds() throws IOException {
        MediaStore store = new MediaStore();
        MediaStore.MediaEntry entry = store.addImage(createSolidPng(32, 32, Color.MAGENTA), "icon.png");

        MediaStore snapshot = store.snapshotCopy();
        store.close();

        assertEquals(0, store.size());
        assertNull(store.getImage(entry.mediaId()));

        assertEquals(1, snapshot.size());
        assertNotNull(snapshot.getImage(entry.mediaId()));
        assertFalse(snapshot.getAllMediaIds().isEmpty());

        assertThrows(IllegalArgumentException.class,
                () -> snapshot.putLoadedMedia("../evil.png", createSolidPng(16, 16, Color.BLACK)));
    }

    private static byte[] createSolidPng(int width, int height, Color color) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(color);
            g.fillRect(0, 0, width, height);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static byte[] createMinimalPngHeader(int width, int height) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // PNG signature
        out.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});

        // IHDR chunk payload (13 bytes)
        ByteArrayOutputStream ihdrData = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(ihdrData)) {
            dos.writeInt(width);
            dos.writeInt(height);
            dos.writeByte(8); // bit depth
            dos.writeByte(2); // truecolor RGB
            dos.writeByte(0); // compression
            dos.writeByte(0); // filter
            dos.writeByte(0); // interlace
        }
        writePngChunk(out, "IHDR", ihdrData.toByteArray());
        writePngChunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void writePngChunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        DataOutputStream dos = new DataOutputStream(out);
        dos.writeInt(data.length);
        byte[] typeBytes = type.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        dos.write(typeBytes);
        dos.write(data);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        dos.writeInt((int) crc.getValue());
    }
}
