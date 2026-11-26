package dev.andrewd1.vfgui.ui;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rtextarea.SearchContext;
import org.fife.ui.rtextarea.SearchEngine;
import org.fife.ui.rtextarea.SearchResult;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Color;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.regex.PatternSyntaxException;

/** Inline Ctrl+F search bar shown under a source tab. */
final class FindBar extends JPanel {
    private final RSyntaxTextArea area;
    private final JTextField field = new JTextField(24);
    private final JCheckBox matchCase = new JCheckBox("Match case");
    private final JCheckBox regex = new JCheckBox("Regex");
    private final JCheckBox wholeWord = new JCheckBox("Words");
    private final JLabel status = new JLabel(" ");

    FindBar(RSyntaxTextArea area) {
        this.area = area;
        setLayout(new BoxLayout(this, BoxLayout.X_AXIS));
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        field.putClientProperty("JTextField.placeholderText", "Find");
        field.putClientProperty("JTextField.showClearButton", true);
        field.setMaximumSize(field.getPreferredSize());

        JButton prev = new JButton("▲");
        prev.setToolTipText("Previous (Shift+Enter / Shift+F3)");
        prev.addActionListener(e -> find(false));
        JButton next = new JButton("▼");
        next.setToolTipText("Next (Enter / F3)");
        next.addActionListener(e -> find(true));
        JButton close = new JButton("✕");
        close.setToolTipText("Close (Esc)");
        close.putClientProperty("JButton.buttonType", "toolBarButton");
        close.addActionListener(e -> close());

        add(new JLabel("Find: "));
        add(field);
        add(Box.createHorizontalStrut(4));
        add(prev);
        add(next);
        add(Box.createHorizontalStrut(8));
        add(matchCase);
        add(wholeWord);
        add(regex);
        add(Box.createHorizontalStrut(8));
        add(status);
        add(Box.createHorizontalGlue());
        add(close);

        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { incremental(); }
            @Override public void removeUpdate(DocumentEvent e) { incremental(); }
            @Override public void changedUpdate(DocumentEvent e) { incremental(); }
        });
        matchCase.addActionListener(e -> incremental());
        regex.addActionListener(e -> incremental());
        wholeWord.addActionListener(e -> incremental());

        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), () -> find(true));
        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK), () -> find(false));
        bind(this, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), this::close);
        setVisible(false);
    }

    private static void bind(JComponent c, KeyStroke ks, Runnable r) {
        String id = "action-" + ks;
        c.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(ks, id);
        c.getActionMap().put(id, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    void open(String initial) {
        setVisible(true);
        if (initial != null && !initial.isEmpty() && !initial.contains("\n")) field.setText(initial);
        field.selectAll();
        field.requestFocusInWindow();
        revalidate();
    }

    void open(String text, boolean caseSensitive) {
        matchCase.setSelected(caseSensitive);
        regex.setSelected(false);
        wholeWord.setSelected(false);
        open(text);
    }

    void close() {
        setVisible(false);
        clearMarks();
        area.requestFocusInWindow();
    }

    private void clearMarks() {
        SearchContext ctx = new SearchContext();
        ctx.setMarkAll(false);
        SearchEngine.markAll(area, ctx);
    }

    private SearchContext context(boolean forward) {
        SearchContext ctx = new SearchContext(field.getText());
        ctx.setMatchCase(matchCase.isSelected());
        ctx.setRegularExpression(regex.isSelected());
        ctx.setWholeWord(wholeWord.isSelected());
        ctx.setSearchForward(forward);
        ctx.setSearchWrap(true);
        ctx.setMarkAll(true);
        return ctx;
    }

    private void incremental() {
        // Re-search from the start of the current selection so typing extends the match in place.
        area.setCaretPosition(Math.min(area.getSelectionStart(), area.getDocument().getLength()));
        find(true);
    }

    void find(boolean forward) {
        if (field.getText().isEmpty()) {
            status.setText(" ");
            field.putClientProperty("JComponent.outline", null);
            clearMarks();
            return;
        }
        try {
            SearchResult r = SearchEngine.find(area, context(forward));
            if (r.wasFound()) {
                status.setText(r.getMarkedCount() + " match" + (r.getMarkedCount() == 1 ? "" : "es"));
                field.putClientProperty("JComponent.outline", null);
            } else {
                status.setText("No matches");
                field.putClientProperty("JComponent.outline", "error");
            }
        } catch (PatternSyntaxException ex) {
            status.setText("Bad regex");
            status.setForeground(Color.RED);
            return;
        }
        status.setForeground(UIManager.getColor("Label.foreground"));
    }
}
