package org.smartregister.reveal.view;

import static org.smartregister.reveal.util.Constants.COPYDBNAME;
import static org.smartregister.reveal.util.Constants.DBNAME;
import static org.smartregister.reveal.util.Constants.Intervention.LSM;
import static org.smartregister.util.SyncUtils.setAllEntityNotSynced;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.util.Pair;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import com.google.android.material.navigation.NavigationView;
import com.vijay.jsonwizard.customviews.TreeViewDialog;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.smartregister.CoreLibrary;
import org.smartregister.DristhiConfiguration;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.reporting.view.ProgressIndicatorView;
import org.smartregister.repository.PlanDefinitionRepository;
import org.smartregister.reveal.BuildConfig;
import org.smartregister.reveal.R;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.p2p.ui.P2pTransportSelectActivity;
import org.smartregister.reveal.contract.BaseDrawerContract;
import org.smartregister.reveal.interactor.BaseDrawerInteractor;
import org.smartregister.reveal.presenter.BaseDrawerPresenter;
import org.smartregister.reveal.util.AlertDialogUtils;
import org.smartregister.reveal.util.Constants.Tags;
import org.smartregister.reveal.util.Country;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.util.NetworkUtils;
import org.smartregister.util.Utils;
import timber.log.Timber;

/** Created by samuelgithengi on 3/21/19. */
public class DrawerMenuView implements View.OnClickListener, BaseDrawerContract.View {

  private TextView planTextView;
  private TextView operationalAreaTextView;
  private TextView districtTextView;
  private TextView facilityTextView;
  private TextView operatorTextView;
  private TextView p2pSyncTextView;
  private TextView dashboardLink;

  /** Plan config template section listing the optional drawer items. */
  private static final String DRAWER_MENU_CONFIG = "drawer_menu_config";

  private static final String MENU_P2P_SYNC = "p2p_sync";
  private static final String MENU_OTHER_FORMS = "other_forms";
  private static final String MENU_FILLED_FORMS = "filled_forms";
  private static final String MENU_OFFLINE_MAPS = "offline_maps";

  /** Optional drawer items by config key, in layout order. */
  private final Map<String, TextView> menuItems = new LinkedHashMap<>();

  private DrawerLayout mDrawerLayout;

  private BaseDrawerContract.Presenter presenter;

  private BaseDrawerContract.DrawerActivity activity;

  private BaseDrawerContract.Interactor interactor;

  private final PlanDefinitionRepository planDefinitionRepository;

  private ProgressIndicatorView syncProgressIndicatorView;

  private ConstraintLayout syncStatsLayout;

  private DristhiConfiguration configuration;

  private PreferencesUtil preferencesUtil;

  public DrawerMenuView(BaseDrawerContract.DrawerActivity activity) {
    this.activity = activity;
    presenter = new BaseDrawerPresenter(this, activity);
    interactor = new BaseDrawerInteractor(presenter);
    planDefinitionRepository = RevealApplication.getInstance().getPlanDefinitionRepository();
    configuration = CoreLibrary.getInstance().context().configuration();
    this.preferencesUtil = PreferencesUtil.getInstance();
  }

  @Override
  public void initializeDrawerLayout() {

    mDrawerLayout = getContext().findViewById(R.id.drawer_layout);

    mDrawerLayout.addDrawerListener(
        new DrawerLayout.DrawerListener() {
          @Override
          public void onDrawerSlide(@NonNull View drawerView, float slideOffset) { // do nothing
          }

          @Override
          public void onDrawerOpened(@NonNull View drawerView) { // do nothing
          }

          @Override
          public void onDrawerClosed(@NonNull View drawerView) {
            presenter.onDrawerClosed();
          }

          @Override
          public void onDrawerStateChanged(int newState) {
            // The drawer starts to open (dragged or opened from the menu button): re-read the
            // plan's drawer_menu_config, which a plan sync may have changed since set-up.
            if (newState != DrawerLayout.STATE_IDLE
                && !mDrawerLayout.isDrawerOpen(GravityCompat.START)) {
              applyDrawerMenuConfig();
            }
          }
        });

    NavigationView navigationView = getContext().findViewById(R.id.nav_view);
    View headerView = navigationView.getHeaderView(0);

    headerView
        .getViewTreeObserver()
        .addOnGlobalLayoutListener(
            new ViewTreeObserver.OnGlobalLayoutListener() {
              @Override
              public void onGlobalLayout() {
                headerView.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                int minimumOperatorMargin =
                    getContext().getResources().getDimensionPixelSize(R.dimen.operator_top_margin);
                int screenHeightPixels =
                    getContext().getResources().getDisplayMetrics().heightPixels;
                // if content of hamburger menu is bigger than screen; scroll content
                if (screenHeightPixels < headerView.getHeight() + minimumOperatorMargin) {
                  headerView.setLayoutParams(
                      new LinearLayout.LayoutParams(
                          LinearLayout.LayoutParams.MATCH_PARENT,
                          LinearLayout.LayoutParams.MATCH_PARENT));
                  View operator = headerView.findViewById(R.id.operator_label);
                  ConstraintLayout.LayoutParams params =
                      (ConstraintLayout.LayoutParams) operator.getLayoutParams();
                  params.height = ConstraintLayout.LayoutParams.WRAP_CONTENT;
                  operator.setLayoutParams(params);
                } else { // content of hamburger menu fits on screen; set menu height to screen
                         // height
                  headerView.setLayoutParams(
                      new LinearLayout.LayoutParams(
                          LinearLayout.LayoutParams.MATCH_PARENT,
                          screenHeightPixels
                              - getContext()
                                  .getResources()
                                  .getDimensionPixelSize(R.dimen.hamburger_margin)));
                }
              }
            });

    try {
      String manifestVersion = getManifestVersion();
      String appVersion =
          getContext().getString(R.string.app_version, Utils.getVersion(getContext()));
      String appVersionText =
          appVersion
              + (manifestVersion == null
                  ? ""
                  : getContext()
                      .getString(
                          R.string.manifest_version_parenthesis_placeholder, manifestVersion));
      ((TextView) headerView.findViewById(R.id.application_version)).setText(appVersionText);
    } catch (PackageManager.NameNotFoundException e) {
      Timber.tag("Reveal Exception").w(e);
    }

    if (getBuildCountry() != Country.THAILAND && getBuildCountry() != Country.THAILAND_EN) {
      String buildDate =
          new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
              .format(new Date(BuildConfig.BUILD_TIMESTAMP));
      ((TextView) headerView.findViewById(R.id.application_updated))
          .setText(getContext().getString(R.string.app_updated, buildDate));
    }

    planTextView = headerView.findViewById(R.id.plan_selector);
    operationalAreaTextView = headerView.findViewById(R.id.operational_area_selector);
    districtTextView = headerView.findViewById(R.id.district_label);
    facilityTextView = headerView.findViewById(R.id.facility_label);
    operatorTextView = headerView.findViewById(R.id.operator_label);
    p2pSyncTextView = headerView.findViewById(R.id.btn_navMenu_p2pSyncBtn);

    operationalAreaTextView.setOnClickListener(this);

    planTextView.setOnClickListener(this);

    dashboardLink = headerView.findViewById(R.id.btn_link_dashboard);

    // Optional items are shown per plan from the plan config template (drawer_menu_config);
    // the dashboard link is no longer offered.
    menuItems.clear();
    menuItems.put(MENU_P2P_SYNC, p2pSyncTextView);
    menuItems.put(MENU_OTHER_FORMS, headerView.findViewById(R.id.btn_navMenu_summaryForms));
    menuItems.put(MENU_FILLED_FORMS, headerView.findViewById(R.id.btn_navMenu_filled_forms));
    menuItems.put(MENU_OFFLINE_MAPS, headerView.findViewById(R.id.btn_navMenu_offline_maps));
    for (TextView item : menuItems.values()) {
      if (item != null) {
        item.setOnClickListener(this);
      }
    }
    hideView(dashboardLink);
    applyDrawerMenuConfig();
    headerView.findViewById(R.id.logout_button).setOnClickListener(this);
    View syncButton = headerView.findViewById(R.id.sync_button);
    syncButton.setOnClickListener(this);
    syncButton.setOnLongClickListener(
        new View.OnLongClickListener() {
          @Override
          public boolean onLongClick(View v) {
            confirmRestartSync();
            return true;
          }
        });

    districtTextView.setOnLongClickListener(
        new View.OnLongClickListener() {
          @Override
          public boolean onLongClick(View v) {
            startStatsActivity();
            return true;
          }
        });

    operatorTextView.setOnLongClickListener(
        new View.OnLongClickListener() {
          @Override
          public boolean onLongClick(View v) {
            Toast.makeText(getContext(), R.string.export_db_notification, Toast.LENGTH_LONG).show();
            String currentTimeStamp =
                new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ENGLISH).format(new Date());
            Utils.copyDatabase(DBNAME, COPYDBNAME + "-" + currentTimeStamp + ".db", getContext());
            return false;
          }
        });
    syncProgressIndicatorView = headerView.findViewById(R.id.overall_sync_progress_view);
    syncStatsLayout = headerView.findViewById(R.id.sync_progress_section);
    syncProgressIndicatorView.setOnClickListener(
        new OnClickListener() {
          @Override
          public void onClick(final View view) {
            if (View.GONE == syncStatsLayout.getVisibility()) {
              syncStatsLayout.setVisibility(View.VISIBLE);
            } else {
              syncStatsLayout.setVisibility(View.GONE);
            }
          }
        });
    // Check sync status and Update UI to show sync status
    checkSynced();
  }

  @NonNull
  private Country getBuildCountry() {
    return PreferencesUtil.getInstance().getBuildCountry();
  }

  @Override
  public void setPlan(String campaign) {
    planTextView.setText(campaign);
    applyDrawerMenuConfig();
  }

  /**
   * Shows the optional drawer items listed in the selected plan's {@code drawer_menu_config} (a list
   * of keys: p2p_sync, other_forms, filled_forms, offline_maps). The config is mandatory: with no plan
   * selected, no template or no such section, none of them shows. Unknown keys are ignored; the order
   * on screen is the layout order.
   */
  private void applyDrawerMenuConfig() {
    Set<String> enabled = new HashSet<>();
    String planId = PreferencesUtil.getInstance().getCurrentPlanId();
    PlanDefinition plan =
        StringUtils.isBlank(planId) ? null : planDefinitionRepository.findPlanDefinitionById(planId);
    Object section = plan == null ? null : plan.getPlanConfigSection(DRAWER_MENU_CONFIG);
    if (section instanceof Collection) {
      for (Object key : (Collection<?>) section) {
        if (key != null) {
          enabled.add(key.toString().trim().toLowerCase(Locale.ENGLISH));
        }
      }
    } else if (section != null) {
      Timber.w("Plan %s: %s is not a list; no optional drawer items shown", planId, DRAWER_MENU_CONFIG);
    }
    for (Map.Entry<String, TextView> item : menuItems.entrySet()) {
      if (item.getValue() != null) {
        item.getValue().setVisibility(enabled.contains(item.getKey()) ? View.VISIBLE : View.GONE);
      }
    }
  }

  private static void hideView(@Nullable View view) {
    if (view != null) {
      view.setVisibility(View.GONE);
    }
  }

  @Override
  public void setOperationalArea(String operationalArea) {
    operationalAreaTextView.setText(operationalArea);
  }

  @Override
  public String getPlan() {
    return planTextView.getText().toString();
  }

  @Override
  public String getOperationalArea() {
    return operationalAreaTextView.getText().toString();
  }

  @Override
  public void setDistrict(String district) {
    org.smartregister.reveal.util.Utils.setTextViewText(
        districtTextView, R.string.district, district);
  }

  @Override
  public void setFacility(String facility, String facilityLevel) {
    org.smartregister.reveal.util.Utils.setTextViewText(
        facilityTextView,
        Tags.CANTON.equals(facilityLevel) ? R.string.canton : R.string.facility,
        facility);
  }

  @Override
  public void setOperator() {
    org.smartregister.reveal.util.Utils.setTextViewText(
        operatorTextView,
        R.string.operator,
        RevealApplication.getInstance().getContext().allSharedPreferences().fetchRegisteredANM());
  }

  @Override
  public void lockNavigationDrawerForSelection() {
    mDrawerLayout.openDrawer(GravityCompat.START);
    mDrawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_OPEN);
  }

  @Override
  public void lockNavigationDrawerForSelection(int title, int message) {
    //        AlertDialogUtils.displayNotification(getContext(), title, message);
    mDrawerLayout.openDrawer(GravityCompat.START);
    mDrawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_OPEN);
  }

  @Override
  public void unlockNavigationDrawer() {
    if (mDrawerLayout.getDrawerLockMode(GravityCompat.START)
        == DrawerLayout.LOCK_MODE_LOCKED_OPEN) {
      mDrawerLayout.closeDrawer(GravityCompat.START);
      mDrawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED);
    }
  }

  @Override
  public void showOperationalAreaSelector(Pair<String, ArrayList<String>> locationHierarchy) {
    try {
      TreeViewDialog treeViewDialog =
          new TreeViewDialog(
              getContext(),
              R.style.AppTheme_WideDialog,
              new JSONArray(locationHierarchy.first),
              locationHierarchy.second,
              locationHierarchy.second);

      treeViewDialog.setCancelable(true);
      treeViewDialog.setCanceledOnTouchOutside(true);
      treeViewDialog.setOnDismissListener(
          new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
              presenter.onOperationalAreaSelectorClicked(treeViewDialog.getName());
            }
          });
      treeViewDialog.show();
    } catch (JSONException e) {
      Timber.tag("Reveal Exception").w(e);
    }
  }

  @Override
  public void showPlanSelector(List<String> campaigns, String entireTreeString) {
    Optional<PlanDefinition> defaultPlanIdOptional =
        planDefinitionRepository.findAllPlanDefinitions().stream().findAny();
    if (campaigns.isEmpty() && !defaultPlanIdOptional.isPresent()) {
      displayNotification(R.string.no_active_plans_found, R.string.no_active_plans_found);
      return;
    }
    if (StringUtils.isBlank(entireTreeString)) {
      displayNotification(
          R.string.plans_download_on_progress_title, R.string.plans_download_on_progress);
      return;
    }
    try {
      TreeViewDialog treeViewDialog =
          new TreeViewDialog(
              getContext(),
              R.style.AppTheme_WideDialog,
              new JSONArray(entireTreeString),
              new ArrayList<>(campaigns),
              new ArrayList<>(campaigns));
      treeViewDialog.show();
      treeViewDialog.setCanceledOnTouchOutside(true);
      treeViewDialog.setOnDismissListener(
          new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
              presenter.onPlanSelectorClicked(treeViewDialog.getValue(), treeViewDialog.getName());
            }
          });
      treeViewDialog.show();
    } catch (JSONException e) {
      Timber.tag("Reveal Exception").w(e);
    }
  }

  @Override
  public void displayNotification(int title, int message, Object... formatArgs) {
    AlertDialogUtils.displayNotification(getContext(), title, message, formatArgs);
  }

  @Override
  public Activity getContext() {
    return activity.getActivity();
  }

  @Override
  public void openDrawerLayout() {
    mDrawerLayout.openDrawer(GravityCompat.START);
  }

  public void closeDrawerLayout() {
    if (presenter.isPlanAndOperationalAreaSelected()) {
      mDrawerLayout.closeDrawer(GravityCompat.START);
    }
  }

  @Override
  public void onClick(View v) {
    if (v.getId() == R.id.operational_area_selector) presenter.onShowOperationalAreaSelector();
    else if (v.getId() == R.id.plan_selector) presenter.onShowPlanSelector();
    else if (v.getId() == R.id.logout_button) RevealApplication.getInstance().logoutCurrentUser();
    else if (v.getId() == R.id.btn_navMenu_p2pSyncBtn) startP2PActivity();
    else if (v.getId() == R.id.btn_navMenu_summaryForms) {
      if (StringUtils.isBlank(PreferencesUtil.getInstance().getCurrentPlan())
          || StringUtils.isBlank(PreferencesUtil.getInstance().getCurrentFacility())) {
        //
        // AlertDialogUtils.displayNotification(v.getContext(),R.string.select_campaign_operational_area_title,R.string.select_campaign_operational_area);
        return;
      }
      if (LSM.equals(
          PreferencesUtil.getInstance()
              .getInterventionTypeForPlan(PreferencesUtil.getInstance().getCurrentPlanId()))) {
        AlertDialogUtils.displayNotification(
            v.getContext(), R.string.action_not_available, R.string.action_not_available_message);
        return;
      }

      startOtherFormsActivity();
    } else if (v.getId() == R.id.btn_navMenu_offline_maps) presenter.onShowOfflineMaps();
    else if (v.getId() == R.id.btn_navMenu_filled_forms) presenter.onShowFilledForms();
    else if (v.getId() == R.id.sync_button) {
      // Only reset indicators / show the progress bar when a sync actually starts. If a sync is
      // already in progress, startImmediateSync() returns false (and shows a message), so we must
      // not wipe the in-flight progress indicators.
      if (org.smartregister.reveal.util.Utils.startImmediateSync()) {
        resetProgressIndicators();
        toggleProgressBarView(true);
      }
      closeDrawerLayout();
    } else if (v.getId() == R.id.btn_link_dashboard) {
      String dashboardURL = getBaseUrl().replace("api", "reveal");
      getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(dashboardURL)));
    }
  }

  /**
   * Shows a confirmation dialog before forcing a sync restart. Triggered by a long-press on the
   * Sync button so a running sync can be deliberately cancelled and restarted.
   */
  private void confirmRestartSync() {
    AlertDialogUtils.displayNotificationWithCallback(
        getContext(),
        R.string.restart_sync_title,
        R.string.restart_sync_message,
        R.string.restart_sync_confirm,
        R.string.cancel,
        (dialog, which) -> {
          if (which == DialogInterface.BUTTON_POSITIVE) {
            resetProgressIndicators();
            toggleProgressBarView(true);
            org.smartregister.reveal.util.Utils.forceRestartSync();
            closeDrawerLayout();
          }
          dialog.dismiss();
        });
  }

  @Override
  public BaseDrawerContract.Presenter getPresenter() {
    return presenter;
  }

  @Override
  public void onResume() {
    presenter.onViewResumed();
    // The plan (and its config) may have been synced since the drawer was set up.
    applyDrawerMenuConfig();
  }

  private void startP2PActivity() {
    if (isServerSyncRunning()) {
      Toast.makeText(getContext(), "Please wait, let sync complete", Toast.LENGTH_SHORT).show();
      return;
    }
    getContext().startActivity(new Intent(getContext(), P2pTransportSelectActivity.class));
  }

  /**
   * True only while a server sync is actually running. The total sync progress is deliberately not
   * used: it stays below 100 whenever the device holds unsynced data, which is exactly when P2P
   * transfer must stay available.
   */
  private boolean isServerSyncRunning() {
    boolean inProgress =
        RevealApplication.getInstance().getContext().allSharedPreferences().fetchIsSyncInProgress();
    ProgressBar progressBar =
        this.activity.getActivity() != null
            ? this.activity.getActivity().findViewById(R.id.sync_progress_bar)
            : null;
    return inProgress || (progressBar != null && progressBar.getVisibility() == View.VISIBLE);
  }

  @Override
  public void openOfflineMapsView() {
    Intent intent = new Intent(getContext(), OfflineMapsActivity.class);
    getContext().startActivity(intent);
  }

  @Override
  public void checkSynced() {
    interactor.checkSynced();
  }

  @Override
  public void toggleProgressBarView(boolean syncing) {
    ProgressBar progressBar = this.activity.getActivity().findViewById(R.id.sync_progress_bar);
    TextView progressLabel = this.activity.getActivity().findViewById(R.id.sync_progress_bar_label);
    TextView syncButton = this.activity.getActivity().findViewById(R.id.sync_button);
    TextView syncBadge = this.activity.getActivity().findViewById(R.id.sync_label);
    if (progressBar == null || syncBadge == null) return;
    if (syncing
        && NetworkUtils
            .isNetworkAvailable()) { // only hide the sync button when there is internet connection
      progressBar.setVisibility(View.VISIBLE);
      progressLabel.setVisibility(View.VISIBLE);
      syncButton.setVisibility(View.INVISIBLE);
      syncBadge.setVisibility(View.INVISIBLE);
    } else {
      progressBar.setVisibility(View.INVISIBLE);
      progressLabel.setVisibility(View.INVISIBLE);
      syncButton.setVisibility(View.VISIBLE);
      syncBadge.setVisibility(View.VISIBLE);
    }
  }

  private void resetProgressIndicators() {
    setAllEntityNotSynced();

    ProgressIndicatorView totalProgressIndicatorView =
        this.activity.getActivity().findViewById(R.id.overall_sync_progress_view);
    TextView locationsSyncLabel =
        this.activity.getActivity().findViewById(R.id.location_sync_progress_bar_label);
    ProgressBar locationSyncProgressBar =
        this.activity.getActivity().findViewById(R.id.location_sync_progress_bar);

    TextView taskSyncLabel =
        this.activity.getActivity().findViewById(R.id.task_sync_progress_bar_label);
    ProgressBar taskSyncProgressBar =
        this.activity.getActivity().findViewById(R.id.task_sync_progress_bar);

    TextView planSyncLabel =
        this.activity.getActivity().findViewById(R.id.plan_sync_progress_bar_label);
    ProgressBar planSyncProgressBar =
        this.activity.getActivity().findViewById(R.id.plan_sync_progress_bar);

    TextView eventSyncLabel =
        this.activity.getActivity().findViewById(R.id.event_sync_progress_bar_label);
    ProgressBar eventSyncProgressBar =
        this.activity.getActivity().findViewById(R.id.event_sync_progress_bar);

    totalProgressIndicatorView.setProgress(0);
    totalProgressIndicatorView.setTitle("Sync Progress: 0%");

    locationsSyncLabel.setText(
        String.format(
            this.activity.getActivity().getResources().getString(R.string.progressBarLabel),
            "Locations",
            0));
    locationSyncProgressBar.setProgress(0);
    taskSyncLabel.setText(
        String.format(
            this.activity.getActivity().getResources().getString(R.string.progressBarLabel),
            "Tasks",
            0));
    taskSyncProgressBar.setProgress(0);
    planSyncLabel.setText(
        String.format(
            this.activity.getActivity().getResources().getString(R.string.progressBarLabel),
            "Plans",
            0));
    planSyncProgressBar.setProgress(0);
    eventSyncLabel.setText(
        String.format(
            this.activity.getActivity().getResources().getString(R.string.progressBarLabel),
            "Events",
            0));
    eventSyncProgressBar.setProgress(0);

    TextView activityProgressSyncLabel =
        this.activity.getActivity().findViewById(R.id.activity_progress_sync_progress_bar_label);
    ProgressBar activityProgressSyncBar =
        this.activity.getActivity().findViewById(R.id.activity_progress_sync_progress_bar);
    activityProgressSyncLabel.setText(
        String.format(
            this.activity.getActivity().getResources().getString(R.string.progressBarLabel),
            this.activity.getActivity().getResources().getString(R.string.activity_progress_sync_entity),
            0));
    activityProgressSyncBar.setProgress(0);
  }

  private void startOtherFormsActivity() {
    getContext().startActivity(new Intent(getContext(), SummaryFormsActivity.class));
  }

  private void startStatsActivity() {
    getContext().startActivity(new Intent(getContext(), StatsActivity.class));
  }

  @Nullable
  @Override
  public String getManifestVersion() {
    return CoreLibrary.getInstance().context().allSharedPreferences().fetchManifestVersion();
  }

  private void setViewVisibility(View view, boolean isVisible) {
    view.setVisibility(isVisible ? View.VISIBLE : View.GONE);
  }

  private String getBaseUrl() {
    String baseUrl = configuration.dristhiBaseURL();
    String endString = "/";
    if (baseUrl.endsWith(endString)) {
      baseUrl = baseUrl.substring(0, baseUrl.lastIndexOf(endString));
    }
    return baseUrl;
  }
}
