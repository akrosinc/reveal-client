package org.smartregister.reveal.p2p.sync.adapter;

import net.sqlcipher.database.SQLiteDatabase;
import org.json.JSONArray;
import org.smartregister.reveal.p2p.sync.P2pSyncMetaItem;

import java.util.List;

public interface P2pEntityAdapter {
    String getEntityType();
    String getDisplayLabel();
    String getTableName();
    String getPrimaryKeyColumn();

    List<P2pSyncMetaItem> scanManifest(SQLiteDatabase db, String nowIso);
    default void populateContentHashes(SQLiteDatabase db, List<P2pSyncMetaItem> items) {}
    JSONArray exportRows(SQLiteDatabase db, List<String> entityIds);
    int importRows(SQLiteDatabase db, JSONArray rows);
}
