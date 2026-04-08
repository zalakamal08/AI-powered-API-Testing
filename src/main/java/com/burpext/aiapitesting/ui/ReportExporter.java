package com.burpext.aiapitesting.ui;

import com.burpext.aiapitesting.model.TestCase;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * ReportExporter — generates a structured Markdown pentest report.
 *
 * Output format mirrors professional pentest reports:
 * 1. Executive summary with risk counts
 * 2. Critical findings section (highlighted)
 * 3. Full test results table
 * 4. Methodology note
 */
public class ReportExporter {

    private static final DateTimeFormatter DT_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * Show file chooser and export report.
     * @param testCases  All executed test cases
     * @param target     Target host/app name
     * @param logPanel   For logging status
     */
    public void export(List<TestCase> testCases, String target, LogPanel logPanel) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Export Pentest Report");
        chooser.setFileFilter(new FileNameExtensionFilter("Markdown files (*.md)", "md"));
        chooser.setSelectedFile(new File("ai_api_pentest_report_"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".md"));

        int result = chooser.showSaveDialog(null);
        if (result != JFileChooser.APPROVE_OPTION) return;

        File file = chooser.getSelectedFile();
        if (!file.getName().endsWith(".md")) {
            file = new File(file.getAbsolutePath() + ".md");
        }

        try (PrintWriter writer = new PrintWriter(new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8))) {
            writeReport(writer, testCases, target);
            logPanel.logSuccess("Report exported to: " + file.getAbsolutePath());
            JOptionPane.showMessageDialog(null,
                    "Report saved to:\n" + file.getAbsolutePath(),
                    "Export Successful", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException e) {
            logPanel.logError("Failed to export report: " + e.getMessage());
            JOptionPane.showMessageDialog(null,
                    "Export failed: " + e.getMessage(),
                    "Export Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void writeReport(PrintWriter w, List<TestCase> testCases, String target) {
        // Count verdicts
        long critical = testCases.stream().filter(tc -> "CRITICAL".equals(tc.verdict)).count();
        long fail = testCases.stream().filter(tc -> "FAIL".equals(tc.verdict)).count();
        long pass = testCases.stream().filter(tc -> "PASS".equals(tc.verdict)).count();
        long total = testCases.size();

        String timestamp = LocalDateTime.now().format(DT_FMT);

        // ── Header ────────────────────────────────────────────────────────────
        w.println("# AI-Powered API Security Testing Report");
        w.println();
        w.println("| Field | Value |");
        w.println("|---|---|");
        w.println("| **Target** | `" + (target != null ? target : "Unknown") + "` |");
        w.println("| **Generated** | " + timestamp + " |");
        w.println("| **Tool** | AI-Powered API Testing (Burp Suite Extension) |");
        w.println("| **AI Model** | OpenAI GPT-4o |");
        w.println("| **Test Count** | " + total + " |");
        w.println();

        // ── Risk Summary ──────────────────────────────────────────────────────
        w.println("## Executive Summary");
        w.println();
        w.println("| Risk Level | Count | Description |");
        w.println("|---|---|---|");
        w.println("| 🚨 **Critical** | **" + critical + "** | Authorization bypass — expected 403/401, received 200 |");
        w.println("| ❌ Fail | " + fail + " | Status code mismatch — potential vulnerability |");
        w.println("| ✅ Pass | " + pass + " | Correctly denied — no vulnerability |");
        w.println("| **Total** | **" + total + "** | |");
        w.println();

        if (critical > 0) {
            w.println("> [!CAUTION]");
            w.println("> **" + critical + " CRITICAL finding(s) detected.** " +
                    "These represent confirmed authorization vulnerabilities where access was granted " +
                    "when it should have been denied. Remediate immediately.");
            w.println();
        } else {
            w.println("> [!NOTE]");
            w.println("> No critical authorization bypasses detected in this test run.");
            w.println();
        }

        // ── Critical Findings ─────────────────────────────────────────────────
        if (critical > 0) {
            w.println("## 🚨 Critical Findings");
            w.println();
            for (TestCase tc : testCases) {
                if (!"CRITICAL".equals(tc.verdict)) continue;
                w.println("### " + tc.testId + " — " + tc.name);
                w.println();
                w.println("| Field | Value |");
                w.println("|---|---|");
                w.println("| **Type** | " + tc.vulnerabilityType + " |");
                w.println("| **Method** | `" + tc.method + "` |");
                w.println("| **URL** | `" + tc.urlResolved + "` |");
                w.println("| **Expected Status** | " + tc.expectedStatus + " (Denied) |");
                w.println("| **Actual Status** | **" + tc.actualStatus + " (Allowed ⚠)** |");
                if (tc.scenario != null) w.println("| **Scenario** | " + tc.scenario + " |");
                w.println();

                if (tc.headers != null && !tc.headers.isEmpty()) {
                    w.println("**Request Headers Sent:**");
                    w.println("```");
                    tc.headers.forEach((k, v) -> w.println(k + ": " + v));
                    w.println("```");
                    w.println();
                }

                w.println("**Remediation:** Validate that object-level authorization checks are " +
                        "performed server-side for every resource access. " +
                        "Never rely on client-supplied IDs without verifying ownership.");
                w.println();
                w.println("---");
                w.println();
            }
        }

        // ── All Results Table ─────────────────────────────────────────────────
        w.println("## All Test Results");
        w.println();
        w.println("| Test ID | Type | Method | URL | Expected | Actual | Verdict | Executed At |");
        w.println("|---|---|---|---|---|---|---|---|");

        for (TestCase tc : testCases) {
            String verb = switch (tc.verdict) {
                case "CRITICAL" -> "🚨 CRITICAL";
                case "PASS" -> "✅ PASS";
                case "FAIL" -> "❌ FAIL";
                case "ERROR" -> "⚠ ERROR";
                default -> "⋯ PENDING";
            };
            String url = tc.urlResolved != null ? "`" + tc.urlResolved + "`" : "—";
            String execAt = tc.executedAt != null ? tc.executedAt.substring(0, 19) : "—";
            w.println("| " + tc.testId + " | " + tc.vulnerabilityType + " | `" + tc.method + "` | " +
                    url + " | " + tc.expectedStatus + " | " +
                    (tc.actualStatus > 0 ? tc.actualStatus : "—") + " | " + verb + " | " + execAt + " |");
        }

        w.println();

        // ── Methodology ───────────────────────────────────────────────────────
        w.println("## Methodology");
        w.println();
        w.println("This report was generated by the **AI-Powered API Testing** Burp Suite extension.");
        w.println();
        w.println("**Testing approach:**");
        w.println("1. Two distinct user sessions were recorded through Burp Suite's proxy");
        w.println("2. Session metadata was extracted: auth tokens, user/resource IDs, endpoint templates");
        w.println("3. OpenAI GPT-4o analyzed both sessions against accumulated pentest memory");
        w.println("4. AI generated BOLA/IDOR test cases by cross-matching tokens and resource IDs");
        w.println("5. Each test case was replayed via Burp Suite's HTTP engine");
        w.println("6. Results were classified: PASS / FAIL / CRITICAL");
        w.println();
        w.println("**Vulnerability types tested:**");
        w.println("- **BOLA** (Broken Object Level Authorization)");
        w.println("- **IDOR** (Insecure Direct Object Reference)");
        w.println("- **HORIZONTAL_PRIV_ESC** (Horizontal Privilege Escalation)");
        w.println("- **VERTICAL_PRIV_ESC** (Vertical Privilege Escalation)");
        w.println("- **UNAUTH** (Unauthenticated Access to Protected Resources)");
        w.println();
        w.println("---");
        w.println("*Generated by AI-Powered API Testing v1.0 — https://github.com/zalakamal08/AI-powered-API-Testing*");
    }
}
