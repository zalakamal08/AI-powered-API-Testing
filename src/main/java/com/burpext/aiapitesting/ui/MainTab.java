package com.burpext.aiapitesting.ui;

import burp.api.montoya.MontoyaApi;
import com.burpext.aiapitesting.logic.*;
import com.burpext.aiapitesting.model.TestCase;
import com.burpext.aiapitesting.util.ConfigManager;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * MainTab — the root container for the AI API Testing Burp Suite tab.
 *
 * Layout:
 * ┌────────────────────────────────────────────────────────┐
 * │ ControlPanel (NORTH) — recording, API key, analyze     │
 * ├────────────────────────────────┬───────────────────────┤
 * │ ResultsTable (CENTER, 65%)     │ MemoryPanel (35%)     │
 * ├────────────────────────────────┴───────────────────────┤
 * │ LogPanel (SOUTH, 20% of height)                        │
 * └────────────────────────────────────────────────────────┘
 *
 * Wires all components and logic together.
 * The MontoyaApi reference is the single connection point to Burp.
 */
public class MainTab {

    private static final Color BG = new Color(0x1e, 0x1e, 0x26);

    private final MontoyaApi api;
    private final JPanel root;

    private final ConfigManager config;
    private final MemoryManager memoryManager;
    private final SessionRecorder recorder;
    private final MetadataExtractor extractor;
    private final AiAnalysisClient aiClient;
    private final TestExecutor testExecutor;

    private final LogPanel logPanel;
    private final ResultsTable resultsTable;
    private final MemoryPanel memoryPanel;
    private final ControlPanel controlPanel;
    private final ReportExporter reportExporter;

    private final ExecutorService executionWorker = Executors.newSingleThreadExecutor(
            r -> { Thread t = new Thread(r, "Test-Execution-Worker"); t.setDaemon(true); return t; });

    public MainTab(MontoyaApi api) {
        this.api = api;

        // ── Instantiate all components ─────────────────────────────────────
        config = new ConfigManager();
        memoryManager = new MemoryManager(config.getConfigDir());
        recorder = new SessionRecorder(api);
        extractor = new MetadataExtractor();
        aiClient = new AiAnalysisClient(config);
        reportExporter = new ReportExporter();

        logPanel = new LogPanel();
        resultsTable = new ResultsTable();
        memoryPanel = new MemoryPanel();
        testExecutor = new TestExecutor(api, memoryManager);

        controlPanel = new ControlPanel(config, recorder, extractor, memoryManager,
                aiClient, resultsTable, memoryPanel, logPanel, reportExporter);

        // ── Wire analysis-complete callback ────────────────────────────────
        controlPanel.setAnalysisCompleteCallback(this::onAiResponseReceived);

        // ── Build layout ───────────────────────────────────────────────────
        root = new JPanel(new BorderLayout());
        root.setBackground(BG);
        root.setBorder(new EmptyBorder(0, 0, 0, 0));

        // NORTH — control panel
        root.add(controlPanel, BorderLayout.NORTH);

        // CENTER — split: results table + memory panel
        JSplitPane centerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        centerSplit.setLeftComponent(wrapWithBorder(resultsTable));
        centerSplit.setRightComponent(wrapWithBorder(memoryPanel));
        centerSplit.setResizeWeight(0.65);
        centerSplit.setDividerSize(4);
        centerSplit.setDividerLocation(0.65);
        centerSplit.setBorder(null);
        centerSplit.setBackground(BG);

        // SOUTH — log panel (fixed ~25% height via split)
        JSplitPane mainSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        mainSplit.setTopComponent(centerSplit);
        mainSplit.setBottomComponent(wrapWithBorder(logPanel));
        mainSplit.setResizeWeight(0.78);
        mainSplit.setDividerSize(4);
        mainSplit.setBorder(null);
        mainSplit.setBackground(BG);

        root.add(mainSplit, BorderLayout.CENTER);

        // Load existing memory into panel on startup
        memoryPanel.refresh(memoryManager.getMemory());

        logPanel.log("Extension ready. Memory file: " + memoryManager.getMemoryFilePath());
        logPanel.log("Config file: " + config.getConfigFilePath());
        if (!config.hasApiKey()) {
            logPanel.logWarn("No OpenAI API key configured. Enter it in the panel above.");
        }

        // Register proxy listener with Burp
        api.proxy().addRequestHandler(recorder);
        api.proxy().addResponseHandler(recorder);
    }

    /** Called when AI analysis returns test cases — triggers async execution */
    private void onAiResponseReceived() {
        List<TestCase> testCases = controlPanel.getPendingTestCases();
        String sessionId = controlPanel.getPendingSessionId();

        if (testCases == null || testCases.isEmpty()) {
            controlPanel.onAnalysisComplete();
            return;
        }

        logPanel.logStatus("Executing " + testCases.size() + " test cases via Burp HTTP engine...");

        executionWorker.submit(() -> {
            testExecutor.executeAll(testCases, sessionId, tc -> {
                // Real-time update on EDT
                SwingUtilities.invokeLater(() -> {
                    resultsTable.addOrUpdateResult(tc);
                    if ("CRITICAL".equals(tc.verdict)) {
                        logPanel.logCritical(tc.testId + ": " + tc.method + " " +
                                tc.urlResolved + " → " + tc.actualStatus + " (expected " +
                                tc.expectedStatus + ")");
                    } else {
                        logPanel.log(tc.testId + ": " + tc.verdict + " (" +
                                tc.method + " " + tc.urlResolved + ")");
                    }
                });
            });

            SwingUtilities.invokeLater(controlPanel::onAnalysisComplete);
        });
    }

    /** Returns the Swing component to register with Burp */
    public Component getUiComponent() {
        return root;
    }

    private JPanel wrapWithBorder(JComponent component) {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(BG);
        wrapper.add(component, BorderLayout.CENTER);
        return wrapper;
    }
}
