package com.slideshow.command;

import com.slideshow.model.Presentation;
import java.util.List;

/** One history entry; reverse order preserves the original stacking of deleted items. */
public final class GroupCommand implements Command {
    private final Presentation presentation;
    private final List<Command> commands;

    public GroupCommand(List<? extends Command> commands) {
        this(null, commands);
    }

    public GroupCommand(Presentation presentation, List<? extends Command> commands) {
        if (commands.isEmpty()) {
            throw new IllegalArgumentException("Empty command group");
        }
        this.presentation = presentation;
        this.commands = List.copyOf(commands);
    }

    @Override
    public void execute() {
        runGroup(this::executeOrRollback);
    }

    private void executeOrRollback() {
        int applied = 0;
        try {
            for (Command command : commands) {
                command.execute();
                applied++;
            }
        } catch (RuntimeException failure) {
            while (applied > 0) {
                commands.get(--applied).undo();
            }
            throw failure;
        }
    }

    @Override
    public void undo() {
        runGroup(() -> commands.reversed().forEach(Command::undo));
    }

    private void runGroup(Runnable edit) {
        if (presentation == null || commands.size() == 1) {
            edit.run();
        } else {
            presentation.batchElementChanges(edit);
        }
    }

    @Override
    public String getDescription() {
        return commands.getFirst().getDescription();
    }
}
