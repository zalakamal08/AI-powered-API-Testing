package com.burpext.aiapitesting.logic;

import burp.api.montoya.MontoyaApi;
import burp.api.montoya.proxy.http.InterceptedRequest;
import burp.api.montoya.proxy.http.InterceptedResponse;
import burp.api.montoya.proxy.http.ProxyRequestHandler;
import burp.api.montoya.proxy.http.ProxyRequestReceivedAction;
import burp.api.montoya.proxy.http.ProxyRequestToBeSentAction;
import burp.api.montoya.proxy.http.ProxyResponseHandler;
import burp.api.montoya.proxy.http.ProxyResponseReceivedAction;
import burp.api.montoya.proxy.http.ProxyResponseToBeSentAction;
import com.burpext.aiapitesting.model.CapturedRequest;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Logger;

/**
 * SessionRecorder — captures HTTP request/response pairs through Burp's proxy.
 *
 * Implements Montoya's ProxyRequestHandler and ProxyResponseHandler.
 * Recording is user-scoped (User 1 vs User 2) and toggleable via the UI.
 *
 * KEY DECISION: Only captures in-scope requests (respects Burp's scope config).
 * This avoids noise from third-party resources and keeps memory clean.
 */
public class SessionRecorder implements ProxyRequestHandler, ProxyResponseHandler {

    private static final Logger log = Logger.getLogger(SessionRecorder.class.getName());

    public enum RecordingState { IDLE, RECORDING_USER1, RECORDING_USER2 }

    private final MontoyaApi api;

    /** Current recording state */
    private volatile RecordingState state = RecordingState.IDLE;

    /** Pending requests awaiting their response (keyed by Burp message ID) */
    private final Map<Integer, CapturedRequest.Builder> pendingRequests = new ConcurrentHashMap<>();

    /** Completed request/response pairs per user */
    private final List<CapturedRequest> user1Requests = new CopyOnWriteArrayList<>();
    private final List<CapturedRequest> user2Requests = new CopyOnWriteArrayList<>();

    /** Listeners notified when a new request is captured */
    private final List<Runnable> countListeners = new CopyOnWriteArrayList<>();

    public SessionRecorder(MontoyaApi api) {
        this.api = api;
    }

    // ── State Control ─────────────────────────────────────────────────────────

    public void startRecording(int userNumber) {
        if (userNumber == 1) {
            user1Requests.clear();
            state = RecordingState.RECORDING_USER1;
            log.info("[SessionRecorder] Started recording User 1");
        } else {
            user2Requests.clear();
            state = RecordingState.RECORDING_USER2;
            log.info("[SessionRecorder] Started recording User 2");
        }
    }

    public void stopRecording() {
        log.info("[SessionRecorder] Stopped recording. State was: " + state
                + " | User1: " + user1Requests.size()
                + " req, User2: " + user2Requests.size() + " req");
        state = RecordingState.IDLE;
    }

    public RecordingState getState() { return state; }

    public boolean isRecording() { return state != RecordingState.IDLE; }

    // ── Proxy Request Handler ─────────────────────────────────────────────────

    @Override
    public ProxyRequestReceivedAction handleRequestReceived(InterceptedRequest req) {
        if (state == RecordingState.IDLE) {
            return ProxyRequestReceivedAction.continueWith(req);
        }

        // ── IN-SCOPE FILTER ──────────────────────────────────────────────────
        // Only capture requests that are in Burp's target scope.
        // This is the key decision from the user's requirements.
        try {
            String url = req.url();
            if (!api.scope().isInScope(url)) {
                return ProxyRequestReceivedAction.continueWith(req);
            }
        } catch (Exception e) {
            // If scope check fails, skip rather than crash
            return ProxyRequestReceivedAction.continueWith(req);
        }

        try {
            // Build headers map
            Map<String, String> headers = new LinkedHashMap<>();
            for (var header : req.headers()) {
                headers.put(header.name(), header.value());
            }

            // Store partial request (response added later)
            CapturedRequest.Builder builder = new CapturedRequest.Builder()
                    .method(req.method())
                    .url(req.url())
                    .host(req.httpService().host())
                    .port(req.httpService().port())
                    .scheme(req.httpService().secure() ? "https" : "http")
                    .requestHeaders(headers)
                    .requestBody(req.bodyToString())
                    .timestamp(Instant.now());

            pendingRequests.put(req.messageId(), builder);
        } catch (Exception e) {
            log.warning("[SessionRecorder] Error capturing request: " + e.getMessage());
        }

        return ProxyRequestReceivedAction.continueWith(req);
    }

    @Override
    public ProxyRequestToBeSentAction handleRequestToBeSent(InterceptedRequest req) {
        return ProxyRequestToBeSentAction.continueWith(req);
    }

    // ── Proxy Response Handler ────────────────────────────────────────────────

    @Override
    public ProxyResponseReceivedAction handleResponseReceived(InterceptedResponse resp) {
        if (state == RecordingState.IDLE) {
            return ProxyResponseReceivedAction.continueWith(resp);
        }

        try {
            CapturedRequest.Builder builder = pendingRequests.remove(resp.messageId());
            if (builder == null) {
                return ProxyResponseReceivedAction.continueWith(resp);
            }

            // Build response headers map
            Map<String, String> respHeaders = new LinkedHashMap<>();
            for (var header : resp.headers()) {
                respHeaders.put(header.name(), header.value());
            }

            CapturedRequest captured = builder
                    .responseStatus(resp.statusCode())
                    .responseHeaders(respHeaders)
                    .responseBody(resp.bodyToString())
                    .build();

            // Add to the appropriate user's list
            if (state == RecordingState.RECORDING_USER1) {
                user1Requests.add(captured);
            } else if (state == RecordingState.RECORDING_USER2) {
                user2Requests.add(captured);
            }

            // Notify UI count listeners
            countListeners.forEach(Runnable::run);

        } catch (Exception e) {
            log.warning("[SessionRecorder] Error capturing response: " + e.getMessage());
        }

        return ProxyResponseReceivedAction.continueWith(resp);
    }

    @Override
    public ProxyResponseToBeSentAction handleResponseToBeSent(InterceptedResponse resp) {
        return ProxyResponseToBeSentAction.continueWith(resp);
    }

    // ── Accessors ─────────────────────────────────────────────────────────────

    public List<CapturedRequest> getUser1Requests() {
        return Collections.unmodifiableList(user1Requests);
    }

    public List<CapturedRequest> getUser2Requests() {
        return Collections.unmodifiableList(user2Requests);
    }

    public int getUser1Count() { return user1Requests.size(); }
    public int getUser2Count() { return user2Requests.size(); }

    public boolean hasBothUsers() {
        return !user1Requests.isEmpty() && !user2Requests.isEmpty();
    }

    public void addCountListener(Runnable listener) {
        countListeners.add(listener);
    }

    public void clearAll() {
        user1Requests.clear();
        user2Requests.clear();
        pendingRequests.clear();
        state = RecordingState.IDLE;
    }
}
