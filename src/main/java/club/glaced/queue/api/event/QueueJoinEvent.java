package club.glaced.queue.api.event;

import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Called when a player joins a queue. The event is async only when fired off the main thread; if cancelled, the
 * player is not added to the queue.
 */
public class QueueJoinEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    @Getter
    private final UUID playerId;
    @Getter
    private final String target;
    @Getter
    private final int weight;
    @Getter
    private final String rankName;
    @Getter
    private final boolean priority;
    @Getter
    private final boolean skip;

    private boolean cancelled;

    public QueueJoinEvent(
            UUID playerId, String target, int weight, String rankName, boolean priority, boolean skip) {
        super(!Bukkit.isPrimaryThread());
        this.playerId = playerId;
        this.target = target;
        this.weight = weight;
        this.rankName = rankName;
        this.priority = priority;
        this.skip = skip;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
