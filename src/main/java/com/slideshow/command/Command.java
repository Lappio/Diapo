package com.slideshow.command;

/**
 * Reversible document editing action managed by {@link CommandManager}.
 */
public interface Command {
    void execute();

    void undo();

    String getDescription();
}
