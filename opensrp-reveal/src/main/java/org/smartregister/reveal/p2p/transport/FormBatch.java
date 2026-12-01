package org.smartregister.reveal.p2p.transport;

import android.content.Context;
import android.os.StatFs;

import net.sqlcipher.database.SQLiteDatabase;
import net.sqlcipher.database.SQLiteFullException;

import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.p2p.sync.adapter.P2pEntityAdapter;
import org.smartregister.reveal.p2p.sync.adapter.P2pEntityRegistry;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class FormBatch {

    private FormBatch() {
    }

    private static final byte TYPE_BATCH = 1;
    private static final byte TYPE_ACK = 2;
    private static final byte TYPE_MANIFEST = 3;
    private static final byte TYPE_CONFLICT_DECISION = 4;
    private static final byte TYPE_DONE = 5;

    private static final int BUFFER_SIZE = 16 * 1024;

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

    public static long sendEntityMapToAll(
            Context context,
            Map<String, JSONArray> entitiesByType,
            List<Connection> targets,
            File cacheDir,
            PackStepCallback onPack,
            ZipCreatedCallback onZipCreated,
            PeerStreamStartCallback onPeerStreamStart,
            ProgressCallback onProgress
    ) throws Exception {
        if (targets == null || targets.isEmpty()) {
            return 0L;
        }
        File dir = cacheDir != null ? cacheDir : context.getCacheDir();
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
                    if (arr == null || arr.length() == 0) continue;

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
                    dos.writeByte(TYPE_BATCH);
                    dos.writeLong(totalBytes);

                    long sent = 0L;
                    try (BufferedInputStream bis = new BufferedInputStream(new FileInputStream(zipFile))) {
                        int read;
                        while ((read = bis.read(buffer)) != -1) {
                            dos.write(buffer, 0, read);
                            sent += read;
                            if (onProgress != null) {
                                onProgress.onProgress(sent, totalBytes);
                            }
                        }
                    }
                    dos.flush();
                }
            }
            return totalBytes;
        } finally {
            try {
                //noinspection ResultOfMethodCallIgnored
                zipFile.delete();
            } catch (Exception ignored) {
            }
        }
    }

    public static Message readNext(
            DataInputStream dis,
            File cacheDir,
            ZipStartedCallback onZipStarted,
            ProgressCallback onZipProgress
    ) throws Exception {
        int typeByte;
        try {
            typeByte = dis.readByte();
        } catch (EOFException eof) {
            return null;
        }

        if (typeByte == TYPE_MANIFEST) {
            int len = dis.readInt();
            byte[] buf = new byte[len];
            dis.readFully(buf);
            return new Message.Manifest(new String(buf, StandardCharsets.UTF_8));
        } else if (typeByte == TYPE_CONFLICT_DECISION) {
            int len = dis.readInt();
            byte[] buf = new byte[len];
            dis.readFully(buf);
            return new Message.ConflictDecision(new String(buf, StandardCharsets.UTF_8));
        } else if (typeByte == TYPE_DONE) {
            return new Message.Done();
        } else if (typeByte == TYPE_ACK) {
            int count = dis.readInt();
            return new Message.Ack(count);
        } else if (typeByte == TYPE_BATCH) {
            long totalBytes = dis.readLong();
            if (onZipStarted != null) {
                onZipStarted.onStarted(totalBytes);
            }

            File dir = cacheDir != null ? cacheDir : RevealApplication.getInstance().getCacheDir();
            long availableBytes = new StatFs(dir.getAbsolutePath()).getAvailableBytes();
            long requiredBytes = totalBytes * 2L + (20L * 1024L * 1024L);
            if (availableBytes < requiredBytes) {
                throw new IllegalStateException("Not enough storage space to receive data (need "
                        + ConnectionHolder.formatBytes(requiredBytes) + ", have "
                        + ConnectionHolder.formatBytes(availableBytes) + " free).");
            }

            File tempZip = new File(dir, "p2p_recv_" + System.currentTimeMillis() + ".zip");
            try {
                byte[] buffer = new byte[BUFFER_SIZE];
                long remaining = totalBytes;
                long received = 0L;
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
                        if (onZipProgress != null) {
                            onZipProgress.onProgress(received, totalBytes);
                        }
                    }
                }

                Map<String, JSONArray> entitiesMap = new LinkedHashMap<>();
                try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(tempZip)))) {
                    ZipEntry entry;
                    while ((entry = zis.getNextEntry()) != null) {
                        String name = entry.getName();
                        if (name.startsWith("entities/") && name.endsWith(".json")) {
                            String entityType = name.substring("entities/".length(), name.length() - ".json".length());
                            ByteArrayOutputStream baos = new ByteArrayOutputStream();
                            int r;
                            while ((r = zis.read(buffer)) != -1) {
                                baos.write(buffer, 0, r);
                            }
                            entitiesMap.put(entityType, new JSONArray(baos.toString(StandardCharsets.UTF_8.name())));
                        }
                        zis.closeEntry();
                    }
                }

                Map<String, Integer> importedCounts = new LinkedHashMap<>();
                List<String> previewLines = new ArrayList<>();
                int totalSaved = 0;
                List<ReceivedFormRecord> forms = new ArrayList<>();

                SQLiteDatabase db = RevealApplication.getInstance().getRepository().getWritableDatabase();
                db.beginTransaction();
                try {
                    for (P2pEntityAdapter adapter : P2pEntityRegistry.adaptersSortedByOrder()) {
                        JSONArray arr = entitiesMap.get(adapter.getEntityType());
                        if (arr == null || arr.length() == 0) continue;
                        int saved = adapter.importRows(db, arr);
                        importedCounts.put(adapter.getEntityType(), saved);
                        totalSaved += saved;

                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject obj = arr.optJSONObject(i);
                            if (obj == null) continue;
                            String pk = adapter.getPrimaryKeyColumn();
                            String id = obj.optString(pk, obj.optString("_id", ""));
                            String label = obj.optString("eventType",
                                    obj.optString("code",
                                            obj.optString("name", id)));
                            String extra = obj.optString("business_status",
                                    obj.optString("eventDate", ""));
                            String line = "• [" + adapter.getDisplayLabel() + "] " + label
                                    + (extra.isEmpty() ? "" : " (" + extra + ")");
                            previewLines.add(line);

                            if ("event".equals(adapter.getEntityType())) {
                                String json = obj.optString("json", "");
                                String locId = obj.optString("locationId", "");
                                forms.add(new ReceivedFormRecord(id, json, locId, locId));
                            }
                        }
                    }
                    db.setTransactionSuccessful();
                } catch (SQLiteFullException fullEx) {
                    throw new IllegalStateException("Device storage is full. Free up space and retry P2P sync.", fullEx);
                } finally {
                    db.endTransaction();
                }

                ConnectionHolder.lastReceivedEntityCounts = Collections.unmodifiableMap(importedCounts);
                ConnectionHolder.lastReceivedPreviewLines = Collections.unmodifiableList(previewLines);

                StringBuilder summarySb = new StringBuilder();
                for (Map.Entry<String, Integer> e : importedCounts.entrySet()) {
                    if (summarySb.length() > 0) summarySb.append(", ");
                    summarySb.append(e.getValue()).append(" ").append(e.getKey());
                }
                String summaryText = summarySb.length() > 0 ? summarySb.toString() : (totalSaved + " records");

                return new Message.Batch(totalSaved, totalBytes, forms, summaryText);
            } finally {
                try {
                    //noinspection ResultOfMethodCallIgnored
                    tempZip.delete();
                } catch (Exception ignored) {
                }
            }
        }

        return null;
    }
}
