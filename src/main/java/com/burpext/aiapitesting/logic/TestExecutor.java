package com.burpext.aiapitesting.logic;

import burp.api.montoya.MontoyaApi;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;
import com.burpext.aiapitesting.model.TestCase;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * TestExecutor — replays AI-generated test cases against the target API.
 *
 * Uses Burp Suite's native HTTP engine (MontoyaApi) so all requests
 * appear in Burp's HTTP history and respect proxy/interception settings.
 *
 * Verdict logic:
 *   PASS     — actual status == expected status (app correctly denied access)
 *   CRITICAL — expected 403/401, got 200/201/204 (confirmed vulnerability 🚨)
 *   FAIL     — any other mismatch
 *   ERROR    — network or execution failure
 */
public class TestExecutor {

    private static final Logger log = Logger.getLogger(TestExecutor.class.getName());

    private final MontoyaApi api;
    private final MemoryManager memoryManager;
    private volatile boolean running = false;

    public TestExecutor(MontoyaApi api, MemoryManager memoryManager) {
        this.api = api;
        this.memoryManager = memoryManager;
    }

    /**
     * Execute all test cases sequentially.
     * Calls onUpdate after each test with the populated TestCase result.
     *
     * @param testCases  AI-generated test cases
     * @param sessionId  Current session ID for history recording
     * @param onUpdate   Callback on EDT for UI updates
     */
    public void executeAll(List<TestCase> testCases, String sessionId,
                            Consumer<TestCase> onUpdate) {
        running = true;

        for (TestCase tc : testCases) {
            if (!running) {
                log.info("[TestExecutor] Execution cancelled.");
                break;
            }
            execute(tc, sessionId);
            onUpdate.accept(tc);
        }

        log.info("[TestExecutor] All " + testCases.size() + " tests completed.");
        running = false;
    }

    public void stop() { running = false; }

    /** Execute a single test case and populate its result fields. */
    private void execute(TestCase tc, String sessionId) {
        tc.executedAt = Instant.now().toString();

        try {
            // Parse the resolved URL
            URI uri = new URI(tc.urlResolved);
            String host = uri.getHost();
            int port = uri.getPort();
            boolean secure = "https".equalsIgnoreCase(uri.getScheme());

            if (port <= 0) port = secure ? 443 : 80;

            // Build path+query
            String path = uri.getRawPath();
            if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
            if (path.isBlank()) path = "/";

            // Build the HTTP service
            burp.api.montoya.http.HttpService service =
                    burp.api.montoya.http.HttpService.httpService(host, port, secure);

            // Start building the request
            HttpRequest request = HttpRequest.httpRequest(service,
                    buildRawRequest(tc.method, path, host, tc.headers, tc.body));

            // Send via Burp's HTTP engine
            HttpRequestResponse result = api.http().sendRequest(request);

            int actualStatus = result.response().statusCode();
            tc.actualStatus = actualStatus;
            tc.verdict = determineVerdict(tc.expectedStatus, actualStatus);

            log.info("[TestExecutor] " + tc.testId + ": " + tc.method + " " + tc.urlResolved
                    + " → expected=" + tc.expectedStatus + " actual=" + actualStatus
                    + " [" + tc.verdict + "]");

        } catch (Exception e) {
            tc.actualStatus = -1;
            tc.verdict = "ERROR";
            tc.errorMessage = e.getMessage();
            log.warning("[TestExecutor] " + tc.testId + " failed: " + e.getMessage());
        }

        // Persist result to pentest memory
        memoryManager.recordTestResult(tc, sessionId);
    }

    /**
     * Determine test verdict based on expected vs actual status code.
     *
     * CRITICAL is the most important finding — access that should be denied but was granted.
     */
    private static String determineVerdict(int expected, int actual) {
        if (actual == expected) return "PASS";

        // Authorization bypass: expected denial but got success
        boolean expectedDenial = (expected == 401 || expected == 403);
        boolean gotSuccess = (actual == 200 || actual == 201 || actual == 202 || actual == 204);
        if (expectedDenial && gotSuccess) return "CRITICAL";

        return "FAIL";
    }

    /**
     * Build raw HTTP request bytes in the format Burp's HttpRequest expects.
     * Handles GET/POST/PUT/DELETE/PATCH with proper headers.
     */
    private String buildRawRequest(String method, String path, String host,
                                    Map<String, String> headers, String body) {
        StringBuilder sb = new StringBuilder();
        sb.append(method.toUpperCase()).append(" ").append(path).append(" HTTP/1.1\r\n");
        sb.append("Host: ").append(host).append("\r\n");
        sb.append("User-Agent: AI-API-Testing-BurpExtension/1.0\r\n");
        sb.append("Accept: application/json\r\n");
        sb.append("Connection: close\r\n");

        // Add custom headers (auth tokens, content-type, etc.)
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                // Skip Host header — already added
                if (!"host".equalsIgnoreCase(entry.getKey())) {
                    sb.append(entry.getKey()).append(": ").append(entry.getValue()).append("\r\n");
                }
            }
        }

        // Add body if present
        if (body != null && !body.isBlank()) {
            byte[] bodyBytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if (!hasHeader(headers, "Content-Type")) {
                sb.append("Content-Type: application/json\r\n");
            }
            sb.append("Content-Length: ").append(bodyBytes.length).append("\r\n");
            sb.append("\r\n");
            sb.append(body);
        } else {
            sb.append("\r\n");
        }

        return sb.toString();
    }

    private boolean hasHeader(Map<String, String> headers, String name) {
        if (headers == null) return false;
        return headers.keySet().stream()
                .anyMatch(k -> k.equalsIgnoreCase(name));
    }
}
