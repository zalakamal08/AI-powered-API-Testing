package com.burpext.aiapitesting.ui;

import com.burpext.aiapitesting.model.TestCase;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * ResultsTable — live results table showing AI-generated test case outcomes.
 *
 * Color-coded rows:
 *   🔴 CRITICAL — expected 403, got 200 (confirmed vulnerability)
 *   🟡 FAIL     — status mismatch
 *   🟢 PASS     — correctly denied access
 *   ⚪ PENDING  — not yet executed
 *
 * Double-click to open detail dialog with full request/response info.
 */
public class ResultsTable extends JPanel {

    // ── Theme Colors ──────────────────────────────────────────────────────────
    private static final Color BG = new Color(0x24, 0x24, 0x26);
    private static final Color HEADER_BG = new Color(0x1a, 0x1a, 0x1c);
    private static final Color HEADER_FG = new Color(0x88, 0x88, 0xaa);
    private static final Color ROW_EVEN = new Color(0x28, 0x28, 0x2c);
    private static final Color ROW_ODD = new Color(0x2e, 0x2e, 0x33);
    private static final Color ROW_CRITICAL = new Color(0x5a, 0x18, 0x18);
    private static final Color ROW_PASS = new Color(0x1a, 0x38, 0x1a);
    private static final Color ROW_FAIL = new Color(0x3a, 0x38, 0x18);
    private static final Color TEXT = new Color(0xe0, 0xe0, 0xe0);
    private static final Color TEXT_CRITICAL = new Color(0xff, 0x66, 0x66);
    private static final Color TEXT_PASS = new Color(0x66, 0xdd, 0x77);
    private static final Color TEXT_FAIL = new Color(0xdd, 0xcc, 0x44);
    private static final Color GRID = new Color(0x38, 0x38, 0x3e);

    private static final String[] COLUMNS = {
            "Test ID", "Type", "Method", "URL", "Expected", "Actual", "Verdict"
    };

    private final DefaultTableModel model;
    private final JTable table;
    private final List<TestCase> testCases = new ArrayList<>();

    public ResultsTable() {
        setLayout(new BorderLayout());
        setBackground(BG);

        // Header
        JLabel header = new JLabel("  🔍 Test Results");
        header.setFont(new Font("Segoe UI", Font.BOLD, 12));
        header.setForeground(new Color(0xcc, 0xcc, 0xff));
        header.setBackground(HEADER_BG);
        header.setOpaque(true);
        header.setBorder(new EmptyBorder(8, 10, 8, 0));
        add(header, BorderLayout.NORTH);

        // Table model — non-editable
        model = new DefaultTableModel(COLUMNS, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };

        table = new JTable(model) {
            @Override public Component prepareRenderer(TableCellRenderer r, int row, int col) {
                Component c = super.prepareRenderer(r, row, col);
                applyRowStyling(c, row);
                return c;
            }
        };

        styleTable();
        setupDoubleClick();

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(GRID));
        scroll.setBackground(BG);
        scroll.getViewport().setBackground(BG);
        add(scroll, BorderLayout.CENTER);

        // Stats bar
        JPanel statsBar = buildStatsBar();
        add(statsBar, BorderLayout.SOUTH);
    }

    private void styleTable() {
        table.setBackground(ROW_EVEN);
        table.setForeground(TEXT);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setRowHeight(26);
        table.setGridColor(GRID);
        table.setShowGrid(true);
        table.setIntercellSpacing(new Dimension(1, 1));
        table.setSelectionBackground(new Color(0x44, 0x44, 0x66));
        table.setSelectionForeground(Color.WHITE);
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);

        // Header styling
        JTableHeader th = table.getTableHeader();
        th.setBackground(HEADER_BG);
        th.setForeground(HEADER_FG);
        th.setFont(new Font("Segoe UI", Font.BOLD, 11));
        th.setPreferredSize(new Dimension(th.getPreferredSize().width, 30));
        th.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, GRID));

        // Column widths
        int[] widths = {65, 110, 60, 320, 75, 65, 85};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
    }

    private void applyRowStyling(Component c, int row) {
        if (row < 0 || row >= testCases.size()) return;
        String verdict = testCases.get(row).verdict;
        Color bg = switch (verdict) {
            case "CRITICAL" -> ROW_CRITICAL;
            case "PASS"     -> ROW_PASS;
            case "FAIL"     -> ROW_FAIL;
            default         -> (row % 2 == 0) ? ROW_EVEN : ROW_ODD;
        };
        c.setBackground(bg);
        c.setForeground(switch (verdict) {
            case "CRITICAL" -> TEXT_CRITICAL;
            case "PASS"     -> TEXT_PASS;
            case "FAIL"     -> TEXT_FAIL;
            default         -> TEXT;
        });
    }

    private JPanel buildStatsBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 15, 5));
        bar.setBackground(HEADER_BG);
        bar.setBorder(new EmptyBorder(4, 10, 4, 0));
        return bar;
    }

    private void setupDoubleClick() {
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    int row = table.rowAtPoint(e.getPoint());
                    if (row >= 0 && row < testCases.size()) {
                        showDetailDialog(testCases.get(row));
                    }
                }
            }
        });
    }

    private void showDetailDialog(TestCase tc) {
        JDialog dialog = new JDialog((Frame) null, "Test Case Detail — " + tc.testId, false);
        dialog.setSize(700, 500);
        dialog.setLocationRelativeTo(table);

        JTextArea detail = new JTextArea();
        detail.setEditable(false);
        detail.setFont(new Font("Consolas", Font.PLAIN, 11));
        detail.setBackground(new Color(0x1e, 0x1e, 0x1e));
        detail.setForeground(new Color(0xe0, 0xe0, 0xe0));

        StringBuilder sb = new StringBuilder();
        sb.append("═══════════════════════════════════════════════════════\n");
        sb.append("  TEST CASE: ").append(tc.testId).append("\n");
        sb.append("═══════════════════════════════════════════════════════\n");
        sb.append("Name:              ").append(tc.name).append("\n");
        sb.append("Vulnerability:     ").append(tc.vulnerabilityType).append("\n");
        sb.append("Scenario:          ").append(tc.scenario != null ? tc.scenario : "N/A").append("\n\n");
        sb.append("── REQUEST ────────────────────────────────────────────\n");
        sb.append("Method:            ").append(tc.method).append("\n");
        sb.append("URL:               ").append(tc.urlResolved).append("\n");
        if (tc.headers != null) {
            sb.append("Headers:\n");
            tc.headers.forEach((k, v) -> sb.append("  ").append(k).append(": ").append(v).append("\n"));
        }
        if (tc.body != null) sb.append("Body:\n").append(tc.body).append("\n");
        sb.append("\n── RESULT ─────────────────────────────────────────────\n");
        sb.append("Expected Status:   ").append(tc.expectedStatus).append("\n");
        sb.append("Actual Status:     ").append(tc.actualStatus > 0 ? tc.actualStatus : "Not executed").append("\n");
        sb.append("Verdict:           ").append(tc.verdict).append("\n");
        if (tc.errorMessage != null) sb.append("Error:             ").append(tc.errorMessage).append("\n");
        if (tc.executedAt != null) sb.append("Executed At:       ").append(tc.executedAt).append("\n");

        detail.setText(sb.toString());

        JScrollPane scroll = new JScrollPane(detail);
        dialog.add(scroll);
        dialog.setVisible(true);
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /** Add or update a test case result (called from TestExecutor via onUpdate) */
    public void addOrUpdateResult(TestCase tc) {
        SwingUtilities.invokeLater(() -> {
            // Check if test ID already exists (update in place)
            for (int i = 0; i < testCases.size(); i++) {
                if (testCases.get(i).testId.equals(tc.testId)) {
                    testCases.set(i, tc);
                    model.setValueAt(formatVerdict(tc.verdict), i, 6);
                    model.setValueAt(tc.actualStatus > 0 ? String.valueOf(tc.actualStatus) : "—", i, 5);
                    model.fireTableRowsUpdated(i, i);
                    return;
                }
            }
            // New entry
            testCases.add(tc);
            model.addRow(new Object[]{
                    tc.testId,
                    tc.vulnerabilityType,
                    tc.method,
                    shortenUrl(tc.urlResolved),
                    String.valueOf(tc.expectedStatus),
                    tc.actualStatus > 0 ? String.valueOf(tc.actualStatus) : "—",
                    formatVerdict(tc.verdict)
            });
        });
    }

    public void clearResults() {
        SwingUtilities.invokeLater(() -> {
            testCases.clear();
            model.setRowCount(0);
        });
    }

    public List<TestCase> getTestCases() {
        return new ArrayList<>(testCases);
    }

    public boolean hasResults() { return !testCases.isEmpty(); }

    private String formatVerdict(String verdict) {
        return switch (verdict) {
            case "CRITICAL" -> "🚨 CRITICAL";
            case "PASS"     -> "✅ PASS";
            case "FAIL"     -> "❌ FAIL";
            case "ERROR"    -> "⚠ ERROR";
            default         -> "⋯ PENDING";
        };
    }

    private String shortenUrl(String url) {
        if (url == null) return "";
        // Keep just the path for display (host is usually the same)
        try {
            java.net.URI uri = new java.net.URI(url);
            return uri.getPath() + (uri.getQuery() != null ? "?" + uri.getQuery() : "");
        } catch (Exception e) {
            return url.length() > 60 ? url.substring(0, 57) + "..." : url;
        }
    }
}
