package org.smartregister.reveal.p2p.transport.hotspot;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.wifi.SoftApConfiguration;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.smartregister.reveal.p2p.transport.Connection;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;

public class HotspotHost {

    public interface OnReadyCallback {
        void onReady(String ssid, String pass, int port);
    }

    public interface OnConnectedCallback {
        void onConnected(Connection connection);
    }

    public interface OnErrorCallback {
        void onError(String message);
    }

    private static volatile WifiManager.LocalOnlyHotspotReservation activeReservation = null;
    private static volatile ServerSocket activeServer = null;
    private static volatile String activeSsid = "";
    private static volatile String activePass = "";

    private final Context ctx;
    private final int port;
    private final WifiManager wifi;
    private final Handler main = new Handler(Looper.getMainLooper());

    private volatile boolean stopped = false;

    public HotspotHost(Context context) {
        this(context, 8988);
    }

    public HotspotHost(Context context, int port) {
        this.ctx = context.getApplicationContext();
        this.port = port;
        this.wifi = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
    }

    /**
     * Starts (or reuses) the local Wi-Fi Hotspot and accepts MULTIPLE client connections
     * in a loop so several phones can scan the same QR code and connect simultaneously.
     */
    @SuppressLint("MissingPermission")
    public void start(OnReadyCallback onReady, OnConnectedCallback onConnected, OnErrorCallback onError) {
        if (activeReservation != null) {
            stop();
            stopped = false;
        }

        try {
            wifi.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override
                public void onStarted(WifiManager.LocalOnlyHotspotReservation res) {
                    activeReservation = res;
                    String ssid;
                    String pass;
                    if (Build.VERSION.SDK_INT >= 30) {
                        SoftApConfiguration cfg = res.getSoftApConfiguration();
                        ssid = cfg != null && cfg.getSsid() != null ? cfg.getSsid() : "";
                        pass = cfg != null && cfg.getPassphrase() != null ? cfg.getPassphrase() : "";
                    } else {
                        @SuppressWarnings("deprecation")
                        WifiConfiguration cfg = res.getWifiConfiguration();
                        ssid = cfg != null && cfg.SSID != null ? stripQuotes(cfg.SSID) : "";
                        pass = cfg != null && cfg.preSharedKey != null ? stripQuotes(cfg.preSharedKey) : "";
                    }
                    activeSsid = ssid;
                    activePass = pass;
                    openMultiClientServer(onConnected, onError);
                    String finalSsid = ssid;
                    String finalPass = pass;
                    main.post(() -> onReady.onReady(finalSsid, finalPass, port));
                }

                @Override
                public void onStopped() {
                    activeReservation = null;
                    activeSsid = "";
                    activePass = "";
                }

                @Override
                public void onFailed(int reason) {
                    if (!activeSsid.trim().isEmpty()) {
                        openMultiClientServer(onConnected, onError);
                        main.post(() -> onReady.onReady(activeSsid, activePass, port));
                    } else {
                        main.post(() -> onError.onError(
                                "Hotspot failed (code " + reason + "). Turn off your own hotspot/tethering and try again."));
                    }
                }
            }, main);
        } catch (Exception e) {
            onError.onError("Cannot start hotspot: " + e.getMessage());
        }
    }

    private String stripQuotes(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private void openMultiClientServer(OnConnectedCallback onConnected, OnErrorCallback onError) {
        new Thread(() -> {
            try {
                if (activeServer != null) {
                    try {
                        activeServer.close();
                    } catch (Exception ignored) {
                    }
                    activeServer = null;
                }
                ServerSocket ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress(port));
                activeServer = ss;

                int peerCounter = 0;
                while (!stopped && !ss.isClosed()) {
                    Socket socket = ss.accept();
                    if (stopped) {
                        try {
                            socket.close();
                        } catch (Exception ignored) {
                        }
                        break;
                    }
                    peerCounter++;
                    socket.setTcpNoDelay(true);
                    socket.setKeepAlive(true);
                    socket.setSoTimeout(10 * 60 * 1000);
                    String peerName = "Phone " + peerCounter;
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
                }
            } catch (Exception e) {
                if (!stopped) {
                    main.post(() -> onError.onError("Socket error: " + e.getMessage()));
                }
            }
        }, "hotspot-accept").start();
    }

    public void stop() {
        stopped = true;
        if (activeServer != null) {
            try {
                activeServer.close();
            } catch (Exception ignored) {
            }
            activeServer = null;
        }
        if (activeReservation != null) {
            try {
                activeReservation.close();
            } catch (Exception ignored) {
            }
            activeReservation = null;
        }
        activeSsid = "";
        activePass = "";
    }
}
