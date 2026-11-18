package org.smartregister.reveal.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.joda.time.DateTime;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.smartregister.domain.Task;
import org.smartregister.reveal.R;
import org.smartregister.reveal.model.TaskActionGroup;

import java.util.ArrayList;
import java.util.List;

/**
 * Overview adapter for the task-selection screen. Renders two sections from the grouped tasks:
 *
 * <ol>
 *   <li><b>Current tasks</b> - one row per action showing that action's single most-recent task.
 *       Tapping opens the form for that latest task.</li>
 *   <li><b>Actions</b> - one card per action showing the number of tasks it holds. Tapping drills
 *       into the full list of that action's tasks.</li>
 * </ol>
 *
 * <p>Between the two, a <b>Completed</b> section lists completed tasks; "Current tasks" shows each
 * action's most recent task that is not completed. Tapping any task row opens its task view.</p>
 *
 * <p>Built as a flat list of typed rows (headers, task rows, action cards) so a single
 * {@link RecyclerView} can show all sections.</p>
 */
public class TaskSelectionOverviewAdapter
        extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_LATEST = 1;
    private static final int TYPE_ACTION = 2;

    /** Callbacks for the tap targets on this screen. */
    public interface Listener {
        /** A task row in the "Current tasks" or "Completed" section was tapped. */
        void onLatestTaskClick(@NonNull Task task);

        /** An action card in the "Actions" section was tapped (drill into its task list). */
        void onActionClick(@NonNull TaskActionGroup group);
    }

    /** One rendered row: a section header, a task row (current or completed), or an action card. */
    private static class Row {
        final int type;
        final String headerTitle;
        final TaskActionGroup group;
        final Task task;

        Row(int type, String headerTitle, TaskActionGroup group) {
            this(type, headerTitle, group, null);
        }

        Row(int type, String headerTitle, TaskActionGroup group, Task task) {
            this.type = type;
            this.headerTitle = headerTitle;
            this.group = group;
            this.task = task;
        }
    }

    private static boolean isCompleted(@Nullable Task task) {
        return task != null && task.getStatus() == Task.TaskStatus.COMPLETED;
    }

    private final Listener listener;
    private final List<Row> rows = new ArrayList<>();

    public TaskSelectionOverviewAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    /**
     * Rebuilds the flat row list from the grouped tasks.
     * <ul>
     *   <li>Current tasks: each action's most recent task that is not completed.</li>
     *   <li>Completed: every completed task, newest first per action (hidden when there are none).</li>
     *   <li>Actions: one card per action.</li>
     * </ul>
     */
    public void setGroups(@NonNull List<TaskActionGroup> groups, @NonNull String currentTitle,
                          @NonNull String completedTitle, @NonNull String actionsTitle) {
        rows.clear();

        rows.add(new Row(TYPE_HEADER, currentTitle, null));
        for (TaskActionGroup group : groups) {
            for (Task task : group.getTasks()) {
                if (!isCompleted(task)) {
                    rows.add(new Row(TYPE_LATEST, null, group, task));
                    break;
                }
            }
        }

        List<Row> completed = new ArrayList<>();
        for (TaskActionGroup group : groups) {
            for (Task task : group.getTasks()) {
                if (isCompleted(task)) {
                    completed.add(new Row(TYPE_LATEST, null, group, task));
                }
            }
        }
        if (!completed.isEmpty()) {
            rows.add(new Row(TYPE_HEADER, completedTitle, null));
            rows.addAll(completed);
        }

        rows.add(new Row(TYPE_HEADER, actionsTitle, null));
        for (TaskActionGroup group : groups) {
            rows.add(new Row(TYPE_ACTION, null, group));
        }

        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).type;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        switch (viewType) {
            case TYPE_HEADER:
                return new HeaderViewHolder(
                        inflater.inflate(R.layout.item_task_section_header, parent, false));
            case TYPE_LATEST:
                return new LatestViewHolder(
                        inflater.inflate(R.layout.item_task_latest, parent, false));
            case TYPE_ACTION:
            default:
                return new ActionViewHolder(
                        inflater.inflate(R.layout.item_task_action_card, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = rows.get(position);
        if (holder instanceof HeaderViewHolder) {
            ((HeaderViewHolder) holder).bind(row.headerTitle);
        } else if (holder instanceof LatestViewHolder) {
            ((LatestViewHolder) holder).bind(row.group, row.task, listener);
        } else if (holder instanceof ActionViewHolder) {
            ((ActionViewHolder) holder).bind(row.group, listener);
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    private static String actionLabel(@NonNull View view, @NonNull TaskActionGroup group) {
        return group.getDisplayTitle().isEmpty()
                ? view.getContext().getString(R.string.task_label_default)
                : group.getDisplayTitle();
    }

    private static Integer limitCounter(Task task) {
        return task == null || task.getDetails() == null ? null : task.getDetails().getLimitCounter();
    }

    /** Date the task was created ({@code authoredOn}); shared by the latest + drill-down rows. */
    public static final DateTimeFormatter CREATED_DATE_FORMAT = DateTimeFormat.forPattern("dd MMM yyyy HH:mm");

    @Nullable
    static String createdDate(@Nullable Task task) {
        if (task == null || task.getAuthoredOn() == null) {
            return null;
        }
        DateTime authoredOn = task.getAuthoredOn();
        return CREATED_DATE_FORMAT.print(authoredOn);
    }

    static class HeaderViewHolder extends RecyclerView.ViewHolder {
        private final TextView title;

        HeaderViewHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.section_title);
        }

        void bind(String text) {
            title.setText(text);
        }
    }

    static class LatestViewHolder extends RecyclerView.ViewHolder {
        private final TextView actionTitle;
        private final TextView businessStatus;
        private final TextView created;
        private final TextView counter;

        LatestViewHolder(@NonNull View itemView) {
            super(itemView);
            actionTitle = itemView.findViewById(R.id.latest_action_title);
            businessStatus = itemView.findViewById(R.id.latest_task_business_status);
            created = itemView.findViewById(R.id.latest_task_created);
            counter = itemView.findViewById(R.id.latest_task_limit_counter);
        }

        void bind(@NonNull TaskActionGroup group, @Nullable Task task, @NonNull Listener listener) {
            actionTitle.setText(actionLabel(itemView, group));

            if (task != null && task.getBusinessStatus() != null) {
                businessStatus.setVisibility(View.VISIBLE);
                businessStatus.setText(task.getBusinessStatus());
            } else {
                businessStatus.setVisibility(View.GONE);
            }

            String createdText = createdDate(task);
            if (createdText == null) {
                created.setVisibility(View.GONE);
            } else {
                created.setVisibility(View.VISIBLE);
                created.setText(itemView.getContext()
                        .getString(R.string.task_created_format, createdText));
            }

            Integer c = limitCounter(task);
            if (c == null) {
                counter.setVisibility(View.GONE);
            } else {
                counter.setVisibility(View.VISIBLE);
                counter.setText(itemView.getContext()
                        .getString(R.string.task_limit_counter_format, c));
            }

            itemView.setOnClickListener(v -> {
                if (task != null) {
                    listener.onLatestTaskClick(task);
                }
            });
        }
    }

    static class ActionViewHolder extends RecyclerView.ViewHolder {
        private final TextView actionTitle;
        private final TextView taskCount;

        ActionViewHolder(@NonNull View itemView) {
            super(itemView);
            actionTitle = itemView.findViewById(R.id.action_title);
            taskCount = itemView.findViewById(R.id.action_task_count);
        }

        void bind(@NonNull TaskActionGroup group, @NonNull Listener listener) {
            actionTitle.setText(actionLabel(itemView, group));
            taskCount.setText(itemView.getContext()
                    .getString(R.string.action_task_count_format, group.getTaskCount()));
            itemView.setOnClickListener(v -> listener.onActionClick(group));
        }
    }
}
