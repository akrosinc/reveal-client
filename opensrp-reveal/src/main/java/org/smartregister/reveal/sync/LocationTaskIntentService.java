package org.smartregister.reveal.sync;

import android.app.IntentService;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import org.smartregister.domain.FetchStatus;
import org.smartregister.domain.Location;
import org.smartregister.domain.Task;
import org.smartregister.reveal.job.RevealWorkScheduler;
import org.smartregister.reveal.job.SyncWorker;
import org.smartregister.receiver.SyncStatusBroadcastReceiver;
import org.smartregister.repository.TaskRepository;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.job.RevealSyncSettingsWorker;
import org.smartregister.reveal.util.AppExecutors;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.reveal.util.Utils;
import org.smartregister.sync.helper.DataIntentServiceHelper;
import org.smartregister.sync.helper.LocationServiceHelper;
import org.smartregister.sync.helper.PlanIntentServiceHelper;
import org.smartregister.sync.helper.TaskServiceHelper;
import org.smartregister.util.NetworkUtils;
import org.smartregister.util.SyncUtils;

import java.util.List;

import timber.log.Timber;

import static org.smartregister.reveal.util.Constants.Action.STRUCTURE_TASK_SYNCED;
import static org.smartregister.reveal.util.FamilyConstants.TABLE_NAME.FAMILY_MEMBER;

public class LocationTaskIntentService extends IntentService {

    private static final String TAG = "LocationTaskIntentService";

    private SyncUtils syncUtils;

    public LocationTaskIntentService() {
        super(TAG);
    }

    @Override
    protected void onHandleIntent(@Nullable Intent intent) {
        if (!NetworkUtils.isNetworkAvailable()) {
            sendSyncStatusBroadcastMessage(FetchStatus.noConnection);
            return;
        }
        if (!syncUtils.verifyAuthorization()) {
            try {
                syncUtils.logoutUser();
            } catch (Exception e) {
                Timber.tag("Reveal Exception").w(e);
            }
            return;

        }
        sendSyncStatusBroadcastMessage(FetchStatus.fetchStarted);

        doSync();

        (new AppExecutors()).mainThread().execute(new Runnable() {
            @Override
            public void run() {
                RevealWorkScheduler.scheduleJobImmediately(RevealSyncSettingsWorker.TAG);
            }
        });
    }

    private void sendSyncStatusBroadcastMessage(FetchStatus fetchStatus) {
        Intent intent = new Intent();
        intent.setAction(SyncStatusBroadcastReceiver.ACTION_SYNC_STATUS);
        intent.putExtra(SyncStatusBroadcastReceiver.EXTRA_FETCH_STATUS, fetchStatus);
        sendBroadcast(intent);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        syncUtils = new SyncUtils(getBaseContext());
        return super.onStartCommand(intent, flags, startId);
    }

    /**
     * Entry point for WorkManager workers. Runs the location/task sync synchronously
     * on the caller's (worker) thread without the {@link android.app.IntentService}
     * lifecycle or a background {@code startService()}. Initializes {@code syncUtils}
     * the same way {@link #onStartCommand} did.
     *
     * @param appContext the application context provided by the Worker
     */
    public void runLocationTaskSync(@NonNull Context appContext) {
        if (getBaseContext() == null) {
            attachBaseContext(appContext);
        }
        syncUtils = new SyncUtils(appContext);
        onHandleIntent(new Intent());
    }

    @VisibleForTesting
    protected void doSync() {
        Log.d("SYNC_TRACE_RVL", "LOCATION_TASK_DOSYNC_START t=" + System.currentTimeMillis());
        sendSyncStatusBroadcastMessage(FetchStatus.fetchStarted);
        LocationServiceHelper locationServiceHelper = new LocationServiceHelper(
                RevealApplication.getInstance().getLocationRepository(),
                RevealApplication.getInstance().getStructureRepository());
        TaskServiceHelper taskServiceHelper = TaskServiceHelper.getInstance();
        PlanIntentServiceHelper planServiceHelper = PlanIntentServiceHelper.getInstance();


        List<Location> syncedStructures;
        try {
            Timber.tag(TaskServiceHelper.SYNC_TAG).i("doSync: step 1 locations");
            syncedStructures = locationServiceHelper.fetchLocationsStructures();
            Log.d("SYNC_TRACE_RVL", "LOCATIONS_FETCHED t=" + System.currentTimeMillis()
                    + " count=" + (syncedStructures == null ? 0 : syncedStructures.size()));
            sendSyncStatusBroadcastMessage(FetchStatus.fetchStarted);
            Timber.tag(TaskServiceHelper.SYNC_TAG).i("doSync: step 2 plans");
            planServiceHelper.syncPlans();

            Timber.tag(TaskServiceHelper.SYNC_TAG).i("doSync: step 3 database user config and push");
            DataIntentServiceHelper dataIntentServiceHelper = DataIntentServiceHelper.getInstance();
            dataIntentServiceHelper.getDBUserConfig();
            dataIntentServiceHelper.pushDBToServer();
        } catch (RuntimeException e) {
            // The task pull and the push of created tasks come after these steps and are skipped.
            Timber.tag(TaskServiceHelper.SYNC_TAG).e(e, "doSync stopped before the task sync: created tasks were NOT pushed");
            throw e;
        }

        sendSyncStatusBroadcastMessage(FetchStatus.fetchStarted);
        Timber.tag(TaskServiceHelper.SYNC_TAG).i("doSync: step 4 tasks");
        List<Task> synchedTasks = taskServiceHelper.syncTasks();

        TaskRepository taskRepository = RevealApplication.getInstance().getContext().getTaskRepository();
        taskRepository.updateTaskStructureIdFromStructure(syncedStructures);
        taskRepository.updateTaskStructureIdsFromExistingStructures();
        taskRepository.updateTaskStructureIdsFromExistingClients(FAMILY_MEMBER);

        // ActivityProgress is derived from the tasks pulled above: recompute, push and pull it in
        // every pass. A failure here must not fail the sync.
        Timber.tag(TaskServiceHelper.SYNC_TAG).i("doSync: step 5 activity progress");
        try {
            ActivityProgressSyncHelper.getInstance().sync();
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Activity progress sync failed");
        }

        if (hasChangesInCurrentOperationalArea(syncedStructures, synchedTasks)) {
            Intent intent = new Intent(STRUCTURE_TASK_SYNCED);
            LocalBroadcastManager.getInstance(getApplicationContext()).sendBroadcast(intent);
        }

        if (!org.smartregister.util.Utils.isEmptyCollection(syncedStructures)
                || !org.smartregister.util.Utils.isEmptyCollection(synchedTasks)) {
            doSync();
        }


        new AppExecutors().mainThread().execute(new Runnable() {
            @Override
            public void run() {

                RevealWorkScheduler.scheduleJobImmediately(SyncWorker.TAG);
            }
        });

    }

    /**
     * Checks if there a synched structure or task on the currently opened operational area
     *
     * @param syncedStructures the list of synced structures
     * @param synchedTasks     the list of synced tasks
     * @return true if there is a synched structure or task on the currently opened operational area; otherwise returns false
     */
    private boolean hasChangesInCurrentOperationalArea(List<Location> syncedStructures, List<Task> synchedTasks) {
        Location operationalAreaLocation = Utils.getOperationalAreaLocation(PreferencesUtil.getInstance().getCurrentOperationalArea());
        String operationalAreaLocationId;
        if (operationalAreaLocation == null) {
            return false;
        } else {
            operationalAreaLocationId = operationalAreaLocation.getId();
        }
        if (syncedStructures != null) {
            for (Location structure : syncedStructures) {
                if (operationalAreaLocationId.equals(structure.getProperties().getParentId())) {
                    return true;
                }
            }
        }
        if (synchedTasks != null) {
            for (Task task : synchedTasks) {
                if (operationalAreaLocationId.equals(task.getGroupIdentifier())) {
                    return true;
                }
            }
        }
        return false;
    }


}
