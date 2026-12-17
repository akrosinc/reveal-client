package org.smartregister.reveal.presenter;

import android.location.Location;
import android.os.SystemClock;

import com.mapbox.mapboxsdk.geometry.LatLng;

import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.reveal.R;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.contract.UserLocationContract;
import org.smartregister.reveal.contract.UserLocationContract.UserLocationCallback;
import org.smartregister.reveal.contract.UserLocationContract.UserLocationView;
import org.smartregister.reveal.util.AppExecutors;
import org.smartregister.reveal.util.Utils;

import java.util.List;
import java.util.Timer;
import java.util.TimerTask;

import timber.log.Timber;

import static org.smartregister.reveal.util.Utils.isLitePlan;
import static org.smartregister.reveal.util.Utils.logAdminPassRequiredEvent;
import static org.smartregister.reveal.util.Utils.validateFarStructures;

;

/**
 * Created by samuelgithengi on 2/13/19.
 */
public class ValidateUserLocationPresenter implements UserLocationContract.UserLocationPresenter {

    private UserLocationView locationView;

    private UserLocationCallback callback;

    private long resolutionStarted;

    private AppExecutors appExecutors;
    private AllSharedPreferences sharedPreferences;
    protected ValidateUserLocationPresenter(UserLocationView locationView, UserLocationCallback callback) {
        this.locationView = locationView;
        this.callback = callback;
        appExecutors = RevealApplication.getInstance().getAppExecutors();
        sharedPreferences = RevealApplication.getInstance().getContext().allSharedPreferences();
    }

    @Override
    public void requestUserLocation() {
        locationView.requestUserLocation();
    }

    @Override
    public void onGetUserLocation(Location location) {
        locationView.hideProgressDialog();
        LatLng userPosition = new LatLng(location.getLatitude(), location.getLongitude());
        // Distance to the nearest target point (site points for a site task), else to the centre
        // of the selected feature as before.
        double offset = Double.MAX_VALUE;
        List<LatLng> targetPoints = callback.getTargetPoints();
        if (targetPoints != null && !targetPoints.isEmpty()) {
            for (LatLng targetPoint : targetPoints) {
                offset = Math.min(offset, targetPoint.distanceTo(userPosition));
            }
        } else {
            offset = callback.getTargetCoordinates().distanceTo(userPosition);
        }
        boolean validationEnabled = callback.isLocationValidationEnabled();
        boolean passwordRequired = validationEnabled && offset > callback.getLocationBufferInMetres();
        Timber.tag("SiteCheck").d("distance=%.1f m buffer=%s enabled=%s targetPoints=%d passwordRequired=%s",
                offset, callback.getLocationBufferInMetres(), validationEnabled,
                targetPoints == null ? 0 : targetPoints.size(), passwordRequired);
        appExecutors.diskIO().execute(() -> logAdminPassRequiredEvent(location, passwordRequired));
        if (passwordRequired) {
            callback.requestUserPassword();
        } else {
            callback.onLocationValidated();
        }
    }

    @Override
    public void onGetUserLocationFailed() {
        locationView.hideProgressDialog();
        if (callback.isLocationValidationEnabled()) {
            callback.requestUserPassword();
        }
    }

    @Override
    public void waitForUserLocation() {
        resolutionStarted = SystemClock.elapsedRealtime();
        waitForUserLocation(0);
    }


    private void waitForUserLocation(long elapsedTimeInMillis) {
        Location location = locationView.getUserCurrentLocation();
        Timber.d("user location: " + location);
        if (location == null) {
            if (elapsedTimeInMillis / 1000 >= Utils.getResolveLocationTimeoutInSeconds()) {
                appExecutors.mainThread().execute(() -> onGetUserLocationFailed());
            } else {
                if (elapsedTimeInMillis == 0) {//first try running in main thread ; show progress dialog.
                    locationView.showProgressDialog(R.string.narrowing_location_title, R.string.narrowing_location_message);
                }
                new Timer().schedule(new TimerTask() {
                    @Override
                    public void run() {
                        waitForUserLocation(SystemClock.elapsedRealtime() - resolutionStarted);
                    }
                }, 2000);
            }
        } else {
            appExecutors.mainThread().execute(() -> onGetUserLocation(location));

        }
    }
}
