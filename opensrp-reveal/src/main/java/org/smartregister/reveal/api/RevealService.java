package org.smartregister.reveal.api;




public interface RevealService {
    //maybe call this class service constants
    String SYNC_PLANS_URL = "/rest/plans/sync";

    String DB_PULL_URL = "/rest/dbpull/sync";
    String DB_PULL_UPDATE_URL = "/rest/dbpull/update";

    String SYNC_TASK_URL = "/rest/v2/task/sync";

    // Server resolves scope from the user's organization plan assignments (no group needed)
    String SYNC_ASSIGNED_TASK_URL = "/rest/v2/task/sync/assigned";
    String ADD_TASK_URL = "/rest/v2/task/add";
    /** Updates existing tasks: status, business status and details (limitCounter, pass). */
    String UPDATE_TASK_URL = "/rest/v2/task/update";

    /** Pushes ActivityProgress rows (upsert by plan and location); returns accepted rows. */
    String ADD_ACTIVITY_PROGRESS_URL = "/rest/v2/activity-progress/add";
    /** Pulls ActivityProgress rows scoped by the user's plan assignments. */
    String SYNC_ACTIVITY_PROGRESS_URL = "/rest/v2/activity-progress/sync";

    String MANIFEST_SYNC_URL = "/rest/manifest/";
    String MANIFEST_SEARCH_URL = "/rest/manifest/search";
    String CLIENT_FORM_SYNC_URL = "/rest/clientForm";
    String FORM_DOWNLOAD_URL = "/form/form-files?formDirName=";
    String ALL_FORM_VERSION_URL = "/form/latest-form-versions";
    String FORM_SUBMISSIONS_PATH = "form-submissions";

    String LOCATION_STRUCTURE_URL = "/rest/location/sync";

    // Every level the user's teams are assigned to (selected, descendants, ancestors); scope is
    // resolved server side from the user's plan assignments. Replaces jurisdiction/structure pulls.
    String LOCATION_ASSIGNED_SYNC_URL = "/rest/location/sync/assigned";

    String HDSS_SEARCH_URL = "/rest/hdss/search";
    String HDSS_SYNC_URL = "/rest/hdss/sync";
    String HDSS_FILE_URL = "/rest/hdss/file";
    String HDSS_PUSH_URL = "/rest/hdss/addOrUpdate";
    String CREATE_STRUCTURE_URL = "/rest/location/add";

   String ACCOUNT_CONFIGURATION_ENDPOINT = "/rest/config/keycloak";
   String TOKEN_ENDPOINT = "/auth/realms/reveal/protocol/openid-connect/token";
    String USER_ASSIGNMENT_URL = "/rest/organization/user-assignment";
    String REVEAL_AUTH_USER_URL_PATH = "/security/authenticate";

    String SETTINGS_URL = "/api/v1/settings/sync";

   String VALIDATE_SYNC_PATH = "rest/validate/sync";

    String EVENT_SYNC_URL = "/rest/event/sync";
    String EVENT_ADD_URL = "rest/event/add";


   String ID_URL = "/uniqueids/get";
}
