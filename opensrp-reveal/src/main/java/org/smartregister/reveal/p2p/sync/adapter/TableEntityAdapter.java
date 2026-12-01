package org.smartregister.reveal.p2p.sync.adapter;

import net.sqlcipher.Cursor;
import net.sqlcipher.database.SQLiteDatabase;
import org.smartregister.reveal.p2p.sync.P2pSyncMetaItem;
import timber.log.Timber;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Generic table adapter for standard SQLite tables.
 * Inherits exportRows/importRows/getTableColumns from BaseTableAdapter and
 * auto-detects common manifest columns via PRAGMA table_info.
 */
public class TableEntityAdapter extends BaseTableAdapter {

    private static final String TAG = "TableEntityAdapter";

    private final String entityType;
    private final String displayLabel;
    private final String summaryPrefix;
    private final String tableName;
    private final String primaryKeyColumn;
    private final String jurisdictionColumn;
    private final List<String> titleColumns;
    private final List<String> secondaryTitleColumns;
    private final String secondaryLabel;
    private final String defaultSync;
    private final String whereClause;
    private final boolean shortIdFallback;
    private final Set<String> hashIgnoreColumns;
    private final List<String> hashIgnoreJsonKeys;

    private TableEntityAdapter(Builder builder) {
        this.entityType = builder.entityType;
        this.displayLabel = builder.displayLabel;
        this.summaryPrefix = builder.summaryPrefix;
        this.tableName = builder.tableName;
        this.primaryKeyColumn = builder.primaryKeyColumn;
        this.jurisdictionColumn = builder.jurisdictionColumn;
        this.titleColumns = builder.titleColumns;
        this.secondaryTitleColumns = builder.secondaryTitleColumns;
        this.secondaryLabel = builder.secondaryLabel;
        this.defaultSync = builder.defaultSync;
        this.whereClause = builder.whereClause;
        this.shortIdFallback = builder.shortIdFallback;
        this.hashIgnoreColumns = Collections.unmodifiableSet(new HashSet<>(builder.hashIgnoreColumns));
        this.hashIgnoreJsonKeys = Collections.unmodifiableList(new ArrayList<>(builder.hashIgnoreJsonKeys));
    }

    public static TableEntityAdapter forTable(String tableName) {
        return forTable(tableName, null);
    }

    /**
     * 1-line factory for standard tables (with optional WHERE filter) using list order in P2pEntityRegistry.
     * Auto-detects location/jurisdiction, title, status, sync_status, and server_version columns.
     */
    public static TableEntityAdapter forTable(String tableName, String whereClause) {
        return defaultBuilderForTable(tableName, whereClause).build();
    }

    public static Builder defaultBuilderForTable(String tableName, String whereClause) {
        String clean = tableName.trim();
        String cap = clean.isEmpty() ? clean : Character.toUpperCase(clean.charAt(0)) + clean.substring(1);
        boolean isEvent = "event".equalsIgnoreCase(clean);
        Builder b = builder(clean, isEvent ? "Events / Forms" : (cap + "s"), clean)
                .summaryPrefix(isEvent ? "Form" : cap)
                .shortIdFallback("structure".equalsIgnoreCase(clean));
        if ("location".equalsIgnoreCase(clean)) {
            b.jurisdictionColumn("_id");
        }
        if (isEvent) {
            b.primaryKeyColumn("formSubmissionId")
                    .jurisdictionColumn("locationId")
                    .titleColumns("eventType")
                    .secondaryTitleColumns("eventDate")
                    .secondaryLabel(" • Date: ")
                    .defaultSync("Unsynced");
        }
        if (whereClause != null && !whereClause.trim().isEmpty()) {
            b.whereClause(whereClause);
        }
        return b;
    }

    public static Builder builder(String entityType, String displayLabel, String tableName) {
        return new Builder(entityType, displayLabel, tableName);
    }

    @Override
    protected Set<String> getHashIgnoreColumns() {
        return hashIgnoreColumns;
    }

    @Override
    protected List<String> getHashIgnoreJsonPaths() {
        return hashIgnoreJsonKeys;
    }

    @Override
    public String getEntityType() {
        return entityType;
    }

    @Override
    public String getDisplayLabel() {
        return displayLabel;
    }

    @Override
    public String getTableName() {
        return tableName;
    }

    @Override
    public String getPrimaryKeyColumn() {
        return primaryKeyColumn;
    }

    @Override
    public List<P2pSyncMetaItem> scanManifest(SQLiteDatabase db, String nowIso) {
        List<P2pSyncMetaItem> items = new ArrayList<>();
        Set<String> cols = getTableColumns(db, tableName);
        if (cols.isEmpty()) {
            throw new IllegalStateException("Table not found or has no columns: " + tableName);
        }

        if (!cols.contains(primaryKeyColumn)) {
            throw new IllegalStateException(
                    "Configured primaryKeyColumn '" + primaryKeyColumn + "' not found in table '" + tableName + "'");
        }
        if (jurisdictionColumn != null && !cols.contains(jurisdictionColumn)) {
            Timber.tag(TAG).w("Configured jurisdictionColumn '%s' not found in table '%s'", jurisdictionColumn, tableName);
        }
        for (String secCol : secondaryTitleColumns) {
            if (!cols.contains(secCol)) {
                Timber.tag(TAG).w("Configured secondaryTitleColumn '%s' not found in table '%s'", secCol, tableName);
            }
        }

        String titleExpr = coalesceCols(cols, "''", titleColumns);
        List<String> effectiveSecCols = (!secondaryTitleColumns.isEmpty())
                ? secondaryTitleColumns
                : (cols.contains("business_status") ? Arrays.asList("business_status", "status") : Collections.emptyList());
        String secExpr = effectiveSecCols.isEmpty()
                ? "''"
                : coalesceCols(cols, "''", effectiveSecCols);
        String syncFallbackSql = "'" + defaultSync.replace("'", "''") + "'";
        String syncExpr = coalesceCols(cols, syncFallbackSql, Arrays.asList("sync_status", "syncStatus"));
        String verExpr = "CAST(" + coalesceCols(cols, "0", Arrays.asList("server_version", "serverVersion")) + " AS INTEGER)";
        String modExpr = coalesceCols(cols, "''", Arrays.asList("last_modified", "lastModified", "updatedAt", "dateCreated"));
        String planExpr = coalesceCols(cols, "''", Arrays.asList("plan_id", "planId"));
        String locExpr = (jurisdictionColumn != null && cols.contains(jurisdictionColumn))
                ? "COALESCE(" + jurisdictionColumn + ", '')"
                : coalesceCols(cols, "''", Arrays.asList("location_id", "locationId", "group_id", "parent_id"));

        StringBuilder sql = new StringBuilder();
        sql.append("SELECT ").append(primaryKeyColumn)
                .append(", ").append(titleExpr)
                .append(", ").append(secExpr)
                .append(", ").append(syncExpr)
                .append(", ").append(verExpr)
                .append(", ").append(modExpr)
                .append(", ").append(planExpr)
                .append(", ").append(locExpr)
                .append(" FROM ").append(tableName);
        if (whereClause != null && !whereClause.trim().isEmpty()) {
            sql.append(" WHERE ").append(whereClause);
        }

        Cursor c = null;
        try {
            c = db.rawQuery(sql.toString(), null);
            while (c != null && c.moveToNext()) {
                String id = c.getString(0);
                if (id == null) continue;
                String rawTitle = c.getString(1);
                String title = nonEmpty(rawTitle, fallbackTitle(id));
                String sec = nonEmpty(c.getString(2), "");
                String sync = nonEmpty(c.getString(3), defaultSync);
                long ver = c.getLong(4);
                String mod = nonEmpty(c.getString(5), nowIso);
                String planId = nonEmpty(c.getString(6), "");
                String locId = nonEmpty(c.getString(7), "");

                String displayTitle = sec.isEmpty() ? title : (title + " (" + sec + ")");
                String summary = sec.isEmpty()
                        ? summaryPrefix + ": " + title + " (" + sync + ")"
                        : summaryPrefix + ": " + title + secondaryLabel + sec + " (" + sync + ")";

                items.add(new P2pSyncMetaItem(
                        id, entityType, sync, ver, mod,
                        displayTitle, summary, false, planId, locId
                ));
            }
        } catch (Exception e) {
            throw new IllegalStateException("Manifest scan failed on " + tableName, e);
        } finally {
            if (c != null) c.close();
        }
        return items;
    }

    private String fallbackTitle(String id) {
        if (!shortIdFallback) {
            return id;
        }
        String shortId = id.length() > 8 ? id.substring(0, 8) : id;
        return summaryPrefix + " " + shortId;
    }

    private String coalesceCols(Set<String> cols, String fallback, List<String> candidates) {
        StringBuilder sb = new StringBuilder("COALESCE(");
        boolean any = false;
        for (String col : candidates) {
            if (cols.contains(col)) {
                if (any) sb.append(", ");
                sb.append("NULLIF(TRIM(").append(col).append("), '')");
                any = true;
            }
        }
        if (!any) return fallback;
        sb.append(", ").append(fallback).append(")");
        return sb.toString();
    }

    private String nonEmpty(String val, String fallback) {
        return (val != null && !val.trim().isEmpty()) ? val : fallback;
    }

    public static final class Builder {
        private String entityType;
        private String displayLabel;
        private final String tableName;

        private String summaryPrefix;
        private String primaryKeyColumn = "_id";
        private String jurisdictionColumn;
        private List<String> titleColumns = Arrays.asList("title", "name", "code");
        private List<String> secondaryTitleColumns = Collections.emptyList();
        private String secondaryLabel = " • Status: ";
        private String defaultSync = "Synced";
        private String whereClause;
        private boolean shortIdFallback = false;
        private final Set<String> hashIgnoreColumns = new HashSet<>();
        private final List<String> hashIgnoreJsonKeys = new ArrayList<>();

        private Builder(String entityType, String displayLabel, String tableName) {
            this.entityType = entityType;
            this.displayLabel = displayLabel;
            this.tableName = tableName;
        }

        public Builder entityType(String entityType) {
            this.entityType = entityType;
            return this;
        }

        public Builder displayLabel(String displayLabel) {
            this.displayLabel = displayLabel;
            return this;
        }

        public Builder summaryPrefix(String summaryPrefix) {
            this.summaryPrefix = summaryPrefix;
            return this;
        }

        public Builder primaryKeyColumn(String primaryKeyColumn) {
            this.primaryKeyColumn = primaryKeyColumn;
            return this;
        }

        public Builder jurisdictionColumn(String jurisdictionColumn) {
            this.jurisdictionColumn = jurisdictionColumn;
            return this;
        }

        public Builder titleColumns(String... titleColumns) {
            this.titleColumns = Arrays.asList(titleColumns);
            return this;
        }

        public Builder secondaryTitleColumns(String... secondaryTitleColumns) {
            this.secondaryTitleColumns = Arrays.asList(secondaryTitleColumns);
            return this;
        }

        public Builder secondaryLabel(String secondaryLabel) {
            this.secondaryLabel = secondaryLabel;
            return this;
        }

        public Builder defaultSync(String defaultSync) {
            this.defaultSync = defaultSync;
            return this;
        }

        public Builder whereClause(String whereClause) {
            this.whereClause = whereClause;
            return this;
        }

        public Builder shortIdFallback(boolean shortIdFallback) {
            this.shortIdFallback = shortIdFallback;
            return this;
        }

        public Builder hashIgnoreColumns(Collection<String> cols) {
            this.hashIgnoreColumns.clear();
            if (cols != null) {
                for (String c : cols) {
                    if (c != null && !c.trim().isEmpty()) {
                        this.hashIgnoreColumns.add(c.trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
            return this;
        }

        public Builder hashIgnoreJsonKeys(Collection<String> keys) {
            this.hashIgnoreJsonKeys.clear();
            if (keys != null) {
                for (String k : keys) {
                    if (k != null && !k.trim().isEmpty()) {
                        this.hashIgnoreJsonKeys.add(k.trim());
                    }
                }
            }
            return this;
        }

        public TableEntityAdapter build() {
            if (summaryPrefix == null || summaryPrefix.trim().isEmpty()) {
                throw new IllegalStateException("summaryPrefix is required for TableEntityAdapter (" + entityType + ")");
            }
            return new TableEntityAdapter(this);
        }
    }
}
