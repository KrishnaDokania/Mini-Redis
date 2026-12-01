
package com.miniRedis.storage;

import com.miniRedis.model.RedisEntry;

import java.io.*;
import java.util.Map;

public class RDBPersistence {

    private static final String FILE_NAME = "dump.rdb";

    public void save(Map<String, RedisEntry> data)
            throws IOException {

        File tempFile = new File(FILE_NAME + ".tmp");

        try (DataOutputStream output =
                     new DataOutputStream(
                             new BufferedOutputStream(
                                     new FileOutputStream(tempFile)))) {

            // Write file header
            output.writeUTF("MINIREDIS_RDB");

            // Count non-expired entries
            int count = 0;

            for (RedisEntry entry : data.values()) {
                if (!entry.isExpired()) {
                    count++;
                }
            }

            output.writeInt(count);

            // Write each key, value and expiry time
            for (Map.Entry<String, RedisEntry> item : data.entrySet()) {

                RedisEntry entry = item.getValue();

                if (entry.isExpired()) {
                    continue;
                }

                output.writeUTF(item.getKey());
                output.writeUTF(entry.getValue());
                output.writeLong(entry.getExpiryTime());
            }
        }

        // Replace old snapshot with new snapshot
        File snapshot = new File(FILE_NAME);

        if (!tempFile.renameTo(snapshot)) {
            throw new IOException("Could not replace RDB snapshot");
        }
    }
    public void load(
        Map<String, RedisEntry> storage
) throws IOException {

    File snapshot = new File(FILE_NAME);

    if (!snapshot.exists()) {
        System.out.println("No existing snapshot found.");
        return;
    }

    try (DataInputStream input =
                 new DataInputStream(
                         new BufferedInputStream(
                                 new FileInputStream(snapshot)))) {

        String header = input.readUTF();

        if (!"MINIREDIS_RDB".equals(header)) {
            throw new IOException("Invalid snapshot file");
        }

        int count = input.readInt();

        if (count < 0 || count > 1_000_000) {
            throw new IOException("Invalid snapshot entry count");
        }

        for (int i = 0; i < count; i++) {

            String key = input.readUTF();
            String value = input.readUTF();
            long expiryTime = input.readLong();

            RedisEntry entry = new RedisEntry(value, expiryTime);

            if (!entry.isExpired()) {
                storage.put(key, entry);
            }
        }
    }
}
}
