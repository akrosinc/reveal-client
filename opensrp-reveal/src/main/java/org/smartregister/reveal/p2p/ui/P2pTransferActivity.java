package org.smartregister.reveal.p2p.ui;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import org.smartregister.reveal.R;
import org.smartregister.reveal.p2p.contract.P2pTransferContract;
import org.smartregister.reveal.p2p.presenter.P2pTransferPresenter;
import org.smartregister.reveal.p2p.sync.P2pConflictItem;
import org.smartregister.reveal.p2p.sync.P2pSyncCoordinator;
import org.smartregister.reveal.p2p.sync.P2pSyncSummary;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class P2pTransferActivity extends AppCompatActivity implements P2pTransferContract.View {

    public static final String EXTRA_AUTO_SEND = "extra_auto_send";
    public static final String EXTRA_AUTO_START_SYNC = "extra_auto_start_sync";

    private P2pTransferContract.Presenter presenter;

    private TextView tvConnectedDevices;
    private TextView tvStateTitle;
    private TextView tvZipConfirmation;
    private ProgressBar progressBar;
    private TextView tvProgressPercent;
    private TextView tvBytes;
    private Button btnStartSync;
    private Button btnViewReceived;
    private ScrollView scrollLog;
    private TextView tvLog;

    private static final long STALL_HINT_DELAY_MS = 15_000L;
    private final Handler stallHandler = new Handler(Looper.getMainLooper());
    private final Runnable stallHintRunnable = () -> {
        if (isFinishing()) return;
        if (!ConnectionHolder.connections.isEmpty() && !P2pSyncCoordinator.isRunning()) {
            btnStartSync.setText("Retry 2-Way Sync");
            btnStartSync.setEnabled(true);
            tvZipConfirmation.setText("If transfer didn't start automatically, tap Retry 2-Way Sync");
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_p2p_transfer);

        tvConnectedDevices = findViewById(R.id.tvTransferConnectedDevices);
        tvStateTitle = findViewById(R.id.tvTransferStateTitle);
        tvZipConfirmation = findViewById(R.id.tvZipConfirmation);
        progressBar = findViewById(R.id.progressTransferZip);
        tvProgressPercent = findViewById(R.id.tvTransferProgressPercent);
        tvBytes = findViewById(R.id.tvTransferBytes);
        btnStartSync = findViewById(R.id.btnStartSendZip);
        btnViewReceived = findViewById(R.id.btnViewReceivedForms);
        scrollLog = findViewById(R.id.scrollTransferLog);
        tvLog = findViewById(R.id.tvTransferLog);

        findViewById(R.id.btnBackTransfer).setOnClickListener(v -> finish());

        btnStartSync.setOnClickListener(v -> presenter.onStartSyncClicked(this));

        btnViewReceived.setOnClickListener(v -> showReceivedDataDialog());

        boolean autoStart = getIntent().getBooleanExtra(EXTRA_AUTO_START_SYNC, false)
                || getIntent().getBooleanExtra(EXTRA_AUTO_SEND, false);

        presenter = new P2pTransferPresenter();
        presenter.attachView(this);
        presenter.initialize(autoStart);

        if (autoStart) {
            tvStateTitle.post(() -> {
                if (!isFinishing()) {
                    presenter.onStartSyncClicked(this);
                }
            });
        }
    }

    @Override
    public void renderInitialState(
            String stateTitle,
            String zipConfirmation,
            int progressPct,
            String bytesText,
            boolean hasReceivedForms,
            int receivedFormsCount,
            List<String> logHistory,
            int connectedCount
    ) {
        updateConnectedDevices(connectedCount);
        tvStateTitle.setText(stateTitle);
        tvZipConfirmation.setText(zipConfirmation);
        progressBar.setProgress(progressPct);
        tvProgressPercent.setText(progressPct + "%");
        tvBytes.setText(bytesText);
        showReceivedDataButton(hasReceivedForms, receivedFormsCount);

        StringBuilder sb = new StringBuilder();
        for (String line : logHistory) {
            sb.append(line).append("\n");
        }
        tvLog.setText(sb.toString());
        scrollLogToBottom();
    }

    @Override
    public void updateConnectedDevices(int connectedCount) {
        if (connectedCount > 0) {
            String dirLabel = ConnectionHolder.syncDirection == ConnectionHolder.SyncDirection.ONE_WAY_SEND
                    ? "1-Way Send Only"
                    : (ConnectionHolder.syncDirection == ConnectionHolder.SyncDirection.ONE_WAY_RECEIVE
                    ? "1-Way Receive Only"
                    : "2-Way Sync");
            tvConnectedDevices.setText("Connected: " + connectedCount + " peer(s) • " + dirLabel);
            btnStartSync.setText("Start 2-Way Sync");
            btnStartSync.setOnClickListener(v -> presenter.onStartSyncClicked(this));
        } else {
            tvConnectedDevices.setText("Disconnected");
            btnStartSync.setText("Done");
            btnStartSync.setEnabled(true);
            btnStartSync.setOnClickListener(v -> finish());
        }
    }

    @Override
    public void setStartSyncEnabled(boolean enabled) {
        stallHandler.removeCallbacks(stallHintRunnable);
        btnStartSync.setEnabled(enabled);
        if (!enabled) {
            if (!ConnectionHolder.connections.isEmpty()) {
                btnStartSync.setText("Syncing...");
                stallHandler.postDelayed(stallHintRunnable, STALL_HINT_DELAY_MS);
            }
        } else if (!ConnectionHolder.connections.isEmpty()) {
            btnStartSync.setText("Retry 2-Way Sync");
        }
    }

    @Override
    public void updateStatus(String title, String subtitle) {
        tvStateTitle.setText(title);
        tvZipConfirmation.setText(subtitle);
    }

    @Override
    public void updateProgress(int percent, String bytesText) {
        progressBar.setProgress(percent);
        tvProgressPercent.setText(percent + "%");
        tvBytes.setText(bytesText);
    }

    @Override
    public void showReceivedDataButton(boolean visible, int count) {
        if (visible && count > 0) {
            btnViewReceived.setVisibility(View.VISIBLE);
            btnViewReceived.setText("View Received Data (" + count + ")");
        } else {
            btnViewReceived.setVisibility(View.GONE);
        }
    }

    @Override
    public void appendLog(String line) {
        tvLog.append(line + "\n");
        scrollLogToBottom();
    }

    @Override
    public void clearLog() {
        tvLog.setText("");
    }

    private void scrollLogToBottom() {
        scrollLog.post(() -> scrollLog.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    public void showConflictDialog(
            List<P2pConflictItem> conflicts,
            P2pSyncCoordinator.OnConflictsResolvedListener onResolved
    ) {
        if (isFinishing() || conflicts == null || conflicts.isEmpty()) {
            onResolved.onResolved(conflicts);
            return;
        }
        showSingleConflictDialog(conflicts, 0, onResolved);
    }

    private void showSingleConflictDialog(
            List<P2pConflictItem> conflicts,
            int index,
            P2pSyncCoordinator.OnConflictsResolvedListener onResolved
    ) {
        if (index >= conflicts.size()) {
            onResolved.onResolved(conflicts);
            return;
        }
        P2pConflictItem item = conflicts.get(index);
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);
        int padSm = (int) (12 * density);
        int gap = (int) (10 * density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, padSm, pad, padSm);

        TextView header = new TextView(this);
        header.setText(item.getTitle());
        header.setTextSize(17f);
        header.setTypeface(null, Typeface.BOLD);
        header.setTextColor(Color.parseColor("#111827"));
        root.addView(header);

        TextView sub = new TextView(this);
        sub.setText("Conflict " + (index + 1) + " of " + conflicts.size()
                + "  •  " + item.getEntityType().toUpperCase(Locale.US)
                + "  •  ID: " + item.getEntityId());
        sub.setTextSize(12f);
        sub.setTextColor(Color.parseColor("#6B7280"));
        sub.setPadding(0, (int) (2 * density), 0, gap);
        root.addView(sub);

        final int[] selected = {0};
        final RadioButton rbLocal = new RadioButton(this);
        final RadioButton rbPeer = new RadioButton(this);

        LinearLayout localCard = buildConflictOptionCard(
                rbLocal,
                "Keep This Phone's Version",
                formatTimestamp(item.getLocalTime()),
                item.getLocalDetails(),
                true,
                padSm, density
        );
        LinearLayout peerCard = buildConflictOptionCard(
                rbPeer,
                "Take Other Phone's Version",
                formatTimestamp(item.getRemoteTime()),
                item.getRemoteDetails(),
                false,
                padSm, density
        );
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = gap;
        localCard.setLayoutParams(cardLp);
        peerCard.setLayoutParams(cardLp);

        View.OnClickListener pickLocal = v -> {
            selected[0] = 0;
            rbLocal.setChecked(true);
            rbPeer.setChecked(false);
            styleCard(localCard, true, density);
            styleCard(peerCard, false, density);
        };
        View.OnClickListener pickPeer = v -> {
            selected[0] = 1;
            rbLocal.setChecked(false);
            rbPeer.setChecked(true);
            styleCard(localCard, false, density);
            styleCard(peerCard, true, density);
        };

        localCard.setOnClickListener(pickLocal);
        rbLocal.setOnClickListener(pickLocal);
        peerCard.setOnClickListener(pickPeer);
        rbPeer.setOnClickListener(pickPeer);

        root.addView(localCard);
        root.addView(peerCard);

        new AlertDialog.Builder(this)
                .setView(root)
                .setCancelable(false)
                .setPositiveButton("Apply Choice", (d, w) -> {
                    if (selected[0] == 1) {
                        item.setChoice(P2pConflictItem.ResolutionChoice.TAKE_THEIRS);
                    } else {
                        item.setChoice(P2pConflictItem.ResolutionChoice.KEEP_MINE);
                    }
                    showSingleConflictDialog(conflicts, index + 1, onResolved);
                })
                .show();
    }

    private LinearLayout buildConflictOptionCard(
            RadioButton rb,
            String label,
            String timeText,
            String details,
            boolean isSelected,
            int pad,
            float density
    ) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(pad, pad, pad, pad);
        styleCard(card, isSelected, density);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        rb.setChecked(isSelected);
        rb.setText(label);
        rb.setTypeface(null, Typeface.BOLD);
        rb.setTextSize(14f);
        rb.setTextColor(Color.parseColor("#111827"));
        topRow.addView(rb);
        card.addView(topRow);

        if (!timeText.isEmpty()) {
            TextView tvTime = new TextView(this);
            tvTime.setText("Modified: " + timeText);
            tvTime.setTextSize(11.5f);
            tvTime.setTextColor(Color.parseColor("#6B7280"));
            tvTime.setPadding((int) (32 * density), (int) (2 * density), 0, (int) (4 * density));
            card.addView(tvTime);
        }

        TextView tvDetails = new TextView(this);
        tvDetails.setText(details);
        tvDetails.setTextSize(13f);
        tvDetails.setTextColor(Color.parseColor("#374151"));
        tvDetails.setPadding((int) (32 * density), 0, 0, 0);
        card.addView(tvDetails);

        return card;
    }

    private void styleCard(LinearLayout card, boolean selected, float density) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(10 * density);
        bg.setColor(Color.parseColor(selected ? "#EFF6FF" : "#F9FAFB"));
        bg.setStroke((int) ((selected ? 2 : 1) * density),
                Color.parseColor(selected ? "#2563EB" : "#D1D5DB"));
        card.setBackground(bg);
    }

    private String formatTimestamp(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String trimmed = raw.trim();
        try {
            long ms = Long.parseLong(trimmed);
            return new SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(new Date(ms));
        } catch (NumberFormatException ignored) {
        }
        try {
            if (trimmed.length() >= 19 && trimmed.contains("T")) {
                SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
                Date parsed = iso.parse(trimmed.substring(0, 19));
                if (parsed != null) {
                    return new SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(parsed);
                }
            }
        } catch (Exception ignored) {
        }
        return trimmed;
    }

    @Override
    public void showSyncSummaryDialog(P2pSyncSummary summary) {
        if (isFinishing()) return;
        stallHandler.removeCallbacks(stallHintRunnable);
        btnStartSync.setText("Done");
        btnStartSync.setEnabled(true);
        btnStartSync.setOnClickListener(v -> finish());

        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (18 * density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, (int) (8 * density));

        TextView title = new TextView(this);
        title.setText("✓ Synchronization Complete");
        title.setTextSize(18f);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.parseColor("#065F46"));
        title.setPadding(0, 0, 0, (int) (12 * density));
        root.addView(title);

        addSummaryRow(root, "Sent", summary.sentSummaryText(), density);
        addSummaryRow(root, "Received", summary.receivedSummaryText(), density);
        if (!summary.getConflictsResolved().isEmpty()) {
            addSummaryRow(root, "Conflicts Resolved", String.valueOf(summary.getConflictsResolved().size()), density);
        }
        if (summary.getIdenticalSkipped() > 0) {
            addSummaryRow(root, "Already in Sync", summary.getIdenticalSkipped() + " skipped", density);
        }

        new AlertDialog.Builder(this)
                .setView(root)
                .setCancelable(false)
                .setPositiveButton("Done", (d, w) -> finish())
                .setNegativeButton("View Log", (d, w) -> showFullLogDialog())
                .show();
    }

    private void showFullLogDialog() {
        scrollLogToBottom();
        String logText = tvLog.getText() != null ? tvLog.getText().toString().trim() : "";
        if (logText.isEmpty()) {
            logText = "No transfer logs recorded yet.";
        }

        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, (int) (8 * density));

        TextView title = new TextView(this);
        title.setText("Transfer Log");
        title.setTextSize(18f);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.parseColor("#111827"));
        title.setPadding(0, 0, 0, (int) (10 * density));
        root.addView(title);

        ScrollView sv = new ScrollView(this);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (320 * density));
        sv.setLayoutParams(svLp);

        GradientDrawable boxBg = new GradientDrawable();
        boxBg.setCornerRadius(10 * density);
        boxBg.setColor(Color.parseColor("#0F172A"));
        boxBg.setStroke((int) (1 * density), Color.parseColor("#1E293B"));
        sv.setBackground(boxBg);
        int boxPad = (int) (12 * density);
        sv.setPadding(boxPad, boxPad, boxPad, boxPad);

        TextView tv = new TextView(this);
        tv.setText(logText);
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextColor(Color.parseColor("#E2E8F0"));
        tv.setLineSpacing(4 * density, 1f);
        sv.addView(tv);
        root.addView(sv);

        sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));

        new AlertDialog.Builder(this)
                .setView(root)
                .setPositiveButton("Done", (d, w) -> finish())
                .setNegativeButton("Close", null)
                .show();
    }

    private void showReceivedDataDialog() {
        List<String> lines = org.smartregister.reveal.p2p.transport.ConnectionHolder.lastReceivedPreviewLines;
        StringBuilder sb = new StringBuilder();
        if (lines != null && !lines.isEmpty()) {
            for (String line : lines) {
                sb.append(line).append("\n");
            }
        } else {
            sb.append("No newly received records in this session.");
        }
        new AlertDialog.Builder(this)
                .setTitle("Received Records (" + (lines != null ? lines.size() : 0) + ")")
                .setMessage(sb.toString().trim())
                .setPositiveButton("OK", null)
                .show();
    }

    private void addSummaryRow(LinearLayout parent, String label, String value, float density) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, (int) (6 * density), 0, (int) (6 * density));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextSize(13.5f);
        tvLabel.setTextColor(Color.parseColor("#6B7280"));
        tvLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvVal = new TextView(this);
        tvVal.setText(value);
        tvVal.setTextSize(13.5f);
        tvVal.setTypeface(null, Typeface.BOLD);
        tvVal.setTextColor(Color.parseColor("#111827"));

        row.addView(tvLabel);
        row.addView(tvVal);
        parent.addView(row);
    }

    @Override
    public void showToast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        stallHandler.removeCallbacks(stallHintRunnable);
        if (presenter != null) {
            presenter.onDestroy();
        }
        super.onDestroy();
    }
}
