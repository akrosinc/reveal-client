package org.smartregister.reveal.template;

import static org.smartregister.reveal.util.Constants.DETAILS;
import static org.smartregister.reveal.util.Constants.DatabaseKeys.FORM_SUBMISSION_ID;
import static org.smartregister.reveal.util.Constants.JsonForm.ENCOUNTER_TYPE;
import static org.smartregister.reveal.util.Constants.JsonForm.EVENT_POSITION;
import static org.smartregister.reveal.util.Constants.METADATA;
import static org.smartregister.reveal.util.Constants.Preferences.ADMIN_PASSWORD_ENTERED;
import static org.smartregister.reveal.util.Constants.Preferences.EVENT_LATITUDE;
import static org.smartregister.reveal.util.Constants.Preferences.EVENT_LONGITUDE;
import static org.smartregister.reveal.util.Constants.Preferences.GPS_ACCURACY;
import static org.smartregister.reveal.util.Constants.STRUCTURE;
import static org.smartregister.util.JsonFormUtils.ENTITY_ID;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.BaseRepository;
import org.smartregister.repository.EventClientRepository;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.interactor.BaseInteractor;
import org.smartregister.reveal.util.Constants;
import org.smartregister.reveal.util.Utils;
import org.smartregister.util.JsonFormUtils;

import java.util.Date;

import timber.log.Timber;

/**
 * Saves the event for a form completed in {@link FormRecyclerFormActivity}.
 *
 * <p>This replaces the {@code BaseInteractor.saveJsonForm → processClient} chain for template
 * forms. It only stores the event; it never touches tasks. Task rules live in
 * {@link TemplateTaskUpdater}.</p>
 *
 * <p>Must be called on a background thread.</p>
 */
public class TemplateEventSaver {

    /** Event JSON keys copied from the original event when editing, so the same event is updated. */
    private static final String[] EDIT_PRESERVED_KEYS = {"_id", "eventId", "eventDate", "dateCreated"};

    private final EventClientRepository eventClientRepository;
    private final AllSharedPreferences sharedPreferences;

    public TemplateEventSaver() {
        RevealApplication app = RevealApplication.getInstance();
        this.eventClientRepository = app.getContext().getEventClientRepository();
        this.sharedPreferences = app.getContext().allSharedPreferences();
    }

    /**
     * Builds and stores the event for {@code form}.
     *
     * @param form          the completed form JSON
     * @param originalEvent when editing, the JSON of the event being corrected; {@code null} for a
     *                      new capture. Its form submission id, event id and dates are reused so
     *                      the existing event row is updated instead of a new one being added.
     * @return the saved event, or {@code null} if saving failed
     */
    @Nullable
    public org.smartregister.domain.Event save(JSONObject form, @Nullable JSONObject originalEvent) {
        try {
            String encounterType = form.optString(ENCOUNTER_TYPE);
            String entityId = JsonFormUtils.getString(form, ENTITY_ID);
            String formSubmissionId = originalEvent != null
                    ? originalEvent.optString("formSubmissionId", null)
                    : JsonFormUtils.getString(form, FORM_SUBMISSION_ID);

            JSONArray fields = JsonFormUtils.fields(form);
            JSONObject metadata = JsonFormUtils.getJSONObject(form, METADATA);

            Event event = JsonFormUtils.createEvent(fields, metadata, Utils.getFormTag(),
                    entityId, encounterType, STRUCTURE, formSubmissionId);
            event.setEventDate(new Date());

            JSONObject eventJson = new JSONObject(BaseInteractor.gson.toJson(event));
            if (originalEvent != null) {
                for (String key : EDIT_PRESERVED_KEYS) {
                    if (originalEvent.has(key)) {
                        eventJson.put(key, originalEvent.get(key));
                    }
                }
            }
            eventJson.put(DETAILS, buildDetails(form));

            eventClientRepository.addEvent(entityId, eventJson, BaseRepository.TYPE_Unsynced);
            addInterventionAdditionalDetails(eventJson);

            RevealApplication.getInstance().setRefreshMapOnEventSaved(true);
            RevealApplication.getInstance().setSynced(false);

            Timber.tag("TemplateEventSaver").i("saved %s event %s (edit=%b) for entity %s",
                    encounterType, formSubmissionId, originalEvent != null, entityId);
            return BaseInteractor.gson.fromJson(eventJson.toString(),
                    org.smartregister.domain.Event.class);
        } catch (Exception e) {
            Timber.tag("TemplateEventSaver").e(e, "Failed to save template event");
            return null;
        }
    }

    private JSONObject buildDetails(JSONObject form) throws JSONException {
        JSONObject details = form.optJSONObject(DETAILS);
        if (details == null) {
            details = new JSONObject();
        }
        details.put(EVENT_POSITION, String.format("%s,%s",
                sharedPreferences.getPreference(EVENT_LATITUDE),
                sharedPreferences.getPreference(EVENT_LONGITUDE)));
        details.put(Constants.ADMIN_PASSWORD_ENTERED,
                sharedPreferences.getPreference(ADMIN_PASSWORD_ENTERED));
        details.put(Constants.GPS_ACCURACY, sharedPreferences.getPreference(GPS_ACCURACY));
        // FormRecyclerFormActivity owns the task; RevealClientProcessor must leave it alone
        // when this event comes back through sync.
        details.put(Constants.Properties.TASK_MANAGED_BY,
                Constants.Properties.TASK_MANAGED_BY_TEMPLATE);
        return details;
    }

    private void addInterventionAdditionalDetails(JSONObject eventJson) {
        try {
            RevealApplication.getInstance().getContext()
                    .getInterventionAdditionalDetailsRepository()
                    .addDetailsToTable(JsonFormUtils.getInterventionAdditionalDetails(eventJson));
        } catch (Exception e) {
            Timber.tag("TemplateEventSaver").w(e, "Failed to store intervention additional details");
        }
    }
}
