package org.smartregister.reveal.contract;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.mapbox.geojson.Feature;
import com.mapbox.geojson.FeatureCollection;
import com.mapbox.mapboxsdk.geometry.LatLng;

import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.domain.Event;
import org.smartregister.domain.Location;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.domain.Task;
import org.smartregister.reveal.contract.UserLocationContract.UserLocationView;
import org.smartregister.reveal.model.CardDetails;
import org.smartregister.reveal.model.TaskDetails;
import org.smartregister.reveal.model.TaskFilterParams;
import org.smartregister.reveal.util.RevealJsonFormUtils;

import java.util.List;


public interface ListTaskContract {

    interface ListTaskView extends UserLocationView, BaseDrawerContract.DrawerActivity {

        void showProgressDialog(@StringRes int title, @StringRes int message, Object... formatArgs);

        void hideProgressDialog();

        Context getContext();

        void closeCardView(int id);

        void closeAllCardViews();

        void openFilterTaskActivity(TaskFilterParams filterParams);

        void openTaskRegister(TaskFilterParams filterParams);


//        void registerFamily();

        void openRCD();

        void openFormByTemplate(String formTemplate);

        void openFormByJson(String formTemplate);

//        void setGeoJsonSource(@NonNull FeatureCollection featureCollection, Feature operationalArea,List<Feature> adjacentOperationalAreas, boolean changeMapPosition);

        void setGeoJsonSourceWithParents(@NonNull FeatureCollection featureCollection, Feature operationalArea,List<Feature> adjacentOperationalAreas, boolean changeMapPosition, List<Feature> parentLocations);


        void displayNotification(int title, @StringRes int message, Object... formatArgs);

        void displayNotification(String message);

        void openCardView(CardDetails cardDetails);

        void startJsonForm(JSONObject form);

        void displaySelectedFeature(Feature feature, LatLng clickedPoint);

        void displaySelectedFeature(Feature feature, LatLng clickedPoint, double zoomlevel);

        void clearSelectedFeature();

        void displayToast(@StringRes int resourceId);

        RevealJsonFormUtils getJsonFormUtils();

        void focusOnUserLocation(boolean focusOnUserLocation);

        boolean isMyLocationComponentActive();

        void displayMarkStructureInactiveDialog();

        void displayEditCDDTaskCompleteDialog();

        /**
         * Shows a modal listing the tasks attached to a clicked location (polygon) and lets the
         * user pick one. Used when a location on an upper level of the hierarchy holds more than
         * one task. The chosen task is reported back via {@link Presenter#onTaskSelected(Task)}.
         */
        void displayTaskSelectionDialog(java.util.List<Task> tasks, String locationName, String locationId);

        /** Geographic level focused in the activity progress panel, or null for all levels. */
        @androidx.annotation.Nullable
        String getFocusedGeographicLevel();

        void setNumberOfFilters(int numberOfFilters);

        void setSearchPhrase(String searchPhrase);

        void toggleProgressBarView(boolean syncing);

        void setOperationalArea(String operationalArea);
    }

    interface Presenter extends BaseContract.BasePresenter {

//        void onStructuresFetched(JSONObject structuresGeoJson, Feature operationalArea,List<Feature> adjacentOperationAreas, List<TaskDetails> taskDetailsList);

        void onStructuresAndParentsFetched(JSONObject structuresGeoJson, Feature operationalArea,List<Feature> adjacentOperationalAreas, List<TaskDetails> taskDetailsList,List<Feature> parentLocations);

//        void onStructuresFetched(JSONObject structuresGeoJson, Feature operationalArea,List<Feature> adjacentOperationalAreas,List<TaskDetails> taskDetailsList, String point, Boolean locationComponentActive);

        void onStructuresAndParentsFetched(JSONObject structuresGeoJson, Feature operationalArea,List<Feature> adjacentOperationalAreas,List<TaskDetails> taskDetailsList, String point, Boolean locationComponentActive,List<Feature> parentLocations);


        void onDrawerClosed();

        void resetFeatureTasks(String structureId, Task task);

        void onStructureAdded(Feature feature, JSONArray featureCoordinates, double zoomlevel);

        void onFormSaveFailure(String eventType);

        void onCardDetailsFetched(CardDetails cardDetails);

        void onInterventionFormDetailsFetched(CardDetails finalCardDetails);

        void onInterventionTaskInfoReset(boolean success);

        Feature getSelectedFeature();

        @StringRes
        int getInterventionLabel();

        void onMarkStructureInactiveConfirmed();

        void onEditCDDTaskCompleteStatusConfirmed(boolean isComplete);

        void onStructureMarkedInactive();

        void onMarkStructureIneligibleConfirmed();

        void onStructureMarkedIneligible();

        void validateUserLocation();

        void onFilterTasksClicked();

        void onOpenTaskRegisterClicked();

        void setTaskFilterParams(TaskFilterParams filterParams);

        void onEventFound(Event event);
      
        void findLastEvent(String featureId, String eventType);
      
        void onFociBoundaryLongClicked();

        void onCDDTaskCompleteStatusEdited(String businessStatus);

        /**
         * Called by the interactor with all tasks on a clicked location. If more than one task is
         * present the presenter opens a selection modal; otherwise it falls through to the normal
         * single-task flow.
         */
        void onTasksForLocationFetched(java.util.List<Task> tasks, Feature feature);

        /**
         * Called when the user picks a task from the selection modal. The presenter routes the
         * chosen task into the existing task-action launch flow.
         */
        void onTaskSelected(Task task);
    }
}
