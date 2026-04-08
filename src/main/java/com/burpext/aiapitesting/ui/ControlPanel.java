package com.burpext.aiapitesting.ui;

import com.burpext.aiapitesting.logic.*;
import com.burpext.aiapitesting.model.SessionMetadata;
import com.burpext.aiapitesting.model.TestCase;
import com.burpext.aiapitesting.util.ConfigManager;

import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ControlPanel — top bar of the AI API Testing tab.
 *
 * Contains:
 * - OpenAI API key field (loads from/saves to system config)
 * - Record User 1 / Record User 2 toggle buttons
 * - Status badges showing capture counts
 * - Analyze & Generate Tests button (disabled until both users recorded)
 * - Export Report + Clear Memory buttons
 */
public class ControlPanel extends JPanel {

    // ── Theme Colors ──────────────────────────────────────────────────────────
    private static final Color BG = new Color(0x1e, 0x1e, 0x26);
    private static final Color PANEL_BG = new Color(0x28, 0x28, 0x33);
    private static final Color BORDER_COLOR = new Color(0x3e, 0x3e, 0x55);
    private static final Color TEXT = new Color(0xe0, 0xe0, 0xff);
    private static final Color TEXT_DIM = new Color(0x77, 0x77, 0x99);
    private static final Color ACCENT = new Color(0xff, 0x66, 0x33);  // Burp orange
    private static final Color BTN_RECORD = new Color(0x22, 0x66, 0x22);
    private static final Color BTN_RECORDING = new Color(0x88, 0x22, 0x11);
    private static final Color BTN_ANALYZE = new Color(0x22, 0x44, 0x88);
    private static final Color BTN_CLEAR = new Color(0x44, 0x22, 0x22);
    private static final Color STATUS_IDLE = new Color(0x55, 0x55, 0x66);
    private static final Color STATUS_ACTIVE = new Color(0x22, 0x88, 0x33);
    private static final Color STATUS_DONE = new Color(0x22, 0x55, 0x88);

    private final ConfigManager config;
    private final SessionRecorder recorder;
    private final MetadataExtractor extractor;
    private final MemoryManager memoryManager;
    private final AiAnalysisClient aiClient;
    private final ResultsTable resultsTable;
    private final MemoryPanel memoryPanel;
    private final LogPanel logPanel;
    private final ReportExporter reportExporter;

    // UI state
    private JPasswordField apiKeyField;
    private JButton btnUser1, btnUser2, btnAnalyze, btnExport, btnClearMemory;
    private JLabel statusUser1, statusUser2, statusAnalysis;
    private boolean recordingUser1 = false, recordingUser2 = false;

    private final ExecutorService asyncWorker = Executors.newSingleThreadExecutor(
            r -> { Thread t = new Thread(r, "AI-Analysis-Worker"); t.setDaemon(true); return t; }
    );

    private String currentSessionId;

    public ControlPanel(ConfigManager config, SessionRecorder recorder,
                        MetadataExtractor extractor, MemoryManager memoryManager,
                        AiAnalysisClient aiClient, ResultsTable resultsTable,
                        MemoryPanel memoryPanel, LogPanel logPanel,
                        ReportExporter reportExporter) {
        this.config = config;
        this.recorder = recorder;
        this.extractor = extractor;
        this.memoryManager = memoryManager;
        this.aiClient = aiClient;
        this.resultsTable = resultsTable;
        this.memoryPanel = memoryPanel;
        this.logPanel = logPanel;
        this.reportExporter = reportExporter;

        setBackground(BG);
        setLayout(new BorderLayout());
        setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 2, 0, BORDER_COLOR),
                new EmptyBorder(10, 14, 10, 14)
        ));

        buildUI();

        // Listen to recorder count changes for live badge updates
        recorder.addCountListener(this::updateStatusBadges);
    }

    private void buildUI() {
        // Row 1: API Key + model label
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        row1.setBackground(BG);

        JLabel keyLabel = styledLabel("🔑 OpenAI API Key:");
        apiKeyField = new JPasswordField(40);
        styleField(apiKeyField);
        apiKeyField.setText(config.getApiKey());
        apiKeyField.setToolTipText("Stored in: " + config.getConfigFilePath());
        apiKeyField.addActionListener(e -> saveApiKey());
        apiKeyField.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) { saveApiKey(); }
        });

        JLabel modelLabel = styledLabelDim("Model: " + config.getModel());

        row1.add(keyLabel);
        row1.add(apiKeyField);
        row1.add(Box.createHorizontalStrut(20));
        row1.add(modelLabel);

        // Row 2: Record buttons + status badges + analyze
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        row2.setBackground(BG);
        row2.setBorder(new EmptyBorder(8, 0, 0, 0));

        btnUser1 = createRecordButton("▶  Record User 1", "user1");
        statusUser1 = createStatusBadge("0 requests");

        btnUser2 = createRecordButton("▶  Record User 2", "user2");
        statusUser2 = createStatusBadge("0 requests");

        // Separator
        JSeparator sep = new JSeparator(JSeparator.VERTICAL);
        sep.setPreferredSize(new Dimension(1, 30));
        sep.setForeground(BORDER_COLOR);

        btnAnalyze = createStyledButton("🔍  Analyze & Generate Tests", BTN_ANALYZE);
        btnAnalyze.setEnabled(false);
        btnAnalyze.setToolTipText("Disabled until both User 1 and User 2 have been recorded");
        btnAnalyze.addActionListener(e -> runAnalysis());

        statusAnalysis = createStatusBadge("");
        statusAnalysis.setVisible(false);

        // Separator 2
        JSeparator sep2 = new JSeparator(JSeparator.VERTICAL);
        sep2.setPreferredSize(new Dimension(1, 30));
        sep2.setForeground(BORDER_COLOR);

        btnExport = createStyledButton("📄  Export Report", new Color(0x22, 0x55, 0x44));
        btnExport.setEnabled(false);
        btnExport.addActionListener(e -> exportReport());

        btnClearMemory = createStyledButton("🗑  Clear Memory", BTN_CLEAR);
        btnClearMemory.addActionListener(e -> clearMemory());

        row2.add(btnUser1);
        row2.add(statusUser1);
        row2.add(Box.createHorizontalStrut(15));
        row2.add(btnUser2);
        row2.add(statusUser2);
        row2.add(Box.createHorizontalStrut(10));
        row2.add(sep);
        row2.add(Box.createHorizontalStrut(10));
        row2.add(btnAnalyze);
        row2.add(statusAnalysis);
        row2.add(Box.createHorizontalStrut(10));
        row2.add(sep2);
        row2.add(Box.createHorizontalStrut(10));
        row2.add(btnExport);
        row2.add(btnClearMemory);

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBackground(BG);
        content.add(row1);
        content.add(row2);

        add(content, BorderLayout.CENTER);

        // Extension title on right
        JLabel title = new JLabel("AI API Testing  ");
        title.setFont(new Font("Segoe UI", Font.BOLD, 13));
        title.setForeground(ACCENT);
        add(title, BorderLayout.EAST);
    }

    // ── Button Actions ────────────────────────────────────────────────────────

    private void toggleRecordUser1() {
        if (!recordingUser1) {
            // Start
            recorder.startRecording(1);
            recordingUser1 = true;
            btnUser1.setText("⏹  Stop Recording User 1");
            btnUser1.setBackground(BTN_RECORDING);
            statusUser1.setBackground(STATUS_ACTIVE);
            statusUser1.setForeground(Color.WHITE);
            statusUser1.setText("⏺ Recording...");
            logPanel.logStatus("Recording started for User 1 (in-scope requests only)");
            currentSessionId = "session_" + System.currentTimeMillis();
        } else {
            // Stop
            recorder.stopRecording();
            recordingUser1 = false;
            btnUser1.setText("▶  Record User 1");
            btnUser1.setBackground(BTN_RECORD);
            int count = recorder.getUser1Count();
            statusUser1.setBackground(STATUS_DONE);
            statusUser1.setText("✓ " + count + " requests");
            logPanel.logSuccess("User 1 recording stopped: " + count + " requests captured");

            // Merge into memory immediately
            if (count > 0) {
                SessionMetadata meta = extractor.extract(recorder.getUser1Requests(), "user1");
                memoryManager.mergeSession(meta, "user1", currentSessionId);
                memoryPanel.refresh(memoryManager.getMemory());
                logPanel.log("Memory updated with " + meta.endpointTemplates.size() + " endpoints from User 1");
            }
            updateAnalyzeButton();
        }
    }

    private void toggleRecordUser2() {
        if (!recordingUser2) {
            recorder.startRecording(2);
            recordingUser2 = true;
            btnUser2.setText("⏹  Stop Recording User 2");
            btnUser2.setBackground(BTN_RECORDING);
            statusUser2.setBackground(STATUS_ACTIVE);
            statusUser2.setForeground(Color.WHITE);
            statusUser2.setText("⏺ Recording...");
            logPanel.logStatus("Recording started for User 2 (in-scope requests only)");
        } else {
            recorder.stopRecording();
            recordingUser2 = false;
            btnUser2.setText("▶  Record User 2");
            btnUser2.setBackground(BTN_RECORD);
            int count = recorder.getUser2Count();
            statusUser2.setBackground(STATUS_DONE);
            statusUser2.setText("✓ " + count + " requests");
            logPanel.logSuccess("User 2 recording stopped: " + count + " requests captured");

            if (count > 0) {
                SessionMetadata meta = extractor.extract(recorder.getUser2Requests(), "user2");
                memoryManager.mergeSession(meta, "user2", currentSessionId);
                memoryPanel.refresh(memoryManager.getMemory());
                logPanel.log("Memory updated with " + meta.endpointTemplates.size() + " endpoints from User 2");
            }
            updateAnalyzeButton();
        }
    }

    private void runAnalysis() {
        saveApiKey();
        if (!config.hasApiKey()) {
            logPanel.logError("Please enter your OpenAI API key first.");
            JOptionPane.showMessageDialog(this,
                    "OpenAI API key not configured.\nEnter it in the API Key field.",
                    "No API Key", JOptionPane.WARNING_MESSAGE);
            return;
        }

        btnAnalyze.setEnabled(false);
        btnAnalyze.setText("⏳ Analyzing...");
        statusAnalysis.setText("Calling GPT-4o...");
        statusAnalysis.setVisible(true);
        resultsTable.clearResults();
        logPanel.logStatus("Starting AI analysis...");

        asyncWorker.submit(() -> {
            try {
                // Build memory context and delta
                String memContext = memoryManager.buildAiContext();
                SessionMetadata meta1 = extractor.extract(recorder.getUser1Requests(), "user1");
                SessionMetadata meta2 = extractor.extract(recorder.getUser2Requests(), "user2");

                SwingUtilities.invokeLater(() ->
                        logPanel.log("Memory context: " + memContext.length() + " chars. "
                                + "User1: " + meta1.endpointTemplates.size() + " eps, "
                                + "User2: " + meta2.endpointTemplates.size() + " eps"));

                List<TestCase> testCases = aiClient.analyze(memContext,
                        meta1.endpointTemplates, meta2.endpointTemplates);

                SwingUtilities.invokeLater(() -> {
                    logPanel.logSuccess("GPT-4o generated " + testCases.size() + " test cases. Executing...");
                    statusAnalysis.setText("Executing " + testCases.size() + " tests...");
                    // Pre-populate table as PENDING
                    testCases.forEach(resultsTable::addOrUpdateResult);
                });

                // Execute all tests
                burp.api.montoya.MontoyaApi api = null; // Injected via MainTab below
                // TestExecutor is created in MainTab with api reference; call via callback
                // (see MainTab.runTestCases)
                SwingUtilities.invokeLater(() ->
                        notifyAnalysisComplete(testCases, currentSessionId));

            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    logPanel.logError("Analysis failed: " + ex.getMessage());
                    statusAnalysis.setText("Error — see log");
                    btnAnalyze.setEnabled(true);
                    btnAnalyze.setText("🔍  Analyze & Generate Tests");
                });
            }
        });
    }

    /** Called by MainTab after test execution finishes */
    public void onAnalysisComplete() {
        SwingUtilities.invokeLater(() -> {
            btnAnalyze.setEnabled(true);
            btnAnalyze.setText("🔍  Analyze & Generate Tests");
            btnExport.setEnabled(true);

            long critical = resultsTable.getTestCases().stream()
                    .filter(TestCase::isCritical).count();
            if (critical > 0) {
                statusAnalysis.setText("🚨 " + critical + " CRITICAL findings!");
                statusAnalysis.setForeground(new Color(0xff, 0x55, 0x55));
                logPanel.logCritical(critical + " authorization bypasses confirmed!");
            } else {
                statusAnalysis.setText("Done — " + resultsTable.getTestCases().size() + " tests");
                statusAnalysis.setForeground(new Color(0x55, 0xaa, 0x55));
            }

            memoryPanel.refresh(memoryManager.getMemory());
        });
    }

    private Runnable analysisCompleteCallback;
    private List<TestCase> pendingTestCases;
    private String pendingSessionId;

    private void notifyAnalysisComplete(List<TestCase> testCases, String sessionId) {
        pendingTestCases = testCases;
        pendingSessionId = sessionId;
        if (analysisCompleteCallback != null) analysisCompleteCallback.run();
    }

    public void setAnalysisCompleteCallback(Runnable callback) {
        this.analysisCompleteCallback = callback;
    }

    public List<TestCase> getPendingTestCases() { return pendingTestCases; }
    public String getPendingSessionId() { return pendingSessionId; }

    private void exportReport() {
        String target = memoryManager.getMemory().target;
        reportExporter.export(resultsTable.getTestCases(), target, logPanel);
    }

    private void clearMemory() {
        int confirm = JOptionPane.showConfirmDialog(this,
                "Clear all accumulated pentest memory?\nThis will delete:\n" +
                "- All discovered endpoints\n- Stored auth tokens\n" +
                "- User/resource IDs\n- Test history\n\nThis cannot be undone.",
                "Clear Pentest Memory", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm == JOptionPane.YES_OPTION) {
            memoryManager.reset();
            memoryPanel.refresh(memoryManager.getMemory());
            resultsTable.clearResults();
            recorder.clearAll();
            resetRecordingState();
            logPanel.log("Pentest memory cleared.");
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void saveApiKey() {
        String key = new String(apiKeyField.getPassword()).trim();
        config.setApiKey(key);
    }

    private void updateAnalyzeButton() {
        boolean ready = recorder.hasBothUsers() || memoryManager.hasBothUsers();
        btnAnalyze.setEnabled(ready);
        if (ready) {
            btnAnalyze.setToolTipText("Both users recorded — ready to analyze");
        }
    }

    private void updateStatusBadges() {
        SwingUtilities.invokeLater(() -> {
            if (recordingUser1) {
                statusUser1.setText("⏺ " + recorder.getUser1Count() + " requests");
            }
            if (recordingUser2) {
                statusUser2.setText("⏺ " + recorder.getUser2Count() + " requests");
            }
        });
    }

    private void resetRecordingState() {
        recordingUser1 = false;
        recordingUser2 = false;
        btnUser1.setText("▶  Record User 1");
        btnUser1.setBackground(BTN_RECORD);
        btnUser2.setText("▶  Record User 2");
        btnUser2.setBackground(BTN_RECORD);
        statusUser1.setText("0 requests");
        statusUser1.setBackground(STATUS_IDLE);
        statusUser2.setText("0 requests");
        statusUser2.setBackground(STATUS_IDLE);
        btnAnalyze.setEnabled(false);
        statusAnalysis.setVisible(false);
    }

    // ── Widget Factories ──────────────────────────────────────────────────────

    private JButton createRecordButton(String text, String user) {
        JButton btn = createStyledButton(text, BTN_RECORD);
        btn.addActionListener(e -> {
            if ("user1".equals(user)) toggleRecordUser1();
            else toggleRecordUser2();
        });
        return btn;
    }

    private JButton createStyledButton(String text, Color bg) {
        JButton btn = new JButton(text);
        btn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btn.setBackground(bg);
        btn.setForeground(Color.WHITE);
        btn.setBorder(new CompoundBorder(
                new LineBorder(bg.darker(), 1),
                new EmptyBorder(6, 14, 6, 14)
        ));
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addMouseListener(new java.awt.event.MouseAdapter() {
            final Color origBg = bg;
            @Override public void mouseEntered(java.awt.event.MouseEvent e) {
                if (btn.isEnabled()) btn.setBackground(origBg.brighter());
            }
            @Override public void mouseExited(java.awt.event.MouseEvent e) {
                btn.setBackground(origBg);
            }
        });
        return btn;
    }

    private JLabel createStatusBadge(String text) {
        JLabel lbl = new JLabel("  " + text + "  ");
        lbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lbl.setForeground(new Color(0xcc, 0xcc, 0xcc));
        lbl.setBackground(STATUS_IDLE);
        lbl.setOpaque(true);
        lbl.setBorder(new CompoundBorder(
                new LineBorder(BORDER_COLOR, 1),
                new EmptyBorder(3, 6, 3, 6)
        ));
        return lbl;
    }

    private JLabel styledLabel(String text) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lbl.setForeground(TEXT);
        return lbl;
    }

    private JLabel styledLabelDim(String text) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lbl.setForeground(TEXT_DIM);
        return lbl;
    }

    private void styleField(JTextField field) {
        field.setFont(new Font("Consolas", Font.PLAIN, 12));
        field.setBackground(new Color(0x2e, 0x2e, 0x3e));
        field.setForeground(new Color(0xe0, 0xff, 0xe0));
        field.setCaretColor(Color.WHITE);
        field.setBorder(new CompoundBorder(
                new LineBorder(BORDER_COLOR, 1),
                new EmptyBorder(4, 8, 4, 8)
        ));
    }
}
