package org.smartregister.reveal.p2p.data;

import android.content.ContentValues;
import net.sqlcipher.Cursor;
import net.sqlcipher.database.SQLiteDatabase;
import org.joda.time.DateTime;
import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.CoreLibrary;
import org.smartregister.domain.jsonmapping.Location;
import org.smartregister.domain.jsonmapping.util.LocationTree;
import org.smartregister.repository.EventClientRepository;
import org.smartregister.reveal.BuildConfig;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.p2p.model.P2pCategoryCounts;
import org.smartregister.reveal.p2p.model.P2pFormField;
import org.smartregister.reveal.p2p.model.P2pFormItem;
import org.smartregister.reveal.p2p.model.P2pLocationOption;
import org.smartregister.reveal.p2p.transport.FormBatch;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.util.AssetHandler;
import timber.log.Timber;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class P2pFormRepositoryHelper {

    private static final String UNASSIGNED_LOCATION_ID = "__UNASSIGNED_LOCATION__";
    private static final String UNASSIGNED_LOCATION_NAME = "General / Unassigned Location";

    public static class LocationAndFormsData {
        private final List<P2pLocationOption> locations;
        private final List<P2pFormItem> allForms;
        private final int totalPlansCount;

        public LocationAndFormsData(List<P2pLocationOption> locations, List<P2pFormItem> allForms, int totalPlansCount) {
            this.locations = locations;
            this.allForms = allForms;
            this.totalPlansCount = totalPlansCount;
        }

        public List<P2pLocationOption> getLocations() { return locations; }
        public List<P2pFormItem> getAllForms() { return allForms; }
        public int getTotalPlansCount() { return totalPlansCount; }
    }

    public static class OutgoingSyncBundle {
        public final JSONArray plansArray;
        public final JSONArray planSearchArray;
        public final JSONArray locationsArray;
        public final JSONArray structuresArray;
        public final JSONArray tasksArray;
        public final JSONArray clientsArray;
        public final List<P2pFormItem> forms;

        public OutgoingSyncBundle(JSONArray plansArray, JSONArray planSearchArray, JSONArray locationsArray,
                                  JSONArray structuresArray, JSONArray tasksArray, JSONArray clientsArray,
                                  List<P2pFormItem> forms) {
            this.plansArray = plansArray;
            this.planSearchArray = planSearchArray;
            this.locationsArray = locationsArray;
            this.structuresArray = structuresArray;
            this.tasksArray = tasksArray;
            this.clientsArray = clientsArray;
            this.forms = forms;
        }

        public int totalItemsCount() {
            return plansArray.length() + locationsArray.length() + structuresArray.length()
                    + tasksArray.length() + forms.size();
        }

        public String summaryText() {
            List<String> parts = new ArrayList<>();
            if (plansArray.length() > 0) parts.add(plansArray.length() + " Plans");
            if (locationsArray.length() > 0) parts.add(locationsArray.length() + " Locations");
            if (structuresArray.length() > 0) parts.add(structuresArray.length() + " Structures");
            if (tasksArray.length() > 0) parts.add(tasksArray.length() + " Tasks");
            if (!forms.isEmpty()) parts.add(forms.size() + " Events");
            if (parts.isEmpty()) return "0 items";
            return joinStrings(parts, ", ");
        }
    }

    public static class SavedSyncSummary {
        public final int plansSaved;
        public final int locationsSaved;
        public final int structuresSaved;
        public final int tasksSaved;
        public final int clientsSaved;
        public final int eventsSaved;

        public SavedSyncSummary(int plansSaved, int locationsSaved, int structuresSaved,
                                int tasksSaved, int clientsSaved, int eventsSaved) {
            this.plansSaved = plansSaved;
            this.locationsSaved = locationsSaved;
            this.structuresSaved = structuresSaved;
            this.tasksSaved = tasksSaved;
            this.clientsSaved = clientsSaved;
            this.eventsSaved = eventsSaved;
        }

        public int totalSaved() {
            return plansSaved + locationsSaved + structuresSaved + tasksSaved + eventsSaved;
        }

        public String summaryText() {
            List<String> parts = new ArrayList<>();
            if (plansSaved > 0) parts.add(plansSaved + " Plans");
            if (locationsSaved > 0) parts.add(locationsSaved + " Locations");
            if (structuresSaved > 0) parts.add(structuresSaved + " Structures");
            if (tasksSaved > 0) parts.add(tasksSaved + " Tasks");
            if (eventsSaved > 0) parts.add(eventsSaved + " Events");
            if (clientsSaved > 0) parts.add(clientsSaved + " Clients");
            if (parts.isEmpty()) return "0 items";
            return joinStrings(parts, ", ");
        }
    }

    private P2pFormRepositoryHelper() {}

    public static P2pCategoryCounts fetchCategoryCounts(Set<String> selectedLocationIds, List<P2pFormItem> filteredForms) {
        SQLiteDatabase db = RevealApplication.getInstance().getContext().getEventClientRepository().getReadableDatabase();

        List<String> planTitles = new ArrayList<>();
        Cursor planCursor = null;
        try {
            if (selectedLocationIds.isEmpty()) {
                planCursor = db.rawQuery("SELECT _id, json, status FROM plan_definition", null);
            } else {
                String ph = buildPlaceholders(selectedLocationIds.size());
                String[] args = repeatArgs(selectedLocationIds, 3);
                planCursor = db.rawQuery(
                        "SELECT _id, json, status FROM plan_definition WHERE _id IN ("
                                + "SELECT plan_id FROM plan_definition_search WHERE jurisdiction_id IN (" + ph + ") "
                                + "UNION SELECT plan_id FROM task WHERE group_id IN (" + ph + ") "
                                + "UNION SELECT planId FROM event WHERE locationId IN (" + ph + "))",
                        args
                );
            }
            while (planCursor != null && planCursor.moveToNext()) {
                String id = cleanId(planCursor.getString(0));
                String jsonStr = planCursor.getString(1) != null ? planCursor.getString(1) : "";
                String status = cleanId(planCursor.getString(2));
                String title = id;
                try {
                    JSONObject obj = new JSONObject(jsonStr);
                    String t = cleanId(obj.optString("title"));
                    if (t.isEmpty()) t = cleanId(obj.optString("name"));
                    if (!t.isEmpty()) title = t;
                } catch (Exception ignored) {}
                planTitles.add(title + " (" + status + ")");
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to count plans");
        } finally {
            if (planCursor != null) planCursor.close();
        }

        List<String> locationNames = new ArrayList<>();
        Cursor locCursor = null;
        try {
            if (selectedLocationIds.isEmpty()) {
                locCursor = db.rawQuery("SELECT _id, name FROM location", null);
            } else {
                String ph = buildPlaceholders(selectedLocationIds.size());
                locCursor = db.rawQuery(
                        "SELECT _id, name FROM location WHERE _id IN (" + ph + ") OR parent_id IN (" + ph + ")",
                        repeatArgs(selectedLocationIds, 2)
                );
            }
            while (locCursor != null && locCursor.moveToNext()) {
                String id = cleanId(locCursor.getString(0));
                String name = cleanId(locCursor.getString(1));
                locationNames.add(name.isEmpty() ? id : name);
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to count locations");
        } finally {
            if (locCursor != null) locCursor.close();
        }

        List<String> structureSummaries = new ArrayList<>();
        Cursor structCursor = null;
        try {
            if (selectedLocationIds.isEmpty()) {
                structCursor = db.rawQuery("SELECT _id, name, sync_status FROM structure", null);
            } else {
                String ph = buildPlaceholders(selectedLocationIds.size());
                structCursor = db.rawQuery(
                        "SELECT _id, name, sync_status FROM structure WHERE parent_id IN (" + ph + ") OR _id IN (" + ph + ")",
                        repeatArgs(selectedLocationIds, 2)
                );
            }
            while (structCursor != null && structCursor.moveToNext()) {
                String id = cleanId(structCursor.getString(0));
                String rawName = cleanId(structCursor.getString(1));
                String shortId = id.length() > 8 ? id.substring(0, 8) : id;
                String name = rawName.isEmpty() ? "Structure " + shortId : rawName;
                String rawSync = cleanId(structCursor.getString(2));
                String sync = rawSync.isEmpty() ? "Synced" : rawSync;
                structureSummaries.add(name + " • " + sync);
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to count structures");
        } finally {
            if (structCursor != null) structCursor.close();
        }

        List<String> taskSummaries = new ArrayList<>();
        Cursor taskCursor = null;
        try {
            if (selectedLocationIds.isEmpty()) {
                taskCursor = db.rawQuery("SELECT _id, code, business_status, status FROM task", null);
            } else {
                String ph = buildPlaceholders(selectedLocationIds.size());
                taskCursor = db.rawQuery(
                        "SELECT _id, code, business_status, status FROM task WHERE group_id IN (" + ph + ")",
                        selectedLocationIds.toArray(new String[0])
                );
            }
            while (taskCursor != null && taskCursor.moveToNext()) {
                String id = cleanId(taskCursor.getString(0));
                String rawCode = cleanId(taskCursor.getString(1));
                String code = rawCode.isEmpty() ? "Task" : rawCode;
                String bs = cleanId(taskCursor.getString(2));
                String bStatus = bs.isEmpty() ? cleanId(taskCursor.getString(3)) : bs;
                String shortId = id.length() > 8 ? id.substring(0, 8) : id;
                taskSummaries.add(code + " (" + bStatus + ") • " + shortId);
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to count tasks");
        } finally {
            if (taskCursor != null) taskCursor.close();
        }

        return new P2pCategoryCounts(
                planTitles.size(), locationNames.size(), structureSummaries.size(), taskSummaries.size(),
                filteredForms.size(), planTitles, locationNames, structureSummaries, taskSummaries
        );
    }

    public static List<P2pFormItem> fetchItemsForCategories(
            Set<String> selectedLocationIds,
            boolean includePlans,
            boolean includeLocations,
            boolean includeStructures,
            boolean includeTasks,
            boolean includeEvents,
            List<P2pFormItem> filteredEvents
    ) {
        List<P2pFormItem> result = new ArrayList<>();
        SQLiteDatabase db = RevealApplication.getInstance().getContext().getEventClientRepository().getReadableDatabase();

        if (includePlans) {
            Cursor c = null;
            try {
                if (selectedLocationIds.isEmpty()) {
                    c = db.rawQuery("SELECT _id, json, status FROM plan_definition", null);
                } else {
                    String ph = buildPlaceholders(selectedLocationIds.size());
                    c = db.rawQuery(
                            "SELECT _id, json, status FROM plan_definition WHERE _id IN ("
                                    + "SELECT plan_id FROM plan_definition_search WHERE jurisdiction_id IN (" + ph + ") "
                                    + "UNION SELECT plan_id FROM task WHERE group_id IN (" + ph + ") "
                                    + "UNION SELECT planId FROM event WHERE locationId IN (" + ph + "))",
                            repeatArgs(selectedLocationIds, 3)
                    );
                }
                while (c != null && c.moveToNext()) {
                    String id = cleanId(c.getString(0));
                    String jsonStr = c.getString(1) != null ? c.getString(1) : "";
                    String status = cleanId(c.getString(2));
                    String title = id;
                    try {
                        JSONObject obj = new JSONObject(jsonStr);
                        String t = cleanId(obj.optString("title"));
                        if (t.isEmpty()) t = cleanId(obj.optString("name"));
                        if (!t.isEmpty()) title = t;
                    } catch (Exception ignored) {}
                    List<P2pFormField> fields = Arrays.asList(
                            new P2pFormField("Plan ID", id),
                            new P2pFormField("Title", title),
                            new P2pFormField("Status", status.isEmpty() ? "active" : status)
                    );
                    result.add(new P2pFormItem(
                            id, "[Plan] " + title, "", "", "", "",
                            "", status.isEmpty() ? "Synced" : status, "",
                            fields, "Plan ID: " + id, jsonStr, false
                    ));
                }
            } catch (Exception e) {
                Timber.tag("P2pFormRepository").w(e, "Failed to load plans");
            } finally {
                if (c != null) c.close();
            }
        }

        if (includeLocations) {
            Cursor c = null;
            try {
                if (selectedLocationIds.isEmpty()) {
                    c = db.rawQuery("SELECT _id, name, parent_id FROM location", null);
                } else {
                    String ph = buildPlaceholders(selectedLocationIds.size());
                    c = db.rawQuery(
                            "SELECT _id, name, parent_id FROM location WHERE _id IN (" + ph + ") OR parent_id IN (" + ph + ")",
                            repeatArgs(selectedLocationIds, 2)
                    );
                }
                while (c != null && c.moveToNext()) {
                    String id = cleanId(c.getString(0));
                    String name = cleanId(c.getString(1));
                    String parentId = cleanId(c.getString(2));
                    String label = name.isEmpty() ? id : name;
                    List<P2pFormField> fields = Arrays.asList(
                            new P2pFormField("Location ID", id),
                            new P2pFormField("Name", label),
                            new P2pFormField("Parent ID", parentId)
                    );
                    result.add(new P2pFormItem(
                            id, "[Location] " + label, "", "", id, id,
                            label, "Synced", "",
                            fields, "Location ID: " + id, "", false
                    ));
                }
            } catch (Exception e) {
                Timber.tag("P2pFormRepository").w(e, "Failed to load locations");
            } finally {
                if (c != null) c.close();
            }
        }

        if (includeStructures) {
            Cursor c = null;
            try {
                if (selectedLocationIds.isEmpty()) {
                    c = db.rawQuery("SELECT _id, name, parent_id, sync_status FROM structure", null);
                } else {
                    String ph = buildPlaceholders(selectedLocationIds.size());
                    c = db.rawQuery(
                            "SELECT _id, name, parent_id, sync_status FROM structure WHERE parent_id IN (" + ph + ") OR _id IN (" + ph + ")",
                            repeatArgs(selectedLocationIds, 2)
                    );
                }
                while (c != null && c.moveToNext()) {
                    String id = cleanId(c.getString(0));
                    String rawName = cleanId(c.getString(1));
                    String parentId = cleanId(c.getString(2));
                    String rawSync = cleanId(c.getString(3));
                    String shortId = id.length() > 8 ? id.substring(0, 8) : id;
                    String name = rawName.isEmpty() ? "Structure " + shortId : rawName;
                    String sync = rawSync.isEmpty() ? "Synced" : rawSync;
                    List<P2pFormField> fields = Arrays.asList(
                            new P2pFormField("Structure ID", id),
                            new P2pFormField("Name", name),
                            new P2pFormField("Parent ID", parentId),
                            new P2pFormField("Sync Status", sync)
                    );
                    result.add(new P2pFormItem(
                            id, "[Structure] " + name, "", "", parentId, parentId,
                            "", sync, "",
                            fields, "ID: " + shortId + " • " + sync, "", false
                    ));
                }
            } catch (Exception e) {
                Timber.tag("P2pFormRepository").w(e, "Failed to load structures");
            } finally {
                if (c != null) c.close();
            }
        }

        if (includeTasks) {
            Cursor c = null;
            try {
                if (selectedLocationIds.isEmpty()) {
                    c = db.rawQuery("SELECT _id, code, business_status, status, group_id, for_entity FROM task", null);
                } else {
                    String ph = buildPlaceholders(selectedLocationIds.size());
                    c = db.rawQuery(
                            "SELECT _id, code, business_status, status, group_id, for_entity FROM task WHERE group_id IN (" + ph + ")",
                            selectedLocationIds.toArray(new String[0])
                    );
                }
                while (c != null && c.moveToNext()) {
                    String id = cleanId(c.getString(0));
                    String code = cleanId(c.getString(1));
                    String bizStatus = cleanId(c.getString(2));
                    String status = cleanId(c.getString(3));
                    String groupId = cleanId(c.getString(4));
                    String forEntity = cleanId(c.getString(5));
                    String title = code.isEmpty() ? "Task" : code;
                    List<P2pFormField> fields = Arrays.asList(
                            new P2pFormField("Task ID", id),
                            new P2pFormField("Code", title),
                            new P2pFormField("Business Status", bizStatus),
                            new P2pFormField("Status", status),
                            new P2pFormField("For Entity", forEntity)
                    );
                    result.add(new P2pFormItem(
                            id, "[Task] " + title, "", forEntity, groupId, groupId,
                            "", status.isEmpty() ? "Synced" : status, "",
                            fields, bizStatus + " • " + status, "", false
                    ));
                }
            } catch (Exception e) {
                Timber.tag("P2pFormRepository").w(e, "Failed to load tasks");
            } finally {
                if (c != null) c.close();
            }
        }

        if (includeEvents && filteredEvents != null) {
            result.addAll(filteredEvents);
        }

        return result;
    }

    public static OutgoingSyncBundle buildOutgoingSyncBundle(
            Set<String> selectedLocationIds,
            boolean includePlans,
            boolean includeLocations,
            boolean includeStructures,
            boolean includeTasks,
            boolean includeEvents,
            List<P2pFormItem> selectedForms) {
        SQLiteDatabase db = RevealApplication.getInstance().getContext().getEventClientRepository().getReadableDatabase();

        JSONArray plansArray = new JSONArray();
        if (includePlans) {
            if (selectedLocationIds.isEmpty()) {
                plansArray = exportTableToJsonArray(db, "SELECT * FROM plan_definition", null);
            } else {
                String ph = buildPlaceholders(selectedLocationIds.size());
                plansArray = exportTableToJsonArray(db,
                        "SELECT * FROM plan_definition WHERE _id IN ("
                                + "SELECT plan_id FROM plan_definition_search WHERE jurisdiction_id IN (" + ph + ") "
                                + "UNION SELECT plan_id FROM task WHERE group_id IN (" + ph + ") "
                                + "UNION SELECT planId FROM event WHERE locationId IN (" + ph + "))",
                        repeatArgs(selectedLocationIds, 3));
            }
        }

        JSONArray planSearchArray = new JSONArray();
        if (includePlans) {
            if (selectedLocationIds.isEmpty()) {
                planSearchArray = exportTableToJsonArray(db, "SELECT * FROM plan_definition_search", null);
            } else {
                String ph = buildPlaceholders(selectedLocationIds.size());
                planSearchArray = exportTableToJsonArray(db,
                        "SELECT * FROM plan_definition_search WHERE jurisdiction_id IN (" + ph + ") "
                                + "OR plan_id IN (SELECT plan_id FROM task WHERE group_id IN (" + ph + ") "
                                + "UNION SELECT planId FROM event WHERE locationId IN (" + ph + "))",
                        repeatArgs(selectedLocationIds, 3));
            }
        }

        JSONArray locationsArray = new JSONArray();
        if (includeLocations) {
            if (selectedLocationIds.isEmpty()) {
                locationsArray = exportTableToJsonArray(db, "SELECT * FROM location", null);
            } else {
                String ph = buildPlaceholders(selectedLocationIds.size());
                locationsArray = exportTableToJsonArray(db,
                        "SELECT * FROM location WHERE _id IN (" + ph + ") OR parent_id IN (" + ph + ")",
                        repeatArgs(selectedLocationIds, 2));
            }
        }

        JSONArray structuresArray = new JSONArray();
        if (includeStructures) {
            if (selectedLocationIds.isEmpty()) {
                structuresArray = exportTableToJsonArray(db, "SELECT * FROM structure", null);
            } else {
                String ph = buildPlaceholders(selectedLocationIds.size());
                structuresArray = exportTableToJsonArray(db,
                        "SELECT * FROM structure WHERE parent_id IN (" + ph + ") OR _id IN (" + ph + ")",
                        repeatArgs(selectedLocationIds, 2));
            }
        }

        JSONArray tasksArray = new JSONArray();
        if (includeTasks) {
            if (selectedLocationIds.isEmpty()) {
                tasksArray = exportTableToJsonArray(db, "SELECT * FROM task", null);
            } else {
                String ph = buildPlaceholders(selectedLocationIds.size());
                tasksArray = exportTableToJsonArray(db,
                        "SELECT * FROM task WHERE group_id IN (" + ph + ")",
                        selectedLocationIds.toArray(new String[0]));
            }
        }

        JSONArray clientsArray = new JSONArray();
        if (includeEvents) {
            if (selectedLocationIds.isEmpty()) {
                clientsArray = exportTableToJsonArray(db, "SELECT * FROM client", null);
            } else {
                String ph = buildPlaceholders(selectedLocationIds.size());
                clientsArray = exportTableToJsonArray(db,
                        "SELECT * FROM client WHERE locationId IN (" + ph + ")",
                        selectedLocationIds.toArray(new String[0]));
            }
        }

        List<P2pFormItem> formsToSend = includeEvents ? selectedForms : Collections.emptyList();
        return new OutgoingSyncBundle(plansArray, planSearchArray, locationsArray, structuresArray, tasksArray, clientsArray, formsToSend);
    }

    private static JSONArray exportTableToJsonArray(SQLiteDatabase db, String sql, String[] args) {
        JSONArray arr = new JSONArray();
        Cursor cursor = null;
        try {
            cursor = db.rawQuery(sql, args);
            if (cursor != null) {
                String[] colNames = cursor.getColumnNames();
                while (cursor.moveToNext()) {
                    JSONObject row = new JSONObject();
                    for (int i = 0; i < colNames.length; i++) {
                        String col = colNames[i];
                        if ("rowid".equalsIgnoreCase(col)) continue;
                        int type = cursor.getType(i);
                        if (type == Cursor.FIELD_TYPE_NULL) row.put(col, JSONObject.NULL);
                        else if (type == Cursor.FIELD_TYPE_INTEGER) row.put(col, cursor.getLong(i));
                        else if (type == Cursor.FIELD_TYPE_FLOAT) row.put(col, cursor.getDouble(i));
                        else row.put(col, cursor.getString(i));
                    }
                    arr.put(row);
                }
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to export query: %s", sql);
        } finally {
            if (cursor != null) cursor.close();
        }
        return arr;
    }

    public static SavedSyncSummary saveReceivedSyncBundle(
            JSONArray plansArray, JSONArray planSearchArray, JSONArray locationsArray,
            JSONArray structuresArray, JSONArray tasksArray, JSONArray clientsArray,
            List<FormBatch.ReceivedFormRecord> forms) {
        int plansSaved = 0, locationsSaved = 0, structuresSaved = 0, tasksSaved = 0, clientsSaved = 0, eventsSaved = 0;
        try {
            EventClientRepository repo = RevealApplication.getInstance().getContext().getEventClientRepository();
            SQLiteDatabase db = repo.getWritableDatabase();
            db.beginTransaction();
            try {
                plansSaved = importJsonArrayToTable(db, "plan_definition", plansArray);
                importJsonArrayToTable(db, "plan_definition_search", planSearchArray);
                locationsSaved = importJsonArrayToTable(db, "location", locationsArray);
                structuresSaved = importJsonArrayToTable(db, "structure", structuresArray);
                tasksSaved = importJsonArrayToTable(db, "task", tasksArray);
                clientsSaved = importJsonArrayToTable(db, "client", clientsArray);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            eventsSaved = saveReceivedForms(forms);
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to save received sync bundle");
        }
        return new SavedSyncSummary(plansSaved, locationsSaved, structuresSaved, tasksSaved, clientsSaved, eventsSaved);
    }

    private static int importJsonArrayToTable(SQLiteDatabase db, String tableName, JSONArray array) {
        if (array == null || array.length() == 0) return 0;
        Set<String> validColumns = getTableColumns(db, tableName);
        if (validColumns.isEmpty()) return 0;

        int count = 0;
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.optJSONObject(i);
            if (obj == null) continue;
            ContentValues cv = new ContentValues();
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!validColumns.contains(key)) continue;
                if (obj.isNull(key)) {
                    cv.putNull(key);
                } else {
                    Object v = obj.opt(key);
                    if (v instanceof Long) cv.put(key, (Long) v);
                    else if (v instanceof Integer) cv.put(key, ((Integer) v).longValue());
                    else if (v instanceof Double) cv.put(key, (Double) v);
                    else if (v instanceof Float) cv.put(key, ((Float) v).doubleValue());
                    else if (v instanceof Boolean) cv.put(key, ((Boolean) v) ? 1 : 0);
                    else cv.put(key, v != null ? v.toString() : "");
                }
            }
            if (cv.size() > 0) {
                long rowId = db.replace(tableName, null, cv);
                if (rowId != -1L) count++;
            }
        }
        return count;
    }

    private static Set<String> getTableColumns(SQLiteDatabase db, String tableName) {
        Set<String> cols = new HashSet<>();
        Cursor c = null;
        try {
            c = db.rawQuery("PRAGMA table_info(" + tableName + ")", null);
            while (c != null && c.moveToNext()) {
                String name = c.getString(1);
                if (name != null && !name.trim().isEmpty()) cols.add(name);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return cols;
    }

    public static int saveReceivedForms(List<FormBatch.ReceivedFormRecord> records) {
        int savedCount = 0;
        try {
            EventClientRepository repo = RevealApplication.getInstance().getContext().getEventClientRepository();
            for (FormBatch.ReceivedFormRecord rec : records) {
                try {
                    JSONObject eventJson = new JSONObject(rec.rawEventJson);
                    String baseEntityId = cleanId(eventJson.optString("baseEntityId"));
                    if (baseEntityId.isEmpty()) baseEntityId = UUID.randomUUID().toString();
                    String formSubmissionId = cleanId(eventJson.optString("formSubmissionId"));
                    if (formSubmissionId.isEmpty()) {
                        formSubmissionId = !rec.id.trim().isEmpty() ? rec.id : UUID.randomUUID().toString();
                    }
                    eventJson.put("baseEntityId", baseEntityId);
                    eventJson.put("formSubmissionId", formSubmissionId);

                    JSONObject details = eventJson.optJSONObject("details");
                    if (details == null) details = new JSONObject();
                    if (!rec.operationalAreaId.trim().isEmpty()) {
                        details.put("p2pOperationalAreaId", rec.operationalAreaId);
                        if (cleanId(eventJson.optString("locationId")).isEmpty()) {
                            eventJson.put("locationId", rec.operationalAreaId);
                        }
                    }
                    if (!rec.locationName.trim().isEmpty()) {
                        details.put("p2pLocationName", rec.locationName);
                    }
                    eventJson.put("details", details);

                    repo.addEvent(baseEntityId, eventJson);
                    savedCount++;
                } catch (Exception e) {
                    Timber.tag("P2pFormRepository").w(e, "Failed to save received event JSON");
                }
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to access EventClientRepository for saving received forms");
        }
        return savedCount;
    }

    public static boolean createTestFormForLocation(String locationId, String locationName) {
        try {
            EventClientRepository repo = RevealApplication.getInstance().getContext().getEventClientRepository();
            String anm = RevealApplication.getInstance().getContext().allSharedPreferences().fetchRegisteredANM();
            String providerId = (anm != null && !anm.trim().isEmpty()) ? anm : "demo_operator";
            String nowIso = DateTime.now().toString("yyyy-MM-dd'T'HH:mm:ss.SSSZ");
            String submissionId = UUID.randomUUID().toString();
            String entityId = UUID.randomUUID().toString();

            JSONArray obsArray = new JSONArray();
            obsArray.put(makeObs("location_name", locationName));
            obsArray.put(makeObs("spray_status", "Sprayed"));
            obsArray.put(makeObs("household_head", "Test Household (" + locationName + ")"));
            obsArray.put(makeObs("rooms_sprayed", "3"));

            JSONObject detailsObj = new JSONObject();
            detailsObj.put("locationId", locationId);
            detailsObj.put("p2pOperationalAreaId", locationId);
            detailsObj.put("p2pLocationName", locationName);
            String planId = PreferencesUtil.getInstance().getCurrentPlanId();
            detailsObj.put("planIdentifier", planId != null ? planId : "");
            detailsObj.put("appVersionName", BuildConfig.VERSION_NAME);

            JSONObject eventJson = new JSONObject();
            eventJson.put("type", "Event");
            eventJson.put("eventType", "Spray");
            eventJson.put("formSubmissionId", submissionId);
            eventJson.put("baseEntityId", entityId);
            eventJson.put("locationId", locationId);
            eventJson.put("eventDate", nowIso);
            eventJson.put("providerId", providerId);
            eventJson.put("details", detailsObj);
            eventJson.put("obs", obsArray);

            repo.addEvent(entityId, eventJson);
            return true;
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to create test form");
            return false;
        }
    }

    private static JSONObject makeObs(String code, String value) throws Exception {
        JSONObject o = new JSONObject();
        o.put("formSubmissionField", code);
        o.put("fieldCode", code);
        o.put("values", new JSONArray().put(value));
        o.put("humanReadableValues", new JSONArray().put(value));
        return o;
    }

    public static LocationAndFormsData fetchLocationsAndForms() {
        Map<String, String> locationNameById = new LinkedHashMap<>();
        Map<String, String> locationIdByNameLower = new HashMap<>();
        Map<String, String> uuidToLocationId = new HashMap<>();
        Map<String, String> parentIdByLocationId = new HashMap<>();
        Map<String, String> parentNameByLocationId = new HashMap<>();
        Map<String, String> structureToParentLocationId = new HashMap<>();
        Map<String, Integer> structureCountByLocationId = new HashMap<>();
        Map<String, String> taskToGroupLocationId = new HashMap<>();
        Map<String, Integer> taskCountByLocationId = new HashMap<>();
        Map<String, String> clientToLocationId = new HashMap<>();

        SQLiteDatabase db = RevealApplication.getInstance().getContext().getEventClientRepository().getReadableDatabase();

        int totalPlansCount = 0;
        try (Cursor planCursor = db.rawQuery("SELECT count(*) FROM plan_definition", null)) {
            if (planCursor != null && planCursor.moveToFirst()) totalPlansCount = planCursor.getInt(0);
        } catch (Exception ignored) {}

        LocationTree locationTree = null;
        try {
            String anmLocationHierarchy = CoreLibrary.getInstance().context().allSettings().fetchANMLocation();
            if (anmLocationHierarchy != null && !anmLocationHierarchy.trim().isEmpty()) {
                locationTree = AssetHandler.jsonStringToJava(anmLocationHierarchy, LocationTree.class);
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to parse ANM LocationTree");
        }

        try (Cursor locCursor = db.rawQuery("SELECT _id, uuid, parent_id, name FROM location", null)) {
            while (locCursor != null && locCursor.moveToNext()) {
                String id = cleanId(locCursor.getString(0));
                if (id.isEmpty()) continue;
                String uuid = cleanId(locCursor.getString(1));
                String parentId = cleanId(locCursor.getString(2));
                String rawName = cleanId(locCursor.getString(3));
                String name = rawName.isEmpty() ? id : rawName;

                locationNameById.put(id, name);
                locationIdByNameLower.put(name.toLowerCase(Locale.ROOT), id);
                if (!uuid.isEmpty()) uuidToLocationId.put(uuid, id);
                if (!parentId.isEmpty()) parentIdByLocationId.put(id, parentId);
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to query location table");
        }

        for (String id : locationNameById.keySet()) {
            String parentId = parentIdByLocationId.get(id);
            if (parentId != null && !parentId.isEmpty()) {
                String parentName = locationNameById.get(parentId);
                if (parentName == null && locationTree != null) {
                    Location loc = locationTree.findLocation(parentId);
                    if (loc != null) parentName = loc.getName();
                }
                parentNameByLocationId.put(id, parentName != null ? parentName : "");
            }
        }

        try (Cursor structCursor = db.rawQuery("SELECT _id, uuid, parent_id, name FROM structure", null)) {
            while (structCursor != null && structCursor.moveToNext()) {
                String structId = cleanId(structCursor.getString(0));
                String structUuid = cleanId(structCursor.getString(1));
                String parentId = cleanId(structCursor.getString(2));
                if (!parentId.isEmpty()) {
                    if (!structId.isEmpty()) structureToParentLocationId.put(structId, parentId);
                    if (!structUuid.isEmpty()) structureToParentLocationId.put(structUuid, parentId);
                    Integer cur = structureCountByLocationId.get(parentId);
                    structureCountByLocationId.put(parentId, (cur != null ? cur : 0) + 1);
                }
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to query structure table");
        }

        try (Cursor taskCursor = db.rawQuery("SELECT _id, group_id, \"for\" FROM task", null)) {
            while (taskCursor != null && taskCursor.moveToNext()) {
                String taskId = cleanId(taskCursor.getString(0));
                String groupId = cleanId(taskCursor.getString(1));
                String forEntity = cleanId(taskCursor.getString(2));
                if (!groupId.isEmpty()) {
                    if (!taskId.isEmpty()) taskToGroupLocationId.put(taskId, groupId);
                    if (!forEntity.isEmpty() && !structureToParentLocationId.containsKey(forEntity)) {
                        structureToParentLocationId.put(forEntity, groupId);
                    }
                    Integer cur = taskCountByLocationId.get(groupId);
                    taskCountByLocationId.put(groupId, (cur != null ? cur : 0) + 1);
                }
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to query task table");
        }

        try (Cursor clientCursor = db.rawQuery("SELECT baseEntityId, locationId, residence FROM client", null)) {
            while (clientCursor != null && clientCursor.moveToNext()) {
                String baseEntityId = cleanId(clientCursor.getString(0));
                String locId = cleanId(clientCursor.getString(1));
                String residence = cleanId(clientCursor.getString(2));
                if (!baseEntityId.isEmpty()) {
                    String resolved = "";
                    if (!locId.isEmpty()) {
                        resolved = structureToParentLocationId.get(locId);
                        if (resolved == null) resolved = uuidToLocationId.get(locId);
                        if (resolved == null) resolved = locId;
                    } else if (!residence.isEmpty()) {
                        resolved = structureToParentLocationId.get(residence);
                        if (resolved == null) resolved = residence;
                    }
                    if (!resolved.isEmpty()) clientToLocationId.put(baseEntityId, resolved);
                }
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to query client table");
        }

        PreferencesUtil prefs = PreferencesUtil.getInstance();
        String currentOpAreaName = cleanId(prefs.getCurrentOperationalArea());
        String currentOpAreaId = cleanId(prefs.getCurrentOperationalAreaId());
        if (currentOpAreaId.isEmpty()) {
            String byName = locationIdByNameLower.get(currentOpAreaName.toLowerCase(Locale.ROOT));
            if (byName != null) currentOpAreaId = byName;
        }

        List<P2pFormItem> allForms = fetchSavedFormsInternal(
                locationNameById, locationIdByNameLower, uuidToLocationId,
                structureToParentLocationId, taskToGroupLocationId, clientToLocationId, locationTree
        );

        for (P2pFormItem form : allForms) {
            String opAreaId = form.getOperationalAreaId();
            if (!opAreaId.isEmpty() && !locationNameById.containsKey(opAreaId)) {
                String locName = form.getLocationName().trim().isEmpty() ? UNASSIGNED_LOCATION_NAME : form.getLocationName();
                locationNameById.put(opAreaId, locName);
                if (UNASSIGNED_LOCATION_ID.equals(opAreaId)) {
                    parentNameByLocationId.put(opAreaId, "No location attached");
                }
            }
        }

        Map<String, Integer> countByLocationId = new HashMap<>();
        for (P2pFormItem form : allForms) {
            Integer cur = countByLocationId.get(form.getOperationalAreaId());
            countByLocationId.put(form.getOperationalAreaId(), (cur != null ? cur : 0) + 1);
        }

        List<P2pLocationOption> locationOptions = new ArrayList<>();
        for (Map.Entry<String, String> entry : locationNameById.entrySet()) {
            String id = entry.getKey();
            String name = entry.getValue();
            int fCount = countByLocationId.get(id) != null ? countByLocationId.get(id) : 0;
            int sCount = structureCountByLocationId.get(id) != null ? structureCountByLocationId.get(id) : 0;
            int tCount = taskCountByLocationId.get(id) != null ? taskCountByLocationId.get(id) : 0;
            boolean selected = (id.equals(currentOpAreaId) && !currentOpAreaId.isEmpty())
                    || (name.equalsIgnoreCase(currentOpAreaName) && !currentOpAreaName.isEmpty());
            String pName = parentNameByLocationId.get(id);
            locationOptions.add(new P2pLocationOption(id, name, pName != null ? pName : "", fCount, sCount, tCount, selected));
        }

        Collections.sort(locationOptions, new Comparator<P2pLocationOption>() {
            @Override
            public int compare(P2pLocationOption a, P2pLocationOption b) {
                int aTotal = a.getFormCount() + a.getStructureCount() + a.getTaskCount();
                int bTotal = b.getFormCount() + b.getStructureCount() + b.getTaskCount();
                int c1 = Boolean.compare(bTotal > 0, aTotal > 0);
                if (c1 != 0) return c1;
                int c2 = Boolean.compare(b.isSelected(), a.isSelected());
                if (c2 != 0) return c2;
                int c3 = Integer.compare(bTotal, aTotal);
                if (c3 != 0) return c3;
                return a.getName().compareTo(b.getName());
            }
        });

        return new LocationAndFormsData(locationOptions, allForms, totalPlansCount);
    }

    public static boolean doesFormMatchLocations(P2pFormItem form, Set<String> selectedIds, Set<String> selectedNamesLower) {
        return selectedIds.contains(form.getOperationalAreaId())
                || selectedIds.contains(form.getLocationId())
                || selectedNamesLower.contains(form.getLocationName().toLowerCase(Locale.ROOT));
    }

    private static final int MAX_MY_FORMS_LIST = 500;

    private static List<P2pFormItem> fetchSavedFormsInternal(
            Map<String, String> locationNameById, Map<String, String> locationIdByNameLower,
            Map<String, String> uuidToLocationId, Map<String, String> structureToParentLocationId,
            Map<String, String> taskToGroupLocationId, Map<String, String> clientToLocationId,
            LocationTree locationTree) {
        List<P2pFormItem> forms = new ArrayList<>();
        // Query lightweight metadata only (avoid loading hundreds of MB of raw event JSON into CursorWindow/RAM).
        String query = "SELECT formSubmissionId, eventType, eventDate, baseEntityId, locationId, taskId, syncStatus, updatedAt "
                + "FROM event ORDER BY updatedAt DESC, eventDate DESC LIMIT " + MAX_MY_FORMS_LIST;
        try (Cursor cursor = RevealApplication.getInstance().getContext().getEventClientRepository().getReadableDatabase().rawQuery(query, null)) {
            while (cursor != null && cursor.moveToNext()) {
                String formSubmissionId = cleanId(cursor.getString(0));
                String eventType = cleanId(cursor.getString(1));
                if (eventType.isEmpty()) eventType = "Form";
                String colEventDate = cleanId(cursor.getString(2));
                String baseEntityId = cleanId(cursor.getString(3));
                String rawLocationId = cleanId(cursor.getString(4));
                String taskId = cleanId(cursor.getString(5));
                String rawSync = cleanId(cursor.getString(6));
                String syncStatus = rawSync.isEmpty() ? "Unsynced" : rawSync;
                String updatedAt = cleanId(cursor.getString(7));
                String formattedDate = formatEventDate(colEventDate.isEmpty() ? updatedAt : colEventDate);

                String resolvedOpAreaId = resolveOperationalAreaId(
                        rawLocationId, "", taskId, baseEntityId,
                        locationNameById, locationIdByNameLower, uuidToLocationId,
                        structureToParentLocationId, taskToGroupLocationId, clientToLocationId
                );
                String operationalAreaId = resolvedOpAreaId.isEmpty() ? UNASSIGNED_LOCATION_ID : resolvedOpAreaId;

                String resolvedLocationName = locationNameById.get(operationalAreaId);
                if (resolvedLocationName == null) resolvedLocationName = locationNameById.get(rawLocationId);
                if (resolvedLocationName == null && locationTree != null) {
                    Location loc = locationTree.findLocation(operationalAreaId);
                    if (loc != null) resolvedLocationName = loc.getName();
                }
                if (resolvedLocationName == null) resolvedLocationName = UNASSIGNED_LOCATION_NAME;

                String shortId = formSubmissionId.length() > 8 ? formSubmissionId.substring(0, 8) : formSubmissionId;
                forms.add(new P2pFormItem(
                        formSubmissionId, eventType, formattedDate, baseEntityId, rawLocationId,
                        operationalAreaId, resolvedLocationName, syncStatus, "",
                        Collections.emptyList(), "ID: " + shortId, "", true
                ));
            }
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to load saved forms from event table");
        }
        return forms;
    }

    private static P2pFormItem parseEventJson(
            String rawJson, String fallbackSubmissionId, String fallbackEventType,
            String fallbackDate, String fallbackEntityId, String fallbackLocationId,
            String fallbackTaskId, String syncStatus,
            Map<String, String> locationNameById, Map<String, String> locationIdByNameLower,
            Map<String, String> uuidToLocationId, Map<String, String> structureToParentLocationId,
            Map<String, String> taskToGroupLocationId, Map<String, String> clientToLocationId,
            LocationTree locationTree) {
        try {
            JSONObject json = new JSONObject(rawJson);
            JSONObject details = json.optJSONObject("details");
            if (details != null && "DELETED".equalsIgnoreCase(details.optString("entityStatus"))) {
                return null;
            }

            String formSubmissionId = cleanId(json.optString("formSubmissionId"));
            if (formSubmissionId.isEmpty()) formSubmissionId = fallbackSubmissionId;
            String eventType = cleanId(json.optString("eventType"));
            if (eventType.isEmpty()) eventType = fallbackEventType;
            if (eventType.isEmpty()) eventType = "Form";
            String rawEventDate = cleanId(json.optString("eventDate"));
            if (rawEventDate.isEmpty()) rawEventDate = fallbackDate;
            String formattedDate = formatEventDate(rawEventDate);
            String baseEntityId = cleanId(json.optString("baseEntityId"));
            if (baseEntityId.isEmpty()) baseEntityId = fallbackEntityId;

            String jsonLocationId = cleanId(json.optString("locationId"));
            String p2pOpAreaId = details != null ? cleanId(details.optString("p2pOperationalAreaId")) : "";
            String p2pLocationName = details != null ? cleanId(details.optString("p2pLocationName")) : "";
            String detailsLocationId = details != null ? cleanId(details.optString("locationId")) : "";
            String detailsLocationUuid = details != null ? cleanId(details.optString("locationUUID")) : "";
            String detailsTaskId = details != null ? cleanId(details.optString("taskIdentifier")) : "";
            if (detailsTaskId.isEmpty()) detailsTaskId = fallbackTaskId;

            String rawLocationId = !p2pOpAreaId.isEmpty() ? p2pOpAreaId
                    : (!jsonLocationId.isEmpty() ? jsonLocationId
                    : (!detailsLocationId.isEmpty() ? detailsLocationId
                    : (!fallbackLocationId.isEmpty() ? fallbackLocationId : detailsLocationUuid)));

            String resolvedOpAreaId = resolveOperationalAreaId(
                    rawLocationId, detailsLocationUuid, detailsTaskId, baseEntityId,
                    locationNameById, locationIdByNameLower, uuidToLocationId,
                    structureToParentLocationId, taskToGroupLocationId, clientToLocationId
            );
            String operationalAreaId = resolvedOpAreaId.isEmpty() ? UNASSIGNED_LOCATION_ID : resolvedOpAreaId;

            String resolvedLocationName = locationNameById.get(operationalAreaId);
            if (resolvedLocationName == null) resolvedLocationName = locationNameById.get(rawLocationId);
            if (resolvedLocationName == null && locationTree != null) {
                Location loc = locationTree.findLocation(operationalAreaId);
                if (loc != null) resolvedLocationName = loc.getName();
            }
            if (resolvedLocationName == null && !p2pLocationName.isEmpty()) resolvedLocationName = p2pLocationName;
            if (resolvedLocationName == null) resolvedLocationName = UNASSIGNED_LOCATION_NAME;

            String providerId = cleanId(json.optString("providerId"));
            List<P2pFormField> fields = extractObsFields(json.optJSONArray("obs"));
            String summaryPreview;
            if (!fields.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                int limit = Math.min(3, fields.size());
                for (int i = 0; i < limit; i++) {
                    if (i > 0) sb.append(" • ");
                    sb.append(fields.get(i).getLabel()).append(": ").append(fields.get(i).getValue());
                }
                summaryPreview = sb.toString();
            } else {
                String shortId = formSubmissionId.length() > 8 ? formSubmissionId.substring(0, 8) : formSubmissionId;
                summaryPreview = "ID: " + shortId;
            }

            return new P2pFormItem(
                    formSubmissionId, eventType, formattedDate, baseEntityId, rawLocationId,
                    operationalAreaId, resolvedLocationName, syncStatus, providerId,
                    fields, summaryPreview, rawJson, true
            );
        } catch (Exception e) {
            Timber.tag("P2pFormRepository").w(e, "Failed to parse event row");
            return null;
        }
    }

    private static String resolveOperationalAreaId(
            String rawLocationId, String detailsLocationUuid, String detailsTaskId, String baseEntityId,
            Map<String, String> locationNameById, Map<String, String> locationIdByNameLower,
            Map<String, String> uuidToLocationId, Map<String, String> structureToParentLocationId,
            Map<String, String> taskToGroupLocationId, Map<String, String> clientToLocationId) {
        List<String> candidates = Arrays.asList(rawLocationId, detailsLocationUuid, baseEntityId, detailsTaskId);

        for (String c : candidates) {
            if (c.isEmpty()) continue;
            if (locationNameById.containsKey(c)) return c;
            String byUuid = uuidToLocationId.get(c);
            if (byUuid != null) return byUuid;
            String byName = locationIdByNameLower.get(c.toLowerCase(Locale.ROOT));
            if (byName != null) return byName;
        }

        for (String c : candidates) {
            if (c.isEmpty()) continue;
            String parentId = structureToParentLocationId.get(c);
            if (parentId != null) {
                String byUuid = uuidToLocationId.get(parentId);
                return byUuid != null ? byUuid : parentId;
            }
        }

        for (String c : Arrays.asList(detailsTaskId, baseEntityId)) {
            if (c.isEmpty()) continue;
            String groupId = taskToGroupLocationId.get(c);
            if (groupId != null) {
                String byUuid = uuidToLocationId.get(groupId);
                return byUuid != null ? byUuid : groupId;
            }
        }

        if (!baseEntityId.isEmpty()) {
            String clientLocId = clientToLocationId.get(baseEntityId);
            if (clientLocId != null) {
                String byUuid = uuidToLocationId.get(clientLocId);
                return byUuid != null ? byUuid : clientLocId;
            }
        }
        return rawLocationId;
    }

    private static String cleanId(String value) {
        if (value == null) return "";
        String trimmed = value.trim();
        return "null".equalsIgnoreCase(trimmed) ? "" : trimmed;
    }

    private static List<P2pFormField> extractObsFields(JSONArray obsArray) {
        if (obsArray == null) return Collections.emptyList();
        List<P2pFormField> result = new ArrayList<>();
        for (int i = 0; i < obsArray.length(); i++) {
            JSONObject obs = obsArray.optJSONObject(i);
            if (obs == null) continue;
            String fieldCode = cleanId(obs.optString("formSubmissionField"));
            if (fieldCode.isEmpty()) fieldCode = cleanId(obs.optString("fieldCode"));
            if (fieldCode.isEmpty()) continue;
            String valueStr = arrayToDisplayString(obs.optJSONArray("humanReadableValues"));
            if (valueStr.isEmpty()) valueStr = arrayToDisplayString(obs.optJSONArray("values"));
            if (!valueStr.trim().isEmpty()) {
                result.add(new P2pFormField(prettifyFieldName(fieldCode), valueStr));
            }
        }
        return result;
    }

    private static String arrayToDisplayString(JSONArray array) {
        if (array == null || array.length() == 0) return "";
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            String v = cleanId(array.optString(i));
            if (!v.isEmpty()) parts.add(v);
        }
        return joinStrings(parts, ", ");
    }

    private static String prettifyFieldName(String raw) {
        String s = raw.replace('_', ' ').replaceAll("([a-z])([A-Z])", "$1 $2").trim();
        if (s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    private static String formatEventDate(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "Unknown date";
        int tIndex = raw.indexOf('T');
        if (tIndex > 0) {
            String datePart = raw.substring(0, tIndex);
            String after = raw.substring(tIndex + 1);
            String timePart = after.length() > 5 ? after.substring(0, 5) : after;
            return datePart + " " + timePart;
        }
        return raw.length() > 16 ? raw.substring(0, 16) : raw;
    }

    private static String buildPlaceholders(int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            if (i > 0) sb.append(",");
            sb.append("?");
        }
        return sb.toString();
    }

    private static String[] repeatArgs(Set<String> set, int times) {
        String[] result = new String[set.size() * times];
        int idx = 0;
        for (int t = 0; t < times; t++) {
            for (String s : set) result[idx++] = s;
        }
        return result;
    }

    private static String joinStrings(List<String> parts, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(parts.get(i));
        }
        return sb.toString();
    }
}
