package com.slideshow.controller;

import com.slideshow.command.AddElementCommand;
import com.slideshow.command.AddSlideCommand;
import com.slideshow.command.ChangeZOrderCommand;
import com.slideshow.command.DeleteElementCommand;
import com.slideshow.command.DeleteSlideCommand;
import com.slideshow.command.GroupCommand;
import com.slideshow.command.MoveElementCommand;
import com.slideshow.command.ReorderSlideCommand;
import com.slideshow.command.ResizeElementCommand;
import com.slideshow.command.UpdateShapeStyleCommand;
import com.slideshow.command.UpdateSlideBackgroundCommand;
import com.slideshow.command.UpdateTextCommand;
import com.slideshow.command.UpdateTextStyleCommand;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.RecoveryManager;
import com.slideshow.editor.SelectionModel;
import com.slideshow.geometry.Alignment;
import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.io.PngExporter;
import com.slideshow.io.SspZipXmlStorage;
import com.slideshow.io.StorageException;
import com.slideshow.model.DeckTemplate;
import com.slideshow.model.ElementFactory;
import com.slideshow.model.ImageElement;
import com.slideshow.model.LineElement;
import com.slideshow.model.MediaStore;
import com.slideshow.model.Presentation;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.ShapeType;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import com.slideshow.view.FullScreenPlayerFrame;
import java.awt.Color;
import java.awt.Window;
import java.awt.geom.Rectangle2D;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.swing.JColorChooser;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Central application controller coordinating {@link DocumentSession}, {@link SspZipXmlStorage},
 * {@link PngExporter}, active {@link CanvasTool}, default styles, asynchronous I/O workers,
 * and fullscreen playback.
 *
 * <p>All Swing and model mutations occur on the Event Dispatch Thread (EDT); heavy I/O
 * (saving/loading {@code .ssp}, PNG export, large image decoding) runs on {@link SwingWorker}
 * background threads using isolated snapshots.
 */
public final class AppController {
    public static final String SSP_EXTENSION = ".ssp";

    public enum ToolMode {
        SELECT,
        TEXT,
        LINE,
        RECTANGLE,
        CIRCLE,
        ELLIPSE
    }

    private final DocumentSession session;
    private final SspZipXmlStorage storage;
    private final PngExporter pngExporter;

    // Start the next save only after the preceding EDT completion has run.
    private final ArrayDeque<SwingWorker<Void, Void>> saves = new ArrayDeque<>();
    private long openRequest;
    private boolean closed;

    private final SelectTool selectTool = new SelectTool();
    private final InsertTextTool insertTextTool = new InsertTextTool();
    private final DrawShapeTool drawRectTool = DrawShapeTool.forShape(ShapeType.RECTANGLE);
    private final DrawShapeTool drawCircleTool = DrawShapeTool.forShape(ShapeType.CIRCLE);
    private final DrawShapeTool drawEllipseTool = DrawShapeTool.forShape(ShapeType.ELLIPSE);
    private final DrawShapeTool drawLineTool = DrawShapeTool.forLine();

    private ToolMode activeToolMode = ToolMode.SELECT;
    private CanvasTool activeTool = selectTool;

    private TextStyle activeTextStyle = TextStyle.defaultStyle();
    private ShapeStyle activeShapeStyle = ShapeStyle.defaultShapeStyle();
    private ShapeStyle activeLineStyle = ShapeStyle.defaultLineStyle();

    private final List<Consumer<ToolMode>> toolListeners = new CopyOnWriteArrayList<>();
    private final List<Runnable> clipboardListeners = new CopyOnWriteArrayList<>();

    private Window ownerWindow;
    private BooleanSupplier inlineEditActiveSupplier = () -> false;
    private Runnable commitInlineEditCallback = () -> { };
    private Runnable cancelActiveDragCallback = () -> { };
    private Consumer<TextElement> requestInlineEditCallback = el -> { };
    private Consumer<String> statusMessageHandler = msg -> { };

    private Path lastDirectory;

    public AppController(DocumentSession session) {
        this(session, new SspZipXmlStorage(), new PngExporter());
    }

    public AppController(DocumentSession session, SspZipXmlStorage storage, PngExporter pngExporter) {
        this.session = Objects.requireNonNull(session, "session must not be null");
        this.storage = Objects.requireNonNull(storage, "storage must not be null");
        this.pngExporter = Objects.requireNonNull(pngExporter, "pngExporter must not be null");
    }

    public DocumentSession getSession() {
        return session;
    }

    public SspZipXmlStorage getStorage() {
        return storage;
    }

    public PngExporter getPngExporter() {
        return pngExporter;
    }

    public void setOwnerWindow(Window ownerWindow) {
        this.ownerWindow = ownerWindow;
    }

    public Window getOwnerWindow() {
        return ownerWindow;
    }

    public void setInlineEditHooks(
            BooleanSupplier activeSupplier,
            Runnable commitCallback,
            Consumer<TextElement> requestEditCallback) {
        this.inlineEditActiveSupplier = activeSupplier == null ? () -> false : activeSupplier;
        this.commitInlineEditCallback = commitCallback == null ? () -> { } : commitCallback;
        this.requestInlineEditCallback = requestEditCallback == null ? el -> { } : requestEditCallback;
    }

    public void setCancelActiveDragCallback(Runnable cancelActiveDragCallback) {
        this.cancelActiveDragCallback = cancelActiveDragCallback == null ? () -> { } : cancelActiveDragCallback;
    }

    public void setStatusMessageHandler(Consumer<String> statusMessageHandler) {
        this.statusMessageHandler = statusMessageHandler == null ? msg -> { } : statusMessageHandler;
    }

    public boolean isInlineEditing() {
        return inlineEditActiveSupplier.getAsBoolean();
    }

    public void commitInlineEditIfActive() {
        if (inlineEditActiveSupplier.getAsBoolean()) {
            commitInlineEditCallback.run();
        }
    }

    public void requestInlineEdit(TextElement textElement) {
        if (textElement != null) {
            requestInlineEditCallback.accept(textElement);
        }
    }

    // -------------------------------------------------------------------------
    // Tool state & default style management
    // -------------------------------------------------------------------------

    public ToolMode getActiveToolMode() {
        return activeToolMode;
    }

    public CanvasTool getActiveTool() {
        return activeTool;
    }

    public void setToolMode(ToolMode mode) {
        Objects.requireNonNull(mode, "mode must not be null");
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        this.activeToolMode = mode;
        this.activeTool = switch (mode) {
            case SELECT -> selectTool;
            case TEXT -> insertTextTool;
            case LINE -> drawLineTool;
            case RECTANGLE -> drawRectTool;
            case CIRCLE -> drawCircleTool;
            case ELLIPSE -> drawEllipseTool;
        };
        for (Consumer<ToolMode> listener : toolListeners) {
            listener.accept(mode);
        }
    }

    public void switchToSelectTool() {
        setToolMode(ToolMode.SELECT);
    }

    public void addToolListener(Consumer<ToolMode> listener) {
        Objects.requireNonNull(listener, "listener must not be null");
        if (!toolListeners.contains(listener)) {
            toolListeners.add(listener);
        }
    }

    public void removeToolListener(Consumer<ToolMode> listener) {
        if (listener != null) {
            toolListeners.remove(listener);
        }
    }

    public void addClipboardListener(Runnable listener) {
        Objects.requireNonNull(listener, "listener must not be null");
        if (!clipboardListeners.contains(listener)) {
            clipboardListeners.add(listener);
        }
    }

    public void removeClipboardListener(Runnable listener) {
        if (listener != null) {
            clipboardListeners.remove(listener);
        }
    }

    private void notifyClipboardChanged() {
        for (Runnable listener : clipboardListeners) {
            listener.run();
        }
    }

    public TextStyle getActiveTextStyle() {
        return activeTextStyle;
    }

    public void setActiveTextStyle(TextStyle style) {
        this.activeTextStyle = Objects.requireNonNull(style, "style must not be null");
    }

    public ShapeStyle getActiveShapeStyle() {
        return activeShapeStyle;
    }

    public void setActiveShapeStyle(ShapeStyle style) {
        this.activeShapeStyle = Objects.requireNonNull(style, "style must not be null");
    }

    public ShapeStyle getActiveLineStyle() {
        return activeLineStyle;
    }

    public void setActiveLineStyle(ShapeStyle style) {
        this.activeLineStyle = Objects.requireNonNull(style, "style must not be null");
    }

    // -------------------------------------------------------------------------
    // Document lifecycle & asynchronous .ssp persistence
    // -------------------------------------------------------------------------

    /**
     * Synchronous unsaved-change guard returning {@code true} if the caller may proceed
     * (either clean, user chose Don't Save, or Save succeeded synchronously).
     */
    public boolean confirmDiscardOrSave(Window owner) {
        commitInlineEditIfActive();
        if (!session.isDirty()) {
            return true;
        }
        Window parent = resolveOwner(owner);
        int choice = showUnsavedPrompt(parent);
        if (choice == 1) {
            return true; // Don't Save
        }
        if (choice != 0) {
            return false; // Cancel or closed
        }
        Path target = session.getFilePath();
        if (target == null) {
            target = chooseSavePath(parent);
            if (target == null) {
                return false;
            }
        }
        return savePresentationSync(target, parent);
    }

    /**
     * Asynchronous unsaved-change guard that runs {@code continuation} on the EDT once
     * the document is clean, discarded, or saved via {@link SwingWorker}.
     */
    public void confirmAndRun(Window owner, Runnable continuation) {
        Objects.requireNonNull(continuation, "continuation must not be null");
        if (!saves.isEmpty()) {
            publishStatus("正在保存，完成后请重试");
            return;
        }
        commitInlineEditIfActive();
        if (!session.isDirty()) {
            continuation.run();
            return;
        }
        Window parent = resolveOwner(owner);
        int choice = showUnsavedPrompt(parent);
        if (choice == 1) {
            continuation.run();
        } else if (choice == 0) {
            savePresentation(parent, continuation);
        }
    }

    public void newPresentation(Window owner) {
        confirmAndRun(owner, this::createBlankPresentation);
    }

    public void createBlankPresentation() {
        createPresentation(DeckTemplate.BLANK);
    }

    public void newFromTemplate(DeckTemplate template, Window owner) {
        confirmAndRun(owner, () -> createPresentation(template));
    }

    private void createPresentation(DeckTemplate template) {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        session.replacePresentation(template.create(), null);
        switchToSelectTool();
        publishStatus("已新建" + template.title());
    }

    public void openPresentation(Window owner) {
        Window parent = resolveOwner(owner);
        confirmAndRun(parent, () -> {
            Path path = chooseOpenPath(parent);
            if (path != null) {
                openPresentationFile(path, parent);
            }
        });
    }

    public void cancelPendingOpen() {
        openRequest++;
    }

    public void openPresentationFile(Path path, Window owner) {
        openPresentationFile(path, owner, null);
    }

    public void openPresentationFile(Path path, Window owner, RecoveryManager recovery) {
        Objects.requireNonNull(path, "path must not be null");
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        Window parent = resolveOwner(owner);
        if (recovery == null && path.getParent() != null) {
            lastDirectory = path.getParent();
        }
        long request = ++openRequest;
        Presentation previous = session.getPresentation();
        long previousState = session.getCommandManager().getCurrentStateId();
        publishStatus("正在打开 " + path.getFileName() + "...");

        new SwingWorker<SspZipXmlStorage.LoadResult, Void>() {
            @Override
            protected SspZipXmlStorage.LoadResult doInBackground() throws Exception {
                return storage.loadWithWarnings(path);
            }

            @Override
            protected void done() {
                try {
                    if (closed || request != openRequest || session.getPresentation() != previous) {
                        return;
                    }
                    SspZipXmlStorage.LoadResult result = get();
                    if (isInlineEditing() || previousState != session.getCommandManager().getCurrentStateId()) {
                        publishStatus("当前文稿已修改，已取消打开，请重试");
                        return;
                    }
                    session.replacePresentation(result.presentation(), recovery == null ? path : null);
                    switchToSelectTool();
                    if (recovery != null) {
                        recovery.adopt(path);
                        publishStatus("已恢复文稿，请另存为新文件");
                    } else {
                        publishStatus("已打开: " + path.getFileName());
                    }
                    if (result.hasWarnings()) {
                        StringBuilder sb = new StringBuilder("演示文稿已打开，但存在以下警告：\n");
                        for (String warning : result.warnings()) {
                            sb.append("• ").append(warning).append('\n');
                        }
                        showMessage(parent, sb.toString().trim(), "打开警告", JOptionPane.WARNING_MESSAGE);
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    publishStatus("打开已取消");
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    publishStatus("打开失败");
                    showMessage(
                            parent,
                            "无法打开演示文稿文件：\n" + cause.getMessage(),
                            "打开失败",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    public void savePresentation(Window owner) {
        savePresentation(owner, null);
    }

    public void savePresentation(Window owner, Runnable onSuccess) {
        commitInlineEditIfActive();
        Window parent = resolveOwner(owner);
        Path currentPath = session.getFilePath();
        if (currentPath == null) {
            savePresentationAs(parent, onSuccess);
            return;
        }
        savePresentationAsync(currentPath, parent, onSuccess);
    }

    public void savePresentationAs(Window owner) {
        savePresentationAs(owner, null);
    }

    public void savePresentationAs(Window owner, Runnable onSuccess) {
        commitInlineEditIfActive();
        Window parent = resolveOwner(owner);
        Path chosen = chooseSavePath(parent);
        if (chosen == null) {
            return;
        }
        savePresentationAsync(chosen, parent, onSuccess);
    }

    public void savePresentationAsync(Path targetPath, Window owner, Runnable onSuccess) {
        Objects.requireNonNull(targetPath, "targetPath must not be null");
        commitInlineEditIfActive();
        Window parent = resolveOwner(owner);
        Path normalized = ensureExtension(targetPath, SSP_EXTENSION);
        if (normalized.getParent() != null) {
            lastDirectory = normalized.getParent();
        }

        // Capture immutable snapshot and monotonic state ID on EDT before entering background thread.
        Presentation document = session.getPresentation();
        Presentation snapshot = document.snapshotCopy();
        long snapshotStateId = session.getCommandManager().getCurrentStateId();
        publishStatus("正在保存 " + normalized.getFileName() + "...");

        saves.add(new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws Exception {
                storage.save(snapshot, normalized);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    if (closed || session.getPresentation() != document) {
                        return;
                    }
                    session.getCommandManager().markSaved(snapshotStateId);
                    session.setFilePath(normalized);
                    publishStatus("已保存: " + normalized.getFileName());
                    if (onSuccess != null) {
                        if (!session.isDirty() && !isInlineEditing() && saves.size() == 1) {
                            onSuccess.run();
                        } else {
                            publishStatus("保存期间有新修改，已保留当前文稿，请再次确认");
                        }
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    publishStatus("保存已取消");
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    if (!closed && session.getPresentation() == document) {
                        publishStatus("保存失败");
                    }
                    showMessage(
                            parent,
                            "保存失败：" + normalized + "\n" + cause.getMessage(),
                            "保存失败",
                            JOptionPane.ERROR_MESSAGE);
                } finally {
                    saves.removeFirst();
                    if (!saves.isEmpty()) {
                        saves.getFirst().execute();
                    }
                }
            }
        });
        if (saves.size() == 1) {
            saves.getFirst().execute();
        }
    }

    public boolean savePresentationSync(Path targetPath, Window owner) {
        if (!saves.isEmpty()) {
            publishStatus("正在保存，请稍后重试");
            return false;
        }
        Objects.requireNonNull(targetPath, "targetPath must not be null");
        commitInlineEditIfActive();
        Path normalized = ensureExtension(targetPath, SSP_EXTENSION);
        Presentation snapshot = session.getPresentation().snapshotCopy();
        long snapshotStateId = session.getCommandManager().getCurrentStateId();
        try {
            storage.save(snapshot, normalized);
            session.getCommandManager().markSaved(snapshotStateId);
            session.setFilePath(normalized);
            publishStatus("已保存: " + normalized.getFileName());
            return true;
        } catch (StorageException ex) {
            showMessage(
                    resolveOwner(owner),
                    "保存演示文稿失败：\n" + ex.getMessage(),
                    "保存失败",
                    JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    public void exitApplication(Window owner) {
        Window parent = resolveOwner(owner);
        confirmAndRun(parent, () -> {
            closed = true;
            session.close();
            if (parent != null) {
                parent.dispose();
            }
        });
    }

    // -------------------------------------------------------------------------
    // PNG Export (SwingWorker)
    // -------------------------------------------------------------------------

    public void exportCurrentSlidePng(Window owner) {
        commitInlineEditIfActive();
        Window parent = resolveOwner(owner);
        JFileChooser chooser = createFileChooser("导出当前页为 PNG", new FileNameExtensionFilter("PNG 图片 (*.png)", "png"));
        int slideNo = session.getSelectionModel().getCurrentSlideIndex() + 1;
        chooser.setSelectedFile(new File(resolveDirectoryFile(), String.format("slide_%02d.png", slideNo)));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path target = ensureExtension(chooser.getSelectedFile().toPath(), ".png");
        if (target.getParent() != null) {
            lastDirectory = target.getParent();
        }
        if (Files.exists(target) && !confirmOverwrite(parent, target)) {
            return;
        }

        Presentation snapshot = session.getPresentation().snapshotCopy();
        int slideIdx = Math.max(0, Math.min(session.getSelectionModel().getCurrentSlideIndex(), snapshot.getSlideCount() - 1));
        Slide slideSnapshot = snapshot.getSlide(slideIdx);
        publishStatus("正在导出当前页 PNG...");

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                pngExporter.exportSlide(snapshot, slideSnapshot, target);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    publishStatus("已导出 PNG: " + target.getFileName());
                    showMessage(parent, "已成功导出当前页至：\n" + target, "导出完成", JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    publishStatus("导出 PNG 失败");
                    showMessage(parent, "导出 PNG 失败：\n" + cause.getMessage(), "导出失败", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    public void exportAllSlidesPng(Window owner) {
        commitInlineEditIfActive();
        Window parent = resolveOwner(owner);
        JFileChooser chooser = new JFileChooser(resolveDirectoryFile());
        chooser.setDialogTitle("选择导出 PNG 目录");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path outputDir = chooser.getSelectedFile().toPath();
        lastDirectory = outputDir;

        Presentation snapshot = session.getPresentation().snapshotCopy();
        String prefix = deriveExportPrefix();
        long conflicts = PngExporter.targets(snapshot.getSlideCount(), outputDir, prefix)
                .stream().filter(Files::exists).count();
        int choice = conflicts == 0 ? 1 : JOptionPane.showOptionDialog(parent,
                "有 " + conflicts + " 张同名图片，如何处理？", "导出全部 PNG",
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null,
                new String[] { "全部覆盖", "跳过已有文件", "取消" }, "跳过已有文件");
        if (choice != 0 && choice != 1) {
            return;
        }
        publishStatus("正在导出全部幻灯片 PNG...");

        new SwingWorker<List<Path>, Void>() {
            @Override
            protected List<Path> doInBackground() throws Exception {
                return pngExporter.exportAllSlides(snapshot, outputDir, prefix,
                        PngExporter.DEFAULT_EXPORT_WIDTH, PngExporter.DEFAULT_EXPORT_HEIGHT, choice == 0);
            }

            @Override
            protected void done() {
                try {
                    List<Path> exported = get();
                    publishStatus("已导出 " + exported.size() + " 页 PNG");
                    showMessage(
                            parent,
                            "已成功导出 " + exported.size() + " 张 PNG，跳过 "
                                    + (snapshot.getSlideCount() - exported.size()) + " 张。目录：\n" + outputDir,
                            "导出完成",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    publishStatus("导出全部 PNG 失败");
                    showMessage(parent, "导出全部 PNG 失败：\n" + cause.getMessage(), "导出失败", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    // -------------------------------------------------------------------------
    // Slide operations
    // -------------------------------------------------------------------------

    public void selectSlide(int index) {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        session.getSelectionModel().setCurrentSlideIndex(index, session.getPresentation().getSlideCount());
    }

    public void addBlankSlide() {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        Presentation presentation = session.getPresentation();
        int insertIndex = session.getSelectionModel().getCurrentSlideIndex() + 1;
        AddSlideCommand cmd = AddSlideCommand.blank(presentation, insertIndex);
        session.getCommandManager().execute(cmd);
        session.getSelectionModel().setCurrentSlideIndex(insertIndex, presentation.getSlideCount());
        publishStatus("已新建空白页");
    }

    public void duplicateCurrentSlide() {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        Presentation presentation = session.getPresentation();
        int currentIndex = session.getSelectionModel().getCurrentSlideIndex();
        AddSlideCommand cmd = AddSlideCommand.duplicate(presentation, currentIndex);
        session.getCommandManager().execute(cmd);
        session.getSelectionModel().setCurrentSlideIndex(currentIndex + 1, presentation.getSlideCount());
        publishStatus("已复制当前页");
    }

    public void deleteCurrentSlide() {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        Presentation presentation = session.getPresentation();
        if (!presentation.canRemoveSlide()) {
            publishStatus("至少需要保留 1 页幻灯片");
            return;
        }
        int currentIndex = session.getSelectionModel().getCurrentSlideIndex();
        session.getCommandManager().execute(new DeleteSlideCommand(presentation, currentIndex));
        int nextIndex = Math.min(currentIndex, presentation.getSlideCount() - 1);
        session.getSelectionModel().setCurrentSlideIndex(nextIndex, presentation.getSlideCount());
        publishStatus("已删除当前页");
    }

    public void moveCurrentSlideUp() {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        Presentation presentation = session.getPresentation();
        int currentIndex = session.getSelectionModel().getCurrentSlideIndex();
        if (currentIndex <= 0) {
            return;
        }
        session.getCommandManager().execute(new ReorderSlideCommand(presentation, currentIndex, currentIndex - 1));
        session.getSelectionModel().setCurrentSlideIndex(currentIndex - 1, presentation.getSlideCount());
    }

    public void moveCurrentSlideDown() {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        Presentation presentation = session.getPresentation();
        int currentIndex = session.getSelectionModel().getCurrentSlideIndex();
        if (currentIndex >= presentation.getSlideCount() - 1) {
            return;
        }
        session.getCommandManager().execute(new ReorderSlideCommand(presentation, currentIndex, currentIndex + 1));
        session.getSelectionModel().setCurrentSlideIndex(currentIndex + 1, presentation.getSlideCount());
    }

    public void changeCurrentSlideBackground(Color newColor) {
        Objects.requireNonNull(newColor, "newColor must not be null");
        commitInlineEditIfActive();
        Slide slide = session.getCurrentSlide();
        if (Objects.equals(slide.getBackgroundColor(), newColor)) {
            return;
        }
        session.getCommandManager().execute(
                new UpdateSlideBackgroundCommand(session.getPresentation(), slide, newColor));
    }

    public void chooseCurrentSlideBackground(Window owner) {
        Slide slide = session.getCurrentSlide();
        Color chosen = JColorChooser.showDialog(resolveOwner(owner), "选择幻灯片背景颜色", slide.getBackgroundColor());
        if (chosen != null) {
            changeCurrentSlideBackground(chosen);
        }
    }

    // -------------------------------------------------------------------------
    // Element & history operations
    // -------------------------------------------------------------------------

    public void undo() {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        if (session.getCommandManager().undo()) {
            session.getSelectionModel().clampToPresentation(session.getPresentation());
            publishStatus("已撤销");
        }
    }

    public void redo() {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        if (session.getCommandManager().redo()) {
            session.getSelectionModel().clampToPresentation(session.getPresentation());
            publishStatus("已重做");
        }
    }

    public void copySelectedElement() {
        List<SlideElement> selected = session.selection();
        if (!selected.isEmpty()) {
            session.getClipboardModel().copy(selected, session.getPresentation().getMediaStore());
            notifyClipboardChanged();
            publishStatus("已复制 " + selected.size() + " 个元素");
        }
    }

    public void pasteElement() {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        Presentation p = session.getPresentation();
        List<SlideElement> pasted = session.getClipboardModel().pasteInto(p.getMediaStore());
        if (pasted.isEmpty()) {
            return;
        }
        Slide slide = session.getCurrentSlide();
        session.getCommandManager().execute(new GroupCommand(pasted.stream()
                .map(e -> new AddElementCommand(p, slide, e)).toList()));
        session.getSelectionModel().selectIds(pasted.stream().map(SlideElement::getId).collect(Collectors.toSet()));
        switchToSelectTool();
        publishStatus("已粘贴 " + pasted.size() + " 个元素");
    }

    public void deleteSelectedElement() {
        cancelActiveDragCallback.run();
        List<SlideElement> selected = session.selection();
        if (selected.isEmpty()) {
            return;
        }
        Slide slide = session.getCurrentSlide();
        session.getCommandManager().execute(new GroupCommand(selected.stream()
                .map(e -> new DeleteElementCommand(session.getPresentation(), slide, e)).toList()));
        publishStatus("已删除 " + selected.size() + " 个元素");
    }

    public void nudgeSelectedElement(double dx, double dy) {
        cancelActiveDragCallback.run();
        session.moveSelection(dx, dy);
    }

    public void alignSelection(Alignment alignment) {
        List<SlideElement> elements = session.selection();
        if (elements.size() < 2) {
            return;
        }
        Rectangle2D group = Alignment.bounds(elements);
        List<MoveElementCommand> moves = new ArrayList<>();
        for (SlideElement element : elements) {
            double delta = alignment.offset(group, element);
            if (delta != 0) {
                moves.add(new MoveElementCommand(session.getPresentation(), session.getCurrentSlide(), element,
                        alignment.horizontal() ? delta : 0, alignment.horizontal() ? 0 : delta));
            }
        }
        if (!moves.isEmpty()) {
            session.getCommandManager().execute(new GroupCommand(moves));
        }
    }

    public void changeSelectedZOrder(ChangeZOrderCommand.Operation operation) {
        Objects.requireNonNull(operation, "operation must not be null");
        commitInlineEditIfActive();
        Optional<SlideElement> selected = getSelectedElement();
        if (selected.isEmpty()) {
            return;
        }
        Slide slide = session.getCurrentSlide();
        int idx = slide.indexOfElement(selected.get());
        int last = slide.getElementCount() - 1;
        if (idx < 0 || last <= 0) {
            return;
        }
        boolean wouldMove = switch (operation) {
            case BRING_TO_FRONT, BRING_FORWARD -> idx < last;
            case SEND_TO_BACK, SEND_BACKWARD -> idx > 0;
        };
        if (!wouldMove) {
            return;
        }
        session.getCommandManager().execute(
                new ChangeZOrderCommand(session.getPresentation(), slide, selected.get(), operation));
    }

    public void insertImage(Window owner) {
        commitInlineEditIfActive();
        Window parent = resolveOwner(owner);
        JFileChooser chooser = createFileChooser(
                "插入图片",
                new FileNameExtensionFilter("图片文件 (*.png, *.jpg, *.jpeg, *.gif, *.bmp)", "png", "jpg", "jpeg", "gif", "bmp"));
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path imagePath = chooser.getSelectedFile().toPath();
        if (imagePath.getParent() != null) {
            lastDirectory = imagePath.getParent();
        }
        importImageFileAsync(imagePath, parent);
    }

    public void importImageFileAsync(Path imagePath, Window owner) {
        Objects.requireNonNull(imagePath, "imagePath must not be null");
        Window parent = resolveOwner(owner);
        Presentation targetPresentation = session.getPresentation();
        Slide targetSlide = session.getCurrentSlide();
        publishStatus("正在导入图片 " + imagePath.getFileName() + "...");

        new SwingWorker<MediaStore.MediaEntry, Void>() {
            @Override
            protected MediaStore.MediaEntry doInBackground() throws Exception {
                return targetPresentation.getMediaStore().addImage(imagePath);
            }

            @Override
            protected void done() {
                try {
                    MediaStore.MediaEntry entry = get();
                    if (session.getPresentation() != targetPresentation
                            || targetPresentation.indexOfSlide(targetSlide) < 0) {
                        return;
                    }
                    ImageElement imageElement = ElementFactory.createImageFitted(
                            entry.mediaId(),
                            targetPresentation.getSlideWidth(),
                            targetPresentation.getSlideHeight(),
                            entry.width(),
                            entry.height());
                    session.getCommandManager().execute(
                            new AddElementCommand(targetPresentation, targetSlide, imageElement));
                    if (session.getCurrentSlide() == targetSlide) {
                        cancelActiveDragCallback.run();
                        session.getSelectionModel().selectElement(imageElement);
                        switchToSelectTool();
                    }
                    publishStatus("已插入图片 (" + entry.width() + " × " + entry.height() + ")");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    publishStatus("插入图片失败");
                    showMessage(
                            parent,
                            "无法插入所选图片：\n" + cause.getMessage(),
                            "插入图片失败",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    public ImageElement importImageBytesSync(byte[] bytes, String fileNameHint) throws IOException {
        Presentation presentation = session.getPresentation();
        Slide slide = session.getCurrentSlide();
        MediaStore.MediaEntry entry = presentation.getMediaStore().addImage(bytes, fileNameHint);
        ImageElement element = ElementFactory.createImageFitted(
                entry.mediaId(),
                presentation.getSlideWidth(),
                presentation.getSlideHeight(),
                entry.width(),
                entry.height());
        session.getCommandManager().execute(new AddElementCommand(presentation, slide, element));
        session.getSelectionModel().selectElement(element);
        return element;
    }

    public void commitTextEdit(TextElement element, String newText) {
        Objects.requireNonNull(element, "element must not be null");
        String normalizedNew = newText == null ? "" : newText;
        if (Objects.equals(element.getText(), normalizedNew)) {
            return;
        }
        Presentation presentation = session.getPresentation();
        Slide owningSlide = findOwningSlide(presentation, element);
        if (owningSlide == null) {
            return;
        }
        session.getCommandManager().execute(
                new UpdateTextCommand(presentation, owningSlide, element, normalizedNew));
    }

    public void updateSelectedTextStyle(TextStyle newStyle) {
        Objects.requireNonNull(newStyle, "newStyle must not be null");
        this.activeTextStyle = newStyle;
        Optional<SlideElement> selected = getSelectedElement();
        if (selected.isPresent() && selected.get() instanceof TextElement textElement) {
            if (!Objects.equals(textElement.getTextStyle(), newStyle)) {
                session.getCommandManager().execute(
                        new UpdateTextStyleCommand(session.getPresentation(), session.getCurrentSlide(), textElement, newStyle));
            }
        }
    }

    public void updateSelectedShapeStyle(ShapeStyle newStyle) {
        Objects.requireNonNull(newStyle, "newStyle must not be null");
        Optional<SlideElement> selected = getSelectedElement();
        if (selected.isPresent() && selected.get() instanceof ShapeElement shape) {
            this.activeShapeStyle = newStyle;
            if (!Objects.equals(shape.getShapeStyle(), newStyle)) {
                session.getCommandManager().execute(
                        new UpdateShapeStyleCommand(session.getPresentation(), session.getCurrentSlide(), shape, newStyle));
            }
        } else if (selected.isPresent() && selected.get() instanceof LineElement line) {
            this.activeLineStyle = newStyle;
            if (!Objects.equals(line.getShapeStyle(), newStyle)) {
                session.getCommandManager().execute(
                        new UpdateShapeStyleCommand(session.getPresentation(), session.getCurrentSlide(), line, newStyle));
            }
        }
    }

    public void updateSelectedElementBounds(Rectangle2D newBounds) {
        Objects.requireNonNull(newBounds, "newBounds must not be null");
        Optional<SlideElement> selected = getSelectedElement();
        if (selected.isEmpty() || selected.get() instanceof LineElement) {
            return;
        }
        SlideElement element = selected.get();
        Rectangle2D oldBounds = element.getBounds();
        if (boundsNearlyEqual(oldBounds, newBounds)) {
            return;
        }
        session.getCommandManager().execute(
                new ResizeElementCommand(session.getPresentation(), session.getCurrentSlide(), element, oldBounds, newBounds));
    }

    public void updateSelectedLineEndpoints(ResizeCalculator.LineEndpoints newEndpoints) {
        Objects.requireNonNull(newEndpoints, "newEndpoints must not be null");
        Optional<SlideElement> selected = getSelectedElement();
        if (selected.isEmpty() || !(selected.get() instanceof LineElement line)) {
            return;
        }
        ResizeCalculator.LineEndpoints oldEndpoints = new ResizeCalculator.LineEndpoints(
                line.getX1(), line.getY1(), line.getX2(), line.getY2());
        if (endpointsNearlyEqual(oldEndpoints, newEndpoints)) {
            return;
        }
        session.getCommandManager().execute(
                new ResizeElementCommand(session.getPresentation(), session.getCurrentSlide(), line, oldEndpoints, newEndpoints));
    }

    public Optional<SlideElement> getSelectedElement() {
        return session.getSelectionModel().getSelectedElement(session.getPresentation());
    }

    // -------------------------------------------------------------------------
    // Fullscreen Playback
    // -------------------------------------------------------------------------

    public FullScreenPlayerFrame playFromBeginning(Window owner) {
        return launchFullscreen(owner, 0);
    }

    public FullScreenPlayerFrame playFromCurrentSlide(Window owner) {
        return launchFullscreen(owner, session.getSelectionModel().getCurrentSlideIndex());
    }

    private FullScreenPlayerFrame launchFullscreen(Window owner, int startSlideIndex) {
        commitInlineEditIfActive();
        cancelActiveDragCallback.run();
        Presentation presentation = session.getPresentation();
        int safeIndex = Math.max(0, Math.min(startSlideIndex, presentation.getSlideCount() - 1));
        return FullScreenPlayerFrame.launch(resolveOwner(owner), presentation, safeIndex);
    }

    // -------------------------------------------------------------------------
    // Dialog & path helpers
    // -------------------------------------------------------------------------

    private Window resolveOwner(Window owner) {
        return owner != null ? owner : ownerWindow;
    }

    private int showUnsavedPrompt(Window parent) {
        Object[] options = { "保存", "不保存", "取消" };
        return JOptionPane.showOptionDialog(
                parent,
                "当前演示文稿“" + session.getDisplayName() + "”有未保存的更改，是否保存？",
                "未保存的更改",
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE,
                null,
                options,
                options[0]);
    }

    private Path chooseOpenPath(Window parent) {
        JFileChooser chooser = createFileChooser(
                "打开演示文稿",
                new FileNameExtensionFilter("SlideShow 演示文稿 (*.ssp)", "ssp"));
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        return chooser.getSelectedFile().toPath();
    }

    private Path chooseSavePath(Window parent) {
        JFileChooser chooser = createFileChooser(
                "保存演示文稿",
                new FileNameExtensionFilter("SlideShow 演示文稿 (*.ssp)", "ssp"));
        String defaultFileName = session.getFilePath() != null && session.getFilePath().getFileName() != null
                ? session.getFilePath().getFileName().toString()
                : "presentation.ssp";
        chooser.setSelectedFile(new File(resolveDirectoryFile(), defaultFileName));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        Path chosen = ensureExtension(chooser.getSelectedFile().toPath(), SSP_EXTENSION);
        if (Files.exists(chosen) && !confirmOverwrite(parent, chosen)) {
            return null;
        }
        return chosen;
    }

    private JFileChooser createFileChooser(String title, FileNameExtensionFilter filter) {
        JFileChooser chooser = new JFileChooser(resolveDirectoryFile());
        chooser.setDialogTitle(title);
        chooser.setFileFilter(filter);
        chooser.setAcceptAllFileFilterUsed(true);
        return chooser;
    }

    private File resolveDirectoryFile() {
        if (lastDirectory != null && Files.isDirectory(lastDirectory)) {
            return lastDirectory.toFile();
        }
        Path current = session.getFilePath();
        if (current != null && current.getParent() != null && Files.isDirectory(current.getParent())) {
            return current.getParent().toFile();
        }
        return new File(System.getProperty("user.home"));
    }

    private boolean confirmOverwrite(Window parent, Path path) {
        int result = JOptionPane.showConfirmDialog(
                parent,
                "文件已存在：\n" + path.getFileName() + "\n是否覆盖？",
                "确认覆盖",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        return result == JOptionPane.YES_OPTION;
    }

    private String deriveExportPrefix() {
        Path file = session.getFilePath();
        if (file != null && file.getFileName() != null) {
            String name = file.getFileName().toString();
            int dot = name.lastIndexOf('.');
            if (dot > 0) {
                return name.substring(0, dot);
            }
            return name;
        }
        return "slide";
    }

    private void showMessage(Window parent, String message, String title, int messageType) {
        JOptionPane.showMessageDialog(parent, message, title, messageType);
    }

    private void publishStatus(String message) {
        statusMessageHandler.accept(message);
    }

    private static Path ensureExtension(Path path, String ext) {
        String fileName = path.getFileName() == null ? "presentation" : path.getFileName().toString();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(ext.toLowerCase(Locale.ROOT))) {
            return path.resolveSibling(fileName + ext);
        }
        return path;
    }

    private static Slide findOwningSlide(Presentation presentation, SlideElement element) {
        for (Slide slide : presentation.getSlides()) {
            if (slide.findElementById(element.getId()).isPresent()) {
                return slide;
            }
        }
        return null;
    }

    private static boolean boundsNearlyEqual(Rectangle2D a, Rectangle2D b) {
        return Math.abs(a.getX() - b.getX()) < 1e-4
                && Math.abs(a.getY() - b.getY()) < 1e-4
                && Math.abs(a.getWidth() - b.getWidth()) < 1e-4
                && Math.abs(a.getHeight() - b.getHeight()) < 1e-4;
    }

    private static boolean endpointsNearlyEqual(
            ResizeCalculator.LineEndpoints a,
            ResizeCalculator.LineEndpoints b) {
        return Math.abs(a.x1() - b.x1()) < 1e-4
                && Math.abs(a.y1() - b.y1()) < 1e-4
                && Math.abs(a.x2() - b.x2()) < 1e-4
                && Math.abs(a.y2() - b.y2()) < 1e-4;
    }
}
