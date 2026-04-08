package com.burpext.aiapitesting.logic;

import com.burpext.aiapitesting.model.TestCase;
import com.burpext.aiapitesting.util.ConfigManager;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.logging.Logger;

/**
 * AiAnalysisClient — sends pentest memory context to OpenAI GPT-4o
 * and parses the response into executable test cases.
 *
 * Uses the MEMORY-ENRICHED prompt strategy: instead of sending raw HTTP dumps
 * (which are huge and hit token limits), we send the distilled PentestMemory context.
 *
 * This is how a real pentester thinks: you don't paste 500 raw requests to the AI,
 * you send your structured notes about endpoints, who owns which IDs, and tokens.
 */
public class AiAnalysisClient {

    private static final Logger log = Logger.getLogger(AiAnalysisClient.class.getName());
    private static final String OPENAI_URL = "https://api.openai.com/v1/chat/completions";

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient;
    private final ConfigManager config;

    public AiAnalysisClient(ConfigManager config) {
        this.config = config;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    /**
     * Analyze both user sessions and generate test cases.
     *
     * @param memoryContext  JSON string from MemoryManager.buildAiContext()
     * @param user1Delta     New endpoint templates seen this session for user1
     * @param user2Delta     New endpoint templates seen this session for user2
     * @return List of TestCase objects parsed from GPT-4o response
     */
    public List<TestCase> analyze(String memoryContext, List<String> user1Delta,
                                   List<String> user2Delta) throws Exception {
        String apiKey = config.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("OpenAI API key not configured. " +
                    "Enter your key in the API Key field.");
        }

        String prompt = buildUserPrompt(memoryContext, user1Delta, user2Delta);
        String requestBody = buildRequestBody(prompt);

        log.info("[AiAnalysisClient] Sending " + requestBody.length() + " chars to OpenAI...");

        HttpResponse<String> response = sendWithRetry(requestBody, apiKey, 2);

        if (response.statusCode() != 200) {
            throw new RuntimeException("OpenAI API error " + response.statusCode() + ": " + response.body());
        }

        return parseResponse(response.body());
    }

    // ── Prompt Construction ───────────────────────────────────────────────────

    private String buildUserPrompt(String memoryContext, List<String> user1Delta,
                                    List<String> user2Delta) {
        StringBuilder sb = new StringBuilder();
        sb.append("PENTEST MEMORY (accumulated knowledge from all recorded sessions):\n");
        sb.append(memoryContext);
        sb.append("\n\n");

        sb.append("NEW SESSION DELTA — endpoints seen in the CURRENT recording:\n");
        sb.append("USER 1 NEW ENDPOINTS:\n");
        for (String ep : user1Delta) sb.append("  - ").append(ep).append("\n");
        sb.append("\nUSER 2 NEW ENDPOINTS:\n");
        for (String ep : user2Delta) sb.append("  - ").append(ep).append("\n");

        sb.append("\n\nTASKS:\n");
        sb.append("1. Based on the userIds and resources in memory, determine which resource IDs belong to user1 vs user2.\n");
        sb.append("2. For EVERY endpoint in discoveredEndpoints, check if user1's auth token combined with user2's resource IDs would succeed (BOLA/IDOR).\n");
        sb.append("3. Also check the reverse: user2's token + user1's resource IDs.\n");
        sb.append("4. Generate unauthenticated variants of every endpoint that requiresAuth=true.\n");
        sb.append("5. DO NOT generate test cases already present in previousTests (check testId or method+url combination).\n");
        sb.append("6. For vertical privilege escalation: if there are admin-looking endpoints (/admin, /internal, /management), test with non-admin tokens.\n");
        sb.append("\n");
        sb.append("Return ONLY a valid JSON array. No markdown, no explanation, no code blocks. The array must match this schema:\n");
        sb.append("[\n");
        sb.append("  {\n");
        sb.append("    \"testId\": \"TC001\",\n");
        sb.append("    \"name\": \"BOLA - User1 accesses User2 profile\",\n");
        sb.append("    \"method\": \"GET\",\n");
        sb.append("    \"urlTemplate\": \"/api/users/{user2_id}/profile\",\n");
        sb.append("    \"urlResolved\": \"https://api.example.com/api/users/99/profile\",\n");
        sb.append("    \"headers\": {\"Authorization\": \"Bearer {user1_token}\"},\n");
        sb.append("    \"body\": null,\n");
        sb.append("    \"expectedStatus\": 403,\n");
        sb.append("    \"vulnerabilityType\": \"BOLA\",\n");
        sb.append("    \"scenario\": \"User1 uses their own token to access User2's profile — should be denied\"\n");
        sb.append("  }\n");
        sb.append("]\n");
        sb.append("vulnerabilityType must be one of: BOLA, IDOR, UNAUTH, HORIZONTAL_PRIV_ESC, VERTICAL_PRIV_ESC\n");
        sb.append("Replace {user1_token} and {user2_token} in headers with the ACTUAL token values from the memory context.\n");
        sb.append("Replace {user1_id}, {user2_id}, {id} in URLs with ACTUAL ID values from userIds/resources in the memory context.\n");

        return sb.toString();
    }

    private String buildRequestBody(String userPrompt) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.getModel());
        body.put("temperature", 0.2);
        body.put("max_tokens", config.getMaxTokens());

        List<Map<String, String>> messages = new ArrayList<>();

        Map<String, String> systemMsg = new LinkedHashMap<>();
        systemMsg.put("role", "system");
        systemMsg.put("content",
                "You are an API security expert specializing in authorization testing. " +
                "You analyze two user sessions and generate precise test cases for BOLA " +
                "(Broken Object Level Authorization), IDOR (Insecure Direct Object References), " +
                "horizontal privilege escalation, vertical privilege escalation, and unauthenticated " +
                "access vulnerabilities. You output ONLY valid JSON arrays — never prose, never markdown.");
        messages.add(systemMsg);

        Map<String, String> userMsg = new LinkedHashMap<>();
        userMsg.put("role", "user");
        userMsg.put("content", userPrompt);
        messages.add(userMsg);

        body.put("messages", messages);
        return mapper.writeValueAsString(body);
    }

    // ── HTTP + Retry ──────────────────────────────────────────────────────────

    private HttpResponse<String> sendWithRetry(String body, String apiKey, int maxRetries) throws Exception {
        Exception lastException = null;

        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(OPENAI_URL))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + apiKey)
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .timeout(Duration.ofSeconds(90))
                        .build();

                HttpResponse<String> response = httpClient.send(request,
                        HttpResponse.BodyHandlers.ofString());

                // Retry on rate limit or server error
                if (response.statusCode() == 429 || response.statusCode() >= 500) {
                    log.warning("[AiAnalysisClient] Got " + response.statusCode() +
                            ", retrying in 3s... (attempt " + attempt + "/" + maxRetries + ")");
                    Thread.sleep(3000L * attempt);
                    continue;
                }

                return response;
            } catch (Exception e) {
                lastException = e;
                log.warning("[AiAnalysisClient] Attempt " + attempt + " failed: " + e.getMessage());
                if (attempt < maxRetries) Thread.sleep(2000L);
            }
        }

        throw lastException != null ? lastException :
                new RuntimeException("All " + maxRetries + " retry attempts failed");
    }

    // ── Response Parsing ──────────────────────────────────────────────────────

    private List<TestCase> parseResponse(String responseBody) throws Exception {
        JsonNode root = mapper.readTree(responseBody);
        JsonNode choices = root.path("choices");

        if (choices.isEmpty()) {
            throw new RuntimeException("OpenAI returned empty choices array");
        }

        String content = choices.get(0).path("message").path("content").asText();
        log.info("[AiAnalysisClient] Received " + content.length() + " chars from GPT-4o");

        // Strip any accidental markdown code fences
        content = content.trim();
        if (content.startsWith("```")) {
            int firstNewline = content.indexOf('\n');
            content = content.substring(firstNewline + 1);
        }
        if (content.endsWith("```")) {
            content = content.substring(0, content.lastIndexOf("```")).trim();
        }

        // Find the JSON array in the content
        int arrayStart = content.indexOf('[');
        int arrayEnd = content.lastIndexOf(']');
        if (arrayStart >= 0 && arrayEnd > arrayStart) {
            content = content.substring(arrayStart, arrayEnd + 1);
        }

        List<TestCase> testCases = mapper.readValue(content, new TypeReference<>() {});

        // Validate and set defaults
        for (int i = 0; i < testCases.size(); i++) {
            TestCase tc = testCases.get(i);
            if (tc.testId == null) tc.testId = "TC" + String.format("%03d", i + 1);
            if (tc.method == null) tc.method = "GET";
            if (tc.headers == null) tc.headers = new HashMap<>();
            if (tc.expectedStatus <= 0) tc.expectedStatus = 403;
            if (tc.vulnerabilityType == null) tc.vulnerabilityType = "BOLA";
        }

        log.info("[AiAnalysisClient] Parsed " + testCases.size() + " test cases from GPT-4o");
        return testCases;
    }
}
