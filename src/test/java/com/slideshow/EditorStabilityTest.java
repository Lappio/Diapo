package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slideshow.controller.AppController;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.RecoveryManager;
import com.slideshow.io.PngExporter;
import com.slideshow.io.SspZipXmlStorage;
import com.slideshow.io.StorageException;
import com.slideshow.model.ElementFactory;
import com.slideshow.model.ImageElement;
import com.slideshow.model.Presentation;
import com.slideshow.model.TextElement;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EditorStabilityTest {
    @TempDir
    Path dir;
    private final DocumentSession session = new DocumentSession();
    private final AppController controller = new AppController(session);
    private final SspZipXmlStorage storage = controller.getStorage();

    @Test
    void queuedSavesRespectOrderAndIgnoreCallbacksFromPreviousDeck() throws Exception {
        Path file = dir.resolve("shared.ssp");
        var stale = new AtomicBoolean();
        var finished = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            controller.addBlankSlide();
            controller.savePresentationAsync(file, null, () -> stale.set(true));
            controller.createBlankPresentation();
            controller.addBlankSlide(); // same state ID as previous document
            session.getCommandManager().addListener(manager -> {
                if (!manager.isDirty() && session.getFilePath() == null) {
                    // Only the second save may mark this document clean.
                    assertEquals(3, session.getPresentation().getSlideCount());
                }
            });
            controller.addBlankSlide();
            controller.savePresentationAsync(file, null, finished::countDown);
        });
        assertTrue(finished.await(5, TimeUnit.SECONDS));
        assertFalse(stale.get());
        assertEquals(3, storage.load(file).getSlideCount());
        assertFalse(session.isDirty());
        assertEquals(file, session.getFilePath());
    }

    @Test
    void newerEditsPreventSaveAndCloseContinuation() throws Exception {
        var closed = new AtomicBoolean();
        var completed = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            controller.addBlankSlide();
            controller.savePresentationAsync(dir.resolve("draft.ssp"), null, () -> closed.set(true));
            controller.addBlankSlide();
            session.getCommandManager().addListener(manager -> completed.countDown());
        });
        assertTrue(completed.await(5, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(session.isDirty());
            assertFalse(closed.get());
            controller.undo();
            assertFalse(session.isDirty());
        });
        assertEquals(2, storage.load(dir.resolve("draft.ssp")).getSlideCount());
    }

    @Test
    void openingCannotReplaceEditsMadeWhileLoading() throws Exception {
        Path file = dir.resolve("other.ssp");
        storage.save(new Presentation("Other"), file);
        var cancelled = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            controller.setStatusMessageHandler(message -> {
                if (message.contains("取消打开")) {
                    cancelled.countDown();
                }
            });
            controller.openPresentationFile(file, null);
            controller.addBlankSlide();
        });
        assertTrue(cancelled.await(5, TimeUnit.SECONDS));
        assertNull(session.getFilePath());
        assertTrue(session.isDirty());
        assertEquals(2, session.getPresentation().getSlideCount());
    }

    @Test
    void archiveLimitIncludesXmlAndFailureLeavesPreviousFileReadable() throws Exception {
        Path file = dir.resolve("album.ssp");
        byte[] png = imageBytes(1);
        Presentation deck = session.getPresentation();
        for (int i = 1; i <= SspZipXmlStorage.MAX_ZIP_ENTRIES; i++) {
            String id = "image" + i + ".png";
            deck.getMediaStore().putLoadedMedia(id, png);
            deck.getSlide(0).addElement(ElementFactory.createImage(id, 0, 0, 1, 1));
            if (i == SspZipXmlStorage.MAX_ZIP_ENTRIES - 1) {
                storage.save(deck, file);
            }
        }
        assertThrows(StorageException.class, () -> storage.save(deck, file));
        assertEquals(499, storage.load(file).getMediaStore().size());
    }

    @Test
    void crossDocumentPasteKeepsImageBytesAndDoesNotReplaceCollidingId() throws Exception {
        ImageElement original = controller.importImageBytesSync(imageBytes(1), "first.png");
        var shape = ElementFactory.createRectangle(10, 10, 60, 60);
        session.getCurrentSlide().addElement(shape);
        session.getSelectionModel().toggle(shape);
        controller.copySelectedElement();
        controller.createBlankPresentation();
        var media = session.getPresentation().getMediaStore();
        media.putLoadedMedia(original.getMediaId(), imageBytes(2));
        controller.pasteElement();
        ImageElement pasted = (ImageElement) session.getCurrentSlide().getElement(0);
        assertNotEquals(original.getMediaId(), pasted.getMediaId());
        assertEquals(2, media.getImage(original.getMediaId()).getRGB(0, 0) & 255);
        assertEquals(1, media.getImage(pasted.getMediaId()).getRGB(0, 0) & 255);
        assertEquals(2, session.selection().size());
        controller.undo();
        assertEquals(0, session.getCurrentSlide().getElementCount());
        controller.redo();
        assertEquals(2, session.getCurrentSlide().getElementCount());
        Path file = dir.resolve("pasted.ssp");
        storage.save(session.getPresentation(), file);
        assertFalse(storage.loadWithWarnings(file).hasWarnings());
    }

    @Test
    void batchExportSkipsExistingFilesWithoutRenumbering() throws Exception {
        Path first = dir.resolve("demo_01.png");
        Files.writeString(first, "existing");
        controller.addBlankSlide();
        var exporter = controller.getPngExporter();
        Presentation deck = session.getPresentation();
        assertEquals(List.of(dir.resolve("demo_02.png")),
                exporter.exportAllSlides(deck, dir, "demo", 160, 90, false));
        assertEquals("existing", Files.readString(first));
        assertEquals(PngExporter.targets(2, dir, "demo"),
                exporter.exportAllSlides(deck, dir, "demo", 160, 90, true));
        assertEquals(160, ImageIO.read(first.toFile()).getWidth());
    }

    @Test
    void draftRecoveryLeavesLiveTextHistoryAndSavedFileAlone() throws Exception {
        var text = ElementFactory.createText(5, 5, 100, 40, "saved");
        session.getCurrentSlide().addElement(text);
        Path file = dir.resolve("original.ssp");
        controller.savePresentationSync(file, null);
        Path copies = dir.resolve("copies");
        try (var recovery = new RecoveryManager(session, storage, copies, message -> { })) {
            var draft = new RecoveryManager.Draft(text.getId(), "in progress");
            recovery.checkpoint(draft).get(5, TimeUnit.SECONDS);
            assertTrue(RecoveryManager.latest(copies).isEmpty(), "Ignore running instances");
            try (var files = Files.list(copies)) {
                Presentation backup = storage.load(files.findFirst().orElseThrow());
                assertEquals("in progress", ((TextElement) backup.getSlide(0).getElement(0)).getText());
            }
            assertEquals("saved", text.getText());
            assertFalse(session.isDirty());
            assertEquals(file, session.getFilePath());
            controller.addBlankSlide();
            recovery.checkpoint(null);
            controller.undo();
            recovery.checkpoint(null).get(5, TimeUnit.SECONDS);
            try (var files = Files.list(copies)) {
                assertEquals(0, files.count(), "Cleanup must follow the queued write");
            }
            assertEquals(1, storage.load(file).getSlideCount());
        }
    }

    @Test
    void recoveredDeckNeedsSaveAsAndRetiresCopyOnSave() throws Exception {
        Path previous = dir.resolve("deck-99999999-" + UUID.randomUUID() + ".ssp");
        storage.save(new Presentation("Recovered"), previous);
        assertEquals(previous, RecoveryManager.latest(dir).orElseThrow());
        var loaded = new CountDownLatch(1);
        try (var recovery = new RecoveryManager(session, storage, dir, message -> { })) {
            SwingUtilities.invokeAndWait(() -> {
                controller.setStatusMessageHandler(message -> {
                    if (message.startsWith("已恢复")) {
                        loaded.countDown();
                    }
                });
                controller.openPresentationFile(previous, null, recovery);
            });
            assertTrue(loaded.await(5, TimeUnit.SECONDS));
            assertTrue(session.isDirty());
            assertNull(session.getFilePath());
            assertEquals("Recovered", session.getDisplayName());
            assertTrue(controller.savePresentationSync(dir.resolve("chosen.ssp"), null));
            recovery.checkpoint(null).get(5, TimeUnit.SECONDS);
            try (var files = Files.list(dir)) {
                assertEquals(List.of(dir.resolve("chosen.ssp")), files.toList());
            }
        }
    }

    private static byte[] imageBytes(int rgb) throws Exception {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, rgb);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }
}
