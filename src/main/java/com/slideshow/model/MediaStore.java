package com.slideshow.model;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * Content-addressed image repository with SHA-256 deduplication, decoded-pixel guard,
 * and in-memory {@link BufferedImage} caching.
 *
 * <p>Deleted {@link ImageElement}s do not evict assets from this store so undo can restore them
 * immediately. Call {@link #collectReferencedMediaIds(Presentation)} or
 * {@link #collectReferencedMedia(Presentation)} during persistence to export only active assets.
 */
public final class MediaStore implements AutoCloseable {
    public static final int MAX_DIMENSION_PIXELS = 4096;
    public static final long MAX_DECODED_PIXELS = (long) MAX_DIMENSION_PIXELS * MAX_DIMENSION_PIXELS;
    private static final int HASH_PREFIX_HEX_CHARS = 16;

    public record MediaEntry(String mediaId, int width, int height, int byteSize) {
    }

    private record MediaAsset(String mediaId, byte[] rawBytes, BufferedImage image, int width, int height) {
    }

    private record DecodedImage(BufferedImage image, int width, int height, String extension) {
    }

    private final Map<String, MediaAsset> assets = new ConcurrentHashMap<>();

    public MediaStore() {
    }

    private MediaStore(Map<String, MediaAsset> copiedAssets) {
        this.assets.putAll(copiedAssets);
    }

    /**
     * Imports an image file from disk, deduplicating by SHA-256 content hash.
     */
    public MediaEntry addImage(Path filePath) throws IOException {
        Objects.requireNonNull(filePath, "filePath must not be null");
        byte[] rawBytes = Files.readAllBytes(filePath);
        Path fileName = filePath.getFileName();
        return addImage(rawBytes, fileName == null ? null : fileName.toString());
    }

    /**
     * Imports image bytes, deduplicating by SHA-256 content hash.
     */
    public MediaEntry addImage(byte[] rawBytes) throws IOException {
        return addImage(rawBytes, null);
    }

    /**
     * Imports image bytes with an optional filename hint, validating decoded pixel bounds before full decode.
     *
     * @throws IllegalArgumentException if {@code rawBytes} is null/empty or exceeds {@link #MAX_DECODED_PIXELS}
     * @throws IOException              if the bytes cannot be decoded as a supported image
     */
    public MediaEntry addImage(byte[] rawBytes, String fileNameHint) throws IOException {
        if (rawBytes == null || rawBytes.length == 0) {
            throw new IllegalArgumentException("Image bytes must not be null or empty");
        }
        DecodedImage decoded = decodeAndValidate(rawBytes, fileNameHint);
        String mediaId = computeMediaId(rawBytes, decoded.extension());
        byte[] storedCopy = rawBytes.clone();
        MediaAsset asset = assets.computeIfAbsent(
                mediaId,
                id -> new MediaAsset(id, storedCopy, decoded.image(), decoded.width(), decoded.height()));
        return toEntry(asset);
    }

    /**
     * Loads a pre-existing media entry (for example from an {@code .ssp} archive) under its original {@code mediaId}.
     *
     * @throws IllegalArgumentException if {@code mediaId} is unsafe, {@code rawBytes} is empty, or pixels exceed limit
     * @throws IOException              if the bytes cannot be decoded as a supported image
     */
    public MediaEntry putLoadedMedia(String mediaId, byte[] rawBytes) throws IOException {
        validateSafeMediaId(mediaId);
        if (rawBytes == null || rawBytes.length == 0) {
            throw new IllegalArgumentException("Image bytes must not be null or empty");
        }
        DecodedImage decoded = decodeAndValidate(rawBytes, mediaId);
        byte[] storedCopy = rawBytes.clone();
        MediaAsset asset = new MediaAsset(mediaId, storedCopy, decoded.image(), decoded.width(), decoded.height());
        assets.put(mediaId, asset);
        return toEntry(asset);
    }

    /** Share a clipboard asset without re-decoding or overwriting an unrelated imported ID. */
    public String transferTo(String id, MediaStore destination) {
        MediaAsset asset = assets.get(id);
        if (asset == null) {
            return id;
        }
        String candidate = id;
        for (int suffix = 1; ; suffix++) {
            MediaAsset existing = destination.assets.putIfAbsent(candidate,
                    candidate.equals(id) ? asset : new MediaAsset(candidate, asset.rawBytes(), asset.image(),
                            asset.width(), asset.height()));
            if (existing == null || existing == asset
                    || java.util.Arrays.equals(existing.rawBytes(), asset.rawBytes())) {
                return candidate;
            }
            candidate = suffix + "-" + id;
        }
    }

    public BufferedImage getImage(String mediaId) {
        if (mediaId == null) {
            return null;
        }
        MediaAsset asset = assets.get(mediaId);
        return asset == null ? null : asset.image();
    }

    public byte[] getRawBytes(String mediaId) {
        if (mediaId == null) {
            return null;
        }
        MediaAsset asset = assets.get(mediaId);
        return asset == null ? null : asset.rawBytes().clone();
    }

    public Optional<MediaEntry> getEntry(String mediaId) {
        if (mediaId == null) {
            return Optional.empty();
        }
        MediaAsset asset = assets.get(mediaId);
        return asset == null ? Optional.empty() : Optional.of(toEntry(asset));
    }

    public boolean contains(String mediaId) {
        return mediaId != null && assets.containsKey(mediaId);
    }

    public int size() {
        return assets.size();
    }

    public Set<String> getAllMediaIds() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(assets.keySet()));
    }

    /**
     * Returns all {@code mediaId}s currently referenced by {@link ImageElement}s in {@code presentation}.
     */
    public static Set<String> collectReferencedMediaIds(Presentation presentation) {
        Objects.requireNonNull(presentation, "presentation must not be null");
        Set<String> referenced = new LinkedHashSet<>();
        for (Slide slide : presentation.getSlides()) {
            for (SlideElement element : slide.getElements()) {
                if (element instanceof ImageElement imageElement) {
                    referenced.add(imageElement.getMediaId());
                }
            }
        }
        return Collections.unmodifiableSet(referenced);
    }

    /**
     * Collects raw bytes only for media assets that are both referenced by {@code presentation}
     * and present in this store. Orphan assets retained for undo are omitted.
     */
    public Map<String, byte[]> collectReferencedMedia(Presentation presentation) {
        Set<String> referencedIds = collectReferencedMediaIds(presentation);
        Map<String, byte[]> result = new LinkedHashMap<>();
        for (String mediaId : referencedIds) {
            MediaAsset asset = assets.get(mediaId);
            if (asset != null) {
                result.put(mediaId, asset.rawBytes().clone());
            }
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * Creates an isolated snapshot sharing immutable asset entries for safe background saving.
     */
    public MediaStore snapshotCopy() {
        return new MediaStore(assets);
    }

    public void clear() {
        assets.clear();
    }

    @Override
    public void close() {
        clear();
    }

    private static MediaEntry toEntry(MediaAsset asset) {
        return new MediaEntry(asset.mediaId(), asset.width(), asset.height(), asset.rawBytes().length);
    }

    private static DecodedImage decodeAndValidate(byte[] rawBytes, String fileNameHint) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(rawBytes))) {
            if (input == null) {
                throw new IOException("Unable to open image stream");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("Unsupported or corrupted image format");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0) {
                    throw new IOException("Invalid image dimensions: " + width + "x" + height);
                }
                long totalPixels = (long) width * (long) height;
                if (totalPixels > MAX_DECODED_PIXELS) {
                    throw new IllegalArgumentException(
                            "Image dimensions " + width + "x" + height + " (" + totalPixels
                                    + " pixels) exceed maximum allowed " + MAX_DECODED_PIXELS + " pixels");
                }
                String extension = normalizeExtension(reader.getFormatName(), fileNameHint);
                BufferedImage image = reader.read(0);
                if (image == null) {
                    throw new IOException("Image decoder returned null");
                }
                long decodedPixels = (long) image.getWidth() * (long) image.getHeight();
                if (decodedPixels > MAX_DECODED_PIXELS) {
                    throw new IllegalArgumentException(
                            "Decoded image pixels (" + decodedPixels + ") exceed maximum allowed "
                                    + MAX_DECODED_PIXELS);
                }
                return new DecodedImage(image, image.getWidth(), image.getHeight(), extension);
            } finally {
                reader.dispose();
            }
        }
    }

    private static String computeMediaId(byte[] rawBytes, String extension) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawBytes);
            String hex = HexFormat.of().formatHex(hash);
            return hex.substring(0, HASH_PREFIX_HEX_CHARS) + "." + extension;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    private static String normalizeExtension(String formatName, String fileNameHint) {
        String candidate = formatName;
        if (candidate == null || candidate.isBlank()) {
            candidate = extractExtension(fileNameHint);
        }
        if (candidate == null || candidate.isBlank()) {
            return "png";
        }
        String lower = candidate.trim().toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "jpeg", "jpg" -> "jpg";
            case "png" -> "png";
            case "gif" -> "gif";
            case "bmp", "wbmp" -> "bmp";
            default -> lower.replaceAll("[^a-z0-9]", "").isEmpty() ? "png" : lower.replaceAll("[^a-z0-9]", "");
        };
    }

    private static String extractExtension(String fileNameHint) {
        if (fileNameHint == null) {
            return null;
        }
        int dot = fileNameHint.lastIndexOf('.');
        if (dot < 0 || dot == fileNameHint.length() - 1) {
            return null;
        }
        return fileNameHint.substring(dot + 1);
    }

    private static void validateSafeMediaId(String mediaId) {
        if (mediaId == null || mediaId.isBlank()) {
            throw new IllegalArgumentException("mediaId must not be null or blank");
        }
        if (mediaId.contains("/") || mediaId.contains("\\") || mediaId.contains("..") || mediaId.contains(":")) {
            throw new IllegalArgumentException("Unsafe mediaId: " + mediaId);
        }
    }
}
