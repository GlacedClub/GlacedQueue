package club.glaced.queue.http;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.service.QueueService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

public class StatsServer {

    private final GlacedQueuePlugin plugin;
    private HttpServer server;

    public StatsServer(GlacedQueuePlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        String bind = plugin.getConfig().getString("http.bind", "127.0.0.1");
        int port = plugin.getConfig().getInt("http.port", 8085);

        try {
            server = HttpServer.create(new InetSocketAddress(bind, port), 0);
            server.createContext("/queues", this::handle);
            server.setExecutor(null);
            server.start();

            plugin.getLogger().info("[Http] Stats endpoint listening on " + bind + ":" + port);
        } catch (IOException e) {
            plugin.getLogger().warning("[Http] Could not start stats endpoint: " + e.getMessage());
        }
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            if (!"GET".equals(exchange.getRequestMethod())) {
                respond(exchange, 405, "{\"error\":\"method not allowed\"}");

                return;
            }

            if (!isAuthorized(exchange)) {
                respond(exchange, 401, "{\"error\":\"unauthorized\"}");

                return;
            }

            respond(exchange, 200, buildJson());
        } catch (Exception e) {
            respond(exchange, 500, "{\"error\":\"internal error\"}");
        }
    }

    private boolean isAuthorized(HttpExchange exchange) {
        String token = plugin.getConfig().getString("http.token", "");

        if (token == null || token.isEmpty()) {
            return true;
        }

        return ("Bearer " + token).equals(exchange.getRequestHeaders().getFirst("Authorization"));
    }

    private String buildJson() {
        QueueService service = plugin.getQueueService();
        Set<String> targets = service.getValidTargets();

        StringBuilder json = new StringBuilder();
        json.append("{\"server\":\"").append(escape(plugin.getServerId())).append("\",\"queues\":[");

        boolean first = true;

        for (String target : targets) {
            if (!first) {
                json.append(',');
            }

            first = false;

            json.append("{\"target\":\"").append(escape(target)).append('"')
                    .append(",\"size\":").append(service.getQueueCount(target))
                    .append(",\"paused\":").append(service.isPaused(target))
                    .append(",\"secondsPerPlayer\":")
                    .append(String.format(Locale.ROOT, "%.2f", service.getSecondsPerPlayer(target)))
                    .append('}');
        }

        return json.append("]}").toString();
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);

        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
