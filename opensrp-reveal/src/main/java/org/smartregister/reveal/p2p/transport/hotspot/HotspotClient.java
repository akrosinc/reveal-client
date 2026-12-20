package org.smartregister.reveal.p2p.transport.hotspot;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.RouteInfo;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import org.smartregister.reveal.p2p.transport.Connection;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicBoolean;

public class HotspotClient {

    public interface OnConnectedCallback {
        void onConnected(Connection connection);
    }

    public interface OnErrorCallback {
        void onError(String message);
    }

    private final Context ctx;
    private final ConnectivityManager cm;
    private final WifiManager wifi;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile ConnectivityManager.NetworkCallback callback;

    public HotspotClient(Context context) {
        this.ctx = context.getApplicationContext();
        this.cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        this.wifi = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
    }

    public void connect(
            String ssid,
            String pass,
            int port,
            OnConnectedCallback onConnected,
            OnErrorCallback onError
    ) {
        if (wifi != null && !wifi.isWifiEnabled()) {
            onError.onError("Wi-Fi is off. Please turn on Wi-Fi and try again.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            connectModern(ssid, pass, port, onConnected, onError);
        } else {
            connectLegacy(ssid, pass, port, onConnected, onError);
        }
    }

    // ---------- Android 10+ : WifiNetworkSpecifier (system shows a "Connect?" dialog) ----------
    @RequiresApi(Build.VERSION_CODES.Q)
    private void connectModern(
            String ssid,
            String pass,
            int port,
            OnConnectedCallback onConnected,
            OnErrorCallback onError
    ) {
        release();
        WifiNetworkSpecifier specifier = new WifiNetworkSpecifier.Builder()
                .setSsid(ssid)
                .setWpa2Passphrase(pass)
                .build();

        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specifier)
                .build();

        AtomicBoolean started = new AtomicBoolean(false);

        ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onLinkPropertiesChanged(@NonNull Network network, @NonNull LinkProperties lp) {
                String host = null;
                for (RouteInfo route : lp.getRoutes()) {
                    if (route.hasGateway() && route.getGateway() != null) {
                        host = route.getGateway().getHostAddress();
                        break;
                    }
                }
                if (host == null && Build.VERSION.SDK_INT >= 30 && lp.getDhcpServerAddress() != null) {
                    host = lp.getDhcpServerAddress().getHostAddress();
                }
                if (host == null) return;
                if (!started.compareAndSet(false, true)) return;
                openSocket(network, host, port, onConnected, onError);
            }

            @Override
            public void onUnavailable() {
                release();
                main.post(() -> onError.onError("Could not join the hotspot (cancelled or not found)."));
            }
        };
        callback = cb;
        cm.requestNetwork(request, cb, main, 30_000);
    }

    private void openSocket(
            Network network,
            String host,
            int port,
            OnConnectedCallback onConnected,
            OnErrorCallback onError
    ) {
        new Thread(() -> {
            try {
                Socket socket = network.getSocketFactory().createSocket();
                socket.connect(new InetSocketAddress(host, port), 10_000);
                socket.setTcpNoDelay(true);
                socket.setKeepAlive(true);
                socket.setSoTimeout(10 * 60 * 1000);
                Connection conn = new Connection(
                        socket.getInputStream(),
                        socket.getOutputStream(),
                        "Peer",
                        () -> {
                            try {
                                socket.close();
                            } catch (Exception ignored) {
                            }
                            release();
                        }
                );
                main.post(() -> onConnected.onConnected(conn));
            } catch (Exception e) {
                main.post(() -> onError.onError("Socket connect failed: " + e.getMessage()));
            }
        }, "hotspot-connect").start();
    }

    // ---------- Android 8 and 9 : legacy WifiConfiguration ----------
    @SuppressWarnings("deprecation")
    @SuppressLint("MissingPermission")
    private void connectLegacy(
            String ssid,
            String pass,
            int port,
            OnConnectedCallback onConnected,
            OnErrorCallback onError
    ) {
        new Thread(() -> {
            try {
                WifiConfiguration cfg = new WifiConfiguration();
                cfg.SSID = "\"" + ssid + "\"";
                cfg.preSharedKey = "\"" + pass + "\"";
                int id = wifi.addNetwork(cfg);
                if (id == -1) {
                    throw new IllegalStateException("addNetwork failed");
                }
                wifi.disconnect();
                wifi.enableNetwork(id, true);
                wifi.reconnect();

                String host = null;
                for (int i = 0; i < 30; i++) {
                    int gw = wifi.getDhcpInfo().gateway;
                    if (gw != 0) {
                        host = intToIp(gw);
                        break;
                    }
                    Thread.sleep(500);
                }
                if (host == null) {
                    throw new IllegalStateException("Timed out waiting for IP");
                }

                Socket socket = new Socket();
                socket.connect(new InetSocketAddress(host, port), 10_000);
                socket.setTcpNoDelay(true);
                socket.setKeepAlive(true);
                socket.setSoTimeout(10 * 60 * 1000);
                Connection conn = new Connection(
                        socket.getInputStream(),
                        socket.getOutputStream(),
                        "Peer",
                        () -> {
                            try {
                                socket.close();
                            } catch (Exception ignored) {
                            }
                            wifi.removeNetwork(id);
                        }
                );
                main.post(() -> onConnected.onConnected(conn));
            } catch (Exception e) {
                main.post(() -> onError.onError("Join failed: " + e.getMessage()));
            }
        }, "hotspot-legacy").start();
    }

    private String intToIp(int i) {
        return (i & 0xFF) + "." + ((i >> 8) & 0xFF) + "." + ((i >> 16) & 0xFF) + "." + ((i >> 24) & 0xFF);
    }

    public void release() {
        ConnectivityManager.NetworkCallback cb = callback;
        if (cb != null) {
            try {
                cm.unregisterNetworkCallback(cb);
            } catch (Exception ignored) {
            }
        }
        callback = null;
    }
}
