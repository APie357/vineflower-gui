package dev.andrewd1.vfgui.ui;

import dev.andrewd1.vfgui.model.Archive;
import dev.andrewd1.vfgui.model.ClassPaths;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rsyntaxtextarea.Theme;
import org.fife.ui.rtextarea.RTextScrollPane;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** One editor tab: decompiled source or a resource, with syntax highlighting and an inline find bar. */
final class SourceTab extends JPanel {
    final Archive archive;
    final String path;
    private final RSyntaxTextArea area = new RSyntaxTextArea();
    private final RTextScrollPane scroll;
    private final FindBar findBar;
    private CompletableFuture<?> pending;
    private Runnable afterLoad;
    private boolean loading;

    SourceTab(Archive archive, String path) {
        super(new BorderLayout());
        this.archive = archive;
        this.path = path;
        area.setEditable(false);
        area.setCodeFoldingEnabled(true);
        area.setAntiAliasingEnabled(true);
        area.setHighlightCurrentLine(true);
        area.setTabSize(4);
        scroll = new RTextScrollPane(area, true);
        scroll.setBorder(null);
        scroll.setFoldIndicatorEnabled(true);
        findBar = new FindBar(area);
        add(scroll, BorderLayout.CENTER);
        add(findBar, BorderLayout.SOUTH);
    }

    static String key(Archive archive, String path) {
        return archive.id() + "!" + path;
    }

    String key() {
        return key(archive, path);
    }

    String title() {
        String n = ClassPaths.fileName(path);
        return n.endsWith(".class") ? n.substring(0, n.length() - 6) + ".java" : n;
    }

    String text() {
        return area.getText();
    }

    String selectedText() {
        return area.getSelectedText();
    }

    RSyntaxTextArea textArea() {
        return area;
    }

    void setPending(CompletableFuture<?> f) {
        this.pending = f;
    }

    void cancelPending() {
        if (pending != null) pending.cancel(false);
    }

    void showLoading() {
        loading = true;
        setText("// Decompiling " + ClassPaths.dotted(path.replaceAll("\\.class$", "")) + " …\n", SyntaxConstants.SYNTAX_STYLE_JAVA);
    }

    void setContent(String text, String syntax) {
        loading = false;
        setText(text, syntax);
        if (afterLoad != null) {
            Runnable r = afterLoad;
            afterLoad = null;
            SwingUtilities.invokeLater(r);
        }
    }

    private void setText(String text, String syntax) {
        int caret = Math.min(area.getCaretPosition(), text.length());
        area.setSyntaxEditingStyle(syntax);
        area.setText(text);
        area.setCaretPosition(caret);
        area.discardAllEdits();
    }

    void showError(Throwable t) {
        Throwable cause = t.getCause() != null ? t.getCause() : t;
        StringWriter sw = new StringWriter();
        cause.printStackTrace(new PrintWriter(sw));
        setContent("/*\n * Decompilation failed:\n *\n" + sw.toString().indent(1).replaceAll("(?m)^", " *") + " */\n",
                SyntaxConstants.SYNTAX_STYLE_JAVA);
    }

    void openFind() {
        findBar.open(area.getSelectedText());
    }

    void findNext(boolean forward) {
        if (!findBar.isVisible()) openFind();
        else findBar.find(forward);
    }

    /** Jumps to the first occurrence of {@code query} (near {@code line} if given); waits for loading to finish if needed. */
    void reveal(String query, boolean matchCase, int line) {
        Runnable r = () -> {
            if (line > 0) {
                try {
                    area.setCaretPosition(area.getLineStartOffset(Math.min(line - 1, area.getLineCount() - 1)));
                } catch (BadLocationException ignored) {
                }
            } else {
                area.setCaretPosition(0);
            }
            if (query != null && !query.isEmpty()) findBar.open(query, matchCase);
            centerCaret();
        };
        if (loading) afterLoad = r;
        else SwingUtilities.invokeLater(r);
    }

    private void centerCaret() {
        try {
            var rect = area.modelToView2D(area.getCaretPosition());
            if (rect == null) return;
            int h = scroll.getViewport().getExtentSize().height;
            var r = rect.getBounds();
            r.y = Math.max(0, r.y - h / 3);
            r.height = h;
            area.scrollRectToVisible(r);
        } catch (BadLocationException ignored) {
        }
    }

    void applyTheme(int fontSize) {
        String name = com.formdev.flatlaf.FlatLaf.isLafDark() ? "dark.xml" : "idea.xml";
        try (InputStream in = RSyntaxTextArea.class.getResourceAsStream("/org/fife/ui/rsyntaxtextarea/themes/" + name)) {
            if (in != null) Theme.load(in).apply(area);
        } catch (IOException ignored) {
        }
        area.setFont(editorFont(fontSize));
        scroll.getGutter().setLineNumberFont(editorFont(fontSize));
    }

    private static Set<String> fontFamilies;

    static Font editorFont(int size) {
        if (fontFamilies == null) {
            fontFamilies = new HashSet<>(Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        }
        for (String f : new String[]{"JetBrains Mono", "Cascadia Code", "Fira Code", "Source Code Pro", "DejaVu Sans Mono", "Menlo", "Consolas"}) {
            if (fontFamilies.contains(f)) return new Font(f, Font.PLAIN, size);
        }
        return new Font(Font.MONOSPACED, Font.PLAIN, size);
    }

    // ---- resources -----------------------------------------------------------------------------

    static String syntaxFor(String path) {
        String n = path.toLowerCase(Locale.ROOT);
        String ext = n.contains(".") ? n.substring(n.lastIndexOf('.') + 1) : "";
        if (n.endsWith("manifest.mf")) return SyntaxConstants.SYNTAX_STYLE_PROPERTIES_FILE;
        return switch (ext) {
            case "java", "class" -> SyntaxConstants.SYNTAX_STYLE_JAVA;
            case "xml", "xsd", "pom", "fxml", "xhtml", "tld" -> SyntaxConstants.SYNTAX_STYLE_XML;
            case "html", "htm" -> SyntaxConstants.SYNTAX_STYLE_HTML;
            case "properties", "mf", "cfg", "ini" -> SyntaxConstants.SYNTAX_STYLE_PROPERTIES_FILE;
            case "json", "mcmeta" -> SyntaxConstants.SYNTAX_STYLE_JSON_WITH_COMMENTS;
            case "yml", "yaml" -> SyntaxConstants.SYNTAX_STYLE_YAML;
            case "js", "mjs" -> SyntaxConstants.SYNTAX_STYLE_JAVASCRIPT;
            case "css" -> SyntaxConstants.SYNTAX_STYLE_CSS;
            case "kt", "kts" -> SyntaxConstants.SYNTAX_STYLE_KOTLIN;
            case "groovy", "gradle" -> SyntaxConstants.SYNTAX_STYLE_GROOVY;
            case "sh" -> SyntaxConstants.SYNTAX_STYLE_UNIX_SHELL;
            case "sql" -> SyntaxConstants.SYNTAX_STYLE_SQL;
            case "md" -> SyntaxConstants.SYNTAX_STYLE_MARKDOWN;
            case "toml" -> SyntaxConstants.SYNTAX_STYLE_INI;
            default -> SyntaxConstants.SYNTAX_STYLE_NONE;
        };
    }

    static boolean looksBinary(byte[] data) {
        int n = Math.min(data.length, 8192);
        for (int i = 0; i < n; i++) if (data[i] == 0) return true;
        return false;
    }

    static String hexDump(byte[] data) {
        int limit = Math.min(data.length, 256 * 1024);
        StringBuilder sb = new StringBuilder();
        sb.append("Binary file, ").append(data.length).append(" bytes");
        if (limit < data.length) sb.append(" (showing first ").append(limit).append(")");
        sb.append("\n\n");
        for (int off = 0; off < limit; off += 16) {
            sb.append(String.format("%08x  ", off));
            for (int i = 0; i < 16; i++) {
                if (off + i < limit) sb.append(String.format("%02x ", data[off + i] & 0xff));
                else sb.append("   ");
                if (i == 7) sb.append(' ');
            }
            sb.append(" |");
            for (int i = 0; i < 16 && off + i < limit; i++) {
                int b = data[off + i] & 0xff;
                sb.append(b >= 32 && b < 127 ? (char) b : '.');
            }
            sb.append("|\n");
        }
        return sb.toString();
    }

    void showResource(byte[] data) {
        if (looksBinary(data)) setContent(hexDump(data), SyntaxConstants.SYNTAX_STYLE_NONE);
        else setContent(new String(data, StandardCharsets.UTF_8), syntaxFor(path));
        area.setCaretPosition(0);
    }
}
