package org.smartregister.reveal.p2p.transport;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.p2p.data.P2pFormRepositoryHelper;
import org.smartregister.reveal.p2p.model.P2pFormItem;
import org.smartregister.reveal.p2p.sync.P2pSyncCoordinator;
import org.smartregister.reveal.p2p.transport.bluetooth.BluetoothClient;
import org.smartregister.reveal.p2p.transport.bluetooth.BluetoothHost;
import org.smartregister.reveal.p2p.transport.hotspot.HotspotClient;
import org.smartregister.reveal.p2p.transport.hotspot.HotspotHost;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Holds active P2P socket connection(s).
 * Supports 1-to-many connections for Hotspot Host mode and 1-to-1 for Bluetooth / Hotspot Join.
 */
public final class ConnectionHolder {

    private ConnectionHolder() {
    }

    public static final CopyOnWriteArrayList<Connection> connections = new CopyOnWriteArrayList<>();
    public static final CopyOnWriteArrayList<P2pTransferListener> listeners = new CopyOnWriteArrayList<>();

    /**
     * Keep strong reference to active transport (HotspotHost/HotspotClient/BluetoothHost/BluetoothClient)
     * so GC does not finalize LocalOnlyHotspotReservation or Bluetooth state when ConnectActivity finishes.
     */
    public static volatile Object activeTransportRef = null;

    public enum SyncDirection {
        TWO_WAY,
        ONE_WAY_SEND,
        ONE_WAY_RECEIVE
    }

    public static volatile boolean isHost = false;
    public static volatile SyncDirection syncDirection = SyncDirection.TWO_WAY;

    public static volatile List<P2pFormItem> pendingFormsToSend = Collections.emptyList();
    public static volatile P2pFormRepositoryHelper.OutgoingSyncBundle pendingSyncBundle = null;

    public static volatile Map<String, Integer> lastSentEntityCounts = Collections.emptyMap();
    public static volatile Map<String, Integer> lastReceivedEntityCounts = Collections.emptyMap();
    public static volatile List<String> lastReceivedPreviewLines = Collections.emptyList();

    public static volatile String lastStateTitle = "Connected & Ready";
    public static volatile String lastZipConfirmation = "";
    public static volatile int lastProgressPct = 0;
    public static volatile String lastBytesText = "0 B / 0 B";
    public static volatile boolean hasReceivedFormsSuccessfully = false;
    public static volatile int lastReceivedFormsCount = 0;

    public static final CopyOnWriteArrayList<String> logHistory = new CopyOnWriteArrayList<>();

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<Connection> activeReaders = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<Connection, Integer> peerProtocolVersions = new ConcurrentHashMap<>();
    private static volatile P2pTransferListener activeListener = null;
    private static volatile File activeCacheDir = null;

    public static Integer getPeerProtocolVersion(Connection conn) {
        return conn != null ? peerProtocolVersions.get(conn) : null;
    }

    /** First active connection (kept for backward compatibility). */
    public static Connection getCurrent() {
        return connections.isEmpty() ? null : connections.get(0);
    }

    public static void setCurrent(Connection value) {
        connections.clear();
        if (value != null) {
            connections.add(value);
        }
    }

    public static int connectedCount() {
        return connections.size();
    }

    public static boolean isConnected() {
        return !connections.isEmpty();
    }

    public static void attachConnection(Connection conn, Object transportRef, Context appContext) {
        if (conn == null) return;
        if (!connections.isEmpty()) {
            if (activeTransportRef != null && activeTransportRef != transportRef) {
                closeAll();
            } else {
                closeConnectionsOnly();
            }
        }
        activeTransportRef = transportRef;
        if (appContext != null) {
            activeCacheDir = appContext.getCacheDir();
        }
        addConnection(conn);
    }

    public static void recordLog(String message) {
        if (message == null) return;
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        logHistory.add("[" + ts + "] " + message);
        while (logHistory.size() > 500) {
            logHistory.remove(0);
        }
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            return String.format(Locale.US, "%.1f KB", kb);
        }
        double mb = kb / 1024.0;
        return String.format(Locale.US, "%.2f MB", mb);
    }

    public static void attach(Context context, P2pTransferListener listener) {
        activeListener = listener;
        activeCacheDir = context.getApplicationContext().getCacheDir();
        for (Connection conn : connections) {
            startReaderIfNeeded(conn);
        }
    }

    public static void addConnection(Connection conn) {
        if (conn == null) return;
        // Strictly 1-to-1: close any existing peer connection before attaching the new one
        if (!connections.isEmpty()) {
            closeAll();
        }
        resetTransferStats();
        connections.add(conn);
        notifyPeerCountChanged(connections.size());
        startReaderIfNeeded(conn);
    }

    public static void detachListener() {
        activeListener = null;
    }

    private static void notifyPeerCountChanged(int count) {
        MAIN.post(() -> {
            P2pTransferListener al = activeListener;
            if (al != null) {
                al.onPeerCountChanged(count);
            }
            for (P2pTransferListener l : listeners) {
                l.onPeerCountChanged(count);
            }
        });
    }

    private static void startReaderIfNeeded(Connection conn) {
        if (!activeReaders.add(conn)) {
            return;
        }
        Thread t = new Thread(() -> {
            String closeReason = "Connection closed";
            boolean helloSent = false;
            try {
                try {
                    FormBatch.sendHello(conn.getOutput(), FormBatch.PROTOCOL_VERSION);
                    helloSent = true;
                } catch (Exception ignored) {
                }
                DataInputStream dis = new DataInputStream(conn.getInput());
                while (!Thread.currentThread().isInterrupted()) {
                    File cacheDir = activeCacheDir;
                    FormBatch.Message msg = FormBatch.readNext(
                            dis,
                            cacheDir,
                            total -> MAIN.post(() -> {
                                P2pTransferListener al = activeListener;
                                if (al != null) al.onIncomingZipStarted(total);
                                for (P2pTransferListener l : listeners) l.onIncomingZipStarted(total);
                            }),
                            (received, total) -> MAIN.post(() -> {
                                P2pTransferListener al = activeListener;
                                if (al != null) al.onIncomingZipProgress(received, total);
                                for (P2pTransferListener l : listeners) l.onIncomingZipProgress(received, total);
                            }),
                            statusText -> MAIN.post(() -> {
                                P2pTransferListener al = activeListener;
                                if (al != null) al.onIncomingImportStatus(statusText);
                                for (P2pTransferListener l : listeners) l.onIncomingImportStatus(statusText);
                            })
                    );
                    if (msg == null) {
                        if (helloSent && !peerProtocolVersions.containsKey(conn)) {
                            closeReason = "Peer is running an older incompatible version. Please update Reveal on both phones.";
                        }
                        break;
                    }
                    if (msg instanceof FormBatch.Message.Hello) {
                        int peerVersion = ((FormBatch.Message.Hello) msg).protocolVersion;
                        peerProtocolVersions.put(conn, peerVersion);
                    } else if (msg instanceof FormBatch.Message.Manifest) {
                        String json = ((FormBatch.Message.Manifest) msg).json;
                        P2pSyncCoordinator.onRemoteManifestReceived(conn, json, RevealApplication.getInstance());
                        MAIN.post(() -> {
                            P2pTransferListener al = activeListener;
                            if (al != null) al.onManifestReceived(conn, json);
                            for (P2pTransferListener l : listeners) l.onManifestReceived(conn, json);
                        });
                    } else if (msg instanceof FormBatch.Message.ConflictDecision) {
                        String json = ((FormBatch.Message.ConflictDecision) msg).json;
                        P2pSyncCoordinator.onRemoteConflictDecisionsReceived(conn, json, RevealApplication.getInstance());
                    } else if (msg instanceof FormBatch.Message.Done) {
                        P2pSyncCoordinator.onRemoteDoneReceived();
                        MAIN.post(() -> {
                            P2pTransferListener al = activeListener;
                            if (al != null) al.onDoneReceived(conn);
                            for (P2pTransferListener l : listeners) l.onDoneReceived(conn);
                        });
                    } else if (msg instanceof FormBatch.Message.Ack) {
                        int count = ((FormBatch.Message.Ack) msg).count;
                        P2pSyncCoordinator.onRemoteAckReceived(conn, count);
                        MAIN.post(() -> {
                            P2pTransferListener al = activeListener;
                            if (al != null) al.onAckReceived(count);
                            for (P2pTransferListener l : listeners) l.onAckReceived(count);
                        });
                    } else if (msg instanceof FormBatch.Message.Batch) {
                        FormBatch.Message.Batch batch = (FormBatch.Message.Batch) msg;
                        hasReceivedFormsSuccessfully = true;
                        lastReceivedFormsCount = batch.savedToDbCount;
                        lastProgressPct = 100;
                        lastBytesText = formatBytes(batch.bytes) + " / " + formatBytes(batch.bytes);
                        try {
                            FormBatch.sendAck(conn.getOutput(), batch.savedToDbCount);
                        } catch (Exception ignored) {
                        }
                        P2pSyncCoordinator.onBatchReceived(batch);
                        MAIN.post(() -> {
                            P2pTransferListener al = activeListener;
                            if (al != null) al.onIncomingBatchComplete(batch);
                            for (P2pTransferListener l : listeners) l.onIncomingBatchComplete(batch);
                        });
                    }
                }
            } catch (EOFException eof) {
                if (helloSent && !peerProtocolVersions.containsKey(conn)) {
                    closeReason = "Peer is running an older incompatible version. Please update Reveal on both phones.";
                } else {
                    closeReason = conn.getPeerName() + " disconnected";
                }
            } catch (OutOfMemoryError oom) {
                closeReason = "Not enough memory on this device to process this transfer.";
            } catch (Exception e) {
                closeReason = e.getMessage() != null ? e.getMessage() : "Connection lost";
            } finally {
                peerProtocolVersions.remove(conn);
                activeReaders.remove(conn);
                connections.remove(conn);
                conn.close();
                String finalReason = closeReason;
                if (connections.isEmpty()) {
                    P2pSyncCoordinator.onConnectionLost(finalReason);
                }
                MAIN.post(() -> {
                    int count = connections.size();
                    P2pTransferListener al = activeListener;
                    if (al != null) {
                        al.onPeerCountChanged(count);
                        if (count == 0) al.onConnectionClosed(finalReason);
                    }
                    for (P2pTransferListener l : listeners) {
                        l.onPeerCountChanged(count);
                        if (count == 0) l.onConnectionClosed(finalReason);
                    }
                });
            }
        }, "p2p-reader-" + conn.getPeerName());
        t.start();
    }

    private static void closeConnectionsOnly() {
        for (Connection conn : connections) {
            try {
                conn.close();
            } catch (Exception ignored) {
            }
        }
        connections.clear();
        activeReaders.clear();
        peerProtocolVersions.clear();
    }

    public static void closeAll() {
        closeConnectionsOnly();
        releaseActiveTransport();
    }

    public static void releaseActiveTransport() {
        Object ref = activeTransportRef;
        activeTransportRef = null;
        if (ref instanceof HotspotHost) {
            ((HotspotHost) ref).stop();
        } else if (ref instanceof HotspotClient) {
            ((HotspotClient) ref).release();
        } else if (ref instanceof BluetoothHost) {
            ((BluetoothHost) ref).stop();
        } else if (ref instanceof BluetoothClient) {
            ((BluetoothClient) ref).stopDiscovery();
        }
    }

    /** Resets per-transfer UI stats, entity counts, and log history for a fresh session. */
    public static void resetTransferStats() {
        lastSentEntityCounts = Collections.emptyMap();
        lastReceivedEntityCounts = Collections.emptyMap();
        lastReceivedPreviewLines = Collections.emptyList();
        lastStateTitle = "Connected & Ready";
        lastZipConfirmation = "";
        lastProgressPct = 0;
        lastBytesText = "0 B / 0 B";
        hasReceivedFormsSuccessfully = false;
        lastReceivedFormsCount = 0;
        logHistory.clear();
    }

    public static void clear() {
        closeAll();
        peerProtocolVersions.clear();
        activeListener = null;
        listeners.clear();
        isHost = false;
        syncDirection = SyncDirection.TWO_WAY;
        pendingFormsToSend = Collections.emptyList();
        pendingSyncBundle = null;
        resetTransferStats();
    }
}
