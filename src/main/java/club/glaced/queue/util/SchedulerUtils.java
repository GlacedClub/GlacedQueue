package club.glaced.queue.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.function.Consumer;

public final class SchedulerUtils {

    private static final boolean FOLIA = detectFolia();

    private static Object asyncScheduler;
    private static Method asyncRunAtFixedRate;

    private static Object globalScheduler;
    private static Method globalRunAtFixedRate;
    private static Method globalRun;

    private SchedulerUtils() {
    }

    public static boolean isFolia() {
        return FOLIA;
    }

    public static void runAsyncRepeating(Plugin plugin, Runnable task, long initialDelayTicks, long periodTicks) {
        if (!FOLIA) {
            Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, task, initialDelayTicks, periodTicks);

            return;
        }

        try {
            Object scheduler = asyncScheduler();

            if (scheduler != null && asyncRunAtFixedRate != null) {
                asyncRunAtFixedRate.invoke(
                        scheduler, plugin, (Consumer<Object>) scheduled -> task.run(),
                        initialDelayTicks, periodTicks);
            }
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    public static void runSync(Plugin plugin, Runnable task) {
        if (!FOLIA) {
            if (Bukkit.isPrimaryThread()) {
                task.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, task);
            }

            return;
        }

        try {
            Object scheduler = globalScheduler();

            if (scheduler != null && globalRun != null) {
                globalRun.invoke(scheduler, plugin, (Consumer<Object>) scheduled -> task.run());
            }
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    public static void runSyncRepeating(Plugin plugin, Runnable task, long initialDelayTicks, long periodTicks) {
        if (!FOLIA) {
            Bukkit.getScheduler().runTaskTimer(plugin, task, initialDelayTicks, periodTicks);

            return;
        }

        try {
            Object scheduler = globalScheduler();

            if (scheduler != null && globalRunAtFixedRate != null) {
                globalRunAtFixedRate.invoke(
                        scheduler, plugin, (Consumer<Object>) scheduled -> task.run(),
                        initialDelayTicks, periodTicks);
            }
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    public static void runAtEntity(Plugin plugin, Entity entity, Runnable task) {
        if (!FOLIA) {
            runSync(plugin, task);

            return;
        }

        try {
            Object entityScheduler = entity.getClass().getMethod("getScheduler").invoke(entity);
            Method run = entityScheduler.getClass().getMethod("run", Plugin.class, Consumer.class, Runnable.class);

            run.invoke(entityScheduler, plugin, (Consumer<Object>) scheduled -> task.run(), (Runnable) () -> {
            });
        } catch (Throwable t) {
            runSync(plugin, task);
        }
    }

    private static boolean detectFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");

            return true;
        } catch (ClassNotFoundException e) {
            try {
                return Bukkit.getServer().getClass().getName().toLowerCase().contains("folia");
            } catch (Throwable t) {
                return false;
            }
        }
    }

    private static Object asyncScheduler() {
        if (asyncScheduler == null) {
            try {
                asyncScheduler = Bukkit.class.getMethod("getAsyncScheduler").invoke(null);
                asyncRunAtFixedRate = asyncScheduler.getClass().getMethod(
                        "runAtFixedRate", Plugin.class, Consumer.class, long.class, long.class);
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }

        return asyncScheduler;
    }

    private static Object globalScheduler() {
        if (globalScheduler == null) {
            try {
                globalScheduler = Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null);
                globalRunAtFixedRate = globalScheduler.getClass().getMethod(
                        "runAtFixedRate", Plugin.class, Consumer.class, long.class, long.class);
                globalRun = globalScheduler.getClass().getMethod("run", Plugin.class, Consumer.class);
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }

        return globalScheduler;
    }
}
