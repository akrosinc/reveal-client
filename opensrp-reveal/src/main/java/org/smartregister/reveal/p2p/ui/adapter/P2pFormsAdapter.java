package org.smartregister.reveal.p2p.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import org.smartregister.reveal.R;
import org.smartregister.reveal.p2p.model.P2pFormItem;

import java.util.ArrayList;
import java.util.List;

public class P2pFormsAdapter extends RecyclerView.Adapter<P2pFormsAdapter.FormViewHolder> {

    public interface OnFormClickListener {
        void onFormClick(P2pFormItem item);
    }

    public interface OnSelectionChangedListener {
        void onSelectionChanged(List<P2pFormItem> selectedForms);
    }

    private final List<P2pFormItem> items = new ArrayList<>();
    private final OnFormClickListener onFormClick;
    private final OnSelectionChangedListener onSelectionChanged;

    public P2pFormsAdapter(OnFormClickListener onFormClick, OnSelectionChangedListener onSelectionChanged) {
        this.onFormClick = onFormClick;
        this.onSelectionChanged = onSelectionChanged;
    }

    public void submitList(List<P2pFormItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
        if (onSelectionChanged != null) {
            onSelectionChanged.onSelectionChanged(getSelectedForms());
        }
    }

    public List<P2pFormItem> getSelectedForms() {
        List<P2pFormItem> selected = new ArrayList<>();
        for (P2pFormItem item : items) {
            if (item.isSelected()) {
                selected.add(item);
            }
        }
        return selected;
    }

    @NonNull
    @Override
    public FormViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_p2p_form, parent, false);
        return new FormViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FormViewHolder holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public class FormViewHolder extends RecyclerView.ViewHolder {
        private final CheckBox cbSelectForm;
        private final TextView tvFormTitle;
        private final TextView tvFormDate;
        private final TextView tvSyncStatusBadge;
        private final TextView tvFormPreview;
        private final TextView tvFieldCount;

        public FormViewHolder(@NonNull View itemView) {
            super(itemView);
            cbSelectForm = itemView.findViewById(R.id.cbSelectForm);
            tvFormTitle = itemView.findViewById(R.id.tvFormTitle);
            tvFormDate = itemView.findViewById(R.id.tvFormDate);
            tvSyncStatusBadge = itemView.findViewById(R.id.tvSyncStatusBadge);
            tvFormPreview = itemView.findViewById(R.id.tvFormPreview);
            tvFieldCount = itemView.findViewById(R.id.tvFieldCount);
        }

        public void bind(P2pFormItem item) {
            tvFormTitle.setText(item.getEventType());
            List<String> metaParts = new ArrayList<>();
            if (!item.getLocationName().trim().isEmpty()) metaParts.add(item.getLocationName());
            if (!item.getEventDate().trim().isEmpty()) metaParts.add(item.getEventDate());
            if (!item.getProviderId().trim().isEmpty()) metaParts.add(item.getProviderId());
            StringBuilder meta = new StringBuilder();
            for (int i = 0; i < metaParts.size(); i++) {
                if (i > 0) meta.append(" • ");
                meta.append(metaParts.get(i));
            }
            tvFormDate.setText(meta.toString());

            tvFormPreview.setText(item.getSummaryPreview());
            tvFieldCount.setText(item.getFields().size() + " fields captured");

            boolean isSynced = "Synced".equalsIgnoreCase(item.getSyncStatus());
            tvSyncStatusBadge.setText(isSynced ? "Synced" : "Offline / Unsynced");
            if (isSynced) {
                tvSyncStatusBadge.setBackgroundResource(R.drawable.bg_badge_green);
                tvSyncStatusBadge.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.bt_fg));
            } else {
                tvSyncStatusBadge.setBackgroundResource(R.drawable.bg_badge_blue);
                tvSyncStatusBadge.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.hotspot_fg));
            }

            cbSelectForm.setVisibility(View.GONE);

            itemView.setOnClickListener(v -> {
                if (onFormClick != null) {
                    onFormClick.onFormClick(item);
                }
            });
        }
    }
}
