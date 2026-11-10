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

import org.smartregister.domain.PlanDefinition;
import org.smartregister.domain.Task;
import org.smartregister.reveal.R;
import org.smartregister.reveal.adapter.TaskSelectionAdapter;
import org.smartregister.reveal.adapter.TaskSelectionOverviewAdapter;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.model.TaskActionGroup;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.sync.helper.TaskServiceHelper;

import java.util.ArrayList;
import java.util.List;

import timber.log.Timber;

/**
 * Lists the tasks attached to a single clicked location (an upper-level polygon such as an
 * operational area or admin/jurisdiction location) and lets the user pick one to act on.
 *
 * <p>The screen has two levels:</p>
 * <ol>
 *   <li><b>Overview</b> ({@link TaskSelectionOverviewAdapter}) - a "Current tasks" section listing
 *       the single most-recent task per action, and an "Actions" section listing each action with
 *       its task count. Tapping a current-task row selects that task directly; tapping an action
 *       card drills into its task list.</li>
 *   <li><b>Action task list</b> ({@link TaskSelectionAdapter}) - every task for the chosen action.
 *       Tapping a row selects that task. The toolbar back arrow returns to the overview.</li>
 * </ol>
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

    public static final String EXTRA_SELECTED_TASK_IDENTIFIER =
            "org.smartregister.reveal.EXTRA_SELECTED_TASK_IDENTIFIER";

    private MaterialToolbar toolbar;
    private RecyclerView recyclerView;
    private View emptyStateView;

    private TaskSelectionOverviewAdapter overviewAdapter;
    private TaskSelectionAdapter actionTasksAdapter;

    private List<TaskActionGroup> groups = new ArrayList<>();

    /** Whether the action-task-list (drill-down) is currently shown instead of the overview. */
    private boolean showingActionTasks;

    /** Name of the clicked location; shown as the overview toolbar title when present. */
    @Nullable
    private String locationName;

    /**
     * Builds an intent to open the screen. The tasks themselves must already be staged in the
     * {@code intent_data} table; only the staging row id is carried here. {@code locationName} is
     * the clicked location's display name, shown as the screen title.
     */
    public static Intent newIntent(@NonNull Context context, @NonNull String intentDataId,
                                   @Nullable String locationName) {
        Intent intent = new Intent(context, TaskSelectionActivity.class);
        intent.putExtra(EXTRA_INTENT_DATA_ID, intentDataId);
        intent.putExtra(EXTRA_LOCATION_NAME, locationName);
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
        });
        actionTasksAdapter = new TaskSelectionAdapter(this::onTaskChosen);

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
            RevealApplication.getInstance().getAppExecutors().mainThread().execute(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                groups = grouped;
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
        showingActionTasks = false;
        toolbar.setTitle(locationName == null || locationName.trim().isEmpty()
                ? getString(R.string.select_task_title)
                : locationName);

        if (groups.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            if (emptyStateView != null) emptyStateView.setVisibility(View.VISIBLE);
            return;
        }

        recyclerView.setVisibility(View.VISIBLE);
        if (emptyStateView != null) emptyStateView.setVisibility(View.GONE);

        overviewAdapter.setGroups(groups,
                getString(R.string.current_tasks_section_title),
                getString(R.string.task_actions_section_title));
        recyclerView.setAdapter(overviewAdapter);
    }

    /** Drills into a single action, listing all of its tasks. */
    private void showActionTasks(@NonNull TaskActionGroup group) {
        showingActionTasks = true;
        toolbar.setTitle(group.getDisplayTitle().isEmpty()
                ? getString(R.string.task_label_default)
                : group.getDisplayTitle());

        recyclerView.setVisibility(View.VISIBLE);
        if (emptyStateView != null) emptyStateView.setVisibility(View.GONE);

        recyclerView.setAdapter(actionTasksAdapter);
        actionTasksAdapter.submitList(new ArrayList<>(group.getTasks()));
    }

    /** Toolbar/back handling: from the action list, go back to the overview; otherwise finish. */
    private void onBackNavigation() {
        if (showingActionTasks) {
            bindOverview();
        } else {
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        if (showingActionTasks) {
            bindOverview();
        } else {
            super.onBackPressed();
        }
    }

    private void onTaskChosen(Task task) {
        Intent data = new Intent();
        data.putExtra(EXTRA_SELECTED_TASK_IDENTIFIER, task.getIdentifier());
        setResult(RESULT_OK, data);
        finish();
    }
}
