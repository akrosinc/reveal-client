package org.smartregister.reveal.p2p.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.smartregister.reveal.R;
import org.smartregister.reveal.p2p.model.P2pLocationOption;

import java.util.ArrayList;
import java.util.List;

public class P2pLocationAdapter extends RecyclerView.Adapter<P2pLocationAdapter.LocationViewHolder> {

    public interface OnSelectionChangedListener {
        void onSelectionChanged(List<P2pLocationOption> selectedLocations);
    }

    private final List<P2pLocationOption> items = new ArrayList<>();
    private final OnSelectionChangedListener onSelectionChanged;

    public P2pLocationAdapter(OnSelectionChangedListener onSelectionChanged) {
        this.onSelectionChanged = onSelectionChanged;
    }

    public void submitList(List<P2pLocationOption> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
        if (onSelectionChanged != null) {
            onSelectionChanged.onSelectionChanged(getSelectedLocations());
        }
    }

    public List<P2pLocationOption> getSelectedLocations() {
        List<P2pLocationOption> selected = new ArrayList<>();
        for (P2pLocationOption item : items) {
            if (item.isSelected()) {
                selected.add(item);
            }
        }
        return selected;
    }

    @NonNull
    @Override
    public LocationViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_p2p_location, parent, false);
        return new LocationViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull LocationViewHolder holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public class LocationViewHolder extends RecyclerView.ViewHolder {
        private final CheckBox cbLocationSelect;
        private final TextView tvLocationName;
        private final TextView tvParentLocationName;
        private final TextView tvLocationFormCount;

        public LocationViewHolder(@NonNull View itemView) {
            super(itemView);
            cbLocationSelect = itemView.findViewById(R.id.cbLocationSelect);
            tvLocationName = itemView.findViewById(R.id.tvLocationName);
            tvParentLocationName = itemView.findViewById(R.id.tvParentLocationName);
            tvLocationFormCount = itemView.findViewById(R.id.tvLocationFormCount);
        }

        public void bind(P2pLocationOption item) {
            tvLocationName.setText(item.getName());
            if (!item.getParentName().trim().isEmpty()) {
                tvParentLocationName.setVisibility(View.VISIBLE);
                tvParentLocationName.setText(item.getParentName());
            } else {
                tvParentLocationName.setVisibility(View.GONE);
            }

            tvLocationFormCount.setText(
                    item.getFormCount() + " events • "
                            + item.getStructureCount() + " structs • "
                            + item.getTaskCount() + " tasks"
            );

            cbLocationSelect.setOnCheckedChangeListener(null);
            cbLocationSelect.setChecked(item.isSelected());

            View.OnClickListener toggle = v -> {
                item.setSelected(!item.isSelected());
                cbLocationSelect.setChecked(item.isSelected());
                if (onSelectionChanged != null) {
                    onSelectionChanged.onSelectionChanged(getSelectedLocations());
                }
            };

            itemView.setOnClickListener(toggle);
            cbLocationSelect.setOnClickListener(toggle);
        }
    }
}
