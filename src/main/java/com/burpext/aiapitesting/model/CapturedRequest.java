package com.burpext.aiapitesting.model;

import java.time.Instant;
import java.util.Map;

/**
 * Immutable record of a single HTTP request/response pair captured during a user journey.
 * Captured by SessionRecorder from Burp's proxy traffic.
 */
public class CapturedRequest {

    private final String method;
    private final String url;
    private final String host;
    private final int port;
    private final String scheme;
    private final Map<String, String> requestHeaders;
    private final String requestBody;
    private final int responseStatus;
    private final Map<String, String> responseHeaders;
    private final String responseBody;
    private final Instant timestamp;

    public CapturedRequest(String method, String url, String host, int port, String scheme,
                           Map<String, String> requestHeaders, String requestBody,
                           int responseStatus, Map<String, String> responseHeaders,
                           String responseBody, Instant timestamp) {
        this.method = method;
        this.url = url;
        this.host = host;
        this.port = port;
        this.scheme = scheme;
        this.requestHeaders = requestHeaders;
        this.requestBody = requestBody;
        this.responseStatus = responseStatus;
        this.responseHeaders = responseHeaders;
        this.responseBody = responseBody;
        this.timestamp = timestamp;
    }

    // Builder-style copy-with for adding response data
    public CapturedRequest withResponse(int status, Map<String, String> headers, String body) {
        return new CapturedRequest(method, url, host, port, scheme,
                requestHeaders, requestBody, status, headers, body, timestamp);
    }

    public String getMethod() { return method; }
    public String getUrl() { return url; }
    public String getHost() { return host; }
    public int getPort() { return port; }
    public String getScheme() { return scheme; }
    public Map<String, String> getRequestHeaders() { return requestHeaders; }
    public String getRequestBody() { return requestBody; }
    public int getResponseStatus() { return responseStatus; }
    public Map<String, String> getResponseHeaders() { return responseHeaders; }
    public String getResponseBody() { return responseBody; }
    public Instant getTimestamp() { return timestamp; }

    @Override
    public String toString() {
        return method + " " + url + " → " + responseStatus;
    }

    // ── Builder ───────────────────────────────────────────────────────────────

    public static class Builder {
        private String method, url, host, scheme, requestBody, responseBody;
        private int port, responseStatus;
        private Map<String, String> requestHeaders, responseHeaders;
        private Instant timestamp;

        public Builder method(String v) { this.method = v; return this; }
        public Builder url(String v) { this.url = v; return this; }
        public Builder host(String v) { this.host = v; return this; }
        public Builder port(int v) { this.port = v; return this; }
        public Builder scheme(String v) { this.scheme = v; return this; }
        public Builder requestHeaders(Map<String, String> v) { this.requestHeaders = v; return this; }
        public Builder requestBody(String v) { this.requestBody = v; return this; }
        public Builder responseStatus(int v) { this.responseStatus = v; return this; }
        public Builder responseHeaders(Map<String, String> v) { this.responseHeaders = v; return this; }
        public Builder responseBody(String v) { this.responseBody = v; return this; }
        public Builder timestamp(Instant v) { this.timestamp = v; return this; }

        public CapturedRequest build() {
            return new CapturedRequest(method, url, host, port, scheme,
                    requestHeaders != null ? requestHeaders : new java.util.HashMap<>(),
                    requestBody != null ? requestBody : "",
                    responseStatus,
                    responseHeaders != null ? responseHeaders : new java.util.HashMap<>(),
                    responseBody != null ? responseBody : "",
                    timestamp != null ? timestamp : Instant.now());
        }
    }
}
