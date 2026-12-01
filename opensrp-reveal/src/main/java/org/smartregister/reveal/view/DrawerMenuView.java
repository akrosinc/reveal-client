package org.smartregister.reveal.view;

import static org.smartregister.reveal.util.Constants.COPYDBNAME;
import static org.smartregister.reveal.util.Constants.DBNAME;
import static org.smartregister.reveal.util.Constants.Intervention.LSM;
import static org.smartregister.util.SyncUtils.setAllEntityNotSynced;

import android.app.Activity;
import android.content.Context;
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
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.smartregister.CoreLibrary;
import org.smartregister.DristhiConfiguration;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.reporting.view.ProgressIndicatorView;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.PlanDefinitionRepository;
import org.smartregister.reveal.BuildConfig;
import org.smartregister.reveal.R;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.contract.BaseDrawerContract;
import org.smartregister.reveal.interactor.BaseDrawerInteractor;
import org.smartregister.reveal.p2p.ui.P2pTransportSelectActivity;
import org.smartregister.reveal.presenter.BaseDrawerPresenter;
import org.smartregister.reveal.util.AlertDialogUtils;
import org.smartregister.reveal.util.Constants.Tags;
import org.smartregister.reveal.util.Country;
import org.smartregister.reveal.util.PreferencesUtil;
import org.smartregister.util.SyncUtils;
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
  private TextView hdssIndexCases;
  private TextView hdsshouseholdIndexCases;
  private TextView dashboardLink;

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
          public void onDrawerStateChanged(int newState) { // do nothing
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
                int minimumOperatorMargin = getContext().getResources()
                    .getDimensionPixelSize(R.dimen.operator_top_margin);
                int screenHeightPixels = getContext().getResources().getDisplayMetrics().heightPixels;
                // if content of hamburger menu is bigger than screen; scroll content
                if (screenHeightPixels < headerView.getHeight() + minimumOperatorMargin) {
                  headerView.setLayoutParams(
                      new LinearLayout.LayoutParams(
                          LinearLayout.LayoutParams.MATCH_PARENT,
                          LinearLayout.LayoutParams.MATCH_PARENT));
                  View operator = headerView.findViewById(R.id.operator_label);
                  android.view.ViewGroup.LayoutParams params = operator.getLayoutParams();
                  params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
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
      String appVersion = getContext().getString(R.string.app_version, Utils.getVersion(getContext()));
      String appVersionText = appVersion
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
      String buildDate = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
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
    hdssIndexCases = headerView.findViewById(R.id.btn_hdss_index_cases);
    hdsshouseholdIndexCases = headerView.findViewById(R.id.btn_hdss_household_index_cases);

    TextView offlineMapTextView = headerView.findViewById(R.id.btn_navMenu_offline_maps);

    TextView summaryFormsTextView = headerView.findViewById(R.id.btn_navMenu_summaryForms);

    operationalAreaTextView.setOnClickListener(this);

    planTextView.setOnClickListener(this);

    dashboardLink = headerView.findViewById(R.id.btn_link_dashboard);

    if (getBuildCountry() == Country.ZAMBIA
        || getBuildCountry() == Country.SENEGAL
        || getBuildCountry() == Country.SENEGAL_EN
        || getBuildCountry() == Country.NIGERIA
        || getBuildCountry() == Country.MALI
        || getBuildCountry() == Country.GDRS
        || getBuildCountry() == Country.UW
        || getBuildCountry() == Country.VL_ZM) { // Enable P2P sync and other forms

      if (getBuildCountry() != Country.MALI) {
        p2pSyncTextView.setVisibility(View.VISIBLE);
        p2pSyncTextView.setOnClickListener(this);
        updateP2pSyncButtonState();
      }

      if (getBuildCountry() != Country.UW && getBuildCountry() != Country.VL_ZM) {
        summaryFormsTextView.setVisibility(View.VISIBLE);
        summaryFormsTextView.setOnClickListener(this);
      }

      if (getBuildCountry() != Country.NIGERIA && getBuildCountry() != Country.UW) {
        // Nigeria build currently does not have support for filled forms
        TextView filledForms = headerView.findViewById(R.id.btn_navMenu_filled_forms);
        filledForms.setVisibility(View.VISIBLE);
        filledForms.setOnClickListener(this);
      }
      if (getBuildCountry() == Country.GDRS) {
        hdssIndexCases.setVisibility(View.VISIBLE);
        hdssIndexCases.setOnClickListener(this);
        hdsshouseholdIndexCases.setVisibility(View.VISIBLE);
        hdsshouseholdIndexCases.setOnClickListener(this);
      }

    } else if (getBuildCountry() == Country.KENYA
        || getBuildCountry() == Country.RWANDA
        || getBuildCountry() == Country.RWANDA_EN
        || getBuildCountry() == Country.GDRS) {
      summaryFormsTextView.setVisibility(View.VISIBLE);
      summaryFormsTextView.setOnClickListener(this);

      TextView filledForms = headerView.findViewById(R.id.btn_navMenu_filled_forms);
      filledForms.setVisibility(View.VISIBLE);
      filledForms.setOnClickListener(this);

      dashboardLink.setVisibility(View.VISIBLE);
      dashboardLink.setOnClickListener(this);
    }

    if (getBuildCountry() != Country.MALI) {
      offlineMapTextView.setVisibility(View.VISIBLE);
      offlineMapTextView.setOnClickListener(this);
    }

    headerView.findViewById(R.id.logout_button).setOnClickListener(this);
    headerView.findViewById(R.id.sync_button).setOnClickListener(this);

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
            String currentTimeStamp = new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ENGLISH).format(new Date());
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
    // AlertDialogUtils.displayNotification(getContext(), title, message);
    mDrawerLayout.openDrawer(GravityCompat.START);
    mDrawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_OPEN);
  }

  @Override
  public void unlockNavigationDrawer() {
    if (mDrawerLayout.getDrawerLockMode(GravityCompat.START) == DrawerLayout.LOCK_MODE_LOCKED_OPEN) {
      mDrawerLayout.closeDrawer(GravityCompat.START);
      mDrawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED);
    }
  }

  private static class AreaNode {
    String name;
    ArrayList<String> path; // null for groups, non-null for selectable leaves
    List<AreaNode> children = new ArrayList<>();
    boolean expanded = false;
    int depth;
  }

  private AreaNode parseAreaNode(org.json.JSONObject o, int depth, ArrayList<String> parentPath) {
    String name = o.optString("name", o.optString("label", ""));
    AreaNode n = new AreaNode();
    n.name = name;
    n.depth = depth;
    ArrayList<String> myPath = new ArrayList<>(parentPath);
    if (!name.isEmpty()) {
      myPath.add(name);
    }
    JSONArray kids = o.optJSONArray("nodes");
    if (kids == null || kids.length() == 0) {
      n.path = myPath;
    } else {
      for (int i = 0; i < kids.length(); i++) {
        org.json.JSONObject child = kids.optJSONObject(i);
        if (child != null) {
          n.children.add(parseAreaNode(child, depth + 1, myPath));
        }
      }
    }
    return n;
  }

  private void expandInitialHierarchy(List<AreaNode> nodes, List<String> selectedPath) {
    if (nodes == null || nodes.isEmpty()) return;
    if (nodes.size() == 1 && nodes.get(0).path == null) {
      nodes.get(0).expanded = true;
      expandInitialHierarchy(nodes.get(0).children, selectedPath);
    }
    if (selectedPath != null) {
      for (AreaNode n : nodes) {
        if (n.path == null && selectedPath.contains(n.name)) {
          n.expanded = true;
          expandInitialHierarchy(n.children, selectedPath);
        }
      }
    }
  }

  private void flattenAreaNodes(List<AreaNode> nodes, List<AreaNode> out) {
    for (AreaNode n : nodes) {
      out.add(n);
      if (n.expanded) {
        flattenAreaNodes(n.children, out);
      }
    }
  }

  private int dp(int v) {
    return Math.round(v * getContext().getResources().getDisplayMetrics().density);
  }

  private void showPopupBelow(
      final androidx.appcompat.widget.ListPopupWindow popup,
      final View anchor,
      final int maxHeight) {
    showPopupBelow(popup, anchor, maxHeight, true);
  }

  private void showPopupBelow(
      final androidx.appcompat.widget.ListPopupWindow popup,
      final View anchor,
      final int maxHeight,
      final boolean allowScroll) {
    final int minHeight = dp(160);
    final int bottomMargin = dp(48);
    int screenH = getContext().getResources().getDisplayMetrics().heightPixels;

    int[] loc = new int[2];
    anchor.getLocationOnScreen(loc);
    int spaceBelow = screenH - (loc[1] + anchor.getHeight()) - bottomMargin;

    if (allowScroll && spaceBelow < minHeight) {
      final int need = minHeight - spaceBelow;
      android.view.ViewParent parent = anchor.getParent();
      android.widget.ScrollView sv = null;
      while (parent != null) {
        if (parent instanceof android.widget.ScrollView) {
          sv = (android.widget.ScrollView) parent;
          break;
        }
        parent = parent.getParent();
      }
      if (sv != null) {
        int prevScrollY = sv.getScrollY();
        sv.scrollBy(0, need);
        if (sv.getScrollY() != prevScrollY) {
          anchor.post(() -> showPopupBelow(popup, anchor, maxHeight, false));
          return;
        }
      }
    }

    if (spaceBelow >= dp(120)) {
      popup.setHeight(Math.min(maxHeight, spaceBelow));
    } else {
      popup.setHeight(androidx.appcompat.widget.ListPopupWindow.WRAP_CONTENT);
    }
    popup.show();
  }

  @Override
  public void showOperationalAreaSelector(Pair<String, ArrayList<String>> locationHierarchy) {
    try {
      JSONArray treeArray = new JSONArray(locationHierarchy.first);
      final List<AreaNode> roots = new ArrayList<>();
      for (int i = 0; i < treeArray.length(); i++) {
        org.json.JSONObject obj = treeArray.optJSONObject(i);
        if (obj != null) {
          roots.add(parseAreaNode(obj, 0, new ArrayList<>()));
        }
      }
      if (roots.isEmpty()) {
        return;
      }

      expandInitialHierarchy(roots, locationHierarchy.second);

      final List<AreaNode> visible = new ArrayList<>();
      flattenAreaNodes(roots, visible);

      final androidx.appcompat.widget.ListPopupWindow popup =
          new androidx.appcompat.widget.ListPopupWindow(getContext());

      final android.widget.BaseAdapter adapter = new android.widget.BaseAdapter() {
        @Override
        public int getCount() {
          return visible.size();
        }

        @Override
        public Object getItem(int position) {
          return visible.get(position);
        }

        @Override
        public long getItemId(int position) {
          return position;
        }

        @Override
        public View getView(int position, View convertView, android.view.ViewGroup parent) {
          View v = convertView != null
              ? convertView
              : android.view.LayoutInflater.from(getContext()).inflate(R.layout.item_area_row, parent, false);
          AreaNode n = visible.get(position);
          boolean isGroup = n.path == null;

          TextView text = v.findViewById(R.id.row_text);
          android.widget.ImageView icon = v.findViewById(R.id.row_icon);

          v.setPadding(dp(12 + n.depth * 18), v.getPaddingTop(), v.getPaddingRight(), v.getPaddingBottom());
          text.setText(n.name);

          if (isGroup) {
            text.setTextSize(14f);
            text.setTypeface(null, android.graphics.Typeface.BOLD);
            text.setTextColor(0xFF1B2A38);
            icon.setVisibility(View.VISIBLE);
            icon.setImageResource(R.drawable.ic_chevron);
            icon.setRotation(n.expanded ? 90f : 0f);
            v.setBackgroundColor(n.depth == 0 ? 0xFFF1F5FA : 0x00000000);
          } else {
            text.setTextSize(14f);
            text.setTypeface(null, android.graphics.Typeface.NORMAL);
            text.setTextColor(0xFF212121);
            icon.setVisibility(View.VISIBLE);
            icon.setImageResource(R.drawable.ic_health_center);
            icon.setRotation(0f);
            v.setBackgroundColor(0x00000000);
          }
          return v;
        }
      };

      popup.setAdapter(adapter);
      popup.setAnchorView(operationalAreaTextView);
      popup.setModal(true);
      popup.setBackgroundDrawable(androidx.core.content.ContextCompat.getDrawable(getContext(), R.drawable.bg_popup));
      popup.setInputMethodMode(android.widget.PopupWindow.INPUT_METHOD_NOT_NEEDED);
      if (operationalAreaTextView.getWidth() > 0) {
        popup.setWidth(operationalAreaTextView.getWidth());
      }

      popup.setOnItemClickListener((parent, view, position, id) -> {
        if (position < 0 || position >= visible.size()) return;
        AreaNode n = visible.get(position);
        if (n.path != null) {
          popup.dismiss();
          presenter.onOperationalAreaSelectorClicked(n.path);
        } else {
          n.expanded = !n.expanded;
          visible.clear();
          flattenAreaNodes(roots, visible);
          adapter.notifyDataSetChanged();
        }
      });

      showPopupBelow(popup, operationalAreaTextView, dp(320));
    } catch (JSONException e) {
      Timber.tag("Reveal Exception").w(e);
    }
  }

  @Override
  public void showPlanSelector(List<String> campaigns, String entireTreeString) {
    Optional<PlanDefinition> defaultPlanIdOptional = planDefinitionRepository.findAllPlanDefinitions().stream()
        .findAny();// need to investigate findany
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
      JSONArray plansArray = new JSONArray(entireTreeString);
      List<String> planNames = new ArrayList<>();
      List<String> planIds = new ArrayList<>();
      for (int i = 0; i < plansArray.length(); i++) {
        org.json.JSONObject obj = plansArray.optJSONObject(i);
        if (obj == null) continue;
        String key = obj.optString("key", "");
        String name = obj.optString("name", "");
        if (!key.isEmpty() && !name.isEmpty()) {
          planIds.add(key);
          planNames.add(name);
        }
      }
      if (planNames.isEmpty()) {
        return;
      }

      androidx.appcompat.widget.ListPopupWindow popup = new androidx.appcompat.widget.ListPopupWindow(getContext());
      popup.setAnchorView(planTextView);
      popup.setModal(true);
      popup.setBackgroundDrawable(androidx.core.content.ContextCompat.getDrawable(getContext(), R.drawable.bg_popup));
      if (planTextView.getWidth() > 0) {
        popup.setWidth(planTextView.getWidth());
      }
      popup.setAdapter(new android.widget.ArrayAdapter<>(
          getContext(), android.R.layout.simple_list_item_1, planNames));
      popup.setOnItemClickListener((parent, view, position, id) -> {
        popup.dismiss();
        if (position >= 0 && position < planIds.size()) {
          ArrayList<String> valueList = new ArrayList<>();
          valueList.add(planIds.get(position));
          ArrayList<String> nameList = new ArrayList<>();
          nameList.add(planNames.get(position));
          presenter.onPlanSelectorClicked(valueList, nameList);
        }
      });
      showPopupBelow(popup, planTextView, dp(240));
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
    if (v.getId() == R.id.operational_area_selector)
      presenter.onShowOperationalAreaSelector();
    else if (v.getId() == R.id.plan_selector)
      presenter.onShowPlanSelector();
    else if (v.getId() == R.id.logout_button)
      RevealApplication.getInstance().logoutCurrentUser();
    else if (v.getId() == R.id.btn_navMenu_p2pSyncBtn)
      startP2PActivity();
    else if (v.getId() == R.id.btn_hdss_index_cases)
      startIndexCaseActivity();
    else if (v.getId() == R.id.btn_hdss_household_index_cases) {
      startHouseholdIndexCaseActivity();
    } else if (v.getId() == R.id.btn_navMenu_summaryForms) {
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
    } else if (v.getId() == R.id.btn_navMenu_offline_maps)
      presenter.onShowOfflineMaps();
    else if (v.getId() == R.id.btn_navMenu_filled_forms)
      presenter.onShowFilledForms();
    // else if (v.getId() == R.id.sync_button) {
    // resetProgressIndicators();
    // toggleProgressBarView(true);
    // org.smartregister.reveal.util.Utils.startImmediateSync();
    // closeDrawerLayout();
    // }
    else if (v.getId() == R.id.sync_button) {
      Context context = getContext();

      // Check the concurrency guard directly using AllSharedPreferences
      AllSharedPreferences allSharedPreferences = CoreLibrary.getInstance().context().allSharedPreferences();
      if (allSharedPreferences.fetchIsSyncInProgress()) {
        Toast.makeText(context, "Sync is already in progress", Toast.LENGTH_SHORT).show();
      } else {
        // Reset stale 100% flags and show animated sync progress
        resetProgressIndicators();
        toggleProgressBarView(true);

        org.smartregister.reveal.util.Utils.startImmediateSync();
        closeDrawerLayout();
      }
    } else if (v.getId() == R.id.btn_link_dashboard) {
      String dashboardURL = getBaseUrl().replace("api", "reveal");
      getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(dashboardURL)));
    }
  }

  @Override
  public BaseDrawerContract.Presenter getPresenter() {
    return presenter;
  }

  @Override
  public void onResume() {
    presenter.onViewResumed();
    updateP2pSyncButtonState();
  }

  private boolean isServerSyncInProgress() {
    boolean inProgress = RevealApplication.getInstance().getContext().allSharedPreferences().fetchIsSyncInProgress();
    ProgressBar progressBar = this.activity.getActivity() != null
        ? this.activity.getActivity().findViewById(R.id.sync_progress_bar)
        : null;
    boolean barVisible = progressBar != null && progressBar.getVisibility() == View.VISIBLE;
    int totalSyncProgress = SyncUtils.getTotalSyncProgress();
    return inProgress || barVisible || totalSyncProgress < 100;
  }

  private void updateP2pSyncButtonState() {
    if (p2pSyncTextView == null) return;
    p2pSyncTextView.setAlpha(isServerSyncInProgress() ? 0.45f : 1.0f);
  }

  private void startP2PActivity() {
    if (isServerSyncInProgress()) {
      Toast.makeText(getContext(), "Please wait, let sync complete", Toast.LENGTH_SHORT).show();
      return;
    }
    getContext().startActivity(new Intent(getContext(), P2pTransportSelectActivity.class));
  }

  private void startIndexCaseActivity() {
    getContext().startActivity(new Intent(getContext(), OutstandingIndexCaseActivity.class));
  }

  private void startHouseholdIndexCaseActivity() {
    getContext()
        .startActivity(new Intent(getContext(), OutstandingIndexCaseHouseholdActivity.class));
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
    if (progressBar == null || syncBadge == null)
      return;
    if (syncing
        && NetworkUtils
            .isNetworkAvailable()) { // only hide the sync button when there is internet connection
      progressBar.setVisibility(View.VISIBLE);
      progressLabel.setVisibility(View.VISIBLE);
      syncButton.setVisibility(View.INVISIBLE);
      syncBadge.setVisibility(View.INVISIBLE);
      setPendingBarsIndeterminate(true);
    } else {
      progressBar.setVisibility(View.INVISIBLE);
      progressLabel.setVisibility(View.INVISIBLE);
      syncButton.setVisibility(View.VISIBLE);
      syncBadge.setVisibility(View.VISIBLE);
      setPendingBarsIndeterminate(false);
    }
    updateP2pSyncButtonState();
  }

  private void setPendingBarsIndeterminate(boolean active) {
    android.app.Activity act = this.activity.getActivity();
    if (act == null) return;
    int[] barIds = new int[]{
        R.id.location_sync_progress_bar,
        R.id.plan_sync_progress_bar,
        R.id.task_sync_progress_bar,
        R.id.event_sync_progress_bar,
        R.id.hdss_sync_progress_bar
    };
    for (int id : barIds) {
      ProgressBar bar = act.findViewById(id);
      if (bar != null) {
        bar.setIndeterminate(active && bar.getProgress() < 100);
      }
    }
  }

  private void resetProgressIndicators() {
    setAllEntityNotSynced();

    ProgressIndicatorView totalProgressIndicatorView = this.activity.getActivity()
        .findViewById(R.id.overall_sync_progress_view);
    TextView locationsSyncLabel = this.activity.getActivity().findViewById(R.id.location_sync_progress_bar_label);
    ProgressBar locationSyncProgressBar = this.activity.getActivity().findViewById(R.id.location_sync_progress_bar);

    TextView taskSyncLabel = this.activity.getActivity().findViewById(R.id.task_sync_progress_bar_label);
    ProgressBar taskSyncProgressBar = this.activity.getActivity().findViewById(R.id.task_sync_progress_bar);

    TextView planSyncLabel = this.activity.getActivity().findViewById(R.id.plan_sync_progress_bar_label);
    ProgressBar planSyncProgressBar = this.activity.getActivity().findViewById(R.id.plan_sync_progress_bar);

    TextView eventSyncLabel = this.activity.getActivity().findViewById(R.id.event_sync_progress_bar_label);
    ProgressBar eventSyncProgressBar = this.activity.getActivity().findViewById(R.id.event_sync_progress_bar);

    if ("TRUE".equals(preferencesUtil.isGdrsPlan())) {

      TextView hdssSyncLabel = this.activity.getActivity().findViewById(R.id.hdss_sync_progress_bar_label);
      ProgressBar hdssSyncProgressBar = this.activity.getActivity().findViewById(R.id.hdss_sync_progress_bar);

      hdssSyncLabel.setText(
          String.format(
              this.activity.getActivity().getResources().getString(R.string.progressBarLabel),
              "HDSS",
              0));
      hdssSyncProgressBar.setProgress(0);
    }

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
