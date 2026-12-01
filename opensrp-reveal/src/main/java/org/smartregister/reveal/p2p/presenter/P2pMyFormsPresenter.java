package org.smartregister.reveal.p2p.presenter;

import org.smartregister.CoreLibrary;
import org.smartregister.reveal.p2p.contract.AbstractP2pPresenter;
import org.smartregister.reveal.p2p.contract.P2pMyFormsContract;
import org.smartregister.reveal.p2p.data.P2pFormRepositoryHelper;
import org.smartregister.reveal.p2p.interactor.P2pMyFormsInteractor;
import org.smartregister.reveal.p2p.model.P2pCategoryCounts;
import org.smartregister.reveal.p2p.model.P2pFormItem;
import org.smartregister.reveal.p2p.model.P2pLocationOption;
import org.smartregister.reveal.p2p.transport.FormBatch;
import org.smartregister.reveal.p2p.transport.P2pTransferListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import timber.log.Timber;

public class P2pMyFormsPresenter extends AbstractP2pPresenter<P2pMyFormsContract.View>
        implements P2pMyFormsContract.Presenter, P2pTransferListener {

    private final P2pMyFormsContract.Interactor interactor;

    private List<P2pFormItem> allFormsCache = Collections.emptyList();
    private List<P2pFormItem> filteredEventsCache = Collections.emptyList();
    private List<P2pLocationOption> locationOptionsCache = Collections.emptyList();
    private List<P2pLocationOption> lastSelectedLocations = Collections.emptyList();
    private P2pCategoryCounts currentCategoryCounts = null;
    private Set<String> currentSelectedLocationIds = Collections.emptySet();
    private boolean isShowingFormsStep = false;
    private boolean openedDirectlyToAllForms = false;

    public P2pMyFormsPresenter() {
        this(new P2pMyFormsInteractor());
    }

    public P2pMyFormsPresenter(P2pMyFormsContract.Interactor interactor) {
        this.interactor = interactor;
    }

    @Override
    public void onResume(boolean openAllFormsDirectly) {
        interactor.registerListener(this);
        withView(v -> v.updateConnectedBanner(interactor.getConnectedCount()));
        if (openAllFormsDirectly) {
            isShowingFormsStep = true;
            openedDirectlyToAllForms = true;
        }
        loadLocationsAndForms(openAllFormsDirectly);
    }

    @Override
    public void onPause() {
        interactor.unregisterListener(this);
    }

    @Override
    public void loadLocationsAndForms(boolean openAllFormsDirectly) {
        withView(v -> v.showLoading(true));
        interactor.fetchLocationsAndForms(data -> {
            locationOptionsCache = data.getLocations();
            allFormsCache = data.getAllForms();

            withView(v -> {
                v.showLoading(false);
                v.updateLocationStepSummary(data.getTotalPlansCount(), locationOptionsCache, allFormsCache.size());

                if (openAllFormsDirectly || locationOptionsCache.isEmpty()) {
                    onLocationsConfirmed(Collections.emptyList(), true);
                } else if (!isShowingFormsStep) {
                    v.showLocationStep(lastSelectedLocations);
                } else {
                    onLocationsConfirmed(lastSelectedLocations, lastSelectedLocations.isEmpty());
                }
            });
        });
    }

    @Override
    public void onLocationsConfirmed(List<P2pLocationOption> selectedLocations, boolean showAll) {
        lastSelectedLocations = showAll ? Collections.emptyList() : selectedLocations;
        isShowingFormsStep = true;

        try {
            String[] selectedIds = new String[selectedLocations.size()];
            for (int i = 0; i < selectedLocations.size(); i++) {
                selectedIds[i] = selectedLocations.get(i).getId();
            }
            if (CoreLibrary.getInstance().getP2POptions() != null) {
                CoreLibrary.getInstance().getP2POptions().setLocationsFilter(showAll ? new String[0] : selectedIds);
            }
        } catch (Exception e) {
            Timber.tag("P2pMyFormsPresenter").w(e, "Could not update P2POptions locationsFilter");
        }

        Set<String> selectedIdsSet = new HashSet<>();
        if (!showAll) {
            for (P2pLocationOption loc : selectedLocations) {
                selectedIdsSet.add(loc.getId());
            }
        }
        currentSelectedLocationIds = selectedIdsSet;

        List<P2pFormItem> filteredForms;
        if (showAll) {
            filteredForms = allFormsCache;
        } else {
            Set<String> selectedNamesSet = new HashSet<>();
            for (P2pLocationOption loc : selectedLocations) {
                selectedNamesSet.add(loc.getName().toLowerCase(Locale.ROOT));
            }
            filteredForms = new ArrayList<>();
            for (P2pFormItem form : allFormsCache) {
                if (P2pFormRepositoryHelper.doesFormMatchLocations(form, selectedIdsSet, selectedNamesSet)) {
                    filteredForms.add(form);
                }
            }
        }
        filteredEventsCache = filteredForms;

        String headerTitle;
        if (showAll) {
            headerTitle = "All Sync Data";
        } else if (selectedLocations.size() == 1) {
            headerTitle = selectedLocations.get(0).getName();
        } else {
            headerTitle = selectedLocations.size() + " Locations";
        }

        String subtitle;
        if (showAll) {
            subtitle = "Plans, Locations, Structures, Tasks & Events";
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < selectedLocations.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(selectedLocations.get(i).getName());
            }
            subtitle = sb.toString();
        }

        withView(v -> v.showFormsStep(
                headerTitle,
                subtitle,
                !locationOptionsCache.isEmpty(),
                filteredForms
        ));

        interactor.fetchCategoryCounts(selectedIdsSet, filteredForms, catCounts -> {
            currentCategoryCounts = catCounts;
            withView(v -> v.updateCategoryCounts(catCounts, filteredForms.size()));
        });
    }

    @Override
    public void onChangeLocationClicked() {
        isShowingFormsStep = false;
        withView(v -> v.showLocationStep(lastSelectedLocations));
    }

    @Override
    public boolean onBackPressedInFormsStep() {
        if (!openedDirectlyToAllForms && isShowingFormsStep && !locationOptionsCache.isEmpty()) {
            onChangeLocationClicked();
            return true;
        }
        return false;
    }

    @Override
    public void onSelectionOrCategoryChanged(
            boolean includePlans,
            boolean includeLocations,
            boolean includeStructures,
            boolean includeTasks,
            boolean includeEvents,
            List<P2pFormItem> selectedForms
    ) {
        int count = interactor.getConnectedCount();
        P2pCategoryCounts counts = currentCategoryCounts;
        List<String> summaryParts = new ArrayList<>();
        if (includePlans && counts != null && counts.getPlansCount() > 0) {
            summaryParts.add(counts.getPlansCount() + " Plans");
        }
        if (includeLocations && counts != null && counts.getLocationsCount() > 0) {
            summaryParts.add(counts.getLocationsCount() + " Locs");
        }
        if (includeStructures && counts != null && counts.getStructuresCount() > 0) {
            summaryParts.add(counts.getStructuresCount() + " Structs");
        }
        if (includeTasks && counts != null && counts.getTasksCount() > 0) {
            summaryParts.add(counts.getTasksCount() + " Tasks");
        }
        if (includeEvents && !selectedForms.isEmpty()) {
            summaryParts.add(selectedForms.size() + " Events");
        }

        String label;
        if (summaryParts.isEmpty()) {
            label = "Select items to send";
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < summaryParts.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(summaryParts.get(i));
            }
            label = sb.toString();
        }
        withView(v -> v.updateSendButton(count, label));
        interactor.fetchItemsForCategories(
                currentSelectedLocationIds,
                includePlans,
                includeLocations,
                includeStructures,
                includeTasks,
                includeEvents,
                filteredEventsCache,
                items -> withView(v -> v.updateDisplayedItems(items))
        );
    }

    @Override
    public void onSendClicked(
            boolean includePlans,
            boolean includeLocations,
            boolean includeStructures,
            boolean includeTasks,
            boolean includeEvents,
            List<P2pFormItem> selectedForms
    ) {
        if (!interactor.isConnected()) {
            withView(v -> v.showToast("Connect to another phone via Bluetooth or Hotspot first"));
            return;
        }
        if (!includePlans && !includeLocations && !includeStructures && !includeTasks
                && (!includeEvents || selectedForms.isEmpty())) {
            withView(v -> v.showToast("Please check at least one category or form to send"));
            return;
        }

        withView(v -> v.showLoading(true));
        interactor.buildOutgoingSyncBundle(
                currentSelectedLocationIds,
                includePlans,
                includeLocations,
                includeStructures,
                includeTasks,
                includeEvents,
                selectedForms,
                bundle -> withView(v -> {
                    v.showLoading(false);
                    if (bundle.totalItemsCount() == 0) {
                        v.showToast("Selected categories have 0 records to send");
                    } else {
                        interactor.setPendingSyncBundle(bundle);
                        v.navigateToTransferAutoSend();
                    }
                })
        );
    }

    @Override
    public void onCreateTestFormInLocation(P2pLocationOption location) {
        interactor.createTestForm(location.getId(), location.getName(), ok -> withView(v -> {
            if (ok) {
                v.showToast("Test form created in " + location.getName());
                loadLocationsAndForms(false);
            } else {
                v.showToast("Failed to create test form");
            }
        }));
    }

    @Override
    public List<P2pLocationOption> getLocationsCache() {
        return locationOptionsCache;
    }

    @Override
    public P2pCategoryCounts getCurrentCategoryCounts() {
        return currentCategoryCounts;
    }

    @Override
    public void onIncomingZipStarted(long totalBytes) {
    }

    @Override
    public void onIncomingZipProgress(long received, long total) {
    }

    @Override
    public void onIncomingBatchComplete(FormBatch.Message.Batch batch) {
        loadLocationsAndForms(false);
    }

    @Override
    public void onAckReceived(int count) {
    }

    @Override
    public void onConnectionClosed(String reason) {
        withView(v -> v.updateConnectedBanner(interactor.getConnectedCount()));
    }

    @Override
    public void onPeerCountChanged(int connectedCount) {
        withView(v -> v.updateConnectedBanner(connectedCount));
    }

    @Override
    public void onDestroy() {
        interactor.unregisterListener(this);
        interactor.onDestroy();
        super.onDestroy();
    }
}
