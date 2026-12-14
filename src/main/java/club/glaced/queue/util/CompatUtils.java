package club.glaced.queue.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

public final class CompatUtils {

    private static Method getOnlinePlayersMethod;

    private CompatUtils() {
    }

    @SuppressWarnings("unchecked")
    public static Collection<? extends Player> getOnlinePlayers() {
        try {
            if (getOnlinePlayersMethod == null) {
                getOnlinePlayersMethod = Bukkit.class.getMethod("getOnlinePlayers");
            }

            Object result = getOnlinePlayersMethod.invoke(null);

            if (result instanceof Collection) {
                return (Collection<? extends Player>) result;
            }

            if (result instanceof Player[]) {
                List<Player> players = new ArrayList<Player>();
                Collections.addAll(players, (Player[]) result);

                return players;
            }
        } catch (Throwable ignored) {
        }

        return Collections.emptyList();
    }

    public static int getOnlinePlayerCount() {
        return getOnlinePlayers().size();
    }
}
