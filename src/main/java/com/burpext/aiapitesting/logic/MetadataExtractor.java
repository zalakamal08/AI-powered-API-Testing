package com.burpext.aiapitesting.logic;

import com.burpext.aiapitesting.model.CapturedRequest;
import com.burpext.aiapitesting.model.SessionMetadata;
import com.burpext.aiapitesting.util.RegexPatterns;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.*;
import java.util.logging.Logger;
import java.util.regex.Matcher;

/**
 * MetadataExtractor — distills intelligence from raw HTTP traffic.
 *
 * Takes a list of CapturedRequests from a user's session and extracts:
 * 1. Auth tokens (Bearer JWT, session cookies, API keys)
 * 2. User identifiers (numeric/UUID IDs that appear in URL paths)
 * 3. Resource IDs (from URL paths and JSON response body fields)
 * 4. Normalized endpoint templates (GET /api/users/{id})
 *
 * This is the "pentest notes" extraction layer — from raw packets → intelligence.
 */
public class MetadataExtractor {

    private static final Logger log = Logger.getLogger(MetadataExtractor.class.getName());
    private static final ObjectMapper mapper = new ObjectMapper();

    /**
     * Extract all intelligence from a user session.
     *
     * @param requests  Captured request/response pairs
     * @param userLabel "user1" or "user2"
     * @return Populated SessionMetadata ready to merge into PentestMemory
     */
    public SessionMetadata extract(List<CapturedRequest> requests, String userLabel) {
        SessionMetadata meta = new SessionMetadata();
        meta.userLabel = userLabel;
        meta.requestCount = requests.size();
        meta.rawRequests = requests;

        Set<String> bearerSet = new LinkedHashSet<>();
        Set<String> cookieSet = new LinkedHashSet<>();
        Set<String> apiKeySet = new LinkedHashSet<>();
        Set<String> userIdSet = new LinkedHashSet<>();
        Set<String> resourceIdSet = new LinkedHashSet<>();
        Set<String> endpointSet = new LinkedHashSet<>();

        for (CapturedRequest req : requests) {
            extractAuthTokens(req, bearerSet, cookieSet, apiKeySet);
            extractIdsFromUrl(req.getUrl(), userIdSet);
            extractIdsFromResponseBody(req.getResponseBody(), resourceIdSet);
            endpointSet.add(buildEndpointTemplate(req.getMethod(), req.getUrl()));
        }

        meta.bearerTokens = new ArrayList<>(bearerSet);
        meta.sessionCookies = new ArrayList<>(cookieSet);
        meta.apiKeys = new ArrayList<>(apiKeySet);
        meta.userIdentifiers = new ArrayList<>(userIdSet);
        meta.resourceIds = new ArrayList<>(resourceIdSet);
        meta.endpointTemplates = new ArrayList<>(endpointSet);

        log.info("[MetadataExtractor] " + userLabel + ": "
                + meta.bearerTokens.size() + " tokens, "
                + meta.userIdentifiers.size() + " user IDs, "
                + meta.endpointTemplates.size() + " unique endpoints");

        return meta;
    }

    // ── Auth Token Extraction ─────────────────────────────────────────────────

    private void extractAuthTokens(CapturedRequest req, Set<String> bearers,
                                    Set<String> cookies, Set<String> apiKeys) {
        Map<String, String> headers = req.getRequestHeaders();

        for (Map.Entry<String, String> entry : headers.entrySet()) {
            String name = entry.getKey().toLowerCase();
            String value = entry.getValue();

            // Authorization: Bearer <token>
            if (name.equals("authorization")) {
                Matcher m = RegexPatterns.BEARER_TOKEN.matcher(value);
                if (m.find()) bearers.add(m.group(1));

                // Authorization: ApiKey <key>
                Matcher m2 = RegexPatterns.APIKEY_AUTH.matcher(value);
                if (m2.find()) apiKeys.add(m2.group(1));
            }

            // Cookie: session=abc123; token=xyz
            if (name.equals("cookie")) {
                Matcher m = RegexPatterns.SESSION_COOKIE.matcher(value);
                while (m.find()) cookies.add(m.group(0)); // Full "name=value" pair
            }

            // X-API-Key: <key>
            if (name.equals("x-api-key")) {
                apiKeys.add(value.trim());
            }
        }
    }

    // ── User/Resource ID Extraction from URLs ─────────────────────────────────

    private void extractIdsFromUrl(String url, Set<String> ids) {
        if (url == null) return;

        // Named resource paths: /users/123
        Matcher m1 = RegexPatterns.NUMERIC_ID_IN_PATH.matcher(url);
        while (m1.find()) ids.add(m1.group(1));

        // UUID in path
        Matcher m2 = RegexPatterns.UUID_IN_PATH.matcher(url);
        while (m2.find()) ids.add(m2.group(1));

        // Generic numeric path segments
        Matcher m3 = RegexPatterns.GENERIC_NUMERIC_PATH.matcher(url);
        while (m3.find()) ids.add(m3.group(2));
    }

    // ── Resource ID Extraction from Response JSON ─────────────────────────────

    private void extractIdsFromResponseBody(String body, Set<String> ids) {
        if (body == null || body.isBlank()) return;

        // Only process JSON bodies
        String trimmed = body.trim();
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return;

        try {
            JsonNode root = mapper.readTree(body);
            extractJsonFieldIds(root, ids, 0);
        } catch (Exception e) {
            // Not valid JSON — skip silently
        }
    }

    private void extractJsonFieldIds(JsonNode node, Set<String> ids, int depth) {
        if (depth > 4) return; // Don't recurse too deep

        if (node.isObject()) {
            for (String field : RegexPatterns.RESOURCE_ID_FIELDS) {
                JsonNode val = node.get(field);
                if (val != null && (val.isTextual() || val.isNumber())) {
                    String strVal = val.asText();
                    if (!strVal.isBlank() && strVal.length() <= 64) {
                        ids.add(strVal);
                    }
                }
            }
            // Recurse into nested objects
            node.fields().forEachRemaining(entry -> {
                JsonNode child = entry.getValue();
                if (child.isObject() || child.isArray()) {
                    extractJsonFieldIds(child, ids, depth + 1);
                }
            });
        } else if (node.isArray()) {
            // Recurse into first few array elements
            int count = 0;
            for (JsonNode element : node) {
                if (count++ > 5) break;
                extractJsonFieldIds(element, ids, depth + 1);
            }
        }
    }

    // ── Endpoint Template Builder ─────────────────────────────────────────────

    private String buildEndpointTemplate(String method, String url) {
        if (url == null) return method + " /";

        // Extract path from URL
        String path;
        try {
            java.net.URI uri = new java.net.URI(url);
            path = uri.getPath();
            if (path == null || path.isBlank()) path = "/";
        } catch (Exception e) {
            // Fallback: strip scheme and host
            int slashIdx = url.indexOf('/', url.indexOf("//") + 2);
            path = slashIdx >= 0 ? url.substring(slashIdx).split("\\?")[0] : "/";
        }

        // Normalize dynamic segments
        String normalized = RegexPatterns.normalizePath(path);
        return method.toUpperCase() + " " + normalized;
    }
}
