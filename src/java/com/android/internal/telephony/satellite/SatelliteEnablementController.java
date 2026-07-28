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

import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC;
import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID;
import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL;
import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_UNKNOWN;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT;

import android.annotation.FlaggedApi;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.telephony.CarrierConfigManager;
import android.telephony.satellite.EnableRequestAttributes;
import android.telephony.satellite.SatelliteManager;
import android.util.Log;

import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.telephony.flags.FeatureFlags;
import com.android.internal.telephony.flags.Flags;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Manages satellite enablement logic and resolves conflicts between different enablement requests.
 * This class acts as a central orchestrator, delegating to the appropriate strategy
 * (e.g., Manual or Automatic) based on the request.
 */
@FlaggedApi(Flags.FLAG_SATELLITE_UPSELL_26Q4)
public class SatelliteEnablementController extends Handler {

    private static final String TAG = "SatEnablementController";
    @Nullable private static SatelliteEnablementController sInstance;
    private static final int SATELLITE_ENABLED_FOR_UNKNOWN =
            1 << SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_UNKNOWN;
    private static final int SATELLITE_ENABLED_FOR_PURCHASE =
            1 << SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_PURCHASE;
    private static final int SATELLITE_ENABLED_FOR_USER =
            1 << SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER;
    private static final int SATELLITE_ENABLED_FOR_POWER =
            1 << SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_POWER;
    private static final int SATELLITE_ENABLED_FOR_CARRIER_CONFIG_UPDATE =
            1 << SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_CARRIER_CONFIG_UPDATE;
    private static final int SATELLITE_ENABLED_FOR_ENTITLEMENT =
            1 << SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_ENTITLEMENT;

    // Map<SubId, Map<ConnectType, DisabledMask>>
    private final Map<Integer, Map<Integer, Integer>> mSatelliteDisabledMaskMap =
            new ConcurrentHashMap<>();
    private final ManualEnablementController mManualSatelliteController;
    private final AutoEnablementController mAutoSatelliteController;
    private final Set<RestrictionChangeListener> mRestrictionChangeListeners =
            ConcurrentHashMap.newKeySet();

    @NonNull private final FeatureFlags mFeatureFlags;
    @NonNull private final Context mContext;
    @NonNull private final CarrierConfigManager mCarrierConfigManager;

    /** Listener for restriction changes. */
    public interface RestrictionChangeListener {
        /** Called when restriction changes. */
        void onRestrictionChanged(int subId);
    }

    /**
     * Register a listener to receive notifications when satellite attach restrictions change
     * for any subscription.
     *
     * @param listener The listener to register.
     */
    public void registerRestrictionChangeListener(@NonNull RestrictionChangeListener listener) {
        logd("registerRestrictionChangeListener: listener=" + listener);
        mRestrictionChangeListeners.add(listener);
    }

    /**
     * Unregister a listener so it no longer receives notifications when satellite attach
     * restrictions change.
     *
     * @param listener The listener to unregister.
     */
    public void unregisterRestrictionChangeListener(@NonNull RestrictionChangeListener listener) {
        logd("unregisterRestrictionChangeListener: listener=" + listener);
        mRestrictionChangeListeners.remove(listener);
    }

    /**
     * Create the SatelliteEnablementController singleton instance.
     * @param context The Context to use to create the SatelliteEnablementController.
     * @param looper The looper for the handler.
     * @param featureFlags The feature flag.
     */
    public static void make(@NonNull Context context, @NonNull Looper looper,
            @NonNull FeatureFlags featureFlags) {
        if (sInstance == null) {
            ManualEnablementController.make(looper, featureFlags);
            AutoEnablementController.make(context, looper, featureFlags);
            sInstance = new SatelliteEnablementController(context, looper, featureFlags,
                    ManualEnablementController.getInstance(),
                    AutoEnablementController.getInstance());
        }
    }

    /**
     * Get the SatelliteEnablementController singleton instance.
     */
    @Nullable
    public static SatelliteEnablementController getInstance() {
        return sInstance;
    }

    /**
     * Set the SatelliteEnablementController singleton instance for testing.
     */
    @VisibleForTesting
    public static void setInstance(@Nullable SatelliteEnablementController instance) {
        sInstance = instance;
    }

    @VisibleForTesting
    public SatelliteEnablementController(
            @NonNull Context context, @NonNull Looper looper, @NonNull FeatureFlags featureFlags,
            @NonNull ManualEnablementController manualEnablementController,
            @NonNull AutoEnablementController autoEnablementController) {
        super(looper);
        mContext = context;
        mCarrierConfigManager = mContext.getSystemService(CarrierConfigManager.class);
        mFeatureFlags = featureFlags;
        mAutoSatelliteController = autoEnablementController;
        mManualSatelliteController = manualEnablementController;
    }

    /**
     * Handles requests to enable or disable satellite connectivity.
     *
     * @param attributes The attributes of the enable request.
     * @param executor The executor on which the callback will be called.
     * @param resultListener Listener for the result of the operation.
     */
    public void requestSatelliteEnabled(int subId, @NonNull EnableRequestAttributes attributes,
            @NonNull Executor executor, @NonNull Consumer<Integer> resultListener) {
        setSatelliteEnabledForReason(subId, attributes.getConnectType(),
                attributes.getSatelliteEnablementRequestReason(), attributes.isEnabled());
        boolean isEnabled = isSatelliteEnabled(subId, attributes.getConnectType());

        SatelliteEnablementStrategy enablementController =
                getEnablementController(attributes.getConnectType());
        logd("requestSatelliteEnabled: subId = " + subId
                + " connectType = " + attributes.getConnectType()
                + " enabled = " + attributes.isEnabled()
                + " isEnabled = " + isEnabled);

        // TODO(b/509718939): Handle enablement controller selection for Hybrid connections
        if (enablementController != null) {
            if (isEnabled) {
                enablementController.enableSatellite(subId, attributes, executor, resultListener);
            } else {
                enablementController.disableSatellite(subId, attributes, executor, resultListener);
            }
        } else {
            Log.w(TAG, "requestSatelliteEnabled: No enablement controller found for connectType="
                    + SatelliteServiceUtils.carrierRoamingNtnConnectTypeToString(
                            attributes.getConnectType())
                    + ", subId=" + subId);
            executor.execute(() -> resultListener.accept(
                    SatelliteManager.SATELLITE_RESULT_INVALID_ARGUMENTS));
        }
    }

    /**
     * @return {@code true} if satellite is enabled for the given subId and connectType,
     * {@code false} otherwise.
     */
    public boolean isSatelliteEnabled(int subId, int connectType) {
        Map<Integer, Integer> subMap = mSatelliteDisabledMaskMap.get(subId);
        if (subMap == null) {
            return true; // No masks set, so enabled by default
        }
        return subMap.getOrDefault(connectType, 0) == 0;
    }

    /**
     * Updates the satellite enablement state for a specific subId, connectType, and reason.
     */
    private void setSatelliteEnabledForReason(int subId, int connectType, int reason,
            boolean enabled) {
        logd("setSatelliteEnabledForReason: subId = " + subId
                + " connectType = " + connectType
                + " reason = " + reason
                + " enabled = " + enabled);
        int flag = 1 << reason;

        // Ensure subId map exists, then update the mask for the specific connectType
        mSatelliteDisabledMaskMap.computeIfAbsent(subId, k -> new ConcurrentHashMap<>())
                .compute(connectType, (k, currentMask) -> {
                    int oldMask = (currentMask == null) ? 0 : currentMask;
                    int newMask;
                    if (enabled) {
                        newMask = oldMask & ~flag; // Remove the disablement reason
                    } else {
                        newMask = oldMask | flag;  // Add the disablement reason
                    }
                    logd("setSatelliteEnabledForReason: subId=" + subId
                            + ", connectType=" + SatelliteServiceUtils
                                    .carrierRoamingNtnConnectTypeToString(connectType)
                            + ", oldMask=" + oldMask
                            + ", newMask=" + newMask);
                    return newMask;
                });
        // TODO: persist satellite enablement state on SubscriptionManager DB
        // persistSatelliteDisabledFlags(subId);
    }

    /**
     * Add a restriction reason for the carrier.
     */
    public void addAttachRestrictionForCarrier(int subId, int restrictionReason,
            @NonNull Executor executor, @NonNull Consumer<Integer> callback) {

        if (!isRestrictionApplicable(subId, restrictionReason)) {
            loge("addAttachRestrictionForCarrier: restrictionReason=" + restrictionReason
                    + " not applicable for subId=" + subId);
            executor.execute(() -> callback.accept(
                    SatelliteManager.SATELLITE_RESULT_INVALID_ARGUMENTS));
            return;
        }
        int connectType = getSubscriptionConnectType(subId);
        if (connectType == CARRIER_ROAMING_NTN_CONNECT_UNKNOWN) {
            loge("addAttachRestrictionForCarrier: invalid connectType=" + connectType
                    + " for subId=" + subId);
            executor.execute(() -> callback.accept(
                    SatelliteManager.SATELLITE_RESULT_NOT_SUPPORTED));
            return;
        }

        boolean changed = false;

        if (connectType == CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC) {
            changed = mAutoSatelliteController.addRestriction(subId, restrictionReason);
        } else if (connectType == CARRIER_ROAMING_NTN_CONNECT_MANUAL) {
            changed = mManualSatelliteController.addRestriction(subId, restrictionReason);
        } else {
            boolean autoModeChanged = mAutoSatelliteController.addRestriction(
                    subId, restrictionReason);
            boolean manualModeChanged = mManualSatelliteController.addRestriction(
                    subId, restrictionReason);
            changed = autoModeChanged || manualModeChanged;
        }

        if (changed) {
            logd("addAttachRestrictionForCarrier: restrictionReason=" + restrictionReason
                    + " changed for subId=" + subId);
            // TODO: Handle restriction change
        }
        executor.execute(() -> callback.accept(SatelliteManager.SATELLITE_RESULT_SUCCESS));
    }

    /**
     * Remove a restriction reason for the carrier.
     */
    public void removeAttachRestrictionForCarrier(int subId, int restrictionReason,
            @NonNull Executor executor, @NonNull Consumer<Integer> callback) {

        if (!isRestrictionApplicable(subId, restrictionReason)) {
            loge("removeAttachRestrictionForCarrier: restrictionReason=" + restrictionReason
                    + " not applicable for subId=" + subId);
            executor.execute(() -> callback.accept(
                    SatelliteManager.SATELLITE_RESULT_INVALID_ARGUMENTS));
            return;
        }
        int connectType = getSubscriptionConnectType(subId);
        if (connectType == CARRIER_ROAMING_NTN_CONNECT_UNKNOWN) {
            loge("removeAttachRestrictionForCarrier: invalid connectType=" + connectType
                    + " for subId=" + subId);
            executor.execute(() -> callback.accept(
                    SatelliteManager.SATELLITE_RESULT_NOT_SUPPORTED));
            return;
        }
        boolean changed = false;

        if (connectType == CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC) {
            changed = mAutoSatelliteController.removeRestriction(subId, restrictionReason);
        } else if (connectType == CARRIER_ROAMING_NTN_CONNECT_MANUAL) {
            changed = mManualSatelliteController.removeRestriction(subId, restrictionReason);
        } else {
            boolean autoModeChanged = mAutoSatelliteController.removeRestriction(
                    subId, restrictionReason);
            boolean manualModeChanged = mManualSatelliteController.removeRestriction(
                    subId, restrictionReason);
            changed = autoModeChanged || manualModeChanged;
        }

        if (changed) {
            logd("removeAttachRestrictionForCarrier: restrictionReason=" + restrictionReason
                    + " changed for subId=" + subId);
            // TODO: Handle restriction change
        }
        executor.execute(() -> callback.accept(SatelliteManager.SATELLITE_RESULT_SUCCESS));
    }

    /**
     * Get the restrictions for the carrier.
     */
    @NonNull
    public Set<Integer> getRestrictions(int subId) {
        int connectType = getSubscriptionConnectType(subId);
        logd("getRestrictions: subId=" + subId + ", connectType=" + connectType);
        if (connectType == CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC) {
            Set<Integer> res = mAutoSatelliteController.getRestrictions(subId);
            logd("getRestrictions: AUTO res=" + res);
            return res;
        } else if (connectType == CARRIER_ROAMING_NTN_CONNECT_MANUAL) {
            Set<Integer> res = mManualSatelliteController.getRestrictions(subId);
            logd("getRestrictions: MANUAL res=" + res);
            return res;
        } else if (connectType == CARRIER_ROAMING_NTN_CONNECT_HYBRID) {
            // Satellite Restrictions during Hybrid mode are the union of restrictions from AUTO and
            // MANUAL modes. So, it could contain restrictions that are applicable to either modes.
            // Now, its up to Applications to be aware of restrictions applicability for AUTO and
            // MANUAL modes, and act accordingly i.e. A hybrid satellite subscription, could be
            // entitled (AUTO), but not provisioned (MANUAL). In that case, the restriction
            // reasons will have provisioned, but it doesn't stop the user from using satellite
            // connectivity through AUTO mode.
            Set<Integer> restrictions = new HashSet<>();
            restrictions.addAll(mAutoSatelliteController.getRestrictions(subId));
            restrictions.addAll(mManualSatelliteController.getRestrictions(subId));
            logd("getRestrictions: HYBRID res=" + restrictions);
            return Collections.unmodifiableSet(restrictions);
        } else {
            loge("getRestrictions: invalid connectType=" + connectType);
            return Collections.emptySet();
        }
    }

    private boolean isRestrictionApplicable(int subId, int reason) {
        int connectType = getSubscriptionConnectType(subId);
        if (connectType == CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC) {
            return mAutoSatelliteController.isRestrictionApplicable(reason);
        } else if (connectType == CARRIER_ROAMING_NTN_CONNECT_MANUAL) {
            return mManualSatelliteController.isRestrictionApplicable(reason);
        } else if (connectType == CARRIER_ROAMING_NTN_CONNECT_HYBRID) {
            return mAutoSatelliteController.isRestrictionApplicable(reason)
                    || mManualSatelliteController.isRestrictionApplicable(reason);
        }
        return false;
    }

    private PersistableBundle getConfigForSubId(int subId) {
        PersistableBundle config = null;
        if (mCarrierConfigManager != null) {
            try {
                config = mCarrierConfigManager.getConfigForSubId(subId,
                        KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT
                );
            } catch (Exception e) {
                logw("getConfigForSubId: " + e);
            }
        }

        if (config == null || config.isEmpty()) {
            config = CarrierConfigManager.getDefaultConfig();
            logd("getConfigForSubId: subId= " + subId + ", defaultConfig= " + config);
        } else {
            logd("getConfigForSubId: subId= " + subId + ", config= " + config);
        }
        return config;
    }

    private int getSubscriptionConnectType(int subId) {
        int connectType = getConfigForSubId(subId)
                .getInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                        CARRIER_ROAMING_NTN_CONNECT_UNKNOWN);
        logd("getSubscriptionConnectType: subId=" + subId + ", connectType=" + connectType);
        return connectType;
    }

    private void notifyRestrictionChanged(int subId) {
        Set<Integer> currentRestrictions = getRestrictions(subId);
        logd("notifyRestrictionChanged: subId=" + subId + ", restrictions=" + currentRestrictions
                + ", notifying " + mRestrictionChangeListeners.size() + " listeners");
        for (RestrictionChangeListener listener : mRestrictionChangeListeners) {
            listener.onRestrictionChanged(subId);
        }
    }

    private SatelliteEnablementStrategy getEnablementController(
            @CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_TYPE int connectType) {
        switch (connectType) {
            case CARRIER_ROAMING_NTN_CONNECT_MANUAL:
                return mManualSatelliteController;
            case CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC:
                return mAutoSatelliteController;
            default:
                return null;
        }
    }

    private static void logd(@NonNull String log) {
        Log.d(TAG, log);
    }

    private static void loge(@NonNull String log) {
        Log.e(TAG, log);
    }

    private static void logv(@NonNull String log) {
        Log.v(TAG, log);
    }

    private static void logw(@NonNull String log) {
        Log.w(TAG, log);
    }
}
