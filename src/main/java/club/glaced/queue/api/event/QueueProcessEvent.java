package club.glaced.queue.api.event;

import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Called when a player is pulled from the queue to be transferred to a server.
 * The event is async; if cancelled, the player is re-queued.
 */
public class QueueProcessEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    @Getter
    private final UUID playerId;
    @Getter
    private final String target;
    @Getter
    private final String destination;

    private boolean cancelled;

    public QueueProcessEvent(UUID playerId, String target, String destination) {
        super(!Bukkit.isPrimaryThread());
        this.playerId = playerId;
        this.target = target;
        this.destination = destination;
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
