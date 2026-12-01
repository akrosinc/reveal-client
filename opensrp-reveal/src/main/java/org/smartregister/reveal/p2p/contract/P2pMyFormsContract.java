package org.smartregister.reveal.p2p.contract;

import org.smartregister.reveal.p2p.data.P2pFormRepositoryHelper;
import org.smartregister.reveal.p2p.model.P2pCategoryCounts;
import org.smartregister.reveal.p2p.model.P2pFormItem;
import org.smartregister.reveal.p2p.model.P2pLocationOption;
import org.smartregister.reveal.p2p.transport.P2pTransferListener;

import java.util.List;
import java.util.Set;

public interface P2pMyFormsContract {

    interface LocationsAndFormsCallback {
        void onLoaded(P2pFormRepositoryHelper.LocationAndFormsData data);
    }

    interface CategoryCountsCallback {
        void onLoaded(P2pCategoryCounts counts);
    }

    interface OutgoingBundleCallback {
        void onBuilt(P2pFormRepositoryHelper.OutgoingSyncBundle bundle);
    }

    interface BooleanCallback {
        void onResult(boolean success);
    }

    interface DisplayedItemsCallback {
        void onLoaded(List<P2pFormItem> items);
    }

    interface View extends BaseP2pContract.BaseView {
        void showLoading(boolean visible);

        void updateConnectedBanner(int connectedCount);

        void updateLocationStepSummary(
                int totalPlansCount,
                List<P2pLocationOption> locations,
                int totalEventsCount
        );

        void showLocationStep(List<P2pLocationOption> selectedLocations);

        void showFormsStep(
                String headerTitle,
                String subtitle,
                boolean showChangeLocation,
                List<P2pFormItem> filteredForms
        );

        void updateCategoryCounts(P2pCategoryCounts counts, int selectedEventsCount);

        void updateDisplayedItems(List<P2pFormItem> items);

        void updateSendButton(int connectedCount, String summaryLabel);

        void navigateToTransferAutoSend();
    }

    interface Presenter extends BaseP2pContract.BasePresenter<View> {
        void onResume(boolean openAllFormsDirectly);

        void onPause();

        void loadLocationsAndForms(boolean openAllFormsDirectly);

        void onLocationsConfirmed(List<P2pLocationOption> selectedLocations, boolean showAll);

        void onChangeLocationClicked();

        boolean onBackPressedInFormsStep();

        void onSelectionOrCategoryChanged(
                boolean includePlans,
                boolean includeLocations,
                boolean includeStructures,
                boolean includeTasks,
                boolean includeEvents,
                List<P2pFormItem> selectedForms
        );

        void onSendClicked(
                boolean includePlans,
                boolean includeLocations,
                boolean includeStructures,
                boolean includeTasks,
                boolean includeEvents,
                List<P2pFormItem> selectedForms
        );

        void onCreateTestFormInLocation(P2pLocationOption location);

        List<P2pLocationOption> getLocationsCache();

        P2pCategoryCounts getCurrentCategoryCounts();
    }

    interface Interactor extends BaseP2pContract.BaseInteractor {
        void registerListener(P2pTransferListener listener);

        void unregisterListener(P2pTransferListener listener);

        boolean isConnected();

        int getConnectedCount();

        void fetchLocationsAndForms(LocationsAndFormsCallback callback);

        void fetchCategoryCounts(
                Set<String> selectedLocationIds,
                List<P2pFormItem> filteredForms,
                CategoryCountsCallback callback
        );

        void fetchItemsForCategories(
                Set<String> selectedLocationIds,
                boolean includePlans,
                boolean includeLocations,
                boolean includeStructures,
                boolean includeTasks,
                boolean includeEvents,
                List<P2pFormItem> filteredEvents,
                DisplayedItemsCallback callback
        );

        void buildOutgoingSyncBundle(
                Set<String> selectedLocationIds,
                boolean includePlans,
                boolean includeLocations,
                boolean includeStructures,
                boolean includeTasks,
                boolean includeEvents,
                List<P2pFormItem> selectedForms,
                OutgoingBundleCallback callback
        );

        void setPendingSyncBundle(P2pFormRepositoryHelper.OutgoingSyncBundle bundle);

        void createTestForm(String locationId, String locationName, BooleanCallback callback);
    }
}
