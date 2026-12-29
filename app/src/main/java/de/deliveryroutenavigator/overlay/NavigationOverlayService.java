package de.deliveryroutenavigator.overlay;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import de.deliveryroutenavigator.DeliveryRouteNavigatorApplication;
import de.deliveryroutenavigator.MainActivity;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.databinding.LayoutNavigationOverlayBinding;
import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.StopRole;

public class NavigationOverlayService extends Service {

    private static final String TAG = NavigationOverlayService.class.getSimpleName();

    private static final String ACTION_SHOW = "de.deliveryroutenavigator.overlay.ACTION_SHOW";
    private static final String ACTION_STOP = "de.deliveryroutenavigator.overlay.ACTION_STOP";

    private static final String EXTRA_STOP_INDEX = "extra_stop_index";
    private static final String EXTRA_STOP_ROLE = "extra_stop_role";
    private static final String EXTRA_STOP_BADGE = "extra_stop_badge";
    private static final String EXTRA_PRIMARY_TITLE = "extra_primary_title";
    private static final String EXTRA_SUBTITLE = "extra_subtitle";

    private static final String NOTIFICATION_CHANNEL_ID = "navigation_overlay_channel";
    private static final int NOTIFICATION_ID = 4201;
    private static final int REQUEST_CODE_OPEN_APP = 1001;
    private static final int REQUEST_CODE_STOP_OVERLAY = 1002;

    private static final int EXPANDED_MAX_WIDTH_DP = 356;
    private static final int COLLAPSED_MAX_WIDTH_DP = 228;
    private static final int EDGE_MARGIN_DP = 8;
    private static final int ESTIMATED_EXPANDED_HEIGHT_DP = 136;
    private static final int ESTIMATED_COLLAPSED_HEIGHT_DP = 76;

    private static volatile boolean running;

    @Nullable
    private WindowManager windowManager;
    @Nullable
    private LayoutNavigationOverlayBinding binding;
    @Nullable
    private WindowManager.LayoutParams windowParams;
    @Nullable
    private NavigationOverlayData currentData;
    private boolean collapsed;
    private boolean viewAttached;

    public static void start(@NonNull final Context context, @NonNull final NavigationOverlayData data) {
        final Intent intent = new Intent(context, NavigationOverlayService.class);
        intent.setAction(ACTION_SHOW);
        intent.putExtra(EXTRA_STOP_INDEX, data.stopIndex());
        intent.putExtra(EXTRA_STOP_ROLE, data.stopRole().name());
        intent.putExtra(EXTRA_STOP_BADGE, data.stopBadge());
        intent.putExtra(EXTRA_PRIMARY_TITLE, data.primaryTitle());
        intent.putExtra(EXTRA_SUBTITLE, data.subtitle());
        ContextCompat.startForegroundService(context.getApplicationContext(), intent);
    }

    public static void stop(@NonNull final Context context) {
        if (!running) {
            return;
        }
        context.getApplicationContext().stopService(new Intent(context, NavigationOverlayService.class));
    }

    @Nullable
    @Override
    public IBinder onBind(final Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(@Nullable final Intent intent, final int flags, final int startId) {
        final String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            stopOverlayAndSelf();
            return START_NOT_STICKY;
        }

        final NavigationOverlayData data = intent != null ? extractData(intent) : null;
        final Notification notification = buildNotification(data);
        startForegroundInternal(notification);

        if (data == null || !NavigationOverlayPermissionHelper.canDrawOverlays(this)) {
            stopOverlayAndSelf();
            return START_NOT_STICKY;
        }

        running = true;
        currentData = data;
        showOrUpdateOverlay(data);
        return START_NOT_STICKY;
    }

    @Override
    public void onConfigurationChanged(@NonNull final Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (!viewAttached || windowManager == null || binding == null || windowParams == null) {
            return;
        }
        final int[] screenSize = getUsableScreenSize();
        final int marginPx = dpToPx(EDGE_MARGIN_DP);
        final int newWidth = collapsed
                ? getCollapsedWidthPx(screenSize[0], marginPx)
                : getExpandedWidthPx(screenSize[0], marginPx);
        final int currentHeight = getOverlayHeightPx();
        final NavigationOverlayPositioner.Point clamped =
                NavigationOverlayPositioner.clamp(
                        windowParams.x,
                        windowParams.y,
                        screenSize[0],
                        screenSize[1],
                        newWidth,
                        currentHeight,
                        marginPx);
        windowParams.width = newWidth;
        windowParams.x = clamped.x();
        windowParams.y = clamped.y();
        updateOverlayLayoutSafely();
    }

    @Override
    public void onDestroy() {
        running = false;
        removeOverlayView();
        super.onDestroy();
    }

    private void startForegroundInternal(@NonNull final Notification notification) {
        final int serviceType =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                        ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                        : 0;
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showOrUpdateOverlay(@NonNull final NavigationOverlayData data) {
        if (windowManager == null) {
            stopOverlayAndSelf();
            return;
        }

        if (binding == null) {
            final Context themedContext = new ContextThemeWrapper(this, R.style.Theme_DeliveryRouteNavigator);
            binding = LayoutNavigationOverlayBinding.inflate(LayoutInflater.from(themedContext));
            setupControls(binding);
        }

        bindData(binding, data);

        if (!viewAttached) {
            collapsed = false;
            applyCollapsedUi(binding, false);
            final int[] screenSize = getUsableScreenSize();
            final int marginPx = dpToPx(EDGE_MARGIN_DP);
            final int initialWidth = getExpandedWidthPx(screenSize[0], marginPx);
            final int estimatedHeight = dpToPx(ESTIMATED_EXPANDED_HEIGHT_DP);
            final NavigationOverlayPositioner.Point initialPoint =
                    NavigationOverlayPositioner.initialPosition(
                            screenSize[0],
                            screenSize[1],
                            initialWidth,
                            estimatedHeight,
                            marginPx);

            windowParams = new WindowManager.LayoutParams(
                    initialWidth,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT);
            windowParams.gravity = Gravity.TOP | Gravity.START;
            windowParams.x = initialPoint.x();
            windowParams.y = initialPoint.y();

            try {
                windowManager.addView(binding.getRoot(), windowParams);
                viewAttached = true;
            } catch (final RuntimeException e) {
                Log.w(TAG, "Unable to attach navigation overlay view", e);
                stopOverlayAndSelf();
            }
        } else if (collapsed) {
            setCollapsed(false);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupControls(@NonNull final LayoutNavigationOverlayBinding viewBinding) {
        viewBinding.btnReturnToApp.setOnClickListener(view -> {
            bringAppToForeground();
            stopOverlayAndSelf();
        });
        viewBinding.btnDelivered.setOnClickListener(view -> handleDeliveryStatusAction(DeliveryStatus.DELIVERED));
        viewBinding.btnFailed.setOnClickListener(view -> handleDeliveryStatusAction(DeliveryStatus.NOT_DELIVERED));
        viewBinding.btnClose.setOnClickListener(view -> stopOverlayAndSelf());
        viewBinding.btnCollapse.setOnClickListener(view -> setCollapsed(true));
        viewBinding.btnExpand.setOnClickListener(view -> setCollapsed(false));

        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        viewBinding.overlayCard.setOnTouchListener(new OverlayDragTouchListener(touchSlop));
    }

    private void bindData(@NonNull final LayoutNavigationOverlayBinding viewBinding,
                          @NonNull final NavigationOverlayData data) {
        viewBinding.tvStopTitle.setText(data.primaryTitle());
        if (data.subtitle().isEmpty()) {
            viewBinding.tvStopSubtitle.setVisibility(View.GONE);
        } else {
            viewBinding.tvStopSubtitle.setText(data.subtitle());
            viewBinding.tvStopSubtitle.setVisibility(View.VISIBLE);
        }

        if (data.stopRole() == StopRole.START) {
            viewBinding.tvStopBadge.setVisibility(View.GONE);
            viewBinding.ivStopBadgeIcon.setImageResource(R.drawable.ic_my_location);
            viewBinding.ivStopBadgeIcon.setVisibility(View.VISIBLE);
        } else if (data.stopRole() == StopRole.END) {
            viewBinding.tvStopBadge.setVisibility(View.GONE);
            viewBinding.ivStopBadgeIcon.setImageResource(R.drawable.ic_flag);
            viewBinding.ivStopBadgeIcon.setVisibility(View.VISIBLE);
        } else {
            viewBinding.ivStopBadgeIcon.setVisibility(View.GONE);
            viewBinding.tvStopBadge.setText(data.stopBadge());
            viewBinding.tvStopBadge.setVisibility(View.VISIBLE);
        }
    }

    private void setCollapsed(final boolean collapse) {
        if (binding == null || windowParams == null || collapsed == collapse) {
            return;
        }
        final int previousWidth = windowParams.width;
        collapsed = collapse;
        applyCollapsedUi(binding, collapse);

        final int[] screenSize = getUsableScreenSize();
        final int marginPx = dpToPx(EDGE_MARGIN_DP);
        final int newWidth = collapse
                ? getCollapsedWidthPx(screenSize[0], marginPx)
                : getExpandedWidthPx(screenSize[0], marginPx);
        final int estimatedHeight = dpToPx(
                collapse ? ESTIMATED_COLLAPSED_HEIGHT_DP : ESTIMATED_EXPANDED_HEIGHT_DP);

        final NavigationOverlayPositioner.Point updated =
                NavigationOverlayPositioner.repositionForWidthChange(
                        windowParams.x,
                        windowParams.y,
                        previousWidth,
                        newWidth,
                        screenSize[0],
                        screenSize[1],
                        estimatedHeight,
                        marginPx);
        windowParams.width = newWidth;
        windowParams.x = updated.x();
        windowParams.y = updated.y();
        updateOverlayLayoutSafely();
    }

    private void applyCollapsedUi(@NonNull final LayoutNavigationOverlayBinding viewBinding,
                                  final boolean isCollapsed) {
        viewBinding.actionsRow.setVisibility(isCollapsed ? View.GONE : View.VISIBLE);
        viewBinding.btnClose.setVisibility(isCollapsed ? View.GONE : View.VISIBLE);
        viewBinding.btnExpand.setVisibility(isCollapsed ? View.VISIBLE : View.GONE);
        viewBinding.overlayCard.setBackgroundResource(
                isCollapsed
                        ? R.drawable.bg_navigation_overlay_collapsed
                        : R.drawable.bg_navigation_overlay_expanded);
    }

    private void handleDeliveryStatusAction(@NonNull final DeliveryStatus status) {
        final NavigationOverlayData data = currentData;
        if (data == null) {
            stopOverlayAndSelf();
            return;
        }
        DeliveryRouteNavigatorApplication
                .getInstance(this)
                .getRouteRepository()
                .updateActiveRouteStopDeliveryStatus(data.stopIndex(), status);

        final String stopLabel = formatStopLabel(data);
        final int toastRes = status == DeliveryStatus.DELIVERED
                ? R.string.overlay_toast_delivered
                : R.string.overlay_toast_not_delivered;
        Toast.makeText(this, getString(toastRes, stopLabel), Toast.LENGTH_SHORT).show();

        bringAppToForeground();
        stopOverlayAndSelf();
    }

    @NonNull
    private String formatStopLabel(@NonNull final NavigationOverlayData data) {
        if (data.stopRole() == StopRole.START) {
            return getString(R.string.overlay_stop_start);
        }
        if (data.stopRole() == StopRole.END) {
            return getString(R.string.overlay_stop_end);
        }
        return getString(R.string.overlay_stop_label, data.stopBadge());
    }

    private void bringAppToForeground() {
        final Intent intent = createOpenAppIntent();
        try {
            startActivity(intent);
        } catch (final RuntimeException e) {
            Log.w(TAG, "Unable to return to MainActivity from overlay", e);
        }
    }

    @NonNull
    private Intent createOpenAppIntent() {
        final Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return intent;
    }

    private void stopOverlayAndSelf() {
        running = false;
        removeOverlayView();
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void removeOverlayView() {
        if (viewAttached && windowManager != null && binding != null) {
            try {
                windowManager.removeView(binding.getRoot());
            } catch (final RuntimeException e) {
                Log.w(TAG, "Unable to remove navigation overlay view", e);
            }
        }
        viewAttached = false;
        binding = null;
        windowParams = null;
    }

    private void updateOverlayLayoutSafely() {
        if (!viewAttached || windowManager == null || binding == null || windowParams == null) {
            return;
        }
        try {
            windowManager.updateViewLayout(binding.getRoot(), windowParams);
        } catch (final RuntimeException e) {
            Log.w(TAG, "Unable to update navigation overlay layout", e);
        }
    }

    private int getExpandedWidthPx(final int screenWidthPx, final int marginPx) {
        return Math.max(1, Math.min(screenWidthPx - 2 * marginPx, dpToPx(EXPANDED_MAX_WIDTH_DP)));
    }

    private int getCollapsedWidthPx(final int screenWidthPx, final int marginPx) {
        return Math.max(1, Math.min(screenWidthPx - 2 * marginPx, dpToPx(COLLAPSED_MAX_WIDTH_DP)));
    }

    private int getOverlayHeightPx() {
        if (binding != null && binding.getRoot().getHeight() > 0) {
            return binding.getRoot().getHeight();
        }
        return dpToPx(collapsed ? ESTIMATED_COLLAPSED_HEIGHT_DP : ESTIMATED_EXPANDED_HEIGHT_DP);
    }

    @NonNull
    private int[] getUsableScreenSize() {
        if (windowManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            final WindowMetrics metrics = windowManager.getCurrentWindowMetrics();
            final Rect bounds = metrics.getBounds();
            final Insets systemBars = metrics.getWindowInsets()
                    .getInsetsIgnoringVisibility(WindowInsets.Type.systemBars());
            final int width = Math.max(1, bounds.width() - systemBars.left - systemBars.right);
            final int height = Math.max(1, bounds.height() - systemBars.top - systemBars.bottom);
            return new int[]{width, height};
        }
        final DisplayMetrics displayMetrics = getResources().getDisplayMetrics();
        return new int[]{
                Math.max(1, displayMetrics.widthPixels),
                Math.max(1, displayMetrics.heightPixels)
        };
    }

    private int dpToPx(final int dp) {
        return PixelConverter.of(getResources().getDisplayMetrics()).dpToPx(dp);
    }

    private void createNotificationChannel() {
        final NotificationManager notificationManager = getSystemService(NotificationManager.class);
        if (notificationManager == null) {
            return;
        }
        final NotificationChannel channel = new NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                getString(R.string.overlay_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.overlay_notification_channel_description));
        channel.setShowBadge(false);
        notificationManager.createNotificationChannel(channel);
    }

    @NonNull
    private Notification buildNotification(@Nullable final NavigationOverlayData data) {
        final PendingIntent openAppPendingIntent = PendingIntent.getActivity(
                this,
                REQUEST_CODE_OPEN_APP,
                createOpenAppIntent(),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        final Intent stopIntent = new Intent(this, NavigationOverlayService.class);
        stopIntent.setAction(ACTION_STOP);
        final PendingIntent stopPendingIntent = PendingIntent.getService(
                this,
                REQUEST_CODE_STOP_OVERLAY,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        final String title = data != null && !data.primaryTitle().isEmpty()
                ? getString(R.string.overlay_notification_title, data.primaryTitle())
                : getString(R.string.overlay_notification_title_generic);

        return new NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_navigation)
                .setContentTitle(title)
                .setContentText(getString(R.string.overlay_notification_text))
                .setContentIntent(openAppPendingIntent)
                .setOngoing(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .addAction(
                        R.drawable.ic_close_small,
                        getString(R.string.overlay_notification_action_close),
                        stopPendingIntent)
                .build();
    }

    @Nullable
    private static NavigationOverlayData extractData(@NonNull final Intent intent) {
        final int stopIndex = intent.getIntExtra(EXTRA_STOP_INDEX, -1);
        if (stopIndex < 0) {
            return null;
        }
        final String roleName = intent.getStringExtra(EXTRA_STOP_ROLE);
        final StopRole stopRole = parseStopRole(roleName);
        final String badge = intent.getStringExtra(EXTRA_STOP_BADGE);
        final String title = intent.getStringExtra(EXTRA_PRIMARY_TITLE);
        final String subtitle = intent.getStringExtra(EXTRA_SUBTITLE);
        return new NavigationOverlayData(
                stopIndex,
                stopRole,
                badge != null ? badge : "",
                title != null ? title : "",
                subtitle != null ? subtitle : "");
    }

    @NonNull
    private static StopRole parseStopRole(@Nullable final String roleName) {
        if (roleName == null) {
            return StopRole.STOP;
        }
        try {
            return StopRole.valueOf(roleName);
        } catch (final IllegalArgumentException ignored) {
            return StopRole.STOP;
        }
    }

    private final class OverlayDragTouchListener implements View.OnTouchListener {

        private final int touchSlopSquared;
        private float downRawX;
        private float downRawY;
        private int startParamX;
        private int startParamY;
        private boolean dragging;

        OverlayDragTouchListener(final int touchSlop) {
            this.touchSlopSquared = touchSlop * touchSlop;
        }

        @Override
        public boolean onTouch(final View view, final MotionEvent event) {
            if (windowParams == null) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> {
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    startParamX = windowParams.x;
                    startParamY = windowParams.y;
                    dragging = false;
                    return true;
                }
                case MotionEvent.ACTION_MOVE -> {
                    final float dx = event.getRawX() - downRawX;
                    final float dy = event.getRawY() - downRawY;
                    if (!dragging && ((dx * dx) + (dy * dy)) > touchSlopSquared) {
                        dragging = true;
                    }
                    if (dragging) {
                        final int[] screenSize = getUsableScreenSize();
                        final int marginPx = dpToPx(EDGE_MARGIN_DP);
                        final NavigationOverlayPositioner.Point clamped =
                                NavigationOverlayPositioner.clamp(
                                        Math.round(startParamX + dx),
                                        Math.round(startParamY + dy),
                                        screenSize[0],
                                        screenSize[1],
                                        windowParams.width,
                                        getOverlayHeightPx(),
                                        marginPx);
                        windowParams.x = clamped.x();
                        windowParams.y = clamped.y();
                        updateOverlayLayoutSafely();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP -> {
                    if (!dragging && collapsed) {
                        view.performClick();
                        setCollapsed(false);
                    }
                    dragging = false;
                    return true;
                }
                case MotionEvent.ACTION_CANCEL -> {
                    dragging = false;
                    return true;
                }
                default -> {
                    return false;
                }
            }
        }
    }
}
