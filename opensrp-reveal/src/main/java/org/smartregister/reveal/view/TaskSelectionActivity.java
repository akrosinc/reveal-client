package org.smartregister.reveal.view;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.gson.reflect.TypeToken;

import org.joda.time.DateTime;
import org.json.JSONObject;
import org.smartregister.domain.Action;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.domain.Task;
import org.smartregister.reveal.R;
import org.smartregister.reveal.adapter.TaskCapturesAdapter;
import org.smartregister.reveal.adapter.TaskSelectionAdapter;
import org.smartregister.reveal.adapter.TaskSelectionOverviewAdapter;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.model.TaskActionGroup;
import org.smartregister.reveal.template.FormRecyclerFormActivity;
import org.smartregister.reveal.util.DeviceTaskCreation;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.sync.helper.TaskServiceHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import timber.log.Timber;

/**
 * Lists the tasks attached to a single clicked location (an upper-level polygon such as an
 * operational area or admin/jurisdiction location) and lets the user pick one to act on.
 *
 * <p>The screen has three levels:</p>
 * <ol>
 *   <li><b>Overview</b> ({@link TaskSelectionOverviewAdapter}) - "Current tasks" (each action's
 *       latest open task), "Completed" and "Actions" (each action with its task count). Tapping an
 *       action card drills into its task list.</li>
 *   <li><b>Action task list</b> ({@link TaskSelectionAdapter}) - every task for the chosen action.</li>
 *   <li><b>Task view</b> ({@link TaskCapturesAdapter}) - opened by tapping any task. Shows its
 *       status, remaining limit and previous captures, with "Capture details" (new pass, blank
 *       form) and "Edit details" per capture (correction, not a pass).</li>
 * </ol>
 * <p>Back steps up one level at a time.</p>
 *
 * <p>Launched for a result from {@link ListTasksActivity} via the Activity Result API. On
 * selection it returns the chosen task's identifier in {@link #EXTRA_SELECTED_TASK_IDENTIFIER};
 * the caller resolves it back to the full {@link Task} and routes it into the form flow
 * (openFormByJson).</p>
 *
 * <p>The task list is NOT passed in the intent (it can be large enough to overflow the Binder
 * transaction limit). Instead the caller stages it in the {@code intent_data} table and passes
 * the row's primary key via {@link #EXTRA_INTENT_DATA_ID}; this screen reads and then removes that
 * row.</p>
 */
public class TaskSelectionActivity extends AppCompatActivity {

    private static final String EXTRA_INTENT_DATA_ID = "org.smartregister.reveal.EXTRA_INTENT_DATA_ID";

    private static final String EXTRA_LOCATION_NAME = "org.smartregister.reveal.EXTRA_LOCATION_NAME";

    private static final String EXTRA_LOCATION_ID = "org.smartregister.reveal.EXTRA_LOCATION_ID";

    public static final String EXTRA_SELECTED_TASK_IDENTIFIER =
            "org.smartregister.reveal.EXTRA_SELECTED_TASK_IDENTIFIER";

    /** Result extra: the identifier of the plan action the user wants to create a task for. */
    public static final String EXTRA_CREATE_ACTION_ID =
            "org.smartregister.reveal.EXTRA_CREATE_ACTION_ID";

    private MaterialToolbar toolbar;
    private RecyclerView recyclerView;
    private View emptyStateView;

    private TaskSelectionOverviewAdapter overviewAdapter;
    private TaskSelectionAdapter actionTasksAdapter;
    private TaskCapturesAdapter capturesAdapter;

    private List<TaskActionGroup> groups = new ArrayList<>();

    /** Plan actions the user may create a task for at this location (permission CREATE_TASK). */
    private List<Action> creatableActions = new ArrayList<>();

    /** The three levels of this screen. */
    private enum Level { OVERVIEW, ACTION_TASKS, TASK_VIEW }

    private Level level = Level.OVERVIEW;
    /** Level to return to when backing out of the task view. */
    private Level levelBeforeTaskView = Level.OVERVIEW;
    /** The action currently drilled into, so back from the task view can re-show its list. */
    @Nullable
    private TaskActionGroup currentGroup;

    /** Name of the clicked location; shown as the overview toolbar title when present. */
    @Nullable
    private String locationName;

    /**
     * Builds an intent to open the screen. The tasks themselves must already be staged in the
     * {@code intent_data} table; only the staging row id is carried here. {@code locationName} is
     * the clicked location's display name, shown as the screen title.
     */
    public static Intent newIntent(@NonNull Context context, @NonNull String intentDataId,
                                   @Nullable String locationName, @Nullable String locationId) {
        Intent intent = new Intent(context, TaskSelectionActivity.class);
        intent.putExtra(EXTRA_INTENT_DATA_ID, intentDataId);
        intent.putExtra(EXTRA_LOCATION_NAME, locationName);
        intent.putExtra(EXTRA_LOCATION_ID, locationId);
        return intent;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_task_selection);

        toolbar = findViewById(R.id.task_selection_toolbar);
        toolbar.setNavigationOnClickListener(v -> onBackNavigation());

        emptyStateView = findViewById(R.id.task_selection_empty);

        recyclerView = findViewById(R.id.task_selection_recycler);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        overviewAdapter = new TaskSelectionOverviewAdapter(new TaskSelectionOverviewAdapter.Listener() {
            @Override
            public void onLatestTaskClick(@NonNull Task task) {
                onTaskChosen(task);
            }

            @Override
            public void onActionClick(@NonNull TaskActionGroup group) {
                showActionTasks(group);
            }

            @Override
            public void onNewTaskClick(@NonNull Action action) {
                Intent data = new Intent();
                data.putExtra(EXTRA_CREATE_ACTION_ID, action.getIdentifier());
                setResult(RESULT_OK, data);
                finish();
            }
        });
        actionTasksAdapter = new TaskSelectionAdapter(this::onTaskChosen);
        capturesAdapter = new TaskCapturesAdapter(new TaskCapturesAdapter.Listener() {
            @Override
            public void onCaptureDetails(@NonNull Task task) {
                returnTask(task, FormRecyclerFormActivity.SAVE_MODE_CAPTURE, null);
            }

            @Override
            public void onEditDetails(@NonNull Task task,
                                      @NonNull TaskCapturesAdapter.Capture capture) {
                returnTask(task, FormRecyclerFormActivity.SAVE_MODE_EDIT,
                        capture.getFormSubmissionId());
            }
        });

        locationName = getIntent().getStringExtra(EXTRA_LOCATION_NAME);

        loadTasks(getIntent().getStringExtra(EXTRA_INTENT_DATA_ID));
    }

    private void loadTasks(String intentDataId) {
        RevealApplication.getInstance().getAppExecutors().diskIO().execute(() -> {
            List<Task> tasks = readStagedTasks(intentDataId);
            // Resolve the current plan so action focus ids can be mapped to display titles.
            PlanDefinition planDefinition = RevealApplication.getInstance()
                    .getPlanDefinitionRepository()
                    .findPlanDefinitionById(PreferencesUtil.getInstance().getCurrentPlanId());
            List<TaskActionGroup> grouped = TaskActionGroup.group(tasks, planDefinition);
            List<Action> creatable = DeviceTaskCreation.creatableActions(
                    getIntent().getStringExtra(EXTRA_LOCATION_ID));
            RevealApplication.getInstance().getAppExecutors().mainThread().execute(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                groups = grouped;
                creatableActions = creatable;
                bindOverview();
            });
        });
    }

    private List<Task> readStagedTasks(String intentDataId) {
        List<Task> tasks = new ArrayList<>();
        if (intentDataId == null) {
            return tasks;
        }
        try {
            String json = RevealApplication.getInstance().getIntentDataRepository().readData(intentDataId);
            // One-shot payload: remove the staged row now that it has been read.
            RevealApplication.getInstance().getIntentDataRepository().delete(intentDataId);
            if (json != null) {
                List<Task> parsed = TaskServiceHelper.taskGson.fromJson(
                        json, new TypeToken<List<Task>>() {
                        }.getType());
                if (parsed != null) {
                    tasks = parsed;
                }
            }
        } catch (Exception e) {
            Timber.tag("TaskRender").e(e, "Failed to read staged tasks for id %s", intentDataId);
        }
        return tasks;
    }

    /** Shows the two-section overview (current tasks + action counts). */
    private void bindOverview() {
        level = Level.OVERVIEW;
        currentGroup = null;
        toolbar.setTitle(locationName == null || locationName.trim().isEmpty()
                ? getString(R.string.select_task_title)
                : locationName);

        if (groups.isEmpty() && creatableActions.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            if (emptyStateView != null) emptyStateView.setVisibility(View.VISIBLE);
            return;
        }

        recyclerView.setVisibility(View.VISIBLE);
        if (emptyStateView != null) emptyStateView.setVisibility(View.GONE);

        overviewAdapter.setNewTaskActions(creatableActions, getString(R.string.new_task_section_title));
        overviewAdapter.setGroups(groups,
                getString(R.string.current_tasks_section_title),
                getString(R.string.completed_tasks_section_title),
                getString(R.string.task_actions_section_title));
        recyclerView.setAdapter(overviewAdapter);
    }

    /** Drills into a single action, listing all of its tasks. */
    private void showActionTasks(@NonNull TaskActionGroup group) {
        level = Level.ACTION_TASKS;
        currentGroup = group;
        toolbar.setTitle(group.getDisplayTitle().isEmpty()
                ? getString(R.string.task_label_default)
                : group.getDisplayTitle());

        recyclerView.setVisibility(View.VISIBLE);
        if (emptyStateView != null) emptyStateView.setVisibility(View.GONE);

        recyclerView.setAdapter(actionTasksAdapter);
        actionTasksAdapter.submitList(new ArrayList<>(group.getTasks()));
    }

    /**
     * Back handling: task view → the level it was opened from; action list → overview;
     * overview → finish. Returns {@code false} when the screen should close.
     */
    private boolean navigateUp() {
        if (level == Level.TASK_VIEW) {
            if (levelBeforeTaskView == Level.ACTION_TASKS && currentGroup != null) {
                showActionTasks(currentGroup);
            } else {
                bindOverview();
            }
            return true;
        }
        if (level == Level.ACTION_TASKS) {
            bindOverview();
            return true;
        }
        return false;
    }

    private void onBackNavigation() {
        if (!navigateUp()) {
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        if (!navigateUp()) {
            super.onBackPressed();
        }
    }

    /** A task was tapped (current, completed or drill-down): open its task view. */
    private void onTaskChosen(Task task) {
        levelBeforeTaskView = level;
        level = Level.TASK_VIEW;
        String title = actionTitleFor(task);
        toolbar.setTitle(title);

        RevealApplication.getInstance().getAppExecutors().diskIO().execute(() -> {
            // Re-read the task: the staged copy may predate the latest capture.
            Task fresh = RevealApplication.getInstance().getTaskRepository()
                    .getTaskByIdentifier(task.getIdentifier());
            Task shown = fresh != null ? fresh : task;
            List<TaskCapturesAdapter.Capture> captures = loadCaptures(shown.getIdentifier());
            RevealApplication.getInstance().getAppExecutors().mainThread().execute(() -> {
                if (isFinishing() || isDestroyed() || level != Level.TASK_VIEW) {
                    return;
                }
                recyclerView.setVisibility(View.VISIBLE);
                if (emptyStateView != null) emptyStateView.setVisibility(View.GONE);
                capturesAdapter.setData(shown, title, captures);
                recyclerView.setAdapter(capturesAdapter);
            });
        });
    }

    /** The task's captures (events), numbered as passes in capture order, newest first. */
    private List<TaskCapturesAdapter.Capture> loadCaptures(String taskIdentifier) {
        List<JSONObject> events = RevealApplication.getInstance().getContext()
                .getEventClientRepository().getEventsByTaskIdentifier(taskIdentifier);
        List<TaskCapturesAdapter.Capture> captures = new ArrayList<>();
        for (int i = 0; i < events.size(); i++) {
            JSONObject event = events.get(i);
            String formSubmissionId = event.optString("formSubmissionId", null);
            if (formSubmissionId == null) {
                continue;
            }
            captures.add(new TaskCapturesAdapter.Capture(i + 1, formSubmissionId,
                    formatEventDate(event.optString("eventDate", null))));
        }
        Collections.reverse(captures);
        return captures;
    }

    @Nullable
    private static String formatEventDate(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return TaskSelectionOverviewAdapter.CREATED_DATE_FORMAT.print(DateTime.parse(raw));
        } catch (IllegalArgumentException e) {
            return raw;
        }
    }

    @NonNull
    private String actionTitleFor(@NonNull Task task) {
        for (TaskActionGroup group : groups) {
            boolean inGroup = group.getTasks().stream()
                    .anyMatch(t -> t.getIdentifier() != null
                            && t.getIdentifier().equals(task.getIdentifier()));
            if (inGroup && !group.getDisplayTitle().isEmpty()) {
                return group.getDisplayTitle();
            }
        }
        return getString(R.string.task_label_default);
    }

    /** Returns the task to the caller with the chosen mode; the caller opens the form. */
    private void returnTask(@NonNull Task task, @NonNull String saveMode,
                            @Nullable String editFormSubmissionId) {
        Intent data = new Intent();
        data.putExtra(EXTRA_SELECTED_TASK_IDENTIFIER, task.getIdentifier());
        data.putExtra(FormRecyclerFormActivity.EXTRA_SAVE_MODE, saveMode);
        data.putExtra(FormRecyclerFormActivity.EXTRA_EDIT_FORM_SUBMISSION_ID, editFormSubmissionId);
        setResult(RESULT_OK, data);
        finish();
    }
}
