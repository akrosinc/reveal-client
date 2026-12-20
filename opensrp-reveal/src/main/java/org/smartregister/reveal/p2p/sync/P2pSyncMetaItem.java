package org.smartregister.reveal.p2p.sync;

import org.json.JSONException;
import org.json.JSONObject;

public class P2pSyncMetaItem {
    private final String entityId;
    private final String entityType;
    private final String syncStatus;
    private final long serverVersion;
    private final String lastModified;
    private final String nameOrTitle;
    private final String summaryDetails;
    private final boolean isDeleted;
    private final String planId;
    private final String jurisdictionId;
    private String contentHash;

    public P2pSyncMetaItem(String entityId, String entityType, String syncStatus, long serverVersion,
                           String lastModified, String nameOrTitle, String summaryDetails,
                           boolean isDeleted, String planId, String jurisdictionId) {
        this(entityId, entityType, syncStatus, serverVersion, lastModified, nameOrTitle,
                summaryDetails, isDeleted, planId, jurisdictionId, "");
    }

    public P2pSyncMetaItem(String entityId, String entityType, String syncStatus, long serverVersion,
                           String lastModified, String nameOrTitle, String summaryDetails,
                           boolean isDeleted, String planId, String jurisdictionId, String contentHash) {
        this.entityId = entityId != null ? entityId : "";
        this.entityType = entityType != null ? entityType : "";
        this.syncStatus = syncStatus != null ? syncStatus : "Synced";
        this.serverVersion = serverVersion;
        this.lastModified = lastModified != null ? lastModified : "";
        this.nameOrTitle = nameOrTitle != null ? nameOrTitle : "";
        this.summaryDetails = summaryDetails != null ? summaryDetails : "";
        this.isDeleted = isDeleted;
        this.planId = planId != null ? planId : "";
        this.jurisdictionId = jurisdictionId != null ? jurisdictionId : "";
        this.contentHash = contentHash != null ? contentHash : "";
    }

    public String getEntityId() { return entityId; }
    public String getEntityType() { return entityType; }
    public String getSyncStatus() { return syncStatus; }
    public long getServerVersion() { return serverVersion; }
    public String getLastModified() { return lastModified; }
    public String getNameOrTitle() { return nameOrTitle; }
    public String getSummaryDetails() { return summaryDetails; }
    public boolean isDeleted() { return isDeleted; }
    public String getPlanId() { return planId; }
    public String getJurisdictionId() { return jurisdictionId; }
    public String getContentHash() { return contentHash; }
    public void setContentHash(String contentHash) { this.contentHash = contentHash != null ? contentHash : ""; }

    public boolean isUnsyncedLocalEdit() {
        return !"Synced".equalsIgnoreCase(syncStatus);
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("id", entityId);
            obj.put("t", entityType);
            obj.put("s", syncStatus);
            obj.put("sv", serverVersion);
            obj.put("lm", lastModified);
            if (!nameOrTitle.trim().isEmpty()) obj.put("n", nameOrTitle);
            if (!summaryDetails.trim().isEmpty()) obj.put("sd", summaryDetails);
            if (!planId.trim().isEmpty()) obj.put("pid", planId);
            if (!jurisdictionId.trim().isEmpty()) obj.put("jid", jurisdictionId);
            if (!contentHash.isEmpty()) obj.put("h", contentHash);
            obj.put("del", isDeleted ? 1 : 0);
        } catch (JSONException ignored) {}
        return obj;
    }

    public static P2pSyncMetaItem fromJson(JSONObject obj) {
        return new P2pSyncMetaItem(
                obj.optString("id", ""),
                obj.optString("t", ""),
                obj.optString("s", "Synced"),
                obj.optLong("sv", 0L),
                obj.optString("lm", ""),
                obj.optString("n", ""),
                obj.optString("sd", ""),
                obj.optInt("del", 0) == 1,
                obj.optString("pid", ""),
                obj.optString("jid", ""),
                obj.optString("h", "")
        );
    }
}
