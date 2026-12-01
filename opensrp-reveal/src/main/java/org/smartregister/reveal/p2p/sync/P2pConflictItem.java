package org.smartregister.reveal.p2p.sync;

import org.json.JSONException;
import org.json.JSONObject;
import java.io.Serializable;

public class P2pConflictItem implements Serializable {

    public enum ResolutionChoice {
        KEEP_MINE,
        TAKE_THEIRS,
        PENDING
    }

    private final String entityId;
    private final String entityType;
    private final String title;
    private final String localDetails;
    private final String remoteDetails;
    private final String localTime;
    private final String remoteTime;
    private final long localServerVersion;
    private final long remoteServerVersion;
    private ResolutionChoice choice;

    public P2pConflictItem(String entityId, String entityType, String title,
                           String localDetails, String remoteDetails,
                           String localTime, String remoteTime,
                           long localServerVersion, long remoteServerVersion) {
        this(entityId, entityType, title, localDetails, remoteDetails, localTime, remoteTime,
                localServerVersion, remoteServerVersion, ResolutionChoice.PENDING);
    }

    public P2pConflictItem(String entityId, String entityType, String title,
                           String localDetails, String remoteDetails,
                           String localTime, String remoteTime,
                           long localServerVersion, long remoteServerVersion,
                           ResolutionChoice choice) {
        this.entityId = entityId;
        this.entityType = entityType;
        this.title = title;
        this.localDetails = localDetails;
        this.remoteDetails = remoteDetails;
        this.localTime = localTime;
        this.remoteTime = remoteTime;
        this.localServerVersion = localServerVersion;
        this.remoteServerVersion = remoteServerVersion;
        this.choice = choice != null ? choice : ResolutionChoice.PENDING;
    }

    public String getEntityId() { return entityId; }
    public String getEntityType() { return entityType; }
    public String getTitle() { return title; }
    public String getLocalDetails() { return localDetails; }
    public String getRemoteDetails() { return remoteDetails; }
    public String getLocalTime() { return localTime; }
    public String getRemoteTime() { return remoteTime; }
    public long getLocalServerVersion() { return localServerVersion; }
    public long getRemoteServerVersion() { return remoteServerVersion; }
    public ResolutionChoice getChoice() { return choice; }
    public void setChoice(ResolutionChoice choice) { this.choice = choice; }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("id", entityId);
            obj.put("t", entityType);
            obj.put("title", title);
            obj.put("ld", localDetails);
            obj.put("rd", remoteDetails);
            obj.put("lt", localTime);
            obj.put("rt", remoteTime);
            obj.put("lsv", localServerVersion);
            obj.put("rsv", remoteServerVersion);
            obj.put("choice", choice.name());
        } catch (JSONException ignored) {}
        return obj;
    }

    public static P2pConflictItem fromJson(JSONObject obj) {
        ResolutionChoice parsedChoice;
        try {
            parsedChoice = ResolutionChoice.valueOf(obj.optString("choice", "PENDING"));
        } catch (Exception e) {
            parsedChoice = ResolutionChoice.PENDING;
        }
        return new P2pConflictItem(
                obj.optString("id", ""),
                obj.optString("t", ""),
                obj.optString("title", ""),
                obj.optString("ld", ""),
                obj.optString("rd", ""),
                obj.optString("lt", ""),
                obj.optString("rt", ""),
                obj.optLong("lsv", 0L),
                obj.optLong("rsv", 0L),
                parsedChoice
        );
    }
}
