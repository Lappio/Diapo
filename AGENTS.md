# Repository Guidelines

## Project Structure

Diapo (package `com.slideshow`) is a Java 25 desktop presentation editor and player. Start at `src/main/java/com/slideshow/Main.java`. Under `com.slideshow`:

- `model/` holds presentation data. Keep transient state such as selections and drags in `editor/`.
- `view/` contains Swing components. Route user actions through `controller/` and implement undoable edits in `command/`.
- `geometry/` handles coordinate transforms and hit testing. Use the shared Java2D renderer in `render/` for the editor, player, and PNG export.
- `io/` handles ZIP/XML decks (`.ssp`) and PNG export.

Tests live in `src/test/java/com/slideshow/`. Use `samples/demo.ssp` for manual checks. The README banner is in `assets/`.

## Build, Test, and Run

Run these commands from the repository root with JDK 25 and Maven 3.9+. Check `mvn -version` to confirm Maven uses the intended JDK.

- `mvn test` runs the JUnit 5 suite.
- `mvn -Dtest=CommandHistoryTest test` runs one test class.
- `mvn package` compiles, tests, and builds the executable JAR in `target/`.
- `java -jar target/slideshow-1.0.0.jar samples/demo.ssp` opens the demo. Omit the file argument to open the start screen.

## Coding Style and Naming

Use four spaces, same-line opening braces, and explicit imports. Use PascalCase for types, lowerCamelCase for methods and variables, and UPPER_SNAKE_CASE for constants. Follow role-based names such as `MoveElementCommand` and `SelectTool`. No formatter or linter is configured.

Keep runtime code dependency-free. Update Swing components on the event dispatch thread.

## Testing Guidelines

Name classes `*Test` and describe expected behavior in test method names. Cover execute, undo, and redo for new commands. Use JUnit’s `@TempDir` for file tests. No numeric coverage threshold is configured.

Some UI and fullscreen tests skip in headless environments. For visual changes, run the suite on a desktop and compare the demo in the editor, fullscreen player, and exported PNGs.

## Commits and Pull Requests

Git history uses `feat:` and `docs:` prefixes. Follow the same pattern with a concise subject, e.g., `feat: add slide duplication`. In pull requests, explain the change, link relevant issues, and report tests run and any skips. Include before-and-after screenshots for visible changes.
