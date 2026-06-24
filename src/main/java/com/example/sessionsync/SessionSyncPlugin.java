package com.example.sessionsync;

import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class SessionSyncPlugin extends JavaPlugin {

    private SessionFileWatcher watcher;
    private SessionHttpServer  httpServer;
    private ScheduledExecutorService scheduler;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        String filePath     = getConfig().getString ("file-path",    "plugins/Geyser-Spigot/extensions/MCXboxBroadcast/session_id.json");
        int    httpPort     = getConfig().getInt    ("http-port",    8765);
        String webhookUrl   = getConfig().getString ("webhook-url",  "");
        int    pollInterval = getConfig().getInt    ("poll-interval", 5);

        watcher = new SessionFileWatcher(filePath, webhookUrl, getLogger());

        // Start HTTP server
        try {
            httpServer = new SessionHttpServer(httpPort, watcher, getLogger());
            httpServer.start();
            getLogger().info("HTTP server started on :" + httpPort);
        } catch (Exception e) {
            getLogger().severe("Failed to start HTTP server: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Schedule file polling on a background thread (never blocks main thread)
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SessionSync-Watcher");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleWithFixedDelay(watcher::check, 0, pollInterval, TimeUnit.SECONDS);

        getLogger().info("SessionSync enabled — watching: " + filePath);
        getLogger().info("Fetch from PC:  GET http://<server-ip>:" + httpPort + "/session");
    }

    @Override
    public void onDisable() {
        if (scheduler  != null) scheduler.shutdownNow();
        if (httpServer != null) httpServer.stop();
        getLogger().info("SessionSync disabled.");
    }
}
