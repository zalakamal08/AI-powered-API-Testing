package com.burpext.aiapitesting.model;

import java.util.HashMap;
import java.util.Map;

/**
 * An AI-generated test case for BOLA/IDOR, horizontal privilege escalation,
 * or unauthenticated access vulnerability testing.
 *
 * Populated from the OpenAI GPT-4o response JSON, then enriched with
 * actual execution results by TestExecutor.
 */
public class TestCase {

    // ── AI-generated fields ─────────────────────────────────────────────────

    /** Unique identifier: TC001, TC002, etc. */
    public String testId;

    /** Human-readable name: "BOLA - User1 accesses User2 profile" */
    public String name;

    /** HTTP method: GET, POST, PUT, DELETE, PATCH */
    public String method;

    /** URL template with placeholders: /api/users/{user2_id}/profile */
    public String urlTemplate;

    /** Fully resolved URL ready to use: https://api.example.com/api/users/99/profile */
    public String urlResolved;

    /** Request headers to send (includes swapped auth token) */
    public Map<String, String> headers = new HashMap<>();

    /** Request body (null for GET/DELETE) */
    public String body;

    /** Expected HTTP status code if the app is secure (usually 403 or 401) */
    public int expectedStatus;

    /**
     * Vulnerability category:
     * BOLA | IDOR | HORIZONTAL_PRIV_ESC | UNAUTH | VERTICAL_PRIV_ESC
     */
    public String vulnerabilityType;

    /** Attack scenario: "User1 token + User2's resourceId → should fail" */
    public String scenario;

    // ── Runtime fields (set by TestExecutor) ────────────────────────────────

    /** Actual HTTP status code received (-1 if not yet executed) */
    public int actualStatus = -1;

    /**
     * Test verdict:
     * PASS     — actual matches expected (app is secure)
     * FAIL     — mismatch, but not a confirmed critical vuln
     * CRITICAL — expected 403/401, got 200 → confirmed vulnerability 🚨
     * ERROR    — execution failed (network error, etc.)
     */
    public String verdict = "PENDING";

    /** Error message if verdict is ERROR */
    public String errorMessage;

    /** Timestamp when the test was executed (ISO-8601) */
    public String executedAt;

    // ── Helper methods ───────────────────────────────────────────────────────

    public boolean isCritical() {
        return "CRITICAL".equals(verdict);
    }

    public boolean isPending() {
        return "PENDING".equals(verdict);
    }

    @Override
    public String toString() {
        return String.format("[%s] %s %s %s → expected:%d actual:%d [%s]",
                testId, vulnerabilityType, method, urlResolved,
                expectedStatus, actualStatus, verdict);
    }
}
