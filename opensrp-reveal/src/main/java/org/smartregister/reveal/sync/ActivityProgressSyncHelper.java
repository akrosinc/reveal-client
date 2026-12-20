package org.smartregister.reveal.sync;

import static org.smartregister.reveal.api.RevealService.ADD_ACTIVITY_PROGRESS_URL;
import static org.smartregister.reveal.api.RevealService.SYNC_ACTIVITY_PROGRESS_URL;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.AllConstants;
import org.smartregister.CoreLibrary;
import org.smartregister.domain.Response;
import org.smartregister.domain.SyncEntity;
import org.smartregister.domain.SyncProgress;
import org.smartregister.sync.helper.BaseHelper;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.model.ActivityProgress;
import org.smartregister.reveal.repository.ActivityProgressRepository;
import org.smartregister.reveal.util.FirebaseLogger;
import org.smartregister.service.HTTPAgent;
import org.smartregister.util.Utils;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Set;

import timber.log.Timber;

/**
 * Syncs {@link ActivityProgress} rows with the server. Order is recompute, push, then pull:
 * pushing first means the server has this device's rows before the pull, so the pull does not
 * overwrite a local change. The pull skips any local row that is still unsynced.
 *
 * <p>Scope is resolved server side from the user's plan assignments; the client only sends the
 * plans and a server-version cursor. Race handling between devices is not done (last write wins).</p>
 */
public class ActivityProgressSyncHelper extends BaseHelper {

    private static final String TAG = "ActivityProgress";

    public static final String ACTIVITY_PROGRESS_LAST_SYNC_DATE = "ACTIVITY_PROGRESS_LAST_SYNC_DATE";

    private static final Type ROW_LIST_TYPE = new TypeToken<List<ActivityProgress>>() {
    }.getType();

    private static ActivityProgressSyncHelper instance;

    private final Gson gson = new Gson();

    public static synchronized ActivityProgressSyncHelper getInstance() {
        if (instance == null) {
            instance = new ActivityProgressSyncHelper();
        }
        return instance;
    }

    private ActivityProgressRepository repository() {
        return RevealApplication.getInstance().getActivityProgressRepository();
    }

    /** Recompute from tasks, push local changes, then pull server changes. */
    public void sync() {
        try {
            broadcastProgress(0);
            repository().recomputeAll();
            broadcastProgress(33);
            push();
            broadcastProgress(66);
            pull();
        } finally {
            // Always finish at 100 so a failed step cannot leave the overall sync bar stuck.
            broadcastProgress(100);
        }
    }

    private void broadcastProgress(int percentage) {
        SyncProgress syncProgress = new SyncProgress();
        syncProgress.setSyncEntity(SyncEntity.ACTIVITY_PROGRESS);
        syncProgress.setPercentageSynced(percentage);
        sendSyncProgressBroadcast(syncProgress, CoreLibrary.getInstance().context().applicationContext());
    }

    void push() {
        try {
            List<ActivityProgress> rows = repository().getUnsynced();
            if (rows.isEmpty()) {
                return;
            }
            HTTPAgent httpAgent = CoreLibrary.getInstance().context().getHttpAgent();
            String payload = gson.toJson(rows);
            Response<String> response = httpAgent.postWithJsonResponse(
                    baseUrl() + ADD_ACTIVITY_PROGRESS_URL, payload);

            if (response.isFailure()) {
                Timber.tag(TAG).w("Push failed: %s", response.payload());
                FirebaseLogger.logApiFailures(payload, response);
                return;
            }

            // The server returns the rows it accepted, with the server version it assigned.
            List<ActivityProgress> accepted = gson.fromJson(response.payload(), ROW_LIST_TYPE);
            if (accepted == null) {
                return;
            }
            for (ActivityProgress row : accepted) {
                if (row.getPlanIdentifier() != null && row.getLocationIdentifier() != null) {
                    repository().markSynced(row.getPlanIdentifier(), row.getLocationIdentifier(),
                            row.getServerVersion());
                }
            }
            Timber.tag(TAG).i("Pushed %d row(s), %d accepted", rows.size(), accepted.size());
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Error pushing activity progress");
        }
    }

    void pull() {
        try {
            Set<String> plans = CoreLibrary.getInstance().context().getPlanDefinitionRepository()
                    .findAllPlanDefinitionIds();
            if (plans == null || plans.isEmpty()) {
                return;
            }
            HTTPAgent httpAgent = CoreLibrary.getInstance().context().getHttpAgent();
            AllSharedPreferences preferences = CoreLibrary.getInstance().context().allSharedPreferences();

            long cursor = 0;
            try {
                cursor = Long.parseLong(preferences.getPreference(ACTIVITY_PROGRESS_LAST_SYNC_DATE));
            } catch (NumberFormatException e) {
                // first sync: no cursor yet
            }

            while (true) {
                JSONObject request = new JSONObject();
                request.put("plan", new JSONArray(plans));
                // The server returns rows with serverVersion >= the value sent, so ask for the
                // next one to avoid refetching the last row.
                request.put("serverVersion", cursor > 0 ? cursor + 1 : 0);
                request.put(AllConstants.RETURN_COUNT, false);

                Response resp = httpAgent.post(baseUrl() + SYNC_ACTIVITY_PROGRESS_URL, request.toString());
                if (resp.isFailure()) {
                    Timber.tag(TAG).w("Pull failed");
                    FirebaseLogger.logApiFailures(request.toString(), resp);
                    return;
                }

                List<ActivityProgress> rows = gson.fromJson(resp.payload().toString(), ROW_LIST_TYPE);
                if (Utils.isEmptyCollection(rows)) {
                    return;
                }

                long max = cursor;
                int saved = 0;
                for (ActivityProgress row : rows) {
                    if (repository().saveFromServer(row)) {
                        saved++;
                    }
                    if (row.getServerVersion() != null && row.getServerVersion() > max) {
                        max = row.getServerVersion();
                    }
                }
                Timber.tag(TAG).i("Pulled %d row(s), saved %d", rows.size(), saved);

                if (max <= cursor) {
                    return; // no forward progress; stop rather than loop forever
                }
                cursor = max;
                preferences.savePreference(ACTIVITY_PROGRESS_LAST_SYNC_DATE, String.valueOf(cursor));
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Error pulling activity progress");
        }
    }

    private String baseUrl() {
        String baseUrl = CoreLibrary.getInstance().context().configuration().dristhiBaseURL();
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.lastIndexOf("/"));
        }
        return baseUrl;
    }
}
