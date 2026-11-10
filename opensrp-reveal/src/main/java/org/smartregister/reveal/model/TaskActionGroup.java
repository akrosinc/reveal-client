package org.smartregister.reveal.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.joda.time.DateTime;
import org.smartregister.domain.Action;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.domain.Task;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A group of tasks that all belong to the same action.
 *
 * <p>The action identity is the task's {@code focus}, which matches
 * {@link Action#getIdentifier()} on the plan definition. ({@code code} is not reliable for this.)
 * A human-readable {@link #getDisplayTitle()} is resolved from the matching plan action's title.</p>
 *
 * <p>The task-selection screen presents one of these per distinct action: a count badge in the
 * "Actions" section and the single most-recent task in the "Current tasks" section. Tasks are held
 * newest-first so {@link #getLatestTask()} is simply the first element.</p>
 */
public class TaskActionGroup implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String focus;
    private String displayTitle;
    private final List<Task> tasks;

    private TaskActionGroup(@NonNull String focus) {
        this.focus = focus;
        this.displayTitle = focus;
        this.tasks = new ArrayList<>();
    }

    /** The action identifier these tasks are grouped by (the task {@code focus}). */
    @NonNull
    public String getFocus() {
        return focus;
    }

    /** Human-readable label for the action (plan action title, falling back to the focus). */
    @NonNull
    public String getDisplayTitle() {
        return displayTitle;
    }

    @NonNull
    public List<Task> getTasks() {
        return tasks;
    }

    public int getTaskCount() {
        return tasks.size();
    }

    /** The most-recent task in this group, or {@code null} if the group is somehow empty. */
    @Nullable
    public Task getLatestTask() {
        return tasks.isEmpty() ? null : tasks.get(0);
    }

    /**
     * Groups the given tasks by their {@code focus} (the action identifier), preserving first-seen
     * action order and sorting each group newest-first. Tasks with a {@code null} focus are grouped
     * under an empty-string key so they are not dropped. When a {@link PlanDefinition} is supplied,
     * each group's display title is resolved from the plan action whose identifier matches the
     * focus.
     */
    @NonNull
    public static List<TaskActionGroup> group(@Nullable List<Task> tasks,
                                              @Nullable PlanDefinition planDefinition) {
        Map<String, TaskActionGroup> byFocus = new LinkedHashMap<>();
        if (tasks != null) {
            for (Task task : tasks) {
                if (task == null) {
                    continue;
                }
                String key = task.getFocus() == null ? "" : task.getFocus();
                TaskActionGroup group = byFocus.get(key);
                if (group == null) {
                    group = new TaskActionGroup(key);
                    byFocus.put(key, group);
                }
                group.tasks.add(task);
            }
        }

        Map<String, String> titlesByIdentifier = actionTitlesByIdentifier(planDefinition);

        List<TaskActionGroup> result = new ArrayList<>(byFocus.values());
        for (TaskActionGroup group : result) {
            Collections.sort(group.tasks, RECENCY_DESC);
            String title = titlesByIdentifier.get(group.focus);
            if (title != null && !title.trim().isEmpty()) {
                group.displayTitle = title;
            }
        }
        return result;
    }

    /** identifier -> title for every action in the plan (title may be null). */
    @NonNull
    private static Map<String, String> actionTitlesByIdentifier(@Nullable PlanDefinition planDefinition) {
        Map<String, String> titles = new LinkedHashMap<>();
        if (planDefinition != null && planDefinition.getActions() != null) {
            for (Action action : planDefinition.getActions()) {
                if (action != null && action.getIdentifier() != null) {
                    titles.put(action.getIdentifier(), action.getTitle());
                }
            }
        }
        return titles;
    }

    /**
     * Newest-first ordering. Prefers {@code authoredOn}, then {@code lastModified}, then
     * {@code serverVersion} so the "latest" task is well defined even when some dates are missing.
     */
    private static final Comparator<Task> RECENCY_DESC = (a, b) -> {
        long ta = recency(a);
        long tb = recency(b);
        int cmp = Long.compare(tb, ta);
        if (cmp != 0) {
            return cmp;
        }
        return Long.compare(b.getServerVersion() == null ? 0L : b.getServerVersion(),
                a.getServerVersion() == null ? 0L : a.getServerVersion());
    };

    private static long recency(@NonNull Task task) {
        DateTime when = task.getAuthoredOn() != null ? task.getAuthoredOn() : task.getLastModified();
        return when == null ? Long.MIN_VALUE : when.getMillis();
    }
}
