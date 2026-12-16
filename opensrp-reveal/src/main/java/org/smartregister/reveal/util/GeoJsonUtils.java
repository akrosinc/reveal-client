package org.smartregister.reveal.util;

import static org.smartregister.reveal.interactor.ListTaskInteractor.gson;
import static org.smartregister.reveal.util.Constants.Action.INDEX_CASE_MEMBER;
import static org.smartregister.reveal.util.Constants.Action.RCD_MEMBER;
import static org.smartregister.reveal.util.Constants.Action.SECONDARY_INDEX_CASE_MEMBER;
import static org.smartregister.reveal.util.Constants.BusinessStatus.BEDNET_DISTRIBUTED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.BLOOD_SCREENING_COMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.COMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.FAMILY_NO_TASK_REGISTERED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.FAMILY_REGISTERED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.FULLY_RECEIVED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.INELIGIBLE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NONE_RECEIVED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NOT_DISPENSED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NOT_ELIGIBLE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NOT_VISITED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.PARTIALLY_RECEIVED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.PARTIALLY_SPRAYED;
import static org.smartregister.reveal.util.Constants.BusinessStatus.SMC_COMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.SPAQ_COMPLETE;
import static org.smartregister.reveal.util.Constants.BusinessStatus.SPRAYED;
import static org.smartregister.reveal.util.Constants.GeoJSON.IS_INDEX_CASE;
import static org.smartregister.reveal.util.Constants.Intervention.BEDNET_DISTRIBUTION;
import static org.smartregister.reveal.util.Constants.Intervention.BLOOD_SCREENING;
import static org.smartregister.reveal.util.Constants.Intervention.CASE_CONFIRMATION;
import static org.smartregister.reveal.util.Constants.Intervention.MDA_ADHERENCE;
import static org.smartregister.reveal.util.Constants.Intervention.MDA_DISPENSE;
import static org.smartregister.reveal.util.Constants.Intervention.MDA_DRUG_RECON;
import static org.smartregister.reveal.util.Constants.Intervention.REGISTER_FAMILY;
import static org.smartregister.reveal.util.Constants.MDA_ADHERENCE_COMPLETE_COUNT;
import static org.smartregister.reveal.util.Constants.MDA_DRUG_RECON_COMPLETE_COUNT;
import static org.smartregister.reveal.util.Constants.MDA_TASK_COUNT;
import static org.smartregister.reveal.util.Constants.Properties.ACTIVITY_PROGRESS;
import static org.smartregister.reveal.util.Constants.Properties.PROGRESS_GEOGRAPHIC_LEVEL;
import static org.smartregister.reveal.util.Constants.Properties.COMPOUND_ID;
import static org.smartregister.reveal.util.Constants.Properties.FAMILY_MEMBER_NAMES;
import static org.smartregister.reveal.util.Constants.Properties.FEATURE_SELECT_TASK_BUSINESS_STATUS;
import static org.smartregister.reveal.util.Constants.Properties.FORM_FOR_TASK;
import static org.smartregister.reveal.util.Constants.Properties.FORM_TEMPLATE;
import static org.smartregister.reveal.util.Constants.Properties.HOUSEHOLD_ID;
import static org.smartregister.reveal.util.Constants.Properties.LOCATION_TYPE;
import static org.smartregister.reveal.util.Constants.Properties.LOCATION_UUID;
import static org.smartregister.reveal.util.Constants.Properties.LOCATION_VERSION;
import static org.smartregister.reveal.util.Constants.Properties.STRUCTURE_NAME;
import static org.smartregister.reveal.util.Constants.Properties.TASK_BUSINESS_STATUS;
import static org.smartregister.reveal.util.Constants.Properties.TASK_CODE;
import static org.smartregister.reveal.util.Constants.Properties.TASK_CODE_LIST;
import static org.smartregister.reveal.util.Constants.Properties.TASK_COUNT;
import static org.smartregister.reveal.util.Constants.Properties.TASK_COLOR;
import static org.smartregister.reveal.util.Constants.Properties.TASK_IDENTIFIER;
import static org.smartregister.reveal.util.Constants.Properties.TASK_STATUS;

import androidx.annotation.NonNull;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.smartregister.domain.Action;
import org.smartregister.domain.Action.ActionConfigEnum;
import org.smartregister.domain.Action.ActionTaskConfig;
import org.smartregister.domain.Location;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.domain.Task;
import org.smartregister.repository.TaskRepository;
import org.smartregister.reveal.model.ActivityProgress;
import org.smartregister.reveal.model.ActivityProgressState;
import org.smartregister.reveal.model.StructureDetails;
import org.smartregister.reveal.model.TaskDetails;
import timber.log.Timber;

/**
 * Created by samuelgithengi on 1/7/19.
 */
public class GeoJsonUtils {

    private static final String MDA_DISPENSE_TASK_COUNT = "mda_dispense_task_count";

    public static String getGeoJsonFromLocations(List<Location> locations){
        return gson.toJson(locations);
    }

    public static String getGeoJsonFromStructuresAndTasks(List<Location> structures, Map<String, Set<Task>> tasks, String indexCase, Map<String, StructureDetails> structureNames, PlanDefinition planDefinition) {
        return getGeoJsonFromStructuresAndTasks(structures, tasks, indexCase, structureNames, planDefinition, null);
    }

    /**
     * Builds the map features. When {@code progressByLocation} is not null the polygon fill comes
     * from the location's {@link ActivityProgress} (feature property {@code taskColor}, read by the
     * map style) and no longer from the individual tasks: a location with a progress row is
     * coloured by its state, a location without one gets a transparent fill. The task properties
     * (identifier, code, form, ...) are still set so a tap can open the task selection.
     * When it is null the previous task-based colouring is untouched.
     */
    public static String getGeoJsonFromStructuresAndTasks(List<Location> structures, Map<String, Set<Task>> tasks, String indexCase, Map<String, StructureDetails> structureNames, PlanDefinition planDefinition, Map<String, ActivityProgress> progressByLocation) {
        for (Location structure : structures) {
            Set<Task> taskSet = tasks.get(structure.getId());
            HashMap<String, String> taskProperties = new HashMap<>();

            StringBuilder interventionList = new StringBuilder();

            Map<String, Integer> mdaStatusMap = new HashMap<>();
            mdaStatusMap.put(FULLY_RECEIVED, 0);
            mdaStatusMap.put(NONE_RECEIVED, 0);
            mdaStatusMap.put(NOT_ELIGIBLE, 0);
            mdaStatusMap.put(SMC_COMPLETE, 0);
            mdaStatusMap.put(NOT_DISPENSED, 0);
            mdaStatusMap.put(INELIGIBLE, 0);
            mdaStatusMap.put(NOT_VISITED, 0);
            mdaStatusMap.put(MDA_DISPENSE_TASK_COUNT, 0);
            mdaStatusMap.put(MDA_TASK_COUNT, 0);
            mdaStatusMap.put(MDA_ADHERENCE, 0);
            mdaStatusMap.put(MDA_DRUG_RECON, 0);
            mdaStatusMap.put(MDA_ADHERENCE_COMPLETE_COUNT, 0);
            mdaStatusMap.put(MDA_DRUG_RECON_COMPLETE_COUNT, 0);
            StateWrapper state = new StateWrapper();
            if (taskSet == null) {
                handleFamilyRegDoneInOtherPlan(structureNames,taskProperties,structure);
                if (progressByLocation != null && structure.getProperties() != null) {
                    // No tasks here, but a progress row may still exist (e.g. synced from the
                    // server); either way the fill is decided by the progress row alone.
                    applyActivityProgress(taskProperties, progressByLocation.get(structure.getId()), structure);
                    structure.getProperties().setCustomProperties(taskProperties);
                }
                continue;
            }
            // Number of tasks on this location. A location may now hold many tasks (e.g. an
            // operational area or admin location); rendering keys off count > 0 while the
            // individual task is chosen from a modal on feature click.
            int taskCount = taskSet.size();
            for (Task task : taskSet) {
                calculateState(task, state, mdaStatusMap);

                taskProperties = new HashMap<>();
                taskProperties.put(TASK_IDENTIFIER, task.getIdentifier());
                if ((getBuildCountry() == Country.ZAMBIA || getBuildCountry() == Country.SENEGAL || getBuildCountry()
                        == Country.SENEGAL_EN)
                        && PARTIALLY_SPRAYED.equals(task.getBusinessStatus())) { // Set here for non residential structures
                    taskProperties.put(TASK_BUSINESS_STATUS, SPRAYED);
                } else {
                    taskProperties.put(TASK_BUSINESS_STATUS, task.getBusinessStatus());
                }
                taskProperties.put(FEATURE_SELECT_TASK_BUSINESS_STATUS, task.getBusinessStatus()); // used to determine action to take when a feature is selected
                taskProperties.put(TASK_STATUS, task.getStatus().name());
                taskProperties.put(TASK_CODE, task.getCode());

                Optional<Action> anyAction = planDefinition.getActions().stream()
                    .filter(action -> action.getForm() != null)
                    .filter(action -> action.getCode().equals(task.getCode())).findAny();

                if (anyAction.isPresent()){
                    Action action = anyAction.get();
                    if (action.getForm()!=null){
                        taskProperties.put(FORM_FOR_TASK,action.getForm().getName());
                        if (action.getForm().isTemplate()){
                            taskProperties.put(FORM_TEMPLATE,action.getForm().getTitle());
                            // The form payload (tens of KB) is NOT copied onto every feature:
                            // thousands of structures x payload ran the map out of memory. It is
                            // resolved from the plan when a feature is tapped (ListTaskPresenter).
                        }
                    }


                    if (action.getConfig() != null) {
                        action.getConfig().entrySet().stream()
                            .forEach(actionConfigEnumActionTaskConfigEntry -> Timber.tag("TestFrag")
                                .i("Geojson getGeoJsonFromStructuresAndTasks key=%s,value=%s"
                                    , actionConfigEnumActionTaskConfigEntry.getKey(),actionConfigEnumActionTaskConfigEntry.getValue()));
                    }

                    if (action.getConfig()!=null && !action.getConfig().isEmpty() && action.getConfig().containsKey(
                        ActionConfigEnum.TASK_COLOR_CONFIG)){

                        ActionTaskConfig actionTaskConfig = action.getConfig()
                            .get(ActionConfigEnum.TASK_COLOR_CONFIG);

                        if (actionTaskConfig!=null) {
                            Timber.tag("TestFrag").i("Geojson getGeoJsonFromStructuresAndTasks actionTaskConfig is not null actionTaskConfig='%s'",actionTaskConfig);

                            Timber.tag("TestFrag").i("Geojson getGeoJsonFromStructuresAndTasks businessStatus='%s'",task.getBusinessStatus());

                            Map<String, String> businessStatusMap = actionTaskConfig.getBusinessStatusMap();
                            Timber.tag("TestFrag").i("Geojson getGeoJsonFromStructuresAndTasks businessStatusMap.containsKey(task.getBusinessStatus()!=null?task.getBusinessStatus():null)='%s'",businessStatusMap.containsKey(task.getBusinessStatus()!=null?task.getBusinessStatus():null));

                            if (businessStatusMap.containsKey(task.getBusinessStatus()!=null?task.getBusinessStatus():null)){
                                 String color = businessStatusMap.get(task.getBusinessStatus());
                                 taskProperties.put(TASK_COLOR,color);
                             }
                         }
                    }
                }

                if (indexCase != null && structure.getId().equals(indexCase)) {
                    taskProperties.put(IS_INDEX_CASE, Boolean.TRUE.toString());
                } else {
                    taskProperties.put(IS_INDEX_CASE, Boolean.FALSE.toString());
                }

                if (List.of(Constants.Action.INDEX_CASE, Constants.Action.RCD, Constants.Action.SECONDARY_INDEX_CASE).contains(task.getCode())){
                    if (task.getHouseholdId() != null) {
                        taskProperties.put(HOUSEHOLD_ID, task.getHouseholdId());
                    }
                    if (task.getCompoundId() != null) {
                        taskProperties.put(COMPOUND_ID, task.getCompoundId());
                    }
                }

                taskProperties.put(LOCATION_UUID, structure.getProperties().getUid());
                taskProperties.put(LOCATION_VERSION, structure.getProperties().getVersion() + "");
                taskProperties.put(LOCATION_TYPE, structure.getProperties().getType());
                interventionList.append(task.getCode());
                interventionList.append("~");

            }

            populateBusinessStatus(taskProperties, mdaStatusMap, state);

            taskProperties.put(TASK_CODE_LIST, interventionList.toString());
            taskProperties.put(TASK_COUNT, String.valueOf(taskCount));
            if (structureNames.get(structure.getId()) != null) {
                taskProperties.put(STRUCTURE_NAME, structureNames.get(structure.getId()).getStructureName());
                taskProperties.put(FAMILY_MEMBER_NAMES, structureNames.get(structure.getId()).getFamilyMembersNames());
            }
            if (progressByLocation != null) {
                applyActivityProgress(taskProperties, progressByLocation.get(structure.getId()), structure);
            }
            structure.getProperties().setCustomProperties(taskProperties);

        }
        String json = gson.toJson(structures);

        return json;
    }

    /**
     * Sets the polygon fill from the location's progress. The map style already paints a feature
     * with its {@code taskColor} property when it is non-empty, so no style change is needed. No
     * progress row means no fill (a fully transparent colour; the outline is still drawn).
     */
    private static void applyActivityProgress(Map<String, String> properties, ActivityProgress progress, Location structure) {
        if (progress != null && progress.getState() != null) {
            properties.put(TASK_COLOR, progress.getState().getColorHex());
            properties.put(ACTIVITY_PROGRESS, progress.getState().name());
        } else {
            properties.put(TASK_COLOR, ActivityProgressState.NO_FILL_COLOR);
        }

        // Level used by the progress panel's map focus: the row's level, else the location's own,
        // else "structure" (structures usually carry no level), matching the repository's rule.
        String level = progress != null ? progress.getGeographicLevel() : null;
        if (StringUtils.isBlank(level) && structure.getProperties() != null) {
            level = structure.getProperties().getGeographicLevel();
        }
        properties.put(PROGRESS_GEOGRAPHIC_LEVEL, StringUtils.isBlank(level) ? "structure" : level);
    }

    public static String getGeoJsonFromStructuresAndTasksForGdrs(List<Location> structures, Map<String
            , Set<Task>> tasks, String indexCase, Map<String, StructureDetails> structureNames
            , Map<String, TaskRepository.TaskCount> taskCountMap
            , Map<String,Boolean> isAHouseholdMap) {
        for (Location structure : structures) {
            Set<Task> taskSet = tasks.get(structure.getId());
            HashMap<String, String> taskProperties = new HashMap<>();

            StringBuilder interventionList = new StringBuilder();

            Map<String, Integer> mdaStatusMap = new HashMap<>();

            StateWrapper state = new StateWrapper();

            if ((taskSet == null || taskSet.isEmpty())) {
                if (isAHouseholdMap.containsKey(structure.getId()) && Boolean.TRUE.equals(isAHouseholdMap.get(structure.getId()))) {
                    taskProperties.put("isAHousehold", "*");
                }
                structure.getProperties().setCustomProperties(taskProperties);
            }

            if (taskSet == null) {
                handleFamilyRegDoneInOtherPlan(structureNames,taskProperties,structure);
                continue;
            }

            for (Task task : taskSet) {

                calculateState(task, state, mdaStatusMap);

                taskProperties = new HashMap<>();
                taskProperties.put(TASK_IDENTIFIER, task.getIdentifier());
                if ((getBuildCountry() == Country.ZAMBIA || getBuildCountry() == Country.SENEGAL || getBuildCountry()
                        == Country.SENEGAL_EN)
                        && PARTIALLY_SPRAYED.equals(task.getBusinessStatus())) { // Set here for non residential structures
                    taskProperties.put(TASK_BUSINESS_STATUS, SPRAYED);
                } else {
                    taskProperties.put(TASK_BUSINESS_STATUS, task.getBusinessStatus());
                }
                taskProperties.put(FEATURE_SELECT_TASK_BUSINESS_STATUS, task.getBusinessStatus()); // used to determine action to take when a feature is selected
                taskProperties.put(TASK_STATUS, task.getStatus().name());
                taskProperties.put(TASK_CODE, task.getCode());

                if (indexCase != null && structure.getId().equals(indexCase)) {
                    taskProperties.put(IS_INDEX_CASE, Boolean.TRUE.toString());
                } else {
                    taskProperties.put(IS_INDEX_CASE, Boolean.FALSE.toString());
                }

                if (List.of(Constants.Action.INDEX_CASE, Constants.Action.RCD, Constants.Action.SECONDARY_INDEX_CASE).contains(task.getCode())){
                    if (task.getHouseholdId() != null) {
                        taskProperties.put(HOUSEHOLD_ID, task.getHouseholdId());
                    }
                    if (task.getCompoundId() != null) {
                        taskProperties.put(COMPOUND_ID, task.getCompoundId());
                    }
                }

                taskProperties.put(LOCATION_UUID, structure.getProperties().getUid());
                taskProperties.put(LOCATION_VERSION, structure.getProperties().getVersion() + "");
                taskProperties.put(LOCATION_TYPE, structure.getProperties().getType());


                String rcdCountKey = task.getForEntity().concat("-").concat(RCD_MEMBER);
                String indexCaseCountKey = task.getForEntity().concat("-").concat(INDEX_CASE_MEMBER);
                String secondaryIndexCaseCountKey = task.getForEntity().concat("-").concat(SECONDARY_INDEX_CASE_MEMBER);

                if (taskCountMap!=null){
                    if (taskCountMap.containsKey(rcdCountKey)){
                        taskProperties.put("rcdCountKey",
                                String.valueOf(taskCountMap.get(rcdCountKey)!=null? Objects.requireNonNull(taskCountMap.get(rcdCountKey)).getCount():null));
                    }
                    if (taskCountMap.containsKey(indexCaseCountKey)){
                        taskProperties.put("indexCaseCountKey",
                                String.valueOf(taskCountMap.get(indexCaseCountKey)!=null? Objects.requireNonNull(taskCountMap.get(indexCaseCountKey)).getCount():null));
                    }
                    if (taskCountMap.containsKey(secondaryIndexCaseCountKey)){
                        taskProperties.put("secondaryIndexCaseCountKey",
                                String.valueOf(taskCountMap.get(secondaryIndexCaseCountKey)!=null? Objects.requireNonNull(taskCountMap.get(secondaryIndexCaseCountKey)).getCount():null));
                    }
                }

                interventionList.append(task.getCode());
                interventionList.append("~");

            }

            populateBusinessStatus(taskProperties, mdaStatusMap, state);

            taskProperties.put(TASK_CODE_LIST, interventionList.toString());
            if (structureNames.get(structure.getId()) != null) {
                taskProperties.put(STRUCTURE_NAME, structureNames.get(structure.getId()).getStructureName());
                taskProperties.put(FAMILY_MEMBER_NAMES, structureNames.get(structure.getId()).getFamilyMembersNames());
            }



            structure.getProperties().setCustomProperties(taskProperties);
        }
        return gson.toJson(structures);
    }

    @NonNull
    private static Country getBuildCountry() {
        return PreferencesUtil.getInstance().getBuildCountry();
    }

    private static void calculateState(Task task, StateWrapper state, @NonNull Map<String, Integer> mdaStatusMap) {
        if (Utils.isResidentialStructure(task.getCode())) {
            switch (task.getCode()) {
                case REGISTER_FAMILY:
                    state.familyRegTaskExists = true;
                    state.familyRegistered = COMPLETE.equals(task.getBusinessStatus());
                    state.ineligibleForFamReg = NOT_ELIGIBLE.equals(task.getBusinessStatus());
                    break;
                case BEDNET_DISTRIBUTION:
                    state.bednetDistributed = COMPLETE.equals(task.getBusinessStatus()) || NOT_ELIGIBLE.equals(task.getBusinessStatus());
                    state.bednetDistributionExists = true;
                    break;
                case BLOOD_SCREENING:
                    if (!state.bloodScreeningDone) {
                        state.bloodScreeningDone = COMPLETE.equals(task.getBusinessStatus()) || NOT_ELIGIBLE.equals(task.getBusinessStatus());
                    }
                    state.bloodScreeningExists = true;
                    break;
                case CASE_CONFIRMATION:
                    state.caseConfirmed = COMPLETE.equals(task.getBusinessStatus());
                    break;
                case MDA_ADHERENCE:
                    state.mdaAdhered = COMPLETE.equals(task.getBusinessStatus()) || NOT_ELIGIBLE.equals(task.getBusinessStatus());
                    mdaStatusMap.put(MDA_TASK_COUNT, mdaStatusMap.get(MDA_TASK_COUNT) + 1);
                    mdaStatusMap.put(MDA_ADHERENCE, mdaStatusMap.get(MDA_ADHERENCE) + 1);
                    if (SPAQ_COMPLETE.equals(task.getBusinessStatus())) {
                        mdaStatusMap.put(MDA_ADHERENCE_COMPLETE_COUNT, mdaStatusMap.get(MDA_ADHERENCE_COMPLETE_COUNT) + 1);
                    }
                    break;
                case MDA_DRUG_RECON:
                    mdaStatusMap.put(MDA_TASK_COUNT, mdaStatusMap.get(MDA_TASK_COUNT) + 1);
                    mdaStatusMap.put(MDA_DRUG_RECON, mdaStatusMap.get(MDA_DRUG_RECON) + 1);
                    if (COMPLETE.equals(task.getBusinessStatus())) {
                        mdaStatusMap.put(MDA_DRUG_RECON_COMPLETE_COUNT, mdaStatusMap.get(MDA_DRUG_RECON_COMPLETE_COUNT) + 1);
                    }
                    break;
                case MDA_DISPENSE:
                    mdaStatusMap.put(MDA_TASK_COUNT, mdaStatusMap.get(MDA_TASK_COUNT) + 1);
                    populateMDAStatus(task, mdaStatusMap);
                    break;
                default:
                    break;
            }

        }
    }

    private static void populateMDAStatus(Task task, Map<String, Integer> mdaStatusMap) {
        mdaStatusMap.put(MDA_DISPENSE_TASK_COUNT, mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT) + 1);
        if (Utils.isCountryBuild(Country.NIGERIA)) {
            populateSMCDispenceStatus(task, mdaStatusMap);
            return;
        }
        switch (task.getBusinessStatus()) {
            case FULLY_RECEIVED:
                mdaStatusMap.put(FULLY_RECEIVED, mdaStatusMap.get(FULLY_RECEIVED) + 1);
                break;
            case NONE_RECEIVED:
                mdaStatusMap.put(NONE_RECEIVED, mdaStatusMap.get(NONE_RECEIVED) + 1);
                break;
            case NOT_ELIGIBLE:
                mdaStatusMap.put(NOT_ELIGIBLE, mdaStatusMap.get(NOT_ELIGIBLE) + 1);
                break;
        }
    }

    private static void populateBusinessStatus(HashMap<String, String> taskProperties, Map<String, Integer> mdaStatusMap, StateWrapper state) {
        // The assumption is that a register structure task always exists if the structure has
        // atleast one bednet distribution or blood screening task
        if (Utils.isResidentialStructure(taskProperties.get(TASK_CODE))) {

            boolean familyRegTaskMissingOrFamilyRegComplete = state.familyRegistered || !state.familyRegTaskExists;
            boolean multiTaskComplete = familyRegTaskMissingOrFamilyRegComplete && state.bednetDistributed && state.bloodScreeningDone;

            if (Utils.isFocusInvestigation()) {

                if (multiTaskComplete) {
                    taskProperties.put(TASK_BUSINESS_STATUS, COMPLETE);
                } else if (familyRegTaskMissingOrFamilyRegComplete &&
                        !state.bednetDistributed && (!state.bloodScreeningDone || (!state.bloodScreeningExists && !state.caseConfirmed))) {
                    taskProperties.put(TASK_BUSINESS_STATUS, FAMILY_REGISTERED);
                } else if (state.bednetDistributed && familyRegTaskMissingOrFamilyRegComplete) {
                    taskProperties.put(TASK_BUSINESS_STATUS, BEDNET_DISTRIBUTED);
                } else if (state.bloodScreeningDone) {
                    taskProperties.put(TASK_BUSINESS_STATUS, BLOOD_SCREENING_COMPLETE);
                } else if (state.ineligibleForFamReg) {
                    taskProperties.put(TASK_BUSINESS_STATUS, NOT_ELIGIBLE);
                } else {
                    taskProperties.put(TASK_BUSINESS_STATUS, NOT_VISITED);
                }

            } else if (Utils.isMDA()) {


                if (!Utils.isCountryBuild(Country.NIGERIA)) {
                    state.fullyReceived = (mdaStatusMap.get(FULLY_RECEIVED).equals(mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT)));
                    state.nonReceived = (mdaStatusMap.get(NONE_RECEIVED).equals(mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT)));
                    state.nonEligible = (mdaStatusMap.get(NOT_ELIGIBLE).equals(mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT)));
                    state.partiallyReceived = (!state.fullyReceived && (mdaStatusMap.get(FULLY_RECEIVED) > 0));
                } else {
                    setCompositeBusinessStatus(mdaStatusMap, state);
                }

                if (familyRegTaskMissingOrFamilyRegComplete) {
                    if (mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT) == 0) {
                        taskProperties.put(TASK_BUSINESS_STATUS, FAMILY_NO_TASK_REGISTERED);
                    } else if (state.fullyReceived) {
                        taskProperties.put(TASK_BUSINESS_STATUS, COMPLETE);
                    } else if (state.partiallyReceived) {
                        taskProperties.put(TASK_BUSINESS_STATUS, PARTIALLY_RECEIVED);
                    } else if (state.nonReceived) {
                        taskProperties.put(TASK_BUSINESS_STATUS, NONE_RECEIVED);
                    } else if (state.nonEligible) {
                        taskProperties.put(TASK_BUSINESS_STATUS, INELIGIBLE);
                    } else {
                        taskProperties.put(TASK_BUSINESS_STATUS, FAMILY_REGISTERED);
                    }
                } else if (state.ineligibleForFamReg) {
                    taskProperties.put(TASK_BUSINESS_STATUS, NOT_ELIGIBLE);
                } else {
                    taskProperties.put(TASK_BUSINESS_STATUS, NOT_VISITED);
                }

            }

        }
    }

    private static void handleFamilyRegDoneInOtherPlan(Map<String, StructureDetails> structureNames, HashMap<String, String> taskProperties, Location structure) {
        if (structure.getType().equals(Constants.StructureType.RESIDENTIAL) && structureNames.get(structure.getId()) != null && StringUtils.isNotBlank(structureNames.get(structure.getId()).getStructureName())) {
            taskProperties.put(STRUCTURE_NAME, structureNames.get(structure.getId()).getStructureName());
            taskProperties.put(FAMILY_MEMBER_NAMES, structureNames.get(structure.getId()).getFamilyMembersNames());
            taskProperties.put(TASK_BUSINESS_STATUS, FAMILY_REGISTERED);
            structure.getProperties().setCustomProperties(taskProperties);
        }
    }

    private static class StateWrapper {
        private boolean familyRegistered = false;
        private boolean bednetDistributed = false;
        private boolean bloodScreeningDone = false;
        private boolean familyRegTaskExists = false;
        private boolean caseConfirmed = false;
        private boolean mdaAdhered = false;
        private boolean fullyReceived;
        private boolean nonReceived;
        private boolean nonEligible;
        private boolean partiallyReceived;
        private boolean bloodScreeningExists = false;
        private boolean ineligibleForFamReg = false;
        private boolean eligibleNonCompleted;
        private boolean bednetDistributionExists = false;

    }

    private static void populateSMCDispenceStatus(Task task, Map<String, Integer> mdaStatusMap) {
        switch (task.getBusinessStatus()) {
            case SMC_COMPLETE:
                mdaStatusMap.put(SMC_COMPLETE, mdaStatusMap.get(SMC_COMPLETE) + 1);
                break;
            case NOT_DISPENSED:
                mdaStatusMap.put(NOT_DISPENSED, mdaStatusMap.get(NOT_DISPENSED) + 1);
                break;
            case INELIGIBLE:
                mdaStatusMap.put(INELIGIBLE, mdaStatusMap.get(INELIGIBLE) + 1);
                break;
            case NOT_VISITED:
                mdaStatusMap.put(NOT_VISITED, mdaStatusMap.get(NOT_VISITED) + 1);
                break;
        }
    }

    private static void setCompositeBusinessStatus(Map<String, Integer> mdaStatusMap, StateWrapper state) {
        boolean singleStatusCompleteMdaTasks = (mdaStatusMap.get(SMC_COMPLETE)
                + mdaStatusMap.get(MDA_ADHERENCE_COMPLETE_COUNT)
                + mdaStatusMap.get(MDA_DRUG_RECON_COMPLETE_COUNT))
                == mdaStatusMap.get(MDA_TASK_COUNT);
        boolean multiStatusCompleteMdaTasks = (mdaStatusMap.get(SMC_COMPLETE)
                + mdaStatusMap.get(INELIGIBLE)
                + mdaStatusMap.get(MDA_ADHERENCE_COMPLETE_COUNT)
                + mdaStatusMap.get(MDA_DRUG_RECON_COMPLETE_COUNT))
                == mdaStatusMap.get(MDA_TASK_COUNT) ;
        // in complete tasks
        boolean hasCompletedDispence = mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT)
                == (mdaStatusMap.get(SMC_COMPLETE) + mdaStatusMap.get(NOT_DISPENSED) + mdaStatusMap.get(INELIGIBLE));

        boolean hasCompletedAdherence = (mdaStatusMap.get(MDA_ADHERENCE) > 0) && mdaStatusMap.get(MDA_ADHERENCE_COMPLETE_COUNT) == mdaStatusMap.get(MDA_ADHERENCE);

        boolean hasCompletedDrugRecon =  (mdaStatusMap.get(MDA_DRUG_RECON) > 0) &&  (mdaStatusMap.get(MDA_DRUG_RECON_COMPLETE_COUNT) == mdaStatusMap.get(MDA_DRUG_RECON));

        boolean hasNonCompletedTasks = !(hasCompletedDispence && hasCompletedAdherence && hasCompletedDrugRecon);

        // no complete task
        boolean hasNoCompletedMDATask = (mdaStatusMap.get(MDA_TASK_COUNT) > 0)
                && (mdaStatusMap.get(MDA_ADHERENCE_COMPLETE_COUNT) == 0)
                && (mdaStatusMap.get(MDA_DRUG_RECON_COMPLETE_COUNT) == 0)
                && ((mdaStatusMap.get(SMC_COMPLETE) + mdaStatusMap.get(NOT_DISPENSED) + mdaStatusMap.get(INELIGIBLE)) ==0);

        // multi status households
        boolean hasSMCComplete = mdaStatusMap.get(SMC_COMPLETE) > 0;
        boolean hasNotDispensed = mdaStatusMap.get(NOT_DISPENSED) > 0;
        boolean hasInEligible = mdaStatusMap.get(INELIGIBLE) > 0;
        boolean hasNotDispensedAndInEligibleOnly = hasNotDispensed && hasInEligible && (mdaStatusMap.get(INELIGIBLE) + mdaStatusMap.get(NOT_DISPENSED) == mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT));
        boolean hasNotDispensedAndSMCCompleteOnly = hasNotDispensed && hasSMCComplete && (mdaStatusMap.get(SMC_COMPLETE) + mdaStatusMap.get(NOT_DISPENSED) == mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT));
        boolean hasNotDispensedAndSMCCompleteAndInEligible = hasNotDispensed && hasSMCComplete && hasInEligible && (mdaStatusMap.get(SMC_COMPLETE) + mdaStatusMap.get(NOT_DISPENSED) + mdaStatusMap.get(INELIGIBLE)  == mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT));

        if (hasNotDispensedAndInEligibleOnly
                || hasNotDispensedAndSMCCompleteOnly
                || hasNotDispensedAndSMCCompleteAndInEligible) {
            state.nonReceived = true;
        } else if (mdaStatusMap.get(INELIGIBLE) == mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT)) {
            state.nonEligible = true;
        } else if (singleStatusCompleteMdaTasks || multiStatusCompleteMdaTasks){
            state.fullyReceived = true;
        } else if (hasNonCompletedTasks
                && ((mdaStatusMap.get(NOT_DISPENSED) > 0) || (mdaStatusMap.get(INELIGIBLE) > 0) || (mdaStatusMap.get(SMC_COMPLETE) > 0))
                && ((mdaStatusMap.get(NOT_DISPENSED) != mdaStatusMap.get(MDA_DISPENSE_TASK_COUNT)) )) { // not the only dispense task
            state.partiallyReceived = true;
        } else if (hasNoCompletedMDATask) {
            state.eligibleNonCompleted = true;
        } else {
            state.nonReceived = true;
        }

    }
}
