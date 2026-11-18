package org.smartregister.reveal.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.smartregister.domain.Task;
import org.smartregister.reveal.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Task view on the task-selection screen: a header for the task (status, remaining limit and the
 * "Capture details" action) followed by one row per previous capture (event), newest first, each
 * with an "Edit details" action.
 */
public class TaskCapturesAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CAPTURE = 1;

    public interface Listener {
        /** Start a new pass with a blank form. */
        void onCaptureDetails(@NonNull Task task);

        /** Correct an existing capture; does not count as a pass. */
        void onEditDetails(@NonNull Task task, @NonNull Capture capture);
    }

    /** One previous capture of the task. */
    public static class Capture {
        final int pass;
        @NonNull final String formSubmissionId;
        @Nullable final String date;

        public Capture(int pass, @NonNull String formSubmissionId, @Nullable String date) {
            this.pass = pass;
            this.formSubmissionId = formSubmissionId;
            this.date = date;
        }

        @NonNull
        public String getFormSubmissionId() {
            return formSubmissionId;
        }
    }

    private final Listener listener;
    private Task task;
    private String actionTitle;
    private final List<Capture> captures = new ArrayList<>();

    public TaskCapturesAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    /** @param captures newest first */
    public void setData(@NonNull Task task, @NonNull String actionTitle,
                        @NonNull List<Capture> captures) {
        this.task = task;
        this.actionTitle = actionTitle;
        this.captures.clear();
        this.captures.addAll(captures);
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return position == 0 ? TYPE_HEADER : TYPE_CAPTURE;
    }

    @Override
    public int getItemCount() {
        return task == null ? 0 : 1 + captures.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new HeaderViewHolder(
                    inflater.inflate(R.layout.item_task_capture_header, parent, false));
        }
        return new CaptureViewHolder(inflater.inflate(R.layout.item_task_capture, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof HeaderViewHolder) {
            ((HeaderViewHolder) holder).bind(task, actionTitle, !captures.isEmpty(), listener);
        } else {
            ((CaptureViewHolder) holder).bind(task, captures.get(position - 1), listener);
        }
    }

    static class HeaderViewHolder extends RecyclerView.ViewHolder {
        private final TextView title;
        private final TextView status;
        private final TextView counter;
        private final View captureButton;
        private final View noCaptures;

        HeaderViewHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.task_view_action_title);
            status = itemView.findViewById(R.id.task_view_business_status);
            counter = itemView.findViewById(R.id.task_view_limit_counter);
            captureButton = itemView.findViewById(R.id.task_view_capture_details);
            noCaptures = itemView.findViewById(R.id.task_view_no_captures);
        }

        void bind(@NonNull Task task, @NonNull String actionTitle, boolean hasCaptures,
                  @NonNull Listener listener) {
            title.setText(actionTitle);
            status.setText(task.getBusinessStatus() == null ? "" : task.getBusinessStatus());

            Integer remaining = task.getDetails() == null ? null : task.getDetails().getLimitCounter();
            counter.setVisibility(remaining == null ? View.GONE : View.VISIBLE);
            if (remaining != null) {
                counter.setText(itemView.getContext()
                        .getString(R.string.task_limit_counter_format, remaining));
            }

            // A completed task takes no new captures; its existing captures stay editable.
            boolean open = task.getStatus() != Task.TaskStatus.COMPLETED;
            captureButton.setVisibility(open ? View.VISIBLE : View.GONE);
            captureButton.setOnClickListener(v -> listener.onCaptureDetails(task));

            noCaptures.setVisibility(hasCaptures ? View.GONE : View.VISIBLE);
        }
    }

    static class CaptureViewHolder extends RecyclerView.ViewHolder {
        private final TextView pass;
        private final TextView date;
        private final View editButton;

        CaptureViewHolder(@NonNull View itemView) {
            super(itemView);
            pass = itemView.findViewById(R.id.task_capture_pass);
            date = itemView.findViewById(R.id.task_capture_date);
            editButton = itemView.findViewById(R.id.task_capture_edit_details);
        }

        void bind(@NonNull Task task, @NonNull Capture capture, @NonNull Listener listener) {
            pass.setText(itemView.getContext().getString(R.string.task_pass_format, capture.pass));
            date.setVisibility(capture.date == null ? View.GONE : View.VISIBLE);
            date.setText(capture.date);
            editButton.setOnClickListener(v -> listener.onEditDetails(task, capture));
        }
    }
}
