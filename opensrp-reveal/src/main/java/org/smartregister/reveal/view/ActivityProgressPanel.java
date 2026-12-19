package org.smartregister.reveal.view;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.mapbox.mapboxsdk.maps.MapboxMap;
import com.mapbox.mapboxsdk.maps.Style;
import com.mapbox.mapboxsdk.style.expressions.Expression;
import com.mapbox.mapboxsdk.style.layers.CircleLayer;
import com.mapbox.mapboxsdk.style.layers.FillLayer;
import com.mapbox.mapboxsdk.style.layers.Layer;
import com.mapbox.mapboxsdk.style.layers.LineLayer;
import com.mapbox.mapboxsdk.style.layers.PropertyFactory;
import com.mapbox.mapboxsdk.style.layers.PropertyValue;

import org.smartregister.domain.PlanDefinition;
import org.smartregister.reveal.R;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.model.ActivityProgressState;
import org.smartregister.reveal.util.Constants;
import org.smartregister.reveal.util.PreferencesUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import timber.log.Timber;

/**
 * Floating panel on the map showing {@code ActivityProgress} counts per geographic level, with a
 * geographic level dropdown.
 *
 * <ul>
 *     <li>Dropdown: "All levels", then the plan's {@code hierarchyGeographicLevels} in order, then any
 *     other level that has progress rows. Choosing a level keeps features of that level
 *     ({@code progressGeographicLevel}) at their normal opacity and draws every other feature of the
 *     reveal data layers almost transparent. "All levels" restores the style's opacity.</li>
 *     <li>Counts: one row per level that has progress rows (Not Started / In Progress / Complete in
 *     the state colours). The chosen level's row is highlighted. Tapping the header collapses or
 *     expands the rows.</li>
 *     <li>Counts come from one GROUP BY on the local table
 *     ({@code ActivityProgressRepository.getCountsByLevel}), read off the main thread.</li>
 * </ul>
 * <p>Counts cover every progress row on the device for the plan (the user's synced scope), not only
 * what is on screen. Upper levels only have rows for their own tasks; roll-up is not done.</p>
 */
public class ActivityProgressPanel {

    /** Data layers of the reveal styles that draw locations (polygons and points). */
    private static final String[] DATA_LAYER_IDS = {"reveal-data-polygons", "reveal-data-points"};

    /** Opacity of features outside the chosen level. */
    private static final float DIMMED_OPACITY = 0.08f;

    private final View panel;
    private final TextView header;
    private final LinearLayout rows;
    private final Spinner levelSpinner;

    private boolean expanded = true;
    /** Focused level, or null for all levels. */
    private String focusedLevel;
    private MapboxMap map;

    /** Levels with progress rows (counts), ordered; may contain null (unknown level) last. */
    private List<String> levels = new ArrayList<>();
    /** Selectable levels in the dropdown (after "All levels"); never null entries. */
    private List<String> selectableLevels = new ArrayList<>();
    private Map<String, Map<ActivityProgressState, Integer>> counts = new HashMap<>();

    /** Levels of the features on the map (see {@link #setMapLevels}); read on the disk thread. */
    private volatile java.util.Set<String> mapLevels = new java.util.LinkedHashSet<>();

    /** Opacity values as defined in the style, keyed by style URI, layer id and property name. */
    private final Map<String, Expression> originalOpacity = new HashMap<>();

    /**
     * @param panel the inflated {@code view_activity_progress_panel}; may be null on layouts that do
     *              not include it, in which case every call is a no-op
     */
    public ActivityProgressPanel(@Nullable View panel) {
        this.panel = panel;
        this.header = panel == null ? null : panel.findViewById(R.id.activity_progress_header);
        this.rows = panel == null ? null : panel.findViewById(R.id.activity_progress_rows);
        this.levelSpinner = panel == null ? null : panel.findViewById(R.id.activity_progress_level_spinner);
        if (header != null) {
            header.setOnClickListener(v -> {
                expanded = !expanded;
                rows.setVisibility(expanded ? View.VISIBLE : View.GONE);
                updateHeader();
            });
        }
        if (levelSpinner != null) {
            levelSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    String chosen = position <= 0 || position > selectableLevels.size()
                            ? null : selectableLevels.get(position - 1);
                    if (chosen == null ? focusedLevel != null : !chosen.equals(focusedLevel)) {
                        focus(chosen);
                    }
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {
                    // Keep the current focus.
                }
            });
        }
    }

    /** The geographic level chosen in the dropdown, or null when "All levels" is selected. */
    @Nullable
    public String getFocusedLevel() {
        return focusedLevel;
    }

    public void setMap(@Nullable MapboxMap map) {
        this.map = map;
    }

    /**
     * Levels of the features drawn on the map. They are added to the level dropdown even when they
     * have no progress row (e.g. sites with no task). Site points are never selectable.
     */
    public void setMapLevels(@Nullable java.util.Collection<String> levels) {
        java.util.LinkedHashSet<String> result = new java.util.LinkedHashSet<>();
        if (levels != null) {
            for (String level : levels) {
                if (level != null && !level.isEmpty() && !"sitepoint".equalsIgnoreCase(level)) {
                    result.add(level);
                }
            }
        }
        mapLevels = result;
    }

    /** Reloads the counts off the main thread and rebinds the panel. */
    public void refresh() {
        if (panel == null) {
            return;
        }
        String planId = PreferencesUtil.getInstance().getCurrentPlanId();
        RevealApplication application = RevealApplication.getInstance();
        application.getAppExecutors().diskIO().execute(() -> {
            Map<String, Map<ActivityProgressState, Integer>> loaded = new HashMap<>();
            List<String> order = null;
            try {
                loaded = application.getActivityProgressRepository().getCountsByLevel(planId);
                PlanDefinition plan = application.getPlanDefinitionRepository().findPlanDefinitionById(planId);
                if (plan != null) {
                    order = plan.getHierarchyGeographicLevels();
                }
            } catch (Exception e) {
                Timber.tag("ActivityProgress").w(e, "Unable to load progress counts for the panel");
            }
            List<String> ordered = orderLevels(loaded, order);
            List<String> selectable = selectableLevels(ordered, order);
            for (String mapLevel : mapLevels) {
                if (!selectable.contains(mapLevel)) {
                    selectable.add(mapLevel);
                }
            }
            Map<String, Map<ActivityProgressState, Integer>> finalCounts = loaded;
            application.getAppExecutors().mainThread().execute(() -> bind(ordered, selectable, finalCounts));
        });
    }

    // ---------------------------------------------------------------------------------------
    // Binding
    // ---------------------------------------------------------------------------------------

    private void bind(List<String> orderedLevels, List<String> selectable,
                      Map<String, Map<ActivityProgressState, Integer>> loadedCounts) {
        levels = orderedLevels;
        selectableLevels = selectable;
        counts = loadedCounts;

        // Hidden only when there is no level to choose. Levels without progress rows (no tasks yet, e.g. a user who
        // creates S4 tasks on the device) still come from the plan hierarchy and the drawn map features.
        if (selectableLevels.isEmpty()) {
            panel.setVisibility(View.GONE);
            if (focusedLevel != null) {
                focusedLevel = null;
                applyFocus();
            }
            return;
        }
        panel.setVisibility(View.VISIBLE);

        // The focused level may have disappeared (e.g. plan changed).
        if (focusedLevel != null && !selectableLevels.contains(focusedLevel)) {
            focusedLevel = null;
        }

        bindSpinner();
        bindRows();
        updateHeader();
        applyFocus();
    }

    private void bindSpinner() {
        if (levelSpinner == null) {
            return;
        }
        List<String> labels = new ArrayList<>();
        labels.add(panel.getContext().getString(R.string.activity_progress_all_levels));
        for (String level : selectableLevels) {
            labels.add(displayName(level));
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(panel.getContext(),
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        levelSpinner.setAdapter(adapter);
        int position = focusedLevel == null ? 0 : selectableLevels.indexOf(focusedLevel) + 1;
        levelSpinner.setSelection(Math.max(position, 0), false);
    }

    private void bindRows() {
        rows.removeAllViews();
        rows.setVisibility(expanded ? View.VISIBLE : View.GONE);
        rows.addView(buildRow(panel.getContext().getString(R.string.activity_progress_all_levels),
                totals(), focusedLevel == null));
        for (String level : levels) {
            String label = level == null
                    ? panel.getContext().getString(R.string.activity_progress_unknown_level)
                    : displayName(level);
            rows.addView(buildRow(label, counts.get(level), level != null && level.equals(focusedLevel)));
        }
    }

    private void focus(@Nullable String level) {
        focusedLevel = level;
        bindRows();
        applyFocus();
    }

    private void updateHeader() {
        if (header == null) {
            return;
        }
        String title = panel.getContext().getString(R.string.activity_progress_panel_title);
        header.setText((expanded ? "\u25BE " : "\u25B8 ") + title);
    }

    private TextView buildRow(String label, @Nullable Map<ActivityProgressState, Integer> levelCounts,
                              boolean selected) {
        TextView row = new TextView(panel.getContext());
        int padH = dp(6);
        int padV = dp(4);
        row.setPadding(padH, padV, padH, padV);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        row.setTextColor(Color.parseColor("#1C2430"));
        if (selected) {
            row.setBackgroundColor(Color.parseColor("#E4F3F6"));
            row.setTypeface(row.getTypeface(), Typeface.BOLD);
        }

        SpannableStringBuilder text = new SpannableStringBuilder(label);
        text.append("   ");
        for (ActivityProgressState state : ActivityProgressState.values()) {
            int count = levelCounts == null || levelCounts.get(state) == null ? 0 : levelCounts.get(state);
            if (count == 0 && !state.isAlwaysShown()) {
                continue;
            }
            int start = text.length();
            text.append("\u25CF");
            text.setSpan(new ForegroundColorSpan(Color.parseColor(state.getColorHex())), start, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.append(" ").append(String.valueOf(count)).append("  ");
        }
        row.setText(text);
        return row;
    }

    private Map<ActivityProgressState, Integer> totals() {
        Map<ActivityProgressState, Integer> total = new HashMap<>();
        for (Map<ActivityProgressState, Integer> levelCounts : counts.values()) {
            for (Map.Entry<ActivityProgressState, Integer> entry : levelCounts.entrySet()) {
                Integer current = total.get(entry.getKey());
                total.put(entry.getKey(), (current == null ? 0 : current) + entry.getValue());
            }
        }
        return total;
    }

    /** Plan order first, then other known levels, then the unknown (null) level last. */
    @NonNull
    static List<String> orderLevels(Map<String, ?> counts, @Nullable List<String> planOrder) {
        List<String> ordered = new ArrayList<>();
        if (planOrder != null) {
            for (String level : planOrder) {
                if (level != null && counts.containsKey(level)) {
                    ordered.add(level);
                }
            }
        }
        List<String> others = new ArrayList<>();
        for (String level : counts.keySet()) {
            if (level != null && !ordered.contains(level)) {
                others.add(level);
            }
        }
        Collections.sort(others);
        ordered.addAll(others);
        if (counts.containsKey(null)) {
            ordered.add(null);
        }
        return ordered;
    }

    /** Every plan level in hierarchy order, then other levels with progress rows. No nulls. */
    @NonNull
    static List<String> selectableLevels(@NonNull List<String> orderedWithCounts,
                                         @Nullable List<String> planOrder) {
        List<String> selectable = new ArrayList<>();
        if (planOrder != null) {
            for (String level : planOrder) {
                if (level != null && !selectable.contains(level)) {
                    selectable.add(level);
                }
            }
        }
        for (String level : orderedWithCounts) {
            if (level != null && !selectable.contains(level)) {
                selectable.add(level);
            }
        }
        return selectable;
    }

    private static String displayName(String level) {
        String name = level.replace('_', ' ').trim();
        return name.isEmpty() ? level : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                panel.getResources().getDisplayMetrics());
    }

    // ---------------------------------------------------------------------------------------
    // Map focus (geographic level selector)
    // ---------------------------------------------------------------------------------------

    /**
     * Dims the reveal data layers outside the focused level, or restores the style's own opacity
     * when no level is focused. The style's opacity is kept for the focused level.
     */
    private void applyFocus() {
        if (map == null) {
            return;
        }
        try {
            map.getStyle(style -> {
                if (!style.isFullyLoaded()) {
                    return;
                }
                for (String layerId : DATA_LAYER_IDS) {
                    Layer layer = style.getLayer(layerId);
                    if (layer != null) {
                        applyFocus(style, layer);
                    }
                }
            });
        } catch (Exception e) {
            Timber.tag("ActivityProgress").w(e, "Unable to apply level focus");
        }
    }

    private void applyFocus(Style style, Layer layer) {
        try {
            if (layer instanceof FillLayer) {
                FillLayer fill = (FillLayer) layer;
                Expression opacity = focused(original(style, layer, "fill-opacity", fill.getFillOpacity()));
                fill.setProperties(PropertyFactory.fillOpacity(opacity));
            } else if (layer instanceof LineLayer) {
                LineLayer line = (LineLayer) layer;
                Expression opacity = focused(original(style, layer, "line-opacity", line.getLineOpacity()));
                line.setProperties(PropertyFactory.lineOpacity(opacity));
            } else if (layer instanceof CircleLayer) {
                CircleLayer circle = (CircleLayer) layer;
                Expression opacity = focused(original(style, layer, "circle-opacity", circle.getCircleOpacity()));
                Expression stroke = focused(original(style, layer, "circle-stroke-opacity",
                        circle.getCircleStrokeOpacity()));
                circle.setProperties(PropertyFactory.circleOpacity(opacity),
                        PropertyFactory.circleStrokeOpacity(stroke));
            }
        } catch (Exception e) {
            // e.g. a zoom-based opacity in the style cannot be nested inside "case".
            Timber.tag("ActivityProgress").w(e, "Unable to apply level focus to layer %s", layer.getId());
        }
    }

    /** The style's own opacity for the property, read once per style and layer. */
    @NonNull
    private Expression original(Style style, Layer layer, String property, PropertyValue<Float> current) {
        String key = style.getUri() + "|" + layer.getId() + "|" + property;
        Expression original = originalOpacity.get(key);
        if (original == null) {
            if (current != null && current.isExpression() && current.getExpression() != null) {
                original = current.getExpression();
            } else if (current != null && current.getValue() != null) {
                original = Expression.literal(current.getValue());
            } else {
                original = Expression.literal(1f);
            }
            originalOpacity.put(key, original);
        }
        return original;
    }

    /** Original opacity for the focused level (or everything when none), dimmed otherwise. */
    @NonNull
    private Expression focused(@NonNull Expression original) {
        if (focusedLevel == null) {
            return original;
        }
        return Expression.switchCase(
                Expression.eq(Expression.get(Constants.Properties.PROGRESS_GEOGRAPHIC_LEVEL),
                        Expression.literal(focusedLevel)),
                original,
                Expression.literal(DIMMED_OPACITY));
    }
}
