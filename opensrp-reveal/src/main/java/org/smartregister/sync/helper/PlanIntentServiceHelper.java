package org.smartregister.sync.helper;

import static org.smartregister.AllConstants.COUNT;
import static org.smartregister.AllConstants.PerformanceMonitoring.ACTION;
import static org.smartregister.AllConstants.PerformanceMonitoring.FETCH;
import static org.smartregister.AllConstants.PerformanceMonitoring.PLAN_SYNC;
import static org.smartregister.AllConstants.PerformanceMonitoring.TEAM;
import static org.smartregister.reveal.api.RevealService.SYNC_PLANS_URL;
import static org.smartregister.util.PerformanceMonitoringUtils.addAttribute;
import static org.smartregister.util.PerformanceMonitoringUtils.initTrace;
import static org.smartregister.util.PerformanceMonitoringUtils.startTrace;
import static org.smartregister.util.PerformanceMonitoringUtils.stopTrace;

import android.content.Context;
import android.util.Log;

import com.google.firebase.perf.metrics.Trace;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.text.MessageFormat;
import java.util.Arrays;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.AllConstants;
import org.smartregister.CoreLibrary;
import org.smartregister.domain.FetchStatus;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.domain.Response;
import org.smartregister.domain.SyncEntity;
import org.smartregister.domain.SyncProgress;
import org.smartregister.dto.UserAssignmentDTO;
import org.smartregister.exception.NoHttpResponseException;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.PlanDefinitionRepository;
import org.smartregister.reveal.api.RevealService;
import org.smartregister.reveal.util.FirebaseLogger;
import org.smartregister.service.HTTPAgent;
import org.smartregister.util.DateTimeTypeConverter;
import org.smartregister.util.DateTypeConverter;
import org.smartregister.util.Utils;
import timber.log.Timber;

/**
 * Created by Vincent Karuri on 08/05/2019
 */
public class PlanIntentServiceHelper extends BaseHelper {


    private final PlanDefinitionRepository planDefinitionRepository;

    private final AllSharedPreferences allSharedPreferences;

    protected static Gson gson = new GsonBuilder()
            .registerTypeAdapter(DateTime.class, new DateTimeTypeConverter("yyyy-MM-dd"))
            .registerTypeAdapter(LocalDate.class, new DateTypeConverter())
            .disableHtmlEscaping()
            .create();

    protected final Context context;

    protected static PlanIntentServiceHelper instance;

    public static final String PLAN_LAST_SYNC_DATE = "plan_last_sync_date";

    private long totalRecords;

    private SyncProgress syncProgress;

    private Trace planSyncTrace;

    public static PlanIntentServiceHelper getInstance() {
        if (instance == null) {
            instance = new PlanIntentServiceHelper(CoreLibrary.getInstance().context().getPlanDefinitionRepository());
        }
        return instance;
    }

    private PlanIntentServiceHelper(PlanDefinitionRepository planRepository) {
        this.context = CoreLibrary.getInstance().context().applicationContext();
        this.planDefinitionRepository = planRepository;
        this.planSyncTrace = initTrace(PLAN_SYNC);
        this.allSharedPreferences = CoreLibrary.getInstance().context().allSharedPreferences();
    }

    public void syncPlans() {
        syncProgress = new SyncProgress();
        syncProgress.setSyncEntity(SyncEntity.PLANS);
        syncProgress.setTotalRecords(totalRecords);

        int batchFetchCount = batchFetchPlansFromServer(true);

        syncProgress.setPercentageSynced(Utils.calculatePercentage(totalRecords, batchFetchCount));
        sendSyncProgressBroadcast(syncProgress, context);
    }

    private int batchFetchPlansFromServer(boolean returnCount) {
        int batchFetchCount = 0;
        try {
            long serverVersion = 0;
            try {
                Log.d("SYNC_TRACE_RVL", "Plan sync trying" + System.currentTimeMillis());

                serverVersion = Long.parseLong(allSharedPreferences.getPreference(PLAN_LAST_SYNC_DATE));
            } catch (NumberFormatException e) {
                Timber.tag("Reveal Exception").w(e, "EXCEPTION %s", e.toString());
                Log.d("SYNC_TRACE_RVL", "Plan sync failed" + System.currentTimeMillis());

            }
            if (serverVersion > 0) {
                serverVersion += 1;
            }
            // fetch and save plans
            Long maxServerVersion = 0l;


            String organizationIds = allSharedPreferences.getPreference(AllConstants.ORGANIZATION_IDS);
            if (returnCount) {
                try {
                    String baseUrl = CoreLibrary.getInstance().context().configuration().dristhiBaseURL();
                    if (baseUrl.endsWith("/")) {
                        baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
                    }
                    Response<String> resp = getHttpAgent().fetch(baseUrl + RevealService.USER_ASSIGNMENT_URL);
                    if (resp != null && !resp.isFailure() && StringUtils.isNotBlank(resp.payload())) {
                        UserAssignmentDTO userAssignment = gson.fromJson(resp.payload(), UserAssignmentDTO.class);
                        if (userAssignment != null && userAssignment.getOrganizationIds() != null && !userAssignment.getOrganizationIds().isEmpty()) {
                            String refreshedOrgIds = StringUtils.join(userAssignment.getOrganizationIds(), ",");
                            if (!refreshedOrgIds.equals(organizationIds)) {
                                serverVersion = 0;
                                allSharedPreferences.savePreference(PLAN_LAST_SYNC_DATE, "0");
                                organizationIds = refreshedOrgIds;
                                allSharedPreferences.savePreference(AllConstants.ORGANIZATION_IDS, organizationIds);
                            }
                        }
                    }
                } catch (Exception ex) {
                    Log.d("SYNC_TRACE_RVL", "Plan sync failed" + System.currentTimeMillis());

                    Timber.tag("Reveal Exception").w(ex, "Failed to refresh organization IDs from user-assignment");
                }
            }

            if (returnCount && planDefinitionRepository.findAllPlanDefinitions().size() < 2 && serverVersion > 0) {
                serverVersion = 0;
                allSharedPreferences.savePreference(PLAN_LAST_SYNC_DATE, "0");
            }

            startPlanTrace(FETCH);
            Log.d("SYNC_TRACE_RVL", "[SERVER_SYNC_PLAN] Requesting plans with serverVersion=" + serverVersion);

            String plansResponse = fetchPlans(Arrays.asList(organizationIds.split(",")), serverVersion, returnCount);
            List<PlanDefinition> plans = gson.fromJson(plansResponse, new TypeToken<List<PlanDefinition>>() {
            }.getType());

            addAttribute(planSyncTrace, COUNT, String.valueOf(plans.size()));
            stopTrace(planSyncTrace);
            for (PlanDefinition plan : plans) {
                try {
                    planDefinitionRepository.addOrUpdate(plan);
                } catch (Exception e) {
                    Timber.tag("Reveal Exception").w(e, "EXCEPTION %s", e.toString());
                }
            }
            // update most recent server version
            if (!Utils.isEmptyCollection(plans)) {
                batchFetchCount = plans.size();
                long maxVer = getPlanDefinitionMaxServerVersion(plans, maxServerVersion);
                allSharedPreferences.savePreference(PLAN_LAST_SYNC_DATE, String.valueOf(maxVer));
                Log.d("SYNC_TRACE_RVL", "[SERVER_SYNC_PLAN] Received " + plans.size() + " plans from server. Saved maxServerVersion=" + maxVer);

                syncProgress.setPercentageSynced(Utils.calculatePercentage(totalRecords, batchFetchCount));
                sendSyncProgressBroadcast(syncProgress, context);
                // retry fetch since there were items synced from the server
                batchFetchPlansFromServer(false);
            } else {
                Log.d("SYNC_TRACE_RVL", "[SERVER_SYNC_PLAN] Received 0 new plans from server.");
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "EXCEPTION %s", e.toString());
        }

        return batchFetchCount;
    }

    private void startPlanTrace(String action) {
        String providerId = allSharedPreferences.fetchRegisteredANM();
        String team = allSharedPreferences.fetchDefaultTeam(providerId);
        addAttribute(planSyncTrace, TEAM, team);
        addAttribute(planSyncTrace, ACTION, action);
        startTrace(planSyncTrace);
    }

    private String fetchPlans(List<String> organizationIds, long serverVersion, boolean returnCount)
            throws Exception {
        HTTPAgent httpAgent = getHttpAgent();
        String baseUrl = CoreLibrary.getInstance().context().configuration().dristhiBaseURL();
        String endString = "/";
        if (baseUrl.endsWith(endString)) {
            baseUrl = baseUrl.substring(0, baseUrl.lastIndexOf(endString));
        }

        JSONObject request = new JSONObject();
        if (!organizationIds.isEmpty()) {
            request.put("organizations", new JSONArray(organizationIds));
        }
        request.put("serverVersion", serverVersion);

//        if (httpAgent == null) {
//            context.sendBroadcast(Utils.completeSync(FetchStatus.noConnection));
//            throw new IllegalArgumentException(SYNC_PLANS_URL + " http agent is null");
//        }

        if (httpAgent == null) {
            // REMOVED: context.sendBroadcast(Utils.completeSync(FetchStatus.noConnection));
            // Firing completeSync() here clears isSyncInProgress and triggers onSyncComplete()
            // for every listener while Locations/Tasks may still be running. doSync()'s own
            // try/catch already handles this failure — let the pipeline's true terminal point
            // decide when sync is actually complete.
            throw new IllegalArgumentException(SYNC_PLANS_URL + " http agent is null");
        }

        Response resp = httpAgent.post(
                MessageFormat.format("{0}{1}",
                        baseUrl,
                        SYNC_PLANS_URL),
                request.toString());

//        if (resp.isFailure()) {
//            context.sendBroadcast(Utils.completeSync(FetchStatus.nothingFetched));
//            FirebaseLogger.logApiFailures(request.toString(), resp);
//            throw new NoHttpResponseException(SYNC_PLANS_URL + " did not return any data");
//        }
        if (resp.isFailure()) {
            // REMOVED: context.sendBroadcast(Utils.completeSync(FetchStatus.nothingFetched));
            FirebaseLogger.logApiFailures(request.toString(), resp);
            throw new NoHttpResponseException(SYNC_PLANS_URL + " did not return any data");
        }
        if (returnCount) {
            totalRecords = resp.getTotalRecords();
        }
        return resp.payload().toString();
    }



    private long getPlanDefinitionMaxServerVersion(List<PlanDefinition> planDefinitions, long maxServerVersion) {
        for (PlanDefinition planDefinition : planDefinitions) {
            long serverVersion = planDefinition.getServerVersion();
            if (serverVersion > maxServerVersion) {
                maxServerVersion = serverVersion;
            }
        }
        return maxServerVersion;
    }

    private HTTPAgent getHttpAgent() {
        return CoreLibrary.getInstance().context().getHttpAgent();
    }
}
