package club.glaced.queue.command;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.service.QueueService;
import club.glaced.queue.util.CompatUtils;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class QueueAdminCommand implements CommandExecutor, TabCompleter {

    private static final String LINE = "§8§m-----------------------------------";
    private static final String BULLET = " §8• ";

    private final GlacedQueuePlugin plugin;
    private final QueueService queueService;

    public QueueAdminCommand(GlacedQueuePlugin plugin, QueueService queueService) {
        this.plugin = plugin;
        this.queueService = queueService;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("glacedqueue.admin")) {
            sender.sendMessage("§cYou do not have permission to use this command.");

            return true;
        }

        if (args.length == 0) {
            onHelp(sender);

            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "pause":
                if (args.length < 2) {
                    onHelp(sender);
                } else {
                    onPause(sender, args[1]);
                }

                return true;

            case "resume":
                if (args.length < 2) {
                    onHelp(sender);
                } else {
                    onResume(sender, args[1]);
                }

                return true;

            case "clear":
                if (args.length < 2) {
                    onHelp(sender);
                } else {
                    onClear(sender, args[1]);
                }

                return true;

            case "list":
                onList(sender);

                return true;

            case "skiptoken":
                if (args.length < 2) {
                    onHelp(sender);

                    return true;
                }

                int amount = 1;

                if (args.length >= 3) {
                    try {
                        amount = Integer.parseInt(args[2]);
                    } catch (NumberFormatException e) {
                        sender.sendMessage("§cThe amount must be a number.");

                        return true;
                    }
                }

                onSkipToken(sender, args[1], amount);

                return true;

            case "reload":
                onReload(sender);

                return true;

            default:
                onHelp(sender);

                return true;
        }
    }

    public void onHelp(CommandSender sender) {
        sender.sendMessage("§8§m-------------§r §b§lGlacedQueue Admin §8§m-------------");
        sender.sendMessage(BULLET + "§b/qa pause <server> §7- Pause a queue");
        sender.sendMessage(BULLET + "§b/qa resume <server> §7- Resume a paused queue");
        sender.sendMessage(BULLET + "§b/qa clear <server> §7- Remove all players from a queue");
        sender.sendMessage(BULLET + "§b/qa list §7- Show queues and their sizes");
        sender.sendMessage(BULLET + "§b/qa skiptoken <player> [n] §7- Give skip tokens to a player");
        sender.sendMessage(BULLET + "§b/qa reload §7- Reload config, priorities and groups");
        sender.sendMessage(LINE);
    }

    public void onPause(CommandSender sender, String target) {
        if (queueService.isPaused(target)) {
            sender.sendMessage("§cThe queue for " + target + " is already paused.");

            return;
        }

        queueService.setPaused(target, true);
        sender.sendMessage("§bQueue for §f" + target + " §7paused.");
        plugin.getLogger().info("Queue " + target + " paused by " + sender.getName());
    }

    public void onResume(CommandSender sender, String target) {
        if (!queueService.isPaused(target)) {
            sender.sendMessage("§cThe queue for " + target + " is not paused.");

            return;
        }

        queueService.setPaused(target, false);
        sender.sendMessage("§bQueue for §f" + target + " §7resumed.");
    }

    public void onClear(CommandSender sender, String target) {
        queueService.clearQueue(target);
        sender.sendMessage("§bQueue for §f" + target + " §7cleared.");
    }

    public void onList(CommandSender sender) {
        Set<String> targets = new HashSet<String>(queueService.getOnlineServers());
        targets.addAll(queueService.getGroups());

        sender.sendMessage("§8§m-------------§r §b§lActive Queues §8§m-------------");

        if (targets.isEmpty()) {
            sender.sendMessage(" §7No active queue/server online.");
        }

        for (String target : targets) {
            String paused = queueService.isPaused(target) ? " §c[PAUSED]" : "";
            long queued = queueService.getQueueCount(target);

            sender.sendMessage(BULLET + "§f" + target + " §7(" + queued + " queued)§8" + paused);
        }

        sender.sendMessage(LINE);
    }

    public void onSkipToken(CommandSender sender, String playerName, int amount) {
        Player target = Bukkit.getPlayerExact(playerName);

        if (target == null) {
            sender.sendMessage("§cPlayer not found or offline.");

            return;
        }

        queueService.addSkipTokens(target.getUniqueId(), amount);
        sender.sendMessage("§bAdded §f" + amount + " §7skip tokens to §f" + target.getName() + "§7.");
    }

    public void onReload(CommandSender sender) {
        plugin.reload();
        sender.sendMessage("§bGlacedQueue §7config, priorities and groups reloaded.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<String>();

        if (args.length == 1) {
            completions.add("pause");
            completions.add("resume");
            completions.add("clear");
            completions.add("list");
            completions.add("skiptoken");
            completions.add("reload");

            return filter(completions, args[0]);
        }

        if (args.length == 2) {
            String sub = args[0].toLowerCase();

            if (sub.equals("pause") || sub.equals("resume") || sub.equals("clear")) {
                return filter(new ArrayList<String>(queueService.getValidTargets()), args[1]);
            }

            if (sub.equals("skiptoken")) {
                List<String> names = new ArrayList<String>();

                for (Player player : CompatUtils.getOnlinePlayers()) {
                    names.add(player.getName());
                }

                return filter(names, args[1]);
            }
        }

        return completions;
    }

    private List<String> filter(List<String> values, String prefix) {
        List<String> matches = new ArrayList<String>();
        String lower = prefix == null ? "" : prefix.toLowerCase();

        for (String value : values) {
            if (value != null && value.toLowerCase().startsWith(lower)) {
                matches.add(value);
            }
        }

        return matches;
    }
}
