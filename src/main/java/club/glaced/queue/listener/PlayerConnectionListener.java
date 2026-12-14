package club.glaced.queue.listener;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.api.event.QueueLeaveEvent;
import club.glaced.queue.service.QueueService;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Set;
import java.util.UUID;

public class PlayerConnectionListener implements Listener {

    private final GlacedQueuePlugin plugin;

    public PlayerConnectionListener(GlacedQueuePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();

        plugin.getQueueService().updatePlayerLocation(uuid, plugin.getServerId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        QueueService service = plugin.getQueueService();

        plugin.getTransferTracker().forget(uuid);

        Set<String> queues = service.getActiveQueues(uuid);

        for (String target : queues) {
            Bukkit.getPluginManager().callEvent(
                    new QueueLeaveEvent(uuid, target, QueueLeaveEvent.Reason.DISCONNECT));
        }

        service.applyGraceOnDisconnect(uuid);
        service.removePlayerLocation(uuid);
    }
}
