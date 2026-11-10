package org.smartregister.reveal.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import org.smartregister.domain.Task;
import org.smartregister.reveal.R;

import java.util.Objects;

// createdDate(...) is shared from the overview adapter so both lists format the date identically.

/**
 * RecyclerView adapter for the task-selection screen. Uses {@link ListAdapter} with
 * {@link DiffUtil} so list updates are diffed rather than brute-force refreshed. Each row is a
 * {@code MaterialCardView} showing the task code, business status and (when present) the limit
 * counter. The row layout is deliberately simple for now; the target state will add status chips,
 * colors and per-row actions.
 */
public class TaskSelectionAdapter extends ListAdapter<Task, TaskSelectionAdapter.TaskViewHolder> {

    /** Callback invoked when the user taps a task row. */
    public interface OnTaskClickListener {
        void onTaskClick(@NonNull Task task);
    }

    private final OnTaskClickListener listener;

    public TaskSelectionAdapter(@NonNull OnTaskClickListener listener) {
        super(DIFF_CALLBACK);
        this.listener = listener;
    }

    private static final DiffUtil.ItemCallback<Task> DIFF_CALLBACK = new DiffUtil.ItemCallback<Task>() {
        @Override
        public boolean areItemsTheSame(@NonNull Task oldItem, @NonNull Task newItem) {
            return Objects.equals(oldItem.getIdentifier(), newItem.getIdentifier());
        }

        @Override
        public boolean areContentsTheSame(@NonNull Task oldItem, @NonNull Task newItem) {
            return Objects.equals(oldItem.getCode(), newItem.getCode())
                    && Objects.equals(oldItem.getBusinessStatus(), newItem.getBusinessStatus())
                    && Objects.equals(limitCounter(oldItem), limitCounter(newItem));
        }
    };

    private static Integer limitCounter(Task task) {
        return task.getDetails() == null ? null : task.getDetails().getLimitCounter();
    }

    @NonNull
    @Override
    public TaskViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_task_selection, parent, false);
        return new TaskViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull TaskViewHolder holder, int position) {
        holder.bind(getItem(position), listener);
    }

    static class TaskViewHolder extends RecyclerView.ViewHolder {

        private final TextView codeTextView;
        private final TextView statusTextView;
        private final TextView createdTextView;
        private final TextView counterTextView;

        TaskViewHolder(@NonNull View itemView) {
            super(itemView);
            codeTextView = itemView.findViewById(R.id.task_code);
            statusTextView = itemView.findViewById(R.id.task_business_status);
            createdTextView = itemView.findViewById(R.id.task_created);
            counterTextView = itemView.findViewById(R.id.task_limit_counter);
        }

        void bind(@NonNull Task task, @NonNull OnTaskClickListener listener) {
            codeTextView.setText(task.getCode() == null
                    ? itemView.getContext().getString(R.string.task_label_default)
                    : task.getCode());

            if (task.getBusinessStatus() == null) {
                statusTextView.setVisibility(View.GONE);
            } else {
                statusTextView.setVisibility(View.VISIBLE);
                statusTextView.setText(task.getBusinessStatus());
            }

            String createdText = TaskSelectionOverviewAdapter.createdDate(task);
            if (createdText == null) {
                createdTextView.setVisibility(View.GONE);
            } else {
                createdTextView.setVisibility(View.VISIBLE);
                createdTextView.setText(itemView.getContext()
                        .getString(R.string.task_created_format, createdText));
            }

            Integer counter = limitCounter(task);
            if (counter == null) {
                counterTextView.setVisibility(View.GONE);
            } else {
                counterTextView.setVisibility(View.VISIBLE);
                counterTextView.setText(itemView.getContext()
                        .getString(R.string.task_limit_counter_format, counter));
            }

            itemView.setOnClickListener(v -> listener.onTaskClick(task));
        }
    }
}
