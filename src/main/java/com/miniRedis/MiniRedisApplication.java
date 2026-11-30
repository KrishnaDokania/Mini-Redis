package com.miniRedis;

import com.miniRedis.command.CommandHandler;
import com.miniRedis.config.ExpirationScheduler;
import com.miniRedis.server.RedisServer;
import com.miniRedis.storage.RedisStorage;

public class MiniRedisApplication {

    public static void main(String[] args) {

        // Create shared storage
        RedisStorage storage = new RedisStorage();

        // Start background expiration cleanup
        ExpirationScheduler expirationScheduler =
                new ExpirationScheduler(storage);

        // Create command handler
        CommandHandler handler = new CommandHandler(storage);

        // Start Redis server
        RedisServer server = new RedisServer(6379, handler);

        // Gracefully stop scheduler when application shuts down
        Runtime.getRuntime().addShutdownHook(
                new Thread(expirationScheduler::shutdown)
        );

        server.start();
    }
}