package club.glaced.queue.service;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.util.SchedulerUtils;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public class TransferTracker {

    public static final class Transfer {
        private final String destination;
        private final String target;
        private volatile int attempt;

        private Transfer(String destination, String target) {
            this.destination = destination;
            this.target = target;
        }

        public String getDestination() {
            return destination;
        }

        public String getTarget() {
            return target;
        }

        public int getAttempt() {
            return attempt;
        }
    }

    private final GlacedQueuePlugin plugin;
    private final ScheduledExecutorService scheduler;
    private final Map<UUID, Transfer> pending = new ConcurrentHashMap<>();
    private final Set<String> notified = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    public TransferTracker(GlacedQueuePlugin plugin, ScheduledExecutorService scheduler) {
        this.plugin = plugin;
        this.scheduler = scheduler;
    }

    public void begin(UUID uuid, String destination, String target) {
        Transfer existing = pending.get(uuid);
        if (existing != null) {
            if (target != null && !target.equals(existing.target)) {
                plugin.getQueueService().requeueFront(uuid, target);
            }
            return;
        }

        Transfer transfer = new Transfer(destination, target);
        pending.put(uuid, transfer);
        attempt(uuid, transfer);
    }

    private void attempt(UUID uuid, Transfer transfer) {
        try {
            if (pending.get(uuid) != transfer) return;

            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                pending.remove(uuid, transfer);
                return;
            }

            if (transfer.attempt >= getMaxAttempts()) {
                giveUpRound(uuid, player, transfer);
                return;
            }

            transfer.attempt++;
            sendConnect(player, transfer.destination);
            scheduler.schedule(() -> attempt(uuid, transfer), getRetryIntervalSeconds(), TimeUnit.SECONDS);
        } catch (RejectedExecutionException ignored) {
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "[Transfer] Retry failed for " + uuid, t);
            pending.remove(uuid, transfer);
        }
    }

    private void giveUpRound(UUID uuid, Player player, Transfer transfer) {
        pending.remove(uuid, transfer);
        if (transfer.target == null) return;

        plugin.getQueueService().requeueFront(uuid, transfer.target);
        if (notified.add(uuid + "|" + transfer.target)) {
            plugin.notifyPlayer(player, "destination-not-ready", transfer.target);
        }
    }

    private void sendConnect(Player player, String destination) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("Connect");
        out.writeUTF(destination);
        byte[] data = out.toByteArray();

        SchedulerUtils.runAtEntity(plugin, player, () -> player.sendPluginMessage(plugin, "BungeeCord", data));
    }

    public Transfer get(UUID uuid) {
        return pending.get(uuid);
    }

    public boolean isPending(UUID uuid, String target) {
        Transfer transfer = pending.get(uuid);
        return transfer != null && target != null && target.equals(transfer.target);
    }

    public Set<String> getPendingTargets(UUID uuid) {
        Transfer transfer = pending.get(uuid);
        if (transfer == null || transfer.target == null) return Collections.emptySet();
        return Collections.singleton(transfer.target);
    }

    public void cancel(UUID uuid, String target) {
        Transfer transfer = pending.get(uuid);
        if (transfer != null && (target == null || target.equals(transfer.target))) {
            pending.remove(uuid, transfer);
        }
    }

    public void forget(UUID uuid) {
        pending.remove(uuid);
        final String prefix = uuid + "|";
        notified.removeIf(key -> key.startsWith(prefix));
    }

    public int getMaxAttempts() {
        return Math.max(1, plugin.getConfig().getInt("transfer.max-attempts", 6));
    }

    public long getRetryIntervalSeconds() {
        return Math.max(1L, plugin.getConfig().getLong("transfer.retry-interval-seconds", 4L));
    }
}
