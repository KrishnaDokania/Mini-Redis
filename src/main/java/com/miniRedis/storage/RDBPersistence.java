

package com.miniRedis.storage;

import com.miniRedis.model.RedisEntry;

import java.io.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.CRC32;

public class RDBPersistence {

    private static final String FILE_NAME = "dump.rdb";
    private static final String TEMP_FILE = "dump.rdb.tmp";
    private static final String HEADER = "MINIREDIS_RDB";

    // SAVE SNAPSHOT
    public void save(Map<String, RedisEntry> data)
            throws IOException {

        ByteArrayOutputStream byteOutput =
                new ByteArrayOutputStream();

        try (DataOutputStream output =
                     new DataOutputStream(byteOutput)) {

            output.writeUTF(HEADER);

            int count = 0;

            for (RedisEntry entry : data.values()) {
                if (!entry.isExpired()) {
                    count++;
                }
            }

            output.writeInt(count);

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

        // Get snapshot bytes
        byte[] snapshotData = byteOutput.toByteArray();

        // Calculate checksum
        CRC32 crc = new CRC32();
        crc.update(snapshotData);

        long checksum = crc.getValue();

        // Write snapshot and checksum to temporary file
        try (DataOutputStream fileOutput =
                     new DataOutputStream(
                             new BufferedOutputStream(
                                     new FileOutputStream(TEMP_FILE)))) {

            fileOutput.write(snapshotData);
            fileOutput.writeLong(checksum);
        }

        // Replace previous snapshot
        File tempFile = new File(TEMP_FILE);
        File snapshotFile = new File(FILE_NAME);

        if (!tempFile.renameTo(snapshotFile)) {
            throw new IOException("Could not replace snapshot file");
        }

        System.out.println("Snapshot saved successfully.");
    }

    // LOAD SNAPSHOT
    public void load(
            ConcurrentHashMap<String, RedisEntry> storage
    ) throws IOException {

        File snapshotFile = new File(FILE_NAME);

        if (!snapshotFile.exists()) {
            System.out.println("No existing snapshot found.");
            return;
        }

        byte[] fileData = java.nio.file.Files.readAllBytes(
                snapshotFile.toPath()
        );

        if (fileData.length < 8) {
            throw new IOException("Snapshot file is too small");
        }

        // Separate snapshot data and stored checksum
        int dataLength = fileData.length - 8;

        byte[] snapshotData =
                java.util.Arrays.copyOfRange(
                        fileData, 0, dataLength
                );

        DataInputStream checksumInput =
                new DataInputStream(
                        new ByteArrayInputStream(
                                fileData, dataLength, 8
                        )
                );

        long storedChecksum = checksumInput.readLong();

        // Calculate checksum again
        CRC32 crc = new CRC32();
        crc.update(snapshotData);

        if (crc.getValue() != storedChecksum) {
            throw new IOException("Snapshot checksum mismatch");
        }

        // Checksum passed: now read snapshot data
        ConcurrentHashMap<String, RedisEntry> loadedData =
                new ConcurrentHashMap<>();

        try (DataInputStream input =
                     new DataInputStream(
                             new ByteArrayInputStream(snapshotData))) {

            String header = input.readUTF();

            if (!HEADER.equals(header)) {
                throw new IOException("Invalid snapshot header");
            }

            int count = input.readInt();

            if (count < 0 || count > 1_000_000) {
                throw new IOException("Invalid snapshot entry count");
            }

            for (int i = 0; i < count; i++) {

                String key = input.readUTF();
                String value = input.readUTF();
                long expiryTime = input.readLong();

                if (key.isEmpty() || expiryTime < -1) {
                    throw new IOException("Invalid snapshot entry");
                }

                RedisEntry entry =
                        new RedisEntry(value, expiryTime);

                if (!entry.isExpired()) {

                    if (loadedData.putIfAbsent(key, entry) != null) {
                        throw new IOException("Duplicate key in snapshot");
                    }
                }
            }

            if (input.available() != 0) {
                throw new IOException("Unexpected snapshot data");
            }
        }

        // Restore only after successful validation
        storage.putAll(loadedData);

        System.out.println("Snapshot loaded successfully.");
    }
}
