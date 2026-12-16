package org.smartregister.sync.helper;

import static org.smartregister.AllConstants.COUNT;
import static org.smartregister.AllConstants.PerformanceMonitoring.ACTION;
import static org.smartregister.AllConstants.PerformanceMonitoring.FETCH;
import static org.smartregister.AllConstants.PerformanceMonitoring.LOCATION_SYNC;
import static org.smartregister.AllConstants.PerformanceMonitoring.PUSH;
import static org.smartregister.AllConstants.PerformanceMonitoring.STRUCTURE;
import static org.smartregister.AllConstants.RETURN_COUNT;
import static org.smartregister.AllConstants.TYPE;
import static org.smartregister.reveal.api.RevealService.CREATE_STRUCTURE_URL;
import static org.smartregister.reveal.api.RevealService.LOCATION_ASSIGNED_SYNC_URL;
import static org.smartregister.util.PerformanceMonitoringUtils.addAttribute;
import static org.smartregister.util.PerformanceMonitoringUtils.clearTraceAttributes;
import static org.smartregister.util.PerformanceMonitoringUtils.initTrace;
import static org.smartregister.util.PerformanceMonitoringUtils.startTrace;
import static org.smartregister.util.PerformanceMonitoringUtils.stopTrace;

import android.content.Context;
import android.text.TextUtils;
import com.google.firebase.perf.metrics.Trace;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
import org.smartregister.service.HTTPAgent;
import org.smartregister.util.PropertiesConverter;
import org.smartregister.util.Utils;
import timber.log.Timber;

public class LocationServiceHelper extends BaseHelper {
    /** Server version cursor for the single assignment driven location pull (every level). */
    public static final String LOCATION_LAST_SYNC_DATE = "LOCATION_LAST_SYNC_DATE";
    private static final String LOCATIONS_NOT_PROCESSED = "Locations with Ids not processed: ";
    private static final String IS_JURISDICTION = "is_jurisdiction";

    public static Gson locationGson = new GsonBuilder().setDateFormat("yyyy-MM-dd'T'HHmm")
            .registerTypeAdapter(LocationProperty.class, new PropertiesConverter()).create();
    protected static LocationServiceHelper instance;
    protected final Context context;
    private AllSharedPreferences allSharedPreferences = CoreLibrary.getInstance().context().allSharedPreferences();
    private LocationRepository locationRepository;
    private StructureRepository structureRepository;
    private Trace locationSyncTrace;
    private String team;
    private long totalRecords;
    private SyncProgress syncProgress;

    public LocationServiceHelper(LocationRepository locationRepository, StructureRepository structureRepository) {
        this.context = CoreLibrary.getInstance().context().applicationContext();
        this.locationRepository = locationRepository;
        this.structureRepository = structureRepository;
        this.locationSyncTrace = initTrace(LOCATION_SYNC);
        String providerId = allSharedPreferences.fetchRegisteredANM();
        team = allSharedPreferences.fetchDefaultTeam(providerId);
    }

    public static LocationServiceHelper getInstance() {
        if (instance == null) {
            instance = new LocationServiceHelper(CoreLibrary.getInstance().context().getLocationRepository(), CoreLibrary.getInstance().context().getStructureRepository());
        }
        return instance;
    }

    /**
     * Pulls every location the user's teams are assigned to, at every level (selected locations,
     * their descendants including structures, and their ancestors), from the assignment driven
     * endpoint. Everything is stored in the single location table. Batches are fetched until the
     * server returns nothing newer than the saved server version.
     */
    protected List<Location> syncAssignedLocations() {
        syncProgress = new SyncProgress();
        syncProgress.setSyncEntity(SyncEntity.LOCATIONS);
        syncProgress.setTotalRecords(totalRecords);

        List<Location> locations = batchSyncAssignedLocations(new ArrayList<>(), true);
        syncProgress.setPercentageSynced(Utils.calculatePercentage(totalRecords, locations.size()));
        sendSyncProgressBroadcast(syncProgress, context);
        return locations;
    }

    private List<Location> batchSyncAssignedLocations(List<Location> syncedLocations, boolean returnCount) {
        long serverVersion = 0;
        String currentServerVersion = allSharedPreferences.getPreference(LOCATION_LAST_SYNC_DATE);
        try {
            serverVersion = (StringUtils.isEmpty(currentServerVersion) ? 0 : Long.parseLong(currentServerVersion));
        } catch (NumberFormatException e) {
            Timber.tag("Reveal Exception").w(e, "EXCEPTION %s", e.toString());
        }
        if (serverVersion > 0) serverVersion += 1;
        try {
            startLocationTrace(FETCH, AllConstants.PerformanceMonitoring.LOCATION, 0);
            String featureResponse = fetchAssignedLocations(serverVersion, returnCount);
            List<Location> locations = locationGson.fromJson(featureResponse, new TypeToken<List<Location>>() {
            }.getType());

            addAttribute(locationSyncTrace, COUNT, String.valueOf(locations.size()));
            stopTrace(locationSyncTrace);
            Timber.tag("LocationSync").d("assigned locations batch: serverVersion>=%d received=%d",
                    serverVersion, locations.size());

            for (Location location : locations) {
                try {
                    location.setSyncStatus(BaseRepository.TYPE_Synced);
                    // StructureRepository writes the location table and also keeps the
                    // latitude/longitude and P2P row order up to date.
                    structureRepository.addOrUpdate(location);
                    location.setGeometry(null);
                } catch (Exception e) {
                    Timber.tag("Reveal Exception").w(e, "EXCEPTION %s", e.toString());
                }
            }
            if (!Utils.isEmptyCollection(locations)) {
                allSharedPreferences.savePreference(LOCATION_LAST_SYNC_DATE, getMaxServerVersion(locations));
                // retry fetch since there were items synced from the server
                locations.addAll(syncedLocations);
                syncProgress.setPercentageSynced(Utils.calculatePercentage(totalRecords, locations.size()));
                sendSyncProgressBroadcast(syncProgress, context);
                return batchSyncAssignedLocations(locations, false);
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "EXCEPTION %s", e.toString());
        }
        return syncedLocations;
    }

    private String fetchAssignedLocations(long serverVersion, boolean returnCount) throws Exception {
        HTTPAgent httpAgent = getHttpAgent();
        if (httpAgent == null) {
            throw new IllegalArgumentException(LOCATION_ASSIGNED_SYNC_URL + " http agent is null");
        }

        // Scope (teams, plans, hierarchy) is resolved on the server from the logged-in user.
        JSONObject request = new JSONObject();
        request.put(RETURN_COUNT, returnCount);
        request.put(AllConstants.SERVER_VERSION, serverVersion);

        Response<String> resp = httpAgent.post(
                MessageFormat.format("{0}{1}", getFormattedBaseUrl(), LOCATION_ASSIGNED_SYNC_URL),
                request.toString());

        if (resp.isFailure()) {
            FirebaseLogger.logApiFailures(request.toString(), resp);
            throw new NoHttpResponseException(LOCATION_ASSIGNED_SYNC_URL + " not returned data");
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
        List<Location> locations = syncAssignedLocations();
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
            String jsonPayload = locationGson.toJson(locations);
            startLocationTrace(PUSH, STRUCTURE, locations.size());
            String baseUrl = getFormattedBaseUrl();
            Response<String> response = getHttpAgent().postWithJsonResponse(
                    MessageFormat.format("{0}/{1}",
                            baseUrl,
                            CREATE_STRUCTURE_URL),
                    jsonPayload);
            if (response.isFailure()) {
                Timber.tag("Reveal Exception").w("Failed to create new locations on server: %s", response.payload());
                return;
            }
            stopTrace(locationSyncTrace);
            Set<String> unprocessedIds = new HashSet<>();
            if (StringUtils.isNotBlank(response.payload())) {
                if (response.payload().startsWith(LOCATIONS_NOT_PROCESSED)) {
                    unprocessedIds.addAll(Arrays.asList(response.payload().substring(LOCATIONS_NOT_PROCESSED.length()).split(",")));
                }
                for (Location location : locations) {
                    if (!unprocessedIds.contains(location.getId()))
                        structureRepository.markStructuresAsSynced(location.getId());
                }
            }
        }
    }

    private void startLocationTrace(String action, String type, int count) {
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

            String isJurisdictionParam = "?" + IS_JURISDICTION + "=true";
            Response<String> response = httpAgent.postWithJsonResponse(
                    MessageFormat.format("{0}{1}{2}",
                            baseUrl,
                            CREATE_STRUCTURE_URL,
                            isJurisdictionParam),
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

