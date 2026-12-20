package org.smartregister.reveal.p2p.transport;

import android.content.Context;
import android.os.StatFs;

import net.sqlcipher.database.SQLiteDatabase;
import net.sqlcipher.database.SQLiteFullException;

import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.p2p.sync.P2pSyncMetaItem;
import org.smartregister.reveal.p2p.sync.P2pSyncRepository;
import org.smartregister.reveal.p2p.sync.adapter.P2pEntityAdapter;
import org.smartregister.reveal.p2p.sync.adapter.P2pEntityRegistry;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class FormBatch {

    private FormBatch() {
    }

    public static final int PROTOCOL_VERSION = 2;

    private static final byte TYPE_BATCH = 1;
    private static final byte TYPE_ACK = 2;
    private static final byte TYPE_MANIFEST = 3;
    private static final byte TYPE_CONFLICT_DECISION = 4;
    private static final byte TYPE_DONE = 5;
    private static final byte TYPE_BATCH_V2 = 6;
    private static final byte TYPE_HELLO = 7;

    private static final int BUFFER_SIZE = 16 * 1024;
    static final long PROGRESS_THROTTLE_NS = 150_000_000L;
    static final int IMPORT_CHUNK_SIZE = 2000;
    static final long IMPORT_CHUNK_BYTES = 2L * 1024L * 1024L;
    static final int MAX_PREVIEW_LINES = 500;
    static final long MAX_ZIP_ENTRY_BYTES = 1024L * 1024L * 1024L;
    static final long MAX_TOTAL_UNCOMPRESSED_BYTES = 2L * 1024L * 1024L * 1024L;
    static final long MAX_LEGACY_JSON_ENTRY_BYTES = 32L * 1024L * 1024L;
    static final int MAX_CONTROL_FRAME_BYTES = 64 * 1024 * 1024;
    static final int MAX_LINE_CHARS = 4 * 1024 * 1024;
    private static final long STALE_TEMP_ZIP_AGE_MS = 10L * 60L * 1000L;

    public interface NdjsonChunkHandler {
        void onChunk(List<JSONObject> chunk) throws Exception;
    }

    public static final class SendResult {
        public final long totalBytes;
        public final Map<String, Integer> sentCounts;

        public SendResult(long totalBytes, Map<String, Integer> sentCounts) {
            this.totalBytes = totalBytes;
            this.sentCounts = sentCounts != null ? sentCounts : Collections.emptyMap();
        }
    }

    public interface PackStepCallback {
        void onStep(String step);
    }

    public interface ZipCreatedCallback {
        void onZipCreated(String name, long bytes);
    }

    public interface PeerStreamStartCallback {
        void onPeerStart(int peerIndex, int peerTotal, String peerName);
    }

    public interface ProgressCallback {
        void onProgress(long sent, long total);
    }

    public interface ZipStartedCallback {
        void onStarted(long totalBytes);
    }

    public static class ReceivedFormRecord {
        public final String id;
        public final String rawEventJson;
        public final String operationalAreaId;
        public final String locationName;

        public ReceivedFormRecord(String id, String rawEventJson, String operationalAreaId, String locationName) {
            this.id = id;
            this.rawEventJson = rawEventJson;
            this.operationalAreaId = operationalAreaId;
            this.locationName = locationName;
        }
    }

    public abstract static class Message {
        public static final class Batch extends Message {
            public final int savedToDbCount;
            public final long bytes;
            public final List<ReceivedFormRecord> forms;
            public final String savedSummaryText;

            public Batch(int savedToDbCount, long bytes, List<ReceivedFormRecord> forms, String savedSummaryText) {
                this.savedToDbCount = savedToDbCount;
                this.bytes = bytes;
                this.forms = forms;
                this.savedSummaryText = savedSummaryText;
            }
        }

        public static final class Ack extends Message {
            public final int count;

            public Ack(int count) {
                this.count = count;
            }
        }

        public static final class Manifest extends Message {
            public final String json;

            public Manifest(String json) {
                this.json = json;
            }
        }

        public static final class ConflictDecision extends Message {
            public final String json;

            public ConflictDecision(String json) {
                this.json = json;
            }
        }

        public static final class Done extends Message {
        }

        public static final class Hello extends Message {
            public final int protocolVersion;

            public Hello(int protocolVersion) {
                this.protocolVersion = protocolVersion;
            }
        }
    }

    public static void sendHello(OutputStream out, int protocolVersion) throws Exception {
        synchronized (out) {
            DataOutputStream dos = new DataOutputStream(out);
            dos.writeByte(TYPE_HELLO);
            dos.writeInt(protocolVersion);
            dos.flush();
        }
    }

    public static void sendManifest(OutputStream out, String manifestJson) throws Exception {
        sendStringFrame(out, TYPE_MANIFEST, manifestJson);
    }

    public static void sendConflictDecision(OutputStream out, String decisionJson) throws Exception {
        sendStringFrame(out, TYPE_CONFLICT_DECISION, decisionJson);
    }

    public static void sendDone(OutputStream out) throws Exception {
        synchronized (out) {
            DataOutputStream dos = new DataOutputStream(out);
            dos.writeByte(TYPE_DONE);
            dos.flush();
        }
    }

    public static void sendAck(OutputStream out, int count) throws Exception {
        synchronized (out) {
            DataOutputStream dos = new DataOutputStream(out);
            dos.writeByte(TYPE_ACK);
            dos.writeInt(count);
            dos.flush();
        }
    }

    private static void sendStringFrame(OutputStream out, byte type, String payload) throws Exception {
        byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
        synchronized (out) {
            DataOutputStream dos = new DataOutputStream(out);
            dos.writeByte(type);
            dos.writeInt(bytes.length);
            dos.write(bytes);
            dos.flush();
        }
    }

    /**
     * Streams planned entities as NDJSON ({@code entities/<type>.jsonl}) directly
     * from SQLite cursors
     * into a ZIP archive and sends it to all target peers, avoiding large in-memory
     * {@link JSONArray}s.
     */
    public static SendResult sendPlannedItemsToAll(
            Context context,
            List<P2pSyncMetaItem> itemsToSend,
            List<Connection> targets,
            File cacheDir,
            PackStepCallback onPack,
            ZipCreatedCallback onZipCreated,
            PeerStreamStartCallback onPeerStreamStart,
            ProgressCallback onProgress) throws Exception {
        if (targets == null || targets.isEmpty() || itemsToSend == null || itemsToSend.isEmpty()) {
            return new SendResult(0L, Collections.emptyMap());
        }

        Map<String, Set<String>> idsByType = new HashMap<>();
        for (P2pSyncMetaItem item : itemsToSend) {
            if (item == null || item.getEntityId() == null)
                continue;
            idsByType.computeIfAbsent(item.getEntityType(), k -> new LinkedHashSet<>()).add(item.getEntityId());
        }

        File dir = cacheDir != null ? cacheDir : context.getCacheDir();
        cleanupStaleTempZips(dir);
        ensureSenderStorageAvailable(dir);
        File zipFile = new File(dir, "p2p_batch_" + System.currentTimeMillis() + ".zip");

        try {
            if (onPack != null) {
                onPack.onStep("Creating streaming ZIP archive...");
            }

            JSONObject manifest = new JSONObject();
            manifest.put("version", 2);
            manifest.put("format", 2);
            manifest.put("encoding", "ndjson");
            manifest.put("createdAt", System.currentTimeMillis());

            Map<String, Integer> sentCounts = new LinkedHashMap<>();
            JSONObject countsObj = new JSONObject();
            final long[] totalUncompressedBytes = new long[] { 0L };
            SQLiteDatabase db = P2pSyncRepository.getWritableDatabase();

            try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zipFile)))) {
                zos.setLevel(Deflater.BEST_SPEED);
                BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(zos, StandardCharsets.UTF_8),
                        BUFFER_SIZE);
                for (P2pEntityAdapter adapter : P2pEntityRegistry.adaptersSortedByOrder()) {
                    Set<String> idSet = idsByType.get(adapter.getEntityType());
                    if (idSet == null || idSet.isEmpty())
                        continue;
                    List<String> ids = new ArrayList<>(idSet);

                    if (onPack != null) {
                        onPack.onStep("Streaming " + ids.size() + " " + adapter.getEntityType() + "...");
                    }

                    zos.putNextEntry(new ZipEntry("entities/" + adapter.getEntityType() + ".jsonl"));
                    final int[] rowCount = new int[] { 0 };
                    adapter.exportRowsStream(db, ids, row -> {
                        String line = row.toString();
                        writer.write(line);
                        writer.write('\n');
                        rowCount[0]++;
                        totalUncompressedBytes[0] += line.length() + 1L;
                    });
                    writer.flush();
                    zos.closeEntry();

                    if (rowCount[0] > 0) {
                        countsObj.put(adapter.getEntityType(), rowCount[0]);
                        sentCounts.put(adapter.getEntityType(), rowCount[0]);
                    }
                }

                manifest.put("counts", countsObj);
                manifest.put("uncompressedBytes", totalUncompressedBytes[0]);
                zos.putNextEntry(new ZipEntry("manifest.json"));
                byte[] manifestBytes = manifest.toString().getBytes(StandardCharsets.UTF_8);
                zos.write(manifestBytes);
                zos.closeEntry();
            }

            long totalBytes = zipFile.length();
            if (onZipCreated != null) {
                onZipCreated.onZipCreated(zipFile.getName(), totalBytes);
            }

            streamZipToPeers(zipFile, totalBytes, TYPE_BATCH_V2, targets, onPeerStreamStart, onProgress);
            return new SendResult(totalBytes, sentCounts);
        } finally {
            try {
                // noinspection ResultOfMethodCallIgnored
                zipFile.delete();
            } catch (Exception ignored) {
            }
        }
    }

    public static long sendEntityMapToAll(
            Context context,
            Map<String, JSONArray> entitiesByType,
            List<Connection> targets,
            File cacheDir,
            PackStepCallback onPack,
            ZipCreatedCallback onZipCreated,
            PeerStreamStartCallback onPeerStreamStart,
            ProgressCallback onProgress) throws Exception {
        if (targets == null || targets.isEmpty()) {
            return 0L;
        }
        File dir = cacheDir != null ? cacheDir : context.getCacheDir();
        cleanupStaleTempZips(dir);
        ensureSenderStorageAvailable(dir);
        File zipFile = new File(dir, "p2p_batch_" + System.currentTimeMillis() + ".zip");

        try {
            if (onPack != null) {
                onPack.onStep("Creating ZIP archive...");
            }

            JSONObject manifest = new JSONObject();
            manifest.put("version", 2);
            manifest.put("createdAt", System.currentTimeMillis());

            JSONObject countsObj = new JSONObject();
            try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zipFile)))) {
                for (Map.Entry<String, JSONArray> entry : entitiesByType.entrySet()) {
                    String entityType = entry.getKey();
                    JSONArray arr = entry.getValue();
                    if (arr == null || arr.length() == 0)
                        continue;

                    countsObj.put(entityType, arr.length());
                    if (onPack != null) {
                        onPack.onStep("Packing " + arr.length() + " " + entityType + "...");
                    }

                    zos.putNextEntry(new ZipEntry("entities/" + entityType + ".json"));
                    zos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                    zos.closeEntry();
                }

                manifest.put("counts", countsObj);
                zos.putNextEntry(new ZipEntry("manifest.json"));
                zos.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }

            long totalBytes = zipFile.length();
            if (onZipCreated != null) {
                onZipCreated.onZipCreated(zipFile.getName(), totalBytes);
            }

            streamZipToPeers(zipFile, totalBytes, TYPE_BATCH, targets, onPeerStreamStart, onProgress);
            return totalBytes;
        } finally {
            try {
                // noinspection ResultOfMethodCallIgnored
                zipFile.delete();
            } catch (Exception ignored) {
            }
        }
    }

    private static void streamZipToPeers(
            File zipFile,
            long totalBytes,
            byte frameType,
            List<Connection> targets,
            PeerStreamStartCallback onPeerStreamStart,
            ProgressCallback onProgress) throws Exception {
        byte[] buffer = new byte[BUFFER_SIZE];
        int totalPeers = targets.size();
        for (int i = 0; i < totalPeers; i++) {
            Connection conn = targets.get(i);
            if (onPeerStreamStart != null) {
                onPeerStreamStart.onPeerStart(i + 1, totalPeers, conn.getPeerName());
            }
            OutputStream out = conn.getOutput();
            synchronized (out) {
                DataOutputStream dos = new DataOutputStream(out);
                dos.writeByte(frameType);
                dos.writeLong(totalBytes);

                long sent = 0L;
                long lastProgressEmitMs = 0L;
                try (BufferedInputStream bis = new BufferedInputStream(new FileInputStream(zipFile))) {
                    int read;
                    while ((read = bis.read(buffer)) != -1) {
                        dos.write(buffer, 0, read);
                        sent += read;
                        lastProgressEmitMs = emitThrottledProgress(onProgress, sent, totalBytes, lastProgressEmitMs);
                    }
                }
                dos.flush();
            }
        }
    }

    static long emitThrottledProgress(ProgressCallback onProgress, long done, long total, long lastEmitNs) {
        if (onProgress == null)
            return lastEmitNs;
        long now = System.nanoTime();
        if (done >= total || lastEmitNs == 0L || (now - lastEmitNs) >= PROGRESS_THROTTLE_NS) {
            onProgress.onProgress(done, total);
            return now;
        }
        return lastEmitNs;
    }

    public static Message readNext(
            DataInputStream dis,
            File cacheDir,
            ZipStartedCallback onZipStarted,
            ProgressCallback onZipProgress) throws Exception {
        return readNext(dis, cacheDir, onZipStarted, onZipProgress, null);
    }

    public static Message readNext(
            DataInputStream dis,
            File cacheDir,
            ZipStartedCallback onZipStarted,
            ProgressCallback onZipProgress,
            PackStepCallback onImportStatus) throws Exception {
        int typeByte;
        try {
            typeByte = dis.readByte();
        } catch (EOFException eof) {
            return null;
        }

        if (typeByte == TYPE_MANIFEST) {
            int len = dis.readInt();
            validateControlFrameLength(len);
            byte[] buf = new byte[len];
            dis.readFully(buf);
            return new Message.Manifest(new String(buf, StandardCharsets.UTF_8));
        } else if (typeByte == TYPE_CONFLICT_DECISION) {
            int len = dis.readInt();
            validateControlFrameLength(len);
            byte[] buf = new byte[len];
            dis.readFully(buf);
            return new Message.ConflictDecision(new String(buf, StandardCharsets.UTF_8));
        } else if (typeByte == TYPE_DONE) {
            return new Message.Done();
        } else if (typeByte == TYPE_ACK) {
            int count = dis.readInt();
            return new Message.Ack(count);
        } else if (typeByte == TYPE_HELLO) {
            int version = dis.readInt();
            return new Message.Hello(version);
        } else if (typeByte == TYPE_BATCH || typeByte == TYPE_BATCH_V2) {
            long totalBytes = dis.readLong();
            validateDeclaredBatchSize(totalBytes);
            if (onZipStarted != null) {
                onZipStarted.onStarted(totalBytes);
            }

            File dir = cacheDir != null ? cacheDir : RevealApplication.getInstance().getCacheDir();
            cleanupStaleTempZips(dir);
            long availableBytes = new StatFs(dir.getAbsolutePath()).getAvailableBytes();
            long requiredZipSpace = totalBytes + (20L * 1024L * 1024L);
            if (availableBytes < requiredZipSpace) {
                throw new IllegalStateException("Not enough storage space to receive data (need "
                        + ConnectionHolder.formatBytes(requiredZipSpace) + ", have "
                        + ConnectionHolder.formatBytes(availableBytes) + " free).");
            }

            File tempZip = new File(dir, "p2p_recv_" + System.currentTimeMillis() + ".zip");
            try {
                byte[] buffer = new byte[BUFFER_SIZE];
                long remaining = totalBytes;
                long received = 0L;
                long lastProgressEmitNs = 0L;
                try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(tempZip))) {
                    while (remaining > 0) {
                        int toRead = (int) Math.min(buffer.length, remaining);
                        int read = dis.read(buffer, 0, toRead);
                        if (read == -1) {
                            throw new EOFException("Stream ended before full ZIP received");
                        }
                        bos.write(buffer, 0, read);
                        remaining -= read;
                        received += read;
                        lastProgressEmitNs = emitThrottledProgress(onZipProgress, received, totalBytes,
                                lastProgressEmitNs);
                    }
                }

                Map<String, Integer> importedCounts = new LinkedHashMap<>();
                List<String> previewLines = new ArrayList<>();
                int[] totalSavedHolder = new int[] { 0 };
                List<ReceivedFormRecord> forms = Collections.emptyList();
                long[] cumulativeDecompressed = new long[] { 0L };

                SQLiteDatabase db = RevealApplication.getInstance().getRepository().getWritableDatabase();
                try (ZipFile zipFile = new ZipFile(tempZip)) {
                    if (onImportStatus != null) {
                        onImportStatus.onStep("Unpacking & checking received archive...");
                    }
                    validateZipDirectoryAndSpace(zipFile, dir, buffer);

                    for (P2pEntityAdapter adapter : P2pEntityRegistry.adaptersSortedByOrder()) {
                        String entityType = adapter.getEntityType();
                        ZipEntry jsonlEntry = zipFile.getEntry("entities/" + entityType + ".jsonl");
                        if (jsonlEntry != null) {
                            try (InputStream entryStream = zipFile.getInputStream(jsonlEntry)) {
                                streamNdjsonChunks(
                                        entryStream,
                                        MAX_ZIP_ENTRY_BYTES,
                                        cumulativeDecompressed,
                                        MAX_TOTAL_UNCOMPRESSED_BYTES,
                                        IMPORT_CHUNK_SIZE,
                                        MAX_LINE_CHARS,
                                        chunk -> importChunk(db, adapter, chunk, importedCounts, totalSavedHolder,
                                                previewLines, forms, onImportStatus));
                            }
                            continue;
                        }
                        ZipEntry jsonEntry = zipFile.getEntry("entities/" + entityType + ".json");
                        if (jsonEntry != null) {
                            try (InputStream entryStream = zipFile.getInputStream(jsonEntry)) {
                                BoundedInputStream boundedLegacy = new BoundedInputStream(
                                        entryStream, MAX_LEGACY_JSON_ENTRY_BYTES, cumulativeDecompressed,
                                        MAX_TOTAL_UNCOMPRESSED_BYTES);
                                byte[] entryBytes = readBoundedBytes(boundedLegacy, buffer,
                                        MAX_LEGACY_JSON_ENTRY_BYTES);
                                JSONArray arr = new JSONArray(new String(entryBytes, StandardCharsets.UTF_8));
                                List<JSONObject> chunk = new ArrayList<>(Math.min(IMPORT_CHUNK_SIZE, arr.length()));
                                long chunkBytes = 0L;
                                for (int i = 0; i < arr.length(); i++) {
                                    JSONObject obj = arr.optJSONObject(i);
                                    if (obj == null)
                                        continue;
                                    chunk.add(obj);
                                    chunkBytes += obj.optString("json", "").length() + 256L;
                                    if (chunk.size() >= IMPORT_CHUNK_SIZE || chunkBytes >= IMPORT_CHUNK_BYTES) {
                                        importChunk(db, adapter, chunk, importedCounts, totalSavedHolder, previewLines,
                                                forms, onImportStatus);
                                        chunk.clear();
                                        chunkBytes = 0L;
                                    }
                                }
                                if (!chunk.isEmpty()) {
                                    importChunk(db, adapter, chunk, importedCounts, totalSavedHolder, previewLines,
                                            forms, onImportStatus);
                                }
                            }
                        }
                    }
                } catch (OutOfMemoryError oom) {
                    if (totalSavedHolder[0] > 0) {
                        throw new IllegalStateException(
                                "Partially imported (" + totalSavedHolder[0]
                                        + " records saved). Not enough memory to finish — please sync again.",
                                oom);
                    }
                    throw new IllegalStateException(
                            "Not enough memory on this device to import this transfer. Try freeing RAM and syncing again.",
                            oom);
                } catch (Exception ex) {
                    if (totalSavedHolder[0] > 0) {
                        String detail = ex.getMessage() != null ? ex.getMessage() : "Transfer interrupted";
                        throw new IllegalStateException(
                                "Partially imported (" + totalSavedHolder[0]
                                        + " records saved). Please sync again to finish: " + detail,
                                ex);
                    }
                    throw ex;
                }

                int totalSaved = totalSavedHolder[0];
                ConnectionHolder.lastReceivedEntityCounts = Collections.unmodifiableMap(importedCounts);
                ConnectionHolder.lastReceivedPreviewLines = Collections.unmodifiableList(previewLines);

                StringBuilder summarySb = new StringBuilder();
                for (Map.Entry<String, Integer> e : importedCounts.entrySet()) {
                    if (summarySb.length() > 0)
                        summarySb.append(", ");
                    summarySb.append(e.getValue()).append(" ").append(e.getKey());
                }
                String summaryText = summarySb.length() > 0 ? summarySb.toString() : (totalSaved + " records");

                return new Message.Batch(totalSaved, totalBytes, forms, summaryText);
            } finally {
                try {
                    // noinspection ResultOfMethodCallIgnored
                    tempZip.delete();
                } catch (Exception ignored) {
                }
            }
        }

        return null;
    }

    private static void validateZipDirectoryAndSpace(ZipFile zipFile, File dir, byte[] buffer) throws IOException {
        long declaredTotal = 0L;
        Enumeration<? extends ZipEntry> entries = zipFile.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String entryName = entry.getName();
            long size = entry.getSize();
            if (size > MAX_ZIP_ENTRY_BYTES) {
                throw new IOException("Received sync data is too large to process safely on this device.");
            }
            if (entryName != null
                    && entryName.startsWith("entities/")
                    && entryName.endsWith(".json")
                    && size > MAX_LEGACY_JSON_ENTRY_BYTES) {
                throw new IOException("Received legacy sync entry is too large to process safely on this device.");
            }
            if (size > 0) {
                declaredTotal += size;
                if (declaredTotal > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                    throw new IOException("Received sync data is too large to process safely on this device.");
                }
            }
        }

        long manifestUncompressed = 0L;
        ZipEntry manifestEntry = zipFile.getEntry("manifest.json");
        if (manifestEntry != null) {
            try (InputStream mis = zipFile.getInputStream(manifestEntry)) {
                byte[] manifestBytes = readBoundedBytes(mis, buffer, 2L * 1024L * 1024L);
                JSONObject manifestObj = new JSONObject(new String(manifestBytes, StandardCharsets.UTF_8));
                manifestUncompressed = manifestObj.optLong("uncompressedBytes", 0L);
                if (manifestUncompressed > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                    throw new IOException("Received sync data is too large to process safely on this device.");
                }
            } catch (IOException ioe) {
                throw ioe;
            } catch (Exception ignored) {
            }
        }

        long expectedUncompressed = Math.max(declaredTotal, manifestUncompressed);
        if (expectedUncompressed > 0L) {
            long availableBytes = new StatFs(dir.getAbsolutePath()).getAvailableBytes();
            // Account for SQLCipher DB/index/journal growth (~1.5x uncompressed text + 20
            // MB buffer).
            long requiredForDb = expectedUncompressed + (expectedUncompressed / 2L) + (20L * 1024L * 1024L);
            if (availableBytes < requiredForDb) {
                throw new IllegalStateException("Not enough storage space to import received data (need "
                        + ConnectionHolder.formatBytes(requiredForDb) + ", have "
                        + ConnectionHolder.formatBytes(availableBytes) + " free).");
            }
        }
    }

    static void validateControlFrameLength(int len) throws IOException {
        if (len <= 0 || len > MAX_CONTROL_FRAME_BYTES) {
            throw new IOException(
                    "Received control frame size is invalid or too large to process safely (" + len + " bytes).");
        }
    }

    static void validateDeclaredBatchSize(long totalBytes) throws IOException {
        if (totalBytes <= 0L || totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
            throw new IOException("Received sync data size is invalid or too large to process safely on this device.");
        }
    }

    private static void ensureSenderStorageAvailable(File dir) {
        if (dir == null)
            return;
        long availableBytes = new StatFs(dir.getAbsolutePath()).getAvailableBytes();
        long minRequired = 20L * 1024L * 1024L;
        if (availableBytes < minRequired) {
            throw new IllegalStateException("Not enough storage space to prepare sync data (need at least "
                    + ConnectionHolder.formatBytes(minRequired) + ", have "
                    + ConnectionHolder.formatBytes(availableBytes) + " free).");
        }
    }

    static void cleanupStaleTempZips(File dir) {
        if (dir == null || !dir.isDirectory())
            return;
        File[] files = dir.listFiles(
                (d, name) -> (name.startsWith("p2p_batch_") || name.startsWith("p2p_recv_")) && name.endsWith(".zip"));
        if (files == null)
            return;
        long cutoff = System.currentTimeMillis() - STALE_TEMP_ZIP_AGE_MS;
        for (File f : files) {
            if (f.lastModified() < cutoff) {
                // noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    /**
     * Streams NDJSON lines from {@code in} with a strict uncompressed byte cap
     * ({@code maxBytes})
     * and invokes {@code handler} in bounded chunks of {@code chunkSize} rows (or
     * ~2 MB).
     */
    public static void streamNdjsonChunks(
            InputStream in,
            long maxBytes,
            int chunkSize,
            NdjsonChunkHandler handler) throws Exception {
        streamNdjsonChunks(in, maxBytes, null, MAX_TOTAL_UNCOMPRESSED_BYTES, chunkSize, MAX_LINE_CHARS, handler);
    }

    static void streamNdjsonChunks(
            InputStream in,
            long maxEntryBytes,
            long[] cumulativeBytes,
            long maxTotalBytes,
            int chunkSize,
            int maxLineChars,
            NdjsonChunkHandler handler) throws Exception {
        int effectiveChunk = Math.max(1, chunkSize);
        BoundedInputStream bounded = new BoundedInputStream(in, maxEntryBytes, cumulativeBytes, maxTotalBytes);
        BoundedLineReader lineReader = new BoundedLineReader(
                new InputStreamReader(bounded, StandardCharsets.UTF_8), BUFFER_SIZE);
        List<JSONObject> chunk = new ArrayList<>(effectiveChunk);
        long chunkBytes = 0L;
        String line;
        while ((line = lineReader.readLine(maxLineChars)) != null) {
            String trimmed = line.trim();
            if (trimmed.isEmpty())
                continue;
            chunk.add(new JSONObject(trimmed));
            chunkBytes += trimmed.length();
            if (chunk.size() >= effectiveChunk || chunkBytes >= IMPORT_CHUNK_BYTES) {
                handler.onChunk(chunk);
                chunk.clear();
                chunkBytes = 0L;
            }
        }
        if (!chunk.isEmpty()) {
            handler.onChunk(chunk);
            chunk.clear();
        }
    }

    private static final class BoundedLineReader {
        private final InputStreamReader reader;
        private final char[] buf;
        private int pos = 0;
        private int limit = 0;

        BoundedLineReader(InputStreamReader reader, int bufferChars) {
            this.reader = reader;
            this.buf = new char[Math.max(1024, bufferChars)];
        }

        String readLine(int maxChars) throws IOException {
            StringBuilder sb = null;
            boolean sawAny = false;
            while (true) {
                if (pos >= limit) {
                    int n = reader.read(buf, 0, buf.length);
                    if (n == -1) {
                        if (!sawAny)
                            return null;
                        return sb != null ? sb.toString() : "";
                    }
                    pos = 0;
                    limit = n;
                }
                sawAny = true;
                int start = pos;
                int nl = -1;
                for (int i = pos; i < limit; i++) {
                    if (buf[i] == '\n') {
                        nl = i;
                        break;
                    }
                }
                int end = (nl >= 0) ? nl : limit;
                pos = (nl >= 0) ? (nl + 1) : limit;

                int segLen = end - start;
                if (segLen > 0 && buf[end - 1] == '\r') {
                    segLen--;
                }
                if (segLen > 0) {
                    if (sb == null && nl >= 0 && !containsCarriageReturn(buf, start, segLen)) {
                        if (segLen > maxChars) {
                            throw new IOException(
                                    "Received sync data contains a record that is too large to process safely.");
                        }
                        return new String(buf, start, segLen);
                    }
                    if (sb == null) {
                        sb = new StringBuilder(Math.min(Math.max(segLen, 128), maxChars));
                    }
                    appendWithoutCr(sb, buf, start, segLen, maxChars);
                }
                if (nl >= 0) {
                    return sb != null ? sb.toString() : "";
                }
            }
        }

        private static boolean containsCarriageReturn(char[] b, int offset, int len) {
            for (int i = offset, end = offset + len; i < end; i++) {
                if (b[i] == '\r')
                    return true;
            }
            return false;
        }

        private static void appendWithoutCr(StringBuilder sb, char[] b, int offset, int len, int maxChars)
                throws IOException {
            int segStart = offset;
            int end = offset + len;
            for (int i = offset; i < end; i++) {
                if (b[i] == '\r') {
                    int chunkLen = i - segStart;
                    if (chunkLen > 0) {
                        if (sb.length() + chunkLen > maxChars) {
                            throw new IOException(
                                    "Received sync data contains a record that is too large to process safely.");
                        }
                        sb.append(b, segStart, chunkLen);
                    }
                    segStart = i + 1;
                }
            }
            int tailLen = end - segStart;
            if (tailLen > 0) {
                if (sb.length() + tailLen > maxChars) {
                    throw new IOException("Received sync data contains a record that is too large to process safely.");
                }
                sb.append(b, segStart, tailLen);
            }
        }
    }

    private static byte[] readBoundedBytes(InputStream in, byte[] buffer, long maxBytes) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        long totalRead = 0L;
        int r;
        while ((r = in.read(buffer)) != -1) {
            totalRead += r;
            if (totalRead > maxBytes) {
                throw new IOException("Received sync data is too large to process safely on this device.");
            }
            baos.write(buffer, 0, r);
        }
        return baos.toByteArray();
    }

    private static void importChunk(
            SQLiteDatabase db,
            P2pEntityAdapter adapter,
            List<JSONObject> chunk,
            Map<String, Integer> importedCounts,
            int[] totalSavedHolder,
            List<String> previewLines,
            List<ReceivedFormRecord> forms,
            PackStepCallback onImportStatus) {
        if (chunk == null || chunk.isEmpty())
            return;
        db.beginTransaction();
        try {
            int saved = adapter.importRowBatch(db, chunk);
            int entityTotal = importedCounts.getOrDefault(adapter.getEntityType(), 0) + saved;
            importedCounts.put(adapter.getEntityType(), entityTotal);
            totalSavedHolder[0] += saved;

            for (JSONObject obj : chunk) {
                if (obj == null)
                    continue;
                String pk = adapter.getPrimaryKeyColumn();
                String id = obj.optString(pk, obj.optString("_id", ""));
                if (previewLines.size() < MAX_PREVIEW_LINES) {
                    String label = obj.optString("eventType",
                            obj.optString("code",
                                    obj.optString("name", id)));
                    String extra = obj.optString("business_status",
                            obj.optString("eventDate", ""));
                    previewLines.add("• [" + adapter.getDisplayLabel() + "] " + label
                            + (extra.isEmpty() ? "" : " (" + extra + ")"));
                }
            }
            db.setTransactionSuccessful();
            if (onImportStatus != null) {
                onImportStatus.onStep("Saving " + adapter.getDisplayLabel() + ": "
                        + entityTotal + " imported (" + totalSavedHolder[0] + " total)...");
            }
        } catch (SQLiteFullException fullEx) {
            throw new IllegalStateException("Device storage is full. Free up space and retry P2P sync.", fullEx);
        } finally {
            db.endTransaction();
        }
    }

    private static final class BoundedInputStream extends FilterInputStream {
        private final long maxEntryBytes;
        private final long[] cumulativeBytes;
        private final long maxTotalBytes;
        private long entryBytesRead = 0L;

        BoundedInputStream(InputStream in, long maxEntryBytes, long[] cumulativeBytes, long maxTotalBytes) {
            super(in);
            this.maxEntryBytes = maxEntryBytes;
            this.cumulativeBytes = cumulativeBytes;
            this.maxTotalBytes = maxTotalBytes;
        }

        private void account(long delta) throws IOException {
            entryBytesRead += delta;
            if (entryBytesRead > maxEntryBytes) {
                throw new IOException("Received sync data is too large to process safely on this device.");
            }
            if (cumulativeBytes != null) {
                cumulativeBytes[0] += delta;
                if (cumulativeBytes[0] > maxTotalBytes) {
                    throw new IOException("Received sync data is too large to process safely on this device.");
                }
            }
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b != -1) {
                account(1L);
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int r = super.read(b, off, len);
            if (r > 0) {
                account(r);
            }
            return r;
        }
    }
}
