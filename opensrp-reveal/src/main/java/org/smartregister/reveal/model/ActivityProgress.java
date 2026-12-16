package org.smartregister.reveal.model;

import java.util.Map;
import java.util.Objects;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The evaluated state of a location for a plan (one row per plan and location), with the task
 * counts it was evaluated from. Computed on the client and synced to the server.
 *
 * <p>Field names are the JSON wire names of the server's {@code ActivityProgressDto}. The sync
 * status is local only ({@code transient}, never serialised).</p>
 */
@Getter
@Setter
@NoArgsConstructor
public class ActivityProgress {

    private String planIdentifier;
    private String locationIdentifier;
    private ActivityProgressState state;
    private int total;
    private int notVisited;
    private int inProgress;
    private int complete;
    /**
     * Task count per normalised business status ({@code ActivityProgressEvaluator.normalise}), the
     * facts plan config rules are evaluated against. Wire name matches the server DTO.
     */
    private Map<String, Integer> statusCounts;
    private Long serverVersion;

    /** One of BaseRepository.TYPE_Created / TYPE_Unsynced / TYPE_Synced. Not sent to the server. */
    private transient String syncStatus;

    /**
     * The location's geographic level name (an entry of the plan's hierarchyGeographicLevels), used
     * to count rows per level. Local only: not sent to the server and not part of the evaluated
     * values, so {@link #sameValuesAs(ActivityProgress)} ignores it.
     */
    private transient String geographicLevel;

    public ActivityProgress(String planIdentifier, String locationIdentifier,
                            ActivityProgressState state, int total, int notVisited, int inProgress,
                            int complete, Map<String, Integer> statusCounts) {
        this.planIdentifier = planIdentifier;
        this.locationIdentifier = locationIdentifier;
        this.state = state;
        this.total = total;
        this.notVisited = notVisited;
        this.inProgress = inProgress;
        this.complete = complete;
        this.statusCounts = statusCounts;
    }

    /** True when the evaluated values (not the sync metadata) are the same. */
    public boolean sameValuesAs(ActivityProgress other) {
        return other != null
                && state == other.state
                && total == other.total
                && notVisited == other.notVisited
                && inProgress == other.inProgress
                && complete == other.complete
                && Objects.equals(statusCounts, other.statusCounts);
    }
}
