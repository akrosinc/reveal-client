package org.smartregister.reveal.p2p.sync.adapter;

import net.sqlcipher.Cursor;
import net.sqlcipher.database.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.reveal.p2p.sync.P2pSyncMetaItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class PlanEntityAdapter extends BaseTableAdapter {
    @Override public String getEntityType() { return "plan"; }
    @Override public String getDisplayLabel() { return "Plans"; }
    @Override public String getTableName() { return "plan_definition"; }
    @Override public String getPrimaryKeyColumn() { return "_id"; }

    @Override
    public void populateContentHashes(SQLiteDatabase db, List<P2pSyncMetaItem> items) {
        // Plans are read-only synced metadata; content hashing is not needed.
    }

    @Override
    public List<P2pSyncMetaItem> scanManifest(SQLiteDatabase db, String nowIso) {
        List<P2pSyncMetaItem> items = new ArrayList<>();
        Set<String> cols = getTableColumns(db, getTableName());
        String verExpr = cols.contains("server_version") ? "server_version"
                : (cols.contains("serverVersion") ? "serverVersion" : "0");
        String statusExpr = cols.contains("status") ? "status" : "''";
        String jsonExpr = cols.contains("json") ? "json" : "''";

        Cursor c = null;
        try {
            c = db.rawQuery("SELECT _id, " + jsonExpr + ", " + statusExpr + ", " + verExpr + " FROM " + getTableName(), null);
            while (c != null && c.moveToNext()) {
                String id = c.getString(0);
                if (id == null) continue;
                String jsonStr = c.getString(1) != null ? c.getString(1) : "";
                String status = c.getString(2) != null ? c.getString(2) : "";
                long serverVer = c.getLong(3);
                String title = id;
                String date = nowIso;
                try {
                    JSONObject obj = new JSONObject(jsonStr);
                    String t = obj.optString("title");
                    if (t.trim().isEmpty()) t = obj.optString("name");
                    if (!t.trim().isEmpty()) title = t;
                    String d = obj.optString("date");
                    if (!d.trim().isEmpty()) date = d;
                } catch (Exception ignored) {}

                items.add(new P2pSyncMetaItem(
                        id, getEntityType(), "Synced", serverVer, date,
                        title + " (" + status + ")",
                        "Plan: " + title + " • Status: " + status,
                        false, id, ""
                ));
            }
        } finally {
            if (c != null) c.close();
        }
        return items;
    }

    @Override
    public JSONArray exportRows(SQLiteDatabase db, List<String> entityIds) {
        JSONArray plans = super.exportRows(db, entityIds);
        if (entityIds == null || entityIds.isEmpty()) return plans;

        Map<String, JSONObject> searchByPlanId = new HashMap<>();
        int chunkSize = 500;
        for (int start = 0; start < entityIds.size(); start += chunkSize) {
            List<String> chunk = entityIds.subList(start, Math.min(start + chunkSize, entityIds.size()));
            StringBuilder placeholders = new StringBuilder();
            for (int i = 0; i < chunk.size(); i++) {
                if (i > 0) placeholders.append(",");
                placeholders.append("?");
            }
            JSONArray searchRows = exportQueryToArray(
                    db,
                    "SELECT * FROM plan_definition_search WHERE plan_id IN (" + placeholders + ")",
                    chunk.toArray(new String[0]),
                    new JSONArray()
            );
            for (int i = 0; i < searchRows.length(); i++) {
                JSONObject row = searchRows.optJSONObject(i);
                if (row == null) continue;
                String planId = row.optString("plan_id");
                if (!planId.trim().isEmpty()) searchByPlanId.put(planId, row);
            }
        }

        for (int i = 0; i < plans.length(); i++) {
            JSONObject planRow = plans.optJSONObject(i);
            if (planRow == null) continue;
            String id = planRow.optString("_id");
            JSONObject searchRow = searchByPlanId.get(id);
            if (searchRow != null) {
                try {
                    planRow.put("_companion_plan_search", searchRow);
                } catch (Exception ignored) {}
            }
        }
        return plans;
    }

    @Override
    public int importRows(SQLiteDatabase db, JSONArray rows) {
        int savedPlans = super.importRows(db, rows);
        JSONArray searchRows = new JSONArray();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            JSONObject searchObj = row.optJSONObject("_companion_plan_search");
            if (searchObj != null) searchRows.put(searchObj);
        }
        if (searchRows.length() > 0) {
            importArrayToTable(db, "plan_definition_search", searchRows);
        }
        return savedPlans;
    }
}
