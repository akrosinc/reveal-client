package org.smartregister.reveal.p2p.sync.adapter;

import android.content.ContentValues;
import net.sqlcipher.Cursor;
import net.sqlcipher.database.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.repository.BaseRepository;
import org.smartregister.reveal.p2p.sync.P2pSyncMetaItem;
import timber.log.Timber;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public abstract class BaseTableAdapter implements P2pEntityAdapter {

    @Override
    public void populateContentHashes(SQLiteDatabase db, List<P2pSyncMetaItem> items) {
        if (items == null || items.isEmpty())
            return;
        Map<String, P2pSyncMetaItem> itemsById = new HashMap<>();
        for (P2pSyncMetaItem item : items) {
            if (!item.getEntityId().isEmpty()) {
                itemsById.put(item.getEntityId(), item);
            }
        }
        if (itemsById.isEmpty())
            return;

        List<String> ids = new ArrayList<>(itemsById.keySet());
        String pk = getPrimaryKeyColumn();
        int chunkSize = 500;
        for (int start = 0; start < ids.size(); start += chunkSize) {
            List<String> chunk = ids.subList(start, Math.min(start + chunkSize, ids.size()));
            StringBuilder placeholders = new StringBuilder();
            for (int i = 0; i < chunk.size(); i++) {
                if (i > 0)
                    placeholders.append(",");
                placeholders.append("?");
            }
            String sql = "SELECT * FROM " + getTableName() + " WHERE " + pk + " IN (" + placeholders + ")";
            Cursor cursor = null;
            try {
                cursor = db.rawQuery(sql, chunk.toArray(new String[0]));
                if (cursor == null)
                    continue;
                int pkIndex = cursor.getColumnIndex(pk);
                if (pkIndex < 0)
                    continue;

                String[] colNames = cursor.getColumnNames();
                Integer[] sortedIndices = new Integer[colNames.length];
                for (int i = 0; i < colNames.length; i++)
                    sortedIndices[i] = i;
                Arrays.sort(sortedIndices, (a, b) -> colNames[a].compareTo(colNames[b]));

                while (cursor.moveToNext()) {
                    String id = cursor.getString(pkIndex);
                    P2pSyncMetaItem meta = id != null ? itemsById.get(id) : null;
                    if (meta == null)
                        continue;
                    meta.setContentHash(computeRowHash(cursor, colNames, sortedIndices));
                }
            } catch (Exception e) {
                Timber.tag("BaseTableAdapter").w(e, "Failed content hash query on %s", getTableName());
            } finally {
                if (cursor != null)
                    cursor.close();
            }
        }
    }

    private static final Set<String> GLOBAL_VOLATILE_HASH_COLUMNS = new HashSet<>(Arrays.asList(
            "rowid", "sync_status", "syncstatus", "server_version", "serverversion",
            "last_modified", "lastmodified", "updatedat",
            "datecreated", "dateedited"));

    private static final List<String> GLOBAL_VOLATILE_JSON_KEYS = Arrays.asList(
            "syncStatus", "sync_status",
            "serverVersion", "server_version",
            "lastModified", "last_modified", "updatedAt",
            "dateCreated", "dateEdited");

    protected Set<String> getHashIgnoreColumns() {
        return java.util.Collections.emptySet();
    }

    protected List<String> getHashIgnoreJsonPaths() {
        return java.util.Collections.emptyList();
    }

    private String computeRowHash(Cursor cursor, String[] colNames, Integer[] sortedIndices) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        Set<String> extraIgnoreCols = getHashIgnoreColumns();
        List<String> extraIgnoreJsonPaths = getHashIgnoreJsonPaths();

        for (int idx : sortedIndices) {
            String col = colNames[idx];
            if (col == null)
                continue;
            String colLower = col.toLowerCase(java.util.Locale.ROOT);
            if (GLOBAL_VOLATILE_HASH_COLUMNS.contains(colLower)
                    || (extraIgnoreCols != null && extraIgnoreCols.contains(colLower))) {
                continue;
            }
            int type = cursor.getType(idx);
            if (type == Cursor.FIELD_TYPE_NULL)
                continue;

            String val;
            if (type == Cursor.FIELD_TYPE_INTEGER) {
                val = Long.toString(cursor.getLong(idx));
            } else if (type == Cursor.FIELD_TYPE_FLOAT) {
                val = Double.toString(cursor.getDouble(idx));
            } else {
                val = cursor.getString(idx);
            }
            if (val == null || val.trim().isEmpty())
                continue;

            if ("json".equals(colLower) || "geojson".equals(colLower)) {
                val = canonicalizeJsonForHash(val, extraIgnoreJsonPaths);
            }

            md.update((col + "=" + val + "\n").getBytes(StandardCharsets.UTF_8));
        }
        byte[] digest = md.digest();
        StringBuilder hex = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            hex.append(Character.forDigit((b >> 4) & 0xF, 16));
            hex.append(Character.forDigit(b & 0xF, 16));
        }
        return hex.toString();
    }

    static String canonicalizeJsonForHash(String rawJson, java.util.Collection<String> extraIgnorePaths) {
        String trimmed = rawJson.trim();
        if (!trimmed.startsWith("{"))
            return rawJson;
        try {
            JSONObject obj = new JSONObject(trimmed);
            for (String key : GLOBAL_VOLATILE_JSON_KEYS) {
                removeJsonPath(obj, key);
            }
            if (extraIgnorePaths != null) {
                for (String path : extraIgnorePaths) {
                    if (path != null && !path.trim().isEmpty()) {
                        removeJsonPath(obj, path.trim());
                    }
                }
            }
            return canonicalJsonString(obj);
        } catch (Exception ignored) {
            return rawJson;
        }
    }

    private static void removeJsonPath(JSONObject root, String path) {
        int dot = path.indexOf('.');
        if (dot < 0) {
            root.remove(path);
            return;
        }
        String[] parts = path.split("\\.");
        JSONObject current = root;
        for (int i = 0; i < parts.length - 1; i++) {
            if (current == null)
                return;
            current = current.optJSONObject(parts[i]);
        }
        if (current != null) {
            current.remove(parts[parts.length - 1]);
        }
    }

    private static String canonicalJsonString(Object value) {
        if (value instanceof JSONObject) {
            JSONObject obj = (JSONObject) value;
            List<String> keys = new ArrayList<>();
            java.util.Iterator<String> it = obj.keys();
            while (it.hasNext())
                keys.add(it.next());
            java.util.Collections.sort(keys);
            StringBuilder sb = new StringBuilder("{");
            for (int i = 0; i < keys.size(); i++) {
                if (i > 0)
                    sb.append(',');
                String k = keys.get(i);
                sb.append(JSONObject.quote(k)).append(':').append(canonicalJsonString(obj.opt(k)));
            }
            return sb.append('}').toString();
        }
        if (value instanceof JSONArray) {
            JSONArray arr = (JSONArray) value;
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < arr.length(); i++) {
                if (i > 0)
                    sb.append(',');
                sb.append(canonicalJsonString(arr.opt(i)));
            }
            return sb.append(']').toString();
        }
        if (value == null || value == JSONObject.NULL)
            return "null";
        if (value instanceof String)
            return JSONObject.quote((String) value);
        return String.valueOf(value);
    }

    @Override
    public JSONArray exportRows(SQLiteDatabase db, List<String> entityIds) {
        JSONArray arr = new JSONArray();
        try {
            exportRowsStream(db, entityIds, arr::put);
        } catch (Exception e) {
            Timber.tag("BaseTableAdapter").w(e, "Failed exportRows on %s", getTableName());
        }
        return arr;
    }

    @Override
    public void exportRowsStream(SQLiteDatabase db, List<String> entityIds, RowConsumer consumer) throws Exception {
        if (entityIds == null || entityIds.isEmpty())
            return;

        int chunkSize = 500;
        for (int start = 0; start < entityIds.size(); start += chunkSize) {
            List<String> chunk = entityIds.subList(start, Math.min(start + chunkSize, entityIds.size()));
            StringBuilder placeholders = new StringBuilder();
            for (int i = 0; i < chunk.size(); i++) {
                if (i > 0)
                    placeholders.append(",");
                placeholders.append("?");
            }
            String sql = "SELECT * FROM " + getTableName() + " WHERE " + getPrimaryKeyColumn() + " IN (" + placeholders
                    + ")";
            exportQueryStream(db, sql, chunk.toArray(new String[0]), consumer);
        }
    }

    @Override
    public int importRows(SQLiteDatabase db, JSONArray rows) {
        return importArrayToTable(db, getTableName(), rows);
    }

    @Override
    public int importRowBatch(SQLiteDatabase db, List<JSONObject> rows) {
        return importListToTable(db, getTableName(), rows);
    }

    protected JSONArray exportQueryToArray(SQLiteDatabase db, String sql, String[] args, JSONArray outArray) {
        try {
            exportQueryStream(db, sql, args, outArray::put);
        } catch (Exception e) {
            Timber.tag("BaseTableAdapter").w(e, "Failed export query on %s: %s", getTableName(), sql);
        }
        return outArray;
    }

    protected void exportQueryStream(SQLiteDatabase db, String sql, String[] args, RowConsumer consumer) {
        Cursor cursor = null;
        try {
            cursor = db.rawQuery(sql, args);
            if (cursor != null) {
                String[] colNames = cursor.getColumnNames();
                while (cursor.moveToNext()) {
                    JSONObject row = new JSONObject();
                    for (int i = 0; i < colNames.length; i++) {
                        String col = colNames[i];
                        if ("rowid".equalsIgnoreCase(col))
                            continue;
                        int type = cursor.getType(i);
                        if (type == Cursor.FIELD_TYPE_NULL) {
                            row.put(col, JSONObject.NULL);
                        } else if (type == Cursor.FIELD_TYPE_INTEGER) {
                            row.put(col, cursor.getLong(i));
                        } else if (type == Cursor.FIELD_TYPE_FLOAT) {
                            row.put(col, cursor.getDouble(i));
                        } else {
                            row.put(col, cursor.getString(i));
                        }
                    }
                    consumer.accept(row);
                }
            }
        } catch (Exception e) {
            Timber.tag("BaseTableAdapter").w(e, "Failed export query on %s: %s", getTableName(), sql);
        } finally {
            if (cursor != null)
                cursor.close();
        }
    }

    protected int importArrayToTable(SQLiteDatabase db, String targetTable, JSONArray array) {
        if (array == null || array.length() == 0)
            return 0;
        List<JSONObject> list = new ArrayList<>(array.length());
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.optJSONObject(i);
            if (obj != null)
                list.add(obj);
        }
        return importListToTable(db, targetTable, list);
    }

    protected int importListToTable(SQLiteDatabase db, String targetTable, List<JSONObject> rows) {
        if (rows == null || rows.isEmpty())
            return 0;
        Set<String> validColumns = getTableColumns(db, targetTable);
        if (validColumns.isEmpty())
            return 0;

        int count = 0;
        for (JSONObject obj : rows) {
            if (obj == null)
                continue;
            ContentValues cv = new ContentValues();
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!validColumns.contains(key))
                    continue;
                if (obj.isNull(key)) {
                    cv.putNull(key);
                } else {
                    Object v = obj.opt(key);
                    if (v instanceof Long) {
                        cv.put(key, (Long) v);
                    } else if (v instanceof Integer) {
                        cv.put(key, ((Integer) v).longValue());
                    } else if (v instanceof Double) {
                        cv.put(key, (Double) v);
                    } else if (v instanceof Float) {
                        cv.put(key, ((Float) v).doubleValue());
                    } else if (v instanceof Boolean) {
                        cv.put(key, ((Boolean) v) ? 1 : 0);
                    } else {
                        cv.put(key, v != null ? v.toString() : "");
                    }
                }
            }
            if (cv.size() > 0) {
                // The sync status travels with the row. A row that is Created or Unsynced on the
                // sender stays that way here, so this device uploads it on its next server sync
                // (relay of unsynced data). A row without a status is treated as already synced.
                if (validColumns.contains("sync_status") && !cv.containsKey("sync_status")) {
                    cv.put("sync_status", BaseRepository.TYPE_Synced);
                }
                if (validColumns.contains("syncStatus") && !cv.containsKey("syncStatus")) {
                    cv.put("syncStatus", BaseRepository.TYPE_Synced);
                }
                String pk = getPrimaryKeyColumn();
                boolean canUpdateByPk = targetTable.equals(getTableName()) && cv.containsKey(pk);
                if (canUpdateByPk) {
                    String pkVal = obj.optString(pk, "");
                    if (!pkVal.isEmpty()) {
                        preserveMaxServerVersion(db, targetTable, pk, pkVal, validColumns, cv);
                    }
                    int updated = !pkVal.isEmpty()
                            ? db.update(targetTable, cv, pk + " = ?", new String[] { pkVal })
                            : 0;
                    if (updated > 0) {
                        count++;
                    } else if (db.insert(targetTable, null, cv) != -1L) {
                        count++;
                    }
                } else {
                    long rowId = db.replace(targetTable, null, cv);
                    if (rowId != -1L)
                        count++;
                }
            }
        }
        return count;
    }

    private void preserveMaxServerVersion(
            SQLiteDatabase db,
            String targetTable,
            String pkCol,
            String pkVal,
            Set<String> validColumns,
            ContentValues cv) {
        String verCol = validColumns.contains("server_version") ? "server_version"
                : (validColumns.contains("serverVersion") ? "serverVersion" : null);
        if (verCol == null || !cv.containsKey(verCol))
            return;
        Long incomingVer = cv.getAsLong(verCol);
        if (incomingVer == null)
            return;
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT " + verCol + " FROM " + targetTable + " WHERE " + pkCol + " = ?",
                    new String[] { pkVal });
            if (c != null && c.moveToFirst() && !c.isNull(0)) {
                long existingVer = c.getLong(0);
                if (existingVer > incomingVer) {
                    cv.put(verCol, existingVer);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null)
                c.close();
        }
    }

    protected Set<String> getTableColumns(SQLiteDatabase db, String targetTable) {
        Set<String> cols = new HashSet<>();
        Cursor c = null;
        try {
            c = db.rawQuery("PRAGMA table_info(" + targetTable + ")", null);
            while (c != null && c.moveToNext()) {
                String name = c.getString(1);
                if (name != null && !name.trim().isEmpty()) {
                    cols.add(name);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null)
                c.close();
        }
        return cols;
    }
}
