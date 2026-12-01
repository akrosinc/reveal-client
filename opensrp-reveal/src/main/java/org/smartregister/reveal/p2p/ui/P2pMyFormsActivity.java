package org.smartregister.reveal.p2p.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.smartregister.reveal.R;
import org.smartregister.reveal.p2p.contract.P2pMyFormsContract;
import org.smartregister.reveal.p2p.model.P2pCategoryCounts;
import org.smartregister.reveal.p2p.model.P2pFormField;
import org.smartregister.reveal.p2p.model.P2pFormItem;
import org.smartregister.reveal.p2p.model.P2pLocationOption;
import org.smartregister.reveal.p2p.presenter.P2pMyFormsPresenter;
import org.smartregister.reveal.p2p.ui.adapter.P2pFormsAdapter;
import org.smartregister.reveal.p2p.ui.adapter.P2pLocationAdapter;

import java.util.List;

public class P2pMyFormsActivity extends AppCompatActivity implements P2pMyFormsContract.View {

    public static final String EXTRA_OPEN_ALL_FORMS = "extra_open_all_forms";

    private P2pMyFormsContract.Presenter presenter;

    private TextView tvHeaderTitle;
    private TextView tvFormsSubtitle;
    private TextView tvConnectedDevicesCount;
    private TextView btnChangeLocation;
    private TextView btnAddTestForm;

    private View layoutLocationStep;
    private TextView tvAllLocationsCount;
    private RecyclerView rvLocations;
    private Button btnConfirmLocations;

    private View layoutFormsStep;
    private CheckBox cbCatPlans;
    private CheckBox cbCatLocations;
    private CheckBox cbCatStructures;
    private CheckBox cbCatTasks;
    private CheckBox cbCatEvents;
    private TextView tvCatPlansCount;
    private TextView tvCatLocationsCount;
    private TextView tvCatStructuresCount;
    private TextView tvCatTasksCount;
    private TextView tvCatEventsCount;
    private RecyclerView rvMyForms;
    private LinearLayout layoutEmptyForms;
    private Button btnSendSelectedForms;
    private ProgressBar progressMyForms;

    private P2pLocationAdapter locationAdapter;
    private P2pFormsAdapter formsAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_p2p_my_forms);

        tvHeaderTitle = findViewById(R.id.tvHeaderTitle);
        tvFormsSubtitle = findViewById(R.id.tvFormsSubtitle);
        tvConnectedDevicesCount = findViewById(R.id.tvConnectedDevicesCount);
        btnChangeLocation = findViewById(R.id.btnChangeLocation);
        btnAddTestForm = findViewById(R.id.btnAddTestForm);

        layoutLocationStep = findViewById(R.id.layoutLocationStep);
        tvAllLocationsCount = findViewById(R.id.tvAllLocationsCount);
        rvLocations = findViewById(R.id.rvLocations);
        btnConfirmLocations = findViewById(R.id.btnConfirmLocations);

        layoutFormsStep = findViewById(R.id.layoutFormsStep);
        cbCatPlans = findViewById(R.id.cbCatPlans);
        cbCatLocations = findViewById(R.id.cbCatLocations);
        cbCatStructures = findViewById(R.id.cbCatStructures);
        cbCatTasks = findViewById(R.id.cbCatTasks);
        cbCatEvents = findViewById(R.id.cbCatEvents);
        tvCatPlansCount = findViewById(R.id.tvCatPlansCount);
        tvCatLocationsCount = findViewById(R.id.tvCatLocationsCount);
        tvCatStructuresCount = findViewById(R.id.tvCatStructuresCount);
        tvCatTasksCount = findViewById(R.id.tvCatTasksCount);
        tvCatEventsCount = findViewById(R.id.tvCatEventsCount);
        rvMyForms = findViewById(R.id.rvMyForms);
        layoutEmptyForms = findViewById(R.id.layoutEmptyForms);
        btnSendSelectedForms = findViewById(R.id.btnSendSelectedForms);
        progressMyForms = findViewById(R.id.progressMyForms);

        findViewById(R.id.btnBackMyForms).setOnClickListener(v -> {
            if (!presenter.onBackPressedInFormsStep()) {
                finish();
            }
        });

        locationAdapter = new P2pLocationAdapter(selected -> {
            if (selected.isEmpty()) {
                btnConfirmLocations.setText("Continue (Select at least 1)");
                btnConfirmLocations.setEnabled(false);
            } else {
                btnConfirmLocations.setText("Continue with " + selected.size() + " Location(s)");
                btnConfirmLocations.setEnabled(true);
            }
        });
        rvLocations.setLayoutManager(new LinearLayoutManager(this));
        rvLocations.setAdapter(locationAdapter);

        formsAdapter = new P2pFormsAdapter(
                this::showFormDetailsDialog,
                null
        );
        rvMyForms.setLayoutManager(new LinearLayoutManager(this));
        rvMyForms.setAdapter(formsAdapter);

        findViewById(R.id.cardAllLocations).setOnClickListener(v ->
                presenter.onLocationsConfirmed(locationAdapter.getSelectedLocations(), true)
        );

        btnConfirmLocations.setOnClickListener(v ->
                presenter.onLocationsConfirmed(locationAdapter.getSelectedLocations(), false)
        );

        btnChangeLocation.setOnClickListener(v -> presenter.onChangeLocationClicked());

        btnAddTestForm.setOnClickListener(v -> showCreateTestFormDialog());

        setupCategoryRow(R.id.rowCatPlans, cbCatPlans);
        setupCategoryRow(R.id.rowCatLocations, cbCatLocations);
        setupCategoryRow(R.id.rowCatStructures, cbCatStructures);
        setupCategoryRow(R.id.rowCatTasks, cbCatTasks);
        setupCategoryRow(R.id.rowCatEvents, cbCatEvents);

        btnSendSelectedForms.setVisibility(View.GONE);

        presenter = new P2pMyFormsPresenter();
        presenter.attachView(this);
    }

    private void setupCategoryRow(int rowId, CheckBox cb) {
        findViewById(rowId).setOnClickListener(v -> {
            cb.setChecked(!cb.isChecked());
            notifySelectionChanged();
        });
        cb.setOnCheckedChangeListener((buttonView, isChecked) -> notifySelectionChanged());
    }

    private void notifySelectionChanged() {
        presenter.onSelectionOrCategoryChanged(
                cbCatPlans.isChecked(),
                cbCatLocations.isChecked(),
                cbCatStructures.isChecked(),
                cbCatTasks.isChecked(),
                cbCatEvents.isChecked(),
                formsAdapter.getSelectedForms()
        );
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean openAll = getIntent().getBooleanExtra(EXTRA_OPEN_ALL_FORMS, false);
        presenter.onResume(openAll);
    }

    @Override
    protected void onPause() {
        presenter.onPause();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (!presenter.onBackPressedInFormsStep()) {
            super.onBackPressed();
        }
    }

    @Override
    public void showLoading(boolean visible) {
        progressMyForms.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    @Override
    public void updateConnectedBanner(int connectedCount) {
        if (connectedCount > 0) {
            tvConnectedDevicesCount.setText("Connected: " + connectedCount + " peer(s)");
        } else {
            tvConnectedDevicesCount.setText("Not connected to any peer");
        }
        notifySelectionChanged();
    }

    @Override
    public void updateLocationStepSummary(int totalPlansCount, List<P2pLocationOption> locations, int totalEventsCount) {
        tvAllLocationsCount.setText(totalPlansCount + " plans • " + locations.size()
                + " locations • " + totalEventsCount + " events");
        locationAdapter.submitList(locations);
    }

    @Override
    public void showLocationStep(List<P2pLocationOption> selectedLocations) {
        tvHeaderTitle.setText("Select Location / Area");
        tvFormsSubtitle.setText("Choose operational areas to sync");
        btnChangeLocation.setVisibility(View.GONE);
        layoutLocationStep.setVisibility(View.VISIBLE);
        layoutFormsStep.setVisibility(View.GONE);
    }

    @Override
    public void showFormsStep(
            String headerTitle,
            String subtitle,
            boolean showChangeLocation,
            List<P2pFormItem> filteredForms
    ) {
        tvHeaderTitle.setText(headerTitle);
        tvFormsSubtitle.setText(subtitle);
        btnChangeLocation.setVisibility(showChangeLocation ? View.VISIBLE : View.GONE);
        layoutLocationStep.setVisibility(View.GONE);
        layoutFormsStep.setVisibility(View.VISIBLE);

        formsAdapter.submitList(filteredForms);
        if (filteredForms.isEmpty()) {
            rvMyForms.setVisibility(View.GONE);
            layoutEmptyForms.setVisibility(View.VISIBLE);
        } else {
            rvMyForms.setVisibility(View.VISIBLE);
            layoutEmptyForms.setVisibility(View.GONE);
        }
    }

    @Override
    public void updateCategoryCounts(P2pCategoryCounts counts, int selectedEventsCount) {
        tvCatPlansCount.setText(String.valueOf(counts.getPlansCount()));
        tvCatLocationsCount.setText(String.valueOf(counts.getLocationsCount()));
        tvCatStructuresCount.setText(String.valueOf(counts.getStructuresCount()));
        tvCatTasksCount.setText(String.valueOf(counts.getTasksCount()));
        tvCatEventsCount.setText(String.valueOf(selectedEventsCount));
        notifySelectionChanged();
    }

    @Override
    public void updateDisplayedItems(List<P2pFormItem> items) {
        formsAdapter.submitList(items);
        if (items == null || items.isEmpty()) {
            rvMyForms.setVisibility(View.GONE);
            layoutEmptyForms.setVisibility(View.VISIBLE);
        } else {
            rvMyForms.setVisibility(View.VISIBLE);
            layoutEmptyForms.setVisibility(View.GONE);
        }
    }

    @Override
    public void updateSendButton(int connectedCount, String summaryLabel) {
        btnSendSelectedForms.setVisibility(View.GONE);
    }

    @Override
    public void navigateToTransferAutoSend() {
        startActivity(new Intent(this, P2pTransferActivity.class)
                .putExtra(P2pTransferActivity.EXTRA_AUTO_SEND, true));
    }

    @Override
    public void showToast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void showFormDetailsDialog(P2pFormItem item) {
        StringBuilder sb = new StringBuilder();
        sb.append("Form: ").append(item.getEventType()).append("\n");
        sb.append("Date: ").append(item.getEventDate()).append("\n");
        sb.append("Location: ").append(item.getLocationName()).append("\n");
        sb.append("Provider: ").append(item.getProviderId()).append("\n");
        sb.append("Status: ").append(item.getSyncStatus()).append("\n\n");
        sb.append("Captured Fields:\n");
        for (P2pFormField field : item.getFields()) {
            sb.append("• ").append(field.getLabel()).append(": ").append(field.getValue()).append("\n");
        }
        new AlertDialog.Builder(this)
                .setTitle(item.getEventType())
                .setMessage(sb.toString().trim())
                .setPositiveButton("Close", null)
                .show();
    }

    private void showCreateTestFormDialog() {
        List<P2pLocationOption> locs = presenter.getLocationsCache();
        if (locs.isEmpty()) {
            showToast("No locations found in database yet.");
            return;
        }
        String[] names = new String[locs.size()];
        for (int i = 0; i < locs.size(); i++) {
            names[i] = locs.get(i).getName();
        }
        new AlertDialog.Builder(this)
                .setTitle("Create Test Form in Location")
                .setItems(names, (d, idx) -> presenter.onCreateTestFormInLocation(locs.get(idx)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        if (presenter != null) {
            presenter.onDestroy();
        }
        super.onDestroy();
    }
}
