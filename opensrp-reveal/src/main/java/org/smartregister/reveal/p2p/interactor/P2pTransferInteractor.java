package org.smartregister.reveal.p2p.interactor;

import android.content.Context;

import org.smartregister.reveal.p2p.contract.P2pTransferContract;
import org.smartregister.reveal.p2p.sync.P2pSyncCoordinator;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;
import org.smartregister.reveal.p2p.transport.P2pTransferListener;

public class P2pTransferInteractor implements P2pTransferContract.Interactor {

    @Override
    public void registerListeners(
            P2pTransferListener transferListener,
            P2pSyncCoordinator.SyncCallback syncCallback
    ) {
        ConnectionHolder.listeners.add(transferListener);
        P2pSyncCoordinator.registerCallback(syncCallback);
    }

    @Override
    public void unregisterListeners(
            P2pTransferListener transferListener,
            P2pSyncCoordinator.SyncCallback syncCallback
    ) {
        ConnectionHolder.listeners.remove(transferListener);
        P2pSyncCoordinator.unregisterCallback(syncCallback);
    }

    @Override
    public void startTwoWaySync(Context context) {
        P2pSyncCoordinator.startSync(context);
    }

    @Override
    public boolean isSyncRunning() {
        return P2pSyncCoordinator.isRunning();
    }

    @Override
    public int getConnectedCount() {
        return ConnectionHolder.connectedCount();
    }

    @Override
    public String formatBytes(long bytes) {
        return ConnectionHolder.formatBytes(bytes);
    }

    @Override
    public void onDestroy() {
        // No-op: P2pSyncCoordinator lives across configuration changes
    }
}
