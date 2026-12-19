package org.smartregister.reveal.interactor;

import static org.smartregister.domain.LocationProperty.PropertyStatus.INACTIVE;
import static org.smartregister.family.util.Constants.KEY.FAMILY_HEAD_NAME;
import static org.smartregister.family.util.DBConstants.KEY.DATE_REMOVED;
import static org.smartregister.family.util.DBConstants.KEY.RELATIONAL_ID;
import static org.smartregister.repository.BaseRepository.TYPE_Unsynced;
import static org.smartregister.reveal.util.Constants.BusinessStatus.COMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.INCOMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NOT_ELIGIBLE;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.AUTHORED_ON;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.BASE_ENTITY_ID;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.BUSINESS_STATUS;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.CARD_SPRAY;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.CHALK_SPRAY;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.CODE;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.ELIGIBLE_STRUCTURE;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.FIRST_NAME;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.FOR;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.HOUSEHOLD_ID;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.ID;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.ID_;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.JSON;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.LAST_NAME;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.LAST_UPDATED_DATE;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.NAME;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.OWNER;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.PAOT_COMMENTS;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.PAOT_STATUS;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.PLAN_ID;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.REPORT_SPRAY;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.SPRAYED_STRUCTURES;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.SPRAY_DATE;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.SPRAY_STATUS;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.STATUS;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.STICKER_SPRAY;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.STRUCTURES_TABLE;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.STRUCTURE_ID;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.STRUCTURE_NAME;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.TASK_TABLE;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.TRUE_STRUCTURE;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.UPDATED_AT;
import static org.smartregister.reveal.util.Constants.Intervention.CASE_CONFIRMATION;
import static org.smartregister.reveal.util.Constants.Intervention.IRS;
import static org.smartregister.reveal.util.Constants.Intervention.IRS_VERIFICATION;
import static org.smartregister.reveal.util.Constants.Intervention.LARVAL_DIPPING;
import static org.smartregister.reveal.util.Constants.Intervention.MOSQUITO_COLLECTION;
import static org.smartregister.reveal.util.Constants.Intervention.PAOT;
import static org.smartregister.reveal.util.Constants.Intervention.REGISTER_FAMILY;
import static org.smartregister.reveal.util.Constants.Preferences.IS_GDRS_PLAN;
import static org.smartregister.reveal.util.Constants.Properties.TASK_CODE;
import static org.smartregister.reveal.util.Constants.Properties.TASK_IDENTIFIER;
import static org.smartregister.reveal.util.Constants.Tables.IRS_VERIFICATION_TABLE;
import static org.smartregister.reveal.util.Constants.Tables.LARVAL_DIPPINGS_TABLE;
import static org.smartregister.reveal.util.Constants.Tables.MOSQUITO_COLLECTIONS_TABLE;
import static org.smartregister.reveal.util.Constants.Tables.PAOT_TABLE;
import static org.smartregister.reveal.util.FamilyConstants.TABLE_NAME.FAMILY;
import static org.smartregister.reveal.util.FamilyConstants.TABLE_NAME.FAMILY_MEMBER;
import static org.smartregister.reveal.util.Utils.getInterventionLabel;
import static org.smartregister.reveal.util.Utils.getPropertyValue;
import static org.smartregister.util.JsonFormUtils.getJSONArray;
import static org.smartregister.util.JsonFormUtils.getString;

import com.mapbox.geojson.Feature;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import net.sqlcipher.Cursor;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.commonregistry.CommonPersonObject;
import org.smartregister.commonregistry.CommonRepository;
import org.smartregister.cursoradapter.SmartRegisterQueryBuilder;
import org.smartregister.domain.HdssCompoundHousehold;
import org.smartregister.domain.Location;
import org.smartregister.domain.PhysicalLocation;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.domain.Task;
import org.smartregister.repository.HdssRepository;
import org.smartregister.repository.LocationRepository;
import org.smartregister.repository.PlanDefinitionRepository;
import org.smartregister.repository.StructureRepository;
import org.smartregister.repository.TaskRepository;
import org.smartregister.reveal.BuildConfig;
import org.smartregister.reveal.R;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.contract.ListTaskContract;
import org.smartregister.reveal.model.ActivityProgress;
import org.smartregister.reveal.model.CardDetails;
import org.smartregister.reveal.model.FamilyCardDetails;
import org.smartregister.reveal.model.IRSVerificationCardDetails;
import org.smartregister.reveal.model.MosquitoHarvestCardDetails;
import org.smartregister.reveal.model.SprayCardDetails;
import org.smartregister.reveal.model.StructureDetails;
import org.smartregister.reveal.model.StructureTaskDetails;
import org.smartregister.reveal.model.SurveyCardDetails;
import org.smartregister.reveal.model.TaskDetails;
import org.smartregister.reveal.presenter.ListTaskPresenter;
import org.smartregister.reveal.util.CardDetailsUtil;
import org.smartregister.reveal.util.Constants;
import org.smartregister.reveal.util.Constants.Action;
import org.smartregister.reveal.util.Constants.GeoJSON;
import org.smartregister.reveal.util.Constants.JsonForm;
import org.smartregister.reveal.util.GeoJsonUtils;
import org.smartregister.reveal.util.IndicatorUtils;
import org.smartregister.reveal.util.InteractorUtils;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.reveal.util.Utils;

import lombok.Getter;
import timber.log.Timber;

/**
 * Created by samuelgithengi on 11/27/18.
 */
public class ListTaskInteractor extends BaseInteractor {

    private CommonRepository commonRepository;

    private InteractorUtils interactorUtils;

    private StructureRepository structureRepository;

    private LocationRepository locationRepository;

    private TaskRepository taskRepository;

    private PlanDefinitionRepository planRepository;

    private HdssRepository hdssRepository;

    private RevealApplication revealApplication;

    private List<TaskDetails> taskDetails;

    @Getter
    private List<Feature> parentLocations;


    public ListTaskInteractor(ListTaskContract.Presenter presenter) {
        super(presenter);
        commonRepository = RevealApplication.getInstance().getContext().commonrepository(SPRAYED_STRUCTURES);
        structureRepository = RevealApplication.getInstance().getContext().getStructureRepository();
        taskRepository = RevealApplication.getInstance().getTaskRepository();
        interactorUtils = new InteractorUtils(taskRepository, eventClientRepository, clientProcessor);
        revealApplication = RevealApplication.getInstance();
        taskDetails = new ArrayList<>();
        locationRepository = RevealApplication.getInstance().getLocationRepository();
        hdssRepository = RevealApplication.getInstance().getHdssRepository();
        planRepository = RevealApplication.getInstance().getPlanDefinitionRepository();
    }

    /**
     * Fetches all active tasks attached to a single location (a clicked polygon) so the presenter
     * can show a selection modal. A location on an upper level of the hierarchy (operational area
     * or an admin/jurisdiction ancestor) can hold many tasks; the map feature only carries a
     * {@code taskCount}, so the full list is loaded on demand here keyed off the feature id.
     *
     * <p>Reuses {@link TaskRepository#getTasksByPlanAndLocations(String, List)} with a single
     * location id. The result is delivered on the main thread via
     * {@link ListTaskPresenter#onTasksForLocationFetched(List, Feature)}.</p>
     */
    public void fetchTasksForLocation(String planId, String locationId, Feature feature) {
        appExecutors.diskIO().execute(() -> {
            Map<String, Set<Task>> tasks = taskRepository.getTasksByPlanAndLocations(
                    planId, java.util.Collections.singletonList(locationId));
            Set<Task> taskSet = tasks.get(locationId);
            List<Task> taskList = taskSet == null ? new ArrayList<>() : new ArrayList<>(taskSet);
            Timber.tag("TaskRender").d("fetchTasksForLocation plan=%s location=%s tasks=%d",
                    planId, locationId, taskList.size());
            appExecutors.mainThread().execute(() ->
                    ((ListTaskPresenter) presenterCallBack).onTasksForLocationFetched(taskList, feature));
        });
    }

    public void fetchInterventionDetails(String interventionType, String featureId, boolean isForForm) {
        String sql = "SELECT status, start_date, end_date FROM %s WHERE id=?";
        if (IRS.equals(interventionType)) {
            sql = "SELECT spray_status, not_sprayed_reason, not_sprayed_other_reason, property_type, spray_date," +
                    " spray_operator, family_head_name,compound_head_name FROM sprayed_structures WHERE id=?";
        } else if (MOSQUITO_COLLECTION.equals(interventionType)) {
            sql = String.format(sql, MOSQUITO_COLLECTIONS_TABLE);
        } else if (LARVAL_DIPPING.equals(interventionType)) {
            sql = String.format(sql, LARVAL_DIPPINGS_TABLE);
        } else if (PAOT.equals(interventionType)) {
            sql = String.format("SELECT %s, %s, %s  FROM %s WHERE %s=? ", PAOT_STATUS,
                    PAOT_COMMENTS, LAST_UPDATED_DATE, PAOT_TABLE, BASE_ENTITY_ID);
        } else if (IRS_VERIFICATION.equals(interventionType)) {
            sql = String.format("SELECT %s, %s, %s, %s, %s, %s FROM %s WHERE id= ?",
                    TRUE_STRUCTURE, ELIGIBLE_STRUCTURE, REPORT_SPRAY, CHALK_SPRAY, STICKER_SPRAY, CARD_SPRAY,
                    IRS_VERIFICATION_TABLE);
        } else if (REGISTER_FAMILY.equals(interventionType)) {
            sql = String.format("SELECT %s, %s, %s FROM %s WHERE %s = ?",
                    BUSINESS_STATUS, AUTHORED_ON, OWNER, TASK_TABLE, FOR);
        } else if (Arrays.asList(Action.MDA_SURVEY, Action.HABITAT_SURVEY, Action.LSM_HOUSEHOLD_SURVEY, Action.MDA_ONCHOCERCIASIS_SURVEY).contains(interventionType)) {
            sql = String.format("SELECT %s, %s, %s , %s from %s WHERE id = ?", SPRAY_STATUS, SPRAY_DATE, BASE_ENTITY_ID, Constants.SPRAY_OPERATOR, SPRAYED_STRUCTURES);
        } else if (Action.STRUCTURE_SURVEY.equals(interventionType)) {
            sql = String.format("SELECT t.%s, ss.%s, ss.%s, ss.%s from task t left join sprayed_structures ss on t.structure_id = ss.id where id = ?", BUSINESS_STATUS, SPRAY_DATE, BASE_ENTITY_ID, Constants.SPRAY_OPERATOR);
        } else if (List.of(Action.SECONDARY_INDEX_CASE, Action.INDEX_CASE, Action.RCD).contains(interventionType)) {
            sql = "SELECT  t.business_status,e.updatedAt,t.for,e.json,hhi.household_id  from task t \n" +
                    "left join hdss_household_structure hhs on hhs.structure_id = t.for\n" +
                    "left join hdss_household_individual hhi on hhi.household_id = hhs.household_id\n" +
                    "left join hdss_individual hi on hi.individual_id = hhi.individual_id\n" +
                    "left join event e on e.baseEntityId = hi.identifier\n" +
                    "WHERE t.for  = ? and e.baseEntityId is not null\n" +
                    "order by e.updatedAt desc LIMIT 1";
        }

        final String SQL = sql;
        Runnable runnable = new Runnable() {
            @Override
            public void run() {
                Cursor cursor = getDatabase().rawQuery(SQL, new String[]{featureId});
                Location structure = null;
                if (Action.MDA_SURVEY.equals(interventionType)) {
                    structure = structureRepository.getLocationById(featureId);
                }
                CardDetails cardDetails = null;
                try {
                    if (cursor.moveToFirst()) {
                        cardDetails = createCardDetails(cursor, interventionType, structure);
                        cardDetails.setInterventionType(interventionType);
                    }
                } catch (Exception e) {
                    Timber.tag("WriteValue").w(e);
                } finally {
                    if (cursor != null) {
                        cursor.close();
                    }
                }

                // run on ui thread
                final CardDetails CARD_DETAILS = cardDetails;
                Timber.tag("WriteValue").i("ListTaskInteractor fetchInterventionDetails cardDetails %s",cardDetails);
                appExecutors.mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        Timber.tag("WriteValue").i("ListTaskInteractor fetchInterventionDetails isForForm %s",isForForm);

                        if (isForForm) {
                            getSprayDetails(interventionType, featureId, CARD_DETAILS);
                            ((ListTaskPresenter) presenterCallBack).onInterventionFormDetailsFetched(CARD_DETAILS);
                        } else {
                            ((ListTaskPresenter) presenterCallBack).onCardDetailsFetched(CARD_DETAILS);
                        }
                    }
                });
            }
        };

        appExecutors.diskIO().execute(runnable);
    }

    public List<HdssCompoundHousehold> getHdssHouseHoldBStructure(String structureId){
      return hdssRepository.getCompoundAndHouseholdListByStructureId(
            structureId);
    }

    private void getSprayDetails(String interventionType, String structureId, CardDetails cardDetails) {
        if (!IRS.equals(interventionType)) {
            return;
        }
        CommonPersonObject commonPersonObject = interactorUtils.fetchSprayDetails(interventionType, structureId,
                eventClientRepository, commonRepository);
        ((SprayCardDetails) cardDetails).setCommonPersonObject(commonPersonObject);
    }

    private CardDetails createCardDetails(Cursor cursor, String interventionType, Location location) {
        CardDetails cardDetails = null;
        if (MOSQUITO_COLLECTION.equals(interventionType) || LARVAL_DIPPING.equals(interventionType)) {
            cardDetails = createMosquitoHarvestCardDetails(cursor, interventionType);
        } else if (IRS.equals(interventionType)) {
            cardDetails = createSprayCardDetails(cursor);
        } else if (PAOT.equals(interventionType)) {
            cardDetails = createPaotCardDetails(cursor, interventionType);
        } else if (IRS_VERIFICATION.equals(interventionType)) {
            cardDetails = createIRSverificationCardDetails(cursor);
        } else if (REGISTER_FAMILY.equals(interventionType)) {
            cardDetails = createFamilyCardDetails(cursor);
        } else if (Arrays.asList(Action.MDA_SURVEY, Action.HABITAT_SURVEY, Action.LSM_HOUSEHOLD_SURVEY, Action.MDA_ONCHOCERCIASIS_SURVEY).contains(interventionType)) {
            cardDetails = createSurveyCardDetailsWithSprayDetails(cursor, interventionType, location);
        } else if (Action.STRUCTURE_SURVEY.equals(interventionType)) {
            cardDetails = createSurveyCardDetails(cursor, interventionType, location);
        } else if (List.of(Action.SECONDARY_INDEX_CASE, Action.INDEX_CASE, Action.RCD).contains(interventionType)) {
            cardDetails = createGdrsCardDetails(cursor, interventionType, location);
        }

        return cardDetails;
    }

    private CardDetails createSurveyCardDetailsWithSprayDetails(final Cursor cursor, final String interventionType, Location location) {
        String structureId = cursor.getString(cursor.getColumnIndex("base_entity_id"));
        String structureNumber = null;
        if (Action.MDA_SURVEY.equals(interventionType)) {
            structureNumber = location.getProperties().getStructureNumber() != null ? location.getProperties().getStructureNumber() : structureId.substring(structureId.length() - 4);
        }
        return new SurveyCardDetails(
                CardDetailsUtil.getTranslatedBusinessStatus(cursor.getString(cursor.getColumnIndex("spray_status"))),
                cursor.getString(cursor.getColumnIndex("spray_date")),
                cursor.getString(cursor.getColumnIndex("spray_operator")),
                structureNumber);
    }

    private CardDetails createSurveyCardDetails(final Cursor cursor, final String interventionType, Location location) {
        String structureId = cursor.getString(cursor.getColumnIndex("base_entity_id"));
        String structureNumber = null;
        if (Action.MDA_SURVEY.equals(interventionType)) {
            structureNumber = location.getProperties().getStructureNumber() != null ? location.getProperties().getStructureNumber() : structureId.substring(structureId.length() - 4);
        }
        String businessStatus = CardDetailsUtil.getTranslatedBusinessStatus(cursor.getString(cursor.getColumnIndex("business_status")));
        String date = cursor.getString(cursor.getColumnIndex("spray_date"));
        String operator = cursor.getString(cursor.getColumnIndex("spray_operator"));
        return new SurveyCardDetails(
                businessStatus,
                date,
                operator,
                structureNumber);
    }



    private CardDetails createGdrsCardDetails(final Cursor cursor, final String interventionType, Location location) {
        String businessStatus = CardDetailsUtil.getTranslatedBusinessStatus(cursor.getString(cursor.getColumnIndexOrThrow(BUSINESS_STATUS)));
        String date = cursor.getString(cursor.getColumnIndexOrThrow(UPDATED_AT));
        String json = cursor.getString(cursor.getColumnIndexOrThrow(JSON));
        String householdid = cursor.getString(cursor.getColumnIndexOrThrow(HOUSEHOLD_ID));

        String operator = null;
        try {
            JSONObject jsonForm = new JSONObject(json);
            JSONArray obs = getJSONArray(jsonForm, "obs");
            if (obs != null) {
                for (int i = 0; i < obs.length(); i++) {
                    JSONObject ob = obs.getJSONObject(i);
                    String fieldCode = getString(ob, "fieldCode");
                    JSONArray values = getJSONArray(ob, "values");
                    if (fieldCode != null && fieldCode.equals(JsonForm.HEALTH_WORKER_SUPERVISOR)) {
                        operator = values != null ? values.getString(0) : null;
                    }
                }
            }

        } catch (JSONException e) {
            operator = null;
        }

        return new SurveyCardDetails(
                businessStatus,
                date,
                operator,
                householdid);
    }

    private SprayCardDetails createSprayCardDetails(Cursor cursor) {
        String reason = cursor.getString(cursor.getColumnIndex("not_sprayed_reason"));
        if ("other".equals(reason)) {
            reason = cursor.getString(cursor.getColumnIndex("not_sprayed_other_reason"));
        }
        String householdHead = cursor.getString(cursor.getColumnIndex("compound_head_name"));
        if (StringUtils.isBlank(householdHead)) {
            householdHead = cursor.getString(cursor.getColumnIndex("family_head_name"));
        }
        return new SprayCardDetails(
                CardDetailsUtil.getTranslatedBusinessStatus(cursor.getString(cursor.getColumnIndex("spray_status"))),
                cursor.getString(cursor.getColumnIndex("property_type")),
                cursor.getString(cursor.getColumnIndex("spray_date")),
                cursor.getString(cursor.getColumnIndex("spray_operator")),
                householdHead,
                reason
        );
    }

    private MosquitoHarvestCardDetails createMosquitoHarvestCardDetails(Cursor cursor, String interventionType) {
        return new MosquitoHarvestCardDetails(
                CardDetailsUtil.getTranslatedBusinessStatus(cursor.getString(cursor.getColumnIndex("status"))),
                cursor.getString(cursor.getColumnIndex("start_date")),
                cursor.getString(cursor.getColumnIndex("end_date")),
                interventionType
        );
    }

    private MosquitoHarvestCardDetails createPaotCardDetails(Cursor cursor, String interventionType) {
        MosquitoHarvestCardDetails paotCardDetails = new MosquitoHarvestCardDetails(
                cursor.getString(cursor.getColumnIndex(PAOT_STATUS)),
                cursor.getString(cursor.getColumnIndex(LAST_UPDATED_DATE)),
                null,
                interventionType
        );
        paotCardDetails.setComments(cursor.getString(cursor.getColumnIndex(PAOT_COMMENTS)));
        return paotCardDetails;
    }

    private IRSVerificationCardDetails createIRSverificationCardDetails(Cursor cursor) {
        IRSVerificationCardDetails irsVerificationCardDetails = new IRSVerificationCardDetails(
                COMPLETE,
                cursor.getString(cursor.getColumnIndex(TRUE_STRUCTURE)),
                cursor.getString(cursor.getColumnIndex(ELIGIBLE_STRUCTURE)),
                cursor.getString(cursor.getColumnIndex(REPORT_SPRAY)),
                cursor.getString(cursor.getColumnIndex(CHALK_SPRAY)),
                cursor.getString(cursor.getColumnIndex(STICKER_SPRAY)),
                cursor.getString(cursor.getColumnIndex(CARD_SPRAY))
        );
        return irsVerificationCardDetails;
    }

    private FamilyCardDetails createFamilyCardDetails(Cursor cursor) {
        return new FamilyCardDetails(
                CardDetailsUtil.getTranslatedBusinessStatus(cursor.getString(cursor.getColumnIndex("business_status"))),
                cursor.getString(cursor.getColumnIndex("authored_on")),
                cursor.getString(cursor.getColumnIndex("owner"))

        );
    }

//    public void fetchLocations(String plan, String operationalArea) {
//        fetchLocations(plan, operationalArea, null, null);
//    }

    public void fetchLocationsWithParents(String plan, String operationalArea) {
        fetchLocationsWithParents(plan, operationalArea, null, null);
    }


//    public void fetchLocations(String plan, String operationalArea, String point, Boolean locationComponentActive) {
//        Runnable runnable = new Runnable() {
//
//            @Override
//            public void run() {
//                JSONObject featureCollection = null;
//
//                Location operationalAreaLocation = Utils.getOperationalAreaLocation(operationalArea);
//                List<TaskDetails> taskDetailsList = null;
//                List<Location> adjacentOperationalAreaLocations  = null;
//
//
//
//                try {
//                    featureCollection = createFeatureCollection();
//                    if (operationalAreaLocation != null) {
//                        Map<String, Set<Task>> tasks;
//                        if ("TRUE".equals(sharedPreferences.getPreference(IS_GDRS_PLAN))){
//                            tasks = taskRepository.getTasksByPlanAndGroupForGdrs(plan, operationalAreaLocation.getId());
//                        } else {
//                            tasks = taskRepository
//                                    .getTasksByPlanAndGroup(plan, operationalAreaLocation.getId());
//                        }
//                        List<Location> structures ;
//                        if(!Utils.isLitePlan()){
//                            structures = structureRepository.getLocationsByParentId(operationalAreaLocation.getId());
//                        } else {
//                            structures = revealApplication.getLocationRepository().getLocationsByParentId(operationalAreaLocation.getId());
//                        }
//                        Map<String, StructureDetails> structureNames = getStructureName(
//                                operationalAreaLocation.getId());
//                        taskDetailsList = IndicatorUtils.processTaskDetails(tasks);
//                        String indexCase = null;
//                        if (getInterventionLabel() == R.string.focus_investigation) {
//                            indexCase = getIndexCaseStructure(plan);
//                        }
//                        String features = GeoJsonUtils
//                                .getGeoJsonFromStructuresAndTasks(structures, tasks, indexCase, structureNames);
//                        featureCollection.put(GeoJSON.FEATURES, new JSONArray(features));
//
//                        adjacentOperationalAreaLocations = RevealApplication.getInstance().getLocationRepository().getLocationsByParentId(operationalAreaLocation.getProperties().getParentId());
//                    }
//                } catch (Exception e) {
//                    Timber.tag("Reveal Exception").w(e);
//                }
//                JSONObject finalFeatureCollection = featureCollection;
//                List<TaskDetails> finalTaskDetailsList = taskDetailsList;
//                final List<Location> finalAdjacentOperationalAreaLocations = adjacentOperationalAreaLocations;
//                appExecutors.mainThread().execute(new Runnable() {
//                    @Override
//                    public void run() {
//                        if (operationalAreaLocation != null) {
//                            operationalAreaId = operationalAreaLocation.getId();
//                            Feature operationalAreaFeature = Feature.fromJson(gson.toJson(operationalAreaLocation));
//                           List<Feature> adjacentOperationalAreaFeatures =  finalAdjacentOperationalAreaLocations.stream().map(location -> Feature.fromJson(
//                                   gson.toJson(location))).collect(Collectors.toList());
//                            if (locationComponentActive != null) {
//                                getPresenter().onStructuresFetched(finalFeatureCollection, operationalAreaFeature, adjacentOperationalAreaFeatures,
//                                        finalTaskDetailsList, point, locationComponentActive);
//                            } else  {
//                                getPresenter().onStructuresFetched(finalFeatureCollection, operationalAreaFeature, adjacentOperationalAreaFeatures,
//                                        finalTaskDetailsList);
//                            }
//                        } else {
//                            getPresenter().onStructuresFetched(finalFeatureCollection, null,null, null);
//                        }
//                    }
//                });
//
//            }
//
//        };
//
//        appExecutors.diskIO().execute(runnable);
//    }

    private void getParentLocations(List<Feature> locations, Location location) {
        if (location != null && location.getProperties() != null) {
            if (location.getProperties().getParentId() != null) {
                Location parentlocation = Utils.getLocationById(location.getProperties().getParentId());
                if (parentlocation != null) {
                    Feature parentFeature = Feature.fromJson(gson.toJson(parentlocation));
                    locations.add(parentFeature);
                    getParentLocations(locations, parentlocation);
                }
            }
        }
    }


    public void fetchLocationsWithParents(String plan, String operationalArea,
                                          String point, Boolean locationComponentActive) {

        Runnable runnable = new Runnable() {

            @Override
            public void run() {
                JSONObject featureCollection = null;

                Location operationalAreaLocation = Utils.getOperationalAreaLocation(operationalArea);
//                Timber.tag("WriteValue").i("fetchLocationsWithParents operationalAreaLocation  %s", operationalAreaLocation.getId());

                parentLocations = new ArrayList<>();

                if (operationalAreaLocation != null && operationalAreaLocation.getProperties() != null) {
                    Timber.tag("WriteValue").i("fetchLocationsWithParents operationalAreaLocation getId %s", operationalAreaLocation.getId());
                    if (operationalAreaLocation.getProperties().getParentId() != null) {
                        getParentLocations(parentLocations, operationalAreaLocation);
                    }
                }

                List<TaskDetails> taskDetailsList = null;
                List<Location> adjacentOperationalAreaLocations = null;

                try {
                    featureCollection = createFeatureCollection();
                    if (operationalAreaLocation != null) {
                        Map<String, Set<Task>> tasks = new HashMap<>();
                        Map<String, TaskRepository.TaskCount> taskCounts = null;

                        PlanDefinition planDefinitionById = planRepository.findPlanDefinitionById(
                            PreferencesUtil.getInstance().getCurrentPlanId());

                        if ("TRUE".equals(sharedPreferences.getPreference(IS_GDRS_PLAN))) {
                            tasks = taskRepository.getTasksByPlanAndGroupForGdrs(plan, operationalAreaLocation.getId());

                            List<String> structureIds = tasks.values().stream().flatMap(Collection::stream).map(Task::getForEntity).collect(Collectors.toList());
                             taskCounts = taskRepository.getGdrsMemberTaskCounts(structureIds, List.of(COMPLETE), List.of("CANCELLED"));


                        }
                        // Children of the operational area at any level (structures included):
                        // there is one location table, so no target-level branch.
                        List<Location> structures = revealApplication.getLocationRepository()
                                .getLocationsByParentId(operationalAreaLocation.getId());

                        // Tasks can live on the operational area itself and on its ancestor
                        // (admin/jurisdiction) locations, not just on structures below it. Pull
                        // tasks for the operational area, its loaded structures and its ancestors
                        // (keyed by structure_id). The structures list that feeds the existing
                        // structure renderer is left unchanged so normal structure rendering is
                        // not affected; admin-level task rendering is layered on separately.
                        if (!"TRUE".equals(sharedPreferences.getPreference(IS_GDRS_PLAN))) {
                            List<String> taskLocationIds = new ArrayList<>();
                            taskLocationIds.add(operationalAreaLocation.getId());
                            for (Location structure : structures) {
                                taskLocationIds.add(structure.getId());
                            }
                            for (Feature parentFeature : parentLocations) {
                                if (parentFeature.id() != null && !taskLocationIds.contains(parentFeature.id())) {
                                    taskLocationIds.add(parentFeature.id());
                                }
                            }
                            tasks = taskRepository.getTasksByPlanAndLocations(plan, taskLocationIds);
                            Timber.tag("TaskRender").d("fetchLocationsWithParents plan=%s oa=%s taskLocationIds=%d tasksKeyed=%d",
                                    plan, operationalAreaLocation.getId(), taskLocationIds.size(), tasks.size());

                            // Some tasks are not on child structures but on the operational area
                            // itself or on an ancestor (admin) location. Those keyed locations are
                            // not in the child-structure list the builder iterates, so add them as
                            // features here. Only locations with valid geometry/properties are
                            // added, to avoid a NullPointerException in the feature builder that
                            // would blank the whole map.
                            Set<String> renderedIds = structures.stream()
                                    .map(Location::getId).collect(Collectors.toSet());
                            for (String taskLocationId : tasks.keySet()) {
                                if (taskLocationId == null || renderedIds.contains(taskLocationId)) {
                                    continue;
                                }
                                Location taskLocation = operationalAreaLocation.getId().equals(taskLocationId)
                                        ? operationalAreaLocation
                                        : Utils.getLocationById(taskLocationId);
                                if (taskLocation != null && taskLocation.getProperties() != null
                                        && taskLocation.getGeometry() != null) {
                                    structures.add(taskLocation);
                                    renderedIds.add(taskLocationId);
                                } else {
                                    Timber.tag("TaskRender").w(
                                            "Skipping task location %s - missing location/properties/geometry; %d task(s) will not render",
                                            taskLocationId,
                                            tasks.get(taskLocationId) == null ? 0 : tasks.get(taskLocationId).size());
                                }
                            }

                            // A user who may create tasks (permission CREATE_TASK) must be able to
                            // tap the operational area and its ancestors, with or without tasks, so
                            // they are drawn as queryable features too. Only locations at or below
                            // the user's assignment are added: ancestors above it stay boundaries.
                            if (org.smartregister.reveal.util.DeviceTaskCreation.hasAnyPermission()) {
                                List<String> creatableIds = new ArrayList<>();
                                creatableIds.add(operationalAreaLocation.getId());
                                for (Feature parentFeature : parentLocations) {
                                    if (parentFeature.id() != null) {
                                        creatableIds.add(parentFeature.id());
                                    }
                                }
                                for (String locationId : creatableIds) {
                                    if (renderedIds.contains(locationId)
                                            || !org.smartregister.reveal.util.DeviceTaskCreation.isInAssignment(locationId)) {
                                        continue;
                                    }
                                    Location creatableLocation = operationalAreaLocation.getId().equals(locationId)
                                            ? operationalAreaLocation
                                            : Utils.getLocationById(locationId);
                                    if (creatableLocation != null && creatableLocation.getProperties() != null
                                            && creatableLocation.getGeometry() != null) {
                                        structures.add(creatableLocation);
                                        renderedIds.add(locationId);
                                    }
                                }
                            }

                            // Site points sit one level below their site, so they are not children
                            // of the operational area. Add the points of every site drawn here; they
                            // carry no tasks (the task stays on the site) and are drawn as symbols
                            // by site type (RevealMapHelper), not by the fill/circle layers.
                            List<Location> sitePoints = new ArrayList<>();
                            for (Location location : structures) {
                                if (location.getProperties() == null
                                        || !Utils.SITE.equalsIgnoreCase(location.getProperties().getGeographicLevel())) {
                                    continue;
                                }
                                for (Location child : revealApplication.getLocationRepository()
                                        .getLocationsByParentId(location.getId())) {
                                    if (child.getProperties() != null && child.getGeometry() != null
                                            && Utils.SITE_POINT.equalsIgnoreCase(child.getProperties().getGeographicLevel())
                                            && renderedIds.add(child.getId())) {
                                        sitePoints.add(child);
                                    }
                                }
                            }
                            structures.addAll(sitePoints);
                            Timber.tag("TaskRender").d("fetchLocationsWithParents oa=%s sitePoints=%d",
                                    operationalAreaLocation.getId(), sitePoints.size());
                        }
                        Timber.tag("WriteValue").i("fetchLocationsWithParents operationalAreaLocation structures size %s", tasks.size());
                        Timber.tag("WriteValue").i("fetchLocationsWithParents operationalAreaLocation structures size %s", structures.size());
                        Map<String, Boolean> isAHouseholdByStructureList =  hdssRepository.getIsAHouseholdByStructureList(structures.stream().map(PhysicalLocation::getId).collect(Collectors.toList()));
                        Map<String, StructureDetails> structureNames = getStructureName(
                                operationalAreaLocation.getId());
                        taskDetailsList = IndicatorUtils.processTaskDetails(tasks);
                        String indexCase = null;
                        if (getInterventionLabel() == R.string.focus_investigation) {
                            indexCase = getIndexCaseStructure(plan);
                        }
                        String features;
                        if ("TRUE".equals(sharedPreferences.getPreference(IS_GDRS_PLAN))){
                            features = GeoJsonUtils
                                    .getGeoJsonFromStructuresAndTasksForGdrs(structures, tasks, indexCase, structureNames,taskCounts, isAHouseholdByStructureList);
                            featureCollection.put(GeoJSON.FEATURES, new JSONArray(features));
                        } else {
                            // The polygon fill comes from ActivityProgress (one row per location
                            // for this plan), not from the individual tasks. Rows are kept current
                            // on every task write; the first time (no rows yet, e.g. an upgraded
                            // install) they are built once from the tasks already on the device.
                            org.smartregister.reveal.repository.ActivityProgressRepository progressRepository =
                                    revealApplication.getActivityProgressRepository();
                            Map<String, ActivityProgress> progressByLocation = progressRepository.getByPlan(plan);
                            if (progressByLocation.isEmpty()) {
                                progressRepository.recomputeAll();
                                progressByLocation = progressRepository.getByPlan(plan);
                            }
                            Timber.tag("TaskRender").d("fetchLocationsWithParents plan=%s progressRows=%d",
                                    plan, progressByLocation.size());
                           features = GeoJsonUtils
                                    .getGeoJsonFromStructuresAndTasks(structures, tasks, indexCase, structureNames,planDefinitionById, progressByLocation);
                            featureCollection.put(GeoJSON.FEATURES, new JSONArray(features));
                        }

                        Timber.tag("WriteValue").i("operationalAreaLocation structures size %s", structures.size());

                        adjacentOperationalAreaLocations = RevealApplication.getInstance().getLocationRepository().getLocationsByParentId(operationalAreaLocation.getProperties().getParentId());
                    }
                } catch (Exception e) {
                    // Log enough context to diagnose an empty/blank map: a failure here leaves the
                    // feature collection unpopulated so nothing renders.
                    Timber.tag("TaskRender").e(e,
                            "fetchLocationsWithParents failed plan=%s operationalArea=%s - map may render empty",
                            plan, operationalArea);
                    Timber.tag("Reveal Exception").w(e);
                }
                JSONObject finalFeatureCollection = featureCollection;
                List<TaskDetails> finalTaskDetailsList = taskDetailsList;

                final List<Location> finalAdjacentOperationalAreaLocations = adjacentOperationalAreaLocations;
                appExecutors.mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        if (operationalAreaLocation != null && finalAdjacentOperationalAreaLocations!=null) {
                            operationalAreaId = operationalAreaLocation.getId();
                            Feature operationalAreaFeature = Feature.fromJson(gson.toJson(operationalAreaLocation));
                            List<Feature> adjacentOperationalAreaFeatures = finalAdjacentOperationalAreaLocations.stream().map(location -> Feature.fromJson(
                                    gson.toJson(location))).collect(Collectors.toList());
                            if (locationComponentActive != null) {
                                getPresenter().onStructuresAndParentsFetched(finalFeatureCollection, operationalAreaFeature, adjacentOperationalAreaFeatures,
                                        finalTaskDetailsList, point, locationComponentActive, parentLocations);
                            } else {
                                getPresenter().onStructuresAndParentsFetched(finalFeatureCollection, operationalAreaFeature, adjacentOperationalAreaFeatures,
                                        finalTaskDetailsList, parentLocations);
                            }
                        } else {
                            getPresenter().onStructuresAndParentsFetched(finalFeatureCollection, null, null, null, parentLocations);
                        }
                    }
                });

            }

        };

        appExecutors.diskIO().execute(runnable);
    }


    protected String getStructureNamesSelect(String mainCondition) {
        SmartRegisterQueryBuilder queryBuilder = new SmartRegisterQueryBuilder();
        queryBuilder.selectInitiateMainTable(STRUCTURES_TABLE, new String[]{
                String.format("COALESCE(%s.%s,%s,%s,%s)", FAMILY, FIRST_NAME, STRUCTURE_NAME, NAME, FAMILY_HEAD_NAME),
                String.format("group_concat(%s.%s||' '||%s.%s)", FAMILY_MEMBER, FIRST_NAME, FAMILY_MEMBER,
                        LAST_NAME)}, ID_);
        queryBuilder.customJoin(String.format("LEFT JOIN %s ON %s.%s = %s.%s AND %s.%s IS NULL collate nocase ",
                FAMILY, STRUCTURES_TABLE, ID_, FAMILY, STRUCTURE_ID, FAMILY, DATE_REMOVED));
        queryBuilder.customJoin(String.format("LEFT JOIN %s ON %s.%s = %s.%s AND %s.%s IS NULL collate nocase ",
                FAMILY_MEMBER, FAMILY, BASE_ENTITY_ID, FAMILY_MEMBER, RELATIONAL_ID, FAMILY_MEMBER, DATE_REMOVED));
        queryBuilder.customJoin(String.format("LEFT JOIN %s ON %s.%s = %s.%s collate nocase ",
                SPRAYED_STRUCTURES, STRUCTURES_TABLE, ID_, SPRAYED_STRUCTURES, ID));
        return queryBuilder.mainCondition(mainCondition);
    }

    private Map<String, StructureDetails> getStructureName(String parentId) {
        Cursor cursor = null;
        Map<String, StructureDetails> structureNames = new HashMap<>();
        try {
            String query = getStructureNamesSelect(String.format("%s=?",
                    Constants.DatabaseKeys.PARENT_ID))
                    .concat(String.format(" GROUP BY %s.%s", STRUCTURES_TABLE, ID_));
            Timber.d(query);
            cursor = getDatabase().rawQuery(query, new String[]{parentId});
            while (cursor.moveToNext()) {
                structureNames
                        .put(cursor.getString(0), new StructureDetails(cursor.getString(1), cursor.getString(2)));
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return structureNames;
    }

    private String getIndexCaseStructure(String planId) {
        Cursor cursor = null;
        String structureId = null;
        try {
            String query = getMemberTasksSelect(String.format("%s=? AND %s=? ",
                    PLAN_ID, CODE), new String[]{});
            Timber.d(query);
            cursor = getDatabase().rawQuery(query, new String[]{planId, CASE_CONFIRMATION});
            if (cursor.moveToNext()) {
                structureId = cursor.getString(0);
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return structureId;
    }

    private JSONObject createFeatureCollection() throws JSONException {
        JSONObject featureCollection = new JSONObject();
        featureCollection.put(GeoJSON.TYPE, GeoJSON.FEATURE_COLLECTION);
        return featureCollection;
    }

    private ListTaskContract.Presenter getPresenter() {
        return (ListTaskContract.Presenter) presenterCallBack;
    }

    public void markStructureAsInactive(Feature feature) {

        try {
            Location structure = structureRepository.getLocationById(feature.id());
            structure.getProperties().setStatus(INACTIVE);
            structureRepository.addOrUpdate(structure);

            String taskIdentifier = feature.getStringProperty(TASK_IDENTIFIER);
            taskRepository.cancelTaskByIdentifier(taskIdentifier);

            revealApplication.setSynced(false);
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }
        LocationRepository locationRepository = RevealApplication.getInstance().getLocationRepository();
        Location currentOperationalArea = locationRepository
                .getLocationByName(PreferencesUtil.getInstance().getCurrentOperationalArea());
        if (currentOperationalArea != null) {

            Map<String, Set<Task>> tasks = taskRepository
                    .getTasksByPlanAndGroup(PreferencesUtil.getInstance().getCurrentPlanId(),
                            currentOperationalArea.getId());
            this.setTaskDetails(IndicatorUtils.processTaskDetails(tasks));
        }

        appExecutors.mainThread().execute(new Runnable() {
            @Override
            public void run() {
                ((ListTaskPresenter) presenterCallBack).onStructureMarkedInactive();
            }
        });

    }

    public void markStructureAsIneligible(Feature feature, String reasonUnligible) {


        appExecutors.mainThread().execute(new Runnable() {
            @Override
            public void run() {
                ((ListTaskPresenter) presenterCallBack).onStructureMarkedIneligible();
            }
        });
    }

    private String[] getStructureColumns() {
        return new String[]{
                TASK_TABLE + "." + ID_,
                TASK_TABLE + "." + CODE,
                TASK_TABLE + "." + FOR,
                TASK_TABLE + "." + BUSINESS_STATUS,
                TASK_TABLE + "." + STATUS,
                TASK_TABLE + "." + STRUCTURE_ID
        };
    }

    public String getTaskSelect(String mainCondition) {
        SmartRegisterQueryBuilder queryBuilder = new SmartRegisterQueryBuilder();
        queryBuilder.selectInitiateMainTable(TASK_TABLE, getStructureColumns(), ID_);
        return queryBuilder.mainCondition(mainCondition);
    }

    public void resetInterventionTaskInfo(String interventionType, String featureId) {
        String sql = String.format(getTaskSelect("%s = ? and %s = ?"),
                FOR, CODE);

        final String SQL = sql;

        appExecutors.diskIO().execute(() -> {
            StructureTaskDetails taskDetails = null;
            Cursor cursor = null;
            boolean taskInfoResetSuccessful = false;
            try {
                cursor = getDatabase().rawQuery(SQL, new String[]{featureId, interventionType});
                if (cursor.moveToNext()) {
                    taskDetails = readTaskDetails(cursor);
                }

            } catch (Exception e) {
                Timber.tag("Reveal Exception").w(e, "Error querying tasks details for %s", featureId);
            } finally {
                if (cursor != null) {
                    cursor.close();
                }
            }

            // Reset task info
            taskInfoResetSuccessful = interactorUtils.resetTaskInfo(getDatabase(), taskDetails);

            boolean finalTaskInfoResetSuccessful = taskInfoResetSuccessful;
            appExecutors.mainThread().execute(() -> {
                getPresenter().onInterventionTaskInfoReset(finalTaskInfoResetSuccessful);
            });
        });


    }

    public StructureTaskDetails readTaskDetails(Cursor cursor) {
        StructureTaskDetails task = new StructureTaskDetails(cursor.getString(cursor.getColumnIndex(ID_)));
        task.setTaskCode(cursor.getString(cursor.getColumnIndex(CODE)));
        task.setTaskEntity(cursor.getString(cursor.getColumnIndex(FOR)));
        task.setBusinessStatus(cursor.getString(cursor.getColumnIndex(BUSINESS_STATUS)));
        task.setTaskStatus(cursor.getString(cursor.getColumnIndex(STATUS)));
        task.setStructureId(cursor.getString(cursor.getColumnIndex(STRUCTURE_ID)));
        return task;
    }

    @Override
    public void handleLasteventFound(org.smartregister.domain.Event event) {
        getPresenter().onEventFound(event);
    }

    public void editCDDTaskCompleteStatus(Feature feature, boolean isTaskComplete) {

        String taskIdentifier = getPropertyValue(feature, TASK_IDENTIFIER);

        Task task = taskRepository.getTaskByIdentifier(taskIdentifier);
        Map<String, String> details = new HashMap<>();
        details.put(TASK_IDENTIFIER, taskIdentifier);
        details.put(Constants.Properties.TASK_BUSINESS_STATUS, task.getBusinessStatus());
        details.put(Constants.Properties.TASK_STATUS, task.getStatus().name());
        details.put(Constants.Properties.LOCATION_ID, feature.id());
        details.put(Constants.Properties.APP_VERSION_NAME, BuildConfig.VERSION_NAME);
        String businessStatus = isTaskComplete ? COMPLETE : INCOMPLETE;
        task.setBusinessStatus(businessStatus);
        task.setStatus(Task.TaskStatus.COMPLETED);
        task.setLastModified(new DateTime());
        taskRepository.add(task);
        revealApplication.setSynced(false);
        appExecutors.mainThread().execute(new Runnable() {
            @Override
            public void run() {
                ((ListTaskPresenter) presenterCallBack).onCDDTaskCompleteStatusEdited(businessStatus);
            }
        });
    }

    public List<TaskDetails> getTaskDetails() {
        return taskDetails;
    }

    public void setTaskDetails(List<TaskDetails> taskDetails) {
        this.taskDetails = taskDetails;
    }

}
