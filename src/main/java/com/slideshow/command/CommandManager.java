package com.slideshow.command;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Undo/redo history manager using monotonic state IDs for exact dirty tracking across
 * undo/redo branches and asynchronous snapshot saves.
 */
public final class CommandManager {
    private record HistoryEntry(Command command, long beforeStateId, long afterStateId) {
    }

    private long nextStateId = 1L;
    private long currentStateId = 0L;
    private long savedStateId = 0L;

    private final Deque<HistoryEntry> undoStack = new ArrayDeque<>();
    private final Deque<HistoryEntry> redoStack = new ArrayDeque<>();
    private final List<HistoryListener> listeners = new CopyOnWriteArrayList<>();

    public void execute(Command command) {
        Objects.requireNonNull(command, "command must not be null");
        long before = currentStateId;
        command.execute();
        long after = nextStateId++;
        undoStack.push(new HistoryEntry(command, before, after));
        redoStack.clear();
        currentStateId = after;
        notifyListeners();
    }

    public boolean undo() {
        if (undoStack.isEmpty()) {
            return false;
        }
        HistoryEntry entry = undoStack.pop();
        entry.command().undo();
        redoStack.push(entry);
        currentStateId = entry.beforeStateId();
        notifyListeners();
        return true;
    }

    public boolean redo() {
        if (redoStack.isEmpty()) {
            return false;
        }
        HistoryEntry entry = redoStack.pop();
        entry.command().execute();
        undoStack.push(entry);
        currentStateId = entry.afterStateId();
        notifyListeners();
        return true;
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public int getUndoCount() {
        return undoStack.size();
    }

    public int getRedoCount() {
        return redoStack.size();
    }

    public Optional<String> getUndoDescription() {
        HistoryEntry top = undoStack.peek();
        return top == null ? Optional.empty() : Optional.ofNullable(top.command().getDescription());
    }

    public Optional<String> getRedoDescription() {
        HistoryEntry top = redoStack.peek();
        return top == null ? Optional.empty() : Optional.ofNullable(top.command().getDescription());
    }

    public boolean isDirty() {
        return currentStateId != savedStateId;
    }

    public long getCurrentStateId() {
        return currentStateId;
    }

    public long getSavedStateId() {
        return savedStateId;
    }

    public void markSaved() {
        markSaved(currentStateId);
    }

    public void markSaved(long stateId) {
        this.savedStateId = stateId;
        notifyListeners();
    }

    public void clear() {
        undoStack.clear();
        redoStack.clear();
        nextStateId = 1L;
        currentStateId = 0L;
        savedStateId = 0L;
        notifyListeners();
    }

    public void addListener(HistoryListener listener) {
        Objects.requireNonNull(listener, "listener must not be null");
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(HistoryListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyListeners() {
        for (HistoryListener listener : listeners) {
            listener.onHistoryChanged(this);
        }
    }
}
