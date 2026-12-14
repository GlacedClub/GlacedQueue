package club.glaced.queue.manager;

import lombok.Getter;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;
import redis.clients.jedis.JedisPubSub;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

public class RedisManager {

    @Getter
    private final JedisPool pool;

    private volatile boolean closed = false;

    public RedisManager(String host, int port, String password, int timeout) {
        JedisPoolConfig config = new JedisPoolConfig();
        config.setMaxTotal(64);
        config.setMaxIdle(16);
        config.setMinIdle(1);
        config.setTestOnBorrow(true);

        boolean noPassword = password == null || password.isEmpty() || password.equalsIgnoreCase("none");

        this.pool = noPassword
                ? new JedisPool(config, host, port, timeout)
                : new JedisPool(config, host, port, timeout, password);
    }

    public void run(Consumer<Jedis> action) {
        try (Jedis jedis = pool.getResource()) {
            action.accept(jedis);
        }
    }

    public <T> T supply(Function<Jedis, T> action) {
        try (Jedis jedis = pool.getResource()) {
            return action.apply(jedis);
        }
    }

    public void publish(String channel, String message) {
        run(jedis -> jedis.publish(channel, message));
    }

    public void subscribe(String channel, BiConsumer<String, String> handler) {
        Thread thread = new Thread(() -> listen(channel, handler), "GlacedQueue-RedisSubscriber");

        thread.setDaemon(true);
        thread.start();
    }

    public void shutdown() {
        closed = true;

        if (pool != null && !pool.isClosed()) {
            pool.close();
        }
    }

    private void listen(String channel, BiConsumer<String, String> handler) {
        while (!closed) {
            try (Jedis jedis = pool.getResource()) {
                jedis.subscribe(new JedisPubSub() {
                    @Override
                    public void onMessage(String receivedChannel, String message) {
                        try {
                            handler.accept(receivedChannel, message);
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }
                }, channel);
            } catch (Exception e) {
                if (closed) {
                    return;
                }

                System.err.println("[GlacedQueue] Redis Pub/Sub connection lost, reconnecting...");
            }

            if (closed) {
                return;
            }

            try {
                Thread.sleep(2000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();

                return;
            }
        }
    }
}
