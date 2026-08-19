/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.internal.telephony.satellite;

import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_HYSTERESIS_SEC_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_DAILY_COUNT_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_MONTHLY_COUNT_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_THROTTLE_HOURS_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_UPSELL_SUPPORTED_BOOL;
import static android.telephony.ServiceState.STATE_IN_SERVICE;
import static android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID;
import static android.telephony.TelephonyManager.EXTRA_SUBSCRIPTION_ID;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.StatusBarManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerExecutor;
import android.os.Looper;
import android.os.Message;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.telephony.CarrierConfigManager;
import android.telephony.CellIdentity;
import android.telephony.CellInfo;
import android.telephony.NetworkScan;
import android.telephony.NetworkScanRequest;
import android.telephony.PersistentLogger;
import android.telephony.ServiceState;
import android.telephony.SubscriptionManager;
import android.telephony.SubscriptionPlan;
import android.telephony.TelephonyManager;
import android.telephony.TelephonyScanManager;
import android.text.TextUtils;
import android.util.Log;

import com.android.internal.R;
import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.os.SomeArgs;
import com.android.internal.telephony.Phone;
import com.android.internal.telephony.PhoneFactory;
import com.android.internal.telephony.flags.FeatureFlags;
import com.android.internal.telephony.util.WorkerThread;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class UpsellNotificationController extends Handler {
    private static final String TAG = "UpsellNotificationController";
    private static UpsellNotificationController sInstance;

    public static final String KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE =
            "persist.telephony.satellite.purchasetestapp";
    public static final String EXTRA_SUB_ID = "sub_id";

    private final Context mContext;
    private final Executor mExecutor;
    private final TelephonyManager mTelephonyManager;
    private final CarrierConfigManager mCarrierConfigManager;
    private final SubscriptionManager mSubscriptionManager;
    private final NotificationManager mNotificationManager;
    private final SatelliteController mSatelliteController;
    private final ConnectivityManager mConnectivityManager;
    private final FeatureFlags mFeatureFlags;
    private final AtomicInteger mActiveDataSubId = new AtomicInteger(INVALID_SUBSCRIPTION_ID);
    private final AtomicBoolean mIsSatelliteUpsellNotificationShowing = new AtomicBoolean(false);
    private final AtomicBoolean mIsWifiConnected = new AtomicBoolean(false);
    private static final double RETRY_BASE_DELAY_SEC = 300.0;
    private static final double RETRY_MULTIPLICATION_FACTOR = 2.0;
    private static final double RETRY_MAX_DELAY_SEC = 3600.0;
    private final AtomicReference<NetworkScan> mActiveNetworkScan = new AtomicReference<>(null);
    private final AtomicBoolean mIsScanning = new AtomicBoolean(false);
    private final AtomicInteger mActiveScanSubId = new AtomicInteger(INVALID_SUBSCRIPTION_ID);
    private final AtomicInteger mScanAttemptCount = new AtomicInteger(0);
    private ConnectivityManager.NetworkCallback mWifiNetworkCallback;
    private final AtomicReference<SatelliteNetworkScanCallback> mActiveNetworkScanCallback =
            new AtomicReference<>(null);

    /** Event definitions */
    private static final int EVENT_SERVICE_STATE_CHANGED = 1;
    private static final int EVENT_ACTIVE_DATA_SUB_CHANGED = 2;
    private static final int EVENT_CARRIER_CONFIG_CHANGED = 3;
    private static final int EVENT_ACTION_UPSELL_CLICKED = 4;
    private static final int EVENT_ACTION_UPSELL_DISMISSED = 5;
    private static final int EVENT_ACTION_UPSELL_SUPPRESSED = 6;
    private static final int EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED = 7;
    private static final int EVENT_SCAN_RETRY_TIMER_EXPIRED = 8;
    private static final int EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED = 9;
    private static final int EVENT_SATELLITE_UPSELL_NOTIFICATION_INIT = 10;
    private static final int EVENT_WIFI_CONNECTIVITY_CHANGED = 11;
    private static final int EVENT_SATELLITE_UPSELL_NOTIFICATION_SHOW = 12;
    private static final int EVENT_SATELLITE_UPSELL_NOTIFICATION_SCAN_COMPLETED = 13;
    private static final int EVENT_SATELLITE_UPSELL_NOTIFICATION_SCAN_ERROR = 14;

    /** Notification constants */
    private static final int NOTIFICATION_ID = SatelliteController.NOTIFICATION_ID;
    private static final String NOTIFICATION_TAG = "SatelliteUpsell";
    private static final String NOTIFICATION_CHANNEL = SatelliteController.NOTIFICATION_CHANNEL;
    private static final String NOTIFICATION_CHANNEL_ID =
            SatelliteController.NOTIFICATION_CHANNEL_ID;

    private static final int DEFAULT_UPSELL_NOTIFICATION_THROTTLE_HOURS = 24;
    private static final int DEFAULT_UPSELL_NOTIFICATION_MAX_DAILY_COUNT = 5;
    private static final int DEFAULT_UPSELL_NOTIFICATION_MAX_MONTHLY_COUNT = 20;

    @Nullable
    private PersistentLogger mPersistentLogger;

    private static final String PREF_KEY_SATELLITE_UPSELL_NOTIFICATION_SUPPRESSED_BY_USER_PREFIX =
            "satellite_upsell_notification_suppressed_by_user_";

    private enum SatelliteUpsellNotificationEligibility {
        ELIGIBLE,
        INELIGIBLE_AIRPLANE_MODE,
        INELIGIBLE_CARRIER_NOT_SUPPORTED,
        INELIGIBLE_ALREADY_HAS_PLAN,
        INELIGIBLE_NO_ENROLLABLE_PLANS,
        INELIGIBLE_CELLULAR_IN_SERVICE,
        INELIGIBLE_WIFI_ON,
        INELIGIBLE_USER_SUPPRESSED,
        INELIGIBLE_THROTTLED,
        INELIGIBLE_INVALID_SUB_ID
    }

    private final java.util.concurrent.atomic
            .AtomicReference<SatelliteUpsellNotificationEligibility> mCurrentEligibilityStatus =
            new java.util.concurrent.atomic.AtomicReference<>(
                    SatelliteUpsellNotificationEligibility.INELIGIBLE_INVALID_SUB_ID);

    /** Intent Actions */
    private static final String ACTION_UPSELL_CLICKED =
            "com.android.internal.telephony.satellite.ACTION_UPSELL_CLICKED";
    private static final String ACTION_UPSELL_DISMISSED =
            "com.android.internal.telephony.satellite.ACTION_UPSELL_DISMISSED";
    private static final String ACTION_UPSELL_SUPPRESSED =
            "com.android.internal.telephony.satellite.ACTION_UPSELL_SUPPRESSED";
    private static final String EXTRA_IS_SUPPRESSED = "is_suppressed";

    /** Map for holding carrier configs per subscription, Key: subId, Value: PersistableBundle. */
    private final Map<Integer, PersistableBundle> mCarrierConfigMap = new ConcurrentHashMap<>();

    private final Map<Integer, NotificationHistory> mNotificationHistoryMap =
            new ConcurrentHashMap<>();

    @VisibleForTesting
    public UpsellNotificationController(Context context, Looper looper, FeatureFlags featureFlags) {
        super(looper);
        mContext = context;
        mExecutor = new HandlerExecutor(this);
        mTelephonyManager = context.getSystemService(TelephonyManager.class);
        mCarrierConfigManager = context.getSystemService(CarrierConfigManager.class);
        mSubscriptionManager = context.getSystemService(SubscriptionManager.class);
        mNotificationManager = context.getSystemService(NotificationManager.class);
        mConnectivityManager = context.getSystemService(ConnectivityManager.class);
        mSatelliteController = SatelliteController.getInstance();
        mFeatureFlags = featureFlags;
        mPersistentLogger = SatelliteServiceUtils.getPersistentLogger(context);
    }

    /** Create and returns the singleton instance for UpsellNotificationController. */
    public static UpsellNotificationController make(Context context, FeatureFlags featureFlags) {
        if (sInstance == null) {
            sInstance = new UpsellNotificationController(
                    context,
                    WorkerThread.get().getLooper(),
                    featureFlags);
            sInstance.sendMessage(
                    sInstance.obtainMessage(EVENT_SATELLITE_UPSELL_NOTIFICATION_INIT));
        }
        return sInstance;
    }

    /** Returns existing instance for UpsellNotificationController. */
    public static UpsellNotificationController getInstance() {
        return sInstance;
    }

    /**
     * Sends a message with an object.
     *
     * @param what Message code.
     * @param obj  Object to send.
     */
    private void sendMessageAsync(int what, Object obj) {
        sendMessage(obtainMessage(what, obj));
    }

    @Override
    public void handleMessage(Message msg) {
        switch (msg.what) {
            case EVENT_SATELLITE_UPSELL_NOTIFICATION_INIT -> {
                logd("EVENT_SATELLITE_UPSELL_NOTIFICATION_INIT");
                init();
            }

            case EVENT_SERVICE_STATE_CHANGED -> {
                logd("EVENT_SERVICE_STATE_CHANGED");
                evaluateSatelliteUpsellNotification();
            }

            case EVENT_ACTIVE_DATA_SUB_CHANGED -> {
                logd("EVENT_ACTIVE_DATA_SUB_CHANGED");
                int newSubId = msg.arg1;
                int oldSubId = mActiveDataSubId.getAndSet(newSubId);
                logd("EVENT_ACTIVE_DATA_SUB_CHANGED: oldSubId=" + oldSubId
                        + ", newSubId=" + newSubId);

                if (oldSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID
                        && oldSubId != newSubId) {
                    plogd("EVENT_ACTIVE_DATA_SUB_CHANGED: DDS swapped. "
                            + "Aborting active scan and cancelling notification for oldSubId="
                            + oldSubId);
                    cancelSatelliteUpsellNotification(oldSubId);
                }
                evaluateSatelliteUpsellNotification();
            }

            case EVENT_CARRIER_CONFIG_CHANGED -> {
                logd("EVENT_CARRIER_CONFIG_CHANGED");
                SomeArgs args = (SomeArgs) msg.obj;
                int slotIndex = (int) args.arg1;
                int subId = (int) args.arg2;
                int carrierId = (int) args.arg3;
                int specificCarrierId = (int) args.arg4;
                try {
                    handleCarrierConfigChanged(slotIndex, subId, carrierId, specificCarrierId);
                } finally {
                    args.recycle();
                }
            }

            case EVENT_ACTION_UPSELL_CLICKED -> {
                Intent targetIntent = msg.obj instanceof Intent ? (Intent) msg.obj : new Intent();
                int subId = msg.arg1;
                logd("EVENT_ACTION_UPSELL_CLICKED: subId=" + subId
                        + ", targetIntent=" + targetIntent);
                handleUpsellClicked(subId, targetIntent);
            }
            case EVENT_ACTION_UPSELL_DISMISSED -> {
                if (msg.obj instanceof Integer) {
                    int subId = (int) msg.obj;
                    logd("EVENT_ACTION_UPSELL_DISMISSED: subId=" + subId);
                    handleUpsellDismissed(subId);
                } else {
                    loge("EVENT_ACTION_UPSELL_DISMISSED: Invalid or null subId object");
                }
            }
            case EVENT_ACTION_UPSELL_SUPPRESSED -> {
                int subId = msg.arg1;
                boolean suppressed = (msg.arg2 != 0);
                logd("EVENT_ACTION_UPSELL_SUPPRESSED: subId=" + subId
                        + ", suppressed=" + suppressed);
                handleUpsellSuppressed(subId, suppressed);
            }

            case EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED -> {
                if (msg.obj instanceof Integer) {
                    int subId = (int) msg.obj;
                    logd("EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED: subId=" + subId);
                    handleEventSatelliteUpsellOosHysteresisTimerExpired(subId);
                } else {
                    loge("EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED: "
                            + "Invalid or null subId object");
                }
            }

            case EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED -> {
                if (msg.obj instanceof Integer) {
                    int subId = (int) msg.obj;
                    logd("EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED: "
                            + "subId=" + subId);
                    handleEventSatelliteUpsellTnRestoredStabilityTimerExpired(subId);
                } else {
                    loge("EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED: "
                            + "Invalid or null subId object");
                }
            }

            case EVENT_WIFI_CONNECTIVITY_CHANGED -> {
                logd("EVENT_WIFI_CONNECTIVITY_CHANGED: connected=" + mIsWifiConnected.get());
                evaluateSatelliteUpsellNotification();
            }

            case EVENT_SATELLITE_UPSELL_NOTIFICATION_SHOW -> {
                int subId = msg.arg1;
                logd("EVENT_SATELLITE_UPSELL_NOTIFICATION_SHOW: subId=" + subId);
                displaySatelliteUpsellNotification(subId);
            }

            case EVENT_SATELLITE_UPSELL_NOTIFICATION_SCAN_COMPLETED -> {
                logd("EVENT_SATELLITE_UPSELL_NOTIFICATION_SCAN_COMPLETED");
                int subId = msg.arg1;
                if (mActiveScanSubId.get() == subId) {
                    // If a matching PLMN is found, onResults() displays the notification and
                    // cancels the scan. Consequently, reaching onComplete() uncanceled
                    // implies no matches were found.
                    handleScanFailureAndScheduleRetry(subId);
                } else {
                    logd("Stale scan completed event ignored for subId=" + subId
                            + ", currentActiveSubId=" + mActiveScanSubId.get());
                }
            }

            case EVENT_SATELLITE_UPSELL_NOTIFICATION_SCAN_ERROR -> {
                int errorCode = msg.arg1;
                int subId = msg.arg2;
                logd("EVENT_SATELLITE_UPSELL_NOTIFICATION_SCAN_ERROR: errorCode=" + errorCode
                        + ", subId=" + subId);
                if (mActiveScanSubId.get() == subId) {
                    if (errorCode == NetworkScan.ERROR_UNSUPPORTED
                            || errorCode == NetworkScan.ERROR_INVALID_SCAN) {
                        plogd("Fatal scan error " + errorCode + ". Aborting retries.");
                        stopSatelliteNetworkScan();
                    } else {
                        handleScanFailureAndScheduleRetry(subId);
                    }
                } else {
                    logd("Stale scan error event ignored for subId=" + subId
                            + ", currentActiveSubId=" + mActiveScanSubId.get());
                }
            }

            case EVENT_SCAN_RETRY_TIMER_EXPIRED -> {
                if (msg.obj instanceof Integer) {
                    int subId = (int) msg.obj;
                    logd("EVENT_SCAN_RETRY_TIMER_EXPIRED: subId=" + subId);
                    handleEventScanRetryTimerExpired(subId);
                } else {
                    loge("EVENT_SCAN_RETRY_TIMER_EXPIRED: Invalid or null subId object");
                }
            }
            default -> loge("Unexpected message: " + msg.what);
        }
    }

    private void init() {
        logd("init()");
        registerForServiceStateChanged();
        registerActiveDataSubIdListener();
        registerCarrierConfigChangeListener();
        registerNotificationInteractionReceiver();
        registerWifiConnectivityCallback();

        // When the phone process crashes and restarts, or during a system reboot,
        // clear orphan upsell notification from previous run.
        if (mNotificationManager != null) {
            logd("init: Cancel orphan upsell notification from previous run");
            mNotificationManager.cancelAsUser(
                    NOTIFICATION_TAG, NOTIFICATION_ID, UserHandle.ALL);
        }
    }

    /** Registers a network callback to monitor Wi-Fi connectivity changes in real-time */
    private void registerWifiConnectivityCallback() {
        if (mConnectivityManager == null) {
            loge("registerWifiConnectivityCallback: ConnectivityManager is null");
            return;
        }

        android.net.NetworkRequest request = new android.net.NetworkRequest.Builder()
                .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                .build();

        mWifiNetworkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull android.net.Network network) {
                mIsWifiConnected.set(true);
                sendMessage(obtainMessage(EVENT_WIFI_CONNECTIVITY_CHANGED));
            }

            @Override
            public void onLost(@NonNull android.net.Network network) {
                mIsWifiConnected.set(false);
                sendMessage(obtainMessage(EVENT_WIFI_CONNECTIVITY_CHANGED));
            }
        };

        mConnectivityManager.registerNetworkCallback(request, mWifiNetworkCallback, this);
        logd("registerWifiConnectivityCallback: registered.");
    }

    /** Registers for service state change monitoring across all Phone objects (slots). */
    private void registerForServiceStateChanged() {
        for (Phone phone : PhoneFactory.getPhones()) {
            phone.registerForServiceStateChanged(this, EVENT_SERVICE_STATE_CHANGED, null);
        }
    }

    /** Monitors changes to the active data subscription. */
    private void registerActiveDataSubIdListener() {
        mSubscriptionManager.addOnSubscriptionsChangedListener(mExecutor,
                new SubscriptionManager.OnSubscriptionsChangedListener() {
                    @Override
                    public void onSubscriptionsChanged() {
                        int subId = SubscriptionManager.getActiveDataSubscriptionId();
                        sendMessage(obtainMessage(EVENT_ACTIVE_DATA_SUB_CHANGED, subId, 0));
                    }
                });
    }

    /** Registers a listener to detect and handle changes in carrier configuration for the subId */
    private void registerCarrierConfigChangeListener() {
        if (mCarrierConfigManager != null) {
            mCarrierConfigManager.registerCarrierConfigChangeListener(mExecutor,
                    (slotIndex, subId, carrierId, specificCarrierId) -> {
                        SomeArgs args = SomeArgs.obtain();
                        args.arg1 = slotIndex;
                        args.arg2 = subId;
                        args.arg3 = carrierId;
                        args.arg4 = specificCarrierId;
                        sendMessageAsync(EVENT_CARRIER_CONFIG_CHANGED, args);
                    }
            );
            logd("CarrierConfigChangeListener registered.");
        }
    }

    /** A broadcast receiver that handles user interactions with the upsell notification */
    private final BroadcastReceiver mNotificationInteractionBroadcastReceiver =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent receivedIntent) {
                    String intentAction = receivedIntent.getAction();
                    if (TextUtils.isEmpty(intentAction)) {
                        loge("Received empty action from the notification");
                        return;
                    }

                    logd("Notification Broadcast received action = " + receivedIntent.getAction());

                    int subId = receivedIntent.getIntExtra(EXTRA_SUBSCRIPTION_ID,
                            INVALID_SUBSCRIPTION_ID);
                    if (subId == INVALID_SUBSCRIPTION_ID) {
                        loge("Received intent with INVALID_SUBSCRIPTION_ID for action: "
                                + intentAction);
                        return;
                    }
                    switch (intentAction) {
                        case ACTION_UPSELL_CLICKED -> {
                            Intent targetIntent = receivedIntent.getParcelableExtra(
                                    "target_intent", Intent.class);
                            sendMessage(obtainMessage(EVENT_ACTION_UPSELL_CLICKED, subId, 0,
                                    targetIntent));
                        }
                        case ACTION_UPSELL_DISMISSED -> sendMessageAsync(
                                EVENT_ACTION_UPSELL_DISMISSED, subId);
                        case ACTION_UPSELL_SUPPRESSED -> {
                            boolean suppressed =
                                    receivedIntent.getBooleanExtra(EXTRA_IS_SUPPRESSED, true);
                            sendMessage(obtainMessage(
                                    EVENT_ACTION_UPSELL_SUPPRESSED, subId, suppressed ? 1 : 0));
                        }
                        default -> plogd("Unknown notification action: " + intentAction);
                    }
                }
            };

    /** Registers the broadcast receiver to listen for notification-related intent actions */
    private void registerNotificationInteractionReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_UPSELL_CLICKED);
        filter.addAction(ACTION_UPSELL_DISMISSED);
        filter.addAction(ACTION_UPSELL_SUPPRESSED);
        mContext.registerReceiver(mNotificationInteractionBroadcastReceiver, filter,
                Context.RECEIVER_NOT_EXPORTED);
        logd("registerNotificationInteractionReceiver registered.");
    }

    /** Loads and caches the upsell-related carrier configuration values for a specific sub id */
    private void loadCarrierConfigsForSubId(int subId) {
        if (mCarrierConfigManager == null) {
            loge("loadCarrierConfigsForSubId: mCarrierConfigManager is null return");
            return;
        }
        try {
            PersistableBundle config = mCarrierConfigManager.getConfigForSubId(subId,
                    KEY_CARRIER_ROAMING_SATELLITE_UPSELL_SUPPORTED_BOOL,
                    KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_HYSTERESIS_SEC_INT,
                    KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_THROTTLE_HOURS_INT,
                    KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_DAILY_COUNT_INT,
                    KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_MONTHLY_COUNT_INT);

            if (config == null || config.equals(PersistableBundle.EMPTY)) {
                config = CarrierConfigManager.getDefaultConfig();
            }
            mCarrierConfigMap.put(subId, config);
            logd("loadCarrierConfigsForSubId: Loaded Upsell CarrierConfigs for subId " + subId);
        } catch (Exception ex) {
            plogd("loadCarrierConfigsForSubId: " + ex);
        }
    }

    /** Processes carrier configuration updates for a given subscription */
    private void handleCarrierConfigChanged(int slotIndex, int subId, int carrierId,
            int specificCarrierId) {
        logd("handleCarrierConfigChanged(): slotIndex(" + slotIndex + "), subId("
                + subId + "), carrierId(" + carrierId + "), specificCarrierId("
                + specificCarrierId + ")");
        if (subId == INVALID_SUBSCRIPTION_ID) {
            return;
        }

        loadCarrierConfigsForSubId(subId);
        sendMessage(obtainMessage(EVENT_SERVICE_STATE_CHANGED));
    }

    /** Handles processing when the satellite upsell notification eligibility is ELIGIBLE. */
    private void startOosHysteresisTimer(int subId) {
        logd("startOosHysteresisTimer: subId=" + subId);
        // Stop the stability timer since the device is OOS or in limited service again.
        removeMessages(EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED,
                Integer.valueOf(subId));

        // Do nothing if the notification is already showing
        if (mIsSatelliteUpsellNotificationShowing.get()) {
            logd("startOosHysteresisTimer: Satellite upsell notification is already showing");
            return;
        }
        //  Do nothing if the hysteresis timer is already running.
        if (hasMessages(EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                Integer.valueOf(subId))) {
            logd("startOosHysteresisTimer: "
                    + "Satellite upsell notification timer is already triggered");
            return;
        }

        // Start the hysteresis timer before showing the notification.
        long hysteresisMillis = getSatelliteUpsellNotificationHysteresisDurationMillis(subId);
        plogd("startOosHysteresisTimer: : " + hysteresisMillis + "ms for subId=" + subId);
        sendMessageDelayed(
                obtainMessage(EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(subId)),
                hysteresisMillis);
    }

    /** Handles processing when the satellite upsell notification eligibility is INELIGIBLE. */
    private void startInServiceStabilityTimer(int subId) {
        logd("startInServiceStabilityTimer: subId=" + subId);
        // Cancel the OOS hysteresis timer as the terrestrial network is in service
        removeMessages(EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                Integer.valueOf(subId));

        // Abort any active background network scan or pending retry timers immediately
        // to save power and prevent false notification triggers when network is restored.
        plogd("startInServiceStabilityTimer: Terrestrial network restored. "
                + "Clearing active scan and retry states.");
        stopSatelliteNetworkScan();

        // No further action is required if the notification is not currently showing.
        if (!mIsSatelliteUpsellNotificationShowing.get()) {
            logd("startInServiceStabilityTimer: Satellite upsell notification is not showing");
            return;
        }

        // Start the TN stability timer to ensure TN connection is stable
        if (hasMessages(EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED,
                Integer.valueOf(subId))) {
            logd("startInServiceStabilityTimer: TN restored stability timer is already running");
            return;
        }
        long tnStabilityMillis = getTnStabilityDurationMillis();
        plogd("startInServiceStabilityTimer: TN restored. Starting stability timer "
                + tnStabilityMillis + "ms for subId=" + subId);
        sendMessageDelayed(
                obtainMessage(EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED,
                        Integer.valueOf(subId)), tnStabilityMillis);
    }

    /**
     * Returns the duration (in milliseconds) for which the terrestrial network must remain stable
     * before the upsell notification is automatically dismissed.
     *
     * @return The stability duration in milliseconds. Default is 1800 (30 minutes).
     */
    private long getTnStabilityDurationMillis() {
        int tnStabilitySec = 1800; // Default value: 30 minutes
        try {
            tnStabilitySec = mContext.getResources().getInteger(
                    com.android.internal.R.integer
                            .config_upsell_notification_dismiss_delay_after_tn_stable_sec);
        } catch (Exception e) {
            // Maintain default value if resource is not found or an error occurs
            plogd("getTnStabilityDurationMillis: Resource not found or error, default 1800s");
        }
        return tnStabilitySec * 1000L;
    }

    /** Check if the cellular service is available */
    private boolean isCellularInService() {
        logd("isCellularInService");
        for (Phone phone : PhoneFactory.getPhones()) {
            ServiceState ss = phone.getServiceState();
            if (ss != null && (ss.getState() == STATE_IN_SERVICE
                    || ss.getDataRegistrationState() == STATE_IN_SERVICE)) {
                logd("isCellularInService: slot " + phone.getPhoneId() + " is in service");
                return true;
            }
        }
        logd("isCellularInService: return false");
        return false;
    }

    /** cases for the satellite upsell notification should be removed immediately */
    private SatelliteUpsellNotificationEligibility getUpsellEligibilityStatus(int subId) {
        if (subId == INVALID_SUBSCRIPTION_ID) {
            logd("getUpsellEligibilityStatus: INELIGIBLE_INVALID_SUB_ID");
            return SatelliteUpsellNotificationEligibility.INELIGIBLE_INVALID_SUB_ID;
        }
        if (!isSatelliteUpsellSupportedByCarrier(subId)) {
            logd("getUpsellEligibilityStatus: INELIGIBLE_CARRIER_NOT_SUPPORTED");
            return SatelliteUpsellNotificationEligibility.INELIGIBLE_CARRIER_NOT_SUPPORTED;
        }
        if (isAirplaneModeOn()) {
            logd("getUpsellEligibilityStatus: INELIGIBLE_AIRPLANE_MODE");
            return SatelliteUpsellNotificationEligibility.INELIGIBLE_AIRPLANE_MODE;
        }
        if (hasActiveSatellitePlan(subId)) {
            logd("getUpsellEligibilityStatus: INELIGIBLE_ALREADY_HAS_PLAN");
            return SatelliteUpsellNotificationEligibility.INELIGIBLE_ALREADY_HAS_PLAN;
        }
        if (!hasEnrollableSatellitePlan(subId)) {
            logd("getUpsellEligibilityStatus: INELIGIBLE_NO_ENROLLABLE_PLANS");
            return SatelliteUpsellNotificationEligibility.INELIGIBLE_NO_ENROLLABLE_PLANS;
        }
        // Checks if the user has permanently suppressed satellite upsell notifications by
        // selecting the 'Don't show again' option at previous satellite upsell notification.
        if (isSatelliteUpsellNotificationSuppressedByUser(subId)) {
            logd("getUpsellEligibilityStatus: INELIGIBLE_USER_SUPPRESSED");
            return SatelliteUpsellNotificationEligibility.INELIGIBLE_USER_SUPPRESSED;
        }
        // Checks if the notification should be throttled based on frequency caps
        // and cooldown periods (hours, daily, monthly) defined in the carrier configuration.
        if (isSatelliteUpsellNotificationThrottled(subId)) {
            logd("getUpsellEligibilityStatus: INELIGIBLE_THROTTLED");
            return SatelliteUpsellNotificationEligibility.INELIGIBLE_THROTTLED;
        }
        // Checks if Wi-Fi is connected.
        if (mIsWifiConnected.get()) {
            logd("getUpsellEligibilityStatus: INELIGIBLE_WIFI_ON.");
            return SatelliteUpsellNotificationEligibility.INELIGIBLE_WIFI_ON;
        }
        // Checks if the device is in cellular service.
        if (isCellularInService()) {
            logd("getUpsellEligibilityStatus: INELIGIBLE_CELLULAR_IN_SERVICE");
            return SatelliteUpsellNotificationEligibility.INELIGIBLE_CELLULAR_IN_SERVICE;
        }
        logd("getUpsellEligibilityStatus: ELIGIBLE");
        return SatelliteUpsellNotificationEligibility.ELIGIBLE;
    }

    /**
     * Determines if the upsell notification should be suppressed due to frequency caps
     * or cooldown periods defined in the carrier configuration.
     *
     * <p>Throttling duration is determined by
     * {@link KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_THROTTLE_HOURS_INT},
     * and frequency is limited by
     * {@link KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_DAILY_COUNT_INT}
     * and {@link KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_MONTHLY_COUNT_INT}.
     */
    @VisibleForTesting
    protected long getElapsedRealtime() {
        return SystemClock.elapsedRealtime();
    }

    private void recordNotificationSent(int subId) {
        NotificationHistory history = mNotificationHistoryMap.computeIfAbsent(
                subId, k -> new NotificationHistory());
        synchronized (history) {
            history.notificationTimestamps.add(getElapsedRealtime());
        }
    }

    private void recordUserInteraction(int subId) {
        NotificationHistory history = mNotificationHistoryMap.computeIfAbsent(
                subId, k -> new NotificationHistory());
        synchronized (history) {
            history.lastUserInteractionTimeMillis = getElapsedRealtime();
        }
    }

    private int getUpsellNotificationThrottleHours(int subId) {
        PersistableBundle config = mCarrierConfigMap.get(subId);
        if (config == null) {
            return DEFAULT_UPSELL_NOTIFICATION_THROTTLE_HOURS;
        }
        return config.getInt(
                KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_THROTTLE_HOURS_INT,
                DEFAULT_UPSELL_NOTIFICATION_THROTTLE_HOURS);
    }

    private int getUpsellNotificationMaxDailyCount(int subId) {
        PersistableBundle config = mCarrierConfigMap.get(subId);
        if (config == null) {
            return DEFAULT_UPSELL_NOTIFICATION_MAX_DAILY_COUNT;
        }
        return config.getInt(
                KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_DAILY_COUNT_INT,
                DEFAULT_UPSELL_NOTIFICATION_MAX_DAILY_COUNT);
    }

    private int getUpsellNotificationMaxMonthlyCount(int subId) {
        PersistableBundle config = mCarrierConfigMap.get(subId);
        if (config == null) {
            return DEFAULT_UPSELL_NOTIFICATION_MAX_MONTHLY_COUNT;
        }
        return config.getInt(
                KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_MONTHLY_COUNT_INT,
                DEFAULT_UPSELL_NOTIFICATION_MAX_MONTHLY_COUNT);
    }

    private boolean isSatelliteUpsellNotificationThrottled(int subId) {
        logd("isSatelliteUpsellNotificationThrottled, subId=" + subId);
        NotificationHistory history = mNotificationHistoryMap.get(subId);
        if (history == null) {
            return false;
        }

        long currentTime = getElapsedRealtime();
        long cooldownHours = getUpsellNotificationThrottleHours(subId);
        long cooldownMillis = cooldownHours * 3600 * 1000L;

        long maxDailyCount = getUpsellNotificationMaxDailyCount(subId);
        long maxMonthlyCount = getUpsellNotificationMaxMonthlyCount(subId);

        synchronized (history) {
            // Clean up old timestamps
            long monthlyCutoff = currentTime - TimeUnit.DAYS.toMillis(30);
            history.notificationTimestamps.removeIf(timestamp -> timestamp < monthlyCutoff);

            // Check cooldown
            if ((history.lastUserInteractionTimeMillis > 0)
                    && (currentTime - history.lastUserInteractionTimeMillis < cooldownMillis)) {
                logd("Throttled: Cooldown active. Last interaction: "
                        + history.lastUserInteractionTimeMillis);
                return true;
            }

            // Check daily limit
            long dailyCutoff = currentTime - TimeUnit.DAYS.toMillis(1);
            long dailyCount = history.notificationTimestamps.stream()
                    .filter(timestamp -> timestamp >= dailyCutoff)
                    .count();
            if (dailyCount >= maxDailyCount) {
                logd("Throttled: Daily limit reached. Count: " + dailyCount
                        + " (max: " + maxDailyCount + ")");
                return true;
            }

            // Check monthly limit
            // After cleanup, all are within monthly window
            long monthlyCount = history.notificationTimestamps.size();
            if (monthlyCount >= maxMonthlyCount) {
                logd("Throttled: Monthly limit reached. Count: " + monthlyCount
                        + " (max: " + maxMonthlyCount + ")");
                return true;
            }
        }

        return false;
    }

    /**
     * Persistently saves the user's preference to restrict satellite upsell notifications for
     * a given subscription ID in SharedPreferences.
     */
    private void setSatelliteUpsellNotificationSuppressedByUser(int subId, boolean suppressed) {
        try {
            if (mContext == null) {
                loge("setSatelliteUpsellNotificationSuppressedByUser: Context is null");
                return;
            }
            mContext.getSharedPreferences(SatelliteController.SATELLITE_SHARED_PREF,
                            Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(PREF_KEY_SATELLITE_UPSELL_NOTIFICATION_SUPPRESSED_BY_USER_PREFIX
                            + subId, suppressed)
                    .apply();
            plogd("setSatelliteUpsellNotificationSuppressedByUser: Successfully saved. subId="
                    + subId + ", suppressed=" + suppressed);
        } catch (Exception e) {
            loge("setSatelliteUpsellNotificationSuppressedByUser: Failed to save for subId="
                    + subId + ". Exception: " + e);
        }
    }

    /**
     * Checks if the user has permanently suppressed satellite upsell notifications
     * by selecting the 'Don't show again' option.
     */
    private boolean isSatelliteUpsellNotificationSuppressedByUser(int subId) {
        return mContext.getSharedPreferences(SatelliteController.SATELLITE_SHARED_PREF,
                        Context.MODE_PRIVATE)
                .getBoolean(PREF_KEY_SATELLITE_UPSELL_NOTIFICATION_SUPPRESSED_BY_USER_PREFIX
                        + subId, false);
    }

    /** Checks if there are any satellite plans available for the user to enroll in or purchase */
    private boolean hasEnrollableSatellitePlan(int subId) {
        List<SubscriptionPlan> plans = mSubscriptionManager.getEnrollableSubscriptionPlans(subId);
        for (SubscriptionPlan plan : plans) {
            if (plan.getTypes().contains(SubscriptionPlan.PLAN_TYPE_SATELLITE)) {
                logd("hasEnrollableSatellitePlan: found enrollable satellite plan");
                return true;
            }
        }

        logd("hasEnrollableSatellitePlan: not found enrollable satellite plan");
        return false;
    }


    /** Checks if the subscription already has a satellite plan that is currently active */
    private boolean hasActiveSatellitePlan(int subId) {
        List<SubscriptionPlan> plans = mSubscriptionManager.getSubscriptionPlans(subId);
        if (plans == null) {
            logd("hasActiveSatellitePlan: plans is null");
            return false;
        }
        for (SubscriptionPlan plan : plans) {
            boolean isSatPlan = plan.getTypes().contains(SubscriptionPlan.PLAN_TYPE_SATELLITE);
            boolean isSatPlanActive =
                    (plan.getSubscriptionStatus() == SubscriptionPlan.SUBSCRIPTION_STATUS_ACTIVE);
            logd("hasActiveSatellitePlan: isSatPlan=" + isSatPlan
                    + ", isSatPlanActive=" + isSatPlanActive);

            if (isSatPlan && isSatPlanActive) {
                logd("hasActiveSatellitePlan: Found an active satellite plan");
                return true;
            }
        }

        logd("hasActiveSatellitePlan: No active satellite plan found");
        return false;
    }

    /** Checks if the carrier supports satellite upsell for the given subscription. */
    private boolean isSatelliteUpsellSupportedByCarrier(int subId) {
        PersistableBundle config = mCarrierConfigMap.get(subId);
        if (config == null) {
            plogd("isSatelliteUpsellSupportedByCarrier: config is null for subId=" + subId);
            return false;
        }
        boolean isSupported = config.getBoolean(
                KEY_CARRIER_ROAMING_SATELLITE_UPSELL_SUPPORTED_BOOL, false);
        plogd("isSatelliteUpsellSupportedByCarrier: subId=" + subId
                + ", isSupported=" + isSupported);
        return isSupported;
    }

    /** Returns the hysteresis delay (default=15min.) for satellite upsell notifications */
    private long getSatelliteUpsellNotificationHysteresisDurationMillis(int subId) {
        int defaultDuration = 900; // 15 min.
        PersistableBundle config = mCarrierConfigMap.get(subId);
        if (config == null) {
            logd("getSatelliteUpsellNotificationHysteresisDurationMillis:"
                    + "config is null return default duration");
            return defaultDuration * 1000L;
        }
        int hysteresisSec = config.getInt(
                KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_HYSTERESIS_SEC_INT,
                defaultDuration);
        logd("getSatelliteUpsellNotificationHysteresisDurationMillis: "
                + "hysteresisSec=" + hysteresisSec);
        return hysteresisSec * 1000L;
    }

    /** Checks whether the device is in Airplane Mode by verifying the radio power status. */
    private boolean isAirplaneModeOn() {
        boolean isApmOn = (mTelephonyManager != null && !mTelephonyManager.isRadioOn());
        logd("isAirplaneModeOn: isApmOn=" + isApmOn);
        return isApmOn;
    }

    private void createSatelliteUpsellNotificationChannel() {
        logd("createSatelliteUpsellNotificationChannel");
        if (mNotificationManager == null) {
            logd("mNotificationManager is null");
            return;
        }
        final NotificationChannel channel = new NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                NOTIFICATION_CHANNEL,
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setSound(null, null);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        mNotificationManager.createNotificationChannel(channel);
        logd("createSatelliteUpsellNotificationChannel: success");
    }

    /**
     * Builds and displays the Satellite Upsell notification to the user for the given
     * subscription.
     *
     * <p>Configures the notification channel, resolves redirection intents (Carrier App, Web URL,
     * or Settings fallback), and binds interactive actions:
     * <ul>
     *   <li><b>Content & Action 1 ("Learn More")</b>: Triggers {@link #ACTION_UPSELL_CLICKED}
     *       carrying the target purchase redirection intent.</li>
     *   <li><b>Action 2 ("Don't show again")</b>: Triggers {@link #ACTION_UPSELL_SUPPRESSED}
     *       to permanently suppress future notifications for this subscription.</li>
     *   <li><b>Delete Intent (Swipe Out)</b>: Triggers {@link #ACTION_UPSELL_DISMISSED}
     *       to synchronize internal showing state when user dismisses the notification.</li>
     * </ul>
     *
     * <p>All {@link PendingIntent} instances are parameterized with {@code subId} as the
     * requestCode
     * to prevent PendingIntent collision on Multi-SIM (DSDS) devices under {@code
     * FLAG_UPDATE_CURRENT}.
     *
     * @param subId Subscription ID for which the notification should be displayed.
     */
    private void displaySatelliteUpsellNotification(int subId) {
        logd("displaySatelliteUpsellNotification: subId=" + subId);

        // Ensure system notification channel exists for satellite upsell
        createSatelliteUpsellNotificationChannel();

        // Resolve landing page target intent (Carrier App > Web URL > Settings)
        Intent targetIntent = getSatellitePurchaseIntent(subId);

        // Initialize base notification builder with title, summary, icon and public visibility
        Notification.Builder builder = new Notification.Builder(mContext, NOTIFICATION_CHANNEL_ID)
                // TODO (b/473657577): Update with final strings once available.
                .setContentTitle(mContext.getString(R.string.satellite_upsell_notification_title))
                // TODO (b/473657577): Update with final strings once available.
                .setContentText(mContext.getString(R.string.satellite_upsell_notification_summary))
                .setSmallIcon(R.drawable.ic_android_satellite_24px)
                .setColor(mContext.getColor(
                        com.android.internal.R.color.system_notification_accent_color))
                .setVisibility(Notification.VISIBILITY_PUBLIC);

        // Bind primary click action ("Learn More") if target intent was resolved
        if (targetIntent != null) {
            Intent clickIntent = new Intent(ACTION_UPSELL_CLICKED);
            clickIntent.putExtra(EXTRA_SUBSCRIPTION_ID, subId);
            clickIntent.putExtra("target_intent", targetIntent);

            // Parameterize PendingIntent requestCode with subId to avoid DSDS collisions
            PendingIntent contentIntent = getBroadcastPendingIntent(subId, clickIntent);
            builder.setContentIntent(contentIntent);

            // "Learn More" action button launching landing page redirection
            Notification.Action learnMoreAction = new Notification.Action.Builder(0,
                    mContext.getText(R.string.satellite_upsell_notification_learn_more),
                    contentIntent).build();
            builder.addAction(learnMoreAction);
        }

        // "Don't show again" to suppress future upsell notifications
        Intent suppressIntent = new Intent(ACTION_UPSELL_SUPPRESSED);
        suppressIntent.putExtra(EXTRA_SUBSCRIPTION_ID, subId);
        suppressIntent.putExtra(EXTRA_IS_SUPPRESSED, true);
        PendingIntent suppressPendingIntent = getBroadcastPendingIntent(subId, suppressIntent);
        Notification.Action suppressAction = new Notification.Action.Builder(0,
                mContext.getText(R.string.satellite_upsell_notification_suppress),
                suppressPendingIntent).build();
        builder.addAction(suppressAction);

        // Bind Delete Intent to synchronize internal showing state when user swipes notification
        // away
        Intent dismissIntent = new Intent(ACTION_UPSELL_DISMISSED);
        dismissIntent.putExtra(EXTRA_SUBSCRIPTION_ID, subId);
        PendingIntent deleteIntent = getBroadcastPendingIntent(subId, dismissIntent);
        builder.setDeleteIntent(deleteIntent);

        // Post notification to system NotificationManager and record showing state
        mNotificationManager.notifyAsUser(
                NOTIFICATION_TAG, NOTIFICATION_ID, builder.build(), UserHandle.ALL);
        mIsSatelliteUpsellNotificationShowing.set(true);
        recordNotificationSent(subId);
    }

    /**
     * Resolves the target {@link Intent} used to redirect the user when interacting with
     * the satellite upsell notification.
     *
     * <p>Redirection follows a strict 3-tier fallback hierarchy:
     * <ol>
     *   <li><b>Carrier Purchase App</b>: Highest priority. Attempts to launch an explicit
     *   carrier app.</li>
     *   <li><b>Carrier Redirect URL</b>: Second priority. Launches default web browser with
     *   carrier web page.</li>
     *   <li><b>Settings Fallback</b>: Lowest priority. Directs user to core Satellite Settings
     *   screen.</li>
     * </ol>
     *
     * @param subId Subscription ID to resolve the purchase intent for.
     * @return Resolved {@link Intent} ready to be launched via {@code startActivity}.
     */
    @VisibleForTesting
    public Intent getSatellitePurchaseIntent(int subId) {
        // Check for custom carrier purchase app package defined in system/carrier properties.
        String satellitePurchaseAppPackage = getSatellitePurchaseAppPackage();
        logd("getSatellitePurchaseIntent: satellitePurchaseAppPackage="
                + satellitePurchaseAppPackage);

        if (!TextUtils.isEmpty(satellitePurchaseAppPackage)) {
            Intent intent = mContext.getPackageManager()
                    .getLaunchIntentForPackage(satellitePurchaseAppPackage);
            if (intent != null) {
                intent.putExtra(EXTRA_SUB_ID, subId);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                return intent;
            } else {
                loge("getSatellitePurchaseIntent: Failed to resolve launch intent for: "
                        + satellitePurchaseAppPackage);
            }
        }

        // Check for carrier-specific web redirect URL configured in CarrierConfig.
        String redirectUrl = getSatelliteUpsellRedirectUrl(subId);
        logd("getSatellitePurchaseIntent: redirectUrl=" + redirectUrl);
        if (!TextUtils.isEmpty(redirectUrl)) {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(redirectUrl));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return intent;
        }

        // Fallback to the platform-default Satellite Settings page.
        logd("getSatellitePurchaseIntent: Fallback to Settings.ACTION_SATELLITE_SETTING");
        Intent intent = new Intent(Settings.ACTION_SATELLITE_SETTING);
        intent.putExtra(EXTRA_SUB_ID, subId);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    private String getSatelliteUpsellRedirectUrl(int subId) {
        PersistableBundle config = mCarrierConfigMap.get(subId);
        logd("getSatelliteUpsellRedirectUrl: config=" + config);
        if (config != null) {
            String url = config.getString(
                    CarrierConfigManager.KEY_SATELLITE_INFORMATION_REDIRECT_URL_STRING, "");
            logd("getSatelliteUpsellRedirectUrl: url=" + url);
            return url;
        }
        return "";
    }

    /**
     * Resolves the target application package name to be used for satellite upsell
     * notification click redirection.
     *
     * <p>Redirection package resolution is strictly conditional:
     * <ul>
     *   <li>In debuggable builds, it checks if the system property
     *       {@link #KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE} is set and non-empty. If so,
     *       it returns the property-defined package name.</li>
     *   <li>In non-debuggable builds or when the system property is unset, it returns {@code null}.
     * </ul>
     *
     * @return The package name to redirect notification clicks to, or {@code null} if fallback
     * default browser behavior should be used.
     */
    protected String getSatellitePurchaseAppPackage() {
        String packageName = getSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE);
        if (isDebuggable() && !TextUtils.isEmpty(packageName)) {
            return packageName;
        }
        // TODO(b/473922125): Return correct package in production
        return null;
    }

    /**
     * Returns whether the current build is debuggable.
     */
    @VisibleForTesting
    protected boolean isDebuggable() {
        return Build.isDebuggable();
    }

    /**
     * Returns the value of the specified system property.
     */
    @VisibleForTesting
    protected String getSystemProperty(String key) {
        return SystemProperties.get(key);
    }

    protected PendingIntent getActivityPendingIntent(Intent intent) {
        return PendingIntent.getActivity(
                mContext, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    protected PendingIntent getBroadcastPendingIntent(int requestCode, Intent intent) {
        return PendingIntent.getBroadcast(
                mContext, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Checks whether the specified subscription is eligible for a satellite upsell notification */
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PACKAGE)
    boolean isSubscriptionEligibleForSatelliteUpsellNotification(int subId) {
        logd("isSubscriptionEligibleForSatelliteUpsellNotification: subId=" + subId);
        if (subId == INVALID_SUBSCRIPTION_ID) {
            logd("isSubscriptionEligibleForSatelliteUpsellNotification: INVALID_SUBSCRIPTION_ID");
            return false;
        }

        // TODO (b/513401465) : Add check for purchase PLMN availability once support is in place.
        return isSatelliteUpsellSupportedByCarrier(subId)
                && !hasActiveSatellitePlan(subId)
                && hasEnrollableSatellitePlan(subId)
                && !isSatelliteUpsellNotificationSuppressedByUser(subId)
                && !isSatelliteUpsellNotificationThrottled(subId);
    }

    /** Returns the most suitable subscription ID for the satellite upsell notification. */
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PACKAGE)
    int getSatelliteUpsellNotificationSubId() {
        int defaultDataSubId = mActiveDataSubId.get();
        int candidateSubId = INVALID_SUBSCRIPTION_ID;

        // Check if any other active subscription is eligible.
        for (Phone phone : PhoneFactory.getPhones()) {
            int subId = phone.getSubId();
            if (subId == INVALID_SUBSCRIPTION_ID) {
                logd("getSatelliteUpsellNotificationSubId: continue, subId" + subId);
                continue;
            }
            if (isSubscriptionEligibleForSatelliteUpsellNotification(subId)) {
                if (subId == defaultDataSubId) {
                    logd("getSatelliteUpsellNotificationSubId: return defaultSubId=" + subId);
                    return subId;
                }
                candidateSubId = subId;
            }
        }

        logd("getSatelliteUpsellNotificationSubId: return candidateSubId=" + candidateSubId);
        return candidateSubId;
    }


    /**
     * Evaluates satellite upsell notification eligibility and
     * triggers an event on status transition
     */
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PACKAGE)
    void evaluateSatelliteUpsellNotification() {
        logd("evaluateSatelliteUpsellNotification");

        // Selects the subscription ID for the satellite upsell notification.
        int satelliteUpsellNotificationSubId = getSatelliteUpsellNotificationSubId();

        SatelliteUpsellNotificationEligibility eligibilityStatus =
                getUpsellEligibilityStatus(satelliteUpsellNotificationSubId);
        plogd("evaluateSatelliteUpsellNotification: eligibilityStatus=" + eligibilityStatus);
        switch (eligibilityStatus) {
            case INELIGIBLE_AIRPLANE_MODE:
                removeMessages(EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(satelliteUpsellNotificationSubId));
                removeMessages(EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED,
                        Integer.valueOf(satelliteUpsellNotificationSubId));
                break;

            case INELIGIBLE_WIFI_ON:
            case INELIGIBLE_CELLULAR_IN_SERVICE:
                startInServiceStabilityTimer(satelliteUpsellNotificationSubId);
                break;

            case INELIGIBLE_INVALID_SUB_ID:
            case INELIGIBLE_CARRIER_NOT_SUPPORTED:
            case INELIGIBLE_ALREADY_HAS_PLAN:
            case INELIGIBLE_NO_ENROLLABLE_PLANS:
            case INELIGIBLE_USER_SUPPRESSED:
            case INELIGIBLE_THROTTLED:
                cancelSatelliteUpsellNotification(satelliteUpsellNotificationSubId);
                break;

            case ELIGIBLE:
                if (isScanRetryPending(satelliteUpsellNotificationSubId)) {
                    logd("evaluateSatelliteUpsellNotification: Backoff retry timer is active. "
                            + "Ignoring eligibility transition to prevent redundant scans.");
                    break;
                }
                startOosHysteresisTimer(satelliteUpsellNotificationSubId);
                logd("evaluateSatelliteUpsellNotification: eligible");
                break;

            default:
                logd("evaluateSatelliteUpsellNotification: default do nothing");
                break;
        }
    }

    /**
     * Processes the expiration of the hysteresis timer by validating eligibility and
     * triggering either an immediate notification or a satellite network scan
     */
    private void handleEventSatelliteUpsellOosHysteresisTimerExpired(int subId) {
        SatelliteUpsellNotificationEligibility currentStatus = getUpsellEligibilityStatus(subId);
        logd("Current eligibility status after Oos hysteresis timer: " + currentStatus);
        if (currentStatus == SatelliteUpsellNotificationEligibility.ELIGIBLE) {
            logd("Current eligibility status is eligible");
            if (isNtnLimitedService(subId)) {
                logd("Device is in NTN limited service mode, showing notification immediately");
                displaySatelliteUpsellNotification(subId);
            } else {
                logd("Device is not in NTN limited service mode, triggering network scan");
                startSatelliteNetworkScan(subId, true);
            }
        }
    }

    private boolean isNtnLimitedService(int subId) {
        Phone phone = getPhoneForSubId(subId);
        ServiceState ss = (phone != null) ? phone.getServiceState() : null;
        if (ss == null) {
            plogd("isNtnLimitedService: ServiceState is null");
            return false;
        }
        if (!ss.isUsingNonTerrestrialNetwork()) {
            plogd("isNtnLimitedService: isUsingNonTerrestrialNetwork() is false");
            return false;
        }
        boolean isEmergency = ss.getState() == ServiceState.STATE_EMERGENCY_ONLY
                || ss.getDataRegistrationState() == ServiceState.STATE_EMERGENCY_ONLY;
        plogd("isNtnLimitedService: isEmergency=" + isEmergency);
        return isEmergency;
    }

    private boolean isScanRetryPending(int subId) {
        return hasMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED, Integer.valueOf(subId));
    }

    private Phone getPhoneForSubId(int subId) {
        for (Phone phone : PhoneFactory.getPhones()) {
            if (phone.getSubId() == subId) {
                return phone;
            }
        }
        return null;
    }

    @VisibleForTesting
    protected void startSatelliteNetworkScan(int subId, boolean isRetry) {
        plogd("startSatelliteNetworkScan: subId=" + subId + ", isRetry=" + isRetry);
        if (!isRetry) {
            mScanAttemptCount.set(0);
        }

        if (mIsScanning.get()) {
            if (mActiveScanSubId.get() == subId) {
                logd("startSatelliteNetworkScan: Scan already active for the same subId=" + subId
                        + ". Keeping it running.");
                return;
            }
            logd("startSatelliteNetworkScan: Scan active for different subId="
                    + mActiveScanSubId.get() + ". Stopping it first for new subId=" + subId);
            stopSatelliteNetworkScan();
        }
        Optional<NetworkScanRequest> requestOpt =
                SatelliteNetworkScanHelper.buildNetworkRequestForUpsellScan(
                        mContext, mSatelliteController, subId);
        if (!requestOpt.isPresent()) {
            loge("startSatelliteNetworkScan: Failed to build NetworkScanRequest");
            return;
        }
        NetworkScanRequest request = requestOpt.get();

        try {
            mActiveScanSubId.set(subId);
            SatelliteNetworkScanCallback satelliteNetworkScanCallback =
                    new SatelliteNetworkScanCallback(subId);
            mActiveNetworkScanCallback.set(satelliteNetworkScanCallback);

            NetworkScan scan = mTelephonyManager.createForSubscriptionId(subId)
                    .requestNetworkScan(
                            request,
                            mExecutor,
                            satelliteNetworkScanCallback
                    );
            if (scan == null) {
                loge("startSatelliteNetworkScan: requestNetworkScan returned null");
                resetScanStates();
            } else {
                mActiveNetworkScan.set(scan);
                mIsScanning.set(true);
                logd("startSatelliteNetworkScan: Scan requested successfully");
            }
        } catch (Exception e) {
            loge("startSatelliteNetworkScan: Exception requesting scan: " + e);
            resetScanStates();
        }
    }

    @VisibleForTesting
    protected void stopSatelliteNetworkScan() {
        plogd("stopSatelliteNetworkScan");
        removeMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED);
        mScanAttemptCount.set(0);

        NetworkScan scan = mActiveNetworkScan.getAndSet(null);
        if (scan != null) {
            scan.stopScan();
        }
        SatelliteNetworkScanCallback satelliteNetworkScanCallback =
                mActiveNetworkScanCallback.getAndSet(null);
        if (satelliteNetworkScanCallback != null) {
            satelliteNetworkScanCallback.cancel();
        }
        resetScanStates();
    }

    private void resetScanStates() {
        plogd("resetScanStates");
        mActiveNetworkScan.set(null);
        mIsScanning.set(false);
        mActiveScanSubId.set(INVALID_SUBSCRIPTION_ID);
    }

    private String getPlmnFromCellInfo(CellInfo cellInfo) {
        if (cellInfo == null) return null;
        CellIdentity cellIdentity = cellInfo.getCellIdentity();
        return (cellIdentity != null) ? cellIdentity.getPlmn() : null;
    }

    private class SatelliteNetworkScanCallback extends TelephonyScanManager.NetworkScanCallback {
        private final int mSubId;
        private final AtomicBoolean mIsCanceled = new AtomicBoolean(false);

        SatelliteNetworkScanCallback(int subId) {
            mSubId = subId;
        }

        public void cancel() {
            mIsCanceled.set(true);
        }

        @VisibleForTesting
        public boolean isCanceled() {
            return mIsCanceled.get();
        }

        @Override
        public void onResults(List<CellInfo> results) {
            post(() -> {
                if (mIsCanceled.get()) {
                    logd("onResults: Scan is canceled. Ignoring results for subId=" + mSubId);
                    return;
                }

                logd("mNetworkScanCallback.onResults: size=" + results.size()
                        + ", subId=" + mSubId);
                List<String> allowedPlmns = mSatelliteController.getPurchaseCapablePlmns(mSubId);

                for (CellInfo cellInfo : results) {
                    String plmn = getPlmnFromCellInfo(cellInfo);
                    if (!TextUtils.isEmpty(plmn) && allowedPlmns.contains(plmn)) {
                        plogd("onResults: Found matching PLMN " + plmn + " for subId=" + mSubId);
                        sendMessage(obtainMessage(
                                EVENT_SATELLITE_UPSELL_NOTIFICATION_SHOW, mSubId, 0));
                        stopSatelliteNetworkScan();
                        return;
                    }
                }
            });
        }

        @Override
        public void onComplete() {
            if (mIsCanceled.get()) return;
            sendMessage(obtainMessage(
                    EVENT_SATELLITE_UPSELL_NOTIFICATION_SCAN_COMPLETED, mSubId, 0));
        }

        @Override
        public void onError(int errorCode) {
            if (mIsCanceled.get()) return;
            sendMessage(obtainMessage(
                    EVENT_SATELLITE_UPSELL_NOTIFICATION_SCAN_ERROR, errorCode, mSubId));
        }
    }

    private static final int MAX_SCAN_ATTEMPTS = 5;

    private void handleScanFailureAndScheduleRetry(int subId) {
        int attempt = mScanAttemptCount.get();
        plogd("handleScanFailureAndScheduleRetry: subId=" + subId + ", attemptCount=" + attempt);

        if (attempt < MAX_SCAN_ATTEMPTS) {
            long delayMillis = calculateBackoffDelayMillis(attempt);
            plogd("Scheduling scan retry in " + delayMillis + " ms (attempt " + attempt + ")");

            sendMessageDelayed(
                    obtainMessage(EVENT_SCAN_RETRY_TIMER_EXPIRED, Integer.valueOf(subId)),
                    delayMillis
            );
            mScanAttemptCount.incrementAndGet();
        } else {
            plogd("Max scan retry attempts reached (" + MAX_SCAN_ATTEMPTS + "). Stopping retries.");
        }

        resetScanStates();
    }

    private long calculateBackoffDelayMillis(int attemptCount) {
        double delay = RETRY_BASE_DELAY_SEC * Math.pow(RETRY_MULTIPLICATION_FACTOR, attemptCount);
        long delayMillis = TimeUnit.SECONDS.toMillis((long) Math.min(delay, RETRY_MAX_DELAY_SEC));

        // Add a random jitter of +/- 10% to prevent multiple devices from retrying simultaneously.
        // Capped at 30 seconds to prevent overly large randomization on long delays.
        long maxJitterMillis = Math.min((long) (delayMillis * 0.1),
                TimeUnit.SECONDS.toMillis(30));
        long randomJitter = 0;
        if (maxJitterMillis > 0) {
            randomJitter = java.util.concurrent.ThreadLocalRandom.current()
                    .nextLong(-maxJitterMillis, maxJitterMillis);
        }

        return delayMillis + randomJitter;
    }

    private void handleEventScanRetryTimerExpired(int subId) {
        logd("handleEventScanRetryTimerExpired: subId=" + subId);
        SatelliteUpsellNotificationEligibility currentStatus = getUpsellEligibilityStatus(subId);
        if (currentStatus == SatelliteUpsellNotificationEligibility.ELIGIBLE) {
            startSatelliteNetworkScan(subId, true);
        } else {
            logd("Device is no longer eligible for upsell notification. Skipping retry.");
        }
    }

    /**
     * Processes the expiration of the stability timer by validating eligibility and
     * triggering either an immediate cancellation of the satellite upsell notification
     */
    private void handleEventSatelliteUpsellTnRestoredStabilityTimerExpired(int subId) {
        SatelliteUpsellNotificationEligibility currentStatus = getUpsellEligibilityStatus(subId);
        logd("Current eligibility status after TN stability timer: " + currentStatus);
        if (currentStatus != SatelliteUpsellNotificationEligibility.ELIGIBLE) {
            cancelSatelliteUpsellNotification(subId);
        }
    }

    private void cancelSatelliteUpsellNotification(int subId) {
        logd("cancelSatelliteUpsellNotification: " + subId);
        stopSatelliteNetworkScan();
        if (mNotificationManager != null && mIsSatelliteUpsellNotificationShowing.get()) {
            mNotificationManager.cancelAsUser(NOTIFICATION_TAG, NOTIFICATION_ID, UserHandle.ALL);
        } else {
            logd("cancelSatelliteUpsellNotification: mIsSatelliteUpsellNotificationShowing="
                    + mIsSatelliteUpsellNotificationShowing.get());
        }
        mIsSatelliteUpsellNotificationShowing.set(false);
        removeMessages(EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                Integer.valueOf(subId));
        removeMessages(EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED,
                Integer.valueOf(subId));
    }

    /**
     * Handles user tap events on the satellite upsell notification or its action buttons.
     *
     * <p>Executes user interaction logging, dismisses active notification state, and launches
     * the resolved landing page intent.
     *
     * @param subId        Subscription ID associated with the interaction.
     * @param targetIntent Pre-resolved or fallback {@link Intent} to launch.
     */
    private void handleUpsellClicked(int subId, @NonNull Intent targetIntent) {
        logd("handleUpsellClicked: subId=" + subId + ", targetIntent=" + targetIntent);
        if (subId == INVALID_SUBSCRIPTION_ID) {
            loge("handleUpsellClicked: subId is INVALID_SUBSCRIPTION_ID");
            return;
        }

        // Record interaction timestamp for frequency cap / cooldown calculations
        recordUserInteraction(subId);

        // Immediately cancel active notification UI and update showing state flag
        cancelSatelliteUpsellNotification(subId);

        // Fall back to resolving purchase intent if passed targetIntent is uninitialized
        if (targetIntent.getAction() == null && targetIntent.getComponent() == null) {
            logd("handleUpsellClicked: targetIntent is empty, falling back");
            targetIntent = getSatellitePurchaseIntent(subId);
        }

        // Launch landing page activity if intent resolution succeeded
        if (targetIntent != null
                && (targetIntent.getAction() != null || targetIntent.getComponent() != null)) {
            collapseStatusBar();
            try {
                targetIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                mContext.startActivityAsUser(targetIntent, UserHandle.CURRENT);
                logd("handleUpsellClicked: Successfully launched landing page");
            } catch (ActivityNotFoundException | SecurityException
                     | android.util.AndroidRuntimeException e) {
                loge("handleUpsellClicked: Failed to launch activity: " + e);
            }
        } else {
            loge("handleUpsellClicked: empty or invalid targetIntent, skip startActivityAsUser.");
        }
    }

    private void collapseStatusBar() {
        try {
            StatusBarManager statusBarManager = mContext.getSystemService(StatusBarManager.class);
            if (statusBarManager != null) {
                statusBarManager.collapsePanels();
            }
        } catch (Exception e) {
            loge("collapseStatusBar: Fail to collapse status bar. Exception=" + e);
        }
    }

    private void handleUpsellDismissed(int subId) {
        recordUserInteraction(subId);
        mIsSatelliteUpsellNotificationShowing.set(false);
    }

    private void handleUpsellSuppressed(int subId, boolean suppressed) {
        setSatelliteUpsellNotificationSuppressedByUser(subId, suppressed);
        if (suppressed) {
            cancelSatelliteUpsellNotification(subId);
        }
    }

    private static class NotificationHistory {
        long lastUserInteractionTimeMillis = 0;
        final List<Long> notificationTimestamps = new ArrayList<>();
    }

    private static void logd(@NonNull String log) {
        Log.d(TAG, log);
    }

    private static void loge(@NonNull String log) {
        Log.e(TAG, log);
    }

    private void plogd(@NonNull String log) {
        Log.d(TAG, log);
        if (mPersistentLogger != null) {
            mPersistentLogger.debug(TAG, log);
        }
    }
}
