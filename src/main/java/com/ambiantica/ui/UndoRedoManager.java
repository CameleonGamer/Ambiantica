package com.ambiantica.ui;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Unlimited undo/redo history manager using the Command pattern.
 */
public class UndoRedoManager {

    public interface Command {
        void execute();
        void undo();
        String getName();
    }

    private final Deque<Command> undoStack = new ArrayDeque<>();
    private final Deque<Command> redoStack = new ArrayDeque<>();
    private static final int MAX_HISTORY = 100;

    public void execute(Command command) {
        command.execute();
        record(command);
    }

    /**
     * Records an already-performed action (such as finishing a live drag) onto the undo stack.
     */
    public void record(Command command) {
        undoStack.push(command);
        redoStack.clear();
        if (undoStack.size() > MAX_HISTORY) {
            ((ArrayDeque<Command>) undoStack).removeLast();
        }
    }

    public String undoWithLabel() {
        if (canUndo()) {
            Command cmd = undoStack.pop();
            cmd.undo();
            redoStack.push(cmd);
            return cmd.getName();
        }
        return null;
    }

    public String redoWithLabel() {
        if (canRedo()) {
            Command cmd = redoStack.pop();
            cmd.execute();
            undoStack.push(cmd);
            return cmd.getName();
        }
        return null;
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public void undo() {
        if (canUndo()) {
            Command cmd = undoStack.pop();
            cmd.undo();
            redoStack.push(cmd);
        }
    }

    public void redo() {
        if (canRedo()) {
            Command cmd = redoStack.pop();
            cmd.execute();
            undoStack.push(cmd);
        }
    }

    public void clear() {
        undoStack.clear();
        redoStack.clear();
    }
}
