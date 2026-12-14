package com.slideshow.io;

/**
 * Checked exception indicating a failure while saving or loading a presentation archive.
 */
public class StorageException extends Exception {
    public StorageException(String message) {
        super(message);
    }

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
