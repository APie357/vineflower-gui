# Vineflower GUI

A JD-GUI-style desktop viewer for Java bytecode, powered by the
[Vineflower](https://github.com/Vineflower/vineflower) decompiler. Vineflower handles modern Java
(records, sealed types, switch expressions and patterns, recent class-file versions) much better than JD-Core.

## Features

- Open `.jar`, `.zip`, `.war`, `.ear`, `.jmod` and loose `.class` files, either from **File → Open**, as command-line arguments, or by dragging them onto the window.
- A package tree with compacted packages. Nested classes are folded into their outer class. Jars nested inside other jars (such as `BOOT-INF/lib/*.jar`) open when you click them.
- Decompiled source in tabs, with syntax highlighting, code folding and line numbers. Resources are shown as text, or as a hex dump if they are binary.
- **Find** inside the current tab (Ctrl+F, F3 / Shift+F3), plus match case, whole word and regex options.
- **Go to Class** (Ctrl+Shift+T): matches on substrings and camel case (`HM` → `HashMap`).
- **Search in Archives** (Ctrl+Shift+F) across class and file names, string constants (read from the constant pool, which is fast) or the full decompiled source.
- **Save Source** (Ctrl+S) for the current tab, and **Save All Sources** (Ctrl+Shift+S), which exports a whole archive as a zip of `.java` files plus its resources.
- **Decompiler options** dialog, generated from Vineflower's own option metadata, including plugin options.
- Light and dark themes (FlatLaf), zoom (Ctrl+= / Ctrl+- / Ctrl+0), recent files, and remembered window layout.

## Download

Every [release](https://github.com/APie357/vineflower-gui/releases) includes:

- `vineflower-gui-<version>.jar`: a standalone jar that runs anywhere with Java 21+ (`java -jar vineflower-gui-<version>.jar`).
- A bundle with its own Java runtime, so no Java install is needed:
  - Linux (x64, aarch64): `.tar.gz`. Extract it and run `VineflowerGUI/bin/VineflowerGUI`.
  - Windows (x64, aarch64): `.zip`. Extract it and run `VineflowerGUI\VineflowerGUI.exe`.
  - macOS (Apple Silicon, Intel): `.zip` containing `VineflowerGUI.app`. The app is unsigned, so on first launch
    right-click it and choose **Open**, or run `xattr -dr com.apple.quarantine VineflowerGUI.app`.

To cut a release, push a tag such as `v1.0.0`. The `Release` workflow builds every artifact and publishes them.

## Build & run

Requires JDK 21 or newer.

```sh
./gradlew shadowJar
java -jar build/libs/vineflower-gui.jar [files...]

# or straight from Gradle
./gradlew run --args="path/to/some.jar"
```

`./gradlew test` runs the unit tests.

## How it works

Clicking a class runs Vineflower on just that class and its nested classes. The rest of the archive is
attached as a lazy library, so types, generics and inheritance still resolve. Results are cached per class
and thrown away when the decompiler options change. Bulk operations (full-text search, Save All Sources)
decompile in batches of 128 classes and can be cancelled between batches.

| Package | Contents |
|---|---|
| `model` | Archive abstraction (zip/jar/jmod, loose class files) and a minimal class-file reader |
| `decompile` | Vineflower integration (`DecompilerService`, `ArchiveContextSource`), options, export |
| `ui` | Swing UI: main window, tree, editor tabs, dialogs |
| `prefs` | Persistent settings via `java.util.prefs` |

## License

[Apache License 2.0](LICENSE). Bundled third-party components and their licenses are listed in
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
