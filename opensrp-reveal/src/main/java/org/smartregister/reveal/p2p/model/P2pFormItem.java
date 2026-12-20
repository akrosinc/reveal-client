package org.smartregister.reveal.p2p.model;

import java.util.Collections;
import java.util.List;

public class P2pFormItem {
    private final String formSubmissionId;
    private final String eventType;
    private final String eventDate;
    private final String baseEntityId;
    private final String locationId;
    private final String operationalAreaId;
    private final String locationName;
    private final String syncStatus;
    private final String providerId;
    private final List<P2pFormField> fields;
    private final String summaryPreview;
    private final String rawEventJson;
    private boolean isSelected;

    public P2pFormItem(String formSubmissionId, String eventType, String eventDate,
                       String baseEntityId, String locationId, String operationalAreaId,
                       String locationName, String syncStatus, String providerId,
                       List<P2pFormField> fields, String summaryPreview,
                       String rawEventJson, boolean isSelected) {
        this.formSubmissionId = formSubmissionId != null ? formSubmissionId : "";
        this.eventType = eventType != null ? eventType : "";
        this.eventDate = eventDate != null ? eventDate : "";
        this.baseEntityId = baseEntityId != null ? baseEntityId : "";
        this.locationId = locationId != null ? locationId : "";
        this.operationalAreaId = operationalAreaId != null ? operationalAreaId : "";
        this.locationName = locationName != null ? locationName : "";
        this.syncStatus = syncStatus != null ? syncStatus : "Unsynced";
        this.providerId = providerId != null ? providerId : "";
        this.fields = fields != null ? fields : Collections.emptyList();
        this.summaryPreview = summaryPreview != null ? summaryPreview : "";
        this.rawEventJson = rawEventJson != null ? rawEventJson : "";
        this.isSelected = isSelected;
    }

    public String getFormSubmissionId() { return formSubmissionId; }
    public String getEventType() { return eventType; }
    public String getEventDate() { return eventDate; }
    public String getBaseEntityId() { return baseEntityId; }
    public String getLocationId() { return locationId; }
    public String getOperationalAreaId() { return operationalAreaId; }
    public String getLocationName() { return locationName; }
    public String getSyncStatus() { return syncStatus; }
    public String getProviderId() { return providerId; }
    public List<P2pFormField> getFields() { return fields; }
    public String getSummaryPreview() { return summaryPreview; }
    public String getRawEventJson() { return rawEventJson; }
    public boolean isSelected() { return isSelected; }
    public void setSelected(boolean selected) { isSelected = selected; }
}
