package com.burpext.aiapitesting.util;

import java.util.regex.Pattern;

/**
 * Centralized regex patterns for API security extraction.
 * A pentester's pattern library — covers common auth token formats,
 * numeric/UUID resource IDs, and session cookies.
 */
public final class RegexPatterns {

    private RegexPatterns() { /* utility class */ }

    // ── Auth Token Patterns ───────────────────────────────────────────────────

    /** Bearer token in Authorization header: "Bearer eyJhbGciOiJIUzI1NiJ9..." */
    public static final Pattern BEARER_TOKEN =
            Pattern.compile("Bearer\\s+([A-Za-z0-9\\-_\\.]+)", Pattern.CASE_INSENSITIVE);

    /** JWT pattern (3-part base64url separated by dots) */
    public static final Pattern JWT_TOKEN =
            Pattern.compile("([A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+)");

    /** Session/auth cookies: session=, token=, auth=, jwt=, sid=, access_token= */
    public static final Pattern SESSION_COOKIE =
            Pattern.compile("(?:session|token|auth|jwt|sid|access_token|refresh_token|sessionid)=([^;\\s,]+)",
                    Pattern.CASE_INSENSITIVE);

    /** X-API-Key header value */
    public static final Pattern API_KEY_HEADER =
            Pattern.compile("^X-API-Key:\\s*(.+)$", Pattern.MULTILINE | Pattern.CASE_INSENSITIVE);

    /** API key in Authorization: ApiKey xxx */
    public static final Pattern APIKEY_AUTH =
            Pattern.compile("ApiKey\\s+([A-Za-z0-9\\-_\\.]+)", Pattern.CASE_INSENSITIVE);

    // ── User/Resource ID Patterns ─────────────────────────────────────────────

    /**
     * Numeric ID in common API path segments.
     * Matches: /users/123, /accounts/456, /profile/789, /orders/100, /items/42, /resources/99
     */
    public static final Pattern NUMERIC_ID_IN_PATH =
            Pattern.compile("/(?:users|accounts|profile|profiles|orders|items|resources|" +
                    "clients|customers|employees|members|tenants|projects|invoices|" +
                    "tickets|issues|messages|posts|comments|products|records|" +
                    "documents|files|reports|subscriptions|payments|transactions)/(\\d+)",
                    Pattern.CASE_INSENSITIVE);

    /** Generic numeric path segment (any /endpoint/123 pattern) */
    public static final Pattern GENERIC_NUMERIC_PATH =
            Pattern.compile("/([A-Za-z][A-Za-z0-9\\-_]*?)/(\\d{1,15})(?:/|$|\\?)");

    /** UUID in URL path: /api/users/550e8400-e29b-41d4-a716-446655440000 */
    public static final Pattern UUID_IN_PATH =
            Pattern.compile("/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}" +
                    "-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(?:/|$|\\?)");

    /** Short alphanumeric ID in path (slugs like /users/abc123def) */
    public static final Pattern SLUG_ID_IN_PATH =
            Pattern.compile("/(?:users|accounts|profile|profiles)/([a-zA-Z0-9]{6,32})(?:/|$|\\?)");

    // ── Path Normalization ────────────────────────────────────────────────────

    /** Match numeric path segments for replacement with {id} */
    public static final Pattern NORMALIZE_NUMERIC =
            Pattern.compile("/(\\d+)(?=/|$|\\?)");

    /** Match UUID path segments for replacement with {uuid} */
    public static final Pattern NORMALIZE_UUID =
            Pattern.compile("/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}" +
                    "-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(?=/|$|\\?)");

    // ── Response Body JSON Fields ─────────────────────────────────────────────

    /**
     * Common resource ownership fields in JSON response bodies.
     * These are scanned for resource ID extraction.
     */
    public static final String[] RESOURCE_ID_FIELDS = {
            "id", "userId", "user_id", "accountId", "account_id",
            "resourceId", "resource_id", "ownerId", "owner_id",
            "customerId", "customer_id", "clientId", "client_id",
            "profileId", "profile_id", "memberId", "member_id",
            "tenantId", "tenant_id", "projectId", "project_id",
            "orderId", "order_id", "invoiceId", "invoice_id",
            "subscriptionId", "subscription_id", "documentId", "document_id"
    };

    // ── Content Type Helpers ──────────────────────────────────────────────────

    /** Detect JSON content type */
    public static final Pattern JSON_CONTENT_TYPE =
            Pattern.compile("application/json", Pattern.CASE_INSENSITIVE);

    /** Detect JWT in any header value */
    public static final Pattern DETECT_JWT_IN_HEADER =
            Pattern.compile("eyJ[A-Za-z0-9\\-_]+\\.eyJ[A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+");

    // ── Helper method ─────────────────────────────────────────────────────────

    /**
     * Normalize a URL path to a template by replacing dynamic segments.
     * /api/users/123 → /api/users/{id}
     * /api/users/550e8400-e29b-41d4-a716-446655440000 → /api/users/{uuid}
     */
    public static String normalizePath(String path) {
        String normalized = NORMALIZE_UUID.matcher(path)
                .replaceAll("/{uuid}");
        normalized = NORMALIZE_NUMERIC.matcher(normalized)
                .replaceAll("/{id}");
        // Remove query string
        int qIdx = normalized.indexOf('?');
        if (qIdx >= 0) normalized = normalized.substring(0, qIdx);
        return normalized;
    }
}
