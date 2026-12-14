package club.glaced.queue.service;

import club.glaced.queue.GlacedQueuePlugin;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public class PriorityManager {

    @Getter
    @RequiredArgsConstructor
    public static final class Level {

        private final String permission;
        private final int weight;
        private final String name;
    }

    @Getter
    @RequiredArgsConstructor
    public static final class Result {

        private final int weight;
        private final String rankName;

        public boolean isPriority() {
            return weight > 0;
        }
    }

    private final List<Level> levels = new ArrayList<>();

    public PriorityManager(GlacedQueuePlugin plugin) {
        reload(plugin);
    }

    public void reload(GlacedQueuePlugin plugin) {
        levels.clear();

        List<Map<?, ?>> entries = plugin.getConfig().getMapList("priority.levels");

        for (Map<?, ?> entry : entries) {
            try {
                Object permission = entry.get("permission");
                Object weight = entry.get("weight");
                Object name = entry.get("name");

                levels.add(new Level(
                        permission != null ? permission.toString() : "glacedqueue.priority",
                        weight instanceof Number ? ((Number) weight).intValue() : 0,
                        name != null ? name.toString() : "Priority"));
            } catch (Exception ignored) {
            }
        }

        levels.sort(Comparator.comparingInt(Level::getWeight).reversed());
    }

    public Result resolve(Player player) {
        for (Level level : levels) {
            if (player.hasPermission(level.getPermission())) {
                return new Result(level.getWeight(), level.getName());
            }
        }

        return new Result(0, "Default");
    }

    public int computeTier(int weight) {
        int tier = 0;

        for (Level level : levels) {
            if (level.getWeight() > weight) {
                tier++;
            }
        }

        return tier;
    }
}
