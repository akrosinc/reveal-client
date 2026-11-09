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

import org.smartregister.domain.Task;
import org.smartregister.reveal.R;
import org.smartregister.reveal.adapter.TaskSelectionAdapter;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.sync.helper.TaskServiceHelper;

import java.util.ArrayList;
import java.util.List;

import timber.log.Timber;

/**
 * Lists the tasks attached to a single clicked location (an upper-level polygon such as an
 * operational area or admin/jurisdiction location) and lets the user pick one to act on.
 *
 * <p>Launched for a result from {@link ListTasksActivity} via the Activity Result API. On
 * selection it returns the chosen task's identifier in {@link #EXTRA_SELECTED_TASK_IDENTIFIER};
 * the caller resolves it back to the full {@link Task}.</p>
 *
 * <p>The task list is NOT passed in the intent (it can be large enough to overflow the Binder
 * transaction limit). Instead the caller stages it in the {@code intent_data} table and passes
 * the row's primary key via {@link #EXTRA_INTENT_DATA_ID}; this screen reads and then removes that
 * row.</p>
 *
 * <p>Intentionally not following the legacy activity conventions in this module: it uses
 * {@link AppCompatActivity}, a {@link MaterialToolbar}, and a {@link RecyclerView} backed by a
 * {@code ListAdapter}. This is the base for a richer task-selection screen in the target state
 * (status chips, counters, per-row actions).</p>
 */
public class TaskSelectionActivity extends AppCompatActivity {

    private static final String EXTRA_INTENT_DATA_ID = "org.smartregister.reveal.EXTRA_INTENT_DATA_ID";

    public static final String EXTRA_SELECTED_TASK_IDENTIFIER =
            "org.smartregister.reveal.EXTRA_SELECTED_TASK_IDENTIFIER";

    private RecyclerView recyclerView;
    private TaskSelectionAdapter adapter;
    private View emptyStateView;

    /**
     * Builds an intent to open the screen. The tasks themselves must already be staged in the
     * {@code intent_data} table; only the staging row id is carried here.
     */
    public static Intent newIntent(@NonNull Context context, @NonNull String intentDataId) {
        Intent intent = new Intent(context, TaskSelectionActivity.class);
        intent.putExtra(EXTRA_INTENT_DATA_ID, intentDataId);
        return intent;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_task_selection);

        MaterialToolbar toolbar = findViewById(R.id.task_selection_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        emptyStateView = findViewById(R.id.task_selection_empty);

        recyclerView = findViewById(R.id.task_selection_recycler);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new TaskSelectionAdapter(this::onTaskChosen);
        recyclerView.setAdapter(adapter);

        loadTasks(getIntent().getStringExtra(EXTRA_INTENT_DATA_ID));
    }

    private void loadTasks(String intentDataId) {
        RevealApplication.getInstance().getAppExecutors().diskIO().execute(() -> {
            List<Task> tasks = readStagedTasks(intentDataId);
            RevealApplication.getInstance().getAppExecutors().mainThread().execute(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                bindTasks(tasks);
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

    private void bindTasks(List<Task> tasks) {
        if (tasks.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            if (emptyStateView != null) emptyStateView.setVisibility(View.VISIBLE);
        } else {
            recyclerView.setVisibility(View.VISIBLE);
            if (emptyStateView != null) emptyStateView.setVisibility(View.GONE);
            adapter.submitList(tasks);
        }
    }

    private void onTaskChosen(Task task) {
        Intent data = new Intent();
        data.putExtra(EXTRA_SELECTED_TASK_IDENTIFIER, task.getIdentifier());
        setResult(RESULT_OK, data);
        finish();
    }
}
