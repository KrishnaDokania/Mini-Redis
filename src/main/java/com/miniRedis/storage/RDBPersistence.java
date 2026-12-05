
package com.miniRedis.storage;
import java.io.IOException;
import com.miniRedis.model.RedisEntry;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.CRC32;

public class RDBPersistence {

    private static final String FILE_NAME = "dump.rdb";
    private static final String TEMP_FILE = "dump.rdb.tmp";
    private static final String HEADER = "MINIREDIS_RDB";

    // Stores a fixed copy of each entry
    private record SnapshotEntry(
            String key,
            String value,
            long expiryTime
    ) {}

    // SAVE SNAPSHOT
    public void save(Map<String, RedisEntry> data)
            throws IOException {

        // Step 1: Prepare a stable snapshot
        List<SnapshotEntry> snapshot = new ArrayList<>();

        long currentTime = System.currentTimeMillis();

        for (Map.Entry<String, RedisEntry> item : data.entrySet()) {

            RedisEntry entry = item.getValue();

            long expiryTime = entry.getExpiryTime();

            // Skip expired entries
            if (expiryTime != -1 && currentTime >= expiryTime) {
                continue;
            }

            snapshot.add(new SnapshotEntry(
                    item.getKey(),
                    entry.getValue(),
                    expiryTime
            ));
        }

        // Step 2: Convert snapshot into binary data
        ByteArrayOutputStream byteOutput =
                new ByteArrayOutputStream();

        try (DataOutputStream output =
                     new DataOutputStream(byteOutput)) {

            output.writeUTF(HEADER);

            // Write exact snapshot count
            output.writeInt(snapshot.size());

            // Write snapshot entries
            for (SnapshotEntry entry : snapshot) {

              writeString(output, entry.key());
writeString(output, entry.value());
output.writeLong(entry.expiryTime());
            }
        }

        byte[] snapshotData = byteOutput.toByteArray();

        // Step 3: Calculate checksum
        CRC32 crc = new CRC32();
        crc.update(snapshotData);

        long checksum = crc.getValue();

        // Step 4: Write data and checksum to temporary file
        try (DataOutputStream fileOutput =
                     new DataOutputStream(
                             new BufferedOutputStream(
                                     new FileOutputStream(TEMP_FILE)))) {

            fileOutput.write(snapshotData);
            fileOutput.writeLong(checksum);
        }

        // Step 5: Replace old snapshot safely
        File tempFile = new File(TEMP_FILE);
        File snapshotFile = new File(FILE_NAME);

        try {
            Files.move(
                    tempFile.toPath(),
                    snapshotFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
            );

        } catch (AtomicMoveNotSupportedException e) {

            Files.move(
                    tempFile.toPath(),
                    snapshotFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
            );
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

        byte[] fileData = Files.readAllBytes(snapshotFile.toPath());

        if (fileData.length < 8) {
            throw new IOException("Snapshot file is too small");
        }

        // Separate snapshot data and checksum
        int dataLength = fileData.length - 8;

        byte[] snapshotData =
                Arrays.copyOfRange(fileData, 0, dataLength);

        DataInputStream checksumInput =
                new DataInputStream(
                        new ByteArrayInputStream(fileData, dataLength, 8)
                );

        long storedChecksum = checksumInput.readLong();

        // Verify checksum
        CRC32 crc = new CRC32();
        crc.update(snapshotData);

        if (crc.getValue() != storedChecksum) {
            throw new IOException("Snapshot checksum mismatch");
        }

        // Read snapshot only after checksum verification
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

                String key = readString(input);
String value = readString(input);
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

        // Restore after successful validation
        storage.putAll(loadedData);

        System.out.println("Snapshot loaded successfully.");
    }
    // Write a string using UTF-8
private void writeString(DataOutputStream output, String value)
        throws IOException {

    byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);

    output.writeInt(bytes.length);
    output.write(bytes);
}

// Read a string using UTF-8
private String readString(DataInputStream input)
        throws IOException {

    int length = input.readInt();

    if (length < 0 || length > 10 * 1024 * 1024) {
        throw new IOException("Invalid string length");
    }

    byte[] bytes = input.readNBytes(length);

    if (bytes.length != length) {
        throw new EOFException("Incomplete string data");
    }

    return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
}
}
