package club.glaced.queue.service;

import club.glaced.queue.GlacedQueuePlugin;
import club.glaced.queue.manager.RedisManager;
import club.glaced.queue.util.CompatUtils;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.params.SetParams;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class QueueService {

    private static final String PREFIX = "glacedqueue:queue:";
    private static final String META = "glacedqueue:queue:meta:";
    private static final String PAUSED_PREFIX = PREFIX + "paused:";
    private static final String PLAYER_QUEUES = "glacedqueue:player_queues:";
    private static final String PLAYER_LOC = "glacedqueue:player_loc:";
    private static final String SERVER_KEY = "glacedqueue:server:";
    private static final String ACTIVE_SERVERS = "glacedqueue:active_servers";
    private static final String GRACE_PREFIX = "glacedqueue:grace:";
    private static final String RATE_PREFIX = "glacedqueue:transfers:";
    private static final String SKIP_PREFIX = "glacedqueue:skip:";
    private static final String AUTOSCALE_SINCE = "glacedqueue:autoscale:since:";
    private static final String AUTOSCALE_LOCK = "glacedqueue:autoscale:lock:";
    private static final String AGING_LOCK = "glacedqueue:aging:lock";
    private static final String TRANSFER_CHANNEL = "glacedqueue:transfer";

    private static final String RESERVE_SCRIPT =
            "local r = redis.call('ZRANGE', KEYS[1], 0, 0) " +
            "if (#r == 0) then return nil end " +
            "local m = r[1] " +
            "redis.call('ZREM', KEYS[1], m) " +
            "return m";

    private static final String AGING_SCRIPT =
            "local members = redis.call('ZRANGE', KEYS[1], 0, -1, 'WITHSCORES') " +
            "local now, after, floor, size = " +
            "tonumber(ARGV[1]), tonumber(ARGV[2]), tonumber(ARGV[3]), tonumber(ARGV[4]) " +
            "local promoted = 0 " +
            "for i = 1, #members, 2 do " +
            "  local score = tonumber(members[i + 1]) " +
            "  local tier = math.floor(score / size) " +
            "  if tier > floor and now - (score - tier * size) > after then " +
            "    redis.call('ZADD', KEYS[1], score - size, members[i]) " +
            "    promoted = promoted + 1 " +
            "  end " +
            "end " +
            "return promoted";

    private static final double TIER_SIZE = 1.0e13;
    private static final int SKIP_TIER = -1;
    private static final int RECOVERY_TIER = -2;

    private final GlacedQueuePlugin plugin;
    private final RedisManager redis;
    private final PriorityManager priorityManager;
    private final Map<String, List<String>> groups = new ConcurrentHashMap<>();

    public QueueService(GlacedQueuePlugin plugin, RedisManager redis, PriorityManager priorityManager) {
        this.plugin = plugin;
        this.redis = redis;
        this.priorityManager = priorityManager;

        reload();
    }

    public void reload() {
        groups.clear();

        ConfigurationSection section = plugin.getConfig().getConfigurationSection("groups");

        if (section == null) {
            return;
        }

        for (String key : section.getKeys(false)) {
            List<String> members = plugin.getConfig().getStringList("groups." + key);

            if (members != null && !members.isEmpty()) {
                groups.put(key, new ArrayList<>(members));
            }
        }
    }

    public void sendHeartbeat(String serverId, int online, int max) {
        redis.run(jedis -> {
            String key = SERVER_KEY + serverId;

            jedis.hset(key, "online", String.valueOf(online));
            jedis.hset(key, "max", String.valueOf(max));
            jedis.hset(key, "updated", String.valueOf(System.currentTimeMillis()));
            jedis.expire(key, 60);
            jedis.sadd(ACTIVE_SERVERS, serverId);
        });
    }

    public boolean isServerOnline(String serverId) {
        return redis.supply(jedis -> jedis.exists(SERVER_KEY + serverId));
    }

    public int[] getCapacity(String serverId) {
        return redis.supply(jedis -> {
            if (!jedis.exists(SERVER_KEY + serverId)) {
                return null;
            }

            try {
                int online = Integer.parseInt(jedis.hget(SERVER_KEY + serverId, "online"));
                int max = Integer.parseInt(jedis.hget(SERVER_KEY + serverId, "max"));

                return new int[]{online, max};
            } catch (Exception e) {
                return null;
            }
        });
    }

    public Set<String> getOnlineServers() {
        return redis.supply(jedis -> {
            Set<String> online = new HashSet<>();
            Set<String> members = jedis.smembers(ACTIVE_SERVERS);

            if (members == null) {
                return online;
            }

            for (String server : members) {
                if (jedis.exists(SERVER_KEY + server)) {
                    online.add(server);
                } else {
                    jedis.srem(ACTIVE_SERVERS, server);
                }
            }

            return online;
        });
    }

    public boolean isGroup(String name) {
        return groups.containsKey(name);
    }

    public Set<String> getGroups() {
        return new HashSet<>(groups.keySet());
    }

    public List<String> getGroupMembers(String target) {
        List<String> members = groups.get(target);

        return members != null ? members : Collections.singletonList(target);
    }

    public boolean isValidTarget(String name) {
        return isGroup(name) || isServerOnline(name);
    }

    public Set<String> getValidTargets() {
        Set<String> targets = new HashSet<>(getOnlineServers());

        targets.addAll(groups.keySet());
        targets.add(plugin.getServerId());

        return targets;
    }

    public List<String> getProcessTargets(String serverId) {
        List<String> targets = new ArrayList<>();
        targets.add(serverId);

        for (Map.Entry<String, List<String>> entry : groups.entrySet()) {
            if (entry.getValue().contains(serverId)) {
                targets.add(entry.getKey());
            }
        }

        return targets;
    }

    public String getPlayerLocation(UUID uuid) {
        return redis.supply(jedis -> jedis.get(PLAYER_LOC + uuid));
    }

    public void updatePlayerLocation(UUID uuid, String currentServerId) {
        redis.run(jedis -> jedis.setex(PLAYER_LOC + uuid, 3600, currentServerId));
    }

    public void removePlayerLocation(UUID uuid) {
        redis.run(jedis -> jedis.del(PLAYER_LOC + uuid));
    }

    public boolean addToQueue(UUID uuid, String target, int weight, boolean skip) {
        return redis.supply(jedis -> {
            jedis.sadd(PLAYER_QUEUES + uuid, target);

            int tier = skip ? SKIP_TIER : priorityManager.computeTier(weight);
            double score = computeScore(tier);
            boolean graceRestored = false;

            String graceKey = GRACE_PREFIX + target + ":" + uuid;
            String grace = jedis.get(graceKey);

            if (grace != null) {
                try {
                    double previous = Double.parseDouble(grace);

                    if (previous < score) {
                        score = previous;
                        graceRestored = true;
                    }
                } catch (NumberFormatException ignored) {
                }

                jedis.del(graceKey);
            }

            jedis.zadd(PREFIX + target, score, uuid.toString());
            jedis.hset(META + target, uuid.toString(), String.valueOf(weight));

            return graceRestored;
        });
    }

    public void requeue(UUID uuid, String target) {
        redis.run(jedis -> {
            int weight = 0;
            String stored = jedis.hget(META + target, uuid.toString());

            try {
                if (stored != null) {
                    weight = Integer.parseInt(stored);
                }
            } catch (NumberFormatException ignored) {
            }

            jedis.sadd(PLAYER_QUEUES + uuid, target);
            jedis.zadd(PREFIX + target, computeScore(priorityManager.computeTier(weight)), uuid.toString());
        });
    }

    public void requeueFront(UUID uuid, String target) {
        redis.run(jedis -> {
            jedis.sadd(PLAYER_QUEUES + uuid, target);
            jedis.zadd(PREFIX + target, computeScore(RECOVERY_TIER), uuid.toString());
        });
    }

    public void removeFromQueue(UUID uuid, String target) {
        redis.run(jedis -> {
            jedis.srem(PLAYER_QUEUES + uuid, target);
            jedis.zrem(PREFIX + target, uuid.toString());
            jedis.hdel(META + target, uuid.toString());
        });
    }

    public void clearQueue(String target) {
        redis.run(jedis -> {
            List<String> players = jedis.zrange(PREFIX + target, 0, -1);

            if (players != null) {
                for (String player : players) {
                    jedis.srem(PLAYER_QUEUES + player, target);
                }
            }

            jedis.del(PREFIX + target);
            jedis.del(META + target);
        });
    }

    public void clearAllQueues(UUID uuid) {
        redis.run(jedis -> {
            String key = PLAYER_QUEUES + uuid;
            Set<String> queues = jedis.smembers(key);

            if (queues == null || queues.isEmpty()) {
                return;
            }

            for (String target : queues) {
                jedis.zrem(PREFIX + target, uuid.toString());
                jedis.hdel(META + target, uuid.toString());
            }

            jedis.del(key);
        });
    }

    public long getQueueCount(String target) {
        return redis.supply(jedis -> jedis.zcard(PREFIX + target));
    }

    public Set<String> getActiveQueues(UUID uuid) {
        return redis.supply(jedis -> {
            Set<String> members = jedis.smembers(PLAYER_QUEUES + uuid);

            return members != null ? members : Collections.<String>emptySet();
        });
    }

    public int getPosition(UUID uuid, String target) {
        return redis.supply(jedis -> {
            Long rank = jedis.zrank(PREFIX + target, uuid.toString());

            return rank == null ? -1 : rank.intValue() + 1;
        });
    }

    public void setPaused(String target, boolean paused) {
        redis.run(jedis -> {
            if (paused) {
                jedis.set(PAUSED_PREFIX + target, "true");
            } else {
                jedis.del(PAUSED_PREFIX + target);
            }
        });
    }

    public boolean isPaused(String target) {
        return redis.supply(jedis -> jedis.exists(PAUSED_PREFIX + target));
    }

    public UUID reserveNext(String target) {
        return redis.supply(jedis -> {
            Object result = jedis.eval(
                    RESERVE_SCRIPT,
                    Collections.singletonList(PREFIX + target),
                    Collections.<String>emptyList());

            if (result == null) {
                return null;
            }

            String member = result.toString();

            jedis.srem(PLAYER_QUEUES + member, target);
            jedis.hdel(META + target, member);

            try {
                return UUID.fromString(member);
            } catch (IllegalArgumentException e) {
                return null;
            }
        });
    }

    public UUID peekNext(String target) {
        return redis.supply(jedis -> {
            List<String> range = jedis.zrange(PREFIX + target, 0, 0);

            if (range == null || range.isEmpty()) {
                return null;
            }

            try {
                return UUID.fromString(range.get(0));
            } catch (IllegalArgumentException e) {
                return null;
            }
        });
    }

    public int getFreeSlots(String serverId, int pending) {
        if (serverId.equals(plugin.getServerId())) {
            return Bukkit.getMaxPlayers() - CompatUtils.getOnlinePlayerCount() - pending;
        }

        int[] capacity = getCapacity(serverId);

        if (capacity == null) {
            return -1;
        }

        return capacity[1] - capacity[0] - pending;
    }

    public String pickBestServer(String target, Map<String, Integer> pending) {
        String best = null;
        int bestFree = Integer.MIN_VALUE;

        for (String server : getGroupMembers(target)) {
            if (!isServerOnline(server)) {
                continue;
            }

            int free = getFreeSlots(server, pending.getOrDefault(server, 0));
            boolean better = free > bestFree || (free == bestFree && server.equals(plugin.getServerId()));

            if (better) {
                bestFree = free;
                best = server;
            }
        }

        return best;
    }

    public void transfer(UUID uuid, String destination, String target) {
        redis.publish(TRANSFER_CHANNEL, uuid + ":" + destination + ":" + target);
    }

    public void recordTransfer(String target) {
        int sampleSize = plugin.getConfig().getInt("settings.eta-sample-size", 50);

        redis.run(jedis -> {
            String key = RATE_PREFIX + target;

            jedis.lpush(key, String.valueOf(System.currentTimeMillis()));
            jedis.ltrim(key, 0, sampleSize - 1);
            jedis.expire(key, 600);
        });
    }

    public double getSecondsPerPlayer(String target) {
        return transferStats(target)[0];
    }

    public long[] getEtaRangeSeconds(UUID uuid, String target) {
        int position = getPosition(uuid, target);

        if (position <= 0) {
            return null;
        }

        double[] stats = transferStats(target);
        long typical = Math.max(1, Math.round(position * stats[0]));
        long pessimistic = Math.max(typical, Math.round(position * stats[1]));

        return new long[]{typical, pessimistic};
    }

    public long getEtaSeconds(UUID uuid, String target) {
        long[] range = getEtaRangeSeconds(uuid, target);

        return range == null ? -1 : range[0];
    }

    private double[] transferStats(String target) {
        double fallback = plugin.getConfig().getDouble("settings.eta-default-seconds-per-player", 10);
        double[] defaults = {fallback, fallback};

        return redis.supply(jedis -> {
            List<String> samples = jedis.lrange(RATE_PREFIX + target, 0, -1);

            if (samples == null || samples.size() < 2) {
                return defaults;
            }

            try {
                List<Double> intervals = new ArrayList<>();

                for (int i = 0; i < samples.size() - 1; i++) {
                    long newer = Long.parseLong(samples.get(i));
                    long older = Long.parseLong(samples.get(i + 1));

                    intervals.add(Math.max(0.5, (newer - older) / 1000.0));
                }

                double sum = 0;

                for (double interval : intervals) {
                    sum += interval;
                }

                Collections.sort(intervals);

                int index = Math.max(0, (int) Math.ceil(intervals.size() * 0.9) - 1);

                return new double[]{sum / intervals.size(), intervals.get(index)};
            } catch (NumberFormatException e) {
                return defaults;
            }
        });
    }

    public void ageQueues(long afterMillis, int floorTier, long intervalMillis) {
        redis.run(jedis -> {
            if (!acquireLock(jedis, AGING_LOCK, intervalMillis)) {
                return;
            }

            for (String target : getValidTargets()) {
                jedis.eval(
                        AGING_SCRIPT,
                        Collections.singletonList(PREFIX + target),
                        Arrays.asList(
                                String.valueOf(System.currentTimeMillis()),
                                String.valueOf(afterMillis),
                                String.valueOf(floorTier),
                                String.valueOf((long) TIER_SIZE)));
            }
        });
    }

    public boolean shouldScale(String target, int threshold, long sustainedMillis, long cooldownMillis) {
        return redis.supply(jedis -> {
            if (jedis.zcard(PREFIX + target) < threshold) {
                jedis.del(AUTOSCALE_SINCE + target);

                return false;
            }

            long now = System.currentTimeMillis();

            jedis.set(AUTOSCALE_SINCE + target, String.valueOf(now), new SetParams().nx().px(sustainedMillis * 10));

            String since = jedis.get(AUTOSCALE_SINCE + target);

            if (since == null || now - Long.parseLong(since) < sustainedMillis) {
                return false;
            }

            if (!acquireLock(jedis, AUTOSCALE_LOCK + target, cooldownMillis)) {
                return false;
            }

            jedis.del(AUTOSCALE_SINCE + target);

            return true;
        });
    }

    private boolean acquireLock(Jedis jedis, String key, long ttlMillis) {
        return "OK".equals(jedis.set(key, "1", new SetParams().nx().px(ttlMillis)));
    }

    public void applyGraceOnDisconnect(UUID uuid) {
        redis.run(jedis -> {
            Set<String> queues = jedis.smembers(PLAYER_QUEUES + uuid);

            if (queues == null || queues.isEmpty()) {
                return;
            }

            long graceSeconds = plugin.getConfig().getLong("settings.rejoin-grace-seconds", 120);

            for (String target : queues) {
                if (graceSeconds > 0) {
                    Double score = jedis.zscore(PREFIX + target, uuid.toString());

                    if (score != null) {
                        jedis.setex(GRACE_PREFIX + target + ":" + uuid, graceSeconds, String.valueOf(score));
                    }
                }

                jedis.zrem(PREFIX + target, uuid.toString());
                jedis.hdel(META + target, uuid.toString());
            }

            jedis.del(PLAYER_QUEUES + uuid);
        });
    }

    public int getSkipTokens(UUID uuid) {
        return redis.supply(jedis -> parseTokens(jedis.get(SKIP_PREFIX + uuid)));
    }

    public void addSkipTokens(UUID uuid, int amount) {
        redis.run(jedis -> jedis.incrBy(SKIP_PREFIX + uuid, amount));
    }

    public boolean consumeSkipToken(UUID uuid) {
        return redis.supply(jedis -> {
            if (parseTokens(jedis.get(SKIP_PREFIX + uuid)) <= 0) {
                return false;
            }

            jedis.decr(SKIP_PREFIX + uuid);

            return true;
        });
    }

    private int parseTokens(String value) {
        try {
            return value != null ? Integer.parseInt(value) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private double computeScore(int tier) {
        return (double) tier * TIER_SIZE + (double) System.currentTimeMillis();
    }
}
