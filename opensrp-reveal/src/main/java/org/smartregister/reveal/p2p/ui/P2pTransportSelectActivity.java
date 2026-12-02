package org.smartregister.reveal.p2p.ui;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import org.smartregister.reveal.R;
import org.smartregister.reveal.p2p.sync.P2pSyncRepository;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;
import org.smartregister.reveal.p2p.util.PermissionUtil;
import org.smartregister.reveal.p2p.util.PermissionUtil.Need;

import java.util.List;

public class P2pTransportSelectActivity extends AppCompatActivity {

    private PermissionUtil.Requester permissionRequester;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_p2p_transport_select);

        permissionRequester = new PermissionUtil.Requester(this);

        findViewById(R.id.btnBackTransportSelect).setOnClickListener(v -> finish());

        findViewById(R.id.btnMyForms).setOnClickListener(v ->
                startActivity(new Intent(this, P2pMyFormsActivity.class))
        );

        findViewById(R.id.btnSimulateConflict).setOnClickListener(v -> {
            String[] options = new String[]{
                    "Host Conflict Edit (Sprayed)",
                    "Worker Conflict Edit (Not Sprayed)",
                    "Dummy Sync Data (Structure + Task + Event)",
                    "Stress Test Data (~600 MB / 30,000 Events)"
            };
            new AlertDialog.Builder(this)
                    .setTitle("QA Test Data Generator")
                    .setItems(options, (dialog, which) -> {
                        List<P2pSyncRepository.QaPlanTarget> targets = P2pSyncRepository.getQaPlanTargets();
                        if (targets.size() > 1) {
                            String[] planLabels = new String[targets.size()];
                            for (int i = 0; i < targets.size(); i++) {
                                P2pSyncRepository.QaPlanTarget t = targets.get(i);
                                planLabels[i] = t.planTitle + " (" + t.locationName + ")";
                            }
                            new AlertDialog.Builder(this)
                                    .setTitle("Select Common Plan & Area")
                                    .setItems(planLabels, (d2, idx) -> {
                                        P2pSyncRepository.QaPlanTarget t = targets.get(idx);
                                        runQaAction(which, t.planId, t.locationId, t.locationName);
                                    })
                                    .setNegativeButton("Cancel", null)
                                    .show();
                        } else {
                            P2pSyncRepository.QaPlanTarget t = targets.isEmpty() ? null : targets.get(0);
                            runQaAction(
                                    which,
                                    t != null ? t.planId : null,
                                    t != null ? t.locationId : null,
                                    t != null ? t.locationName : null
                            );
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        findViewById(R.id.btnHotspotShowQr).setOnClickListener(v ->
                permissionRequester.request(Need.HOTSPOT, granted -> {
                    if (granted) {
                        showHostTransferModeDialog(ConnectActivity.HOTSPOT_HOST);
                    }
                })
        );

        findViewById(R.id.btnHotspotScanQr).setOnClickListener(v ->
                permissionRequester.request(new Need[]{Need.HOTSPOT, Need.CAMERA, Need.WIFI_ON}, granted -> {
                    if (granted) {
                        ConnectionHolder.syncDirection = ConnectionHolder.SyncDirection.TWO_WAY;
                        startActivity(new Intent(this, ConnectActivity.class)
                                .putExtra(ConnectActivity.EXTRA_MODE, ConnectActivity.HOTSPOT_JOIN));
                    }
                })
        );

        findViewById(R.id.btnBtShowQr).setOnClickListener(v ->
                permissionRequester.request(Need.BLUETOOTH, granted -> {
                    if (granted) {
                        showHostTransferModeDialog(ConnectActivity.BT_HOST);
                    }
                })
        );

        findViewById(R.id.btnBtScanQr).setOnClickListener(v ->
                permissionRequester.request(new Need[]{Need.BLUETOOTH, Need.CAMERA}, granted -> {
                    if (granted) {
                        ConnectionHolder.syncDirection = ConnectionHolder.SyncDirection.TWO_WAY;
                        startActivity(new Intent(this, ConnectActivity.class)
                                .putExtra(ConnectActivity.EXTRA_MODE, ConnectActivity.BT_JOIN));
                    }
                })
        );

        findViewById(R.id.btnBtManual).setOnClickListener(v ->
                permissionRequester.request(Need.BLUETOOTH, granted -> {
                    if (granted) {
                        ConnectionHolder.syncDirection = ConnectionHolder.SyncDirection.TWO_WAY;
                        startActivity(new Intent(this, ConnectActivity.class)
                                .putExtra(ConnectActivity.EXTRA_MODE, ConnectActivity.BT_MANUAL));
                    }
                })
        );
    }

    private void showHostTransferModeDialog(String connectMode) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_p2p_transfer_mode, null);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        float density = getResources().getDisplayMetrics().density;
        GradientDrawable twoWayBg = new GradientDrawable();
        twoWayBg.setColor(Color.parseColor("#F4F8FF"));
        twoWayBg.setCornerRadius(14 * density);
        twoWayBg.setStroke((int) (1.5f * density), Color.parseColor("#2563EB"));
        dialogView.findViewById(R.id.innerModeTwoWay).setBackground(twoWayBg);

        GradientDrawable oneWayBg = new GradientDrawable();
        oneWayBg.setColor(Color.parseColor("#F8FAFC"));
        oneWayBg.setCornerRadius(14 * density);
        oneWayBg.setStroke((int) (1.2f * density), Color.parseColor("#CBD5E1"));
        dialogView.findViewById(R.id.innerModeOneWaySend).setBackground(oneWayBg);

        dialogView.findViewById(R.id.cardModeTwoWay).setOnClickListener(v -> {
            dialog.dismiss();
            startActivity(new Intent(this, ConnectActivity.class)
                    .putExtra(ConnectActivity.EXTRA_MODE, connectMode)
                    .putExtra(ConnectActivity.EXTRA_SYNC_DIRECTION, "two_way"));
        });

        dialogView.findViewById(R.id.cardModeOneWaySend).setOnClickListener(v -> {
            dialog.dismiss();
            startActivity(new Intent(this, ConnectActivity.class)
                    .putExtra(ConnectActivity.EXTRA_MODE, connectMode)
                    .putExtra(ConnectActivity.EXTRA_SYNC_DIRECTION, "one_way_send"));
        });

        dialogView.findViewById(R.id.btnModeCancel).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void runQaAction(int which, String planId, String locId, String locName) {
        if (which == 3) {
            android.app.ProgressDialog pd = new android.app.ProgressDialog(this);
            pd.setTitle("Generating Stress Test Data");
            pd.setMessage("Creating 30,000 events (~600 MB)...");
            pd.setCancelable(false);
            pd.show();
            new Thread(() -> {
                P2pSyncRepository.QaResult res = P2pSyncRepository.createStressTestEvents(
                        planId, locId, locName, 30000, 21000,
                        (created, total) -> runOnUiThread(() ->
                                pd.setMessage("Created " + created + " / " + total + " events..."))
                );
                runOnUiThread(() -> {
                    if (!isFinishing()) pd.dismiss();
                    Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                });
            }, "qa-stress-gen").start();
            return;
        }
        P2pSyncRepository.QaResult result;
        if (which == 0) {
            result = P2pSyncRepository.createDummyConflict(true, planId, locId);
        } else if (which == 1) {
            result = P2pSyncRepository.createDummyConflict(false, planId, locId);
        } else {
            result = P2pSyncRepository.createDummySyncData(planId, locId, locName);
        }
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show();
    }
}
