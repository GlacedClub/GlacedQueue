package club.glaced.queue.api;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.service.QueueService;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;

/**
 * Public API of GlacedQueue, meant to be used by other plugins and addons.
 * All methods operate on the shared Redis backend, so they are safe to call
 * from async contexts too.
 *
 * <pre>{@code
 * int pos = QueueAPI.getPosition(player.getUniqueId(), "BEDWARS");
 * long eta = QueueAPI.getEtaSeconds(player.getUniqueId(), "BEDWARS");
 * }</pre>
 */
public final class QueueAPI {

    private QueueAPI() {
    }

    private static QueueService service() {
        return GlacedQueuePlugin.getInstance().getQueueService();
    }

    /** Position in the queue (1 = first). -1 if not queued. */
    public static int getPosition(UUID playerId, String target) {
        return service().getPosition(playerId, target);
    }

    /** Number of players currently queued for a target. */
    public static long getQueueSize(String target) {
        return service().getQueueCount(target);
    }

    /** Estimated wait in seconds. -1 if the player is not queued. */
    public static long getEtaSeconds(UUID playerId, String target) {
        return service().getEtaSeconds(playerId, target);
    }

    /** Estimated wait as {typical, pessimistic} seconds, or null if not queued. */
    public static long[] getEtaRangeSeconds(UUID playerId, String target) {
        return service().getEtaRangeSeconds(playerId, target);
    }

    /** Every server currently online on the network. */
    public static Set<String> getOnlineServers() {
        return service().getOnlineServers();
    }

    /** Whether a player is queued for a given target. */
    public static boolean isInQueue(UUID playerId, String target) {
        return service().getActiveQueues(playerId).contains(target);
    }

    /** Every active queue of a player. */
    public static Set<String> getActiveQueues(UUID playerId) {
        return service().getActiveQueues(playerId);
    }

    /** Adds a player to a queue, applying their priority automatically. */
    public static void addToQueue(Player player, String target) {
        GlacedQueuePlugin plugin = GlacedQueuePlugin.getInstance();
        boolean skip = player.hasPermission(plugin.getConfig().getString("skip.permission", "glacedqueue.skip"));
        service().addToQueue(player.getUniqueId(), target,
                plugin.getPriorityManager().resolve(player).getWeight(), skip);
    }

    /** Removes a player from a queue. */
    public static void removeFromQueue(UUID playerId, String target) {
        service().removeFromQueue(playerId, target);
    }

    /** Removes a player from every queue. */
    public static void clearAllQueues(UUID playerId) {
        service().clearAllQueues(playerId);
    }
}
