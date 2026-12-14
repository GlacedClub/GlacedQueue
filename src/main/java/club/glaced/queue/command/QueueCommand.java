package club.glaced.queue.command;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.api.event.QueueJoinEvent;
import club.glaced.queue.api.event.QueueLeaveEvent;
import club.glaced.queue.service.PriorityManager;
import club.glaced.queue.service.QueueService;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class QueueCommand implements CommandExecutor, TabCompleter {

    private final GlacedQueuePlugin plugin;
    private final QueueService queueService;

    public QueueCommand(GlacedQueuePlugin plugin, QueueService queueService) {
        this.plugin = plugin;
        this.queueService = queueService;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "This command can only be used by players.");

            return true;
        }

        Player player = (Player) sender;

        if (command.getName().equalsIgnoreCase("leavequeue")) {
            onLeave(player, args.length >= 1 ? args[0] : null);

            return true;
        }

        if (args.length == 0) {
            sendConfigMessage(player, "usage");

            return true;
        }

        String sub = args[0].toLowerCase();

        if (sub.equals("list") || sub.equals("code")) {
            onList(player);

            return true;
        }

        if (sub.equals("eta")) {
            if (args.length < 2) {
                sendConfigMessage(player, "usage");

                return true;
            }

            onEta(player, args[1]);

            return true;
        }

        if (sub.equals("leave") || sub.equals("abbandona")) {
            if (args.length < 2) {
                sendConfigMessage(player, "usage");

                return true;
            }

            onLeave(player, args[1]);

            return true;
        }

        onJoin(player, args[0]);

        return true;
    }

    public void onJoin(Player player, String target) {
        UUID uuid = player.getUniqueId();

        if (!queueService.isValidTarget(target)) {
            sendConfigMessage(player, "no-queue", "{queue}", target);

            return;
        }

        if (!queueService.isGroup(target) && target.equalsIgnoreCase(plugin.getServerId())) {
            sendConfigMessage(player, "already-connected");

            return;
        }

        Set<String> activeQueues = queueService.getActiveQueues(uuid);

        if (activeQueues.contains(target) || plugin.getTransferTracker().isPending(uuid, target)) {
            sendConfigMessage(player, "already-in-queue", "{server}", target);

            return;
        }

        String vipPermission = plugin.getConfig().getString("limits.vip-permission", "glacedqueue.vip");
        boolean vip = player.hasPermission(vipPermission);
        int limit = plugin.getConfig().getInt(vip ? "limits.vip" : "limits.default", vip ? 5 : 2);

        if (activeQueues.size() >= limit) {
            sendConfigMessage(player, "limit-reached", "{limit}", String.valueOf(limit));

            return;
        }

        boolean skip = resolveSkip(player, uuid);
        PriorityManager.Result priority = plugin.getPriorityManager().resolve(player);

        QueueJoinEvent event = new QueueJoinEvent(
                uuid, target, priority.getWeight(), priority.getRankName(), priority.isPriority(), skip);
        Bukkit.getPluginManager().callEvent(event);

        if (event.isCancelled()) {
            return;
        }

        queueService.updatePlayerLocation(uuid, plugin.getServerId());
        boolean graceRestored = queueService.addToQueue(uuid, target, priority.getWeight(), skip);

        playUniversalSound(player, "ENTITY_EXPERIENCE_ORB_PICKUP", "ORB_PICKUP");

        if (graceRestored) {
            sendConfigMessage(player, "grace-restored");
        } else if (skip) {
            sendConfigMessage(player, "skip-used");
        } else if (priority.isPriority()) {
            sendConfigMessage(player, "priority-detected", "{rank}", priority.getRankName());
        }

        if (queueService.isPaused(target)) {
            sendConfigMessage(player, "added-to-queue-paused", "{server}", target);
        } else {
            sendConfigMessage(player, "added-to-queue", "{server}", target);
        }
    }

    public void onLeave(Player player, String target) {
        UUID uuid = player.getUniqueId();

        Set<String> queues = new HashSet<String>(queueService.getActiveQueues(uuid));
        queues.addAll(plugin.getTransferTracker().getPendingTargets(uuid));

        if (queues.isEmpty()) {
            sendConfigMessage(player, "no-active-queues");

            return;
        }

        if (target == null) {
            for (String queue : queues) {
                fireLeave(uuid, queue);
                queueService.removeFromQueue(uuid, queue);
            }

            plugin.getTransferTracker().cancel(uuid, null);
            sendConfigMessage(player, "left-all-queues");
            playUniversalSound(player, "BLOCK_NOTE_BLOCK_BASS", "NOTE_BASS");

            return;
        }

        if (!queues.contains(target)) {
            sendConfigMessage(player, "not-in-queue", "{server}", target);

            return;
        }

        fireLeave(uuid, target);
        queueService.removeFromQueue(uuid, target);
        plugin.getTransferTracker().cancel(uuid, target);

        sendConfigMessage(player, "left-queue", "{server}", target);
        playUniversalSound(player, "BLOCK_NOTE_BLOCK_BASS", "NOTE_BASS");
    }

    public void onList(Player player) {
        UUID uuid = player.getUniqueId();
        Set<String> queues = queueService.getActiveQueues(uuid);
        Set<String> connecting = plugin.getTransferTracker().getPendingTargets(uuid);

        if (queues.isEmpty() && connecting.isEmpty()) {
            sendConfigMessage(player, "no-active-queues");

            return;
        }

        sendConfigMessage(player, "list-header");

        String line = plugin.getConfig().getString("messages.list-line",
                " &8• &b{server} &8» &7position &f#{pos} &8| &7wait &f~{eta}s");
        String connectingLine = plugin.getConfig().getString("messages.list-line-connecting",
                " &8• &b{server} &8» &fconnecting...");

        for (String target : queues) {
            int position = queueService.getPosition(uuid, target);
            long eta = queueService.getEtaSeconds(uuid, target);

            String message = line
                    .replace("{server}", target)
                    .replace("{pos}", String.valueOf(position))
                    .replace("{eta}", eta < 0 ? "?" : String.valueOf(eta));

            player.sendMessage(ChatColor.translateAlternateColorCodes('&', message));
        }

        for (String target : connecting) {
            String message = connectingLine.replace("{server}", target);

            player.sendMessage(ChatColor.translateAlternateColorCodes('&', message));
        }
    }

    public void onEta(Player player, String target) {
        long eta = queueService.getEtaSeconds(player.getUniqueId(), target);

        if (eta < 0) {
            sendConfigMessage(player, "not-in-queue", "{server}", target);

            return;
        }

        sendConfigMessage(player, "eta-info", "{server}", target, "{eta}", String.valueOf(eta));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<String>();

        if (command.getName().equalsIgnoreCase("leavequeue")) {
            if (args.length == 1 && sender instanceof Player) {
                UUID uuid = ((Player) sender).getUniqueId();

                addMatching(completions, queueService.getActiveQueues(uuid), args[0]);
            }

            return completions;
        }

        if (args.length == 1) {
            completions.add("list");
            completions.add("eta");
            completions.add("leave");
            addMatching(completions, queueService.getValidTargets(), args[0]);
        } else if (args.length == 2) {
            String sub = args[0].toLowerCase();

            if (sub.equals("eta") || sub.equals("leave") || sub.equals("abbandona")) {
                addMatching(completions, queueService.getValidTargets(), args[1]);
            }
        }

        return completions;
    }

    private void addMatching(List<String> out, Set<String> values, String prefix) {
        if (values == null) {
            return;
        }

        String lower = prefix == null ? "" : prefix.toLowerCase();

        for (String value : values) {
            if (value != null && value.toLowerCase().startsWith(lower)) {
                out.add(value);
            }
        }
    }

    private void fireLeave(UUID uuid, String target) {
        Bukkit.getPluginManager().callEvent(new QueueLeaveEvent(uuid, target, QueueLeaveEvent.Reason.PLAYER));
    }

    private boolean resolveSkip(Player player, UUID uuid) {
        String permission = plugin.getConfig().getString("skip.permission", "glacedqueue.skip");

        if (player.hasPermission(permission)) {
            return true;
        }

        boolean useTokens = plugin.getConfig().getBoolean("skip.use-tokens", true);

        return useTokens && queueService.consumeSkipToken(uuid);
    }

    private void playUniversalSound(Player player, String modernName, String legacyName) {
        try {
            player.playSound(player.getLocation(), Sound.valueOf(modernName), 1f, 1f);
        } catch (IllegalArgumentException e) {
            try {
                player.playSound(player.getLocation(), Sound.valueOf(legacyName), 1f, 1f);
            } catch (Exception ignored) {
            }
        }
    }

    private void sendConfigMessage(Player player, String path, String... replacements) {
        String message = plugin.getConfig().getString("messages." + path);

        if (message == null) {
            player.sendMessage(ChatColor.RED + "Error: message '" + path + "' not found in config.");

            return;
        }

        for (int i = 0; i < replacements.length - 1; i += 2) {
            message = message.replace(replacements[i], replacements[i + 1]);
        }

        String prefix = plugin.getConfig().getString("messages.prefix", "");

        player.sendMessage(ChatColor.translateAlternateColorCodes('&', prefix + message));
    }
}
