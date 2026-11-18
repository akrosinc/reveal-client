package org.smartregister.reveal.template;

import static org.smartregister.reveal.util.Constants.BusinessStatus.IN_PROGRESS;
import static org.smartregister.reveal.util.Constants.BusinessStatus.NOT_VISITED;

import androidx.annotation.Nullable;

import org.joda.time.DateTime;
import org.smartregister.domain.Event;
import org.smartregister.domain.Obs;
import org.smartregister.domain.Task;
import org.smartregister.repository.BaseRepository;
import org.smartregister.repository.TaskRepository;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.util.Constants;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.util.JsonFormUtils;

import java.util.Set;

import timber.log.Timber;

/**
 * The single owner of task state for forms completed in {@link FormRecyclerFormActivity}.
 *
 * <p>Runs after {@link TemplateEventSaver} has stored the event. Nothing else updates these tasks:
 * {@code RevealClientProcessor.updateTask} skips events carrying the
 * {@link Constants.Properties#TASK_MANAGED_BY} marker.</p>
 *
 * <p>Rules, applied to the task referenced by the event's {@code taskIdentifier}:</p>
 * <ul>
 *   <li>{@link Mode#EDIT} ("Edit details"): status, business status and limitCounter are left
 *       unchanged; only {@code lastModified}, sync status and server version are bumped.</li>
 *   <li>{@link Mode#CAPTURE} ("Capture details") on a task with a limitCounter: decrement it; In
 *       Progress while it is above 0, Complete when it reaches 0.</li>
 *   <li>{@link Mode#CAPTURE} on a child task without a limit: Complete in a single pass.</li>
 *   <li>{@link Mode#CAPTURE} on a parent task without a limit: status from the form's
 *       business-status field, or derived from its child tasks.</li>
 * </ul>
 *
 * <p>Must be called on a background thread.</p>
 */
public class TemplateTaskUpdater {

    /** Whether a save is a new capture (a pass) or a correction of an existing capture. */
    public enum Mode { CAPTURE, EDIT }

    private static final String TAG = "TemplateTaskUpdater";
    private static final String FIELD_BUSINESS_STATUS = "business_status";

    private final TaskRepository taskRepository;

    public TemplateTaskUpdater() {
        this.taskRepository = RevealApplication.getInstance().getTaskRepository();
    }

    /** @return {@code true} when the task carries a {@code limitCounter}. */
    public static boolean hasLimitCounter(@Nullable Task task) {
        return task != null
                && task.getDetails() != null
                && task.getDetails().getLimitCounter() != null;
    }

    /**
     * Applies the task rules for a saved event.
     *
     * @param event               the event just stored by {@link TemplateEventSaver}
     * @param mode                capture or edit
     * @param formJson            the completed form JSON (used for the parent business-status field)
     * @param businessStatusField the parent form's business-status field key, or {@code null}
     */
    public void onEventSaved(Event event, Mode mode, String formJson,
                             @Nullable String businessStatusField) {
        String taskId = event.getDetails() == null ? null
                : event.getDetails().get(Constants.Properties.TASK_IDENTIFIER);
        Task task = taskId == null ? null : taskRepository.getTaskByIdentifier(taskId);
        if (task == null
                || task.getStatus() == Task.TaskStatus.CANCELLED
                || task.getStatus() == Task.TaskStatus.ARCHIVED) {
            Timber.tag(TAG).w("onEventSaved: no active task for id=%s, nothing updated", taskId);
            return;
        }

        if (mode == Mode.EDIT) {
            Timber.tag(TAG).i("onEventSaved: edit of task %s, status left as %s",
                    taskId, task.getBusinessStatus());
        } else if (hasLimitCounter(task)) {
            applyLimitCounter(task);
            closePass(task);
        } else if (task.getParentTaskId() != null) {
            String businessStatus = obsValue(event, FIELD_BUSINESS_STATUS);
            task.setBusinessStatus(businessStatus != null
                    ? businessStatus : Constants.BusinessStatus.COMPLETE);
            task.setStatus(Task.TaskStatus.COMPLETED);
        } else {
            task.setBusinessStatus(parentBusinessStatus(task, formJson, businessStatusField));
            task.setStatus(Task.TaskStatus.COMPLETED);
        }

        markForSync(task);
        taskRepository.addOrUpdate(task, false);
        Timber.tag(TAG).i("onEventSaved: task %s (%s) → status=%s, businessStatus=%s, limitCounter=%s",
                taskId, mode, task.getStatus(), task.getBusinessStatus(),
                hasLimitCounter(task) ? task.getDetails().getLimitCounter() : null);
    }

    /**
     * Children of {@code parentTaskId} that belong to the parent's current, still-open pass
     * (no {@code pass} stamped). Children of earlier passes are history and are excluded.
     */
    public static Set<Task> currentPassChildren(TaskRepository repository, String parentTaskId) {
        Set<Task> children = repository.getTasksByParentId(parentTaskId,
                PreferencesUtil.getInstance().getCurrentPlanId());
        children.removeIf(t -> t.getDetails() != null && t.getDetails().getPass() != null);
        return children;
    }

    /**
     * Closes the pass just captured: stamps every current-pass child with the pass number, so the
     * next pass starts with no children (new ones are generated, or provided by the server, unstamped).
     * The pass number is the parent's capture count, which already includes the event just saved.
     */
    private void closePass(Task parent) {
        Set<Task> children = currentPassChildren(taskRepository, parent.getIdentifier());
        if (children.isEmpty()) {
            return;
        }
        int pass = RevealApplication.getInstance().getContext().getEventClientRepository()
                .getEventsByTaskIdentifier(parent.getIdentifier()).size();
        for (Task child : children) {
            if (child.getDetails() == null) {
                child.setDetails(new Task.Details());
            }
            child.getDetails().setPass(pass);
            markForSync(child);
            taskRepository.addOrUpdate(child, false);
        }
        Timber.tag(TAG).i("closePass: stamped %d child task(s) of %s with pass %d",
                children.size(), parent.getIdentifier(), pass);
    }

    /** One completed pass: decrement the counter; Complete at 0, otherwise In Progress. */
    private void applyLimitCounter(Task task) {
        Task.Details details = task.getDetails();
        int remaining = Math.max(0, details.getLimitCounter() - 1);
        details.setLimitCounter(remaining);
        if (remaining == 0) {
            task.setBusinessStatus(Constants.BusinessStatus.COMPLETE);
            task.setStatus(Task.TaskStatus.COMPLETED);
        } else {
            task.setBusinessStatus(IN_PROGRESS);
            task.setStatus(Task.TaskStatus.IN_PROGRESS);
        }
    }

    /**
     * Business status for a parent task without a limit: the form's business-status field if it
     * holds a final value, otherwise Complete when all children are Complete (or there are none)
     * and In Progress when some are still open.
     */
    private String parentBusinessStatus(Task parent, String formJson,
                                        @Nullable String businessStatusField) {
        String status = businessStatusField == null ? null
                : JsonFormUtils.getFieldValue(formJson, businessStatusField);
        if (status != null && !status.isEmpty()
                && !NOT_VISITED.equals(status) && !IN_PROGRESS.equals(status)) {
            return status;
        }
        Set<Task> children = currentPassChildren(taskRepository, parent.getIdentifier());
        boolean allDone = children.stream()
                .allMatch(t -> Constants.BusinessStatus.COMPLETE.equals(t.getBusinessStatus()));
        return allDone ? Constants.BusinessStatus.COMPLETE : IN_PROGRESS;
    }

    /**
     * Refreshes {@code lastModified}, queues the task for sync and bumps the local server version.
     * A task still in Created stays Created so the server receives it as new. The server
     * regenerates {@code serverVersion} from its own sequence when the task is pushed.
     */
    private void markForSync(Task task) {
        task.setLastModified(DateTime.now());
        if (BaseRepository.TYPE_Synced.equals(task.getSyncStatus())) {
            task.setSyncStatus(BaseRepository.TYPE_Unsynced);
        }
        task.setServerVersion(System.currentTimeMillis());
    }

    @Nullable
    private static String obsValue(Event event, String field) {
        Obs obs = event.findObs(null, false, field);
        return obs == null || obs.getValue() == null ? null : obs.getValue().toString();
    }
}
