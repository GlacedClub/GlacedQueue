package club.glaced.queue;

import club.glaced.queue.command.QueueAdminCommand;
import club.glaced.queue.command.QueueCommand;
import club.glaced.queue.hook.GlacedQueueExpansion;
import club.glaced.queue.http.StatsServer;
import club.glaced.queue.listener.PlayerConnectionListener;
import club.glaced.queue.manager.RedisManager;
import club.glaced.queue.service.PriorityManager;
import club.glaced.queue.service.QueueService;
import club.glaced.queue.service.TransferTracker;
import club.glaced.queue.task.QueueMaintenanceTask;
import club.glaced.queue.task.QueueNotifyTask;
import club.glaced.queue.task.QueueProcessTask;
import club.glaced.queue.util.CompatUtils;
import club.glaced.queue.util.SchedulerUtils;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

public class GlacedQueuePlugin extends JavaPlugin {

    @Getter
    private static GlacedQueuePlugin instance;

    @Getter
    private String serverId;
    @Getter
    private boolean hub;

    @Getter
    private RedisManager redisManager;
    @Getter
    private QueueService queueService;
    @Getter
    private PriorityManager priorityManager;
    @Getter
    private TransferTracker transferTracker;

    private StatsServer statsServer;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "GlacedQueue-Scheduler");
        thread.setDaemon(true);
        return thread;
    });

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();
        this.serverId = getConfig().getString("server-id", "UNKNOWN");
        this.hub = getConfig().getBoolean("is-hub", false);

        setupRedis();
        this.priorityManager = new PriorityManager(this);
        this.queueService = new QueueService(this, redisManager, priorityManager);
        this.transferTracker = new TransferTracker(this, scheduler);

        getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        getServer().getPluginManager().registerEvents(new PlayerConnectionListener(this), this);

        setupCommands();
        hookPlaceholderAPI();
        startPluginTasks();

        getLogger().info("========================================");
        getLogger().info(" GlacedQueue " + getDescription().getVersion() + " by Glaced Club");
        getLogger().info(" Server-ID: " + serverId);
        getLogger().info(" Mode: " + (hub ? "HUB (Notifier)" : "GAME (Processor)"));
        getLogger().info(" Folia: " + (SchedulerUtils.isFolia() ? "yes" : "no"));
        getLogger().info("========================================");
    }

    public void reload() {
        reloadConfig();
        this.serverId = getConfig().getString("server-id", serverId);
        this.hub = getConfig().getBoolean("is-hub", hub);
        priorityManager.reload(this);
        queueService.reload();
    }

    public void handleTransfer(String channel, String message) {
        if (!channel.equals("glacedqueue:transfer")) return;

        String[] parts = message.split(":");
        if (parts.length < 2 || parts.length > 3) return;

        UUID uuid;
        try {
            uuid = UUID.fromString(parts[0]);
        } catch (IllegalArgumentException e) {
            return;
        }
        String destination = parts[1];
        String queueTarget = parts.length == 3 ? parts[2] : null;

        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) return;

        getLogger().info("Transfer received: " + player.getName() + " -> " + destination);
        transferTracker.begin(uuid, destination, queueTarget);
    }

    public void notifyPlayer(Player player, String path, String server) {
        String text = getConfig().getString("messages." + path);
        if (text == null) return;
        String prefix = getConfig().getString("messages.prefix", "");
        String message = ChatColor.translateAlternateColorCodes('&', prefix + text.replace("{server}", server));
        SchedulerUtils.runAtEntity(this, player, () -> player.sendMessage(message));
    }

    @Override
    public void onDisable() {
        scheduler.shutdownNow();
        if (statsServer != null) {
            statsServer.stop();
        }
        if (redisManager != null) {
            redisManager.shutdown();
        }
        getLogger().info("GlacedQueue disabled. Redis connection closed.");
    }

    private void setupRedis() {
        String host = getConfig().getString("redis.host", "127.0.0.1");
        int port = getConfig().getInt("redis.port", 6379);
        String password = getConfig().getString("redis.password", "");
        int timeout = getConfig().getInt("redis.timeout", 2000);

        this.redisManager = new RedisManager(host, port, password, timeout);
    }

    private void setupCommands() {
        QueueCommand queueCommand = new QueueCommand(this, queueService);
        QueueAdminCommand adminCommand = new QueueAdminCommand(this, queueService);

        register("queue", queueCommand, queueCommand);
        register("leavequeue", queueCommand, queueCommand);
        register("queueadmin", adminCommand, adminCommand);
    }

    private void register(String name, org.bukkit.command.CommandExecutor executor,
                          org.bukkit.command.TabCompleter completer) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().warning("Command '" + name + "' is not defined in plugin.yml!");
            return;
        }
        command.setExecutor(executor);
        if (completer != null) {
            command.setTabCompleter(completer);
        }
    }

    private void hookPlaceholderAPI() {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") == null) {
            return;
        }
        try {
            new GlacedQueueExpansion(this).register();
            getLogger().info("[Hook] PlaceholderAPI found: expansion registered.");
        } catch (Throwable t) {
            getLogger().warning(
                    "[Hook] PlaceholderAPI found but the expansion could not be registered: " + t.getMessage());
        }
    }

    private void startPluginTasks() {
        if (this.hub) {
            this.redisManager.subscribe("glacedqueue:transfer", this::handleTransfer);

            long notifyInterval = getConfig().getLong("settings.notify-interval", 20L);
            SchedulerUtils.runAsyncRepeating(this, new QueueNotifyTask(this), 20L, notifyInterval);

            getLogger().info("[Task] Started: Redis Subscriber & QueueNotifyTask (" + notifyInterval + "t)");
        } else {
            long processInterval = getConfig().getLong("settings.process-interval", 40L);
            SchedulerUtils.runAsyncRepeating(this, new QueueProcessTask(this), 40L, processInterval);

            getLogger().info("[Task] Started: QueueProcessTask (" + processInterval + "t)");
        }

        SchedulerUtils.runAsyncRepeating(this, new QueueMaintenanceTask(this), 100L, 100L);

        if (getConfig().getBoolean("http.enabled", false)) {
            this.statsServer = new StatsServer(this);
            this.statsServer.start();
        }

        startHeartbeat();
    }

    private void startHeartbeat() {
        SchedulerUtils.runSyncRepeating(this, () -> {
            int online = CompatUtils.getOnlinePlayerCount();

            queueService.sendHeartbeat(serverId, online, Bukkit.getMaxPlayers());
        }, 20L, 200L);
    }
}
