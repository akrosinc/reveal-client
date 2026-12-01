package org.smartregister.reveal.p2p.sync.adapter;

import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.reveal.application.RevealApplication;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class P2pEntityRegistry {

    private static final String CONFIG_ASSET = "p2p_sync_config.json";
    private static final List<P2pEntityAdapter> ADAPTERS;
    private static final Map<String, P2pEntityAdapter> ADAPTER_MAP;

    static {
        List<P2pEntityAdapter> list = loadFromAssets();
        if (list.isEmpty()) {
            throw new IllegalStateException("No entities configured in " + CONFIG_ASSET);
        }
        ADAPTERS = Collections.unmodifiableList(list);

        Map<String, P2pEntityAdapter> map = new HashMap<>();
        for (P2pEntityAdapter adapter : ADAPTERS) {
            String type = adapter.getEntityType();
            if (type == null || type.trim().isEmpty()) {
                throw new IllegalStateException("Blank entityType in " + CONFIG_ASSET);
            }
            if (map.put(type, adapter) != null) {
                throw new IllegalStateException("Duplicate entityType in " + CONFIG_ASSET + ": " + type);
            }
        }
        ADAPTER_MAP = Collections.unmodifiableMap(map);
    }

    private P2pEntityRegistry() {}

    private static List<P2pEntityAdapter> loadFromAssets() {
        List<P2pEntityAdapter> result = new ArrayList<>();
        try {
            RevealApplication app = RevealApplication.getInstance();
            if (app == null) {
                throw new IllegalStateException("RevealApplication is null; cannot load " + CONFIG_ASSET);
            }

            InputStream is = app.getAssets().open(CONFIG_ASSET);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int read;
            try {
                while ((read = is.read(buf)) != -1) {
                    baos.write(buf, 0, read);
                }
            } finally {
                is.close();
            }

            JSONObject root = new JSONObject(new String(baos.toByteArray(), StandardCharsets.UTF_8));
            JSONArray entities = root.optJSONArray("entities");
            if (entities == null) {
                throw new IllegalStateException("Missing 'entities' array in " + CONFIG_ASSET);
            }

            for (int i = 0; i < entities.length(); i++) {
                JSONObject entry = entities.optJSONObject(i);
                if (entry == null) continue;
                String adapterKind = entry.optString("adapter", "");
                if ("plan".equalsIgnoreCase(adapterKind)) {
                    result.add(new PlanEntityAdapter());
                    continue;
                }

                String table = entry.optString("table", "").trim();
                if (table.isEmpty()) continue;

                String where = entry.optString("where", "").trim();
                TableEntityAdapter.Builder b = TableEntityAdapter.defaultBuilderForTable(
                        table, where.isEmpty() ? null : where);
                if (entry.has("entityType")) b.entityType(entry.getString("entityType"));
                if (entry.has("displayLabel")) b.displayLabel(entry.getString("displayLabel"));
                if (entry.has("summaryPrefix")) b.summaryPrefix(entry.getString("summaryPrefix"));
                if (entry.has("primaryKey")) b.primaryKeyColumn(entry.getString("primaryKey"));
                if (entry.has("jurisdictionColumn")) b.jurisdictionColumn(entry.getString("jurisdictionColumn"));
                if (entry.has("defaultSync")) b.defaultSync(entry.getString("defaultSync"));
                if (entry.has("shortIdFallback")) b.shortIdFallback(entry.getBoolean("shortIdFallback"));
                if (entry.has("hashIgnoreColumns")) {
                    b.hashIgnoreColumns(jsonArrayToList(entry.optJSONArray("hashIgnoreColumns")));
                }
                if (entry.has("hashIgnoreJsonKeys")) {
                    b.hashIgnoreJsonKeys(jsonArrayToList(entry.optJSONArray("hashIgnoreJsonKeys")));
                }
                result.add(b.build());
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load " + CONFIG_ASSET, e);
        }
        return result;
    }

    private static List<String> jsonArrayToList(JSONArray arr) {
        if (arr == null) return Collections.emptyList();
        List<String> out = new ArrayList<>(arr.length());
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, "").trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    public static List<P2pEntityAdapter> adaptersSortedByOrder() {
        return ADAPTERS;
    }



    public static String displayLabelFor(String entityType) {
        P2pEntityAdapter adapter = ADAPTER_MAP.get(entityType);
        if (adapter != null) return adapter.getDisplayLabel();
        if (entityType == null || entityType.isEmpty()) return "";
        return entityType.substring(0, 1).toUpperCase() + entityType.substring(1);
    }
}
