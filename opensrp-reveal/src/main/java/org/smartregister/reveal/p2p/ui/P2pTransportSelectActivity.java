package org.smartregister.reveal.p2p.ui;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import org.smartregister.reveal.R;
import org.smartregister.reveal.p2p.transport.ConnectionHolder;
import org.smartregister.reveal.p2p.util.PermissionUtil;
import org.smartregister.reveal.p2p.util.PermissionUtil.Need;

import java.util.Arrays;
import java.util.List;

public class P2pTransportSelectActivity extends AppCompatActivity {

    private PermissionUtil.Requester permissionRequester;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_p2p_transport_select);

        permissionRequester = new PermissionUtil.Requester(this);

        findViewById(R.id.btnBackTransportSelect).setOnClickListener(v -> finish());

        findViewById(R.id.btnMyForms).setOnClickListener(v ->
                startActivity(new Intent(this, P2pMyFormsActivity.class))
        );

        findViewById(R.id.btnHotspotShowQr).setOnClickListener(v ->
                permissionRequester.request(Need.HOTSPOT, granted -> {
                    if (granted) {
                        showHostTransferModeDialog(ConnectActivity.HOTSPOT_HOST);
                    }
                })
        );

        findViewById(R.id.btnHotspotScanQr).setOnClickListener(v ->
                permissionRequester.request(new Need[]{Need.HOTSPOT, Need.CAMERA, Need.WIFI_ON}, granted -> {
                    if (granted) {
                        ConnectionHolder.syncDirection = ConnectionHolder.SyncDirection.TWO_WAY;
                        startActivity(new Intent(this, ConnectActivity.class)
                                .putExtra(ConnectActivity.EXTRA_MODE, ConnectActivity.HOTSPOT_JOIN));
                    }
                })
        );

        findViewById(R.id.btnHotspotTutorial).setOnClickListener(v -> showTutorialBottomSheet(TUTORIAL_SLIDES));

        findViewById(R.id.btnBtShowQr).setOnClickListener(v ->
                permissionRequester.request(Need.BLUETOOTH, granted -> {
                    if (granted) {
                        showHostTransferModeDialog(ConnectActivity.BT_HOST);
                    }
                })
        );

        findViewById(R.id.btnBtScanQr).setOnClickListener(v ->
                permissionRequester.request(new Need[]{Need.BLUETOOTH, Need.CAMERA}, granted -> {
                    if (granted) {
                        ConnectionHolder.syncDirection = ConnectionHolder.SyncDirection.TWO_WAY;
                        startActivity(new Intent(this, ConnectActivity.class)
                                .putExtra(ConnectActivity.EXTRA_MODE, ConnectActivity.BT_JOIN));
                    }
                })
        );

        findViewById(R.id.btnBtManual).setOnClickListener(v ->
                permissionRequester.request(Need.BLUETOOTH, granted -> {
                    if (granted) {
                        ConnectionHolder.syncDirection = ConnectionHolder.SyncDirection.TWO_WAY;
                        startActivity(new Intent(this, ConnectActivity.class)
                                .putExtra(ConnectActivity.EXTRA_MODE, ConnectActivity.BT_MANUAL));
                    }
                })
        );

        findViewById(R.id.btnBluetoothTutorial).setOnClickListener(v ->
                showTutorialBottomSheet(BLUETOOTH_TUTORIAL_SLIDES)
        );
    }

    private void showHostTransferModeDialog(String connectMode) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_p2p_transfer_mode, null);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        float density = getResources().getDisplayMetrics().density;
        GradientDrawable twoWayBg = new GradientDrawable();
        twoWayBg.setColor(Color.parseColor("#F4F8FF"));
        twoWayBg.setCornerRadius(14 * density);
        twoWayBg.setStroke((int) (1.5f * density), Color.parseColor("#2563EB"));
        dialogView.findViewById(R.id.innerModeTwoWay).setBackground(twoWayBg);

        GradientDrawable oneWayBg = new GradientDrawable();
        oneWayBg.setColor(Color.parseColor("#F8FAFC"));
        oneWayBg.setCornerRadius(14 * density);
        oneWayBg.setStroke((int) (1.2f * density), Color.parseColor("#CBD5E1"));
        dialogView.findViewById(R.id.innerModeOneWaySend).setBackground(oneWayBg);

        dialogView.findViewById(R.id.cardModeTwoWay).setOnClickListener(v -> {
            dialog.dismiss();
            startActivity(new Intent(this, ConnectActivity.class)
                    .putExtra(ConnectActivity.EXTRA_MODE, connectMode)
                    .putExtra(ConnectActivity.EXTRA_SYNC_DIRECTION, "two_way"));
        });

        dialogView.findViewById(R.id.cardModeOneWaySend).setOnClickListener(v -> {
            dialog.dismiss();
            startActivity(new Intent(this, ConnectActivity.class)
                    .putExtra(ConnectActivity.EXTRA_MODE, connectMode)
                    .putExtra(ConnectActivity.EXTRA_SYNC_DIRECTION, "one_way_send"));
        });

        dialogView.findViewById(R.id.btnModeCancel).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    // Static tutorial slides — replace imageResId and text with your own screenshots/copy.
    private static final List<TutorialSlide> TUTORIAL_SLIDES = Arrays.asList(
            new TutorialSlide(
                    R.drawable.ic_tutorial_bt_1,
                    "On the first phone, tap \"Start hotspot and show QR"
            ),    new TutorialSlide(
                    R.drawable.ic_tutorial_direction,
                    "On the first phone, tap \"Choose 2-Way to sync both phones, or 1-Way to send only."
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_qr,
                    "On the first phone, tap \"Keep this QR code screen open on the first phone to connect."
            ),

            new TutorialSlide(
                    R.drawable.ic_tutorial_scan_wifi,
                    "On the second phone, tap \"Scan QR to join"
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_scan,
                    "\"Point the camera at the QR code on the first phone to connect."
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_syncing,
                    "Syncing in progress — keep both phones close until it finishes."
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_sync_complete,
                    "Sync complete! Review the summary dialog and tap OK to finish."
            )
    );

    // Static Bluetooth tutorial slides — replace imageResId and text with your own screenshots/copy.
    private static final List<TutorialSlide> BLUETOOTH_TUTORIAL_SLIDES = Arrays.asList(
            new TutorialSlide(
                    R.drawable.ic_tutorial_bt_1,
                    "Under Bluetooth on the first phone, tap Wait for connection and show QR."
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_direction,
                    "Choose 2-Way to sync both phones, or 1-Way to send only."
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_qr,
                    "Keep this QR code screen open on the first phone to connect."
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_scanbt_1,
                    "On the second phone, tap Scan QR to connect or select Bluetooth device manually."
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_scan,
                    "If using QR, point the camera at the QR code on the first phone to connect."
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_bt_manual,
                    "Under Bluetooth on the second phone, tap No QR? Select Bluetooth device manually."
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_bt_manualslct,
                    "Select the first phone from the Bluetooth device list to connect."
            ),

            new TutorialSlide(
                    R.drawable.ic_tutorial_syncing,
                    "Syncing in progress over Bluetooth — keep both phones close until it finishes."
            ),
            new TutorialSlide(
                    R.drawable.ic_tutorial_sync_complete,
                    "Sync complete! Review the summary dialog and tap OK to finish."
            )
    );

    private void showTutorialBottomSheet(List<TutorialSlide> slides) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_p2p_tutorial, null);
        sheet.setContentView(view);

        sheet.setOnShowListener(d -> {
            View bottomSheet = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                bottomSheet.setBackgroundColor(Color.TRANSPARENT);
                BottomSheetBehavior.from(bottomSheet).setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        });

        RecyclerView rv = view.findViewById(R.id.rvTutorialSlides);
        TextView tvCounter = view.findViewById(R.id.tvTutorialCounter);
        LinearLayout dotsContainer = view.findViewById(R.id.tutorialDotsContainer);
        MaterialButton btnNext = view.findViewById(R.id.btnTutorialNext);
        view.findViewById(R.id.btnTutorialClose).setOnClickListener(v -> sheet.dismiss());

        LinearLayoutManager lm = new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false);
        rv.setLayoutManager(lm);
        rv.setAdapter(new TutorialAdapter(slides));
        PagerSnapHelper snapHelper = new PagerSnapHelper();
        snapHelper.attachToRecyclerView(rv);

        int total = slides.size();
        final int[] currentPos = new int[]{0};

        setupTutorialDots(dotsContainer, total);

        Runnable updateIndicators = () -> {
            int pos = currentPos[0];
            tvCounter.setText((pos + 1) + " / " + total);
            btnNext.setText(pos >= total - 1 ? "Done" : "Next");
            updateTutorialDots(dotsContainer, pos);
        };
        updateIndicators.run();

        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                int rvWidth = recyclerView.getWidth();
                if (rvWidth <= 0) return;
                float rvCenter = rvWidth / 2f;
                for (int i = 0; i < lm.getChildCount(); i++) {
                    View child = lm.getChildAt(i);
                    if (child == null) continue;
                    float childCenter = (child.getLeft() + child.getRight()) / 2f;
                    float dist = Math.min(1f, Math.abs(rvCenter - childCenter) / rvWidth);
                    float scale = 1f - 0.06f * dist;
                    float alpha = 1f - 0.45f * dist;
                    child.setScaleX(scale);
                    child.setScaleY(scale);
                    child.setAlpha(alpha);
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    View snapped = snapHelper.findSnapView(lm);
                    if (snapped != null) {
                        int snappedPos = lm.getPosition(snapped);
                        if (snappedPos != currentPos[0]) {
                            currentPos[0] = snappedPos;
                            updateIndicators.run();
                        }
                    }
                }
            }
        });

        btnNext.setOnClickListener(v -> {
            if (currentPos[0] < total - 1) {
                currentPos[0]++;
                LinearSmoothScroller smoothScroller = new LinearSmoothScroller(this) {
                    @Override
                    protected float calculateSpeedPerPixel(DisplayMetrics displayMetrics) {
                        return 75f / displayMetrics.densityDpi;
                    }
                };
                smoothScroller.setTargetPosition(currentPos[0]);
                lm.startSmoothScroll(smoothScroller);
                updateIndicators.run();
            } else {
                sheet.dismiss();
            }
        });

        sheet.show();
    }

    private void setupTutorialDots(LinearLayout dotsContainer, int count) {
        dotsContainer.removeAllViews();
        int size = dpToPx(8);
        int margin = dpToPx(3);
        for (int i = 0; i < count; i++) {
            View dot = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginStart(margin);
            lp.setMarginEnd(margin);
            dot.setLayoutParams(lp);
            dot.setBackgroundResource(R.drawable.bg_dot_inactive);
            dotsContainer.addView(dot);
        }
    }

    private void updateTutorialDots(LinearLayout dotsContainer, int selected) {
        DecelerateInterpolator interpolator = new DecelerateInterpolator();
        for (int i = 0; i < dotsContainer.getChildCount(); i++) {
            View dot = dotsContainer.getChildAt(i);
            boolean active = (i == selected);
            dot.setBackgroundResource(active ? R.drawable.bg_dot_active : R.drawable.bg_dot_inactive);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) dot.getLayoutParams();
            int targetWidth = dpToPx(active ? 24 : 8);
            if (lp.width == targetWidth) continue;
            if (dot.getTag() instanceof ValueAnimator) {
                ((ValueAnimator) dot.getTag()).cancel();
            }
            ValueAnimator animator = ValueAnimator.ofInt(lp.width, targetWidth);
            animator.setDuration(220L);
            animator.setInterpolator(interpolator);
            animator.addUpdateListener(anim -> {
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) dot.getLayoutParams();
                params.width = (int) anim.getAnimatedValue();
                dot.setLayoutParams(params);
            });
            dot.setTag(animator);
            animator.start();
        }
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    /*
    private void updateTutorialDots(LinearLayout container, int activeIndex, int total) {
        container.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        int sizeActive = (int) (18 * density);
        int sizeInactive = (int) (7 * density);
        int height = (int) (7 * density);
        int margin = (int) (4 * density);
        for (int i = 0; i < total; i++) {
            View dot = new View(this);
            boolean active = (i == activeIndex);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(active ? sizeActive : sizeInactive, height);
            lp.setMargins(0, 0, margin, 0);
            dot.setLayoutParams(lp);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(height / 2f);
            bg.setColor(active ? Color.parseColor("#1D4ED8") : Color.parseColor("#CBD5E1"));
            dot.setBackground(bg);
            container.addView(dot);
        }
    }
    */

    private static final class TutorialSlide {
        @DrawableRes
        final int imageResId;
        final String text;

        TutorialSlide(@DrawableRes int imageResId, String text) {
            this.imageResId = imageResId;
            this.text = text;
        }
    }

    private static final class TutorialAdapter extends RecyclerView.Adapter<TutorialAdapter.SlideVH> {
        private final List<TutorialSlide> slides;

        TutorialAdapter(List<TutorialSlide> slides) {
            this.slides = slides;
        }

        @NonNull
        @Override
        public SlideVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View item = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_p2p_tutorial_slide, parent, false);
            return new SlideVH(item);
        }

        @Override
        public void onBindViewHolder(@NonNull SlideVH holder, int position) {
            TutorialSlide slide = slides.get(position);
            holder.ivImage.setImageResource(slide.imageResId);
            holder.tvText.setText(slide.text);
        }

        @Override
        public int getItemCount() {
            return slides.size();
        }

        static final class SlideVH extends RecyclerView.ViewHolder {
            final ImageView ivImage;
            final TextView tvText;

            SlideVH(@NonNull View itemView) {
                super(itemView);
                ivImage = itemView.findViewById(R.id.ivTutorialImage);
                tvText = itemView.findViewById(R.id.tvTutorialText);
            }
        }
    }
}
