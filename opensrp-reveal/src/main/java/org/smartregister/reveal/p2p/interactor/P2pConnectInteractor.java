package org.smartregister.reveal.p2p.interactor;

import android.bluetooth.BluetoothDevice;
import android.content.Context;

import org.smartregister.reveal.p2p.contract.P2pConnectContract;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;
import org.smartregister.reveal.p2p.transport.P2pTransferListener;
import org.smartregister.reveal.p2p.transport.bluetooth.BluetoothClient;
import org.smartregister.reveal.p2p.transport.bluetooth.BluetoothHost;
import org.smartregister.reveal.p2p.transport.hotspot.HotspotClient;
import org.smartregister.reveal.p2p.transport.hotspot.HotspotHost;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

public class P2pConnectInteractor implements P2pConnectContract.Interactor {

    private HotspotHost host;
    private HotspotClient client;
    private BluetoothHost btHost;
    private BluetoothClient btClient;

    @Override
    public void registerListener(P2pTransferListener listener) {
        ConnectionHolder.listeners.add(listener);
    }

    @Override
    public void unregisterListener(P2pTransferListener listener) {
        ConnectionHolder.listeners.remove(listener);
    }

    @Override
    public void setHostRole(boolean isHost) {
        ConnectionHolder.isHost = isHost;
    }

    @Override
    public int getConnectedCount() {
        return ConnectionHolder.connectedCount();
    }

    @Override
    public boolean isConnected() {
        return ConnectionHolder.isConnected();
    }

    @Override
    public void startHotspotHost(
            Context context,
            P2pConnectContract.HotspotReadyCallback onReady,
            P2pConnectContract.PeerConnectedCallback onPeerConnected,
            P2pConnectContract.ErrorCallback onError
    ) {
        HotspotHost h = new HotspotHost(context);
        this.host = h;
        h.start(
                onReady::onReady,
                conn -> {
                    ConnectionHolder.attachConnection(conn, h, context.getApplicationContext());
                    onPeerConnected.onPeerConnected(1);
                },
                onError::onError
        );
    }

    @Override
    public void joinHotspot(
            Context context,
            String ssid,
            String pass,
            int port,
            P2pConnectContract.ConnectedCallback onConnected,
            P2pConnectContract.ErrorCallback onError
    ) {
        HotspotClient c = new HotspotClient(context);
        this.client = c;
        c.connect(
                ssid,
                pass,
                port,
                conn -> {
                    ConnectionHolder.attachConnection(conn, c, context.getApplicationContext());
                    onConnected.onConnected();
                },
                onError::onError
        );
    }

    @Override
    public void startBluetoothHost(
            Context context,
            P2pConnectContract.BluetoothReadyCallback onReady,
            P2pConnectContract.ConnectedCallback onConnected,
            P2pConnectContract.ErrorCallback onError
    ) {
        BluetoothHost h = new BluetoothHost(context);
        this.btHost = h;
        onReady.onReady(h.deviceName(), h.uuid.toString());
        h.listen(
                conn -> {
                    ConnectionHolder.attachConnection(conn, h, context.getApplicationContext());
                    onConnected.onConnected();
                },
                onError::onError
        );
    }

    @Override
    public void joinBluetooth(
            Context context,
            String deviceName,
            String uuid,
            P2pConnectContract.StatusCallback onStatus,
            P2pConnectContract.ConnectedCallback onConnected,
            P2pConnectContract.ErrorCallback onError
    ) {
        BluetoothClient c = new BluetoothClient(context);
        this.btClient = c;
        c.connect(
                deviceName,
                uuid,
                onStatus::onStatus,
                conn -> {
                    ConnectionHolder.attachConnection(conn, c, context.getApplicationContext());
                    onConnected.onConnected();
                },
                onError::onError
        );
    }

    @Override
    public void discoverBluetoothDevices(
            Context context,
            P2pConnectContract.DevicesUpdatedCallback onDevicesUpdated,
            P2pConnectContract.DiscoveryFinishedCallback onFinished,
            P2pConnectContract.ErrorCallback onError
    ) {
        BluetoothClient c = new BluetoothClient(context);
        this.btClient = c;
        Map<String, BluetoothDevice> found = new LinkedHashMap<>();
        for (BluetoothDevice d : c.getPairedDevices()) {
            found.put(d.getAddress(), d);
        }
        onDevicesUpdated.onDevicesUpdated(new ArrayList<>(found.values()));

        c.discoverDevices(
                d -> {
                    found.put(d.getAddress(), d);
                    onDevicesUpdated.onDevicesUpdated(new ArrayList<>(found.values()));
                },
                onFinished::onFinished,
                onError::onError
        );
    }

    @Override
    public void connectBluetoothDevice(
            Context context,
            BluetoothDevice device,
            P2pConnectContract.StatusCallback onStatus,
            P2pConnectContract.ConnectedCallback onConnected,
            P2pConnectContract.ErrorCallback onError
    ) {
        BluetoothClient c = this.btClient != null ? this.btClient : new BluetoothClient(context);
        this.btClient = c;
        c.connectToDevice(
                device,
                onStatus::onStatus,
                conn -> {
                    ConnectionHolder.attachConnection(conn, c, context.getApplicationContext());
                    onConnected.onConnected();
                },
                onError::onError
        );
    }

    @Override
    public void stopTransportsIfDisconnected() {
        if (!ConnectionHolder.isConnected()) {
            if (host != null) host.stop();
            if (client != null) client.release();
            if (btHost != null) btHost.stop();
            if (btClient != null) btClient.cancel();
        }
    }

    @Override
    public void onDestroy() {
        stopTransportsIfDisconnected();
    }
}
