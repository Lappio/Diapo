package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slideshow.io.SspZipXmlStorage;
import com.slideshow.io.StorageException;
import com.slideshow.model.Presentation;
import com.slideshow.render.RenderContext;
import com.slideshow.render.SlideRenderer;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SspSecurityTest {
    private static final String MINIMAL_VALID_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <presentation version="1.0" title="Valid" slideWidth="960.0" slideHeight="540.0">
              <slides>
                <slide id="s1" background="#FFFFFFFF"/>
              </slides>
            </presentation>
            """;

    private final SspZipXmlStorage storage = new SspZipXmlStorage();

    @TempDir
    Path tempDir;

    @Test
    void rejectsCorruptAndNonZipFiles() throws IOException {
        Path garbage = tempDir.resolve("garbage.ssp");
        Files.writeString(garbage, "this is definitely not a zip file!", StandardCharsets.UTF_8);
        assertThrows(StorageException.class, () -> storage.load(garbage));

        Path truncatedZip = tempDir.resolve("truncated.ssp");
        Files.write(truncatedZip, new byte[] { 0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00 });
        assertThrows(StorageException.class, () -> storage.load(truncatedZip));
    }

    @Test
    void rejectsXxeAndDoctypePayloads() throws IOException {
        String xxeXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE presentation [
                  <!ENTITY xxe SYSTEM "file:///etc/passwd">
                ]>
                <presentation version="1.0" title="&xxe;" slideWidth="960.0" slideHeight="540.0">
                  <slides>
                    <slide id="s1" background="#FFFFFFFF"/>
                  </slides>
                </presentation>
                """;
        Path xxeArchive = writeRawZip("xxe.ssp", Map.of("presentation.xml", xxeXml.getBytes(StandardCharsets.UTF_8)));
        assertThrows(StorageException.class, () -> storage.load(xxeArchive));
    }

    @Test
    void rejectsZipPathTraversalAndDisallowedEntries() throws IOException {
        String[] maliciousEntryNames = {
            "../evil.txt",
            "media/../evil.png",
            "/etc/passwd",
            "C:\\Windows\\evil.dll",
            "media/sub/nested.png",
            "unexpected.txt"
        };

        for (int i = 0; i < maliciousEntryNames.length; i++) {
            Map<String, byte[]> entries = new LinkedHashMap<>();
            entries.put("presentation.xml", MINIMAL_VALID_XML.getBytes(StandardCharsets.UTF_8));
            entries.put(maliciousEntryNames[i], "boom".getBytes(StandardCharsets.UTF_8));
            Path archive = writeRawZip("traversal_" + i + ".ssp", entries);
            assertThrows(
                    StorageException.class,
                    () -> storage.load(archive),
                    "Expected path traversal / disallowed entry to be rejected: " + maliciousEntryNames[i]);
        }
    }

    @Test
    void rejectsOversizedSingleEntryAndExcessiveEntryCountZipBombs() throws IOException {
        // 1. Single entry > 20 MB uncompressed (compresses to ~25 KB of zeros on disk).
        Path singleBomb = tempDir.resolve("single_entry_bomb.ssp");
        try (OutputStream fos = Files.newOutputStream(singleBomb);
             ZipOutputStream zos = new ZipOutputStream(fos, StandardCharsets.UTF_8)) {
            zos.setLevel(Deflater.BEST_COMPRESSION);
            zos.putNextEntry(new ZipEntry("presentation.xml"));
            zos.write(MINIMAL_VALID_XML.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("media/bomb.png"));
            byte[] zeros = new byte[64 * 1024];
            long targetBytes = SspZipXmlStorage.MAX_ENTRY_UNCOMPRESSED_BYTES + 128 * 1024;
            long written = 0;
            while (written < targetBytes) {
                zos.write(zeros);
                written += zeros.length;
            }
            zos.closeEntry();
        }
        assertThrows(StorageException.class, () -> storage.load(singleBomb));

        // 2. Total uncompressed > 100 MB across 6 entries of 18 MB each (all < 20 MB individually).
        Path totalBomb = tempDir.resolve("total_size_bomb.ssp");
        try (OutputStream fos = Files.newOutputStream(totalBomb);
             ZipOutputStream zos = new ZipOutputStream(fos, StandardCharsets.UTF_8)) {
            zos.setLevel(Deflater.BEST_COMPRESSION);
            zos.putNextEntry(new ZipEntry("presentation.xml"));
            zos.write(MINIMAL_VALID_XML.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            byte[] zeros = new byte[64 * 1024];
            long eachEntryBytes = 18L * 1024L * 1024L;
            for (int idx = 0; idx < 6; idx++) {
                zos.putNextEntry(new ZipEntry("media/part" + idx + ".bin"));
                long written = 0;
                while (written < eachEntryBytes) {
                    zos.write(zeros);
                    written += zeros.length;
                }
                zos.closeEntry();
            }
        }
        assertThrows(StorageException.class, () -> storage.load(totalBomb));

        // 3. Entry count > MAX_ZIP_ENTRIES (500).
        Path manyEntries = tempDir.resolve("many_entries.ssp");
        try (OutputStream fos = Files.newOutputStream(manyEntries);
             ZipOutputStream zos = new ZipOutputStream(fos, StandardCharsets.UTF_8)) {
            zos.putNextEntry(new ZipEntry("presentation.xml"));
            zos.write(MINIMAL_VALID_XML.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            for (int idx = 0; idx < SspZipXmlStorage.MAX_ZIP_ENTRIES + 5; idx++) {
                zos.putNextEntry(new ZipEntry("media/item_" + idx + ".png"));
                zos.write(new byte[] { 1 });
                zos.closeEntry();
            }
        }
        assertThrows(StorageException.class, () -> storage.load(manyEntries));
    }

    @Test
    void rejectsIncompatibleVersionAndInvalidGeometryAttributes() throws IOException {
        String incompatibleVersion = """
                <?xml version="1.0" encoding="UTF-8"?>
                <presentation version="2.0" title="Future" slideWidth="960.0" slideHeight="540.0">
                  <slides><slide id="s1" background="#FFFFFFFF"/></slides>
                </presentation>
                """;
        Path badVer = writeRawZip("bad_version.ssp", Map.of("presentation.xml", incompatibleVersion.getBytes(StandardCharsets.UTF_8)));
        assertThrows(StorageException.class, () -> storage.load(badVer));

        String nanCoords = """
                <?xml version="1.0" encoding="UTF-8"?>
                <presentation version="1.0" title="NaN" slideWidth="960.0" slideHeight="540.0">
                  <slides>
                    <slide id="s1" background="#FFFFFFFF">
                      <shape id="e1" type="RECTANGLE" x="NaN" y="10" width="100" height="50"
                             fillColor="#FF0000FF" fillEnabled="true"
                             strokeColor="#FF000000" strokeEnabled="true"
                             strokeWidth="2.0" strokeStyle="SOLID"/>
                    </slide>
                  </slides>
                </presentation>
                """;
        Path nanArchive = writeRawZip("nan_coords.ssp", Map.of("presentation.xml", nanCoords.getBytes(StandardCharsets.UTF_8)));
        assertThrows(StorageException.class, () -> storage.load(nanArchive));

        String negativeWidth = """
                <?xml version="1.0" encoding="UTF-8"?>
                <presentation version="1.0" title="Neg" slideWidth="960.0" slideHeight="540.0">
                  <slides>
                    <slide id="s1" background="#FFFFFFFF">
                      <shape id="e1" type="RECTANGLE" x="10" y="10" width="-50" height="50"
                             fillColor="#FF0000FF" fillEnabled="true"
                             strokeColor="#FF000000" strokeEnabled="true"
                             strokeWidth="2.0" strokeStyle="SOLID"/>
                    </slide>
                  </slides>
                </presentation>
                """;
        Path negArchive = writeRawZip("neg_width.ssp", Map.of("presentation.xml", negativeWidth.getBytes(StandardCharsets.UTF_8)));
        assertThrows(StorageException.class, () -> storage.load(negArchive));

        String badEnum = """
                <?xml version="1.0" encoding="UTF-8"?>
                <presentation version="1.0" title="BadEnum" slideWidth="960.0" slideHeight="540.0">
                  <slides>
                    <slide id="s1" background="#FFFFFFFF">
                      <shape id="e1" type="HEXAGON" x="10" y="10" width="50" height="50"
                             fillColor="#FF0000FF" fillEnabled="true"
                             strokeColor="#FF000000" strokeEnabled="true"
                             strokeWidth="2.0" strokeStyle="SOLID"/>
                    </slide>
                  </slides>
                </presentation>
                """;
        Path enumArchive = writeRawZip("bad_enum.ssp", Map.of("presentation.xml", badEnum.getBytes(StandardCharsets.UTF_8)));
        assertThrows(StorageException.class, () -> storage.load(enumArchive));
    }

    @Test
    void missingMediaLoadsGracefullyWithWarningAndRendersPlaceholder() throws Exception {
        String missingMediaXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <presentation version="1.0" title="Missing Media" slideWidth="960.0" slideHeight="540.0">
                  <slides>
                    <slide id="s1" background="#FFFFFFFF">
                      <image id="img1" mediaId="deadbeef01234567.png"
                             x="100" y="80" width="260" height="180"
                             naturalWidth="640" naturalHeight="480"/>
                    </slide>
                  </slides>
                </presentation>
                """;
        Path archive = writeRawZip(
                "missing_media.ssp",
                Map.of("presentation.xml", missingMediaXml.getBytes(StandardCharsets.UTF_8)));

        SspZipXmlStorage.LoadResult result = storage.loadWithWarnings(archive);
        assertTrue(result.hasWarnings(), "Expected a warning for missing media asset");
        assertEquals(1, result.warnings().size());
        assertTrue(result.warnings().get(0).contains("deadbeef01234567.png"));

        Presentation loaded = result.presentation();
        assertFalse(loaded.getMediaStore().contains("deadbeef01234567.png"));

        SlideRenderer renderer = new SlideRenderer();
        BufferedImage rendered = assertDoesNotThrow(() -> renderer.renderToImage(
                loaded.getSlide(0),
                RenderContext.forPresentation(loaded, RenderContext.RenderMode.EDIT),
                960,
                540));

        // Placeholder box inside [100..360, 80..260] should draw non-white placeholder pixels.
        int placeholderPixels = 0;
        int whiteRgb = Color.WHITE.getRGB();
        for (int y = 80; y < 260; y++) {
            for (int x = 100; x < 360; x++) {
                if (rendered.getRGB(x, y) != whiteRgb) {
                    placeholderPixels++;
                }
            }
        }
        assertTrue(placeholderPixels > 500, "Missing image should render a visible placeholder box");
    }

    private Path writeRawZip(String fileName, Map<String, byte[]> entries) throws IOException {
        Path path = tempDir.resolve(fileName);
        try (OutputStream fos = Files.newOutputStream(path);
             ZipOutputStream zos = new ZipOutputStream(fos, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
        }
        return path;
    }
}
