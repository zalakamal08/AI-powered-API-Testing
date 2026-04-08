package com.burpext.aiapitesting.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Metadata extracted from a single user's recorded session.
 * This is the distilled intelligence from raw CapturedRequests — tokens, IDs, endpoints.
 * Produced by MetadataExtractor and merged into PentestMemory by MemoryManager.
 */
public class SessionMetadata {

    /** Label: "user1" or "user2" */
    public String userLabel;

    /** Auth tokens found in this session */
    public List<String> bearerTokens = new ArrayList<>();
    public List<String> sessionCookies = new ArrayList<>();
    public List<String> apiKeys = new ArrayList<>();

    /** Numeric/UUID user identifiers found in URL paths */
    public List<String> userIdentifiers = new ArrayList<>();

    /** Resource IDs from URL paths and response bodies */
    public List<String> resourceIds = new ArrayList<>();

    /** Normalized endpoint templates: "GET /api/users/{id}" */
    public List<String> endpointTemplates = new ArrayList<>();

    /** Raw requests for reference (not serialized to memory file) */
    public transient List<CapturedRequest> rawRequests = new ArrayList<>();

    /** Number of requests in this session */
    public int requestCount;

    /** Primary auth token (first bearer or cookie found) */
    public String getPrimaryToken() {
        if (!bearerTokens.isEmpty()) return "Bearer " + bearerTokens.get(0);
        if (!sessionCookies.isEmpty()) return sessionCookies.get(0);
        if (!apiKeys.isEmpty()) return apiKeys.get(0);
        return null;
    }

    @Override
    public String toString() {
        return userLabel + ": " + requestCount + " requests, "
                + endpointTemplates.size() + " unique endpoints, "
                + bearerTokens.size() + " bearer tokens";
    }
}
