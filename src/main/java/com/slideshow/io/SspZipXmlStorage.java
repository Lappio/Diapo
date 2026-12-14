package com.slideshow.io;

import com.slideshow.model.ImageElement;
import com.slideshow.model.LineElement;
import com.slideshow.model.MediaStore;
import com.slideshow.model.Presentation;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.ShapeType;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import com.slideshow.model.StrokeStyle;
import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import java.awt.Color;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * Secure ZIP+XML persistence implementation for {@code .ssp} presentation archives.
 *
 * <p>Archive layout:
 * <ul>
 *   <li>{@code presentation.xml} (UTF-8)</li>
 *   <li>{@code media/<mediaId>} (only media assets currently referenced by the presentation)</li>
 * </ul>
 *
 * <p>Saves atomically via a same-directory temporary file and loads completely in-memory with
 * XXE protection, ZIP entry whitelist / path-traversal checks, decompression size limits,
 * schema/version validation, and graceful missing-media warning collection.
 */
public class SspZipXmlStorage implements PresentationStorage {
    public static final String FORMAT_VERSION = "1.0";
    public static final int SUPPORTED_MAJOR_VERSION = 1;
    public static final String PRESENTATION_XML_ENTRY = "presentation.xml";
    public static final String MEDIA_DIR_PREFIX = "media/";

    public static final int MAX_ZIP_ENTRIES = 500;
    public static final long MAX_ENTRY_UNCOMPRESSED_BYTES = 20L * 1024L * 1024L;
    public static final long MAX_TOTAL_UNCOMPRESSED_BYTES = 100L * 1024L * 1024L;

    private static final int IO_BUFFER_SIZE = 8192;

    /**
     * Result of loading an {@code .ssp} archive together with any non-fatal warnings
     * (such as missing referenced media assets).
     */
    public record LoadResult(Presentation presentation, List<String> warnings) {
        public LoadResult {
            Objects.requireNonNull(presentation, "presentation must not be null");
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }

        public boolean hasWarnings() {
            return !warnings.isEmpty();
        }
    }

    @Override
    public void save(Presentation presentation, Path targetPath) throws StorageException {
        Objects.requireNonNull(presentation, "presentation must not be null");
        Objects.requireNonNull(targetPath, "targetPath must not be null");

        Path normalizedTarget = targetPath.toAbsolutePath().normalize();
        Path parentDir = normalizedTarget.getParent();
        if (parentDir == null) {
            throw new StorageException("Target path has no parent directory: " + targetPath);
        }

        Path tempFile = null;
        try {
            Files.createDirectories(parentDir);
            String baseName = normalizedTarget.getFileName() == null
                    ? "presentation"
                    : normalizedTarget.getFileName().toString();
            tempFile = Files.createTempFile(parentDir, "." + sanitizeTempPrefix(baseName) + ".", ".tmp");

            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(tempFile))) {
                writeArchive(presentation, out);
                out.flush();
            }

            moveAtomically(tempFile, normalizedTarget);
            tempFile = null;
        } catch (StorageException e) {
            cleanupTempFile(tempFile, e);
            throw e;
        } catch (IOException | RuntimeException e) {
            cleanupTempFile(tempFile, e);
            throw new StorageException("Failed to save presentation to " + targetPath + ": " + e.getMessage(), e);
        }
    }

    @Override
    public Presentation load(Path sourcePath) throws StorageException {
        return loadWithWarnings(sourcePath).presentation();
    }

    /**
     * Loads an {@code .ssp} archive in-memory and returns both the {@link Presentation}
     * and any non-fatal warnings (for example missing media entries).
     */
    public LoadResult loadWithWarnings(Path sourcePath) throws StorageException {
        Objects.requireNonNull(sourcePath, "sourcePath must not be null");
        if (!Files.exists(sourcePath)) {
            throw new StorageException("Presentation file does not exist: " + sourcePath);
        }
        if (Files.isDirectory(sourcePath)) {
            throw new StorageException("Presentation path is a directory: " + sourcePath);
        }

        byte[] presentationXmlBytes = null;
        Map<String, byte[]> mediaEntries = new LinkedHashMap<>();

        try (InputStream rawIn = Files.newInputStream(sourcePath);
             BufferedInputStream bufferedIn = new BufferedInputStream(rawIn, IO_BUFFER_SIZE)) {
            verifyZipMagicHeader(bufferedIn);

            try (ZipInputStream zis = new ZipInputStream(bufferedIn, StandardCharsets.UTF_8)) {
                int entryCount = 0;
                long totalUncompressed = 0L;
                ZipEntry entry;

                while ((entry = zis.getNextEntry()) != null) {
                    entryCount++;
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        throw new StorageException(
                                "ZIP archive exceeds maximum allowed entries (" + MAX_ZIP_ENTRIES + ")");
                    }

                    String name = validateAndClassifyEntryName(entry);
                    if (entry.isDirectory()) {
                        zis.closeEntry();
                        continue;
                    }

                    long declaredSize = entry.getSize();
                    if (declaredSize > MAX_ENTRY_UNCOMPRESSED_BYTES) {
                        throw new StorageException(
                                "ZIP entry '" + name + "' exceeds maximum allowed size of "
                                        + MAX_ENTRY_UNCOMPRESSED_BYTES + " bytes");
                    }

                    byte[] data = readBoundedEntry(zis, name, totalUncompressed);
                    totalUncompressed += data.length;

                    if (PRESENTATION_XML_ENTRY.equals(name)) {
                        if (presentationXmlBytes != null) {
                            throw new StorageException("Duplicate presentation.xml entry in archive");
                        }
                        presentationXmlBytes = data;
                    } else {
                        String mediaId = name.substring(MEDIA_DIR_PREFIX.length());
                        if (mediaEntries.containsKey(mediaId)) {
                            throw new StorageException("Duplicate media entry in archive: " + name);
                        }
                        mediaEntries.put(mediaId, data);
                    }
                    zis.closeEntry();
                }
            }
        } catch (StorageException e) {
            throw e;
        } catch (IOException | IllegalArgumentException e) {
            throw new StorageException("Failed to read .ssp archive: " + e.getMessage(), e);
        }

        if (presentationXmlBytes == null) {
            throw new StorageException("Archive is missing required entry: " + PRESENTATION_XML_ENTRY);
        }

        return parsePresentationXml(presentationXmlBytes, mediaEntries);
    }

    /**
     * Writes the complete ZIP archive contents to {@code outputStream}.
     * Exposed as {@code protected} to allow deterministic failure-injection testing of atomic saves.
     */
    protected void writeArchive(Presentation presentation, OutputStream outputStream)
            throws IOException, StorageException {
        byte[] xmlBytes = serializePresentationXml(presentation);
        MediaStore store = presentation.getMediaStore();
        Set<String> ids = MediaStore.collectReferencedMediaIds(presentation);
        long total = xmlBytes.length;
        int entries = 1; // presentation.xml also counts toward both limits
        if (total > MAX_ENTRY_UNCOMPRESSED_BYTES) {
            throw new StorageException("文稿 XML 超过 " + (MAX_ENTRY_UNCOMPRESSED_BYTES >> 20) + " MiB，请减少页面内容。");
        }
        for (String id : ids) {
            var entry = store.getEntry(id);
            if (entry.isEmpty()) {
                continue; // Preserve existing missing-media placeholders.
            }
            if (++entries > MAX_ZIP_ENTRIES) {
                throw new StorageException("图片数量超过 " + (MAX_ZIP_ENTRIES - 1) + " 张，请拆分文稿。");
            }
            int size = entry.get().byteSize();
            if (size > MAX_ENTRY_UNCOMPRESSED_BYTES) {
                throw new StorageException("单张图片超过 " + (MAX_ENTRY_UNCOMPRESSED_BYTES >> 20) + " MiB：" + id);
            }
            total += size;
            if (total > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                throw new StorageException("文稿与图片合计超过 " + (MAX_TOTAL_UNCOMPRESSED_BYTES >> 20)
                        + " MiB，请压缩图片或拆分文稿。");
            }
        }

        try (ZipOutputStream zos = new ZipOutputStream(outputStream, StandardCharsets.UTF_8)) {
            ZipEntry xmlEntry = new ZipEntry(PRESENTATION_XML_ENTRY);
            zos.putNextEntry(xmlEntry);
            zos.write(xmlBytes);
            zos.closeEntry();

            for (String mediaId : ids) {
                byte[] bytes = store.getRawBytes(mediaId);
                if (bytes == null) {
                    continue;
                }
                validateSafeMediaId(mediaId);
                ZipEntry zipEntry = new ZipEntry(MEDIA_DIR_PREFIX + mediaId);
                zos.putNextEntry(zipEntry);
                zos.write(bytes);
                zos.closeEntry();
            }
            zos.finish();
        }
    }

    private byte[] serializePresentationXml(Presentation presentation) throws StorageException {
        try {
            DocumentBuilderFactory factory = createSecureDocumentBuilderFactory();
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.newDocument();

            Element root = doc.createElement("presentation");
            root.setAttribute("version", FORMAT_VERSION);
            root.setAttribute("title", presentation.getTitle());
            root.setAttribute("slideWidth", Double.toString(presentation.getSlideWidth()));
            root.setAttribute("slideHeight", Double.toString(presentation.getSlideHeight()));
            doc.appendChild(root);

            Element slidesEl = doc.createElement("slides");
            root.appendChild(slidesEl);

            for (Slide slide : presentation.getSlides()) {
                Element slideEl = doc.createElement("slide");
                slideEl.setAttribute("id", slide.getId());
                slideEl.setAttribute("background", formatColor(slide.getBackgroundColor()));
                slidesEl.appendChild(slideEl);

                for (SlideElement element : slide.getElements()) {
                    slideEl.appendChild(serializeElement(doc, element));
                }
            }

            TransformerFactory transformerFactory = TransformerFactory.newInstance();
            transformerFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            try {
                transformerFactory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                transformerFactory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
            } catch (IllegalArgumentException ignored) {
                // Some JAXP implementations reject optional attributes when secure processing is enabled.
            }

            Transformer transformer = transformerFactory.newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, StandardCharsets.UTF_8.name());
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            transformer.transform(new DOMSource(doc), new StreamResult(baos));
            return baos.toByteArray();
        } catch (ParserConfigurationException | TransformerException e) {
            throw new StorageException("Failed to serialize presentation XML: " + e.getMessage(), e);
        }
    }

    private static Element serializeElement(Document doc, SlideElement element) throws StorageException {
        if (element instanceof TextElement text) {
            Element el = doc.createElement("text");
            el.setAttribute("id", text.getId());
            el.setAttribute("x", Double.toString(text.getX()));
            el.setAttribute("y", Double.toString(text.getY()));
            el.setAttribute("width", Double.toString(text.getWidth()));
            el.setAttribute("height", Double.toString(text.getHeight()));

            TextStyle style = text.getTextStyle();
            el.setAttribute("fontFamily", style.getFontFamily());
            el.setAttribute("fontSize", Double.toString(style.getFontSize()));
            el.setAttribute("color", formatColor(style.getColor()));
            el.setAttribute("bold", Boolean.toString(style.isBold()));
            el.setAttribute("italic", Boolean.toString(style.isItalic()));
            el.setAttribute("underline", Boolean.toString(style.isUnderline()));
            el.setAttribute("strikethrough", Boolean.toString(style.isStrikethrough()));
            el.setAttribute("alignment", style.getAlignment().name());
            el.setTextContent(text.getText());
            return el;
        }
        if (element instanceof ShapeElement shape) {
            Element el = doc.createElement("shape");
            el.setAttribute("id", shape.getId());
            el.setAttribute("type", shape.getShapeType().name());
            el.setAttribute("x", Double.toString(shape.getX()));
            el.setAttribute("y", Double.toString(shape.getY()));
            el.setAttribute("width", Double.toString(shape.getWidth()));
            el.setAttribute("height", Double.toString(shape.getHeight()));
            writeShapeStyleAttributes(el, shape.getShapeStyle());
            return el;
        }
        if (element instanceof LineElement line) {
            Element el = doc.createElement("line");
            el.setAttribute("id", line.getId());
            el.setAttribute("x1", Double.toString(line.getX1()));
            el.setAttribute("y1", Double.toString(line.getY1()));
            el.setAttribute("x2", Double.toString(line.getX2()));
            el.setAttribute("y2", Double.toString(line.getY2()));
            writeShapeStyleAttributes(el, line.getShapeStyle());
            return el;
        }
        if (element instanceof ImageElement image) {
            Element el = doc.createElement("image");
            el.setAttribute("id", image.getId());
            el.setAttribute("mediaId", image.getMediaId());
            el.setAttribute("x", Double.toString(image.getX()));
            el.setAttribute("y", Double.toString(image.getY()));
            el.setAttribute("width", Double.toString(image.getWidth()));
            el.setAttribute("height", Double.toString(image.getHeight()));
            el.setAttribute("naturalWidth", Integer.toString(image.getNaturalWidth()));
            el.setAttribute("naturalHeight", Integer.toString(image.getNaturalHeight()));
            return el;
        }
        throw new StorageException("Unsupported SlideElement type: " + element.getClass().getName());
    }

    private static void writeShapeStyleAttributes(Element el, ShapeStyle style) {
        el.setAttribute("fillColor", formatColor(style.getFillColor()));
        el.setAttribute("fillEnabled", Boolean.toString(style.isFillEnabled()));
        el.setAttribute("strokeColor", formatColor(style.getStrokeColor()));
        el.setAttribute("strokeEnabled", Boolean.toString(style.isStrokeEnabled()));
        el.setAttribute("strokeWidth", Double.toString(style.getStrokeWidth()));
        el.setAttribute("strokeStyle", style.getStrokeStyle().name());
    }

    private LoadResult parsePresentationXml(byte[] xmlBytes, Map<String, byte[]> mediaEntries)
            throws StorageException {
        Document doc;
        try {
            DocumentBuilderFactory factory = createSecureDocumentBuilderFactory();
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new StrictXmlErrorHandler());
            doc = builder.parse(new ByteArrayInputStream(xmlBytes));
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new StorageException("Invalid or disallowed presentation XML: " + e.getMessage(), e);
        }

        Element root = doc.getDocumentElement();
        if (root == null || !"presentation".equals(root.getTagName())) {
            throw new StorageException("Expected <presentation> root element");
        }

        validateVersion(requireAttribute(root, "version"));
        String title = root.getAttribute("title");
        double slideWidth = parsePositiveFiniteDouble(requireAttribute(root, "slideWidth"), "slideWidth");
        double slideHeight = parsePositiveFiniteDouble(requireAttribute(root, "slideHeight"), "slideHeight");

        Element slidesContainer = findSingleChildElement(root, "slides");
        if (slidesContainer == null) {
            throw new StorageException("Missing <slides> element in presentation.xml");
        }

        List<Slide> slides = new ArrayList<>();
        Set<String> referencedMediaIds = new LinkedHashSet<>();

        NodeList slideNodes = slidesContainer.getChildNodes();
        for (int i = 0; i < slideNodes.getLength(); i++) {
            Node node = slideNodes.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            Element slideEl = (Element) node;
            if (!"slide".equals(slideEl.getTagName())) {
                throw new StorageException("Unexpected element inside <slides>: <" + slideEl.getTagName() + ">");
            }
            Slide slide = parseSlide(slideEl, referencedMediaIds);
            slides.add(slide);
        }

        if (slides.isEmpty()) {
            throw new StorageException("Presentation must contain at least one <slide>");
        }

        MediaStore mediaStore = new MediaStore();
        List<String> warnings = new ArrayList<>();

        for (Map.Entry<String, byte[]> entry : mediaEntries.entrySet()) {
            String mediaId = entry.getKey();
            try {
                mediaStore.putLoadedMedia(mediaId, entry.getValue());
            } catch (IOException | IllegalArgumentException e) {
                throw new StorageException("Invalid media asset '" + mediaId + "': " + e.getMessage(), e);
            }
        }

        for (String referencedId : referencedMediaIds) {
            if (!mediaStore.contains(referencedId)) {
                warnings.add("Missing media asset referenced by presentation: " + referencedId);
            }
        }

        try {
            Presentation presentation = new Presentation(title, slideWidth, slideHeight, slides, mediaStore);
            return new LoadResult(presentation, Collections.unmodifiableList(warnings));
        } catch (IllegalArgumentException e) {
            mediaStore.close();
            throw new StorageException("Invalid presentation model data: " + e.getMessage(), e);
        }
    }

    private static Slide parseSlide(Element slideEl, Set<String> referencedMediaIds) throws StorageException {
        String id = requireNonBlankAttribute(slideEl, "id");
        Color background = parseColor(requireAttribute(slideEl, "background"), "background");
        Slide slide;
        try {
            slide = new Slide(id, background);
        } catch (IllegalArgumentException e) {
            throw new StorageException("Invalid slide attributes: " + e.getMessage(), e);
        }

        NodeList children = slideEl.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            Element child = (Element) node;
            SlideElement element = parseElement(child, referencedMediaIds);
            slide.addElement(element);
        }
        return slide;
    }

    private static SlideElement parseElement(Element el, Set<String> referencedMediaIds) throws StorageException {
        String tag = el.getTagName();
        try {
            return switch (tag) {
                case "text" -> parseTextElement(el);
                case "shape" -> parseShapeElement(el);
                case "line" -> parseLineElement(el);
                case "image" -> parseImageElement(el, referencedMediaIds);
                default -> throw new StorageException("Unsupported element tag in slide: <" + tag + ">");
            };
        } catch (IllegalArgumentException e) {
            throw new StorageException("Invalid <" + tag + "> element: " + e.getMessage(), e);
        }
    }

    private static TextElement parseTextElement(Element el) throws StorageException {
        String id = requireNonBlankAttribute(el, "id");
        double x = parseFiniteDouble(requireAttribute(el, "x"), "x");
        double y = parseFiniteDouble(requireAttribute(el, "y"), "y");
        double width = parseNonNegativeFiniteDouble(requireAttribute(el, "width"), "width");
        double height = parseNonNegativeFiniteDouble(requireAttribute(el, "height"), "height");

        String fontFamily = el.hasAttribute("fontFamily")
                ? el.getAttribute("fontFamily")
                : TextStyle.DEFAULT_FONT_FAMILY;
        double fontSize = parsePositiveFiniteDouble(requireAttribute(el, "fontSize"), "fontSize");
        Color color = parseColor(requireAttribute(el, "color"), "color");
        boolean bold = parseStrictBoolean(requireAttribute(el, "bold"), "bold");
        boolean italic = parseStrictBoolean(requireAttribute(el, "italic"), "italic");
        boolean underline = parseStrictBoolean(requireAttribute(el, "underline"), "underline");
        boolean strikethrough = parseStrictBoolean(requireAttribute(el, "strikethrough"), "strikethrough");
        TextStyle.TextAlignment alignment = parseEnum(
                TextStyle.TextAlignment.class, requireAttribute(el, "alignment"), "alignment");

        TextStyle style = new TextStyle(
                fontFamily, fontSize, color, bold, italic, underline, strikethrough, alignment);
        String text = el.getTextContent();
        return new TextElement(id, x, y, width, height, text, style);
    }

    private static ShapeElement parseShapeElement(Element el) throws StorageException {
        String id = requireNonBlankAttribute(el, "id");
        ShapeType type = parseEnum(ShapeType.class, requireAttribute(el, "type"), "type");
        double x = parseFiniteDouble(requireAttribute(el, "x"), "x");
        double y = parseFiniteDouble(requireAttribute(el, "y"), "y");
        double width = parseNonNegativeFiniteDouble(requireAttribute(el, "width"), "width");
        double height = parseNonNegativeFiniteDouble(requireAttribute(el, "height"), "height");
        ShapeStyle style = parseShapeStyle(el);
        return new ShapeElement(id, type, x, y, width, height, style);
    }

    private static LineElement parseLineElement(Element el) throws StorageException {
        String id = requireNonBlankAttribute(el, "id");
        double x1 = parseFiniteDouble(requireAttribute(el, "x1"), "x1");
        double y1 = parseFiniteDouble(requireAttribute(el, "y1"), "y1");
        double x2 = parseFiniteDouble(requireAttribute(el, "x2"), "x2");
        double y2 = parseFiniteDouble(requireAttribute(el, "y2"), "y2");
        ShapeStyle style = parseShapeStyle(el);
        return new LineElement(id, x1, y1, x2, y2, style);
    }

    private static ImageElement parseImageElement(Element el, Set<String> referencedMediaIds)
            throws StorageException {
        String id = requireNonBlankAttribute(el, "id");
        String mediaId = requireNonBlankAttribute(el, "mediaId");
        validateSafeMediaId(mediaId);
        double x = parseFiniteDouble(requireAttribute(el, "x"), "x");
        double y = parseFiniteDouble(requireAttribute(el, "y"), "y");
        double width = parseNonNegativeFiniteDouble(requireAttribute(el, "width"), "width");
        double height = parseNonNegativeFiniteDouble(requireAttribute(el, "height"), "height");
        int naturalWidth = parsePositiveInt(requireAttribute(el, "naturalWidth"), "naturalWidth");
        int naturalHeight = parsePositiveInt(requireAttribute(el, "naturalHeight"), "naturalHeight");
        referencedMediaIds.add(mediaId);
        return new ImageElement(id, mediaId, x, y, width, height, naturalWidth, naturalHeight);
    }

    private static ShapeStyle parseShapeStyle(Element el) throws StorageException {
        Color fillColor = parseColor(requireAttribute(el, "fillColor"), "fillColor");
        boolean fillEnabled = parseStrictBoolean(requireAttribute(el, "fillEnabled"), "fillEnabled");
        Color strokeColor = parseColor(requireAttribute(el, "strokeColor"), "strokeColor");
        boolean strokeEnabled = parseStrictBoolean(requireAttribute(el, "strokeEnabled"), "strokeEnabled");
        double strokeWidth = parsePositiveFiniteDouble(requireAttribute(el, "strokeWidth"), "strokeWidth");
        StrokeStyle strokeStyle = parseEnum(
                StrokeStyle.class, requireAttribute(el, "strokeStyle"), "strokeStyle");
        return new ShapeStyle(fillColor, fillEnabled, strokeColor, strokeEnabled, strokeWidth, strokeStyle);
    }

    private static DocumentBuilderFactory createSecureDocumentBuilderFactory() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory;
    }

    private static void verifyZipMagicHeader(BufferedInputStream in) throws IOException, StorageException {
        in.mark(4);
        byte[] header = new byte[4];
        int read = in.readNBytes(header, 0, 4);
        in.reset();
        if (read < 4 || header[0] != 0x50 || header[1] != 0x4B) {
            throw new StorageException("File is not a valid ZIP/.ssp archive");
        }
        boolean validSecondHalf = (header[2] == 0x03 && header[3] == 0x04)
                || (header[2] == 0x05 && header[3] == 0x06)
                || (header[2] == 0x07 && header[3] == 0x08);
        if (!validSecondHalf) {
            throw new StorageException("Corrupted ZIP header in .ssp archive");
        }
    }

    private static String validateAndClassifyEntryName(ZipEntry entry) throws StorageException {
        String name = entry.getName();
        if (name == null || name.isBlank()) {
            throw new StorageException("ZIP archive contains an empty entry name");
        }
        if (name.indexOf('\0') >= 0
                || name.contains("\\")
                || name.contains("..")
                || name.contains(":")
                || name.startsWith("/")) {
            throw new StorageException("Unsafe ZIP entry path rejected: " + name);
        }
        if (entry.isDirectory()) {
            if (MEDIA_DIR_PREFIX.equals(name)) {
                return name;
            }
            throw new StorageException("Disallowed directory entry in ZIP archive: " + name);
        }
        if (PRESENTATION_XML_ENTRY.equals(name)) {
            return name;
        }
        if (name.startsWith(MEDIA_DIR_PREFIX)) {
            String mediaId = name.substring(MEDIA_DIR_PREFIX.length());
            if (mediaId.isEmpty() || mediaId.contains("/")) {
                throw new StorageException("Disallowed nested or empty media path in ZIP archive: " + name);
            }
            validateSafeMediaId(mediaId);
            return name;
        }
        throw new StorageException("Disallowed ZIP entry outside whitelist: " + name);
    }

    private static byte[] readBoundedEntry(ZipInputStream zis, String entryName, long totalBeforeEntry)
            throws IOException, StorageException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buffer = new byte[IO_BUFFER_SIZE];
        long entryBytes = 0L;
        int n;
        while ((n = zis.read(buffer)) != -1) {
            entryBytes += n;
            if (entryBytes > MAX_ENTRY_UNCOMPRESSED_BYTES) {
                throw new StorageException(
                        "ZIP entry '" + entryName + "' exceeds uncompressed limit of "
                                + MAX_ENTRY_UNCOMPRESSED_BYTES + " bytes");
            }
            if (totalBeforeEntry + entryBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                throw new StorageException(
                        "ZIP archive exceeds total uncompressed limit of "
                                + MAX_TOTAL_UNCOMPRESSED_BYTES + " bytes");
            }
            baos.write(buffer, 0, n);
        }
        return baos.toByteArray();
    }

    private static void validateVersion(String version) throws StorageException {
        if (version == null || version.isBlank()) {
            throw new StorageException("Missing presentation format version");
        }
        String[] parts = version.trim().split("\\.", -1);
        if (parts.length < 1 || parts.length > 2) {
            throw new StorageException("Malformed presentation version: " + version);
        }
        try {
            int major = Integer.parseInt(parts[0]);
            if (parts.length == 2) {
                int minor = Integer.parseInt(parts[1]);
                if (minor < 0) {
                    throw new StorageException("Negative minor version: " + version);
                }
            }
            if (major != SUPPORTED_MAJOR_VERSION) {
                throw new StorageException(
                        "Incompatible presentation major version: " + version
                                + " (supported major version: " + SUPPORTED_MAJOR_VERSION + ")");
            }
        } catch (NumberFormatException e) {
            throw new StorageException("Non-numeric presentation version: " + version, e);
        }
    }

    private static void validateSafeMediaId(String mediaId) throws StorageException {
        if (mediaId == null
                || mediaId.isBlank()
                || mediaId.contains("/")
                || mediaId.contains("\\")
                || mediaId.contains("..")
                || mediaId.contains(":")
                || mediaId.indexOf('\0') >= 0) {
            throw new StorageException("Unsafe mediaId rejected: " + mediaId);
        }
    }

    private static Element findSingleChildElement(Element parent, String tagName) throws StorageException {
        Element found = null;
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE && tagName.equals(node.getNodeName())) {
                if (found != null) {
                    throw new StorageException("Duplicate <" + tagName + "> element");
                }
                found = (Element) node;
            }
        }
        return found;
    }

    private static String requireAttribute(Element el, String attrName) throws StorageException {
        if (!el.hasAttribute(attrName)) {
            throw new StorageException("Missing required attribute '" + attrName + "' on <" + el.getTagName() + ">");
        }
        return el.getAttribute(attrName);
    }

    private static String requireNonBlankAttribute(Element el, String attrName) throws StorageException {
        String value = requireAttribute(el, attrName);
        if (value.isBlank()) {
            throw new StorageException("Attribute '" + attrName + "' on <" + el.getTagName() + "> must not be blank");
        }
        return value;
    }

    private static double parseFiniteDouble(String raw, String name) throws StorageException {
        try {
            double value = Double.parseDouble(raw.trim());
            if (!Double.isFinite(value)) {
                throw new StorageException("Attribute '" + name + "' must be finite: " + raw);
            }
            return value;
        } catch (NumberFormatException e) {
            throw new StorageException("Invalid numeric attribute '" + name + "': " + raw, e);
        }
    }

    private static double parseNonNegativeFiniteDouble(String raw, String name) throws StorageException {
        double value = parseFiniteDouble(raw, name);
        if (value < 0.0) {
            throw new StorageException("Attribute '" + name + "' must be >= 0: " + raw);
        }
        return value;
    }

    private static double parsePositiveFiniteDouble(String raw, String name) throws StorageException {
        double value = parseFiniteDouble(raw, name);
        if (value <= 0.0) {
            throw new StorageException("Attribute '" + name + "' must be > 0: " + raw);
        }
        return value;
    }

    private static int parsePositiveInt(String raw, String name) throws StorageException {
        try {
            int value = Integer.parseInt(raw.trim());
            if (value <= 0) {
                throw new StorageException("Attribute '" + name + "' must be > 0: " + raw);
            }
            return value;
        } catch (NumberFormatException e) {
            throw new StorageException("Invalid integer attribute '" + name + "': " + raw, e);
        }
    }

    private static boolean parseStrictBoolean(String raw, String name) throws StorageException {
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(trimmed)) {
            return true;
        }
        if ("false".equals(trimmed)) {
            return false;
        }
        throw new StorageException("Invalid boolean attribute '" + name + "': " + raw);
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String raw, String name)
            throws StorageException {
        try {
            return Enum.valueOf(enumType, raw.trim());
        } catch (IllegalArgumentException e) {
            throw new StorageException("Invalid enum value for '" + name + "': " + raw, e);
        }
    }

    private static String formatColor(Color color) {
        return String.format("#%08X", color.getRGB());
    }

    private static Color parseColor(String raw, String name) throws StorageException {
        if (raw == null) {
            throw new StorageException("Missing color attribute '" + name + "'");
        }
        String s = raw.trim();
        if (!s.startsWith("#")) {
            throw new StorageException("Invalid color format for '" + name + "': " + raw);
        }
        String hex = s.substring(1);
        try {
            if (hex.length() == 8) {
                long argb = Long.parseLong(hex, 16);
                int a = (int) ((argb >>> 24) & 0xFF);
                int r = (int) ((argb >>> 16) & 0xFF);
                int g = (int) ((argb >>> 8) & 0xFF);
                int b = (int) (argb & 0xFF);
                return new Color(r, g, b, a);
            }
            if (hex.length() == 6) {
                int rgb = Integer.parseInt(hex, 16);
                return new Color((rgb >>> 16) & 0xFF, (rgb >>> 8) & 0xFF, rgb & 0xFF, 255);
            }
        } catch (NumberFormatException e) {
            throw new StorageException("Invalid hex color for '" + name + "': " + raw, e);
        }
        throw new StorageException("Color attribute '" + name + "' must be #RRGGBB or #AARRGGBB: " + raw);
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void cleanupTempFile(Path tempFile, Throwable primaryException) {
        if (tempFile == null) {
            return;
        }
        try {
            Files.deleteIfExists(tempFile);
        } catch (IOException cleanupError) {
            primaryException.addSuppressed(cleanupError);
        }
    }

    private static String sanitizeTempPrefix(String name) {
        String cleaned = name.replaceAll("[^A-Za-z0-9._-]", "_");
        return cleaned.isEmpty() ? "ssp" : cleaned;
    }

    private static final class StrictXmlErrorHandler implements ErrorHandler {
        @Override
        public void warning(SAXParseException exception) throws SAXException {
            // Non-fatal XML warnings are ignored.
        }

        @Override
        public void error(SAXParseException exception) throws SAXException {
            throw exception;
        }

        @Override
        public void fatalError(SAXParseException exception) throws SAXException {
            throw exception;
        }
    }
}
