package org.smartregister.sync.intent;

import android.content.Intent;

import org.smartregister.reveal.sync.ActivityProgressSyncHelper;
import org.smartregister.sync.helper.TaskServiceHelper;

import timber.log.Timber;

public class SyncTaskIntentService extends BaseSyncIntentService {
    private static final String TAG = "SyncTaskIntentService";
    private TaskServiceHelper taskServiceHelper;

    public SyncTaskIntentService() {
        super(TAG);
    }

    public SyncTaskIntentService(TaskServiceHelper taskServiceHelper) {
        super(TAG);
        this.taskServiceHelper = taskServiceHelper;
    }


    @Override
    protected void onHandleIntent(Intent intent) {
        if (taskServiceHelper == null) {
            taskServiceHelper = TaskServiceHelper.getInstance();
        }
        super.onHandleIntent(intent);
        taskServiceHelper.syncTasks();
        syncActivityProgress();
    }

    /**
     * ActivityProgress is derived from tasks, so it syncs after the task sync (recompute, push,
     * then pull). A failure here must not fail the task sync.
     */
    private void syncActivityProgress() {
        try {
            ActivityProgressSyncHelper.getInstance().sync();
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Activity progress sync failed");
        }
    }

    /**
     * Entry point for WorkManager workers. Runs the task sync synchronously on the
     * caller's (worker) thread without the {@link android.app.IntentService} lifecycle
     * or a background {@code startService()}.
     *
     * @param appContext the application context provided by the Worker
     */
    public void runTaskSync(@androidx.annotation.NonNull android.content.Context appContext) {
        if (getBaseContext() == null) {
            attachBaseContext(appContext);
        }
        onHandleIntent(new Intent());
    }

}