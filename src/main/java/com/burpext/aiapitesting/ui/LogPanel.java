package com.burpext.aiapitesting.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * LogPanel — timestamped, scrollable log area for errors, status messages, and debug output.
 * Monospaced font, dark theme, auto-scrolls to latest message.
 */
public class LogPanel extends JPanel {

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss");

    // Dark theme colors
    private static final Color BG = new Color(0x1e, 0x1e, 0x1e);
    private static final Color TEXT_NORMAL = new Color(0xcc, 0xcc, 0xcc);
    private static final Color TEXT_ERROR = new Color(0xff, 0x5e, 0x5e);
    private static final Color TEXT_SUCCESS = new Color(0x5e, 0xff, 0x7a);
    private static final Color TEXT_WARN = new Color(0xff, 0xcc, 0x5e);
    private static final Color TEXT_INFO = new Color(0x5e, 0xb0, 0xff);
    private static final Color CRITICAL_COLOR = new Color(0xff, 0x44, 0x44);

    private final JTextArea textArea;

    public LogPanel() {
        setLayout(new BorderLayout());
        setBackground(BG);
        setBorder(new EmptyBorder(0, 0, 0, 0));

        // Header label
        JLabel header = new JLabel("  📋 Extension Log");
        header.setFont(new Font("Segoe UI", Font.BOLD, 11));
        header.setForeground(new Color(0x88, 0x88, 0x88));
        header.setBackground(new Color(0x17, 0x17, 0x17));
        header.setOpaque(true);
        header.setBorder(new EmptyBorder(4, 6, 4, 0));
        add(header, BorderLayout.NORTH);

        textArea = new JTextArea();
        textArea.setEditable(false);
        textArea.setFont(new Font("Consolas", Font.PLAIN, 11));
        textArea.setBackground(BG);
        textArea.setForeground(TEXT_NORMAL);
        textArea.setCaretColor(TEXT_NORMAL);
        textArea.setLineWrap(true);
        textArea.setWrapStyleWord(false);
        textArea.setBorder(new EmptyBorder(4, 8, 4, 8));

        JScrollPane scroll = new JScrollPane(textArea);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setBackground(BG);
        scroll.getViewport().setBackground(BG);
        scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        add(scroll, BorderLayout.CENTER);

        log("AI-Powered API Testing extension initialized.");
    }

    /** Standard info log (white) */
    public void log(String message) {
        appendLine("[" + now() + "] " + message);
    }

    /** Error log (red) */
    public void logError(String message) {
        appendLine("[" + now() + "] [ERROR] " + message);
    }

    /** Success log (green) */
    public void logSuccess(String message) {
        appendLine("[" + now() + "] [✓] " + message);
    }

    /** Warning log (yellow) */
    public void logWarn(String message) {
        appendLine("[" + now() + "] [WARN] " + message);
    }

    /** Critical finding log (bright red) */
    public void logCritical(String message) {
        appendLine("[" + now() + "] [🚨 CRITICAL] " + message);
    }

    /** Status update (blue) */
    public void logStatus(String message) {
        appendLine("[" + now() + "] [→] " + message);
    }

    public void clear() {
        SwingUtilities.invokeLater(() -> textArea.setText(""));
    }

    private void appendLine(String line) {
        SwingUtilities.invokeLater(() -> {
            textArea.append(line + "\n");
            // Auto-scroll to bottom
            textArea.setCaretPosition(textArea.getDocument().getLength());
        });
    }

    private String now() {
        return LocalDateTime.now().format(TIME_FMT);
    }
}
