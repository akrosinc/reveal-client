package org.smartregister.reveal.p2p.presenter;

import android.content.Context;

import org.smartregister.reveal.p2p.contract.AbstractP2pPresenter;
import org.smartregister.reveal.p2p.contract.P2pTransferContract;
import org.smartregister.reveal.p2p.interactor.P2pTransferInteractor;
import org.smartregister.reveal.p2p.sync.P2pConflictItem;
import org.smartregister.reveal.p2p.sync.P2pSyncCoordinator;
import org.smartregister.reveal.p2p.sync.P2pSyncSummary;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;
import org.smartregister.reveal.p2p.transport.FormBatch;
import org.smartregister.reveal.p2p.transport.P2pTransferListener;

import java.util.ArrayList;
import java.util.List;

public class P2pTransferPresenter extends AbstractP2pPresenter<P2pTransferContract.View>
        implements P2pTransferContract.Presenter, P2pTransferListener, P2pSyncCoordinator.SyncCallback {

    private final P2pTransferContract.Interactor interactor;

    public P2pTransferPresenter() {
        this(new P2pTransferInteractor());
    }

    public P2pTransferPresenter(P2pTransferContract.Interactor interactor) {
        this.interactor = interactor;
    }

    @Override
    public void initialize(boolean autoStart) {
        int connectedCount = interactor.getConnectedCount();
        withView(v -> v.renderInitialState(
                ConnectionHolder.lastStateTitle,
                ConnectionHolder.lastZipConfirmation,
                ConnectionHolder.lastProgressPct,
                ConnectionHolder.lastBytesText,
                ConnectionHolder.hasReceivedFormsSuccessfully,
                ConnectionHolder.lastReceivedFormsCount,
                new ArrayList<>(ConnectionHolder.logHistory),
                connectedCount
        ));
        interactor.registerListeners(this, this);
    }

    @Override
    public void onStartSyncClicked(Context context) {
        if (interactor.isSyncRunning()) {
            withView(v -> v.showToast("Sync is already in progress..."));
            return;
        }
        ConnectionHolder.resetTransferStats();
        withView(v -> {
            v.setStartSyncEnabled(false);
            v.showReceivedDataButton(false, 0);
            v.clearLog();
            v.updateStatus(
                    "Initializing 2-Way Sync...",
                    "Comparing manifests & server versions between devices..."
            );
            v.updateProgress(0, "0 B / 0 B");
            v.appendLog("→ Initiating automated 2-way sync handshake...");
        });
        interactor.startTwoWaySync(context);
    }

    @Override
    public void onPeerCountChanged(int connectedCount) {
        withView(v -> v.updateConnectedDevices(connectedCount));
    }

    @Override
    public void onIncomingZipStarted(long totalBytes) {
        String formatted = interactor.formatBytes(totalBytes);
        withView(v -> {
            v.showReceivedDataButton(false, 0);
            v.updateStatus("Receiving Incoming Updates...", "Receiving data from peer (" + formatted + ")");
            v.updateProgress(0, "0 B / " + formatted);
            v.appendLog("← Incoming data stream: " + formatted);
        });
    }

    @Override
    public void onIncomingZipProgress(long received, long total) {
        int pct = total > 0 ? (int) ((received * 100L) / total) : 0;
        String text = interactor.formatBytes(received) + " / " + interactor.formatBytes(total);
        withView(v -> v.updateProgress(pct, text));
    }

    @Override
    public void onIncomingImportStatus(String statusText) {
        withView(v -> v.updateStatus("Saving Received Data...", statusText));
    }

    @Override
    public void onIncomingBatchComplete(FormBatch.Message.Batch batch) {
        withView(v -> {
            v.updateProgress(100, ConnectionHolder.lastBytesText);
            v.updateStatus("Data Received & Applied!", "✓ Saved to database: " + batch.savedSummaryText);
            v.showReceivedDataButton(true, batch.savedToDbCount);
            v.appendLog("✓ Downloaded & unzipped updates (" + interactor.formatBytes(batch.bytes) + ")");
            v.appendLog("✓ Saved in topological order to database: " + batch.savedSummaryText);
        });
    }

    @Override
    public void onAckReceived(int count) {
        withView(v -> {
            v.updateStatus("Updates Acknowledged by Peer!", "✓ Peer confirmed receipt of " + count + " item(s)");
            v.appendLog("✓ Peer confirmed receipt (" + count + " items saved)!");
        });
    }

    @Override
    public void onConnectionClosed(String reason) {
        withView(v -> {
            v.appendLog("Connection closed: " + reason);
            v.updateConnectedDevices(interactor.getConnectedCount());
            v.setStartSyncEnabled(true);
        });
    }

    @Override
    public void onSyncStep(String stepText) {
        withView(v -> {
            v.updateStatus(ConnectionHolder.lastStateTitle, stepText);
            v.appendLog("• " + stepText);
        });
    }

    @Override
    public void onSyncProgress(long sent, long total) {
        int pct = total > 0 ? (int) ((sent * 100L) / total) : 100;
        String text = interactor.formatBytes(sent) + " / " + interactor.formatBytes(total);
        withView(v -> v.updateProgress(pct, text));
    }

    @Override
    public void onConflictsDetected(
            List<P2pConflictItem> conflicts,
            P2pSyncCoordinator.OnConflictsResolvedListener onResolved
    ) {
        withView(v -> {
            v.updateStatus(
                    "⚠️ Conflict Resolution Required",
                    "Found " + conflicts.size() + " conflicting edit(s). Please choose which version to keep."
            );
            v.appendLog("⚠️ Displaying conflict resolution dialog (" + conflicts.size() + " item(s))...");
            v.showConflictDialog(conflicts, onResolved);
        });
    }

    @Override
    public void onSyncComplete(P2pSyncSummary summary) {
        withView(v -> {
            v.updateProgress(100, ConnectionHolder.lastBytesText);
            v.updateStatus(
                    "✅ Synchronization Complete!",
                    "Sent: " + summary.sentSummaryText() + " • Received: " + summary.receivedSummaryText()
            );
            v.setStartSyncEnabled(true);
            v.appendLog("=====================================");
            v.appendLog("✓ Synchronization complete!");
            v.appendLog("  Sent: " + summary.sentSummaryText());
            v.appendLog("  Received: " + summary.receivedSummaryText());
            if (!summary.getConflictsResolved().isEmpty()) {
                v.appendLog("  Conflicts resolved by user: " + summary.getConflictsResolved().size());
            }
            if (summary.getIdenticalSkipped() > 0) {
                v.appendLog("  Already in sync: " + summary.getIdenticalSkipped() + " items skipped");
            }
            v.appendLog("=====================================");
            v.showSyncSummaryDialog(summary);
        });
    }

    @Override
    public void onSyncError(String errorText) {
        withView(v -> {
            v.setStartSyncEnabled(true);
            v.updateStatus("Sync Failed", errorText);
            v.appendLog("✗ Sync error: " + errorText);
            v.showToast(errorText);
        });
    }

    @Override
    public void onDestroy() {
        interactor.unregisterListeners(this, this);
        interactor.onDestroy();
        super.onDestroy();
    }
}
