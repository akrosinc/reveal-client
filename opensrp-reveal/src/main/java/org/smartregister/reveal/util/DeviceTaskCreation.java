package org.smartregister.reveal.util;

import org.apache.commons.lang3.StringUtils;
import org.smartregister.domain.Action;
import org.smartregister.domain.Location;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.service.UserService;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import timber.log.Timber;

/**
 * Rules for tasks created on the device by the user (permission CREATE_TASK from the login response).
 * A user may create a task for a permitted action at every location at or below an assigned location,
 * at any level. The server re-checks on /rest/v2/task/add (permission, template flag and the
 * assignment's action list), so this class does not look at the assignment's action list.
 */
public final class DeviceTaskCreation {

    private static final int MAX_HOPS = 20;

    private DeviceTaskCreation() {
    }

    private static UserService userService() {
        return RevealApplication.getInstance().getContext().userService();
    }

    /** Titles of the actions the user may create (login permission CREATE_TASK); empty when none. */
    public static Set<String> creatableTitles() {
        try {
            return userService().fetchCreateTaskActionTitles();
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
            return new HashSet<>();
        }
    }

    /** True when the user has any CREATE_TASK permission at all (cheap check before drawing). */
    public static boolean hasAnyPermission() {
        return !creatableTitles().isEmpty();
    }

    /** True when the location, or one of its ancestors, is a location assigned to the user. */
    public static boolean isInAssignment(String locationId) {
        if (StringUtils.isBlank(locationId)) {
            return false;
        }
        Set<String> assigned;
        try {
            assigned = userService().fetchJurisdictionIds();
        } catch (Exception e) {
            // the preference is absent before the first login with jurisdiction ids
            return false;
        }
        if (assigned == null || assigned.isEmpty()) {
            return false;
        }
        String id = locationId;
        for (int hop = 0; hop < MAX_HOPS && id != null; hop++) {
            if (assigned.contains(id)) {
                return true;
            }
            Location location = Utils.getLocationById(id);
            if (location == null || location.getProperties() == null) {
                return false;
            }
            id = location.getProperties().getParentId();
        }
        return false;
    }

    /**
     * Actions of the current plan the user may create at the location: the title is in the permission,
     * the action has a form (otherwise no form opens) and the location is in the user's assignment.
     */
    public static List<Action> creatableActions(String locationId) {
        List<Action> result = new ArrayList<>();
        Set<String> titles = creatableTitles();
        if (titles.isEmpty() || !isInAssignment(locationId)) {
            return result;
        }
        try {
            PlanDefinition plan = RevealApplication.getInstance().getPlanDefinitionRepository()
                    .findPlanDefinitionById(PreferencesUtil.getInstance().getCurrentPlanId());
            if (plan == null || plan.getActions() == null) {
                return result;
            }
            for (Action action : plan.getActions()) {
                String code = action.getCode() != null ? action.getCode() : action.getTitle();
                if (code != null && titles.contains(code) && action.getForm() != null) {
                    result.add(action);
                }
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }
        Timber.tag("TaskRender").d("creatableActions location=%s -> %d", locationId, result.size());
        return result;
    }

    public static boolean canCreateAt(String locationId) {
        return !creatableActions(locationId).isEmpty();
    }
}
