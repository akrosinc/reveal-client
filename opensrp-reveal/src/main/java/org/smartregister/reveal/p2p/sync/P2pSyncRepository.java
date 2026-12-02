package org.smartregister.reveal.p2p.sync;

import android.content.ContentValues;
import net.sqlcipher.Cursor;
import net.sqlcipher.database.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.p2p.data.P2pFormRepositoryHelper;
import org.smartregister.reveal.p2p.sync.adapter.P2pEntityAdapter;
import org.smartregister.reveal.p2p.sync.adapter.P2pEntityRegistry;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;
import org.smartregister.reveal.p2p.transport.FormBatch;
import org.smartregister.reveal.util.PreferencesUtil;
import timber.log.Timber;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class P2pSyncRepository {

    private static final String TABLE_NAME = "p2p_sync_meta";

    public static class QaPlanTarget {
        public final String planId;
        public final String planTitle;
        public final String locationId;
        public final String locationName;

        public QaPlanTarget(String planId, String planTitle, String locationId, String locationName) {
            this.planId = planId;
            this.planTitle = planTitle;
            this.locationId = locationId;
            this.locationName = locationName;
        }
    }

    public static class QaResult {
        public final boolean success;
        public final String message;

        public QaResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }

    public interface StressProgressCallback {
        void onProgress(int created, int total);
    }

    private P2pSyncRepository() {}

    public static SQLiteDatabase getWritableDatabase() {
        return RevealApplication.getInstance()
                .getContext()
                .getEventClientRepository()
                .getWritableDatabase();
    }

    public static void ensureTableExists(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE IF NOT EXISTS " + TABLE_NAME + " ("
                        + "entity_id TEXT PRIMARY KEY,"
                        + "entity_type TEXT NOT NULL,"
                        + "sync_status TEXT NOT NULL DEFAULT 'Synced',"
                        + "server_version INTEGER NOT NULL DEFAULT 0,"
                        + "last_modified TEXT NOT NULL,"
                        + "name_or_title TEXT,"
                        + "summary_details TEXT,"
                        + "is_deleted INTEGER NOT NULL DEFAULT 0"
                        + ");"
        );
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_p2p_meta_type ON " + TABLE_NAME + "(entity_type);");
    }

    public static Map<String, P2pSyncMetaItem> generateLocalManifest() {
        SQLiteDatabase db = getWritableDatabase();
        ensureTableExists(db);

        String nowIso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(new Date());
        Map<String, P2pSyncMetaItem> manifestMap = new HashMap<>();

        db.beginTransaction();
        try {
            for (P2pEntityAdapter adapter : P2pEntityRegistry.adaptersSortedByOrder()) {
                try {
                    List<P2pSyncMetaItem> scanned = adapter.scanManifest(db, nowIso);
                    adapter.populateContentHashes(db, scanned);
                    for (P2pSyncMetaItem item : scanned) {
                        saveOrUpdateMeta(db, item);
                        manifestMap.put(item.getEntityId(), item);
                    }
                } catch (Exception e) {
                    Timber.tag("P2pSyncRepo").w(e, "Error scanning %s", adapter.getEntityType());
                    ConnectionHolder.recordLog("⚠️ Failed scanning " + adapter.getEntityType() + ": " + e.getMessage());
                }
            }
            db.setTransactionSuccessful();
        } catch (Exception e) {
            Timber.tag("P2pSyncRepo").w(e, "Error generating local manifest");
        } finally {
            db.endTransaction();
        }

        return manifestMap;
    }

    private static void saveOrUpdateMeta(SQLiteDatabase db, P2pSyncMetaItem item) {
        ContentValues cv = new ContentValues();
        cv.put("entity_id", item.getEntityId());
        cv.put("entity_type", item.getEntityType());
        cv.put("sync_status", item.getSyncStatus());
        cv.put("server_version", item.getServerVersion());
        cv.put("last_modified", item.getLastModified());
        cv.put("name_or_title", item.getNameOrTitle());
        cv.put("summary_details", item.getSummaryDetails());
        cv.put("is_deleted", item.isDeleted() ? 1 : 0);
        db.replace(TABLE_NAME, null, cv);
    }

    public static Map<String, JSONArray> exportEntitiesByType(List<P2pSyncMetaItem> itemsToSend) {
        SQLiteDatabase db = getWritableDatabase();
        Map<String, List<String>> idsByType = new HashMap<>();
        for (P2pSyncMetaItem item : itemsToSend) {
            List<String> list = idsByType.get(item.getEntityType());
            if (list == null) {
                list = new ArrayList<>();
                idsByType.put(item.getEntityType(), list);
            }
            list.add(item.getEntityId());
        }

        Map<String, JSONArray> result = new LinkedHashMap<>();
        for (P2pEntityAdapter adapter : P2pEntityRegistry.adaptersSortedByOrder()) {
            List<String> ids = idsByType.get(adapter.getEntityType());
            if (ids != null && !ids.isEmpty()) {
                JSONArray exported = adapter.exportRows(db, ids);
                if (exported.length() > 0) {
                    result.put(adapter.getEntityType(), exported);
                }
            }
        }
        return result;
    }

    public static Map<String, Integer> saveReceivedEntities(Map<String, JSONArray> entitiesByType) {
        SQLiteDatabase db = getWritableDatabase();
        Map<String, Integer> savedCounts = new LinkedHashMap<>();

        db.beginTransaction();
        try {
            for (P2pEntityAdapter adapter : P2pEntityRegistry.adaptersSortedByOrder()) {
                JSONArray rows = entitiesByType.get(adapter.getEntityType());
                if (rows != null && rows.length() > 0) {
                    int saved = adapter.importRows(db, rows);
                    if (saved > 0) {
                        savedCounts.put(adapter.getEntityType(), saved);
                    }
                }
            }
            db.setTransactionSuccessful();
        } catch (Exception e) {
            Timber.tag("P2pSyncRepo").w(e, "Failed saving received entities");
        } finally {
            db.endTransaction();
        }

        return savedCounts;
    }

    public static List<QaPlanTarget> getQaPlanTargets() {
        List<QaPlanTarget> list = new ArrayList<>();
        try {
            SQLiteDatabase db = getWritableDatabase();
            PreferencesUtil prefs = PreferencesUtil.getInstance();
            String activeLocId = prefs.getCurrentOperationalAreaId() != null ? prefs.getCurrentOperationalAreaId() : "";
            String activeLocName = prefs.getCurrentOperationalArea() != null ? prefs.getCurrentOperationalArea() : "";

            Cursor c = null;
            try {
                c = db.rawQuery("SELECT _id, json FROM plan_definition", null);
                while (c != null && c.moveToNext()) {
                    String planId = c.getString(0);
                    if (planId == null) continue;
                    String jsonStr = c.getString(1) != null ? c.getString(1) : "";
                    String title = planId;
                    try {
                        JSONObject obj = new JSONObject(jsonStr);
                        String t = obj.optString("title");
                        if (t.trim().isEmpty()) t = obj.optString("name");
                        if (!t.trim().isEmpty()) title = t;
                    } catch (Exception ignored) {}

                    String locId = "";
                    String locName = "";
                    Cursor lc = null;
                    try {
                        lc = db.rawQuery(
                                "SELECT l._id, l.name FROM location l "
                                        + "INNER JOIN plan_definition_search pds ON l._id = pds.jurisdiction_id "
                                        + "WHERE pds.plan_id = ? LIMIT 1",
                                new String[]{planId}
                        );
                        if (lc != null && lc.moveToFirst()) {
                            locId = lc.getString(0) != null ? lc.getString(0) : "";
                            locName = lc.getString(1) != null ? lc.getString(1) : "";
                        }
                    } finally {
                        if (lc != null) lc.close();
                    }

                    if (locId.trim().isEmpty()) {
                        locId = activeLocId;
                        locName = activeLocName;
                    }
                    if (locId.trim().isEmpty()) {
                        Cursor lc2 = null;
                        try {
                            lc2 = db.rawQuery("SELECT _id, name FROM location LIMIT 1", null);
                            if (lc2 != null && lc2.moveToFirst()) {
                                locId = lc2.getString(0) != null ? lc2.getString(0) : "";
                                locName = lc2.getString(1) != null ? lc2.getString(1) : "";
                            }
                        } finally {
                            if (lc2 != null) lc2.close();
                        }
                    }

                    list.add(new QaPlanTarget(planId, title, locId, locName));
                }
            } finally {
                if (c != null) c.close();
            }
        } catch (Exception e) {
            Timber.tag("P2pSyncRepo").w(e, "Failed loading QA plan targets");
        }
        return list;
    }

    public static QaResult createDummyConflict(boolean isHostVersion, String targetPlanId, String targetLocId) {
        try {
            SQLiteDatabase db = getWritableDatabase();
            PreferencesUtil prefs = PreferencesUtil.getInstance();
            String samplePlanId = (targetPlanId != null && !targetPlanId.trim().isEmpty())
                    ? targetPlanId
                    : (prefs.getCurrentPlanId() != null && !prefs.getCurrentPlanId().trim().isEmpty()
                    ? prefs.getCurrentPlanId() : "qa-plan-1");
            if ("qa-plan-1".equals(samplePlanId)) {
                try (Cursor c = db.rawQuery("SELECT _id FROM plan_definition LIMIT 1", null)) {
                    if (c != null && c.moveToFirst() && c.getString(0) != null) samplePlanId = c.getString(0);
                }
            }

            String sampleLocId = (targetLocId != null && !targetLocId.trim().isEmpty())
                    ? targetLocId
                    : (prefs.getCurrentOperationalAreaId() != null && !prefs.getCurrentOperationalAreaId().trim().isEmpty()
                    ? prefs.getCurrentOperationalAreaId() : "qa-loc-1");
            if ("qa-loc-1".equals(sampleLocId)) {
                try (Cursor c = db.rawQuery("SELECT _id FROM location LIMIT 1", null)) {
                    if (c != null && c.moveToFirst() && c.getString(0) != null) sampleLocId = c.getString(0);
                }
            }

            String sampleStructId = "qa-struct-101";
            try (Cursor c = db.rawQuery("SELECT _id FROM structure WHERE parent_id = ? LIMIT 1", new String[]{sampleLocId})) {
                if (c != null && c.moveToFirst() && c.getString(0) != null) sampleStructId = c.getString(0);
            }
            if ("qa-struct-101".equals(sampleStructId)) {
                try (Cursor c = db.rawQuery("SELECT _id FROM structure LIMIT 1", null)) {
                    if (c != null && c.moveToFirst() && c.getString(0) != null) sampleStructId = c.getString(0);
                }
            }

            String nowIso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(new Date());
            long nowMs = System.currentTimeMillis();
            String anm = RevealApplication.getInstance().getContext().allSharedPreferences().fetchRegisteredANM();
            String owner = (anm != null && !anm.trim().isEmpty()) ? anm : "qa_worker";
            String bStatus = isHostVersion ? "Sprayed" : "Not Sprayed";

            JSONObject taskJsonObj = new JSONObject();
            taskJsonObj.put("identifier", "qa-conflict-task-101");
            taskJsonObj.put("planIdentifier", samplePlanId);
            taskJsonObj.put("groupIdentifier", sampleLocId);
            taskJsonObj.put("status", "COMPLETED");
            taskJsonObj.put("businessStatus", bStatus);
            taskJsonObj.put("priority", "routine");
            taskJsonObj.put("code", "IRS");
            taskJsonObj.put("description", "QA Conflict Test Task");
            taskJsonObj.put("forEntity", sampleStructId);
            taskJsonObj.put("structureId", sampleStructId);
            taskJsonObj.put("authoredOn", nowIso);
            taskJsonObj.put("lastModified", nowIso);
            taskJsonObj.put("owner", owner);
            taskJsonObj.put("syncStatus", "Unsynced");
            taskJsonObj.put("serverVersion", 0L);

            Map<String, String> notNullCols = new HashMap<>();
            java.util.Set<String> allCols = new java.util.HashSet<>();
            try (Cursor c = db.rawQuery("PRAGMA table_info(task)", null)) {
                while (c != null && c.moveToNext()) {
                    String name = c.getString(1);
                    if (name == null) continue;
                    String type = c.getString(2) != null ? c.getString(2) : "TEXT";
                    boolean notNull = c.getInt(3) == 1;
                    allCols.add(name);
                    if (notNull) notNullCols.put(name, type);
                }
            }

            ContentValues cv = new ContentValues();
            if (allCols.contains("_id")) cv.put("_id", "qa-conflict-task-101");
            if (allCols.contains("plan_id")) cv.put("plan_id", samplePlanId);
            if (allCols.contains("group_id")) cv.put("group_id", sampleLocId);
            if (allCols.contains("for_entity")) cv.put("for_entity", sampleStructId);
            if (allCols.contains("code")) cv.put("code", "IRS");
            if (allCols.contains("business_status")) cv.put("business_status", bStatus);
            if (allCols.contains("status")) cv.put("status", "COMPLETED");
            if (allCols.contains("priority")) cv.put("priority", "routine");
            if (allCols.contains("description")) cv.put("description", "QA Conflict Test Task");
            if (allCols.contains("authored_on")) cv.put("authored_on", nowMs);
            if (allCols.contains("last_modified")) cv.put("last_modified", nowMs);
            if (allCols.contains("start")) cv.put("start", nowMs);
            if (allCols.contains("end")) cv.put("end", nowMs);
            if (allCols.contains("owner")) cv.put("owner", owner);
            if (allCols.contains("sync_status")) cv.put("sync_status", "Unsynced");
            if (allCols.contains("server_version")) cv.put("server_version", 0L);
            if (allCols.contains("json")) cv.put("json", taskJsonObj.toString());

            for (Map.Entry<String, String> e : notNullCols.entrySet()) {
                if (!cv.containsKey(e.getKey())) {
                    if (e.getValue().toUpperCase(Locale.US).contains("INT")) cv.put(e.getKey(), 0L);
                    else cv.put(e.getKey(), "");
                }
            }

            db.replaceOrThrow("task", null, cv);
            return new QaResult(true, "Created dummy conflict: " + bStatus + " (Unsynced)");
        } catch (Exception e) {
            Timber.tag("P2pSyncRepo").w(e, "Failed creating dummy conflict task");
            return new QaResult(false, "Error: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    public static QaResult createDummySyncData(String targetPlanId, String targetLocId, String targetLocName) {
        try {
            SQLiteDatabase db = getWritableDatabase();
            PreferencesUtil prefs = PreferencesUtil.getInstance();
            String planId = (targetPlanId != null && !targetPlanId.trim().isEmpty())
                    ? targetPlanId : (prefs.getCurrentPlanId() != null ? prefs.getCurrentPlanId() : "");
            if (planId.trim().isEmpty()) {
                try (Cursor c = db.rawQuery("SELECT _id FROM plan_definition LIMIT 1", null)) {
                    if (c != null && c.moveToFirst() && c.getString(0) != null) planId = c.getString(0);
                }
            }
            String locId = (targetLocId != null && !targetLocId.trim().isEmpty())
                    ? targetLocId : (prefs.getCurrentOperationalAreaId() != null ? prefs.getCurrentOperationalAreaId() : "");
            String locName = (targetLocName != null && !targetLocName.trim().isEmpty())
                    ? targetLocName : (prefs.getCurrentOperationalArea() != null ? prefs.getCurrentOperationalArea() : "Operational Area");
            if (locId.trim().isEmpty()) {
                try (Cursor c = db.rawQuery("SELECT _id, name FROM location LIMIT 1", null)) {
                    if (c != null && c.moveToFirst()) {
                        if (c.getString(0) != null) locId = c.getString(0);
                        if (c.getString(1) != null) locName = c.getString(1);
                    }
                }
            }

            String suffix = String.valueOf(System.currentTimeMillis() % 100000);
            String structId = "qa-struct-" + suffix;
            String taskId = "qa-task-" + suffix;
            long nowMs = System.currentTimeMillis();
            String nowIso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(new Date());
            String anm = RevealApplication.getInstance().getContext().allSharedPreferences().fetchRegisteredANM();
            String owner = (anm != null && !anm.trim().isEmpty()) ? anm : "qa_worker";

            Map<String, String> structNotNull = new HashMap<>();
            java.util.Set<String> structCols = new java.util.HashSet<>();
            try (Cursor c = db.rawQuery("PRAGMA table_info(structure)", null)) {
                while (c != null && c.moveToNext()) {
                    String name = c.getString(1);
                    if (name == null) continue;
                    String type = c.getString(2) != null ? c.getString(2) : "TEXT";
                    structCols.add(name);
                    if (c.getInt(3) == 1) structNotNull.put(name, type);
                }
            }

            JSONObject geo = new JSONObject();
            geo.put("type", "Feature");
            geo.put("id", structId);
            JSONObject props = new JSONObject();
            props.put("name", "QA House #" + suffix);
            props.put("status", "Active");
            props.put("parentId", locId);
            geo.put("properties", props);
            JSONObject geom = new JSONObject();
            geom.put("type", "Point");
            geom.put("coordinates", new JSONArray().put(28.3228).put(-15.3875));
            geo.put("geometry", geom);

            ContentValues structCv = new ContentValues();
            if (structCols.contains("_id")) structCv.put("_id", structId);
            if (structCols.contains("parent_id")) structCv.put("parent_id", locId);
            if (structCols.contains("name")) structCv.put("name", "QA House #" + suffix);
            if (structCols.contains("type")) structCv.put("type", "Residential Structure");
            if (structCols.contains("status")) structCv.put("status", "Active");
            if (structCols.contains("sync_status")) structCv.put("sync_status", "Unsynced");
            if (structCols.contains("server_version")) structCv.put("server_version", 0L);
            if (structCols.contains("geojson")) structCv.put("geojson", geo.toString());
            for (Map.Entry<String, String> e : structNotNull.entrySet()) {
                if (!structCv.containsKey(e.getKey())) {
                    if (e.getValue().toUpperCase(Locale.US).contains("INT")) structCv.put(e.getKey(), 0L);
                    else structCv.put(e.getKey(), "");
                }
            }
            db.replaceOrThrow("structure", null, structCv);

            Map<String, String> taskNotNull = new HashMap<>();
            java.util.Set<String> taskCols = new java.util.HashSet<>();
            try (Cursor c = db.rawQuery("PRAGMA table_info(task)", null)) {
                while (c != null && c.moveToNext()) {
                    String name = c.getString(1);
                    if (name == null) continue;
                    String type = c.getString(2) != null ? c.getString(2) : "TEXT";
                    taskCols.add(name);
                    if (c.getInt(3) == 1) taskNotNull.put(name, type);
                }
            }
            JSONObject taskJson = new JSONObject();
            taskJson.put("identifier", taskId);
            taskJson.put("planIdentifier", planId);
            taskJson.put("groupIdentifier", locId);
            taskJson.put("status", "COMPLETED");
            taskJson.put("businessStatus", "Sprayed");
            taskJson.put("priority", "routine");
            taskJson.put("code", "IRS");
            taskJson.put("description", "QA Sync Task #" + suffix);
            taskJson.put("forEntity", structId);
            taskJson.put("structureId", structId);
            taskJson.put("authoredOn", nowIso);
            taskJson.put("lastModified", nowIso);
            taskJson.put("owner", owner);
            taskJson.put("syncStatus", "Unsynced");
            taskJson.put("serverVersion", 0L);

            ContentValues taskCv = new ContentValues();
            if (taskCols.contains("_id")) taskCv.put("_id", taskId);
            if (taskCols.contains("plan_id")) taskCv.put("plan_id", planId);
            if (taskCols.contains("group_id")) taskCv.put("group_id", locId);
            if (taskCols.contains("for_entity")) taskCv.put("for_entity", structId);
            if (taskCols.contains("code")) taskCv.put("code", "IRS");
            if (taskCols.contains("business_status")) taskCv.put("business_status", "Sprayed");
            if (taskCols.contains("status")) taskCv.put("status", "COMPLETED");
            if (taskCols.contains("priority")) taskCv.put("priority", "routine");
            if (taskCols.contains("description")) taskCv.put("description", "QA Sync Task #" + suffix);
            if (taskCols.contains("authored_on")) taskCv.put("authored_on", nowMs);
            if (taskCols.contains("last_modified")) taskCv.put("last_modified", nowMs);
            if (taskCols.contains("start")) taskCv.put("start", nowMs);
            if (taskCols.contains("end")) taskCv.put("end", nowMs);
            if (taskCols.contains("owner")) taskCv.put("owner", owner);
            if (taskCols.contains("sync_status")) taskCv.put("sync_status", "Unsynced");
            if (taskCols.contains("server_version")) taskCv.put("server_version", 0L);
            if (taskCols.contains("json")) taskCv.put("json", taskJson.toString());
            for (Map.Entry<String, String> e : taskNotNull.entrySet()) {
                if (!taskCv.containsKey(e.getKey())) {
                    if (e.getValue().toUpperCase(Locale.US).contains("INT")) taskCv.put(e.getKey(), 0L);
                    else taskCv.put(e.getKey(), "");
                }
            }
            db.replaceOrThrow("task", null, taskCv);

            P2pFormRepositoryHelper.createTestFormForLocation(locId, locName);
            return new QaResult(true, "Created dummy data: QA House #" + suffix + ", Task & Event (Unsynced)");
        } catch (Exception e) {
            Timber.tag("P2pSyncRepo").w(e, "Failed creating dummy sync data");
            return new QaResult(false, "Error: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /**
     * Generates {@code totalEvents} synthetic unsynced {@code event} rows (~110 MB+ uncompressed
     * when called with 25,000 events and ~4,400 bytes/event) in 2,500-row transactions for P2P stress testing.
     */
    public static QaResult createStressTestEvents(
            String targetPlanId,
            String targetLocId,
            String targetLocName,
            int totalEvents,
            int approxBytesPerEvent,
            StressProgressCallback onProgress
    ) {
        try {
            SQLiteDatabase db = getWritableDatabase();
            PreferencesUtil prefs = PreferencesUtil.getInstance();
            String planId = (targetPlanId != null && !targetPlanId.trim().isEmpty())
                    ? targetPlanId : (prefs.getCurrentPlanId() != null ? prefs.getCurrentPlanId() : "");
            String locId = (targetLocId != null && !targetLocId.trim().isEmpty())
                    ? targetLocId : (prefs.getCurrentOperationalAreaId() != null ? prefs.getCurrentOperationalAreaId() : "");
            if (locId.trim().isEmpty()) {
                try (Cursor c = db.rawQuery("SELECT _id FROM location LIMIT 1", null)) {
                    if (c != null && c.moveToFirst() && c.getString(0) != null) {
                        locId = c.getString(0);
                    }
                }
            }
            String anm = RevealApplication.getInstance().getContext().allSharedPreferences().fetchRegisteredANM();
            String owner = (anm != null && !anm.trim().isEmpty()) ? anm : "qa_worker";
            long nowMs = System.currentTimeMillis();
            String nowIso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(new Date());

            Map<String, String> eventNotNull = new HashMap<>();
            java.util.Set<String> eventCols = new java.util.HashSet<>();
            try (Cursor c = db.rawQuery("PRAGMA table_info(event)", null)) {
                while (c != null && c.moveToNext()) {
                    String name = c.getString(1);
                    if (name == null) continue;
                    String type = c.getString(2) != null ? c.getString(2) : "TEXT";
                    int notNull = c.getInt(3);
                    eventCols.add(name);
                    if (notNull == 1) eventNotNull.put(name, type);
                }
            }

            // Build a high-entropy base payload so ZIP compression doesn't shrink 110 MB down to kilobytes.
            int padLen = Math.max(256, approxBytesPerEvent - 450);
            java.util.Random rng = new java.util.Random(nowMs);
            char[] alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray();
            char[] padChars = new char[padLen];
            for (int i = 0; i < padLen; i++) {
                padChars[i] = alphabet[rng.nextInt(alphabet.length)];
            }
            String basePad = new String(padChars);

            int batchSize = 2500;
            int created = 0;
            String batchPrefix = "qa-stress-" + (nowMs % 1000000L) + "-";
            while (created < totalEvents) {
                int end = Math.min(created + batchSize, totalEvents);
                db.beginTransaction();
                try {
                    for (int i = created; i < end; i++) {
                        String subId = batchPrefix + i;
                        String entityId = "qa-ent-" + i + "-" + (nowMs % 10000L);
                        // Rotate slice of basePad per row so rows vary slightly while staying fast.
                        int shift = (i * 37) % padLen;
                        String rowPad = basePad.substring(shift) + basePad.substring(0, shift);

                        String jsonStr = "{\"type\":\"Event\",\"eventType\":\"Spray\","
                                + "\"formSubmissionId\":\"" + subId + "\","
                                + "\"baseEntityId\":\"" + entityId + "\","
                                + "\"locationId\":\"" + locId + "\","
                                + "\"eventDate\":\"" + nowIso + "\","
                                + "\"providerId\":\"" + owner + "\","
                                + "\"details\":{\"planIdentifier\":\"" + planId + "\",\"qaStressIndex\":" + i + "},"
                                + "\"obs\":[{\"formSubmissionField\":\"qa_stress_blob\",\"fieldCode\":\"qa_stress_blob\","
                                + "\"values\":[\"" + rowPad + "\"]}]}";

                        ContentValues cv = new ContentValues();
                        if (eventCols.contains("formSubmissionId")) cv.put("formSubmissionId", subId);
                        if (eventCols.contains("eventId")) cv.put("eventId", subId);
                        if (eventCols.contains("baseEntityId")) cv.put("baseEntityId", entityId);
                        if (eventCols.contains("eventType")) cv.put("eventType", "Spray");
                        if (eventCols.contains("eventDate")) cv.put("eventDate", nowIso);
                        if (eventCols.contains("locationId")) cv.put("locationId", locId);
                        if (eventCols.contains("providerId")) cv.put("providerId", owner);
                        if (eventCols.contains("entityType")) cv.put("entityType", "structure");
                        if (eventCols.contains("syncStatus")) cv.put("syncStatus", "Unsynced");
                        if (eventCols.contains("validationStatus")) cv.put("validationStatus", "Valid");
                        if (eventCols.contains("serverVersion")) cv.put("serverVersion", 0L);
                        if (eventCols.contains("updatedAt")) cv.put("updatedAt", nowMs);
                        if (eventCols.contains("dateCreated")) cv.put("dateCreated", nowIso);
                        if (eventCols.contains("json")) cv.put("json", jsonStr);

                        for (Map.Entry<String, String> e : eventNotNull.entrySet()) {
                            if (!cv.containsKey(e.getKey())) {
                                if (e.getValue().toUpperCase(Locale.US).contains("INT")) cv.put(e.getKey(), 0L);
                                else cv.put(e.getKey(), "");
                            }
                        }
                        db.replaceOrThrow("event", null, cv);
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
                created = end;
                if (onProgress != null) {
                    onProgress.onProgress(created, totalEvents);
                }
            }

            long approxMb = ((long) totalEvents * (long) approxBytesPerEvent) / (1024L * 1024L);
            return new QaResult(true, "Created " + totalEvents + " stress-test events (~" + approxMb + " MB uncompressed)");
        } catch (Exception e) {
            Timber.tag("P2pSyncRepo").w(e, "Failed creating stress test events");
            return new QaResult(false, "Error: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    public static P2pFormRepositoryHelper.SavedSyncSummary saveReceivedBundle(
            JSONArray plansArray,
            JSONArray planSearchArray,
            JSONArray locationsArray,
            JSONArray structuresArray,
            JSONArray tasksArray,
            JSONArray clientsArray,
            List<FormBatch.ReceivedFormRecord> forms) {
        return P2pFormRepositoryHelper.saveReceivedSyncBundle(
                plansArray, planSearchArray, locationsArray, structuresArray, tasksArray, clientsArray, forms
        );
    }
}
