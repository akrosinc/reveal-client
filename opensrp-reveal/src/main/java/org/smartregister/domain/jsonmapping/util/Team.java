package org.smartregister.domain.jsonmapping.util;

import java.util.List;

public class Team {

    public String teamName;

    public String display;

    public TeamLocation location;

    public String teamIdentifier;

    public String uuid;

    public List<String> organizationIds;

    /** Device permissions of the user's groups (login response), e.g. CREATE_TASK with action titles. */
    public List<DevicePermission> devicePermissions;
}