package com.slideshow.io;

import com.slideshow.model.Presentation;
import java.nio.file.Path;

/**
 * Strategy interface for persisting and restoring {@link Presentation} documents.
 */
public interface PresentationStorage {
    void save(Presentation presentation, Path targetPath) throws StorageException;

    Presentation load(Path sourcePath) throws StorageException;
}
