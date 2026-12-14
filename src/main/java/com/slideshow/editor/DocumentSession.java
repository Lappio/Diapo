package com.slideshow.editor;

import com.slideshow.command.AddElementCommand;
import com.slideshow.command.Command;
import com.slideshow.command.CommandManager;
import com.slideshow.command.DeleteElementCommand;
import com.slideshow.command.GroupCommand;
import com.slideshow.command.MoveElementCommand;
import com.slideshow.geometry.Alignment;
import com.slideshow.model.Presentation;
import com.slideshow.model.PresentationListener;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import java.awt.geom.Rectangle2D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Aggregates the active {@link Presentation}, file path, {@link CommandManager},
 * {@link SelectionModel}, and {@link ClipboardModel} for an editing session.
 */
public final class DocumentSession implements AutoCloseable {
    private Presentation presentation;
    private Path filePath;
    private final CommandManager commandManager = new CommandManager();
    private final SelectionModel selectionModel = new SelectionModel();
    private final ClipboardModel clipboardModel = new ClipboardModel();
    private final List<SessionListener> listeners = new CopyOnWriteArrayList<>();

    private final PresentationListener selectionSyncListener = new PresentationListener() {
        @Override
        public void onPresentationChanged(Presentation p) {
            selectionModel.clampToPresentation(p);
        }
    };

    public DocumentSession() {
        this(new Presentation(), null);
    }

    public DocumentSession(Presentation presentation, Path filePath) {
        this.presentation = Objects.requireNonNull(presentation, "presentation must not be null");
        this.filePath = filePath;
        this.presentation.addListener(selectionSyncListener);
        this.selectionModel.clampToPresentation(this.presentation);
    }

    public Presentation getPresentation() {
        return presentation;
    }

    public Path getFilePath() {
        return filePath;
    }

    public void setFilePath(Path newFilePath) {
        if (Objects.equals(this.filePath, newFilePath)) {
            return;
        }
        Path oldPath = this.filePath;
        this.filePath = newFilePath;
        for (SessionListener listener : listeners) {
            listener.onFilePathChanged(this, oldPath, newFilePath);
        }
    }

    public CommandManager getCommandManager() {
        return commandManager;
    }

    public SelectionModel getSelectionModel() {
        return selectionModel;
    }

    public ClipboardModel getClipboardModel() {
        return clipboardModel;
    }

    public Slide getCurrentSlide() {
        selectionModel.clampToPresentation(presentation);
        return presentation.getSlide(selectionModel.getCurrentSlideIndex());
    }

    public List<SlideElement> selection() {
        return selectionModel.selectedOn(getCurrentSlide());
    }

    public int pasteSelection() {
        List<SlideElement> pasted = clipboardModel.pasteInto(presentation.getMediaStore());
        if (!pasted.isEmpty()) {
            Slide slide = getCurrentSlide();
            executeEdits(pasted.stream().map(e -> new AddElementCommand(presentation, slide, e)).toList());
            selectionModel.selectIds(pasted.stream().map(SlideElement::getId).collect(Collectors.toSet()));
        }
        return pasted.size();
    }

    public int deleteSelection() {
        Slide slide = getCurrentSlide();
        List<SlideElement> selected = selectionModel.selectedOn(slide);
        executeEdits(selected.stream().map(e -> new DeleteElementCommand(presentation, slide, e)).toList());
        return selected.size();
    }

    public void moveSelection(double dx, double dy) {
        if (dx != 0 || dy != 0) {
            Slide slide = getCurrentSlide();
            executeEdits(selectionModel.selectedOn(slide).stream()
                    .map(e -> new MoveElementCommand(presentation, slide, e, dx, dy)).toList());
        }
    }

    public void alignSelection(Alignment alignment) {
        Slide slide = getCurrentSlide();
        List<SlideElement> elements = selectionModel.selectedOn(slide);
        if (elements.size() < 2) {
            return;
        }
        Rectangle2D group = Alignment.bounds(elements);
        List<MoveElementCommand> moves = new ArrayList<>();
        for (SlideElement element : elements) {
            double delta = alignment.offset(group, element);
            if (delta != 0) {
                moves.add(new MoveElementCommand(presentation, slide, element,
                        alignment.horizontal() ? delta : 0, alignment.horizontal() ? 0 : delta));
            }
        }
        executeEdits(moves);
    }

    private void executeEdits(List<? extends Command> edits) {
        if (!edits.isEmpty()) {
            commandManager.execute(edits.size() == 1 ? edits.getFirst() : new GroupCommand(presentation, edits));
        }
    }

    public boolean isDirty() {
        return commandManager.isDirty();
    }

    public String getDisplayName() {
        if (filePath != null && filePath.getFileName() != null) {
            return filePath.getFileName().toString();
        }
        return presentation.getTitle();
    }

    /**
     * Replaces the active presentation (for New or Open), detaching session listeners from the
     * previous presentation, resetting command history and selection state, and notifying listeners.
     */
    public void replacePresentation(Presentation newPresentation, Path newFilePath) {
        Objects.requireNonNull(newPresentation, "newPresentation must not be null");
        Presentation oldPresentation = this.presentation;
        Path oldPath = this.filePath;

        if (oldPresentation != null) {
            oldPresentation.removeListener(selectionSyncListener);
        }

        this.presentation = newPresentation;
        this.filePath = newFilePath;
        this.presentation.addListener(selectionSyncListener);

        this.commandManager.clear();
        this.selectionModel.reset();
        this.selectionModel.clampToPresentation(this.presentation);

        for (SessionListener listener : listeners) {
            listener.onPresentationReplaced(this, oldPresentation, newPresentation);
        }
        if (!Objects.equals(oldPath, newFilePath)) {
            for (SessionListener listener : listeners) {
                listener.onFilePathChanged(this, oldPath, newFilePath);
            }
        }
    }

    public void addListener(SessionListener listener) {
        Objects.requireNonNull(listener, "listener must not be null");
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(SessionListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    @Override
    public void close() {
        if (presentation != null) {
            presentation.removeListener(selectionSyncListener);
            presentation.getMediaStore().close();
        }
        commandManager.clear();
        clipboardModel.clear();
        listeners.clear();
    }
}
