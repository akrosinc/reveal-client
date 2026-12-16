package org.smartregister.reveal.contract;

import android.location.Location;
import androidx.annotation.StringRes;

import com.mapbox.mapboxsdk.geometry.LatLng;

import org.smartregister.reveal.presenter.ValidateUserLocationPresenter;
import org.smartregister.reveal.util.Utils;

import java.util.Collections;
import java.util.List;

/**
 * Created by samuelgithengi on 2/13/19.
 */
public interface UserLocationContract {


    interface UserLocationPresenter {

        void requestUserLocation();

        void onGetUserLocation(Location location);

        void onGetUserLocationFailed();

        void waitForUserLocation();
    }

    interface UserLocationView {

        Location getUserCurrentLocation();

        void showProgressDialog(@StringRes int title, @StringRes int message);
        void updateProgressDialog(int percentage);
        void hideProgressDialog();

        void requestUserLocation();
    }

    interface UserLocationCallback {

        void onLocationValidated();

        LatLng getTargetCoordinates();

        void requestUserPassword();

        void onGetUserLocation(Location location);

        ValidateUserLocationPresenter getLocationPresenter();

        /**
         * Points to measure the user's distance from; the nearest one counts. Empty (default):
         * measure from {@link #getTargetCoordinates()}. Used for site tasks (the site's points).
         */
        default List<LatLng> getTargetPoints() {
            return Collections.emptyList();
        }

        /** Whether the location check applies to the current target (default: validate_far_structures). */
        default boolean isLocationValidationEnabled() {
            return Utils.validateFarStructures();
        }

        /** Buffer radius in metres for the current target (default: location_buffer_radius_in_metres). */
        default float getLocationBufferInMetres() {
            return Utils.getLocationBuffer();
        }
    }
}
