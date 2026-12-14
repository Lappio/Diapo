package com.slideshow.command;

/**
 * Observer notified whenever the undo/redo stack or saved state of {@link CommandManager} changes.
 */
public interface HistoryListener {
    void onHistoryChanged(CommandManager manager);
}
