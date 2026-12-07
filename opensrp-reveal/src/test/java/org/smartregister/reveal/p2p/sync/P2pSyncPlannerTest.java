package org.smartregister.reveal.p2p.sync;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, application = Application.class)
public class P2pSyncPlannerTest {

    private static P2pSyncMetaItem planItem(String id) {
        return new P2pSyncMetaItem(id, "plan", "Synced", 1L, "", "Plan", "", false, id, "");
    }

    private static P2pSyncMetaItem locationItem(String id) {
        return new P2pSyncMetaItem(id, "location", "Synced", 1L, "", "Loc", "", false, "", id);
    }

    @Test
    public void plan_sendsLocalUnsyncedAndReceivesRemoteUnsynced() {
        Map<String, P2pSyncMetaItem> local = new LinkedHashMap<>();
        local.put("plan-1", planItem("plan-1"));
        local.put("loc-1", locationItem("loc-1"));
        local.put("task-a", new P2pSyncMetaItem("task-a", "task", "Unsynced", 1L, "", "Task A", "Sprayed", false, "plan-1", "loc-1", "hashA1"));
        local.put("task-b", new P2pSyncMetaItem("task-b", "task", "Synced", 1L, "", "Task B", "Ready", false, "plan-1", "loc-1", "hashB1"));

        Map<String, P2pSyncMetaItem> remote = new LinkedHashMap<>();
        remote.put("plan-1", planItem("plan-1"));
        remote.put("loc-1", locationItem("loc-1"));
        remote.put("task-a", new P2pSyncMetaItem("task-a", "task", "Synced", 1L, "", "Task A", "Ready", false, "plan-1", "loc-1", "hashA0"));
        remote.put("task-b", new P2pSyncMetaItem("task-b", "task", "Unsynced", 1L, "", "Task B", "Sprayed", false, "plan-1", "loc-1", "hashB2"));

        P2pSyncPlanner.SyncPlan result = P2pSyncPlanner.plan(local, remote);

        assertEquals(1, result.getToSend().size());
        assertEquals("task-a", result.getToSend().get(0).getEntityId());
        assertEquals(1, result.getToReceiveIds().size());
        assertTrue(result.getToReceiveIds().contains("task-b"));
        assertTrue(result.getConflicts().isEmpty());
    }

    @Test
    public void plan_identicalContentHashAvoidsConflictWhenBothUnsynced() {
        Map<String, P2pSyncMetaItem> local = new LinkedHashMap<>();
        local.put("plan-1", planItem("plan-1"));
        local.put("loc-1", locationItem("loc-1"));
        local.put("task-1", new P2pSyncMetaItem("task-1", "task", "Unsynced", 1L, "", "Task 1", "Sprayed", false, "plan-1", "loc-1", "same-hash"));

        Map<String, P2pSyncMetaItem> remote = new LinkedHashMap<>();
        remote.put("plan-1", planItem("plan-1"));
        remote.put("loc-1", locationItem("loc-1"));
        remote.put("task-1", new P2pSyncMetaItem("task-1", "task", "Unsynced", 1L, "", "Task 1", "Sprayed", false, "plan-1", "loc-1", "same-hash"));

        P2pSyncPlanner.SyncPlan result = P2pSyncPlanner.plan(local, remote);

        assertTrue(result.getConflicts().isEmpty());
        assertTrue(result.getToSend().isEmpty());
        assertTrue(result.getToReceiveIds().isEmpty());
        assertEquals(3, result.getIdenticalCount()); // plan-1, loc-1, task-1
    }

    @Test
    public void plan_differentContentHashProducesConflictWhenBothUnsynced() {
        Map<String, P2pSyncMetaItem> local = new LinkedHashMap<>();
        local.put("plan-1", planItem("plan-1"));
        local.put("loc-1", locationItem("loc-1"));
        local.put("task-1", new P2pSyncMetaItem("task-1", "task", "Unsynced", 1L, "", "Task 1", "Sprayed", false, "plan-1", "loc-1", "hash-local"));

        Map<String, P2pSyncMetaItem> remote = new LinkedHashMap<>();
        remote.put("plan-1", planItem("plan-1"));
        remote.put("loc-1", locationItem("loc-1"));
        remote.put("task-1", new P2pSyncMetaItem("task-1", "task", "Unsynced", 1L, "", "Task 1", "Not Sprayed", false, "plan-1", "loc-1", "hash-remote"));

        P2pSyncPlanner.SyncPlan result = P2pSyncPlanner.plan(local, remote);

        assertEquals(1, result.getConflicts().size());
        assertEquals("task-1", result.getConflicts().get(0).getEntityId());
        assertEquals("Sprayed", result.getConflicts().get(0).getLocalDetails());
        assertEquals("Not Sprayed", result.getConflicts().get(0).getRemoteDetails());
    }

    @Test
    public void plan_ignoresEntitiesOutsideCommonPlanAndLocationScope() {
        Map<String, P2pSyncMetaItem> local = new LinkedHashMap<>();
        local.put("plan-1", planItem("plan-1"));
        local.put("loc-1", locationItem("loc-1"));
        local.put("task-other-plan", new P2pSyncMetaItem("task-other-plan", "task", "Unsynced", 1L, "", "Other", "", false, "plan-2", "loc-1", "h1"));
        local.put("task-other-loc", new P2pSyncMetaItem("task-other-loc", "task", "Unsynced", 1L, "", "Other", "", false, "plan-1", "loc-2", "h2"));

        Map<String, P2pSyncMetaItem> remote = new LinkedHashMap<>();
        remote.put("plan-1", planItem("plan-1"));
        remote.put("loc-1", locationItem("loc-1"));

        P2pSyncPlanner.SyncPlan result = P2pSyncPlanner.plan(local, remote);

        assertTrue(result.getToSend().isEmpty());
        assertTrue(result.getToReceiveIds().isEmpty());
    }

    @Test
    public void plan_dataMule_syncedHigherVersionWithSameHashUpgradesLocalUnsynced() {
        Map<String, P2pSyncMetaItem> local = new LinkedHashMap<>();
        local.put("plan-1", planItem("plan-1"));
        local.put("loc-1", locationItem("loc-1"));
        local.put("task-1", new P2pSyncMetaItem("task-1", "task", "Unsynced", 3L, "", "Task 1", "Sprayed", false, "plan-1", "loc-1", "same-hash"));

        Map<String, P2pSyncMetaItem> remote = new LinkedHashMap<>();
        remote.put("plan-1", planItem("plan-1"));
        remote.put("loc-1", locationItem("loc-1"));
        remote.put("task-1", new P2pSyncMetaItem("task-1", "task", "Synced", 5L, "", "Task 1", "Sprayed", false, "plan-1", "loc-1", "same-hash"));

        P2pSyncPlanner.SyncPlan result = P2pSyncPlanner.plan(local, remote);

        assertTrue(result.getToSend().isEmpty());
        assertTrue(result.getConflicts().isEmpty());
        assertEquals(1, result.getToReceiveIds().size());
        assertTrue(result.getToReceiveIds().contains("task-1"));
    }

    @Test
    public void plan_staleBaseline_syncedHigherVersionWithDifferentHashConflicts() {
        Map<String, P2pSyncMetaItem> local = new LinkedHashMap<>();
        local.put("plan-1", planItem("plan-1"));
        local.put("loc-1", locationItem("loc-1"));
        local.put("task-1", new P2pSyncMetaItem("task-1", "task", "Unsynced", 3L, "", "Task 1", "No appropriate adult", false, "plan-1", "loc-1", "hash-v3"));

        Map<String, P2pSyncMetaItem> remote = new LinkedHashMap<>();
        remote.put("plan-1", planItem("plan-1"));
        remote.put("loc-1", locationItem("loc-1"));
        remote.put("task-1", new P2pSyncMetaItem("task-1", "task", "Synced", 5L, "", "Task 1", "Sprayed", false, "plan-1", "loc-1", "hash-v5"));

        P2pSyncPlanner.SyncPlan result = P2pSyncPlanner.plan(local, remote);

        assertTrue(result.getToSend().isEmpty());
        assertTrue(result.getToReceiveIds().isEmpty());
        assertEquals(1, result.getConflicts().size());
        assertEquals("task-1", result.getConflicts().get(0).getEntityId());
    }

    @Test
    public void plan_bothUnsynced_createdVsUnsyncedConflictsEvenWithSameHash() {
        Map<String, P2pSyncMetaItem> local = new LinkedHashMap<>();
        local.put("plan-1", planItem("plan-1"));
        local.put("loc-1", locationItem("loc-1"));
        local.put("task-1", new P2pSyncMetaItem("task-1", "task", "Created", 0L, "", "Task 1", "Sprayed", false, "plan-1", "loc-1", "same-hash"));

        Map<String, P2pSyncMetaItem> remote = new LinkedHashMap<>();
        remote.put("plan-1", planItem("plan-1"));
        remote.put("loc-1", locationItem("loc-1"));
        remote.put("task-1", new P2pSyncMetaItem("task-1", "task", "Unsynced", 0L, "", "Task 1", "Sprayed", false, "plan-1", "loc-1", "same-hash"));

        P2pSyncPlanner.SyncPlan result = P2pSyncPlanner.plan(local, remote);

        assertEquals(1, result.getConflicts().size());
    }

    @Test
    public void serializeAndDeserializeManifest_withModeRoundTripsModeAndItems() {
        P2pSyncMetaItem item = new P2pSyncMetaItem(
                "task-1", "task", "Unsynced", 2L, "2026-12-01", "IRS", "Sprayed", false, "plan-1", "loc-1", "h1");

        String json = P2pSyncPlanner.serializeManifest(Arrays.asList(item), "one_way_send");
        assertEquals("one_way_send", P2pSyncPlanner.extractManifestMode(json));

        Map<String, P2pSyncMetaItem> parsed = P2pSyncPlanner.deserializeManifest(json);
        assertEquals(1, parsed.size());
        assertEquals("h1", parsed.get("task-1").getContentHash());
    }

    @Test
    public void applyDirectionFilter_oneWaySendAndReceiveWithConflictChoices() {
        Map<String, P2pSyncMetaItem> local = new LinkedHashMap<>();
        local.put("plan-1", planItem("plan-1"));
        local.put("loc-1", locationItem("loc-1"));
        local.put("t-send", new P2pSyncMetaItem("t-send", "task", "Unsynced", 1L, "", "Send", "Sprayed", false, "plan-1", "loc-1", "h-send"));
        local.put("t-recv", new P2pSyncMetaItem("t-recv", "task", "Synced", 1L, "", "Recv", "Ready", false, "plan-1", "loc-1", "h-old"));
        local.put("t-conf", new P2pSyncMetaItem("t-conf", "task", "Unsynced", 1L, "", "Conf", "Not Sprayed", false, "plan-1", "loc-1", "h-mine"));

        Map<String, P2pSyncMetaItem> remote = new LinkedHashMap<>();
        remote.put("plan-1", planItem("plan-1"));
        remote.put("loc-1", locationItem("loc-1"));
        remote.put("t-send", new P2pSyncMetaItem("t-send", "task", "Synced", 1L, "", "Send", "Ready", false, "plan-1", "loc-1", "h-ready"));
        remote.put("t-recv", new P2pSyncMetaItem("t-recv", "task", "Unsynced", 1L, "", "Recv", "Sprayed", false, "plan-1", "loc-1", "h-new"));
        remote.put("t-conf", new P2pSyncMetaItem("t-conf", "task", "Unsynced", 1L, "", "Conf", "Sprayed", false, "plan-1", "loc-1", "h-theirs"));

        // Receiver side (ONE_WAY_RECEIVE): keeps conflict choice TAKE_THEIRS -> receives, KEEP_MINE -> sends nothing
        P2pSyncPlanner.SyncPlan recvPlan = P2pSyncPlanner.plan(local, remote);
        P2pSyncPlanner.applyDirectionFilter(recvPlan, ConnectionHolder.SyncDirection.ONE_WAY_RECEIVE);
        assertTrue(recvPlan.getToSend().isEmpty());
        assertTrue(recvPlan.getToReceiveIds().contains("t-recv"));
        assertEquals(1, recvPlan.getConflicts().size());

        P2pConflictItem keepMine = recvPlan.getConflicts().get(0);
        keepMine.setChoice(P2pConflictItem.ResolutionChoice.KEEP_MINE);
        P2pSyncPlanner.applyConflictChoices(recvPlan, Collections.singletonList(keepMine), local);
        P2pSyncPlanner.applyDirectionFilter(recvPlan, ConnectionHolder.SyncDirection.ONE_WAY_RECEIVE);
        assertTrue(recvPlan.getToSend().isEmpty());
        assertTrue(!recvPlan.getToReceiveIds().contains("t-conf"));

        // Host side (ONE_WAY_SEND): clears toReceiveIds
        P2pSyncPlanner.SyncPlan sendPlan = P2pSyncPlanner.plan(local, remote);
        P2pSyncPlanner.applyDirectionFilter(sendPlan, ConnectionHolder.SyncDirection.ONE_WAY_SEND);
        assertTrue(sendPlan.getToReceiveIds().isEmpty());
        assertEquals(1, sendPlan.getToSend().size());
        assertEquals("t-send", sendPlan.getToSend().get(0).getEntityId());
    }

    @Test
    public void serializeAndDeserializeManifest_roundTripsContentHash() {
        P2pSyncMetaItem item = new P2pSyncMetaItem(
                "evt-1", "event", "Unsynced", 2L, "2026-11-27", "Spray", "Sprayed", false, "plan-1", "loc-1", "abc123hash");

        String json = P2pSyncPlanner.serializeManifest(Arrays.asList(item));
        Map<String, P2pSyncMetaItem> parsed = P2pSyncPlanner.deserializeManifest(json);

        assertEquals(1, parsed.size());
        assertEquals("abc123hash", parsed.get("evt-1").getContentHash());
        assertEquals("Unsynced", parsed.get("evt-1").getSyncStatus());
    }

    @Test(expected = IllegalArgumentException.class)
    public void deserializeManifest_throwsOnCorruptJson() {
        P2pSyncPlanner.deserializeManifest("{corrupt-json");
    }

    @Test(expected = IllegalArgumentException.class)
    public void deserializeManifest_throwsOnEmptyInput() {
        P2pSyncPlanner.deserializeManifest("   ");
    }
}
