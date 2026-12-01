package org.smartregister.reveal.p2p.util;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import org.smartregister.reveal.application.RevealApplication;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class PermissionUtil {

    private PermissionUtil() {
    }

    public enum Need {
        CAMERA,
        HOTSPOT,
        WIFI_ON,
        BLUETOOTH
    }

    public interface OnPermissionResultCallback {
        void onResult(boolean granted);
    }

    /** Returns the runtime permissions required for the given needs on this Android version. */
    public static String[] required(Need... needs) {
        Set<String> list = new LinkedHashSet<>();
        for (Need n : needs) {
            switch (n) {
                case CAMERA:
                    list.add(Manifest.permission.CAMERA);
                    break;
                case HOTSPOT:
                    if (Build.VERSION.SDK_INT >= 33 && RevealTargetSdkHelper.isTargetingAtLeast(33)) {
                        list.add(Manifest.permission.NEARBY_WIFI_DEVICES);
                    } else {
                        list.add(Manifest.permission.ACCESS_FINE_LOCATION);
                        list.add(Manifest.permission.ACCESS_COARSE_LOCATION);
                    }
                    break;
                case BLUETOOTH:
                    if (Build.VERSION.SDK_INT >= 31) {
                        list.add(Manifest.permission.BLUETOOTH_CONNECT);
                        list.add(Manifest.permission.BLUETOOTH_SCAN);
                        list.add(Manifest.permission.BLUETOOTH_ADVERTISE);
                    } else {
                        list.add(Manifest.permission.ACCESS_FINE_LOCATION);
                        list.add(Manifest.permission.ACCESS_COARSE_LOCATION);
                    }
                    break;
            }
        }
        return list.toArray(new String[0]);
    }

    public static boolean hasAll(Context ctx, String[] perms) {
        for (String perm : perms) {
            if (ContextCompat.checkSelfPermission(ctx, perm) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    public static String[] missing(Context ctx, String[] perms) {
        List<String> missing = new ArrayList<>();
        for (String perm : perms) {
            if (ContextCompat.checkSelfPermission(ctx, perm) != PackageManager.PERMISSION_GRANTED) {
                missing.add(perm);
            }
        }
        return missing.toArray(new String[0]);
    }

    /** True if the user ticked "don't ask again" (or the system blocks the prompt). */
    public static boolean isPermanentlyDenied(Activity activity, String[] perms) {
        for (String perm : missing(activity, perms)) {
            if (!ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)) {
                return true;
            }
        }
        return false;
    }

    public static void openAppSettings(Context ctx) {
        ctx.startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.fromParts("package", ctx.getPackageName(), null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        );
    }

    public static boolean isLocationServicesEnabled(Context ctx) {
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        return lm != null && LocationManagerCompat.isLocationEnabled(lm);
    }

    public static boolean isWifiEnabled(Context ctx) {
        WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        return wm != null && wm.isWifiEnabled();
    }

    private static boolean needsWifiToggle(Need... needs) {
        for (Need n : needs) {
            if (n == Need.WIFI_ON) return true;
        }
        return false;
    }

    private static boolean needsLocationToggle(Need... needs) {
        for (Need n : needs) {
            if (n == Need.HOTSPOT && !(Build.VERSION.SDK_INT >= 33 && RevealTargetSdkHelper.isTargetingAtLeast(33))) {
                return true;
            }
            if (n == Need.BLUETOOTH && Build.VERSION.SDK_INT < 31) {
                return true;
            }
        }
        return false;
    }

    /**
     * Compatible with AppCompat 1.2.0 (does not require androidx.activity 1.2+ ActivityResultContracts).
     * Create ONE instance in your Activity and call request(...) whenever you need permissions.
     */
    public static class Requester {

        private static final String HOOK_TAG = "P2pPermissionHookFragment";

        private final AppCompatActivity activity;
        private String[] pending = new String[0];
        private OnPermissionResultCallback callback = null;

        public Requester(AppCompatActivity activity) {
            this.activity = activity;
        }

        public void request(Need need, OnPermissionResultCallback onResult) {
            requestInternal(new Need[]{need}, onResult);
        }

        public void request(Need[] needs, OnPermissionResultCallback onResult) {
            requestInternal(needs, onResult);
        }

        private void requestInternal(Need[] needs, OnPermissionResultCallback onResult) {
            String[] perms = required(needs);
            if (hasAll(activity, perms)) {
                checkLocationToggleThenFinish(needs, onResult);
                return;
            }
            pending = missing(activity, perms);
            callback = onResult;
            getOrCreateHookFragment().requestPermissionsNow(pending, () -> {
                boolean granted = hasAll(activity, pending);
                if (!granted) {
                    if (isPermanentlyDenied(activity, pending)) {
                        showSettingsDialog();
                    }
                    if (callback != null) {
                        callback.onResult(false);
                    }
                    callback = null;
                    return;
                }
                OnPermissionResultCallback cb = callback;
                callback = null;
                checkLocationToggleThenFinish(needs, cb);
            });
        }

        private void checkLocationToggleThenFinish(Need[] needs, OnPermissionResultCallback onResult) {
            if (needsLocationToggle(needs) && !isLocationServicesEnabled(activity)) {
                new AlertDialog.Builder(activity)
                        .setTitle("Turn On Location")
                        .setMessage("Android requires Location (GPS) to be turned ON to start or join a local Wi-Fi Hotspot.")
                        .setPositiveButton("Open Location Settings", (dialog, which) ->
                                getOrCreateHookFragment().requestLocationEnable(() -> {
                                    if (isLocationServicesEnabled(activity)) {
                                        checkWifiToggleThenFinish(needs, onResult);
                                    } else if (onResult != null) {
                                        onResult.onResult(false);
                                    }
                                }))
                        .setNegativeButton("Cancel", (dialog, which) -> {
                            if (onResult != null) {
                                onResult.onResult(false);
                            }
                        })
                        .show();
                return;
            }
            checkWifiToggleThenFinish(needs, onResult);
        }

        private void checkWifiToggleThenFinish(Need[] needs, OnPermissionResultCallback onResult) {
            if (needsWifiToggle(needs) && !isWifiEnabled(activity)) {
                new AlertDialog.Builder(activity)
                        .setTitle("Turn On Wi-Fi")
                        .setMessage("Wi-Fi must be turned ON to host or join a local Wi-Fi Hotspot.")
                        .setPositiveButton("Turn On Wi-Fi", (dialog, which) ->
                                getOrCreateHookFragment().requestWifiEnable(() -> {
                                    boolean ok = isWifiEnabled(activity);
                                    if (!ok) {
                                        android.widget.Toast.makeText(activity,
                                                "Wi-Fi is still off. Please turn on Wi-Fi to continue.",
                                                android.widget.Toast.LENGTH_LONG).show();
                                    }
                                    if (onResult != null) {
                                        onResult.onResult(ok);
                                    }
                                }))
                        .setNegativeButton("Cancel", (dialog, which) -> {
                            if (onResult != null) {
                                onResult.onResult(false);
                            }
                        })
                        .show();
                return;
            }
            if (onResult != null) {
                onResult.onResult(true);
            }
        }

        private PermissionHookFragment getOrCreateHookFragment() {
            FragmentManager fm = activity.getSupportFragmentManager();
            Fragment existing = fm.findFragmentByTag(HOOK_TAG);
            if (existing instanceof PermissionHookFragment) {
                return (PermissionHookFragment) existing;
            }
            PermissionHookFragment frag = new PermissionHookFragment();
            fm.beginTransaction().add(frag, HOOK_TAG).commitNowAllowingStateLoss();
            return frag;
        }

        private void showSettingsDialog() {
            new AlertDialog.Builder(activity)
                    .setTitle("Permission needed")
                    .setMessage("Please allow the required permissions in Settings to send or receive forms.")
                    .setPositiveButton("Open Settings", (dialog, which) -> openAppSettings(activity))
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    public static class PermissionHookFragment extends Fragment {

        private static final int REQ_CODE = 19401;
        private static final int REQ_LOCATION_CODE = 19402;
        private static final int REQ_WIFI_CODE = 19403;
        private Runnable onResultCallback = null;
        private Runnable onLocationCallback = null;
        private Runnable onWifiCallback = null;

        public void requestPermissionsNow(String[] permissions, Runnable onComplete) {
            onResultCallback = onComplete;
            requestPermissions(permissions, REQ_CODE);
        }

        public void requestLocationEnable(Runnable onComplete) {
            onLocationCallback = onComplete;
            startActivityForResult(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS), REQ_LOCATION_CODE);
        }

        public void requestWifiEnable(Runnable onComplete) {
            onWifiCallback = onComplete;
            Intent intent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? new Intent(Settings.Panel.ACTION_WIFI)
                    : new Intent(Settings.ACTION_WIFI_SETTINGS);
            startActivityForResult(intent, REQ_WIFI_CODE);
        }

        @Override
        public void onRequestPermissionsResult(
                int requestCode,
                @NonNull String[] permissions,
                @NonNull int[] grantResults
        ) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults);
            if (requestCode == REQ_CODE) {
                Runnable cb = onResultCallback;
                onResultCallback = null;
                if (cb != null) {
                    cb.run();
                }
            }
        }

        @Override
        public void onActivityResult(int requestCode, int resultCode, Intent data) {
            super.onActivityResult(requestCode, resultCode, data);
            if (requestCode == REQ_LOCATION_CODE) {
                Runnable cb = onLocationCallback;
                onLocationCallback = null;
                if (cb != null) {
                    cb.run();
                }
            } else if (requestCode == REQ_WIFI_CODE) {
                Runnable cb = onWifiCallback;
                onWifiCallback = null;
                if (cb != null) {
                    cb.run();
                }
            }
        }
    }

    private static final class RevealTargetSdkHelper {
        static boolean isTargetingAtLeast(int sdk) {
            try {
                RevealApplication app = RevealApplication.getInstance();
                return app.getApplicationInfo().targetSdkVersion >= sdk;
            } catch (Exception e) {
                return false;
            }
        }
    }
}
