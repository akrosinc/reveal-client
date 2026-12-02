package org.smartregister.reveal.p2p.sync.adapter;

import net.sqlcipher.database.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.reveal.p2p.sync.P2pSyncMetaItem;

import java.util.List;

public interface P2pEntityAdapter {

    interface RowConsumer {
        void accept(JSONObject row) throws Exception;
    }

    String getEntityType();
    String getDisplayLabel();
    String getTableName();
    String getPrimaryKeyColumn();

    List<P2pSyncMetaItem> scanManifest(SQLiteDatabase db, String nowIso);
    default void populateContentHashes(SQLiteDatabase db, List<P2pSyncMetaItem> items) {}
    JSONArray exportRows(SQLiteDatabase db, List<String> entityIds);
    int importRows(SQLiteDatabase db, JSONArray rows);

    /**
     * Streams exported rows one-by-one without accumulating a full {@link JSONArray} in memory.
     */
    default void exportRowsStream(SQLiteDatabase db, List<String> entityIds, RowConsumer consumer) throws Exception {
        JSONArray rows = exportRows(db, entityIds);
        if (rows == null) return;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject obj = rows.optJSONObject(i);
            if (obj != null) {
                consumer.accept(obj);
            }
        }
    }

    /**
     * Imports a bounded chunk of row objects without wrapping them in a {@link JSONArray}.
     */
    default int importRowBatch(SQLiteDatabase db, List<JSONObject> rows) {
        if (rows == null || rows.isEmpty()) return 0;
        JSONArray arr = new JSONArray();
        for (JSONObject obj : rows) {
            if (obj != null) arr.put(obj);
        }
        return importRows(db, arr);
    }
}
