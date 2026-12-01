package org.smartregister.location.helper;

import static org.smartregister.AllConstants.OPERATIONAL_AREAS;

import android.util.Log;
import android.util.Pair;
import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import com.google.gson.reflect.TypeToken;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.commons.lang3.StringUtils;
import org.smartregister.AllConstants;
import org.smartregister.CoreLibrary;
import org.smartregister.domain.form.FormLocation;
import org.smartregister.domain.jsonmapping.Location;
import org.smartregister.domain.jsonmapping.util.LocationTree;
import org.smartregister.domain.jsonmapping.util.TreeNode;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.util.AssetHandler;
import org.smartregister.util.Utils;
import timber.log.Timber;


public class LocationHelper {

    private static LocationHelper instance;
    private String childLocationId;
    private String parentLocationId;
    private List<String> locationIds;
    private List<String> locationNames;
    private List<String> locationNameHierarchy;
    private Map<String, Pair<String, String>> childAndParentLocationIds;
    private String defaultLocation;

    private List<String> ALLOWED_LEVELS;
    private List<String> ADVANCED_DATA_CAPTURE_LEVELS;

    private String DEFAULT_LOCATION_LEVEL;
    private AllSharedPreferences allSharedPreferences = CoreLibrary.getInstance().context().allSharedPreferences();
    private final Map<String, LocationTree> locationTreeMap = new ConcurrentHashMap<>();

    private LocationHelper(List<String> allowedLevels, String defaultLocationLevel) {

        locationHelperCore(allowedLevels, defaultLocationLevel);
    }

    private LocationHelper(List<String> allowedLevels, String defaultLocationLevel, List<String> advancedDataCaptureStrategies) {

        locationHelperCore(allowedLevels, defaultLocationLevel);
        this.ADVANCED_DATA_CAPTURE_LEVELS = advancedDataCaptureStrategies;
    }

    private void locationHelperCore(List<String> allowedLevels, String defaultLocationLevel) {
        childAndParentLocationIds = new HashMap<>();
        setParentAndChildLocationIds(getDefaultLocation());
        this.ALLOWED_LEVELS = allowedLevels;
        this.DEFAULT_LOCATION_LEVEL = defaultLocationLevel;
    }

    public static void init(List<String> allowedLevels, String defaultLocationLevel) {
        if (instance == null && StringUtils.isNotEmpty(defaultLocationLevel) && allowedLevels != null && allowedLevels.contains(defaultLocationLevel)) {
            instance = new LocationHelper(allowedLevels, defaultLocationLevel);

        }
    }

    public static void init(List<String> allowedLevels, String defaultLocationLevel, List<String> advancedDataCaptureStrategies) {
        if (instance == null && StringUtils.isNotEmpty(defaultLocationLevel) && allowedLevels != null && allowedLevels.contains(defaultLocationLevel)) {
            instance = new LocationHelper(allowedLevels, defaultLocationLevel, advancedDataCaptureStrategies);

        }
    }

    public static LocationHelper getInstance() {
        return instance;
    }

    public String locationIdsFromHierarchy() {
        if (Utils.isEmptyCollection(locationIds)) {
            locationIds = locationsFromHierarchy(true, null);
        }

        if (!Utils.isEmptyCollection(locationIds)) {
            return StringUtils.join(locationIds, ",");
        }
        return null;
    }

    public List<String> locationNamesFromHierarchy(String defaultLocation) {
        if (Utils.isEmptyCollection(locationNames)) {
            locationNames = locationsFromHierarchy(false, defaultLocation);
        }
        return locationNames;
    }

    public List<String> locationsFromHierarchy(boolean fetchLocationIds, String defaultLocation) {
        List<String> locations = new ArrayList<>();
        try {
            LinkedHashMap<String, TreeNode<String, Location>> map = map();
            if (!Utils.isEmptyMap(map)) {
                for (Map.Entry<String, TreeNode<String, Location>> entry : map.entrySet()) {
                    List<String> foundLocations = extractLocations(entry.getValue(), fetchLocationIds, defaultLocation);

                    if (!Utils.isEmptyCollection(foundLocations)) {
                        locations.addAll(foundLocations);
                    }
                }
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }
        return locations;
    }

    public String getDefaultLocation() {
        if (StringUtils.isBlank(defaultLocation)) {
            List<String> rawDefaultLocation = generateDefaultLocationHierarchy(ALLOWED_LEVELS);

            if (!Utils.isEmptyCollection(rawDefaultLocation)) {
                defaultLocation = rawDefaultLocation.get(rawDefaultLocation.size() - 1);
            }

        }
        return defaultLocation;
    }

    public String getOpenMrsLocationId(@NonNull String locationName) {
        if (StringUtils.isBlank(locationName)) {
            return null;
        }

        String response = locationName;
        try {
            LinkedHashMap<String, TreeNode<String, Location>> map = map();
            if (!Utils.isEmptyMap(map)) {
                for (Map.Entry<String, TreeNode<String, Location>> entry : map.entrySet()) {
                    String curResult = getOpenMrsLocationId(locationName, entry.getValue());
                    if (StringUtils.isNotBlank(curResult)) {
                        response = curResult;
                        break;
                    }
                }
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }
        return response;
    }

    public String getOpenMrsLocationName(String locationId) {
        if (StringUtils.isBlank(locationId)) {
            Timber.tag("Reveal Exception").w("Location id is null");
            return null;
        }

        String response = locationId;
        try {
            LinkedHashMap<String, TreeNode<String, Location>> map = map();
            if (!Utils.isEmptyMap(map)) {
                for (Map.Entry<String, TreeNode<String, Location>> entry : map.entrySet()) {
                    String curResult = getOpenMrsLocationName(locationId, entry.getValue());
                    if (StringUtils.isNotBlank(curResult)) {
                        response = curResult;
                        break;
                    }
                }
            } else {
                Timber.tag("Reveal Exception").w("locationData doesn't have locationHierarchy");
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }

        return response;
    }

    /**
     * This method returns the name hierarchy of a location given it's id
     *
     * @param locationId        The ID for the location we want the hierarchy for
     * @param onlyAllowedLevels Restrict the location name hierarchy to only the allowed levels
     * @return The name hierarchy (starting with the top-most parent) for the location or {@code NULL} if location id is not found
     */
    public List<String> getOpenMrsLocationHierarchy(String locationId, boolean onlyAllowedLevels) {
        if (StringUtils.isBlank(locationId)) {
            Timber.tag("Reveal Exception").w("Location id is null");
            return new ArrayList<>();
        }
        List<String> response = null;

        try {
            LinkedHashMap<String, TreeNode<String, Location>> map = map();
            if (!Utils.isEmptyMap(map)) {
                for (Map.Entry<String, TreeNode<String, Location>> entry : map.entrySet()) {
                    List<String> curResult = getOpenMrsLocationHierarchy(locationId, entry.getValue(), new ArrayList<>(), onlyAllowedLevels);
                    if (!Utils.isEmptyCollection(curResult)) {
                        response = curResult;
                        break;
                    }
                }
            } else {
                Timber.tag("Reveal Exception").w("locationData doesn't have locationHierarchy");
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }
        return response;
    }

    public List<String> generateDefaultLocationHierarchy(List<String> allowedLevels) {
        return generateDefaultLocationHierarchy(allowedLevels, false);
    }

    public List<String> generateDefaultLocationHierarchy(List<String> allowedLevels, boolean idKeys) {
        if (Utils.isEmptyCollection(allowedLevels)) {
            return new ArrayList<>();
        }

        try {
            String defaultLocationUuid = allSharedPreferences.fetchDefaultLocalityId(allSharedPreferences.fetchRegisteredANM());

            LinkedHashMap<String, TreeNode<String, Location>> map = map();
            if (!Utils.isEmptyMap(map)) {
                for (Map.Entry<String, TreeNode<String, Location>> entry : map.entrySet()) {
                    List<String> curResult = getDefaultLocationHierarchy(defaultLocationUuid, entry.getValue(), new ArrayList<>(), allowedLevels, idKeys);
                    if (!Utils.isEmptyCollection(curResult)) {
                        return curResult;
                    }
                }
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }
        return null;
    }

    public List<FormLocation> generateLocationHierarchyTree(boolean withOtherOption, List<String> allowedLevels) {
        LinkedHashMap<String, TreeNode<String, Location>> map = map();
        return generateLocationHierarchyTree(withOtherOption, allowedLevels, map, false);
    }

    public List<FormLocation> generateLocationHierarchyTree(boolean withOtherOption, List<String> allowedLevels, boolean idKey) {
        LinkedHashMap<String, TreeNode<String, Location>> map = map();
        return generateLocationHierarchyTree(withOtherOption, allowedLevels, map, idKey);
    }

    public List<FormLocation> generateLocationHierarchyTree(boolean withOtherOption, List<String> allowedLevels, Map<String, TreeNode<String, Location>> map) {
        return generateLocationHierarchyTree(withOtherOption,allowedLevels,map,false);
    }

    public List<FormLocation> generateLocationHierarchyTree(boolean withOtherOption, List<String> allowedLevels, Map<String, TreeNode<String, Location>> map, boolean idKey) {
        if (Utils.isEmptyCollection(allowedLevels)) {
            return new ArrayList<>();
        }

        List<FormLocation> formLocationList = new ArrayList<>();
        try {
            if (!Utils.isEmptyMap(map)) {
                for (Map.Entry<String, TreeNode<String, Location>> entry : map.entrySet()) {
                    List<FormLocation> foundLocationList = getFormJsonData(entry.getValue(), allowedLevels,idKey);
                    if (!Utils.isEmptyCollection(foundLocationList)) {
                        formLocationList.addAll(foundLocationList);
                    }
                }
            }

            formLocationList = sortTreeViewQuestionOptions(formLocationList);
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }

        if (withOtherOption) {
            FormLocation other = new FormLocation();
            other.name = "Other";
            other.key = "Other";
            other.level = "";
            formLocationList.add(other);
        }
        return formLocationList;
    }

    public String getReadableName(String name) {
        if (StringUtils.isBlank(name)) {
            return "";
        }
        String readableName = name;
        if (readableName.contains(":")) {
            String[] splitName = readableName.split(":");
            readableName = splitName[splitName.length - 1].trim();
        }
        return readableName;
    }

    // Private methods
    private List<String> extractLocations(TreeNode<String, Location> rawLocationData, boolean fetchLocationIds, String defaultLocation) {

        List<String> locationList = new ArrayList<>();
        try {
            if (rawLocationData == null) {
                return null;
            }
            Location node = rawLocationData.getNode();
            if (node == null) {
                return null;
            }
            String value = fetchLocationIds ? node.getLocationId() : node.getName();
            Set<String> levels = node.getTags();

            if (!Utils.isEmptyCollection(levels)) {
                for (String level : levels) {
                    if (ALLOWED_LEVELS.contains(level)) {

                        if (!fetchLocationIds && DEFAULT_LOCATION_LEVEL.equals(level) && defaultLocation != null && !defaultLocation.equals(value)) {
                            return locationList;
                        }

                        locationList.add(value);
                    }
                }

            }

            LinkedHashMap<String, TreeNode<String, Location>> childMap = childMap(rawLocationData);
            if (!Utils.isEmptyMap(childMap)) {
                for (Map.Entry<String, TreeNode<String, Location>> childEntry : childMap.entrySet()) {
                    List<String> childLocations = extractLocations(childEntry.getValue(), fetchLocationIds, defaultLocation);
                    if (!Utils.isEmptyCollection(childLocations)) {
                        locationList.addAll(childLocations);
                    }
                }
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }

        return locationList;
    }

    private String getOpenMrsLocationId(String locationName, TreeNode<String, Location> openMrsLocations) {
        try {
            if (openMrsLocations == null) {
                return null;
            }

            Location node = openMrsLocations.getNode();
            if (node == null) {
                return null;
            }
            String name = node.getName();
            if (locationName.equals(name)) {
                return node.getLocationId();
            }

            LinkedHashMap<String, TreeNode<String, Location>> childMap = childMap(openMrsLocations);
            if (!Utils.isEmptyMap(childMap)) {
                for (Map.Entry<String, TreeNode<String, Location>> childEntry : childMap.entrySet()) {
                    String curResult = getOpenMrsLocationId(locationName, childEntry.getValue());
                    if (StringUtils.isNotBlank(curResult)) {
                        return curResult;
                    }
                }
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }
        return null;
    }

    private String getOpenMrsLocationName(String locationId, TreeNode<String, Location> openMrsLocations) {
        try {
            if (openMrsLocations == null) {
                return null;
            }

            Location node = openMrsLocations.getNode();
            if (node == null) {
                return null;
            }
            String id = node.getLocationId();
            Timber.d("Current location id is %s", id);
            if (locationId.equals(id)) {
                return node.getName();
            }

            LinkedHashMap<String, TreeNode<String, Location>> childMap = childMap(openMrsLocations);
            if (!Utils.isEmptyMap(childMap)) {
                for (Map.Entry<String, TreeNode<String, Location>> childEntry : childMap.entrySet()) {
                    String curResult = getOpenMrsLocationName(locationId, childEntry.getValue());
                    if (StringUtils.isNotBlank(curResult)) {
                        return curResult;
                    }
                }
            } else {
                Timber.d(id + " does not have children");
            }

        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }
        return null;
    }

    public List<String> getDefaultLocationHierarchy(String defaultLocationUuid, TreeNode<String,
            Location> openMrsLocationData, List<String> parents, List<String> allowedLevels) {
        return getDefaultLocationHierarchy(defaultLocationUuid, openMrsLocationData, parents, allowedLevels, false);
    }

    public List<String> getDefaultLocationHierarchy(String defaultLocationUuid, TreeNode<String,
            Location> openMrsLocationData, List<String> parents, List<String> allowedLevels, boolean idValue) {
        try {
            List<String> hierarchy = new ArrayList<>(parents);
            if (openMrsLocationData == null) {
                return null;
            }

            Location node = openMrsLocationData.getNode();
            if (node == null) {
                return null;
            }
            String activePlan = PreferencesUtil.getInstance().getCurrentPlanId();
            Log.d("HIERARCHY_TRACE", "getDefaultLocationHierarchy -> Node: " + node.getName()
                    + " | NodePlanIds: " + node.getPlanIds()
                    + " | ActivePlan: " + activePlan);

           boolean isNodeWithinCurrentPlan = node.getPlanIds().stream()
                    .filter(planId -> PreferencesUtil.getInstance().getCurrentPlanId().equals(planId)).findAny()
                    .isPresent();
            if (!isNodeWithinCurrentPlan) {
                Log.w("HIERARCHY_TRACE", "FILTERED OUT (default): " + node.getName() + " does not match plan " + activePlan);
            }
            Set<String> levels = node.getTags();
            if (!Utils.isEmptyCollection(levels)) {
                for (String level : levels) {
                    if (allowedLevels.stream().filter(allowedLevel -> allowedLevel.equalsIgnoreCase(level)).findAny().isPresent() && isNodeWithinCurrentPlan) {
                        hierarchy.add(idValue? node.getLocationId(): node.getName());
                    }
                }
            }

            if (defaultLocationUuid.equals(node.getLocationId())) {
                return hierarchy;
            }

            LinkedHashMap<String, TreeNode<String, Location>> childMap = childMap(openMrsLocationData);
            if (!Utils.isEmptyMap(childMap)) {
                for (Map.Entry<String, TreeNode<String, Location>> childEntry : childMap.entrySet()) {
                    List<String> curResult = getDefaultLocationHierarchy(defaultLocationUuid, childEntry.getValue(), hierarchy, allowedLevels,idValue);
                    if (!Utils.isEmptyCollection(curResult)) {
                        return curResult;
                    }
                }
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }
        return null;
    }

    private List<FormLocation> getFormJsonData(TreeNode<String, Location> openMrsLocationData,
                                               List<String> allowedLevels, boolean idKey) {
        List<FormLocation> allLocationData = new ArrayList<>();
        try {
            FormLocation formLocation = new FormLocation();

            if (openMrsLocationData == null) {
                return null;
            }

            Location node = openMrsLocationData.getNode();
            if (node == null ) {
                return null;
            }
            String activePlan = PreferencesUtil.getInstance().getCurrentPlanId();
            Log.d("HIERARCHY_TRACE", "getFormJsonData -> Node: " + node.getName()
                    + " | NodePlanIds: " + node.getPlanIds()
                    + " | ActivePlan: " + activePlan);
          boolean isNodeWithinCurrentPlan = node.getPlanIds().stream()
                    .filter(planId -> PreferencesUtil.getInstance().getCurrentPlanId().equals(planId)).findAny()
                    .isPresent();

            if (!isNodeWithinCurrentPlan) {
                Log.w("HIERARCHY_TRACE", "FILTERED OUT (tree item): " + node.getName() + " does not match plan " + activePlan);
            }
            String name = node.getName();
            formLocation.name = getReadableName(name);
            formLocation.key = idKey ? node.getLocationId() : name;

            Set<String> levels =  node.getTags() == null ? new HashSet<>(allowedLevels) : node.getTags();
            formLocation.level = isLocationTagsShownEnabled() && levels != null && !levels.isEmpty() ? levels.iterator().next() : "";


            LinkedHashMap<String, TreeNode<String, Location>> childMap = childMap(openMrsLocationData);
            if (!Utils.isEmptyMap(childMap)) {
                List<FormLocation> children = new ArrayList<>();
                for (Map.Entry<String, TreeNode<String, Location>> childEntry : childMap.entrySet()) {
                    List<FormLocation> childFormLocations = getFormJsonData(childEntry.getValue(), allowedLevels, idKey);
                    if (!Utils.isEmptyCollection(childFormLocations)) {
                        children.addAll(childFormLocations);
                    }
                }

                boolean allowed = false;
                for (String level : levels) {
                    if (allowedLevels.stream().filter(l -> l.equalsIgnoreCase(level)).findAny().isPresent() && isNodeWithinCurrentPlan) {
                        formLocation.nodes = children;
                        allowed = true;
                    }
                }

                if (!allowed)
                    allLocationData.addAll(children);

            }

            for (String level : levels) {
                if (allowedLevels.stream().filter(l -> l.equalsIgnoreCase(level)).findAny().isPresent() && isNodeWithinCurrentPlan) {
                    allLocationData.add(formLocation);
                }
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e);
        }

        return allLocationData;
    }

    @VisibleForTesting
    protected boolean isLocationTagsShownEnabled() {
        return Utils.getBooleanProperty(AllConstants.PROPERTY.LOCATION_PICKER_TAG_SHOWN);
    }

    /**
     * This method sorts the options provided for a native form tree view question
     *
     * @return The sorted options
     */
    private List<FormLocation> sortTreeViewQuestionOptions
    (List<FormLocation> treeViewOptions) {
        if (Utils.isEmptyCollection(treeViewOptions)) {
            return treeViewOptions;
        }

        List<FormLocation> sortedTree = new ArrayList<>();

        HashMap<String, FormLocation> sortMap = new HashMap<>();
        for (FormLocation formLocation : treeViewOptions) {
            sortMap.put(formLocation.name, formLocation);
        }

        List<String> sortedKeys = new ArrayList<>(sortMap.keySet());
        Collections.sort(sortedKeys);

        for (String curOptionName : sortedKeys) {
            FormLocation curOption = sortMap.get(curOptionName);
            if (!Utils.isEmptyCollection(curOption.nodes)) {
                curOption.nodes = sortTreeViewQuestionOptions(curOption.nodes);
            }
            sortedTree.add(curOption);
        }

        return sortedTree;
    }

    /**
     * Maps location name {@param currLocation} to both its parent and child (self) OpenMRS location ids
     * <p>
     * The child location is taken to be the {@param currLocation} and the method attempts to find
     * its location id and that of its parent
     *
     * @return a  {@link Pair} representing the parent and child OpenMRS location ids
     */
    private Pair<String, String> getParentAndChildLocationIds(String currLocation) {

        if (childAndParentLocationIds.containsKey(currLocation)) {
            return childAndParentLocationIds.get(currLocation);
        }

        String currLocationId = getOpenMrsLocationId(currLocation);
        Pair<String, String> result;
        if (currLocationId == null) {
            result = new Pair<>(getDefaultLocation(), getDefaultLocation());
        } else {
            locationNameHierarchy = getOpenMrsLocationHierarchy(currLocationId, true);

            String childLocationName = locationNameHierarchy.get(locationNameHierarchy.size() - 1);
            String parentLocationName = locationNameHierarchy.get(locationNameHierarchy.size() - 1);
            if (locationNameHierarchy.size() > 1) {
                parentLocationName = locationNameHierarchy.get(locationNameHierarchy.size() - 2);
            }

            childLocationId = getOpenMrsLocationId(childLocationName);
            parentLocationId = getOpenMrsLocationId(parentLocationName);

            result = new Pair<>(parentLocationId, childLocationId);
            childAndParentLocationIds.put(currLocation, result);
        }
        return result;
    }

    public void setParentAndChildLocationIds(String currLocation) {

        Pair<String, String> parentAndChildLocationIds = getParentAndChildLocationIds(currLocation);
        setParentLocationId(parentAndChildLocationIds.first);
        setChildLocationId(parentAndChildLocationIds.second);
    }


    public String getParentLocationId() {

        return parentLocationId;
    }

    public String getChildLocationId() {

        return childLocationId;
    }

    public void setParentLocationId(String parentId) {

        parentLocationId = parentId;
    }

    public void setChildLocationId(String childId) {

        childLocationId = childId;
    }

    private List<String> getOpenMrsLocationHierarchy(String locationId,
                                                     TreeNode<String, Location> openMrsLocation,
                                                     List<String> parents, boolean onlyAllowedLevels) {
        List<String> hierarchy = new ArrayList<>(parents);
        if (openMrsLocation == null) {
            return null;
        }

        Location node = openMrsLocation.getNode();
        if (node == null) {
            return null;
        }

        if (onlyAllowedLevels) {
            Set<String> levels = node.getTags();
            if (!Utils.isEmptyCollection(levels)) {
                for (String level : levels) {
                    if (ALLOWED_LEVELS.contains(level)) {
                        hierarchy.add(node.getName());
                    }
                }
            }
        } else {
            hierarchy.add(node.getName());
        }

        String id = node.getLocationId();
        Timber.d("Current location id is %s", id);
        if (locationId.equals(id)) {
            return hierarchy;
        }

        LinkedHashMap<String, TreeNode<String, Location>> childMap = childMap(openMrsLocation);
        if (!Utils.isEmptyMap(childMap)) {
            for (Map.Entry<String, TreeNode<String, Location>> childEntry : childMap.entrySet()) {
                List<String> curResult = getOpenMrsLocationHierarchy(locationId, childEntry.getValue(), hierarchy, onlyAllowedLevels);
                if (!Utils.isEmptyCollection(curResult)) {
                    return curResult;
                }
            }
        } else {
            Timber.d(id + " does not have children");
        }

        return null;
    }


    public LinkedHashMap<String, TreeNode<String, Location>> map() {
        // Original code:
        // String locationData = CoreLibrary.getInstance().context().anmLocationController().get();
        // LocationTree locationTree = AssetHandler.jsonStringToJava(locationData, LocationTree.class);
        // if (locationTree != null) {
        //     return locationTree.getLocationsHierarchy();
        // }
        // return null;

        String hierarchyId = PreferencesUtil.getInstance().getCurrentHierarchyId();
        return map(hierarchyId);
    }

    public LinkedHashMap<String, TreeNode<String, Location>> map(String hierarchyId) {
        String cacheKey = StringUtils.isNotBlank(hierarchyId) ? hierarchyId : "default";
        LocationTree locationTree = locationTreeMap.get(cacheKey);
        if (locationTree == null) {
            String locationData = CoreLibrary.getInstance().context().anmLocationController().get(hierarchyId);
            if (StringUtils.isNotBlank(locationData)) {
                locationTree = AssetHandler.jsonStringToJava(locationData, LocationTree.class);
                if (locationTree != null) {
                    locationTreeMap.put(cacheKey, locationTree);
                }
            }
        }
        if (locationTree != null) {
            return locationTree.getLocationsHierarchy();
        }
        return null;
    }

    public void evictLocationTree(String hierarchyId) {
        if (StringUtils.isNotBlank(hierarchyId)) {
            locationTreeMap.remove(hierarchyId);
            CoreLibrary.getInstance().context().anmLocationController().evict(hierarchyId);
        } else {
            locationTreeMap.clear();
            CoreLibrary.getInstance().context().anmLocationController().evict();
        }
    }

    private LinkedHashMap<String, TreeNode<String, Location>> childMap
            (TreeNode<String, Location> treeNode) {
        if (treeNode.getChildren() != null) {
            return treeNode.getChildren();
        }
        return null;
    }

    public List<String> getAllowedLevels() {
        return ALLOWED_LEVELS;
    }

    public String getDefaultLocationLevel() {
        return DEFAULT_LOCATION_LEVEL;
    }


    public List<String> getLocationIds() {
        return locationIds;
    }

    public List<String> getLocationNames() {
        return locationNames;
    }


    /**
     * Gets list of values for display in the service locations helper for alternative data capture strategies
     */
    public List<String> getAdvancedDataCaptureStrategies() {
        return ADVANCED_DATA_CAPTURE_LEVELS;
    }

    public androidx.core.util.Pair<String, ArrayList<String>> extractLocationHierarchy(List<String> geographicLevels,
            String targetGeographicLevel) {
        Log.d("HIERARCHY_TRACE", "extractLocationHierarchy CALLED with Levels: "
                + geographicLevels + " | TargetLevel: " + targetGeographicLevel);
        // Original code:
        // List<String> operationalAreaLevels = geographicLevels;
        List<String> operationalAreaLevels = new ArrayList<>(geographicLevels);
        operationalAreaLevels.remove(targetGeographicLevel);
        List<String> defaultLocation =  generateDefaultLocationHierarchy(operationalAreaLevels);
        if (defaultLocation != null) {
            List<FormLocation> entireTree = generateLocationHierarchyTree(false,
                    operationalAreaLevels);
            if (!PreferencesUtil.getInstance().isKeycloakConfigured()) { // Only required when fetching hierarchy from openmrs
                List<String> authorizedOperationalAreas = Arrays.asList(
                        StringUtils.split(PreferencesUtil.getInstance().getPreferenceValue(OPERATIONAL_AREAS), ','));
                removeUnauthorizedOperationalAreas(authorizedOperationalAreas, entireTree);
            }

            String entireTreeString = AssetHandler.javaToJsonString(entireTree,
                    new TypeToken<List<FormLocation>>() {
                    }.getType());

            return new androidx.core.util.Pair<>(entireTreeString, new ArrayList<>(defaultLocation));
        } else {
            return null;
        }
    }

    private void removeUnauthorizedOperationalAreas(List<String> operationalAreas, List<FormLocation> entireTree) {
        Log.d("HIERARCHY_TRACE", "Pruning Tree — Authorized Areas list: " + operationalAreas);
        for (FormLocation countryLocation : entireTree) {
            for (FormLocation provinceLocation : countryLocation.nodes) {
                if (provinceLocation.nodes == null) {
                    return;
                }
                for (FormLocation districtLocation : provinceLocation.nodes) {
                    if (districtLocation.nodes == null) {
                        return;
                    }
                    for (FormLocation healthFacilityLocation : districtLocation.nodes) {
                        if (healthFacilityLocation.nodes == null) {
                            return;
                        }
                        List<FormLocation> toRemove = new ArrayList<>();
                        for (FormLocation operationalAreaLocation : healthFacilityLocation.nodes) {
                            if (!operationalAreas.contains(operationalAreaLocation.name)) {
                                toRemove.add(operationalAreaLocation);
                            }
                        }
                        healthFacilityLocation.nodes.removeAll(toRemove);
                    }
                }
            }
        }
    }
}