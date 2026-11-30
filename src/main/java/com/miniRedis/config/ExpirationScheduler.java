package com.miniRedis.config;

import com.miniRedis.storage.RedisStorage;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class ExpirationScheduler {

    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor();

    public ExpirationScheduler(RedisStorage storage) {

        scheduler.scheduleAtFixedRate(
                storage::cleanupExpiredKeys,
                10,
                10,
                TimeUnit.SECONDS
        );
    }

    public void shutdown() {
        scheduler.shutdown();
    }
}