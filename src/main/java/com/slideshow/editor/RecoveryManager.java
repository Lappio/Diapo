package com.slideshow.editor;

import com.slideshow.command.HistoryListener;
import com.slideshow.io.SspZipXmlStorage;
import com.slideshow.io.StorageException;
import com.slideshow.model.Presentation;
import com.slideshow.model.TextElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.swing.SwingUtilities;

/** EDT-owned recovery state. One ordered writer keeps cleanup behind any in-flight save. */
public final class RecoveryManager implements AutoCloseable {
    public record Draft(String elementId, String text) {
    }

    private record Revision(long state, Draft draft) {
    }

    private static final Pattern NAME = Pattern.compile("deck-([0-9]{1,12})-[a-f0-9-]{36}\\.ssp");
    private final DocumentSession session;
    private final SspZipXmlStorage storage;
    private final Consumer<String> status;
    private final Path file;
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final HistoryListener history = manager -> {
        if (!manager.isDirty()) {
            discard();
        }
    };
    private Revision scheduled;
    private CompletableFuture<Void> pending = CompletableFuture.completedFuture(null);
    private boolean hasFile;
    private boolean closed;

    public RecoveryManager(DocumentSession session, SspZipXmlStorage storage, Path directory, Consumer<String> status) {
        this.session = session;
        this.storage = storage;
        this.status = status;
        file = directory.resolve("deck-" + ProcessHandle.current().pid() + "-" + UUID.randomUUID() + ".ssp");
        session.getCommandManager().addListener(history);
    }

    public static Optional<Path> latest(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return Optional.empty();
        }
        try (var files = Files.list(directory)) {
            return files.filter(path -> {
                var match = NAME.matcher(path.getFileName().toString());
                return match.matches() && Files.isRegularFile(path)
                        && ProcessHandle.of(Long.parseLong(match.group(1))).isEmpty();
            }).max(Comparator.comparingLong(path -> path.toFile().lastModified()));
        }
    }

    /** Adopt only after successful loading. A recovered deck must be saved to a user-chosen path. */
    public void adopt(Path previous) {
        session.getCommandManager().markSaved(-1);
        Revision adopted = new Revision(session.getCommandManager().getCurrentStateId(), null);
        scheduled = adopted;
        hasFile = true;
        pending = CompletableFuture.runAsync(() -> {
            try {
                Files.move(previous, file);
            } catch (IOException ex) {
                reportFailure(adopted, "无法接管恢复副本，原副本已保留", ex);
            }
        }, writer);
    }

    public CompletableFuture<Void> checkpoint(Draft draft) {
        if (!session.isDirty() && draft == null) {
            return discard();
        }
        Revision revision = new Revision(session.getCommandManager().getCurrentStateId(), draft);
        if (revision.equals(scheduled)) {
            return pending;
        }
        Presentation snapshot = session.getPresentation().snapshotCopy();
        if (draft != null) {
            int index = session.getSelectionModel().getCurrentSlideIndex();
            snapshot.getSlide(index).findElementById(draft.elementId())
                    .ifPresent(element -> ((TextElement) element).setText(draft.text()));
        }
        scheduled = revision;
        hasFile = true;
        pending = CompletableFuture.runAsync(() -> {
            try {
                storage.save(snapshot, file);
                SwingUtilities.invokeLater(() -> {
                    if (scheduled == revision) {
                        status.accept("已自动保存恢复副本");
                    }
                });
            } catch (StorageException ex) {
                reportFailure(revision, "自动保存失败", ex);
                throw new java.util.concurrent.CompletionException(ex);
            }
        }, writer);
        return pending;
    }

    private void reportFailure(Revision revision, String message, Exception ex) {
        SwingUtilities.invokeLater(() -> {
            if (!closed && scheduled == revision) {
                scheduled = null;
                status.accept(message + "：" + ex.getMessage());
            }
        });
    }

    private CompletableFuture<Void> discard() {
        if (!hasFile) {
            return pending;
        }
        scheduled = null;
        hasFile = false;
        pending = CompletableFuture.runAsync(() -> {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ex) {
                SwingUtilities.invokeLater(() -> status.accept("清理恢复副本失败：" + ex.getMessage()));
            }
        }, writer);
        return pending;
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            session.getCommandManager().removeListener(history);
            discard();
            writer.shutdown();
        }
    }
}
