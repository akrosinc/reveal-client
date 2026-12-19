package org.smartregister.domain.jsonmapping.util;

import java.util.List;

/**
 * A device permission granted to the user's group, e.g. permission CREATE_TASK with the titles of the
 * plan actions the user may create tasks for. Field names equal the server JSON (Gson, no annotations).
 */
public class DevicePermission {

    public static final String CREATE_TASK = "CREATE_TASK";

    public String permission;

    public List<String> actions;
}
