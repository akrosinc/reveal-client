package org.smartregister.reveal.p2p.contract;

import android.content.Context;

import org.smartregister.reveal.p2p.sync.P2pConflictItem;
import org.smartregister.reveal.p2p.sync.P2pSyncCoordinator;
import org.smartregister.reveal.p2p.sync.P2pSyncSummary;
import org.smartregister.reveal.p2p.transport.P2pTransferListener;

import java.util.List;

public interface P2pTransferContract {

    interface View extends BaseP2pContract.BaseView {
        void renderInitialState(
                String stateTitle,
                String zipConfirmation,
                int progressPct,
                String bytesText,
                boolean hasReceivedForms,
                int receivedFormsCount,
                List<String> logHistory,
                int connectedCount
        );

        void updateConnectedDevices(int connectedCount);

        void setStartSyncEnabled(boolean enabled);

        void updateStatus(String title, String subtitle);

        void updateProgress(int percent, String bytesText);

        void showReceivedDataButton(boolean visible, int count);

        void appendLog(String line);

        void clearLog();

        void showConflictDialog(
                List<P2pConflictItem> conflicts,
                P2pSyncCoordinator.OnConflictsResolvedListener onResolved
        );

        void showSyncSummaryDialog(P2pSyncSummary summary);
    }

    interface Presenter extends BaseP2pContract.BasePresenter<View> {
        void initialize(boolean autoStart);

        void onStartSyncClicked(Context context);
    }

    interface Interactor extends BaseP2pContract.BaseInteractor {
        void registerListeners(
                P2pTransferListener transferListener,
                P2pSyncCoordinator.SyncCallback syncCallback
        );

        void unregisterListeners(
                P2pTransferListener transferListener,
                P2pSyncCoordinator.SyncCallback syncCallback
        );

        void startTwoWaySync(Context context);

        boolean isSyncRunning();

        int getConnectedCount();

        String formatBytes(long bytes);
    }
}
