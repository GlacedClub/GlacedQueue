package club.glaced.queue.api.event;

import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Called (async) when a queue stayed above the configured autoscale threshold
 * long enough that more capacity should be provisioned. Listen to this event
 * to start a new server instance with your own tooling.
 */
@Getter
public class QueueScaleEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String target;
    private final long queueSize;

    public QueueScaleEvent(String target, long queueSize) {
        super(!Bukkit.isPrimaryThread());
        this.target = target;
        this.queueSize = queueSize;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
