package club.glaced.queue.task;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.api.event.QueueLeaveEvent;
import club.glaced.queue.api.event.QueueProcessEvent;
import club.glaced.queue.service.QueueService;
import org.bukkit.Bukkit;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class QueueProcessTask implements Runnable {

    private final GlacedQueuePlugin plugin;

    public QueueProcessTask(GlacedQueuePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        if (plugin.isHub()) {
            return;
        }

        QueueService service = plugin.getQueueService();
        int limit = plugin.getConfig().getInt("settings.max-process-per-tick", 5);

        Map<String, Integer> pending = new HashMap<>();

        for (String target : service.getProcessTargets(plugin.getServerId())) {
            if (service.isPaused(target)) {
                continue;
            }

            processTarget(service, target, limit, pending);
        }
    }

    private void processTarget(QueueService service, String target, int limit, Map<String, Integer> pending) {
        int processed = 0;

        while (processed < limit) {
            String destination = service.pickBestServer(target, pending);

            if (destination == null) {
                break;
            }

            if (service.getFreeSlots(destination, pending.getOrDefault(destination, 0)) <= 0) {
                break;
            }

            UUID uuid = service.reserveNext(target);

            if (uuid == null) {
                break;
            }

            if (service.getPlayerLocation(uuid) == null) {
                continue;
            }

            QueueProcessEvent event = new QueueProcessEvent(uuid, target, destination);
            Bukkit.getPluginManager().callEvent(event);

            if (event.isCancelled()) {
                service.requeue(uuid, target);

                continue;
            }

            service.transfer(uuid, destination, target);
            service.recordTransfer(target);

            Bukkit.getPluginManager().callEvent(
                    new QueueLeaveEvent(uuid, target, QueueLeaveEvent.Reason.TRANSFERRED));

            pending.merge(destination, 1, Integer::sum);
            processed++;

            plugin.getLogger().info("[Queue] " + uuid + " -> " + destination + " (target: " + target + ")");
        }
    }
}
