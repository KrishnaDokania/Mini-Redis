
package com.miniRedis;

import com.miniRedis.command.CommandHandler;
import com.miniRedis.config.ExpirationScheduler;
import com.miniRedis.server.RedisServer;
import com.miniRedis.storage.RedisStorage;

import java.io.IOException;

public class MiniRedisApplication {

    public static void main(String[] args) {

        // Create shared storage
        RedisStorage storage = new RedisStorage();

        // Load previously saved data before starting server
        try {
            storage.loadFromDisk();
        } catch (IOException e) {
            System.err.println("Failed to load Redis snapshot: "
                    + e.getMessage());
            return;
        }

        // Start background expiration cleanup
        ExpirationScheduler expirationScheduler =
                new ExpirationScheduler(storage);

        // Create command handler
        CommandHandler handler = new CommandHandler(storage);

        // Start Redis server
        RedisServer server = new RedisServer(6379, handler);

        // Save data and stop scheduler during shutdown
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {

            try {
                storage.saveToDisk();
            } catch (IOException e) {
                System.err.println("Failed to save Redis snapshot: "
                        + e.getMessage());
            }

            expirationScheduler.shutdown();
        }));

        server.start();
    }
}
