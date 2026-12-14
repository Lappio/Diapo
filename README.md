<div align="center">

![SlideShow banner](./assets/banner.jpg)

# SlideShow

**A zero-runtime-dependency Java 25 desktop presentation studio built with Swing, Java2D, and clean MVC architecture.**

**English** · [简体中文](./README_ZH.md)

[![License: MIT](https://img.shields.io/badge/License-MIT-emerald.svg)](./LICENSE)
[![Java 25](https://img.shields.io/badge/Java-25-2563EB.svg)](https://openjdk.org/)
[![Runtime Deps: 0](https://img.shields.io/badge/Runtime%20Dependencies-0-0EA5E9.svg)](./pom.xml)
[![Tests: 72 Passing](https://img.shields.io/badge/JUnit%205-72%20Passing-16A34A.svg)](#development--testing)
[![Co-Created with Antigravity](https://img.shields.io/badge/Co--Created%20with-Antigravity-6366F1.svg)](#co-creation--credits)

*Create, edit, save, export, and present rich multi-slide decks on any machine with JDK 25 — no external GUI frameworks or runtime libraries required.*
*Engineered with a unified rendering pipeline, state-ID undo/redo history, inline CJK/Latin typography, and hardened ZIP+XML `.ssp` packaging.*

</div>

---

## Why This Project?

Desktop presentation tools often conflate data models, canvas rendering, and Swing widget state into fragile monoliths. **SlideShow** demonstrates how to build a clean, responsive, PowerPoint-inspired desktop studio using pure JDK 25 (`java.base`, `java.desktop`, `java.xml`):

- **Zero Runtime Dependencies**: Only JUnit 5 is pulled in `<scope>test</scope>` via Maven; the packaged executable JAR runs standalone anywhere Java 25 is installed.
- **Pixel-Consistent Unified Rendering**: The editor canvas, sidebar thumbnails, fullscreen player, and 1920×1080 PNG exporter all share a single `SlideRenderer` over a canonical `960 × 540` 16:9 logical canvas.
- **Engineered for Reliability**: Transient `DragSession` previews prevent model corruption during drags, monotonic state IDs guarantee exact dirty-state tracking across undo/redo branches, and `.ssp` persistence uses atomic file replacement plus XXE/ZIP-bomb defenses.

---

## Architecture

SlideShow follows a layered **MVC + Unified Renderer + Editor Session** architecture with zero `javax.swing` or `Graphics2D` dependencies inside the domain model.

```mermaid
flowchart TD
    subgraph View["View Layer (com.slideshow.view)"]
        MF["MainFrame (3-Pane JSplitPane)"]
        ACT["ActionRegistry / MenuBar / ToolBar"]
        SL["SlideListPanel (Thumbnails)"]
        SC["SlideCanvasPanel + EditorOverlayRenderer"]
        PI["PropertyInspectorPanel"]
        FP["FullScreenPlayerFrame"]
    end

    subgraph Control["Controller & Command Layer"]
        AC["AppController (EDT + SwingWorker)"]
        CT["CanvasTool State Machine"]
        CM["CommandManager (Monotonic State-ID Stack)"]
    end

    subgraph Editor["Editor Session Layer (com.slideshow.editor)"]
        DS["DocumentSession"]
        SEL["SelectionModel"]
        DRG["DragSession (Transient Preview)"]
        CLP["ClipboardModel"]
    end

    subgraph RenderGeo["Render & Geometry Layer"]
        SR["SlideRenderer (Text / Shape / Image)"]
        VT["ViewportTransform / HitTester / ResizeCalculator"]
    end

    subgraph Model["Pure Domain Model (com.slideshow.model)"]
        PR["Presentation -> Slide -> SlideElement"]
        MS["MediaStore (SHA-256 Dedup Cache)"]
    end

    subgraph IO["Persistence & Export (com.slideshow.io)"]
        SSP["SspZipXmlStorage (.ssp Safe Atomic IO)"]
        PNG["PngExporter (1920x1080)"]
    end

    View -->|"Actions / Pointer Events"| Control
    Control -->|"Session & Preview"| Editor
    Control -->|"Reversible Commands"| Model
    Control -->|"Async Snapshots"| IO
    View -->|"Unified Render"| RenderGeo
    IO -->|"Export Reuses"| SR
    IO -->|"Read / Write"| Model
    RenderGeo -->|"Read-Only"| Model
    Model -.->|"Observer Events"| View
    Editor -.->|"Session Events"| View
```

### Package Overview & Design Patterns

| Package | Responsibility | Key Classes |
| :--- | :--- | :--- |
| `com.slideshow.model` | Pure domain data & resource pool (zero Swing/Graphics2D imports) | `Presentation`, `Slide`, `TextElement`, `ShapeElement`, `LineElement`, `ImageElement`, `MediaStore`, `ElementFactory` |
| `com.slideshow.geometry` | `960×540` coordinate transforms, screen-space hit testing & resizing | `ViewportTransform`, `HitTester`, `ResizeHandle`, `ResizeCalculator` |
| `com.slideshow.render` | Unified Java2D rendering engine shared across all 4 outputs | `SlideRenderer`, `RenderContext`, `TextRenderer`, `ShapeRenderer`, `ImageRenderer`, `EditorOverlayRenderer` |
| `com.slideshow.editor` | Document lifecycle, selection, transient drag preview & clipboard | `DocumentSession`, `SelectionModel`, `DragSession`, `ClipboardModel` |
| `com.slideshow.command` | Reversible edit commands & monotonic state-ID undo/redo stack | `Command`, `CommandManager`, GroupCommand |
| `com.slideshow.controller` | Interactive tool state machine & async `SwingWorker` coordinator | `AppController`, `CanvasTool`, `SelectTool`, `DrawShapeTool`, `InsertTextTool` |
| `com.slideshow.io` | Hardened `.ssp` (ZIP+XML) persistence & high-res PNG export | `PresentationStorage`, `SspZipXmlStorage`, `StorageException`, `PngExporter` |
| `com.slideshow.view` | PowerPoint-style Swing workspace & fullscreen stage player | `MainFrame`, `ActionRegistry`, `SlideCanvasPanel`, `SlideListPanel`, `PropertyInspectorPanel`, `FullScreenPlayerFrame` |

**Patterns Applied**: **MVC** (layered separation), **Command** (grouped reversible edits + monotonic state-ID dirty tracking), **State** (canvas pointer tools), **Observer** (synchronized canvas/thumbnail/inspector/action updates), **Strategy** (`PresentationStorage`), **Prototype** (`snapshotCopy()` vs `duplicateWithNewId()`), and **Simple Factory** (`ElementFactory`).

---

## Core Features

### Start screen

Launch without a file to create a blank deck, browse seven editable templates or open a recent `.ssp` file. Use the star to keep favorites and **Ctrl+F** (**⌘F** on macOS) to search by name or folder. Removing a recent item only removes the shortcut. History is local to `~/.slideshow/recent.properties`.

Select **开始** on the editor toolbar to return home. **返回编辑** resumes the current deck with its undo history intact. Passing a file on the command line opens it directly.

![SlideShow start screen](./assets/start-screen.png)

### Slide Authoring & Layout
- **Recovery**: Every 30 seconds, changes (including unfinished inline text) are saved to a separate recovery copy under `~/.slideshow/recovery/`. Your original file is untouched. After an interruption, start without a file argument, choose Restore (恢复), then Save As. Saving or explicitly discarding the changes retires the copy.
- **Multi-selection**: Drag from empty space to select intersecting elements. Move, nudge, copy, paste or delete the selection in one undoable step. Images travel with the clipboard across decks.
- **Smart alignment**: Drag near slide or object edges and centers to snap within four screen pixels. Pink guides appear only in the editor. Use the inspector’s six alignment buttons to align objects within the selection.
- **Multi-Slide Management**: Always enforces `≥ 1` slide; supports creating blank slides (`Ctrl+M`), duplicating, deleting (with last-slide guard), reordering (up/down), and customizing slide backgrounds with live cached thumbnails.
- **Rich Text & Inline Editing**: Double-click any text box to edit inline via `JTextArea` (`Ctrl+Enter` or focus-loss commits; `Esc` cancels with zero history mutation; editing shortcuts are isolated from canvas actions). Rendered with Java2D `AttributedString` + `LineBreakMeasurer` + `TextLayout` supporting CJK/Latin wrapping, `\n` paragraphs, font family & size (`12–96`), color, **5 styles** (Normal, Bold, Italic, Underline, Strikethrough), and Left/Center/Right alignment.
- **Vector Shapes & Independent Lines**: Draw **Rectangles**, **Circles** (1:1 aspect constrained), **Ellipses**, and **Lines** with live drag previews. Configure independent fill color (or transparent), stroke color (or none), stroke width (`1–12`), and **4 stroke styles** (`SOLID`, `DASHED`, `DOTTED`, `DASH_DOT`).
- **Embedded Images & Deduplication**: Insert PNG/JPG/GIF (first frame)/BMP images. `MediaStore` deduplicates raw bytes via **SHA-256**, enforces a `4096 × 4096` decoded pixel cap, retains deleted assets for instant undo, and automatically prunes unreferenced media on save.
- **Precision Selection, Resizing & Layering**: Screen-space 6 px hit tolerance (`6.0 / zoomScale`) for thin/diagonal lines; 8-handle box resizing & 2-endpoint line dragging with reverse-drag flipping, minimum size protection, and `Shift` aspect-ratio locking for images; Z-order layering (front/forward/backward/back), clipboard copy/paste, arrow-key nudging, alignment grid, and `25%–250%` canvas zoom.

### Fullscreen Presentation & Export
- **Fullscreen Player (`F5` / `Shift+F5`)**: Pure-black 16:9 letterboxed stage with keyboard navigation, left-click advance, right-click jump menu, boundary toast, and an auto-hiding translucent control bar.
- **High-Resolution PNG Export**: Export the current slide or the entire deck to clean `1920 × 1080` PNG images with zero editor overlays. If files already exist, choose overwrite, skip or cancel before batch export.

---

## Quick Start

### Option 1: Send to Your AI Agent (Recommended)

Copy and paste this prompt directly to **Antigravity**, **Claude Code**, or **Codex**:

```text
Please install and set up SlideShow from https://github.com/Lappio/SlideShow on my machine:
1. Clone the repo (or update it if it already exists), verify JDK 25 and Maven 3.9+ are available, build the executable JAR, and run `mvn test` to confirm all 72 JUnit 5 tests pass.
2. Preview any local environment or configuration changes first and ask for my confirmation before modifying global system settings.
3. Launch the built JAR with `samples/demo.ssp` (or show me the exact command to run it) once verified.
```

### Option 2: Run Prebuilt Release JAR (Fastest)

1. Ensure **JDK 25** is installed (`java -version`).
2. Download `slideshow-1.0.0.jar` (and optionally `demo.ssp`) from [GitHub Releases](https://github.com/Lappio/SlideShow/releases).
3. Launch directly:

```bash
# Show the start screen
java -jar slideshow-1.0.0.jar

# Or open the 3-slide sample deck
java -jar slideshow-1.0.0.jar demo.ssp
```

### Option 3: Build from Source

**Prerequisites**: JDK 25 + Apache Maven 3.9+

```bash
git clone https://github.com/Lappio/SlideShow.git
cd SlideShow

# Run all 72 JUnit 5 unit & integration tests
mvn test

# Package standalone executable JAR -> target/slideshow-1.0.0.jar
mvn package

# Start screen and template gallery
java -jar target/slideshow-1.0.0.jar

# Or open the 3-slide demo directly
java -jar target/slideshow-1.0.0.jar samples/demo.ssp
```

---

## Keyboard Shortcuts

### Editor Mode
| Shortcut | Action |
| :--- | :--- |
| `Ctrl+N` / `Ctrl+O` / `Ctrl+S` | New / Open / Save `.ssp` presentation |
| `Ctrl+M` | Insert new blank slide after current slide |
| `Ctrl+Z` / `Ctrl+Y` | Undo / Redo (with descriptive command labels) |
| `Shift+click` / `Shift+drag` | Toggle an element / extend the selection from empty space |
| `Ctrl+A` (`⌘A` on macOS) | Select all elements on the focused canvas |
| `Alt+drag` (`Option` on macOS) | Temporarily bypass snapping |
| `Ctrl+C` / `Ctrl+V` / `Delete` | Copy / Paste / Delete selected elements |
| `Arrow Keys` / `Shift + Arrow` | Nudge selected element by `1` / `10` logical units |
| `Shift + Drag Image Handle` | Lock original image aspect ratio while resizing |
| `Double-click Text Box` | Inline edit (`Ctrl+Enter` or blur commits; `Esc` cancels) |
| `Esc` | Cancel drag preview, cancel inline edit, or switch to Select tool |
| `F5` / `Shift+F5` | Start fullscreen playback from Slide 1 / Current Slide |

### Fullscreen Mode
| Input | Action |
| :--- | :--- |
| `→` / `↓` / `Space` / `Enter` / `PageDown` / `Left-Click` | Next slide |
| `←` / `↑` / `PageUp` | Previous slide |
| `Home` / `End` | Jump to first / last slide |
| `Right-Click` | Context menu (Prev, Next, Jump to Slide, Exit) |
| `Esc` | Exit fullscreen playback |

---

## `.ssp` File Format & Security Model

A `.ssp` file is a portable UTF-8 ZIP archive:

```text
deck.ssp (ZIP)
├── presentation.xml          # Format v1.0 metadata, 960x540 dimensions, slides & elements
└── media/
    └── <sha256-16>.png       # Deduplicated, referenced-only embedded image assets
```

**Built-in Reliability & Security Defenses**:
- **Atomic Save**: Writes to a same-directory `.tmp` file, flushes & closes, then atomically replaces the target (`ATOMIC_MOVE` with `REPLACE_EXISTING` fallback). Failures clean up `.tmp` and preserve the original file.
- **XXE Protection**: Enables `XMLConstants.FEATURE_SECURE_PROCESSING`, sets `disallow-doctype-decl=true`, and clears `ACCESS_EXTERNAL_DTD` / `ACCESS_EXTERNAL_SCHEMA`.
- **ZIP Bomb & Path Traversal Protection**: Pure in-memory streaming decompression with strict entry whitelist (`presentation.xml` and single-level `media/*`), blocking `..`, drive letters, and absolute paths, capped at `500` entries, `20 MiB` per entry, and `100 MiB` total uncompressed bytes. Saves enforce the same limits before replacing the original (up to 499 distinct images plus the XML).
- **Graceful Degradation**: Validates schema version and finite/non-negative bounds; missing referenced media triggers a non-fatal warning and renders a clean placeholder instead of crashing.

---

## Troubleshooting

- **`mvn` command not found**: Install [Apache Maven 3.9+](https://maven.apache.org/download.cgi) and add its `bin` folder to `PATH`, or open `pom.xml` directly in IntelliJ IDEA / Eclipse / VS Code to use the IDE's bundled Maven.
- **Unsupported class file major version / Java version error**: Verify `java -version` reports **JDK 25**. This project targets `--release 25`.
- **Missing font on Linux/macOS**: If a `.ssp` deck references a Windows font (e.g. `Microsoft YaHei`) unavailable on another OS, `TextRenderer` automatically falls back to Java's logical `SansSerif` font without throwing errors.

---

## Development & Testing

Run the complete automated JUnit 5 suite (`mvn test` — **72 tests across 13 test classes**):

| Test Suite | Tests | Coverage |
| :--- | :---: | :--- |
| `ModelGeometryTest` | 14 | `ViewportTransform` round-trips, screen-space line hit tolerance, reverse-drag resize, aspect locks, copy semantics, last-slide guard |
| `StartScreenTest` | 5 | Template round-trips, recent files, favorites, search, recovery and resuming edits |
| `EditorStabilityTest` | 8 | Queued saves, loading during edits, recovery, media transfer, ZIP limits and PNG conflicts |
| `CommandHistoryTest` | 11 | Batched edits and rollback, snapping, undo/redo, monotonic state-ID dirty branching, async `markSaved(oldStateId)`, drag cancellation |
| `SspSecurityTest` | 6 | Corrupt ZIP, XXE/DTD rejection, path traversal (`../`), ZIP bomb limits, invalid version/bounds, missing media placeholder |
| `TextLayoutRenderTest` | 7 | Layout reuse across edits and zoom, CJK/Latin wrapping, empty/long text, multi-line `\n`, 5 text styles, missing font fallback |
| `FullScreenPlayerTest` | 4 | Index clamping, black-stage letterboxing, live EDT navigation, `samples/demo.ssp` zero-warning load |
| `MediaStoreLifecycleTest` | 4 | SHA-256 deduplication, undo asset retention, referenced-only GC, max pixel guard |
| `RenderCacheTest` | 1 | Cache hits, least-recently-used eviction and invalidation |
| `RenderConsistencyTest` | 3 | Unified `SlideRenderer` output across thumbnail, edit, fullscreen, and export modes |
| `SspStorageTest` | 3 | Multi-slide `.ssp` round-trip fidelity, atomic overwrite safety, orphan media pruning |
| `UiIntegrationTest` | 4 | `AppController` flows, 3-pane layout & inspector switching, inline edit shortcut isolation, sidebar layout bounds and incremental updates |
| `PngExportTest` | 2 | Single-slide & multi-slide PNG export dimensions and content verification |

### Project Structure

```text
SlideShow/
├── pom.xml                         # Maven build (JDK 25, JUnit 5 test-only, executable JAR)
├── LICENSE                         # MIT License
├── README.md / README_ZH.md        # Bilingual documentation
├── assets/                         # Project banner and UI screenshots
├── samples/demo.ssp                # Built-in 3-slide showcase deck
└── src/
    ├── main/java/com/slideshow/
    │   ├── Main.java               # EDT entry point
    │   ├── model/                  # Pure domain entities & MediaStore
    │   ├── geometry/               # ViewportTransform, HitTester, ResizeCalculator
    │   ├── render/                 # Unified SlideRenderer & EditorOverlayRenderer
    │   ├── editor/                 # DocumentSession, SelectionModel, DragSession, ClipboardModel
    │   ├── command/                # CommandManager & grouped reversible commands
    │   ├── controller/             # AppController & CanvasTool state machine
    │   ├── io/                     # SspZipXmlStorage & PngExporter
    │   └── view/                   # Swing 3-pane editor & FullScreenPlayerFrame
    └── test/java/com/slideshow/    # 13 JUnit 5 test classes (72 tests)
```

---

## Co-Creation & Credits

- **Author & Architecture**: [@Lappio](https://github.com/Lappio)
- **AI Co-Author**: **Antigravity** — collaborated on architecture design, multi-agent implementation, security hardening, JUnit 5 testing, and documentation.

---

## License

Released under the [MIT License](./LICENSE).
