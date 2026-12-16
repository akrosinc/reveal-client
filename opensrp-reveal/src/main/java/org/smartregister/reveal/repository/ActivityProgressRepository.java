package org.smartregister.reveal.repository;

import android.content.ContentValues;
import android.text.TextUtils;

import net.sqlcipher.Cursor;
import net.sqlcipher.database.SQLiteDatabase;
import net.sqlcipher.database.SQLiteDatabaseCorruptException;

import org.apache.commons.lang3.StringUtils;
import org.smartregister.domain.Location;
import org.smartregister.domain.Task;
import org.smartregister.repository.BaseRepository;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.model.ActivityProgress;
import org.smartregister.reveal.model.ActivityProgressState;
import org.smartregister.reveal.util.ActivityProgressEvaluator;
import org.smartregister.util.DatabaseMigrationUtils;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import timber.log.Timber;

/**
 * Local store of {@link ActivityProgress}: the evaluated state of a location for a plan, computed
 * from the location's parent tasks and synced to the server.
 *
 * <p>Schema: {@code activity_progress(plan_id, location_id, state, total, not_visited,
 * in_progress, complete, server_version, sync_status)} with primary key (plan_id, location_id).
 * A location with no tasks has no row (and therefore no polygon fill).</p>
 *
 * <p>Rows are recomputed on every task write ({@code TaskRepository.addOrUpdate}) and in bulk
 * ({@link #recomputeAll()}). A recompute only touches a row when its values changed, so an
 * unchanged location is never re-pushed. Race handling between devices is not done: the last
 * writer wins.</p>
 */
public class ActivityProgressRepository extends BaseRepository {

    public static final String ACTIVITY_PROGRESS_TABLE = "activity_progress";

    public static final String PLAN_ID = "plan_id";
    public static final String LOCATION_ID = "location_id";
    public static final String STATE = "state";
    public static final String TOTAL = "total";
    public static final String NOT_VISITED = "not_visited";
    public static final String IN_PROGRESS = "in_progress";
    public static final String COMPLETE = "complete";
    /** JSON object: task count per normalised business status. */
    public static final String STATUS_COUNTS = "status_counts";
    public static final String SERVER_VERSION = "server_version";
    public static final String SYNC_STATUS = "sync_status";
    /**
     * Name of the location's geographic level (an entry of the plan's
     * {@code hierarchyGeographicLevels}). Local only: copied here when the row is written so the
     * counts per level are one GROUP BY on this table. Never sent to the server.
     */
    public static final String GEOGRAPHIC_LEVEL = "geographic_level";

    /** Level used for a location found in the structure table that carries no level of its own. */
    private static final String STRUCTURE_LEVEL = "structure";

    private static final String CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS " + ACTIVITY_PROGRESS_TABLE + " (" +
                    PLAN_ID + " VARCHAR NOT NULL, " +
                    LOCATION_ID + " VARCHAR NOT NULL, " +
                    STATE + " VARCHAR NOT NULL, " +
                    TOTAL + " INTEGER NOT NULL DEFAULT 0, " +
                    NOT_VISITED + " INTEGER NOT NULL DEFAULT 0, " +
                    IN_PROGRESS + " INTEGER NOT NULL DEFAULT 0, " +
                    COMPLETE + " INTEGER NOT NULL DEFAULT 0, " +
                    STATUS_COUNTS + " VARCHAR, " +
                    SERVER_VERSION + " INTEGER, " +
                    GEOGRAPHIC_LEVEL + " VARCHAR, " +
                    SYNC_STATUS + " VARCHAR NOT NULL DEFAULT '" + BaseRepository.TYPE_Created + "', " +
                    "PRIMARY KEY(" + PLAN_ID + "," + LOCATION_ID + ")" +
                    ");";

    private static final String CREATE_SYNC_INDEX =
            "CREATE INDEX IF NOT EXISTS " + ACTIVITY_PROGRESS_TABLE + "_sync_ind ON " +
                    ACTIVITY_PROGRESS_TABLE + "(" + SYNC_STATUS + ")";

    /** Speeds up the per-location recompute that runs on every task write. */
    private static final String CREATE_TASK_LOCATION_INDEX =
            "CREATE INDEX IF NOT EXISTS task_plan_structure_ind ON task(plan_id, structure_id)";

    /**
     * While true, {@link #recomputeLocation(String, String)} does nothing. Used around a bulk task
     * pull so thousands of task writes do not each trigger a recompute; the caller runs
     * {@link #recomputeAll()} once afterwards.
     */
    private static volatile boolean bulkLoading = false;

    /** The DDL only needs to run once per process; it is IF NOT EXISTS, so a rerun is harmless. */
    private static volatile boolean tableEnsured = false;

    private static final Gson GSON = new Gson();
    private static final java.lang.reflect.Type COUNTS_TYPE =
            new TypeToken<Map<String, Integer>>() {
            }.getType();

    /** Task counts of one (plan, location): the totals and the count per normalised status. */
    private static final class Counts {
        int total;
        int notVisited;
        int inProgress;
        int complete;
        final Map<String, Integer> byStatus = new HashMap<>();
    }

    public static void createTable(SQLiteDatabase database) {
        try {
            database.execSQL(CREATE_TABLE);
            database.execSQL(CREATE_SYNC_INDEX);
        } catch (SQLiteDatabaseCorruptException e) {
            Timber.e(e, "Unable to create %s", ACTIVITY_PROGRESS_TABLE);
        }
    }

    /**
     * {@link #createTable(SQLiteDatabase)} only runs for a fresh database; an app upgraded in place
     * would otherwise have no table. The DDL is {@code IF NOT EXISTS}, so this is a cheap no-op once
     * the table is present (same approach as {@code IntentDataRepository}).
     */
    private void ensureTable() {
        if (tableEnsured) {
            return;
        }
        try {
            SQLiteDatabase db = getWritableDatabase();
            db.execSQL(CREATE_TABLE);
            // A table created before the level column existed gets it added here.
            DatabaseMigrationUtils.addColumnIfNotExists(db, ACTIVITY_PROGRESS_TABLE, GEOGRAPHIC_LEVEL, "VARCHAR");
            db.execSQL(CREATE_SYNC_INDEX);
            db.execSQL(CREATE_TASK_LOCATION_INDEX);
            tableEnsured = true;
        } catch (Exception e) {
            Timber.e(e, "Unable to ensure %s exists", ACTIVITY_PROGRESS_TABLE);
        }
    }

    public static void setBulkLoading(boolean loading) {
        bulkLoading = loading;
    }

    // ---------------------------------------------------------------------------------------
    // Recompute
    // ---------------------------------------------------------------------------------------

    /**
     * Recomputes the row for one location of one plan from its tasks. Does nothing while a bulk
     * load is in progress, or when the plan or location is blank. A location with no tasks left is
     * left untouched (a stale row is preferred to deleting a row another device wrote).
     */
    public void recomputeLocation(String planId, String locationId) {
        if (bulkLoading || StringUtils.isBlank(planId) || StringUtils.isBlank(locationId)) {
            return;
        }
        try {
            ensureTable();
            Map<String, Counts> counts = new HashMap<>();
            queryCounts(planId, locationId, counts);
            Counts c = counts.get(key(planId, locationId));
            if (c == null) {
                return;
            }
            ActivityProgress row = buildUpdate(planId, locationId, c, getRow(planId, locationId));
            if (row != null) {
                write(row);
            }
        } catch (Exception e) {
            // Never let progress bookkeeping break a task write.
            Timber.tag("Reveal Exception").w(e, "Unable to recompute activity progress for %s / %s",
                    planId, locationId);
        }
    }

    /**
     * Recomputes every (plan, location) that has tasks. One grouped query, and only rows whose
     * values changed are written. Safe to call repeatedly.
     */
    public void recomputeAll() {
        try {
            ensureTable();
            Map<String, Counts> counts = new HashMap<>();
            queryCounts(null, null, counts);
            if (counts.isEmpty()) {
                return;
            }
            Map<String, ActivityProgress> existing = new HashMap<>();
            for (ActivityProgress row : getAll()) {
                existing.put(key(row.getPlanIdentifier(), row.getLocationIdentifier()), row);
            }
            // Work out the changed rows first (this looks up each new location's level), then
            // write them together in one transaction.
            List<ActivityProgress> changed = new ArrayList<>();
            for (Map.Entry<String, Counts> entry : counts.entrySet()) {
                String[] parts = entry.getKey().split("\\|", 2);
                ActivityProgress row = buildUpdate(parts[0], parts[1], entry.getValue(),
                        existing.get(entry.getKey()));
                if (row != null) {
                    changed.add(row);
                }
            }
            if (changed.isEmpty()) {
                return;
            }
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                for (ActivityProgress row : changed) {
                    write(row);
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Unable to recompute activity progress");
        }
    }

    /**
     * Groups parent, active tasks by plan, location and business status.
     *
     * @param planId     restrict to a plan, or null for all plans
     * @param locationId restrict to a location, or null for all locations
     */
    private void queryCounts(String planId, String locationId, Map<String, Counts> counts) {
        StringBuilder sql = new StringBuilder("SELECT plan_id, structure_id, business_status, COUNT(*) FROM task")
                .append(" WHERE parent_task_id IS NULL AND structure_id IS NOT NULL AND structure_id != ''")
                .append(" AND status NOT IN (")
                .append(TextUtils.join(",", Collections.nCopies(Task.INACTIVE_TASK_STATUS.length, "?")))
                .append(")");
        List<String> args = new ArrayList<>();
        Collections.addAll(args, Task.INACTIVE_TASK_STATUS);
        if (planId != null) {
            sql.append(" AND plan_id = ?");
            args.add(planId);
        }
        if (locationId != null) {
            sql.append(" AND structure_id = ?");
            args.add(locationId);
        }
        sql.append(" GROUP BY plan_id, structure_id, business_status");

        Cursor cursor = null;
        try {
            cursor = getReadableDatabase().rawQuery(sql.toString(), args.toArray(new String[0]));
            while (cursor.moveToNext()) {
                String plan = cursor.getString(0);
                String location = cursor.getString(1);
                String businessStatus = cursor.getString(2);
                int count = cursor.getInt(3);
                Counts c = counts.computeIfAbsent(key(plan, location), k -> new Counts());
                c.total += count;
                c.byStatus.merge(ActivityProgressEvaluator.normalise(businessStatus), count, Integer::sum);
                // Legacy totals, still sent so older servers/readers keep working.
                if (ActivityProgressState.isNotVisited(businessStatus)) {
                    c.notVisited += count;
                } else if (ActivityProgressState.isInProgress(businessStatus)) {
                    c.inProgress += count;
                } else {
                    c.complete += count;
                }
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    /**
     * Works out the row to write, or null when nothing needs writing.
     *
     * <ul>
     *     <li>A new row is Created; a Synced row whose values changed becomes Unsynced; a row that
     *     is already Created or Unsynced keeps that status.</li>
     *     <li>The geographic level is kept once known and looked up only when missing. A row whose
     *     values are unchanged but which has no level yet is rewritten with the level only; its
     *     sync status is left alone, so it is not pushed again.</li>
     * </ul>
     */
    private ActivityProgress buildUpdate(String planId, String locationId, Counts c, ActivityProgress existing) {
        ActivityProgressState state = ActivityProgressEvaluator.evaluate(planId, c.total, c.byStatus);
        if (state == null) {
            return null;
        }
        ActivityProgress updated = new ActivityProgress(planId, locationId, state, c.total,
                c.notVisited, c.inProgress, c.complete, c.byStatus);

        String level = existing != null && existing.getGeographicLevel() != null
                ? existing.getGeographicLevel() : resolveGeographicLevel(locationId);

        if (existing != null && existing.sameValuesAs(updated)) {
            if (existing.getGeographicLevel() == null && level != null) {
                existing.setGeographicLevel(level);
                return existing;
            }
            return null;
        }

        updated.setGeographicLevel(level);
        if (existing == null) {
            updated.setSyncStatus(BaseRepository.TYPE_Created);
            updated.setServerVersion(0L);
        } else {
            updated.setServerVersion(existing.getServerVersion());
            updated.setSyncStatus(BaseRepository.TYPE_Created.equals(existing.getSyncStatus())
                    ? BaseRepository.TYPE_Created : BaseRepository.TYPE_Unsynced);
        }
        return updated;
    }

    /**
     * Finds the location's geographic level: first in the location table (operational areas and
     * admin levels), then in the structure table, where a missing level means "structure".
     * Returns null when the location is not on the device yet; a later recompute fills it in.
     */
    private String resolveGeographicLevel(String locationId) {
        try {
            Location location = RevealApplication.getInstance().getLocationRepository()
                    .getLocationById(locationId);
            if (location != null) {
                return levelOf(location);
            }
            Location structure = RevealApplication.getInstance().getStructureRepository()
                    .getLocationById(locationId);
            if (structure != null) {
                String level = levelOf(structure);
                return level != null ? level : STRUCTURE_LEVEL;
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Unable to resolve geographic level for %s", locationId);
        }
        return null;
    }

    private static String levelOf(Location location) {
        if (location.getProperties() == null
                || StringUtils.isBlank(location.getProperties().getGeographicLevel())) {
            return null;
        }
        return location.getProperties().getGeographicLevel();
    }

    // ---------------------------------------------------------------------------------------
    // Reads
    // ---------------------------------------------------------------------------------------

    public ActivityProgress getRow(String planId, String locationId) {
        Cursor cursor = null;
        try {
            cursor = getReadableDatabase().rawQuery(
                    "SELECT * FROM " + ACTIVITY_PROGRESS_TABLE + " WHERE " + PLAN_ID + " = ? AND "
                            + LOCATION_ID + " = ?", new String[]{planId, locationId});
            if (cursor.moveToFirst()) {
                return readCursor(cursor);
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    /** All rows, keyed internally by the caller. */
    public List<ActivityProgress> getAll() {
        return query("SELECT * FROM " + ACTIVITY_PROGRESS_TABLE, new String[0]);
    }

    /** Rows of one plan keyed by location id, for rendering. Empty when the table is missing. */
    public Map<String, ActivityProgress> getByPlan(String planId) {
        Map<String, ActivityProgress> result = new HashMap<>();
        if (StringUtils.isBlank(planId)) {
            return result;
        }
        try {
            ensureTable();
            for (ActivityProgress row : query("SELECT * FROM " + ACTIVITY_PROGRESS_TABLE
                    + " WHERE " + PLAN_ID + " = ?", new String[]{planId})) {
                result.put(row.getLocationIdentifier(), row);
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Unable to read activity progress for plan %s", planId);
        }
        return result;
    }

    /**
     * Number of locations per geographic level and state for a plan, for the progress panel.
     * One GROUP BY on this table. Rows whose level is not known yet are grouped under {@code null}.
     * Keys keep the order the database returns; sort them with the plan's
     * {@code hierarchyGeographicLevels} for display.
     */
    public Map<String, Map<ActivityProgressState, Integer>> getCountsByLevel(String planId) {
        Map<String, Map<ActivityProgressState, Integer>> result = new LinkedHashMap<>();
        if (StringUtils.isBlank(planId)) {
            return result;
        }
        Cursor cursor = null;
        try {
            ensureTable();
            cursor = getReadableDatabase().rawQuery("SELECT " + GEOGRAPHIC_LEVEL + ", " + STATE
                    + ", COUNT(*) FROM " + ACTIVITY_PROGRESS_TABLE + " WHERE " + PLAN_ID + " = ? GROUP BY "
                    + GEOGRAPHIC_LEVEL + ", " + STATE, new String[]{planId});
            while (cursor.moveToNext()) {
                String level = cursor.getString(0);
                ActivityProgressState state = ActivityProgressState.fromName(cursor.getString(1));
                if (state == null) {
                    continue;
                }
                result.computeIfAbsent(level, k -> new EnumMap<>(ActivityProgressState.class))
                        .put(state, cursor.getInt(2));
            }
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Unable to count activity progress by level for plan %s", planId);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return result;
    }

    /** Rows waiting to be pushed (Created or Unsynced). */
    public List<ActivityProgress> getUnsynced() {
        ensureTable();
        return query("SELECT * FROM " + ACTIVITY_PROGRESS_TABLE + " WHERE " + SYNC_STATUS + " IN (?,?)",
                new String[]{BaseRepository.TYPE_Created, BaseRepository.TYPE_Unsynced});
    }

    private List<ActivityProgress> query(String sql, String[] args) {
        List<ActivityProgress> rows = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = getReadableDatabase().rawQuery(sql, args);
            while (cursor.moveToNext()) {
                rows.add(readCursor(cursor));
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return rows;
    }

    private ActivityProgress readCursor(Cursor cursor) {
        ActivityProgress row = new ActivityProgress();
        row.setPlanIdentifier(cursor.getString(cursor.getColumnIndex(PLAN_ID)));
        row.setLocationIdentifier(cursor.getString(cursor.getColumnIndex(LOCATION_ID)));
        row.setState(ActivityProgressState.fromName(cursor.getString(cursor.getColumnIndex(STATE))));
        row.setTotal(cursor.getInt(cursor.getColumnIndex(TOTAL)));
        row.setNotVisited(cursor.getInt(cursor.getColumnIndex(NOT_VISITED)));
        row.setInProgress(cursor.getInt(cursor.getColumnIndex(IN_PROGRESS)));
        row.setComplete(cursor.getInt(cursor.getColumnIndex(COMPLETE)));
        String countsJson = cursor.getString(cursor.getColumnIndex(STATUS_COUNTS));
        if (countsJson != null && !countsJson.isEmpty()) {
            try {
                row.setStatusCounts(GSON.fromJson(countsJson, COUNTS_TYPE));
            } catch (Exception e) {
                Timber.tag("Reveal Exception").w(e, "Unreadable status counts for activity progress");
            }
        }
        row.setServerVersion(cursor.getLong(cursor.getColumnIndex(SERVER_VERSION)));
        row.setSyncStatus(cursor.getString(cursor.getColumnIndex(SYNC_STATUS)));
        int levelIndex = cursor.getColumnIndex(GEOGRAPHIC_LEVEL);
        if (levelIndex >= 0) {
            row.setGeographicLevel(cursor.getString(levelIndex));
        }
        return row;
    }

    // ---------------------------------------------------------------------------------------
    // Sync support
    // ---------------------------------------------------------------------------------------

    /** Marks a pushed row as Synced and stores the server version the server assigned. */
    public void markSynced(String planId, String locationId, Long serverVersion) {
        try {
            ContentValues values = new ContentValues();
            values.put(SYNC_STATUS, BaseRepository.TYPE_Synced);
            if (serverVersion != null) {
                values.put(SERVER_VERSION, serverVersion);
            }
            getWritableDatabase().update(ACTIVITY_PROGRESS_TABLE, values,
                    PLAN_ID + " = ? AND " + LOCATION_ID + " = ?", new String[]{planId, locationId});
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Unable to mark activity progress synced for %s / %s",
                    planId, locationId);
        }
    }

    /**
     * Stores a row received from the server as Synced. A local row that is still Created or
     * Unsynced is kept (the push that runs before the pull normally clears these).
     *
     * @return true when the row was written
     */
    public boolean saveFromServer(ActivityProgress serverRow) {
        if (serverRow == null || StringUtils.isBlank(serverRow.getPlanIdentifier())
                || StringUtils.isBlank(serverRow.getLocationIdentifier()) || serverRow.getState() == null) {
            return false;
        }
        try {
            ensureTable();
            ActivityProgress local = getRow(serverRow.getPlanIdentifier(), serverRow.getLocationIdentifier());
            if (local != null && !BaseRepository.TYPE_Synced.equals(local.getSyncStatus())) {
                return false;
            }
            serverRow.setSyncStatus(BaseRepository.TYPE_Synced);
            // The server does not carry the level: keep the one we know, otherwise look it up.
            String level = local != null && local.getGeographicLevel() != null
                    ? local.getGeographicLevel() : resolveGeographicLevel(serverRow.getLocationIdentifier());
            serverRow.setGeographicLevel(level);
            write(serverRow);
            return true;
        } catch (Exception e) {
            Timber.tag("Reveal Exception").w(e, "Unable to save activity progress from server");
            return false;
        }
    }

    private void write(ActivityProgress row) {
        ContentValues values = new ContentValues();
        values.put(PLAN_ID, row.getPlanIdentifier());
        values.put(LOCATION_ID, row.getLocationIdentifier());
        values.put(STATE, row.getState().name());
        values.put(TOTAL, row.getTotal());
        values.put(NOT_VISITED, row.getNotVisited());
        values.put(IN_PROGRESS, row.getInProgress());
        values.put(COMPLETE, row.getComplete());
        values.put(STATUS_COUNTS, row.getStatusCounts() == null ? null : GSON.toJson(row.getStatusCounts()));
        values.put(SERVER_VERSION, row.getServerVersion() == null ? 0L : row.getServerVersion());
        values.put(GEOGRAPHIC_LEVEL, row.getGeographicLevel());
        values.put(SYNC_STATUS, row.getSyncStatus());
        getWritableDatabase().replace(ACTIVITY_PROGRESS_TABLE, null, values);
    }

    private static String key(String planId, String locationId) {
        return planId + "|" + locationId;
    }
}
