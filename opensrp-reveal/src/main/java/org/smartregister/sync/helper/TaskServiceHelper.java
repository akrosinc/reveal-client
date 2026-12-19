package org.smartregister.sync.helper;

import static org.smartregister.AllConstants.COUNT;
import static org.smartregister.AllConstants.PerformanceMonitoring.ACTION;
import static org.smartregister.AllConstants.PerformanceMonitoring.FETCH;
import static org.smartregister.AllConstants.PerformanceMonitoring.PUSH;
import static org.smartregister.AllConstants.PerformanceMonitoring.TASK_SYNC;
import static org.smartregister.AllConstants.PerformanceMonitoring.TEAM;
import static org.smartregister.family.util.DBConstants.KEY.BASE_ENTITY_ID;
import static org.smartregister.family.util.DBConstants.KEY.DOB;
import static org.smartregister.family.util.DBConstants.KEY.FIRST_NAME;
import static org.smartregister.family.util.DBConstants.KEY.GENDER;
import static org.smartregister.family.util.DBConstants.KEY.LAST_NAME;
import static org.smartregister.reveal.api.RevealService.ADD_TASK_URL;
import static org.smartregister.reveal.api.RevealService.SYNC_ASSIGNED_TASK_URL;
import static org.smartregister.reveal.api.RevealService.UPDATE_TASK_URL;
import static org.smartregister.util.PerformanceMonitoringUtils.addAttribute;
import static org.smartregister.util.PerformanceMonitoringUtils.clearTraceAttributes;
import static org.smartregister.util.PerformanceMonitoringUtils.initTrace;
import static org.smartregister.util.PerformanceMonitoringUtils.startTrace;
import static org.smartregister.util.PerformanceMonitoringUtils.stopTrace;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import com.google.firebase.perf.metrics.Trace;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.text.MessageFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.AllConstants;
import org.smartregister.CoreLibrary;
import org.smartregister.commonregistry.CommonPersonObject;
import org.smartregister.commonregistry.CommonRepository;
import org.smartregister.domain.Geometry;
import org.smartregister.domain.HdssIndividual;
import org.smartregister.domain.Location;
import org.smartregister.domain.Response;
import org.smartregister.domain.SyncEntity;
import org.smartregister.domain.SyncProgress;
import org.smartregister.domain.Task;
import org.smartregister.domain.TaskUpdate;
import org.smartregister.exception.NoHttpResponseException;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.BaseRepository;
import org.smartregister.repository.HdssRepository;
import org.smartregister.repository.StructureRepository;
import org.smartregister.repository.TaskRepository;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.model.LocationProperty;
import org.smartregister.reveal.model.LocationRequest;
import org.smartregister.reveal.model.PersonName;
import org.smartregister.reveal.model.PersonRequest;
import org.smartregister.reveal.repository.ActivityProgressRepository;
import org.smartregister.reveal.util.FamilyConstants.TABLE_NAME;
import org.smartregister.reveal.util.FirebaseLogger;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.service.HTTPAgent;
import org.smartregister.util.DateTimeTypeConverter;
import org.smartregister.util.LocalDateTypeConverter;
import org.smartregister.util.Utils;
import timber.log.Timber;

public class TaskServiceHelper extends BaseHelper {

    private final AllSharedPreferences allSharedPreferences;

    protected final Context context;

    private TaskRepository taskRepository;

    public static final String TASK_LAST_SYNC_DATE = "TASK_LAST_SYNC_DATE";

    private static final String TASKS_NOT_PROCESSED = "Tasks with identifiers not processed: ";

    public static final Gson taskGson = new GsonBuilder()
            .registerTypeAdapter(DateTime.class, new DateTimeTypeConverter("yyyy-MM-dd'T'HHmm")).registerTypeAdapter(LocalDate.class,new LocalDateTypeConverter()).create();

    protected static TaskServiceHelper instance;

    private boolean syncByGroupIdentifier = true;

    private Trace taskSyncTrace;

    private String team;

    private long totalRecords;

    private SyncProgress syncProgress;

    private TaskServiceProcessor taskServiceProcessor;

    private CommonRepository commonRepository;

    final private StructureRepository structureRepository;

    final private HdssRepository hdssRepository;

    /**
     * If set to false tasks will sync by owner otherwise defaults to sync by group identifier
     *
     * @param syncByGroupIdentifier flag for determining if tasks should be synced by group identifier
     *                              or owner (username)
     */
    public void setSyncByGroupIdentifier(boolean syncByGroupIdentifier) {
        this.syncByGroupIdentifier = syncByGroupIdentifier;
    }

    public boolean isSyncByGroupIdentifier() {
        return syncByGroupIdentifier;
    }

    public static TaskServiceHelper getInstance() {
        if (instance == null) {
            instance = new TaskServiceHelper(CoreLibrary.getInstance().context().getTaskRepository());
        }
        return instance;
    }

    @VisibleForTesting
    public TaskServiceHelper(TaskRepository taskRepository) {
        this.context = CoreLibrary.getInstance().context().applicationContext();
        this.taskRepository = taskRepository;
        this.allSharedPreferences = CoreLibrary.getInstance().context().allSharedPreferences();
        this.taskSyncTrace = initTrace(TASK_SYNC);
        String providerId = allSharedPreferences.fetchRegisteredANM();
        team = allSharedPreferences.fetchDefaultTeam(providerId);
        this.taskServiceProcessor = TaskServiceProcessor.getInstance();
        this.structureRepository = RevealApplication.getInstance().getStructureRepository();
        this.hdssRepository = RevealApplication.getInstance().getHdssRepository();
    }

    /** Logcat tag for the task pull and push (filter on it to follow a task sync). */
    public static final String SYNC_TAG = "TaskSync";

    public List<Task> syncTasks() {
        Timber.tag(SYNC_TAG).i("syncTasks start (pull, duplicates, push created, push status)");
        List<Task> fetchedTasks;
        try {
            fetchedTasks = fetchTasksFromServer();
            Timber.tag(SYNC_TAG).i("pull done: %d task(s) fetched", fetchedTasks == null ? -1 : fetchedTasks.size());
            taskServiceProcessor.processDuplicateTasks();
            Timber.tag(SYNC_TAG).i("duplicate processing done");
        } catch (RuntimeException e) {
            // The push below would never run; say so.
            Timber.tag(SYNC_TAG).e(e, "syncTasks stopped before the push of created tasks");
            throw e;
        }
        syncCreatedTaskToServer();
        syncTaskStatusToServer();
        Timber.tag(SYNC_TAG).i("syncTasks end");
        return fetchedTasks;
    }

    protected List<String> getLocationIds() {
        // Areas only (as before structures moved into the location table).
        return CoreLibrary.getInstance().context().getLocationRepository()
                .getAllLocationIdsExceptLevel(org.smartregister.reveal.util.Utils.STRUCTURE);
    }

    protected Set<String> getPlanDefinitionIds() {
        return CoreLibrary.getInstance().context().getPlanDefinitionRepository()
                .findAllPlanDefinitionIds();
    }

    public List<Task> fetchTasksFromServer() {
        Set<String> planDefinitions = getPlanDefinitionIds();
        List<String> groups = getLocationIds();

        syncProgress = new SyncProgress();
        syncProgress.setSyncEntity(SyncEntity.TASKS);
        syncProgress.setTotalRecords(totalRecords);

        // Thousands of pulled tasks would each trigger an ActivityProgress recompute; suppress that
        // during the pull and recompute everything once afterwards.
        List<Task> tasks;
        ActivityProgressRepository.setBulkLoading(true);
        try {
            tasks = batchFetchTasksFromServer(planDefinitions, groups, new ArrayList<>(), true);
        } finally {
            ActivityProgressRepository.setBulkLoading(false);
            try {
                RevealApplication.getInstance().getActivityProgressRepository().recomputeAll();
            } catch (Exception e) {
                Timber.tag("Reveal Exception").w(e, "Unable to recompute activity progress after task pull");
            }
        }

        syncProgress.setPercentageSynced(Utils.calculatePercentage(totalRecords, tasks.size()));
        sendSyncProgressBroadcast(syncProgress, context);

        return tasks;
    }

    private List<Task> batchFetchTasksFromServer(Set<String> planDefinitions, List<String> groups,
            List<Task> batchFetchedTasks, boolean returnCount) {
        long serverVersion = 0;
        try {
            serverVersion = Long.parseLong(allSharedPreferences.getPreference(TASK_LAST_SYNC_DATE));
        } catch (NumberFormatException e) {
            Timber.tag("Reveal Exception").w(e, "EXCEPTION %s", e.toString());
        }
        if (serverVersion > 0) {
            serverVersion += 1;
        }
        try {
            long maxServerVersion = 0L;
            String tasksResponse = fetchTasks(planDefinitions, groups, serverVersion, returnCount);
            startTaskTrace(FETCH, 0);
            List<Task> tasks = taskGson.fromJson(tasksResponse, new TypeToken<List<Task>>() {
            }.getType());

            addAttribute(taskSyncTrace, COUNT, String.valueOf(tasks.size()));
            stopTrace(taskSyncTrace);
            if (tasks != null && tasks.size() > 0) {
                for (Task task : tasks) {
                    try {
                        task.setSyncStatus(BaseRepository.TYPE_Synced);
                        task.setLastModified(new DateTime());
                        taskRepository.add(task);
                    } catch (Exception e) {
                        Timber.tag("Reveal Exception").w(e, "Error saving task %s", task.getIdentifier());
                    }
                }
            }
            if (!Utils.isEmptyCollection(tasks)) {
                allSharedPreferences.savePreference(TASK_LAST_SYNC_DATE,
                        String.valueOf(getTaskMaxServerVersion(tasks, maxServerVersion)));
                // retry fetch since there were items synced from the server
                syncProgress.setPercentageSynced(Utils.calculatePercentage(totalRecords, tasks.size()));
                sendSyncProgressBroadcast(syncProgress, context);
                return batchFetchTasksFromServer(planDefinitions, groups, tasks, false);
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Error fetching tasks from server");
        }
        return batchFetchedTasks;
    }

    private String fetchTasks(Set<String> plan, List<String> group, Long serverVersion, boolean returnCount)
            throws Exception {
        HTTPAgent httpAgent = getHttpAgent();
        String baseUrl = CoreLibrary.getInstance().context().configuration().dristhiBaseURL();
        String endString = "/";

        if (baseUrl.endsWith(endString)) {
            baseUrl = baseUrl.substring(0, baseUrl.lastIndexOf(endString));
        }

        // Scope (locations) is resolved server side from the user's plan assignments,
        // so only the plans and server version are sent.
        JSONObject request = new JSONObject();
        request.put("plan", new JSONArray(plan));
        request.put("serverVersion", serverVersion);
        request.put(AllConstants.RETURN_COUNT, returnCount);

        if (httpAgent == null) {
            throw new IllegalArgumentException(SYNC_ASSIGNED_TASK_URL + " http agent is null");
        }

        Response resp = httpAgent.post(MessageFormat.format("{0}{1}", baseUrl, SYNC_ASSIGNED_TASK_URL),
                request.toString());

        if (resp.isFailure()) {
            FirebaseLogger.logApiFailures(request.toString(),resp);
            throw new NoHttpResponseException(SYNC_ASSIGNED_TASK_URL + " not returned data");
        }

        if (returnCount) {
            totalRecords = resp.getTotalRecords();
        }

        return resp.payload().toString();
    }

    protected String getOwner() {
        return allSharedPreferences.fetchRegisteredANM();
    }

    @NonNull
    private JSONObject getSyncTaskRequest(Set<String> plan, List<String> group, Long serverVersion)
            throws JSONException {
        JSONObject request = new JSONObject();
        request.put("plan", new JSONArray(plan));
        request.put("group", new JSONArray(group));
        request.put("serverVersion", serverVersion);
        return request;
    }

    @NonNull
    private JSONObject getSyncTaskRequest(Set<String> plan, String owner, Long serverVersion) throws JSONException {
        JSONObject request = new JSONObject();
        request.put("plan", new JSONArray(plan));
        request.put("owner", owner);
        request.put("serverVersion", serverVersion);
        return request;
    }

    private long getTaskMaxServerVersion(List<Task> tasks, long maxServerVersion) {
        for (Task task : tasks) {
            long serverVersion = task.getServerVersion();
            if (serverVersion > maxServerVersion) {
                maxServerVersion = serverVersion;
            }
        }

        return maxServerVersion;
    }

    public void syncTaskStatusToServer() {
        HTTPAgent httpAgent = getHttpAgent();
        List<TaskUpdate> updates = taskRepository.getUnSyncedTaskStatus();
        if (!updates.isEmpty()) {
            String jsonPayload = new Gson().toJson(updates);

            String baseUrl = CoreLibrary.getInstance().context().configuration().dristhiBaseURL();
            Response<String> response = httpAgent.postWithJsonResponse(
                    MessageFormat.format("{0}/{1}",
                            baseUrl,
                            UPDATE_TASK_URL),
                    jsonPayload);

            if (response.isFailure()) {
                Timber.tag("Reveal Exception").w("Update Status failed: %s", response.payload());
                FirebaseLogger.logApiFailures(jsonPayload,response);
                return;
            }

            if (response.payload() != null) {
                try {
                    JSONObject idObject = new JSONObject(response.payload());
                    JSONArray updatedIds = idObject.optJSONArray("task_ids");
                    if (updatedIds != null) {
                        for (int i = 0; i < updatedIds.length(); i++) {
                            taskRepository.markTaskAsSynced(updatedIds.get(i).toString());
                        }
                    }
                } catch (JSONException e) {
                    Timber.tag("Reveal Exception").w(e, "Error processing the tasks payload: %s", response.payload());
                }
            }
        }
    }

    public void syncCreatedTaskToServer() {
        HTTPAgent httpAgent = getHttpAgent();
        List<Task> tasks = taskRepository.getAllUnsynchedCreatedTasks();
        Timber.tag(SYNC_TAG).i("push created tasks: %d task(s) with sync status Created", tasks.size());
        for (Task task : tasks) {
            Timber.tag(SYNC_TAG).d("  to push: id=%s code=%s status=%s forEntity=%s structureId=%s plan=%s focus=%s",
                    task.getIdentifier(), task.getCode(), task.getStatus(), task.getForEntity(),
                    task.getStructureId(), task.getPlanIdentifier(), task.getFocus());
        }
        if (PreferencesUtil.getInstance().isGdrsPlan().equals("TRUE")){
            appendCreatedHdssPersonDataToRequest(tasks);
        } else {
            appendCreatedPersonDataToRequest(tasks);
        }
        appendCreatedLocationDataToRequest(tasks);
        if (!tasks.isEmpty()) {
            startTaskTrace(PUSH, tasks.size());
            String jsonPayload = taskGson.toJson(tasks);
            String baseUrl = CoreLibrary.getInstance().context().configuration().dristhiBaseURL();
            Timber.tag(SYNC_TAG).i("POST %s/%s, %d task(s), payload %d chars", baseUrl, ADD_TASK_URL,
                    tasks.size(), jsonPayload.length());
            Response<String> response = httpAgent.postWithJsonResponse(
                    MessageFormat.format("{0}/{1}",
                            baseUrl,
                            ADD_TASK_URL),
                    jsonPayload);
            stopTrace(taskSyncTrace);
            Timber.tag(SYNC_TAG).i("response: failure=%s status=%s payload=%s", response.isFailure(),
                    response.status(), response.payload());
            if (response.isFailure()) {
                Timber.tag("Reveal Exception").w("Failed to create new tasks on server.: %s", response.payload());
                Timber.tag(SYNC_TAG).w("push failed, the %d task(s) stay Created and are retried at the next sync", tasks.size());
                FirebaseLogger.logApiFailures(jsonPayload,response);
                return;
            }
            Set<String> unprocessedIds = new HashSet<>();
            if (StringUtils.isNotBlank(response.payload())) {
                if (response.payload().startsWith(TASKS_NOT_PROCESSED)) {
                    unprocessedIds.addAll(Arrays
                            .asList(response.payload().substring(TASKS_NOT_PROCESSED.length()).split(",")));
                }
                for (Task task : tasks) {
                    if (!unprocessedIds.contains(task.getIdentifier())) {
                        taskRepository.markTaskAsSynced(task.getIdentifier());
                        Timber.tag(SYNC_TAG).i("  accepted by the server, marked synced: %s", task.getIdentifier());
                    } else {
                        Timber.tag(SYNC_TAG).w("  rejected by the server (not processed), stays Created: %s (see the server log for the reason)",
                                task.getIdentifier());
                    }
                }
            } else {
                // Nothing is marked synced when the body is empty; the tasks are pushed again next time.
                Timber.tag(SYNC_TAG).w("response body is empty: no task was marked synced");
            }

        } else {
            Timber.tag(SYNC_TAG).i("nothing to push");
        }
    }

    private void appendCreatedLocationDataToRequest(final List<Task> tasks) {
        List<String> structureIds = tasks.stream().filter(task -> task.getForEntity().equals(task.getStructureId())).map(Task::getStructureId).collect(Collectors.toList());
        List<Location> structures = structureRepository.getLocationsByIds(structureIds);
        Timber.tag(SYNC_TAG).d("location data: %d task(s) on their own location, %d row(s) found in the structure table",
                structureIds.size(), structures.size());
        structures.stream().forEach(structure -> {
            List<Task> structureTasks = tasks.stream().filter(task -> task.getForEntity().equals(structure.getId())).collect(
                    Collectors.toList());
            Geometry geometry = structure.getGeometry();
            String status = (structure.getProperties() != null && structure.getProperties().getStatus() != null) ? structure.getProperties().getStatus().name() : "PENDING_REVIEW";
            LocationProperty locationProperty = new LocationProperty(structure.getId(),status,UUID.fromString(structure.getId()),"structure");
            structureTasks.forEach(task -> task.setLocationRequest(new LocationRequest("Feature",geometry,locationProperty)));
        });

    }

    private void appendCreatedPersonDataToRequest(final List<Task> tasks) {
        String[] personIdentifiers = tasks.stream().map(task -> task.getForEntity())
                .toArray(String[]::new);
        commonRepository = RevealApplication.getInstance().getContext()
                .commonrepository(TABLE_NAME.FAMILY_MEMBER);
        List<CommonPersonObject> commonPersonObjects = commonRepository
                .findByBaseEntityIds(personIdentifiers);

        commonPersonObjects.stream().forEach(commonPersonObject -> {
            String baseEntityId = commonPersonObject.getColumnmaps().get(BASE_ENTITY_ID);
            List<Task> personTasks = tasks.stream()
                    .filter(task -> task.getForEntity().equals(baseEntityId)).collect(Collectors.toList());
            String firstName = commonPersonObject.getColumnmaps().get(FIRST_NAME);
            String lastName = commonPersonObject.getColumnmaps().get(LAST_NAME);
            String gender = commonPersonObject.getColumnmaps().get(GENDER).toUpperCase();
            PersonName personName = PersonName.builder()
                    .use("OFFICIAL").text(firstName).family(lastName).given("").prefix("").suffix("")
                    .build();
            PersonRequest personRequest = PersonRequest.builder().identifier(UUID.fromString(baseEntityId))
                    .name(personName).gender(gender).build();
            String dob = commonPersonObject.getColumnmaps().get(DOB);
            LocalDateTime dateOfBirthAndTime;
            if(!StringUtils.isBlank(dob)){
                try {
                    dateOfBirthAndTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(DateTime.parse(dob).getMillis()), ZoneId
                            .systemDefault());
                    personRequest.setBirthDate(dateOfBirthAndTime.toLocalDate());
                } catch (Exception e){
                    Timber.tag("Reveal Exception").w(e);
                }
            }

            personTasks.forEach(task -> task.setPersonRequest(personRequest));
        });
    }

  private void appendCreatedHdssPersonDataToRequest(final List<Task> tasks) {
    tasks.forEach(
        task -> {
          try {
            HdssIndividual individualsByHdssId =
                hdssRepository.getIndividualsByHdssId(task.getForEntity());
            if (individualsByHdssId != null) {
              PersonName personName =
                  PersonName.builder()
                      .use("OFFICIAL")
                      .text(individualsByHdssId.getIndividualId())
                      .family(individualsByHdssId.getIndividualId())
                      .given(individualsByHdssId.getIndividualId())
                      .prefix(individualsByHdssId.getIndividualId())
                      .suffix(individualsByHdssId.getIndividualId())
                      .build();

              LocalDate dob = null;
              try {
                dob =
                    LocalDate.parse(
                        individualsByHdssId.getDob(), DateTimeFormatter.ofPattern("yyyy-MM-dd"));
              } catch (DateTimeParseException ep) {
                try {
                  dob =
                      LocalDate.parse(
                          individualsByHdssId.getDob(), DateTimeFormatter.ofPattern("dd-MM-yyyy"));
                } catch (DateTimeParseException ep2) {
                  Timber.tag("Reveal Exception")
                      .e(
                          "Cannot parse created persons dob %s",
                          individualsByHdssId.getIndividualId());
                }
              }

              PersonRequest personRequest =
                  PersonRequest.builder()
                      .identifier(UUID.fromString(individualsByHdssId.getIdentifier()))
                      .name(personName)
                      .gender(individualsByHdssId.getGender().toUpperCase())
                      .birthDate(dob)
                      .build();
              task.setPersonRequest(personRequest);
            }
          } catch (IllegalArgumentException w) {
            Timber.tag("Reveal Exception").e(w, "Error");
          }
        });
  }

    private HTTPAgent getHttpAgent() {
        return CoreLibrary.getInstance().context().getHttpAgent();
    }

    private void startTaskTrace(String action, int count) {
        clearTraceAttributes(taskSyncTrace);
        addAttribute(taskSyncTrace, TEAM, team);
        addAttribute(taskSyncTrace, ACTION, action);
        addAttribute(taskSyncTrace, COUNT, String.valueOf(count));
        startTrace(taskSyncTrace);
    }
}

