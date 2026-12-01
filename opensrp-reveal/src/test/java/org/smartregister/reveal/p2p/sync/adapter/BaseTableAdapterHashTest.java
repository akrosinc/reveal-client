package org.smartregister.reveal.p2p.sync.adapter;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, application = Application.class)
public class BaseTableAdapterHashTest {

    @Test
    public void canonicalizeJsonForHash_stripsTaskVolatileFieldsAndMatchesDifferentPhones() {
        List<String> taskIgnore = Arrays.asList("authoredOn", "executionPeriod", "owner");

        String phoneA = "{\"identifier\":\"t1\",\"businessStatus\":\"Sprayed\",\"status\":\"COMPLETED\","
                + "\"authoredOn\":\"2026-11-27T10:00:00Z\",\"lastModified\":\"2026-11-27T10:05:00Z\","
                + "\"executionPeriod\":{\"start\":\"2026-11-27T10:00:00Z\"},\"owner\":\"mobile.usera\","
                + "\"syncStatus\":\"Unsynced\",\"serverVersion\":3}";

        String phoneB = "{\"serverVersion\":5,\"syncStatus\":\"unsynced\",\"owner\":\"mobile.userb\","
                + "\"executionPeriod\":{\"start\":\"2026-11-27T11:30:00Z\"},"
                + "\"lastModified\":\"2026-11-27T11:31:00Z\",\"authoredOn\":\"2026-11-27T11:30:00Z\","
                + "\"status\":\"COMPLETED\",\"businessStatus\":\"Sprayed\",\"identifier\":\"t1\"}";

        assertEquals(
                BaseTableAdapter.canonicalizeJsonForHash(phoneA, taskIgnore),
                BaseTableAdapter.canonicalizeJsonForHash(phoneB, taskIgnore)
        );
    }

    @Test
    public void canonicalizeJsonForHash_ignoresSyncStatusForDataMuleComparison() {
        List<String> taskIgnore = Arrays.asList("authoredOn", "executionPeriod", "owner");

        String synced = "{\"identifier\":\"t1\",\"businessStatus\":\"Sprayed\",\"syncStatus\":\"Synced\",\"serverVersion\":5}";
        String unsynced = "{\"identifier\":\"t1\",\"businessStatus\":\"Sprayed\",\"syncStatus\":\"Unsynced\",\"serverVersion\":3}";

        assertEquals(
                BaseTableAdapter.canonicalizeJsonForHash(synced, taskIgnore),
                BaseTableAdapter.canonicalizeJsonForHash(unsynced, taskIgnore)
        );
    }

    @Test
    public void canonicalizeJsonForHash_stripsEventEnvelopeAndDotPathButPreservesNestedObs() {
        List<String> eventIgnore = Arrays.asList(
                "providerId", "eventDate", "version",
                "clientApplicationVersion", "clientDatabaseVersion",
                "details.appVersionName"
        );

        String evtA = "{\"formSubmissionId\":\"f1\",\"eventType\":\"Spray\",\"providerId\":\"userA\","
                + "\"eventDate\":\"2026-11-27T10:00:00Z\",\"dateCreated\":\"2026-11-27T10:00:01Z\","
                + "\"version\":100,\"clientApplicationVersion\":2,\"details\":{\"planIdentifier\":\"p1\",\"appVersionName\":\"1.0\"},"
                + "\"obs\":[{\"fieldCode\":\"rooms_sprayed\",\"values\":[\"3\"]}]}";

        String evtB = "{\"formSubmissionId\":\"f1\",\"eventType\":\"Spray\",\"providerId\":\"userB\","
                + "\"eventDate\":\"2026-11-27T12:00:00Z\",\"dateEdited\":\"2026-11-27T12:05:00Z\","
                + "\"version\":101,\"clientApplicationVersion\":3,\"details\":{\"planIdentifier\":\"p1\",\"appVersionName\":\"1.1\"},"
                + "\"obs\":[{\"fieldCode\":\"rooms_sprayed\",\"values\":[\"3\"]}]}";

        assertEquals(
                BaseTableAdapter.canonicalizeJsonForHash(evtA, eventIgnore),
                BaseTableAdapter.canonicalizeJsonForHash(evtB, eventIgnore)
        );

        // Changing a nested business value inside obs MUST produce a different canonical string
        String evtDifferentObs = evtB.replace("\"3\"", "\"4\"");
        assertNotEquals(
                BaseTableAdapter.canonicalizeJsonForHash(evtA, eventIgnore),
                BaseTableAdapter.canonicalizeJsonForHash(evtDifferentObs, eventIgnore)
        );
    }

    @Test
    public void canonicalizeJsonForHash_doesNotStripUnconfiguredOwnerForGenericTable() {
        String rowA = "{\"id\":\"item1\",\"owner\":\"alice\"}";
        String rowB = "{\"id\":\"item1\",\"owner\":\"bob\"}";

        assertNotEquals(
                BaseTableAdapter.canonicalizeJsonForHash(rowA, Collections.emptyList()),
                BaseTableAdapter.canonicalizeJsonForHash(rowB, Collections.emptyList())
        );
    }
}
