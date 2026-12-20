package org.smartregister.reveal.p2p.sync;

import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class P2pSyncPlanner {

    public static class SyncPlan {
        private final List<P2pSyncMetaItem> toSend;
        private final Set<String> toReceiveIds;
        private final List<P2pConflictItem> conflicts;
        private final int identicalCount;

        public SyncPlan(List<P2pSyncMetaItem> toSend, Set<String> toReceiveIds,
                        List<P2pConflictItem> conflicts, int identicalCount) {
            this.toSend = toSend;
            this.toReceiveIds = toReceiveIds;
            this.conflicts = conflicts;
            this.identicalCount = identicalCount;
        }

        public List<P2pSyncMetaItem> getToSend() { return toSend; }
        public Set<String> getToReceiveIds() { return toReceiveIds; }
        public List<P2pConflictItem> getConflicts() { return conflicts; }
        public int getIdenticalCount() { return identicalCount; }
    }

    private P2pSyncPlanner() {}

    public static SyncPlan plan(
            Map<String, P2pSyncMetaItem> localManifest,
            Map<String, P2pSyncMetaItem> remoteManifest) {
        List<P2pSyncMetaItem> toSend = new ArrayList<>();
        Set<String> toReceiveIds = new HashSet<>();
        List<P2pConflictItem> conflicts = new ArrayList<>();
        int identical = 0;

        Set<String> localPlans = new HashSet<>();
        Set<String> localLocs = new HashSet<>();
        for (P2pSyncMetaItem m : localManifest.values()) {
            if ("plan".equals(m.getEntityType())) localPlans.add(m.getEntityId());
            if ("location".equals(m.getEntityType())) localLocs.add(m.getEntityId());
        }

        Set<String> remotePlans = new HashSet<>();
        Set<String> remoteLocs = new HashSet<>();
        for (P2pSyncMetaItem m : remoteManifest.values()) {
            if ("plan".equals(m.getEntityType())) remotePlans.add(m.getEntityId());
            if ("location".equals(m.getEntityType())) remoteLocs.add(m.getEntityId());
        }

        Set<String> commonPlanIds = new HashSet<>(localPlans);
        commonPlanIds.retainAll(remotePlans);

        Set<String> commonLocationIds = new HashSet<>(localLocs);
        commonLocationIds.retainAll(remoteLocs);

        // 1. Check all local entities against remote (scoped to common plans & locations)
        for (Map.Entry<String, P2pSyncMetaItem> entry : localManifest.entrySet()) {
            String id = entry.getKey();
            P2pSyncMetaItem local = entry.getValue();
            if (!isInCommonScope(local, commonPlanIds, commonLocationIds)) {
                continue;
            }
            P2pSyncMetaItem remote = remoteManifest.get(id);
            if (remote == null) {
                if (!local.isDeleted()) {
                    toSend.add(local);
                }
            } else {
                boolean localUnsynced = local.isUnsyncedLocalEdit();
                boolean remoteUnsynced = remote.isUnsyncedLocalEdit();

                if (localUnsynced && !remoteUnsynced) {
                    if (remote.getServerVersion() > local.getServerVersion()) {
                        if (hasMatchingContent(local, remote)) {
                            toReceiveIds.add(id);
                        } else {
                            conflicts.add(buildConflict(id, local, remote));
                        }
                    } else {
                        toSend.add(local);
                    }
                } else if (!localUnsynced && remoteUnsynced) {
                    if (local.getServerVersion() > remote.getServerVersion()) {
                        if (hasMatchingContent(local, remote)) {
                            toSend.add(local);
                        } else {
                            conflicts.add(buildConflict(id, local, remote));
                        }
                    } else {
                        toReceiveIds.add(id);
                    }
                } else if (!localUnsynced && !remoteUnsynced) {
                    if (local.getServerVersion() > remote.getServerVersion()) {
                        toSend.add(local);
                    } else if (remote.getServerVersion() > local.getServerVersion()) {
                        toReceiveIds.add(id);
                    } else {
                        identical++;
                    }
                } else {
                    boolean createdMismatch = "Created".equalsIgnoreCase(local.getSyncStatus())
                            != "Created".equalsIgnoreCase(remote.getSyncStatus());
                    if (!createdMismatch && hasMatchingContent(local, remote)) {
                        identical++;
                    } else {
                        conflicts.add(buildConflict(id, local, remote));
                    }
                }
            }
        }

        // 2. Check remote entities missing locally (scoped to common plans & locations)
        for (Map.Entry<String, P2pSyncMetaItem> entry : remoteManifest.entrySet()) {
            String id = entry.getKey();
            P2pSyncMetaItem remote = entry.getValue();
            if (!localManifest.containsKey(id)) {
                if (!remote.isDeleted() && isInCommonScope(remote, commonPlanIds, commonLocationIds)) {
                    toReceiveIds.add(id);
                }
            }
        }

        return new SyncPlan(toSend, toReceiveIds, conflicts, identical);
    }

    private static boolean hasMatchingContent(P2pSyncMetaItem local, P2pSyncMetaItem remote) {
        if (!local.getContentHash().isEmpty() && !remote.getContentHash().isEmpty()) {
            return local.getContentHash().equals(remote.getContentHash());
        }
        return !local.getSummaryDetails().trim().isEmpty()
                && local.getSummaryDetails().equals(remote.getSummaryDetails());
    }

    private static P2pConflictItem buildConflict(String id, P2pSyncMetaItem local, P2pSyncMetaItem remote) {
        String title = !local.getNameOrTitle().trim().isEmpty() ? local.getNameOrTitle()
                : (!remote.getNameOrTitle().trim().isEmpty() ? remote.getNameOrTitle()
                : (id.length() > 8 ? id.substring(0, 8) : id));
        String ld = !local.getSummaryDetails().trim().isEmpty()
                ? local.getSummaryDetails() : "Local edit (" + local.getSyncStatus() + ")";
        String rd = !remote.getSummaryDetails().trim().isEmpty()
                ? remote.getSummaryDetails() : "Peer edit (" + remote.getSyncStatus() + ")";
        return new P2pConflictItem(
                id,
                local.getEntityType(),
                title,
                ld,
                rd,
                local.getLastModified(),
                remote.getLastModified(),
                local.getServerVersion(),
                remote.getServerVersion()
        );
    }

    private static boolean isInCommonScope(
            P2pSyncMetaItem item,
            Set<String> commonPlanIds,
            Set<String> commonLocationIds) {
        String type = item.getEntityType();
        if ("plan".equals(type)) {
            return commonPlanIds.contains(item.getEntityId());
        } else if ("location".equals(type)) {
            return commonLocationIds.contains(item.getEntityId());
        } else if ("task".equals(type) || "event".equals(type)) {
            // Data that has not reached the server yet must be able to travel to any peer, so a
            // colleague heading for a stable network can upload it, even when the peer does not
            // hold the same plan or location.
            if (item.isUnsyncedLocalEdit()) {
                return true;
            }
            boolean planOk = commonPlanIds.isEmpty()
                    || item.getPlanId().trim().isEmpty()
                    || commonPlanIds.contains(item.getPlanId());
            boolean locOk = commonLocationIds.isEmpty()
                    || item.getJurisdictionId().trim().isEmpty()
                    || commonLocationIds.contains(item.getJurisdictionId());
            return planOk && locOk;
        }
        return true;
    }

    public static void applyConflictChoices(
            SyncPlan plan,
            List<P2pConflictItem> resolvedConflicts,
            Map<String, P2pSyncMetaItem> localManifest) {
        for (P2pConflictItem item : resolvedConflicts) {
            if (item.getChoice() == P2pConflictItem.ResolutionChoice.TAKE_THEIRS) {
                plan.getToReceiveIds().add(item.getEntityId());
            } else {
                P2pSyncMetaItem local = localManifest.get(item.getEntityId());
                if (local != null) {
                    plan.getToSend().add(local);
                }
            }
        }
    }

    public static void applyDirectionFilter(SyncPlan plan, ConnectionHolder.SyncDirection direction) {
        if (plan == null || direction == null) return;
        if (direction == ConnectionHolder.SyncDirection.ONE_WAY_SEND) {
            plan.getToReceiveIds().clear();
        } else if (direction == ConnectionHolder.SyncDirection.ONE_WAY_RECEIVE) {
            plan.getToSend().clear();
        }
    }

    public static String serializeManifest(Collection<P2pSyncMetaItem> items) {
        JSONArray arr = new JSONArray();
        for (P2pSyncMetaItem item : items) {
            arr.put(item.toJson());
        }
        return arr.toString();
    }

    public static String serializeManifest(Collection<P2pSyncMetaItem> items, String mode) {
        if (mode == null || mode.trim().isEmpty()) {
            return serializeManifest(items);
        }
        JSONObject root = new JSONObject();
        try {
            root.put("mode", mode);
            JSONArray arr = new JSONArray();
            for (P2pSyncMetaItem item : items) {
                arr.put(item.toJson());
            }
            root.put("items", arr);
        } catch (Exception ignored) {
        }
        return root.toString();
    }

    public static String extractManifestMode(String jsonStr) {
        if (jsonStr == null) return "two_way";
        String trimmed = jsonStr.trim();
        if (!trimmed.startsWith("{")) return "two_way";
        try {
            JSONObject obj = new JSONObject(trimmed);
            return obj.optString("mode", "two_way");
        } catch (Exception ignored) {
            return "two_way";
        }
    }

    public static Map<String, P2pSyncMetaItem> deserializeManifest(String jsonStr) {
        if (jsonStr == null || jsonStr.trim().isEmpty()) {
            throw new IllegalArgumentException("Received empty manifest from peer.");
        }
        Map<String, P2pSyncMetaItem> map = new HashMap<>();
        try {
            String trimmed = jsonStr.trim();
            JSONArray arr;
            if (trimmed.startsWith("{")) {
                JSONObject root = new JSONObject(trimmed);
                arr = root.optJSONArray("items");
                if (arr == null) {
                    throw new IllegalArgumentException("Peer manifest is missing items array.");
                }
            } else {
                arr = new JSONArray(trimmed);
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                P2pSyncMetaItem item = P2pSyncMetaItem.fromJson(obj);
                if (!item.getEntityId().trim().isEmpty()) {
                    map.put(item.getEntityId(), item);
                }
            }
        } catch (IllegalArgumentException iae) {
            throw iae;
        } catch (Exception e) {
            throw new IllegalArgumentException("Corrupt or invalid peer manifest: " + e.getMessage(), e);
        }
        return map;
    }
}
