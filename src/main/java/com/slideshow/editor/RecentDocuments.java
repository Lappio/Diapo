package com.slideshow.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/** Local path history. Only metadata is retained; removing an entry never deletes the deck. */
public final class RecentDocuments {
    public record Entry(Path path, Instant opened, boolean favorite) {
    }

    private static final int LIMIT = 24;
    private final Path file;
    private final List<Entry> entries = new ArrayList<>();

    public RecentDocuments(Path file) {
        this.file = file;
    }

    public void load() throws IOException {
        if (!Files.exists(file)) {
            return;
        }
        Properties data = new Properties();
        try (var input = Files.newInputStream(file)) {
            data.load(input);
        } catch (IllegalArgumentException ex) {
            throw new IOException("历史记录格式错误", ex);
        }
        entries.clear();
        for (int i = 0; data.containsKey("path." + i); i++) {
            try {
                Path path = Path.of(data.getProperty("path." + i));
                Instant time = Instant.ofEpochMilli(Long.parseLong(data.getProperty("time." + i)));
                if (path.isAbsolute() && path.getFileName() != null) {
                    entries.add(new Entry(path, time, Boolean.parseBoolean(data.getProperty("star." + i))));
                }
            } catch (InvalidPathException | NumberFormatException ignored) {
                // One damaged row must not hide the rest of the history.
            }
        }
    }

    public List<Entry> find(String query, boolean favoritesOnly) {
        String key = query.strip().toLowerCase(Locale.ROOT);
        return entries.stream().filter(e -> !favoritesOnly || e.favorite())
                .filter(e -> e.path().toString().toLowerCase(Locale.ROOT).contains(key)).toList();
    }

    public void record(Path path) throws IOException {
        Path normalized = path.toAbsolutePath().normalize();
        boolean favorite = entries.stream().anyMatch(e -> e.path().equals(normalized) && e.favorite());
        entries.removeIf(e -> e.path().equals(normalized));
        entries.addFirst(new Entry(normalized, Instant.now(), favorite));
        save();
    }

    public void toggleFavorite(Entry entry) throws IOException {
        int i = entries.indexOf(entry);
        if (i >= 0) {
            entries.set(i, new Entry(entry.path(), entry.opened(), !entry.favorite()));
            save();
        }
    }

    public void remove(Entry entry) throws IOException {
        entries.remove(entry);
        save();
    }

    private void save() throws IOException {
        int unstarred = 0;
        for (var it = entries.iterator(); it.hasNext();) {
            if (!it.next().favorite() && ++unstarred > LIMIT) {
                it.remove();
            }
        }
        Properties data = new Properties();
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            data.setProperty("path." + i, e.path().toString());
            data.setProperty("time." + i, Long.toString(e.opened().toEpochMilli()));
            data.setProperty("star." + i, Boolean.toString(e.favorite()));
        }
        Path parent = Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp = Files.createTempFile(parent, "recent-", ".tmp");
        try {
            try (var output = Files.newOutputStream(tmp)) {
                data.store(output, "SlideShow");
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
