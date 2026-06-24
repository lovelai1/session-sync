package com.example.sessionsync;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

/**
 * Tiny embedded HTTP server built on the JDK's built-in HttpServer.
 * No extra dependencies required.
 *
 * Endpoints:
 *   GET /session  → current session_id.json content (or error JSON)
 *   GET /ping     → {"status":"ok"}   (health-check)
 */
public class SessionHttpServer {

    private final HttpServer        server;
    private final SessionFileWatcher watcher;
    private final Logger             logger;

    public SessionHttpServer(int port, SessionFileWatcher watcher, Logger logger) throws IOException {
        this.watcher = watcher;
        this.logger  = logger;

        server = HttpServer.create(new InetSocketAddress(port), /* backlog */ 8);

        server.createContext("/session", this::handleSession);
        server.createContext("/ping",    this::handlePing);

        // Use a small fixed thread pool so concurrent requests don't block each other
        server.setExecutor(Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "SessionSync-HTTP");
            t.setDaemon(true);
            return t;
        }));
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(/* delay seconds */ 1);
    }

    // ------------------------------------------------------------------ //
    //  Handlers                                                            //
    // ------------------------------------------------------------------ //

    /** Returns the current session JSON (same format as session_id.json). */
    private void handleSession(HttpExchange ex) throws IOException {
        String json = watcher.getCurrentJson();

        if (json == null || json.isEmpty()) {
            json = "{\"error\":\"session_id not available yet — MCXboxBroadcast may still be starting\"}";
        }

        sendJson(ex, 200, json);
    }

    /** Simple health-check so the PC script can tell the server is alive. */
    private void handlePing(HttpExchange ex) throws IOException {
        sendJson(ex, 200, "{\"status\":\"ok\"}");
    }

    // ------------------------------------------------------------------ //
    //  Helpers                                                             //
    // ------------------------------------------------------------------ //

    private void sendJson(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);

        ex.getResponseHeaders().set("Content-Type",  "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-cache, no-store");
        // Allow the PC fetch script / browser to call from any origin
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");

        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
