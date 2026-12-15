package org.smartregister.sync.intent;

import static org.smartregister.AllConstants.COUNT;
import static org.smartregister.AllConstants.PerformanceMonitoring.ACTION;
import static org.smartregister.AllConstants.PerformanceMonitoring.CLIENT_PROCESSING;
import static org.smartregister.AllConstants.PerformanceMonitoring.EVENT_SYNC;
import static org.smartregister.AllConstants.PerformanceMonitoring.FETCH;
import static org.smartregister.AllConstants.PerformanceMonitoring.PUSH;
import static org.smartregister.AllConstants.PerformanceMonitoring.TEAM;
import static org.smartregister.reveal.api.RevealService.EVENT_ADD_URL;
import static org.smartregister.reveal.api.RevealService.EVENT_SYNC_URL;
import static org.smartregister.util.PerformanceMonitoringUtils.addAttribute;
import static org.smartregister.util.PerformanceMonitoringUtils.clearTraceAttributes;
import static org.smartregister.util.PerformanceMonitoringUtils.initTrace;
import static org.smartregister.util.PerformanceMonitoringUtils.startTrace;
import static org.smartregister.util.PerformanceMonitoringUtils.stopTrace;

import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.util.Pair;
import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import com.google.firebase.perf.metrics.Trace;
import java.text.MessageFormat;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.AllConstants;
import org.smartregister.CoreLibrary;
import org.smartregister.SyncConfiguration;
import org.smartregister.domain.FetchStatus;
import org.smartregister.domain.Response;
import org.smartregister.domain.SyncEntity;
import org.smartregister.domain.SyncProgress;
import org.smartregister.domain.db.EventClient;
import org.smartregister.reveal.job.RevealWorkScheduler;
import org.smartregister.reveal.job.HdssWorker;
import org.smartregister.receiver.SyncStatusBroadcastReceiver;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.EventClientRepository;
import org.smartregister.reveal.R;
import org.smartregister.reveal.util.AppExecutors;
import org.smartregister.service.HTTPAgent;
import org.smartregister.sync.helper.ECSyncHelper;
import org.smartregister.sync.helper.ValidateAssignmentHelper;
import org.smartregister.util.NetworkUtils;
import org.smartregister.util.SyncUtils;
import org.smartregister.util.Utils;
import org.smartregister.view.activity.DrishtiApplication;
import timber.log.Timber;

public class SyncIntentService extends BaseSyncIntentService {
    protected static final int EVENT_PULL_LIMIT = 250;
    protected static final int EVENT_PUSH_LIMIT = 50;
    private Context context;
    private HTTPAgent httpAgent;
    private SyncUtils syncUtils;
    private Trace eventSyncTrace;
    private Trace processClientTrace;
    private String team;

    private AllSharedPreferences allSharedPreferences = CoreLibrary.getInstance().context().allSharedPreferences();

    protected ValidateAssignmentHelper validateAssignmentHelper;
    private long totalRecords;
    private int fetchedRecords = 0;

    public SyncIntentService() {
        super("SyncIntentService");
    }

    public SyncIntentService(String name) {
        super(name);
    }

    protected void init(@NonNull Context context) {
        this.context = context;
        httpAgent = CoreLibrary.getInstance().context().getHttpAgent();
        syncUtils = new SyncUtils(getBaseContext());
        eventSyncTrace = initTrace(EVENT_SYNC);
        processClientTrace = initTrace(CLIENT_PROCESSING);
        String providerId = allSharedPreferences.fetchRegisteredANM();
        team = allSharedPreferences.fetchDefaultTeam(providerId);
        validateAssignmentHelper = new ValidateAssignmentHelper(syncUtils);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        init(getBaseContext());
        return super.onStartCommand(intent, flags, startId);
    }

    @Override
    protected void onHandleIntent(Intent intent) {
        super.onHandleIntent(intent);
        handleSync();
    }

    /**
     * Entry point for WorkManager workers. Runs the full sync synchronously on the
     * caller's (worker) thread without going through the {@link android.app.IntentService}
     * lifecycle or a background {@code startService()}. The supplied application
     * {@link Context} is attached as the base context so the existing
     * {@code Context}-dependent logic (broadcasts, string lookups, sync utils) works
     * unchanged.
     *
     * @param appContext the application context provided by the Worker
     */
    public void runSync(@NonNull Context appContext) {
        if (getBaseContext() == null) {
            attachBaseContext(appContext);
        }
        init(appContext);
        super.onHandleIntent(new Intent());
        handleSync();
    }

    protected void handleSync() {
        sendSyncStatusBroadcastMessage(FetchStatus.fetchStarted);

        doSync();

        (new AppExecutors()).mainThread().execute(new Runnable() {
            @Override
            public void run() {
                RevealWorkScheduler.scheduleJobImmediately(HdssWorker.TAG);
            }
        });
    }

    private void doSync() {
        if (!NetworkUtils.isNetworkAvailable()) {
            complete(FetchStatus.noConnection);
            return;
        }

        try {
            boolean hasValidAuthorization = syncUtils.verifyAuthorization();
            boolean isSuccessfulPushSync = false;
            if (hasValidAuthorization || !CoreLibrary.getInstance().getSyncConfiguration().disableSyncToServerIfUserIsDisabled()) {
                isSuccessfulPushSync = pushToServer();
            }

            if (!hasValidAuthorization) {
                syncUtils.logoutUser();
            } else if (!syncUtils.isAppVersionAllowed()) {
                if (isSuccessfulPushSync) {
                    syncUtils.logoutUser();
                } else {
                    return;
                }
            } else {
                pullECFromServer();



            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
            complete(FetchStatus.fetchedFailed);
        }
    }

    protected void pullECFromServer() {
        fetchRetry(0, true);
    }

    private synchronized void fetchRetry(final int count, boolean returnCount) {
        Log.d("SYNC_TRACE_RVL", "FETCH_RETRY_START t=" + System.currentTimeMillis() + " count=" + count);
        try {
            SyncConfiguration configs = CoreLibrary.getInstance().getSyncConfiguration();
            if (configs.getSyncFilterParam() == null || StringUtils.isBlank(configs.getSyncFilterValue())) {
                Log.w("SYNC_TRACE_RVL", "FETCH_RETRY_BLANK_FILTER_FAIL t=" + System.currentTimeMillis());
                complete(FetchStatus.fetchedFailed);
                return;
            }

            final ECSyncHelper ecSyncUpdater = ECSyncHelper.getInstance(context);
            String baseUrl = getFormattedBaseUrl();

            Long lastSyncDatetime = ecSyncUpdater.getLastSyncTimeStamp();
            Timber.i("LAST SYNC DT %s", new DateTime(lastSyncDatetime));

            if (httpAgent == null) {
                complete(FetchStatus.fetchedFailed);
                return;
            }

            startEventTrace(FETCH, 0);

            String url = baseUrl + EVENT_SYNC_URL;
            Response resp;
            // Original code:
            // if (configs.isSyncUsingPost()) {
            //     JSONObject syncParams = new JSONObject();
            //     syncParams.put(configs.getSyncFilterParam().value(), configs.getSyncFilterValue());
            //     syncParams.put("serverVersion", lastSyncDatetime);
            //     syncParams.put("limit", getEventPullLimit());
            //     syncParams.put(AllConstants.RETURN_COUNT, returnCount);
            //     resp = httpAgent.postWithJsonResponse(url, syncParams.toString());
            // } else {
            //     url += "?" + configs.getSyncFilterParam().value() + "=" + configs.getSyncFilterValue() + "&serverVersion=" + lastSyncDatetime + "&limit=" + getEventPullLimit();
            //     Timber.i("URL: %s", url);
            //     resp = httpAgent.fetch(url);
            // }
            //
            // if (resp.isUrlError()) {
            //     FetchStatus.fetchedFailed.setDisplayValue(resp.status().displayValue());
            //     complete(FetchStatus.fetchedFailed);
            //     return;
            // }
            //
            // if (resp.isTimeoutError()) {
            //     FetchStatus.fetchedFailed.setDisplayValue(resp.status().displayValue());
            //     complete(FetchStatus.fetchedFailed);
            //     return;
            // }
            //
            // if (resp.isFailure() && !resp.isUrlError() && !resp.isTimeoutError()) {
            //     fetchFailed(count);
            //     return;
            // }
            // Original code:
            // String requestPayload = "";
            // if (configs.isSyncUsingPost()) {
            //     JSONObject syncParams = new JSONObject();
            //     syncParams.put(configs.getSyncFilterParam().value(), configs.getSyncFilterValue());
            //     syncParams.put("serverVersion", lastSyncDatetime);
            //     syncParams.put("limit", getEventPullLimit());
            //     syncParams.put(AllConstants.RETURN_COUNT, returnCount);
            //     requestPayload = syncParams.toString();
            //     resp = httpAgent.postWithJsonResponse(url, requestPayload);
            // } else {
            //     url += "?" + configs.getSyncFilterParam().value() + "=" + configs.getSyncFilterValue() + "&serverVersion=" + lastSyncDatetime + "&limit=" + getEventPullLimit();
            //     Log.i("SYNC_TRACE_RVL", "EVENT_SYNC_GET_REQUEST: url=" + url);
            //     Timber.i("URL: %s", url);
            //     resp = httpAgent.fetch(url);
            // }
            //
            // if (resp == null) {
            //     Log.e("SYNC_TRACE_RVL", "EVENT_SYNC_FAILURE: resp is null for url=" + url);
            //     complete(FetchStatus.fetchedFailed);
            //     return;
            // }
            //
            // if (resp.isUrlError()) {
            //     Log.e("SYNC_TRACE_RVL", "EVENT_SYNC_FAILURE (URL Error): url=" + url + " status=" + resp.status() + " payload=" + resp.payload());
            //     FetchStatus.fetchedFailed.setDisplayValue(resp.status().displayValue());
            //     complete(FetchStatus.fetchedFailed);
            //     return;
            // }
            //
            // if (resp.isTimeoutError()) {
            //     Log.e("SYNC_TRACE_RVL", "EVENT_SYNC_FAILURE (Timeout): url=" + url + " status=" + resp.status());
            //     FetchStatus.fetchedFailed.setDisplayValue(resp.status().displayValue());
            //     complete(FetchStatus.fetchedFailed);
            //     return;
            // }
            //
            // if (resp.isFailure()) {
            //     Log.e("SYNC_TRACE_RVL", "EVENT_SYNC_FAILURE: url=" + url + " status=" + resp.status() + " payload=" + resp.payload() + " request=" + requestPayload);
            //     fetchFailed(count);
            //     return;
            // }
            //
            // Log.i("SYNC_TRACE_RVL", "EVENT_SYNC_SUCCESS: status=" + resp.status() + " payload=" + resp.payload());
            // if (returnCount) {
            //     totalRecords = resp.getTotalRecords();
            // }
            //
            // processFetchedEvents(resp, ecSyncUpdater, count);

            // Option 1: Sync location-by-location to isolate failing location and sync working locations
            String filterValue = configs.getSyncFilterValue();
            String[] locationIds = filterValue != null ? filterValue.split(",") : new String[0];
            Log.i("SYNC_TRACE_RVL", "LOCATION_BY_LOCATION_SYNC_START: totalLocations=" + locationIds.length);

            List<String> failedLocations = new java.util.ArrayList<>();
            List<String> successLocations = new java.util.ArrayList<>();
            int totalEventsFetched = 0;
            long maxServerVersionAcrossAll = lastSyncDatetime;

            for (int i = 0; i < locationIds.length; i++) {
                String locId = locationIds[i].trim();
                if (StringUtils.isBlank(locId)) {
                    continue;
                }

                String locName = "";
                try {
                    org.smartregister.domain.Location locObj = CoreLibrary.getInstance().context().getLocationRepository().getLocationById(locId);
                    if (locObj != null && locObj.getProperties() != null) {
                        locName = locObj.getProperties().getName();
                    }
                } catch (Exception ignored) {}

                JSONObject syncParams = new JSONObject();
                syncParams.put(configs.getSyncFilterParam().value(), locId);
                syncParams.put("serverVersion", lastSyncDatetime);
                syncParams.put("limit", getEventPullLimit());
                syncParams.put(AllConstants.RETURN_COUNT, false);
                String locPayload = syncParams.toString();

                Response locResp = httpAgent.postWithJsonResponse(url, locPayload);

                if (locResp == null) {
                    Log.e("SYNC_TRACE_RVL", "LOCATION_EVENT_SYNC_FAILURE [" + (i + 1) + "/" + locationIds.length + "]: resp is null for name='" + locName + "' id=" + locId);
                    failedLocations.add(locName + " (" + locId + ")");
                    continue;
                }

                if (locResp.isFailure()) {
                    Log.e("SYNC_TRACE_RVL", "LOCATION_EVENT_SYNC_FAILURE [" + (i + 1) + "/" + locationIds.length + "]: name='" + locName + "' id=" + locId + " status=" + locResp.status() + " payload=" + locResp.payload());
                    failedLocations.add(locName + " (" + locId + ")");
                    continue;
                }

                // Success for this location!
                successLocations.add(locId);
                Log.i("SYNC_TRACE_RVL", "LOCATION_EVENT_SYNC_SUCCESS [" + (i + 1) + "/" + locationIds.length + "]: name='" + locName + "' id=" + locId + " status=" + locResp.status());

                if (locResp.payload() != null) {
                    try {
                        JSONObject jsonObject = new JSONObject((String) locResp.payload());
                        int eCount = fetchNumberOfEvents(jsonObject);
                        if (eCount > 0) {
                            totalEventsFetched += eCount;
                            Pair<Long, Long> serverVersionPair = getMinMaxServerVersions(jsonObject);
                            if (serverVersionPair.second > maxServerVersionAcrossAll) {
                                maxServerVersionAcrossAll = serverVersionPair.second;
                            }
                            boolean isSaved = ecSyncUpdater.saveAllClientsAndEvents(jsonObject);
                            if (isSaved) {
                                processClient(serverVersionPair);
                            }
                        }
                    } catch (Exception parseEx) {
                        Log.e("SYNC_TRACE_RVL", "LOCATION_EVENT_PARSE_ERROR for name='" + locName + "' id=" + locId, parseEx);
                    }
                }
            }

            if (maxServerVersionAcrossAll > lastSyncDatetime) {
                ecSyncUpdater.updateLastSyncTimeStamp(maxServerVersionAcrossAll);
            }

            Log.i("SYNC_TRACE_RVL", "LOCATION_BY_LOCATION_SYNC_SUMMARY: total=" + locationIds.length 
                    + " success=" + successLocations.size() 
                    + " failed=" + failedLocations.size() 
                    + " totalEventsFetched=" + totalEventsFetched
                    + " failedLocations=" + failedLocations);

            sendSyncProgressBroadcast(totalEventsFetched);

            if (failedLocations.size() == locationIds.length) {
                Log.e("SYNC_TRACE_RVL", "ALL_LOCATIONS_FAILED: marking fetchedFailed");
                complete(FetchStatus.fetchedFailed);
            } else {
                Log.i("SYNC_TRACE_RVL", "PARTIAL_OR_FULL_SUCCESS: marking complete (successCount=" + successLocations.size() + ")");
                complete(totalEventsFetched > 0 ? FetchStatus.fetched : FetchStatus.nothingFetched);
            }
            return;

        } catch (Exception e) {
            Log.e("SYNC_TRACE_RVL", "EVENT_SYNC_EXCEPTION: " + e.getMessage(), e);
            Timber.tag("Reveal Exception").w(e, "Fetch Retry Exception:  %s", e.getMessage());
            fetchFailed(count);
        }
    }

    private void processFetchedEvents(Response resp, ECSyncHelper ecSyncUpdater, final int count) throws JSONException {
        int eCount;
        JSONObject jsonObject = new JSONObject();
        if (resp.payload() == null) {
            eCount = 0;
        } else {
            jsonObject = new JSONObject((String) resp.payload());
            eCount = fetchNumberOfEvents(jsonObject);
            Timber.i("Parse Network Event Count: %s", eCount);
        }

        if (eCount == 0) {
            sendSyncProgressBroadcast(eCount);
            complete(FetchStatus.nothingFetched);
        } else if (eCount < 0) {
            fetchFailed(count);
        } else {
            final Pair<Long, Long> serverVersionPair = getMinMaxServerVersions(jsonObject);
            long lastServerVersion = serverVersionPair.second - 1;
            if (eCount < getEventPullLimit()) {
                lastServerVersion = serverVersionPair.second;
            }

            addAttribute(eventSyncTrace, COUNT, String.valueOf(eCount));
            stopTrace(eventSyncTrace);

            boolean isSaved = ecSyncUpdater.saveAllClientsAndEvents(jsonObject);
            //update sync time if all event client is save.
            if (isSaved) {
                startTrace(processClientTrace);
                processClient(serverVersionPair);
                addAttribute(processClientTrace, COUNT, String.valueOf(eCount));
                addAttribute(processClientTrace, TEAM, team);
                stopTrace(processClientTrace);
                ecSyncUpdater.updateLastSyncTimeStamp(lastServerVersion);
            }
            sendSyncProgressBroadcast(eCount);
            fetchRetry(0, false);

        }
    }

    public void fetchFailed(int count) {
        if (count < CoreLibrary.getInstance().getSyncConfiguration().getSyncMaxRetries()) {
            int newCount = count + 1;
            fetchRetry(newCount, false);
        } else {
            complete(FetchStatus.fetchedFailed);
        }
    }

    protected void processClient(Pair<Long, Long> serverVersionPair) {
        try {
            ECSyncHelper ecUpdater = ECSyncHelper.getInstance(context);
            List<EventClient> events = ecUpdater.allEventClients(serverVersionPair.first - 1, serverVersionPair.second);
            DrishtiApplication.getInstance().getClientProcessor().processClient(events);
            sendSyncStatusBroadcastMessage(FetchStatus.fetched);
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Process Client Exception: %s", e.getMessage());
        }
    }

    // PUSH TO SERVER
    private boolean pushToServer() {
        return pushECToServer(CoreLibrary.getInstance().context().getEventClientRepository()) &&
                (!CoreLibrary.getInstance().context().hasForeignEvents() || pushECToServer(CoreLibrary.getInstance().context().getForeignEventClientRepository()));
    }

    private boolean pushECToServer(EventClientRepository db) {
        boolean isSuccessfulPushSync = true;

        // push foreign events to server
        int totalEventCount = db.getUnSyncedEventsCount();
        int eventsUploadedCount = 0;


        String baseUrl = CoreLibrary.getInstance().context().configuration().dristhiBaseURL();
        if (baseUrl.endsWith(context.getString(R.string.url_separator))) {
            baseUrl = baseUrl.substring(0, baseUrl.lastIndexOf(context.getString(R.string.url_separator)));
        }

        for (int i = 0; i < syncUtils.getNumOfSyncAttempts(); i++) {
            Map<String, Object> pendingEvents = db.getUnSyncedEvents(EVENT_PUSH_LIMIT);

            if (pendingEvents.isEmpty()) {
                break;
            }
            // create request body
            JSONObject request = new JSONObject();
            try {
                if (pendingEvents.containsKey(AllConstants.KEY.CLIENTS)) {
                    Object value = pendingEvents.get(AllConstants.KEY.CLIENTS);
                    request.put(AllConstants.KEY.CLIENTS, value);

                    if (value instanceof List) {
                        eventsUploadedCount += ((List) value).size();
                    }
                }
                if (pendingEvents.containsKey(AllConstants.KEY.EVENTS)) {
                    request.put(AllConstants.KEY.EVENTS, pendingEvents.get(AllConstants.KEY.EVENTS));
                }
            } catch (JSONException e) {
                Timber.tag("Reveal Exception").w(e);
            }
            String jsonPayload = request.toString();
            startEventTrace(PUSH, eventsUploadedCount);
            String eventPushUrl = MessageFormat.format("{0}/{1}", baseUrl, EVENT_ADD_URL);
            android.util.Log.d("SYNC_TRACE_RVL", "[EVENT_PUSH_REQUEST] url=" + eventPushUrl
                    + " totalPending=" + totalEventCount
                    + " hasRegisterStructure=" + jsonPayload.contains("Register_Structure"));
            Response<String> response = httpAgent.post(
                    eventPushUrl,
                    jsonPayload);
            if (response.isFailure()) {
                android.util.Log.e("SYNC_TRACE_RVL", "[EVENT_PUSH_FAILURE] url=" + eventPushUrl
                        + " status=" + response.status()
                        + " payload=" + response.payload());
                Timber.tag("Reveal Exception").w("Events sync failed.");
                isSuccessfulPushSync = false;
            } else {
                android.util.Log.d("SYNC_TRACE_RVL", "[EVENT_PUSH_SUCCESS] url=" + eventPushUrl
                        + " status=" + response.status()
                        + " payload=" + response.payload());
                db.markEventsAsSynced(pendingEvents);
                Timber.i("Events synced successfully.");
                stopTrace(eventSyncTrace);
                updateProgress(eventsUploadedCount, totalEventCount);
                break;
            }
        }

        return isSuccessfulPushSync;
    }

    private void startEventTrace(String action, int count) {
        SyncConfiguration configs = CoreLibrary.getInstance().getSyncConfiguration();
        if (configs.firebasePerformanceMonitoringEnabled()) {
            clearTraceAttributes(eventSyncTrace);
            addAttribute(eventSyncTrace, TEAM, team);
            addAttribute(eventSyncTrace, ACTION, action);
            addAttribute(eventSyncTrace, COUNT, String.valueOf(count));
            startTrace(eventSyncTrace);
        }
    }

    private void sendSyncStatusBroadcastMessage(FetchStatus fetchStatus) {
        Intent intent = new Intent();
        intent.setAction(SyncStatusBroadcastReceiver.ACTION_SYNC_STATUS);
        intent.putExtra(SyncStatusBroadcastReceiver.EXTRA_FETCH_STATUS, fetchStatus);
        sendBroadcast(intent);
    }

    protected void complete(FetchStatus fetchStatus) {
        Intent intent = new Intent();
        intent.setAction(SyncStatusBroadcastReceiver.ACTION_SYNC_STATUS);
        intent.putExtra(SyncStatusBroadcastReceiver.EXTRA_FETCH_STATUS, fetchStatus);
        intent.putExtra(SyncStatusBroadcastReceiver.EXTRA_COMPLETE_STATUS, true);

        sendBroadcast(intent);

        //sync time not update if sync is fail
        if (!fetchStatus.equals(FetchStatus.noConnection) && !fetchStatus.equals(FetchStatus.fetchedFailed)) {
            ECSyncHelper ecSyncUpdater = ECSyncHelper.getInstance(context);
            ecSyncUpdater.updateLastCheckTimeStamp(new Date().getTime());

            if (CoreLibrary.getInstance().getSyncConfiguration().validateUserAssignments()) {
                validateAssignmentHelper.validateUserAssignment();
            }
        }
    }

    protected void updateProgress(@IntRange(from = 0) int progress, @IntRange(from = 1) int total) {
        FetchStatus uploadProgressStatus = FetchStatus.fetchProgress;
        uploadProgressStatus.setDisplayValue(String.format(getString(R.string.sync_upload_progress_float), (progress * 100) / total));
        sendSyncStatusBroadcastMessage(uploadProgressStatus);
    }

    protected Pair<Long, Long> getMinMaxServerVersions(JSONObject jsonObject) {
        final String EVENTS = "events";
        final String SERVER_VERSION = "serverVersion";
        try {
            if (jsonObject != null && jsonObject.has(EVENTS)) {
                JSONArray events = jsonObject.getJSONArray(EVENTS);

                long maxServerVersion = Long.MIN_VALUE;
                long minServerVersion = Long.MAX_VALUE;

                for (int i = 0; i < events.length(); i++) {
                    Object o = events.get(i);
                    if (o instanceof JSONObject) {
                        JSONObject jo = (JSONObject) o;
                        if (jo.has(SERVER_VERSION)) {
                            long serverVersion = jo.getLong(SERVER_VERSION);
                            if (serverVersion > maxServerVersion) {
                                maxServerVersion = serverVersion;
                            }

                            if (serverVersion < minServerVersion) {
                                minServerVersion = serverVersion;
                            }
                        }
                    }
                }
                return Pair.create(minServerVersion, maxServerVersion);
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }
        return Pair.create(0L, 0L);
    }

    protected int fetchNumberOfEvents(JSONObject jsonObject) {
        int count = -1;
        final String NO_OF_EVENTS = "no_of_events";
        try {
            if (jsonObject != null && jsonObject.has(NO_OF_EVENTS)) {
                count = jsonObject.getInt(NO_OF_EVENTS);
            }
        } catch (JSONException e) {
            Timber.tag("Reveal Exception").w(e);
        }
        return count;
    }

    protected void sendSyncProgressBroadcast(int eventCount) {
        fetchedRecords = fetchedRecords + eventCount;
        SyncProgress syncProgress = new SyncProgress();
        syncProgress.setSyncEntity(SyncEntity.EVENTS);
        syncProgress.setTotalRecords(totalRecords);
        syncProgress.setPercentageSynced(Utils.calculatePercentage(totalRecords, fetchedRecords));
        Intent intent = new Intent();
        intent.setAction(AllConstants.SyncProgressConstants.ACTION_SYNC_PROGRESS);
        intent.putExtra(AllConstants.SyncProgressConstants.SYNC_PROGRESS_DATA, syncProgress);
        LocalBroadcastManager.getInstance(context).sendBroadcast(intent);
    }

    public int getEventPullLimit() {
        return EVENT_PULL_LIMIT;
    }

    public HTTPAgent getHttpAgent() {
        return httpAgent;
    }

    public Context getContext() {
        return this.context;
    }

    @NonNull
    protected String getFormattedBaseUrl() {
        String baseUrl = CoreLibrary.getInstance().context().
                configuration().dristhiBaseURL();
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.lastIndexOf("/"));
        }
        return baseUrl;
    }

}

//package org.smartregister.sync.intent;
//
//import static org.smartregister.AllConstants.COUNT;
//import static org.smartregister.AllConstants.PerformanceMonitoring.ACTION;
//import static org.smartregister.AllConstants.PerformanceMonitoring.CLIENT_PROCESSING;
//import static org.smartregister.AllConstants.PerformanceMonitoring.EVENT_SYNC;
//import static org.smartregister.AllConstants.PerformanceMonitoring.FETCH;
//import static org.smartregister.AllConstants.PerformanceMonitoring.PUSH;
//import static org.smartregister.AllConstants.PerformanceMonitoring.TEAM;
//import static org.smartregister.reveal.api.RevealService.EVENT_ADD_URL;
//import static org.smartregister.reveal.api.RevealService.EVENT_SYNC_URL;
//import static org.smartregister.util.PerformanceMonitoringUtils.addAttribute;
//import static org.smartregister.util.PerformanceMonitoringUtils.clearTraceAttributes;
//import static org.smartregister.util.PerformanceMonitoringUtils.initTrace;
//import static org.smartregister.util.PerformanceMonitoringUtils.startTrace;
//import static org.smartregister.util.PerformanceMonitoringUtils.stopTrace;
//
//import android.content.Context;
//import android.content.Intent;
//import android.util.Log;
//import android.util.Pair;
//import androidx.annotation.IntRange;
//import androidx.annotation.NonNull;
//import androidx.localbroadcastmanager.content.LocalBroadcastManager;
//import com.google.firebase.perf.metrics.Trace;
//import java.text.MessageFormat;
//import java.util.Date;
//import java.util.List;
//import java.util.Map;
//import org.apache.commons.lang3.StringUtils;
//import org.joda.time.DateTime;
//import org.json.JSONArray;
//import org.json.JSONException;
//import org.json.JSONObject;
//import org.smartregister.AllConstants;
//import org.smartregister.CoreLibrary;
//import org.smartregister.SyncConfiguration;
//import org.smartregister.domain.FetchStatus;
//import org.smartregister.domain.Response;
//import org.smartregister.domain.SyncEntity;
//import org.smartregister.domain.SyncProgress;
//import org.smartregister.domain.db.EventClient;
//import org.smartregister.job.HdssServiceJob;
//import org.smartregister.job.SyncServiceJob;
//import org.smartregister.receiver.SyncStatusBroadcastReceiver;
//import org.smartregister.repository.AllSharedPreferences;
//import org.smartregister.repository.EventClientRepository;
//import org.smartregister.reveal.R;
//import org.smartregister.reveal.util.AppExecutors;
//import org.smartregister.service.HTTPAgent;
//import org.smartregister.sync.helper.ECSyncHelper;
//import org.smartregister.sync.helper.ValidateAssignmentHelper;
//import org.smartregister.util.NetworkUtils;
//import org.smartregister.util.SyncUtils;
//import org.smartregister.util.Utils;
//import org.smartregister.view.activity.DrishtiApplication;
//import timber.log.Timber;
//
//public class SyncIntentService extends BaseSyncIntentService {
//    protected static final int EVENT_PULL_LIMIT = 250;
//    protected static final int EVENT_PUSH_LIMIT = 50;
//    private Context context;
//    private HTTPAgent httpAgent;
//    private SyncUtils syncUtils;
//    private Trace eventSyncTrace;
//    private Trace processClientTrace;
//    private String team;
//
//    private AllSharedPreferences allSharedPreferences = CoreLibrary.getInstance().context().allSharedPreferences();
//
//    protected ValidateAssignmentHelper validateAssignmentHelper;
//    private long totalRecords;
//    private int fetchedRecords = 0;
//
//    public SyncIntentService() {
//        super("SyncIntentService");
//    }
//
//    public SyncIntentService(String name) {
//        super(name);
//    }
//
//    protected void init(@NonNull Context context) {
//        this.context = context;
//        httpAgent = CoreLibrary.getInstance().context().getHttpAgent();
//        syncUtils = new SyncUtils(getBaseContext());
//        eventSyncTrace = initTrace(EVENT_SYNC);
//        processClientTrace = initTrace(CLIENT_PROCESSING);
//        String providerId = allSharedPreferences.fetchRegisteredANM();
//        team = allSharedPreferences.fetchDefaultTeam(providerId);
//        validateAssignmentHelper = new ValidateAssignmentHelper(syncUtils);
//    }
//
//    @Override
//    public int onStartCommand(Intent intent, int flags, int startId) {
//        init(getBaseContext());
//        return super.onStartCommand(intent, flags, startId);
//    }
//
//    @Override
//    protected void onHandleIntent(Intent intent) {
//        super.onHandleIntent(intent);
//        handleSync();
//    }
//    protected void handleSync() {
//        fetchedRecords = 0;  // fixes the 127%/158% overshoot — resets the accumulator every cycle
//        totalRecords = 0;
//        sendSyncStatusBroadcastMessage(FetchStatus.fetchStarted);
//
//        boolean eventsSyncRan = doSync();
//
//        if (eventsSyncRan) {
//            (new AppExecutors()).mainThread().execute(new Runnable() {
//                @Override
//                public void run() {
//                    SyncServiceJob.scheduleJobImmediately(HdssServiceJob.TAG);
//                }
//            });
//        } else {
//            Log.d("SYNC_TRACE_RVL", "SKIPPING_HDSS — events sync did not complete successfully (no network, auth failure, or exception)");
//        }
//    }
//    // In SyncIntentService.java, NOT LocationTaskIntentService.java
////    protected void handleSync() {
////        fetchedRecords = 0;
////        totalRecords = 0;
////        sendSyncStatusBroadcastMessage(FetchStatus.fetchStarted);
////
////        doSync();
////
////        (new AppExecutors()).mainThread().execute(new Runnable() {
////            @Override
////            public void run() {
////                SyncServiceJob.scheduleJobImmediately(HdssServiceJob.TAG);
////            }
////        });
////    }
////    protected void handleSync() {
////        sendSyncStatusBroadcastMessage(FetchStatus.fetchStarted);
////
////        doSync();
////
////        (new AppExecutors()).mainThread().execute(new Runnable() {
////            @Override
////            public void run() {
////                SyncServiceJob.scheduleJobImmediately(HdssServiceJob.TAG);
////            }
////        });
////    }
//
////    private void doSync() {
////        if (!NetworkUtils.isNetworkAvailable()) {
////            complete(FetchStatus.noConnection);
////            return;
////        }
////
////        try {
////            boolean hasValidAuthorization = syncUtils.verifyAuthorization();
////            boolean isSuccessfulPushSync = false;
////            if (hasValidAuthorization || !CoreLibrary.getInstance().getSyncConfiguration().disableSyncToServerIfUserIsDisabled()) {
////                isSuccessfulPushSync = pushToServer();
////            }
////
////            if (!hasValidAuthorization) {
////                syncUtils.logoutUser();
////            } else if (!syncUtils.isAppVersionAllowed()) {
////                if (isSuccessfulPushSync) {
////                    syncUtils.logoutUser();
////                } else {
////                    return;
////                }
////            } else {
////                pullECFromServer();
////
////
////
////            }
////        } catch (Exception e) {
////            Timber.tag("Reveal Exception").w(e);
////            complete(FetchStatus.fetchedFailed);
////        }
////    }
//private boolean doSync() {
//    if (!NetworkUtils.isNetworkAvailable()) {
//        complete(FetchStatus.noConnection);
//        return false;
//    }
//
//    try {
//        boolean hasValidAuthorization = syncUtils.verifyAuthorization();
//        boolean isSuccessfulPushSync = false;
//        if (hasValidAuthorization || !CoreLibrary.getInstance().getSyncConfiguration().disableSyncToServerIfUserIsDisabled()) {
//            isSuccessfulPushSync = pushToServer();
//        }
//
//        if (!hasValidAuthorization) {
//            syncUtils.logoutUser();
//            return false;
//        } else if (!syncUtils.isAppVersionAllowed()) {
//            if (isSuccessfulPushSync) {
//                syncUtils.logoutUser();
//            }
//            return false;
//        } else {
//            pullECFromServer();
//            return true;
//        }
//    } catch (Exception e) {
//        Timber.tag("Reveal Exception").w(e);
//        complete(FetchStatus.fetchedFailed);
//        return false;
//    }
//}
//    protected void pullECFromServer() {
//        fetchRetry(0, true);
//    }
//
//    private synchronized void fetchRetry(final int count, boolean returnCount) {
//        Log.d("SYNC_TRACE_RVL", "FETCH_RETRY_START t=" + System.currentTimeMillis() + " count=" + count);
//        try {
//            SyncConfiguration configs = CoreLibrary.getInstance().getSyncConfiguration();
//            if (configs.getSyncFilterParam() == null || StringUtils.isBlank(configs.getSyncFilterValue())) {
//                Log.w("SYNC_TRACE_RVL", "FETCH_RETRY_BLANK_FILTER_FAIL t=" + System.currentTimeMillis());
//                complete(FetchStatus.fetchedFailed);
//                return;
//            }
//
//            final ECSyncHelper ecSyncUpdater = ECSyncHelper.getInstance(context);
//            String baseUrl = getFormattedBaseUrl();
//
//            Long lastSyncDatetime = ecSyncUpdater.getLastSyncTimeStamp();
//            Timber.i("LAST SYNC DT %s", new DateTime(lastSyncDatetime));
//
//            if (httpAgent == null) {
//                complete(FetchStatus.fetchedFailed);
//                return;
//            }
//
//            startEventTrace(FETCH, 0);
//
//            String url = baseUrl + EVENT_SYNC_URL;
//            Response resp;
//            if (configs.isSyncUsingPost()) {
//                JSONObject syncParams = new JSONObject();
//                syncParams.put(configs.getSyncFilterParam().value(), configs.getSyncFilterValue());
//                syncParams.put("serverVersion", lastSyncDatetime);
//                syncParams.put("limit", getEventPullLimit());
//                syncParams.put(AllConstants.RETURN_COUNT, returnCount);
//                resp = httpAgent.postWithJsonResponse(url, syncParams.toString());
//            } else {
//                url += "?" + configs.getSyncFilterParam().value() + "=" + configs.getSyncFilterValue() + "&serverVersion=" + lastSyncDatetime + "&limit=" + getEventPullLimit();
//                Timber.i("URL: %s", url);
//                resp = httpAgent.fetch(url);
//            }
//
//            if (resp.isUrlError()) {
//                FetchStatus.fetchedFailed.setDisplayValue(resp.status().displayValue());
//                complete(FetchStatus.fetchedFailed);
//                return;
//            }
//
//            if (resp.isTimeoutError()) {
//                FetchStatus.fetchedFailed.setDisplayValue(resp.status().displayValue());
//                complete(FetchStatus.fetchedFailed);
//                return;
//            }
//
//            if (resp.isFailure() && !resp.isUrlError() && !resp.isTimeoutError()) {
//                fetchFailed(count);
//                return;
//            }
//
//            if (returnCount) {
//                totalRecords = resp.getTotalRecords();
//            }
//
//            processFetchedEvents(resp, ecSyncUpdater, count);
//
//        } catch (Exception e) {
//            Timber.tag("Reveal Exception").w(e, "Fetch Retry Exception:  %s", e.getMessage());
//            fetchFailed(count);
//        }
//    }
//
//    private void processFetchedEvents(Response resp, ECSyncHelper ecSyncUpdater, final int count) throws JSONException {
//        int eCount;
//        JSONObject jsonObject = new JSONObject();
//        if (resp.payload() == null) {
//            eCount = 0;
//        } else {
//            jsonObject = new JSONObject((String) resp.payload());
//            eCount = fetchNumberOfEvents(jsonObject);
//            Timber.i("Parse Network Event Count: %s", eCount);
//        }
//
//        if (eCount == 0) {
//            sendSyncProgressBroadcast(eCount);
//            complete(FetchStatus.nothingFetched);
//        } else if (eCount < 0) {
//            fetchFailed(count);
//        } else {
//            final Pair<Long, Long> serverVersionPair = getMinMaxServerVersions(jsonObject);
//            long lastServerVersion = serverVersionPair.second - 1;
//            if (eCount < getEventPullLimit()) {
//                lastServerVersion = serverVersionPair.second;
//            }
//
//            addAttribute(eventSyncTrace, COUNT, String.valueOf(eCount));
//            stopTrace(eventSyncTrace);
//
//            boolean isSaved = ecSyncUpdater.saveAllClientsAndEvents(jsonObject);
//            //update sync time if all event client is save.
//            if (isSaved) {
//                startTrace(processClientTrace);
//                processClient(serverVersionPair);
//                addAttribute(processClientTrace, COUNT, String.valueOf(eCount));
//                addAttribute(processClientTrace, TEAM, team);
//                stopTrace(processClientTrace);
//                ecSyncUpdater.updateLastSyncTimeStamp(lastServerVersion);
//            }
//            sendSyncProgressBroadcast(eCount);
//            fetchRetry(0, false);
//
//        }
//    }
//
//    public void fetchFailed(int count) {
//        if (count < CoreLibrary.getInstance().getSyncConfiguration().getSyncMaxRetries()) {
//            int newCount = count + 1;
//            fetchRetry(newCount, false);
//        } else {
//            complete(FetchStatus.fetchedFailed);
//        }
//    }
//
//    protected void processClient(Pair<Long, Long> serverVersionPair) {
//        try {
//            ECSyncHelper ecUpdater = ECSyncHelper.getInstance(context);
//            List<EventClient> events = ecUpdater.allEventClients(serverVersionPair.first - 1, serverVersionPair.second);
//            DrishtiApplication.getInstance().getClientProcessor().processClient(events);
//            sendSyncStatusBroadcastMessage(FetchStatus.fetched);
//        } catch (Exception e) {
//            Timber.tag("Reveal Exception").w(e, "Process Client Exception: %s", e.getMessage());
//        }
//    }
//
//    // PUSH TO SERVER
//    private boolean pushToServer() {
//        return pushECToServer(CoreLibrary.getInstance().context().getEventClientRepository()) &&
//                (!CoreLibrary.getInstance().context().hasForeignEvents() || pushECToServer(CoreLibrary.getInstance().context().getForeignEventClientRepository()));
//    }
//
//    private boolean pushECToServer(EventClientRepository db) {
//        boolean isSuccessfulPushSync = true;
//
//        // push foreign events to server
//        int totalEventCount = db.getUnSyncedEventsCount();
//        int eventsUploadedCount = 0;
//
//
//        String baseUrl = CoreLibrary.getInstance().context().configuration().dristhiBaseURL();
//        if (baseUrl.endsWith(context.getString(R.string.url_separator))) {
//            baseUrl = baseUrl.substring(0, baseUrl.lastIndexOf(context.getString(R.string.url_separator)));
//        }
//
//        for (int i = 0; i < syncUtils.getNumOfSyncAttempts(); i++) {
//            Map<String, Object> pendingEvents = db.getUnSyncedEvents(EVENT_PUSH_LIMIT);
//
//            if (pendingEvents.isEmpty()) {
//                break;
//            }
//            // create request body
//            JSONObject request = new JSONObject();
//            try {
//                if (pendingEvents.containsKey(AllConstants.KEY.CLIENTS)) {
//                    Object value = pendingEvents.get(AllConstants.KEY.CLIENTS);
//                    request.put(AllConstants.KEY.CLIENTS, value);
//
//                    if (value instanceof List) {
//                        eventsUploadedCount += ((List) value).size();
//                    }
//                }
//                if (pendingEvents.containsKey(AllConstants.KEY.EVENTS)) {
//                    request.put(AllConstants.KEY.EVENTS, pendingEvents.get(AllConstants.KEY.EVENTS));
//                }
//            } catch (JSONException e) {
//                Timber.tag("Reveal Exception").w(e);
//            }
//            String jsonPayload = request.toString();
//            startEventTrace(PUSH, eventsUploadedCount);
//            Response<String> response = httpAgent.post(
//                    MessageFormat.format("{0}/{1}",
//                            baseUrl,
//                            EVENT_ADD_URL),
//                    jsonPayload);
//            if (response.isFailure()) {
//                Timber.tag("Reveal Exception").w("Events sync failed.");
//                isSuccessfulPushSync = false;
//            } else {
//                db.markEventsAsSynced(pendingEvents);
//                Timber.i("Events synced successfully.");
//                stopTrace(eventSyncTrace);
//                updateProgress(eventsUploadedCount, totalEventCount);
//                break;
//            }
//        }
//
//        return isSuccessfulPushSync;
//    }
//
//    private void startEventTrace(String action, int count) {
//        SyncConfiguration configs = CoreLibrary.getInstance().getSyncConfiguration();
//        if (configs.firebasePerformanceMonitoringEnabled()) {
//            clearTraceAttributes(eventSyncTrace);
//            addAttribute(eventSyncTrace, TEAM, team);
//            addAttribute(eventSyncTrace, ACTION, action);
//            addAttribute(eventSyncTrace, COUNT, String.valueOf(count));
//            startTrace(eventSyncTrace);
//        }
//    }
//
//    private void sendSyncStatusBroadcastMessage(FetchStatus fetchStatus) {
//        Intent intent = new Intent();
//        intent.setAction(SyncStatusBroadcastReceiver.ACTION_SYNC_STATUS);
//        intent.putExtra(SyncStatusBroadcastReceiver.EXTRA_FETCH_STATUS, fetchStatus);
//        sendBroadcast(intent);
//    }
//
//    protected void complete(FetchStatus fetchStatus) {
//        Intent intent = new Intent();
//        intent.setAction(SyncStatusBroadcastReceiver.ACTION_SYNC_STATUS);
//        intent.putExtra(SyncStatusBroadcastReceiver.EXTRA_FETCH_STATUS, fetchStatus);
//        intent.putExtra(SyncStatusBroadcastReceiver.EXTRA_COMPLETE_STATUS, true);
//
//        sendBroadcast(intent);
//
//        //sync time not update if sync is fail
//        if (!fetchStatus.equals(FetchStatus.noConnection) && !fetchStatus.equals(FetchStatus.fetchedFailed)) {
//            ECSyncHelper ecSyncUpdater = ECSyncHelper.getInstance(context);
//            ecSyncUpdater.updateLastCheckTimeStamp(new Date().getTime());
//
//            if (CoreLibrary.getInstance().getSyncConfiguration().validateUserAssignments()) {
//                validateAssignmentHelper.validateUserAssignment();
//            }
//        }
//    }
//
//    protected void updateProgress(@IntRange(from = 0) int progress, @IntRange(from = 1) int total) {
//        FetchStatus uploadProgressStatus = FetchStatus.fetchProgress;
//        uploadProgressStatus.setDisplayValue(String.format(getString(R.string.sync_upload_progress_float), (progress * 100) / total));
//        sendSyncStatusBroadcastMessage(uploadProgressStatus);
//    }
//
//    protected Pair<Long, Long> getMinMaxServerVersions(JSONObject jsonObject) {
//        final String EVENTS = "events";
//        final String SERVER_VERSION = "serverVersion";
//        try {
//            if (jsonObject != null && jsonObject.has(EVENTS)) {
//                JSONArray events = jsonObject.getJSONArray(EVENTS);
//
//                long maxServerVersion = Long.MIN_VALUE;
//                long minServerVersion = Long.MAX_VALUE;
//
//                for (int i = 0; i < events.length(); i++) {
//                    Object o = events.get(i);
//                    if (o instanceof JSONObject) {
//                        JSONObject jo = (JSONObject) o;
//                        if (jo.has(SERVER_VERSION)) {
//                            long serverVersion = jo.getLong(SERVER_VERSION);
//                            if (serverVersion > maxServerVersion) {
//                                maxServerVersion = serverVersion;
//                            }
//
//                            if (serverVersion < minServerVersion) {
//                                minServerVersion = serverVersion;
//                            }
//                        }
//                    }
//                }
//                return Pair.create(minServerVersion, maxServerVersion);
//            }
//        } catch (Exception e) {
//            Timber.tag("Reveal Exception").w(e);
//        }
//        return Pair.create(0L, 0L);
//    }
//
//    protected int fetchNumberOfEvents(JSONObject jsonObject) {
//        int count = -1;
//        final String NO_OF_EVENTS = "no_of_events";
//        try {
//            if (jsonObject != null && jsonObject.has(NO_OF_EVENTS)) {
//                count = jsonObject.getInt(NO_OF_EVENTS);
//            }
//        } catch (JSONException e) {
//            Timber.tag("Reveal Exception").w(e);
//        }
//        return count;
//    }
//
//    protected void sendSyncProgressBroadcast(int eventCount) {
//        fetchedRecords = fetchedRecords + eventCount;
//        SyncProgress syncProgress = new SyncProgress();
//        syncProgress.setSyncEntity(SyncEntity.EVENTS);
//        syncProgress.setTotalRecords(totalRecords);
//        syncProgress.setPercentageSynced(Utils.calculatePercentage(totalRecords, fetchedRecords));
//        Intent intent = new Intent();
//        intent.setAction(AllConstants.SyncProgressConstants.ACTION_SYNC_PROGRESS);
//        intent.putExtra(AllConstants.SyncProgressConstants.SYNC_PROGRESS_DATA, syncProgress);
//        LocalBroadcastManager.getInstance(context).sendBroadcast(intent);
//    }
//
//    public int getEventPullLimit() {
//        return EVENT_PULL_LIMIT;
//    }
//
//    public HTTPAgent getHttpAgent() {
//        return httpAgent;
//    }
//
//    public Context getContext() {
//        return this.context;
//    }
//
//    @NonNull
//    protected String getFormattedBaseUrl() {
//        String baseUrl = CoreLibrary.getInstance().context().
//                configuration().dristhiBaseURL();
//        if (baseUrl.endsWith("/")) {
//            baseUrl = baseUrl.substring(0, baseUrl.lastIndexOf("/"));
//        }
//        return baseUrl;
//    }
//
//}
