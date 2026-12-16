package org.smartregister.reveal.util;

import static org.smartregister.reveal.util.Constants.BUILD_COUNTRY;
import static org.smartregister.reveal.util.Constants.CONFIGURATION.KILOMETERS_PER_DEGREE_OF_LATITUDE_AT_EQUITOR;
import static org.smartregister.reveal.util.Constants.CONFIGURATION.KILOMETERS_PER_DEGREE_OF_LONGITUDE_AT_EQUITOR;
import static org.smartregister.reveal.util.Constants.CONFIGURATION.METERS_PER_KILOMETER;
import static org.smartregister.reveal.util.Constants.DateFormat.CARD_VIEW_DATE_FORMAT;
import static org.smartregister.reveal.util.Constants.Intervention.DYNAMIC_FI;
import static org.smartregister.reveal.util.Constants.Intervention.DYNAMIC_IRS;
import static org.smartregister.reveal.util.Constants.Intervention.DYNAMIC_MDA;
import static org.smartregister.reveal.util.Constants.Intervention.FI;
import static org.smartregister.reveal.util.Constants.Intervention.IRS;
import static org.smartregister.reveal.util.Constants.Intervention.LARVAL_DIPPING;
import static org.smartregister.reveal.util.Constants.Intervention.MDA;
import static org.smartregister.reveal.util.Constants.Intervention.MDA_LITE;
import static org.smartregister.reveal.util.Constants.Intervention.MOSQUITO_COLLECTION;
import static org.smartregister.reveal.util.Constants.Intervention.PAOT;
import static org.smartregister.reveal.util.Constants.Intervention.SURVEY;
import static org.smartregister.reveal.util.Constants.Map.MAX_SELECT_ZOOM_LEVEL;
import static org.smartregister.reveal.util.Constants.Map.SELECT_JURISDICTION_MAX_SELECT_ZOOM_LEVEL;
import static org.smartregister.reveal.util.Constants.Preferences.ADMIN_PASSWORD_ENTERED;
import static org.smartregister.reveal.util.Constants.Preferences.EVENT_LATITUDE;
import static org.smartregister.reveal.util.Constants.Preferences.EVENT_LONGITUDE;
import static org.smartregister.reveal.util.Constants.Preferences.GPS_ACCURACY;
import static org.smartregister.reveal.util.Constants.Tags.LGA;
import static org.smartregister.reveal.util.Constants.USER_NAME;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.util.Pair;
import com.google.gson.JsonElement;
import com.mapbox.geojson.Feature;
import com.mapbox.geojson.Geometry;
import com.mapbox.geojson.MultiPolygon;
import com.mapbox.geojson.Polygon;
import com.mapbox.mapboxsdk.geometry.LatLng;
import com.vijay.jsonwizard.constants.JsonFormConstants;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.sqlcipher.database.SQLiteDatabase;
import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.CoreLibrary;
import org.smartregister.clientandeventmodel.Client;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.domain.Location;
import org.smartregister.domain.Obs;
import org.smartregister.domain.SyncEntity;
import org.smartregister.domain.tag.FormTag;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.reveal.BuildConfig;
import org.smartregister.reveal.R;
import org.smartregister.reveal.job.RevealWorkScheduler;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.job.LocationTaskWorker;
import org.smartregister.reveal.util.Constants.CONFIGURATION;
import org.smartregister.reveal.util.Constants.Properties;
import org.smartregister.reveal.util.Constants.Tags;
import org.smartregister.util.Cache;
import org.smartregister.util.CacheableData;
import org.smartregister.util.DatabaseMigrationUtils;
import org.smartregister.util.RecreateECUtil;
import timber.log.Timber;

public class Utils {

  public static final ArrayList<String> ALLOWED_LEVELS;
  public static final String DEFAULT_LOCATION_LEVEL = Tags.HEALTH_CENTER;
  public static final String REVEAL_PROJECT = "reveal";

  private static Cache<Location> cache = new Cache<>();

  public static final String STRUCTURE = "structure";

  /** Geographic level of an instance site (drawn as a polygon, holds the site's tasks). */
  public static final String SITE = "site";

  /** Geographic level of a site point (child of a site; drawn as a symbol by its site type, no tasks). */
  public static final String SITE_POINT = "sitepoint";

  static {
    ALLOWED_LEVELS = new ArrayList<>();
    ALLOWED_LEVELS.add(DEFAULT_LOCATION_LEVEL);
    ALLOWED_LEVELS.add(Tags.OPERATIONAL_AREA);
    ALLOWED_LEVELS.add(Tags.CANTON);
    ALLOWED_LEVELS.add(Tags.VILLAGE);
    ALLOWED_LEVELS.add(REVEAL_PROJECT);
    ALLOWED_LEVELS.add(LGA);
  }

  public static void saveLanguage(String language) {
    AllSharedPreferences allSharedPreferences =
        new AllSharedPreferences(
            PreferenceManager.getDefaultSharedPreferences(
                RevealApplication.getInstance().getApplicationContext()));
    allSharedPreferences.saveLanguagePreference(language);
    setLocale(new Locale(language));
  }

  public static void setLocale(Locale locale) {
    Resources resources = RevealApplication.getInstance().getApplicationContext().getResources();
    Configuration configuration = resources.getConfiguration();
    DisplayMetrics displayMetrics = resources.getDisplayMetrics();
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
      configuration.setLocale(locale);
      RevealApplication.getInstance()
          .getApplicationContext()
          .createConfigurationContext(configuration);
    } else {
      configuration.locale = locale;
      resources.updateConfiguration(configuration, displayMetrics);
    }
  }

  public static void setTextViewText(
      @NonNull TextView textView, @NonNull @StringRes Integer labelResource, String value) {
    SpannableStringBuilder builder = new SpannableStringBuilder();
    ForegroundColorSpan blackSpan =
        new ForegroundColorSpan(textView.getResources().getColor(R.color.text_black));
    builder.append(textView.getResources().getString(labelResource)).append(" ");
    int start = builder.length();
    builder
        .append(value)
        .setSpan(blackSpan, start, builder.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    textView.setText(builder);
  }

  public static String getPropertyValue(Feature feature, String propertyKey) {
    JsonElement featureProperty = feature.getProperty(propertyKey);
    return featureProperty == null ? null : featureProperty.getAsString();
  }

//  public static void startImmediateSync() {
//    LocationTaskServiceJob.scheduleJobImmediately(LocationTaskServiceJob.TAG);
//  }
public static boolean startImmediateSync() {
  Context context = CoreLibrary.getInstance().context().applicationContext();
  // Ask WorkManager whether the sync work is genuinely running/enqueued instead of trusting a
  // manually-maintained boolean flag. The old flag could get stranded true and then block every
  // subsequent sync for the whole process lifetime, which is exactly why sync "never ran".
  if (RevealWorkScheduler.isWorkActive(context, LocationTaskWorker.TAG)) {
    Timber.tag("SYNC_TRACE_RVL").w("startImmediateSync() skipped — sync work already running/enqueued");
    showSyncInProgressMessage(context);
    return false;
  }
  Timber.tag("SYNC_TRACE_RVL").d("startImmediateSync() proceeding — enqueuing sync work");
  RevealWorkScheduler.scheduleJobImmediately(LocationTaskWorker.TAG);
  return true;
}

private static void showSyncInProgressMessage(Context context) {
  new Handler(Looper.getMainLooper()).post(() ->
      Toast.makeText(context, R.string.sync_already_in_progress, Toast.LENGTH_SHORT).show());
}

/**
 * Forces a fresh sync run, cancelling any in-flight/stuck sync work first and bypassing the
 * "already in progress" guard used by {@link #startImmediateSync()}. Intended for an explicit,
 * user-confirmed "restart sync" action (e.g. long-press on the Sync button). Because
 * {@code enqueueImmediate} uses {@link androidx.work.ExistingWorkPolicy#REPLACE}, cancelling
 * first guarantees the prior request is torn down before the new one is scheduled.
 */
public static void forceRestartSync() {
  Context context = CoreLibrary.getInstance().context().applicationContext();
  Timber.tag("SYNC_TRACE_RVL").d("forceRestartSync() — cancelling existing work and restarting");
  RevealWorkScheduler.cancelByName(context, LocationTaskWorker.TAG);
  RevealWorkScheduler.scheduleJobImmediately(LocationTaskWorker.TAG);
}

  public static Location getOperationalAreaLocation(String operationalArea) {
    return cache.get(
        operationalArea,
        new CacheableData<Location>() {
          @Override
          public Location fetch() {
            return RevealApplication.getInstance()
                .getLocationRepository()
                .getLocationByName(operationalArea);
          }
        });
  }

  public static Location getLocationById(String locationId) {
    return cache.get(
        locationId,
        new CacheableData<Location>() {
          @Override
          public Location fetch() {
            return RevealApplication.getInstance()
                .getLocationRepository()
                .getLocationById(locationId);
          }
        });
  }

  public static void evictCache(String key) {
    cache.evict(key);
  }

  public static String formatDate(String date, String dateFormat) throws Exception {
    DateFormat sdf = new SimpleDateFormat(dateFormat, Locale.getDefault());
    Date originalDate = sdf.parse(date);

    sdf = new SimpleDateFormat(CARD_VIEW_DATE_FORMAT, Locale.getDefault());

    return sdf.format(originalDate);
  }

  public static String formatDate(Date originalDate) {
    if (originalDate == null) {
      return null;
    }
    DateFormat sdf = new SimpleDateFormat(CARD_VIEW_DATE_FORMAT, Locale.getDefault());
    return sdf.format(originalDate);
  }

  public static String getGlobalConfig(String key, String defaultValue) {
    Map<String, Object> globalConfigs = RevealApplication.getInstance().getServerConfigs();
    Object val = globalConfigs != null ? globalConfigs.get(key) : null;
    return val == null ? defaultValue : val.toString();
  }

  /** Location buffer radius: the Lite radius for Lite plans, the normal radius otherwise. */
  public static Float getLocationBuffer() {
    return !isLitePlan()
        ? Float.valueOf(
            getGlobalConfig(
                CONFIGURATION.LOCATION_BUFFER_RADIUS_IN_METRES,
                BuildConfig.MY_LOCATION_BUFFER + ""))
        : Float.valueOf(
            getGlobalConfig(
                CONFIGURATION.LOCATION_BUFFER_RADIUS_IN_METRES_FOR_LITE,
                BuildConfig.MY_LOCATION_BUFFER + ""));
  }

  public static long getSyncInterval() {
    return Long.parseLong(
        getGlobalConfig(CONFIGURATION.SYNC_INTERVAL_IN_MINUTES, getDefaultSyncInterval()));
  }

  private static String getDefaultSyncInterval() {
    return BuildConfig.SYNC_INTERVAL_IN_MINUTES + "";
  }

  public static Float getPixelsPerDPI(Resources resources) {
    return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1, resources.getDisplayMetrics());
  }

  public static int getInterventionLabel() {
    String planId = PreferencesUtil.getInstance().getCurrentPlanId();
    String interventionType = PreferencesUtil.getInstance().getInterventionTypeForPlan(planId);
    if (interventionType.equals(FI) || interventionType.equals(DYNAMIC_FI))
      return R.string.focus_investigation;
    else if (interventionType.equals(IRS) || interventionType.equals(DYNAMIC_IRS))
      return R.string.irs;
    else if (interventionType.equals(MDA) || interventionType.equals(DYNAMIC_MDA))
      return R.string.mda;
    else if (interventionType.equals(MDA) || interventionType.equals(MDA)) return R.string.mda;
    else if (interventionType.equals(MDA_LITE)) return R.string.mda_lite;
    else if (SURVEY.equals(interventionType)) {
      return R.string.survey_coverage;
    } else return R.string.irs;
  }

  public static String getAge(String dob) {
    String dobString = org.smartregister.family.util.Utils.getDuration(dob);
    return dobString.contains("y") ? dobString.substring(0, dobString.indexOf("y")) : dobString;
  }

  /**
   * Uses the server setting "draw_operational_area_boundary_and_label" to determine whether to draw
   * the operational area boundary If this variable is not available on the server the
   * DEFAULT_DRAW_OPERATIONAL_AREA_BOUNDARY_AND_LABEL value from the constants file is used
   *
   * @return drawOperationalAreaBoundaryAndLabel
   */
  public static Boolean getDrawOperationalAreaBoundaryAndLabel() {
    return Boolean.valueOf(
        getGlobalConfig(
            CONFIGURATION.DRAW_OPERATIONAL_AREA_BOUNDARY_AND_LABEL,
            CONFIGURATION.DEFAULT_DRAW_OPERATIONAL_AREA_BOUNDARY_AND_LABEL.toString()));
  }

  /**
   * Uses the server setting "validate_far_structures" to determine whether to Validate Far
   * Structures If this variable is not available on the server the value is retrieved from
   * BuildConfig.VALIDATE_FAR_STRUCTURES
   *
   * @return validateFarStructures
   */
  public static Boolean validateFarStructures() {
    return Boolean.valueOf(
        getGlobalConfig(
            CONFIGURATION.VALIDATE_FAR_STRUCTURES, BuildConfig.VALIDATE_FAR_STRUCTURES + ""));
  }

  /**
   * Uses the server setting "resolve_location_timeout_in_seconds" to determine the Resolve Location
   * Timeout In Seconds value If this variable is not available on the server the value is retrieved
   * from BuildConfig.RESOLVE_LOCATION_TIMEOUT_IN_SECONDS
   *
   * @return ResolveLocationTimeoutInSeconds
   */
  public static int getResolveLocationTimeoutInSeconds() {
    return Integer.valueOf(
        getGlobalConfig(
            CONFIGURATION.RESOLVE_LOCATION_TIMEOUT_IN_SECONDS,
            BuildConfig.RESOLVE_LOCATION_TIMEOUT_IN_SECONDS + ""));
  }

  /**
   * Uses the server setting "admin_password_not_near_structures" to determine the Admin Password
   * required to perform any edits when not near a structure If this variable is not available on
   * the server the value is retrieved from BuildConfig.ADMIN_PASSWORD_NOT_NEAR_STRUCTURES
   *
   * @return AdminPassword
   */
  public static String getAdminPasswordNotNearStructures() {
    return getGlobalConfig(
        CONFIGURATION.ADMIN_PASSWORD_NOT_NEAR_STRUCTURES,
        BuildConfig.ADMIN_PASSWORD_NOT_NEAR_STRUCTURES);
  }

  /**
   * Server setting "site_validate_far_structures": whether opening a site task checks the user's
   * GPS against the site's points. Default: BuildConfig.VALIDATE_FAR_STRUCTURES.
   */
  public static Boolean validateFarSites() {
    return Boolean.valueOf(
        getGlobalConfig(
            CONFIGURATION.SITE_VALIDATE_FAR_STRUCTURES, BuildConfig.VALIDATE_FAR_STRUCTURES + ""));
  }

  /**
   * Server setting "site_location_buffer_radius_in_metres": the user must be within this distance
   * of one of the site's points. Default: BuildConfig.MY_LOCATION_BUFFER.
   */
  public static Float getSiteLocationBuffer() {
    return Float.valueOf(
        getGlobalConfig(
            CONFIGURATION.SITE_LOCATION_BUFFER_RADIUS_IN_METRES,
            BuildConfig.MY_LOCATION_BUFFER + ""));
  }

  /**
   * Server setting "site_admin_password_not_near_structures": password to open a site task when the
   * user is outside the site buffer. Default: BuildConfig.ADMIN_PASSWORD_NOT_NEAR_STRUCTURES.
   */
  public static String getSiteAdminPasswordNotNearStructures() {
    return getGlobalConfig(
        CONFIGURATION.SITE_ADMIN_PASSWORD_NOT_NEAR_STRUCTURES,
        BuildConfig.ADMIN_PASSWORD_NOT_NEAR_STRUCTURES);
  }

  /**
   * Creates a circle using a GeoJSON polygon. It's not strictly a circle but by increasing the
   * number of sides on the polygon you can get pretty close to one.
   *
   * <p>Adapted from
   * https://stackoverflow.com/questions/37599561/drawing-a-circle-with-the-radius-in-miles-meters-with-mapbox-gl-js/39006388#39006388
   *
   * @param center - Coordinates for the center of the circle
   * @param radius - Radius of the circle in meters
   * @param points - Since this is a GeoJSON polygon, we need to have a large number of sides so
   *     that it gets as close as possible to being a circle
   * @return
   * @throws Exception
   */
  public static Feature createCircleFeature(LatLng center, Float radius, Float points)
      throws JSONException {
    Float radiusInKm = radius / METERS_PER_KILOMETER;

    JSONArray coordinates = new JSONArray();
    JSONArray coordinate = new JSONArray();
    JSONArray bufferArray = new JSONArray();
    double distanceX =
        radiusInKm
            / (KILOMETERS_PER_DEGREE_OF_LONGITUDE_AT_EQUITOR
                * Math.cos(center.getLatitude() * Math.PI / 180));
    double distanceY = radiusInKm / KILOMETERS_PER_DEGREE_OF_LATITUDE_AT_EQUITOR;

    double theta;
    double x;
    double y;
    for (int i = 0; i < points; i++) {
      theta = (i / points) * (2 * Math.PI);
      x = distanceX * Math.cos(theta);
      y = distanceY * Math.sin(theta);

      Double longitude = center.getLongitude() + x;
      Double latitude = center.getLatitude() + y;
      coordinate.put(longitude);
      coordinate.put(latitude);
      bufferArray.put(coordinate);
      coordinate = new JSONArray();
    }

    coordinates.put(bufferArray);

    JSONObject feature = new JSONObject();
    feature.put("type", "Feature");
    JSONObject geometry = new JSONObject();

    geometry.put("type", "Polygon");
    geometry.put("coordinates", coordinates);
    feature.put("geometry", geometry);

    return Feature.fromJson(feature.toString());
  }

  /**
   * Determines whether a structure is a residence based on the Task Code value
   *
   * @param taskCode
   * @return isResidentialStructure
   */
  public static boolean isResidentialStructure(String taskCode) {
    if (StringUtils.isEmpty(taskCode)) {
      return false;
    }
    return !(MOSQUITO_COLLECTION.equals(taskCode)
        || LARVAL_DIPPING.equals(taskCode)
        || PAOT.equals(taskCode));
  }

  /**
   * Uses the server setting "display_add_structure_out_of_boundary_warning_dialog" to determine
   * whether to display the "Register structure outside area boundary" warning dialog
   *
   * <p>If this variable is not available on the server the
   * DEFAULT_DRAW_OPERATIONAL_AREA_BOUNDARY_AND_LABEL value from the constants file is used
   *
   * @return displayAddStructureOutOfBoundaryWarningDialog
   */
  public static Boolean displayAddStructureOutOfBoundaryWarningDialog() {
    return Boolean.valueOf(
        getGlobalConfig(
            CONFIGURATION.DISPLAY_ADD_STRUCTURE_OUT_OF_BOUNDARY_WARNING_DIALOG,
            CONFIGURATION.DEFAULT_DISPLAY_ADD_STRUCTURE_OUT_OF_BOUNDARY_WARNING_DIALOG.toString()));
  }

  public static boolean isFocusInvestigation() {
    return getInterventionLabel() == R.string.focus_investigation;
  }

  public static boolean isMDA() {
    return getInterventionLabel() == R.string.mda && getBuildCountry() != Country.MALI;
  }

  @NonNull
  private static Country getBuildCountry() {
    return PreferencesUtil.getInstance().getBuildCountry();
  }

  public static boolean isFocusInvestigationOrMDA() {
    return isFocusInvestigation() || isMDA();
  }

  public static String getCurrentLocationId() {
    Location currentOperationalArea =
        getOperationalAreaLocation(PreferencesUtil.getInstance().getCurrentOperationalArea());
    return currentOperationalArea == null ? null : currentOperationalArea.getId();
  }

  public static FormTag getFormTag() {
    FormTag formTag = new FormTag();
    AllSharedPreferences sharedPreferences =
        RevealApplication.getInstance().getContext().allSharedPreferences();
    formTag.providerId = sharedPreferences.fetchRegisteredANM();
    formTag.locationId = PreferencesUtil.getInstance().getCurrentOperationalAreaId();
    formTag.teamId = sharedPreferences.fetchDefaultTeamId(formTag.providerId);
    formTag.team = sharedPreferences.fetchDefaultTeam(formTag.providerId);
    formTag.databaseVersion = BuildConfig.DATABASE_VERSION;
    formTag.appVersion = BuildConfig.VERSION_CODE;
    formTag.appVersionName = BuildConfig.VERSION_NAME;
    return formTag;
  }

  public static void tagEventMetadata(Event event, FormTag formTag) {
    event.setProviderId(formTag.providerId);
    event.setLocationId(formTag.locationId);
    event.setChildLocationId(formTag.childLocationId);
    event.setTeam(formTag.team);
    event.setTeamId(formTag.teamId);
    event.setClientDatabaseVersion(formTag.databaseVersion);
    event.setClientApplicationVersion(formTag.appVersion);
    event.addDetails(Properties.APP_VERSION_NAME, formTag.appVersionName);
  }

  public static void recreateEventAndClients(
      String query,
      String[] params,
      SQLiteDatabase db,
      FormTag formTag,
      String tableName,
      String eventType,
      String entityType,
      RecreateECUtil util) {
    try {
      if (!DatabaseMigrationUtils.isColumnExists(db, tableName, "id")) {
        return;
      }
      Pair<List<Event>, List<Client>> events =
          util.createEventAndClients(db, tableName, query, params, eventType, entityType, formTag);
      if (events.first != null) {
        TaskUtils.getInstance().tagEventTaskDetails(events.first, db);
      }
      util.saveEventAndClients(events, db);
    } catch (Exception e) {
      Timber.tag("Reveal Exception").w(e, "Error creating events and clients for %s", tableName);
    }
  }

  public static boolean matchesSearchPhrase(String toSearch, String searchPhrase) {
    if (StringUtils.isBlank(toSearch)) return false;
    String wordsSpaceAndCommaRegex = "[\\w\\h,]*";
    return toSearch
        .toLowerCase()
        .matches(wordsSpaceAndCommaRegex + searchPhrase.toLowerCase() + wordsSpaceAndCommaRegex);
  }

  public static Set<String> getInterventionUnitCodes(Set<String> filterList) {
    if (filterList == null) {
      return null;
    }
    Set<String> codes = new HashSet<>();
    if (filterList.contains(Constants.InterventionType.PERSON)
        || filterList.contains(Constants.InterventionType.FAMILY)) {
      codes.addAll(Constants.Intervention.PERSON_INTERVENTIONS);
    }
    if (filterList.contains(Constants.InterventionType.OPERATIONAL_AREA)) {
      codes.add(Constants.Intervention.BCC);
    }
    if (filterList.contains(Constants.InterventionType.STRUCTURE)) {
      List<String> interventions = new ArrayList<>(Constants.Intervention.FI_INTERVENTIONS);
      interventions.removeAll(Constants.Intervention.PERSON_INTERVENTIONS);
      interventions.addAll(Constants.Intervention.IRS_INTERVENTIONS);
      codes.addAll(interventions);
    }
    return codes;
  }

  /**
   * Uses the server setting "DISPLAY_DISTANCE_SCALE" to determine whether to display the distance
   * scale If this variable is not available on the server the value is retrieved from
   * BuildConfig.DISPLAY_DISTANCE_SCALE
   *
   * @return displayDistanceScale
   */
  public static Boolean displayDistanceScale() {
    return Boolean.valueOf(
        getGlobalConfig(
            CONFIGURATION.DISPLAY_DISTANCE_SCALE, BuildConfig.DISPLAY_DISTANCE_SCALE + ""));
  }

  /**
   * This method takes in a geometry object and returns a JSONArray representation of the
   * coordinates
   *
   * @param updatedGeometry The geometry of the updated feature
   * @param originalGeometry The geometry of the original feature used to determine whether it was a
   *     MultiPolygon or a Polygon
   * @return
   */
  public static JSONArray getCoordsFromGeometry(
      Geometry updatedGeometry, Geometry originalGeometry) {
    JSONObject editedGeometryJson;
    JSONArray updatedCoords = null;
    try {
      if (originalGeometry instanceof MultiPolygon) {
        MultiPolygon editedGeometryMultiPolygon =
            MultiPolygon.fromPolygon((Polygon) updatedGeometry);
        editedGeometryJson = new JSONObject(editedGeometryMultiPolygon.toJson());
      } else {
        editedGeometryJson = new JSONObject(updatedGeometry.toJson());
      }
      updatedCoords = editedGeometryJson.getJSONArray("coordinates");
    } catch (JSONException e) {
      Timber.tag("Reveal Exception").w(e);
    }
    return updatedCoords;
  }

  public static boolean isCountryBuild(Country country) {
    return getBuildCountry() == country;
  }

  public static String getSyncEntityString(SyncEntity syncEntity) {
    Context context = RevealApplication.getInstance().getContext().applicationContext();
    switch (syncEntity) {
      case EVENTS:
        return context.getString(R.string.events);
      case LOCATIONS:
        return context.getString(R.string.locations);
      case PLANS:
        return context.getString(R.string.plans);
      case STRUCTURES:
        return context.getString(R.string.structures);
      case TASKS:
        return context.getString(R.string.tasks_text);
      case HDSS:
      case HDSS_OFFLINE:
      case HDSS_FILE:
        return context.getString(R.string.hdss);
      default:
        throw new IllegalStateException("Invalid Sync Entity");
    }
  }

  /**
   * This method takes in a view and a predicate. Displays the view if predicate is true. Hides the
   * view otherwise
   *
   * @param view The view to set visibility on
   * @param shouldShow The boolean indicating whether to show the view or not
   */
  public static void showWhenTrue(View view, boolean shouldShow) {
    int visibility = shouldShow ? View.VISIBLE : View.GONE;
    view.setVisibility(visibility);
  }

  /**
   * Builds a map of repeating grp id and its contents
   *
   * @param jsonObject
   * @param obs
   * @return
   */
  public static LinkedHashMap<String, HashMap<String, String>> buildRepeatingGroup(
      @NonNull JSONObject jsonObject, List<Obs> obs) {
    LinkedHashMap<String, HashMap<String, String>> repeatingGroupMap = new LinkedHashMap<>();
    JSONArray jsonArray = jsonObject.optJSONArray(JsonFormConstants.VALUE);
    List<String> keysArrayList = new ArrayList<>();

    if (jsonArray != null) {
      for (int i = 0; i < jsonArray.length(); i++) {
        JSONObject valueField = jsonArray.optJSONObject(i);
        String fieldKey = valueField.optString(JsonFormConstants.KEY);
        keysArrayList.add(fieldKey);
      }
      Timber.tag("RepeatingGroupGen").i("buildRepeatingGroup: template keys=%s, obs count=%d", keysArrayList, obs.size());
      for (int k = 0; k < obs.size(); k++) {
        Obs valueField = obs.get(k);
        String fieldKey = valueField.getFormSubmissionField();
        List<Object> values = valueField.getValues();
        if (values != null && !values.isEmpty() && fieldKey.contains("|")) {
          // Split on pipe separator (used by repeating group to avoid conflicts with underscores in field keys)
          int pipeIdx = fieldKey.lastIndexOf("|");
          String baseKey = fieldKey.substring(0, pipeIdx);
          String fieldKeyId = fieldKey.substring(pipeIdx + 1);
          if (keysArrayList.contains(baseKey)) {
            String fieldValue = (String) values.get(0);
            if (StringUtils.isNotBlank(fieldValue)) {
              HashMap<String, String> hashMap =
                  repeatingGroupMap.get(fieldKeyId) == null
                      ? new HashMap<>()
                      : repeatingGroupMap.get(fieldKeyId);
              hashMap.put(baseKey, fieldValue);
              hashMap.put(Constants.JsonForm.REPEATING_GROUP_UNIQUE_ID, fieldKeyId);
              repeatingGroupMap.put(fieldKeyId, hashMap);
            }
          }
        } else if (values != null && !values.isEmpty() && fieldKey.contains("_")) {
          // Fallback: legacy underscore separator for older saved data
          fieldKey = fieldKey.substring(0, fieldKey.lastIndexOf("_"));
          if (keysArrayList.contains(fieldKey)) {
            String fieldValue = (String) values.get(0);
            if (StringUtils.isNotBlank(fieldValue)) {
              String fieldKeyId =
                  valueField.getFormSubmissionField().substring(fieldKey.length() + 1);
              HashMap<String, String> hashMap =
                  repeatingGroupMap.get(fieldKeyId) == null
                      ? new HashMap<>()
                      : repeatingGroupMap.get(fieldKeyId);
              hashMap.put(fieldKey, fieldValue);
              hashMap.put(Constants.JsonForm.REPEATING_GROUP_UNIQUE_ID, fieldKeyId);
              repeatingGroupMap.put(fieldKeyId, hashMap);
            }
          }
        }
      }
    }

    return repeatingGroupMap;
  }

  /**
   * Converts Map<String, HashMap<String, String>> to List<HashMap<String, String>>
   *
   * @param map
   * @return
   */
  public static List<HashMap<String, String>> generateListMapOfRepeatingGrp(
      Map<String, HashMap<String, String>> map) {
    List<HashMap<String, String>> mapList = new ArrayList<>();
    for (Map.Entry<String, HashMap<String, String>> entry : map.entrySet()) {
      mapList.add(entry.getValue());
    }
    return mapList;
  }

  /** Server intervention type codes (lookup_intervention_type.code) for the Lite interventions. */
  public static final String IRS_LITE_INTERVENTION = "IRS_LITE";

  public static final String MDA_LITE_INTERVENTION = "MDA_LITE";

  /**
   * Whether the current plan is a Lite intervention (IRS_LITE / MDA_LITE), from the plan's
   * intervention type. Replaces the old plan target level check ("not structure" meant Lite).
   */
  public static boolean isLitePlan() {
    PreferencesUtil prefs = PreferencesUtil.getInstance();
    String interventionType = prefs.getInterventionTypeForPlan(prefs.getCurrentPlanId());
    return IRS_LITE_INTERVENTION.equals(interventionType)
        || MDA_LITE_INTERVENTION.equals(interventionType);
  }

  public static boolean isZambiaIRSLite() {
    return (isLitePlan() && Country.ZAMBIA.equals(getBuildCountry()));
  }

  public static int getMaxZoomLevel() {
    return isLitePlan()
        ? getSelectJurisdictionMaxSelectZoomLevel()
        : getMaxSelectZoomLevel();
  }

  public static boolean isKenyaMDALite() {
    return (isLitePlan() && Country.KENYA.equals(getBuildCountry()));
  }

  public static boolean isRwandaMDALite() {
    return (isLitePlan()
        && (Country.RWANDA.equals(getBuildCountry()) || getBuildCountry() == Country.RWANDA_EN));
  }

  public static boolean isZambiaIRSFull() {
    return getBuildCountry() == Country.ZAMBIA && !isLitePlan();
  }

  public static boolean isMDALite() {
    return Country.KENYA.equals(getBuildCountry())
        || Country.RWANDA.equals(getBuildCountry())
        || getBuildCountry() == Country.RWANDA_EN && isLitePlan();
  }

  public static Integer getMaxSelectZoomLevel() {
    return Integer.valueOf(
        getGlobalConfig(
            CONFIGURATION.MAX_SELECT_ZOOM_LEVEL, String.valueOf(MAX_SELECT_ZOOM_LEVEL)));
  }

  public static Integer getSelectJurisdictionMaxSelectZoomLevel() {
    return Integer.valueOf(
        getGlobalConfig(
            CONFIGURATION.SELECT_JURISDICTION_MAX_SELECT_ZOOM_LEVEL,
            String.valueOf(SELECT_JURISDICTION_MAX_SELECT_ZOOM_LEVEL)));
  }

  public static void logAdminPassRequiredEvent(
      android.location.Location location, boolean passwordEntered) {
    AllSharedPreferences sharedPreferences =
        new AllSharedPreferences(
            PreferenceManager.getDefaultSharedPreferences(
                RevealApplication.getInstance().getApplicationContext()));
    sharedPreferences.savePreference(EVENT_LATITUDE, "");
    sharedPreferences.savePreference(EVENT_LONGITUDE, "");
    sharedPreferences.savePreference(ADMIN_PASSWORD_ENTERED, "");
    sharedPreferences.savePreference(GPS_ACCURACY, "");
    Bundle bundle = new Bundle();
    bundle.putString(
        USER_NAME,
        RevealApplication.getInstance().getContext().allSharedPreferences().fetchRegisteredANM());
    Double latitude = location.getLatitude();
    bundle.putDouble(EVENT_LATITUDE, latitude);
    sharedPreferences.savePreference(EVENT_LATITUDE, latitude.toString());
    Double longitude = location.getLongitude();
    bundle.putDouble(EVENT_LONGITUDE, longitude);
    sharedPreferences.savePreference(EVENT_LONGITUDE, longitude.toString());
    Float accuracy = location.getAccuracy();
    bundle.putFloat(GPS_ACCURACY, accuracy);
    sharedPreferences.savePreference(GPS_ACCURACY, accuracy.toString());
    bundle.putString(BUILD_COUNTRY, getBuildCountry().name());
    bundle.putBoolean(ADMIN_PASSWORD_ENTERED, passwordEntered);
    sharedPreferences.savePreference(ADMIN_PASSWORD_ENTERED, String.valueOf(passwordEntered));
  }

  public static boolean buildCountryHasIndicators() {
    return getBuildCountry() == Country.ZAMBIA
        || getBuildCountry() == Country.NAMIBIA
        || getBuildCountry() == Country.SENEGAL
        || getBuildCountry() == Country.RWANDA
        || getBuildCountry() == Country.SENEGAL_EN
        || getBuildCountry() == Country.RWANDA_EN
        || getBuildCountry() == Country.NIGERIA
        || getBuildCountry() == Country.KENYA
        || getBuildCountry() == Country.MALI
        || getBuildCountry() == Country.GDRS
        || getBuildCountry() == Country.NIH;
  }

  public static boolean isGeoFencedEnabled() {
    return Country.ZAMBIA == getBuildCountry()
        || Country.SENEGAL == getBuildCountry()
        || Country.SENEGAL_EN == getBuildCountry()
        || Country.MOZAMBIQUE == getBuildCountry()
        || Country.MALI == getBuildCountry();
  }

  @NonNull
  public static String getSatelliteStyle(Context context) {
    return isLitePlan()
        ? context.getString(R.string.reveal_select_jurisdiction_style)
        : context.getString(R.string.reveal_satellite_style);
  }
}
