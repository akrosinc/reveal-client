package org.smartregister.reveal.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.smartregister.reveal.util.Constants.BusinessStatus;

/**
 * Evaluated state of a location (for a plan), derived from the location's parent tasks.
 *
 * <p>Rule, in this order, over parent tasks only:</p>
 * <ol>
 *     <li>no tasks: no state (there is no {@code ActivityProgress} row and no fill)</li>
 *     <li>every task is "Not Visited": {@link #NOT_STARTED}</li>
 *     <li>no task is "Not Visited" and none is "In Progress": {@link #COMPLETE}</li>
 *     <li>otherwise: {@link #IN_PROGRESS}</li>
 * </ol>
 * <p>A complete location therefore returns to in progress as soon as a new "Not Visited" task is
 * added to it. Canceled and Not Relevant are deliberately not modelled yet.</p>
 *
 * <p>The names match the server enum {@code ActivityProgressStateEnum}; they travel as JSON.</p>
 */
public enum ActivityProgressState {

    // Built-in states: always shown in the progress panel, and the only ones the default
    // evaluation produces.
    NOT_STARTED("#FBC02D", true),   // yellow
    IN_PROGRESS("#1E88E5", true),   // blue
    COMPLETE("#43A047", true),      // green

    // Palette states for plan-config rules. The names only identify a colour; what a colour means
    // is decided by the plan's rules. Shown in the panel only when a location has that state.
    RED("#D32F2F", false),
    ORANGE("#FB8C00", false),
    PURPLE("#8E24AA", false),
    TEAL("#00897B", false),
    PINK("#EC407A", false),
    BROWN("#6D4C41", false),
    GREY("#9E9E9E", false),
    BLACK("#212121", false);

    /** Fill colour for polygons that have no {@code ActivityProgress} row: fully transparent. */
    public static final String NO_FILL_COLOR = "rgba(0,0,0,0)";

    private final String colorHex;
    private final boolean alwaysShown;

    ActivityProgressState(String colorHex, boolean alwaysShown) {
        this.colorHex = colorHex;
        this.alwaysShown = alwaysShown;
    }

    public String getColorHex() {
        return colorHex;
    }

    /** True for the built-in states, which the progress panel lists even when their count is 0. */
    public boolean isAlwaysShown() {
        return alwaysShown;
    }

    /**
     * Parses a state name coming from a plan rule or the server.
     *
     * @return the state, or {@code null} when the name is blank or not in this enum
     */
    @Nullable
    public static ActivityProgressState fromName(@Nullable String name) {
        if (name == null || name.trim().isEmpty()) {
            return null;
        }
        try {
            return valueOf(name.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Evaluates the state from the task counts.
     *
     * @return the state, or {@code null} when there are no tasks (no row should exist)
     */
    @Nullable
    public static ActivityProgressState evaluate(int total, int notVisited, int inProgress) {
        if (total <= 0) {
            return null;
        }
        if (notVisited >= total) {
            return NOT_STARTED;
        }
        if (notVisited == 0 && inProgress == 0) {
            return COMPLETE;
        }
        return IN_PROGRESS;
    }

    /** A blank business status is treated as "Not Visited", the default for a new task. */
    public static boolean isNotVisited(@Nullable String businessStatus) {
        String normalised = normalise(businessStatus);
        return normalised.isEmpty() || normalised.equals(normalise(BusinessStatus.NOT_VISITED));
    }

    /** Matches "In Progress" regardless of case, spaces or underscores. */
    public static boolean isInProgress(@Nullable String businessStatus) {
        return normalise(businessStatus).equals(normalise(BusinessStatus.IN_PROGRESS));
    }

    @NonNull
    private static String normalise(@Nullable String value) {
        return value == null ? "" : value.trim().replace('_', ' ').toLowerCase();
    }
}
