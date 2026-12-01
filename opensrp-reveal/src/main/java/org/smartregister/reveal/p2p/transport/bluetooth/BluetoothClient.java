package org.smartregister.reveal.p2p.transport.bluetooth;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;

import org.smartregister.reveal.p2p.transport.Connection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class BluetoothClient {

    public interface OnConnectedCallback {
        void onConnected(Connection connection);
    }

    public interface OnErrorCallback {
        void onError(String message);
    }

    public interface OnStatusCallback {
        void onStatus(String status);
    }

    public interface OnDeviceFoundCallback {
        void onDeviceFound(BluetoothDevice device);
    }

    public interface OnDiscoveryFinishedCallback {
        void onDiscoveryFinished();
    }

    private final Context ctx;
    private final BluetoothAdapter adapter;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile BroadcastReceiver receiver;

    public BluetoothClient(Context context) {
        this.ctx = context.getApplicationContext();
        this.adapter = BluetoothAdapter.getDefaultAdapter();
    }

    @SuppressLint("MissingPermission")
    public List<BluetoothDevice> getPairedDevices() {
        if (adapter == null || adapter.getBondedDevices() == null) {
            return Collections.emptyList();
        }
        return new ArrayList<>(adapter.getBondedDevices());
    }

    public void connect(
            String deviceName,
            String uuidStr,
            OnStatusCallback onStatus,
            OnConnectedCallback onConnected,
            OnErrorCallback onError
    ) {
        UUID uuid = UUID.fromString(uuidStr);
        if (onStatus != null) {
            onStatus.onStatus("Connecting to " + deviceName + "...");
        }
        connectByNameOrScan(deviceName, uuid, onConnected, onError);
    }

    public void discoverDevices(
            OnDeviceFoundCallback onDeviceFound,
            OnDiscoveryFinishedCallback onDiscoveryFinished,
            OnErrorCallback onError
    ) {
        startDeviceScan(onDeviceFound, onDiscoveryFinished, onError);
    }

    public void connectToDevice(
            BluetoothDevice device,
            OnStatusCallback onStatus,
            OnConnectedCallback onConnected,
            OnErrorCallback onError
    ) {
        if (onStatus != null) {
            onStatus.onStatus("Connecting to device...");
        }
        connectDevice(device, BluetoothHost.SERVICE_UUID, onConnected, onError);
    }

    public void cancel() {
        stopDiscovery();
    }

    @SuppressLint("MissingPermission")
    public void connectByNameOrScan(
            String targetName,
            UUID uuid,
            OnConnectedCallback onConnected,
            OnErrorCallback onError
    ) {
        if (adapter == null || !adapter.isEnabled()) {
            onError.onError("Bluetooth is off. Turn on Bluetooth and try again.");
            return;
        }

        if (adapter.getBondedDevices() != null) {
            for (BluetoothDevice dev : adapter.getBondedDevices()) {
                if (targetName.equals(dev.getName())) {
                    connectDevice(dev, uuid, onConnected, onError);
                    return;
                }
            }
        }

        final boolean[] found = {false};
        BroadcastReceiver br = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                String action = intent.getAction();
                if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                    BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    if (dev != null && targetName.equals(dev.getName()) && !found[0]) {
                        found[0] = true;
                        stopDiscovery();
                        connectDevice(dev, uuid, onConnected, onError);
                    }
                } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                    stopDiscovery();
                    if (!found[0]) {
                        onError.onError("Could not find \"" + targetName + "\". Make sure the other phone is visible / paired.");
                    }
                }
            }
        };
        receiver = br;

        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        ctx.registerReceiver(br, filter);
        adapter.startDiscovery();
    }

    @SuppressLint("MissingPermission")
    public void startDeviceScan(
            OnDeviceFoundCallback onDeviceFound,
            OnDiscoveryFinishedCallback onFinished,
            OnErrorCallback onError
    ) {
        if (adapter == null || !adapter.isEnabled()) {
            onError.onError("Bluetooth is off. Turn on Bluetooth and try again.");
            return;
        }
        stopDiscovery();

        if (adapter.getBondedDevices() != null) {
            for (BluetoothDevice dev : adapter.getBondedDevices()) {
                onDeviceFound.onDeviceFound(dev);
            }
        }

        BroadcastReceiver br = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                String action = intent.getAction();
                if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                    BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    if (dev != null) {
                        onDeviceFound.onDeviceFound(dev);
                    }
                } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                    stopDiscovery();
                    onFinished.onDiscoveryFinished();
                }
            }
        };
        receiver = br;

        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        ctx.registerReceiver(br, filter);
        adapter.startDiscovery();
    }

    @SuppressLint("MissingPermission")
    public void connectDevice(
            BluetoothDevice device,
            UUID uuid,
            OnConnectedCallback onConnected,
            OnErrorCallback onError
    ) {
        stopDiscovery();
        new Thread(() -> {
            try {
                if (adapter != null) {
                    adapter.cancelDiscovery();
                }
                BluetoothSocket socket = device.createRfcommSocketToServiceRecord(uuid);
                socket.connect();
                String peerName = device.getName() != null ? device.getName() : "Bluetooth Peer";
                Connection conn = new Connection(
                        socket.getInputStream(),
                        socket.getOutputStream(),
                        peerName,
                        () -> {
                            try {
                                socket.close();
                            } catch (Exception ignored) {
                            }
                        }
                );
                main.post(() -> onConnected.onConnected(conn));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "Unknown Bluetooth error";
                main.post(() -> onError.onError("Bluetooth connect failed: " + msg));
            }
        }, "bt-connect").start();
    }

    @SuppressLint("MissingPermission")
    public void stopDiscovery() {
        try {
            if (adapter != null) {
                adapter.cancelDiscovery();
            }
        } catch (Exception ignored) {
        }
        BroadcastReceiver br = receiver;
        if (br != null) {
            try {
                ctx.unregisterReceiver(br);
            } catch (Exception ignored) {
            }
        }
        receiver = null;
    }
}
