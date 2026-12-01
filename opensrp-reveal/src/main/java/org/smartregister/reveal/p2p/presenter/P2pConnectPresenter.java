package org.smartregister.reveal.p2p.presenter;

import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.graphics.Bitmap;

import org.json.JSONObject;
import org.smartregister.reveal.p2p.contract.AbstractP2pPresenter;
import org.smartregister.reveal.p2p.contract.P2pConnectContract;
import org.smartregister.reveal.p2p.interactor.P2pConnectInteractor;
import org.smartregister.reveal.p2p.transport.FormBatch;
import org.smartregister.reveal.p2p.transport.P2pTransferListener;
import org.smartregister.reveal.p2p.ui.ConnectActivity;
import org.smartregister.reveal.p2p.util.QrUtil;

public class P2pConnectPresenter extends AbstractP2pPresenter<P2pConnectContract.View>
        implements P2pConnectContract.Presenter, P2pTransferListener {

    private final P2pConnectContract.Interactor interactor;
    private String currentMode;

    public P2pConnectPresenter() {
        this(new P2pConnectInteractor());
    }

    public P2pConnectPresenter(P2pConnectContract.Interactor interactor) {
        this.interactor = interactor;
    }

    @Override
    public void startMode(Context context, String mode) {
        currentMode = mode;
        interactor.registerListener(this);
        interactor.setHostRole(ConnectActivity.HOTSPOT_HOST.equals(mode) || ConnectActivity.BT_HOST.equals(mode));

        if (ConnectActivity.HOTSPOT_HOST.equals(mode)) {
            startHotspotHost(context);
        } else if (ConnectActivity.HOTSPOT_JOIN.equals(mode)) {
            withView(v -> {
                v.hideQr();
                v.showTitle("Scan the QR on the host device");
                v.launchQrScanner("Scan hotspot QR");
            });
        } else if (ConnectActivity.BT_HOST.equals(mode)) {
            withView(v -> {
                v.showStatus("Making device discoverable...");
                v.launchBluetoothDiscoverable();
            });
        } else if (ConnectActivity.BT_JOIN.equals(mode)) {
            withView(v -> {
                v.hideQr();
                v.showTitle("Scan the QR on the other device");
                if (v.isBluetoothEnabled()) {
                    v.launchQrScanner("Scan Bluetooth QR");
                } else {
                    v.showStatus("Turning Bluetooth on...");
                    v.launchBluetoothEnablePrompt();
                }
            });
        } else if (ConnectActivity.BT_MANUAL.equals(mode)) {
            withView(v -> {
                v.hideQr();
                v.showTitle("Select Host Bluetooth Device");
                if (v.isBluetoothEnabled()) {
                    startManualBluetoothDiscovery(context);
                } else {
                    v.showStatus("Turning Bluetooth on...");
                    v.launchBluetoothEnablePrompt();
                }
            });
        }
    }

    @Override
    public void onBluetoothDiscoverableResult(Context context, boolean granted) {
        if (!granted) {
            withView(v -> {
                v.showToast("Bluetooth must be discoverable");
                v.finishScreen();
            });
            return;
        }
        interactor.startBluetoothHost(
                context,
                (deviceName, uuid) -> {
                    try {
                        Bitmap bmp = QrUtil.bitmap(QrUtil.btPayload(deviceName, uuid));
                        withView(v -> {
                            v.showQrBitmap(bmp);
                            v.showStatus("Waiting for the other device to scan...");
                            v.showDetails("Bluetooth name: " + deviceName
                                    + "\n(Or select this device manually from the other phone)");
                        });
                    } catch (Exception e) {
                        withView(v -> {
                            v.showToast("Failed to generate QR: " + e.getMessage());
                            v.finishScreen();
                        });
                    }
                },
                () -> withView(v -> {
                    v.showToast("Connected! Starting Sync...");
                    v.navigateToTransfer(true);
                }),
                err -> withView(v -> {
                    v.showToast(err);
                    v.finishScreen();
                })
        );
    }

    @Override
    public void onBluetoothEnableResult(Context context, boolean enabled) {
        if (!enabled) {
            withView(v -> {
                v.showToast("Bluetooth must be turned on to connect");
                v.finishScreen();
            });
            return;
        }
        if (ConnectActivity.BT_JOIN.equals(currentMode)) {
            withView(v -> v.launchQrScanner("Scan Bluetooth QR"));
        } else if (ConnectActivity.BT_MANUAL.equals(currentMode)) {
            startManualBluetoothDiscovery(context);
        }
    }

    private void startManualBluetoothDiscovery(Context context) {
        withView(v -> {
            v.showStatus("Searching nearby Bluetooth devices...");
            v.showDetails("Tap the Host phone's name below to connect");
        });
        interactor.discoverBluetoothDevices(
                context,
                list -> withView(v -> v.showManualBluetoothDevices(list)),
                () -> withView(v -> v.showStatus("Search finished. Tap a device to connect.")),
                err -> withView(v -> v.showToast(err))
        );
    }

    @Override
    public void onManualDeviceSelected(Context context, BluetoothDevice device) {
        interactor.connectBluetoothDevice(
                context,
                device,
                status -> withView(v -> v.showStatus(status)),
                () -> withView(v -> {
                    v.showToast("Connected! Starting Sync...");
                    v.navigateToTransfer(true);
                }),
                err -> withView(v -> {
                    v.showToast(err);
                    v.showStatus(err);
                })
        );
    }

    @Override
    public void onQrScanned(Context context, String qrContents) {
        if (qrContents == null) {
            withView(P2pConnectContract.View::finishScreen);
            return;
        }
        JSONObject j;
        try {
            j = new JSONObject(qrContents);
        } catch (Exception e) {
            withView(v -> {
                v.showToast("Not a valid QR");
                v.finishScreen();
            });
            return;
        }

        String type = j.optString("t");
        if (ConnectActivity.BT_JOIN.equals(currentMode) && "hs".equals(type)) {
            withView(v -> {
                v.showToast("This is a Wi-Fi Hotspot QR. Please use Wi-Fi Hotspot → Scan.");
                v.finishScreen();
            });
            return;
        }
        if (ConnectActivity.HOTSPOT_JOIN.equals(currentMode) && "bt".equals(type)) {
            withView(v -> {
                v.showToast("This is a Bluetooth QR. Please use Bluetooth → Scan.");
                v.finishScreen();
            });
            return;
        }
        if ("hs".equals(type)) {
            withView(v -> v.showStatus("Joining hotspot... (accept the system prompt)"));
            interactor.joinHotspot(
                    context,
                    j.optString("s"),
                    j.optString("p"),
                    j.optInt("port", 8988),
                    () -> withView(v -> {
                        v.showToast("Connected! Starting Sync...");
                        v.navigateToTransfer(true);
                    }),
                    err -> withView(v -> {
                        v.showToast(err);
                        v.finishScreen();
                    })
            );
        } else if ("bt".equals(type)) {
            withView(v -> v.showStatus("Connecting over Bluetooth..."));
            interactor.joinBluetooth(
                    context,
                    j.optString("n"),
                    j.optString("u"),
                    status -> withView(v -> v.showStatus(status)),
                    () -> withView(v -> {
                        v.showToast("Connected! Starting Sync...");
                        v.navigateToTransfer(true);
                    }),
                    err -> withView(v -> {
                        v.showToast(err);
                        v.finishScreen();
                    })
            );
        } else {
            withView(v -> {
                v.showToast("Unknown QR code");
                v.finishScreen();
            });
        }
    }

    @Override
    public void onContinueHostClicked() {
        withView(v -> v.navigateToTransfer(true));
    }

    private void startHotspotHost(Context context) {
        withView(v -> {
            v.showTitle("Scan this QR on the other device");
            v.showStatus("Starting hotspot...");
        });

        interactor.startHotspotHost(
                context,
                (ssid, pass, port) -> {
                    try {
                        Bitmap bmp = QrUtil.bitmap(QrUtil.hotspotPayload(ssid, pass, port));
                        withView(v -> {
                            v.showQrBitmap(bmp);
                            v.showStatus("Waiting for the other device to scan QR...");
                            v.showDetails("Wi-Fi: " + ssid + "\nPassword: " + pass);
                        });
                    } catch (Exception e) {
                        withView(v -> {
                            v.showToast("Failed to generate QR: " + e.getMessage());
                            v.finishScreen();
                        });
                    }
                },
                count -> withView(v -> {
                    v.showToast("Connected! Starting Sync...");
                    v.navigateToTransfer(true);
                }),
                err -> withView(v -> {
                    v.showToast(err);
                    v.finishScreen();
                })
        );
    }

    @Override
    public void onPeerCountChanged(int connectedCount) {
        if (ConnectActivity.HOTSPOT_HOST.equals(currentMode)) {
            withView(v -> v.updateHostConnectedUi(connectedCount));
        }
    }

    @Override
    public void onIncomingZipStarted(long totalBytes) {
    }

    @Override
    public void onIncomingZipProgress(long received, long total) {
    }

    @Override
    public void onIncomingBatchComplete(FormBatch.Message.Batch batch) {
    }

    @Override
    public void onAckReceived(int count) {
    }

    @Override
    public void onConnectionClosed(String reason) {
    }

    @Override
    public void onDestroy() {
        interactor.unregisterListener(this);
        interactor.onDestroy();
        super.onDestroy();
    }
}
