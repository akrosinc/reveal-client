package org.smartregister.domain;


import com.google.gson.annotations.SerializedName;

import org.joda.time.DateTime;
import org.smartregister.reveal.model.LocationRequest;
import org.smartregister.reveal.model.PersonRequest;

import java.io.Serializable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

@ToString
@Data
public class Task implements Serializable {

    public Task(){

    }

    private static final long serialVersionUID = -9118755114172291102L;

    public enum TaskStatus {

        @SerializedName("Draft")
        DRAFT,
        @SerializedName("Ready")
        READY,
        @SerializedName("Cancelled")
        CANCELLED,
        @SerializedName("In Progress")
        IN_PROGRESS,
        @SerializedName("Completed")
        COMPLETED,
        @SerializedName("Failed")
        FAILED,
        @SerializedName("Archived")
        ARCHIVED;

        private static final Map<String, TaskStatus> lookup = new HashMap<String, TaskStatus>();

        static {
            lookup.put("Draft", TaskStatus.DRAFT);
            lookup.put("Ready", TaskStatus.READY);
            lookup.put("Cancelled", TaskStatus.CANCELLED);
            lookup.put("In Progress", TaskStatus.IN_PROGRESS);
            lookup.put("Completed", TaskStatus.COMPLETED);
            lookup.put("Failed", TaskStatus.FAILED);
            lookup.put("Archived", TaskStatus.ARCHIVED);
        }

        public static TaskStatus get(String algorithm) {
            return lookup.get(algorithm);
        }
    }

    public enum TaskPriority {

        @SerializedName("stat")
        STAT,
        @SerializedName("asap")
        ASAP,
        @SerializedName("urgent")
        URGENT,
        @SerializedName("routine")
        ROUTINE;

        public static TaskPriority get(String priority) {
            if (priority == null)
                throw new IllegalArgumentException("Value is required");
            switch (priority) {
                case "routine":
                    return ROUTINE;
                case "urgent":
                    return URGENT;
                case "asap":
                    return ASAP;
                case "stat":
                    return STAT;
                default:
                    throw new IllegalArgumentException("Not a valid Task priority");
            }

        }
    }

    public static final String[] INACTIVE_TASK_STATUS = new String[] { TaskStatus.CANCELLED.name(),
            TaskStatus.ARCHIVED.name() };

    private String identifier;

    private String planIdentifier;

    private String groupIdentifier;

    private TaskStatus status;

    private String businessStatus;

    private TaskPriority priority;

    private String code;

    private String action;

    private String description;

    private String focus;

    @SerializedName("for")
    private String forEntity;

    private PersonRequest personRequest;

    private LocationRequest locationRequest;

    private Period executionPeriod;

    private DateTime authoredOn;

    private DateTime lastModified;

    private String owner;

    @SerializedName("note")
    private List<Note> notes;

    private long serverVersion;

    private String reasonReference;

    private String location;

    private String requester;

    private String syncStatus;

    private String structureId;

    private Long rowid;

    private Restriction restriction;

    private String householdId;

    private String compoundId;

    private Map<String, String> formPrepopulatedData;

    /**
     * Nullable. When set, this task is a child of the task identified by this ID.
     * Used by {@link org.smartregister.repository.TaskRepository#getTasksByParentId}
     * to fetch all child tasks for a given parent.
     */
    private String parentTaskId;

    /**
     * Extensible task metadata synced from the server's {@code task.details} jsonb column.
     * Currently carries {@code limitCounter}: the number of times this task may be executed
     * before it is closed. Nullable.
     */
    private Details details;

    public Long getServerVersion() {
        return serverVersion;
    }

    public void setServerVersion(Long serverVersion) {
        this.serverVersion = serverVersion;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Restriction implements Serializable {

        private static final long serialVersionUID = 1L;

        private int repetitions;

        private Period period;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Details implements Serializable {

        private static final long serialVersionUID = 1L;

        private Integer limitCounter;

        /**
         * Child tasks only: the parent's pass (capture number, 1-based) this child belongs to.
         * Null while the child belongs to the parent's current, still-open pass.
         */
        private Integer pass;
    }
}
