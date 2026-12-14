package club.glaced.queue.hook;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.service.QueueService;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.util.UUID;

/**
 * PlaceholderAPI expansion with the identifier {@code glacedqueue}.
 *
 * <ul>
 *   <li>{@code %glacedqueue_position_<server>%}: position in the queue</li>
 *   <li>{@code %glacedqueue_size_<server>%}: players in the queue</li>
 *   <li>{@code %glacedqueue_eta_<server>%}: estimated wait in seconds</li>
 *   <li>{@code %glacedqueue_etamax_<server>%}: pessimistic wait (90th percentile)</li>
 *   <li>{@code %glacedqueue_inqueue_<server>%}: true or false</li>
 *   <li>{@code %glacedqueue_queues%}: the player's active queues, comma separated</li>
 *   <li>{@code %glacedqueue_servers%}: online servers, comma separated</li>
 * </ul>
 */
public class GlacedQueueExpansion extends PlaceholderExpansion {

    private final GlacedQueuePlugin plugin;

    public GlacedQueueExpansion(GlacedQueuePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "glacedqueue";
    }

    @Override
    public String getAuthor() {
        return "Glaced";
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public boolean canRegister() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (player == null) {
            return "";
        }

        QueueService service = plugin.getQueueService();
        UUID uuid = player.getUniqueId();

        String[] parts = params.split("_", 2);
        String identifier = parts[0].toLowerCase();
        String target = parts.length > 1 ? parts[1] : "";

        switch (identifier) {
            case "position":
                return String.valueOf(service.getPosition(uuid, target));

            case "size":
                return String.valueOf(service.getQueueCount(target));

            case "eta":
                long eta = service.getEtaSeconds(uuid, target);

                return eta < 0 ? "-" : String.valueOf(eta);

            case "etamax":
                long[] range = service.getEtaRangeSeconds(uuid, target);

                return range == null ? "-" : String.valueOf(range[1]);

            case "inqueue":
                return String.valueOf(service.getActiveQueues(uuid).contains(target));

            case "queues":
                return String.join(",", service.getActiveQueues(uuid));

            case "servers":
                return String.join(",", service.getOnlineServers());

            default:
                return null;
        }
    }
}
