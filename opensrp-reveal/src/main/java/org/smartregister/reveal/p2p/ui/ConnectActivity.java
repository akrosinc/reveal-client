package org.smartregister.reveal.p2p.ui;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

import org.smartregister.reveal.R;
import org.smartregister.reveal.p2p.contract.P2pConnectContract;
import org.smartregister.reveal.p2p.presenter.P2pConnectPresenter;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;

import java.util.ArrayList;
import java.util.List;

public class ConnectActivity extends AppCompatActivity implements P2pConnectContract.View {

    public static final String EXTRA_MODE = "mode";
    public static final String EXTRA_SYNC_DIRECTION = "sync_direction";
    public static final String HOTSPOT_HOST = "hs_host";
    public static final String HOTSPOT_JOIN = "hs_join";
    public static final String BT_HOST = "bt_host";
    public static final String BT_JOIN = "bt_join";
    public static final String BT_MANUAL = "bt_manual";

    private static final int REQ_DISCOVERABLE = 2001;
    private static final int REQ_ENABLE_BT = 2002;

    private P2pConnectContract.Presenter presenter;

    private TextView tvTitle;
    private TextView tvStatus;
    private TextView tvDetails;
    private TextView tvBtSubtitle;
    private TextView tvBtStatus;
    private View btHeaderBadge;
    private View btStatusPill;
    private View btDeviceListContainer;
    private View spacerBottom;
    private ProgressBar btSearchSpinner;
    private ImageView ivQr;
    private ProgressBar progress;
    private ListView lvManualDevices;
    private Button btnContinueConnected;

    private boolean isBtManual;
    private final List<BluetoothDevice> manualDevices = new ArrayList<>();
    private BluetoothDeviceAdapter manualAdapter;

    @SuppressLint("MissingPermission")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_p2p_connect);

        tvTitle = findViewById(R.id.tvConnectTitle);
        tvStatus = findViewById(R.id.tvStatus);
        tvDetails = findViewById(R.id.tvDetails);
        tvBtSubtitle = findViewById(R.id.tvBtSubtitle);
        tvBtStatus = findViewById(R.id.tvBtStatus);
        btHeaderBadge = findViewById(R.id.btHeaderBadge);
        btStatusPill = findViewById(R.id.btStatusPill);
        btDeviceListContainer = findViewById(R.id.btDeviceListContainer);
        spacerBottom = findViewById(R.id.spacerBottom);
        btSearchSpinner = findViewById(R.id.btSearchSpinner);
        ivQr = findViewById(R.id.ivQr);
        progress = findViewById(R.id.progress);
        lvManualDevices = findViewById(R.id.lvManualDevices);
        btnContinueConnected = findViewById(R.id.btnContinueConnected);

        String mode = getIntent().getStringExtra(EXTRA_MODE);
        isBtManual = BT_MANUAL.equals(mode);
        if (isBtManual) {
            btHeaderBadge.setVisibility(View.VISIBLE);
            tvBtSubtitle.setVisibility(View.VISIBLE);
            btStatusPill.setVisibility(View.VISIBLE);
            btDeviceListContainer.setVisibility(View.VISIBLE);
            spacerBottom.setVisibility(View.GONE);
            progress.setVisibility(View.GONE);
            tvStatus.setVisibility(View.GONE);
            tvDetails.setVisibility(View.GONE);
        }

        manualAdapter = new BluetoothDeviceAdapter(manualDevices);
        lvManualDevices.setAdapter(manualAdapter);
        lvManualDevices.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < manualDevices.size()) {
                presenter.onManualDeviceSelected(this, manualDevices.get(position));
            }
        });

        btnContinueConnected.setOnClickListener(v -> presenter.onContinueHostClicked());
        findViewById(R.id.btnCancel).setOnClickListener(v -> finish());

        String dir = getIntent().getStringExtra(EXTRA_SYNC_DIRECTION);
        ConnectionHolder.syncDirection = "one_way_send".equals(dir)
                ? ConnectionHolder.SyncDirection.ONE_WAY_SEND
                : ConnectionHolder.SyncDirection.TWO_WAY;

        presenter = new P2pConnectPresenter();
        presenter.attachView(this);
        presenter.startMode(this, mode);
    }

    @Override
    public void showTitle(String title) {
        tvTitle.setText(title);
    }

    @Override
    public void showStatus(String status) {
        if (isBtManual) {
            tvBtStatus.setText(status);
            boolean active = status != null && (status.contains("Searching")
                    || status.contains("Connecting")
                    || status.contains("Turning"));
            btSearchSpinner.setVisibility(active ? View.VISIBLE : View.GONE);
        } else {
            tvStatus.setText(status);
        }
    }

    @Override
    public void showDetails(String details) {
        if (isBtManual) {
            if (details != null && !details.trim().isEmpty()) {
                tvBtSubtitle.setText(details);
            }
            return;
        }
        if (ConnectionHolder.isHost) {
            String modeLabel = ConnectionHolder.syncDirection == ConnectionHolder.SyncDirection.ONE_WAY_SEND
                    ? "Mode: 1-Way (Send Only)"
                    : "Mode: 2-Way Sync";
            tvDetails.setText(modeLabel + (details != null && !details.trim().isEmpty() ? "\n" + details : ""));
        } else {
            tvDetails.setText(details);
        }
    }

    @Override
    public void showQrBitmap(Bitmap bitmap) {
        ivQr.setVisibility(View.VISIBLE);
        ivQr.setImageBitmap(bitmap);
        progress.setVisibility(View.GONE);
    }

    @Override
    public void hideQr() {
        ivQr.setVisibility(View.GONE);
    }

    @Override
    public void updateHostConnectedUi(int count) {
        if (count > 0) {
            btnContinueConnected.setVisibility(View.VISIBLE);
            btnContinueConnected.setText("Continue to Sync (" + count + " connected)");
        } else {
            btnContinueConnected.setVisibility(View.GONE);
        }
    }

    @Override
    public void launchQrScanner(String prompt) {
        IntentIntegrator integrator = new IntentIntegrator(this);
        integrator.setDesiredBarcodeFormats(IntentIntegrator.QR_CODE);
        integrator.setPrompt(prompt);
        integrator.setBeepEnabled(false);
        integrator.setOrientationLocked(true);
        integrator.initiateScan();
    }

    @SuppressLint("MissingPermission")
    @Override
    public void launchBluetoothDiscoverable() {
        Intent intent = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300);
        startActivityForResult(intent, REQ_DISCOVERABLE);
    }

    @Override
    public boolean isBluetoothEnabled() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        return adapter != null && adapter.isEnabled();
    }

    @SuppressLint("MissingPermission")
    @Override
    public void launchBluetoothEnablePrompt() {
        startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_ENABLE_BT);
    }

    @SuppressLint("MissingPermission")
    @Override
    public void showManualBluetoothDevices(List<BluetoothDevice> devices) {
        progress.setVisibility(View.GONE);
        btDeviceListContainer.setVisibility(View.VISIBLE);
        lvManualDevices.setVisibility(View.VISIBLE);
        manualDevices.clear();
        manualDevices.addAll(devices);
        manualAdapter.notifyDataSetChanged();
    }

    private final class BluetoothDeviceAdapter extends BaseAdapter {
        private final List<BluetoothDevice> devices;

        BluetoothDeviceAdapter(List<BluetoothDevice> devices) {
            this.devices = devices;
        }

        @Override
        public int getCount() {
            return devices.size();
        }

        @Override
        public BluetoothDevice getItem(int position) {
            return devices.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @SuppressLint("MissingPermission")
        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View row = convertView;
            if (row == null) {
                row = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_bt_device, parent, false);
            }
            BluetoothDevice d = devices.get(position);
            String name = (d.getName() != null && !d.getName().isEmpty()) ? d.getName() : "Unknown Device";
            TextView tvName = row.findViewById(R.id.tvBtDeviceName);
            TextView tvAddr = row.findViewById(R.id.tvBtDeviceAddress);
            tvName.setText(name);
            tvAddr.setText(d.getAddress());
            return row;
        }
    }

    @Override
    public void navigateToTransfer(boolean autoStartSync) {
        startActivity(new Intent(this, P2pTransferActivity.class)
                .putExtra(P2pTransferActivity.EXTRA_AUTO_START_SYNC, autoStartSync));
        finish();
    }

    @Override
    public void finishScreen() {
        finish();
    }

    @Override
    public void showToast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DISCOVERABLE) {
            presenter.onBluetoothDiscoverableResult(this, resultCode > 0);
        } else if (requestCode == REQ_ENABLE_BT) {
            presenter.onBluetoothEnableResult(this, resultCode == RESULT_OK);
        } else {
            IntentResult scan = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
            if (scan != null) {
                presenter.onQrScanned(this, scan.getContents());
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (presenter != null) {
            presenter.onDestroy();
        }
        super.onDestroy();
    }
}
