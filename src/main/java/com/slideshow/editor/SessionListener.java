package com.slideshow.editor;

import com.slideshow.model.Presentation;
import java.nio.file.Path;

/**
 * Observer notified when the active {@link Presentation} or backing file path of a {@link DocumentSession} changes.
 */
public interface SessionListener {

    default void onPresentationReplaced(
            DocumentSession session,
            Presentation oldPresentation,
            Presentation newPresentation) {
        onSessionChanged(session);
    }

    default void onFilePathChanged(DocumentSession session, Path oldPath, Path newPath) {
        onSessionChanged(session);
    }

    default void onSessionChanged(DocumentSession session) {
    }
}
