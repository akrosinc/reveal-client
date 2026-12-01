package org.smartregister.reveal.p2p.model;

import java.util.Collections;
import java.util.List;

public class P2pCategoryCounts {
    private final int plansCount;
    private final int locationsCount;
    private final int structuresCount;
    private final int tasksCount;
    private final int eventsCount;
    private final List<String> planTitles;
    private final List<String> locationNames;
    private final List<String> structureSummaries;
    private final List<String> taskSummaries;

    public P2pCategoryCounts(int plansCount, int locationsCount, int structuresCount, int tasksCount,
                             int eventsCount, List<String> planTitles, List<String> locationNames,
                             List<String> structureSummaries, List<String> taskSummaries) {
        this.plansCount = plansCount;
        this.locationsCount = locationsCount;
        this.structuresCount = structuresCount;
        this.tasksCount = tasksCount;
        this.eventsCount = eventsCount;
        this.planTitles = planTitles != null ? planTitles : Collections.emptyList();
        this.locationNames = locationNames != null ? locationNames : Collections.emptyList();
        this.structureSummaries = structureSummaries != null ? structureSummaries : Collections.emptyList();
        this.taskSummaries = taskSummaries != null ? taskSummaries : Collections.emptyList();
    }

    public int getPlansCount() { return plansCount; }
    public int getLocationsCount() { return locationsCount; }
    public int getStructuresCount() { return structuresCount; }
    public int getTasksCount() { return tasksCount; }
    public int getEventsCount() { return eventsCount; }
    public List<String> getPlanTitles() { return planTitles; }
    public List<String> getLocationNames() { return locationNames; }
    public List<String> getStructureSummaries() { return structureSummaries; }
    public List<String> getTaskSummaries() { return taskSummaries; }
}
