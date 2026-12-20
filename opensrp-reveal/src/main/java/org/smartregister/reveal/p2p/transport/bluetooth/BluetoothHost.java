package org.smartregister.reveal.p2p.transport.bluetooth;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.smartregister.reveal.p2p.transport.Connection;

import java.util.UUID;

public class BluetoothHost {

    public interface OnConnectedCallback {
        void onConnected(Connection connection);
    }

    public interface OnErrorCallback {
        void onError(String message);
    }

    public static final UUID SERVICE_UUID = UUID.fromString("fa87c0d0-afac-11de-8a39-0800200c9a66");
    private static final String SERVICE_NAME = "RevealP2P";

    public final UUID uuid = SERVICE_UUID;

    private final BluetoothAdapter adapter;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile BluetoothServerSocket serverSocket;
    private volatile boolean stopped = false;

    public BluetoothHost(Context context) {
        this.adapter = BluetoothAdapter.getDefaultAdapter();
    }

    @SuppressLint("MissingPermission")
    public String deviceName() {
        if (adapter != null && adapter.getName() != null && !adapter.getName().isEmpty()) {
            return adapter.getName();
        }
        return "Reveal Phone";
    }

    public void listen(OnConnectedCallback onConnected, OnErrorCallback onError) {
        start(onConnected, onError);
    }

    @SuppressLint("MissingPermission")
    public String start(OnConnectedCallback onConnected, OnErrorCallback onError) {
        if (adapter == null || !adapter.isEnabled()) {
            onError.onError("Bluetooth is off. Turn on Bluetooth and try again.");
            return null;
        }
        String myName = deviceName();

        new Thread(() -> {
            try {
                BluetoothServerSocket ss = adapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID);
                serverSocket = ss;
                BluetoothSocket socket = ss.accept();
                if (stopped) {
                    try {
                        socket.close();
                    } catch (Exception ignored) {
                    }
                    return;
                }
                try {
                    ss.close();
                } catch (Exception ignored) {
                }

                String peerName = (socket.getRemoteDevice() != null && socket.getRemoteDevice().getName() != null)
                        ? socket.getRemoteDevice().getName()
                        : "Bluetooth Peer";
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
                if (!stopped) {
                    String msg = e.getMessage() != null ? e.getMessage() : "Unknown Bluetooth error";
                    main.post(() -> onError.onError("Bluetooth host failed: " + msg));
                }
            }
        }, "bt-accept").start();

        return myName;
    }

    public void stop() {
        stopped = true;
        BluetoothServerSocket ss = serverSocket;
        if (ss != null) {
            try {
                ss.close();
            } catch (Exception ignored) {
            }
        }
    }
}
