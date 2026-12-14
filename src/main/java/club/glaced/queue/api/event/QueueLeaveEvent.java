package club.glaced.queue.api.event;

import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Called when a player is removed from a queue. The event is async; if
 * cancelled, the removal is aborted (not applicable once a transfer happened).
 */
public class QueueLeaveEvent extends Event implements Cancellable {

    public enum Reason {
        PLAYER,
        DISCONNECT,
        TRANSFERRED,
        ADMIN,
        CLEAR
    }

    private static final HandlerList HANDLERS = new HandlerList();

    @Getter
    private final UUID playerId;
    @Getter
    private final String target;
    @Getter
    private final Reason reason;

    private boolean cancelled;

    public QueueLeaveEvent(UUID playerId, String target, Reason reason) {
        super(!Bukkit.isPrimaryThread());
        this.playerId = playerId;
        this.target = target;
        this.reason = reason;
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
