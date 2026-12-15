package org.smartregister.sync.helper;

import static org.smartregister.AllConstants.COUNT;
import static org.smartregister.AllConstants.JURISDICTION_IDS;
import static org.smartregister.AllConstants.OPERATIONAL_AREAS;
import static org.smartregister.AllConstants.PerformanceMonitoring.ACTION;
import static org.smartregister.AllConstants.PerformanceMonitoring.FETCH;
import static org.smartregister.AllConstants.PerformanceMonitoring.LOCATION_SYNC;
import static org.smartregister.AllConstants.PerformanceMonitoring.PUSH;
import static org.smartregister.AllConstants.PerformanceMonitoring.STRUCTURE;
import static org.smartregister.AllConstants.RETURN_COUNT;
import static org.smartregister.AllConstants.TYPE;
import static org.smartregister.reveal.api.RevealService.CREATE_STRUCTURE_URL;
import static org.smartregister.reveal.api.RevealService.LOCATION_STRUCTURE_URL;
import static org.smartregister.util.PerformanceMonitoringUtils.addAttribute;
import static org.smartregister.util.PerformanceMonitoringUtils.clearTraceAttributes;
import static org.smartregister.util.PerformanceMonitoringUtils.initTrace;
import static org.smartregister.util.PerformanceMonitoringUtils.startTrace;
import static org.smartregister.util.PerformanceMonitoringUtils.stopTrace;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;
import com.google.firebase.perf.metrics.Trace;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.sqlcipher.Cursor;
import net.sqlcipher.database.SQLiteDatabase;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.AllConstants;
import org.smartregister.CoreLibrary;
import org.smartregister.SyncConfiguration;
import org.smartregister.domain.Location;
import org.smartregister.domain.LocationProperty;
import org.smartregister.domain.Response;
import org.smartregister.domain.SyncEntity;
import org.smartregister.domain.SyncProgress;
import org.smartregister.exception.NoHttpResponseException;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.BaseRepository;
import org.smartregister.repository.LocationRepository;
import org.smartregister.repository.StructureRepository;
import org.smartregister.reveal.util.FirebaseLogger;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.service.HTTPAgent;
import org.smartregister.util.PropertiesConverter;
import org.smartregister.util.Utils;
import timber.log.Timber;

public class LocationServiceHelper extends BaseHelper {
    public static final String STRUCTURES_LAST_SYNC_DATE = "STRUCTURES_LAST_SYNC_DATE";
    public static final String LOCATION_LAST_SYNC_DATE = "LOCATION_LAST_SYNC_DATE";
    private static final String LOCATIONS_NOT_PROCESSED = "Locations with Ids not processed: ";
    private static final String LOCATION_IDS = "location_ids";
    private static final String IS_JURISDICTION = "is_jurisdiction";
    private static final String LOCATION_NAMES = "location_names";
    private static final String PARENT_ID = "parent_id";
    private static final String PLAN_IDENTIFIER = "planIdentifier";

    public static Gson locationGson = new GsonBuilder().setDateFormat("yyyy-MM-dd'T'HHmm")
            .registerTypeAdapter(LocationProperty.class, new PropertiesConverter()).create();
    protected static LocationServiceHelper instance;
    protected final Context context;
    private AllSharedPreferences allSharedPreferences;
    private LocationRepository locationRepository;
    private StructureRepository structureRepository;
    private Trace locationSyncTrace;
    private String team;
    private long totalRecords;
    private SyncProgress syncProgress;

    public LocationServiceHelper(LocationRepository locationRepository, StructureRepository structureRepository) {
        this.context = CoreLibrary.getInstance().context().applicationContext();
        this.allSharedPreferences = CoreLibrary.getInstance().context().allSharedPreferences();
        this.locationRepository = locationRepository;
        this.structureRepository = structureRepository;
        this.locationSyncTrace = initTrace(LOCATION_SYNC);
        String providerId = allSharedPreferences.fetchRegisteredANM();
        team = allSharedPreferences.fetchDefaultTeam(providerId);
    }

    LocationServiceHelper(
            Context context,
            AllSharedPreferences allSharedPreferences,
            LocationRepository locationRepository,
            StructureRepository structureRepository,
            Trace locationSyncTrace) {
        this.context = context;
        this.allSharedPreferences = allSharedPreferences;
        this.locationRepository = locationRepository;
        this.structureRepository = structureRepository;
        this.locationSyncTrace = locationSyncTrace;
        this.team = "";
    }

    public static LocationServiceHelper getInstance() {
        if (instance == null) {
            instance = new LocationServiceHelper(CoreLibrary.getInstance().context().getLocationRepository(), CoreLibrary.getInstance().context().getStructureRepository());
        }
        return instance;
    }

    protected List<Location> syncLocationsStructures(boolean isJurisdiction) {
        syncProgress = new SyncProgress();
        if (isJurisdiction) {
            syncProgress.setSyncEntity(SyncEntity.LOCATIONS);
        } else {
            syncProgress.setSyncEntity(SyncEntity.STRUCTURES);
        }
        syncProgress.setTotalRecords(totalRecords);

        List<Location> locationStructures = batchSyncLocationsStructures(isJurisdiction, new ArrayList<>(), true);
        syncProgress.setPercentageSynced(Utils.calculatePercentage(totalRecords, locationStructures.size()));
        sendSyncProgressBroadcast(syncProgress, context);
        return locationStructures;
    }

    private List<Location> batchSyncLocationsStructures(boolean isJurisdiction, List<Location> batchLocationStructures, boolean returnCount) {
        long serverVersion = 0;
        String currentServerVersion = allSharedPreferences.getPreference(isJurisdiction ? LOCATION_LAST_SYNC_DATE : STRUCTURES_LAST_SYNC_DATE);
        try {
            serverVersion = (StringUtils.isEmpty(currentServerVersion) ? 0 : Long.parseLong(currentServerVersion));
        } catch (NumberFormatException e) {
            Timber.tag("Reveal Exception").w(e, "EXCEPTION %s", e.toString());
        }
        if (serverVersion > 0) serverVersion += 1;
        Log.d("SYNC_TRACE_RVL", "[SERVER_SYNC_LOCATION] " + (isJurisdiction ? "Jurisdiction" : "Structure") + " request: serverVersion=" + serverVersion);
        try {
            List<String> parentIds = locationRepository.getAllLocationIds();

            if (isJurisdiction) {
                startLocationTrace(FETCH, AllConstants.PerformanceMonitoring.LOCATION, 0);
            } else {
                startLocationTrace(FETCH, STRUCTURE, 0);
            }
            startTrace(locationSyncTrace);
            String featureResponse = fetchLocationsOrStructures(isJurisdiction, serverVersion, TextUtils.join(",", parentIds), returnCount);
            List<Location> locations = locationGson.fromJson(featureResponse, new TypeToken<List<Location>>() {
            }.getType());

            addAttribute(locationSyncTrace, COUNT, String.valueOf(locations.size()));
            stopTrace(locationSyncTrace);

            for (Location location : locations) {
                try {
                    location.setSyncStatus(BaseRepository.TYPE_Synced);
                    if (isJurisdiction)
                        locationRepository.addOrUpdate(location);
                    else {
                        structureRepository.addOrUpdate(location);
                    }
                    location.setGeometry(null);
                } catch (Exception e) {
                    Timber.tag("Reveal Exception").w(e, "EXCEPTION %s", e.toString());
                }
            }
            if (!Utils.isEmptyCollection(locations)) {
                String maxServerVersion = getMaxServerVersion(locations);
                String updateKey = isJurisdiction ? LOCATION_LAST_SYNC_DATE : STRUCTURES_LAST_SYNC_DATE;
                allSharedPreferences.savePreference(updateKey, maxServerVersion);
                Log.d("SYNC_TRACE_RVL", "[SERVER_SYNC_LOCATION] " + (isJurisdiction ? "Jurisdiction" : "Structure") + " response: count=" + locations.size() + ", saved maxServerVersion=" + maxServerVersion);
                // retry fetch since there were items synced from the server
                locations.addAll(batchLocationStructures);
                syncProgress.setPercentageSynced(Utils.calculatePercentage(totalRecords, locations.size()));
                sendSyncProgressBroadcast(syncProgress, context);
                return batchSyncLocationsStructures(isJurisdiction, locations, false);

            } else {
                Log.d("SYNC_TRACE_RVL", "[SERVER_SYNC_LOCATION] " + (isJurisdiction ? "Jurisdiction" : "Structure") + " response: 0 new records from server.");
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "EXCEPTION %s", e.toString());
        }
        return batchLocationStructures;
    }


    private String fetchLocationsOrStructures(boolean isJurisdiction, Long serverVersion, String locationFilterValue, boolean returnCount) throws Exception {

        HTTPAgent httpAgent = getHttpAgent();
        if (httpAgent == null) {
            throw new IllegalArgumentException(LOCATION_STRUCTURE_URL + " http agent is null");
        }

        String baseUrl = getFormattedBaseUrl();

        Response<String> resp;

        JSONObject request = new JSONObject();
        request.put(IS_JURISDICTION, isJurisdiction);
        request.put(RETURN_COUNT, returnCount);
        if (isJurisdiction) {
            String preferenceLocationNames = allSharedPreferences.getPreference(OPERATIONAL_AREAS);
            request.put(LOCATION_NAMES, new JSONArray(Arrays.asList(preferenceLocationNames.split(","))));

            String preferenceLocationIds = allSharedPreferences.getPreference(JURISDICTION_IDS);
            if (StringUtils.isNotBlank(preferenceLocationIds)) {
                request.put(LOCATION_IDS, new JSONArray(Arrays.asList(preferenceLocationIds.split(","))));
            }
        } else {
            request.put(PARENT_ID, new JSONArray(Arrays.asList(locationFilterValue.split(","))));
        }
        request.put(AllConstants.SERVER_VERSION, serverVersion);

        resp = httpAgent.post(MessageFormat.format("{0}{1}", baseUrl, LOCATION_STRUCTURE_URL),
                request.toString());

        if (resp.isFailure()) {
            FirebaseLogger.logApiFailures(request.toString(),resp);
            throw new NoHttpResponseException(LOCATION_STRUCTURE_URL + " not returned data");
        }

        if (returnCount) {
            totalRecords = resp.getTotalRecords();
        }

        return resp.payload();
    }

    private String getMaxServerVersion(List<Location> locations) {
        long maxServerVersion = 0;
        for (Location location : locations) {
            long serverVersion = location.getServerVersion();
            if (serverVersion > maxServerVersion) {
                maxServerVersion = serverVersion;
            }
        }
        return String.valueOf(maxServerVersion);
    }

    public List<Location> fetchLocationsStructures() {
        syncLocationsStructures(true);
        List<Location> locations = syncLocationsStructures(false);
        syncCreatedStructureToServer();
        syncUpdatedLocationsToServer();
        return locations;
    }

    public SyncConfiguration getSyncConfiguration() {
        return CoreLibrary.getInstance().getSyncConfiguration();
    }

    public void syncCreatedStructureToServer() {
        List<Location> locations = structureRepository.getAllUnsynchedCreatedStructures();
        if (!locations.isEmpty()) {
            String fallbackPlanId = getCurrentPlanId();
            Map<String, List<Location>> locationsByPlan = new LinkedHashMap<>();
            for (Location location : locations) {
                String planId = resolvePlanIdentifierForStructure(location, fallbackPlanId);
                String key = planId != null ? planId.trim() : "";
                List<Location> group = locationsByPlan.get(key);
                if (group == null) {
                    group = new ArrayList<>();
                    locationsByPlan.put(key, group);
                }
                group.add(location);
            }

            String baseUrl = getFormattedBaseUrl();
            for (Map.Entry<String, List<Location>> entry : locationsByPlan.entrySet()) {
                String planId = entry.getKey();
                List<Location> batchLocations = entry.getValue();
                String jsonPayload = locationGson.toJson(batchLocations);
                startLocationTrace(PUSH, STRUCTURE, batchLocations.size());

                String url = buildCreateStructureUrl(baseUrl, planId, false);
                Response<String> response = getHttpAgent().postWithJsonResponse(url, jsonPayload);
                if (response.isFailure()) {
                    Timber.tag("Reveal Exception").w("Failed to create new locations on server (planIdentifier=%s): %s", planId, response.payload());
                    continue;
                }
                if (locationSyncTrace != null) {
                    stopTrace(locationSyncTrace);
                }
                Set<String> unprocessedIds = new HashSet<>();
                if (StringUtils.isNotBlank(response.payload())
                        && response.payload().startsWith(LOCATIONS_NOT_PROCESSED)) {
                    for (String rawId : response.payload().substring(LOCATIONS_NOT_PROCESSED.length()).split(",")) {
                        if (StringUtils.isNotBlank(rawId)) {
                            unprocessedIds.add(rawId.trim());
                        }
                    }
                }
                for (Location location : batchLocations) {
                    if (!unprocessedIds.contains(location.getId())) {
                        structureRepository.markStructuresAsSynced(location.getId());
                    }
                }
            }
        }
    }

    protected String getCurrentPlanId() {
        try {
            String planId = PreferencesUtil.getInstance().getCurrentPlanId();
            return planId != null ? planId.trim() : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    protected String resolvePlanIdentifierForStructure(Location location, String fallbackPlanId) {
        if (location == null) {
            return fallbackPlanId;
        }
        SQLiteDatabase db = null;
        try {
            db = structureRepository.getReadableDatabase();
        } catch (Exception ignored) {
        }
        String structureId = location.getId();
        if (db != null && StringUtils.isNotBlank(structureId)) {
            // 1. Check the Register_Structure event recorded when the structure was created
            Cursor eventCursor = null;
            try {
                eventCursor = db.rawQuery(
                        "SELECT json FROM event WHERE baseEntityId = ? AND eventType = 'Register_Structure' LIMIT 1",
                        new String[]{structureId});
                if (eventCursor != null && eventCursor.moveToFirst() && !eventCursor.isNull(0)) {
                    JSONObject eventJson = new JSONObject(eventCursor.getString(0));
                    JSONObject details = eventJson.optJSONObject("details");
                    if (details != null) {
                        String eventPlanId = details.optString(PLAN_IDENTIFIER, "").trim();
                        if (StringUtils.isNotBlank(eventPlanId)) {
                            return eventPlanId;
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (eventCursor != null) {
                    eventCursor.close();
                }
            }

            // 2. Check any task generated for this structure
            Cursor taskCursor = null;
            try {
                taskCursor = db.rawQuery(
                        "SELECT plan_id FROM task WHERE (for = ? OR structure_id = ?) AND plan_id IS NOT NULL AND TRIM(plan_id) != '' LIMIT 1",
                        new String[]{structureId, structureId});
                if (taskCursor != null && taskCursor.moveToFirst() && !taskCursor.isNull(0)) {
                    String taskPlanId = taskCursor.getString(0).trim();
                    if (StringUtils.isNotBlank(taskPlanId)) {
                        return taskPlanId;
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (taskCursor != null) {
                    taskCursor.close();
                }
            }
        }

        // 3. If fallbackPlanId is present, verify/prefer it; if empty or mismatched, check plan_definition_search by parentId
        String parentId = location.getProperties() != null ? location.getProperties().getParentId() : null;
        if (db != null && StringUtils.isNotBlank(parentId)) {
            if (StringUtils.isNotBlank(fallbackPlanId)) {
                Cursor matchCursor = null;
                try {
                    matchCursor = db.rawQuery(
                            "SELECT plan_id FROM plan_definition_search WHERE plan_id = ? AND jurisdiction_id = ? LIMIT 1",
                            new String[]{fallbackPlanId, parentId});
                    if (matchCursor != null && matchCursor.moveToFirst()) {
                        return fallbackPlanId;
                    }
                } catch (Exception ignored) {
                } finally {
                    if (matchCursor != null) {
                        matchCursor.close();
                    }
                }
            }
            Cursor searchCursor = null;
            try {
                searchCursor = db.rawQuery(
                        "SELECT plan_id FROM plan_definition_search WHERE jurisdiction_id = ? AND plan_id IS NOT NULL AND TRIM(plan_id) != '' LIMIT 1",
                        new String[]{parentId});
                if (searchCursor != null && searchCursor.moveToFirst() && !searchCursor.isNull(0)) {
                    String mappedPlanId = searchCursor.getString(0).trim();
                    if (StringUtils.isNotBlank(mappedPlanId)) {
                        return mappedPlanId;
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (searchCursor != null) {
                    searchCursor.close();
                }
            }
        }

        return fallbackPlanId;
    }

    static String buildCreateStructureUrl(String baseUrl, String planId, boolean isJurisdiction) {
        StringBuilder query = new StringBuilder();
        if (isJurisdiction) {
            query.append("?").append(IS_JURISDICTION).append("=true");
            if (StringUtils.isNotBlank(planId)) {
                query.append("&").append(PLAN_IDENTIFIER).append("=").append(encodeQueryParam(planId.trim()));
            }
        } else if (StringUtils.isNotBlank(planId)) {
            query.append("?").append(PLAN_IDENTIFIER).append("=").append(encodeQueryParam(planId.trim()));
        }
        return MessageFormat.format("{0}{1}{2}", baseUrl, CREATE_STRUCTURE_URL, query.toString());
    }

    private static String encodeQueryParam(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }

    private void startLocationTrace(String action, String type, int count) {
        if (locationSyncTrace == null) {
            return;
        }
        clearTraceAttributes(locationSyncTrace);
        addAttribute(locationSyncTrace, AllConstants.PerformanceMonitoring.TEAM, team);
        addAttribute(locationSyncTrace, ACTION, action);
        addAttribute(locationSyncTrace, TYPE, type);
        addAttribute(locationSyncTrace, COUNT, String.valueOf(count));
        startTrace(locationSyncTrace);
    }

    public void syncUpdatedLocationsToServer() {
        HTTPAgent httpAgent = getHttpAgent();
        List<Location> locations = locationRepository.getAllUnsynchedLocation();
        if (!locations.isEmpty()) {
            String jsonPayload = locationGson.toJson(locations);
            String baseUrl = getFormattedBaseUrl();

            String currentPlanId = getCurrentPlanId();
            Response<String> response = httpAgent.postWithJsonResponse(
                    buildCreateStructureUrl(baseUrl, currentPlanId, true),
                    jsonPayload);
            if (response.isFailure()) {
                Timber.tag("Reveal Exception").w("Failed to create new locations on server: %s", response.payload());
                FirebaseLogger.logApiFailures(jsonPayload,response);
                return;
            }

            Set<String> unprocessedIds = new HashSet<>();
            if (StringUtils.isNotBlank(response.payload())) {
                if (response.payload().startsWith(LOCATIONS_NOT_PROCESSED)) {
                    unprocessedIds.addAll(Arrays.asList(response.payload().substring(LOCATIONS_NOT_PROCESSED.length()).split(",")));
                }
                for (Location location : locations) {
                    if (!unprocessedIds.contains(location.getId()))
                        locationRepository.markLocationsAsSynced(location.getId());
                }
            }
        }
    }
    public HTTPAgent getHttpAgent() {
        return CoreLibrary.getInstance().context().getHttpAgent();
    }

    @NotNull
    public String getFormattedBaseUrl() {
        String baseUrl = CoreLibrary.getInstance().context().configuration().dristhiBaseURL();
        String endString = "/";
        if (baseUrl.endsWith(endString)) {
            baseUrl = baseUrl.substring(0, baseUrl.lastIndexOf(endString));
        }
        return baseUrl;
    }

}

