package org.smartregister.reveal.p2p.model;

import java.util.Collections;
import java.util.List;

public class P2pCategoryCounts {
    private final int plansCount;
    private final int locationsCount;
    private final int tasksCount;
    private final int eventsCount;
    private final List<String> planTitles;
    private final List<String> locationNames;
    private final List<String> taskSummaries;

    public P2pCategoryCounts(int plansCount, int locationsCount, int tasksCount,
                             int eventsCount, List<String> planTitles, List<String> locationNames,
                             List<String> taskSummaries) {
        this.plansCount = plansCount;
        this.locationsCount = locationsCount;
        this.tasksCount = tasksCount;
        this.eventsCount = eventsCount;
        this.planTitles = planTitles != null ? planTitles : Collections.emptyList();
        this.locationNames = locationNames != null ? locationNames : Collections.emptyList();
        this.taskSummaries = taskSummaries != null ? taskSummaries : Collections.emptyList();
    }

    public int getPlansCount() { return plansCount; }
    public int getLocationsCount() { return locationsCount; }
    public int getTasksCount() { return tasksCount; }
    public int getEventsCount() { return eventsCount; }
    public List<String> getPlanTitles() { return planTitles; }
    public List<String> getLocationNames() { return locationNames; }
    public List<String> getTaskSummaries() { return taskSummaries; }
}
