<div align="center">

![SlideShow banner](./assets/banner.jpg)

# SlideShow

**A zero-runtime-dependency Java 25 desktop presentation studio built with Swing, Java2D, and clean MVC architecture.**

**English** · [简体中文](./README_ZH.md)

[![License: MIT](https://img.shields.io/badge/License-MIT-emerald.svg)](./LICENSE)
[![Java 25](https://img.shields.io/badge/Java-25-2563EB.svg)](https://openjdk.org/)
[![Runtime Deps: 0](https://img.shields.io/badge/Runtime%20Dependencies-0-0EA5E9.svg)](./pom.xml)
[![Tests: 72 Passing](https://img.shields.io/badge/JUnit%205-72%20Passing-16A34A.svg)](#development--testing)
[![Co-Created with Antigravity & Codex](https://img.shields.io/badge/Co--Created%20with-Antigravity%20%26%20Codex-6366F1.svg)](#co-creation--credits)

*Create, edit, recover, export, and present rich multi-slide decks on any machine with JDK 25 — no external GUI frameworks or runtime libraries required.*
*Featuring a modern start screen with 7 editable templates, multi-selection & smart alignment, 30-second auto-recovery, LRU-cached thousand-slide rendering, and hardened ZIP+XML `.ssp` packaging.*

</div>

---

## Why This Project?

Desktop presentation tools often conflate data models, canvas rendering, and Swing widget state into fragile monoliths. **SlideShow** demonstrates how to build a clean, responsive, modern desktop studio using pure JDK 25 (`java.base`, `java.desktop`, `java.xml`):

- **Zero Runtime Dependencies**: Only JUnit 5 is pulled in `<scope>test</scope>` via Maven; the packaged executable JAR runs standalone anywhere Java 25 is installed.
- **Pixel-Consistent Unified Rendering**: The editor canvas, sidebar thumbnails, fullscreen player, and `1920 × 1080` PNG exporter all share a single `SlideRenderer` over a canonical `960 × 540` 16:9 logical canvas.
- **Modern Authoring Ergonomics**: Start screen with 7 fully editable vector templates, marquee multi-selection, 4 px smart alignment guides, cross-deck image copy/paste, and inline CJK/Latin text editing.
- **Engineered for Reliability & Scale**: Batched command notifications (`Presentation.runBatched`), LRU `RenderCache` for text layouts and incremental thousand-slide sidebars, 30-second crash recovery autosaves, monotonic state-ID undo/redo tracking, and atomic `.ssp` persistence with XXE/ZIP-bomb defenses.

---

## Architecture

SlideShow follows a layered **MVC + Unified Renderer + Editor Session** architecture with zero `javax.swing` or `Graphics2D` dependencies inside the domain model.

```mermaid
flowchart TD
    subgraph View["View Layer (com.slideshow.view)"]
        ST["StartPanel (Home & 7 Templates)"]
        MF["MainFrame (3-Pane JSplitPane + FlatButton)"]
        SL["SlideListPanel (Incremental Cached Thumbnails)"]
        SC["SlideCanvasPanel + EditorOverlayRenderer"]
        PI["PropertyInspectorPanel (Styles & 6 Alignments)"]
        FP["FullScreenPlayerFrame"]
    end

    subgraph Control["Controller & Command Layer"]
        AC["AppController (EDT + Serialized SwingWorker)"]
        CT["CanvasTool State Machine"]
        CM["CommandManager + GroupCommand (State-ID Stack)"]
    end

    subgraph Editor["Editor Session Layer (com.slideshow.editor)"]
        DS["DocumentSession / RecentDocuments"]
        SEL["SelectionModel (Multi-Select) / DragSession"]
        REC["RecoveryManager (30s Autosave) / ClipboardModel"]
    end

    subgraph RenderGeo["Render & Geometry Layer"]
        SR["SlideRenderer + RenderCache (LRU)"]
        VT["ViewportTransform / HitTester / Alignment / ResizeCalculator"]
    end

    subgraph Model["Pure Domain Model (com.slideshow.model)"]
        PR["Presentation (Batched Events) -> Slide -> SlideElement"]
        MS["MediaStore (SHA-256 Dedup) / DeckTemplate"]
    end

    subgraph IO["Persistence & Export (com.slideshow.io)"]
        SSP["SspZipXmlStorage (.ssp Atomic IO & Limits)"]
        PNG["PngExporter (1920x1080 + Collision Guard)"]
    end

    View -->|"Actions / Pointer Events"| Control
    Control -->|"Session & Preview"| Editor
    Control -->|"Batched Reversible Commands"| Model
    Control -->|"Async Snapshots"| IO
    View -->|"Unified Cached Render"| RenderGeo
    IO -->|"Export Reuses"| SR
    IO -->|"Read / Write"| Model
    RenderGeo -->|"Read-Only"| Model
    Model -.->|"Observer Events"| View
    Editor -.->|"Session Events"| View
```

### Package Overview & Design Patterns

| Package | Responsibility | Key Classes |
| :--- | :--- | :--- |
| `com.slideshow.model` | Pure domain data, editable templates & resource pool (zero Swing/Graphics2D imports) | `Presentation`, `Slide`, `TextElement`, `ShapeElement`, `LineElement`, `ImageElement`, `MediaStore`, `ElementFactory`, `DeckTemplate` |
| `com.slideshow.geometry` | `960×540` coordinate transforms, hit testing, resizing & smart snapping/alignment | `ViewportTransform`, `HitTester`, `ResizeHandle`, `ResizeCalculator`, `Alignment` |
| `com.slideshow.render` | Unified Java2D rendering engine & LRU layout/thumbnail cache shared across all 4 outputs | `SlideRenderer`, `RenderContext`, `RenderCache`, `TextRenderer`, `ShapeRenderer`, `ImageRenderer`, `EditorOverlayRenderer` |
| `com.slideshow.editor` | Document lifecycle, multi-selection, drag preview, cross-deck clipboard, recents & recovery | `DocumentSession`, `SelectionModel`, `DragSession`, `ClipboardModel`, `RecentDocuments`, `RecoveryManager` |
| `com.slideshow.command` | Reversible single/batched edit commands & monotonic state-ID undo/redo stack | `Command`, `GroupCommand`, `CommandManager` |
| `com.slideshow.controller` | Interactive tool state machine & serialized async `SwingWorker` coordinator | `AppController`, `CanvasTool`, `SelectTool`, `DrawShapeTool`, `InsertTextTool` |
| `com.slideshow.io` | Hardened `.ssp` (ZIP+XML) persistence & high-res PNG export with collision handling | `PresentationStorage`, `SspZipXmlStorage`, `StorageException`, `PngExporter` |
| `com.slideshow.view` | Start screen, refreshed 3-pane Swing workspace & fullscreen stage player | `StartPanel`, `MainFrame`, `FlatButton`, `ActionRegistry`, `SlideCanvasPanel`, `SlideListPanel`, `PropertyInspectorPanel`, `FullScreenPlayerFrame` |

**Patterns Applied**: **MVC** (layered separation), **Command & Composite** (single/grouped reversible edits + monotonic state-ID dirty tracking), **State** (canvas pointer tools), **Observer** (batched model & session updates across canvas/thumbnails/inspector/actions), **Strategy** (`PresentationStorage`), **Prototype** (`snapshotCopy()` vs `duplicateWithNewId()`), and **Simple Factory** (`ElementFactory`, `DeckTemplate`).

---

## Core Features

### Start Screen & 7 Editable Templates

Launch without a file argument to open the start screen: create a blank deck, pick from **7 fully editable built-in templates** (*Proposal, Quarterly Report, Class Notes, Research Study, Product Launch, Portfolio, Event Plan*), or reopen a recent `.ssp` file. Star documents to keep favorites and press **Ctrl+F** (**⌘F** on macOS) to filter by filename or folder. Removing an entry only clears the shortcut in `~/.slideshow/recent.properties`.

Click **开始** on the editor toolbar to return home at any time, and click **返回编辑** to resume your active deck with its undo history intact. Passing a `.ssp` path on the command line still opens the deck directly.

| Start Screen | Template Gallery (7 Editable Themes) |
| :---: | :---: |
| ![SlideShow start screen](./assets/start-screen.png) | ![SlideShow template gallery](./assets/template-gallery.png) |

### Refreshed 3-Pane Editor Workspace

![SlideShow editor workspace](./assets/editor-workspace.png)

- **Multi-Selection & Cross-Deck Clipboard**: Drag from empty canvas space to marquee-select intersecting elements, toggle with `Shift+click`, extend with `Shift+drag`, or press `Ctrl+A` (`⌘A` on macOS). Move, nudge, copy, paste, or delete the entire selection in a single undoable step. Copied images automatically transfer their underlying media bytes across decks.
- **Smart Alignment & Snapping**: Dragging elements or selections within 4 screen pixels of slide or sibling edges/centers snaps automatically with editor-only pink guide lines (hold `Alt` / `Option` to temporarily bypass snapping). Use the inspector's 6 alignment buttons to align elements within a multi-selection.
- **30-Second Auto-Recovery**: Every 30 seconds, unsaved edits (including unfinished inline text) are written to an isolated recovery copy under `~/.slideshow/recovery/` without modifying your original file. After an unexpected exit, start without a file argument, choose **恢复 (Restore)**, and save. Normal saves or explicit discards clean up the recovery copy automatically.
- **Batched Updates & Thousand-Slide Performance**: Multi-element edits run inside `Presentation.runBatched(...)` to coalesce listener notifications into a single UI pass. An LRU `RenderCache` caches measured text layouts (`TextRenderer`) and slide thumbnails while `SlideListPanel` applies incremental updates smoothly even on 1,000-slide presentations.
- **Multi-Slide Management**: Always enforces `≥ 1` slide; supports creating blank slides (`Ctrl+M`), duplicating, deleting (with last-slide guard), reordering (up/down), and customizing slide backgrounds.
- **Rich Text & Inline Editing**: Double-click any text box to edit inline via `JTextArea` (`Ctrl+Enter` or blur commits; `Esc` cancels with zero history mutation; editing shortcuts are isolated from canvas actions). Rendered with Java2D `AttributedString` + `LineBreakMeasurer` + `TextLayout` supporting CJK/Latin wrapping, `\n` paragraphs, font family & size (`12–96`), color, **5 styles** (Normal, Bold, Italic, Underline, Strikethrough), and Left/Center/Right alignment.
- **Vector Shapes & Independent Lines**: Draw **Rectangles**, **Circles** (1:1 aspect constrained), **Ellipses**, and **Lines** with live drag previews. Configure independent fill color (or transparent), stroke color (or none), stroke width (`1–12`), and **4 stroke styles** (`SOLID`, `DASHED`, `DOTTED`, `DASH_DOT`).
- **Embedded Images & Deduplication**: Insert PNG/JPG/GIF (first frame)/BMP images. `MediaStore` deduplicates raw bytes via **SHA-256**, enforces a `4096 × 4096` decoded pixel cap, retains deleted assets for instant undo, and automatically prunes unreferenced media on save.
- **Precision Manipulation**: Screen-space 6 px hit tolerance (`6.0 / zoomScale`) for thin/diagonal lines; 8-handle box resizing & 2-endpoint line dragging with reverse-drag flipping, minimum size protection, and `Shift` aspect-ratio locking for images; Z-order layering, arrow-key nudging, alignment grid, and `25%–250%` canvas zoom.

### Fullscreen Presentation & Export
- **Fullscreen Player (`F5` / `Shift+F5`)**: Pure-black 16:9 letterboxed stage with keyboard navigation, left-click advance, right-click jump menu, boundary toast, and an auto-hiding translucent control bar.
- **High-Resolution PNG Export**: Export the current slide or the entire deck to clean `1920 × 1080` PNG images with zero editor overlays. If target files already exist, choose overwrite, skip, or cancel before batch export.

### Built-In 8-Slide Showcase Demo (`samples/demo.ssp`)

The repository ships with a handcrafted **8-slide showcase deck** (`samples/demo.ssp`) covering the cover hero, feature overview, an editable MVC architecture diagram, vector shapes & 4 stroke styles & smart snapping, CJK/Latin typography & 5 text styles, an embedded 2× metrics dashboard PNG, a dark reliability slide with a live-rendered 7-template gallery PNG, and a shortcut cheat-sheet closing slide:

![SlideShow 8-slide demo preview](./assets/demo-preview.png)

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
# Show the start screen and 7 editable templates
java -jar slideshow-1.0.0.jar

# Or open the 8-slide sample deck directly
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

# Open the start screen and template gallery
java -jar target/slideshow-1.0.0.jar

# Or open the 8-slide showcase demo directly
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
| `Shift+click` / `Shift+drag` | Toggle an element / extend marquee selection from empty space |
| `Ctrl+A` (`⌘A` on macOS) | Select all elements on the focused canvas |
| `Ctrl+F` (`⌘F` on macOS) | Search recent decks by name or folder on the start screen |
| `Alt+drag` (`Option` on macOS) | Temporarily bypass smart snapping |
| `Ctrl+C` / `Ctrl+V` / `Delete` | Copy / Paste (cross-deck supported) / Delete selected elements |
| `Arrow Keys` / `Shift + Arrow` | Nudge selected elements by `1` / `10` logical units |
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
- **Atomic & Serialized Save**: Queues saves cleanly, writes to a same-directory `.tmp` file, flushes & closes, then atomically replaces the target (`ATOMIC_MOVE` with `REPLACE_EXISTING` fallback). Failures clean up `.tmp` and preserve the original file.
- **XXE Protection**: Enables `XMLConstants.FEATURE_SECURE_PROCESSING`, sets `disallow-doctype-decl=true`, and clears `ACCESS_EXTERNAL_DTD` / `ACCESS_EXTERNAL_SCHEMA`.
- **ZIP Bomb & Path Traversal Protection**: Pure in-memory streaming decompression with strict entry whitelist (`presentation.xml` and single-level `media/*`), blocking `..`, drive letters, and absolute paths, capped at `500` entries, `20 MiB` per entry, and `100 MiB` total uncompressed bytes. Saves enforce the same limits before replacing the original (up to 499 distinct images plus the XML).
- **Graceful Degradation**: Validates schema version and finite/non-negative bounds; missing referenced media triggers a non-fatal warning and renders a clean placeholder instead of crashing.

---

## Troubleshooting

- **`mvn` command not found**: Install [Apache Maven 3.9+](https://maven.apache.org/download.cgi) and add its `bin` folder to `PATH`, or open `pom.xml` directly in IntelliJ IDEA / Eclipse / VS Code to use the IDE's bundled Maven.
- **Unsupported class file major version / Java version error**: Verify `java -version` and `mvn -version` report **JDK 25**. This project targets `--release 25`.
- **Missing font on Linux/macOS**: If a `.ssp` deck references a Windows font (e.g. `Microsoft YaHei`) unavailable on another OS, `TextRenderer` automatically falls back to Java's logical `SansSerif` font without throwing errors.

---

## Development & Testing

Run the complete automated JUnit 5 suite (`mvn test` — **72 tests across 13 test classes**):

| Test Suite | Tests | Coverage |
| :--- | :---: | :--- |
| `ModelGeometryTest` | 14 | `ViewportTransform` round-trips, screen-space line hit tolerance, reverse-drag resize, aspect locks, copy semantics, last-slide guard |
| `CommandHistoryTest` | 11 | Batched edits and rollback, snapping, undo/redo, monotonic state-ID dirty branching, async `markSaved(oldStateId)`, drag cancellation |
| `EditorStabilityTest` | 8 | Queued saves, loading during edits, recovery, cross-deck media transfer, ZIP limits, and PNG collision handling |
| `TextLayoutRenderTest` | 7 | Layout cache reuse across edits/zoom, CJK/Latin wrapping, empty/long text, multi-line `\n`, 5 text styles, missing font fallback |
| `SspSecurityTest` | 6 | Corrupt ZIP, XXE/DTD rejection, path traversal (`../`), ZIP bomb limits, invalid version/bounds, missing media placeholder |
| `StartScreenTest` | 5 | Template round-trips, recent files, favorites, search, recovery, and resuming edits |
| `FullScreenPlayerTest` | 4 | Index clamping, black-stage letterboxing, live EDT navigation, 8-slide `samples/demo.ssp` zero-warning load |
| `MediaStoreLifecycleTest` | 4 | SHA-256 deduplication, undo asset retention, referenced-only GC, max pixel guard |
| `UiIntegrationTest` | 4 | `AppController` flows, 3-pane layout & inspector switching, inline edit shortcut isolation, sidebar bounds & incremental 1,000-slide updates |
| `RenderConsistencyTest` | 3 | Unified `SlideRenderer` output across thumbnail, edit, fullscreen, and export modes |
| `SspStorageTest` | 3 | Multi-slide `.ssp` round-trip fidelity, atomic overwrite safety, orphan media pruning |
| `PngExportTest` | 2 | Single-slide & multi-slide PNG export dimensions and content verification |
| `RenderCacheTest` | 1 | LRU cache hits, eviction, and invalidation |

### Project Structure

```text
SlideShow/
├── pom.xml                         # Maven build (JDK 25, JUnit 5 test-only, executable JAR)
├── LICENSE                         # MIT License
├── README.md / README_ZH.md        # Bilingual documentation
├── assets/                         # Project banner, UI screenshots & demo preview
├── samples/demo.ssp                # Built-in 8-slide showcase deck (2 embedded PNGs)
└── src/
    ├── main/
    │   ├── java/com/slideshow/
    │   │   ├── Main.java           # EDT entry point & app icon setup
    │   │   ├── model/              # Pure domain entities, MediaStore & DeckTemplate
    │   │   ├── geometry/           # ViewportTransform, HitTester, ResizeCalculator, Alignment
    │   │   ├── render/             # Unified SlideRenderer, RenderCache & EditorOverlayRenderer
    │   │   ├── editor/             # DocumentSession, SelectionModel, DragSession, RecoveryManager
    │   │   ├── command/            # CommandManager, GroupCommand & reversible commands
    │   │   ├── controller/         # AppController & CanvasTool state machine
    │   │   ├── io/                 # SspZipXmlStorage & PngExporter
    │   │   └── view/               # StartPanel, refreshed 3-pane editor & FullScreenPlayerFrame
    │   └── resources/com/slideshow/# Bundled application icon
    └── test/java/com/slideshow/    # 13 JUnit 5 test classes (72 tests)
```

---

## Co-Creation & Credits

- **Author & Architecture**: [@Lappio](https://github.com/Lappio)
- **AI Co-Authors**:
  - **Antigravity** ([@antigravity-google-bot](https://github.com/antigravity-google-bot)) — collaborated on layered MVC architecture, unified Java2D renderer, `.ssp` security hardening, JUnit 5 test foundation, 8-slide showcase demo, and bilingual documentation.
  - **Codex** ([@codex](https://github.com/codex)) — collaborated on 30-second recovery autosaves, multi-selection & smart alignment, start screen & 7 editable templates, refreshed editor UI & app icon, and batched/cached thousand-slide performance optimizations.

---

## License

Released under the [MIT License](./LICENSE).
