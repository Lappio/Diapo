package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import com.slideshow.controller.AppController;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.RecentDocuments;
import com.slideshow.io.SspZipXmlStorage;
import com.slideshow.model.DeckTemplate;
import com.slideshow.model.Presentation;
import com.slideshow.model.TextElement;
import com.slideshow.view.MainFrame;
import com.slideshow.view.UiTheme;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StartScreenTest {
    @TempDir
    Path data;

    @Test
    void templatesCreateIndependentEditableDecksThatRoundTrip() throws Exception {
        var storage = new SspZipXmlStorage();
        for (var template : DeckTemplate.values()) {
            Presentation deck = template.create();
            if (template == DeckTemplate.BLANK) {
                assertEquals(1, deck.getSlideCount());
                assertEquals(0, deck.getSlide(0).getElementCount());
                continue;
            }
            assertEquals(3, deck.getSlideCount());
            title(deck).setText("自定义标题");
            assertEquals(template.title(), title(template.create()).getText());
            Path file = data.resolve(template.title() + ".ssp");
            storage.save(deck, file);
            var saved = storage.loadWithWarnings(file);
            assertFalse(saved.hasWarnings());
            assertEquals("自定义标题", title(saved.presentation()).getText());
            assertEquals(3, saved.presentation().getSlideCount());
        }
    }

    private static TextElement title(Presentation deck) {
        return deck.getSlide(0).getElements().stream().filter(TextElement.class::isInstance)
                .map(TextElement.class::cast).findFirst().orElseThrow();
    }

    @Test
    void recentFilesPersistAndKeepFavoritesAcrossHistoryTrimming() throws Exception {
        var file = data.resolve("recent.properties");
        var docs = new RecentDocuments(file);
        Path deck = Files.writeString(data.resolve("演示 Deck.ssp"), "original");
        docs.record(deck);
        docs.toggleFavorite(docs.find("", false).getFirst());
        for (int i = 0; i < 30; i++) {
            docs.record(data.resolve(i + ".ssp"));
        }
        docs.record(data.resolve(".").resolve("演示 Deck.ssp"));
        var reloaded = new RecentDocuments(file);
        reloaded.load();
        assertEquals(25, reloaded.find("", false).size());
        assertEquals(deck, reloaded.find("", false).getFirst().path());
        assertEquals(1, reloaded.find("dEcK", true).size());
        reloaded.remove(reloaded.find("演示", true).getFirst());
        docs.load();
        assertTrue(docs.find("演示", false).isEmpty());
        assertEquals("original", Files.readString(deck));
    }

    @Test
    void homeAndResumeKeepTheUnsavedDeckAndUndoHistoryAtMinimumSize() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            var session = new DocumentSession();
            var frame = start(session);
            try {
                assertNull(frame.getJMenuBar());
                button(frame, "新建演示文稿").doClick(0);
                assertTrue(components(frame).noneMatch(c -> c instanceof JButton b && "项目提案".equals(b.getText())));
                button(frame, "全部模板").doClick(0);
                button(frame, "研究答辩").doClick(0);
                frame.validate();
                assertFalse(frame.isStartScreen());
                assertNotNull(frame.getJMenuBar());
                var deck = session.getPresentation();
                assertEquals("研究答辩", deck.getTitle());
                assertNull(session.getFilePath());
                var add = button(frame, "新建页");
                assertTrue(add.getBounds().getMaxY() <= add.getParent().getHeight());
                add.doClick(0);
                button(frame, "开始").doClick(0);
                assertTrue(frame.isStartScreen());
                button(frame, "返回编辑").doClick(0);
                assertSame(deck, session.getPresentation());
                assertTrue(session.isDirty());
                assertEquals(4, deck.getSlideCount());
                frame.getController().undo();
                assertEquals(3, deck.getSlideCount());
                assertFalse(session.isDirty());
            } finally {
                frame.dispose();
            }
        });
    }

    @Test
    void saveSearchFavoriteAndOpenFromNextSession() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        Path path = data.resolve("项目计划.ssp");
        SwingUtilities.invokeAndWait(() -> {
            MainFrame frame = start(new DocumentSession());
            try {
                button(frame, "空白演示文稿").doClick(0);
                frame.getController().addBlankSlide();
                assertTrue(frame.getController().savePresentationSync(path, frame));
                button(frame, "开始").doClick(0);
                button(frame, "添加到收藏夹").doClick(0);
            } finally {
                frame.dispose();
            }
        });
        var loaded = new CountDownLatch(1);
        var session = new DocumentSession();
        var ref = new AtomicReference<MainFrame>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                MainFrame frame = start(session);
                ref.set(frame);
                button(frame, "收藏夹").doClick(0);
                var field = components(frame).filter(JTextField.class::isInstance)
                        .map(JTextField.class::cast).findFirst().orElseThrow();
                field.setText("无匹配项");
                assertTrue(components(frame).noneMatch(c -> c instanceof JButton b
                        && path.toString().equals(b.getToolTipText())));
                field.setText("项目计划");
                frame.getController().setStatusMessageHandler(msg -> {
                    if (msg.startsWith("已打开")) {
                        loaded.countDown();
                    }
                });
                button(frame, path.toString()).doClick(0);
            });
            assertTrue(loaded.await(5, TimeUnit.SECONDS));
            SwingUtilities.invokeAndWait(() -> {
                assertFalse(ref.get().isStartScreen());
                assertEquals(path, session.getFilePath());
                assertEquals(2, session.getPresentation().getSlideCount());
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> ref.get().dispose());
        }
    }

    @Test
    void recoveringFromHomeDoesNotAddTheRecoveryFileToHistory() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        Path draft = data.resolve("recovery/deck-99999999-12345678-0000-0000-0000-123456789abc.ssp");
        new SspZipXmlStorage().save(DeckTemplate.LESSON.create(), draft);
        var session = new DocumentSession();
        var ref = new AtomicReference<MainFrame>();
        var loaded = new CountDownLatch(1);
        try {
            SwingUtilities.invokeAndWait(() -> {
                MainFrame frame = start(session);
                ref.set(frame);
                frame.getController().setStatusMessageHandler(msg -> {
                    if (msg.startsWith("已恢复")) {
                        loaded.countDown();
                    }
                });
                javax.swing.Timer accept = new javax.swing.Timer(100, event -> {
                    for (var window : frame.getOwnedWindows()) {
                        if (window instanceof javax.swing.JDialog dialog && dialog.isShowing()
                                && dialog.getTitle().equals("恢复文稿")) {
                            ((javax.swing.Timer) event.getSource()).stop();
                            button(dialog.getContentPane(), "恢复").doClick(0);
                            return;
                        }
                    }
                });
                javax.swing.Timer timeout = new javax.swing.Timer(4000, event -> {
                    for (var window : frame.getOwnedWindows()) {
                        window.dispose();
                    }
                });
                timeout.setRepeats(false);
                timeout.start();
                accept.start();
                try {
                    frame.offerRecovery();
                } finally {
                    accept.stop();
                    timeout.stop();
                }
            });
            assertTrue(loaded.await(5, TimeUnit.SECONDS));
            SwingUtilities.invokeAndWait(() -> {
                assertFalse(ref.get().isStartScreen());
                assertNull(session.getFilePath());
                assertTrue(session.isDirty());
                assertEquals("课堂分享", session.getDisplayName());
                assertFalse(Files.exists(data.resolve("recent.properties")));
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> ref.get().dispose());
        }
    }

    private MainFrame start(DocumentSession session) {
        UiTheme.installGlobalDefaults();
        MainFrame frame = new MainFrame(new AppController(session), data);
        frame.showStartScreen(false);
        frame.setSize(960, 620);
        frame.addNotify();
        frame.validate();
        return frame;
    }

    private static JButton button(Container root, String label) {
        return components(root).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(b -> label.equals(b.getText()) || label.equals(b.getToolTipText()))
                .findFirst().orElseThrow(() -> new AssertionError("Missing button " + label));
    }

    private static Stream<Component> components(Container root) {
        return Stream.of(root.getComponents()).filter(Component::isVisible)
                .flatMap(child -> child instanceof Container container
                        ? Stream.concat(Stream.of(child), components(container)) : Stream.of(child));
    }
}
