package club.glaced.queue.task;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.api.event.QueueScaleEvent;
import club.glaced.queue.service.QueueService;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class QueueMaintenanceTask implements Runnable {

    private final GlacedQueuePlugin plugin;

    public QueueMaintenanceTask(GlacedQueuePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        FileConfiguration config = plugin.getConfig();
        QueueService service = plugin.getQueueService();

        if (config.getBoolean("aging.enabled", true)) {
            service.ageQueues(
                    config.getLong("aging.after-seconds", 120) * 1000L,
                    config.getInt("aging.floor-tier", 1),
                    config.getLong("aging.interval-seconds", 30) * 1000L);
        }

        if (config.getBoolean("autoscale.enabled", false)) {
            runAutoscale(service, config);
        }
    }

    private void runAutoscale(QueueService service, FileConfiguration config) {
        int threshold = config.getInt("autoscale.queue-threshold", 20);
        long sustained = config.getLong("autoscale.sustained-seconds", 60) * 1000L;
        long cooldown = config.getLong("autoscale.cooldown-seconds", 300) * 1000L;
        String webhook = config.getString("autoscale.webhook-url", "");

        for (String target : service.getValidTargets()) {
            if (!service.shouldScale(target, threshold, sustained, cooldown)) {
                continue;
            }

            long size = service.getQueueCount(target);

            plugin.getLogger().info(
                    "[Autoscale] Queue '" + target + "' has " + size + " players, requesting capacity.");
            Bukkit.getPluginManager().callEvent(new QueueScaleEvent(target, size));

            if (webhook != null && !webhook.isEmpty()) {
                postWebhook(webhook, target, size);
            }
        }
    }

    private void postWebhook(String url, String target, long size) {
        String body = "{\"event\":\"queue_scale\","
                + "\"target\":\"" + target.replace("\"", "") + "\","
                + "\"queueSize\":" + size + "}";

        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(3000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");

            try (OutputStream out = connection.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }

            int status = connection.getResponseCode();

            if (status >= 300) {
                plugin.getLogger().warning("[Autoscale] Webhook answered HTTP " + status);
            }

            connection.disconnect();
        } catch (Exception e) {
            plugin.getLogger().warning("[Autoscale] Webhook failed: " + e.getMessage());
        }
    }
}
