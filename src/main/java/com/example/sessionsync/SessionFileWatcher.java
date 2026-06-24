package com.example.sessionsync;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

/**
 * Polls session_id.json on disk every N seconds.
 * When the session_id changes it:
 *   1. updates the in-memory copy served by SessionHttpServer
 *   2. optionally POSTs the JSON to an external webhook URL
 */
public class SessionFileWatcher {

    private final Path   filePath;
    private final String webhookUrl;
    private final Logger logger;

    /** Raw JSON last read from the file — served as-is over HTTP. */
    private final AtomicReference<String> currentJson      = new AtomicReference<>("");
    /** Just the session_id value, used to detect changes. */
    private final AtomicReference<String> lastSessionId    = new AtomicReference<>("");

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public SessionFileWatcher(String filePath, String webhookUrl, Logger logger) {
        this.filePath   = Paths.get(filePath);
        this.webhookUrl = (webhookUrl == null) ? "" : webhookUrl.trim();
        this.logger     = logger;
    }

    /** Called by the scheduler on a background thread. */
    public void check() {
        try {
            if (!Files.exists(filePath)) {
                // MCXboxBroadcast hasn't started yet — silently wait
                return;
            }

            String json      = Files.readString(filePath).trim();
            String sessionId = extractField(json, "session_id");

            if (sessionId.isEmpty()) {
                logger.warning("session_id.json exists but contains no session_id field.");
                return;
            }

            if (sessionId.equals(lastSessionId.get())) {
                return; // No change — nothing to do
            }

            // ---- session_id changed ----
            lastSessionId.set(sessionId);
            currentJson.set(json);
            logger.info("Session ID updated: " + sessionId);

            if (!webhookUrl.isEmpty()) {
                pushToWebhook(json);
            }

        } catch (IOException e) {
            logger.warning("Could not read session file: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ //
    //  Simple field extractor — avoids pulling in a JSON library          //
    // ------------------------------------------------------------------ //

    /**
     * Extracts a string field value from a flat JSON object, e.g.
     *   extractField({"session_id":"abc","ts":"..."}, "session_id") → "abc"
     */
    private static String extractField(String json, String key) {
        String needle = "\"" + key + "\":\"";
        int start = json.indexOf(needle);
        if (start == -1) return "";
        start += needle.length();
        int end = json.indexOf('"', start);
        if (end == -1) return "";
        return json.substring(start, end);
    }

    // ------------------------------------------------------------------ //
    //  Webhook push                                                        //
    // ------------------------------------------------------------------ //

    private void pushToWebhook(String json) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(webhookUrl))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(8))
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            logger.info("Webhook push → HTTP " + response.statusCode());

        } catch (Exception e) {
            logger.warning("Webhook push failed: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ //
    //  Getters used by the HTTP server                                     //
    // ------------------------------------------------------------------ //

    /** Returns the raw JSON string to be sent to HTTP clients. */
    public String getCurrentJson() {
        return currentJson.get();
    }

    /** Returns just the session_id value, or empty string if not yet read. */
    public String getCurrentSessionId() {
        return lastSessionId.get();
    }
}
