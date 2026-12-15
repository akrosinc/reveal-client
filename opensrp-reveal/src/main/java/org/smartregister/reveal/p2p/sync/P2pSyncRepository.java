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

        String nowIso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(new Date());
        Map<String, P2pSyncMetaItem> manifestMap = new HashMap<>();

        for (P2pEntityAdapter adapter : P2pEntityRegistry.adaptersSortedByOrder()) {
            try {
                List<P2pSyncMetaItem> scanned = adapter.scanManifest(db, nowIso);
                adapter.populateContentHashes(db, scanned);
                for (P2pSyncMetaItem item : scanned) {
                    manifestMap.put(item.getEntityId(), item);
                }
            } catch (Exception e) {
                Timber.tag("P2pSyncRepo").w(e, "Error scanning %s", adapter.getEntityType());
                ConnectionHolder.recordLog("⚠️ Failed scanning " + adapter.getEntityType() + ": " + e.getMessage());
            }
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
