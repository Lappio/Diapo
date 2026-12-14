package com.slideshow.command;

import java.util.List;

/** One history entry; reverse order preserves the original stacking of deleted items. */
public final class GroupCommand implements Command {
    private final List<Command> commands;

    public GroupCommand(List<? extends Command> commands) {
        if (commands.isEmpty()) {
            throw new IllegalArgumentException("Empty command group");
        }
        this.commands = List.copyOf(commands);
    }

    @Override
    public void execute() {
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
        commands.reversed().forEach(Command::undo);
    }

    @Override
    public String getDescription() {
        return commands.getFirst().getDescription();
    }
}
