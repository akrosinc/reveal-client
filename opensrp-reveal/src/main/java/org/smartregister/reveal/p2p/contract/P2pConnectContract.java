package org.smartregister.reveal.p2p.contract;

import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.graphics.Bitmap;

import org.smartregister.reveal.p2p.transport.P2pTransferListener;

import java.util.List;

public interface P2pConnectContract {

    interface HotspotReadyCallback {
        void onReady(String ssid, String pass, int port);
    }

    interface PeerConnectedCallback {
        void onPeerConnected(int count);
    }

    interface BluetoothReadyCallback {
        void onReady(String deviceName, String uuid);
    }

    interface ConnectedCallback {
        void onConnected();
    }

    interface StatusCallback {
        void onStatus(String status);
    }

    interface ErrorCallback {
        void onError(String error);
    }

    interface DevicesUpdatedCallback {
        void onDevicesUpdated(List<BluetoothDevice> devices);
    }

    interface DiscoveryFinishedCallback {
        void onFinished();
    }

    interface View extends BaseP2pContract.BaseView {
        void showTitle(String title);

        void showStatus(String status);

        void showDetails(String details);

        void showQrBitmap(Bitmap bitmap);

        void hideQr();

        void updateHostConnectedUi(int count);

        void launchQrScanner(String prompt);

        void launchBluetoothDiscoverable();

        boolean isBluetoothEnabled();

        void launchBluetoothEnablePrompt();

        void showManualBluetoothDevices(List<BluetoothDevice> devices);

        void navigateToTransfer(boolean autoStartSync);

        void finishScreen();
    }

    interface Presenter extends BaseP2pContract.BasePresenter<View> {
        void startMode(Context context, String mode);

        void onBluetoothDiscoverableResult(Context context, boolean granted);

        void onBluetoothEnableResult(Context context, boolean enabled);

        void onManualDeviceSelected(Context context, BluetoothDevice device);

        void onQrScanned(Context context, String qrContents);

        void onContinueHostClicked();
    }

    interface Interactor extends BaseP2pContract.BaseInteractor {
        void registerListener(P2pTransferListener listener);

        void unregisterListener(P2pTransferListener listener);

        void setHostRole(boolean isHost);

        int getConnectedCount();

        boolean isConnected();

        void startHotspotHost(
                Context context,
                HotspotReadyCallback onReady,
                PeerConnectedCallback onPeerConnected,
                ErrorCallback onError
        );

        void joinHotspot(
                Context context,
                String ssid,
                String pass,
                int port,
                ConnectedCallback onConnected,
                ErrorCallback onError
        );

        void startBluetoothHost(
                Context context,
                BluetoothReadyCallback onReady,
                ConnectedCallback onConnected,
                ErrorCallback onError
        );

        void joinBluetooth(
                Context context,
                String deviceName,
                String uuid,
                StatusCallback onStatus,
                ConnectedCallback onConnected,
                ErrorCallback onError
        );

        void discoverBluetoothDevices(
                Context context,
                DevicesUpdatedCallback onDevicesUpdated,
                DiscoveryFinishedCallback onFinished,
                ErrorCallback onError
        );

        void connectBluetoothDevice(
                Context context,
                BluetoothDevice device,
                StatusCallback onStatus,
                ConnectedCallback onConnected,
                ErrorCallback onError
        );

        void stopTransportsIfDisconnected();
    }
}
