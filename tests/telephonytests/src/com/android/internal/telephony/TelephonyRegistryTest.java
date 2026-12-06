/*
 * Copyright (C) 2018 The Android Open Source Project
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
package com.android.internal.telephony;

import static android.telephony.CellularIdentifierDisclosure.CELLULAR_IDENTIFIER_IMSI;
import static android.telephony.CellularIdentifierDisclosure.NAS_PROTOCOL_MESSAGE_ATTACH_REQUEST;
import static android.telephony.PhysicalChannelConfig.PHYSICAL_CELL_ID_UNKNOWN;
import static android.telephony.NetworkSecurityEvent.ALERT_CATEGORY_DOWNGRADE;
import static android.telephony.NetworkSecurityEvent.ALERT_STATUS_DETECTED;
import static android.telephony.NetworkSecurityEvent.REASON_CODE_DOWNGRADE_FORCED_HANDOVER;
import static android.telephony.SecurityAlgorithmUpdate.CONNECTION_EVENT_VOLTE_SIP;
import static android.telephony.SecurityAlgorithmUpdate.CONNECTION_EVENT_VOLTE_SIP;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_ALGORITHM_EEA2;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_ALGORITHM_HMAC_SHA1_96;
import static android.telephony.ServiceState.FREQUENCY_RANGE_LOW;
import static android.telephony.ServiceState.RIL_RADIO_TECHNOLOGY_LTE;
import static android.telephony.SubscriptionManager.ACTION_DEFAULT_SUBSCRIPTION_CHANGED;
import static android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID;
import static android.telephony.TelephonyManager.ACTION_MULTI_SIM_CONFIG_CHANGED;
import static android.telephony.TelephonyManager.RADIO_POWER_OFF;
import static android.telephony.TelephonyManager.RADIO_POWER_ON;
import static android.telephony.TelephonyManager.RADIO_POWER_UNAVAILABLE;
import static android.telephony.TelephonyManager.SATELLITE_PURCHASE_MODE_STATE_ACTIVE;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.Manifest;
import android.content.Intent;
import android.content.pm.UserInfo;
import android.net.LinkProperties;
import android.os.Build;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.UserHandle;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telephony.AccessNetworkConstants;
import android.telephony.Annotation;
import android.telephony.BarringInfo;
import android.telephony.CallState;
import android.telephony.CarrierConfigManager;
import android.telephony.CellIdentity;
import android.telephony.CellIdentityGsm;
import android.telephony.CellIdentityLte;
import android.telephony.CellInfo;
import android.telephony.CellInfoLte;
import android.telephony.CellLocation;
import android.telephony.CellularIdentifierDisclosure;
import android.telephony.LinkCapacityEstimate;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.NetworkSecurityEvent;
import android.telephony.PhoneCapability;
import android.telephony.PhoneStateListener;
import android.telephony.PhysicalChannelConfig;
import android.telephony.PreciseDataConnectionState;
import android.telephony.SecurityAlgorithmUpdate;
import android.telephony.ServiceState;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyDisplayInfo;
import android.telephony.TelephonyManager;
import android.telephony.TelephonyRegistryManager;
import android.telephony.data.ApnSetting;
import android.telephony.satellite.NtnSignalStrength;
import android.telephony.satellite.SatelliteEntitlementStatus;
import android.telephony.satellite.SatelliteManager;
import android.telephony.satellite.SatelliteStateChangeListener;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;
import android.text.TextUtils;
import android.util.ArraySet;
import android.util.SparseArray;

import androidx.annotation.NonNull;
import androidx.test.filters.SmallTest;

import com.android.internal.telephony.flags.Flags;
import com.android.server.TelephonyRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class TelephonyRegistryTest extends TelephonyTest {
    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();
    // Mocked classes
    private SubscriptionInfo mMockSubInfo;
    private TelephonyRegistry.ConfigurationProvider mMockConfigurationProvider;
    private IBinder mMockIBinder;

    private TelephonyCallbackWrapper mTelephonyCallback;
    private List<LinkCapacityEstimate> mLinkCapacityEstimateList;
    private TelephonyRegistry mTelephonyRegistry;
    private PhoneCapability mPhoneCapability;
    private int mActiveSubId;
    private TelephonyDisplayInfo mTelephonyDisplayInfo;
    private int mSrvccState = -1;
    private ServiceState mServiceState = null;
    private int mRadioPowerState = RADIO_POWER_UNAVAILABLE;
    private boolean mCarrierNetworkChange = false;
    private int mDataConnectionState = TelephonyManager.DATA_UNKNOWN;
    private int mNetworkType = TelephonyManager.NETWORK_TYPE_UNKNOWN;
    private int mDataActivity = TelephonyManager.DATA_ACTIVITY_NONE;
    private List<PhysicalChannelConfig> mPhysicalChannelConfigs;
    private CellLocation mCellLocation;
    private List<CellInfo> mCellInfo;
    private BarringInfo mBarringInfo = null;
    private CellIdentity mCellIdentityForRegiFail;
    private int mRegistrationFailReason;
    private Set<Integer> mSimultaneousCallingSubscriptions;
    private int mCallbackModeStopReason = TelephonyManager.STOP_REASON_UNKNOWN;
    private long mCallbackModeDurationMillis;
    private boolean mCarrierRoamingNtnMode;
    public boolean mIsPurchaseModeActive;
    public int mPurchaseModeState;
    public boolean mSatelliteEntitlementStatus;
    public int mSatelliteEntitlementDataMode;
    public int mSatelliteEntitlementVoiceStatus;
    private boolean mCarrierRoamingNtnEligible;
    private int[] mCarrierRoamingNtnAvailableServices;
    private NtnSignalStrength mCarrierRoamingNtnSignalStrength;
    private boolean mIsSatelliteEnabled;
    private int mDomainSelectionEmergencyModeType;
    private final List<List<CallState>> mCallStateList = new ArrayList<>();

    // All events contribute to TelephonyRegistry#isPhoneStatePermissionRequired
    private static final Set<Integer> READ_PHONE_STATE_EVENTS;
    static {
        READ_PHONE_STATE_EVENTS = new HashSet<>();
        READ_PHONE_STATE_EVENTS.add(TelephonyCallback.EVENT_CALL_FORWARDING_INDICATOR_CHANGED);
        READ_PHONE_STATE_EVENTS.add(TelephonyCallback.EVENT_MESSAGE_WAITING_INDICATOR_CHANGED);
        READ_PHONE_STATE_EVENTS.add(TelephonyCallback.EVENT_EMERGENCY_NUMBER_LIST_CHANGED);
        READ_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_CARRIER_ROAMING_NTN_MODE_CHANGED);
        READ_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_CARRIER_ROAMING_NTN_ELIGIBLE_STATE_CHANGED);
        READ_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_CARRIER_ROAMING_NTN_AVAILABLE_SERVICES_CHANGED);
        READ_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_CARRIER_ROAMING_NTN_SIGNAL_STRENGTH_CHANGED);
    }

    // All events contribute to TelephonyRegistry#isPrecisePhoneStatePermissionRequired
    private static final Set<Integer> READ_PRECISE_PHONE_STATE_EVENTS;
    static {
        READ_PRECISE_PHONE_STATE_EVENTS = new HashSet<>();
        READ_PRECISE_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_PRECISE_CALL_STATE_CHANGED);
        READ_PRECISE_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_PRECISE_DATA_CONNECTION_STATE_CHANGED);
        READ_PRECISE_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_CALL_DISCONNECT_CAUSE_CHANGED);
        READ_PRECISE_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_CALL_ATTRIBUTES_CHANGED);
        READ_PRECISE_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_IMS_CALL_DISCONNECT_CAUSE_CHANGED);
        READ_PRECISE_PHONE_STATE_EVENTS.add(TelephonyCallback.EVENT_REGISTRATION_FAILURE);
        READ_PRECISE_PHONE_STATE_EVENTS.add(TelephonyCallback.EVENT_BARRING_INFO_CHANGED);
        READ_PRECISE_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_PHYSICAL_CHANNEL_CONFIG_CHANGED);
        READ_PRECISE_PHONE_STATE_EVENTS.add(TelephonyCallback.EVENT_DATA_ENABLED_CHANGED);
    }

    // All events contribute to TelephonyRegistry#isPrivilegedPhoneStatePermissionRequired
    // TODO: b/148021947 will create the permission group with PREVILIGED_STATE_PERMISSION_MASK
    private static final Set<Integer> READ_PRIVILEGED_PHONE_STATE_EVENTS;
    static {
        READ_PRIVILEGED_PHONE_STATE_EVENTS = new HashSet<>();
        READ_PRIVILEGED_PHONE_STATE_EVENTS.add( TelephonyCallback.EVENT_SRVCC_STATE_CHANGED);
        READ_PRIVILEGED_PHONE_STATE_EVENTS.add( TelephonyCallback.EVENT_OEM_HOOK_RAW);
        READ_PRIVILEGED_PHONE_STATE_EVENTS.add( TelephonyCallback.EVENT_RADIO_POWER_STATE_CHANGED);
        READ_PRIVILEGED_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_VOICE_ACTIVATION_STATE_CHANGED);
        READ_PRIVILEGED_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_ALLOWED_NETWORK_TYPE_LIST_CHANGED);
        READ_PRIVILEGED_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_EMERGENCY_CALLBACK_MODE_CHANGED);
        READ_PRIVILEGED_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_SIMULTANEOUS_CELLULAR_CALLING_SUBSCRIPTIONS_CHANGED);
        READ_PRIVILEGED_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_CELLULAR_IDENTIFIER_DISCLOSED_CHANGED);
        READ_PRIVILEGED_PHONE_STATE_EVENTS.add(
                TelephonyCallback.EVENT_SECURITY_ALGORITHMS_CHANGED);
    }

    // All events contribute to TelephonyRegistry#isActiveEmergencySessionPermissionRequired
    private static final Set<Integer> READ_ACTIVE_EMERGENCY_SESSION_EVENTS;
    static {
        READ_ACTIVE_EMERGENCY_SESSION_EVENTS = new HashSet<>();
        READ_ACTIVE_EMERGENCY_SESSION_EVENTS.add(
                TelephonyCallback.EVENT_OUTGOING_EMERGENCY_CALL);
        READ_ACTIVE_EMERGENCY_SESSION_EVENTS.add(
                TelephonyCallback.EVENT_OUTGOING_EMERGENCY_SMS);
    }

    public class TelephonyCallbackWrapper extends TelephonyCallback
            implements TelephonyCallback.SrvccStateListener,
                    TelephonyCallback.PhoneCapabilityListener,
                    TelephonyCallback.ActiveDataSubscriptionIdListener,
                    TelephonyCallback.RadioPowerStateListener,
                    TelephonyCallback.CarrierNetworkListener,
                    TelephonyCallback.PreciseDataConnectionStateListener,
                    TelephonyCallback.DataConnectionStateListener,
                    TelephonyCallback.DisplayInfoListener,
                    TelephonyCallback.LinkCapacityEstimateChangedListener,
                    TelephonyCallback.PhysicalChannelConfigListener,
                    TelephonyCallback.CellLocationListener,
                    TelephonyCallback.ServiceStateListener,
                    TelephonyCallback.CellInfoListener,
                    TelephonyCallback.BarringInfoListener,
                    TelephonyCallback.RegistrationFailedListener,
                    TelephonyCallback.DataActivityListener,
                    TelephonyCallback.SimultaneousCellularCallingSupportListener,
                    TelephonyCallback.EmergencyCallbackModeListener,
                    TelephonyCallback.CarrierRoamingNtnListener,
                    TelephonyCallback.SecurityAlgorithmsListener,
                    TelephonyCallback.CellularIdentifierDisclosedListener,
                    TelephonyCallback.CallAttributesListener,
                    TelephonyCallback.DomainSelectionEmergencyModeListener,
                    TelephonyCallback.NetworkSecurityEventsListener,
                    TelephonyCallback.SatellitePurchaseModeListener,
                    TelephonyCallback.SatelliteEntitlementStatusListener {
        // This class isn't mockable to get invocation counts because the IBinder is null and
        // crashes the TelephonyRegistry. Make a cheesy verify(times()) alternative.
        public AtomicInteger invocationCount = new AtomicInteger(0);
        public Set<NetworkSecurityEvent> mNetworkSecurityEvents;

        @Override
        public void onSrvccStateChanged(int srvccState) {
            invocationCount.incrementAndGet();
            mSrvccState = srvccState;
        }

        @Override
        public void onServiceStateChanged(ServiceState serviceState) {
            invocationCount.incrementAndGet();
            mServiceState = serviceState;
        }

        @Override
        public void onPhoneCapabilityChanged(PhoneCapability capability) {
            invocationCount.incrementAndGet();
            mPhoneCapability = capability;
        }
        @Override
        public void onActiveDataSubscriptionIdChanged(int activeSubId) {
            invocationCount.incrementAndGet();
            mActiveSubId = activeSubId;
        }
        @Override
        public void onRadioPowerStateChanged(@Annotation.RadioPowerState int state) {
            invocationCount.incrementAndGet();
            mRadioPowerState = state;
        }

        @Override
        public void onCarrierNetworkChange(boolean active) {
            invocationCount.incrementAndGet();
            mCarrierNetworkChange = active;
        }

        @Override
        public void onPreciseDataConnectionStateChanged(PreciseDataConnectionState preciseState) {
            invocationCount.incrementAndGet();
        }
        @Override
        public void onDataConnectionStateChanged(int state, int networkType) {
            invocationCount.incrementAndGet();
            mDataConnectionState = state;
            mNetworkType = networkType;
        }
        @Override
        public void onDisplayInfoChanged(TelephonyDisplayInfo displayInfo) {
            mTelephonyDisplayInfo = displayInfo;
        }

        @Override
        public void onLinkCapacityEstimateChanged(
                List<LinkCapacityEstimate> linkCapacityEstimateList) {
            mLinkCapacityEstimateList = linkCapacityEstimateList;
        }

        @Override
        public void onCellLocationChanged(CellLocation location) {
            mCellLocation = location;
        }

        @Override
        public void onPhysicalChannelConfigChanged(@NonNull List<PhysicalChannelConfig> configs) {
            mPhysicalChannelConfigs = configs;
        }

        @Override
        public void onCellInfoChanged(List<CellInfo> cellInfo) {
            invocationCount.incrementAndGet();
            mCellInfo = cellInfo;
        }

        @Override
        public void onBarringInfoChanged(BarringInfo barringInfo) {
            invocationCount.incrementAndGet();
            mBarringInfo = barringInfo;
        }

        public void onRegistrationFailed(@android.annotation.NonNull CellIdentity cellIdentity,
                @android.annotation.NonNull String chosenPlmn,
                @NetworkRegistrationInfo.Domain int domain,
                int causeCode, int additionalCauseCode) {
            invocationCount.incrementAndGet();
            mCellIdentityForRegiFail = cellIdentity;
            mRegistrationFailReason = causeCode;
        }

        public void onDataActivity(@Annotation.DataActivityType int direction) {
            invocationCount.incrementAndGet();
            mDataActivity = direction;
        }

        @Override
        public void onSatellitePurchaseModeChanged(int subId, boolean isEnabled,
                @TelephonyManager.SatellitePurchaseModeState int purchaseModeState) {
            invocationCount.incrementAndGet();
            mIsPurchaseModeActive = isEnabled;
            mPurchaseModeState = purchaseModeState;
        }

        @Override
        public void onSatelliteEntitlementStatusUpdated(int subId,
                SatelliteEntitlementStatus status) {
            invocationCount.incrementAndGet();
            mSatelliteEntitlementStatus = status.isEnabled();
            mSatelliteEntitlementDataMode = status.getDataMode();
            mSatelliteEntitlementVoiceStatus = status.getVoiceStatus();
        }

        @Override
        public void onSimultaneousCellularCallingSubscriptionsChanged(
                @NonNull Set<Integer> simultaneousCallingSubscriptionIds) {
            invocationCount.incrementAndGet();
            mSimultaneousCallingSubscriptions = simultaneousCallingSubscriptionIds;
        }

        @Override
        public void onCallbackModeStarted(@TelephonyManager.EmergencyCallbackModeType int type,
                @NonNull Duration timerDuration, int subId) {
            invocationCount.incrementAndGet();
            mCallbackModeDurationMillis = timerDuration.toMillis();
        }

        @Override
        public void onCallbackModeRestarted(@TelephonyManager.EmergencyCallbackModeType int type,
                @NonNull Duration timerDuration, int subId) {
            invocationCount.incrementAndGet();
            mCallbackModeDurationMillis = timerDuration.toMillis();
        }

        @Override
        public void onCallbackModeStopped(@TelephonyManager.EmergencyCallbackModeType int type,
                @TelephonyManager.EmergencyCallbackModeStopReason int reason, int subId) {
            invocationCount.incrementAndGet();
            mCallbackModeStopReason = reason;
        }

        @Override
        public void onCarrierRoamingNtnModeChanged(boolean active) {
            invocationCount.incrementAndGet();
            mCarrierRoamingNtnMode = active;
        }

        @Override
        public void onCarrierRoamingNtnEligibleStateChanged(boolean eligible) {
            invocationCount.incrementAndGet();
            mCarrierRoamingNtnEligible = eligible;
        }

        @Override
        public void onCarrierRoamingNtnAvailableServicesChanged(int[] services) {
            invocationCount.incrementAndGet();
            mCarrierRoamingNtnAvailableServices = services;
        }

        @Override
        public void onCarrierRoamingNtnSignalStrengthChanged(NtnSignalStrength ntnSignalStrength) {
            invocationCount.incrementAndGet();
            mCarrierRoamingNtnSignalStrength = ntnSignalStrength;
        }

        @Override
        public void onSecurityAlgorithmsChanged(SecurityAlgorithmUpdate update) {
            invocationCount.incrementAndGet();
        }

        @Override
        public void onCellularIdentifierDisclosedChanged(CellularIdentifierDisclosure disclosure) {
            invocationCount.incrementAndGet();
        }

        @Override
        public void onCallStatesChanged(List<CallState> callStateList) {
            invocationCount.incrementAndGet();
            mCallStateList.add(callStateList);
        }

        @Override
        public void onDomainSelectionEmergencyModeEntered(
                @TelephonyManager.DomainSelectionEmergencyType int type,
                int slotIndex, int subscriptionId) {
            invocationCount.incrementAndGet();
            mDomainSelectionEmergencyModeType = type;
        }

        @Override
        public void onDomainSelectionEmergencyModeExited(
                @TelephonyManager.DomainSelectionEmergencyType int type,
                int slotIndex, int subscriptionId) {
            invocationCount.incrementAndGet();
            mDomainSelectionEmergencyModeType = type;
        }

        @Override
        public void onNetworkSecurityEvents(Set<NetworkSecurityEvent> events) {
            invocationCount.incrementAndGet();
            mNetworkSecurityEvents = events;
        }
    }

    public class MySatelliteStateChangeListener implements ISatelliteStateChangeListener {
        @Override
        public void onSatelliteEnabledStateChanged(boolean isEnabled) throws RemoteException {
            mIsSatelliteEnabled = isEnabled;
        }

        @Override
        public IBinder asBinder() {
            return mMockIBinder;
        }
    }

    private void addTelephonyRegistryService() {
        mServiceManagerMockedServices.put("telephony.registry", mTelephonyRegistry.asBinder());
        mTelephonyRegistry.systemRunning();
    }

    private final Executor mSimpleExecutor = Runnable::run;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mMockSubInfo = mock(SubscriptionInfo.class);
        mMockConfigurationProvider = mock(TelephonyRegistry.ConfigurationProvider.class);
        mMockIBinder = mock(IBinder.class);
        when(mMockConfigurationProvider.getRegistrationLimit()).thenReturn(-1);
        when(mMockConfigurationProvider.isRegistrationLimitEnabledInPlatformCompat(anyInt()))
                .thenReturn(false);
        when(mMockConfigurationProvider.isCallStateReadPhoneStateEnforcedInPlatformCompat(
                anyString(), any())).thenReturn(false);
        when(mMockConfigurationProvider.isActiveDataSubIdReadPhoneStateEnforcedInPlatformCompat(
                anyString(), any())).thenReturn(false);
        when(mMockConfigurationProvider.isCellInfoReadPhoneStateEnforcedInPlatformCompat(
                anyString(), any())).thenReturn(false);
        when(mMockConfigurationProvider.isDisplayInfoReadPhoneStateEnforcedInPlatformCompat(
                anyString(), any())).thenReturn(false);
        when(mMockConfigurationProvider.isDisplayInfoNrAdvancedSupported(
                anyString(), any())).thenReturn(false);
        mTelephonyRegistry = new TelephonyRegistry(mContext, mMockConfigurationProvider);
        addTelephonyRegistryService();
        mTelephonyCallback = new TelephonyCallbackWrapper();
        mTelephonyCallback.init(mSimpleExecutor);
        mContextFixture.putStringArrayResource(
                com.android.internal.R.array.config_serviceStateLocationAllowedPackages,
                new String[0]);

        UserInfo userInfo = new UserInfo(UserHandle.myUserId(), "" /* name */, 0 /* flags */);
        doReturn(userInfo.id).when(mIActivityManager).getCurrentUserId();

        processAllMessages();
        assertEquals(mTelephonyRegistry.asBinder(),
                ServiceManager.getService("telephony.registry"));
        doReturn(new int[]{1}).when(mSubscriptionManager).getActiveSubscriptionIdList();
    }

    @After
    public void tearDown() throws Exception {
        mTelephonyRegistry = null;
        mTelephonyCallback = null;
        if (mLinkCapacityEstimateList != null) {
            mLinkCapacityEstimateList.clear();
            mLinkCapacityEstimateList = null;
        }
        mTelephonyRegistry = null;
        mPhoneCapability = null;
        mTelephonyDisplayInfo = null;
        mServiceState = null;
        if (mPhysicalChannelConfigs != null) {
            mPhysicalChannelConfigs.clear();
            mPhysicalChannelConfigs = null;
        }
        mCellLocation = null;
        mCallStateList.clear();
        super.tearDown();
    }

    @Test @SmallTest
    public void testPhoneCapabilityChanged() {
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        // mTelephonyRegistry.listen with notifyNow = true should trigger callback immediately.
        PhoneCapability phoneCapability = new PhoneCapability(1, 2, null, false, new int[0]);
        int[] events = {TelephonyCallback.EVENT_PHONE_CAPABILITY_CHANGED};
        mTelephonyRegistry.notifyPhoneCapabilityChanged(phoneCapability);
        mTelephonyRegistry.listenWithEventList(false, false, 0, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(phoneCapability, mPhoneCapability);

        // notifyPhoneCapabilityChanged with a new capability. Callback should be triggered.
        phoneCapability = new PhoneCapability(3, 2, null, false, new int[0]);
        mTelephonyRegistry.notifyPhoneCapabilityChanged(phoneCapability);
        processAllMessages();
        assertEquals(phoneCapability, mPhoneCapability);
    }

    @Test @SmallTest
    public void testActiveDataSubChanged() {
        // mTelephonyRegistry.listen with notifyNow = true should trigger callback immediately.
        int[] activeSubs = {0, 1, 2};
        int[] events = {TelephonyCallback.EVENT_ACTIVE_DATA_SUBSCRIPTION_ID_CHANGED};
        when(mSubscriptionManager.getActiveSubscriptionIdList()).thenReturn(activeSubs);
        int activeSubId = 0;
        mTelephonyRegistry.notifyActiveDataSubIdChanged(activeSubId);
        mTelephonyRegistry.listenWithEventList(false, false, activeSubId,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(activeSubId, mActiveSubId);

        // notifyPhoneCapabilityChanged with a new capability. Callback should be triggered.
        mActiveSubId = 1;
        mTelephonyRegistry.notifyActiveDataSubIdChanged(activeSubId);
        processAllMessages();
        assertEquals(activeSubId, mActiveSubId);
    }

    @Test
    @SmallTest
    public void testCarrierNetworkChangeWithSubId_initialStateIsFalse() {
        int subId = 1;
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0 /*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_CARRIER_NETWORK_CHANGED};

        mTelephonyRegistry.listenWithEventList(
                false /*renounceFineLocationAccess*/,
                false /*renounceCoarseLocationAccess*/,
                subId,
                mContext.getOpPackageName(),
                mContext.getAttributionTag(),
                mTelephonyCallback.callback,
                events,
                true /*notifyNow*/);

        processAllMessages();
        assertFalse(mCarrierNetworkChange);
    }

    @Test
    @SmallTest
    public void testCarrierNetworkChangeWithSubId_notifyFalse() {
        int subId = 1;
        doReturn(TelephonyManager.CARRIER_PRIVILEGE_STATUS_HAS_ACCESS)
                .when(mTelephonyManager)
                .getCarrierPrivilegeStatus(anyInt());
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        int phoneId = 0;
        doReturn(phoneId).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_CARRIER_NETWORK_CHANGED};

        mTelephonyRegistry.listenWithEventList(
                false /*renounceFineLocationAccess*/,
                false /*renounceCoarseLocationAccess*/,
                subId,
                mContext.getOpPackageName(),
                mContext.getAttributionTag(),
                mTelephonyCallback.callback,
                events,
                true /*notifyNow*/);

        mTelephonyRegistry.notifyCarrierNetworkChangeForPhoneAndSubId(phoneId, subId, false);
        processAllMessages();
        assertFalse(mCarrierNetworkChange);
    }

    @Test
    @SmallTest
    public void testCarrierNetworkChangeWithSubId_notifyTrue() {
        int subId = 1;
        doReturn(TelephonyManager.CARRIER_PRIVILEGE_STATUS_HAS_ACCESS)
                .when(mTelephonyManager)
                .getCarrierPrivilegeStatus(anyInt());
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        int phoneId = 0;
        doReturn(phoneId).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_CARRIER_NETWORK_CHANGED};

        mTelephonyRegistry.listenWithEventList(
                false /*renounceFineLocationAccess*/,
                false /*renounceCoarseLocationAccess*/,
                subId,
                mContext.getOpPackageName(),
                mContext.getAttributionTag(),
                mTelephonyCallback.callback,
                events,
                true /*notifyNow*/);

        mTelephonyRegistry.notifyCarrierNetworkChangeForPhoneAndSubId(phoneId, subId, true);
        processAllMessages();
        assertTrue(mCarrierNetworkChange);
    }

    @Test
    @SmallTest
    public void testCarrierNetworkChangeForPhone_updatesOnRegistration() {
        int subId = 1;
        int phoneId = 0;
        doReturn(TelephonyManager.CARRIER_PRIVILEGE_STATUS_HAS_ACCESS)
                .when(mTelephonyManager)
                .getCarrierPrivilegeStatus(anyInt());
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(phoneId).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_CARRIER_NETWORK_CHANGED};

        assertFalse(mCarrierNetworkChange);
        mTelephonyRegistry.notifyCarrierNetworkChangeForPhoneAndSubId(
                phoneId, INVALID_SUBSCRIPTION_ID, true);
        mTelephonyRegistry.listenWithEventList(
                false /*renounceFineLocationAccess*/,
                false /*renounceCoarseLocationAccess*/,
                subId,
                mContext.getOpPackageName(),
                mContext.getAttributionTag(),
                mTelephonyCallback.callback,
                events,
                true /*notifyNow*/);

        processAllMessages();
        assertTrue(mCarrierNetworkChange);
    }

    @Test
    @SmallTest
    public void testCarrierNetworkChangeForPhone_notifiesSubListener() {
        int subId = 1;
        int phoneId = 0;
        doReturn(TelephonyManager.CARRIER_PRIVILEGE_STATUS_HAS_ACCESS)
                .when(mTelephonyManager)
                .getCarrierPrivilegeStatus(anyInt());
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(phoneId).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_CARRIER_NETWORK_CHANGED};

        mTelephonyRegistry.listenWithEventList(
                false /*renounceFineLocationAccess*/,
                false /*renounceCoarseLocationAccess*/,
                subId,
                mContext.getOpPackageName(),
                mContext.getAttributionTag(),
                mTelephonyCallback.callback,
                events,
                true /*notifyNow*/);

        mTelephonyRegistry.notifyCarrierNetworkChangeForPhoneAndSubId(phoneId, subId, true);
        processAllMessages();
        assertTrue(mCarrierNetworkChange);

        mTelephonyRegistry.notifyCarrierNetworkChangeForPhoneAndSubId(
                phoneId, INVALID_SUBSCRIPTION_ID, false);
        processAllMessages();
        assertFalse(mCarrierNetworkChange);
    }

    /**
     * Test that we first receive a callback when listen(...) is called that contains the latest
     * notify(...) response and then that the callback is called correctly when notify(...) is
     * called.
     */
    @Test
    @SmallTest
    public void testSrvccStateChanged() throws Exception {
        // Return a slotIndex / phoneId of 0 for all sub ids given.
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int srvccState = TelephonyManager.SRVCC_STATE_HANDOVER_STARTED;
        int[] events = {TelephonyCallback.EVENT_SRVCC_STATE_CHANGED};
        mTelephonyRegistry.notifySrvccStateChanged(1 /*subId*/, srvccState);
        // Should receive callback when listen is called that contains the latest notify result.
        mTelephonyRegistry.listenWithEventList(false, false, 1 /*subId*/,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(srvccState, mSrvccState);

        // trigger callback
        srvccState = TelephonyManager.SRVCC_STATE_HANDOVER_COMPLETED;
        mTelephonyRegistry.notifySrvccStateChanged(1 /*subId*/, srvccState);
        processAllMessages();
        assertEquals(srvccState, mSrvccState);
    }

    /**
     * Test that we first receive a callback when listen(...) is called that contains the latest
     * notify(...) response and then that the callback is called correctly when notify(...) is
     * called.
     */
    @Test
    @SmallTest
    public void testSrvccStateChangedWithRenouncedLocationAccess() throws Exception {
        // Return a slotIndex / phoneId of 0 for all sub ids given.
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int srvccState = TelephonyManager.SRVCC_STATE_HANDOVER_STARTED;
        int[] events = {TelephonyCallback.EVENT_SRVCC_STATE_CHANGED};
        mTelephonyRegistry.notifySrvccStateChanged(1 /*subId*/, srvccState);
        // Should receive callback when listen is called that contains the latest notify result.
        mTelephonyRegistry.listenWithEventList(true, true, 1 /*subId*/,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(srvccState, mSrvccState);
        assertServiceStateForLocationAccessSanitization(mServiceState);

        // trigger callback
        srvccState = TelephonyManager.SRVCC_STATE_HANDOVER_COMPLETED;
        mTelephonyRegistry.notifySrvccStateChanged(1 /*subId*/, srvccState);
        processAllMessages();
        assertEquals(srvccState, mSrvccState);
    }

    /**
     * Test that we first receive a callback when listen(...) is called that contains the latest
     * notify(...) response and then that the callback is called correctly when notify(...) is
     * called.
     */
    @Test
    @SmallTest
    public void testSrvccStateChangedWithRenouncedFineLocationAccess() throws Exception {
        // Return a slotIndex / phoneId of 0 for all sub ids given.
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int srvccState = TelephonyManager.SRVCC_STATE_HANDOVER_STARTED;
        int[] events = {TelephonyCallback.EVENT_SRVCC_STATE_CHANGED};
        mTelephonyRegistry.notifySrvccStateChanged(1 /*subId*/, srvccState);
        // Should receive callback when listen is called that contains the latest notify result.
        mTelephonyRegistry.listenWithEventList(false, true, 1 /*subId*/,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(srvccState, mSrvccState);
        assertServiceStateForFineAccessSanitization(mServiceState);

        // trigger callback
        srvccState = TelephonyManager.SRVCC_STATE_HANDOVER_COMPLETED;
        mTelephonyRegistry.notifySrvccStateChanged(1 /*subId*/, srvccState);
        processAllMessages();
        assertEquals(srvccState, mSrvccState);
    }

    private void assertServiceStateForFineAccessSanitization(ServiceState state) {
        if (state == null) return;

        if (state.getNetworkRegistrationInfoList() != null) {
            for (NetworkRegistrationInfo nrs : state.getNetworkRegistrationInfoList()) {
                assertEquals(nrs.getCellIdentity(), null);
            }
        }
    }

    private void assertServiceStateForLocationAccessSanitization(ServiceState state) {
        if (state == null) return;
        assertServiceStateForFineAccessSanitization(state);
        assertEquals(TextUtils.isEmpty(state.getOperatorAlphaLong()), true);
        assertEquals(TextUtils.isEmpty(state.getOperatorAlphaShort()), true);
        assertEquals(TextUtils.isEmpty(state.getOperatorNumeric()), true);
    }

    /**
     * Test that a SecurityException is thrown when we try to listen to a SRVCC state change without
     * READ_PRIVILEGED_PHONE_STATE.
     */
    @Test
    @SmallTest
    public void testSrvccStateChangedNoPermission() {
        // Clear all permission grants for test.
        mContextFixture.addCallingOrSelfPermission("");
        int srvccState = TelephonyManager.SRVCC_STATE_HANDOVER_STARTED;
        int[] events = {TelephonyCallback.EVENT_SRVCC_STATE_CHANGED};
        mTelephonyRegistry.notifySrvccStateChanged(0 /*subId*/, srvccState);
        try {
            mTelephonyRegistry.listenWithEventList(false, false, 0 /*subId*/,
                    mContext.getOpPackageName(), mContext.getAttributionTag(),
                    mTelephonyCallback.callback, events, true);
            fail();
        } catch (SecurityException e) {
            // pass test!
        }
    }

    /**
     * Test multi sim config change.
     */
    @Test
    public void testMultiSimConfigChange() {
        int[] events = {TelephonyCallback.EVENT_RADIO_POWER_STATE_CHANGED};
        mTelephonyRegistry.listenWithEventList(false, false, 1, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(RADIO_POWER_UNAVAILABLE, mRadioPowerState);

        // Notify RADIO_POWER_ON on invalid phoneId. Shouldn't go through.
        mTelephonyRegistry.notifyRadioPowerStateChanged(1, 1, RADIO_POWER_ON);
        processAllMessages();
        assertEquals(RADIO_POWER_UNAVAILABLE, mRadioPowerState);

        // Switch to DSDS and re-send RADIO_POWER_ON on phone 1. This time it should be notified.
        doReturn(2).when(mTelephonyManager).getActiveModemCount();
        mContext.sendBroadcast(new Intent(ACTION_MULTI_SIM_CONFIG_CHANGED));
        mTelephonyRegistry.notifyRadioPowerStateChanged(1, 1, RADIO_POWER_ON);
        processAllMessages();
        assertEquals(RADIO_POWER_ON, mRadioPowerState);

        // Switch back to single SIM mode and re-send on phone 0. This time it should be notified.
        doReturn(2).when(mTelephonyManager).getActiveModemCount();
        mContext.sendBroadcast(new Intent(ACTION_MULTI_SIM_CONFIG_CHANGED));
        mTelephonyRegistry.notifyRadioPowerStateChanged(0, 1, RADIO_POWER_OFF);
        processAllMessages();
        assertEquals(RADIO_POWER_OFF, mRadioPowerState);
    }

    /**
     * Test {@link TelephonyCallback.DataConnectionStateListener}
     */
    @Test
    public void testDataConnectionStateChanged() {
        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_DATA_CONNECTION_STATE_CHANGED};
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();

        assertEquals(TelephonyManager.DATA_UNKNOWN, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_UNKNOWN, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        assertEquals(TelephonyManager.DATA_CONNECTED, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_DISCONNECTING)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        assertEquals(TelephonyManager.DATA_DISCONNECTING, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_DISCONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        assertEquals(TelephonyManager.DATA_DISCONNECTED, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);
    }

    /**
     * Test the scenario that multiple PDNs support default type APN scenario. Make sure it reports
     * aggregate data connection state.
     */
    @Test
    public void testDataConnectionStateChangedMultipleInternet() {
        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_DATA_CONNECTION_STATE_CHANGED};
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();

        assertEquals(TelephonyManager.DATA_UNKNOWN, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_UNKNOWN, mNetworkType);

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        assertEquals(TelephonyManager.DATA_CONNECTED, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_CONNECTING)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT | ApnSetting.TYPE_MMS)
                                .setApnName("default+mms")
                                .setEntryName("default+mms")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        assertEquals(TelephonyManager.DATA_CONNECTED, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_DISCONNECTING)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT | ApnSetting.TYPE_MMS)
                                .setApnName("default+mms")
                                .setEntryName("default+mms")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());
        assertEquals(TelephonyManager.DATA_CONNECTED, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_DISCONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT | ApnSetting.TYPE_MMS)
                                .setApnName("default+mms")
                                .setEntryName("default+mms")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());
        assertEquals(TelephonyManager.DATA_CONNECTED, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_CONNECTING)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT | ApnSetting.TYPE_MMS)
                                .setApnName("default+mms")
                                .setEntryName("default+mms")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        assertEquals(TelephonyManager.DATA_CONNECTED, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT | ApnSetting.TYPE_MMS)
                                .setApnName("default+mms")
                                .setEntryName("default+mms")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        assertEquals(TelephonyManager.DATA_CONNECTED, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_DISCONNECTING)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        assertEquals(TelephonyManager.DATA_CONNECTED, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_DISCONNECTING)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT | ApnSetting.TYPE_MMS)
                                .setApnName("default+mms")
                                .setEntryName("default+mms")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        assertEquals(TelephonyManager.DATA_DISCONNECTING, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_DISCONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        assertEquals(TelephonyManager.DATA_DISCONNECTING, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);

        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_DISCONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT | ApnSetting.TYPE_MMS)
                                .setApnName("default+mms")
                                .setEntryName("default+mms")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        assertEquals(TelephonyManager.DATA_DISCONNECTED, mDataConnectionState);
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mNetworkType);
    }

    /**
     * Test multi sim config change.
     */
    @Test
    public void testPreciseDataConnectionStateChanged() {
        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_PRECISE_DATA_CONNECTION_STATE_CHANGED};
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        // Initialize the PSL with a PreciseDataConnection
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();
        // Verify that the PDCS is reported for the only APN
        assertEquals(1, mTelephonyCallback.invocationCount.get());

        // Add IMS APN and verify that the listener is invoked for the IMS APN
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(2)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_IMS)
                                .setApnName("ims")
                                .setEntryName("ims")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());
        processAllMessages();

        assertEquals(mTelephonyCallback.invocationCount.get(), 2);

        // Unregister the listener
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, new int[0], true);
        processAllMessages();

        // Re-register the listener and ensure that both APN types are reported
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(4, mTelephonyCallback.invocationCount.get());

        // Send a duplicate event to the TelephonyRegistry and verify that the listener isn't
        // invoked.
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(2)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_IMS)
                                .setApnName("ims")
                                .setEntryName("ims")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());
        processAllMessages();
        assertEquals(4, mTelephonyCallback.invocationCount.get());
    }

    @Test
    public void testPhysicalChannelConfigChanged() {
        // Return a slotIndex / phoneId of 0 for all sub ids given.
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();

        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_PHYSICAL_CHANNEL_CONFIG_CHANGED};
        // Construct PhysicalChannelConfig with minimum fields set (The default value for
        // frequencyRange and band fields throw IAE)
        PhysicalChannelConfig config = new PhysicalChannelConfig.Builder()
                .setFrequencyRange(FREQUENCY_RANGE_LOW)
                .setBand(1)
                .setPhysicalCellId(2)
                .build();
        List<PhysicalChannelConfig> configs = new ArrayList<>(1);
        configs.add(config);

        mTelephonyRegistry.notifyPhysicalChannelConfigForSubscriber(0, subId, configs);
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();

        assertNotNull(mPhysicalChannelConfigs);
        assertEquals(PHYSICAL_CELL_ID_UNKNOWN, mPhysicalChannelConfigs.get(0).getPhysicalCellId());
    }

    @Test
    public void testBarringInfoChangedWithLocationFinePermission() throws Exception {
        checkBarringInfoWithLocationPermission(Manifest.permission.ACCESS_FINE_LOCATION);
    }

    @Test
    public void testBarringInfoChangedLocationCoarsePermission() throws Exception {
        checkBarringInfoWithLocationPermission(Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    @Test
    public void testBarringInfoChangedWithoutLocationPermission() throws Exception {
        checkBarringInfoWithLocationPermission(null);
    }

    private void checkBarringInfoWithLocationPermission(String permission) throws Exception {
        // Return a slotIndex / phoneId of 0 for all sub ids given.
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        doReturn(true).when(mLocationManager).isLocationEnabledForUser(any(UserHandle.class));

        mApplicationInfo.targetSdkVersion = Build.VERSION_CODES.TIRAMISU;
        doReturn(mApplicationInfo).when(mPackageManager).getApplicationInfo(anyString(), anyInt());
        doReturn(mApplicationInfo).when(mPackageManager).getApplicationInfoAsUser(
                anyString(), anyInt(), any(UserHandle.class));
        mContextFixture.addCallingOrSelfPermission("");
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.MODIFY_PHONE_STATE);
        mContextFixture.addCallingOrSelfPermission(
                android.Manifest.permission.READ_PRECISE_PHONE_STATE);
        if (permission != null) {
            mContextFixture.addCallingOrSelfPermission(permission);
        }

        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_BARRING_INFO_CHANGED};
        SparseArray<BarringInfo.BarringServiceInfo> bsi = new SparseArray(1);
        bsi.set(BarringInfo.BARRING_SERVICE_TYPE_MMTEL_VOICE,
                new BarringInfo.BarringServiceInfo(
                        BarringInfo.BarringServiceInfo.BARRING_TYPE_CONDITIONAL,
                        false /*isConditionallyBarred*/,
                        30 /*conditionalBarringFactor*/,
                        10 /*conditionalBarringTimeSeconds*/));
        final CellIdentityLte testCellIdentity = new CellIdentityLte(
                777 /*mcc*/, 333 /*mnc*/,
                12345 /*ci*/, 222 /*pci*/,
                13579 /*tac*/);
        BarringInfo info = new BarringInfo(testCellIdentity, bsi);
        // 1. Register listener which requires location access.
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(1, mTelephonyCallback.invocationCount.get());
        assertNotNull(mBarringInfo);

        // Updating the barring info causes Barring Info to be updated
        mTelephonyRegistry.notifyBarringInfoChanged(0, subId, info);
        processAllMessages();
        assertEquals(2, mTelephonyCallback.invocationCount.get());
        assertEquals(mBarringInfo
                        .getBarringServiceInfo(BarringInfo.BARRING_SERVICE_TYPE_MMTEL_VOICE),
                info.getBarringServiceInfo(BarringInfo.BARRING_SERVICE_TYPE_MMTEL_VOICE));

        if (TextUtils.equals(Manifest.permission.ACCESS_FINE_LOCATION, permission)) {
            assertEquals(testCellIdentity, mBarringInfo.getCellIdentity());
        } else {
            assertEquals(
                    testCellIdentity.sanitizeLocationInfo(),
                    mBarringInfo.getCellIdentity());
        }

        // Duplicate BarringInfo notifications do not trigger callback
        mTelephonyRegistry.notifyBarringInfoChanged(0, subId, info);
        processAllMessages();
        assertEquals(2, mTelephonyCallback.invocationCount.get());

        mTelephonyRegistry.listenWithEventList(true, true, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, new int[0], true);
        // 2. Register listener renounces location access.
        mTelephonyRegistry.listenWithEventList(true, true, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();
        // check receiving barring info without location info.
        assertEquals(3, mTelephonyCallback.invocationCount.get());
        assertNotNull(mBarringInfo);
        assertEquals(mBarringInfo
                .getBarringServiceInfo(BarringInfo.BARRING_SERVICE_TYPE_MMTEL_VOICE),
                info.getBarringServiceInfo(BarringInfo.BARRING_SERVICE_TYPE_MMTEL_VOICE));
        assertEquals(
                testCellIdentity.sanitizeLocationInfo(),
                mBarringInfo.getCellIdentity());
    }

    @Test
    public void testRegistrationFailedEventWithLocationFinePermission() throws Exception {
        checkRegistrationFailedEventWithLocationPermission(
                Manifest.permission.ACCESS_FINE_LOCATION);
    }
    @Test
    public void testRegistrationFailedEventWithLocationCoarsePermission() throws Exception {
        checkRegistrationFailedEventWithLocationPermission(
                Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    @Test
    public void testRegistrationFailedEventWithoutLocationPermission() throws Exception {
        checkRegistrationFailedEventWithLocationPermission(null);
    }

    private void checkRegistrationFailedEventWithLocationPermission(String permission)
            throws Exception {
        // Return a slotIndex / phoneId of 0 for all sub ids given.
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        doReturn(true).when(mLocationManager).isLocationEnabledForUser(any(UserHandle.class));

        mApplicationInfo.targetSdkVersion = Build.VERSION_CODES.TIRAMISU;
        doReturn(mApplicationInfo).when(mPackageManager).getApplicationInfo(anyString(), anyInt());
        doReturn(mApplicationInfo).when(mPackageManager).getApplicationInfoAsUser(
                anyString(), anyInt(), any(UserHandle.class));
        mContextFixture.addCallingOrSelfPermission("");
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.MODIFY_PHONE_STATE);
        mContextFixture.addCallingOrSelfPermission(
                android.Manifest.permission.READ_PRECISE_PHONE_STATE);
        if (permission != null) {
            mContextFixture.addCallingOrSelfPermission(permission);
        }

        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_REGISTRATION_FAILURE};
        CellIdentity cellIdentity =
                new CellIdentityLte(777, 333, 12345, 227, 13579);

        // 1. Register listener which requires location access.
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();
        int invocationCount = mTelephonyCallback.invocationCount.get();
        // Updating the RegistrationFailed info to be updated
        mTelephonyRegistry.notifyRegistrationFailed(
                0, subId, cellIdentity, "88888", 1, 333, 22);
        processAllMessages();
        assertEquals(invocationCount + 1, mTelephonyCallback.invocationCount.get());
        if (permission != null && permission.equals(Manifest.permission.ACCESS_FINE_LOCATION)) {
            assertEquals(cellIdentity, mCellIdentityForRegiFail);
        } else {
            assertEquals(cellIdentity.sanitizeLocationInfo(), mCellIdentityForRegiFail);
        }
        assertEquals(333, mRegistrationFailReason);
        mTelephonyRegistry.listenWithEventList(true, true, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, new int[0], true);

        // 2. Register listener which renounces location access.
        mTelephonyRegistry.listenWithEventList(true, true, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        invocationCount = mTelephonyCallback.invocationCount.get();
        // Updating the RegistrationFailed info to be updated
        mTelephonyRegistry.notifyRegistrationFailed(
                0, subId, cellIdentity, "88888", 1, 555, 22);
        processAllMessages();
        assertEquals(invocationCount + 1, mTelephonyCallback.invocationCount.get());
        assertEquals(cellIdentity.sanitizeLocationInfo(), mCellIdentityForRegiFail);
        assertEquals(555, mRegistrationFailReason);
    }

    /**
     * Test listen to events that require READ_PHONE_STATE permission.
     */
    @Test
    public void testReadPhoneStatePermission() {
        // Clear all permission grants for test.
        mContextFixture.addCallingOrSelfPermission("");
        assertSecurityExceptionThrown(
                READ_PHONE_STATE_EVENTS.stream().mapToInt(i -> i).toArray());

        // Grant permission
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_PHONE_STATE);
        assertSecurityExceptionNotThrown(
                READ_PHONE_STATE_EVENTS.stream().mapToInt(i -> i).toArray());
    }

    /**
     * Test enforcement of READ_PHONE_STATE for call state related events.
     */
    @Test
    public void testCallStateChangedPermission() {
        int[] events = new int[] {TelephonyCallback.EVENT_CALL_STATE_CHANGED,
                TelephonyCallback.EVENT_LEGACY_CALL_STATE_CHANGED};
        // Disable change ID for READ_PHONE_STATE enforcement
        when(mMockConfigurationProvider.isCallStateReadPhoneStateEnforcedInPlatformCompat(
                anyString(), any())).thenReturn(false);
        // Start without READ_PHONE_STATE permission
        mContextFixture.addCallingOrSelfPermission("");
        assertSecurityExceptionNotThrown(events);
        // Grant permission
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_PHONE_STATE);
        assertSecurityExceptionNotThrown(events);
        //Enable READ_PHONE_STATE enforcement
        when(mMockConfigurationProvider.isCallStateReadPhoneStateEnforcedInPlatformCompat(
                anyString(), any())).thenReturn(true);
        assertSecurityExceptionNotThrown(events);
        // revoke READ_PHONE_STATE permission
        mContextFixture.removeCallingOrSelfPermission(android.Manifest.permission.READ_PHONE_STATE);
        assertSecurityExceptionThrown(events);

    }

    /**
     * Test listen to events that require READ_PRECISE_PHONE_STATE permission.
     */
    @Test
    public void testReadPrecisePhoneStatePermission() {
        // Clear all permission grants for test.
        mContextFixture.addCallingOrSelfPermission("");
        // Many of the events require LOCATION permission, but without READ_PHONE_STATE, they will
        // still throw exceptions. Since this test is testing READ_PRECISE_PHONE_STATE, all other
        // permissions should be granted up-front.
        mContextFixture.addCallingOrSelfPermission(
                android.Manifest.permission.READ_PHONE_STATE);
        mContextFixture.addCallingOrSelfPermission(
                android.Manifest.permission.ACCESS_FINE_LOCATION);
        assertSecurityExceptionThrown(
                READ_PRECISE_PHONE_STATE_EVENTS.stream().mapToInt(i -> i).toArray());

        // Grant permission
        mContextFixture.addCallingOrSelfPermission(
                android.Manifest.permission.READ_PRECISE_PHONE_STATE);
        assertSecurityExceptionNotThrown(
                READ_PRECISE_PHONE_STATE_EVENTS.stream().mapToInt(i -> i).toArray());

    }

    /**
     * Test a bit-fiddling method in TelephonyRegistry
     */
    @Test
    public void testGetApnTypesStringFromBitmask() {
        {
            int mask = 0;
            assertEquals("", TelephonyRegistry.getApnTypesStringFromBitmask(mask));
        }

        {
            int mask = ApnSetting.TYPE_DEFAULT | ApnSetting.TYPE_MMS;
            assertEquals(String.join(
                    ",", ApnSetting.TYPE_DEFAULT_STRING, ApnSetting.TYPE_MMS_STRING),
                    TelephonyRegistry.getApnTypesStringFromBitmask(mask));
        }

        {
            int mask = 1 << 31;
            assertEquals("", TelephonyRegistry.getApnTypesStringFromBitmask(mask));
        }
    }

    /**
     * Test listen to events that require READ_PRIVILEGED_PHONE_STATE permission.
     */
    @Test
    public void testReadPrivilegedPhoneStatePermission() {
        // Clear all permission grants for test.
        mContextFixture.addCallingOrSelfPermission("");
        assertSecurityExceptionThrown(
                READ_PRIVILEGED_PHONE_STATE_EVENTS.stream().mapToInt(i -> i).toArray());

        // Grant permission
        mContextFixture.addCallingOrSelfPermission(
                android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
        assertSecurityExceptionNotThrown(
                READ_PRIVILEGED_PHONE_STATE_EVENTS.stream().mapToInt(i -> i).toArray());
    }

    /**
     * Test listen to events that require READ_ACTIVE_EMERGENCY_SESSION permission.
     */
    @Test
    public void testReadActiveEmergencySessionPermission() {
        // Clear all permission grants for test.
        mContextFixture.addCallingOrSelfPermission("");
        assertSecurityExceptionThrown(
                READ_ACTIVE_EMERGENCY_SESSION_EVENTS.stream().mapToInt(i -> i).toArray());

        // Grant permission
        mContextFixture.addCallingOrSelfPermission(
                android.Manifest.permission.READ_ACTIVE_EMERGENCY_SESSION);
        assertSecurityExceptionNotThrown(
                READ_ACTIVE_EMERGENCY_SESSION_EVENTS.stream().mapToInt(i -> i).toArray());
    }

    @Test
    public void testNotifyDisplayInfoChanged() {
        mContext.sendBroadcast(new Intent(ACTION_DEFAULT_SUBSCRIPTION_CHANGED)
                .putExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, 12)
                .putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, 0));
        processAllMessages();
        int[] events = {TelephonyCallback.EVENT_DISPLAY_INFO_CHANGED};
        mTelephonyRegistry.listenWithEventList(false, false, 2, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, false);
        when(mMockConfigurationProvider.isDisplayInfoNrAdvancedSupported(
                anyString(), any())).thenReturn(true);
        TelephonyDisplayInfo displayInfo = new TelephonyDisplayInfo(
                TelephonyManager.NETWORK_TYPE_LTE,
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED,
                false, false, false);

        // Notify with invalid subId on default phone. Should NOT trigger callback.
        mTelephonyRegistry.notifyDisplayInfoChanged(0, INVALID_SUBSCRIPTION_ID, displayInfo);
        processAllMessages();
        assertEquals(null, mTelephonyDisplayInfo);

        // Notify with the matching subId on default phone. Should trigger callback.
        mTelephonyRegistry.notifyDisplayInfoChanged(0, 2, displayInfo);
        processAllMessages();
        assertEquals(displayInfo, mTelephonyDisplayInfo);
    }

    @Test
    public void testDisplayInfoCompatibility() {
        mContext.sendBroadcast(new Intent(ACTION_DEFAULT_SUBSCRIPTION_CHANGED)
                .putExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, 12)
                .putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, 0));
        processAllMessages();
        int[] events = {TelephonyCallback.EVENT_DISPLAY_INFO_CHANGED};
        mTelephonyRegistry.listenWithEventList(false, false, 2, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, false);
        when(mMockConfigurationProvider.isDisplayInfoNrAdvancedSupported(
                anyString(), any())).thenReturn(false);
        TelephonyDisplayInfo displayInfo = new TelephonyDisplayInfo(
                TelephonyManager.NETWORK_TYPE_LTE,
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED,
                false, false, false);
        TelephonyDisplayInfo expectDisplayInfo = new TelephonyDisplayInfo(
                TelephonyManager.NETWORK_TYPE_LTE,
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA_MMWAVE,
                false, false, false);

        // Notify with invalid subId on default phone. Should NOT trigger callback.
        mTelephonyRegistry.notifyDisplayInfoChanged(0, INVALID_SUBSCRIPTION_ID, displayInfo);
        processAllMessages();
        assertEquals(null, mTelephonyDisplayInfo);

        // Notify with the matching subId on default phone. Should trigger callback.
        mTelephonyRegistry.notifyDisplayInfoChanged(0, 2, displayInfo);
        processAllMessages();
        assertEquals(expectDisplayInfo, mTelephonyDisplayInfo);
    }

    @Test
    public void testDisplayInfoCompatibility_moreCallingPackages() {
        mContext.sendBroadcast(new Intent(ACTION_DEFAULT_SUBSCRIPTION_CHANGED)
                .putExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, 12)
                .putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, 0));
        processAllMessages();
        int[] events = {TelephonyCallback.EVENT_DISPLAY_INFO_CHANGED};
        TelephonyDisplayInfo displayInfo = new TelephonyDisplayInfo(
                TelephonyManager.NETWORK_TYPE_LTE,
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED,
                false, false, false);
        TelephonyDisplayInfo expectDisplayInfo = new TelephonyDisplayInfo(
                TelephonyManager.NETWORK_TYPE_LTE,
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA_MMWAVE,
                false, false, false);
        TelephonyCallback telephonyCallback2 = new TelephonyCallbackWrapper() {
            @Override
            public void onDisplayInfoChanged(TelephonyDisplayInfo displayInfoNotify) {
                assertEquals(displayInfo, displayInfoNotify);
            }
        };
        Executor mSimpleExecutor2 = new Executor() {
            @Override
            public void execute(Runnable r) {
                r.run();
            }
        };
        telephonyCallback2.init(mSimpleExecutor2);
        mTelephonyRegistry.listenWithEventList(false, false, 2, "pkg1",
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, false);
        mTelephonyRegistry.listenWithEventList(false, false, 2, "pkg2",
                mContext.getAttributionTag(), telephonyCallback2.callback, events, false);
        when(mMockConfigurationProvider.isDisplayInfoNrAdvancedSupported(
                eq("pkg1"), any())).thenReturn(false);
        when(mMockConfigurationProvider.isDisplayInfoNrAdvancedSupported(
                eq("pkg2"), any())).thenReturn(true);


        // Notify with invalid subId on default phone. Should NOT trigger callback.
        mTelephonyRegistry.notifyDisplayInfoChanged(0, INVALID_SUBSCRIPTION_ID, displayInfo);
        processAllMessages();
        assertEquals(null, mTelephonyDisplayInfo);

        // Notify with the matching subId on default phone. Should trigger callback.
        mTelephonyRegistry.notifyDisplayInfoChanged(0, 2, displayInfo);
        processAllMessages();
        assertEquals(expectDisplayInfo, mTelephonyDisplayInfo);
    }

    @Test
    public void testNotifyCellLocationForSubscriberByUserSwitched() throws RemoteException {
        final int phoneId = 0;
        final int subId = 1;

        // Return a slotIndex / phoneId of 0 for subId 1.
        doReturn(subId).when(mSubscriptionManagerService).getSubId(phoneId);
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(subId);
        doReturn(phoneId).when(mMockSubInfo).getSimSlotIndex();

        UserInfo userInfo = new UserInfo(UserHandle.myUserId(), "" /* name */, 0 /* flags */);
        doReturn(userInfo.id).when(mIActivityManager).getCurrentUserId();

        doReturn(true).when(mLocationManager).isLocationEnabledForUser(any(UserHandle.class));

        CellIdentity cellIdentity = new CellIdentityGsm(-1, -1, -1, -1, null, null, null, null,
                Collections.emptyList());
        mTelephonyRegistry.notifyCellLocationForSubscriber(subId, cellIdentity);
        processAllMessages();

        // Listen to EVENT_CELL_LOCATION_CHANGED for the current user Id.
        int[] events = {TelephonyCallback.EVENT_CELL_LOCATION_CHANGED};
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, false);

        // Broadcast ACTION_USER_SWITCHED for USER_SYSTEM. Callback should be triggered.
        mCellLocation = null;
        mContext.sendBroadcast(new Intent(Intent.ACTION_USER_SWITCHED));

        processAllMessages();
        assertEquals(cellIdentity.asCellLocation(), mCellLocation);

        // Broadcast ACTION_USER_SWITCHED for the current user Id + 1. Callback shouldn't be
        // triggered.
        userInfo.id++;
        doReturn(userInfo.id).when(mIActivityManager).getCurrentUserId();
        mCellLocation = null;
        mContext.sendBroadcast(new Intent(Intent.ACTION_USER_SWITCHED));

        processAllMessages();
        assertEquals(null, mCellLocation);
    }

    private void assertSecurityExceptionThrown(int[] event) {
        try {
            mTelephonyRegistry.listenWithEventList(
                    false, false, SubscriptionManager.DEFAULT_SUBSCRIPTION_ID,
                    mContext.getOpPackageName(), mContext.getAttributionTag(),
                    mTelephonyCallback.callback, event, true);
            fail("SecurityException should throw without permission");
        } catch (SecurityException expected) {
        }
    }

    private void assertSecurityExceptionNotThrown(int[] event) {
        try {
            mTelephonyRegistry.listenWithEventList(
                    false, false, SubscriptionManager.DEFAULT_SUBSCRIPTION_ID,
                    mContext.getOpPackageName(), mContext.getAttributionTag(),
                    mTelephonyCallback.callback, event, true);
        } catch (SecurityException unexpected) {
            fail("SecurityException thrown with permission");
        }
    }

    @Test
    public void testNotifyLinkCapacityEstimateChanged() {
        mContext.sendBroadcast(new Intent(ACTION_DEFAULT_SUBSCRIPTION_CHANGED)
                .putExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, 2)
                .putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, 0));
        processAllMessages();
        int[] events = {TelephonyCallback.EVENT_LINK_CAPACITY_ESTIMATE_CHANGED};
        mTelephonyRegistry.listenWithEventList(false, false, 2, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback,
                events, false);

        // Notify with invalid subId / phoneId on default phone. Should NOT trigger callback.
        List<LinkCapacityEstimate> lceList = new ArrayList<>();
        lceList.add(new LinkCapacityEstimate(LinkCapacityEstimate.LCE_TYPE_COMBINED, 4000,
                LinkCapacityEstimate.INVALID));
        mTelephonyRegistry.notifyLinkCapacityEstimateChanged(1, INVALID_SUBSCRIPTION_ID, lceList);
        processAllMessages();
        assertEquals(null, mLinkCapacityEstimateList);

        // Notify with invalid phoneId. Should NOT trigger callback.
        mTelephonyRegistry.notifyLinkCapacityEstimateChanged(2, 2, lceList);
        processAllMessages();
        assertEquals(null, mLinkCapacityEstimateList);

        // Notify with the matching subId on default phone. Should trigger callback.
        mTelephonyRegistry.notifyLinkCapacityEstimateChanged(0, 2, lceList);
        processAllMessages();
        assertEquals(lceList, mLinkCapacityEstimateList);
    }

    @Test
    public void testPreciseDataConnectionStateChangedForInvalidSubId() {
        //set dual sim
        doReturn(2).when(mTelephonyManager).getActiveModemCount();
        mContext.sendBroadcast(new Intent(ACTION_MULTI_SIM_CONFIG_CHANGED));
        // set default slot
        mContext.sendBroadcast(new Intent(ACTION_DEFAULT_SUBSCRIPTION_CHANGED)
                .putExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, 2)
                .putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, 0));
        processAllMessages();

        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_PRECISE_DATA_CONNECTION_STATE_CHANGED};
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(1).when(mMockSubInfo).getSimSlotIndex();

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();

        // notify data connection with invalid sub id and default phone id
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*default phoneId*/ 0, /*invalid subId*/ -1,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_IMS)
                                .setApnName("ims")
                                .setEntryName("ims")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        processAllMessages();

        assertEquals(0, mTelephonyCallback.invocationCount.get());

        // notify data connection with invalid sub id and default phone id
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*target phoneId*/ 1, /*invalid subId*/ -1,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(2)
                        .setState(TelephonyManager.DATA_SUSPENDED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_IMS)
                                .setApnName("ims")
                                .setEntryName("ims")
                                .build())
                        .setLinkProperties(new LinkProperties())
                        .setFailCause(0)
                        .build());

        processAllMessages();

        assertEquals(1, mTelephonyCallback.invocationCount.get());
    }

    @Test @SmallTest
    public void testCellInfoChanged() {
        final int subId = 1;
        final int[] events = {TelephonyCallback.EVENT_CELL_INFO_CHANGED};
        final List<CellInfo> dummyCellInfo = Arrays.asList(new CellInfoLte());

        mCellInfo = null; // null is an invalid value since the API is NonNull;

        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0 /*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        doReturn(true).when(mLocationManager).isLocationEnabledForUser(any(UserHandle.class));

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(1, mTelephonyCallback.invocationCount.get());
        assertNotNull(mCellInfo);

        mTelephonyRegistry.notifyCellInfoForSubscriber(subId, dummyCellInfo);
        processAllMessages();
        assertEquals(2, mTelephonyCallback.invocationCount.get());
        assertEquals(mCellInfo, dummyCellInfo);
    }

    @Test
    public void testNotifyDataActivityForSubscriberWithSlot() {
        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_DATA_ACTIVITY_CHANGED};
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();

        assertEquals(TelephonyManager.DATA_ACTIVITY_NONE, mDataActivity);
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        mTelephonyRegistry.notifyDataActivityForSubscriberWithSlot(0/*phoneId*/, subId,
                TelephonyManager.DATA_ACTIVITY_INOUT);
        processAllMessages();
        assertEquals(TelephonyManager.DATA_ACTIVITY_INOUT, mDataActivity);
    }

    @Test
    public void testNotifyDataActivityForSubscriberWithSlotForInvalidSubId() {
        final int subId = INVALID_SUBSCRIPTION_ID;
        int[] events = {TelephonyCallback.EVENT_DATA_ACTIVITY_CHANGED};
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();

        assertEquals(TelephonyManager.DATA_ACTIVITY_NONE, mDataActivity);
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        mTelephonyRegistry.notifyDataActivityForSubscriberWithSlot(0/*phoneId*/, subId,
                TelephonyManager.DATA_ACTIVITY_OUT);
        processAllMessages();
        assertEquals(TelephonyManager.DATA_ACTIVITY_OUT, mDataActivity);
    }

    @Test
    public void testSimultaneousCellularCallingSubscriptionsChanged() {
        final int subId = INVALID_SUBSCRIPTION_ID;
        int[] events = {TelephonyCallback
                .EVENT_SIMULTANEOUS_CELLULAR_CALLING_SUBSCRIPTIONS_CHANGED};

        int[] subIds = {0, 1, 2};
        Set<Integer> subIdSet = new ArraySet<>(3);
        for (Integer s : subIds) {
            subIdSet.add(s);
        }
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        mTelephonyRegistry.notifySimultaneousCellularCallingSubscriptionsChanged(subIds);
        processAllMessages();
        assertEquals(subIdSet, mSimultaneousCallingSubscriptions);
    }

    @Test
    public void testNotifyCallbackModeStarted() {
        final long durationMillis = 1000;
        int[] events = {TelephonyCallback.EVENT_EMERGENCY_CALLBACK_MODE_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, 1/*subId*/,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, true);
        mTelephonyRegistry.notifyCallbackModeStarted(0/*phoneId*/, 1/*subId*/,
                TelephonyManager.EMERGENCY_CALLBACK_MODE_CALL, durationMillis);
        processAllMessages();

        assertEquals(1, mTelephonyCallback.invocationCount.get());
        assertEquals(durationMillis, mCallbackModeDurationMillis);
    }

    @Test
    public void testNotifyCallbackModeReStarted() {
        final long durationMillis = 1000;
        int[] events = {TelephonyCallback.EVENT_EMERGENCY_CALLBACK_MODE_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, 1/*subId*/,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, true);
        mTelephonyRegistry.notifyCallbackModeRestarted(0/*phoneId*/, 1/*subId*/,
                TelephonyManager.EMERGENCY_CALLBACK_MODE_CALL, durationMillis);
        processAllMessages();

        assertEquals(1, mTelephonyCallback.invocationCount.get());
        assertEquals(durationMillis, mCallbackModeDurationMillis);
    }

    @Test
    public void testNotifyCallbackModeStopped() {
        final int reason = TelephonyManager.STOP_REASON_OUTGOING_EMERGENCY_CALL_INITIATED;
        int[] events = {TelephonyCallback.EVENT_EMERGENCY_CALLBACK_MODE_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, 1/*subId*/,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, true);
        mTelephonyRegistry.notifyCallbackModeStopped(0/*phoneId*/, 1/*subId*/,
                TelephonyManager.EMERGENCY_CALLBACK_MODE_CALL, reason);
        processAllMessages();

        assertEquals(1, mTelephonyCallback.invocationCount.get());
        assertEquals(reason, mCallbackModeStopReason);
    }

    @Test
    public void testNotifyCarrierRoamingNtnModeChanged() {
        int subId = INVALID_SUBSCRIPTION_ID;
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_CARRIER_ROAMING_NTN_MODE_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        mTelephonyRegistry.notifyCarrierRoamingNtnModeChanged(subId, true);
        processAllMessages();
        assertTrue(mCarrierRoamingNtnMode);
    }

    @Test
    public void testDefaultSubscriptionChanged_CarrierRoamingNtnModeListener() {
        // Start with invalid default sub (phoneId = -1)
        doReturn(SubscriptionManager.INVALID_PHONE_INDEX)
                .when(mSubscriptionManagerService)
                .getPhoneId(SubscriptionManager.DEFAULT_SUBSCRIPTION_ID);
        doReturn(0).when(mSubscriptionManagerService).getPhoneId(1);

        int defaultSubId = SubscriptionManager.DEFAULT_SUBSCRIPTION_ID;
        int[] events = {TelephonyCallback.EVENT_CARRIER_ROAMING_NTN_MODE_CHANGED};

        // Register the listener. Since phoneId is -1, it should NOT receive initial callback.
        mTelephonyRegistry.listenWithEventList(false, false, defaultSubId,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, true);
        processAllMessages();

        // Verify no callback received yet.
        assertEquals(0, mTelephonyCallback.invocationCount.get());
        assertFalse(mCarrierRoamingNtnMode);

        // Mock SubscriptionManager to return active sub info for sub 1 with slot 0
        SubscriptionInfo subInfo = mock(SubscriptionInfo.class);
        doReturn(0).when(subInfo).getSimSlotIndex();
        doReturn(subInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(1);

        // Set the state in the registry for sub 1 (phone 0) to true
        mTelephonyRegistry.notifyCarrierRoamingNtnModeChanged(1, true);
        processAllMessages();

        // Verify our listener (on default sub) still hasn't received it
        // (since default sub is still mapped to -1)
        assertEquals(0, mTelephonyCallback.invocationCount.get());
        assertFalse(mCarrierRoamingNtnMode);

        // Simulate default subscription change to active sub (subId = 1, phoneId = 0)
        mContext.sendBroadcast(new Intent(ACTION_DEFAULT_SUBSCRIPTION_CHANGED)
                .putExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, 1)
                .putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, 0));
        processAllMessages();

        // Verify that the catch-up callback WAS received.
        assertEquals(1, mTelephonyCallback.invocationCount.get());
        assertTrue(mCarrierRoamingNtnMode);
    }

    @Test
    public void testDefaultSubscriptionChanged_CarrierRoamingNtnEligibleListener() {
        // Start with invalid default sub (phoneId = -1)
        doReturn(SubscriptionManager.INVALID_PHONE_INDEX)
                .when(mSubscriptionManagerService)
                .getPhoneId(SubscriptionManager.DEFAULT_SUBSCRIPTION_ID);
        doReturn(0).when(mSubscriptionManagerService).getPhoneId(1);

        int defaultSubId = SubscriptionManager.DEFAULT_SUBSCRIPTION_ID;
        int[] events = {TelephonyCallback.EVENT_CARRIER_ROAMING_NTN_ELIGIBLE_STATE_CHANGED};

        // Register the listener. Since phoneId is -1, it should NOT receive initial callback.
        mTelephonyRegistry.listenWithEventList(false, false, defaultSubId,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, true);
        processAllMessages();

        // Verify no callback received yet.
        assertEquals(0, mTelephonyCallback.invocationCount.get());
        assertFalse(mCarrierRoamingNtnEligible);

        // Mock SubscriptionManager to return active sub info for sub 1 with slot 0
        SubscriptionInfo subInfo = mock(SubscriptionInfo.class);
        doReturn(0).when(subInfo).getSimSlotIndex();
        doReturn(subInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(1);

        // Set the state in the registry for sub 1 (phone 0) to true
        mTelephonyRegistry.notifyCarrierRoamingNtnEligibleStateChanged(1, true);
        processAllMessages();

        // Verify our listener (on default sub) still hasn't received it
        // (since default sub is still mapped to -1)
        assertEquals(0, mTelephonyCallback.invocationCount.get());
        assertFalse(mCarrierRoamingNtnEligible);

        // Simulate default subscription change to active sub (subId = 1, phoneId = 0)
        mContext.sendBroadcast(new Intent(ACTION_DEFAULT_SUBSCRIPTION_CHANGED)
                .putExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, 1)
                .putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, 0));
        processAllMessages();

        // Verify that the catch-up callback WAS received.
        assertEquals(1, mTelephonyCallback.invocationCount.get());
        assertTrue(mCarrierRoamingNtnEligible);
    }

    @Test
    @EnableFlags(Flags.FLAG_SATELLITE_UPSELL_26Q4)
    public void testNotifySatellitePurchaseModeChanged() {
        int subId = INVALID_SUBSCRIPTION_ID;
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_SATELLITE_PURCHASE_MODE_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        mTelephonyRegistry.notifySatellitePurchaseModeChanged(
                subId, true, SATELLITE_PURCHASE_MODE_STATE_ACTIVE);
        processAllMessages();
        assertTrue(mIsPurchaseModeActive);
        assertEquals(SATELLITE_PURCHASE_MODE_STATE_ACTIVE, mPurchaseModeState);
    }

    @Test
    @EnableFlags(Flags.FLAG_SATELLITE_UPSELL_26Q4)
    public void testNotifySatelliteEntitlementStatusUpdated() {
        int subId = INVALID_SUBSCRIPTION_ID;
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_SATELLITE_ENTITLEMENT_STATUS_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        mTelephonyRegistry.notifySatelliteEntitlementStatusUpdated(subId,
                new SatelliteEntitlementStatus.Builder()
                        .setEnabled(true)
                        .setDataMode(SatelliteManager.SATELLITE_DATA_SUPPORT_UNCONSTRAINED)
                        .setVoiceStatus(SatelliteManager.SATELLITE_VOICE_SUPPORT_CONSTRAINED)
                        .build());
        processAllMessages();
        assertTrue(mSatelliteEntitlementStatus);
        assertEquals(SatelliteManager.SATELLITE_DATA_SUPPORT_UNCONSTRAINED,
                mSatelliteEntitlementDataMode);
        assertEquals(SatelliteManager.SATELLITE_VOICE_SUPPORT_CONSTRAINED,
                mSatelliteEntitlementVoiceStatus);
    }

    @Test
    public void testNotifyCarrierRoamingNtnEligibleStateChanged() {
        int subId = INVALID_SUBSCRIPTION_ID;
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_CARRIER_ROAMING_NTN_ELIGIBLE_STATE_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        mTelephonyRegistry.notifyCarrierRoamingNtnEligibleStateChanged(subId, true);
        processAllMessages();
        assertTrue(mCarrierRoamingNtnEligible);
    }

    @Test
    public void testNotifyCarrierRoamingNtnAvailableServicesChanged() {
        int subId = INVALID_SUBSCRIPTION_ID;
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_CARRIER_ROAMING_NTN_AVAILABLE_SERVICES_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        int[] services = {3, 6};
        mTelephonyRegistry.notifyCarrierRoamingNtnAvailableServicesChanged(subId, services);
        processAllMessages();
        assertTrue(Arrays.equals(mCarrierRoamingNtnAvailableServices, services));
    }

    @Test
    @EnableFlags(Flags.FLAG_PASS_COPIED_CALL_STATE_LIST)
    public void testNotifyPreciseCallStateChangedInProcess() {
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();

        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_CALL_ATTRIBUTES_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, false);
        processAllMessages();

        int[] callState = {0, 5, 0};
        String[] imsCallId = {"0", "1", "0"};
        int[] imsServiceType = {0, 1, 0};
        int[] imsCallType = {0, 1, 0};
        int[] callState2 = {0, 1, 0};
        mTelephonyRegistry.notifyPreciseCallState(
                /*phoneId*/ 0, subId, callState, imsCallId, imsServiceType, imsCallType);
        mTelephonyRegistry.notifyPreciseCallState(
                /*phoneId*/ 0, subId, callState2, imsCallId, imsServiceType, imsCallType);
        processAllMessages();

        assertEquals(2, mCallStateList.size());
        //make sure the call state is from the first report(callState).
        assertEquals(5, mCallStateList.get(0).getFirst().getCallState());
        //make sure the call state is from the second report(callState2).
        assertEquals(1, mCallStateList.get(1).getFirst().getCallState());
    }

    @Test
    public void testNotifyCarrierRoamingNtnSignalStrengthChanged() {
        int subId = 2;
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_CARRIER_ROAMING_NTN_SIGNAL_STRENGTH_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);

        mTelephonyRegistry.notifyCarrierRoamingNtnSignalStrengthChanged(subId,
                new NtnSignalStrength(NtnSignalStrength.NTN_SIGNAL_STRENGTH_GOOD));
        processAllMessages();
        assertEquals(mCarrierRoamingNtnSignalStrength.getLevel(),
                NtnSignalStrength.NTN_SIGNAL_STRENGTH_GOOD);
    }

    @Test
    public void testNotifySatelliteStateChanged_onRegistration_getNotified() {
        MySatelliteStateChangeListener listener = new MySatelliteStateChangeListener();
        // Set initial satellite enabled state to true
        mTelephonyRegistry.notifySatelliteStateChanged(true);

        try {
            // Start monitoring
            mTelephonyRegistry.addSatelliteStateChangeListener(listener,
                    mContext.getOpPackageName(), mContext.getAttributionTag());
            processAllMessages();

            // verify latest state is immediately available on registration
            assertTrue(mIsSatelliteEnabled);
        } finally {
            // Clean up
            mTelephonyRegistry.removeSatelliteStateChangeListener(listener,
                    mContext.getOpPackageName());
        }
    }

    @Test
    public void testNotifySatelliteStateChanged_duringRegistration_getNotified() {
        MySatelliteStateChangeListener listener = new MySatelliteStateChangeListener();
        // Set initial satellite enabled state to true
        mTelephonyRegistry.notifySatelliteStateChanged(true);

        try {
            // Start monitoring
            mTelephonyRegistry.addSatelliteStateChangeListener(listener,
                    mContext.getOpPackageName(), mContext.getAttributionTag());

            // Satellite enabled state changed
            mTelephonyRegistry.notifySatelliteStateChanged(false);
            processAllMessages();
            // We can receive the new state
            assertFalse(mIsSatelliteEnabled);
        } finally {
            // Clean up
            mTelephonyRegistry.removeSatelliteStateChangeListener(listener,
                    mContext.getOpPackageName());
        }
    }

    @Test
    public void testNotifySatelliteStateChanged_removeRegistration_notNotified() {
        MySatelliteStateChangeListener listener = new MySatelliteStateChangeListener();
        // Set initial satellite enabled state to true
        mTelephonyRegistry.notifySatelliteStateChanged(true);

        try {
            // Start monitoring
            mTelephonyRegistry.addSatelliteStateChangeListener(listener,
                    mContext.getOpPackageName(), mContext.getAttributionTag());
            mTelephonyRegistry.notifySatelliteStateChanged(false);
        } finally {
            // Stop monitoring from now on
            mTelephonyRegistry.removeSatelliteStateChangeListener(listener,
                    mContext.getOpPackageName());
        }

        // Satellite enabled state changed again
        mTelephonyRegistry.notifySatelliteStateChanged(true);
        processAllMessages();
        // We should not receive the new state change after monitoring end
        assertFalse(mIsSatelliteEnabled);
    }


    @Test
    public void testNotifySecurityAlgorithmsChanged() {
        int subId = 1;
        int[] events = {TelephonyCallback.EVENT_SECURITY_ALGORITHMS_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, false);

        SecurityAlgorithmUpdate update =
                new SecurityAlgorithmUpdate(
                        CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_EEA2,
                        SECURITY_ALGORITHM_HMAC_SHA1_96, false, System.currentTimeMillis());

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, false);
        int invocationCount = mTelephonyCallback.invocationCount.get();
        mTelephonyRegistry.notifySecurityAlgorithmsChanged(0, 1, update);
        processAllMessages();
        assertEquals(invocationCount + 1, mTelephonyCallback.invocationCount.get());
    }

    @Test
    public void testNotifyCellularIdentifierDisclosedChanged() {
        int subId = 1;
        int[] events = {TelephonyCallback.EVENT_CELLULAR_IDENTIFIER_DISCLOSED_CHANGED};

        CellularIdentifierDisclosure disclosure =
                new CellularIdentifierDisclosure(NAS_PROTOCOL_MESSAGE_ATTACH_REQUEST,
                        CELLULAR_IDENTIFIER_IMSI,
                        "001001",
                        false,
                        System.currentTimeMillis());

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, false);
        int invocationCount = mTelephonyCallback.invocationCount.get();
        mTelephonyRegistry.notifyCellularIdentifierDisclosedChanged(0, 1,
                disclosure);
        processAllMessages();
        assertEquals(invocationCount + 1, mTelephonyCallback.invocationCount.get());
    }

    @Test
    public void testNotifyDomainSelectionEmergencyModeEntered() {
        int[] events = {TelephonyCallback.EVENT_DOMAIN_SELECTION_EMERGENCY_MODE_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, 1 /*subId*/,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, false);

        // Call
        int invocationCount = mTelephonyCallback.invocationCount.get();
        int emergencyModeType = TelephonyManager.DOMAIN_SELECTION_EMERGENCY_TYPE_CALL;

        mTelephonyRegistry.notifyDomainSelectionEmergencyModeChanged(
                0 /*phoneId*/, 1 /*subId*/, emergencyModeType, true);
        processAllMessages();

        assertEquals(invocationCount + 1, mTelephonyCallback.invocationCount.get());
        assertEquals(emergencyModeType, mDomainSelectionEmergencyModeType);

        // SMS
        invocationCount = mTelephonyCallback.invocationCount.get();
        emergencyModeType = TelephonyManager.DOMAIN_SELECTION_EMERGENCY_TYPE_SMS;

        mTelephonyRegistry.notifyDomainSelectionEmergencyModeChanged(
                0 /*phoneId*/, 1 /*subId*/, emergencyModeType, true);
        processAllMessages();

        assertEquals(invocationCount + 1, mTelephonyCallback.invocationCount.get());
        assertEquals(emergencyModeType, mDomainSelectionEmergencyModeType);
    }

    @Test
    public void testNotifyDomainSelectionEmergencyModeExited() {
        int[] events = {TelephonyCallback.EVENT_DOMAIN_SELECTION_EMERGENCY_MODE_CHANGED};

        mTelephonyRegistry.listenWithEventList(false, false, 1 /*subId*/,
                mContext.getOpPackageName(), mContext.getAttributionTag(),
                mTelephonyCallback.callback, events, false);

        // Call
        int invocationCount = mTelephonyCallback.invocationCount.get();
        int emergencyModeType = TelephonyManager.DOMAIN_SELECTION_EMERGENCY_TYPE_CALL;

        mTelephonyRegistry.notifyDomainSelectionEmergencyModeChanged(
                0 /*phoneId*/, 1 /*subId*/, emergencyModeType, false);
        processAllMessages();

        assertEquals(invocationCount + 1, mTelephonyCallback.invocationCount.get());
        assertEquals(emergencyModeType, mDomainSelectionEmergencyModeType);

        // SMS
        invocationCount = mTelephonyCallback.invocationCount.get();
        emergencyModeType = TelephonyManager.DOMAIN_SELECTION_EMERGENCY_TYPE_SMS;

        mTelephonyRegistry.notifyDomainSelectionEmergencyModeChanged(
                0 /*phoneId*/, 1 /*subId*/, emergencyModeType, false);
        processAllMessages();

        assertEquals(invocationCount + 1, mTelephonyCallback.invocationCount.get());
        assertEquals(emergencyModeType, mDomainSelectionEmergencyModeType);
    }

    @Test
    @EnableFlags(Flags.FLAG_NETWORK_SECURITY_EVENT_INDICATIONS)
    public void testNotifyNetworkSecurityEvents() {
        int subId = 1;
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();
        int[] events = {TelephonyCallback.EVENT_NETWORK_SECURITY_EVENTS};

        List<NetworkSecurityEvent> eventsList = new ArrayList<>();
        eventsList.add(new NetworkSecurityEvent(
                ALERT_CATEGORY_DOWNGRADE,
                ALERT_STATUS_DETECTED,
                new int[]{REASON_CODE_DOWNGRADE_FORCED_HANDOVER},
                123, 456, 789, "101112",
                RIL_RADIO_TECHNOLOGY_LTE,
                false,
                System.currentTimeMillis()));

        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();

        // The callback should be triggered with the initial empty list.
        assertEquals(1, mTelephonyCallback.invocationCount.get());
        assertTrue(mTelephonyCallback.mNetworkSecurityEvents.isEmpty());

        // Notify with a new list of events.
        mTelephonyRegistry.notifyNetworkSecurityEvents(0, 1,
                eventsList);
        processAllMessages();
        assertEquals(2, mTelephonyCallback.invocationCount.get());
        assertEquals(new HashSet<>(eventsList), mTelephonyCallback.mNetworkSecurityEvents);

        // Notify with the same list of events should not trigger callback.
        mTelephonyRegistry.notifyNetworkSecurityEvents(0, 1,
                eventsList);
        processAllMessages();
        assertEquals(2, mTelephonyCallback.invocationCount.get());

        // Notify with an empty list. This should trigger a callback for the existing listener.
        mTelephonyRegistry.notifyNetworkSecurityEvents(0, 1, new ArrayList<>());
        processAllMessages();
        assertEquals(3, mTelephonyCallback.invocationCount.get());

        // Unregister the first listener
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, new int[0], false);
        processAllMessages();

        // Register a new listener. It should get the now-empty cache.
        TelephonyCallbackWrapper newCallback = new TelephonyCallbackWrapper();
        newCallback.init(mSimpleExecutor);
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), newCallback.callback, events, true);
        processAllMessages();

        assertEquals(1, newCallback.invocationCount.get());
        assertTrue(newCallback.mNetworkSecurityEvents.isEmpty());
    }

    @Test
    public void testHandoverCacheClearing() {
        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_PRECISE_DATA_CONNECTION_STATE_CHANGED};
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();

        // 1. WWAN connection established (netId = 100)
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setNetworkAgentId(100)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .build());

        // 2. Register listener, should receive WWAN state
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(1, mTelephonyCallback.invocationCount.get());

        // 3. Handover starts - WWAN state becomes HANDOVER_IN_PROGRESS
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setNetworkAgentId(100)
                        .setState(TelephonyManager.DATA_HANDOVER_IN_PROGRESS)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .build());
        processAllMessages();
        // Handover in progress is not a new connection, but it is a state update,
        // so listener gets notified (total 2)
        assertEquals(2, mTelephonyCallback.invocationCount.get());

        // 4. Handover to WLAN succeeds (netId = 100) - WLAN becomes CONNECTED
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WLAN)
                        .setId(1)
                        .setNetworkAgentId(100)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_IWLAN)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .build());
        processAllMessages();
        // WLAN connected is a new state, so listener gets notified (total 3)
        assertEquals(3, mTelephonyCallback.invocationCount.get());

        // Unregister listener
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, new int[0], true);
        processAllMessages();

        // 5. Re-register listener.
        // If WWAN cache was cleared, only WLAN state should be reported (total 4).
        // If WWAN cache leaked, both WWAN and WLAN would be reported.
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), mTelephonyCallback.callback, events, true);
        processAllMessages();
        assertEquals(4, mTelephonyCallback.invocationCount.get());
    }

    @Test
    public void testHandoverCacheClearing_withSourceDisconnect() {
        final int subId = 1;
        int[] events = {TelephonyCallback.EVENT_PRECISE_DATA_CONNECTION_STATE_CHANGED};
        doReturn(mMockSubInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(anyInt());
        doReturn(0/*slotIndex*/).when(mMockSubInfo).getSimSlotIndex();

        // 1. WWAN connection established (netId = 100)
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setNetworkAgentId(100)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .build());

        // 2. Handover starts - WWAN state becomes HANDOVER_IN_PROGRESS
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setNetworkAgentId(100)
                        .setState(TelephonyManager.DATA_HANDOVER_IN_PROGRESS)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .build());
        processAllMessages();

        // 3. Handover to WLAN (netId = 100) - WLAN becomes CONNECTED
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WLAN)
                        .setId(1)
                        .setNetworkAgentId(100)
                        .setState(TelephonyManager.DATA_CONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_IWLAN)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .build());
        processAllMessages();

        // 4. Source deactivation - WWAN notifies DISCONNECTED (carrying same netId)
        mTelephonyRegistry.notifyDataConnectionForSubscriber(
                /*phoneId*/ 0, subId,
                new PreciseDataConnectionState.Builder()
                        .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .setId(1)
                        .setNetworkAgentId(100)
                        .setState(TelephonyManager.DATA_DISCONNECTED)
                        .setNetworkType(TelephonyManager.NETWORK_TYPE_LTE)
                        .setApnSetting(new ApnSetting.Builder()
                                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                                .setApnName("default")
                                .setEntryName("default")
                                .build())
                        .build());
        processAllMessages();

        // 5. Register listener to check the cache.
        // The active WLAN connection should STILL be in the cache.
        TelephonyCallbackWrapper newCallback = new TelephonyCallbackWrapper();
        newCallback.init(mSimpleExecutor);
        mTelephonyRegistry.listenWithEventList(false, false, subId, mContext.getOpPackageName(),
                mContext.getAttributionTag(), newCallback.callback, events, true);
        processAllMessages();

        // Should receive the active WLAN state (count 1)
        assertEquals(1, newCallback.invocationCount.get());
    }

    @Test
    @EnableFlags(Flags.FLAG_FIX_REGISTRY_SERVICE_NULL_CRASH)
    public void testTelephonyRegistryManager_nullRegistryHandling_flagEnabled() throws Exception {
        ITelephonyRegistry mockDeadRegistry = mock(ITelephonyRegistry.class);
        IBinder mockDeadBinder = mock(IBinder.class);
        when(mockDeadRegistry.asBinder()).thenReturn(mockDeadBinder);
        when(mockDeadBinder.isBinderAlive()).thenReturn(false);
        when(mockDeadBinder.queryLocalInterface(anyString())).thenReturn(mockDeadRegistry);

        Field field = TelephonyRegistryManager.class.getDeclaredField("sRegistry");
        field.setAccessible(true);
        ITelephonyRegistry originalRegistry = (ITelephonyRegistry) field.get(null);

        Field satMapField = TelephonyRegistryManager.class.getDeclaredField(
                "sSatelliteStateChangeListeners");
        satMapField.setAccessible(true);
        Map<?, ?> satMap = (Map<?, ?>) satMapField.get(null);

        Field cpMapField = TelephonyRegistryManager.class.getDeclaredField(
                "sCarrierPrivilegeCallbacks");
        cpMapField.setAccessible(true);
        Map<?, ?> cpMap = (Map<?, ?>) cpMapField.get(null);

        mServiceManagerMockedServices.put("telephony.registry", mockDeadBinder);
        try {
            TelephonyRegistryManager trm = new TelephonyRegistryManager(mContext);
            field.set(null, mockDeadRegistry);

            Field subMapField = TelephonyRegistryManager.class.getDeclaredField(
                    "mSubscriptionChangedListenerMap");
            subMapField.setAccessible(true);
            Map<?, ?> subMap = (Map<?, ?>) subMapField.get(trm);

            Field oppMapField = TelephonyRegistryManager.class.getDeclaredField(
                    "mOpportunisticSubscriptionChangedListenerMap");
            oppMapField.setAccessible(true);
            Map<?, ?> oppMap = (Map<?, ?>) oppMapField.get(trm);

            Field ccMapField = TelephonyRegistryManager.class.getDeclaredField(
                    "mCarrierConfigChangeListenerMap");
            ccMapField.setAccessible(true);
            Map<?, ?> ccMap = (Map<?, ?>) ccMapField.get(trm);

            // 1 & 2. SubscriptionsChangedListener - assert onAddListenerFailed is invoked
            AtomicBoolean addFailedCalled = new AtomicBoolean(false);
            SubscriptionManager.OnSubscriptionsChangedListener subListener =
                    new SubscriptionManager.OnSubscriptionsChangedListener() {
                        @Override
                        public void onAddListenerFailed() {
                            addFailedCalled.set(true);
                        }
                    };
            trm.addOnSubscriptionsChangedListener(subListener, mSimpleExecutor);
            assertTrue("onAddListenerFailed must be called when registry is unavailable",
                    addFailedCalled.get());
            assertFalse("Subscription map must not retain listener on failed registration",
                    subMap.containsKey(subListener));
            trm.removeOnSubscriptionsChangedListener(subListener);

            // 3 & 4. OpportunisticSubscriptionsChangedListener
            SubscriptionManager.OnOpportunisticSubscriptionsChangedListener oppListener =
                    new SubscriptionManager.OnOpportunisticSubscriptionsChangedListener();
            trm.addOnOpportunisticSubscriptionsChangedListener(oppListener, mSimpleExecutor);
            assertFalse("Opportunistic map must not retain listener on failed registration",
                    oppMap.containsKey(oppListener));
            trm.removeOnOpportunisticSubscriptionsChangedListener(oppListener);

            // 5 & 6. CarrierPrivilegesCallback
            TelephonyManager.CarrierPrivilegesCallback carrierCallback =
                    new TelephonyManager.CarrierPrivilegesCallback() {
                        @Override
                        public void onCarrierPrivilegesChanged(
                                @NonNull Set<String> pkgNames, @NonNull Set<Integer> uids) {}
                    };
            trm.addCarrierPrivilegesCallback(0, mSimpleExecutor, carrierCallback);
            synchronized (cpMap) {
                assertFalse(
                        "Carrier privileges map must not retain callback on failed registration",
                        cpMap.containsKey(carrierCallback));
            }
            trm.removeCarrierPrivilegesCallback(carrierCallback);

            // 7 & 8. SatelliteStateChangeListener
            SatelliteStateChangeListener satelliteListener =
                    isEnabled -> {};
            trm.addSatelliteStateChangeListener(mSimpleExecutor, satelliteListener);
            synchronized (satMap) {
                assertFalse("Satellite map must not retain listener on failed registration",
                        satMap.containsKey(satelliteListener));
            }
            trm.removeSatelliteStateChangeListener(satelliteListener);

            // 9 & 10. CarrierConfigChangeListener
            CarrierConfigManager.CarrierConfigChangeListener carrierConfigListener =
                    (slotIndex, subId, carrierId, specificCarrierId) -> {};
            trm.addCarrierConfigChangedListener(mSimpleExecutor, carrierConfigListener);
            assertFalse("Carrier config map must not retain listener on failed registration",
                    ccMap.containsKey(carrierConfigListener));
            trm.removeCarrierConfigChangedListener(carrierConfigListener);

            // 11. listenFromListener
            PhoneStateListener phoneStateListener = new PhoneStateListener();
            trm.listenFromListener(0, false, false, mContext.getOpPackageName(),
                    mContext.getAttributionTag(), phoneStateListener, 0, false);

            // 12. registerTelephonyCallback & unregisterTelephonyCallback
            TelephonyCallback telephonyCallback = new TelephonyCallbackWrapper();
            trm.registerTelephonyCallback(false, false, mSimpleExecutor, 0,
                    mContext.getOpPackageName(), mContext.getAttributionTag(),
                    telephonyCallback, false);
            trm.unregisterTelephonyCallback(0, mContext.getOpPackageName(),
                    mContext.getAttributionTag(), telephonyCallback, false);
        } finally {
            mServiceManagerMockedServices.put("telephony.registry",
                    mTelephonyRegistry.asBinder());
            field.set(null, originalRegistry);
            synchronized (satMap) {
                satMap.clear();
            }
            synchronized (cpMap) {
                cpMap.clear();
            }
        }
    }

    @Test
    @DisableFlags(Flags.FLAG_FIX_REGISTRY_SERVICE_NULL_CRASH)
    public void testTelephonyRegistryManager_nullRegistryHandling_flagDisabled() throws Exception {
        Field field = TelephonyRegistryManager.class.getDeclaredField("sRegistry");
        field.setAccessible(true);
        ITelephonyRegistry originalRegistry = (ITelephonyRegistry) field.get(null);
        IBinder mockDeadBinder = mock(IBinder.class);
        when(mockDeadBinder.isBinderAlive()).thenReturn(false);
        mServiceManagerMockedServices.put("telephony.registry", mockDeadBinder);
        try {
            TelephonyRegistryManager trm = new TelephonyRegistryManager(mContext);
            field.set(null, null);

            // When flag is disabled, null registry throws NullPointerException on registration
            SubscriptionManager.OnSubscriptionsChangedListener subListener =
                    new SubscriptionManager.OnSubscriptionsChangedListener();
            assertThrows(NullPointerException.class, () ->
                    trm.addOnSubscriptionsChangedListener(subListener, mSimpleExecutor));

            SubscriptionManager.OnOpportunisticSubscriptionsChangedListener oppListener =
                    new SubscriptionManager.OnOpportunisticSubscriptionsChangedListener();
            assertThrows(NullPointerException.class, () ->
                    trm.addOnOpportunisticSubscriptionsChangedListener(
                            oppListener, mSimpleExecutor));

            TelephonyManager.CarrierPrivilegesCallback carrierCallback =
                    new TelephonyManager.CarrierPrivilegesCallback() {
                        @Override
                        public void onCarrierPrivilegesChanged(
                                @NonNull Set<String> pkgNames, @NonNull Set<Integer> uids) {}
                    };
            assertThrows(NullPointerException.class, () ->
                    trm.addCarrierPrivilegesCallback(0, mSimpleExecutor, carrierCallback));

            SatelliteStateChangeListener satelliteListener =
                    isEnabled -> {};
            assertThrows(NullPointerException.class, () ->
                    trm.addSatelliteStateChangeListener(mSimpleExecutor, satelliteListener));

            CarrierConfigManager.CarrierConfigChangeListener carrierConfigListener =
                    (slotIndex, subId, carrierId, specificCarrierId) -> {};
            assertThrows(NullPointerException.class, () ->
                    trm.addCarrierConfigChangedListener(mSimpleExecutor, carrierConfigListener));

            PhoneStateListener phoneStateListener = new PhoneStateListener();
            assertThrows(NullPointerException.class, () ->
                    trm.listenFromListener(0, false, false, mContext.getOpPackageName(),
                            mContext.getAttributionTag(), phoneStateListener, 0, false));

            TelephonyCallback telephonyCallback = new TelephonyCallbackWrapper();
            assertThrows(NullPointerException.class, () ->
                    trm.registerTelephonyCallback(false, false, mSimpleExecutor, 0,
                            mContext.getOpPackageName(), mContext.getAttributionTag(),
                            telephonyCallback, false));
        } finally {
            mServiceManagerMockedServices.put("telephony.registry",
                    mTelephonyRegistry.asBinder());
            field.set(null, originalRegistry);
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_FIX_REGISTRY_SERVICE_NULL_CRASH)
    public void testTelephonyRegistryManager_serviceRecovery_flagEnabled() throws Exception {
        ITelephonyRegistry mockDeadRegistry = mock(ITelephonyRegistry.class);
        IBinder mockDeadBinder = mock(IBinder.class);
        when(mockDeadRegistry.asBinder()).thenReturn(mockDeadBinder);
        when(mockDeadBinder.isBinderAlive()).thenReturn(false);
        when(mockDeadBinder.queryLocalInterface(anyString())).thenReturn(mockDeadRegistry);

        Field field = TelephonyRegistryManager.class.getDeclaredField("sRegistry");
        field.setAccessible(true);
        ITelephonyRegistry originalRegistry = (ITelephonyRegistry) field.get(null);

        mServiceManagerMockedServices.put("telephony.registry", mockDeadBinder);
        try {
            TelephonyRegistryManager trm = new TelephonyRegistryManager(mContext);
            field.set(null, mockDeadRegistry);

            // 1. Initial attempt fails gracefully when binder is dead
            SubscriptionManager.OnOpportunisticSubscriptionsChangedListener oppListener =
                    new SubscriptionManager.OnOpportunisticSubscriptionsChangedListener();
            trm.addOnOpportunisticSubscriptionsChangedListener(oppListener, mSimpleExecutor);

            // 2. Service recovers: replace with live mock registry in ServiceManager
            mServiceManagerMockedServices.put("telephony.registry", mTelephonyRegistry.asBinder());

            // 3. Subsequent registration should rebind and succeed
            trm.addOnOpportunisticSubscriptionsChangedListener(oppListener, mSimpleExecutor);

            Field oppMapField = TelephonyRegistryManager.class.getDeclaredField(
                    "mOpportunisticSubscriptionChangedListenerMap");
            oppMapField.setAccessible(true);
            Map<?, ?> oppMap = (Map<?, ?>) oppMapField.get(trm);
            assertTrue("Map should contain listener after service recovery",
                    oppMap.containsKey(oppListener));
            trm.removeOnOpportunisticSubscriptionsChangedListener(oppListener);
        } finally {
            mServiceManagerMockedServices.put("telephony.registry",
                    mTelephonyRegistry.asBinder());
            field.set(null, originalRegistry);
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_FIX_REGISTRY_SERVICE_NULL_CRASH)
    public void testRemoveSatelliteStateChangeListener_nullRegistry_removesFromLocalMap()
            throws Exception {
        ITelephonyRegistry mockAliveRegistry = mock(ITelephonyRegistry.class);
        IBinder mockAliveBinder = mock(IBinder.class);
        when(mockAliveRegistry.asBinder()).thenReturn(mockAliveBinder);
        when(mockAliveBinder.isBinderAlive()).thenReturn(true);
        when(mockAliveBinder.queryLocalInterface(anyString())).thenReturn(mockAliveRegistry);

        ITelephonyRegistry mockDeadRegistry = mock(ITelephonyRegistry.class);
        IBinder mockDeadBinder = mock(IBinder.class);
        when(mockDeadRegistry.asBinder()).thenReturn(mockDeadBinder);
        when(mockDeadBinder.isBinderAlive()).thenReturn(false);

        Field registryField = TelephonyRegistryManager.class.getDeclaredField("sRegistry");
        registryField.setAccessible(true);
        ITelephonyRegistry originalRegistry = (ITelephonyRegistry) registryField.get(null);

        Field mapField = TelephonyRegistryManager.class.getDeclaredField(
                "sSatelliteStateChangeListeners");
        mapField.setAccessible(true);
        Map<?, ?> map = (Map<?, ?>) mapField.get(null);

        SatelliteStateChangeListener listener = isEnabled -> {};
        try {
            TelephonyRegistryManager trm = new TelephonyRegistryManager(mContext);

            // 1. Add listener with valid mock registry
            registryField.set(null, mockAliveRegistry);
            trm.addSatelliteStateChangeListener(mSimpleExecutor, listener);

            synchronized (map) {
                assertTrue("Map should contain listener after addition",
                        map.containsKey(listener));
            }

            // 2. Simulate dead/null registry (e.g. system server crash)
            registryField.set(null, mockDeadRegistry);

            // 3. Remove listener while registry is null/invalid
            trm.removeSatelliteStateChangeListener(listener);

            // 4. Assert listener was removed from local map
            synchronized (map) {
                assertFalse("Map must not contain listener after removal when registry is invalid",
                        map.containsKey(listener));
            }
        } finally {
            synchronized (map) {
                map.remove(listener);
            }
            registryField.set(null, originalRegistry);
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_FIX_REGISTRY_SERVICE_NULL_CRASH)
    public void testRemoveCarrierPrivilegesCallback_nullRegistry_removesFromLocalMap()
            throws Exception {
        ITelephonyRegistry mockAliveRegistry = mock(ITelephonyRegistry.class);
        IBinder mockAliveBinder = mock(IBinder.class);
        when(mockAliveRegistry.asBinder()).thenReturn(mockAliveBinder);
        when(mockAliveBinder.isBinderAlive()).thenReturn(true);
        when(mockAliveBinder.queryLocalInterface(anyString())).thenReturn(mockAliveRegistry);

        ITelephonyRegistry mockDeadRegistry = mock(ITelephonyRegistry.class);
        IBinder mockDeadBinder = mock(IBinder.class);
        when(mockDeadRegistry.asBinder()).thenReturn(mockDeadBinder);
        when(mockDeadBinder.isBinderAlive()).thenReturn(false);

        Field registryField = TelephonyRegistryManager.class.getDeclaredField("sRegistry");
        registryField.setAccessible(true);
        ITelephonyRegistry originalRegistry = (ITelephonyRegistry) registryField.get(null);

        Field mapField = TelephonyRegistryManager.class.getDeclaredField(
                "sCarrierPrivilegeCallbacks");
        mapField.setAccessible(true);
        Map<?, ?> map = (Map<?, ?>) mapField.get(null);

        TelephonyManager.CarrierPrivilegesCallback callback =
                new TelephonyManager.CarrierPrivilegesCallback() {
                    @Override
                    public void onCarrierPrivilegesChanged(
                            @NonNull Set<String> pkgNames, @NonNull Set<Integer> uids) {}
                };
        try {
            TelephonyRegistryManager trm = new TelephonyRegistryManager(mContext);

            // 1. Add callback with valid mock registry
            registryField.set(null, mockAliveRegistry);
            trm.addCarrierPrivilegesCallback(0, mSimpleExecutor, callback);

            synchronized (map) {
                assertTrue("Map should contain callback after addition",
                        map.containsKey(callback));
            }

            // 2. Simulate dead/null registry (e.g. system server crash)
            registryField.set(null, mockDeadRegistry);

            // 3. Remove callback while registry is null/invalid
            trm.removeCarrierPrivilegesCallback(callback);

            // 4. Assert callback was removed from local map
            synchronized (map) {
                assertFalse("Map must not contain callback after removal when registry is invalid",
                        map.containsKey(callback));
            }
        } finally {
            synchronized (map) {
                map.remove(callback);
            }
            registryField.set(null, originalRegistry);
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_FIX_REGISTRY_SERVICE_NULL_CRASH)
    public void testRemoveCarrierConfigChangedListener_nullRegistry_removesFromLocalMap()
            throws Exception {
        ITelephonyRegistry mockAliveRegistry = mock(ITelephonyRegistry.class);
        IBinder mockAliveBinder = mock(IBinder.class);
        when(mockAliveRegistry.asBinder()).thenReturn(mockAliveBinder);
        when(mockAliveBinder.isBinderAlive()).thenReturn(true);
        when(mockAliveBinder.queryLocalInterface(anyString())).thenReturn(mockAliveRegistry);

        ITelephonyRegistry mockDeadRegistry = mock(ITelephonyRegistry.class);
        IBinder mockDeadBinder = mock(IBinder.class);
        when(mockDeadRegistry.asBinder()).thenReturn(mockDeadBinder);
        when(mockDeadBinder.isBinderAlive()).thenReturn(false);

        Field registryField = TelephonyRegistryManager.class.getDeclaredField("sRegistry");
        registryField.setAccessible(true);
        ITelephonyRegistry originalRegistry = (ITelephonyRegistry) registryField.get(null);

        CarrierConfigManager.CarrierConfigChangeListener listener =
                (slotIndex, subId, carrierId, specificCarrierId) -> {};
        try {
            TelephonyRegistryManager trm = new TelephonyRegistryManager(mContext);

            Field mapField = TelephonyRegistryManager.class.getDeclaredField(
                    "mCarrierConfigChangeListenerMap");
            mapField.setAccessible(true);
            Map<?, ?> map = (Map<?, ?>) mapField.get(trm);

            // 1. Add listener with valid mock registry
            registryField.set(null, mockAliveRegistry);
            trm.addCarrierConfigChangedListener(mSimpleExecutor, listener);

            assertTrue("Map should contain listener after addition", map.containsKey(listener));

            // 2. Simulate dead/null registry (e.g. system server crash)
            registryField.set(null, mockDeadRegistry);

            // 3. Remove listener while registry is null/invalid
            trm.removeCarrierConfigChangedListener(listener);

            // 4. Assert listener was removed from local map
            assertFalse("Map must not contain listener after removal when registry is invalid",
                    map.containsKey(listener));
        } finally {
            registryField.set(null, originalRegistry);
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_FIX_REGISTRY_SERVICE_NULL_CRASH)
    public void testRemoveSubscriptionsChangedListener_nullRegistry_removesFromLocalMap()
            throws Exception {
        ITelephonyRegistry mockAliveRegistry = mock(ITelephonyRegistry.class);
        IBinder mockAliveBinder = mock(IBinder.class);
        when(mockAliveRegistry.asBinder()).thenReturn(mockAliveBinder);
        when(mockAliveBinder.isBinderAlive()).thenReturn(true);
        when(mockAliveBinder.queryLocalInterface(anyString())).thenReturn(mockAliveRegistry);

        ITelephonyRegistry mockDeadRegistry = mock(ITelephonyRegistry.class);
        IBinder mockDeadBinder = mock(IBinder.class);
        when(mockDeadRegistry.asBinder()).thenReturn(mockDeadBinder);
        when(mockDeadBinder.isBinderAlive()).thenReturn(false);

        Field registryField = TelephonyRegistryManager.class.getDeclaredField("sRegistry");
        registryField.setAccessible(true);
        ITelephonyRegistry originalRegistry = (ITelephonyRegistry) registryField.get(null);

        SubscriptionManager.OnSubscriptionsChangedListener listener =
                new SubscriptionManager.OnSubscriptionsChangedListener();
        try {
            TelephonyRegistryManager trm = new TelephonyRegistryManager(mContext);

            Field mapField = TelephonyRegistryManager.class.getDeclaredField(
                    "mSubscriptionChangedListenerMap");
            mapField.setAccessible(true);
            Map<?, ?> map = (Map<?, ?>) mapField.get(trm);

            // 1. Add listener with valid mock registry
            registryField.set(null, mockAliveRegistry);
            trm.addOnSubscriptionsChangedListener(listener, mSimpleExecutor);

            assertTrue("Map should contain listener after addition", map.containsKey(listener));

            // 2. Simulate dead/null registry (e.g. system server crash)
            registryField.set(null, mockDeadRegistry);

            // 3. Remove listener while registry is null/invalid
            trm.removeOnSubscriptionsChangedListener(listener);

            // 4. Assert listener was removed from local map
            assertFalse("Map must not contain listener after removal when registry is invalid",
                    map.containsKey(listener));
        } finally {
            registryField.set(null, originalRegistry);
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_FIX_REGISTRY_SERVICE_NULL_CRASH)
    public void
            testRemoveOpportunisticSubscriptionsChangedListener_nullRegistry_removesFromLocalMap()
            throws Exception {
        ITelephonyRegistry mockAliveRegistry = mock(ITelephonyRegistry.class);
        IBinder mockAliveBinder = mock(IBinder.class);
        when(mockAliveRegistry.asBinder()).thenReturn(mockAliveBinder);
        when(mockAliveBinder.isBinderAlive()).thenReturn(true);
        when(mockAliveBinder.queryLocalInterface(anyString())).thenReturn(mockAliveRegistry);

        ITelephonyRegistry mockDeadRegistry = mock(ITelephonyRegistry.class);
        IBinder mockDeadBinder = mock(IBinder.class);
        when(mockDeadRegistry.asBinder()).thenReturn(mockDeadBinder);
        when(mockDeadBinder.isBinderAlive()).thenReturn(false);

        Field registryField = TelephonyRegistryManager.class.getDeclaredField("sRegistry");
        registryField.setAccessible(true);
        ITelephonyRegistry originalRegistry = (ITelephonyRegistry) registryField.get(null);

        SubscriptionManager.OnOpportunisticSubscriptionsChangedListener listener =
                new SubscriptionManager.OnOpportunisticSubscriptionsChangedListener();
        try {
            TelephonyRegistryManager trm = new TelephonyRegistryManager(mContext);

            Field mapField = TelephonyRegistryManager.class.getDeclaredField(
                    "mOpportunisticSubscriptionChangedListenerMap");
            mapField.setAccessible(true);
            Map<?, ?> map = (Map<?, ?>) mapField.get(trm);

            // 1. Add listener with valid mock registry
            registryField.set(null, mockAliveRegistry);
            trm.addOnOpportunisticSubscriptionsChangedListener(listener, mSimpleExecutor);

            assertTrue("Map should contain listener after addition", map.containsKey(listener));

            // 2. Simulate dead/null registry (e.g. system server crash)
            registryField.set(null, mockDeadRegistry);

            // 3. Remove listener while registry is null/invalid
            trm.removeOnOpportunisticSubscriptionsChangedListener(listener);

            // 4. Assert listener was removed from local map
            assertFalse("Map must not contain listener after removal when registry is invalid",
                    map.containsKey(listener));
        } finally {
            registryField.set(null, originalRegistry);
        }
    }

}


