package org.smartregister.reveal.p2p.sync;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.smartregister.reveal.p2p.transport.Connection;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;
import org.smartregister.reveal.p2p.transport.FormBatch;
import timber.log.Timber;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class P2pSyncCoordinator {

    public interface SyncCallback {
        void onSyncStep(String stepText);
        void onSyncProgress(long sent, long total);
        void onConflictsDetected(List<P2pConflictItem> conflicts, OnConflictsResolvedListener onResolved);
        void onSyncComplete(P2pSyncSummary summary);
        void onSyncError(String errorText);
    }

    public interface OnConflictsResolvedListener {
        void onResolved(List<P2pConflictItem> resolvedList);
    }

    public static volatile Map<String, P2pSyncMetaItem> lastLocalManifest = Collections.emptyMap();
    public static volatile Map<String, P2pSyncMetaItem> lastRemoteManifest = Collections.emptyMap();
    public static volatile P2pSyncPlanner.SyncPlan lastPlan = null;
    public static volatile P2pSyncSummary lastSummary = null;
    public static volatile List<P2pConflictItem> resolvedConflicts = Collections.emptyList();

    private static final AtomicBoolean isSyncRunning = new AtomicBoolean(false);
    private static final Object sessionLock = new Object();

    private static volatile boolean hasLocalStartedSync = false;
    private static volatile boolean localManifestReady = false;
    private static volatile boolean localSendCompleted = false;
    private static volatile boolean remoteSendCompleted = false;

    private static final ConcurrentHashMap<Connection, String> pendingRemoteManifests = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Connection, CountDownLatch> pendingAcks = new ConcurrentHashMap<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Set<SyncCallback> activeCallbacks = ConcurrentHashMap.newKeySet();

    private static volatile List<P2pConflictItem> pendingConflictItems = null;
    private static volatile OnConflictsResolvedListener pendingConflictListener = null;

    private P2pSyncCoordinator() {}

    public static void registerCallback(SyncCallback cb) {
        if (cb == null) return;
        activeCallbacks.add(cb);
        final List<P2pConflictItem> pending = pendingConflictItems;
        final OnConflictsResolvedListener listener = pendingConflictListener;
        if (pending != null && listener != null) {
            pendingConflictItems = null;
            pendingConflictListener = null;
            main.post(() -> cb.onConflictsDetected(pending, listener));
        }
    }

    public static void unregisterCallback(SyncCallback cb) {
        activeCallbacks.remove(cb);
    }

    public static boolean isRunning() {
        return isSyncRunning.get();
    }

    public static void startSync(final Context context) {
        final List<Connection> targets = new ArrayList<>(ConnectionHolder.connections);
        if (targets.isEmpty()) {
            notifyError("No connected peer device to sync with.");
            return;
        }
        if (!isSyncRunning.compareAndSet(false, true)) {
            Timber.tag("P2pSyncCoordinator").d("Sync is already running");
            return;
        }

        synchronized (sessionLock) {
            resolvedConflicts = Collections.emptyList();
            lastPlan = null;
            hasLocalStartedSync = true;
            localManifestReady = false;
            localSendCompleted = false;
            remoteSendCompleted = false;
            ConnectionHolder.lastSentEntityCounts = Collections.emptyMap();
            ConnectionHolder.lastReceivedEntityCounts = Collections.emptyMap();
            ConnectionHolder.lastReceivedPreviewLines = Collections.emptyList();
        }

        new Thread(() -> {
            try {
                for (Connection conn : targets) {
                    Integer peerVer = ConnectionHolder.getPeerProtocolVersion(conn);
                    if (peerVer != null && peerVer != FormBatch.PROTOCOL_VERSION) {
                        resetSessionFlags();
                        notifyError("Incompatible app version on " + conn.getPeerName() + ". Please update Reveal on both phones.");
                        return;
                    }
                }

                notifyStep("Scanning local database & checking server versions...");
                ConnectionHolder.recordLog("→ Scanning local database for non-HDSS entities...");

                Map<String, P2pSyncMetaItem> localManifest = P2pSyncRepository.generateLocalManifest();
                synchronized (sessionLock) {
                    lastLocalManifest = localManifest;
                    localManifestReady = true;
                }
                ConnectionHolder.recordLog("✓ Local manifest generated: " + localManifest.size() + " entity/entities tracked");

                String modeTag = (ConnectionHolder.isHost
                        && ConnectionHolder.syncDirection == ConnectionHolder.SyncDirection.ONE_WAY_SEND)
                        ? "one_way_send"
                        : "two_way";
                String manifestJson = P2pSyncPlanner.serializeManifest(localManifest.values(), modeTag);

                notifyStep("Exchanging manifests with " + targets.size() + " peer(s)...");
                for (Connection conn : targets) {
                    try {
                        ConnectionHolder.recordLog("→ Sending manifest (" + localManifest.size() + " items) to " + conn.getPeerName() + "...");
                        FormBatch.sendManifest(conn.getOutput(), manifestJson);
                    } catch (Exception e) {
                        Timber.tag("P2pSyncCoordinator").w(e, "Failed to send manifest to %s", conn.getPeerName());
                    }
                }

                for (Connection conn : targets) {
                    String queued = pendingRemoteManifests.remove(conn);
                    if (queued != null) {
                        processRemoteManifest(conn, queued, context);
                    }
                }
            } catch (OutOfMemoryError oom) {
                Timber.tag("P2pSyncCoordinator").e(oom, "Out of memory during sync initialization");
                resetSessionFlags();
                notifyError("Not enough memory on this device to prepare sync.");
            } catch (Exception e) {
                Timber.tag("P2pSyncCoordinator").e(e, "Error during sync initialization");
                resetSessionFlags();
                notifyError("Sync initialization failed: " + e.getMessage());
            }
        }, "p2p-sync-coordinator").start();
    }

    public static void onRemoteManifestReceived(final Connection conn, final String manifestJson, final Context context) {
        boolean readyToProcess;
        synchronized (sessionLock) {
            if (!hasLocalStartedSync || !localManifestReady) {
                pendingRemoteManifests.put(conn, manifestJson);
                ConnectionHolder.recordLog("← Received manifest from " + conn.getPeerName() + " (waiting for local sync start)");
                readyToProcess = false;
            } else {
                readyToProcess = true;
            }
        }

        if (!readyToProcess) return;

        new Thread(() -> processRemoteManifest(conn, manifestJson, context), "p2p-plan-executor").start();
    }

    private static void processRemoteManifest(final Connection conn, final String manifestJson, final Context context) {
        try {
            notifyStep("Peer manifest received. Comparing entity presence & versions...");
            Map<String, P2pSyncMetaItem> remoteManifest = P2pSyncPlanner.deserializeManifest(manifestJson);
            lastRemoteManifest = remoteManifest;
            if (!ConnectionHolder.isHost) {
                String hostMode = P2pSyncPlanner.extractManifestMode(manifestJson);
                ConnectionHolder.syncDirection = "one_way_send".equals(hostMode)
                        ? ConnectionHolder.SyncDirection.ONE_WAY_RECEIVE
                        : ConnectionHolder.SyncDirection.TWO_WAY;
            }
            ConnectionHolder.recordLog("← Received manifest from " + conn.getPeerName()
                    + " (" + remoteManifest.size() + " items, mode=" + ConnectionHolder.syncDirection + ")");

            final P2pSyncPlanner.SyncPlan plan = P2pSyncPlanner.plan(lastLocalManifest, remoteManifest);
            P2pSyncPlanner.applyDirectionFilter(plan, ConnectionHolder.syncDirection);
            lastPlan = plan;

            ConnectionHolder.recordLog(
                    "✓ SyncPlan computed: toSend=" + plan.getToSend().size()
                            + ", toReceive=" + plan.getToReceiveIds().size()
                            + ", conflicts=" + plan.getConflicts().size()
                            + ", identical=" + plan.getIdenticalCount()
            );

            if (!plan.getConflicts().isEmpty()) {
                if (!ConnectionHolder.isHost) {
                    notifyStep("⚠️ Found " + plan.getConflicts().size() + " conflicting edit(s). Waiting for your selection...");
                    ConnectionHolder.recordLog("⚠️ You (Receiver) are reviewing " + plan.getConflicts().size() + " conflict(s)...");

                    main.post(() -> {
                        final AtomicBoolean resolvedOnce = new AtomicBoolean(false);
                        OnConflictsResolvedListener resolver = userResolvedList -> {
                            if (!resolvedOnce.compareAndSet(false, true)) return;
                            new Thread(() -> {
                                for (P2pConflictItem item : userResolvedList) {
                                    if (item.getChoice() == P2pConflictItem.ResolutionChoice.PENDING) {
                                        item.setChoice(P2pConflictItem.ResolutionChoice.KEEP_MINE);
                                    }
                                }
                                resolvedConflicts = userResolvedList;
                                try {
                                    JSONArray arr = new JSONArray();
                                    for (P2pConflictItem item : userResolvedList) {
                                        arr.put(item.toJson());
                                    }
                                    FormBatch.sendConflictDecision(conn.getOutput(), arr.toString());
                                    ConnectionHolder.recordLog("→ Sent conflict resolution choices to Host");
                                } catch (Exception e) {
                                    Timber.tag("P2pSyncCoordinator").w(e, "Failed sending conflict decisions to host");
                                }

                                P2pSyncPlanner.applyConflictChoices(plan, userResolvedList, lastLocalManifest);
                                P2pSyncPlanner.applyDirectionFilter(plan, ConnectionHolder.syncDirection);
                                executePlanTransfer(conn, plan, context);
                            }, "p2p-receiver-conflict-resolved").start();
                        };

                        SyncCallback targetCb = activeCallbacks.isEmpty() ? null : activeCallbacks.iterator().next();
                        if (targetCb != null) {
                            targetCb.onConflictsDetected(plan.getConflicts(), resolver);
                        } else {
                            pendingConflictItems = plan.getConflicts();
                            pendingConflictListener = resolver;
                        }
                    });
                } else {
                    notifyStep("⏳ Receiver is reviewing " + plan.getConflicts().size() + " conflicting record(s)...");
                    ConnectionHolder.recordLog("⏳ Waiting for Receiver to choose conflict resolution...");
                }
            } else {
                executePlanTransfer(conn, plan, context);
            }
        } catch (OutOfMemoryError oom) {
            Timber.tag("P2pSyncCoordinator").e(oom, "Out of memory during plan execution");
            resetSessionFlags();
            notifyError("Not enough memory on this device to process peer manifest.");
        } catch (Exception e) {
            Timber.tag("P2pSyncCoordinator").e(e, "Error during plan execution");
            resetSessionFlags();
            notifyError("Plan execution error: " + e.getMessage());
        }
    }

    public static void onRemoteConflictDecisionsReceived(final Connection conn, final String decisionsJson, final Context context) {
        new Thread(() -> {
            try {
                JSONArray arr = new JSONArray(decisionsJson);
                List<P2pConflictItem> hostResolvedList = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    P2pConflictItem item = P2pConflictItem.fromJson(arr.getJSONObject(i));
                    P2pConflictItem.ResolutionChoice invertedChoice;
                    if (item.getChoice() == P2pConflictItem.ResolutionChoice.KEEP_MINE) {
                        invertedChoice = P2pConflictItem.ResolutionChoice.TAKE_THEIRS;
                    } else if (item.getChoice() == P2pConflictItem.ResolutionChoice.TAKE_THEIRS) {
                        invertedChoice = P2pConflictItem.ResolutionChoice.KEEP_MINE;
                    } else {
                        invertedChoice = P2pConflictItem.ResolutionChoice.KEEP_MINE;
                    }
                    item.setChoice(invertedChoice);
                    hostResolvedList.add(item);
                }

                resolvedConflicts = hostResolvedList;
                ConnectionHolder.recordLog("✓ Received Receiver's conflict decisions (" + hostResolvedList.size() + " items)");
                notifyStep("Received conflict decisions from Receiver. Proceeding with transfer...");

                P2pSyncPlanner.SyncPlan plan = lastPlan;
                if (plan != null) {
                    P2pSyncPlanner.applyConflictChoices(plan, hostResolvedList, lastLocalManifest);
                    P2pSyncPlanner.applyDirectionFilter(plan, ConnectionHolder.syncDirection);
                    executePlanTransfer(conn, plan, context);
                }
            } catch (OutOfMemoryError oom) {
                Timber.tag("P2pSyncCoordinator").e(oom, "Out of memory processing conflict decisions on host");
                resetSessionFlags();
                notifyError("Not enough memory on this device during conflict resolution.");
            } catch (Exception e) {
                Timber.tag("P2pSyncCoordinator").e(e, "Error processing conflict decisions on host");
                resetSessionFlags();
                notifyError("Conflict processing error: " + e.getMessage());
            }
        }, "p2p-host-conflict-handler").start();
    }

    private static void executePlanTransfer(final Connection conn, P2pSyncPlanner.SyncPlan plan, Context context) {
        try {
            if (!plan.getToSend().isEmpty()) {
                notifyStep("Packaging " + plan.getToSend().size() + " updates to send to " + conn.getPeerName() + "...");
                ConnectionHolder.recordLog("→ Packing " + plan.getToSend().size() + " item(s) for " + conn.getPeerName() + "...");

                CountDownLatch ackLatch = new CountDownLatch(1);
                pendingAcks.put(conn, ackLatch);
                FormBatch.SendResult sendResult = FormBatch.sendPlannedItemsToAll(
                        context.getApplicationContext(),
                        plan.getToSend(),
                        Collections.singletonList(conn),
                        context.getCacheDir(),
                        step -> {
                            notifyStep(step);
                            ConnectionHolder.recordLog("  • " + step);
                        },
                        (name, bytes) -> ConnectionHolder.recordLog("✓ Outgoing ZIP created: " + name + " (" + ConnectionHolder.formatBytes(bytes) + ")"),
                        (peerIdx, peerTotal, peerName) -> {},
                        P2pSyncCoordinator::notifyProgress
                );
                ConnectionHolder.lastSentEntityCounts = sendResult.sentCounts;
                long bytesSent = sendResult.totalBytes;

                ConnectionHolder.recordLog("✓ Sent " + plan.getToSend().size() + " items (" + ConnectionHolder.formatBytes(bytesSent) + ") to " + conn.getPeerName() + ". Waiting for peer confirmation...");
                notifyStep("Waiting for " + conn.getPeerName() + " to finish saving...");
                boolean acked = ackLatch.await(10, TimeUnit.MINUTES);
                pendingAcks.remove(conn);
                if (!acked) {
                    throw new IllegalStateException("Timed out waiting for " + conn.getPeerName() + " to confirm receipt.");
                }
            } else {
                notifyStep("Local data has 0 updates to send to peer.");
                ConnectionHolder.recordLog("✓ 0 outgoing items to send to " + conn.getPeerName());
                try {
                    FormBatch.sendDone(conn.getOutput());
                } catch (Exception ignored) {}
            }

            localSendCompleted = true;
            checkSyncFinished();
        } catch (OutOfMemoryError oom) {
            Timber.tag("P2pSyncCoordinator").e(oom, "Out of memory during transfer execution");
            resetSessionFlags();
            notifyError("Not enough memory on this device to package or send data.");
        } catch (Exception e) {
            Timber.tag("P2pSyncCoordinator").e(e, "Error during transfer execution");
            resetSessionFlags();
            notifyError("Transfer error: " + e.getMessage());
        }
    }

    public static void onRemoteAckReceived(Connection conn, int savedCount) {
        ConnectionHolder.recordLog("✓ Peer confirmed receipt (" + savedCount + " items saved)");
        if (conn != null) {
            CountDownLatch latch = pendingAcks.remove(conn);
            if (latch != null) {
                latch.countDown();
            }
        } else {
            for (CountDownLatch latch : pendingAcks.values()) {
                latch.countDown();
            }
            pendingAcks.clear();
        }
    }

    public static void onBatchReceived(FormBatch.Message.Batch batch) {
        ConnectionHolder.recordLog("✓ Saved incoming batch: " + batch.savedSummaryText);
        remoteSendCompleted = true;
        checkSyncFinished();
    }

    public static void onRemoteDoneReceived() {
        remoteSendCompleted = true;
        checkSyncFinished();
    }

    public static void onConnectionLost(String reason) {
        if (isSyncRunning.get()) {
            resetSessionFlags();
            notifyError(reason != null && !reason.trim().isEmpty() ? reason : "Connection lost during sync");
        }
    }

    public static void checkSyncFinished() {
        P2pSyncSummary summary;
        synchronized (sessionLock) {
            if (!localSendCompleted || !remoteSendCompleted) return;
            P2pSyncPlanner.SyncPlan plan = lastPlan;
            if (plan == null) return;

            summary = new P2pSyncSummary(
                    new HashMap<>(ConnectionHolder.lastSentEntityCounts),
                    new HashMap<>(ConnectionHolder.lastReceivedEntityCounts),
                    resolvedConflicts,
                    plan.getIdenticalCount(),
                    new ArrayList<>(ConnectionHolder.logHistory)
            );

            lastSummary = summary;
            resetSessionFlagsLocked();
        }

        if (ConnectionHolder.lastReceivedEntityCounts.isEmpty()) {
            notifyComplete(summary);
        } else {
            // Received tasks change visit counts: activity progress is derived data, so it is not
            // transported but recomputed here before the summary is shown.
            final P2pSyncSummary finalSummary = summary;
            new Thread(() -> {
                refreshActivityProgress();
                notifyComplete(finalSummary);
            }, "p2p-activity-progress").start();
        }

        main.postDelayed(() -> {
            if (!isSyncRunning.get()) {
                ConnectionHolder.clear();
            }
        }, 1500L);
    }

    /**
     * Re-evaluates activity progress for every location after a P2P import, the same way a plan
     * sync does. Failures are logged; they must not fail the transfer.
     */
    private static void refreshActivityProgress() {
        try {
            org.smartregister.reveal.util.ActivityProgressEvaluator.clearCache();
            org.smartregister.reveal.application.RevealApplication.getInstance()
                    .getActivityProgressRepository().recomputeAll();
        } catch (Exception e) {
            Timber.tag("P2pSyncCoordinator").w(e, "Unable to refresh activity progress after P2P import");
        }
    }

    private static void resetSessionFlags() {
        synchronized (sessionLock) {
            resetSessionFlagsLocked();
        }
    }

    private static void resetSessionFlagsLocked() {
        isSyncRunning.set(false);
        hasLocalStartedSync = false;
        localManifestReady = false;
        localSendCompleted = false;
        remoteSendCompleted = false;
        lastLocalManifest = Collections.emptyMap();
        lastRemoteManifest = Collections.emptyMap();
        lastPlan = null;
        pendingRemoteManifests.clear();
        for (CountDownLatch latch : pendingAcks.values()) {
            latch.countDown();
        }
        pendingAcks.clear();
        resolvedConflicts = Collections.emptyList();
        pendingConflictItems = null;
        pendingConflictListener = null;
    }

    private static void notifyStep(final String step) {
        main.post(() -> {
            for (SyncCallback cb : activeCallbacks) cb.onSyncStep(step);
        });
    }

    private static void notifyProgress(final long sent, final long total) {
        main.post(() -> {
            for (SyncCallback cb : activeCallbacks) cb.onSyncProgress(sent, total);
        });
    }

    private static void notifyComplete(final P2pSyncSummary summary) {
        main.post(() -> {
            for (SyncCallback cb : activeCallbacks) cb.onSyncComplete(summary);
        });
    }

    private static void notifyError(final String err) {
        main.post(() -> {
            for (SyncCallback cb : activeCallbacks) cb.onSyncError(err);
        });
    }
}
