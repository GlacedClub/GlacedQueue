package club.glaced.queue.task;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.service.QueueService;
import club.glaced.queue.service.TransferTracker;
import club.glaced.queue.util.ActionBarUtil;
import club.glaced.queue.util.CompatUtils;
import club.glaced.queue.util.SchedulerUtils;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class QueueNotifyTask implements Runnable {

    private final GlacedQueuePlugin plugin;

    public QueueNotifyTask(GlacedQueuePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        FileConfiguration config = plugin.getConfig();
        QueueService service = plugin.getQueueService();
        TransferTracker tracker = plugin.getTransferTracker();

        String prefix = config.getString("actionbar.prefix", "&b&lGlacedQueue &8» ");
        String separator = config.getString("actionbar.separator", " &8| ");
        String format = config.getString("actionbar.server-format", "&b%server%: &f#%pos%");
        String formatWithEta = config.getString("actionbar.server-format-eta",
                "&b%server%: &f#%pos% &8(&7~%eta%s&8)");
        String connectingFormat = config.getString("actionbar.connecting-format",
                "&fConnecting to &b%server% &8(&7try %attempt%/%max%&8)");
        boolean showEta = config.getBoolean("actionbar.show-eta", true);

        for (Player player : CompatUtils.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();

            Set<String> queues = service.getActiveQueues(uuid);
            TransferTracker.Transfer transfer = tracker.get(uuid);

            if ((queues == null || queues.isEmpty()) && transfer == null) {
                continue;
            }

            List<String> parts = new ArrayList<>();

            if (transfer != null && transfer.getTarget() != null) {
                parts.add(connectingFormat
                        .replace("%server%", transfer.getTarget())
                        .replace("%attempt%", String.valueOf(Math.max(1, transfer.getAttempt())))
                        .replace("%max%", String.valueOf(tracker.getMaxAttempts())));
            }

            for (String target : queues == null ? Collections.<String>emptySet() : queues) {
                int position = service.getPosition(uuid, target);

                if (position <= 0) {
                    continue;
                }

                parts.add(formatQueue(service, uuid, target, position, showEta ? formatWithEta : format));
            }

            if (parts.isEmpty()) {
                continue;
            }

            String message = prefix + String.join(separator, parts);

            SchedulerUtils.runAtEntity(plugin, player, () -> ActionBarUtil.send(player, message));
        }
    }

    private String formatQueue(QueueService service, UUID uuid, String target, int position, String format) {
        String text = format
                .replace("%server%", target)
                .replace("%pos%", String.valueOf(position));

        if (!format.contains("%eta%")) {
            return text;
        }

        long eta = service.getEtaSeconds(uuid, target);

        return text.replace("%eta%", eta < 0 ? "?" : String.valueOf(eta));
    }
}
