package org.smartregister.reveal.repository;

import android.content.ContentValues;

import net.sqlcipher.Cursor;
import net.sqlcipher.database.SQLiteDatabase;
import net.sqlcipher.database.SQLiteDatabaseCorruptException;

import org.smartregister.repository.BaseRepository;

import java.util.UUID;

import timber.log.Timber;

/**
 * Generic staging table for handing large payloads between activities without putting them in an
 * {@link android.content.Intent}. Intents are delivered over a Binder transaction with a hard size
 * limit (~1 MB shared per process); serializing big object graphs (e.g. a location's full task
 * list) overflows it and throws {@link android.os.TransactionTooLargeException}.
 *
 * <p>Instead, the producer stores a JSON blob here, passes only the generated primary key through
 * the intent, and the consumer reads the row back and deserializes it against the recorded class.
 * Rows are one-shot: the consumer deletes the row once read.</p>
 *
 * <p>Schema: {@code intent_data(id TEXT PK, class TEXT, data TEXT)} where {@code data} is a JSON
 * document shaped like {@code class}.</p>
 */
public class IntentDataRepository extends BaseRepository {

    public static final String INTENT_DATA_TABLE = "intent_data";

    public static final String ID = "id";
    public static final String CLASS = "class";
    public static final String DATA = "data";

    private static final String CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS " + INTENT_DATA_TABLE + " (" +
                    ID + " TEXT NOT NULL, " +
                    CLASS + " TEXT NOT NULL, " +
                    DATA + " TEXT NOT NULL, " +
                    "PRIMARY KEY(" + ID + ")" +
                    ");";

    public static void createTable(SQLiteDatabase database) {
        try {
            database.execSQL(CREATE_TABLE);
        } catch (SQLiteDatabaseCorruptException e) {
            Timber.e(e, "Unable to create %s", INTENT_DATA_TABLE);
        }
    }

    /**
     * Ensures the table exists before a read/write. {@link #createTable(SQLiteDatabase)} only runs
     * on a fresh database (via {@code RevealRepository.onCreate}); on an app that was upgraded in
     * place the table would otherwise be missing. The DDL is {@code IF NOT EXISTS}, so this is a
     * cheap no-op once the table is present.
     */
    private void ensureTable() {
        try {
            getWritableDatabase().execSQL(CREATE_TABLE);
        } catch (Exception e) {
            Timber.e(e, "Unable to ensure %s exists", INTENT_DATA_TABLE);
        }
    }

    /**
     * Stores a JSON payload and returns the generated primary key to pass through the intent.
     *
     * @param className fully-qualified class (or element class, for collections) the JSON matches
     * @param dataJson  the serialized payload
     * @return the generated row id, or {@code null} if the write failed
     */
    public String save(String className, String dataJson) {
        ensureTable();
        String id = UUID.randomUUID().toString();
        ContentValues values = new ContentValues();
        values.put(ID, id);
        values.put(CLASS, className);
        values.put(DATA, dataJson);
        try {
            getWritableDatabase().replace(INTENT_DATA_TABLE, null, values);
            return id;
        } catch (Exception e) {
            Timber.e(e, "Unable to save intent data for class %s", className);
            return null;
        }
    }

    /** Reads the stored JSON payload for the given id, or {@code null} if not found. */
    public String readData(String id) {
        if (id == null) {
            return null;
        }
        ensureTable();
        Cursor cursor = null;
        try {
            cursor = getReadableDatabase().rawQuery(
                    "SELECT " + DATA + " FROM " + INTENT_DATA_TABLE + " WHERE " + ID + " = ?",
                    new String[]{id});
            if (cursor.moveToFirst()) {
                return cursor.getString(cursor.getColumnIndex(DATA));
            }
        } catch (Exception e) {
            Timber.e(e, "Unable to read intent data for id %s", id);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    /** Removes a staged row. Safe to call with an unknown id. */
    public void delete(String id) {
        if (id == null) {
            return;
        }
        try {
            getWritableDatabase().delete(INTENT_DATA_TABLE, ID + " = ?", new String[]{id});
        } catch (Exception e) {
            Timber.e(e, "Unable to delete intent data for id %s", id);
        }
    }
}
