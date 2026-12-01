package org.smartregister.reveal.p2p.interactor;

import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.p2p.contract.P2pMyFormsContract;
import org.smartregister.reveal.p2p.data.P2pFormRepositoryHelper;
import org.smartregister.reveal.p2p.model.P2pCategoryCounts;
import org.smartregister.reveal.p2p.model.P2pFormItem;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;
import org.smartregister.reveal.p2p.transport.P2pTransferListener;
import org.smartregister.reveal.util.AppExecutors;

import java.util.List;
import java.util.Set;

public class P2pMyFormsInteractor implements P2pMyFormsContract.Interactor {

    private AppExecutors getExecutors() {
        return RevealApplication.getInstance().getAppExecutors();
    }

    @Override
    public void registerListener(P2pTransferListener listener) {
        ConnectionHolder.listeners.add(listener);
    }

    @Override
    public void unregisterListener(P2pTransferListener listener) {
        ConnectionHolder.listeners.remove(listener);
    }

    @Override
    public boolean isConnected() {
        return ConnectionHolder.isConnected();
    }

    @Override
    public int getConnectedCount() {
        return ConnectionHolder.connectedCount();
    }

    @Override
    public void fetchLocationsAndForms(P2pMyFormsContract.LocationsAndFormsCallback callback) {
        getExecutors().diskIO().execute(() -> {
            P2pFormRepositoryHelper.LocationAndFormsData data = P2pFormRepositoryHelper.fetchLocationsAndForms();
            getExecutors().mainThread().execute(() -> callback.onLoaded(data));
        });
    }

    @Override
    public void fetchCategoryCounts(
            Set<String> selectedLocationIds,
            List<P2pFormItem> filteredForms,
            P2pMyFormsContract.CategoryCountsCallback callback
    ) {
        getExecutors().diskIO().execute(() -> {
            P2pCategoryCounts counts = P2pFormRepositoryHelper.fetchCategoryCounts(selectedLocationIds, filteredForms);
            getExecutors().mainThread().execute(() -> callback.onLoaded(counts));
        });
    }

    @Override
    public void fetchItemsForCategories(
            Set<String> selectedLocationIds,
            boolean includePlans,
            boolean includeLocations,
            boolean includeStructures,
            boolean includeTasks,
            boolean includeEvents,
            List<P2pFormItem> filteredEvents,
            P2pMyFormsContract.DisplayedItemsCallback callback
    ) {
        getExecutors().diskIO().execute(() -> {
            List<P2pFormItem> items = P2pFormRepositoryHelper.fetchItemsForCategories(
                    selectedLocationIds,
                    includePlans,
                    includeLocations,
                    includeStructures,
                    includeTasks,
                    includeEvents,
                    filteredEvents
            );
            getExecutors().mainThread().execute(() -> callback.onLoaded(items));
        });
    }

    @Override
    public void buildOutgoingSyncBundle(
            Set<String> selectedLocationIds,
            boolean includePlans,
            boolean includeLocations,
            boolean includeStructures,
            boolean includeTasks,
            boolean includeEvents,
            List<P2pFormItem> selectedForms,
            P2pMyFormsContract.OutgoingBundleCallback callback
    ) {
        getExecutors().diskIO().execute(() -> {
            P2pFormRepositoryHelper.OutgoingSyncBundle bundle = P2pFormRepositoryHelper.buildOutgoingSyncBundle(
                    selectedLocationIds,
                    includePlans,
                    includeLocations,
                    includeStructures,
                    includeTasks,
                    includeEvents,
                    selectedForms
            );
            getExecutors().mainThread().execute(() -> callback.onBuilt(bundle));
        });
    }

    @Override
    public void setPendingSyncBundle(P2pFormRepositoryHelper.OutgoingSyncBundle bundle) {
        ConnectionHolder.pendingSyncBundle = bundle;
        ConnectionHolder.pendingFormsToSend = bundle.forms;
    }

    @Override
    public void createTestForm(String locationId, String locationName, P2pMyFormsContract.BooleanCallback callback) {
        getExecutors().diskIO().execute(() -> {
            boolean ok = P2pFormRepositoryHelper.createTestFormForLocation(locationId, locationName);
            getExecutors().mainThread().execute(() -> callback.onResult(ok));
        });
    }

    @Override
    public void onDestroy() {
        // No-op
    }
}
