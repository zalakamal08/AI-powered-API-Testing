package com.burpext.aiapitesting.logic;

import com.burpext.aiapitesting.model.PentestMemory;
import com.burpext.aiapitesting.model.SessionMetadata;
import com.burpext.aiapitesting.model.TestCase;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * MemoryManager — the brain of the pentest session.
 *
 * Manages the persistent pentest_memory.json file that accumulates all
 * API knowledge across every session — like a real pentester's notes.
 *
 * Key responsibilities:
 * 1. Load/save PentestMemory to/from disk (atomic writes)
 * 2. Merge new session data into existing memory (dedup endpoints, union IDs)
 * 3. Build compact AI context JSON for GPT-4o prompts
 * 4. Record test results for historical tracking
 */
public class MemoryManager {

    private static final Logger log = Logger.getLogger(MemoryManager.class.getName());
    private static final String MEMORY_FILE = "pentest_memory.json";

    private final Path memoryFile;
    private final ObjectMapper mapper;
    private PentestMemory memory;

    public MemoryManager(Path configDir) {
        this.memoryFile = configDir.resolve(MEMORY_FILE);
        this.mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(SerializationFeature.INDENT_OUTPUT);
        load();
    }

    // ── Load / Save ───────────────────────────────────────────────────────────

    /** Load memory from disk. Creates empty if not found. */
    public synchronized void load() {
        if (Files.exists(memoryFile)) {
            try {
                memory = mapper.readValue(memoryFile.toFile(), PentestMemory.class);
                log.info("[MemoryManager] Loaded " + memory.discoveredEndpoints.size()
                        + " endpoints, " + memory.testHistory.size() + " historical tests from " + memoryFile);
                return;
            } catch (IOException e) {
                log.warning("[MemoryManager] Failed to parse memory file, starting fresh: " + e.getMessage());
            }
        }
        memory = PentestMemory.empty();
        log.info("[MemoryManager] Starting fresh pentest memory at: " + memoryFile);
    }

    /** Save memory to disk atomically. */
    public synchronized void save() {
        try {
            Files.createDirectories(memoryFile.getParent());
            Path tmp = memoryFile.resolveSibling(MEMORY_FILE + ".tmp");
            memory.lastUpdated = Instant.now().toString();
            mapper.writeValue(tmp.toFile(), memory);
            Files.move(tmp, memoryFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            log.info("[MemoryManager] Memory saved: " + memory.discoveredEndpoints.size() + " endpoints");
        } catch (IOException e) {
            log.severe("[MemoryManager] Failed to save memory: " + e.getMessage());
        }
    }

    // ── Session Merge ─────────────────────────────────────────────────────────

    /**
     * Merge a newly recorded user session into the persistent memory.
     * Called after each user stops recording.
     *
     * @param meta       Extracted metadata for this user's session
     * @param userLabel  "user1" or "user2"
     * @param sessionId  Unique ID for this session (e.g., "session_20260408_1842")
     */
    public synchronized void mergeSession(SessionMetadata meta, String userLabel, String sessionId) {
        int newEndpoints = 0;
        String now = Instant.now().toString();

        // 1. Update target from first URL seen
        if (memory.target == null && !meta.rawRequests.isEmpty()) {
            memory.target = meta.rawRequests.get(0).getHost();
        }

        // 2. Merge auth tokens (most recent overwrites)
        PentestMemory.UserAuth auth = new PentestMemory.UserAuth();
        auth.userLabel = userLabel;
        auth.capturedAt = now;
        if (!meta.bearerTokens.isEmpty()) auth.bearerToken = meta.bearerTokens.get(0);
        if (!meta.sessionCookies.isEmpty()) {
            for (String cookie : meta.sessionCookies) {
                String[] parts = cookie.split("=", 2);
                if (parts.length == 2) auth.cookies.put(parts[0], parts[1]);
            }
        }
        if (!meta.apiKeys.isEmpty()) auth.apiKey = meta.apiKeys.get(0);
        memory.authTokens.put(userLabel, auth);

        // 3. Merge user identifiers (union, dedup)
        memory.userIdentifiers.computeIfAbsent(userLabel, k -> new ArrayList<>());
        Set<String> existingIds = new HashSet<>(memory.userIdentifiers.get(userLabel));
        for (String id : meta.userIdentifiers) {
            if (existingIds.add(id)) {
                memory.userIdentifiers.get(userLabel).add(id);
            }
        }

        // 4. Merge resource IDs into resource map under generic "resourceId" key
        memory.resourceMap.computeIfAbsent(userLabel, k -> new HashMap<>());
        Map<String, List<String>> userResources = memory.resourceMap.get(userLabel);
        userResources.computeIfAbsent("resourceId", k -> new ArrayList<>());
        Set<String> existingResources = new HashSet<>(userResources.get("resourceId"));
        for (String rid : meta.resourceIds) {
            if (existingResources.add(rid)) {
                userResources.get("resourceId").add(rid);
            }
        }

        // 5. Merge discovered endpoints (dedup by method + template)
        Set<String> knownTemplates = memory.discoveredEndpoints.stream()
                .map(e -> e.method + " " + e.pathTemplate)
                .collect(Collectors.toSet());

        for (String endpoint : meta.endpointTemplates) {
            String[] parts = endpoint.split(" ", 2);
            if (parts.length != 2) continue;
            String method = parts[0];
            String path = parts[1];
            String key = method + " " + path;

            if (knownTemplates.add(key)) {
                PentestMemory.DiscoveredEndpoint ep = new PentestMemory.DiscoveredEndpoint();
                ep.method = method;
                ep.pathTemplate = path;
                ep.firstSeen = now;
                ep.lastSeen = now;
                ep.requiresAuth = meta.bearerTokens.size() > 0 || meta.sessionCookies.size() > 0;
                memory.discoveredEndpoints.add(ep);
                newEndpoints++;
            } else {
                // Update lastSeen for existing endpoint
                memory.discoveredEndpoints.stream()
                        .filter(e -> (e.method + " " + e.pathTemplate).equals(key))
                        .findFirst()
                        .ifPresent(e -> e.lastSeen = now);
            }
        }

        // 6. Log session
        PentestMemory.SessionLog sessionLog = new PentestMemory.SessionLog();
        sessionLog.sessionId = sessionId;
        sessionLog.userLabel = userLabel;
        sessionLog.requestCount = meta.requestCount;
        sessionLog.newEndpointsDiscovered = newEndpoints;
        sessionLog.recordedAt = now;
        sessionLog.target = memory.target;
        memory.sessions.add(sessionLog);

        save();
        log.info("[MemoryManager] Merged session " + sessionId + ": "
                + newEndpoints + " new endpoints for " + userLabel);
    }

    /**
     * Record the result of a test case execution into persistent history.
     */
    public synchronized void recordTestResult(TestCase tc, String sessionId) {
        PentestMemory.TestCaseResult result = new PentestMemory.TestCaseResult();
        result.testId = tc.testId;
        result.name = tc.name;
        result.method = tc.method;
        result.urlResolved = tc.urlResolved;
        result.expectedStatus = tc.expectedStatus;
        result.actualStatus = tc.actualStatus;
        result.verdict = tc.verdict;
        result.vulnerabilityType = tc.vulnerabilityType;
        result.executedAt = Instant.now().toString();
        result.sessionId = sessionId;
        memory.testHistory.add(result);
        // Save periodically (after every test for real-time persistence)
        save();
    }

    // ── AI Context Builder ────────────────────────────────────────────────────

    /**
     * Build the compact memory context JSON string for the GPT-4o prompt.
     * This replaces raw HTTP dumps with distilled intelligence.
     *
     * A real pentester sends their notes to the AI, not raw packet captures.
     */
    public synchronized String buildAiContext() {
        try {
            Map<String, Object> context = new LinkedHashMap<>();

            // Target info
            context.put("target", memory.target != null ? memory.target : "unknown");
            context.put("analysisTimestamp", Instant.now().toString());

            // All discovered endpoints (the full API surface map)
            List<Map<String, Object>> endpoints = new ArrayList<>();
            for (PentestMemory.DiscoveredEndpoint ep : memory.discoveredEndpoints) {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("method", ep.method);
                e.put("path", ep.pathTemplate);
                e.put("requiresAuth", ep.requiresAuth);
                e.put("lastSeen", ep.lastSeen);
                endpoints.add(e);
            }
            context.put("discoveredEndpoints", endpoints);

            // User 1 auth + resources
            context.put("user1", buildUserContext("user1"));

            // User 2 auth + resources
            context.put("user2", buildUserContext("user2"));

            // Previous test results (last 30 — avoid repeating these)
            List<Map<String, Object>> previousTests = new ArrayList<>();
            List<PentestMemory.TestCaseResult> history = memory.testHistory;
            int startIdx = Math.max(0, history.size() - 30);
            for (PentestMemory.TestCaseResult r : history.subList(startIdx, history.size())) {
                Map<String, Object> t = new LinkedHashMap<>();
                t.put("testId", r.testId);
                t.put("method", r.method);
                t.put("url", r.urlResolved);
                t.put("expected", r.expectedStatus);
                t.put("actual", r.actualStatus);
                t.put("verdict", r.verdict);
                t.put("type", r.vulnerabilityType);
                previousTests.add(t);
            }
            context.put("previousTests", previousTests);
            context.put("criticalFindingsTotal", memory.criticalCount());
            context.put("totalEndpoints", memory.discoveredEndpoints.size());

            return mapper.writeValueAsString(context);
        } catch (Exception e) {
            log.warning("[MemoryManager] Failed to build AI context: " + e.getMessage());
            return "{}";
        }
    }

    private Map<String, Object> buildUserContext(String userLabel) {
        Map<String, Object> user = new LinkedHashMap<>();

        // Auth tokens
        PentestMemory.UserAuth auth = memory.authTokens.get(userLabel);
        if (auth != null) {
            user.put("hasToken", auth.bearerToken != null || !auth.cookies.isEmpty());
            user.put("tokenType", auth.bearerToken != null ? "Bearer" :
                    (!auth.cookies.isEmpty() ? "Cookie" : "None"));
            // Truncate token to 20 chars for prompt (AI just needs to know it exists)
            if (auth.bearerToken != null && auth.bearerToken.length() > 20) {
                user.put("tokenPreview", auth.bearerToken.substring(0, 20) + "...");
            }
        } else {
            user.put("hasToken", false);
        }

        // User identifiers
        user.put("userIds", memory.userIdentifiers.getOrDefault(userLabel, new ArrayList<>()));

        // Resource map
        user.put("resources", memory.resourceMap.getOrDefault(userLabel, new HashMap<>()));

        return user;
    }

    // ── Getters ───────────────────────────────────────────────────────────────

    public synchronized PentestMemory getMemory() { return memory; }

    public synchronized String getMemoryFilePath() { return memoryFile.toString(); }

    /** Clear and reset memory (for "Clear Memory" button) */
    public synchronized void reset() {
        memory = PentestMemory.empty();
        save();
        log.info("[MemoryManager] Memory reset.");
    }

    public synchronized boolean hasBothUsers() {
        return memory.hasBothUsers();
    }

    /** Get the auth token string for a user (for test case header injection) */
    public synchronized String getAuthHeader(String userLabel) {
        PentestMemory.UserAuth auth = memory.authTokens.get(userLabel);
        if (auth == null) return null;
        return auth.getPrimaryAuthHeader();
    }

    /** Get all IDs known to belong to a specific user */
    public synchronized List<String> getUserIds(String userLabel) {
        return memory.userIdentifiers.getOrDefault(userLabel, new ArrayList<>());
    }
}
