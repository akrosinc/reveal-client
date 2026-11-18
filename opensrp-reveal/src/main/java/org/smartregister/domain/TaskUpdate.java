package org.smartregister.domain;


import com.google.gson.annotations.SerializedName;

public class TaskUpdate {


    @SerializedName("identifier")
    private String identifier;

    @SerializedName("status")
    private String status;

    @SerializedName("businessStatus")
    private String businessStatus;

    @SerializedName("serverVersion")
    private String serverVersion;

    /**
     * Task details (limitCounter, pass). Sent so the server receives counter decrements and child
     * pass stamps on tasks that already exist there; without it only status reaches the server.
     */
    @SerializedName("details")
    private Task.Details details;

    public Task.Details getDetails() {
        return details;
    }

    public void setDetails(Task.Details details) {
        this.details = details;
    }

    public String getIdentifier() {
        return identifier;
    }

    public void setIdentifier(String identifier) {
        this.identifier = identifier;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getBusinessStatus() {
        return businessStatus;
    }

    public void setBusinessStatus(String businessStatus) {
        this.businessStatus = businessStatus;
    }

    public String getServerVersion() {
        return serverVersion;
    }

    public void setServerVersion(String serverVersion) {
        this.serverVersion = serverVersion;
    }


}
