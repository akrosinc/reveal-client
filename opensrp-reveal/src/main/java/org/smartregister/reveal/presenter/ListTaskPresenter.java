package org.smartregister.reveal.presenter;

import static android.content.DialogInterface.BUTTON_NEGATIVE;
import static android.content.DialogInterface.BUTTON_NEUTRAL;
import static android.content.DialogInterface.BUTTON_POSITIVE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.TEXT;
import static com.vijay.jsonwizard.constants.JsonFormConstants.VALUE;
import static org.smartregister.domain.LocationProperty.PropertyStatus.INACTIVE;
import static org.smartregister.reveal.contract.ListTaskContract.ListTaskView;
import static org.smartregister.reveal.util.Constants.Action.HABITAT_SURVEY;
import static org.smartregister.reveal.util.Constants.Action.INDEX_CASE;
import static org.smartregister.reveal.util.Constants.Action.LSM_HOUSEHOLD_SURVEY;
import static org.smartregister.reveal.util.Constants.Action.MDA_ONCHOCERCIASIS_SURVEY;
import static org.smartregister.reveal.util.Constants.Action.MDA_SURVEY;
import static org.smartregister.reveal.util.Constants.Action.RCD;
import static org.smartregister.reveal.util.Constants.Action.SECONDARY_INDEX_CASE;
import static org.smartregister.reveal.util.Constants.Action.STRUCTURE_SURVEY;
import static org.smartregister.reveal.util.Constants.BUILD_COUNTRY;
import static org.smartregister.reveal.util.Constants.BusinessStatus.COMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.INCOMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.INDEX_CASE_COMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.INDEX_CASE_NOT_VISITED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.INDEX_COMPLETE_RCD_INCOMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.IN_PROGRESS;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NOT_ELIGIBLE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NOT_SPRAYABLE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NOT_SPRAYED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NOT_VISITED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NO_APPROPRIATE_ADULT_AVAILABLE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NO_ONE_HOME;
import static org.smartregister.reveal.util.Constants.BusinessStatus.PARTIALLY_SPRAYED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.RCD_COMPLETE_INDEX_INCOMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.RCD_INCOMPLETE_INDEX_INCOMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.RCD_PARTIALLY_COMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.SECONDARY_INDEX_CASE_COMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.SECONDARY_INDEX_CASE_NOT_VISITED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.SPRAYED;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.STRUCTURE_ID;
import static org.smartregister.reveal.util.Constants.DateFormat.EVENT_DATE_FORMAT_XXX;
import static org.smartregister.reveal.util.Constants.DateFormat.EVENT_DATE_FORMAT_Z;
import static org.smartregister.reveal.util.Constants.EventType.HABITAT_SURVEY_EVENT;
import static org.smartregister.reveal.util.Constants.EventType.LSM_HOUSEHOLD_SURVEY_EVENT;
import static org.smartregister.reveal.util.Constants.EventType.MDA_ONCHO_EVENT;
import static org.smartregister.reveal.util.Constants.EventType.MDA_SURVEY_EVENT;
import static org.smartregister.reveal.util.Constants.EventType.RCD_EVENT;
import static org.smartregister.reveal.util.Constants.EventType.STRUCTURE_SURVEY_EVENT;
import static org.smartregister.reveal.util.Constants.GeoJSON.FEATURES;
import static org.smartregister.reveal.util.Constants.GeoJSON.TYPE;
import static org.smartregister.reveal.util.Constants.Intervention.CDD_SUPERVISION;
import static org.smartregister.reveal.util.Constants.Intervention.CELL_COORDINATION;
import static org.smartregister.reveal.util.Constants.Intervention.IRS;
import static org.smartregister.reveal.util.Constants.Intervention.IRS_VERIFICATION;
import static org.smartregister.reveal.util.Constants.Intervention.LARVAL_DIPPING;
import static org.smartregister.reveal.util.Constants.Intervention.MOSQUITO_COLLECTION;
import static org.smartregister.reveal.util.Constants.Intervention.PAOT;
import static org.smartregister.reveal.util.Constants.Intervention.REGISTER_FAMILY;
import static org.smartregister.reveal.util.Constants.Intervention.SURVEY;
import static org.smartregister.reveal.util.Constants.JsonForm.DISTRICT_NAME;
import static org.smartregister.reveal.util.Constants.JsonForm.ENCOUNTER_TYPE;
import static org.smartregister.reveal.util.Constants.JsonForm.HH_ID;
import static org.smartregister.reveal.util.Constants.JsonForm.LOCATION_COMPONENT_ACTIVE;
import static org.smartregister.reveal.util.Constants.JsonForm.PROVINCE_NAME;
import static org.smartregister.reveal.util.Constants.JsonForm.VALID_OPERATIONAL_AREA;
import static org.smartregister.reveal.util.Constants.LARVAL_DIPPING_EVENT;
import static org.smartregister.reveal.util.Constants.MOSQUITO_COLLECTION_EVENT;
import static org.smartregister.reveal.util.Constants.Map.CLICK_SELECT_RADIUS;
import static org.smartregister.reveal.util.Constants.Properties.COMPOUND_ID;
import static org.smartregister.reveal.util.Constants.Properties.FAMILY_MEMBER_NAMES;
import static org.smartregister.reveal.util.Constants.Properties.FEATURE_SELECT_TASK_BUSINESS_STATUS;
import static org.smartregister.reveal.util.Constants.Properties.FORM_FOR_TASK;
import static org.smartregister.reveal.util.Constants.Properties.FORM_JSON_FOR_TASK;
import static org.smartregister.reveal.util.Constants.Properties.FORM_TEMPLATE;
import static org.smartregister.reveal.util.Constants.Properties.HOUSEHOLD_ID;
import static org.smartregister.reveal.util.Constants.Properties.LOCATION_STATUS;
import static org.smartregister.reveal.util.Constants.Properties.STRUCTURE_NAME;
import static org.smartregister.reveal.util.Constants.Properties.TASK_BUSINESS_STATUS;
import static org.smartregister.reveal.util.Constants.Properties.TASK_CODE;
import static org.smartregister.reveal.util.Constants.Properties.TASK_CODE_LIST;
import static org.smartregister.reveal.util.Constants.Properties.TASK_IDENTIFIER;
import static org.smartregister.reveal.util.Constants.Properties.TASK_STATUS;
import static org.smartregister.reveal.util.Constants.REGISTER_STRUCTURE_EVENT;
import static org.smartregister.reveal.util.Constants.SPRAY_EVENT;
import static org.smartregister.reveal.util.Constants.USER_NAME;
import static org.smartregister.reveal.util.Country.GDRS;
import static org.smartregister.reveal.util.Utils.buildCountryHasIndicators;
import static org.smartregister.reveal.util.Utils.formatDate;
import static org.smartregister.reveal.util.Utils.getMaxZoomLevel;
import static org.smartregister.reveal.util.Utils.getPropertyValue;
import static org.smartregister.reveal.util.Utils.isFocusInvestigation;
import static org.smartregister.reveal.util.Utils.isFocusInvestigationOrMDA;
import static org.smartregister.reveal.util.Utils.isKenyaMDALite;
import static org.smartregister.reveal.util.Utils.isRwandaMDALite;
import static org.smartregister.reveal.util.Utils.isZambiaIRSLite;
import static org.smartregister.reveal.util.Utils.logAdminPassRequiredEvent;
import static org.smartregister.reveal.util.Utils.validateFarStructures;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.PointF;
import android.graphics.RectF;
import android.location.Location;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import androidx.core.util.Pair;
import com.google.firebase.analytics.FirebaseAnalytics;
import com.google.gson.JsonElement;
import com.mapbox.geojson.Feature;
import com.mapbox.geojson.FeatureCollection;
import com.mapbox.geojson.Point;
import com.mapbox.mapboxsdk.geometry.LatLng;
import com.mapbox.mapboxsdk.maps.MapboxMap;

import com.vijay.jsonwizard.constants.JsonFormConstants;

import java.util.UUID;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.domain.Event;
import org.smartregister.domain.HdssCompoundHousehold;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.domain.Task;
import org.smartregister.domain.Task.TaskStatus;
import org.smartregister.reveal.R;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.contract.BaseDrawerContract;
import org.smartregister.reveal.contract.ListTaskContract;
import org.smartregister.reveal.contract.PasswordRequestCallback;
import org.smartregister.reveal.contract.UserLocationContract.UserLocationCallback;
import org.smartregister.reveal.interactor.ListTaskInteractor;
import org.smartregister.reveal.model.CardDetails;
import org.smartregister.reveal.model.FamilyCardDetails;
import org.smartregister.reveal.model.IRSVerificationCardDetails;
import org.smartregister.reveal.model.MosquitoHarvestCardDetails;
import org.smartregister.reveal.model.SprayCardDetails;
import org.smartregister.reveal.model.SurveyCardDetails;
import org.smartregister.reveal.model.TaskDetails;
import org.smartregister.reveal.model.TaskFilterParams;
import org.smartregister.reveal.repository.RevealMappingHelper;
import org.smartregister.reveal.task.IndicatorsCalculatorTask;
import org.smartregister.reveal.test.GDRSActivity;
import org.smartregister.reveal.util.AlertDialogUtils;
import org.smartregister.reveal.util.CardDetailsUtil;
import org.smartregister.reveal.util.Constants;
import org.smartregister.reveal.util.Constants.CONFIGURATION;
import org.smartregister.reveal.util.Constants.Filter;
import org.smartregister.reveal.util.Constants.Intervention;
import org.smartregister.reveal.util.Constants.JsonForm;
import org.smartregister.reveal.util.Constants.Properties;
import org.smartregister.reveal.util.Country;
import org.smartregister.reveal.util.PasswordDialogUtils;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.reveal.util.RevealJsonFormUtils;
import org.smartregister.reveal.view.EditFociBoundaryActivity;
import org.smartregister.util.JsonFormUtils;
import org.smartregister.util.Utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import timber.log.Timber;


/**
 * Created by samuelgithengi on 11/27/18.
 */
public class ListTaskPresenter implements ListTaskContract.Presenter, PasswordRequestCallback,
        UserLocationCallback {

    private List<Feature> adjacentOperationAreas;

    private ListTaskView listTaskView;

    private ListTaskInteractor listTaskInteractor;

    private PreferencesUtil prefsUtil;

    private FeatureCollection featureCollection;

    private List<Feature> filterFeatureCollection;

    private List<Feature> searchFeatureCollection;

    private Feature operationalArea;

    private Feature selectedFeature;

    private String selectedFeatureInterventionType;

  private String formForTask;
  private String formTemplate;
  private String formJson;

    private LatLng clickedPoint;

    private AlertDialog passwordDialog;

    /** Map feature properties written from LocationProperty (geographicLevel, parentId). */
    private static final String GEOGRAPHIC_LEVEL = "geographicLevel";

    private static final String PARENT_ID = "parentId";

    /** Password dialog for site tasks (site_admin_password_not_near_structures). */
    private AlertDialog sitePasswordDialog;

    /**
     * Points of the selected site while a site location check runs (set by
     * {@link #checkUserLocationThenOpen()}); null when the structure check applies.
     */
    private List<LatLng> siteCheckPoints;

    /** Tasks of the tapped location waiting for the location check before the task list opens. */
    private List<Task> pendingTaskList;

    private String pendingTaskListLocationName;

    /** Feature whose location check passed when its task list was shown; skips a second check. */
    private String locationCheckedFeatureId;

    private ValidateUserLocationPresenter locationPresenter;

    private CardDetails cardDetails;

    private boolean changeInterventionStatus;

    private BaseDrawerContract.Presenter drawerPresenter;

    private RevealJsonFormUtils jsonFormUtils;

    private boolean changeMapPosition;

    private RevealApplication revealApplication;

    private RevealMappingHelper mappingHelper;

    private boolean markStructureIneligibleConfirmed;

    private boolean markStructureIneligibleSelected;

    private String reasonUnEligible;

    private boolean isTasksFiltered;

    private String searchPhrase;

    private TaskFilterParams filterParams;

    private MapboxMap mapboxMap;

    private final String USER_INTERACTS_WITH_STRUCTURE = "user_interacts_with_structure";


    public ListTaskPresenter(ListTaskView listTaskView, BaseDrawerContract.Presenter drawerPresenter) {
        this.listTaskView = listTaskView;
        this.drawerPresenter = drawerPresenter;
        listTaskInteractor = new ListTaskInteractor(this);
        passwordDialog = PasswordDialogUtils.initPasswordDialog(listTaskView.getContext(), this);
        sitePasswordDialog = PasswordDialogUtils.initPasswordDialog(listTaskView.getContext(), this, true);
        locationPresenter = new ValidateUserLocationPresenter(listTaskView, this);
        prefsUtil = PreferencesUtil.getInstance();
        jsonFormUtils = listTaskView.getJsonFormUtils();
        setChangeMapPosition(true);
        revealApplication = RevealApplication.getInstance();
        mappingHelper = new RevealMappingHelper();
    }

    @Override
    public void onDrawerClosed() {
        if (drawerPresenter.isChangedCurrentSelection()) {
            listTaskView.showProgressDialog(R.string.fetching_structures_title, R.string.fetching_structures_message);
//            listTaskInteractor.fetchLocations(prefsUtil.getCurrentPlanId(), prefsUtil.getCurrentOperationalArea());
            listTaskInteractor.fetchLocationsWithParents(prefsUtil.getCurrentPlanId(), prefsUtil.getCurrentOperationalArea());
        }
    }

    public void refreshStructures(boolean localSyncDone) {
        if (localSyncDone) {
            setChangeMapPosition(false);
        } else {
            setChangeMapPosition(true);
        }
        listTaskView.showProgressDialog(R.string.fetching_structures_title, R.string.fetching_structures_message);
        listTaskInteractor.fetchLocationsWithParents(prefsUtil.getCurrentPlanId(), prefsUtil.getCurrentOperationalArea());
    }

//    @Override
//    public void onStructuresFetched(JSONObject structuresGeoJson, Feature operationalArea,List<Feature> adjacentOperationalAreas, List<TaskDetails> taskDetailsList, String point, Boolean locationComponentActive) {
//        prefsUtil.setCurrentOperationalArea(operationalArea.getStringProperty(Constants.Properties.LOCATION_NAME));
//        listTaskView.setOperationalArea(prefsUtil.getCurrentOperationalArea());
//        onStructuresFetched(structuresGeoJson, operationalArea, adjacentOperationalAreas, taskDetailsList);
//        onAddStructureClicked(locationComponentActive, point);
//    }

    @Override
    public void onStructuresAndParentsFetched(JSONObject structuresGeoJson, Feature operationalArea, List<Feature> adjacentOperationalAreas, List<TaskDetails> taskDetailsList, String point, Boolean locationComponentActive, List<Feature> parentLocations) {
        prefsUtil.setCurrentOperationalArea(operationalArea.getStringProperty(Constants.Properties.LOCATION_NAME));
        listTaskView.setOperationalArea(prefsUtil.getCurrentOperationalArea());
        onStructuresAndParentsFetched(structuresGeoJson, operationalArea, adjacentOperationalAreas, taskDetailsList, parentLocations);
        onAddStructureClicked(locationComponentActive, point);
    }

//    @Override
//    public void onStructuresFetched(JSONObject structuresGeoJson, Feature operationalArea, List<Feature> adjacentOperationalAreas, List<TaskDetails> taskDetailsList) {
//        listTaskView.hideProgressDialog();
//        setChangeMapPosition(drawerPresenter.isChangedCurrentSelection() || (drawerPresenter.isChangedCurrentSelection() && changeMapPosition));
//        drawerPresenter.setChangedCurrentSelection(false);
//        if (structuresGeoJson.has(FEATURES) && StringUtils.isNotBlank(PreferencesUtil.getInstance().getCurrentPlanId())) {
//            featureCollection = FeatureCollection.fromJson(structuresGeoJson.toString());
//            isTasksFiltered = false;
//            if (filterParams != null && !filterParams.getCheckedFilters().isEmpty() && StringUtils.isBlank(searchPhrase)) {
//                filterFeatureCollection = null;
//                filterTasks(filterParams);
//            } else if (filterParams != null && !filterParams.getCheckedFilters().isEmpty()) {
//                searchFeatureCollection = null;
//                searchTasks(searchPhrase);
//            } else {
//                listTaskView.setGeoJsonSource(getFeatureCollection(), operationalArea, adjacentOperationalAreas, isChangeMapPosition());
//            }
//            this.operationalArea = operationalArea;
//            this.adjacentOperationAreas = adjacentOperationalAreas;
//            if (Utils.isEmptyCollection(getFeatureCollection().features())) {
//                listTaskView.displayNotification(R.string.fetching_structures_title, R.string.no_structures_found);
//            }
//        } else {
//            try {
//                structuresGeoJson.put(FEATURES, new JSONArray());
//                listTaskView.setGeoJsonSource(FeatureCollection.fromJson(structuresGeoJson.toString()), operationalArea, adjacentOperationalAreas, isChangeMapPosition());
//                listTaskView.clearSelectedFeature();
//                listTaskView.closeCardView(R.id.btn_collapse_spray_card_view);
//            } catch (JSONException e) {
//                Timber.tag("Reveal Exception").w("error resetting structures");
//            }
//        }
//
//        if (taskDetailsList != null && buildCountryHasIndicators()) {
//            new IndicatorsCalculatorTask(listTaskView.getActivity(), taskDetailsList).execute();
//        }
//    }

    @Override
    public void onStructuresAndParentsFetched(JSONObject structuresGeoJson, Feature operationalArea, List<Feature> adjacentOperationalAreas, List<TaskDetails> taskDetailsList, List<Feature> parentLocations) {
        listTaskView.hideProgressDialog();
        setChangeMapPosition(drawerPresenter.isChangedCurrentSelection() || (drawerPresenter.isChangedCurrentSelection() && changeMapPosition));
        drawerPresenter.setChangedCurrentSelection(false);
        if (structuresGeoJson.has(FEATURES) && StringUtils.isNotBlank(PreferencesUtil.getInstance().getCurrentPlanId())) {
            Timber.tag("WriteValue").i("fetchLocationsWithParents structuresGeoJson .has(FEATURES)");

            featureCollection = FeatureCollection.fromJson(structuresGeoJson.toString());
            if (featureCollection !=null && featureCollection.features()!=null){
                Timber.tag("WriteValue").i("fetchLocationsWithParents featureCollection %s",featureCollection.features().size());
            }
            isTasksFiltered = false;
            if (filterParams != null && !filterParams.getCheckedFilters().isEmpty() && StringUtils.isBlank(searchPhrase)) {
                filterFeatureCollection = null;
                filterTasks(filterParams);
            } else if (filterParams != null && !filterParams.getCheckedFilters().isEmpty()) {
                searchFeatureCollection = null;
                searchTasks(searchPhrase);
            } else {
                listTaskView.setGeoJsonSourceWithParents(getFeatureCollection(), operationalArea, adjacentOperationalAreas, isChangeMapPosition(), parentLocations);
            }
            this.operationalArea = operationalArea;
            this.adjacentOperationAreas = adjacentOperationalAreas;
            if (Utils.isEmptyCollection(getFeatureCollection().features())) {
                listTaskView.displayNotification(R.string.fetching_structures_title, R.string.no_structures_found);
            }
        } else {
            try {
                structuresGeoJson.put(FEATURES, new JSONArray());
                listTaskView.setGeoJsonSourceWithParents(FeatureCollection.fromJson(structuresGeoJson.toString()), operationalArea, adjacentOperationalAreas, isChangeMapPosition(), parentLocations);
                listTaskView.clearSelectedFeature();
                listTaskView.closeCardView(R.id.btn_collapse_spray_card_view);
            } catch (JSONException e) {
                Timber.tag("Reveal Exception").w("error resetting structures");
            }
        }

        if (taskDetailsList != null && buildCountryHasIndicators()) {
            new IndicatorsCalculatorTask(listTaskView.getActivity(), taskDetailsList).execute();
        }
    }


    public void onMapReady() {
        String planId = PreferencesUtil.getInstance().getCurrentPlanId();
        String operationalArea = PreferencesUtil.getInstance().getCurrentOperationalArea();

        if (StringUtils.isNotBlank(planId) &&
                StringUtils.isNotBlank(operationalArea)) {
            listTaskInteractor.fetchLocationsWithParents(planId, operationalArea);
        } else {
            drawerPresenter.getView().lockNavigationDrawerForSelection();
        }
    }

    public void onMapClicked(MapboxMap mapboxMap, LatLng point, boolean isLongclick) {
        double currentZoom = mapboxMap.getCameraPosition().zoom;
        if (currentZoom < getMaxZoomLevel()) {
            Timber.tag("Reveal Exception").w("onMapClicked Current Zoom level" + currentZoom);
            // Tasks can now live on upper-level polygons (operational area / admin ancestors). At
            // these zoom levels we no longer force "zoom in to select a structure"; instead, if the
            // clicked polygon carries tasks, open a modal to pick one. Only fall back to the zoom
            // toast when the click does not land on a task-bearing polygon.
            this.clickedPoint = point;
            this.mapboxMap = mapboxMap;
            Feature upperLevelFeature = queryClickedPolygonFeature(mapboxMap, point);
            if (upperLevelFeature != null && (getTaskCount(upperLevelFeature) > 0
                    || org.smartregister.reveal.util.DeviceTaskCreation.canCreateAt(upperLevelFeature.id()))) {
                onUpperLevelFeatureSelected(upperLevelFeature);
            } else if (StringUtils.isNotBlank(listTaskView.getFocusedGeographicLevel())) {
                notifyNoTaskOnFocusedLevel();
            } else {
                listTaskView.displayToast(R.string.zoom_in_to_select);
            }
            return;
        }
        this.clickedPoint = point;
        this.mapboxMap = mapboxMap;
        final PointF pixel = mapboxMap.getProjection().toScreenLocation(point);
        Context context = listTaskView.getContext();
        List<Feature> features = mapboxMap.queryRenderedFeatures(pixel,
                context.getString(R.string.reveal_layer_polygons), context.getString(R.string.reveal_layer_points));
        if (features.isEmpty()) {//try to increase the click area
            RectF clickArea = new RectF(pixel.x - CLICK_SELECT_RADIUS,
                    pixel.y + CLICK_SELECT_RADIUS, pixel.x + CLICK_SELECT_RADIUS,
                    pixel.y - CLICK_SELECT_RADIUS);
            features = mapboxMap.queryRenderedFeatures(clickArea,
                    context.getString(R.string.reveal_layer_polygons), context.getString(R.string.reveal_layer_points));
            Timber.d("Selected structure after increasing click area: " + features.size());
            if (features.size() == 1) {
                Feature picked = pickFeature(features);
                if (picked != null) {
                    onFeatureSelected(picked, isLongclick);
                } else {
                    notifyNoTaskOnFocusedLevel();
                }
            } else {
                Timber.d("Not Selected structure after increasing click area: " + features.size());
            }
        } else {
            Feature picked = pickFeature(features);
            if (picked != null) {
                onFeatureSelected(picked, isLongclick);
            } else {
                notifyNoTaskOnFocusedLevel();
            }
            if (features.size() > 1) {
                Timber.w("Selected more than 1 structure: " + features.size());
            }
        }

    }

    private void onFeatureSelected(Feature feature, boolean isLongclick) {
        Timber.tag("TestFrag").i("ListTaskPresenter onFeatureSelected feature clicked feature=%s",feature.id());
        resetLocationCheckState();
        this.selectedFeature = feature;
        this.changeInterventionStatus = false;
        markStructureIneligibleSelected = false;
        cardDetails = null;

        listTaskView.closeAllCardViews();
        listTaskView.displaySelectedFeature(feature, clickedPoint);
        if (isLongclick && (getBuildCountry() != Country.ZAMBIA
                || getBuildCountry() != Country.SENEGAL || getBuildCountry() != Country.SENEGAL_EN)) {
            onFeatureSelectedByLongClick(feature);
        } else {
            onFeatureSelectedByNormalClick(feature);
        }
    }

    @NonNull
    private Country getBuildCountry() {
        return PreferencesUtil.getInstance().getBuildCountry();
    }

    /**
     * Queries the polygon layer at the clicked point and returns the first matching feature, or
     * {@code null} if none. Used at low zoom to detect clicks on upper-level (OA/admin) polygons.
     */
    private Feature queryClickedPolygonFeature(MapboxMap mapboxMap, LatLng point) {
        final PointF pixel = mapboxMap.getProjection().toScreenLocation(point);
        Context context = listTaskView.getContext();
        List<Feature> features = mapboxMap.queryRenderedFeatures(pixel,
                context.getString(R.string.reveal_layer_polygons));
        if (features.isEmpty()) {
            RectF clickArea = new RectF(pixel.x - CLICK_SELECT_RADIUS,
                    pixel.y + CLICK_SELECT_RADIUS, pixel.x + CLICK_SELECT_RADIUS,
                    pixel.y - CLICK_SELECT_RADIUS);
            features = mapboxMap.queryRenderedFeatures(clickArea,
                    context.getString(R.string.reveal_layer_polygons));
        }
        return pickFeature(features);
    }

    /**
     * Picks the clicked feature. When a geographic level is focused in the activity progress panel,
     * a feature of that level wins over overlapping features of other levels (e.g. a district
     * polygon under a catchment). Otherwise the first feature is used.
     */
    private Feature pickFeature(List<Feature> features) {
        if (features == null || features.isEmpty()) {
            return null;
        }
        String focusedLevel = listTaskView.getFocusedGeographicLevel();
        if (StringUtils.isNotBlank(focusedLevel)) {
            // Strict: only a feature of the focused level can be selected.
            for (Feature candidate : features) {
                if (focusedLevel.equals(getPropertyValue(candidate, Properties.PROGRESS_GEOGRAPHIC_LEVEL))) {
                    return candidate;
                }
            }
            return null;
        }
        // No level focus: a feature that carries a task wins over task-less ones (upper-level
        // polygons the user may create tasks on overlap their children).
        for (Feature candidate : features) {
            if (candidate.hasProperty(TASK_IDENTIFIER)) {
                return candidate;
            }
        }
        return features.get(0);
    }

    /** Tells the user nothing at the tapped point belongs to the focused geographic level. */
    private void notifyNoTaskOnFocusedLevel() {
        String level = listTaskView.getFocusedGeographicLevel();
        listTaskView.displayNotification(listTaskView.getContext()
                .getString(R.string.no_task_on_level, level));
    }

    /**
     * Reads the {@code taskCount} feature property (written by GeoJsonUtils) as an int, defaulting
     * to 0 when absent or unparseable.
     */
    private int getTaskCount(Feature feature) {
        String value = getPropertyValue(feature, Properties.TASK_COUNT);
        if (StringUtils.isBlank(value)) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Handles a click on an upper-level polygon that carries tasks. A single task is acted on
     * directly; multiple tasks open a selection modal. The task list is loaded on demand because
     * the feature only carries the count, not the individual tasks.
     */
    private void onUpperLevelFeatureSelected(Feature feature) {
        resetLocationCheckState();
        this.selectedFeature = feature;
        this.changeInterventionStatus = false;
        markStructureIneligibleSelected = false;
        cardDetails = null;

        listTaskView.closeAllCardViews();
        listTaskView.displaySelectedFeature(feature, clickedPoint);

        String planId = PreferencesUtil.getInstance().getCurrentPlanId();
        listTaskInteractor.fetchTasksForLocation(planId, feature.id(), feature);
    }

    @Override
    public void onTasksForLocationFetched(List<Task> tasks, Feature feature) {
        this.selectedFeature = feature;
        // A user who may create tasks here always gets the panel (also with no task or one task),
        // so the "New task" section can be reached.
        boolean mayCreate = feature != null
                && org.smartregister.reveal.util.DeviceTaskCreation.canCreateAt(feature.id());
        if ((tasks == null || tasks.isEmpty()) && !mayCreate) {
            listTaskView.displayNotification(listTaskView.getContext().getString(
                    R.string.task_not_found, prefsUtil.getCurrentOperationalArea()));
            return;
        }
        if (tasks != null && tasks.size() == 1 && !mayCreate) {
            onTaskSelected(tasks.get(0));
        } else {
            if (tasks == null) {
                tasks = new ArrayList<>();
            }
            String locationName = feature != null
                    && feature.hasProperty(org.smartregister.reveal.util.Constants.Map.NAME_PROPERTY)
                    ? feature.getStringProperty(org.smartregister.reveal.util.Constants.Map.NAME_PROPERTY)
                    : null;
            // The task list is guarded by the same location check as opening a task (site settings
            // for a site with points, structure settings otherwise). onLocationValidated shows the
            // list once the check passes or the password is entered; the task picked from the list
            // then opens without a second check (locationCheckedFeatureId).
            pendingTaskList = new ArrayList<>(tasks);
            pendingTaskListLocationName = locationName;
            checkUserLocationThenOpen();
        }
    }

    /** Shows the task list held back by the location check; true when it did. */
    private boolean showPendingTaskList() {
        if (pendingTaskList == null) {
            return false;
        }
        List<Task> tasks = pendingTaskList;
        String locationName = pendingTaskListLocationName;
        pendingTaskList = null;
        pendingTaskListLocationName = null;
        locationCheckedFeatureId = selectedFeature == null ? null : selectedFeature.id();
        Timber.tag("SiteCheck").d("task list allowed feature=%s tasks=%d", locationCheckedFeatureId, tasks.size());
        listTaskView.displayTaskSelectionDialog(tasks, locationName, locationCheckedFeatureId);
        return true;
    }

    /**
     * The user chose "New task" for a plan action in the task selection panel: create the task at
     * the selected location (checked against the user's permission and assignment), then open its form
     * the same way as a task picked from the list. The location check already ran before the panel opened.
     */
    public void onCreateTaskRequested(String actionId) {
        final Feature feature = selectedFeature;
        if (feature == null || feature.id() == null || actionId == null) {
            return;
        }
        final String locationId = feature.id();
        RevealApplication.getInstance().getAppExecutors().diskIO().execute(() -> {
            org.smartregister.domain.Action chosen = null;
            for (org.smartregister.domain.Action action
                    : org.smartregister.reveal.util.DeviceTaskCreation.creatableActions(locationId)) {
                if (actionId.equals(action.getIdentifier())) {
                    chosen = action;
                    break;
                }
            }
            if (chosen == null) {
                Timber.tag("TaskRender").w("onCreateTaskRequested: action %s is not allowed at %s", actionId, locationId);
                return;
            }
            final Task task = org.smartregister.reveal.util.TaskUtils.getInstance()
                    .generateOnDemandTask(chosen, locationId);
            RevealApplication.getInstance().getAppExecutors().mainThread().execute(() -> {
                RevealApplication.getInstance().setRefreshMapOnEventSaved(true);
                locationCheckedFeatureId = locationId;
                onTaskSelected(task);
            });
        });
    }

    /** Forgets a pending task list and an earlier pass of the location check (new tap). */
    private void resetLocationCheckState() {
        pendingTaskList = null;
        pendingTaskListLocationName = null;
        locationCheckedFeatureId = null;
    }

    @Override
    public void onTaskSelected(Task task) {
        if (task == null) {
            return;
        }
        this.changeInterventionStatus = false;
        this.cardDetails = null;
        this.selectedFeatureInterventionType = task.getCode();

        // Resolve form metadata from the current plan's actions for the chosen task code, mirroring
        // how GeoJsonUtils populates the per-feature form properties. Upper-level/admin tasks may
        // have no matching action with a form, in which case these stay null and onLocationValidated
        // falls back to the default form-by-intervention path.
        resolveFormForTaskCode(task.getCode());

        // Stamp the chosen task onto the selected (polygon) feature. The feature's task properties
        // are otherwise collapsed to the LAST task of the location (see GeoJsonUtils), so the
        // downstream launch methods (openFormJson/openTemplate/startForm) which read task data off
        // the feature would act on the wrong task. Overwriting them here makes the existing launch
        // path operate on the task the user actually picked. The feature id (location uuid) is
        // unchanged and already correct for all tasks on this location.
        stampTaskOntoSelectedFeature(task);

        Timber.tag("TaskRender").i("onTaskSelected task=%s code=%s businessStatus=%s formForTask=%s formTemplate=%s formJson=%s",
                task.getIdentifier(), task.getCode(), task.getBusinessStatus(), formForTask, formTemplate,
                formJson != null);

        // The location was already checked before the task list was shown (same feature).
        if (selectedFeature != null && selectedFeature.id() != null
                && selectedFeature.id().equals(locationCheckedFeatureId)) {
            locationCheckedFeatureId = null;
            onLocationValidated();
            return;
        }
        checkUserLocationThenOpen();
    }

    /**
     * Runs the location check before a task opens, then {@link #onLocationValidated()}.
     * A site with site points (features of level sitepoint whose parent is the selected feature)
     * uses the site settings: site_validate_far_structures, site_location_buffer_radius_in_metres
     * (distance to the nearest site point) and site_admin_password_not_near_structures. Anything
     * else keeps the structure settings and the distance to the feature's centre.
     */
    private void checkUserLocationThenOpen() {
        List<LatLng> sitePoints = getSitePointsOf(selectedFeature);
        siteCheckPoints = sitePoints.isEmpty() ? null : sitePoints;
        boolean validate = siteCheckPoints != null
                ? org.smartregister.reveal.util.Utils.validateFarSites()
                : validateFarStructures();
        Timber.tag("SiteCheck").d("location check feature=%s sitePoints=%d validate=%s",
                selectedFeature == null ? null : selectedFeature.id(), sitePoints.size(), validate);
        if (validate) {
            validateUserLocation();
        } else {
            onLocationValidated();
        }
    }

    /** Coordinates of the site points drawn under {@code site}; empty when it has none. */
    private List<LatLng> getSitePointsOf(Feature site) {
        List<LatLng> points = new ArrayList<>();
        FeatureCollection features = featureCollection;
        if (site == null || site.id() == null || features == null || features.features() == null) {
            return points;
        }
        for (Feature feature : features.features()) {
            if (feature.geometry() instanceof Point
                    && org.smartregister.reveal.util.Utils.SITE_POINT.equalsIgnoreCase(getPropertyValue(feature, GEOGRAPHIC_LEVEL))
                    && site.id().equals(getPropertyValue(feature, PARENT_ID))) {
                Point point = (Point) feature.geometry();
                points.add(new LatLng(point.latitude(), point.longitude()));
            }
        }
        return points;
    }

    @Override
    public List<LatLng> getTargetPoints() {
        return siteCheckPoints != null ? siteCheckPoints : Collections.emptyList();
    }

    @Override
    public boolean isLocationValidationEnabled() {
        return siteCheckPoints != null
                ? org.smartregister.reveal.util.Utils.validateFarSites()
                : validateFarStructures();
    }

    @Override
    public float getLocationBufferInMetres() {
        return siteCheckPoints != null
                ? org.smartregister.reveal.util.Utils.getSiteLocationBuffer()
                : org.smartregister.reveal.util.Utils.getLocationBuffer();
    }

    /**
     * Sets {@link #formForTask}, {@link #formTemplate} and {@link #formJson} from the current
     * plan's action whose code matches the task code (null when no action with a form matches).
     * The form payload is looked up here, once per tap, instead of being carried on every map
     * feature.
     */
    private void resolveFormForTaskCode(String taskCode) {
        this.formForTask = null;
        this.formTemplate = null;
        this.formJson = null;
        if (taskCode == null) {
            return;
        }
        PlanDefinition planDefinition = RevealApplication.getInstance().getPlanDefinitionRepository()
                .findPlanDefinitionById(PreferencesUtil.getInstance().getCurrentPlanId());
        if (planDefinition != null && planDefinition.getActions() != null) {
            for (org.smartregister.domain.Action action : planDefinition.getActions()) {
                if (action.getForm() != null && action.getCode() != null
                        && action.getCode().equals(taskCode)) {
                    this.formForTask = action.getForm().getName();
                    if (action.getForm().isTemplate()) {
                        this.formTemplate = action.getForm().getTitle();
                        if (action.getForm().getPayload() != null) {
                            this.formJson = action.getForm().getPayload();
                        }
                    }
                    break;
                }
            }
        }
    }

    /**
     * Writes the chosen task's identity and resolved form metadata onto {@link #selectedFeature}
     * so the existing feature-driven launch methods act on the picked task rather than the
     * location's collapsed "last task" properties. Called only from the modal-selection flow.
     */
    private void stampTaskOntoSelectedFeature(Task task) {
        if (selectedFeature == null || task == null) {
            return;
        }
        selectedFeature.addStringProperty(TASK_IDENTIFIER, task.getIdentifier());
        if (task.getCode() != null) {
            selectedFeature.addStringProperty(TASK_CODE, task.getCode());
        }
        if (task.getBusinessStatus() != null) {
            selectedFeature.addStringProperty(TASK_BUSINESS_STATUS, task.getBusinessStatus());
            selectedFeature.addStringProperty(FEATURE_SELECT_TASK_BUSINESS_STATUS, task.getBusinessStatus());
        }
        if (task.getStatus() != null) {
            selectedFeature.addStringProperty(TASK_STATUS, task.getStatus().name());
        }

        // Form metadata was resolved from the plan action for this task's code just above; mirror
        // it onto the feature (or clear it) so openFormJson/openTemplate read consistent values.
        if (formForTask != null) {
            selectedFeature.addStringProperty(FORM_FOR_TASK, formForTask);
        } else {
            selectedFeature.removeProperty(FORM_FOR_TASK);
        }
        if (formTemplate != null) {
            selectedFeature.addStringProperty(FORM_TEMPLATE, formTemplate);
        } else {
            selectedFeature.removeProperty(FORM_TEMPLATE);
        }
        if (formJson != null) {
            selectedFeature.addStringProperty(FORM_JSON_FOR_TASK, formJson);
        } else {
            selectedFeature.removeProperty(FORM_JSON_FOR_TASK);
        }
    }

    private void onFeatureSelectedByNormalClick(Feature feature) {
        // A user who may create tasks at this location always gets the task panel (history plus
        // "New task"), also when the location has no task yet or only one.
        if (org.smartregister.reveal.util.DeviceTaskCreation.canCreateAt(feature.id())) {
            listTaskInteractor.fetchTasksForLocation(
                    PreferencesUtil.getInstance().getCurrentPlanId(), feature.id(), feature);
            return;
        }
        if (!feature.hasProperty(TASK_IDENTIFIER)) {
          listTaskView.displayNotification(listTaskView.getContext().getString(R.string.task_not_found, prefsUtil.getCurrentOperationalArea()));
            return;
        }

        // A location can hold several tasks, but the feature only carries the LAST one (see
        // GeoJsonUtils). When there is more than one, load them all and let the user choose, the
        // same flow as tapping an upper-level polygon: onTasksForLocationFetched opens the task
        // selection screen (or acts directly if the DB turns out to hold a single task), and the
        // chosen task comes back through onTaskSelected.
        if (getTaskCount(feature) > 1) {
            listTaskInteractor.fetchTasksForLocation(
                    PreferencesUtil.getInstance().getCurrentPlanId(), feature.id(), feature);
            return;
        }
        // TODO: a single task with a recapture limit (details.limitCounter) should also go through
        //  fetchTasksForLocation -> TaskSelectionActivity, so its earlier passes and "Edit details"
        //  are reachable; opening directly saves a CAPTURE pre-filled from the last event.
        //  See change tracking/location-sync-by-assignment-handoff.md (TODO section).

        String businessStatus = getPropertyValue(feature, FEATURE_SELECT_TASK_BUSINESS_STATUS);
        String code = getPropertyValue(feature, TASK_CODE);

        selectedFeatureInterventionType = code;
        // Form metadata comes from the plan (features no longer carry the form payload).
        resolveFormForTaskCode(code);
        // openFormJson / openTemplate read these off the selected feature.
        if (formForTask != null) {
            feature.addStringProperty(FORM_FOR_TASK, formForTask);
        }
        if (formTemplate != null) {
            feature.addStringProperty(FORM_TEMPLATE, formTemplate);
        }
        if (formJson != null) {
            feature.addStringProperty(FORM_JSON_FOR_TASK, formJson);
        }

      Timber.tag("TestFrag").i("ListTaskPresenter onFeatureSelectedByNormalClick feature clicked");
      Timber.tag("TestFrag").i("ListTaskPresenter formTemplate=%s, formForTask=%s, code=%s, businessStatus=%s, formJson=%s",
              formTemplate, formForTask, code, businessStatus, formJson);
//        if (interventionHasLocationValidation(businessStatus, code)) {
        if (true) {
            checkUserLocationThenOpen();
        } else if (IRS.equals(code) &&
                (NOT_SPRAYED.equals(businessStatus) || SPRAYED.equals(businessStatus) || NOT_SPRAYABLE.equals(businessStatus) || PARTIALLY_SPRAYED.equals(businessStatus)
                        || COMPLETE.equals(businessStatus) || NOT_ELIGIBLE.equals(businessStatus) || NOT_VISITED.equals(businessStatus))) {

            listTaskInteractor.fetchInterventionDetails(IRS, feature.id(), false);
        } else if ((MOSQUITO_COLLECTION.equals(code) || LARVAL_DIPPING.equals(code))
                && (INCOMPLETE.equals(businessStatus) || IN_PROGRESS.equals(businessStatus)
                || NOT_ELIGIBLE.equals(businessStatus) || COMPLETE.equals(businessStatus))) {
            listTaskInteractor.fetchInterventionDetails(code, feature.id(), false);
        } else if (REGISTER_FAMILY.equals(code) && NOT_ELIGIBLE.equals(businessStatus)) {
            listTaskInteractor.fetchInterventionDetails(code, feature.id(), false);
        } else if (PAOT.equals(code)) {
            listTaskInteractor.fetchInterventionDetails(code, feature.id(), false);
        } else if (IRS_VERIFICATION.equals(code) && isZambiaIRSLite()) {
            listTaskInteractor.fetchInterventionDetails(IRS, feature.id(), false);
        } else if (IRS_VERIFICATION.equals(code) && COMPLETE.equals(businessStatus)) {
            listTaskInteractor.fetchInterventionDetails(IRS_VERIFICATION, feature.id(), false);
        } else if (Arrays.asList(MDA_SURVEY, STRUCTURE_SURVEY, LSM_HOUSEHOLD_SURVEY, HABITAT_SURVEY, MDA_ONCHOCERCIASIS_SURVEY, RCD, INDEX_CASE, SECONDARY_INDEX_CASE).contains(code) && !NOT_VISITED.equals(businessStatus)) {
            listTaskInteractor.fetchInterventionDetails(code, feature.id(), false);
        }


    }

    private boolean interventionHasLocationValidation(final String businessStatus, final String taskCode) {
        return (Intervention.LOCATION_VALIDATION_TASK_CODES.contains(taskCode))
                && (List.of(INDEX_CASE_NOT_VISITED, NOT_VISITED, INDEX_CASE_COMPLETE, INDEX_COMPLETE_RCD_INCOMPLETE
                , RCD_PARTIALLY_COMPLETE, RCD_COMPLETE_INDEX_INCOMPLETE, RCD_INCOMPLETE_INDEX_INCOMPLETE, SECONDARY_INDEX_CASE_NOT_VISITED,
                SECONDARY_INDEX_CASE_COMPLETE,NO_ONE_HOME,NO_APPROPRIATE_ADULT_AVAILABLE).contains(businessStatus) || businessStatus == null ||
                (businessStatus.equals(COMPLETE) && List.of(RCD, INDEX_CASE, SECONDARY_INDEX_CASE).contains(taskCode)))
                || shouldOpenCDDSupervisionForm(businessStatus, taskCode)
                || shouldOpenCellCoordinatorForm(businessStatus, taskCode) ;
    }

    private boolean shouldOpenCDDSupervisionForm(String businessStatus, String code) {
        return CDD_SUPERVISION.equals(code) && isKenyaMDALite() && (NOT_VISITED.equals(businessStatus) || INCOMPLETE.equals(businessStatus));
    }


    private boolean shouldOpenCellCoordinatorForm(String businessStatus, String code) {
        return CELL_COORDINATION.equals(code) && isRwandaMDALite() && (NOT_VISITED.equals(businessStatus) || IN_PROGRESS.equals(businessStatus));
    }

    private void onFeatureSelectedByLongClick(Feature feature) {
        Timber.tag("WriteValue").i("ListTaskPresenter onFeatureSelectedByLongClick enter");

        String code = getPropertyValue(feature, TASK_CODE);
        String taskBusinessStatus = getPropertyValue(feature, TASK_BUSINESS_STATUS);
        selectedFeatureInterventionType = code;
        if (COMPLETE.equals(taskBusinessStatus) && (isKenyaMDALite() || isRwandaMDALite())) {
            listTaskView.displayEditCDDTaskCompleteDialog();
        } else {
            if (GDRS.equals(getBuildCountry())){

                openCreateTaskForm(feature);
            }

        }
    }

  private void openCreateTaskForm(Feature feature) {
    Timber.tag("WriteValue").i("ListTaskPresenter openCreateTaskForm enter");

    String taskId = feature.getStringProperty(TASK_IDENTIFIER);
    Timber.tag("WriteValue").i("ListTaskPresenter openCreateTaskForm taskId %s", taskId);
    if (taskId == null) {
      RevealApplication.getInstance().getAppExecutors().diskIO().execute(()->{
        try {

          String structureId = feature.id();
          String structureUUID = getPropertyValue(feature, Properties.LOCATION_UUID);
          String structureVersion = getPropertyValue(feature, Properties.LOCATION_VERSION);

          String gdrsCreateIndexCase;

          List<HdssCompoundHousehold> hdssHouseHoldBStructure =
              listTaskInteractor.getHdssHouseHoldBStructure(structureId);
          if (!hdssHouseHoldBStructure.isEmpty()) {
            gdrsCreateIndexCase = JsonForm.GDRS_CREATE_INDEX_CASE_WITHOUT_HOUSEHOLD;
          } else {
            gdrsCreateIndexCase = JsonForm.GDRS_CREATE_INDEX_CASE;
          }

          JSONObject formJSON =
              jsonFormUtils.getFormJSON(
                  this.listTaskView.getContext(), gdrsCreateIndexCase, null, null);

          jsonFormUtils.populateField(formJSON, "structure", feature.id(), JsonFormConstants.VALUE);

          if (JsonForm.GDRS_CREATE_INDEX_CASE_WITHOUT_HOUSEHOLD.equals(gdrsCreateIndexCase)) {
            try {
              List<Pair<String, String>> householdPairs = new ArrayList<>();
              for (HdssCompoundHousehold householdId : hdssHouseHoldBStructure) {
                householdPairs.add(
                    new Pair<>(householdId.getHouseholdId(), householdId.getHouseholdId()));
              }

              jsonFormUtils.populateSpinner(formJSON, HOUSEHOLD_ID, householdPairs);
            } catch (JSONException e) {
              throw new RuntimeException(e);
            }
          }

          formJSON =
              jsonFormUtils.populateFormDetails(
                  formJSON.toString(),
                  feature.id(),
                  structureId,
                  null,
                  null,
                  null,
                  structureUUID,
                  structureVersion == null ? null : Integer.valueOf(structureVersion));

          JSONObject finalFormJSON = formJSON;
          RevealApplication.getInstance().getAppExecutors().mainThread().execute(()->
            jsonFormUtils.startJsonForm(finalFormJSON, this.listTaskView.getActivity())
          );
        } catch (JSONException e) {
          Timber.tag("WriteValue").e(e, "Error Writing Structure to Form");
        }
      });
    }
  }


  @Override
  public void validateUserLocation() {
        Location location = listTaskView.getUserCurrentLocation();
        Timber.tag("SiteCheck").d("validateUserLocation hasFix=%s sitePoints=%d buffer=%s",
                location != null, siteCheckPoints == null ? 0 : siteCheckPoints.size(), getLocationBufferInMetres());
        if (location == null) {
            // No fix yet (location component off): turn it on and wait for a fix; on timeout
            // onGetUserLocationFailed asks for the password. requestUserLocation alone never
            // came back here when the permission was already granted.
            locationPresenter.requestUserLocation();
            locationPresenter.waitForUserLocation();
        } else {
            locationPresenter.onGetUserLocation(location);
        }
    }

    @Override
    public void onGetUserLocation(Location location) {
        Feature userFeature = getFeatureUserIsIn(location);
        if (validateFarStructures() && userFeature == null || !Objects.equals(userFeature.id(), selectedFeature.id())) {
            requestUserPassword();
        } else {
            onLocationValidated();
        }
    }

    @Override
    public void onFilterTasksClicked() {
        listTaskView.openFilterTaskActivity(filterParams);
    }

    @Override
    public void onOpenTaskRegisterClicked() {
        listTaskView.openTaskRegister(filterParams);
    }

    @Override
    public void setTaskFilterParams(TaskFilterParams filterParams) {
        if (filterParams != null) {
            filterTasks(filterParams);
            listTaskView.setSearchPhrase(filterParams.getSearchPhrase());
        }
    }

    @Override
    public void onEventFound(Event event) {
        startForm(selectedFeature, cardDetails, selectedFeatureInterventionType, event);
    }

    @Override
    public void findLastEvent(String featureId, String eventType) {
        listTaskInteractor.findLastEvent(featureId, eventType);
    }

    public void onFociBoundaryLongClicked() {
        revealApplication.setFeatureCollection(featureCollection);
        revealApplication.setOperationalArea(operationalArea);

        if (getBuildCountry() != Country.NIGERIA) {
            Intent intent = new Intent(listTaskView.getContext(), EditFociBoundaryActivity.class);
            listTaskView.getActivity().startActivity(intent);
        }
    }

    @Override
    public void onCDDTaskCompleteStatusEdited(String businessStatus) {
        updateFeatureTaskBusinessStatus(businessStatus);
    }

    @Override
    public void onInterventionFormDetailsFetched(CardDetails cardDetails) {
        this.cardDetails = cardDetails;
        this.changeInterventionStatus = true;
        listTaskView.hideProgressDialog();
        checkUserLocationThenOpen();
    }

    @Override
    public void onInterventionTaskInfoReset(boolean success) {
        listTaskView.hideProgressDialog();
        listTaskView.closeAllCardViews();
        if (revealApplication.isRefreshMapOnEventSaved()) {
            refreshStructures(true);
            listTaskView.clearSelectedFeature();
            revealApplication.setRefreshMapOnEventSaved(false);
        }
    }


    @Override
    public void onCardDetailsFetched(CardDetails cardDetails) {
        if (cardDetails instanceof SprayCardDetails) {
            if (cardDetails == null) {
                return;
            }
            formatSprayCardDetails((SprayCardDetails) cardDetails);
            listTaskView.openCardView(cardDetails);
        } else if (cardDetails instanceof MosquitoHarvestCardDetails) {
            listTaskView.openCardView(cardDetails);
        } else if (cardDetails instanceof IRSVerificationCardDetails) {
            listTaskView.openCardView(cardDetails);
        } else if (cardDetails instanceof FamilyCardDetails) {
            formatFamilyCardDetails((FamilyCardDetails) cardDetails);
            listTaskView.openCardView(cardDetails);
        } else if (cardDetails instanceof SurveyCardDetails) {
            formatSurveyCardDetails((SurveyCardDetails) cardDetails);
            listTaskView.openCardView(cardDetails);
        }
    }

    private void formatSurveyCardDetails(final SurveyCardDetails cardDetails) {
        try {
            // format date
            String formattedDate = formatDate(cardDetails.getDateCreated(), EVENT_DATE_FORMAT_Z);
            cardDetails.setDateCreated(formattedDate);
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
            Timber.i("Date parsing failed, trying another date format");
            try {
                // try another date format
                String formattedDate = formatDate(cardDetails.getDateCreated(), EVENT_DATE_FORMAT_XXX);
                cardDetails.setDateCreated(formattedDate);
            } catch (Exception exception) {
                Timber.tag("Reveal Exception").w(e);
            }
        }
    }

    private void formatSprayCardDetails(SprayCardDetails sprayCardDetails) {
        try {
            // format date
            String formattedDate = formatDate(sprayCardDetails.getSprayDate(), EVENT_DATE_FORMAT_Z);
            sprayCardDetails.setSprayDate(formattedDate);
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
            Timber.i("Date parsing failed, trying another date format");
            try {
                // try another date format
                String formattedDate = formatDate(sprayCardDetails.getSprayDate(), EVENT_DATE_FORMAT_XXX);
                sprayCardDetails.setSprayDate(formattedDate);
            } catch (Exception exception) {
                Timber.tag("Reveal Exception").w(e);
            }
        }

        CardDetailsUtil.formatCardDetails(sprayCardDetails);
    }

    private void formatFamilyCardDetails(FamilyCardDetails familyCardDetails) {

        Date originalDate = StringUtils.isBlank(familyCardDetails.getDateCreated()) ? null :
                new Date(Long.parseLong(familyCardDetails.getDateCreated()));

        familyCardDetails.setDateCreated(formatDate(originalDate));
    }

    public void startForm(Feature feature, CardDetails cardDetails, String interventionType) {
        startForm(feature, cardDetails, interventionType, null);
    }

    public void startForm(Feature feature, CardDetails cardDetails, String interventionType, Event event) {
        String formName = jsonFormUtils.getFormName(null, interventionType);
        String sprayStatus = cardDetails == null ? null : cardDetails.getStatus();
        String familyHead = null;
        if (cardDetails instanceof SprayCardDetails) {
            familyHead = ((SprayCardDetails) cardDetails).getFamilyHead();
        }
        startForm(formName, feature, sprayStatus, familyHead, event);
    }

  public void startFormWithFormName(String formName, Feature feature, CardDetails cardDetails, Event event) {
    String sprayStatus = cardDetails == null ? null : cardDetails.getStatus();
    String familyHead = null;
    if (cardDetails instanceof SprayCardDetails) {
      familyHead = ((SprayCardDetails) cardDetails).getFamilyHead();
    }
    startForm(formName, feature, sprayStatus, familyHead, event);
  }

    private void startForm(String formName, Feature feature, String sprayStatus, String familyHead, Event event) {
//        Timber.tag("WriteValue").i("start form");
        JSONObject formJson = jsonFormUtils.getFormJSON(listTaskView.getContext()
                , formName, feature, sprayStatus, familyHead);
        if (cardDetails instanceof MosquitoHarvestCardDetails && PAOT.equals(cardDetails.getInterventionType())) {
            jsonFormUtils.populatePAOTForm((MosquitoHarvestCardDetails) cardDetails, formJson);
        } else if (cardDetails instanceof MosquitoHarvestCardDetails) {
            jsonFormUtils.populateForm(event, formJson);
        } else if (cardDetails instanceof SprayCardDetails && Country.NAMIBIA.equals(getBuildCountry())) {
            jsonFormUtils.populateForm(event, formJson);
        } else if (JsonForm.SPRAY_FORM_ZAMBIA.equals(formName)) {
            jsonFormUtils.populateForm(event, formJson);
            jsonFormUtils.populateFormWithServerOptions(formName, formJson, null);
        } else if (JsonForm.SPRAY_FORM_SENEGAL.equals(formName) || JsonForm.SPRAY_FORM_SENEGAL_EN.equals(formName)) {
            try {
                jsonFormUtils.populateField(formJson, DISTRICT_NAME, prefsUtil.getCurrentDistrict().trim(), VALUE);
                jsonFormUtils.populateField(formJson, PROVINCE_NAME, prefsUtil.getCurrentProvince().trim(), VALUE);
            } catch (JSONException e) {
                Timber.tag("Reveal Exception").w(e);
            }
            Map<String, JSONObject> fields = jsonFormUtils.getFields(formJson);
            jsonFormUtils.populateServerOptions(RevealApplication.getInstance().getServerConfigs(), CONFIGURATION.HEALTH_FACILITIES, fields.get(JsonForm.HFC_SEEK), prefsUtil.getCurrentDistrict());
            jsonFormUtils.populateServerOptions(RevealApplication.getInstance().getServerConfigs(), CONFIGURATION.HEALTH_FACILITIES, fields.get(JsonForm.HFC_BELONG), prefsUtil.getCurrentDistrict());
            jsonFormUtils.populateServerOptions(RevealApplication.getInstance().getServerConfigs(), CONFIGURATION.DISTRICTS, fields.get(JsonForm.DISTRICT), prefsUtil.getCurrentProvince());
            jsonFormUtils.populateForm(event, formJson);
            jsonFormUtils.populateServerOptions(RevealApplication.getInstance().getServerConfigs(), CONFIGURATION.VILLAGES, fields.get(JsonForm.VILLAGE), prefsUtil.getCurrentFacility());
            jsonFormUtils.populateServerOptions(RevealApplication.getInstance().getServerConfigs(), CONFIGURATION.SUPERVISORS, fields.get(JsonForm.SUPERVISOR), prefsUtil.getCurrentDistrict());
            jsonFormUtils.populateCompoundStructureOptions(formJson, org.smartregister.reveal.util.Utils.getOperationalAreaLocation(prefsUtil.getCurrentOperationalArea()));
            jsonFormUtils.populateServerOptions(RevealApplication.getInstance().getServerConfigs(), CONFIGURATION.VILLAGES, fields.get(JsonForm.LOCATION_ZONE), prefsUtil.getCurrentFacility());

        } else if (JsonForm.SPRAY_FORM_REFAPP.equals(formName)) {
            jsonFormUtils.populateServerOptions(RevealApplication.getInstance().getServerConfigs(), CONFIGURATION.DATA_COLLECTORS, jsonFormUtils.getFields(formJson).get(JsonForm.DATA_COLLECTOR), prefsUtil.getCurrentDistrict());
        } else if (cardDetails instanceof SprayCardDetails && isZambiaIRSLite()) {
            jsonFormUtils.populateForm(event, formJson);
            jsonFormUtils.populateFormWithServerOptions(formName, formJson, null);
        } else if (isZambiaIRSLite()) {
            jsonFormUtils.populateFormWithServerOptions(formName, formJson, null);
        } else if (isKenyaMDALite() || isRwandaMDALite()) {
            jsonFormUtils.populateFormWithServerOptions(formName, formJson, feature);
        } else if (JsonForm.MDA_HOUSEHOLD_STATUS_MOZ_FORM.equals(formName)) {
            try {
                jsonFormUtils.populateField(formJson, HH_ID, feature.id(), VALUE);
            } catch (JSONException e) {
                Timber.tag("Reveal Exception").w(e);
            }
            jsonFormUtils.populateForm(event, formJson);
        } else if (JsonForm.LSM_HABITAT_SURVEY_FORM_ZAMBIA.equals(formName)) {
            jsonFormUtils.populateForm(event, formJson);
        } else if (JsonForm.LSM_HOUSEHOLD_SURVEY_ZAMBIA.equals(formName)) {
            jsonFormUtils.populateForm(event, formJson);
        } else if (JsonForm.MDA_ONCHO_SURVEY_FORM.equals(formName)) {
            jsonFormUtils.populateForm(event, formJson);
            jsonFormUtils.populateFormWithServerOptions(formName, formJson, null);
        } else if (JsonForm.STRUCTURE_SURVEY.equals(formName)) {
//            Timber.tag("WriteValue").i("start form structure survey");
            jsonFormUtils.populateForm(event, formJson);
            try {
                jsonFormUtils.populateField(
                    formJson, "household_id", UUID.randomUUID().toString(), VALUE);
            } catch (JSONException e) {
                throw new RuntimeException(e);
            }
//            if (Country.ZAMBIA.equals(getBuildCountry())) {
//              try {
//                jsonFormUtils.populateField(
//                    formJson, "household_id", UUID.randomUUID().toString().replace("-",""), VALUE);
//              } catch (JSONException e) {
//                throw new RuntimeException(e);
//              }
//            }
            jsonFormUtils.populateFormWithServerOptions(formName, formJson, null);
        } else if (JsonForm.STRUCTURE_SURVEY_UW.equals(formName)) {
            jsonFormUtils.populateForm(event, formJson);
            jsonFormUtils.populateFormWithServerOptions(formName, formJson, null);
        }

        listTaskView.startJsonForm(formJson);
    }

    public void onChangeInterventionStatus(String interventionType) {
        if (IRS.equals(interventionType)) {
            listTaskView.showProgressDialog(R.string.fetching_structure_title, R.string.fetching_structure_message);
        } else if (MOSQUITO_COLLECTION.equals(interventionType)) {
            listTaskView.showProgressDialog(R.string.fetching_mosquito_collection_points_title, R.string.fetching_mosquito_collection_points_message);
        } else if (LARVAL_DIPPING.equals(interventionType)) {
            listTaskView.showProgressDialog(R.string.fetching_larval_dipping_points_title, R.string.fetching_larval_dipping_points_message);
        } else if (PAOT.equals(interventionType)) {
            listTaskView.showProgressDialog(R.string.fetching_paot_title, R.string.fetching_paot_message);
        } else if (STRUCTURE_SURVEY.equals(interventionType)) {
            listTaskView.showProgressDialog(R.string.fetching_household_title, R.string.fetching_household_message);
        }
        listTaskInteractor.fetchInterventionDetails(interventionType, selectedFeature.id(), true);
    }

    public void onUndoInterventionStatus(String interventionType) {
        listTaskView.showProgressDialog(R.string.reseting_task_title, R.string.reseting_task_msg);
        listTaskInteractor.resetInterventionTaskInfo(interventionType, selectedFeature.id());
    }

    public void saveJsonForm(String json) {
        try {
            JSONObject jsonForm = new JSONObject(json);
            String encounterType = jsonForm.getString(ENCOUNTER_TYPE);
            JSONArray fields = JsonFormUtils.getMultiStepFormFields(jsonForm);
            String validOperationalArea = JsonFormUtils.getFieldValue(fields, VALID_OPERATIONAL_AREA);
            if (Constants.REGISTER_STRUCTURE_EVENT.equals(encounterType) && StringUtils.isNotBlank(validOperationalArea)) {
                listTaskView.showProgressDialog(R.string.opening_form_title, R.string.add_structure_form_redirecting, validOperationalArea);
                Boolean locationComponentActive = Boolean.valueOf(JsonFormUtils.getFieldValue(fields, LOCATION_COMPONENT_ACTIVE));
                String point = JsonFormUtils.getFieldValue(fields, JsonForm.STRUCTURE);
                listTaskInteractor.fetchLocationsWithParents(prefsUtil.getCurrentPlanId(), validOperationalArea, point, locationComponentActive);
            } else {
                listTaskView.showProgressDialog(R.string.saving_title, R.string.saving_message);
                listTaskInteractor.saveJsonForm(json);
            }
        } catch (JSONException e) {
            Timber.tag("Reveal Exception").w(e);
            listTaskView.displayToast(R.string.error_occurred_saving_form);
        }
    }

    @Override
    public void onFormSaved(@NonNull String structureId, String taskID, @NonNull TaskStatus taskStatus, @NonNull String businessStatus, String interventionType) {
        listTaskView.hideProgressDialog();
        setChangeMapPosition(false);
        for (Feature feature : getFeatureCollection().features()) {
            if (structureId.equals(feature.id())) {
                feature.addStringProperty(TASK_BUSINESS_STATUS, businessStatus);
                feature.addStringProperty(TASK_STATUS, taskStatus.name());
                break;
            }
        }

        listTaskView.setGeoJsonSourceWithParents(getFeatureCollection(), null, null, isChangeMapPosition(), listTaskInteractor.getParentLocations());
        if (!isKenyaMDALite() && !isRwandaMDALite()) {
            listTaskInteractor.fetchInterventionDetails(interventionType, structureId, false);
        }
    }

    @Override
    public void resetFeatureTasks(String structureId, Task task) {
        setChangeMapPosition(false);
        for (Feature feature : getFeatureCollection().features()) {
            if (structureId.equals(feature.id())) {
                feature.addStringProperty(TASK_IDENTIFIER, task.getIdentifier());
                feature.addStringProperty(TASK_CODE, task.getCode());
                feature.addStringProperty(TASK_BUSINESS_STATUS, task.getBusinessStatus());
                feature.addStringProperty(TASK_STATUS, task.getStatus().name());
                feature.addStringProperty(FEATURE_SELECT_TASK_BUSINESS_STATUS, task.getBusinessStatus());
                feature.removeProperty(STRUCTURE_NAME);
                break;
            }
        }
        listTaskView.setGeoJsonSourceWithParents(getFeatureCollection(), null, null, isChangeMapPosition(), listTaskInteractor.getParentLocations());
    }

    @Override
    public void onStructureAdded(Feature feature, JSONArray featureCoordinates, double zoomlevel) {
        listTaskView.closeAllCardViews();
        listTaskView.hideProgressDialog();
        FeatureCollection featureCollection1 = getFeatureCollection();
        if (featureCollection1 != null && featureCollection1.features() != null) {
            featureCollection1.features().add(feature);
            setChangeMapPosition(false);
            listTaskView.setGeoJsonSourceWithParents(featureCollection1, null, null, isChangeMapPosition(), listTaskInteractor.getParentLocations());
            try {
                clickedPoint = new LatLng(featureCoordinates.getDouble(1), featureCoordinates.getDouble(0));
                listTaskView.displaySelectedFeature(feature, clickedPoint, zoomlevel);

            } catch (JSONException e) {
                Timber.tag("Reveal Exception").w(e, "error extracting coordinates of added structure");
            }
        }
    }

    @Override
    public void onFormSaveFailure(String eventType) {
        listTaskView.hideProgressDialog();
        listTaskView.displayNotification(R.string.form_save_failure_title,
                SPRAY_EVENT.equals(eventType) ? R.string.spray_form_save_failure : R.string.add_structure_form_save_failure);
    }


    public void onAddStructureClicked(boolean myLocationComponentActive) {
        onAddStructureClicked(myLocationComponentActive, null);
    }

    public void onAddStructureClicked(boolean myLocationComponentActive, String point) {
        String interventionTypeForPlan = prefsUtil.getInterventionTypeForPlan(prefsUtil.getCurrentPlanId());
        String formName;
        if (SURVEY.equals(interventionTypeForPlan)) {
            formName = jsonFormUtils.getFormNameWithIntervention(REGISTER_STRUCTURE_EVENT, interventionTypeForPlan);
        } else {
            formName = jsonFormUtils.getFormName(REGISTER_STRUCTURE_EVENT);
        }

        try {
            JSONObject formJson = new JSONObject(jsonFormUtils.getFormString(listTaskView.getContext(), formName, null));
            revealApplication.setFeatureCollection(featureCollection);
            revealApplication.setOperationalArea(operationalArea);
            jsonFormUtils.populateField(formJson, JsonForm.SELECTED_OPERATIONAL_AREA_NAME, prefsUtil.getCurrentOperationalArea(), TEXT);
            if (StringUtils.isNotBlank(point)) {
                jsonFormUtils.populateField(formJson, JsonForm.STRUCTURE, point, VALUE);
            }
            formJson.put(LOCATION_COMPONENT_ACTIVE, myLocationComponentActive);
            listTaskView.startJsonForm(formJson);
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "error launching add structure form");
        }

    }

    @Override
    public void onLocationValidated() {
        // Check passed (or password entered) for a task list: show the list; the form opens
        // when a task is picked.
        if (showPendingTaskList()) {
            return;
        }

      Timber.tag("TestFrag").i("cardDetails %s changeInterventionStatus %s",cardDetails,changeInterventionStatus);
        if (markStructureIneligibleConfirmed) {
            onMarkStructureIneligibleConfirmed();
            markStructureIneligibleConfirmed = false;
        } else if (markStructureIneligibleSelected) {
            displayMarkStructureIneligibleDialog();
            RevealApplication.getInstance().setRefreshMapOnEventSaved(true);
        } else if (List.of(RCD, INDEX_CASE, SECONDARY_INDEX_CASE).contains(selectedFeatureInterventionType) && getBuildCountry() == Country.GDRS) {
            listTaskView.openRCD();
//            listTaskView.openFormByTemplate("test");
        } else if (formJson != null || formTemplate !=null || formForTask != null) {
            // Template-based tasks always open the template regardless of cardDetails

          Timber.tag("SiteCheck").d("opening form feature=%s sitePoints=%d formJson=%s",
                  selectedFeature == null ? null : selectedFeature.id(),
                  siteCheckPoints == null ? 0 : siteCheckPoints.size(), formJson != null);
          if (formJson!=null){
            listTaskView.openFormByJson(formJson);
          } else if (formTemplate!=null) {
            listTaskView.openFormByTemplate(formTemplate);
          } else if (formForTask!=null){
            startFormWithFormName(formForTask, selectedFeature, null, null);
          }
        } else if (cardDetails == null || !changeInterventionStatus) {

              startForm(selectedFeature, null, selectedFeatureInterventionType);
    } else {
            if (IRS.equals(cardDetails.getInterventionType())) {
                if (isZambiaIRSLite()) {
                    findLastEvent(selectedFeature.id(), Constants.EventType.IRS_LITE_VERIFICATION);
                } else {
                    findLastEvent(selectedFeature.id(), SPRAY_EVENT);
                }
            } else if (MOSQUITO_COLLECTION.equals(cardDetails.getInterventionType())) {
                findLastEvent(selectedFeature.id(), MOSQUITO_COLLECTION_EVENT);
            } else if (LARVAL_DIPPING.equals(cardDetails.getInterventionType())) {
                findLastEvent(selectedFeature.id(), LARVAL_DIPPING_EVENT);
            } else if (MDA_SURVEY.equals(cardDetails.getInterventionType())) {
                findLastEvent(selectedFeature.id(), MDA_SURVEY_EVENT);
            } else if (LSM_HOUSEHOLD_SURVEY.equals(cardDetails.getInterventionType())) {
                findLastEvent(selectedFeature.id(), LSM_HOUSEHOLD_SURVEY_EVENT);
            } else if (HABITAT_SURVEY.equals(cardDetails.getInterventionType())) {
                findLastEvent(selectedFeature.id(), HABITAT_SURVEY_EVENT);
            } else if (MDA_ONCHOCERCIASIS_SURVEY.equals(cardDetails.getInterventionType())) {
                findLastEvent(selectedFeature.id(), MDA_ONCHO_EVENT);
            } else if (STRUCTURE_SURVEY.equals(cardDetails.getInterventionType())) {
                findLastEvent(selectedFeature.id(), STRUCTURE_SURVEY_EVENT);
            } else if (List.of(RCD, INDEX_CASE, SECONDARY_INDEX_CASE).contains(cardDetails.getInterventionType())) {
                findLastEvent(selectedFeature.id(), RCD_EVENT);
            } else {
                startForm(selectedFeature, cardDetails, selectedFeatureInterventionType);
            }
        }
        RevealApplication.getInstance().getAppExecutors().diskIO().execute(() -> logStructureInteractionEvent(selectedFeature));
        Location location = listTaskView.getUserCurrentLocation();
        if (location == null) {
            // Only switch GPS on for the next check. waitForUserLocation here re-ran the location
            // check after the form was already open: it either called onLocationValidated again
            // (form opened twice) or showed the password dialog behind the form.
            locationPresenter.requestUserLocation();
        } else {
            if (!validateFarStructures())
                RevealApplication.getInstance().getAppExecutors().diskIO().execute(() -> logAdminPassRequiredEvent(location, false));
        }
    }

    @Override
    public void onPasswordVerified() {
        onLocationValidated();
    }

    @Override
    public LatLng getTargetCoordinates() {
        android.location.Location center = mappingHelper.getCenter(selectedFeature.geometry().toJson());
        return new LatLng(center.getLatitude(), center.getLongitude());
    }

    @Override
    public void requestUserPassword() {
        AlertDialog dialog = siteCheckPoints != null ? sitePasswordDialog : passwordDialog;
        if (dialog != null) {
            dialog.show();
        }
    }

    @Override
    public ValidateUserLocationPresenter getLocationPresenter() {
        return locationPresenter;
    }

    @Override
    public Feature getSelectedFeature() {
        return selectedFeature;
    }

    @Override
    public int getInterventionLabel() {
        return org.smartregister.reveal.util.Utils.getInterventionLabel();
    }

    @Override
    public void onMarkStructureInactiveConfirmed() {
        listTaskInteractor.markStructureAsInactive(selectedFeature);

    }

    @Override
    public void onEditCDDTaskCompleteStatusConfirmed(boolean isTaskComplete) {
        listTaskInteractor.editCDDTaskCompleteStatus(selectedFeature, isTaskComplete);
    }

    @Override
    public void onStructureMarkedInactive() {
        for (Feature feature : getFeatureCollection().features()) {
            if (selectedFeature.id().equals(feature.id())) {
                feature.removeProperty(TASK_BUSINESS_STATUS);
                feature.removeProperty(TASK_IDENTIFIER);
                feature.addStringProperty(LOCATION_STATUS, INACTIVE.name());
                break;
            }
        }
        listTaskView.setGeoJsonSourceWithParents(getFeatureCollection(), operationalArea, adjacentOperationAreas, false, listTaskInteractor.getParentLocations());
        if (buildCountryHasIndicators()) {
            new IndicatorsCalculatorTask(listTaskView.getActivity(), listTaskInteractor.getTaskDetails()).execute();
        }
    }

    @Override
    public void onMarkStructureIneligibleConfirmed() {
        listTaskInteractor.markStructureAsIneligible(selectedFeature, reasonUnEligible);
    }

    @Override
    public void onStructureMarkedIneligible() {
        updateFeatureTaskBusinessStatus(NOT_ELIGIBLE);
        drawerPresenter.updateSyncStatusDisplay(false);
        if (buildCountryHasIndicators()) {
            new IndicatorsCalculatorTask(listTaskView.getActivity(), listTaskInteractor.getTaskDetails()).execute();
        }
    }




    public void onResume() {
        if (revealApplication.isRefreshMapOnEventSaved()) {
            refreshStructures(true);
            listTaskView.clearSelectedFeature();
            revealApplication.setRefreshMapOnEventSaved(false);
        }
        updateLocationComponentState();
    }

    private void updateLocationComponentState() {
        if (revealApplication.isMyLocationComponentEnabled() && !listTaskView.isMyLocationComponentActive()) {
            listTaskView.focusOnUserLocation(true);
        } else if (!revealApplication.isMyLocationComponentEnabled() && listTaskView.isMyLocationComponentActive()
                || !listTaskView.isMyLocationComponentActive()) {
            listTaskView.focusOnUserLocation(false);
            if (!isTasksFiltered && StringUtils.isBlank(searchPhrase)) {
                listTaskView.setGeoJsonSourceWithParents(getFeatureCollection(), operationalArea, adjacentOperationAreas, false, listTaskInteractor.getParentLocations());
            }
        }
    }

    public void displayMarkStructureIneligibleDialog() {

        AlertDialogUtils.displayNotificationWithCallback(listTaskView.getContext(), R.string.mark_location_ineligible,
                R.string.is_structure_eligible_for_fam_reg, R.string.eligible, R.string.not_eligible_unoccupied, R.string.not_eligible_other, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == BUTTON_NEGATIVE || which == BUTTON_NEUTRAL) {
                            markStructureIneligibleConfirmed = true;
                            reasonUnEligible = which == BUTTON_NEGATIVE ? listTaskView.getContext().getString(R.string.not_eligible_unoccupied) : listTaskView.getContext().getString(R.string.not_eligible_other);
                            onLocationValidated();
                        }

                        if (which == BUTTON_POSITIVE) {
                            markStructureIneligibleSelected = true;
                            checkUserLocationThenOpen();

                        }
                        dialog.dismiss();
                    }
                });
        RevealApplication.getInstance().setRefreshMapOnEventSaved(true);
    }


    public boolean isChangeMapPosition() {
        return changeMapPosition;
    }

    public void setChangeMapPosition(boolean changeMapPosition) {
        this.changeMapPosition = changeMapPosition;
    }

    public void filterTasks(TaskFilterParams filterParams) {
        this.filterParams = filterParams;
        if (filterParams.getCheckedFilters() == null || filterParams.getCheckedFilters().isEmpty()) {
            isTasksFiltered = false;
            listTaskView.setNumberOfFilters(0);
            return;
        }
        filterFeatureCollection = new ArrayList<>();
        Set<String> filterStatus = filterParams.getCheckedFilters().get(Filter.STATUS);
        Set<String> filterTaskCode = filterParams.getCheckedFilters().get(Filter.CODE);
        Set<String> filterInterventionUnitTasks = org.smartregister.reveal.util.Utils.getInterventionUnitCodes(filterParams.getCheckedFilters().get(Filter.INTERVENTION_UNIT));
        Pattern pattern = Pattern.compile("~");
        for (Feature feature : featureCollection.features()) {
            boolean matches = true;
            if (filterStatus != null) {
                matches = feature.hasProperty(TASK_BUSINESS_STATUS) && filterStatus.contains(feature.getStringProperty(TASK_BUSINESS_STATUS));
            }
            if (matches && filterTaskCode != null) {
                matches = matchesTaskCodeFilterList(feature, filterTaskCode, pattern);
            }
            if (matches && filterInterventionUnitTasks != null) {
                matches = matchesTaskCodeFilterList(feature, filterInterventionUnitTasks, pattern);
            }
            if (matches) {
                filterFeatureCollection.add(feature);
            }
        }
        listTaskView.setGeoJsonSourceWithParents(FeatureCollection.fromFeatures(filterFeatureCollection), operationalArea, adjacentOperationAreas, false, listTaskInteractor.getParentLocations());
        listTaskView.setNumberOfFilters(filterParams.getCheckedFilters().size());
        listTaskView.setSearchPhrase("");
        isTasksFiltered = true;
    }

    private boolean matchesTaskCodeFilterList(Feature feature, Set<String> filterList, Pattern pattern) {
        boolean matches = false;
        JsonElement taskCodes = feature.getProperty(TASK_CODE_LIST);
        if (taskCodes != null) {
            String[] array = pattern.split(taskCodes.getAsString());
            matches = CollectionUtils.containsAny(Arrays.asList(array), filterList);
        }
        return matches;

    }

    public void searchTasks(String searchPhrase) {
        if (searchPhrase.isEmpty()) {
            searchFeatureCollection = null;
            listTaskView.setGeoJsonSourceWithParents(filterFeatureCollection == null ? getFeatureCollection() : FeatureCollection.fromFeatures(filterFeatureCollection), operationalArea, adjacentOperationAreas, false, listTaskInteractor.getParentLocations());
        } else {
            List<Feature> features = new ArrayList<>();
            for (Feature feature : !Utils.isEmptyCollection(searchFeatureCollection) && searchPhrase.length() > this.searchPhrase.length() ? searchFeatureCollection : Utils.isEmptyCollection(filterFeatureCollection) ? getFeatureCollection().features() : filterFeatureCollection) {
                String structureName = feature.getStringProperty(STRUCTURE_NAME);
                String familyMemberNames = feature.getStringProperty(FAMILY_MEMBER_NAMES);
                String houseHoldId = feature.getStringProperty(HOUSEHOLD_ID);
                String compoundId = feature.getStringProperty(COMPOUND_ID);
                if (org.smartregister.reveal.util.Utils.matchesSearchPhrase(structureName, searchPhrase) ||
                        org.smartregister.reveal.util.Utils.matchesSearchPhrase(familyMemberNames, searchPhrase) ||
                        org.smartregister.reveal.util.Utils.matchesSearchPhrase(houseHoldId, searchPhrase) ||
                        org.smartregister.reveal.util.Utils.matchesSearchPhrase(compoundId, searchPhrase))
                    features.add(feature);
            }
            searchFeatureCollection = features;
            listTaskView.setGeoJsonSourceWithParents(FeatureCollection.fromFeatures(searchFeatureCollection), operationalArea, adjacentOperationAreas, false, listTaskInteractor.getParentLocations());
        }
        this.searchPhrase = searchPhrase;
    }

    private FeatureCollection getFeatureCollection() {
        return isTasksFiltered && filterFeatureCollection != null ? FeatureCollection.fromFeatures(filterFeatureCollection) : featureCollection;
    }

    private Feature getFeatureUserIsIn(Location location) {
        LatLng point = new LatLng(location.getLatitude(), location.getLongitude());
        final PointF pixel = mapboxMap.getProjection().toScreenLocation(point);

        Context context = listTaskView.getContext();
        List<Feature> features = mapboxMap.queryRenderedFeatures(pixel,
                context.getString(R.string.reveal_layer_polygons), context.getString(R.string.reveal_layer_points));

        if (!features.isEmpty()) {
            return features.get(0);
        }
        return null;
    }

    private void updateFeatureTaskBusinessStatus(String businessStatus) {
        for (Feature feature : getFeatureCollection().features()) {
            if (selectedFeature.id().equals(feature.id())) {
                feature.addStringProperty(TASK_BUSINESS_STATUS, businessStatus);
                feature.addStringProperty(FEATURE_SELECT_TASK_BUSINESS_STATUS, businessStatus);
                break;
            }
        }

        listTaskView.setGeoJsonSourceWithParents(getFeatureCollection(), operationalArea, adjacentOperationAreas, false, listTaskInteractor.getParentLocations());
    }

    private void logStructureInteractionEvent(Feature feature) {
        Bundle bundle = new Bundle();
        bundle.putString(USER_NAME, RevealApplication.getInstance().getContext().allSharedPreferences().fetchRegisteredANM());
        bundle.putString(BUILD_COUNTRY, getBuildCountry().name());
        bundle.putString(STRUCTURE_ID, feature.id());
        FirebaseAnalytics.getInstance(RevealApplication.getInstance().getApplicationContext()).logEvent(USER_INTERACTS_WITH_STRUCTURE, bundle);
    }
}
