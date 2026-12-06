/*
 * Copyright (C) 2023 The Android Open Source Project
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

import static android.hardware.devicestate.DeviceState.PROPERTY_FOLDABLE_DISPLAY_CONFIGURATION_INNER_PRIMARY;
import static android.hardware.devicestate.DeviceState.PROPERTY_FOLDABLE_DISPLAY_CONFIGURATION_OUTER_PRIMARY;
import static android.hardware.devicestate.DeviceState.PROPERTY_FOLDABLE_HARDWARE_CONFIGURATION_FOLD_IN_CLOSED;
import static android.hardware.devicestate.DeviceState.PROPERTY_FOLDABLE_HARDWARE_CONFIGURATION_FOLD_IN_OPEN;
import static android.hardware.devicestate.feature.flags.Flags.FLAG_DEVICE_STATE_PROPERTY_MIGRATION;
import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC;
import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID;
import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_CONFIG_APPLIED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_NOTIFICATION_HYSTERESIS_SEC_INT;
import static android.telephony.CarrierConfigManager.KEY_EMERGENCY_CALL_TO_SATELLITE_T911_HANDOVER_TIMEOUT_MILLIS_INT;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT;
import static android.telephony.CarrierConfigManager.KEY_OVERRIDE_SATELLITE_AS_UNCONSTRAINED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_NIDD_APN_NAME_STRING;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ROAMING_TURN_OFF_SESSION_FOR_EMERGENCY_CALL_BOOL;
import static android.telephony.CarrierConfigManager.SATELLITE_DATA_SUPPORT_ALL;
import static android.telephony.CarrierConfigManager.SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED;
import static android.telephony.CarrierConfigManager.SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED;
import static android.telephony.NetworkRegistrationInfo.SERVICE_TYPE_DATA;
import static android.telephony.NetworkRegistrationInfo.SERVICE_TYPE_MMS;
import static android.telephony.NetworkRegistrationInfo.SERVICE_TYPE_SMS;
import static android.telephony.NetworkRegistrationInfo.SERVICE_TYPE_VOICE;
import static android.telephony.SubscriptionManager.SATELLITE_ATTACH_ENABLED_FOR_CARRIER;
import static android.telephony.SubscriptionManager.SATELLITE_ENTITLEMENT_STATUS;
import static android.telephony.satellite.NtnSignalStrength.NTN_SIGNAL_STRENGTH_GOOD;
import static android.telephony.satellite.NtnSignalStrength.NTN_SIGNAL_STRENGTH_GREAT;
import static android.telephony.satellite.NtnSignalStrength.NTN_SIGNAL_STRENGTH_NONE;
import static android.telephony.satellite.NtnSignalStrength.NTN_SIGNAL_STRENGTH_POOR;
import static android.telephony.satellite.SatelliteManager.EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_SOS;
import static android.telephony.satellite.SatelliteManager.EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911;
import static android.telephony.satellite.SatelliteManager.KEY_DEMO_MODE_ENABLED;
import static android.telephony.satellite.SatelliteManager.KEY_DEPROVISION_SATELLITE_TOKENS;
import static android.telephony.satellite.SatelliteManager.KEY_EMERGENCY_MODE_ENABLED;
import static android.telephony.satellite.SatelliteManager.KEY_NTN_SIGNAL_STRENGTH;
import static android.telephony.satellite.SatelliteManager.KEY_PROVISION_SATELLITE_TOKENS;
import static android.telephony.satellite.SatelliteManager.KEY_REQUEST_PROVISION_SUBSCRIBER_ID_TOKEN;
import static android.telephony.satellite.SatelliteManager.KEY_SATELLITE_CAPABILITIES;
import static android.telephony.satellite.SatelliteManager.KEY_SATELLITE_COMMUNICATION_ALLOWED;
import static android.telephony.satellite.SatelliteManager.KEY_SATELLITE_ENABLED;
import static android.telephony.satellite.SatelliteManager.KEY_SATELLITE_NEXT_VISIBILITY;
import static android.telephony.satellite.SatelliteManager.KEY_SATELLITE_PROVISIONED;
import static android.telephony.satellite.SatelliteManager.KEY_SATELLITE_SUPPORTED;
import static android.telephony.satellite.SatelliteManager.METADATA_SATELLITE_MANUAL_CONNECT_P2P_SUPPORT;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_EMTC_NTN;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_PROPRIETARY;
import static android.telephony.satellite.SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_ENTITLEMENT;
import static android.telephony.satellite.SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION;
import static android.telephony.satellite.SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER;
import static android.telephony.satellite.SatelliteManager.SATELLITE_MODEM_STATE_CONNECTED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_MODEM_STATE_NOT_CONNECTED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_MODEM_STATE_OFF;
import static android.telephony.satellite.SatelliteManager.SATELLITE_MODEM_STATE_UNAVAILABLE;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_DISABLE_IN_PROGRESS;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_EMERGENCY_CALL_IN_PROGRESS;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_ERROR;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_INVALID_ARGUMENTS;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_INVALID_MODEM_STATE;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_INVALID_TELEPHONY_STATE;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_MODEM_TIMEOUT;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_NOT_SUPPORTED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_NO_RESOURCES;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_RADIO_NOT_AVAILABLE;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_REQUEST_ABORTED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_REQUEST_IN_PROGRESS;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_REQUEST_NOT_SUPPORTED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_SERVICE_NOT_PROVISIONED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_SUCCESS;

import static com.android.internal.telephony.satellite.SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_AUTOMATIC;
import static com.android.internal.telephony.satellite.SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_MANUAL;
import static com.android.internal.telephony.satellite.SatelliteConstants.SATELLITE_ENTITLEMENT_SERVICE_POLICY_CONSTRAINED;
import static com.android.internal.telephony.satellite.SatelliteConstants.SATELLITE_ENTITLEMENT_SERVICE_POLICY_UNCONSTRAINED;
import static com.android.internal.telephony.satellite.SatelliteConstants.SESSION_NTN_CONNECT_TYPE_AUTOMATIC;
import static com.android.internal.telephony.satellite.SatelliteConstants.SESSION_NTN_CONNECT_TYPE_MANUAL;
import static com.android.internal.telephony.satellite.SatelliteController.DEFAULT_CARRIER_EMERGENCY_CALL_WAIT_FOR_CONNECTION_TIMEOUT_MILLIS;
import static com.android.internal.telephony.satellite.SatelliteController.SATELLITE_DATA_PLAN_METERED;
import static com.android.internal.telephony.satellite.SatelliteController.SATELLITE_DATA_PLAN_UNMETERED;
import static com.android.internal.telephony.satellite.SatelliteController.SATELLITE_MODE_ENABLED_FALSE;
import static com.android.internal.telephony.satellite.SatelliteController.SATELLITE_MODE_ENABLED_TRUE;
import static com.android.internal.telephony.satellite.SatelliteController.SatellitePerPlmnConfiguration;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.StatusBarManager;
import android.app.usage.NetworkStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.hardware.devicestate.DeviceState;
import android.location.LocationManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.AsyncResult;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ICancellationSignal;
import android.os.Looper;
import android.os.Message;
import android.os.OutcomeReceiver;
import android.os.PersistableBundle;
import android.os.RemoteException;
import android.os.ResultReceiver;
import android.os.WorkSource;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.telephony.AccessNetworkConstants;
import android.telephony.CarrierConfigManager;
import android.telephony.CellSignalStrength;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.Rlog;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.satellite.EarfcnRange;
import android.telephony.satellite.EnableRequestAttributes;
import android.telephony.satellite.INtnSignalStrengthCallback;
import android.telephony.satellite.ISatelliteCapabilitiesCallback;
import android.telephony.satellite.ISatelliteDatagramCallback;
import android.telephony.satellite.ISatelliteModemStateCallback;
import android.telephony.satellite.ISatelliteProvisionStateCallback;
import android.telephony.satellite.ISatelliteTransmissionUpdateCallback;
import android.telephony.satellite.ISelectedNbIotSatelliteSubscriptionCallback;
import android.telephony.satellite.NtnSignalStrength;
import android.telephony.satellite.PointingUiAppLaunchIntentAttributes;
import android.telephony.satellite.SatelliteAccessConfiguration;
import android.telephony.satellite.SatelliteCapabilities;
import android.telephony.satellite.SatelliteDatagram;
import android.telephony.satellite.SatelliteInfo;
import android.telephony.satellite.SatelliteManager;
import android.telephony.satellite.SatelliteManager.SatelliteException;
import android.telephony.satellite.SatelliteModemEnableRequestAttributes;
import android.telephony.satellite.SatellitePosition;
import android.telephony.satellite.SatelliteSubscriberInfo;
import android.telephony.satellite.SatelliteSubscriberProvisionStatus;
import android.telephony.satellite.SatelliteSubscriptionInfo;
import android.telephony.satellite.SystemSelectionSpecifier;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;
import android.util.IntArray;
import android.util.Pair;

import com.android.internal.R;
import com.android.internal.telephony.HalVersion;
import com.android.internal.telephony.IBooleanConsumer;
import com.android.internal.telephony.IIntegerConsumer;
import com.android.internal.telephony.IVoidConsumer;
import com.android.internal.telephony.Phone;
import com.android.internal.telephony.PhoneFactory;
import com.android.internal.telephony.TelephonyCountryDetector;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.configupdate.ConfigProviderAdaptor;
import com.android.internal.telephony.configupdate.TelephonyConfigUpdateInstallReceiver;
import com.android.internal.telephony.flags.FeatureFlags;
import com.android.internal.telephony.metrics.SatelliteStats;
import com.android.internal.telephony.satellite.metrics.CarrierRoamingSatelliteControllerStats;
import com.android.internal.telephony.satellite.metrics.CarrierRoamingSatelliteSessionStats;
import com.android.internal.telephony.satellite.metrics.ControllerMetricsStats;
import com.android.internal.telephony.satellite.metrics.ProvisionMetricsStats;
import com.android.internal.telephony.satellite.metrics.SessionMetricsStats;
import com.android.internal.telephony.subscription.SubscriptionInfoInternal;
import com.android.internal.telephony.subscription.SubscriptionManagerService;
import com.android.internal.telephony.util.WorkerThread;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class SatelliteControllerTest extends TelephonyTest {
    private static final String TAG = "SatelliteControllerTest";

    private static final long TIMEOUT = 500;
    private static final int SUB_ID = 0;
    private static final int SUB_ID1 = 1;
    private static final int MAX_BYTES_PER_OUT_GOING_DATAGRAM = 339;
    private static final String TEST_SATELLITE_TOKEN = "TEST_SATELLITE_TOKEN";
    private static final String TEST_NEXT_SATELLITE_TOKEN = "TEST_NEXT_SATELLITE_TOKEN";
    private static final String[] EMPTY_STRING_ARRAY = {};
    private static final List<String> EMPTY_STRING_LIST = new ArrayList<>();
    private static final String SATELLITE_SYSTEM_NOTIFICATION_DONE_KEY =
            "satellite_system_notification_done_key";
    private static final int[] ACTIVE_SUB_IDS = {SUB_ID};
    private static final int TEST_WAIT_FOR_SATELLITE_ENABLING_RESPONSE_TIMEOUT_MILLIS =
            (int) TimeUnit.SECONDS.toMillis(60);
    private static final int TEST_WAIT_FOR_CELLULAR_MODEM_OFF_TIMEOUT_MILLIS =
            (int) TimeUnit.SECONDS.toMillis(60);
    private static final Set<String> TEST_ALL_SATELLITE_PLMN_SET = new HashSet<>(
            Arrays.asList("310830", "313210"));
    private static final int CARRIER_ID_1 = 10;
    private static final int CARRIER_ID_2 = 11;
    private static final int[] SUPPORTED_SERVICES_1 = {2};
    private static final int[] SUPPORTED_SERVICES_2 = {1, 3};
    private static final String TEST_APP_1 = "test.app1";
    private static final String TEST_APP_2 = "test.app2";
    private static final String TEST_APP_3 = "test.app3";
    private static final List<String> SATELLITE_APPS_1 = List.of(TEST_APP_1, TEST_APP_2);
    private static final List<String> SATELLITE_APPS_2 = List.of(TEST_APP_2, TEST_APP_3);
    private static final String SATELLITE_PLMN_1 = "011333";
    private static final String SATELLITE_PLMN_2 = "213543";
    private List<Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener>>
            mCarrierConfigChangedListenerList = new ArrayList<>();

    private static final List<Integer> VALID_GLOBAL_CONNECT_TYPES = Arrays.asList(
            SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_AUTOMATIC,
            SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_MANUAL,
            SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_HYBRID,
            SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_UNKNOWN);

    private static final List<Integer> VALID_SESSION_CONNECT_TYPES = Arrays.asList(
            SatelliteConstants.SESSION_NTN_CONNECT_TYPE_AUTOMATIC,
            SatelliteConstants.SESSION_NTN_CONNECT_TYPE_MANUAL,
            SatelliteConstants.SESSION_NTN_CONNECT_TYPE_UNKNOWN);
    private TestSatelliteController mSatelliteControllerUT;
    private TestSharedPreferences mSharedPreferences;
    private PersistableBundle mCarrierConfigBundle;
    private ServiceState mServiceState2;

    private SubscriptionInfo testSubscriptionInfo;
    private SubscriptionInfo testSubscriptionInfo2;

    @Mock private TestSatelliteController mMockSatelliteController;
    @Mock private TelephonyCountryDetector mMockCountryDetector;
    @Mock private DatagramControllerTest.TestDatagramController mMockDatagramController;
    @Mock private SatelliteModemInterface mMockSatelliteModemInterface;
    @Mock private SatelliteSessionController mMockSatelliteSessionController;
    @Mock private PointingAppControllerTest.TestPointingAppController mMockPointingAppController;
    @Mock private ControllerMetricsStats mMockControllerMetricsStats;
    @Mock private CarrierRoamingSatelliteControllerStats
            mMockCarrierRoamingSatelliteControllerStats;
    @Mock private ProvisionMetricsStats mMockProvisionMetricsStats;
    @Mock private SessionMetricsStats mMockSessionMetricsStats;
    @Mock private SubscriptionManagerService mMockSubscriptionManagerService;
    @Mock private NotificationManager mMockNotificationManager;
    @Mock private StatusBarManager mMockStatusBarManager;
    private List<Integer> mIIntegerConsumerResults =  new ArrayList<>();
    @Mock private ISatelliteTransmissionUpdateCallback mStartTransmissionUpdateCallback;
    @Mock private ISatelliteTransmissionUpdateCallback mStopTransmissionUpdateCallback;
    @Mock private FeatureFlags mFeatureFlags;
    @Mock private TelephonyConfigUpdateInstallReceiver mMockTelephonyConfigUpdateInstallReceiver;
    @Mock private SatelliteConfigParser mMockConfigParser;
    @Mock private CellSignalStrength mCellSignalStrength;
    @Mock private SatelliteConfig mMockConfig;
    @Mock private DemoSimulator mMockDemoSimulator;
    @Mock private Resources mResources;
    @Mock private SubscriptionManager mSubscriptionManager;
    @Mock private SubscriptionInfo mSubscriptionInfo;
    @Mock private PackageManager mMockPManager;
    @Mock private Intent mMockLocationIntent;
    @Mock private AlarmManager mMockAlarmManager;
    @Mock private SatelliteStats mMockSatelliteStats;

    @Captor
    private ArgumentCaptor<AlarmManager.OnAlarmListener> mAlarmListenerCaptor;
    @Captor
    private ArgumentCaptor<ConfigProviderAdaptor.Callback> mConfigUpdateCallbackCaptor;

    private Semaphore mIIntegerConsumerSemaphore = new Semaphore(0);
    private IIntegerConsumer mIIntegerConsumer = new IIntegerConsumer.Stub() {
        @Override
        public void accept(int result) {
            logd("mIIntegerConsumer: result=" + result);
            mIIntegerConsumerResults.add(result);
            try {
                mIIntegerConsumerSemaphore.release();
            } catch (Exception ex) {
                loge("mIIntegerConsumer: Got exception in releasing semaphore, ex=" + ex);
            }
        }
    };

    private boolean mIsSatelliteServiceSupported = true;
    private boolean mIsPointingRequired = true;
    private Set<Integer> mSupportedRadioTechnologies = new HashSet<>(Arrays.asList(
            NT_RADIO_TECHNOLOGY_NR_NTN,
            NT_RADIO_TECHNOLOGY_EMTC_NTN,
            NT_RADIO_TECHNOLOGY_NB_IOT_NTN,
            NT_RADIO_TECHNOLOGY_PROPRIETARY));
    private SatelliteCapabilities mSatelliteCapabilities = new SatelliteCapabilities(
            mSupportedRadioTechnologies, mIsPointingRequired, MAX_BYTES_PER_OUT_GOING_DATAGRAM,
            new HashMap<>());
    private SatelliteCapabilities mEmptySatelliteCapabilities = new SatelliteCapabilities(
            new HashSet<>(), mIsPointingRequired, MAX_BYTES_PER_OUT_GOING_DATAGRAM,
            new HashMap<>());

    private TestSubscriptionManager mTestSubscriptionManager;
    final int mCarrierId = 0;
    final String mImsi = "1234567890123";
    final String mNiddApn = "testApn";
    final String mMsisdn = "0987654321";
    final String mSubscriberId = mImsi.substring(0, 6) + mMsisdn;
    final String mIccId = "1000000000000001";
    final String mIccId2 = "2000000000000002";
    final String mImsi2 = "2345678901234";
    final String mMsisdn2 = "9876543210";
    final String mSubscriberId2 = mIccId2;

    private Semaphore mSatelliteCapabilitiesSemaphore = new Semaphore(0);
    private SatelliteCapabilities mQueriedSatelliteCapabilities = null;
    private int mQueriedSatelliteCapabilitiesResultCode = SATELLITE_RESULT_SUCCESS;
    private ResultReceiver mSatelliteCapabilitiesReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mQueriedSatelliteCapabilitiesResultCode = resultCode;
            logd("mSatelliteCapabilitiesReceiver: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_SATELLITE_CAPABILITIES)) {
                    mQueriedSatelliteCapabilities = resultData.getParcelable(
                            KEY_SATELLITE_CAPABILITIES, SatelliteCapabilities.class);
                } else {
                    loge("KEY_SATELLITE_SUPPORTED does not exist.");
                    mQueriedSatelliteCapabilities = null;
                }
            } else {
                mQueriedSatelliteCapabilities = null;
            }
            try {
                mSatelliteCapabilitiesSemaphore.release();
            } catch (Exception ex) {
                loge("mSatelliteCapabilitiesReceiver: Got exception in releasing semaphore, ex="
                        + ex);
            }
        }
    };

    private boolean mQueriedSatelliteSupported = false;
    private int mQueriedSatelliteSupportedResultCode = SATELLITE_RESULT_SUCCESS;
    private Semaphore mSatelliteSupportSemaphore = new Semaphore(0);
    private ResultReceiver mSatelliteSupportReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mQueriedSatelliteSupportedResultCode = resultCode;
            logd("mSatelliteSupportReceiver: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_SATELLITE_SUPPORTED)) {
                    mQueriedSatelliteSupported = resultData.getBoolean(KEY_SATELLITE_SUPPORTED);
                } else {
                    loge("KEY_SATELLITE_SUPPORTED does not exist.");
                    mQueriedSatelliteSupported = false;
                }
            } else {
                mQueriedSatelliteSupported = false;
            }
            try {
                mSatelliteSupportSemaphore.release();
            } catch (Exception ex) {
                loge("mSatelliteSupportReceiver: Got exception in releasing semaphore, ex=" + ex);
            }
        }
    };

    private boolean mQueriedIsSatelliteEnabled = false;
    private int mQueriedIsSatelliteEnabledResultCode = SATELLITE_RESULT_SUCCESS;
    private Semaphore mIsSatelliteEnabledSemaphore = new Semaphore(0);
    private ResultReceiver mIsSatelliteEnabledReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            logd("mIsSatelliteEnabledReceiver: resultCode=" + resultCode);
            mQueriedIsSatelliteEnabledResultCode = resultCode;
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_SATELLITE_ENABLED)) {
                    mQueriedIsSatelliteEnabled = resultData.getBoolean(KEY_SATELLITE_ENABLED);
                } else {
                    loge("KEY_SATELLITE_ENABLED does not exist.");
                    mQueriedIsSatelliteEnabled = false;
                }
            } else {
                mQueriedIsSatelliteEnabled = false;
            }
            try {
                mIsSatelliteEnabledSemaphore.release();
            } catch (Exception ex) {
                loge("mIsSatelliteEnabledReceiver: Got exception in releasing semaphore, ex=" + ex);
            }
        }
    };

    private boolean mQueriedIsDemoModeEnabled = false;
    private int mQueriedIsDemoModeEnabledResultCode = SATELLITE_RESULT_SUCCESS;
    private Semaphore mIsDemoModeEnabledSemaphore = new Semaphore(0);
    private ResultReceiver mIsDemoModeEnabledReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mQueriedIsDemoModeEnabledResultCode = resultCode;
            logd("mIsDemoModeEnabledReceiver: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_DEMO_MODE_ENABLED)) {
                    mQueriedIsDemoModeEnabled = resultData.getBoolean(KEY_DEMO_MODE_ENABLED);
                } else {
                    loge("KEY_DEMO_MODE_ENABLED does not exist.");
                    mQueriedIsDemoModeEnabled = false;
                }
            } else {
                mQueriedIsDemoModeEnabled = false;
            }
            try {
                mIsDemoModeEnabledSemaphore.release();
            } catch (Exception ex) {
                loge("mIsDemoModeEnabledReceiver: Got exception in releasing semaphore, ex=" + ex);
            }
        }
    };

    private boolean mQueriedIsSatelliteProvisioned = false;
    private int mQueriedIsSatelliteProvisionedResultCode = SATELLITE_RESULT_SUCCESS;
    private Semaphore mIsSatelliteProvisionedSemaphore = new Semaphore(0);
    private ResultReceiver mIsSatelliteProvisionedReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mQueriedIsSatelliteProvisionedResultCode = resultCode;
            logd("mIsSatelliteProvisionedReceiver: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_SATELLITE_PROVISIONED)) {
                    mQueriedIsSatelliteProvisioned =
                            resultData.getBoolean(KEY_SATELLITE_PROVISIONED);
                } else {
                    loge("KEY_SATELLITE_PROVISIONED does not exist.");
                    mQueriedIsSatelliteProvisioned = false;
                }
            } else {
                mQueriedIsSatelliteProvisioned = false;
            }
            try {
                mIsSatelliteProvisionedSemaphore.release();
            } catch (Exception ex) {
                loge("mIsSatelliteProvisionedReceiver: Got exception in releasing semaphore ex="
                        + ex);
            }
        }
    };

    private boolean mQueriedSatelliteAllowed = false;
    private int mQueriedSatelliteAllowedResultCode = SATELLITE_RESULT_SUCCESS;
    private Semaphore mSatelliteAllowedSemaphore = new Semaphore(0);
    private ResultReceiver mSatelliteAllowedReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mQueriedSatelliteAllowedResultCode = resultCode;
            logd("mSatelliteAllowedReceiver: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_SATELLITE_COMMUNICATION_ALLOWED)) {
                    mQueriedSatelliteAllowed = resultData.getBoolean(
                            KEY_SATELLITE_COMMUNICATION_ALLOWED);
                } else {
                    loge("KEY_SATELLITE_COMMUNICATION_ALLOWED does not exist.");
                    mQueriedSatelliteAllowed = false;
                }
            } else {
                mQueriedSatelliteAllowed = false;
            }
            try {
                mSatelliteAllowedSemaphore.release();
            } catch (Exception ex) {
                loge("mSatelliteAllowedReceiver: Got exception in releasing semaphore, ex=" + ex);
            }
        }
    };

    private int mQueriedSatelliteVisibilityTime = -1;
    private int mSatelliteNextVisibilityTime = 3600;
    private int mQueriedSatelliteVisibilityTimeResultCode = SATELLITE_RESULT_SUCCESS;
    private Semaphore mSatelliteVisibilityTimeSemaphore = new Semaphore(0);
    private ResultReceiver mSatelliteVisibilityTimeReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mQueriedSatelliteVisibilityTimeResultCode = resultCode;
            logd("mSatelliteVisibilityTimeReceiver: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_SATELLITE_NEXT_VISIBILITY)) {
                    mQueriedSatelliteVisibilityTime = resultData.getInt(
                            KEY_SATELLITE_NEXT_VISIBILITY);
                } else {
                    loge("KEY_SATELLITE_NEXT_VISIBILITY does not exist.");
                    mQueriedSatelliteVisibilityTime = -1;
                }
            } else {
                mQueriedSatelliteVisibilityTime = -1;
            }
            try {
                mSatelliteVisibilityTimeSemaphore.release();
            } catch (Exception ex) {
                loge("mSatelliteVisibilityTimeReceiver: Got exception in releasing semaphore, ex="
                        + ex);
            }
        }
    };

    private @NtnSignalStrength.NtnSignalStrengthLevel int mQueriedNtnSignalStrengthLevel =
            NTN_SIGNAL_STRENGTH_NONE;
    private int mQueriedNtnSignalStrengthResultCode = SATELLITE_RESULT_SUCCESS;
    private Semaphore mRequestNtnSignalStrengthSemaphore = new Semaphore(0);
    private ResultReceiver mRequestNtnSignalStrengthReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mQueriedNtnSignalStrengthResultCode = resultCode;
            logd("KEY_NTN_SIGNAL_STRENGTH: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_NTN_SIGNAL_STRENGTH)) {
                    NtnSignalStrength result = resultData.getParcelable(KEY_NTN_SIGNAL_STRENGTH);
                    logd("result.getLevel()=" + result.getLevel());
                    mQueriedNtnSignalStrengthLevel = result.getLevel();
                } else {
                    loge("KEY_NTN_SIGNAL_STRENGTH does not exist.");
                    mQueriedNtnSignalStrengthLevel = NTN_SIGNAL_STRENGTH_NONE;
                }
            } else {
                mQueriedNtnSignalStrengthLevel = NTN_SIGNAL_STRENGTH_NONE;
            }
            try {
                mRequestNtnSignalStrengthSemaphore.release();
            } catch (Exception ex) {
                loge("mRequestNtnSignalStrengthReceiver: Got exception in releasing semaphore, ex="
                        + ex);
            }
        }
    };

    private boolean mRequestIsEmergency = false;
    private ResultReceiver mRequestIsEmergencyReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            logd("requestIsEmergencyReceiver: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_EMERGENCY_MODE_ENABLED)) {
                    mRequestIsEmergency = resultData.getBoolean(
                            KEY_EMERGENCY_MODE_ENABLED);
                } else {
                    loge("KEY_EMERGENCY_MODE_ENABLED does not exist.");

                }
            }
        }
    };

    private int mQueriedSystemSelectionChannelUpdatedResultCode = SATELLITE_RESULT_SUCCESS;
    private Semaphore mSystemSelectionChannelUpdatedSemaphore = new Semaphore(0);
    private ResultReceiver mSystemSelectionChannelUpdatedReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mQueriedSystemSelectionChannelUpdatedResultCode = resultCode;
            try {
                mSystemSelectionChannelUpdatedSemaphore.release();
            } catch (Exception ex) {
                fail("mSystemSelectionChannelUpdatedReceiver: Got exception in releasing "
                        + "semaphore, ex="
                        + ex);
            }
        }
    };

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        MockitoAnnotations.initMocks(this);
        logd(TAG + " Setup!");

        replaceInstance(SatelliteController.class, "sInstance", null,
                mMockSatelliteController);
        replaceInstance(DatagramController.class, "sInstance", null,
                mMockDatagramController);
        replaceInstance(SatelliteModemInterface.class, "sInstance", null,
                mMockSatelliteModemInterface);
        replaceInstance(SatelliteSessionController.class, "sInstance", null,
                mMockSatelliteSessionController);
        replaceInstance(PointingAppController.class, "sInstance", null,
                mMockPointingAppController);
        replaceInstance(ControllerMetricsStats.class, "sInstance", null,
                mMockControllerMetricsStats);
        replaceInstance(CarrierRoamingSatelliteControllerStats.class, "sInstance", null,
                mMockCarrierRoamingSatelliteControllerStats);
        replaceInstance(ProvisionMetricsStats.class, "sInstance", null,
                mMockProvisionMetricsStats);
        replaceInstance(SessionMetricsStats.class, "sInstance", null,
                mMockSessionMetricsStats);
        replaceInstance(SubscriptionManagerService.class, "sInstance", null,
                mMockSubscriptionManagerService);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mPhone, mPhone2});
        replaceInstance(TelephonyConfigUpdateInstallReceiver.class, "sReceiverAdaptorInstance",
                null, mMockTelephonyConfigUpdateInstallReceiver);
        replaceInstance(DemoSimulator.class, "sInstance", null, mMockDemoSimulator);
        replaceInstance(SatelliteStats.class, "sInstance", null, mMockSatelliteStats);

        doNothing().when(mMockSatelliteController).moveSatelliteToOffStateAndCleanUpResources(
                SATELLITE_RESULT_REQUEST_ABORTED);
        mServiceState2 = mock(ServiceState.class);
        when(mPhone.getServiceState()).thenReturn(mServiceState);
        doReturn(SUB_ID).when(mPhone).getSubId();
        when(mPhone.getPhoneId()).thenReturn(0);
        when(mPhone.getSignalStrengthController()).thenReturn(mSignalStrengthController);
        when(mPhone2.getServiceState()).thenReturn(mServiceState2);
        doReturn(SUB_ID1).when(mPhone2).getSubId();
        when(mPhone2.getPhoneId()).thenReturn(1);
        when(mPhone2.getSignalStrengthController()).thenReturn(mSignalStrengthController);
        when(mPhone.getCarrierId()).thenReturn(CARRIER_ID_1);

        doReturn(Context.NETWORK_STATS_SERVICE).when(mContext).getSystemServiceName(
                NetworkStatsManager.class);
        doReturn(mStatsManager).when(mContext).getSystemService(Context.NETWORK_STATS_SERVICE);
        if (mContext.getSystemService(NetworkStatsManager.class) == null) {
            // Test is using mockito-extended
            doReturn(mStatsManager).when(mContext).getSystemService(NetworkStatsManager.class);
        }

        mContextFixture.putStringArrayResource(
                R.array.config_satellite_providers,
                EMPTY_STRING_ARRAY);
        mContextFixture.putIntResource(
                R.integer.config_wait_for_satellite_enabling_response_timeout_millis,
                TEST_WAIT_FOR_SATELLITE_ENABLING_RESPONSE_TIMEOUT_MILLIS);
        mContextFixture.putIntResource(
                R.integer.config_satellite_wait_for_cellular_modem_off_timeout_millis,
                TEST_WAIT_FOR_CELLULAR_MODEM_OFF_TIMEOUT_MILLIS);
        mContextFixture.putIntArrayResource(
                R.array.config_foldedDeviceStates,
                new int[0]);
        mContextFixture.putBooleanResource(
                R.bool.config_support_disable_satellite_while_enable_in_progress, true);
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, true);
        doReturn(ACTIVE_SUB_IDS).when(mMockSubscriptionManagerService).getActiveSubIdList(true);

        mCarrierConfigBundle = mContextFixture.getCarrierConfigBundle();
        doReturn(mCarrierConfigBundle)
                .when(mCarrierConfigManager).getConfigForSubId(anyInt(), any());
        doAnswer(invocation -> {
            Executor executor = invocation.getArgument(0);
            CarrierConfigManager.CarrierConfigChangeListener listener = invocation.getArgument(1);
            mCarrierConfigChangedListenerList.add(new Pair<>(executor, listener));
            return null;
        }).when(mCarrierConfigManager).registerCarrierConfigChangeListener(
                any(Executor.class),
                any(CarrierConfigManager.CarrierConfigChangeListener.class));

        mTestSubscriptionManager = new TestSubscriptionManager();
        doAnswer(invocation -> {
            mTestSubscriptionManager.setIsSatelliteProvisionedForNonIpDatagram(
                    invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(mMockSubscriptionManagerService).setIsSatelliteProvisionedForNonIpDatagram(anyInt(),
                anyBoolean());
        doAnswer(invocation -> mTestSubscriptionManager.isSatelliteProvisionedForNonIpDatagram(
                invocation.getArgument(0))).when(
                mMockSubscriptionManagerService).isSatelliteProvisionedForNonIpDatagram(anyInt());

        mSharedPreferences = new TestSharedPreferences();
        when(mContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mSharedPreferences);
        doReturn(mIsSatelliteServiceSupported)
                .when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForRequestSatelliteCapabilities(
                mSatelliteCapabilities, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_ERROR);
        doNothing().when(mMockDatagramController).setDemoMode(anyBoolean());
        doNothing().when(mMockSatelliteSessionController)
                .onSatelliteEnabledStateChanged(anyBoolean());
        doNothing().when(mMockSatelliteSessionController).onSatelliteModemStateChanged(anyInt());
        doNothing().when(mMockSatelliteSessionController).setDemoMode(anyBoolean());
        doNothing().when(mMockSatelliteSessionController).cleanUpResource();
        doNothing().when(mMockControllerMetricsStats).onSatelliteEnabled();
        doNothing().when(mMockControllerMetricsStats).reportServiceEnablementSuccessCount(
                anyBoolean());
        doNothing().when(mMockControllerMetricsStats).reportServiceEnablementFailCount(
                anyBoolean());
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setInitializationResult(anyInt());
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setSatelliteTechnology(anyInt());
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setTerminationResult(anyInt());
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setInitializationProcessingTime(anyLong());
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setTerminationProcessingTime(anyLong());
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setSessionDurationSec(anyInt());
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setIsDemoMode(anyBoolean());
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setCarrierId(anyInt());
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setSupportedConnectionMode(
                        intThat(lastArg -> VALID_GLOBAL_CONNECT_TYPES.contains(lastArg)));
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setSessionConnectionMode(
                        intThat(lastArg -> VALID_SESSION_CONNECT_TYPES.contains(lastArg)));
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setPlmn(anyString());
        doReturn(mMockSessionMetricsStats)
                .when(mMockSessionMetricsStats).setIsNtnOnlyCarrier(anyBoolean());
        doNothing().when(mMockSessionMetricsStats).reportSessionMetrics();

        doReturn(mMockProvisionMetricsStats).when(mMockProvisionMetricsStats)
                .setResultCode(anyInt());
        doReturn(mMockProvisionMetricsStats).when(mMockProvisionMetricsStats)
                .setIsProvisionRequest(anyBoolean());
        doReturn(mMockProvisionMetricsStats).when(mMockProvisionMetricsStats)
                .setCarrierId(anyInt());
        doReturn(mMockProvisionMetricsStats)
                .when(mMockProvisionMetricsStats).setSupportedConnectionMode(
                        intThat(lastArg -> VALID_GLOBAL_CONNECT_TYPES.contains(lastArg)));
        doReturn(mMockProvisionMetricsStats).when(mMockProvisionMetricsStats)
                .setIsNtnOnlyCarrier(anyBoolean());
        doNothing().when(mMockProvisionMetricsStats).reportProvisionMetrics();
        doNothing().when(mMockControllerMetricsStats).reportDeprovisionCount(anyInt());
        doReturn(mSST).when(mPhone).getServiceStateTracker();
        doReturn(mSST).when(mPhone2).getServiceStateTracker();
        doReturn(mServiceState).when(mSST).getServiceState();
        doReturn(Context.NOTIFICATION_SERVICE).when(mContext).getSystemServiceName(
                NotificationManager.class);
        doReturn(mMockNotificationManager).when(mContext).getSystemService(
                Context.NOTIFICATION_SERVICE);
        doReturn(Context.STATUS_BAR_SERVICE).when(mContext).getSystemServiceName(
                StatusBarManager.class);
        doReturn(mMockStatusBarManager).when(mContext).getSystemService(
                Context.STATUS_BAR_SERVICE);
        mSatelliteControllerUT =
                new TestSatelliteController(mContext, Looper.myLooper(), mFeatureFlags);
        verify(mMockTelephonyConfigUpdateInstallReceiver)
                .registerCallback(any(Executor.class), mConfigUpdateCallbackCaptor.capture());
        processAllMessages();
        verify(mMockSatelliteModemInterface).registerForPendingDatagrams(
                any(Handler.class),
                eq(27) /* EVENT_PENDING_DATAGRAMS */,
                eq(null));
        verify(mMockSatelliteModemInterface).registerForSatelliteModemStateChanged(
                any(Handler.class),
                eq(28) /* EVENT_SATELLITE_MODEM_STATE_CHANGED */,
                eq(null));
        doReturn(mMockConfigParser).when(mMockTelephonyConfigUpdateInstallReceiver)
                .getConfigParser(ConfigProviderAdaptor.DOMAIN_SATELLITE);
        doReturn(mSubscriptionInfo).when(mMockSubscriptionManagerService).getSubscriptionInfo(
                anyInt());
        doReturn("").when(mSubscriptionInfo).getIccId();

        doReturn(true).when(mFeatureFlags).supportCarrierIdsInGeofence();
        doReturn(true).when(mFeatureFlags).fixSatelliteProvisionStateOutOfSync();
        doReturn(true).when(mFeatureFlags).updateDeviceSatellitePlmnByConfigupdater();
        doReturn(true).when(mFeatureFlags).satellite26q2Apis();

        doReturn(TEST_ALL_SATELLITE_PLMN_SET).when(mMockSatelliteController).getAllPlmnSet();
        mSatelliteControllerUT.setAlarmManager(mMockAlarmManager);
        doNothing().when(mMockAlarmManager).cancel(any(AlarmManager.OnAlarmListener.class));
        doNothing().when(mMockAlarmManager).setExact(anyInt(), anyLong(), anyString(),
                any(Executor.class), any(WorkSource.class), mAlarmListenerCaptor.capture());
        mSatelliteControllerUT.clearCarrierRoamingSatelliteSessionStatsMap();

        doReturn(null).when(mMockConfig).isSatelliteAttachSupportedBySubId(anyInt());
        doReturn(null).when(mMockConfig).isSatelliteEntitlementSupportedBySubId(anyInt());
        doReturn(null).when(mMockConfig).getSatelliteDataSupportModeBySubId(anyInt());
        doReturn(null).when(mMockConfig).getSatelliteNtnConnectTypeBySubId(anyInt());
    }

    @After
    public void tearDown() throws Exception {
        logd(TAG + " tearDown");
        if (mSatelliteControllerUT != null) {
            mSatelliteControllerUT.cleanUp();
        }
        mSatelliteControllerUT = null;
        SatelliteEnablementController.setInstance(null);
        AutoModeConnectionController.setInstance(null);
        AutoEnablementController.setInstance(null);
        ManualEnablementController.setInstance(null);
        super.tearDown();
    }

    @Test
    public void testMake_ensuresSatelliteControllerInstanceIsSetBeforeModemInterfaceInitialize()
            throws Exception {
        WorkerThread workerThread = (WorkerThread) WorkerThread.get();
        Looper originalLooper = workerThread.getLooper();
        replaceInstance(HandlerThread.class, "mLooper", workerThread, mTestableLooper.getLooper());
        replaceInstance(SatelliteController.class, "sInstance", mSatelliteControllerUT, null);
        try {
            final AtomicBoolean instanceSetBeforeInitialize = new AtomicBoolean(false);
            doAnswer(invocation -> {
                if (SatelliteController.getInstance() != null) {
                    instanceSetBeforeInitialize.set(true);
                }
                return null;
            }).when(mMockSatelliteModemInterface).initialize();

            SatelliteController.make(mContext, mFeatureFlags);
            processAllMessages();

            verify(mMockSatelliteModemInterface, times(1)).initialize();
            assertTrue("SatelliteController.getInstance() must be set before initialize() is called",
                    instanceSetBeforeInitialize.get());
            assertNotNull(SatelliteController.getInstance());
        } finally {
            if (SatelliteController.getInstance() != null) {
                SatelliteController.getInstance().cleanUp();
            }
            replaceInstance(SatelliteController.class, "sInstance", null, mSatelliteControllerUT);
            replaceInstance(HandlerThread.class, "mLooper", workerThread, originalLooper);
        }
    }

    @Test
    public void testCleanUpInstance() throws Exception {
        // Initialize sInstance to the test controller
        replaceInstance(SatelliteController.class, "sInstance", null, mSatelliteControllerUT);
        assertNotNull(SatelliteController.getInstance());

        // Invoke cleanUp
        mSatelliteControllerUT.cleanUp();

        // Verify static instance is NOT cleared
        assertNotNull(SatelliteController.getInstance());
    }

    @Test
    public void testGetAllPlmnSet() throws Exception {
        final String plmnA = "111111";
        final String plmnB = "222222";
        final String plmnC = "333333";
        final String plmnD = "444444";

        doReturn(mMockConfig).when(mMockConfigParser).getConfig();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, new ArrayList<>(List.of(plmnA)));
        replaceInstance(SatelliteController.class, "mIgnorePlmnListFromStorage",
                mSatelliteControllerUT, new AtomicBoolean(true));
        replaceInstance(SatelliteController.class, "mCarrierRoamingNtnAllSatellitePlmnSet",
                mSatelliteControllerUT, new HashSet<>(Set.of(plmnB)));

        doReturn(List.of(plmnC)).when(mMockConfig).getDeviceSatelliteProviderList();
        assertEquals(Set.of(plmnA, plmnC), mSatelliteControllerUT.getAllPlmnSet());

        doReturn(List.of(plmnA)).when(mMockConfig).getDeviceSatelliteProviderList();
        assertEquals(Set.of(plmnA), mSatelliteControllerUT.getAllPlmnSet());

        doReturn(new ArrayList<>()).when(mMockConfig).getDeviceSatelliteProviderList();
        assertEquals(Set.of(plmnA), mSatelliteControllerUT.getAllPlmnSet());

        replaceInstance(SatelliteController.class, "mIgnorePlmnListFromStorage",
                mSatelliteControllerUT, new AtomicBoolean(false));

        doReturn(List.of(plmnC)).when(mMockConfig).getDeviceSatelliteProviderList();
        assertEquals(Set.of(plmnA, plmnB, plmnC), mSatelliteControllerUT.getAllPlmnSet());

        doReturn(List.of(plmnD)).when(mMockConfig).getDeviceSatelliteProviderList();
        assertEquals(Set.of(plmnA, plmnB, plmnC, plmnD),
                mSatelliteControllerUT.getAllPlmnSet());

        doReturn(new ArrayList<>()).when(mMockConfig).getDeviceSatelliteProviderList();
        assertEquals(Set.of(plmnA, plmnB, plmnC, plmnD),
                mSatelliteControllerUT.getAllPlmnSet());
    }

    @Test
    public void testIsSatelliteNetworkAttachControlledWithFplmnOnConfigUpdate() throws Exception {
        logd("testIsSatelliteNetworkAttachControlledWithFplmnOnConfigUpdate");
        int subId = 1;
        doReturn(new int[]{subId}).when(mMockSubscriptionManagerService).getActiveSubIdList(true);
        doReturn(mMockConfig).when(mMockConfigParser).getConfig();
        doReturn(mMockConfigParser).when(mMockTelephonyConfigUpdateInstallReceiver)
                .getConfigParser(ConfigProviderAdaptor.DOMAIN_SATELLITE);

        // Case 1: satelliteNetworkAttachControlledWithFplmn is true in dynamic config
        doReturn(true).when(mMockConfig).isSatelliteNetworkAttachControlledWithFplmnBySubId(subId);
        mConfigUpdateCallbackCaptor.getValue().onChanged(mMockConfigParser);
        processAllMessages();

        assertTrue(mSatelliteControllerUT.isSatelliteNetworkAttachControlledWithFplmn(subId));

        // Case 2: satelliteNetworkAttachControlledWithFplmn is false in dynamic config
        doReturn(false).when(mMockConfig).isSatelliteNetworkAttachControlledWithFplmnBySubId(subId);
        mConfigUpdateCallbackCaptor.getValue().onChanged(mMockConfigParser);
        processAllMessages();

        assertFalse(mSatelliteControllerUT.isSatelliteNetworkAttachControlledWithFplmn(subId));

        // Case 3: satelliteNetworkAttachControlledWithFplmn is null in dynamic config, fallback
        // to CarrierConfig (true)
        doReturn(null).when(mMockConfig).isSatelliteNetworkAttachControlledWithFplmnBySubId(subId);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_NETWORK_ATTACH_CONTROLLED_WITH_FPLMN_BOOL, true);
        mConfigUpdateCallbackCaptor.getValue().onChanged(mMockConfigParser);
        processAllMessages();

        assertTrue(mSatelliteControllerUT.isSatelliteNetworkAttachControlledWithFplmn(subId));

        // Case 4: satelliteNetworkAttachControlledWithFplmn is null in dynamic config, fallback
        // to CarrierConfig (false)
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_NETWORK_ATTACH_CONTROLLED_WITH_FPLMN_BOOL,
                false);
        mConfigUpdateCallbackCaptor.getValue().onChanged(mMockConfigParser);
        processAllMessages();

        assertFalse(mSatelliteControllerUT.isSatelliteNetworkAttachControlledWithFplmn(subId));

        // Case 5: SatelliteConfig is null, fallback to CarrierConfig (true)
        doReturn(null).when(mMockConfigParser).getConfig();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_NETWORK_ATTACH_CONTROLLED_WITH_FPLMN_BOOL, true);
        mConfigUpdateCallbackCaptor.getValue().onChanged(mMockConfigParser);
        processAllMessages();

        assertTrue(mSatelliteControllerUT.isSatelliteNetworkAttachControlledWithFplmn(subId));

        // Case 6: Dynamic config missing carrier entry, fallback to CarrierConfig (false)
        doReturn(mMockConfig).when(mMockConfigParser).getConfig();
        doReturn(null).when(mMockConfig).isSatelliteNetworkAttachControlledWithFplmnBySubId(subId);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_NETWORK_ATTACH_CONTROLLED_WITH_FPLMN_BOOL,
                false);
        mConfigUpdateCallbackCaptor.getValue().onChanged(mMockConfigParser);
        processAllMessages();

        assertFalse(mSatelliteControllerUT.isSatelliteNetworkAttachControlledWithFplmn(subId));

        // Case 7: Invalid subId, fallback to default CarrierConfig (false)
        assertFalse(
                mSatelliteControllerUT.isSatelliteNetworkAttachControlledWithFplmn(
                        SubscriptionManager.INVALID_SUBSCRIPTION_ID));
    }

    @Test
    public void testGetCarrierRoamingNtnSignalStrength_DataOnlyNetwork() throws Exception {
        logd("testGetCarrierRoamingNtnSignalStrength_DataOnlyNetwork");
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);

        logd("Setup Carrier Roaming Mode where Voice is OOS, but Data is In Service");
        NetworkRegistrationInfo nri = new NetworkRegistrationInfo.Builder()
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(nri));
        when(mFeatureFlags.carrierRoamingNbIotNtn()).thenReturn(true);
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getDataRegState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        when(mPhone.getServiceState()).thenReturn(mServiceState);

        logd("Mock a valid satellite signal strength from the modem");
        SignalStrength mockSignalStrength = mock(SignalStrength.class);
        when(mockSignalStrength.getLevel()).thenReturn(NTN_SIGNAL_STRENGTH_GOOD);
        when(mPhone.getSignalStrength()).thenReturn(mockSignalStrength);

        logd("Set NTN connect type to automatic");
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putInt(
                CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        invokeCarrierConfigChanged();

        logd("Trigger the signal strength update check");
        Method method = SatelliteController.class.getDeclaredMethod(
                "updateLastNotifiedCarrierRoamingNtnSignalStrengthAndNotify", Phone.class);
        method.setAccessible(true);
        method.invoke(mSatelliteControllerUT, mPhone);

        logd("Verify that the framework notified the valid signal strength");
        ArgumentCaptor<NtnSignalStrength> captor = ArgumentCaptor.forClass(NtnSignalStrength.class);
        verify(mPhone).notifyCarrierRoamingNtnSignalStrengthChanged(captor.capture());
        assertEquals(NTN_SIGNAL_STRENGTH_GOOD, captor.getValue().getLevel());
    }

    @Test
    public void testShouldTurnOffCarrierSatelliteForEmergencyCall() throws Exception {
        DatagramControllerTest.TestDatagramController datagramController = mock(
                DatagramControllerTest.TestDatagramController.class);
        replaceInstance(SatelliteController.class, "mDatagramController",
                mSatelliteControllerUT, datagramController);

        // Verify should turn off satellite
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ROAMING_TURN_OFF_SESSION_FOR_EMERGENCY_CALL_BOOL, true);
        doReturn(false).when(datagramController).isEmergencyCommunicationEstablished();
        invokeCarrierConfigChanged();
        mSatelliteControllerUT.setSatellitePhone(1);
        processAllMessages();

        assertTrue(mSatelliteControllerUT.shouldTurnOffCarrierSatelliteForEmergencyCall());

        // Verify should NOT turn off satellite
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ROAMING_TURN_OFF_SESSION_FOR_EMERGENCY_CALL_BOOL, false);
        doReturn(true).when(datagramController).isEmergencyCommunicationEstablished();
        invokeCarrierConfigChanged();
        mSatelliteControllerUT.setSatellitePhone(1);
        processAllMessages();

        assertFalse(mSatelliteControllerUT.shouldTurnOffCarrierSatelliteForEmergencyCall());
    }

    @Test
    public void testRequestTimeForNextSatelliteVisibility() {
        mSatelliteVisibilityTimeSemaphore.drainPermits();
        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestTimeForNextSatelliteVisibility(
                mSatelliteVisibilityTimeReceiver);
        processAllMessages();
        assertTrue(waitForRequestTimeForNextSatelliteVisibilityResult(1));
        assertEquals(SATELLITE_RESULT_NOT_SUPPORTED, mQueriedSatelliteVisibilityTimeResultCode);

        resetSatelliteControllerUT();
        mSatelliteControllerUT.requestTimeForNextSatelliteVisibility(
                mSatelliteVisibilityTimeReceiver);
        processAllMessages();
        assertTrue(waitForRequestTimeForNextSatelliteVisibilityResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE,
                mQueriedSatelliteVisibilityTimeResultCode);

        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestTimeForNextSatelliteVisibility(mSatelliteNextVisibilityTime,
                SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestTimeForNextSatelliteVisibility(
                mSatelliteVisibilityTimeReceiver);
        processAllMessages();
        assertTrue(waitForRequestTimeForNextSatelliteVisibilityResult(1));
        assertEquals(SATELLITE_RESULT_SERVICE_NOT_PROVISIONED,
                mQueriedSatelliteVisibilityTimeResultCode);

        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestTimeForNextSatelliteVisibility(mSatelliteNextVisibilityTime,
                SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestTimeForNextSatelliteVisibility(
                mSatelliteVisibilityTimeReceiver);
        processAllMessages();
        assertTrue(waitForRequestTimeForNextSatelliteVisibilityResult(1));
        assertEquals(SATELLITE_RESULT_SERVICE_NOT_PROVISIONED,
                mQueriedSatelliteVisibilityTimeResultCode);

        resetSatelliteControllerUT();
        provisionSatelliteService();
        setUpResponseForRequestTimeForNextSatelliteVisibility(mSatelliteNextVisibilityTime,
                SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestTimeForNextSatelliteVisibility(
                mSatelliteVisibilityTimeReceiver);
        processAllMessages();
        assertTrue(waitForRequestTimeForNextSatelliteVisibilityResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, mQueriedSatelliteVisibilityTimeResultCode);
        assertEquals(mSatelliteNextVisibilityTime, mQueriedSatelliteVisibilityTime);

        resetSatelliteControllerUT();
        provisionSatelliteService();
        setUpNullResponseForRequestTimeForNextSatelliteVisibility(
                SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestTimeForNextSatelliteVisibility(
                mSatelliteVisibilityTimeReceiver);
        processAllMessages();
        assertTrue(waitForRequestTimeForNextSatelliteVisibilityResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE,
                mQueriedSatelliteVisibilityTimeResultCode);

        resetSatelliteControllerUT();
        provisionSatelliteService();
        setUpNullResponseForRequestTimeForNextSatelliteVisibility(
                SATELLITE_RESULT_INVALID_MODEM_STATE);
        mSatelliteControllerUT.requestTimeForNextSatelliteVisibility(
                mSatelliteVisibilityTimeReceiver);
        processAllMessages();
        assertTrue(waitForRequestTimeForNextSatelliteVisibilityResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_MODEM_STATE,
                mQueriedSatelliteVisibilityTimeResultCode);
    }

    @Test
    public void testRadioStateChanged() {
        mIsSatelliteEnabledSemaphore.drainPermits();

        when(mMockSatelliteModemInterface.isSatelliteServiceConnected()).thenReturn(false);
        setRadioPower(false);
        processAllMessages();
        verify(mMockSatelliteModemInterface, never())
                .requestIsSatelliteSupported(any(Message.class));

        setRadioPower(true);
        processAllMessages();
        verify(mMockSatelliteModemInterface, never())
                .requestIsSatelliteSupported(any(Message.class));

        when(mMockSatelliteModemInterface.isSatelliteServiceConnected()).thenReturn(true);
        setRadioPower(false);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(1))
                .requestIsSatelliteSupported(any(Message.class));

        setRadioPower(true);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(2))
                .requestIsSatelliteSupported(any(Message.class));

        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        setRadioPower(false);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(3))
                .requestIsSatelliteSupported(any(Message.class));

        setRadioPower(true);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(4))
                .requestIsSatelliteSupported(any(Message.class));

        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setRadioPower(false);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(5))
                .requestIsSatelliteSupported(any(Message.class));

        setRadioPower(true);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(5))
                .requestIsSatelliteSupported(any(Message.class));
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertFalse(mSatelliteControllerUT.isRadioOffRequested());
        assertFalse(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // Radio is off during TN -> NTN image switch, SatelliteController should not set radio
        // state to OFF
        setRadioPower(false);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertFalse(mSatelliteControllerUT.isRadioOffRequested());
        assertFalse(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // Turn on radio
        setRadioPower(true);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertFalse(mSatelliteControllerUT.isRadioOffRequested());
        assertFalse(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // APM is triggered
        mSatelliteControllerUT.onSetCellularRadioPowerStateRequested(false);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertTrue(mSatelliteControllerUT.isRadioOffRequested());
        assertTrue(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // SatelliteController should set the radio state to OFF
        setRadioPower(false);
        processAllMessages();
        assertFalse(mSatelliteControllerUT.isRadioOn());
        assertFalse(mSatelliteControllerUT.isRadioOffRequested());
        assertFalse(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // Turn on radio
        setRadioPower(true);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertFalse(mSatelliteControllerUT.isRadioOffRequested());
        assertFalse(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // APM is triggered
        mSatelliteControllerUT.onSetCellularRadioPowerStateRequested(false);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertTrue(mSatelliteControllerUT.isRadioOffRequested());
        assertTrue(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // Modem fails to power off radio. APM is disabled
        mSatelliteControllerUT.onSetCellularRadioPowerStateRequested(true);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertFalse(mSatelliteControllerUT.isRadioOffRequested());
        assertFalse(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // APM is triggered
        mSatelliteControllerUT.onSetCellularRadioPowerStateRequested(false);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertTrue(mSatelliteControllerUT.isRadioOffRequested());
        assertTrue(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // The timer WaitForCellularModemOff time out
        moveTimeForward(TEST_WAIT_FOR_CELLULAR_MODEM_OFF_TIMEOUT_MILLIS);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertFalse(mSatelliteControllerUT.isRadioOffRequested());
        assertFalse(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // APM is triggered
        mSatelliteControllerUT.onSetCellularRadioPowerStateRequested(false);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertTrue(mSatelliteControllerUT.isRadioOffRequested());
        assertTrue(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());

        // Modem failed to power off the radio
        mSatelliteControllerUT.onPowerOffCellularRadioFailed();
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isRadioOn());
        assertFalse(mSatelliteControllerUT.isRadioOffRequested());
        assertFalse(mSatelliteControllerUT.isWaitForCellularModemOffTimerStarted());
    }

    @Test
    public void testRadioPowerOff() {
        NetworkRegistrationInfo satelliteNri = new NetworkRegistrationInfo.Builder()
                .setIsNonTerrestrialNetwork(true)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setAvailableServices(List.of(NetworkRegistrationInfo.SERVICE_TYPE_DATA))
                .build();
        mCarrierConfigBundle.putInt(KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT, 1 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(satelliteNri));
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        sendServiceStateChangedEvent();
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertEquals(List.of(SERVICE_TYPE_DATA),
                mSatelliteControllerUT.getCapabilitiesForCarrierRoamingSatelliteMode(mPhone));

        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(new ArrayList<>());
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(false);
        setRadioPower(false);
        processAllMessages();
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertEquals(new ArrayList<>(),
                mSatelliteControllerUT.getCapabilitiesForCarrierRoamingSatelliteMode(mPhone));
    }

    @Test
    public void testHandleServiceStateSatelliteTechnologies() {
        when(mFeatureFlags.vzwAstSkyloFallback()).thenReturn(true);
        String plmn = "00101";
        when(mServiceState.getOperatorNumeric()).thenReturn(plmn);

        PersistableBundle satelliteConfigsPerPlmnBundle = new PersistableBundle();
        PersistableBundle plmnConfigBundle = new PersistableBundle();
        plmnConfigBundle.putInt(
                CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        plmnConfigBundle.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[] {SatelliteManager.NT_RADIO_TECHNOLOGY_LTE_DTC});
        satelliteConfigsPerPlmnBundle.putPersistableBundle(plmn, plmnConfigBundle);
        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE,
                satelliteConfigsPerPlmnBundle);

        NetworkRegistrationInfo satelliteNri = new NetworkRegistrationInfo.Builder()
                .setIsNonTerrestrialNetwork(true)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setAvailableServices(List.of(NetworkRegistrationInfo.SERVICE_TYPE_DATA))
                .setSatelliteTechnology(SatelliteManager.NT_RADIO_TECHNOLOGY_LTE_DTC)
                .build();
        mCarrierConfigBundle.putInt(KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT, 1 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        invokeCarrierConfigChanged();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(satelliteNri));
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        sendServiceStateChangedEvent();
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertEquals(List.of(SERVICE_TYPE_DATA),
                mSatelliteControllerUT.getCapabilitiesForCarrierRoamingSatelliteMode(mPhone));
        assertEquals(SatelliteManager.NT_RADIO_TECHNOLOGY_LTE_DTC,
                mSatelliteControllerUT.getSatelliteTechnologyForCarrierRoaming(mPhone));
    }

    @Test
    public void testRequestSatelliteEnabled() {
        mIsSatelliteEnabledSemaphore.drainPermits();
        mSatelliteControllerUT.handleSatelliteAccessAllowedStateChanged(true);

        // Fail to enable satellite when SatelliteController is not fully loaded yet.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE,
                (long) mIIntegerConsumerResults.get(0));

        // Fail to enable satellite when the device does not support satellite.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_NOT_SUPPORTED, (long) mIIntegerConsumerResults.get(0));

        // Fail to enable satellite when the device is not provisioned yet.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        resetSatelliteControllerUT();
        verify(mMockSatelliteSessionController, times(1)).onSatelliteEnabledStateChanged(eq(false));
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SERVICE_NOT_PROVISIONED,
                (long) mIIntegerConsumerResults.get(0));

        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);

        // Fail to enable satellite when the emergency call is in progress
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled = false;
        mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled = false;
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        doReturn(true).when(mTelecomManager).isInEmergencyCall();
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_EMERGENCY_CALL_IN_PROGRESS,
                (long) mIIntegerConsumerResults.get(0));
        doReturn(false).when(mTelecomManager).isInEmergencyCall();

        // Successfully enable satellite
        reset(mTelephonyRegistryManager);
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled = false;
        mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled = false;
        setUpResponseForRequestSatelliteEnabled(true, false, true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, true, mIIntegerConsumer);
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);
        verify(mMockSatelliteSessionController, times(1)).onEmergencyModeChanged(eq(true));
        assertTrue(mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled);
        assertTrue(mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled);
        assertEquals(
                SATELLITE_MODE_ENABLED_TRUE, mSatelliteControllerUT.satelliteModeSettingValue);
        verify(mMockSatelliteSessionController, times(1)).onSatelliteEnabledStateChanged(eq(true));
        verify(mMockSatelliteSessionController, times(2)).setDemoMode(eq(false));
        verify(mMockDatagramController, times(2)).setDemoMode(eq(false));
        verify(mMockControllerMetricsStats, times(1)).onSatelliteEnabled();
        verify(mMockControllerMetricsStats, times(1)).reportServiceEnablementSuccessCount(
                anyBoolean());
        verify(mTelephonyRegistryManager).notifySatelliteStateChanged(eq(true));

        // Successfully disable satellite when radio is turned off.
        reset(mTelephonyRegistryManager);
        clearInvocations(mMockSatelliteSessionController);
        clearInvocations(mMockDatagramController);
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);
        mSatelliteControllerUT.isSatelliteBeingDisabled = true;
        mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled = false;
        mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled = false;
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);
        setRadioPower(false);
        mSatelliteControllerUT.onSetCellularRadioPowerStateRequested(false);
        processAllMessages();
        sendSatelliteModemStateChangedEvent(SATELLITE_MODEM_STATE_OFF, null);
        processAllMessages();
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
        verify(mMockSatelliteSessionController, times(1)).onEmergencyModeChanged(eq(false));
        assertTrue(mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled);
        assertTrue(mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled);
        assertEquals(
                SATELLITE_MODE_ENABLED_FALSE, mSatelliteControllerUT.satelliteModeSettingValue);
        verify(mMockSatelliteSessionController, times(2)).onSatelliteEnabledStateChanged(eq(false));
        verify(mMockSatelliteSessionController, times(2)).setDemoMode(eq(false));
        verify(mMockDatagramController, times(2)).setDemoMode(eq(false));
        verify(mMockControllerMetricsStats, times(1)).onSatelliteDisabled();
        mSatelliteControllerUT.isSatelliteBeingDisabled = false;
        verify(mTelephonyRegistryManager, atLeastOnce()).notifySatelliteStateChanged(eq(false));

        // Fail to enable satellite when radio is off.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        // Radio is not on, can not enable satellite
        assertEquals(SATELLITE_RESULT_INVALID_MODEM_STATE, (long) mIIntegerConsumerResults.get(0));

        setRadioPower(true);
        processAllMessages();
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);

        // Fail to enable satellite with an error response from modem when radio is on.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        clearInvocations(mMockPointingAppController);
        mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled = false;
        mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled = false;
        setUpResponseForRequestSatelliteEnabled(true, false, false,
                SATELLITE_RESULT_INVALID_MODEM_STATE);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_MODEM_STATE, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
        verify(mMockPointingAppController, never()).startPointingUI(anyBoolean(), anyBoolean(),
                anyBoolean());
        assertFalse(mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled);
        assertFalse(mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled);
        verify(mMockControllerMetricsStats, times(1)).reportServiceEnablementFailCount(
                anyBoolean());

        // Successfully enable satellite when radio is on.
        reset(mTelephonyRegistryManager);
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled = false;
        mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled = false;
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);
        assertTrue(mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled);
        assertTrue(mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled);
        assertEquals(SATELLITE_MODE_ENABLED_TRUE, mSatelliteControllerUT.satelliteModeSettingValue);
        verify(mMockSatelliteSessionController, times(1)).onSatelliteEnabledStateChanged(eq(true));
        verify(mMockSatelliteSessionController, times(3)).setDemoMode(eq(false));
        verify(mMockDatagramController, times(3)).setDemoMode(eq(false));
        verify(mMockControllerMetricsStats, times(2)).onSatelliteEnabled();
        verify(mMockControllerMetricsStats, times(2)).reportServiceEnablementSuccessCount(
                anyBoolean());
        verify(mTelephonyRegistryManager).notifySatelliteStateChanged(eq(true));

        // Successfully enable satellite when it is already enabled.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);

        // Fail to enable satellite with a different demo mode when it is already enabled.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.requestSatelliteEnabled(true, true, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_ARGUMENTS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);

        // Successfully disable satellite.
        reset(mTelephonyRegistryManager);
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
        verify(mTelephonyRegistryManager, atLeastOnce()).notifySatelliteStateChanged(eq(false));

        // Disable satellite when satellite is already disabled.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);

        // Disable satellite with a different demo mode when satellite is already disabled.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.requestSatelliteEnabled(false, true, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);

        // Send a second request while the first request in progress
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpNoResponseForRequestSatelliteEnabled(true, false, false);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertFalse(waitForIIntegerConsumerResult(1));
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_REQUEST_IN_PROGRESS, (long) mIIntegerConsumerResults.get(0));

        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(false);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        // The enable request should be aborted when satellite modem move to OFF state.
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_REQUEST_ABORTED, (long) mIIntegerConsumerResults.get(0));

        // Successfully enable satellite
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);

        // Move to satellite-disabling in progress.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpNoResponseForRequestSatelliteEnabled(false, false, false);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        assertFalse(waitForIIntegerConsumerResult(1));

        // Disable is in progress. Thus, a new request to enable satellite will be rejected.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);
        mSatelliteControllerUT.isSatelliteBeingDisabled = true;
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_DISABLE_IN_PROGRESS, (long) mIIntegerConsumerResults.get(0));

        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        resetSatelliteControllerUTToOffAndProvisionedState();
        mSatelliteControllerUT.isSatelliteBeingDisabled = false;

        /**
         * Make areAllRadiosDisabled return false and move mWaitingForRadioDisabled to true, which
         * will lead to no response for requestSatelliteEnabled.
         */
        mSatelliteControllerUT.allRadiosDisabled = false;
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertFalse(waitForIIntegerConsumerResult(1));

        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        // We should receive 2 callbacks for the above 2 requests.
        assertTrue(waitForIIntegerConsumerResult(2));
        // Successful result for disable request
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        // The enable request should be aborted after getting the successful confirmation of the
        // disable request.
        assertEquals(SATELLITE_RESULT_REQUEST_ABORTED, (long) mIIntegerConsumerResults.get(1));

        resetSatelliteControllerUTToOffAndProvisionedState();

        // Repeat the same test as above but with error response from modem for the second request
        mSatelliteControllerUT.allRadiosDisabled = false;
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        // No response for the enable request because all radios are not disabled yet
        assertFalse(waitForIIntegerConsumerResult(1));

        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_NO_RESOURCES);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        // We should receive result for the disable request.
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_NO_RESOURCES, (long) mIIntegerConsumerResults.get(0));
        mSatelliteControllerUT.allRadiosDisabled = true;

        resetSatelliteControllerUTToOnAndProvisionedState();
        mSatelliteControllerUT.onSetCellularRadioPowerStateRequested(false);
        processAllMessages();
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);

        // Successfully disable satellite.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);

        // Fail to enable satellite when radio is being powered off.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.onSetCellularRadioPowerStateRequested(false);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        // Radio is being powered off, can not enable satellite
        assertEquals(SATELLITE_RESULT_INVALID_MODEM_STATE, (long) mIIntegerConsumerResults.get(0));

        // Modem failed to power off
        mSatelliteControllerUT.onPowerOffCellularRadioFailed();

        // Successfully enable satellite when radio is on.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled = false;
        mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled = false;
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);

        // Clean up all previous resources
        processAllFutureMessages();
        mIIntegerConsumerSemaphore.drainPermits();

        // Successfully disable satellite.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);

        // Move to satellite-enabling in progress.
        setUpNoResponseForRequestSatelliteEnabled(true, false, false);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertFalse(waitForIIntegerConsumerResult(1));

        // Successfully disable satellite.
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(2));
        // Should get success result for the disable request
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        // The enable request should be aborted
        assertEquals(SATELLITE_RESULT_REQUEST_ABORTED, (long) mIIntegerConsumerResults.get(1));
        // All timers waiting for enablement response should be stopped
        assertFalse(mSatelliteControllerUT.isAnyWaitForSatelliteEnablingResponseTimerStarted());
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
    }

    @Test
    public void testRequestSatelliteEnabled_Auto_ForPurchase_Success() {
        doReturn(true).when(mFeatureFlags).satelliteUpsell();
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setupRequestSatelliteEnabled_Auto_ForPurchase_Success();
        mSatelliteControllerUT.requestEnableSatellite(
                SUB_ID,
                new EnableRequestAttributes.Builder(true)
                        .build(),
                mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS,
                (long) mIIntegerConsumerResults.get(0));
    }

    private void setupRequestSatelliteEnabled_Auto_ForPurchase_Success() {
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.
                KEY_CARRIER_ROAMING_SATELLITE_UPSELL_SUPPORTED_BOOL, true);

        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
    }

    @Test
    public void testRequestSatelliteEnabled_Auto_ForPurchase_UpsellNotSupported() {
        doReturn(false).when(mFeatureFlags).satelliteUpsell();
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setupRequestSatelliteEnabled_Auto_ForPurchase_UpsellNotSupported();
        mSatelliteControllerUT.requestEnableSatellite(
                SUB_ID,
                new EnableRequestAttributes.Builder(true)
                        .build(),
                mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS,
                (long) mIIntegerConsumerResults.get(0));
    }

    private void setupRequestSatelliteEnabled_Auto_ForPurchase_UpsellNotSupported() {
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.
                KEY_CARRIER_ROAMING_SATELLITE_UPSELL_SUPPORTED_BOOL, false);

        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
    }

    @Test
    public void testRequestSatelliteEnabled_Auto_ForPurchase_RequestInProgress() {
        doReturn(true).when(mFeatureFlags).satelliteUpsell();
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setupRequestSatelliteEnabled_Auto_ForPurchase_Success();
        mSatelliteControllerUT.requestEnableSatellite(
                SUB_ID,
                new EnableRequestAttributes.Builder(true)
                        .build(),
                mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS,
                (long) mIIntegerConsumerResults.get(0));

        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.requestEnableSatellite(
                SUB_ID,
                new EnableRequestAttributes.Builder(true)
                        .build(),
                mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS,
                (long) mIIntegerConsumerResults.get(0));
    }

    @Test
    public void testRequestEnableSatelliteForCarrier() {
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.setCallOnlySuperMethod();

        // Setup carrier config for automatic mode
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, true);
        mSatelliteControllerUT.clearSatelliteEnabledByDefaultForReasonCache();
        invokeCarrierConfigChanged();
        processAllMessages();
        clearInvocations(mPhone);

        // Disable satellite
        mSatelliteControllerUT.requestEnableSatelliteForCarrier(SUB_ID, false,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);

        processAllMessages();

        // Verify phone.setSatelliteEnabledForCarrier is called
        verify(mPhone).setSatelliteEnabledForCarrier(anyInt(), eq(false), any());

        // Enable satellite
        mSatelliteControllerUT.requestEnableSatelliteForCarrier(SUB_ID, true,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        processAllMessages();

        // Verify phone.setSatelliteEnabledForCarrier is called
        verify(mPhone).setSatelliteEnabledForCarrier(anyInt(), eq(true), any());
    }

    @Test
    public void testRequestEnableSatelliteForCarrier_entitlementTrue() {
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        mSatelliteControllerUT.setCallOnlySuperMethod();

        // Setup carrier config for automatic mode
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, true);
        mSatelliteControllerUT.clearSatelliteEnabledByDefaultForReasonCache();
        invokeCarrierConfigChanged();
        processAllMessages();

        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, true, new ArrayList<>(),
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        clearInvocations(mPhone);

        // Disable satellite
        mSatelliteControllerUT.requestEnableSatelliteForCarrier(SUB_ID, false,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);

        processAllMessages();

        // Verify phone.setSatelliteEnabledForCarrier is called
        verify(mPhone).setSatelliteEnabledForCarrier(anyInt(), eq(false), any());

        // Enable satellite
        mSatelliteControllerUT.requestEnableSatelliteForCarrier(SUB_ID, true,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        processAllMessages();

        // Verify phone.setSatelliteEnabledForCarrier is called
        verify(mPhone).setSatelliteEnabledForCarrier(anyInt(), eq(true), any());
    }

    @Test
    public void testGetRequestIsEmergency() {
        mIsSatelliteEnabledSemaphore.drainPermits();

        // Successfully enable satellite
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);

        // Set provisioned state
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);

        mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled = false;
        mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled = false;
        // Set response for enabling request
        setUpResponseForRequestSatelliteEnabled(true, false, true/*emergency*/,
                SATELLITE_RESULT_SUCCESS);
        // Request satellite enabling for emergency
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, true /*isEmergency*/,
                mIIntegerConsumer);
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);
        processAllMessages();

        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);

        // Verify satellite enabled for emergency
        assertTrue(mSatelliteControllerUT.getRequestIsEmergency());
        mSatelliteControllerUT.requestIsEmergencyModeEnabled(mRequestIsEmergencyReceiver);
        processAllMessages();
        assertTrue(mRequestIsEmergency);
    }

    @Test
    public void testRequestSatelliteCapabilities() {
        mSatelliteCapabilitiesSemaphore.drainPermits();
        mSatelliteControllerUT.requestSatelliteCapabilities(mSatelliteCapabilitiesReceiver);
        processAllMessages();
        assertTrue(waitForRequestSatelliteCapabilitiesResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE,
                mQueriedSatelliteCapabilitiesResultCode);

        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteCapabilities(mSatelliteCapabilitiesReceiver);
        processAllMessages();
        assertTrue(waitForRequestSatelliteCapabilitiesResult(1));
        assertEquals(SATELLITE_RESULT_NOT_SUPPORTED, mQueriedSatelliteCapabilitiesResultCode);

        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestSatelliteCapabilities(mSatelliteCapabilities,
                SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteCapabilities(mSatelliteCapabilitiesReceiver);
        processAllMessages();
        assertTrue(waitForRequestSatelliteCapabilitiesResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, mQueriedSatelliteCapabilitiesResultCode);
        assertEquals(mSatelliteCapabilities, mQueriedSatelliteCapabilities);
        assertTrue(
                mQueriedSatelliteCapabilities.getSupportedRadioTechnologies().contains(
                        mSatelliteControllerUT.getSupportedNtnRadioTechnology()));

        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpNullResponseForRequestSatelliteCapabilities(SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteCapabilities(mSatelliteCapabilitiesReceiver);
        processAllMessages();
        assertTrue(waitForRequestSatelliteCapabilitiesResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE,
                mQueriedSatelliteCapabilitiesResultCode);

        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpNullResponseForRequestSatelliteCapabilities(SATELLITE_RESULT_INVALID_MODEM_STATE);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteCapabilities(mSatelliteCapabilitiesReceiver);
        processAllMessages();
        assertTrue(waitForRequestSatelliteCapabilitiesResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_MODEM_STATE, mQueriedSatelliteCapabilitiesResultCode);
    }

    @Test
    public void testStartSatelliteTransmissionUpdates() {
        mIIntegerConsumerSemaphore.drainPermits();
        mIIntegerConsumerResults.clear();
        mSatelliteControllerUT.startSatelliteTransmissionUpdates(mIIntegerConsumer,
                mStartTransmissionUpdateCallback);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE,
                (long) mIIntegerConsumerResults.get(0));

        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.startSatelliteTransmissionUpdates(mIIntegerConsumer,
                mStartTransmissionUpdateCallback);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_NOT_SUPPORTED, (long) mIIntegerConsumerResults.get(0));

        resetSatelliteControllerUT();
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.startSatelliteTransmissionUpdates(mIIntegerConsumer,
                mStartTransmissionUpdateCallback);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SERVICE_NOT_PROVISIONED,
                (long) mIIntegerConsumerResults.get(0));

        resetSatelliteControllerUT();
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        setUpResponseForStartSatelliteTransmissionUpdates(SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.startSatelliteTransmissionUpdates(mIIntegerConsumer,
                mStartTransmissionUpdateCallback);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SERVICE_NOT_PROVISIONED,
                (long) mIIntegerConsumerResults.get(0));

        resetSatelliteControllerUT();
        provisionSatelliteService();
        mIIntegerConsumerResults.clear();
        setUpResponseForStartSatelliteTransmissionUpdates(SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.startSatelliteTransmissionUpdates(mIIntegerConsumer,
                mStartTransmissionUpdateCallback);
        processAllMessages();
        verify(mMockPointingAppController).registerForSatelliteTransmissionUpdates(anyInt(),
                eq(mStartTransmissionUpdateCallback));
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verify(mMockPointingAppController).startSatelliteTransmissionUpdates(any(Message.class));
        verify(mMockPointingAppController).setStartedSatelliteTransmissionUpdates(eq(true));

        resetSatelliteControllerUT();
        provisionSatelliteService();
        mIIntegerConsumerResults.clear();
        setUpResponseForStartSatelliteTransmissionUpdates(SATELLITE_RESULT_INVALID_TELEPHONY_STATE);
        mSatelliteControllerUT.startSatelliteTransmissionUpdates(mIIntegerConsumer,
                mStartTransmissionUpdateCallback);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE,
                (long) mIIntegerConsumerResults.get(0));
        verify(mMockPointingAppController).unregisterForSatelliteTransmissionUpdates(anyInt(),
                any(), eq(mStartTransmissionUpdateCallback));
        verify(mMockPointingAppController).setStartedSatelliteTransmissionUpdates(eq(false));
    }

    @Test
    public void testStopSatelliteTransmissionUpdates() {
        resetSatelliteControllerUT();
        mIIntegerConsumerResults.clear();
        provisionSatelliteService();
        setUpResponseForStopSatelliteTransmissionUpdates(SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.stopSatelliteTransmissionUpdates(mIIntegerConsumer,
                mStopTransmissionUpdateCallback);
        processAllMessages();
        verify(mMockPointingAppController).unregisterForSatelliteTransmissionUpdates(anyInt(),
                any(), eq(mStopTransmissionUpdateCallback));
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verify(mMockPointingAppController).stopSatelliteTransmissionUpdates(any(Message.class));

        resetSatelliteControllerUT();
        provisionSatelliteService();
        mIIntegerConsumerResults.clear();
        setUpResponseForStopSatelliteTransmissionUpdates(SATELLITE_RESULT_INVALID_TELEPHONY_STATE);
        mSatelliteControllerUT.stopSatelliteTransmissionUpdates(mIIntegerConsumer,
                mStopTransmissionUpdateCallback);
        processAllMessages();
        verify(mMockPointingAppController, times(2)).unregisterForSatelliteTransmissionUpdates(
                anyInt(), any(), eq(mStopTransmissionUpdateCallback));
        processAllMessages();
        verify(mMockPointingAppController, times(2)).stopSatelliteTransmissionUpdates(
                any(Message.class));
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE,
                (long) mIIntegerConsumerResults.get(0));
    }

    @Test
    public void testRequestIsDemoModeEnabled() {
        mIsDemoModeEnabledSemaphore.drainPermits();
        resetSatelliteControllerUT();
        mSatelliteControllerUT.requestIsDemoModeEnabled(mIsDemoModeEnabledReceiver);
        processAllMessages();
        assertTrue(waitForRequestIsDemoModeEnabledResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE, mQueriedIsDemoModeEnabledResultCode);
        assertFalse(mQueriedIsDemoModeEnabled);

        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestIsDemoModeEnabled(mIsDemoModeEnabledReceiver);
        processAllMessages();
        assertTrue(waitForRequestIsDemoModeEnabledResult(1));
        assertEquals(SATELLITE_RESULT_NOT_SUPPORTED, mQueriedIsDemoModeEnabledResultCode);
        assertFalse(mQueriedIsDemoModeEnabled);

        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestIsDemoModeEnabled(mIsDemoModeEnabledReceiver);
        processAllMessages();
        assertTrue(waitForRequestIsDemoModeEnabledResult(1));
        assertEquals(SATELLITE_RESULT_SERVICE_NOT_PROVISIONED, mQueriedIsDemoModeEnabledResultCode);
        assertFalse(mQueriedIsDemoModeEnabled);

        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestIsDemoModeEnabled(mIsDemoModeEnabledReceiver);
        processAllMessages();
        assertTrue(waitForRequestIsDemoModeEnabledResult(1));
        assertEquals(SATELLITE_RESULT_SERVICE_NOT_PROVISIONED, mQueriedIsDemoModeEnabledResultCode);
        assertFalse(mQueriedIsDemoModeEnabled);

        resetSatelliteControllerUT();
        boolean isDemoModeEnabled = mSatelliteControllerUT.isDemoModeEnabled();
        provisionSatelliteService();
        mSatelliteControllerUT.requestIsDemoModeEnabled(mIsDemoModeEnabledReceiver);
        processAllMessages();
        assertTrue(waitForRequestIsDemoModeEnabledResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, mQueriedIsDemoModeEnabledResultCode);
        assertEquals(isDemoModeEnabled, mQueriedIsDemoModeEnabled);
    }

    @Test
    public void testIsSatelliteEnabled() {
        logd("testIsSatelliteEnabled: starting");
        assertFalse(mSatelliteControllerUT.isSatelliteEnabledOrBeingEnabled());
        setUpResponseForRequestIsSatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);
        mIsSatelliteEnabledSemaphore.drainPermits();
        mSatelliteControllerUT.requestIsSatelliteEnabled(mIsSatelliteEnabledReceiver);
        processAllMessages();
        assertTrue(waitForRequestIsSatelliteEnabledResult(1));
        assertEquals(
                SATELLITE_RESULT_INVALID_TELEPHONY_STATE, mQueriedIsSatelliteEnabledResultCode);


        logd("testIsSatelliteEnabled: setUpResponseForRequestIsSatelliteSupported");
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        logd("testIsSatelliteEnabled: verifySatelliteSupported");
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestIsSatelliteEnabled(mIsSatelliteEnabledReceiver);
        processAllMessages();
        assertEquals(SATELLITE_RESULT_SUCCESS, mQueriedIsSatelliteEnabledResultCode);
        assertEquals(mSatelliteControllerUT.isSatelliteEnabledOrBeingEnabled(),
                mQueriedIsSatelliteEnabled);
    }

    @Test
    public void testOnSatelliteServiceConnected() {
        verifySatelliteSupported(false, SATELLITE_RESULT_ERROR);
        verifySatelliteEnabled(false, SATELLITE_RESULT_INVALID_TELEPHONY_STATE);

        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);

        setUpResponseForRequestIsSatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.onSatelliteServiceConnected();
        processAllMessages();

        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
    }

    @Test
    public void testRegisterForSatelliteModemStateChanged() {
        ISatelliteModemStateCallback callback = new ISatelliteModemStateCallback.Stub() {
            @Override
            public void onSatelliteModemStateChanged(int state) {
                logd("onSatelliteModemStateChanged: state=" + state);
            }

            @Override
            public void onEmergencyModeChanged(boolean isEmergency) {
                logd("onEmergencyModeChanged: emergency=" + isEmergency);
            }

            @Override
            public void onRegistrationFailure(int causeCode) {
                logd("onRegistrationFailure: causeCode=" + causeCode);
            }

            @Override
            public void onTerrestrialNetworkAvailableChanged(boolean isAvailable) {
                logd("onTerrestrialNetworkAvailableChanged: isAvailable=" + isAvailable);
            }
        };
        int errorCode = mSatelliteControllerUT.registerForSatelliteModemStateChanged(callback);
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE, errorCode);
        verify(mMockSatelliteSessionController, never())
                .registerForSatelliteModemStateChanged(callback);

        resetSatelliteControllerUTToSupportedAndProvisionedState();
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);

        errorCode = mSatelliteControllerUT.registerForSatelliteModemStateChanged(callback);
        assertEquals(SATELLITE_RESULT_SUCCESS, errorCode);
        processAllMessages();
        verify(mMockSatelliteSessionController).registerForSatelliteModemStateChanged(callback);
    }

    @Test
    public void testUnregisterForSatelliteModemStateChanged() {
        ISatelliteModemStateCallback callback = new ISatelliteModemStateCallback.Stub() {
            @Override
            public void onSatelliteModemStateChanged(int state) {
                logd("onSatelliteModemStateChanged: state=" + state);
            }

            @Override
            public void onEmergencyModeChanged(boolean isEmergency) {
                logd("onEmergencyModeChanged: emergency=" + isEmergency);
            }

            @Override
            public void onRegistrationFailure(int causeCode) {
                logd("onRegistrationFailure: causeCode=" + causeCode);
            }

            @Override
            public void onTerrestrialNetworkAvailableChanged(boolean isAvailable) {
                logd("onTerrestrialNetworkAvailableChanged: isAvailable=" + isAvailable);
            }
        };
        mSatelliteControllerUT.unregisterForModemStateChanged(callback);
        verify(mMockSatelliteSessionController, never())
                .unregisterForSatelliteModemStateChanged(callback);

        resetSatelliteControllerUTToSupportedAndProvisionedState();
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);
        mSatelliteControllerUT.unregisterForModemStateChanged(callback);
        processAllMessages();
        verify(mMockSatelliteSessionController).unregisterForSatelliteModemStateChanged(callback);
    }

    @Test
    public void testRegisterForSatelliteProvisionStateChanged() throws Exception {
        Semaphore semaphore = new Semaphore(0);
        ISatelliteProvisionStateCallback callback =
                new ISatelliteProvisionStateCallback.Stub() {
                    @Override
                    public void onSatelliteProvisionStateChanged(boolean provisioned) {
                        logd("onSatelliteProvisionStateChanged: provisioned=" + provisioned);
                        try {
                            semaphore.release();
                        } catch (Exception ex) {
                            loge("onSatelliteProvisionStateChanged: Got exception in releasing "
                                    + "semaphore, ex=" + ex);
                        }
                    }

                    @Override
                    public void onSatelliteSubscriptionProvisionStateChanged(
                            List<SatelliteSubscriberProvisionStatus> status) {
                        logd("onSatelliteSubscriptionProvisionStateChanged: " + status);
                    }
                };
        int errorCode = mSatelliteControllerUT.registerForSatelliteProvisionStateChanged(callback);
        assertEquals(SATELLITE_RESULT_SUCCESS, errorCode);

        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        errorCode = mSatelliteControllerUT.registerForSatelliteProvisionStateChanged(callback);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteProvisionStateChanged"));
        assertEquals(SATELLITE_RESULT_SUCCESS, errorCode);

        try {
            setSatelliteSubscriberTesting(true);
        } catch (Exception ex) {
            fail("provisionSatelliteService.setSatelliteSubscriberTesting: ex=" + ex);
        }
        doReturn(true).when(mMockSubscriptionManagerService).isSatelliteProvisionedForNonIpDatagram(
                anyInt());

        String mText = "This is test provision data.";
        byte[] testProvisionData = mText.getBytes();
        CancellationSignal cancellationSignal = new CancellationSignal();
        ICancellationSignal cancelRemote = null;
        mIIntegerConsumerResults.clear();
        cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_SATELLITE_TOKEN,
                testProvisionData, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteProvisionStateChanged"));
        mSatelliteControllerUT.unregisterForSatelliteProvisionStateChanged(callback);
        semaphore.drainPermits();
        cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_SATELLITE_TOKEN,
                testProvisionData, mIIntegerConsumer);
        processAllMessages();
        assertFalse(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteProvisionStateChanged"));
    }

    @Test
    public void testRegisterForSatelliteDatagram() {
        ISatelliteDatagramCallback callback =
                new ISatelliteDatagramCallback.Stub() {
                    @Override
                    public void onSatelliteDatagramReceived(long datagramId,
                            @NonNull SatelliteDatagram datagram, int pendingCount,
                            @NonNull IVoidConsumer internalAck) {
                        logd("onSatelliteDatagramReceived");
                    }
                };
        when(mMockDatagramController.registerForSatelliteDatagram(anyInt(), eq(callback)))
                .thenReturn(SATELLITE_RESULT_SUCCESS);
        int errorCode = mSatelliteControllerUT.registerForIncomingDatagram(callback);
        assertEquals(SATELLITE_RESULT_SUCCESS, errorCode);
        verify(mMockDatagramController).registerForSatelliteDatagram(anyInt(), eq(callback));
    }

    @Test
    public void testUnregisterForSatelliteDatagram() {
        ISatelliteDatagramCallback callback =
                new ISatelliteDatagramCallback.Stub() {
                    @Override
                    public void onSatelliteDatagramReceived(long datagramId,
                            @NonNull SatelliteDatagram datagram, int pendingCount,
                            @NonNull IVoidConsumer internalAck) {
                        logd("onSatelliteDatagramReceived");
                    }
                };
        doNothing().when(mMockDatagramController)
                .unregisterForSatelliteDatagram(anyInt(), eq(callback));
        mSatelliteControllerUT.unregisterForIncomingDatagram(callback);
        verify(mMockDatagramController).unregisterForSatelliteDatagram(anyInt(), eq(callback));
    }

    @Test
    public void testSendSatelliteDatagram() {
        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());

        int[] sosDatagramTypes = {SatelliteManager.DATAGRAM_TYPE_SOS_MESSAGE,
                SatelliteManager.DATAGRAM_TYPE_LAST_SOS_MESSAGE_STILL_NEED_HELP,
                SatelliteManager.DATAGRAM_TYPE_LAST_SOS_MESSAGE_NO_HELP_NEEDED};
        for (int datagramType : sosDatagramTypes) {
            mSatelliteControllerUT =
                    new TestSatelliteController(mContext, Looper.myLooper(), mFeatureFlags);
            mIIntegerConsumerSemaphore.drainPermits();
            mIIntegerConsumerResults.clear();
            clearInvocations(mMockDatagramController);
            clearInvocations(mMockPointingAppController);

            mSatelliteControllerUT.sendDatagram(datagramType, datagram, true,
                    mIIntegerConsumer);
            processAllMessages();
            assertTrue(waitForIIntegerConsumerResult(1));
            assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE,
                    (long) mIIntegerConsumerResults.get(0));
            verify(mMockDatagramController, never()).sendSatelliteDatagram(anyInt(),
                    eq(datagramType), eq(datagram), eq(true), any());

            mIIntegerConsumerResults.clear();
            setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
            verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
            setProvisionedState(false);
            processAllMessages();
            verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
            mSatelliteControllerUT.sendDatagram(datagramType, datagram, true,
                    mIIntegerConsumer);
            processAllMessages();
            assertTrue(waitForIIntegerConsumerResult(1));
            assertEquals(SATELLITE_RESULT_SERVICE_NOT_PROVISIONED,
                    (long) mIIntegerConsumerResults.get(0));
            verify(mMockDatagramController, never()).sendSatelliteDatagram(anyInt(),
                    eq(datagramType), eq(datagram), eq(true), any());

            mIIntegerConsumerResults.clear();
            setProvisionedState(true);
            processAllMessages();
            verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
            mSatelliteControllerUT.sendDatagram(datagramType, datagram, true,
                    mIIntegerConsumer);
            processAllMessages();
            assertFalse(waitForIIntegerConsumerResult(1));
            verify(mMockDatagramController, times(1)).sendSatelliteDatagram(anyInt(),
                    eq(datagramType), eq(datagram), eq(true), any());
            verify(mMockPointingAppController, times(1)).startPointingUI(eq(true), anyBoolean(),
                    anyBoolean());
        }
    }

    @Test
    public void testPollPendingSatelliteDatagrams() {
        mIIntegerConsumerResults.clear();
        mSatelliteControllerUT.pollPendingDatagrams(mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE,
                (long) mIIntegerConsumerResults.get(0));
        verify(mMockDatagramController, never()).pollPendingSatelliteDatagrams(anyInt(), any());

        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(false);
        processAllMessages();
        verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.pollPendingDatagrams(mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SERVICE_NOT_PROVISIONED,
                (long) mIIntegerConsumerResults.get(0));
        verify(mMockDatagramController, never()).pollPendingSatelliteDatagrams(anyInt(), any());

        mIIntegerConsumerResults.clear();
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.pollPendingDatagrams(mIIntegerConsumer);
        processAllMessages();
        assertFalse(waitForIIntegerConsumerResult(1));
        verify(mMockDatagramController, times(1)).pollPendingSatelliteDatagrams(anyInt(), any());
    }

    @Test
    public void testProvisionSatelliteService() {
        String mText = "This is test provision data.";
        byte[] testProvisionData = mText.getBytes();
        CancellationSignal cancellationSignal = new CancellationSignal();
        ICancellationSignal cancelRemote = null;
        mIIntegerConsumerResults.clear();
        cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_SATELLITE_TOKEN,
                testProvisionData, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_REQUEST_NOT_SUPPORTED,
                (long) mIIntegerConsumerResults.get(0));
        assertNull(cancelRemote);

        resetSatelliteControllerUT();
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_SATELLITE_TOKEN,
                testProvisionData, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_REQUEST_NOT_SUPPORTED,
                (long) mIIntegerConsumerResults.get(0));
        assertNull(cancelRemote);

        resetSatelliteControllerUT();
        String testIccID = "012345678";
        List<SubscriptionInfo> allSubInfos = new ArrayList<>();
        doReturn(SUB_ID).when(mSubscriptionInfo).getSubscriptionId();
        doReturn(" ").when(mContext).getOpPackageName();
        doReturn(" ").when(mContext).getAttributionTag();
        doReturn(true).when(mSubscriptionInfo).isOnlyNonTerrestrialNetwork();
        doReturn(testIccID).when(mSubscriptionInfo).getIccId();
        allSubInfos.add(mSubscriptionInfo);
        doReturn(allSubInfos).when(mMockSubscriptionManagerService).getAllSubInfoList(any(), any());
        mTestSubscriptionManager.resetProvisionMapForNonIpDatagram();

        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(testIccID, false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_SATELLITE_TOKEN,
                testProvisionData, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        assertNotNull(cancelRemote);
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);

        // Send provision request again after the device is successfully provisioned
        cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_SATELLITE_TOKEN,
                testProvisionData, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        assertNotNull(cancelRemote);

        resetSatelliteControllerUT();
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_NEXT_SATELLITE_TOKEN, testProvisionData, mIIntegerConsumer);
        cancellationSignal.setRemote(cancelRemote);
        cancellationSignal.cancel();
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));

        resetSatelliteControllerUT();
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(testIccID, false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_SATELLITE_TOKEN,
                testProvisionData, mIIntegerConsumer);
        cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_NEXT_SATELLITE_TOKEN,
                testProvisionData, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
    }

    @Test
    public void testDeprovisionSatelliteService() {
        mIIntegerConsumerSemaphore.drainPermits();
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.deprovisionSatelliteService(
                TEST_SATELLITE_TOKEN, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_REQUEST_NOT_SUPPORTED,
                (long) mIIntegerConsumerResults.get(0));
        resetSatelliteControllerUT();
        mIIntegerConsumerResults.clear();
        mSatelliteControllerUT.deprovisionSatelliteService(
                TEST_SATELLITE_TOKEN, mIIntegerConsumer);
        doReturn(new ArrayList<>()).when(mMockSubscriptionManagerService).getAllSubInfoList(any(),
                any());
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_REQUEST_NOT_SUPPORTED,
                (long) mIIntegerConsumerResults.get(0));

        String testIccID = "012345678";
        List<SubscriptionInfo> allSubInfos = new ArrayList<>();
        doReturn(SUB_ID).when(mSubscriptionInfo).getSubscriptionId();
        doReturn(" ").when(mContext).getOpPackageName();
        doReturn(" ").when(mContext).getAttributionTag();
        doReturn(true).when(mSubscriptionInfo).isOnlyNonTerrestrialNetwork();
        doReturn(testIccID).when(mSubscriptionInfo).getIccId();
        allSubInfos.add(mSubscriptionInfo);
        doReturn(allSubInfos).when(mMockSubscriptionManagerService).getAllSubInfoList(any(), any());
        doReturn(mSubscriptionInfo).when(mMockSubscriptionManagerService).getSubscriptionInfo(
                SUB_ID);

        resetSatelliteControllerUT();
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.deprovisionSatelliteService(
                TEST_SATELLITE_TOKEN, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));

        resetSatelliteControllerUT();
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(testIccID, false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);

        String mText = "This is test provision data.";
        byte[] testProvisionData = mText.getBytes();
        ICancellationSignal cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_SATELLITE_TOKEN, testProvisionData, mIIntegerConsumer);
        processAllMessages();
        assertNotNull(cancelRemote);
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);

        mSatelliteControllerUT.deprovisionSatelliteService(
                TEST_SATELLITE_TOKEN, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
    }

    @Test
    public void testSupportedSatelliteServices() throws Exception {
        String[] satelliteProviderStrArray = {"00101", "00102"};
        mContextFixture.putStringArrayResource(
                R.array.config_satellite_providers, satelliteProviderStrArray);
        int[] expectedSupportedServices2 = {2};
        int[] expectedSupportedServices3 = {1, 3};
        int[] defaultSupportedServices = {5, 6};
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00102", expectedSupportedServices2);
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00103", expectedSupportedServices3);
        String[] expectedSupportedSatellitePlmns = {"00102", "00103"};
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        mCarrierConfigBundle.putIntArray(
                CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_DEFAULT_SERVICES_INT_ARRAY,
                defaultSupportedServices);
        TestSatelliteController testSatelliteController =
                new TestSatelliteController(mContext, Looper.myLooper(), mFeatureFlags);

        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        List<String> satellitePlmnList = testSatelliteController.getSatellitePlmnsForCarrier(
                SUB_ID);
        assertArrayEquals(expectedSupportedSatellitePlmns, satellitePlmnList.stream().toArray());
        List<Integer> supportedSatelliteServices =
                mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(SUB_ID, "00102");
        // "00101" should return carrier config assigned value, though it is in allowed list.
        assertArrayEquals(expectedSupportedServices2, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());
        supportedSatelliteServices =
                mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(SUB_ID, "00103");
        assertArrayEquals(expectedSupportedServices3, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());
        // "00104", and "00105" should return default supported service.
        supportedSatelliteServices =
                testSatelliteController.getSupportedSatelliteServicesForPlmn(SUB_ID, "00104");
        assertArrayEquals(defaultSupportedServices, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());
        supportedSatelliteServices =
                testSatelliteController.getSupportedSatelliteServicesForPlmn(SUB_ID, "00105");
        assertArrayEquals(defaultSupportedServices, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());

        // Subscriptions changed
        int[] newActiveSubIds = {SUB_ID1};
        doReturn(newActiveSubIds).when(mMockSubscriptionManagerService).getActiveSubIdList(true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        satellitePlmnList = testSatelliteController.getSatellitePlmnsForCarrier(SUB_ID);
        assertTrue(satellitePlmnList.isEmpty());
        // "00102" and "00103" should return default supported service for SUB_ID.
        supportedSatelliteServices =
                testSatelliteController.getSupportedSatelliteServicesForPlmn(SUB_ID, "00102");
        assertArrayEquals(defaultSupportedServices, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());
        supportedSatelliteServices =
                testSatelliteController.getSupportedSatelliteServicesForPlmn(SUB_ID, "00103");
        assertArrayEquals(defaultSupportedServices, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());
        // "00104", and "00105" should return default supported service for SUB_ID.
        supportedSatelliteServices =
                testSatelliteController.getSupportedSatelliteServicesForPlmn(SUB_ID, "00104");
        assertArrayEquals(defaultSupportedServices, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());
        supportedSatelliteServices =
                testSatelliteController.getSupportedSatelliteServicesForPlmn(SUB_ID, "00105");
        assertArrayEquals(defaultSupportedServices, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());

        supportedSatelliteServices =
                testSatelliteController.getSupportedSatelliteServicesForPlmn(SUB_ID1, "00102");
        assertNotNull(supportedSatelliteServices);
        assertArrayEquals(expectedSupportedServices2, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());

        supportedSatelliteServices =
                testSatelliteController.getSupportedSatelliteServicesForPlmn(SUB_ID1, "00103");
        assertArrayEquals(expectedSupportedServices3, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());
        /* "00104", and "00105" should return default supported service. */
        supportedSatelliteServices =
                testSatelliteController.getSupportedSatelliteServicesForPlmn(SUB_ID1, "00104");
        assertArrayEquals(defaultSupportedServices, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());
        supportedSatelliteServices =
                testSatelliteController.getSupportedSatelliteServicesForPlmn(SUB_ID1, "00105");
        assertArrayEquals(defaultSupportedServices, supportedSatelliteServices.stream()
                .mapToInt(Integer::intValue)
                .toArray());
    }

    @Test
    public void testConfigureSatellitePlmnOnCarrierConfigChanged() {
        logd("testConfigureSatellitePlmnOnCarrierConfigChanged");

        String[] satelliteProviderStrArray =
                {"00101", "00102", "00103", "00104", "00105"};
        List<String> satellitePlmnListFromOverlayConfig =
                Arrays.stream(satelliteProviderStrArray).toList();
        mContextFixture.putStringArrayResource(
                R.array.config_satellite_providers, satelliteProviderStrArray);

        /* Initially, the radio state is ON. In the constructor, satelliteController registers for
         the radio state changed events and immediately gets the radio state changed event as ON. */
        doReturn(false).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        mCarrierConfigChangedListenerList.clear();
        TestSatelliteController testSatelliteController =
                new TestSatelliteController(mContext, Looper.myLooper(), mFeatureFlags);
        processAllMessages();
        List<String> carrierPlmnList = testSatelliteController.getSatellitePlmnsForCarrier(
                SUB_ID);
        verify(mPhone, never()).setSatellitePlmn(
                anyInt(), anyList(), anyList(), any(Message.class));
        assertTrue(carrierPlmnList.isEmpty());
        reset(mMockSatelliteModemInterface);

        // Test setSatellitePlmn() when Carrier Config change event triggered.
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        int[] supportedServices2 = {2};
        int[] supportedServices3 = {1, 3};
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00102", supportedServices2);
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00103", supportedServices3);
        List<String> expectedCarrierPlmnList = Arrays.asList("00102", "00103");

        mCarrierConfigChangedListenerList.clear();
        when(mPhone.getSignalStrengthController()).thenReturn(mSignalStrengthController);
        when(mPhone.getDeviceStateMonitor()).thenReturn(mDeviceStateMonitor);
        testSatelliteController =
                new TestSatelliteController(mContext, Looper.myLooper(), mFeatureFlags);

        // Trigger carrier config changed with empty carrier supported satellite services.
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                new PersistableBundle());
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        carrierPlmnList = testSatelliteController.getSatellitePlmnsForCarrier(SUB_ID);
        assertTrue(carrierPlmnList.isEmpty());
        List<String> allSatellitePlmnList = SatelliteServiceUtils.mergeStrLists(
                carrierPlmnList, satellitePlmnListFromOverlayConfig);
        verify(mPhone, times(1)).setSatellitePlmn(anyInt(),
                eq(EMPTY_STRING_LIST), eq(allSatellitePlmnList), any(Message.class));
        reset(mMockSatelliteModemInterface);
        reset(mPhone);

        // Trigger carrier config changed with non-empty carrier supported satellite services.
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        carrierPlmnList = testSatelliteController.getSatellitePlmnsForCarrier(SUB_ID);
        allSatellitePlmnList = SatelliteServiceUtils.mergeStrLists(
                carrierPlmnList, satellitePlmnListFromOverlayConfig);
        assertEquals(expectedCarrierPlmnList, carrierPlmnList);
        verify(mPhone, times(1)).setSatellitePlmn(anyInt(),
                any(), eq(allSatellitePlmnList), any(Message.class));
        reset(mMockSatelliteModemInterface);
        reset(mPhone);

         /* setSatellitePlmn() is called regardless whether satellite attach for carrier is
           supported. */
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                false);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        verify(mPhone, times(1)).setSatellitePlmn(anyInt(),
                any(), eq(allSatellitePlmnList), any(Message.class));
        reset(mMockSatelliteModemInterface);
        reset(mPhone);

        // Test empty config_satellite_providers and empty carrier PLMN list
        // allSatellitePlmnList is stored in shared preference, so plmns will not be removed
        mCarrierConfigChangedListenerList.clear();
        mContextFixture.putStringArrayResource(
                R.array.config_satellite_providers, EMPTY_STRING_ARRAY);
        when(mPhone.getSignalStrengthController()).thenReturn(mSignalStrengthController);
        when(mPhone.getDeviceStateMonitor()).thenReturn(mDeviceStateMonitor);
        testSatelliteController =
                new TestSatelliteController(mContext, Looper.myLooper(), mFeatureFlags);
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                new PersistableBundle());
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        carrierPlmnList = testSatelliteController.getSatellitePlmnsForCarrier(SUB_ID);
        assertTrue(carrierPlmnList.isEmpty());
        verify(mPhone, times(1)).setSatellitePlmn(anyInt(),
                eq(EMPTY_STRING_LIST), eq(allSatellitePlmnList), any(Message.class));
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
    }

    @Test
    public void testConfigureEmergencyAndDisasterPlmnsOnCarrierConfigChanged() throws Exception {
        logd("testConfigureEmergencyAndDisasterPlmnsOnCarrierConfigChanged");
        mSatelliteControllerUT.setCallOnlySuperMethod();

        setUpResponseForRequestSetSatelliteEnabledForCarrier(true, SATELLITE_RESULT_SUCCESS);

        // Satellite attach and entitlement are supported.
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL,
                true);
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, true);
        mSatelliteControllerUT.clearSatelliteEnabledByDefaultForReasonCache();
        // Emergency and disaster PLMNs are not supported.
        int[] supportedServices2 = {2};
        int[] supportedServices3 = {1, 3};
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00102", supportedServices2);
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00103", supportedServices3);
        List<String> expectedCarrierPlmnList = Arrays.asList("00102", "00103");
        List<String> expectedAllSatellitePlmnList = new ArrayList<>(expectedCarrierPlmnList);
        setEntitlementPlmnList(expectedCarrierPlmnList);

        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        logd("Trigger carrier config changed without supported emergency and disaster"
                + " satellite services");
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        ArgumentCaptor<List<String>> configuredCarrierPlmnListCaptor =
                ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<List<String>> configuredAllPlmnListCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mPhone, times(3)).setSatellitePlmn(anyInt(),
                configuredCarrierPlmnListCaptor.capture(), configuredAllPlmnListCaptor.capture(),
                any(Message.class));
        logd("configuredCarrierPlmnListCaptor: "
                + String.join(",", configuredCarrierPlmnListCaptor.getValue()));
        logd("configuredAllPlmnListCaptor: "
                + String.join(",", configuredAllPlmnListCaptor.getValue()));
        // By default, satellite is not entitled for all carriers. Thus, satellite is disabled for
        // all carriers.
        verify(mPhone, times(1)).setSatelliteEnabledForCarrier(anyInt(), eq(false),
                any(Message.class));
        // The configured carrier PLMN list should be the same as the normal-service carrier
        // PLMN list
        assertTrue(expectedCarrierPlmnList.containsAll(configuredCarrierPlmnListCaptor.getValue()));
        // As satellite is not enabled, configuredCarrierPlmnListCaptor will be empty
        assertEquals(new ArrayList<>(), configuredCarrierPlmnListCaptor.getValue());

        // Emergency and disaster PLMNs are supported.
        List<String> expectedEmergencyPlmnList = Arrays.asList("00104", "00105");
        List<Integer> expectedSupportedEmergencyServicesOfPlmn104 = Arrays.asList(5, 7);
        List<String> expectedDisasterPlmnList = Arrays.asList("00106", "00107");
        List<Integer> expectedSupportedDisasterServicesOfPlmn106 = Arrays.asList(3, 6);
        List<Integer> expectedSupportedEmergencyServicesOfPlmn105 = Arrays.asList(7);
        List<Integer> expectedSupportedDisasterServicesOfPlmn107 = Arrays.asList(3);
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00104", new int[] {5, 7});
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00105", new int[] {7});
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00106", new int[] {3, 6});
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00107", new int[] {3});
        expectedAllSatellitePlmnList.addAll(expectedEmergencyPlmnList);
        expectedAllSatellitePlmnList.addAll(expectedDisasterPlmnList);
        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        mCarrierConfigBundle.putStringArray(CarrierConfigManager
                        .KEY_SATELLITE_SUPPORTED_EMERGENCY_PLMN_STRING_ARRAY,
                expectedEmergencyPlmnList.toArray(new String[0]));
        mCarrierConfigBundle.putStringArray(CarrierConfigManager
                        .KEY_SATELLITE_SUPPORTED_DISASTER_PLMN_STRING_ARRAY,
                expectedDisasterPlmnList.toArray(new String[0]));
        logd("Trigger carrier config changed with supported emergency and disaster PLMNs");
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        verify(mPhone, times(5)).setSatellitePlmn(anyInt(),
                configuredCarrierPlmnListCaptor.capture(), configuredAllPlmnListCaptor.capture(),
                any(Message.class));
        logd("configuredCarrierPlmnListCaptor: "
                + String.join(",", configuredCarrierPlmnListCaptor.getValue()));
        logd("configuredAllPlmnListCaptor: "
                + String.join(",", configuredAllPlmnListCaptor.getValue()));
        assertTrue(configuredCarrierPlmnListCaptor.getValue().containsAll(
                expectedEmergencyPlmnList));
        assertTrue(configuredCarrierPlmnListCaptor.getValue().containsAll(
                expectedDisasterPlmnList));
        assertFalse(configuredCarrierPlmnListCaptor.getValue()
                .containsAll(expectedCarrierPlmnList));
        assertTrue(
                expectedAllSatellitePlmnList.containsAll(configuredAllPlmnListCaptor.getValue()));
        assertTrue(
                configuredAllPlmnListCaptor.getValue().containsAll(expectedAllSatellitePlmnList));
        // Satellite is enabled for the carriers with supported emergency and disaster PLMNs.
        verify(mPhone, times(2)).setSatelliteEnabledForCarrier(anyInt(), eq(true),
                any(Message.class));

        // Verify the supported emergency services for PLMN 00104 are the same as the configured
        // values.
        List<Integer> supportedEmergencyServicesOfPlmn104 =
                mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(SUB_ID, "00104");
        assertTrue(supportedEmergencyServicesOfPlmn104.containsAll(
                expectedSupportedEmergencyServicesOfPlmn104));
        assertTrue(expectedSupportedEmergencyServicesOfPlmn104.containsAll(
                supportedEmergencyServicesOfPlmn104));
        // Verify the supported emergency services for PLMN 00105 are the same as the configured
        // values.
        List<Integer> supportedEmergencyServicesOfPlmn105 =
                mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(SUB_ID, "00105");
        assertTrue(supportedEmergencyServicesOfPlmn105.containsAll(
                expectedSupportedEmergencyServicesOfPlmn105));
        assertTrue(expectedSupportedEmergencyServicesOfPlmn105.containsAll(
                supportedEmergencyServicesOfPlmn105));
        // Verify the supported disaster services for PLMN 00106 are the same as the configured
        // values.
        List<Integer> supportedDisasterServicesOfPlmn106 =
                mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(SUB_ID, "00106");
        assertTrue(supportedDisasterServicesOfPlmn106.containsAll(
                expectedSupportedDisasterServicesOfPlmn106));
        assertTrue(expectedSupportedDisasterServicesOfPlmn106.containsAll(
                supportedDisasterServicesOfPlmn106));
        // Verify the supported disaster services for PLMN 00107 are the same as the configured
        // values.
        List<Integer> supportedDisasterServicesOfPlmn107 =
                mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(SUB_ID, "00107");
        assertTrue(supportedDisasterServicesOfPlmn107.containsAll(
                expectedSupportedDisasterServicesOfPlmn107));
        assertTrue(expectedSupportedDisasterServicesOfPlmn107.containsAll(
                supportedDisasterServicesOfPlmn107));

        // Make sure the satellite is enabled for the carrier.
        logd("Trigger satellite entitlement status updated");
        List<String> allowedPlmnList = new ArrayList<>(expectedCarrierPlmnList);
        allowedPlmnList.addAll(expectedDisasterPlmnList);
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, true, allowedPlmnList,
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        verify(mPhone, times(9)).setSatellitePlmn(anyInt(),
                configuredCarrierPlmnListCaptor.capture(), configuredAllPlmnListCaptor.capture(),
                any(Message.class));
        logd("configuredCarrierPlmnListCaptor: "
                + String.join(",", configuredCarrierPlmnListCaptor.getValue()));
        logd("configuredAllPlmnListCaptor: "
                + String.join(",", configuredAllPlmnListCaptor.getValue()));
        assertFalse(configuredCarrierPlmnListCaptor.getValue().containsAll(
                expectedEmergencyPlmnList));
        assertTrue(configuredCarrierPlmnListCaptor.getValue().containsAll(
                expectedDisasterPlmnList));
        assertTrue(configuredCarrierPlmnListCaptor.getValue()
                .containsAll(expectedCarrierPlmnList));
        assertTrue(
                expectedAllSatellitePlmnList.containsAll(configuredAllPlmnListCaptor.getValue()));
        assertTrue(
                configuredAllPlmnListCaptor.getValue().containsAll(expectedAllSatellitePlmnList));
        verify(mPhone, times(4)).setSatelliteEnabledForCarrier(anyInt(), eq(true),
                any(Message.class));
    }

    @Test
    public void testSatelliteCommunicationRestriction() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        // Remove restriction reason if exist
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        setUpResponseForRequestSetSatelliteEnabledForCarrier(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestSetSatelliteEnabledForCarrier(false, SATELLITE_RESULT_SUCCESS);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        mSatelliteControllerUT.removeAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        mSatelliteControllerUT.removeAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(2));

        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(1));

        Set<Integer> restrictionSet =
                mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertTrue(!restrictionSet.contains(SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        assertTrue(!restrictionSet.contains(
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION));

        // Add satellite attach restriction reason by user
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        setUpResponseForRequestSetSatelliteEnabledForCarrier(false, SATELLITE_RESULT_SUCCESS);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        mSatelliteControllerUT.addAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        processAllMessages();
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(false), any(Message.class));
        assertTrue(waitForIIntegerConsumerResult(1));
        restrictionSet =
                mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertTrue(restrictionSet.contains(SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));

        // remove satellite restriction reason by user
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        setUpResponseForRequestSetSatelliteEnabledForCarrier(true, SATELLITE_RESULT_SUCCESS);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        mSatelliteControllerUT.removeAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        restrictionSet =
                mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertTrue(!restrictionSet.contains(SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any(Message.class));

        // Add satellite attach restriction reason by user
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        setUpResponseForRequestSetSatelliteEnabledForCarrier(false, SATELLITE_RESULT_SUCCESS);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        mSatelliteControllerUT.addAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        restrictionSet =
                mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertTrue(restrictionSet.contains(SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(false), any(Message.class));

        // add satellite attach restriction reason by geolocation
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        setUpResponseForRequestSetSatelliteEnabledForCarrier(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.addAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION, mIIntegerConsumer);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        restrictionSet =
                mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertTrue(restrictionSet.contains(SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION));
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(false), any(Message.class));

        // remove satellite attach restriction reason by geolocation
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        setUpResponseForRequestSetSatelliteEnabledForCarrier(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.removeAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION, mIIntegerConsumer);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        restrictionSet =
                mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertTrue(!restrictionSet.contains(
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION));
        verify(mPhone, times(2))
                .setSatelliteEnabledForCarrier(anyInt(), eq(false), any(Message.class));

        // remove satellite restriction reason by user
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        setUpResponseForRequestSetSatelliteEnabledForCarrier(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.removeAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        restrictionSet =
                mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertTrue(!restrictionSet.contains(SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(true), any(Message.class));
        reset(mMockSatelliteModemInterface);
    }

    @Test
    public void testIsSatelliteAttachRequired() {
        TestSatelliteController satelliteController =
                new TestSatelliteController(mContext, Looper.myLooper(), mFeatureFlags);
        mSatelliteCapabilitiesSemaphore.drainPermits();
        satelliteController.requestSatelliteCapabilities(mSatelliteCapabilitiesReceiver);
        processAllMessages();
        assertTrue(waitForRequestSatelliteCapabilitiesResult(1));
        assertEquals(
                SATELLITE_RESULT_INVALID_TELEPHONY_STATE, mQueriedSatelliteCapabilitiesResultCode);
        assertFalse(satelliteController.isSatelliteAttachRequired());

        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestSatelliteCapabilities(
                mEmptySatelliteCapabilities, SATELLITE_RESULT_SUCCESS);
        satelliteController =
                new TestSatelliteController(mContext, Looper.myLooper(), mFeatureFlags);
        verifySatelliteSupported(satelliteController, true, SATELLITE_RESULT_SUCCESS);
        mSatelliteCapabilitiesSemaphore.drainPermits();
        satelliteController.requestSatelliteCapabilities(mSatelliteCapabilitiesReceiver);
        processAllMessages();
        assertTrue(waitForRequestSatelliteCapabilitiesResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, mQueriedSatelliteCapabilitiesResultCode);
        assertEquals(mEmptySatelliteCapabilities, mQueriedSatelliteCapabilities);
        assertEquals(SatelliteManager.NT_RADIO_TECHNOLOGY_UNKNOWN,
                mSatelliteControllerUT.getSupportedNtnRadioTechnology());

        assertFalse(satelliteController.isSatelliteAttachRequired());

        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestSatelliteCapabilities(
                mSatelliteCapabilities, SATELLITE_RESULT_SUCCESS);
        satelliteController =
                new TestSatelliteController(mContext, Looper.myLooper(), mFeatureFlags);
        verifySatelliteSupported(satelliteController, true, SATELLITE_RESULT_SUCCESS);
        mSatelliteCapabilitiesSemaphore.drainPermits();
        satelliteController.requestSatelliteCapabilities(mSatelliteCapabilitiesReceiver);
        processAllMessages();
        assertTrue(waitForRequestSatelliteCapabilitiesResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, mQueriedSatelliteCapabilitiesResultCode);
        assertEquals(mSatelliteCapabilities, mQueriedSatelliteCapabilities);
        assertTrue(
                mQueriedSatelliteCapabilities.getSupportedRadioTechnologies().contains(
                        satelliteController.getSupportedNtnRadioTechnology()));
        assertEquals(mQueriedSatelliteCapabilities.getMaxBytesPerOutgoingDatagram(), 255);
        assertTrue(satelliteController.isSatelliteAttachRequired());
    }

    @Test
    public void testSatelliteModemStateChanged() {
        clearInvocations(mMockSatelliteSessionController);
        clearInvocations(mMockDatagramController);
        sendSatelliteModemStateChangedEvent(SATELLITE_MODEM_STATE_CONNECTED, null);
        processAllMessages();
        verify(mMockSatelliteSessionController, times(0)).onSatelliteModemStateChanged(
                SATELLITE_MODEM_STATE_CONNECTED);

        resetSatelliteControllerUTToSupportedAndProvisionedState();
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);
        clearInvocations(mMockSatelliteSessionController);
        clearInvocations(mMockDatagramController);
        sendSatelliteModemStateChangedEvent(SATELLITE_MODEM_STATE_UNAVAILABLE, null);
        processAllMessages();
        verify(mMockSatelliteSessionController, times(1)).onSatelliteModemStateChanged(
                eq(SATELLITE_MODEM_STATE_OFF));

        clearInvocations(mMockSatelliteSessionController);
        clearInvocations(mMockDatagramController);
        mSatelliteControllerUT.isSatelliteBeingDisabled = true;
        sendSatelliteModemStateChangedEvent(SATELLITE_MODEM_STATE_NOT_CONNECTED, null);
        processAllMessages();
        verify(mMockSatelliteSessionController, times(1)).onSatelliteModemStateChanged(
                SATELLITE_MODEM_STATE_NOT_CONNECTED);

        clearInvocations(mMockSatelliteSessionController);
        mSatelliteControllerUT.isSatelliteBeingDisabled = false;
        sendSatelliteModemStateChangedEvent(SATELLITE_MODEM_STATE_NOT_CONNECTED, null);
        processAllMessages();
        verify(mMockSatelliteSessionController, never()).onSatelliteModemStateChanged(
                SATELLITE_MODEM_STATE_NOT_CONNECTED);
    }

    @Test
    public void testRequestNtnSignalStrengthWithFeatureFlagEnabled() {
        resetSatelliteControllerUT();

        mRequestNtnSignalStrengthSemaphore.drainPermits();
        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);

        @NtnSignalStrength.NtnSignalStrengthLevel int expectedLevel = NTN_SIGNAL_STRENGTH_GREAT;
        setUpResponseForRequestNtnSignalStrength(expectedLevel, SATELLITE_RESULT_SUCCESS);
        /* In case request is not successful, result should be NTN_SIGNAL_STRENGTH_NONE */
        verifyRequestNtnSignalStrength(NTN_SIGNAL_STRENGTH_NONE, SATELLITE_RESULT_NOT_SUPPORTED);

        resetSatelliteControllerUT();
        provisionSatelliteService();

        doReturn(false).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForRequestNtnSignalStrength(expectedLevel, SATELLITE_RESULT_SUCCESS);
        verifyRequestNtnSignalStrength(NTN_SIGNAL_STRENGTH_NONE,
                SATELLITE_RESULT_REQUEST_NOT_SUPPORTED);

        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForRequestNtnSignalStrength(expectedLevel, SATELLITE_RESULT_SUCCESS);
        verifyRequestNtnSignalStrength(expectedLevel, SATELLITE_RESULT_SUCCESS);

        resetSatelliteControllerUT();
        provisionSatelliteService();
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        // reset cache to NTN_SIGNAL_STRENGTH_NONE
        sendNtnSignalStrengthChangedEvent(NTN_SIGNAL_STRENGTH_NONE, null);
        processAllMessages();
        expectedLevel = NTN_SIGNAL_STRENGTH_POOR;
        setUpResponseForRequestNtnSignalStrength(expectedLevel, SATELLITE_RESULT_SUCCESS);
        verifyRequestNtnSignalStrength(expectedLevel, SATELLITE_RESULT_SUCCESS);
    }

    @Test
    public void testRegisterForNtnSignalStrengthChangedWithFeatureFlagEnabled() {
        Semaphore semaphore = new Semaphore(0);
        final NtnSignalStrength[] signalStrength = new NtnSignalStrength[1];
        INtnSignalStrengthCallback callback =
                new INtnSignalStrengthCallback.Stub() {
                    @Override
                    public void onNtnSignalStrengthChanged(NtnSignalStrength ntnSignalStrength) {
                        logd("onNtnSignalStrengthChanged: ntnSignalStrength="
                                + ntnSignalStrength);
                        try {
                            signalStrength[0] = ntnSignalStrength;
                            semaphore.release();
                        } catch (Exception ex) {
                            loge("onNtnSignalStrengthChanged: Got exception in releasing "
                                    + "semaphore, ex=" + ex);
                        }
                    }
                };

        verifyRegisterForNtnSignalStrengthChanged(SUB_ID, callback,
                SATELLITE_RESULT_INVALID_TELEPHONY_STATE);

        setUpResponseForRequestIsSatelliteSupported(false,
                SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifyRegisterForNtnSignalStrengthChanged(SUB_ID, callback,
                SATELLITE_RESULT_NOT_SUPPORTED);

        @NtnSignalStrength.NtnSignalStrengthLevel int expectedLevel = NTN_SIGNAL_STRENGTH_NONE;
        verifyRequestNtnSignalStrength(expectedLevel, SATELLITE_RESULT_NOT_SUPPORTED);

        resetSatelliteControllerUT();
        setUpResponseForRequestNtnSignalStrength(expectedLevel, SATELLITE_RESULT_SUCCESS);
        provisionSatelliteService();
        verifyRegisterForNtnSignalStrengthChanged(SUB_ID, callback,
                SATELLITE_RESULT_SUCCESS);
        verifyRequestNtnSignalStrength(expectedLevel, SATELLITE_RESULT_SUCCESS);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForNtnSignalStrengthChanged"));
        assertEquals(expectedLevel, signalStrength[0].getLevel());

        expectedLevel = NTN_SIGNAL_STRENGTH_GOOD;
        sendNtnSignalStrengthChangedEvent(expectedLevel, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForNtnSignalStrengthChanged"));
        assertEquals(expectedLevel, signalStrength[0].getLevel());
        verifyRequestNtnSignalStrength(NTN_SIGNAL_STRENGTH_GOOD, SATELLITE_RESULT_SUCCESS);

        expectedLevel = NTN_SIGNAL_STRENGTH_POOR;
        sendNtnSignalStrengthChangedEvent(expectedLevel, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForNtnSignalStrengthChanged"));
        assertEquals(expectedLevel, signalStrength[0].getLevel());
        verifyRequestNtnSignalStrength(NTN_SIGNAL_STRENGTH_POOR, SATELLITE_RESULT_SUCCESS);

        mSatelliteControllerUT.unregisterForNtnSignalStrengthChanged(callback);
        sendNtnSignalStrengthChangedEvent(NTN_SIGNAL_STRENGTH_GREAT, null);
        processAllMessages();
        assertFalse(waitForForEvents(
                semaphore, 1, "testRegisterForNtnSignalStrengthChanged"));
        /* Even if all listeners are unregistered, the cache is updated with the latest value when a
         new value event occurs. */
        verifyRequestNtnSignalStrength(NTN_SIGNAL_STRENGTH_GREAT, SATELLITE_RESULT_SUCCESS);
    }

    @Test
    public void testSendingNtnSignalStrengthWithFeatureEnabled() {
        int expectedResult = SATELLITE_RESULT_SUCCESS;
        // startSendingNtnSignalStrength() is requested when screen on event comes.
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        provisionSatelliteService();
        setUpResponseForStartSendingNtnSignalStrength(expectedResult);

        // but it is ignored because satellite is disabled
        setUpResponseForRequestIsSatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
        sendCmdStartSendingNtnSignalStrengthChangedEvent(true);
        processAllMessages();
        verify(mMockSatelliteModemInterface, never())
                .startSendingNtnSignalStrength(any(Message.class));

        // after satellite is enabled, startSendingNtnSignalStrength() is requested normally
        resetSatelliteControllerUT();
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        provisionSatelliteService();
        setUpResponseForStartSendingNtnSignalStrength(expectedResult);
        setUpResponseForRequestIsSatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);
        processAllMessages();
        sendCmdStartSendingNtnSignalStrengthChangedEvent(true);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(1))
                .startSendingNtnSignalStrength(any(Message.class));

        // requested again but ignored as expected and current state are matched.
        setUpResponseForStartSendingNtnSignalStrength(expectedResult);
        sendCmdStartSendingNtnSignalStrengthChangedEvent(true);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(1))
                .startSendingNtnSignalStrength(any(Message.class));

        // stopSendingNtnSignalStrength() is requested when screen off event comes.
        reset(mMockSatelliteModemInterface);
        setUpResponseForRequestIsSatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForStopSendingNtnSignalStrength(expectedResult);
        sendCmdStartSendingNtnSignalStrengthChangedEvent(false);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(1))
                .stopSendingNtnSignalStrength(any(Message.class));

        // requested again but ignored as expected and current state are matched.
        setUpResponseForStopSendingNtnSignalStrength(expectedResult);
        sendCmdStartSendingNtnSignalStrengthChangedEvent(false);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(1))
                .stopSendingNtnSignalStrength(any(Message.class));

        // startSendingNtnSignalStrength() is requested but received fail from the service.
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForStartSendingNtnSignalStrength(SATELLITE_RESULT_INVALID_MODEM_STATE);
        sendCmdStartSendingNtnSignalStrengthChangedEvent(true);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(1))
                .startSendingNtnSignalStrength(any(Message.class));

        /* stopSendingNtnSignalStrength() is ignored because startSendingNtnSignalStrength has
           failed thus current state is stopSendingNtnSignalStrength */
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForStopSendingNtnSignalStrength(SATELLITE_RESULT_NO_RESOURCES);
        sendCmdStartSendingNtnSignalStrengthChangedEvent(false);
        processAllMessages();
        verify(mMockSatelliteModemInterface, never())
                .stopSendingNtnSignalStrength(any(Message.class));

        // startSendingNtnSignalStrength() is requested and modem state is changed
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForStartSendingNtnSignalStrength(SATELLITE_RESULT_SUCCESS);
        sendCmdStartSendingNtnSignalStrengthChangedEvent(true);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(1))
                .startSendingNtnSignalStrength(any(Message.class));

        // stopSendingNtnSignalStrength() is failed as modem returns error
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForStopSendingNtnSignalStrength(SATELLITE_RESULT_NO_RESOURCES);
        sendCmdStartSendingNtnSignalStrengthChangedEvent(false);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(1))
                .stopSendingNtnSignalStrength(any(Message.class));

        // request stopSendingNtnSignalStrength() again and returns success
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForStopSendingNtnSignalStrength(SATELLITE_RESULT_SUCCESS);
        sendCmdStartSendingNtnSignalStrengthChangedEvent(false);
        processAllMessages();
        verify(mMockSatelliteModemInterface, times(1))
                .stopSendingNtnSignalStrength(any(Message.class));
    }

    @Test
    public void testIsSatelliteSupportedViaCarrier() {
        assertFalse(mSatelliteControllerUT.isSatelliteSupportedViaCarrier());

        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isSatelliteSupportedViaCarrier());
    }

    @Test
    public void testIsSatelliteSupportedViaCarrier_withSatelliteConfig() {
        when(mFeatureFlags.configForEnablingCarrier()).thenReturn(true);
        when(mPhone.getCarrierId()).thenReturn(CARRIER_ID_1);
        when(mMockConfigParser.getConfig()).thenReturn(mMockConfig);

        // 1. SatelliteConfig returns true, CarrierConfig returns false
        when(mMockConfig.isSatelliteAttachSupportedBySubId(anyInt())).thenReturn(true);
        when(mMockConfig.isSatelliteAttachSupportedByCarrierId(anyInt())).thenReturn(true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, false);
        invokeCarrierConfigChanged();
        assertTrue(mSatelliteControllerUT.isSatelliteSupportedViaCarrier(SUB_ID));

        // 2. SatelliteConfig returns false, CarrierConfig returns true
        when(mMockConfig.isSatelliteAttachSupportedBySubId(anyInt())).thenReturn(false);
        when(mMockConfig.isSatelliteAttachSupportedByCarrierId(anyInt())).thenReturn(false);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        invokeCarrierConfigChanged();
        assertFalse(mSatelliteControllerUT.isSatelliteSupportedViaCarrier(SUB_ID));

        // 3. SatelliteConfig returns null, should fallback to CarrierConfig
        when(mMockConfig.isSatelliteAttachSupportedBySubId(anyInt())).thenReturn(null);
        when(mMockConfig.isSatelliteAttachSupportedByCarrierId(anyInt())).thenReturn(null);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        invokeCarrierConfigChanged();
        assertTrue(mSatelliteControllerUT.isSatelliteSupportedViaCarrier(SUB_ID));
    }

    @Test
    public void testGetSatelliteDataSupportMode_withSatelliteConfig() {
        when(mFeatureFlags.configForEnablingCarrier()).thenReturn(true);
        when(mMockConfigParser.getConfig()).thenReturn(mMockConfig);
        when(mPhone.getCarrierId()).thenReturn(CARRIER_ID_1);
        when(mMockConfig.getSatelliteMaxAllowedDataMode()).thenReturn(SATELLITE_DATA_SUPPORT_ALL);
        when(mMockConfig.getSupportedSatelliteServices(anyInt()))
                .thenReturn(Map.of(SATELLITE_PLMN_1, Set.of(SERVICE_TYPE_DATA)));

        // 1. SatelliteConfig returns ALL, CarrierConfig returns BANDWIDTH_CONSTRAINED
        when(mMockConfig.getSatelliteDataSupportModeBySubId(anyInt())).thenReturn(
                SATELLITE_DATA_SUPPORT_ALL);
        when(mMockConfig.getSatelliteDataSupportModeByCarrierId(anyInt())).thenReturn(
                SATELLITE_DATA_SUPPORT_ALL);
        mCarrierConfigBundle.putInt(KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);
        invokeCarrierConfigChanged();
        assertEquals(SATELLITE_DATA_SUPPORT_ALL,
                mSatelliteControllerUT
                        .getSatelliteDataServicePolicyForPlmn(SUB_ID, SATELLITE_PLMN_1));

        // 2. SatelliteConfig returns null, fallback to CarrierConfig
        when(mMockConfig.getSatelliteDataSupportModeBySubId(anyInt())).thenReturn(null);
        when(mMockConfig.getSatelliteDataSupportModeByCarrierId(anyInt())).thenReturn(null);
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED,
                mSatelliteControllerUT
                        .getSatelliteDataServicePolicyForPlmn(SUB_ID, SATELLITE_PLMN_1));
    }

    @Test
    public void testGetCarrierRoamingNtnConnectType_withSatelliteConfig() {
        when(mMockConfigParser.getConfig()).thenReturn(mMockConfig);
        when(mPhone.getCarrierId()).thenReturn(CARRIER_ID_1);
        when(mSubscriptionInfo.getCarrierId()).thenReturn(CARRIER_ID_1);
        when(mMockConfig.isSatelliteAttachSupportedBySubId(anyInt())).thenReturn(true);
        when(mMockConfig.isSatelliteAttachSupportedByCarrierId(anyInt())).thenReturn(true);
        when(mMockSubscriptionManagerService.getSubscriptionInfo(anyInt()))
                .thenReturn(mSubscriptionInfo);

        // 1. SatelliteConfig returns MANUAL, CarrierConfig returns AUTOMATIC
        when(mMockConfig.getSatelliteNtnConnectTypeBySubId(anyInt())).thenReturn(
                CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        when(mMockConfig.getSatelliteNtnConnectTypeByCarrierId(anyInt())).thenReturn(
                CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        invokeCarrierConfigChanged();

        // ConnectType is internal and used by getSupportedConnectTypeMetrics
        assertEquals(GLOBAL_NTN_CONNECT_TYPE_MANUAL,
                mSatelliteControllerUT.getSupportedConnectTypeMetrics(SUB_ID));

        // 2. SatelliteConfig returns null, fallback to CarrierConfig
        when(mMockConfig.getSatelliteNtnConnectTypeBySubId(anyInt())).thenReturn(null);
        when(mMockConfig.getSatelliteNtnConnectTypeByCarrierId(anyInt())).thenReturn(null);
        assertEquals(GLOBAL_NTN_CONNECT_TYPE_AUTOMATIC,
                mSatelliteControllerUT.getSupportedConnectTypeMetrics(SUB_ID));
    }

    @Test
    public void testCarrierEnabledSatelliteConnectionHysteresisTime() throws Exception {
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        mCarrierConfigBundle.putInt(KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT, 1 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        doReturn(mSignalStrength).when(mPhone).getSignalStrength();
        doReturn(mSignalStrength).when(mPhone2).getSignalStrength();
        List<CellSignalStrength> cellSignalStrengthList = new ArrayList<>();
        cellSignalStrengthList.add(mCellSignalStrength);
        doReturn(cellSignalStrengthList).when(mSignalStrength).getCellSignalStrengths();
        processAllMessages();
        mSatelliteControllerUT.elapsedRealtime = 0;
        assertFalse(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone2));

        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(false);
        when(mServiceState2.isUsingNonTerrestrialNetwork()).thenReturn(false);
        sendServiceStateChangedEvent();
        processAllMessages();
        assertFalse(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone2));
        verify(mPhone, times(1)).notifyCarrierRoamingNtnModeChanged(eq(false));
        verify(mPhone2, times(1)).notifyCarrierRoamingNtnModeChanged(eq(false));
        clearInvocations(mPhone);
        clearInvocations(mPhone2);

        // Last satellite connected time of Phone2 should be 0
        NetworkRegistrationInfo satelliteNri = new NetworkRegistrationInfo.Builder()
                .setIsNonTerrestrialNetwork(true)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();
        when(mServiceState2.getNetworkRegistrationInfoList()).thenReturn(List.of(satelliteNri));
        when(mServiceState2.isUsingNonTerrestrialNetwork()).thenReturn(true);
        sendServiceStateChangedEvent();
        processAllMessages();
        // 2 minutes later and hysteresis timeout is 1 minute
        mSatelliteControllerUT.elapsedRealtime = 2 * 60 * 1000;
        // But Phone2 is connected to NTN right now
        assertTrue(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone2));
        verify(mPhone, times(0)).notifyCarrierRoamingNtnModeChanged(eq(false));
        verify(mPhone2, times(1)).notifyCarrierRoamingNtnModeChanged(eq(true));
        clearInvocations(mPhone);
        clearInvocations(mPhone2);

        // Last satellite disconnected time of Phone2 should be 2 * 60 * 1000
        when(mServiceState2.getNetworkRegistrationInfoList()).thenReturn(new ArrayList<>());
        when(mServiceState2.isUsingNonTerrestrialNetwork()).thenReturn(false);
        sendServiceStateChangedEvent();
        processAllMessages();
        // Current time (2) - last disconnected time (2) < hysteresis timeout (1)
        assertTrue(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone2));
        verify(mPhone, times(0)).notifyCarrierRoamingNtnModeChanged(eq(false));
        verify(mPhone2, times(0)).notifyCarrierRoamingNtnModeChanged(anyBoolean());
        clearInvocations(mPhone);
        clearInvocations(mPhone2);

        // Current time (4) - last disconnected time (2) > hysteresis timeout (1)
        mSatelliteControllerUT.elapsedRealtime = 4 * 60 * 1000;
        moveTimeForward(2 * 60 * 1000);
        processAllMessages();
        assertFalse(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone2));
        verify(mPhone, times(0)).notifyCarrierRoamingNtnModeChanged(eq(false));
        verify(mPhone2, times(1)).notifyCarrierRoamingNtnModeChanged(eq(false));
    }

    @Test
    public void testCarrierEnabledSatelliteConnectionHysteresisTime_BypassedWhenRestricted() throws Exception {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        mCarrierConfigBundle.putInt(KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT, 1 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);

        // Mock SATELLITE_ATTACH_ENABLED_FOR_CARRIER to be enabled initially ("1")
        doReturn("").when(mContext).getOpPackageName();
        doReturn("").when(mContext).getAttributionTag();
        doReturn("1").when(mMockSubscriptionManagerService).getSubscriptionProperty(anyInt(),
                eq(SubscriptionManager.SATELLITE_ATTACH_ENABLED_FOR_CARRIER), anyString(), anyString());

        invokeCarrierConfigChanged();
        processAllMessages();

        mSatelliteControllerUT.elapsedRealtime = 0;

        // 1. Connect Phone to Satellite
        NetworkRegistrationInfo satelliteNri = new NetworkRegistrationInfo.Builder()
                .setIsNonTerrestrialNetwork(true)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(satelliteNri));
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        sendServiceStateChangedEvent();
        processAllMessages();

        // Verify in satellite mode
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));

        // 2. Disconnect Phone from Satellite
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(new ArrayList<>());
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(false);
        sendServiceStateChangedEvent();
        processAllMessages();

        // Verify that it is STILL in satellite mode because of 1-minute hysteresis
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));

        // 3. Add non-user restriction (e.g. GEOLOCATION) -> should NOT bypass hysteresis
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSetSatelliteEnabledForCarrier(false, SATELLITE_RESULT_SUCCESS);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        mSatelliteControllerUT.addAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));

        // Verify that it is STILL in satellite mode (hysteresis applies to non-user restrictions)
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));

        // 4. User restricts satellite (toggles off) -> add user restriction
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();

        // Mock getSubscriptionProperty to return "0" (disabled)
        doReturn("0").when(mMockSubscriptionManagerService).getSubscriptionProperty(anyInt(),
                eq(SubscriptionManager.SATELLITE_ATTACH_ENABLED_FOR_CARRIER), anyString(), anyString());

        mSatelliteControllerUT.addAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));

        // Verify that it is NOT in satellite mode anymore (bypassed because of user restriction)
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
    }

    @Test
    public void testCarrierRoamingHysteresis_RaceCondition() throws Exception {
        // 1. Setup Carrier Config with 1-minute hysteresis
        mCarrierConfigBundle.putInt(KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT, 1 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        invokeCarrierConfigChanged();
        processAllMessages();

        // 2. Connect to Carrier Roaming Satellite
        NetworkRegistrationInfo satelliteNri = new NetworkRegistrationInfo.Builder()
                .setIsNonTerrestrialNetwork(true)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(satelliteNri));
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        sendServiceStateChangedEvent();
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));

        // 3. Disconnect occurs (modem reports OOS, SST updates state)
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(new ArrayList<>());
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(false);

        // Trigger disconnect event (this queues the message in SatelliteController's Handler)
        sendServiceStateChangedEvent();

        // --- THE RACE CONDITION SIMULATION ---
        // Simulating an external component (like ServiceStateStats) querying the state
        // synchronously BEFORE SatelliteController processes the queued disconnect event.
        // We call the method to trigger the buggy code path, but we DO NOT assert the transient
        // value since its timing is non-deterministic across fast/slow execution environments.
        mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone);

        // 4. Now allow SatelliteController to process the disconnect event
        processAllMessages();

        // 5. Verification: Since we are still within the 1-minute hysteresis window,
        // querying the state now MUST return true.
        // (Buggy code will return false here because step 3 wiped the state prematurely)
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
    }

    @Test
    public void testSatellitePerPlmnConfigurationUpdate_ForCarrierWithBothAutoAndManualSatellite() {
        when(mFeatureFlags.vzwAstSkyloFallback()).thenReturn(true);
        mSatelliteControllerUT.setCallOnlySuperMethod();

        PersistableBundle satelliteConfigsPerPlmnBundle = new PersistableBundle();
        PersistableBundle autoSatelliteConfigBundle = new PersistableBundle();
        autoSatelliteConfigBundle.putInt(
                CarrierConfigManager
                        .KEY_CARRIER_ROAMING_NTN_EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_INT,
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911);
        autoSatelliteConfigBundle.putInt(
                CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        SatellitePerPlmnConfiguration autoSatelliteConfig = new SatellitePerPlmnConfiguration();
        autoSatelliteConfig.plmn = "00101";
        autoSatelliteConfig.handoverType = EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911;
        autoSatelliteConfig.connectType = CarrierConfigManager
                .CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC;
        PersistableBundle manualSatelliteConfigBundle = new PersistableBundle();
        manualSatelliteConfigBundle.putInt(
                CarrierConfigManager
                        .KEY_CARRIER_ROAMING_NTN_EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_INT,
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_SOS);
        manualSatelliteConfigBundle.putInt(
                CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        SatellitePerPlmnConfiguration manualSatelliteConfig = new SatellitePerPlmnConfiguration();
        manualSatelliteConfig.handoverType = EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_SOS;
        manualSatelliteConfig.connectType = CarrierConfigManager
                .CARRIER_ROAMING_NTN_CONNECT_MANUAL;
        satelliteConfigsPerPlmnBundle.putPersistableBundle("00101", autoSatelliteConfigBundle);
        satelliteConfigsPerPlmnBundle.putPersistableBundle("00102", manualSatelliteConfigBundle);
        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE,
                satelliteConfigsPerPlmnBundle);
        mCarrierConfigBundle.putInt(KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT, 2 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putInt(CarrierConfigManager
                        .KEY_CARRIER_ROAMING_NTN_EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_INT,
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_SOS);
        mCarrierConfigBundle.putInt(
                CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        invokeCarrierConfigChanged();

        doReturn(mSignalStrength).when(mPhone).getSignalStrength();
        doReturn(mSignalStrength).when(mPhone2).getSignalStrength();
        List<CellSignalStrength> cellSignalStrengthList = new ArrayList<>();
        cellSignalStrengthList.add(mCellSignalStrength);
        doReturn(cellSignalStrengthList).when(mSignalStrength).getCellSignalStrengths();
        mSatelliteControllerUT.elapsedRealtime = 0;

        NetworkRegistrationInfo nri =
                new NetworkRegistrationInfo.Builder()
                        .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                        .build();

        // Device is in terrestrial network
        logd(
                "testSatellitePerPlmnConfigurationUpdate_ForCarrierWithBothAutoAndManualSatellite: "
                        + "Set device in terrestrial network");
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(false);
        when(mServiceState.getOperatorNumeric()).thenReturn("1234567890");
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        sendServiceStateChangedEvent();
        processAllMessages();
        assertEquals(null, mSatelliteControllerUT.getSatellitePerPlmnConfiguration(SUB_ID));
        assertEquals(
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_SOS,
                mSatelliteControllerUT
                        .getCarrierRoamingNtnEmergencyCallToSatelliteHandoverType(SUB_ID));
        clearInvocations(mPhone);
        clearInvocations(mPhone2);

        // Device connects to auto satellite
        logd(
                "testSatellitePerPlmnConfigurationUpdate_ForCarrierWithBothAutoAndManualSatellite: "
                        + "Set device in auto satellite");
        NetworkRegistrationInfo satelliteNri = new NetworkRegistrationInfo.Builder()
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(satelliteNri));
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        when(mServiceState.getOperatorNumeric()).thenReturn("00101");
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(new ArrayList<>());
        sendServiceStateChangedEvent();
        processAllMessages();
        assertEquals(
                autoSatelliteConfig,
                mSatelliteControllerUT.getSatellitePerPlmnConfiguration(SUB_ID));
        assertEquals(
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911,
                mSatelliteControllerUT
                        .getCarrierRoamingNtnEmergencyCallToSatelliteHandoverType(SUB_ID));
        clearInvocations(mPhone);
        clearInvocations(mPhone2);

        // Simulate auto satellite gap time i.e. device goes OOS, but connects again to auto
        // satellite
        // within hysteresis timeout
        logd(
                "testSatellitePerPlmnConfigurationUpdate_ForCarrierWithBothAutoAndManualSatellite: "
                        + "Simulate auto satellite gap time");
        mSatelliteControllerUT.elapsedRealtime = 1 * 60 * 1000;
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(new ArrayList<>());
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(false);
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(new ArrayList<>());
        sendServiceStateChangedEvent();
        processAllMessages();
        assertEquals(
                autoSatelliteConfig,
                mSatelliteControllerUT.getSatellitePerPlmnConfiguration(SUB_ID));
        assertEquals(
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911,
                mSatelliteControllerUT
                        .getCarrierRoamingNtnEmergencyCallToSatelliteHandoverType(SUB_ID));
        clearInvocations(mPhone);
        clearInvocations(mPhone2);

        // Devices goes truly OOS, eligible for manual satellite support
        logd(
                "testSatellitePerPlmnConfigurationUpdate_ForCarrierWithBothAutoAndManualSatellite: "
                        + "Device goes truly OOS, eligible for manual satellite support");
        mSatelliteControllerUT.elapsedRealtime = 5 * 60 * 1000;
        moveTimeForward(4 * 60 * 1000);
        processAllMessages();
        assertEquals(
                null,
                mSatelliteControllerUT.getSatellitePerPlmnConfiguration(SUB_ID));
        assertEquals(
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_SOS,
                mSatelliteControllerUT
                        .getCarrierRoamingNtnEmergencyCallToSatelliteHandoverType(SUB_ID));
        clearInvocations(mPhone);
        clearInvocations(mPhone2);

        // Device gets back on terrestrial network
        logd(
                "testSatellitePerPlmnConfigurationUpdate_ForCarrierWithBothAutoAndManualSatellite: "
                        + "Device gets back on terrestrial network");
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(false);
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        sendServiceStateChangedEvent();
        processAllMessages();
        assertEquals(null, mSatelliteControllerUT.getSatellitePerPlmnConfiguration(SUB_ID));
        assertEquals(
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_SOS,
                mSatelliteControllerUT
                        .getCarrierRoamingNtnEmergencyCallToSatelliteHandoverType(SUB_ID));
        clearInvocations(mPhone);
        clearInvocations(mPhone2);
    }

    @Test
    public void testRegisterForSatelliteCapabilitiesChangedWithFeatureFlagEnabled()
            throws Exception {
        Semaphore semaphore = new Semaphore(0);
        final SatelliteCapabilities[] satelliteCapabilities = new SatelliteCapabilities[1];
        ISatelliteCapabilitiesCallback callback =
                new ISatelliteCapabilitiesCallback.Stub() {
                    @Override
                    public void onSatelliteCapabilitiesChanged(SatelliteCapabilities capabilities) {
                        logd("onSatelliteCapabilitiesChanged: " + capabilities);
                        try {
                            satelliteCapabilities[0] = capabilities;
                            semaphore.release();
                        } catch (Exception ex) {
                            loge("onSatelliteCapabilitiesChanged: Got exception in releasing "
                                    + "semaphore, ex=" + ex);
                        }
                    }
                };

        int errorCode = mSatelliteControllerUT.registerForCapabilitiesChanged(callback);
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE, errorCode);
        assertFalse(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteCapabilitiesChanged"));

        setUpResponseForRequestIsSatelliteSupported(false,
                SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        errorCode = mSatelliteControllerUT.registerForCapabilitiesChanged(callback);
        assertEquals(SATELLITE_RESULT_NOT_SUPPORTED, errorCode);
        assertFalse(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteCapabilitiesChanged"));

        resetSatelliteControllerUT();
        provisionSatelliteService();
        errorCode = mSatelliteControllerUT.registerForCapabilitiesChanged(callback);
        assertEquals(SATELLITE_RESULT_SUCCESS, errorCode);
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteCapabilitiesChanged"));
        assertNotNull(satelliteCapabilities[0]);

        SatelliteCapabilities expectedCapabilities = mSatelliteCapabilities;
        sendSatelliteCapabilitiesChangedEvent(expectedCapabilities, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteCapabilitiesChanged"));
        assertTrue(expectedCapabilities.equals(satelliteCapabilities[0]));

        expectedCapabilities = mEmptySatelliteCapabilities;
        sendSatelliteCapabilitiesChangedEvent(expectedCapabilities, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteCapabilitiesChanged"));
        assertTrue(expectedCapabilities.equals(satelliteCapabilities[0]));

        mSatelliteControllerUT.unregisterForCapabilitiesChanged(callback);
        expectedCapabilities = mSatelliteCapabilities;
        sendSatelliteCapabilitiesChangedEvent(expectedCapabilities, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 0, "testRegisterForSatelliteCapabilitiesChanged"));

        replaceInstance(SatelliteController.class, "mSatelliteCapabilities",
                mSatelliteControllerUT, null);
        errorCode = mSatelliteControllerUT.registerForCapabilitiesChanged(callback);
        assertEquals(SATELLITE_RESULT_SUCCESS, errorCode);
        assertFalse(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteCapabilitiesChanged"));
    }

    @Test
    public void testSatelliteCommunicationRestrictionForEntitlement() throws Exception {
        logd("testSatelliteCommunicationRestrictionForEntitlement");
        mSatelliteControllerUT.setCallOnlySuperMethod();

        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        ConcurrentHashMap<Integer, Boolean> satelliteEnabledPerCarrier = new ConcurrentHashMap<>();
        replaceInstance(SatelliteController.class, "mSatelliteEntitlementStatusPerCarrier",
                mSatelliteControllerUT, satelliteEnabledPerCarrier);

        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        setUpResponseForRequestSetSatelliteEnabledForCarrier(true, SATELLITE_RESULT_SUCCESS);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        ConcurrentHashMap<Integer, Set<Integer>> satelliteAttachRestrictionForCarrierArray =
                new ConcurrentHashMap<>();
        satelliteAttachRestrictionForCarrierArray.put(SUB_ID, new HashSet<>());
        satelliteAttachRestrictionForCarrierArray.get(SUB_ID).add(
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_ENTITLEMENT);
        replaceInstance(SatelliteController.class, "mSatelliteAttachRestrictionForCarrierArray",
                mSatelliteControllerUT, satelliteAttachRestrictionForCarrierArray);

        // Verify call the requestSetSatelliteEnabledForCarrier to enable the satellite when
        // satellite service is enabled by entitlement server.
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, true, new ArrayList<>(),
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(true), any(Message.class));

        // Verify call the requestSetSatelliteEnabledForCarrier to disable the satellite when
        // satellite service is disabled by entitlement server.
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        ConcurrentHashMap<Integer, Boolean> enabledForCarrierArrayPerSub =
                new ConcurrentHashMap<>();
        enabledForCarrierArrayPerSub.put(SUB_ID, true);
        replaceInstance(SatelliteController.class, "mIsSatelliteAttachEnabledForCarrierArrayPerSub",
                mSatelliteControllerUT, enabledForCarrierArrayPerSub);
        doReturn(mIsSatelliteServiceSupported)
                .when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForRequestSetSatelliteEnabledForCarrier(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false, new ArrayList<>(),
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(false), any(Message.class));
    }

    @Test
    public void testPassSatellitePlmnToModemAfterUpdateSatelliteEntitlementStatus()
            throws Exception {
        logd("testPassSatellitePlmnToModemAfterUpdateSatelliteEntitlementStatus");
        mSatelliteControllerUT.setCallOnlySuperMethod();

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);

        // If the entitlement plmn list, the carrier plmn list, the overlay config plmn list and
        // the barred plmn list are empty, verify not passing to the modem.
        reset(mMockSatelliteModemInterface);
        List<String> entitlementPlmnList = new ArrayList<>();
        List<String> barredPlmnList = new ArrayList<>();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        verify(mMockSatelliteModemInterface, never()).requestSatelliteEnabled(
                any(SatelliteModemEnableRequestAttributes.class), any(Message.class));

        // If the entitlement plmn list and the overlay config plmn list are available and the
        // carrier plmn list and the barred plmn list are empty, verify passing to the modem.
        reset(mMockSatelliteModemInterface);
        entitlementPlmnList = Arrays.stream(new String[]{"00101", "00102", "00103"}).toList();
        List<String> mergedPlmnList = entitlementPlmnList;
        overlayConfigPlmnList =
                Arrays.stream(new String[]{"00101", "00102", "00104"}).toList();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        verifyPassingToModemAfterQueryCompleted(entitlementPlmnList, mergedPlmnList,
                overlayConfigPlmnList, barredPlmnList, false);

        // If the entitlement plmn list, the overlay config plmn list and the carrier plmn list
        // are available and the barred plmn list is empty, verify passing to the modem.
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        ConcurrentHashMap<Integer, Map<String, Set<Integer>>>
                satelliteServicesSupportedByCarriers = new ConcurrentHashMap<>();
        List<String> carrierConfigPlmnList = Arrays.stream(new String[]{"00105", "00106"}).toList();
        Map<String, Set<Integer>> plmnAndService = new HashMap<>();
        plmnAndService.put(carrierConfigPlmnList.get(0), new HashSet<>(Arrays.asList(3, 5)));
        plmnAndService.put(carrierConfigPlmnList.get(1), new HashSet<>(Arrays.asList(3)));
        satelliteServicesSupportedByCarriers.put(SUB_ID, plmnAndService);
        replaceInstance(SatelliteController.class,
                "mSatelliteServicesSupportedByCarriersFromConfig",
                mSatelliteControllerUT, satelliteServicesSupportedByCarriers);
        verifyPassingToModemAfterQueryCompleted(entitlementPlmnList, mergedPlmnList,
                overlayConfigPlmnList, barredPlmnList, false);

        // If the entitlement plmn list is empty and the overlay config plmn list and the carrier
        // plmn list are available, verify not falling back to carrier plmn list.
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        entitlementPlmnList = new ArrayList<>();
        mergedPlmnList = entitlementPlmnList;
        verifyPassingToModemAfterQueryCompleted(entitlementPlmnList, mergedPlmnList,
                overlayConfigPlmnList, barredPlmnList, false);


        // If the entitlement plmn list is empty and the overlay config plmn list, the carrier
        // plmn list and the barred plmn list are available, verify not falling back.
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        barredPlmnList = Arrays.stream(new String[]{"00105", "00107"}).toList();
        verifyPassingToModemAfterQueryCompleted(entitlementPlmnList, mergedPlmnList,
                overlayConfigPlmnList, barredPlmnList, false);

        // If the entitlement plmn list is null and the overlay config plmn list and the carrier
        // plmn list are available, verify not passing to the modem.
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        entitlementPlmnList = null;
        mergedPlmnList = new ArrayList<>();
        verifyPassingToModemAfterQueryCompleted(entitlementPlmnList, mergedPlmnList,
                overlayConfigPlmnList, barredPlmnList, false);

        // If the entitlement plmn list is invalid, verify not passing to the modem.
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        entitlementPlmnList = Arrays.stream(new String[]{"00101", "00102", ""}).toList();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        verify(mMockSatelliteModemInterface, never()).requestSatelliteEnabled(
                any(SatelliteModemEnableRequestAttributes.class), any(Message.class));

        // If the entitlement plmn list is invalid, verify not passing to the modem.
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        entitlementPlmnList = Arrays.stream(new String[]{"00101", "00102", "123456789"}).toList();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        verify(mMockSatelliteModemInterface, never()).requestSatelliteEnabled(
                any(SatelliteModemEnableRequestAttributes.class), any(Message.class));

        // If the entitlement plmn list is invalid, verify not passing to the modem.
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        entitlementPlmnList = Arrays.stream(new String[]{"00101", "00102", "12"}).toList();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        verify(mMockSatelliteModemInterface, never()).requestSatelliteEnabled(
                any(SatelliteModemEnableRequestAttributes.class), any(Message.class));

        // If the entitlement plmn list is invalid, verify not passing to the modem.
        reset(mMockSatelliteModemInterface);
        reset(mPhone);
        entitlementPlmnList = Arrays.stream(new String[]{"00101", "00102", "1234"}).toList();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        verify(mMockSatelliteModemInterface, never()).requestSatelliteEnabled(
                any(SatelliteModemEnableRequestAttributes.class), any(Message.class));
    }

    @Test
    public void testUpdatePlmnListPerCarrier_entitlementSupported_emptyAllowedList() throws Exception {
        logd("testUpdatePlmnListPerCarrier_entitlementSupported_emptyAllowedList");
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);

        ConcurrentHashMap<Integer, Map<String, Set<Integer>>>
                satelliteServicesSupportedByCarriers = new ConcurrentHashMap<>();
        List<String> carrierConfigPlmnList = Arrays.asList("44055");
        Map<String, Set<Integer>> plmnAndService = new HashMap<>();
        plmnAndService.put(carrierConfigPlmnList.get(0), new HashSet<>(Arrays.asList(2, 3)));
        satelliteServicesSupportedByCarriers.put(SUB_ID, plmnAndService);
        replaceInstance(SatelliteController.class,
                "mSatelliteServicesSupportedByCarriersFromConfig",
                mSatelliteControllerUT, satelliteServicesSupportedByCarriers);

        // Entitlement returns empty allowed list and barred list containing 44055
        List<String> entitlementPlmnList = new ArrayList<>();
        List<String> barredPlmnList = Arrays.asList("44055");
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        List<String> plmnListPerCarrier = mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID);
        assertTrue(plmnListPerCarrier.isEmpty());
    }

    private void verifyPassingToModemAfterQueryCompleted(List<String> entitlementPlmnList,
            List<String> mergedPlmnList, List<String> overlayConfigPlmnList,
            List<String> barredPlmnList, boolean isEntitled) {
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        List<String> plmnListPerCarrier = mSatelliteControllerUT.getSatellitePlmnsForCarrier(
                SUB_ID);
        List<String> allSatellitePlmnList = SatelliteServiceUtils.mergeStrLists(
                plmnListPerCarrier, overlayConfigPlmnList, barredPlmnList);

        assertEquals(mergedPlmnList, plmnListPerCarrier);

        if (overlayConfigPlmnList.isEmpty()) {
            assertEquals(plmnListPerCarrier, allSatellitePlmnList);
        }

        if (isEntitled) {
            verify(mPhone, atLeastOnce()).setSatellitePlmn(anyInt(),
                    eq(plmnListPerCarrier), anyList(), any(Message.class));
        } else {
            verify(mPhone, atLeastOnce()).setSatellitePlmn(anyInt(),
                    eq(new ArrayList<>()), anyList(), any(Message.class));
        }
    }

    private void setConfigData(List<String> plmnList) {
        doReturn(plmnList).when(mMockConfig).getAllSatellitePlmnsForCarrier(anyInt());
        doReturn(mMockConfig).when(mMockConfigParser).getConfig();

        Map<String, Set<Integer>> servicePerPlmn = new HashMap<>();
        List<List<Integer>> serviceLists = Arrays.asList(
                Arrays.asList(1),
                Arrays.asList(3),
                Arrays.asList(5)
        );
        for (int i = 0; i < plmnList.size(); i++) {
            servicePerPlmn.put(plmnList.get(i), new HashSet<>(serviceLists.get(i)));
        }
        doReturn(servicePerPlmn).when(mMockConfig).getSupportedSatelliteServices(anyInt());
        doReturn(mMockConfig).when(mMockConfigParser).getConfig();
    }

    @Test
    public void testUpdateSupportedSatelliteServices() throws Exception {
        logd("testUpdateSupportedSatelliteServices");
        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        replaceInstance(SatelliteController.class,
                "mSatelliteServicesSupportedByCarriersFromConfig",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<Integer> servicesPerPlmn;

        // verify whether an empty list is returned with conditions below
        // the config data plmn list : empty
        // the carrier config plmn list : empty
        setConfigData(new ArrayList<>());
        setCarrierConfigDataPlmnList(new ArrayList<>());
        invokeCarrierConfigChanged();
        servicesPerPlmn = mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(
                SUB_ID, "31016");
        assertEquals(new ArrayList<>(), servicesPerPlmn);

        // Verify whether the carrier config plmn list is returned with conditions below
        // the config data plmn list : empty
        // the carrier config plmn list : exist with services {{2}, {1, 3}, {2}}
        setConfigData(new ArrayList<>());
        setCarrierConfigDataPlmnList(Arrays.asList("00101", "00102", "00104"));
        invokeCarrierConfigChanged();
        servicesPerPlmn = mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(
                SUB_ID, "00101");
        assertEquals(Arrays.asList(2).stream().sorted().toList(),
                servicesPerPlmn.stream().sorted().toList());
        servicesPerPlmn = mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(
                SUB_ID, "00102");
        assertEquals(Arrays.asList(1, 3).stream().sorted().toList(),
                servicesPerPlmn.stream().sorted().toList());
        servicesPerPlmn = mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(
                SUB_ID, "00104");
        assertEquals(Arrays.asList(2).stream().sorted().toList(),
                servicesPerPlmn.stream().sorted().toList());

        // Verify whether the carrier config plmn list is returned with conditions below
        // the config data plmn list : exist with services {{1}, {3}, {5}}
        // the carrier config plmn list : exist with services {{2}, {1, 3}, {2}}
        setConfigData(Arrays.asList("00101", "00102", "31024"));
        setCarrierConfigDataPlmnList(Arrays.asList("00101", "00102", "00104"));
        invokeCarrierConfigChanged();
        servicesPerPlmn = mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(
                SUB_ID, "00101");
        assertEquals(Arrays.asList(1).stream().sorted().toList(),
                servicesPerPlmn.stream().sorted().toList());
        servicesPerPlmn = mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(
                SUB_ID, "00102");
        assertEquals(Arrays.asList(3).stream().sorted().toList(),
                servicesPerPlmn.stream().sorted().toList());
        servicesPerPlmn = mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(
                SUB_ID, "00104");
        assertEquals(new ArrayList<>(), servicesPerPlmn.stream().sorted().toList());
        servicesPerPlmn = mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(
                SUB_ID, "31024");
        assertEquals(Arrays.asList(5).stream().sorted().toList(),
                servicesPerPlmn.stream().sorted().toList());
    }
    private void setEntitlementPlmnList(List<String> plmnList) throws Exception {
        ConcurrentHashMap<Integer, List<String>> entitlementPlmnListPerCarrier =
                new ConcurrentHashMap<>();
        if (!plmnList.isEmpty()) {
            entitlementPlmnListPerCarrier.clear();
            entitlementPlmnListPerCarrier.put(SUB_ID, plmnList);
        }
        replaceInstance(SatelliteController.class, "mEntitlementPlmnListPerCarrier",
                mSatelliteControllerUT, entitlementPlmnListPerCarrier);
    }

    private void setEntitlementPlmnList(SatelliteController targetClass, int subId,
            List<String> plmnList) throws Exception {
        ConcurrentHashMap<Integer, List<String>> entitlementPlmnListPerCarrier =
                new ConcurrentHashMap<>();
        if (!plmnList.isEmpty()) {
            entitlementPlmnListPerCarrier.clear();
            entitlementPlmnListPerCarrier.put(subId, plmnList);
        }
        replaceInstance(SatelliteController.class, "mEntitlementPlmnListPerCarrier",
                targetClass, entitlementPlmnListPerCarrier);
    }

    private void setConfigDataPlmnList(List<String> plmnList) {
        doReturn(plmnList).when(mMockConfig).getAllSatellitePlmnsForCarrier(anyInt());
        doReturn(null).when(mMockConfig).isSatelliteAttachSupportedBySubId(anyInt());
        doReturn(null).when(mMockConfig).isSatelliteAttachSupportedByCarrierId(anyInt());
        doReturn(mMockConfig).when(mMockConfigParser).getConfig();
    }

    private void setCarrierConfigDataPlmnList(List<String> plmnList) {
        if (!plmnList.isEmpty()) {
            mCarrierConfigBundle.putBoolean(
                    CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                    true);
            PersistableBundle carrierSupportedSatelliteServicesPerProvider =
                    new PersistableBundle();
            List<String> carrierConfigPlmnList = plmnList;
            carrierSupportedSatelliteServicesPerProvider.putIntArray(
                    carrierConfigPlmnList.get(0), new int[]{2});
            carrierSupportedSatelliteServicesPerProvider.putIntArray(
                    carrierConfigPlmnList.get(1), new int[]{1, 3});
            carrierSupportedSatelliteServicesPerProvider.putIntArray(
                    carrierConfigPlmnList.get(2), new int[]{2});
            mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                            .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                    carrierSupportedSatelliteServicesPerProvider);
        } else {
            mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                            .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                    new PersistableBundle());
        }
    }

    private void invokeCarrierConfigChanged() {
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
    }

    @Test
    public void testUpdatePlmnListPerCarrier() throws Exception {
        logd("testUpdatePlmnListPerCarrier");

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        List<String> plmnListPerCarrier;

        // verify whether an empty list is returned with conditions below
        // the entitlement plmn list : empty
        // the config data plmn list : empty
        // the carrier config plmn list : empty
        setEntitlementPlmnList(new ArrayList<>());
        setConfigDataPlmnList(new ArrayList<>());
        setCarrierConfigDataPlmnList(new ArrayList<>());
        invokeCarrierConfigChanged();
        plmnListPerCarrier = mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID);
        assertEquals(new ArrayList<>(), plmnListPerCarrier.stream().sorted().toList());

        // Verify whether an empty list is returned when entitlement is supported and
        // entitlement plmn list is empty
        // the entitlement plmn list : empty
        // the config data plmn list : empty
        // the carrier config plmn list : exist
        setEntitlementPlmnList(new ArrayList<>());
        setConfigDataPlmnList(new ArrayList<>());
        setCarrierConfigDataPlmnList(Arrays.asList("00101", "00102", "00104"));
        invokeCarrierConfigChanged();
        plmnListPerCarrier = mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID);
        assertEquals(new ArrayList<>(), plmnListPerCarrier.stream().sorted().toList());

        // Verify whether an empty list is returned when entitlement is supported and
        // entitlement plmn list is empty
        // the entitlement plmn list : empty
        // the config data plmn list : exist
        // the carrier config plmn list : exist
        setEntitlementPlmnList(new ArrayList<>());
        setConfigDataPlmnList(Arrays.asList("11111", "22222", "33333"));
        setCarrierConfigDataPlmnList(Arrays.asList("00101", "00102", "00104"));
        invokeCarrierConfigChanged();
        plmnListPerCarrier = mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID);
        assertEquals(new ArrayList<>(), plmnListPerCarrier.stream().sorted().toList());

        // Verify whether the entitlement plmn list is returned with conditions below
        // the entitlement plmn list : exist
        // the config data plmn list : exist
        // the carrier config plmn list : exist
        setEntitlementPlmnList(Arrays.asList("99090", "88080", "77070"));
        setConfigDataPlmnList(Arrays.asList("11111", "22222", "33333"));
        setCarrierConfigDataPlmnList(Arrays.asList("00101", "00102", "00104"));
        invokeCarrierConfigChanged();
        plmnListPerCarrier = mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID);
        assertEquals(Arrays.asList("99090", "88080", "77070").stream().sorted().toList(),
                plmnListPerCarrier.stream().sorted().toList());

        // Verify fallback to carrier config when entitlement is not supported
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);
        setEntitlementPlmnList(new ArrayList<>());
        setConfigDataPlmnList(new ArrayList<>());
        setCarrierConfigDataPlmnList(Arrays.asList("00101", "00102", "00104"));
        invokeCarrierConfigChanged();
        plmnListPerCarrier = mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID);
        assertEquals(Arrays.asList("00101", "00102", "00104").stream().sorted().toList(),
                plmnListPerCarrier.stream().sorted().toList());

        // Verify fallback to config data when entitlement is not supported
        setEntitlementPlmnList(new ArrayList<>());
        setConfigDataPlmnList(Arrays.asList("11111", "22222", "33333"));
        setCarrierConfigDataPlmnList(Arrays.asList("00101", "00102", "00104"));
        invokeCarrierConfigChanged();
        plmnListPerCarrier = mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID);
        assertEquals(Arrays.asList("11111", "22222", "33333").stream().sorted().toList(),
                plmnListPerCarrier.stream().sorted().toList());
    }

    @Test
    public void testEntitlementStatus() throws Exception {
        logd("testEntitlementStatus");
        ConcurrentHashMap<Integer, Boolean> satelliteEnabledPerCarrier = new ConcurrentHashMap<>();
        replaceInstance(SatelliteController.class, "mSatelliteEntitlementStatusPerCarrier",
                mSatelliteControllerUT, satelliteEnabledPerCarrier);

        // Change SUB_ID's EntitlementStatus to true
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, true, new ArrayList<>(),
                new ArrayList<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        assertEquals(true, satelliteEnabledPerCarrier.get(SUB_ID));
        assertEquals(false, satelliteEnabledPerCarrier.computeIfAbsent(SUB_ID1, k -> false));

        // Change SUB_ID1's EntitlementStatus to true
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID1, true, new ArrayList<>(),
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        assertEquals(true, satelliteEnabledPerCarrier.get(SUB_ID));
        assertEquals(true, satelliteEnabledPerCarrier.get(SUB_ID1));

        // Change SUB_ID's EntitlementStatus to false
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false, new ArrayList<>(),
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        assertEquals(false, satelliteEnabledPerCarrier.get(SUB_ID));
        assertEquals(true, satelliteEnabledPerCarrier.get(SUB_ID1));
    }

    @Test
    public void testUpdateRestrictReasonForEntitlementPerCarrier() throws Exception {
        logd("testUpdateRestrictReasonForEntitlementPerCarrier");

        // Verify that the entitlement restriction reason is added before the entitlement query,
        // When the Satellite entitlement status value read from DB is disabled.
        doReturn("").when(mContext).getOpPackageName();
        doReturn("").when(mContext).getAttributionTag();
        doReturn("0").when(mMockSubscriptionManagerService).getSubscriptionProperty(anyInt(),
                eq(SATELLITE_ENTITLEMENT_STATUS), anyString(), anyString());
        doReturn(new ArrayList<>()).when(
                mMockSubscriptionManagerService).getSatelliteEntitlementPlmnList(anyInt());
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        Set<Integer> restrictionSet =
                mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertEquals(1, restrictionSet.size());
        assertTrue(restrictionSet.contains(SATELLITE_COMMUNICATION_RESTRICTION_REASON_ENTITLEMENT));
    }

    @Test
    public void testVerifyEntitlementDataInPersistenceMemory() throws Exception {
        // When the entitlement data was not set, verify for not null and empty data sets.
        assertEquals(new ArrayList<>(),
                mMockSubscriptionManagerService.getSatelliteEntitlementBarredPlmnList(anyInt()));
        assertEquals(new HashMap<>(),
                mMockSubscriptionManagerService.getSatelliteEntitlementDataPlanForPlmns(anyInt()));
        assertEquals(new HashMap<>(),
                mMockSubscriptionManagerService.getSatelliteEntitlementPlmnServiceTypeMap(
                        anyInt()));
        assertEquals(new HashMap<>(),
                mMockSubscriptionManagerService.getSatelliteEntitlementPlmnDataServicePolicy(
                        anyInt()));
        assertEquals(new HashMap<>(),
                mMockSubscriptionManagerService.getSatelliteEntitlementPlmnVoiceServicePolicy(
                        anyInt()));
    }

    @Test
    public void testUpdateEntitlementPlmnListPerCarrier() throws Exception {
        logd("testUpdateEntitlementPlmnListPerCarrier");

        // If the Satellite entitlement plmn list read from the DB is empty list and carrier
        // config plmn list also is empty , check whether an empty list is returned when calling
        // getSatellitePlmnsForCarrier before the entitlement query.
        doReturn(new ArrayList<>()).when(
                mMockSubscriptionManagerService).getSatelliteEntitlementPlmnList(anyInt());
        replaceInstance(SatelliteController.class, "mEntitlementPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        replaceInstance(SatelliteController.class,
                "mSatelliteServicesSupportedByCarriersFromConfig",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        assertEquals(new ArrayList<>(), mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID));

        // If the Satellite entitlement plmn list read from the DB is valid and carrier config
        // plmn list is empty, check whether valid entitlement plmn list is returned
        // when calling getSatellitePlmnsForCarrier before the entitlement query.
        replaceInstance(SatelliteController.class, "mEntitlementPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> expectedSatelliteEntitlementPlmnList = Arrays.asList("123456,12560");
        doReturn(expectedSatelliteEntitlementPlmnList).when(
                mMockSubscriptionManagerService).getSatelliteEntitlementPlmnList(anyInt());
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        assertEquals(expectedSatelliteEntitlementPlmnList,
                mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID));

        // If the Satellite entitlement plmn list read from the DB is valid and carrier config
        // plmn list is valid, check whether valid entitlement plmn list is returned when
        // calling getSatellitePlmnsForCarrier before the entitlement query.
        replaceInstance(SatelliteController.class, "mEntitlementPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        List<String> carrierConfigPlmnList = Arrays.asList("00102", "00103", "00105");
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(0), new int[]{2});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(1), new int[]{1, 3});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(2), new int[]{2});
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        assertEquals(expectedSatelliteEntitlementPlmnList,
                mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID));

        // If the Satellite entitlement plmn list read from the DB is empty and carrier config
        // plmn list is valid, check whether an empty list is returned when calling
        // getSatellitePlmnsForCarrier before the entitlement query since entitlement is supported.
        replaceInstance(SatelliteController.class, "mEntitlementPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        doReturn(new ArrayList<>()).when(
                mMockSubscriptionManagerService).getSatelliteEntitlementPlmnList(anyInt());
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        assertEquals(new ArrayList<>(),
                mSatelliteControllerUT.getSatellitePlmnsForCarrier(SUB_ID));
    }

    @Test
    public void testHandleEventServiceStateChanged() {
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_should_notify_availability, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        invokeCarrierConfigChanged();

        // Do nothing when the satellite is not connected
        doReturn(false).when(mServiceState).isUsingNonTerrestrialNetwork();
        sendServiceStateChangedEvent();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        processAllMessages();
        assertFalse(mSharedPreferences.getBoolean(SATELLITE_SYSTEM_NOTIFICATION_DONE_KEY, false));
        verify(mMockNotificationManager, never()).notifyAsUser(anyString(), anyInt(), any(), any());

        // Check sending a system notification when the satellite is connected
        NetworkRegistrationInfo nri = new NetworkRegistrationInfo.Builder()
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(nri));
        doReturn(true).when(mServiceState).isUsingNonTerrestrialNetwork();
        sendServiceStateChangedEvent();
        processAllMessages();
        verify(mMockNotificationManager, times(1)).notifyAsUser(anyString(), anyInt(), any(),
                any());
        // Just by showing notification we do not update the pref file , only once user interact
        // only we will update the pref value to true.
        assertFalse(mSharedPreferences.getBoolean(SATELLITE_SYSTEM_NOTIFICATION_DONE_KEY, false));

        // Check don't display again after displayed already a system notification.
        sendServiceStateChangedEvent();
        processAllMessages();
        verify(mMockNotificationManager, times(2)).notifyAsUser(anyString(), anyInt(), any(),
                any());
    }

    @Test
    public void testRequestSatelliteEnabled_timeout() {
        mIsSatelliteEnabledSemaphore.drainPermits();
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);

        // Successfully disable satellite
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);

        // Time out to enable satellite
        ArgumentCaptor<SatelliteModemEnableRequestAttributes> enableSatelliteRequest =
                ArgumentCaptor.forClass(SatelliteModemEnableRequestAttributes.class);
        ArgumentCaptor<Message> enableSatelliteResponse = ArgumentCaptor.forClass(Message.class);
        mIIntegerConsumerResults.clear();
        setUpNoResponseForRequestSatelliteEnabled(true, false, false);
        clearInvocations(mMockSatelliteModemInterface);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertFalse(waitForIIntegerConsumerResult(1));
        verify(mMockSatelliteModemInterface).requestSatelliteEnabled(
                enableSatelliteRequest.capture(),
                enableSatelliteResponse.capture());
        SatelliteModemEnableRequestAttributes request = enableSatelliteRequest.getValue();
        assertTrue(request.isEnabled());
        assertFalse(request.isForDemoMode());
        assertFalse(request.isForEmergencyMode());

        clearInvocations(mMockSatelliteModemInterface);
        moveTimeForward(TEST_WAIT_FOR_SATELLITE_ENABLING_RESPONSE_TIMEOUT_MILLIS);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_MODEM_TIMEOUT, (long) mIIntegerConsumerResults.get(0));
        verify(mMockSatelliteModemInterface).requestSatelliteEnabled(
                any(SatelliteModemEnableRequestAttributes.class), any(Message.class));
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);

        // Send the response for the above request to enable satellite. SatelliteController should
        // ignore the event
        Message response = enableSatelliteResponse.getValue();
        AsyncResult.forMessage(response, null, null);
        response.sendToTarget();
        processAllMessages();
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);

        // Successfully enable satellite
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);

        // Time out to disable satellite
        ArgumentCaptor<Message> disableSatelliteResponse = ArgumentCaptor.forClass(Message.class);
        mIIntegerConsumerResults.clear();
        clearInvocations(mMockSatelliteModemInterface);
        setUpNoResponseForRequestSatelliteEnabled(false, false, false);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        assertFalse(waitForIIntegerConsumerResult(1));
        verify(mMockSatelliteModemInterface).requestSatelliteEnabled(
                any(SatelliteModemEnableRequestAttributes.class),
                disableSatelliteResponse.capture());

        clearInvocations(mMockSatelliteModemInterface);
        moveTimeForward(TEST_WAIT_FOR_SATELLITE_ENABLING_RESPONSE_TIMEOUT_MILLIS);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_MODEM_TIMEOUT, (long) mIIntegerConsumerResults.get(0));
        verify(mMockSatelliteModemInterface, never()).requestSatelliteEnabled(
                any(SatelliteModemEnableRequestAttributes.class), any(Message.class));
        // Satellite should state at enabled state since satellite disable request failed
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);

        // Send the response for the above request to disable satellite. SatelliteController should
        // ignore the event
        response = disableSatelliteResponse.getValue();
        AsyncResult.forMessage(response, null, null);
        response.sendToTarget();
        processAllMessages();
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);
    }

    @Test
    public void testUpdateNtnSignalStrentghReportWithFeatureFlagEnabled() {
        mIsSatelliteEnabledSemaphore.drainPermits();
        mIIntegerConsumerResults.clear();
        resetSatelliteControllerUT();
        mSatelliteControllerUT.handleSatelliteAccessAllowedStateChanged(true);

        // Successfully provisioned
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(true);
        setUpResponseForRequestIsSatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);

        // startSendingNtnSignalStrength should be invoked when satellite is enabled
        mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled = false;
        mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled = false;
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);
        assertTrue(mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled);
        assertTrue(mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled);
        assertEquals(
                SATELLITE_MODE_ENABLED_TRUE, mSatelliteControllerUT.satelliteModeSettingValue);
        verify(mMockSatelliteModemInterface, times(1)).startSendingNtnSignalStrength(
                any(Message.class));

        // Ignore request ntn signal strength for redundant enable request
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);
        verify(mMockSatelliteModemInterface, never()).startSendingNtnSignalStrength(
                any(Message.class));

        // stopSendingNtnSignalStrength should be invoked when satellite is successfully off.
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
        verify(mMockSatelliteModemInterface, times(1)).stopSendingNtnSignalStrength(
                any(Message.class));

        // Ignore redundant request for stop reporting ntn signal strength.
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(false, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
        verify(mMockSatelliteModemInterface, never()).stopSendingNtnSignalStrength(
                any(Message.class));

        // startSendingNtnSignalStrength is invoked when satellite is enabled again.
        mIIntegerConsumerResults.clear();
        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled = false;
        mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled = false;
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);
        assertTrue(mSatelliteControllerUT.setSettingsKeyForSatelliteModeCalled);
        assertTrue(mSatelliteControllerUT.setSettingsKeyToAllowDeviceRotationCalled);
        assertEquals(
                SATELLITE_MODE_ENABLED_TRUE, mSatelliteControllerUT.satelliteModeSettingValue);
        verify(mMockSatelliteModemInterface, times(1)).startSendingNtnSignalStrength(
                any(Message.class));
    }

    @Test
    public void testRegisterForSatelliteSupportedStateChanged_WithFeatureFlagEnabled() {
        Semaphore semaphore = new Semaphore(0);
        final boolean[] isSupported  = new boolean[1];
        IBooleanConsumer callback =
                new IBooleanConsumer.Stub() {
                    @Override
                    public void accept(boolean supported) {
                        logd("onSatelliteSupportedStateChanged: supported=" + supported);
                        isSupported[0] = supported;
                        try {
                            semaphore.release();
                        } catch (Exception ex) {
                            loge("onSatelliteSupportedStateChanged: Got exception in releasing "
                                    + "semaphore, ex=" + ex);
                        }
                    }
                };

        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        int errorCode = mSatelliteControllerUT.registerForSatelliteSupportedStateChanged(callback);
        processAllMessages();
        assertEquals(SATELLITE_RESULT_SUCCESS, errorCode);
        assertTrue(waitForForEvents(semaphore, 1, "testRegisterForSatelliteSupportedStateChanged"));

        sendSatelliteSupportedStateChangedEvent(true, null);
        processAllMessages();
        // Verify redundant report is ignored
        assertFalse(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSupportedStateChanged"));
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);

        // Verify updated state is reported
        sendSatelliteSupportedStateChangedEvent(false, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSupportedStateChanged"));
        assertEquals(false, isSupported[0]);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);

        // Verify redundant report is ignored
        sendSatelliteSupportedStateChangedEvent(false, null);
        processAllMessages();
        assertFalse(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSupportedStateChanged"));
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);

        // Verify updated state is reported
        sendSatelliteSupportedStateChangedEvent(true, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSupportedStateChanged"));
        assertEquals(true, isSupported[0]);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);

        // Successfully enable satellite
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);

        // Send satellite is not supported state from modem to disable satellite
        setUpResponseForRequestSatelliteEnabled(false, false, false, SATELLITE_RESULT_SUCCESS);
        sendSatelliteSupportedStateChangedEvent(false, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSupportedStateChanged"));
        assertEquals(false, isSupported[0]);

        // It is needed to set satellite as support to check whether satellite is enabled or not
        sendSatelliteSupportedStateChangedEvent(true, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSupportedStateChanged"));
        assertEquals(true, isSupported[0]);
        // Verify satellite was disabled
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);

        mSatelliteControllerUT.unregisterForSatelliteSupportedStateChanged(callback);
        sendSatelliteSupportedStateChangedEvent(true, null);
        processAllMessages();
        assertFalse(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSupportedStateChanged"));
    }

    @Test
    public void testRequestIsSatelliteSupported() {
        Semaphore semaphore = new Semaphore(0);
        final boolean[] isSupported  = new boolean[1];
        IBooleanConsumer callback =
                new IBooleanConsumer.Stub() {
                    @Override
                    public void accept(boolean supported) {
                        logd("onSatelliteSupportedStateChanged: supported=" + supported);
                        isSupported[0] = supported;
                        try {
                            semaphore.release();
                        } catch (Exception ex) {
                            loge("onSatelliteSupportedStateChanged: Got exception in releasing "
                                    + "semaphore, ex=" + ex);
                        }
                    }
                };
        resetSatelliteControllerUT();
        int errorCode = mSatelliteControllerUT.registerForSatelliteSupportedStateChanged(callback);
        assertEquals(SATELLITE_RESULT_SUCCESS, errorCode);
        // No supported state changed event should be notified since supported state is not set yet
        assertFalse(waitForForEvents(semaphore, 1, "testRequestIsSatelliteSupported"));

        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        // Supported sate changed event should be notified
        assertTrue(waitForForEvents(semaphore, 1, "testRequestIsSatelliteSupported"));
        assertFalse(isSupported[0]);

        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        // Supported sate does not change and no event should be notified
        assertFalse(waitForForEvents(semaphore, 1, "testRequestIsSatelliteSupported"));

        sendSatelliteSupportedStateChangedEvent(true, null);
        processAllMessages();
        // Supported sate changed event should be notified
        assertTrue(waitForForEvents(semaphore, 1, "testRequestIsSatelliteSupported"));
        assertTrue(isSupported[0]);
    }

    @Test
    public void testRegisterForSelectedNbIotSatelliteSubscriptionChanged_WithFeatureFlagEnabled() {
        Semaphore semaphore = new Semaphore(0);
        final int[] selectedSubIds = new int[1];
        ISelectedNbIotSatelliteSubscriptionCallback callback =
                new ISelectedNbIotSatelliteSubscriptionCallback.Stub() {
                    @Override
                    public void onSelectedNbIotSatelliteSubscriptionChanged(int selectedSubId) {
                        logd("onSelectedNbIotSatelliteSubscriptionChanged: selectedSubId="
                                + selectedSubId);
                        try {
                            selectedSubIds[0] = selectedSubId;
                            semaphore.release();
                        } catch (Exception ex) {
                            loge("onSelectedNbIotSatelliteSubscriptionChanged: Got exception in "
                                    + "releasing semaphore, ex=" + ex);
                        }
                    }
                };

        int errorCode = mSatelliteControllerUT.registerForSelectedNbIotSatelliteSubscriptionChanged(
                callback);
        assertEquals(SATELLITE_RESULT_INVALID_TELEPHONY_STATE, errorCode);

        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(false, SATELLITE_RESULT_SUCCESS);
        errorCode = mSatelliteControllerUT.registerForSelectedNbIotSatelliteSubscriptionChanged(
                callback);
        assertEquals(SATELLITE_RESULT_NOT_SUPPORTED, errorCode);

        // Register the callback and verify that the event is reported.
        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteProvisioned(true,SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        errorCode = mSatelliteControllerUT.registerForSelectedNbIotSatelliteSubscriptionChanged(
                callback);
        assertEquals(SATELLITE_RESULT_SUCCESS, errorCode);
        int expectedSubId = 1;
        sendSelectedNbIotSatelliteSubscriptionChangedEvent(expectedSubId, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSelectedNbIotSatelliteSubscriptionChanged"));
        assertEquals(expectedSubId, selectedSubIds[0]);

        // Unregister the callback and verify that the event is not reported.
        mSatelliteControllerUT.unregisterForSelectedNbIotSatelliteSubscriptionChanged(callback);
        sendSelectedNbIotSatelliteSubscriptionChangedEvent(2, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 0, "testRegisterForSelectedNbIotSatelliteSubscriptionChanged"));
    }

    @Test
    public void testIsSatelliteEmergencyMessagingSupportedViaCarrier() {
        // Satellite attach is not supported
        assertFalse(mSatelliteControllerUT.isSatelliteEmergencyMessagingSupportedViaCarrier());

        // Trigger carrier config changed to enable satellite attach
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        assertFalse(mSatelliteControllerUT.isSatelliteEmergencyMessagingSupportedViaCarrier());

        // Trigger carrier config changed to enable satellite attach & emergency messaging
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_EMERGENCY_MESSAGING_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isSatelliteEmergencyMessagingSupportedViaCarrier());
    }

    @Test
    public void testGetCarrierEmergencyCallWaitForConnectionTimeoutMillis() {
        assertEquals(DEFAULT_CARRIER_EMERGENCY_CALL_WAIT_FOR_CONNECTION_TIMEOUT_MILLIS,
                mSatelliteControllerUT.getCarrierEmergencyCallWaitForConnectionTimeoutMillis());

        // Trigger carrier config changed to enable satellite attach
        int timeoutMillisForCarrier1 = 1000;
        PersistableBundle carrierConfigBundle1 = new PersistableBundle();
        carrierConfigBundle1.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        carrierConfigBundle1.putBoolean(
                CarrierConfigManager.KEY_EMERGENCY_MESSAGING_SUPPORTED_BOOL, true);
        carrierConfigBundle1.putInt(
                KEY_EMERGENCY_CALL_TO_SATELLITE_T911_HANDOVER_TIMEOUT_MILLIS_INT,
                timeoutMillisForCarrier1);
        doReturn(carrierConfigBundle1)
                .when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        int timeoutMillisForCarrier2 = 2000;
        PersistableBundle carrierConfigBundle2 = new PersistableBundle();
        carrierConfigBundle2.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        carrierConfigBundle2.putBoolean(
                CarrierConfigManager.KEY_EMERGENCY_MESSAGING_SUPPORTED_BOOL, true);
        carrierConfigBundle2.putInt(
                KEY_EMERGENCY_CALL_TO_SATELLITE_T911_HANDOVER_TIMEOUT_MILLIS_INT,
                timeoutMillisForCarrier2);
        doReturn(carrierConfigBundle2)
                .when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID1), any());

        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        // Both phones are not in satellite mode for carrier roaming, and thus the max timeout
        // duration - timeoutMillisForCarrier2 - is used
        assertEquals(timeoutMillisForCarrier2,
                mSatelliteControllerUT.getCarrierEmergencyCallWaitForConnectionTimeoutMillis());

        // Phone 1 is in satellite mode for carrier roaming
        NetworkRegistrationInfo nri = new NetworkRegistrationInfo.Builder()
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(nri));
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        assertEquals(timeoutMillisForCarrier1,
                mSatelliteControllerUT.getCarrierEmergencyCallWaitForConnectionTimeoutMillis());

        // Both phones are in satellite mode for carrier roaming. The timeout duration of the first
        // phone will be selected
        when(mServiceState2.getNetworkRegistrationInfoList()).thenReturn(List.of(nri));
        when(mServiceState2.isUsingNonTerrestrialNetwork()).thenReturn(true);
        assertEquals(timeoutMillisForCarrier1,
                mSatelliteControllerUT.getCarrierEmergencyCallWaitForConnectionTimeoutMillis());
    }

    @Test
    public void testIsCarrierRoamingNtnEligible() {
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT, 1);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        int[] supportedServices2 = {2};
        int[] supportedServices3 = {1, 3};
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00102", supportedServices2);
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00103", supportedServices3);
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        processAllMessages();

        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));

        when(mServiceState.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        processAllMessages();
        assertFalse(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));

        when(mServiceState.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        mSatelliteControllerUT.overrideCarrierRoamingNtnEligibilityChanged(true, false);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
    }

    @Test
    public void testIsCarrierRoamingNtnEligible_Hybrid() {
        when(mFeatureFlags.vzwAstSkyloFallback()).thenReturn(true);
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        // Use CARRIER_ROAMING_NTN_CONNECT_HYBRID
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT, 2 /* HYBRID */);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00102", new int[] {2});
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00103", new int[] {1, 3});
        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair :
                mCarrierConfigChangedListenerList) {
            pair.first.execute(
                    () ->
                            pair.second.onCarrierConfigChanged(
                                    /*slotIndex*/ 0, /*subId*/
                                    SUB_ID, /*carrierId*/
                                    0, /*specificCarrierId*/
                                    0));
        }
        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        processAllMessages();

        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
    }

    /**
     * Verifies that when the global NTN connect type is AUTOMATIC, the device is not
     * evaluated as carrier roaming NTN eligible.
     */
    @Test
    public void testIsCarrierRoamingNtnEligible_Automatic_NotEligible() {
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        // Use CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC (0).
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00102", new int[] {2});
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00103", new int[] {1, 3});
        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair :
                mCarrierConfigChangedListenerList) {
            pair.first.execute(
                    () ->
                            pair.second.onCarrierConfigChanged(
                                    /*slotIndex*/ 0, /*subId*/
                                    SUB_ID, /*carrierId*/
                                    0, /*specificCarrierId*/
                                    0));
        }
        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        processAllMessages();

        assertFalse(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
    }

    /**
     * Verifies that when the global NTN connect type is HYBRID, but the vzwAstSkyloFallback
     * flag is disabled, the device is not evaluated as carrier roaming NTN eligible.
     */
    @Test
    public void testIsCarrierRoamingNtnEligible_Hybrid_FlagDisabled_NotEligible() {
        when(mFeatureFlags.vzwAstSkyloFallback()).thenReturn(false);
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        // Use CARRIER_ROAMING_NTN_CONNECT_HYBRID (2).
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00102", new int[] {2});
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00103", new int[] {1, 3});
        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair :
                mCarrierConfigChangedListenerList) {
            pair.first.execute(
                    () ->
                            pair.second.onCarrierConfigChanged(
                                    /*slotIndex*/ 0, /*subId*/
                                    SUB_ID, /*carrierId*/
                                    0, /*specificCarrierId*/
                                    0));
        }
        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        processAllMessages();

        assertFalse(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
    }

    /**
     * Verifies that when the carrier roaming satellite connection hysteresis timer (Timer 1)
     * times out, the controller triggers eligibility re-evaluation which in turn schedules the
     * eligibility hysteresis timer (Timer 2) if the device is eligible.
     */
    @Test
    public void testConnectionHysteresisTimeoutTriggersEligibility() throws Exception {
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_should_notify_availability, true);
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mSatelliteControllerUT.setIsSatelliteSupported(true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        // Setup connection hysteresis (Timer 1) = 60s
        mCarrierConfigBundle.putInt(KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT, 60);
        // Setup eligibility hysteresis (Timer 2) = 120s
        mCarrierConfigBundle.putInt(
                KEY_CARRIER_SUPPORTED_SATELLITE_NOTIFICATION_HYSTERESIS_SEC_INT, 120);

        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00102", new int[]{2});
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00103", new int[]{1, 3});
        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);

        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }

        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        // Initially, the satellite modem is disabled.
        mSatelliteControllerUT.mIsSatelliteEnabledOverride = false;
        mSatelliteControllerUT.isSatelliteEnabledOrBeingEnabled = false;
        processAllMessages();
        clearInvocations(mPhone);
        mSatelliteControllerUT.elapsedRealtime = 0;

        // Verify initial state: not in satellite mode
        assertFalse(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);

        // 1. Simulate NTN connection
        // Enable the satellite modem.
        mSatelliteControllerUT.mIsSatelliteEnabledOverride = true;
        mSatelliteControllerUT.isSatelliteEnabledOrBeingEnabled = true;
        NetworkRegistrationInfo satelliteNri = new NetworkRegistrationInfo.Builder()
                .setIsNonTerrestrialNetwork(true)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(satelliteNri));
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        sendServiceStateChangedEvent();
        processAllMessages();

        // Verify eligibility is true when connected
        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));

        // Device is connected, so it should notify NTN Mode is true
        assertTrue(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        verify(mPhone, times(1)).notifyCarrierRoamingNtnModeChanged(eq(true));
        clearInvocations(mPhone);

        // 2. Simulate NTN disconnection
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(new ArrayList<>());
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(false);
        sendServiceStateChangedEvent();
        processAllMessages();

        // Verify eligibility is true when disconnected but within hysteresis
        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));

        // Within connection hysteresis (Timer 1 running), still considered connected
        assertTrue(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        verify(mPhone, times(0)).notifyCarrierRoamingNtnModeChanged(anyBoolean());
        clearInvocations(mPhone);

        // 3. Move time forward to trigger Timer 1 timeout (60s)
        // Disable the satellite modem, as it would be disabled after connection hysteresis timeout.
        mSatelliteControllerUT.mIsSatelliteEnabledOverride = false;
        mSatelliteControllerUT.isSatelliteEnabledOrBeingEnabled = false;
        mSatelliteControllerUT.elapsedRealtime = 60 * 1000;
        moveTimeForward(60 * 1000);
        processAllMessages();

        // Verify eligibility is still true after connection hysteresis times out
        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));

        // Timer 1 timed out, so NTN Mode changes to false, and eligibility re-evaluation is triggered.
        // Eligibility check returns true, which schedules Timer 2 (120s hysteresis).
        // Since Timer 2 hasn't timed out, mPhone should NOT be notified of eligibility change yet.
        assertFalse(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        verify(mPhone, times(1)).notifyCarrierRoamingNtnModeChanged(eq(false));
        verify(mPhone, times(0)).notifyCarrierRoamingNtnEligibleStateChanged(anyBoolean());
        clearInvocations(mPhone);

        // 4. Move time forward to trigger Timer 2 timeout (120s)
        mSatelliteControllerUT.elapsedRealtime = (60 + 120) * 1000;
        moveTimeForward(120 * 1000);
        processAllMessages();

        // Verify eligibility is still true before checking notification
        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));

        // Timer 2 timed out, eligibility is notified as true.
        verify(mPhone, times(1)).notifyCarrierRoamingNtnEligibleStateChanged(eq(true));
        verify(mMockNotificationManager, times(1))
                .notifyAsUser(anyString(), anyInt(), any(), any());

        // Clean up
        mSatelliteControllerUT.mIsSatelliteEnabledOverride = null;
    }

    @Test
    public void testOverrideCarrierRoamingNtNEligibilityChange() {
        mSatelliteControllerUT.overrideCarrierRoamingNtnEligibilityChanged(true, false);
        verify(mPhone, times(1)).notifyCarrierRoamingNtnEligibleStateChanged(eq(true));
        clearInvocations(mPhone);

        mSatelliteControllerUT.overrideCarrierRoamingNtnEligibilityChanged(false, false);
        verify(mPhone, times(1)).notifyCarrierRoamingNtnEligibleStateChanged(eq(false));
        clearInvocations(mPhone);

        mSatelliteControllerUT.overrideCarrierRoamingNtnEligibilityChanged(false, true);
        verify(mPhone, times(0)).notifyCarrierRoamingNtnEligibleStateChanged(eq(true));
        clearInvocations(mPhone);
    }

    @Test
    public void testNotifyNtnEligibilityHysteresisTimedOut_Manual_Connect() {
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_should_notify_availability, true);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mSatelliteControllerUT.setIsSatelliteSupported(true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        mCarrierConfigBundle.putInt(
                KEY_CARRIER_SUPPORTED_SATELLITE_NOTIFICATION_HYSTERESIS_SEC_INT, 1 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        int[] supportedServices2 = {2};
        int[] supportedServices3 = {1, 3};
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00102", supportedServices2);
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00103", supportedServices3);
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.isSatelliteAllowedCallback = null;
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        processAllMessages();
        mSatelliteControllerUT.elapsedRealtime = 0;
        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
        verify(mPhone, times(0)).notifyCarrierRoamingNtnEligibleStateChanged(eq(true));
        verify(mPhone2, times(0)).notifyCarrierRoamingNtnEligibleStateChanged(anyBoolean());
        clearInvocations(mPhone);

        // 2 minutes later and hysteresis timeout is 1 minute
        mSatelliteControllerUT.elapsedRealtime = 2 * 60 * 1000;
        moveTimeForward(2 * 60 * 1000);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID1);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
        verify(mPhone, times(1)).notifyCarrierRoamingNtnEligibleStateChanged(eq(true));
        verify(mPhone2, times(0)).notifyCarrierRoamingNtnEligibleStateChanged(anyBoolean());
        verify(mMockNotificationManager, times(1)).notifyAsUser(anyString(), anyInt(), any(),
                any());
        clearInvocations(mPhone);

        when(mServiceState.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        sendServiceStateChangedEvent();
        processAllMessages();
        assertFalse(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
        verify(mPhone, times(1)).notifyCarrierRoamingNtnEligibleStateChanged(eq(false));
        verify(mPhone2, times(0)).notifyCarrierRoamingNtnEligibleStateChanged(anyBoolean());
    }

    @Test
    public void testNotifyNtnEligibilityHysteresisTimedOut_Hybrid_Connect() {
        when(mFeatureFlags.vzwAstSkyloFallback()).thenReturn(true);
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_should_notify_availability, true);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mSatelliteControllerUT.setIsSatelliteSupported(true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        mCarrierConfigBundle.putInt(
                KEY_CARRIER_SUPPORTED_SATELLITE_NOTIFICATION_HYSTERESIS_SEC_INT, 1 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00102", new int[] {2});
        carrierSupportedSatelliteServicesPerProvider.putIntArray("00103", new int[] {1, 3});
        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair :
                mCarrierConfigChangedListenerList) {
            pair.first.execute(
                    () ->
                            pair.second.onCarrierConfigChanged(
                                    /*slotIndex*/ 0, /*subId*/
                                    SUB_ID, /*carrierId*/
                                    0, /*specificCarrierId*/
                                    0));
        }
        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.isSatelliteAllowedCallback = null;
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        processAllMessages();
        mSatelliteControllerUT.elapsedRealtime = 0;
        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
        verify(mPhone, times(0)).notifyCarrierRoamingNtnEligibleStateChanged(eq(true));
        verify(mPhone2, times(0)).notifyCarrierRoamingNtnEligibleStateChanged(anyBoolean());
        clearInvocations(mPhone);

        // 2 minutes later and hysteresis timeout is 1 minute
        mSatelliteControllerUT.elapsedRealtime = 2 * 60 * 1000;
        moveTimeForward(2 * 60 * 1000);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID1);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
        verify(mPhone, times(1)).notifyCarrierRoamingNtnEligibleStateChanged(eq(true));
        verify(mPhone2, times(0)).notifyCarrierRoamingNtnEligibleStateChanged(anyBoolean());
        verify(mMockNotificationManager, times(1))
                .notifyAsUser(anyString(), anyInt(), any(), any());
        clearInvocations(mPhone);
    }

    @Test
    public void testSatellitePerPlmnConfigurationUpdateViaConfigupdater() throws Exception {
        when(mFeatureFlags.vzwAstSkyloFallback()).thenReturn(true);
        mSatelliteControllerUT.setCallOnlySuperMethod();

        doReturn(mMockConfig).when(mMockConfigParser).getConfig();

        // Mock ConfigUpdater for PLMN "00101"
        SatelliteConfig.PlmnConfig mockPlmnConfig = mock(SatelliteConfig.PlmnConfig.class);
        when(mockPlmnConfig.getPlmn()).thenReturn("00101");
        when(mockPlmnConfig.getNtnConnectType()).thenReturn(
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        when(mockPlmnConfig.getNtnEmergencyCallToSatelliteHandover()).thenReturn(
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911);

        when(mMockConfig.getSatellitePlmnConfigBySubId(eq(SUB_ID), eq("00101")))
                .thenReturn(mockPlmnConfig);

        doReturn(mSignalStrength).when(mPhone).getSignalStrength();
        doReturn(mSignalStrength).when(mPhone2).getSignalStrength();
        List<CellSignalStrength> cellSignalStrengthList = new ArrayList<>();
        cellSignalStrengthList.add(mCellSignalStrength);
        doReturn(cellSignalStrengthList).when(mSignalStrength).getCellSignalStrengths();
        mSatelliteControllerUT.elapsedRealtime = 0;

        // Device connects to auto satellite PLMN "00101"
        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE,
                new PersistableBundle());
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        invokeCarrierConfigChanged();

        NetworkRegistrationInfo satelliteNri = new NetworkRegistrationInfo.Builder()
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(satelliteNri));
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        when(mServiceState.getOperatorNumeric()).thenReturn("00101");

        sendServiceStateChangedEvent();
        processAllMessages();

        SatellitePerPlmnConfiguration expectedConfig = new SatellitePerPlmnConfiguration();
        expectedConfig.plmn = "00101";
        expectedConfig.connectType = CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC;
        expectedConfig.handoverType = EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911;

        SatellitePerPlmnConfiguration actualConfig =
                mSatelliteControllerUT.getSatellitePerPlmnConfiguration(SUB_ID);
        assertNotNull(actualConfig);
        assertEquals(expectedConfig.plmn, actualConfig.plmn);
        assertEquals(expectedConfig.connectType, actualConfig.connectType);
        assertEquals(expectedConfig.handoverType, actualConfig.handoverType);

        assertEquals(
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911,
                mSatelliteControllerUT
                        .getCarrierRoamingNtnEmergencyCallToSatelliteHandoverType(SUB_ID));
    }

    @Test
    public void testSatellitePerPlmnConfigurationUpdateViaConfigupdaterOverridesCarrierConfig()
            throws Exception {
        when(mFeatureFlags.vzwAstSkyloFallback()).thenReturn(true);
        mSatelliteControllerUT.setCallOnlySuperMethod();

        doReturn(mMockConfig).when(mMockConfigParser).getConfig();

        // 1. Setup CarrierConfig for PLMN "00101"
        // ConnectType = MANUAL, HandoverType = SOS
        PersistableBundle satelliteConfigsPerPlmnBundle = new PersistableBundle();
        PersistableBundle plmnConfigBundle = new PersistableBundle();
        plmnConfigBundle.putInt(
                CarrierConfigManager
                        .KEY_CARRIER_ROAMING_NTN_EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_INT,
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_SOS);
        plmnConfigBundle.putInt(
                CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        satelliteConfigsPerPlmnBundle.putPersistableBundle("00101", plmnConfigBundle);

        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE,
                satelliteConfigsPerPlmnBundle);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        invokeCarrierConfigChanged();

        // 2. Setup ConfigUpdater for PLMN "00101"
        // ConnectType = AUTOMATIC, HandoverType = T911
        SatelliteConfig.PlmnConfig mockPlmnConfig = mock(SatelliteConfig.PlmnConfig.class);
        when(mockPlmnConfig.getPlmn()).thenReturn("00101");
        when(mockPlmnConfig.getNtnConnectType()).thenReturn(
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        when(mockPlmnConfig.getNtnEmergencyCallToSatelliteHandover()).thenReturn(
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911);

        when(mMockConfig.getSatellitePlmnConfigBySubId(eq(SUB_ID), eq("00101")))
                .thenReturn(mockPlmnConfig);

        doReturn(mSignalStrength).when(mPhone).getSignalStrength();
        doReturn(mSignalStrength).when(mPhone2).getSignalStrength();
        List<CellSignalStrength> cellSignalStrengthList = new ArrayList<>();
        cellSignalStrengthList.add(mCellSignalStrength);
        doReturn(cellSignalStrengthList).when(mSignalStrength).getCellSignalStrengths();
        mSatelliteControllerUT.elapsedRealtime = 0;

        // Device connects to satellite PLMN "00101"
        NetworkRegistrationInfo satelliteNri = new NetworkRegistrationInfo.Builder()
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(satelliteNri));
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        when(mServiceState.getOperatorNumeric()).thenReturn("00101");

        sendServiceStateChangedEvent();
        processAllMessages();

        // Verify that ConfigUpdater values (AUTOMATIC, T911) are used
        // instead of CarrierConfig (MANUAL, SOS)
        SatellitePerPlmnConfiguration expectedConfig = new SatellitePerPlmnConfiguration();
        expectedConfig.plmn = "00101";
        expectedConfig.connectType = CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC;
        expectedConfig.handoverType = EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911;

        SatellitePerPlmnConfiguration actualConfig =
                mSatelliteControllerUT.getSatellitePerPlmnConfiguration(SUB_ID);
        assertNotNull(actualConfig);
        assertEquals(expectedConfig.plmn, actualConfig.plmn);
        assertEquals(expectedConfig.connectType, actualConfig.connectType);
        assertEquals(expectedConfig.handoverType, actualConfig.handoverType);

        assertEquals(
                EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911,
                mSatelliteControllerUT
                        .getCarrierRoamingNtnEmergencyCallToSatelliteHandoverType(SUB_ID));
    }

    @Test
    public void testSatelliteConnectionHysteresisTimeViaConfigupdater() throws Exception {
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);

        doReturn(mMockConfig).when(mMockConfigParser).getConfig();

        // Set carrier config hysteresis to 1 minute
        mCarrierConfigBundle.putInt(KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT, 1 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }

        // Set ConfigUpdater hysteresis to 2 minutes (takes precedence)
        doReturn(2 * 60).when(mMockConfig).getConnectHysteresisSecBySubId(anyInt());

        doReturn(mSignalStrength).when(mPhone).getSignalStrength();
        doReturn(mSignalStrength).when(mPhone2).getSignalStrength();
        List<CellSignalStrength> cellSignalStrengthList = new ArrayList<>();
        cellSignalStrengthList.add(mCellSignalStrength);
        doReturn(cellSignalStrengthList).when(mSignalStrength).getCellSignalStrengths();
        processAllMessages();
        mSatelliteControllerUT.elapsedRealtime = 0;
        assertFalse(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone2));

        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(false);
        when(mServiceState2.isUsingNonTerrestrialNetwork()).thenReturn(false);
        sendServiceStateChangedEvent();
        processAllMessages();
        assertFalse(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone2));
        verify(mPhone, times(1)).notifyCarrierRoamingNtnModeChanged(eq(false));
        verify(mPhone2, times(1)).notifyCarrierRoamingNtnModeChanged(eq(false));
        clearInvocations(mPhone);
        clearInvocations(mPhone2);

        // Connect Phone2 to NTN
        NetworkRegistrationInfo satelliteNri = new NetworkRegistrationInfo.Builder()
                .setIsNonTerrestrialNetwork(true)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();
        when(mServiceState2.getNetworkRegistrationInfoList()).thenReturn(List.of(satelliteNri));
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(mServiceState2.isUsingNonTerrestrialNetwork()).thenReturn(true);
        sendServiceStateChangedEvent();
        processAllMessages();

        mSatelliteControllerUT.elapsedRealtime = 0;
        assertTrue(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone2));
        verify(mPhone, times(0)).notifyCarrierRoamingNtnModeChanged(eq(false));
        verify(mPhone2, times(1)).notifyCarrierRoamingNtnModeChanged(eq(true));
        clearInvocations(mPhone);
        clearInvocations(mPhone2);

        // Disconnect Phone2 from NTN
        when(mServiceState2.getNetworkRegistrationInfoList()).thenReturn(new ArrayList<>());
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.isUsingNonTerrestrialNetwork()).thenReturn(false);
        sendServiceStateChangedEvent();
        processAllMessages();

        // 1.5 minutes later: within ConfigUpdater hysteresis (2 mins)
        // but past carrier config hysteresis (1 min)
        mSatelliteControllerUT.elapsedRealtime = 90 * 1000;
        assertTrue(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertTrue(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone2));
        verify(mPhone, times(0)).notifyCarrierRoamingNtnModeChanged(eq(false));
        verify(mPhone2, times(0)).notifyCarrierRoamingNtnModeChanged(anyBoolean());
        clearInvocations(mPhone);
        clearInvocations(mPhone2);

        // 2.5 minutes later: past both hysteresis
        mSatelliteControllerUT.elapsedRealtime = 150 * 1000;
        moveTimeForward(150 * 1000);
        processAllMessages();
        assertFalse(mSatelliteControllerUT
                .isSatelliteConnectedViaCarrierWithinHysteresisTime().first);
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone));
        assertFalse(mSatelliteControllerUT.isInSatelliteModeForCarrierRoaming(mPhone2));
        verify(mPhone, times(0)).notifyCarrierRoamingNtnModeChanged(eq(false));
        verify(mPhone2, times(1)).notifyCarrierRoamingNtnModeChanged(eq(false));
    }

    @Test
    public void testNotifyCarrierRoamingNtnSignalStrengthChanged() {
        sendSignalStrengthChangedEvent(mPhone.getPhoneId());
        processAllMessages();
        ArgumentCaptor<NtnSignalStrength> captor = ArgumentCaptor.forClass(NtnSignalStrength.class);
        verify(mPhone, times(1)).notifyCarrierRoamingNtnSignalStrengthChanged(
                captor.capture());
        NtnSignalStrength actualSignalStrength = captor.getValue();
        assertEquals(NTN_SIGNAL_STRENGTH_NONE, actualSignalStrength.getLevel());
        clearInvocations(mPhone);

        when(mSignalStrength.getLevel()).thenReturn(SignalStrength.SIGNAL_STRENGTH_GOOD);
        when(mPhone.getSignalStrength()).thenReturn(mSignalStrength);
        mCarrierConfigBundle.putInt(KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT, 1 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        NetworkRegistrationInfo nri = new NetworkRegistrationInfo.Builder()
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(nri));
        when(mServiceState.isUsingNonTerrestrialNetwork()).thenReturn(true);
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        sendServiceStateChangedEvent();
        processAllMessages();
        captor = ArgumentCaptor.forClass(NtnSignalStrength.class);
        verify(mPhone, times(1)).notifyCarrierRoamingNtnSignalStrengthChanged(
                captor.capture());
        actualSignalStrength = captor.getValue();
        assertEquals(NTN_SIGNAL_STRENGTH_GOOD, actualSignalStrength.getLevel());
        clearInvocations(mPhone);
    }

    @Test
    public void testGetWwanIsInService() {
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(new ArrayList<>());
        assertFalse(mSatelliteControllerUT.getWwanIsInService(mServiceState));

        NetworkRegistrationInfo nri = new NetworkRegistrationInfo.Builder()
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        assertTrue(mSatelliteControllerUT.getWwanIsInService(mServiceState));

        nri = new NetworkRegistrationInfo.Builder()
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_ROAMING)
                .build();
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        assertTrue(mSatelliteControllerUT.getWwanIsInService(mServiceState));

        nri = new NetworkRegistrationInfo.Builder().setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_NOT_REGISTERED_OR_SEARCHING)
                .build();
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        assertFalse(mSatelliteControllerUT.getWwanIsInService(mServiceState));
    }

    @Test
    public void testRegistrationFailureCallback() {
        Semaphore semaphore = new Semaphore(0);
        final int[] resultErrorCode = new int[1];
        ISatelliteModemStateCallback callback = new ISatelliteModemStateCallback.Stub() {
            @Override
            public void onSatelliteModemStateChanged(int state) {
                logd("onSatelliteModemStateChanged: state=" + state);
            }

            @Override
            public void onEmergencyModeChanged(boolean isEmergency) {
                logd("onEmergencyModeChanged: emergency=" + isEmergency);
            }

            @Override
            public void onRegistrationFailure(int causeCode) {
                logd("onRegistrationFailure: causeCode=" + causeCode);
                resultErrorCode[0] = causeCode;
                semaphore.release();
            }

            @Override
            public void onTerrestrialNetworkAvailableChanged(boolean isAvailable) {
                logd("onTerrestrialNetworkAvailableChanged: isAvailable=" + isAvailable);
            }
        };
        resetSatelliteControllerUTToSupportedAndProvisionedState();
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);

        int RegisterErrorCode = mSatelliteControllerUT.registerForSatelliteModemStateChanged(
                callback);
        assertEquals(SATELLITE_RESULT_SUCCESS, RegisterErrorCode);
        processAllMessages();
        verify(mMockSatelliteSessionController).registerForSatelliteModemStateChanged(callback);

        int expectedErrorCode = 100;
        mIIntegerConsumerResults.clear();
        sendSatelliteRegistrationFailureEvent(100, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegistrationFailureCallback"));
        assertEquals(expectedErrorCode, resultErrorCode[0]);
    }

    @RequiresFlagsDisabled(FLAG_DEVICE_STATE_PROPERTY_MIGRATION)
    @Test
    public void testDetermineIsFoldable_overlayConfigurationValues() {
        // isFoldable should return false with the base configuration.
        assertFalse(mSatelliteControllerUT.isFoldable(mContext,
                mSatelliteControllerUT.getSupportedDeviceStates()));

        mContextFixture.putIntArrayResource(R.array.config_foldedDeviceStates, new int[2]);
        assertTrue(mSatelliteControllerUT.isFoldable(mContext,
                mSatelliteControllerUT.getSupportedDeviceStates()));
    }

    @RequiresFlagsEnabled(FLAG_DEVICE_STATE_PROPERTY_MIGRATION)
    @Test
    public void testDetermineIsFoldable_deviceStateManager() {
        // isFoldable should return false with the base configuration.
        assertFalse(mSatelliteControllerUT.isFoldable(mContext,
                mSatelliteControllerUT.getSupportedDeviceStates()));

        DeviceState foldedDeviceState = new DeviceState(new DeviceState.Configuration.Builder(
                0 /* identifier */, "FOLDED")
                .setSystemProperties(Set.of(PROPERTY_FOLDABLE_DISPLAY_CONFIGURATION_OUTER_PRIMARY))
                .setPhysicalProperties(
                        Set.of(PROPERTY_FOLDABLE_HARDWARE_CONFIGURATION_FOLD_IN_CLOSED))
                .build());
        DeviceState unfoldedDeviceState = new DeviceState(new DeviceState.Configuration.Builder(
                1 /* identifier */, "UNFOLDED")
                .setSystemProperties(Set.of(PROPERTY_FOLDABLE_DISPLAY_CONFIGURATION_INNER_PRIMARY))
                .setPhysicalProperties(
                        Set.of(PROPERTY_FOLDABLE_HARDWARE_CONFIGURATION_FOLD_IN_OPEN))
                .build());
        List<DeviceState> foldableDeviceStateList = List.of(foldedDeviceState, unfoldedDeviceState);
        assertTrue(mSatelliteControllerUT.isFoldable(mContext, foldableDeviceStateList));
    }

    @Test
    public void testGetMaxAllowedDataMode() {
        logd("testGetMaxAllowedDataMode");
        doReturn(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED)
                .when(mResources)
                .getInteger(eq(R.integer.max_allowed_data_mode));

        // case mMockConfigParser is null
        doReturn(null).when(mMockConfigParser).getConfig();
        assertEquals(
                "Check satelliteConfig is null case",
                SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED,
                mSatelliteControllerUT.getMaxAllowedDataMode());

        // case mMockConfig.getSatelliteMaxAllowedDataMode is null
        doReturn(mMockConfig).when(mMockConfigParser).getConfig();
        doReturn(null).when(mMockConfig).getSatelliteMaxAllowedDataMode();
        assertEquals(
                "Check getSatelliteMaxAllowedDataMode() is null case",
                SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED,
                mSatelliteControllerUT.getMaxAllowedDataMode());

        // case mMockConfig.getSatelliteMaxAllowedDataMode is bigger than device config
        doReturn(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED)
                .when(mMockConfig)
                .getSatelliteMaxAllowedDataMode();
        assertEquals(
                "Check satelliteConfig value is 'bandwidth constrained' case",
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED,
                mSatelliteControllerUT.getMaxAllowedDataMode());

        // case mMockConfig.getSatelliteMaxAllowedDataMode is smaller than device config
        doReturn(SATELLITE_DATA_SUPPORT_ALL)
                .when(mResources)
                .getInteger(eq(R.integer.max_allowed_data_mode));
        doReturn(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED)
                .when(mMockConfig)
                .getSatelliteMaxAllowedDataMode();
        assertEquals(
                "Check satelliteConfig value should override device config",
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED,
                mSatelliteControllerUT.getMaxAllowedDataMode());
    }

    @Test
    public void testTerrestrialNetworkAvailableChangedCallback() {
        Semaphore semaphore = new Semaphore(0);
        final int[] receivedScanResult = new int[1];
        ISatelliteModemStateCallback callback = new ISatelliteModemStateCallback.Stub() {
            @Override
            public void onSatelliteModemStateChanged(int state) {
                logd("onSatelliteModemStateChanged: state=" + state);
            }

            @Override
            public void onEmergencyModeChanged(boolean isEmergency) {
                logd("onEmergencyModeChanged: emergency=" + isEmergency);
            }

            @Override
            public void onRegistrationFailure(int causeCode) {
                logd("onRegistrationFailure: causeCode=" + causeCode);
            }

            @Override
            public void onTerrestrialNetworkAvailableChanged(boolean isAvailable) {
                logd("onTerrestrialNetworkAvailableChanged: isAvailable=" + isAvailable);
                receivedScanResult[0] = isAvailable ? 1 : 0;
                semaphore.release();
            }
        };
        resetSatelliteControllerUTToSupportedAndProvisionedState();
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);

        int RegisterErrorCode = mSatelliteControllerUT.registerForSatelliteModemStateChanged(
                callback);
        assertEquals(SATELLITE_RESULT_SUCCESS, RegisterErrorCode);
        processAllMessages();
        verify(mMockSatelliteSessionController).registerForSatelliteModemStateChanged(callback);

        int expectedErrorCode = 1;
        mIIntegerConsumerResults.clear();
        sendTerrestrialNetworkAvailableChangedEvent(true, null);
        processAllMessages();
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegistrationFailureCallback"));
        assertEquals(expectedErrorCode, receivedScanResult[0]);
    }

    private boolean mProvisionState = false;
    private int mProvisionSateResultCode = -1;
    private Semaphore mProvisionSateSemaphore = new Semaphore(0);
    private ResultReceiver mProvisionSatelliteReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mProvisionSateResultCode = resultCode;
            logd("mProvisionSatelliteReceiver: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_PROVISION_SATELLITE_TOKENS)) {
                    mProvisionState = resultData.getBoolean(KEY_PROVISION_SATELLITE_TOKENS);
                    logd("mProvisionSatelliteReceiver: mProvisionState=" + mProvisionState);
                } else {
                    loge("KEY_PROVISION_SATELLITE_TOKENS does not exist.");
                    mProvisionState = false;
                }
            } else {
                mProvisionState = false;
            }
            try {
                mProvisionSateSemaphore.release();
            } catch (Exception ex) {
                loge("mProvisionSatelliteReceiver: Got exception in releasing semaphore, ex=" + ex);
            }
        }
    };

    private List<SatelliteSubscriberProvisionStatus>
            mRequestSatelliteSubscriberProvisionStatusResultList = new ArrayList<>();
    private int mRequestSatelliteSubscriberProvisionStatusResultCode = SATELLITE_RESULT_SUCCESS;
    private Semaphore mRequestSatelliteSubscriberProvisionStatusSemaphore = new Semaphore(0);
    private ResultReceiver mRequestSatelliteSubscriberProvisionStatusReceiver = new ResultReceiver(
            null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mRequestSatelliteSubscriberProvisionStatusResultCode = resultCode;
            logd("mRequestSatelliteSubscriberProvisionStatusReceiver: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_REQUEST_PROVISION_SUBSCRIBER_ID_TOKEN)) {
                    mRequestSatelliteSubscriberProvisionStatusResultList =
                            resultData.getParcelableArrayList(
                                    KEY_REQUEST_PROVISION_SUBSCRIBER_ID_TOKEN,
                                    SatelliteSubscriberProvisionStatus.class);
                } else {
                    loge("KEY_REQUEST_PROVISION_SUBSCRIBER_ID_TOKEN does not exist.");
                    mRequestSatelliteSubscriberProvisionStatusResultList = new ArrayList<>();
                }
            } else {
                mRequestSatelliteSubscriberProvisionStatusResultList = new ArrayList<>();
            }
            try {
                mRequestSatelliteSubscriberProvisionStatusSemaphore.release();
            } catch (Exception ex) {
                loge("mRequestSatelliteSubscriberProvisionStatusReceiver: Got exception in "
                        + "releasing "
                        + "semaphore, ex=" + ex);
            }
        }
    };

    @Test
    public void testRequestSatelliteSubscriberProvisionStatus() throws Exception {
        verifyRequestSatelliteSubscriberProvisionStatus();
    }

    private void verifyRequestSatelliteSubscriberProvisionStatus() throws Exception {
        setSatelliteSubscriberTesting(true);
        List<SatelliteSubscriberInfo> list = getExpectedSatelliteSubscriberInfoList();
        mCarrierConfigBundle.putBoolean(KEY_CARRIER_CONFIG_APPLIED_BOOL, true);
        mCarrierConfigBundle.putString(KEY_SATELLITE_NIDD_APN_NAME_STRING, mNiddApn);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ESOS_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        moveTimeForward(TimeUnit.MINUTES.toMillis(1));
        processAllMessages();

        // Verify that calling requestSatelliteSubscriberProvisionStatus returns the expected
        // list of SatelliteSubscriberProvisionStatus.
        mSatelliteControllerUT.requestSatelliteSubscriberProvisionStatus(
                mRequestSatelliteSubscriberProvisionStatusReceiver);
        moveTimeForward(TimeUnit.MINUTES.toMillis(1));
        processAllMessages();
        assertEquals(SATELLITE_RESULT_SUCCESS,
                mRequestSatelliteSubscriberProvisionStatusResultCode);
        assertEquals(list.get(0), mRequestSatelliteSubscriberProvisionStatusResultList.get(
                0).getSatelliteSubscriberInfo());
    }

    @Test
    public void testProvisionSatellite() throws Exception {
        verifyRequestSatelliteSubscriberProvisionStatus();
        List<SatelliteSubscriberInfo> inputList = getExpectedSatelliteSubscriberInfoList();

        try {
            replaceInstance(SatelliteController.class, "sInstance", null, mSatelliteControllerUT);
        } catch (Exception ex) {
            loge(ex.toString());
        }
        reset(mMockControllerMetricsStats);
        reset(mMockAlarmManager);
        doNothing().when(mMockAlarmManager).setExact(anyInt(), anyLong(), anyString(),
                any(Executor.class), any(WorkSource.class), mAlarmListenerCaptor.capture());
        verifyProvisionSatellite(inputList);

        int numberOfCarriers = (int) inputList.stream()
                .map(SatelliteSubscriberInfo::getCarrierId)
                .distinct()
                .count();
        int expectedMetricReportCallCount = numberOfCarriers;
        verify(mMockControllerMetricsStats, times(expectedMetricReportCallCount)).setIsProvisioned(
                anyInt(), eq(true), anyBoolean(),
                intThat(lastArg -> VALID_GLOBAL_CONNECT_TYPES.contains(lastArg)));
        verify(mMockAlarmManager, atLeastOnce()).cancel(any(AlarmManager.OnAlarmListener.class));
        verify(mMockAlarmManager, atLeastOnce()).setExact(eq(AlarmManager.ELAPSED_REALTIME_WAKEUP),
                anyLong(), anyString(), any(Executor.class),
                any(WorkSource.class), any(AlarmManager.OnAlarmListener.class));
        AlarmManager.OnAlarmListener capturedListener = mAlarmListenerCaptor.getValue();
        if (capturedListener == null) {
            fail("AlarmListener was not captured by AlarmManager.setExact()");
        }

        final CountDownLatch countDownLatch = new CountDownLatch(numberOfCarriers);
        doAnswer(invocation -> {
            countDownLatch.countDown();
            return null;
        }).when(mMockControllerMetricsStats).setIsProvisioned(anyInt(), anyBoolean(), anyBoolean(),
                intThat(lastArg -> VALID_GLOBAL_CONNECT_TYPES.contains(lastArg)));
        capturedListener.onAlarm();
        processAllMessages();
        try {
            if (!countDownLatch.await(2, TimeUnit.SECONDS)) {
                fail("Handler did not process the expected message (latch timed out)");
            }
        } catch (InterruptedException ex) {
            loge(ex.toString());
        }
        expectedMetricReportCallCount +=  numberOfCarriers;
        verify(mMockControllerMetricsStats, times(expectedMetricReportCallCount)).setIsProvisioned(
                anyInt(), eq(true), anyBoolean(),
                intThat(lastArg -> VALID_GLOBAL_CONNECT_TYPES.contains(lastArg)));
        verify(mMockAlarmManager, atLeast(2)).cancel(any(AlarmManager.OnAlarmListener.class));
        verify(mMockAlarmManager, atLeast(2)).setExact(eq(AlarmManager.ELAPSED_REALTIME_WAKEUP),
                anyLong(), anyString(), any(Executor.class),
                any(WorkSource.class), any(AlarmManager.OnAlarmListener.class));
    }

    private void verifyProvisionSatellite(List<SatelliteSubscriberInfo> inputList) {
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[1];
            AsyncResult.forMessage(message, null, new SatelliteException(SATELLITE_RESULT_SUCCESS));
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface).updateSatelliteSubscription(anyString(), any());

        mSatelliteControllerUT.provisionSatellite(inputList, mProvisionSatelliteReceiver);
        processAllMessages();
        assertEquals(SATELLITE_RESULT_SUCCESS, mProvisionSateResultCode);
        assertTrue(mProvisionState);
    }

    @Test
    public void testRegisterForSatelliteSubscriptionProvisionStateChanged() throws Exception {
        Semaphore semaphore = new Semaphore(0);
        SatelliteSubscriberProvisionStatus[] resultArray =
                new SatelliteSubscriberProvisionStatus[2];
        ISatelliteProvisionStateCallback callback = new ISatelliteProvisionStateCallback.Stub() {
            @Override
            public void onSatelliteProvisionStateChanged(boolean provisioned) {
                logd("onSatelliteProvisionStateChanged: provisioned=" + provisioned);
            }

            @Override
            public void onSatelliteSubscriptionProvisionStateChanged(
                    List<SatelliteSubscriberProvisionStatus> satelliteSubscriberProvisionStatus) {
                logd("onSatelliteSubscriptionProvisionStateChanged: "
                        + satelliteSubscriberProvisionStatus);
                for (int i = 0; i < satelliteSubscriberProvisionStatus.size(); i++) {
                    resultArray[i] = satelliteSubscriberProvisionStatus.get(i);
                }
                try {
                    semaphore.release();
                } catch (Exception ex) {
                    loge("onSatelliteSubscriptionProvisionStateChanged: Got exception in releasing "
                            + "semaphore, ex=" + ex);
                }
            }
        };

        mTestSubscriptionManager.resetProvisionMapForNonIpDatagram();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        int errorCode = mSatelliteControllerUT.registerForSatelliteProvisionStateChanged(callback);
        processAllMessages();
        assertEquals(SATELLITE_RESULT_SUCCESS, errorCode);

        verifyRequestSatelliteSubscriberProvisionStatus();

        // Verify that onSatelliteSubscriptionProvisionStateChanged is called when requesting
        // provisioning for the first time.
        List<SatelliteSubscriberInfo> list = getExpectedSatelliteSubscriberInfoList();
        List<SatelliteSubscriberInfo> inputList = new ArrayList<>();
        inputList.add(list.get(0));
        verifyProvisionSatellite(inputList);

        verify(mMockSatelliteModemInterface, times(1)).updateSatelliteSubscription(anyString(),
                any());
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSubscriptionProvisionStateChanged"));
        assertTrue(resultArray[0].isProvisioned());
        assertEquals(mSubscriberId, resultArray[0].getSatelliteSubscriberInfo().getSubscriberId());

        // Request provisioning with SatelliteSubscriberInfo that has not been provisioned
        // before, and verify that onSatelliteSubscriptionProvisionStateChanged is called.
        inputList = new ArrayList<>();
        inputList.add(list.get(1));
        verifyProvisionSatellite(inputList);

        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSubscriptionProvisionStateChanged"));
        assertTrue(resultArray[1].isProvisioned());
        assertEquals(mSubscriberId2, resultArray[1].getSatelliteSubscriberInfo().getSubscriberId());

        // Request provisioning with the same SatelliteSubscriberInfo that was previously
        // requested, and verify that onSatelliteSubscriptionProvisionStateChanged is not called.
        verifyProvisionSatellite(inputList);

        assertFalse(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSubscriptionProvisionStateChanged"));

        // Request deprovision for subscriberID 2, verify that subscriberID 2 is set to
        // deprovision and that subscriberID 1 is set to provision.
        verifyDeprovisionSatellite(inputList);
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSubscriptionProvisionStateChanged"));
        assertFalse(resultArray[1].isProvisioned());
        assertEquals(mSubscriberId2, resultArray[1].getSatelliteSubscriberInfo().getSubscriberId());
        assertTrue(resultArray[0].isProvisioned());
        assertEquals(mSubscriberId, resultArray[0].getSatelliteSubscriberInfo().getSubscriberId());

        // Request deprovision for subscriberID 1, verify that subscriberID 1 is set to deprovision.
        inputList = new ArrayList<>();
        inputList.add(list.get(0));
        verifyDeprovisionSatellite(inputList);
        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSubscriptionProvisionStateChanged"));
        assertFalse(resultArray[1].isProvisioned());
        assertEquals(mSubscriberId2, resultArray[1].getSatelliteSubscriberInfo().getSubscriberId());
        assertFalse(resultArray[0].isProvisioned());
        assertEquals(mSubscriberId, resultArray[0].getSatelliteSubscriberInfo().getSubscriberId());

        // Request provision for subscriberID 2, verify that subscriberID 2 is set to provision.
        inputList = new ArrayList<>();
        inputList.add(list.get(1));
        verifyProvisionSatellite(inputList);

        assertTrue(waitForForEvents(
                semaphore, 1, "testRegisterForSatelliteSubscriptionProvisionStateChanged"));
        assertTrue(resultArray[1].isProvisioned());
        assertEquals(mSubscriberId2, resultArray[1].getSatelliteSubscriberInfo().getSubscriberId());
        assertFalse(resultArray[0].isProvisioned());
        assertEquals(mSubscriberId, resultArray[0].getSatelliteSubscriberInfo().getSubscriberId());
    }

    private boolean mDeprovisionDone = false;
    private int mDeprovisionSateResultCode = -1;
    private Semaphore mDeprovisionSateSemaphore = new Semaphore(0);
    private ResultReceiver mDeprovisionSatelliteReceiver = new ResultReceiver(null) {
        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            mDeprovisionSateResultCode = resultCode;
            logd("DeprovisionSatelliteReceiver: resultCode=" + resultCode);
            if (resultCode == SATELLITE_RESULT_SUCCESS) {
                if (resultData.containsKey(KEY_DEPROVISION_SATELLITE_TOKENS)) {
                    mDeprovisionDone = resultData.getBoolean(KEY_DEPROVISION_SATELLITE_TOKENS);
                    logd("DeprovisionSatelliteReceiver: deprovision=" + mDeprovisionDone);
                } else {
                    loge("KEY_DEPROVISION_SATELLITE_TOKENS does not exist.");
                    mDeprovisionDone = false;
                }
            } else {
                mDeprovisionDone = false;
            }
            try {
                mDeprovisionSateSemaphore.release();
            } catch (Exception ex) {
                loge("DeprovisionSatelliteReceiver: Got exception in releasing semaphore " + ex);
            }
        }
    };

    @Test
    public void testDeprovisionSatellite() throws Exception {
        verifyRequestSatelliteSubscriberProvisionStatus();
        List<SatelliteSubscriberInfo> inputList = getExpectedSatelliteSubscriberInfoList();
        verifyProvisionSatellite(inputList);
        verifyDeprovisionSatellite(inputList);
    }

    private void verifyDeprovisionSatellite(List<SatelliteSubscriberInfo> inputList) {
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[1];
            AsyncResult.forMessage(message, null, new SatelliteException(SATELLITE_RESULT_SUCCESS));
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface).updateSatelliteSubscription(anyString(), any());

        mSatelliteControllerUT.deprovisionSatellite(inputList, mDeprovisionSatelliteReceiver);
        processAllMessages();
        assertEquals(SATELLITE_RESULT_SUCCESS, mDeprovisionSateResultCode);
        assertTrue(mDeprovisionDone);
    }

    private void setSatelliteSubscriberTesting(boolean sameCarrier) throws Exception {
        doReturn("123").when(mContext).getAttributionTag();
        final int carrierId_subID = 0;
        final int carrierId_subID1 = sameCarrier ? 0 : 1;
        SubscriptionInfo subscriptionInfo = new SubscriptionInfo.Builder()
                .setId(SUB_ID).setIccId(mIccId).setSimSlotIndex(0).setOnlyNonTerrestrialNetwork(
                        false).setSatelliteESOSSupported(true).setCarrierId(
                        carrierId_subID).build();
        SubscriptionInfo subscriptionInfo2 = new SubscriptionInfo.Builder()
                .setId(SUB_ID1).setIccId(mIccId2).setSimSlotIndex(1).setOnlyNonTerrestrialNetwork(
                        true).setSatelliteESOSSupported(false).setCarrierId(
                        carrierId_subID1).build();
        List<SubscriptionInfo> allSubInfos = new ArrayList<>();
        allSubInfos.add(subscriptionInfo);
        allSubInfos.add(subscriptionInfo2);
        testSubscriptionInfo = subscriptionInfo;
        testSubscriptionInfo2 = subscriptionInfo2;
        doReturn(allSubInfos).when(mMockSubscriptionManagerService).getAllSubInfoList(
                anyString(), anyString());
        SubscriptionInfoInternal subInfoInternal =
                new SubscriptionInfoInternal.Builder().setCarrierId(
                        carrierId_subID).setImsi(mImsi).setIccId(mIccId).build();
        SubscriptionInfoInternal subInfoInternal2 =
                new SubscriptionInfoInternal.Builder().setCarrierId(
                        carrierId_subID1).setImsi(mImsi2).setIccId(mIccId2).build();
        doReturn(subscriptionInfo).when(mMockSubscriptionManagerService).getSubscriptionInfo(
                eq(SUB_ID));
        doReturn(subscriptionInfo2).when(mMockSubscriptionManagerService).getSubscriptionInfo(
                eq(SUB_ID1));
        Field field = SatelliteController.class.getDeclaredField("mInjectSubscriptionManager");
        field.setAccessible(true);
        field.set(mSatelliteControllerUT, mSubscriptionManager);
        doReturn(mMsisdn).when(mSubscriptionManager).getLastKnownPhoneNumber(eq(SUB_ID));
        doReturn(mMsisdn2).when(mSubscriptionManager).getLastKnownPhoneNumber(eq(SUB_ID1));
        Field provisionedSubscriberIdField = SatelliteController.class.getDeclaredField(
                "mProvisionedSubscriberId");
        provisionedSubscriberIdField.setAccessible(true);
        provisionedSubscriberIdField.set(mSatelliteControllerUT, new ConcurrentHashMap<>());
        Field subscriberIdPerSubField = SatelliteController.class.getDeclaredField(
                "mSubscriberIdPerSub");
        subscriberIdPerSubField.setAccessible(true);
        subscriberIdPerSubField.set(mSatelliteControllerUT, new ConcurrentHashMap<>());
        Field lastConfiguredIccIdField = SatelliteController.class.getDeclaredField(
                "mLastConfiguredIccId");
        lastConfiguredIccIdField.setAccessible(true);
        lastConfiguredIccIdField.set(mSatelliteControllerUT, null);
        doReturn(subInfoInternal).when(mMockSubscriptionManagerService).getSubscriptionInfoInternal(
                eq(SUB_ID));
        doReturn(subInfoInternal2).when(
                mMockSubscriptionManagerService).getSubscriptionInfoInternal(eq(SUB_ID1));
        doReturn(mResources).when(mContext).getResources();
        doReturn("package").when(mResources).getString(
                eq(R.string.config_satellite_gateway_service_package));
        doReturn("className").when(mResources).getString(
                eq(R.string.config_satellite_carrier_roaming_esos_provisioned_class));
        doReturn(true).when(mResources).getBoolean(
                eq(R.bool.config_support_disable_satellite_while_enable_in_progress));
    }

    private List<SatelliteSubscriberInfo> getExpectedSatelliteSubscriberInfoList() {
        List<SatelliteSubscriberInfo> list = new ArrayList<>();
        list.add(new SatelliteSubscriberInfo.Builder().setSubscriberId(mSubscriberId).setCarrierId(
                mCarrierId).setNiddApn(mNiddApn).setSubscriptionId(SUB_ID).setSubscriberIdType(
                SatelliteSubscriberInfo.SUBSCRIBER_ID_TYPE_IMSI_MSISDN).build());
        list.add(new SatelliteSubscriberInfo.Builder().setSubscriberId(mSubscriberId2).setCarrierId(
                mCarrierId).setNiddApn(mNiddApn).setSubscriptionId(SUB_ID1).setSubscriberIdType(
                SatelliteSubscriberInfo.SUBSCRIBER_ID_TYPE_ICCID).build());
        return list;
    }

    @Test
    public void testCheckForSubscriberIdChange_noChanged() {
        String imsi = "012345";
        String oldMsisdn = "1234567890";
        String newMsisdn = "1234567890";
        List<SubscriptionInfo> allSubInfos = new ArrayList<>();
        Optional<String> getSubscriberId;
        SubscriptionInfoInternal subInfoInternal =
                new SubscriptionInfoInternal.Builder().setCarrierId(0)
                        .setImsi(imsi).build();

        when(mSubscriptionInfo.getSubscriptionId()).thenReturn(SUB_ID);
        allSubInfos.add(mSubscriptionInfo);
        doReturn(" ").when(mContext).getOpPackageName();
        doReturn(" ").when(mContext).getAttributionTag();
        when(mMockSubscriptionManagerService.getAllSubInfoList(anyString(), anyString()))
                .thenReturn(allSubInfos);
        when(mSubscriptionInfo.isSatelliteESOSSupported()).thenReturn(true);
        when(mMockSubscriptionManagerService.getSubscriptionInfoInternal(SUB_ID))
                .thenReturn(subInfoInternal);

        try {
            Field field = SatelliteController.class.getDeclaredField("mInjectSubscriptionManager");
            field.setAccessible(true);
            field.set(mSatelliteControllerUT, mSubscriptionManager);
        } catch (Exception e) {
            loge("Exception InjectSubscriptionManager e: " + e);
        }
        when(mSubscriptionManager.getLastKnownPhoneNumber(SUB_ID)).thenReturn(newMsisdn);
        when(mSubscriptionInfo.isOnlyNonTerrestrialNetwork()).thenReturn(false);
        mSatelliteControllerUT.subscriberIdPerSub().put(imsi + oldMsisdn, SUB_ID);

        getSubscriberId = mSatelliteControllerUT.subscriberIdPerSub().entrySet().stream()
                .filter(entry -> entry.getValue().equals(SUB_ID))
                .map(Map.Entry::getKey).findFirst();
        assertEquals(imsi + newMsisdn, getSubscriberId.get());

        setComponentName();
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(mSubscriptionInfo), k -> new ArrayList<>())
                .add(mSubscriptionInfo);
        mSatelliteControllerUT.evaluateESOSProfilesPrioritizationTest();
        // Verify that broadcast has not been sent.
        verify(mContext, times(0)).sendBroadcast(any(Intent.class));
    }

    @Test
    public void testCheckForSubscriberIdChange_changed() {
        mCarrierConfigBundle.putBoolean(KEY_CARRIER_CONFIG_APPLIED_BOOL, true);
        List<SubscriptionInfo> allSubInfos = new ArrayList<>();

        String imsi = "012345";
        String oldMsisdn = "1234567890";
        String newMsisdn = "4567891234";

        Optional<String> getSubscriberId;
        SubscriptionInfoInternal subInfoInternal =
                new SubscriptionInfoInternal.Builder().setCarrierId(0).setImsi(imsi).build();

        when(mSubscriptionInfo.getSubscriptionId()).thenReturn(SUB_ID);
        allSubInfos.add(mSubscriptionInfo);
        doReturn(" ").when(mContext).getOpPackageName();
        doReturn(" ").when(mContext).getAttributionTag();
        when(mMockSubscriptionManagerService.getAllSubInfoList(anyString(), anyString()))
                .thenReturn(allSubInfos);

        when(mSubscriptionInfo.isSatelliteESOSSupported()).thenReturn(true);
        when(mSubscriptionInfo.isActive()).thenReturn(true);
        when(mMockSubscriptionManagerService.getSubscriptionInfoInternal(SUB_ID))
                .thenReturn(subInfoInternal);

        try {
            Field field = SatelliteController.class.getDeclaredField("mInjectSubscriptionManager");
            field.setAccessible(true);
            field.set(mSatelliteControllerUT, mSubscriptionManager);
        } catch (Exception e) {
            loge("Exception InjectSubscriptionManager e: " + e);
        }
        when(mSubscriptionManager.getLastKnownPhoneNumber(SUB_ID)).thenReturn(newMsisdn);
        when(mSubscriptionInfo.isOnlyNonTerrestrialNetwork()).thenReturn(false);
        mSatelliteControllerUT.subscriberIdPerSub().put(imsi + oldMsisdn, SUB_ID);

        getSubscriberId = mSatelliteControllerUT.subscriberIdPerSub().entrySet().stream()
                .filter(entry -> entry.getValue().equals(SUB_ID))
                .map(Map.Entry::getKey).findFirst();
        assertNotEquals(imsi + newMsisdn, getSubscriberId.get());

        setComponentName();
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(mSubscriptionInfo), k -> new ArrayList<>())
                .add(mSubscriptionInfo);
        mSatelliteControllerUT.evaluateESOSProfilesPrioritizationTest();
        verify(mMockSubscriptionManagerService, times(1)).setIsSatelliteProvisionedForNonIpDatagram(
                eq(SUB_ID), eq(false));
        // Verify that broadcast has been sent.
        verify(mContext, times(1)).sendBroadcast(any(Intent.class));
    }

    @Test
    public void testRegisterForSatelliteCommunicationAccessStateChanged() throws Exception {
        mContextFixture.putIntArrayResource(
                R.array.config_verizon_satellite_enabled_tagids,
                new int[]{1001});
        when(mContext.getResources()).thenReturn(mResources);
        when(mResources.getIntArray(
                R.array.config_verizon_satellite_enabled_tagids)).thenReturn(new int[]{1001});
        // carrierID is same as SUBID for this test
        final int carrierSubId = SUB_ID;
        final int oemSubId = SUB_ID1;
        final String carrierSubscriberId = mSubscriberId;
        final String oemSubscriberId = mSubscriberId2;
        mCarrierConfigBundle.putBoolean(KEY_CARRIER_CONFIG_APPLIED_BOOL, true);
        setSatelliteSubscriberTesting(false);
        invokeCarrierConfigChanged();

        Field provisionedSubscriberIdField = SatelliteController.class.getDeclaredField(
                "mProvisionedSubscriberId");
        provisionedSubscriberIdField.setAccessible(true);
        ConcurrentHashMap<String, Boolean> testProvisionedSubscriberId = new ConcurrentHashMap<>();
        testProvisionedSubscriberId.put(carrierSubscriberId, true);
        testProvisionedSubscriberId.put(oemSubscriberId, true);
        provisionedSubscriberIdField.set(mSatelliteControllerUT, testProvisionedSubscriberId);

        Field currentLocationTagIdsField = SatelliteController.class.getDeclaredField(
                "mCurrentLocationTagIds");
        currentLocationTagIdsField.setAccessible(true);

        setComponentName();
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);

        mSatelliteControllerUT.registerForSatelliteCommunicationAccessStateChanged();

        // Test satelliteAccessConfigCallback.onSuccess
        // with current location NOT supporting carrier satellite
        // OEM satellite subscription should be selected
        currentLocationTagIdsField.set(mSatelliteControllerUT, Arrays.asList(100));

        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo), k -> new ArrayList<>())
                .add(testSubscriptionInfo);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo2), k -> new ArrayList<>())
                .add(testSubscriptionInfo2);

        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID1);
        mSatelliteControllerUT.evaluateESOSProfilesPrioritizationTest();
        processAllMessages();
        assertEquals(oemSubId, mSatelliteControllerUT.getSelectedSatelliteSubId());

        // Test satelliteAccessConfigCallback.onSuccess
        // with current location supporting carrier satellite
        // Carrier satellite subscription should be selected
        currentLocationTagIdsField.set(mSatelliteControllerUT, Arrays.asList(1001, 100));

        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo), k -> new ArrayList<>())
                .add(testSubscriptionInfo);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo2), k -> new ArrayList<>())
                .add(testSubscriptionInfo2);

        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.evaluateESOSProfilesPrioritizationTest();
        processAllMessages();
        assertEquals(carrierSubId, mSatelliteControllerUT.getSelectedSatelliteSubId());
    }


    @Test
    public void testProvisionStatusPerSubscriberIdGetFromDb() throws Exception {
        setSatelliteSubscriberTesting(true);
        // Check if the cache is not updated when the value read from the database is false.
        verifyProvisionStatusPerSubscriberIdGetFromDb(false);

        // Check if the cache is updated when the value read from the database is true.
        verifyProvisionStatusPerSubscriberIdGetFromDb(true);
    }

    @Test
    public void testProvisionStatusPerSubscriberIdStoreToDb() throws Exception {
        setSatelliteSubscriberTesting(true);
        // Check if the cache is not updated when the value read from the database is false.
        verifyProvisionStatusPerSubscriberIdGetFromDb(false);

        List<SatelliteSubscriberInfo> inputList = getExpectedSatelliteSubscriberInfoList();
        verifyProvisionSatellite(inputList);
        verify(mMockSubscriptionManagerService, times(1))
                .setIsSatelliteProvisionedForNonIpDatagram(eq(SUB_ID), eq(true));
    }

    @Test
    public void testIsCarrierRoamingNtnAvailableServicesForManualConnect() {
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        // CARRIER_ROAMING_NTN_CONNECT_MANUAL: 1
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT, 1);

        mSatelliteControllerUT.setSatellitePhone(1);
        processAllMessages();
        when(mContext.getPackageManager()).thenReturn(mMockPManager);
        try {
            when(mMockPManager.getApplicationInfo(anyString(),
                    anyInt())).thenReturn(getApplicationInfo());
        } catch (PackageManager.NameNotFoundException e) {
            logd("NameNotFoundException");
        }
        assertTrue(mSatelliteControllerUT
                .isP2PSmsDisallowedOnCarrierRoamingNtn(/*subId*/ SUB_ID));

        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.setNtnSmsSupportedByMessagesApp(true);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        processAllMessages();
        assertFalse(mSatelliteControllerUT
                .isP2PSmsDisallowedOnCarrierRoamingNtn(/*subId*/ SUB_ID));
    }

    @Test
    public void testIsCarrierRoamingNtnAvailableServicesForAutomaticConnect() {
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        // CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC: 0
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT, 0);

        mSatelliteControllerUT.setSatellitePhone(1);
        processAllMessages();
        when(mContext.getPackageManager()).thenReturn(mMockPManager);
        try {
            when(mMockPManager.getApplicationInfo(anyString(),
                    anyInt())).thenReturn(getApplicationInfo());
        } catch (PackageManager.NameNotFoundException e) {
            logd("NameNotFoundException");
        }
        // If it is automatic connection case, it is not support the callback.
        assertFalse(mSatelliteControllerUT
                .isP2PSmsDisallowedOnCarrierRoamingNtn(/*subId*/ SUB_ID));
    }

    @Test
    public void testIsCarrierRoamingNtnAvailableServicesForHybridConnect() {
        when(mFeatureFlags.vzwAstSkyloFallback()).thenReturn(true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        // Use CARRIER_ROAMING_NTN_CONNECT_HYBRID
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT, 2 /* HYBRID */);

        mSatelliteControllerUT.setSatellitePhone(1);
        processAllMessages();
        when(mContext.getPackageManager()).thenReturn(mMockPManager);
        try {
            when(mMockPManager.getApplicationInfo(anyString(), anyInt()))
                    .thenReturn(getApplicationInfo());
        } catch (PackageManager.NameNotFoundException e) {
            logd("NameNotFoundException");
        }
        assertTrue(mSatelliteControllerUT.isP2PSmsDisallowedOnCarrierRoamingNtn(/*subId*/ SUB_ID));

        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.setNtnSmsSupportedByMessagesApp(true);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        processAllMessages();
        assertFalse(mSatelliteControllerUT.isP2PSmsDisallowedOnCarrierRoamingNtn(/*subId*/ SUB_ID));
    }

    ApplicationInfo getApplicationInfo() {
        ApplicationInfo applicationInfo = new ApplicationInfo();
        applicationInfo.metaData = new Bundle();
        applicationInfo.metaData.putBoolean(
                METADATA_SATELLITE_MANUAL_CONNECT_P2P_SUPPORT, true);
        return applicationInfo;
    }

    @Test
    public void testRegisterApplicationStateChanged() {
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, false);
        when(mMockSubscriptionManagerService.getActiveSubIdList(true))
                .thenReturn(new int[]{SUB_ID1});

        BroadcastReceiver receiver = mSatelliteControllerUT.getPackageStateChangedReceiver();
        assertNotNull(receiver);

        mSatelliteControllerUT.isApplicationUpdated = false;
        Intent intent = new Intent(Intent.ACTION_PACKAGE_ADDED);
        intent.setData(Uri.parse("package:com.example.app"));
        receiver.onReceive(mContext, intent);
        moveTimeForward(100);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isApplicationUpdated);

        mSatelliteControllerUT.isApplicationUpdated = false;
        intent = new Intent(Intent.ACTION_PACKAGE_REPLACED);
        intent.setData(Uri.parse("package:com.example.app"));
        receiver.onReceive(mContext, intent);
        moveTimeForward(100);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isApplicationUpdated);

        mSatelliteControllerUT.isApplicationUpdated = false;
        intent = new Intent(Intent.ACTION_PACKAGE_REMOVED);
        intent.setData(Uri.parse("package:com.example.app"));
        receiver.onReceive(mContext, intent);
        moveTimeForward(100);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isApplicationUpdated);

        mSatelliteControllerUT.isApplicationUpdated = false;
        intent = new Intent(Intent.ACTION_PACKAGE_ADDED);
        intent.setData(Uri.parse("package:com.example.different"));
        receiver.onReceive(mContext, intent);
        moveTimeForward(100);
        processAllMessages();
        assertFalse(mSatelliteControllerUT.isApplicationUpdated);
    }

    @Test
    public void testInitializeSatelliteModeRadios() {
        Settings.Global.putString(mContext.getContentResolver(),
                Settings.Global.SATELLITE_MODE_RADIOS, "wifi,bluetooth,nfc");
        mSatelliteControllerUT.setCallOnlySuperMethod();
        clearInvocations(mContext);

        mSatelliteControllerUT.initializeSatelliteModeRadios();

        ArgumentCaptor<IntentFilter> intentFilterCaptor =
                ArgumentCaptor.forClass(IntentFilter.class);
        ArgumentCaptor<BroadcastReceiver> receiverCaptor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        try {
            ArgumentCaptor<Integer> flagsCaptor =
                    ArgumentCaptor.forClass(Integer.class);
            verify(mContext, atLeastOnce()).registerReceiver(receiverCaptor.capture(),
                    intentFilterCaptor.capture(), any(), any(), flagsCaptor.capture());
            assertEquals(Context.RECEIVER_EXPORTED, (int) flagsCaptor.getValue());
        } catch (Throwable t) {
            verify(mContext, atLeastOnce()).registerReceiver(receiverCaptor.capture(),
                    intentFilterCaptor.capture());
        }
        IntentFilter filter = intentFilterCaptor.getValue();
        assertTrue(filter.hasAction(WifiManager.WIFI_STATE_CHANGED_ACTION));
    }

    @Test
    public void testInitializeSatelliteModeRadios_nullRadios() {
        Settings.Global.putString(mContext.getContentResolver(),
                Settings.Global.SATELLITE_MODE_RADIOS, null);
        mSatelliteControllerUT.setCallOnlySuperMethod();
        clearInvocations(mContext);

        mSatelliteControllerUT.initializeSatelliteModeRadios();

        verify(mContext, never()).registerReceiver(any(BroadcastReceiver.class),
                any(IntentFilter.class), any(), any(), anyInt());
    }

    @Test
    public void testRegisterDefaultSmsSubscriptionChangedBroadcastReceiver() {
        clearInvocations(mContext);
        mSatelliteControllerUT.invokeRegisterDefaultSmsSubscriptionChangedBroadcastReceiver();

        ArgumentCaptor<IntentFilter> intentFilterCaptor =
                ArgumentCaptor.forClass(IntentFilter.class);
        ArgumentCaptor<BroadcastReceiver> receiverCaptor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        try {
            verify(mContext, atLeastOnce()).registerReceiver(receiverCaptor.capture(),
                    intentFilterCaptor.capture(), any(), any(), anyInt());
        } catch (Throwable t) {
            verify(mContext, atLeastOnce()).registerReceiver(receiverCaptor.capture(),
                    intentFilterCaptor.capture());
        }
        IntentFilter filter = intentFilterCaptor.getValue();
        assertTrue(filter.hasAction(SubscriptionManager.ACTION_DEFAULT_SMS_SUBSCRIPTION_CHANGED));
    }

    @Test
    public void testDefaultSmsSubscriptionChangedBroadcastReceiver_onReceive() {
        BroadcastReceiver receiver =
                mSatelliteControllerUT.getDefaultSmsSubscriptionChangedBroadcastReceiver();
        assertNotNull(receiver);

        Intent intent = new Intent(SubscriptionManager.ACTION_DEFAULT_SMS_SUBSCRIPTION_CHANGED);
        receiver.onReceive(mContext, intent);

        assertTrue(mSatelliteControllerUT.hasMessages(43 /* CMD_EVALUATE_ESOS_PROFILES_PRIORITIZATION */));
    }

    @Test
    public void testRegisterLocationServiceStateChanged() {
        clearInvocations(mContext);
        mSatelliteControllerUT.invokeRegisterLocationServiceStateChanged();

        ArgumentCaptor<IntentFilter> intentFilterCaptor =
                ArgumentCaptor.forClass(IntentFilter.class);
        ArgumentCaptor<BroadcastReceiver> receiverCaptor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        try {
            verify(mContext, atLeastOnce()).registerReceiver(receiverCaptor.capture(),
                    intentFilterCaptor.capture(), any(), any(), anyInt());
        } catch (Throwable t) {
            verify(mContext, atLeastOnce()).registerReceiver(receiverCaptor.capture(),
                    intentFilterCaptor.capture());
        }
        IntentFilter filter = intentFilterCaptor.getValue();
        assertTrue(filter.hasAction(LocationManager.MODE_CHANGED_ACTION));
    }

    @Test
    public void testPackageStateChangedReceiver_onReceive_defaultSmsPackageChangedInternal() {
        BroadcastReceiver receiver = mSatelliteControllerUT.getPackageStateChangedReceiver();
        assertNotNull(receiver);

        mSatelliteControllerUT.isApplicationUpdated = false;
        Intent intent = new Intent("android.provider.action.DEFAULT_SMS_PACKAGE_CHANGED_INTERNAL");
        receiver.onReceive(mContext, intent);
        moveTimeForward(100);
        processAllMessages();

        assertTrue(mSatelliteControllerUT.isApplicationUpdated);
    }

    @Test
    public void testUpdateSystemSelectionChannels() {
        String mccmnc = "123455";
        int[] bands1 = {200, 201, 202};
        IntArray intArraybands1 = new IntArray(3);
        intArraybands1.addAll(bands1);
        int[] earfcns1 = {300, 301, 310, 311};
        IntArray intArrayEarfcns1 = new IntArray(4);
        intArrayEarfcns1.addAll(earfcns1);
        String seed1 = "test-seed-satellite1";
        UUID uuid1 = UUID.nameUUIDFromBytes(seed1.getBytes());
        SatellitePosition satellitePosition1 = new SatellitePosition(0, 35876);
        EarfcnRange earfcnRange1 = new EarfcnRange(301, 300);
        EarfcnRange earfcnRange2 = new EarfcnRange(311, 310);
        List<EarfcnRange> earfcnRangeList1 = new ArrayList<>(
                Arrays.asList(earfcnRange1, earfcnRange2));
        SatelliteInfo satelliteInfo1 = new SatelliteInfo(uuid1, satellitePosition1, Arrays.stream(
                bands1).boxed().collect(Collectors.toList()), earfcnRangeList1);
        int[] tagIds = {1, 2, 3};
        IntArray intArrayTagIds = new IntArray(3);
        intArrayTagIds.addAll(tagIds);
        SystemSelectionSpecifier systemSelectionSpecifier1 = new SystemSelectionSpecifier(mccmnc,
                intArraybands1, intArrayEarfcns1, new SatelliteInfo[]{satelliteInfo1},
                intArrayTagIds);

        setUpResponseForUpdateSystemSelectionChannels(SATELLITE_RESULT_ERROR);
        mSatelliteControllerUT.updateSystemSelectionChannels(
                new ArrayList<>(List.of(systemSelectionSpecifier1)),
                mSystemSelectionChannelUpdatedReceiver);
        processAllMessages();
        assertTrue(waitForRequestUpdateSystemSelectionChannelResult(1));
        assertEquals(SATELLITE_RESULT_ERROR, mQueriedSystemSelectionChannelUpdatedResultCode);

        // Verify whether callback receives expected result
        setUpResponseForUpdateSystemSelectionChannels(SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.updateSystemSelectionChannels(
                new ArrayList<>(List.of(systemSelectionSpecifier1)),
                mSystemSelectionChannelUpdatedReceiver);
        processAllMessages();
        assertTrue(waitForRequestUpdateSystemSelectionChannelResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, mQueriedSystemSelectionChannelUpdatedResultCode);

        // Verify whether SatelliteModemInterface API was invoked and data is valid, when single
        // data was provided.
        ArgumentCaptor<List<SystemSelectionSpecifier>> systemSelectionSpecifierListCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mMockSatelliteModemInterface, times(2)).updateSystemSelectionChannels(
                systemSelectionSpecifierListCaptor.capture(), any(Message.class));
        List<SystemSelectionSpecifier> capturedList = systemSelectionSpecifierListCaptor.getValue();
        SystemSelectionSpecifier systemSelectionSpecifier = capturedList.getFirst();

        assertEquals(mccmnc, systemSelectionSpecifier.getMccMnc());
        int[] actualBandsArray = systemSelectionSpecifier.getBands();
        assertArrayEquals(bands1, actualBandsArray);
        int[] actualEarfcnsArray = systemSelectionSpecifier.getEarfcns();
        assertArrayEquals(earfcns1, actualEarfcnsArray);
        assertArrayEquals(new SatelliteInfo[]{satelliteInfo1},
                systemSelectionSpecifier.getSatelliteInfos().toArray(new SatelliteInfo[0]));
        int[] actualTagIdArray = systemSelectionSpecifier.getTagIds();
        assertArrayEquals(tagIds, actualTagIdArray);

        // Verify whether SatelliteModemInterface API was invoked and data is valid, when list
        // of data was provided.
        int[] bands2 = {210, 211, 212};
        IntArray intArraybands2 = new IntArray(3);
        intArraybands2.addAll(bands2);
        int[] earfcns2 = {320, 321, 330, 331};
        IntArray intArrayEarfcns2 = new IntArray(4);
        intArrayEarfcns2.addAll(earfcns2);
        String seed2 = "test-seed-satellite2";
        UUID uuid2 = UUID.nameUUIDFromBytes(seed2.getBytes());
        SatellitePosition satellitePosition2 = new SatellitePosition(120, 35876);
        EarfcnRange earfcnRange3 = new EarfcnRange(321, 320);
        EarfcnRange earfcnRange4 = new EarfcnRange(331, 330);
        List<EarfcnRange> earfcnRangeList2 = new ArrayList<>(
                Arrays.asList(earfcnRange3, earfcnRange4));
        SatelliteInfo satelliteInfo2 = new SatelliteInfo(uuid2, satellitePosition2, Arrays.stream(
                bands1).boxed().collect(Collectors.toList()), earfcnRangeList2);
        SystemSelectionSpecifier systemSelectionSpecifier2 = new SystemSelectionSpecifier(mccmnc,
                intArraybands2, intArrayEarfcns2, new SatelliteInfo[]{satelliteInfo2},
                intArrayTagIds);

        // Verify whether callback receives expected result
        setUpResponseForUpdateSystemSelectionChannels(SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.updateSystemSelectionChannels(
                new ArrayList<>(List.of(systemSelectionSpecifier1, systemSelectionSpecifier2)),
                mSystemSelectionChannelUpdatedReceiver);
        processAllMessages();
        assertTrue(waitForRequestUpdateSystemSelectionChannelResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, mQueriedSystemSelectionChannelUpdatedResultCode);

        // Verify whether SatelliteModemInterface API was invoked and data is valid,
        verify(mMockSatelliteModemInterface, times(3)).updateSystemSelectionChannels(
                systemSelectionSpecifierListCaptor.capture(), any(Message.class));
        capturedList = systemSelectionSpecifierListCaptor.getValue();
        SystemSelectionSpecifier capturedSystemSelectionSpecifier1 = capturedList.getFirst();
        SystemSelectionSpecifier capturedSystemSelectionSpecifier2 = capturedList.get(1);

        // Verify first SystemSelectionSpecifier
        assertEquals(mccmnc, systemSelectionSpecifier.getMccMnc());
        actualBandsArray = capturedSystemSelectionSpecifier1.getBands();
        assertArrayEquals(bands1, actualBandsArray);
        actualEarfcnsArray = capturedSystemSelectionSpecifier1.getEarfcns();
        assertArrayEquals(earfcns1, actualEarfcnsArray);
        assertArrayEquals(new SatelliteInfo[]{satelliteInfo1},
                capturedSystemSelectionSpecifier1.getSatelliteInfos().toArray(
                        new SatelliteInfo[0]));
        actualTagIdArray = capturedSystemSelectionSpecifier1.getTagIds();
        assertArrayEquals(tagIds, actualTagIdArray);

        // Verify second SystemSelectionSpecifier
        assertEquals(mccmnc, systemSelectionSpecifier.getMccMnc());
        actualBandsArray = capturedSystemSelectionSpecifier2.getBands();
        assertArrayEquals(bands2, actualBandsArray);
        actualEarfcnsArray = capturedSystemSelectionSpecifier2.getEarfcns();
        assertArrayEquals(earfcns2, actualEarfcnsArray);
        assertArrayEquals(new SatelliteInfo[]{satelliteInfo2},
                capturedSystemSelectionSpecifier2.getSatelliteInfos().toArray(
                        new SatelliteInfo[0]));
        actualTagIdArray = capturedSystemSelectionSpecifier2.getTagIds();
        assertArrayEquals(tagIds, actualTagIdArray);
    }

    private void verifyProvisionStatusPerSubscriberIdGetFromDb(boolean provision) {
        doReturn(provision).when(
                mMockSubscriptionManagerService).isSatelliteProvisionedForNonIpDatagram(anyInt());
        mCarrierConfigBundle.putString(KEY_SATELLITE_NIDD_APN_NAME_STRING, mNiddApn);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ESOS_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        moveTimeForward(TimeUnit.MINUTES.toMillis(1));
        processAllMessages();
        mSatelliteControllerUT.requestSatelliteSubscriberProvisionStatus(
                mRequestSatelliteSubscriberProvisionStatusReceiver);
        moveTimeForward(TimeUnit.MINUTES.toMillis(1));
        processAllMessages();
        assertEquals(SATELLITE_RESULT_SUCCESS,
                mRequestSatelliteSubscriberProvisionStatusResultCode);
        assertEquals(provision,
                mRequestSatelliteSubscriberProvisionStatusResultList.get(0).isProvisioned());
    }

    private void setComponentName() {
        Resources mockResources = mContext.getResources();
        doReturn("com.example.app").when(mockResources).getString(
                eq(R.string.config_satellite_gateway_service_package));
        doReturn("com.example.class").when(mockResources).getString(
                eq(R.string.config_satellite_carrier_roaming_esos_provisioned_class));
    }

    private int getKeyPriority(SubscriptionInfo subscriptionInfo) {
        boolean isActive = subscriptionInfo.isActive();
        boolean isNtnOnly = subscriptionInfo.isOnlyNonTerrestrialNetwork();
        boolean isESOSSupported = subscriptionInfo.isSatelliteESOSSupported();
        boolean isCarrierSatelliteHigherPriority =
                mSatelliteControllerUT.isCarrierSatelliteHigherPriorityTest(
                        subscriptionInfo);

        int keyPriority;
        if (isESOSSupported && isActive && isCarrierSatelliteHigherPriority) {
            keyPriority = 1;
        } else if (isNtnOnly) {
            keyPriority = 2;
        } else if (isESOSSupported) {
            keyPriority = 3;
        } else {
            keyPriority = -1;
        }
        return keyPriority;
    }

    private void resetSatelliteControllerUTEnabledState() {
        logd("resetSatelliteControllerUTEnabledState");
        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_RADIO_NOT_AVAILABLE);
        doNothing().when(mMockSatelliteModemInterface)
                .setSatelliteServicePackageName(anyString());
        mSatelliteControllerUT.setSatelliteServicePackageName("TestSatelliteService", null);
        processAllMessages();

        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(false);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
    }

    private void resetSatelliteControllerUT() {
        logd("resetSatelliteControllerUT");
        // Trigger cleanUpResources
        sendSatelliteModemStateChangedEvent(SATELLITE_MODEM_STATE_UNAVAILABLE, null);
        processAllMessages();

        // Reset all cached states
        setUpResponseForRequestIsSatelliteSupported(false, SATELLITE_RESULT_RADIO_NOT_AVAILABLE);
        doNothing().when(mMockSatelliteModemInterface)
                .setSatelliteServicePackageName(anyString());
        mSatelliteControllerUT.setSatelliteServicePackageName("TestSatelliteService", null);
        processAllMessages();
    }

    private void resetSatelliteControllerUTToSupportedAndProvisionedState() {
        resetSatelliteControllerUT();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
    }

    private void resetSatelliteControllerUTToOffAndProvisionedState() {
        resetSatelliteControllerUTToSupportedAndProvisionedState();
        // Clean up pending resources and move satellite controller to OFF state.
        sendSatelliteModemStateChangedEvent(SATELLITE_MODEM_STATE_UNAVAILABLE, null);
        mSatelliteControllerUT.moveSatelliteToOffStateAndCleanUpResources(
                SATELLITE_RESULT_REQUEST_ABORTED);
        processAllMessages();
        verifySatelliteEnabled(false, SATELLITE_RESULT_SUCCESS);
    }

    private void resetSatelliteControllerUTToOnAndProvisionedState() {
        resetSatelliteControllerUTToOffAndProvisionedState();
        setRadioPower(true);
        processAllMessages();

        mIIntegerConsumerResults.clear();
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);
    }

    private void setUpResponseForRequestIsSatelliteEnabled(boolean isSatelliteEnabled,
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            int[] enabled = new int[] {isSatelliteEnabled ? 1 : 0};
            AsyncResult.forMessage(message, enabled, exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface).requestIsSatelliteEnabled(any(Message.class));
        mSatelliteControllerUT.isSatelliteEnabledOrBeingEnabled = isSatelliteEnabled;
    }

    private void setUpResponseForRequestIsSatelliteSupported(
            boolean isSatelliteSupported, @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(message, isSatelliteSupported, exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface).requestIsSatelliteSupported(any(Message.class));
    }

    private void setUpResponseForRequestTimeForNextSatelliteVisibility(
            int satelliteVisibilityTime, @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        int[] visibilityTime = new int[]{satelliteVisibilityTime};
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(message, visibilityTime, exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface)
                .requestTimeForNextSatelliteVisibility(any(Message.class));
    }

    private void setUpNullResponseForRequestTimeForNextSatelliteVisibility(
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(message, null, exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface)
                .requestTimeForNextSatelliteVisibility(any(Message.class));
    }

    private void setUpResponseForRequestIsSatelliteProvisioned(
            boolean isSatelliteProvisioned, @SatelliteManager.SatelliteResult int error) {
        mSatelliteControllerUT.setSatelliteProvisioned(isSatelliteProvisioned);
        mTestSubscriptionManager.setIsSatelliteProvisionedForNonIpDatagram(SUB_ID,
                isSatelliteProvisioned);
        mTestSubscriptionManager.setIsSatelliteProvisionedForNonIpDatagram(SUB_ID1,
                isSatelliteProvisioned);
    }

    private void setUpResponseForRequestIsSatelliteProvisioned(String subscriberId,
            boolean isSatelliteProvisioned, @SatelliteManager.SatelliteResult int error) {
        setUpResponseForRequestIsSatelliteProvisioned(isSatelliteProvisioned, error);
        mSatelliteControllerUT.setProvisionedSubscriberIdForTest(subscriberId,
                isSatelliteProvisioned);
    }

    private void setUpResponseForRequestSatelliteEnabled(
            boolean enabled, boolean demoMode, boolean emergency,
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            if (exception == null && !enabled) {
                sendSatelliteModemStateChangedEvent(SATELLITE_MODEM_STATE_OFF, null);
            }
            Message message = (Message) invocation.getArguments()[1];
            AsyncResult.forMessage(message, null, exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface)
                .requestSatelliteEnabled(any(SatelliteModemEnableRequestAttributes.class),
                        any(Message.class));
    }

    private void setUpResponseForRequestSetSatelliteEnabledForCarrier(
            boolean enabled, @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[2];
            AsyncResult.forMessage(message, null, exception);
            message.sendToTarget();
            return null;
        }).when(mPhone)
                .setSatelliteEnabledForCarrier(anyInt(), eq(enabled), any(Message.class));
    }

    private void setUpNoResponseForRequestSatelliteEnabled(boolean enabled, boolean demoMode,
            boolean emergency) {
        doNothing().when(mMockSatelliteModemInterface)
                .requestSatelliteEnabled(eq(new SatelliteModemEnableRequestAttributes(
                                enabled, demoMode, emergency,
                                new SatelliteSubscriptionInfo("", "")
                        )),
                        any(Message.class));
    }

    private void setUpResponseForRequestSatelliteCapabilities(
            SatelliteCapabilities satelliteCapabilities,
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(message, satelliteCapabilities, exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface).requestSatelliteCapabilities(any(Message.class));
    }

    private void setUpResponseForRequestNtnSignalStrength(
            @NtnSignalStrength.NtnSignalStrengthLevel int ntnSignalStrengthLevel,
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(message, new NtnSignalStrength(ntnSignalStrengthLevel),
                    exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface).requestNtnSignalStrength(any(Message.class));
    }

    private boolean waitForForEvents(
            Semaphore semaphore, int expectedNumberOfEvents, String caller) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!semaphore.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge(caller + ": Timeout to receive the expected event");
                    return false;
                }
            } catch (Exception ex) {
                loge(caller + ": Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    private void setUpNullResponseForRequestSatelliteCapabilities(
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(message, null, exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface).requestSatelliteCapabilities(any(Message.class));
    }

    private void setUpResponseForStartSatelliteTransmissionUpdates(
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(message, null, exception);
            message.sendToTarget();
            return null;
        }).when(mMockPointingAppController).startSatelliteTransmissionUpdates(any(Message.class));
    }

    private void setUpResponseForStopSatelliteTransmissionUpdates(
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(message, null, exception);
            message.sendToTarget();
            return null;
        }).when(mMockPointingAppController).stopSatelliteTransmissionUpdates(any(Message.class));
    }

    private void setUpResponseForStartSendingNtnSignalStrength(
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(message, null, exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface).startSendingNtnSignalStrength(any(Message.class));
    }

    private void setUpResponseForStopSendingNtnSignalStrength(
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(message, null, exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface).stopSendingNtnSignalStrength(any(Message.class));
    }

    private void setUpResponseForUpdateSystemSelectionChannels(
            @SatelliteManager.SatelliteResult int error) {
        SatelliteException exception = (error == SATELLITE_RESULT_SUCCESS)
                ? null : new SatelliteException(error);
        doAnswer(invocation -> {
            Message message = (Message) invocation.getArguments()[1];
            AsyncResult.forMessage(message, null, exception);
            message.sendToTarget();
            return null;
        }).when(mMockSatelliteModemInterface).updateSystemSelectionChannels(anyList(),
                any(Message.class));
    }

    private boolean waitForRequestIsSatelliteSupportedResult(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mSatelliteSupportSemaphore.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive requestIsSatelliteSupported() callback");
                    return false;
                }
            } catch (Exception ex) {
                loge("waitForRequestIsSatelliteSupportedResult: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    private boolean waitForRequestTimeForNextSatelliteVisibilityResult(
            int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mSatelliteVisibilityTimeSemaphore.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive "
                            + "requestTimeForNextSatelliteVisibility() callback");
                    return false;
                }
            } catch (Exception ex) {
                loge("waitForRequestTimeForNextSatelliteVisibilityResult: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    private boolean waitForRequestIsSatelliteEnabledResult(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mIsSatelliteEnabledSemaphore.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive requestIsSatelliteEnabled() callback");
                    return false;
                }
            } catch (Exception ex) {
                loge("waitForRequestIsSatelliteEnabledResult: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    private boolean waitForRequestIsSatelliteProvisionedResult(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mIsSatelliteProvisionedSemaphore.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive requestIsSatelliteProvisioned() callback");
                    return false;
                }
            } catch (Exception ex) {
                loge("waitForRequestIsSatelliteProvisionedResult: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    private boolean waitForRequestSatelliteCapabilitiesResult(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mSatelliteCapabilitiesSemaphore.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive requestSatelliteCapabilities() callback");
                    return false;
                }
            } catch (Exception ex) {
                loge("waitForRequestSatelliteCapabilitiesResult: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    private boolean waitForRequestIsDemoModeEnabledResult(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mIsDemoModeEnabledSemaphore.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive requestIsDemoModeEnabled() callback");
                    return false;
                }
            } catch (Exception ex) {
                loge("waitForRequestIsDemoModeEnabled: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    private boolean waitForRequestNtnSignalStrengthResult(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mRequestNtnSignalStrengthSemaphore.tryAcquire(TIMEOUT,
                        TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive requestNtnSignalStrength() callback");
                    return false;
                }
            } catch (Exception ex) {
                loge("requestNtnSignalStrength: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    private boolean waitForIIntegerConsumerResult(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mIIntegerConsumerSemaphore.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive IIntegerConsumer() callback");
                    return false;
                }
            } catch (Exception ex) {
                loge("waitForIIntegerConsumerResult: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    private boolean waitForRequestUpdateSystemSelectionChannelResult(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mSystemSelectionChannelUpdatedSemaphore.tryAcquire(TIMEOUT,
                        TimeUnit.MILLISECONDS)) {
                    logd("Timeout to receive "
                            + "updateSystemSelectionChannel()"
                            + " callback");
                    return false;
                }
            } catch (Exception ex) {
                logd("updateSystemSelectionChannel: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    private void verifySatelliteSupported(boolean supported, int expectedErrorCode) {
        mSatelliteSupportSemaphore.drainPermits();
        mSatelliteControllerUT.requestIsSatelliteSupported(mSatelliteSupportReceiver);
        processAllMessages();
        assertTrue(waitForRequestIsSatelliteSupportedResult(1));
        assertEquals(expectedErrorCode, mQueriedSatelliteSupportedResultCode);
        assertEquals(supported, mQueriedSatelliteSupported);
    }

    private void verifySatelliteSupported(TestSatelliteController satelliteController,
            boolean supported, int expectedErrorCode) {
        mSatelliteSupportSemaphore.drainPermits();
        satelliteController.requestIsSatelliteSupported(mSatelliteSupportReceiver);
        processAllMessages();
        assertTrue(waitForRequestIsSatelliteSupportedResult(1));
        assertEquals(expectedErrorCode, mQueriedSatelliteSupportedResultCode);
        assertEquals(supported, mQueriedSatelliteSupported);
    }

    private void verifySatelliteEnabled(boolean enabled, int expectedErrorCode) {
        mIsSatelliteEnabledSemaphore.drainPermits();
        mSatelliteControllerUT.requestIsSatelliteEnabled(mIsSatelliteEnabledReceiver);
        processAllMessages();
        assertTrue(waitForRequestIsSatelliteEnabledResult(1));
        assertEquals(expectedErrorCode, mQueriedIsSatelliteEnabledResultCode);
        assertEquals(enabled, mQueriedIsSatelliteEnabled);
    }

    private void verifySatelliteProvisioned(boolean provisioned, int expectedErrorCode) {
        mIsSatelliteProvisionedSemaphore.drainPermits();
        mSatelliteControllerUT.requestIsSatelliteProvisioned(mIsSatelliteProvisionedReceiver);
        processAllMessages();
        assertTrue(waitForRequestIsSatelliteProvisionedResult(1));
        assertEquals(expectedErrorCode, mQueriedIsSatelliteProvisionedResultCode);
        assertEquals(provisioned, mQueriedIsSatelliteProvisioned);
    }

    private void verifyRequestNtnSignalStrength(
            @NtnSignalStrength.NtnSignalStrengthLevel int signalStrengthLevel,
            int expectedErrorCode) {
        mRequestNtnSignalStrengthSemaphore.drainPermits();
        mSatelliteControllerUT.requestNtnSignalStrength(mRequestNtnSignalStrengthReceiver);
        processAllMessages();
        assertTrue(waitForRequestNtnSignalStrengthResult(1));
        assertEquals(expectedErrorCode, mQueriedNtnSignalStrengthResultCode);
        assertEquals(signalStrengthLevel, mQueriedNtnSignalStrengthLevel);
    }

    private void setProvisionedState(@Nullable Boolean provisioned) {
        mSatelliteControllerUT.setSatelliteProvisioned(provisioned);
    }

    private void sendSatelliteModemStateChangedEvent(int state, Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                28 /* EVENT_SATELLITE_MODEM_STATE_CHANGED */);
        msg.obj = new AsyncResult(null, state, exception);
        msg.sendToTarget();
    }

    private void sendNtnSignalStrengthChangedEvent(
            @NtnSignalStrength.NtnSignalStrengthLevel int ntnSignalStrengthLevel,
            Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                34 /* EVENT_NTN_SIGNAL_STRENGTH_CHANGED */);
        msg.obj = new AsyncResult(null, new NtnSignalStrength(ntnSignalStrengthLevel),
                exception);
        msg.sendToTarget();
    }

    private void sendSignalStrengthChangedEvent(int phoneId) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                57 /* EVENT_SIGNAL_STRENGTH_CHANGED */);
        msg.obj = new AsyncResult(phoneId, null, null);
        msg.sendToTarget();
    }

    private void sendCmdStartSendingNtnSignalStrengthChangedEvent(boolean shouldReport) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                35 /* CMD_UPDATE_NTN_SIGNAL_STRENGTH_REPORTING */);
        msg.obj = new AsyncResult(null, shouldReport, null);
        msg.sendToTarget();
    }

    private void sendStartSendingNtnSignalStrengthChangedEvent(
            @NtnSignalStrength.NtnSignalStrengthLevel int ntnSignalStrengthLevel,
            Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                36 /* EVENT_UPDATE_NTN_SIGNAL_STRENGTH_REPORTING_DONE */);
        msg.obj = new AsyncResult(null, new NtnSignalStrength(ntnSignalStrengthLevel),
                exception);
        msg.sendToTarget();
    }

    private void sendServiceStateChangedEvent() {
        mSatelliteControllerUT.obtainMessage(37 /* EVENT_SERVICE_STATE_CHANGED */).sendToTarget();
    }

    private void sendSatelliteCapabilitiesChangedEvent(SatelliteCapabilities capabilities,
            Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                38 /* EVENT_SATELLITE_CAPABILITIES_CHANGED */);
        msg.obj = new AsyncResult(null, capabilities, exception);
        msg.sendToTarget();
    }

    private void sendSatelliteSupportedStateChangedEvent(boolean supported, Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                41 /* EVENT_SATELLITE_SUPPORTED_STATE_CHANGED */);
        msg.obj = new AsyncResult(null, supported, exception);
        msg.sendToTarget();
    }

    private void sendEventWifiConnectivityStateChanged(boolean isWifiConnected,
            Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                47 /* EVENT_WIFI_CONNECTIVITY_STATE_CHANGED */, null);
        msg.obj = new AsyncResult(null, isWifiConnected, exception);
        msg.sendToTarget();
    }

    private void sendSatelliteRegistrationFailureEvent(int errorCode, Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                54 /* EVENT_SATELLITE_REGISTRATION_FAILURE */);
        msg.obj = new AsyncResult(null, errorCode, exception);
        msg.sendToTarget();
    }

    private void sendTerrestrialNetworkAvailableChangedEvent(boolean isAvailable,
            Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                55 /* EVENT_TERRESTRIAL_NETWORK_AVAILABLE_CHANGED */);
        msg.obj = new AsyncResult(null, isAvailable, exception);
        msg.sendToTarget();
    }

    private void sendSelectedNbIotSatelliteSubscriptionChangedEvent(int selectedSubId,
            Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                60 /* EVENT_SELECTED_NB_IOT_SATELLITE_SUBSCRIPTION_CHANGED */);
        msg.obj = new AsyncResult(null, selectedSubId, exception);
        msg.sendToTarget();
    }

    private void sendCmdEvaluateCarrierRoamingNtnEligibilityChange() {
        mSatelliteControllerUT.obtainMessage(
                61 /* CMD_EVALUATE_CARRIER_ROAMING_NTN_ELIGIBILITY_CHANGE */).sendToTarget();
    }

    private void sendEventWaitForRegularMetricsReportHysteresisTimedOut() {
        mSatelliteControllerUT.obtainMessage(
                53 /* EVENT_WAIT_FOR_REGULAR_METRICS_REPORT_HYSTERESIS_TIMED_OUT */).sendToTarget();
    }

    private void sendCmdGetSatelliteEnabledForCarrier(Phone phone) {
        SatelliteController.SatelliteControllerHandlerRequest request =
                new SatelliteController.SatelliteControllerHandlerRequest(null, phone);
        Message msg = mSatelliteControllerUT.obtainMessage(
                64 /* CMD_GET_SATELLITE_ENABLED_FOR_CARRIER */, request);
        msg.sendToTarget();
    }

    private void sendEventGetSatelliteEnabledForCarrierDone(int subId, Boolean result,
            Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                65 /* EVENT_GET_SATELLITE_ENABLED_FOR_CARRIER_DONE */, subId);
        msg.obj = new AsyncResult(subId, result, exception);
        msg.sendToTarget();
    }

    private void sendEventScreenStateChanged(Boolean isScreenOn, Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                95 /* EVENT_SCREEN_STATE_CHANGED */, null);
        msg.obj = new AsyncResult(null, isScreenOn, exception);
        msg.sendToTarget();
    }

    private void sendEventChargingStateChanged(Boolean isCharging, Throwable exception) {
        Message msg = mSatelliteControllerUT.obtainMessage(
                98 /* EVENT_CHARGING_STATE_CHANGED */, null);
        msg.obj = new AsyncResult(null, isCharging, exception);
        msg.sendToTarget();
    }

    private void setRadioPower(boolean on) {
        mSimulatedCommands.setRadioPower(on, false, false, null);
    }

    private void verifyRegisterForNtnSignalStrengthChanged(int subId,
            INtnSignalStrengthCallback callback, int expectedError) {
        if (expectedError == SATELLITE_RESULT_SUCCESS) {
            try {
                mSatelliteControllerUT.registerForNtnSignalStrengthChanged(callback);
            } catch (RemoteException ex) {
                throw new AssertionError();
            }
        } else {
            assertThrows(IllegalStateException.class,
                    () -> mSatelliteControllerUT.registerForNtnSignalStrengthChanged(callback));
        }
    }

    private void provisionSatelliteService() {
        String mText = "This is test provision data.";
        byte[] testProvisionData = mText.getBytes();
        ICancellationSignal cancelRemote;
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(false, SATELLITE_RESULT_SUCCESS);

        try {
            setSatelliteSubscriberTesting(true);
        } catch (Exception ex) {
            fail("provisionSatelliteService.setSatelliteSubscriberTesting: ex=" + ex);
        }
        doReturn(true).when(mMockSubscriptionManagerService).isSatelliteProvisionedForNonIpDatagram(
                anyInt());

        cancelRemote = mSatelliteControllerUT.provisionSatelliteService(
                TEST_SATELLITE_TOKEN,
                testProvisionData, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        assertNotNull(cancelRemote);
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
    }

    private void deprovisionSatelliteService() {
        mIIntegerConsumerResults.clear();
        mSatelliteControllerUT.deprovisionSatelliteService(
                TEST_SATELLITE_TOKEN, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
    }

    private static void loge(String message) {
        Rlog.e(TAG, message);
    }

    private static class TestSharedPreferences
            implements SharedPreferences, SharedPreferences.Editor {
        private HashMap<String, Object> mValues = new HashMap<String, Object>();

        public int getValueCount() {
            return mValues.size();
        }

        @Override
        public Editor edit() {
            return this;
        }

        @Override
        public boolean contains(String key) {
            return mValues.containsKey(key);
        }

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<String, Object>(mValues);
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            if (mValues.containsKey(key)) {
                return ((Boolean) mValues.get(key)).booleanValue();
            }
            return defValue;
        }

        @Override
        public float getFloat(String key, float defValue) {
            if (mValues.containsKey(key)) {
                return ((Float) mValues.get(key)).floatValue();
            }
            return defValue;
        }

        @Override
        public int getInt(String key, int defValue) {
            if (mValues.containsKey(key)) {
                return ((Integer) mValues.get(key)).intValue();
            }
            return defValue;
        }

        @Override
        public long getLong(String key, long defValue) {
            if (mValues.containsKey(key)) {
                return ((Long) mValues.get(key)).longValue();
            }
            return defValue;
        }

        @Override
        public String getString(String key, String defValue) {
            if (mValues.containsKey(key)) return (String) mValues.get(key);
            else return defValue;
        }

        @SuppressWarnings("unchecked")
        @Override
        public Set<String> getStringSet(String key, Set<String> defValues) {
            if (mValues.containsKey(key)) {
                return (Set<String>) mValues.get(key);
            }
            return defValues;
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(
                OnSharedPreferenceChangeListener listener) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(
                OnSharedPreferenceChangeListener listener) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Editor putBoolean(String key, boolean value) {
            mValues.put(key, Boolean.valueOf(value));
            return this;
        }

        @Override
        public Editor putFloat(String key, float value) {
            mValues.put(key, value);
            return this;
        }

        @Override
        public Editor putInt(String key, int value) {
            mValues.put(key, value);
            return this;
        }

        @Override
        public Editor putLong(String key, long value) {
            mValues.put(key, value);
            return this;
        }

        @Override
        public Editor putString(String key, String value) {
            mValues.put(key, value);
            return this;
        }

        @Override
        public Editor putStringSet(String key, Set<String> values) {
            mValues.put(key, values);
            return this;
        }

        @Override
        public Editor remove(String key) {
            mValues.remove(key);
            return this;
        }

        @Override
        public Editor clear() {
            mValues.clear();
            return this;
        }

        @Override
        public boolean commit() {
            return true;
        }

        @Override
        public void apply() {
            commit();
        }
    }

    public class TestSatelliteController extends SatelliteController {
        public boolean setSettingsKeyForSatelliteModeCalled = false;
        public boolean allRadiosDisabled = true;
        public long elapsedRealtime = 0;
        public int satelliteModeSettingValue = SATELLITE_MODE_ENABLED_FALSE;
        public boolean setSettingsKeyToAllowDeviceRotationCalled = false;
        public OutcomeReceiver<Boolean, SatelliteException> isSatelliteAllowedCallback = null;
        public static boolean isApplicationUpdated;
        public String packageName = "com.example.app";
        public boolean isSatelliteBeingDisabled = false;
        public boolean mIsApplicationSupportsP2P = false;
        public boolean isSatelliteProvisioned;

        private boolean callOnlySuperMethod = false;
        public boolean isSatelliteEnabledOrBeingEnabled = false;
        public boolean mIsSatelliteRestrictedForCarrier = false;

        private boolean mLocationServiceEnabled = true;

        public SatellitePerPlmnConfiguration mSatellitePerPlmnConfiguration = null;
        public Boolean mIsSatelliteEnabledOverride = null;

        public TestSatelliteController(
                Context context, Looper looper, @NonNull FeatureFlags featureFlags) {
            super(context, looper, featureFlags);
            logd("Constructing TestSatelliteController");
            isApplicationUpdated = false;
        }

        @Nullable
        public Phone getSatellitePhone() {
            return super.getSatellitePhone();
        }

        @Override
        public boolean isSatelliteEnabled() {
            if (mIsSatelliteEnabledOverride != null) {
                return mIsSatelliteEnabledOverride;
            }
            return super.isSatelliteEnabled();
        }

        @Override
        protected void initializeSatelliteModeRadios() {
            if (callOnlySuperMethod) {
                super.initializeSatelliteModeRadios();
                return;
            }
            logd("initializeSatelliteModeRadios");
        }

        @NonNull
        protected PersistableBundle getPersistableBundle(int subId) {
            return super.getPersistableBundle(subId);
        }

        @Override
        protected void setSettingsKeyForSatelliteMode(int val) {
            logd("setSettingsKeyForSatelliteMode: val=" + val);
            satelliteModeSettingValue = val;
            setSettingsKeyForSatelliteModeCalled = true;
        }

        @Override
        protected void setSettingsKeyToAllowDeviceRotation(int val) {
            logd("setSettingsKeyToAllowDeviceRotation: val=" + val);
            setSettingsKeyToAllowDeviceRotationCalled = true;
        }

        @Override
        protected boolean areAllRadiosDisabled() {
            logd("areAllRadiosDisabled: " + allRadiosDisabled);
            return allRadiosDisabled;
        }

        @Override
        protected int getSupportedNtnRadioTechnology() {
            int ntRadioTechnology = super.getSupportedNtnRadioTechnology();
            logd("getCurrentNtnRadioTechnology: val=" + ntRadioTechnology);
            return ntRadioTechnology;
        }

        @Override
        protected long getElapsedRealtime() {
            return elapsedRealtime;
        }

        @Override
        protected void registerForSatelliteCommunicationAccessStateChanged() {
            logd("registerForSatelliteCommunicationAccessStateChanged");
        }

        void setSatelliteSessionController(SatelliteSessionController satelliteSessionController) {
            mSatelliteSessionController = satelliteSessionController;
        }

        @Override
        protected void setSatellitePhone(int subId) {
            logd("setSatellitePhone");
            synchronized (mSatellitePhoneLock) {
                mSatellitePhone = mPhone;
            }
        }

        @Override
        protected void setSelectedSatelliteSubId(int subId) {
            logd("setSelectedSatelliteSubId: subId=" + subId);
            mSelectedSatelliteSubId = new AtomicInteger(subId);
        }

        @Override
        protected boolean isSubscriptionProvisioned(int subId) {
            return isSatelliteProvisioned;
        }

        @Override
        protected List<DeviceState> getSupportedDeviceStates() {
            return List.of(new DeviceState(new DeviceState.Configuration.Builder(0 /* identifier */,
                    "DEFAULT" /* name */).build()));
        }

        @Override
        public boolean isSatelliteBeingDisabled() {
            return isSatelliteBeingDisabled;
        }

        @Override
        public boolean isSatelliteEnabledOrBeingEnabled() {
            return isSatelliteEnabledOrBeingEnabled;
        }

        protected String getConfigSatelliteGatewayServicePackage() {
            String packageName = "com.example.app";
            return packageName;
        }

        @Override
        protected void handleCarrierRoamingNtnAvailableServicesChanged(int subId) {
            if (callOnlySuperMethod) {
                super.handleCarrierRoamingNtnAvailableServicesChanged(subId);
            } else {
                isApplicationUpdated = true;
            }
        }

        @Override
        public boolean isApplicationSupportsP2P(String packageName) {
            return mIsApplicationSupportsP2P;
        }

        @Override
        public int[] getSupportedServicesOnCarrierRoamingNtn(int subId) {
            if (callOnlySuperMethod) {
                return super.getSupportedServicesOnCarrierRoamingNtn(subId);
            }
            return new int[]{3, 5};
        }

        @Override
        public SatellitePerPlmnConfiguration getSatellitePerPlmnConfiguration(int subId) {
            if (callOnlySuperMethod) {
                return super.getSatellitePerPlmnConfiguration(subId);
            }
            return mSatellitePerPlmnConfiguration;
        }

        @Override
        public int getCarrierRoamingNtnEmergencyCallToSatelliteHandoverType(int subId) {
            return super.getCarrierRoamingNtnEmergencyCallToSatelliteHandoverType(subId);
        }

        @Override
        public int getSelectedSatelliteSubId() {
            if (mSelectedSatelliteSubId == null) {
                return SubscriptionManager.INVALID_SUBSCRIPTION_ID;
            }
            return mSelectedSatelliteSubId.get();
        }

        @Override
        protected boolean isLocationServiceEnabled() {
            return mLocationServiceEnabled;
        }

        @Override
        protected boolean isSatelliteAvailableAtCurrentLocation(@Nullable SubscriptionInfo info) {
            return super.isSatelliteAvailableAtCurrentLocation(info);
        }

        void setSatelliteProvisioned(@Nullable Boolean isProvisioned) {
            if (isProvisioned == null) {
                mIsDeviceProvisioned = null;
                return;
            }

            if (mIsDeviceProvisioned == null) {
                mIsDeviceProvisioned = new AtomicBoolean(isProvisioned);
            } else {
                mIsDeviceProvisioned.set(isProvisioned);
            }
        }

        void setProvisionedSubscriberIdForTest(String subscriberId,
                boolean isSatelliteProvisioned) {
            mProvisionedSubscriberId.put(subscriberId, isSatelliteProvisioned);
        }

        @Override
        protected void setIsSatelliteSupported(boolean isSatelliteSupported) {
            super.setIsSatelliteSupported(isSatelliteSupported);
        }

        @Override
        public Set<String> getAllPlmnSet() {
            return super.getAllPlmnSet();
        }

        public boolean isRadioOn() {
            return mIsRadioOn.get();
        }

        public boolean isRadioOffRequested() {
            return mRadioOffRequested.get();
        }

        public boolean isWaitForCellularModemOffTimerStarted() {
            return hasMessages(EVENT_WAIT_FOR_CELLULAR_MODEM_OFF_TIMED_OUT);
        }

        /** Return subscriberId for each subscription map. */
        public ConcurrentHashMap<String, Integer> subscriberIdPerSub() {
            return mSubscriberIdPerSub;
        }

        public Map<Integer, List<SubscriptionInfo>> subsInfoListPerPriority() {
            synchronized (mSatelliteTokenProvisionedLock) {
                return mSubsInfoListPerPriority;
            }
        }

        public void evaluateESOSProfilesPrioritizationTest() {
            evaluateESOSProfilesPrioritization();
        }

        public boolean isCarrierSatelliteHigherPriorityTest(SubscriptionInfo info) {
            return isCarrierSatelliteHigherPriority(info);
        }

        public String getStringFromOverlayConfigTest(int resourceId) {
            return getStringFromOverlayConfig(resourceId);
        }

        public boolean isAnyWaitForSatelliteEnablingResponseTimerStarted() {
            return hasMessages(EVENT_WAIT_FOR_SATELLITE_ENABLING_RESPONSE_TIMED_OUT);
        }

        public int getResultReceiverTotalCount() {
            return mResultReceiverTotalCount.get();
        }

        public ConcurrentHashMap<String, Integer> getResultReceiverCountPerMethodMap() {
            return mResultReceiverCountPerMethodMap;
        }

        public void setIsSatelliteAllowedState(boolean isAllowed) {
            mSatelliteAccessAllowed = new AtomicBoolean(isAllowed);
        }

        public void setCallOnlySuperMethod() {
            callOnlySuperMethod = true;
        }

        public void setLocationServiceEnabled(boolean locationServiceEnabled) {
            mLocationServiceEnabled = locationServiceEnabled;
        }

        public BroadcastReceiver getLocationReceiver() {
            return mLocationServiceStateChangedReceiver;
        }

        public BroadcastReceiver getDefaultSmsSubscriptionChangedBroadcastReceiver() {
            try {
                Field f = SatelliteController.class.getDeclaredField(
                        "mDefaultSmsSubscriptionChangedBroadcastReceiver");
                f.setAccessible(true);
                return (BroadcastReceiver) f.get(this);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        public BroadcastReceiver getPackageStateChangedReceiver() {
            try {
                Field f = SatelliteController.class.getDeclaredField(
                        "mPackageStateChangedReceiver");
                f.setAccessible(true);
                return (BroadcastReceiver) f.get(this);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        public BroadcastReceiver getBTWifiNFCStateReceiver() {
            try {
                Field f = SatelliteController.class.getDeclaredField(
                        "mBTWifiNFCSateReceiver");
                f.setAccessible(true);
                return (BroadcastReceiver) f.get(this);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        public void invokeRegisterLocationServiceStateChanged() {
            try {
                Method m = SatelliteController.class.getDeclaredMethod(
                        "registerLocationServiceStateChanged");
                m.setAccessible(true);
                m.invoke(this);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        public void invokeRegisterDefaultSmsSubscriptionChangedBroadcastReceiver() {
            try {
                Method m = SatelliteController.class.getDeclaredMethod(
                        "registerDefaultSmsSubscriptionChangedBroadcastReceiver");
                m.setAccessible(true);
                m.invoke(this);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        public void sendSatelliteAccessConfigurationChangedEvent(
                @NonNull SatelliteAccessConfiguration satelliteAccessConfiguration) {
            sendMessage(obtainMessage(EVENT_SATELLITE_ACCESS_CONFIGURATION_CHANGED,
                    satelliteAccessConfiguration));
        }

        /** inject testable instance into mCarrierRoamingSatelliteSessionStatsMap. */
        public void injectCarrierRoamingSatelliteSessionInstanceForTest(int subId,
                TestCarrierRoamingSatelliteSessionStats stats) {
            mCarrierRoamingSatelliteSessionStatsMap.put(subId, stats);
        }

        /** clear testable instances from mCarrierRoamingSatelliteSessionStatsMap. */
        public void clearCarrierRoamingSatelliteSessionStatsMap() {
            mCarrierRoamingSatelliteSessionStatsMap.clear();
        }

        /**
         * Clear the cache for satellite enablement by default for a reason.
         */
        public void clearSatelliteEnabledByDefaultForReasonCache() {
            mSatelliteEnabledByDefaultForReasonCache.clear();
        }

        @Override
        protected String getCarrierRoamingSatelliteEmergencyMessagingRedirectionDestination(
                int subId) {
            return super.getCarrierRoamingSatelliteEmergencyMessagingRedirectionDestination(subId);
        }

        @Override
        protected int getCarrierRoamingSatelliteEmergencyMessagingProviderForCurrentRegion(
                int subId) {
            return super.getCarrierRoamingSatelliteEmergencyMessagingProviderForCurrentRegion(
                    subId);
        }

        @Override
        public boolean isSatelliteRestrictedForCarrier(int subId) {
            if (callOnlySuperMethod) {
                return super.isSatelliteRestrictedForCarrier(subId);
            }
            return mIsSatelliteRestrictedForCarrier;
        }
    }

    @Test
    public void testGetCarrierRoamingSatelliteEmergencyMessagingRedirectionNumber_keyNotPresent() {
        String key = CarrierConfigManager
                .KEY_CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_REDIRECTION_DESTINATION_STRING;
        mCarrierConfigBundle.putString(key, null);
        invokeCarrierConfigChanged();

        String redirectionNumber = mSatelliteControllerUT
                .getCarrierRoamingSatelliteEmergencyMessagingRedirectionDestination(SUB_ID);
        assertEquals("", redirectionNumber);
    }

    @Test
    public void testGetCarrierRoamingSatelliteEmergencyMessagingRedirectionNumber_keyPresent() {
        String expectedNumber = "12345";
        String key = CarrierConfigManager
                .KEY_CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_REDIRECTION_DESTINATION_STRING;
        mCarrierConfigBundle.putString(key, expectedNumber);
        invokeCarrierConfigChanged();

        String redirectionNumber = mSatelliteControllerUT
                .getCarrierRoamingSatelliteEmergencyMessagingRedirectionDestination(SUB_ID);
        assertEquals(expectedNumber, redirectionNumber);
    }

    @Test
    public void testGetCarrierRoamingSatelliteEmergencyMessagingProvider_emptyNetworkMcc() {
        mSatelliteControllerUT.callOnlySuperMethod = false;
        SatellitePerPlmnConfiguration config = new SatellitePerPlmnConfiguration();
        config.plmn = "";
        mSatelliteControllerUT.mSatellitePerPlmnConfiguration = config;

        int provider = mSatelliteControllerUT
                .getCarrierRoamingSatelliteEmergencyMessagingProviderForCurrentRegion(SUB_ID);
        assertEquals(
                SatelliteManager.CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_PROVIDER_UNKNOWN,
                provider);
        mSatelliteControllerUT.setCallOnlySuperMethod();
    }

    @Test
    public void testGetCarrierRoamingSatelliteEmergencyMessagingProvider_keyNotPresent() {
        mSatelliteControllerUT.callOnlySuperMethod = false;
        SatellitePerPlmnConfiguration config = new SatellitePerPlmnConfiguration();
        config.plmn = "310260";
        mSatelliteControllerUT.mSatellitePerPlmnConfiguration = config;

        PersistableBundle bundle = new PersistableBundle();
        String key = CarrierConfigManager
                .KEY_CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_PROVIDER_PER_COUNTRY_BUNDLE;
        mCarrierConfigBundle.putPersistableBundle(key, bundle);
        invokeCarrierConfigChanged();

        int provider = mSatelliteControllerUT
                .getCarrierRoamingSatelliteEmergencyMessagingProviderForCurrentRegion(SUB_ID);
        assertEquals(
                SatelliteManager.CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_PROVIDER_UNKNOWN,
                provider);
        mSatelliteControllerUT.setCallOnlySuperMethod();
    }

    @Test
    public void testGetCarrierRoamingSatelliteEmergencyMessagingProvider_keyPresent() {
        mSatelliteControllerUT.callOnlySuperMethod = false;
        SatellitePerPlmnConfiguration config = new SatellitePerPlmnConfiguration();
        config.plmn = "310260";
        mSatelliteControllerUT.mSatellitePerPlmnConfiguration = config;

        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt("310",
                SatelliteManager.CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_PROVIDER_CONCIERGE);
        String key = CarrierConfigManager
                .KEY_CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_PROVIDER_PER_COUNTRY_BUNDLE;
        mCarrierConfigBundle.putPersistableBundle(key, bundle);
        invokeCarrierConfigChanged();

        int provider = mSatelliteControllerUT
                .getCarrierRoamingSatelliteEmergencyMessagingProviderForCurrentRegion(SUB_ID);
        assertEquals(
                SatelliteManager.CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_PROVIDER_CONCIERGE,
                provider);
        mSatelliteControllerUT.setCallOnlySuperMethod();
    }

    @Test
    public void testLoggingCodeForResultReceiverCount() throws Exception {
        final String callerSC =  "SC:ResultReceiver";
        final String callerSAC =  "SAC:ResultReceiver";

        mSatelliteControllerUT.incrementResultReceiverCount(callerSC);
        assertEquals(1, mSatelliteControllerUT.getResultReceiverTotalCount());
        assertEquals(1, mSatelliteControllerUT.getResultReceiverCountPerMethodMap().size());
        assertEquals(1, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSC)).orElse(0));
        assertEquals(0, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSAC)).orElse(0));

        mSatelliteControllerUT.incrementResultReceiverCount(callerSC);
        assertEquals(2, mSatelliteControllerUT.getResultReceiverTotalCount());
        assertEquals(1, mSatelliteControllerUT.getResultReceiverCountPerMethodMap().size());
        assertEquals(2, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSC)).orElse(0));
        assertEquals(0, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSAC)).orElse(0));

        mSatelliteControllerUT.incrementResultReceiverCount(callerSAC);
        assertEquals(3, mSatelliteControllerUT.getResultReceiverTotalCount());
        assertEquals(2, mSatelliteControllerUT.getResultReceiverCountPerMethodMap().size());
        assertEquals(2, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSC)).orElse(0));
        assertEquals(1, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSAC)).orElse(0));

        mSatelliteControllerUT.decrementResultReceiverCount(callerSC);
        assertEquals(2, mSatelliteControllerUT.getResultReceiverTotalCount());
        assertEquals(2, mSatelliteControllerUT.getResultReceiverCountPerMethodMap().size());
        assertEquals(1, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSC)).orElse(0));
        assertEquals(1, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSAC)).orElse(0));

        mSatelliteControllerUT.decrementResultReceiverCount(callerSC);
        assertEquals(1, mSatelliteControllerUT.getResultReceiverTotalCount());
        assertEquals(2, mSatelliteControllerUT.getResultReceiverCountPerMethodMap().size());
        assertEquals(0, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSC)).orElse(0));
        assertEquals(1, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSAC)).orElse(0));

        mSatelliteControllerUT.decrementResultReceiverCount(callerSAC);
        assertEquals(0, mSatelliteControllerUT.getResultReceiverTotalCount());
        assertEquals(2, mSatelliteControllerUT.getResultReceiverCountPerMethodMap().size());
        assertEquals(0, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSC)).orElse(0));
        assertEquals(0, (int) Optional.ofNullable(mSatelliteControllerUT
                .getResultReceiverCountPerMethodMap().get(callerSAC)).orElse(0));
    }

    @Test
    public void testSetNtnSmsSupportedByMessagesApp() {
        mSatelliteControllerUT.setNtnSmsSupportedByMessagesApp(true);
        processAllMessages();
        assertTrue(mSharedPreferences.getBoolean(
                SatelliteController.NTN_SMS_SUPPORTED_BY_MESSAGES_APP_KEY, false));
    }

    private static class TestSubscriptionManager {
        public Map<Integer, Boolean> mSatelliteProvisionedForNonIpDatagram = new HashMap<>();

        public void resetProvisionMapForNonIpDatagram() {
            mSatelliteProvisionedForNonIpDatagram.clear();
        }

        public void setIsSatelliteProvisionedForNonIpDatagram(int subId, boolean provisioned) {
            mSatelliteProvisionedForNonIpDatagram.put(subId, provisioned);
        }

        public boolean isSatelliteProvisionedForNonIpDatagram(int subId) {
            Boolean isProvisioned = mSatelliteProvisionedForNonIpDatagram.get(subId);
            return isProvisioned != null ? isProvisioned : false;
        }
    }

    @Test
    public void testGetSatelliteDataPlanForPlmn_WithEntitlement() throws Exception {
        logd("testGetSatelliteDataPlanForPlmn_WithEntitlement");

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);

        List<String> entitlementPlmnList =
                Arrays.stream(new String[]{"00101", "00102", "00103", "00104"})
                        .toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, Integer> dataPlanListMap = Map.of(
                "00101", SATELLITE_DATA_PLAN_METERED,
                "00103", SATELLITE_DATA_PLAN_UNMETERED);
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, dataPlanListMap, new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        int dataPlanForPlmn;
        dataPlanForPlmn = mSatelliteControllerUT.getSatelliteDataPlanForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_PLAN_METERED, dataPlanForPlmn);

        dataPlanForPlmn = mSatelliteControllerUT.getSatelliteDataPlanForPlmn(SUB_ID, "00103");
        assertEquals(SATELLITE_DATA_PLAN_UNMETERED, dataPlanForPlmn);
    }

    @Test
    public void testGetSatelliteDataPlanForPlmn_WithoutEntitlement() throws Exception {
        logd("testGetSatelliteDataPlanForPlmn_WithoutEntitlement");

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);

        List<String> entitlementPlmnList =
                Arrays.stream(new String[]{"00101", "00102", "00103", "00104"})
                        .toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, Integer> dataPlanListMap = new HashMap<>();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, dataPlanListMap, new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        int dataPlanForPlmn = mSatelliteControllerUT.getSatelliteDataPlanForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_PLAN_METERED, dataPlanForPlmn);
    }

    @Test
    public void testSupportedSatelliteServices_WithoutDataEntitlement_WithNoDataServiceWithConfig()
            throws Exception {
        logd("TestGetSupportedSatelliteServicesForPlmn_WithEntitlement");

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED);
        PersistableBundle carrierSupportedSatelliteServicesPerProvider =
                new PersistableBundle();
        List<String> carrierConfigPlmnList = List.of("00101", "00102", "00103");
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(0), new int[]{3, 6});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(1), new int[]{3, 6});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(2), new int[]{3, 6});
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        invokeCarrierConfigChanged();

        List<String> entitlementPlmnList =
                Arrays.stream(new String[]{"00101", "00102", "00103", "00104"})
                        .toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, List<Integer>> serviceTypeListMap = Map.of(
                "00101", List.of(SERVICE_TYPE_SMS),
                "00102", List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS),
                "00103", List.of());
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), serviceTypeListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        List<Integer> allowedServiceForPlmn;
        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00101");
        assertEquals(List.of(SERVICE_TYPE_SMS), allowedServiceForPlmn);

        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00102");
        assertEquals(List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS), allowedServiceForPlmn);

        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00103");
        assertEquals(List.of(SERVICE_TYPE_SMS, SERVICE_TYPE_MMS),
                allowedServiceForPlmn);
    }

    @Test
    public void testSupportedSatelliteServices_WithoutDataEntitlement_WithDataServiceConfig()
            throws Exception {
        logd("TestGetSupportedSatelliteServicesForPlmn_WithEntitlement");

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED);
        PersistableBundle carrierSupportedSatelliteServicesPerProvider =
                new PersistableBundle();
        List<String> carrierConfigPlmnList = List.of("00101", "00102", "00103");
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(0), new int[]{2, 3, 6});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(1), new int[]{2, 3, 6});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(2), new int[]{2, 3});
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        invokeCarrierConfigChanged();

        List<String> entitlementPlmnList =
                Arrays.stream(new String[]{"00101", "00102", "00103", "00104"})
                        .toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, List<Integer>> serviceTypeListMap = Map.of(
                "00101", List.of(SERVICE_TYPE_SMS),
                "00102", List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS),
                "00103", List.of());
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), serviceTypeListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        List<Integer> allowedServiceForPlmn;
        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00101");
        assertEquals(List.of(SERVICE_TYPE_SMS, SERVICE_TYPE_DATA, SERVICE_TYPE_MMS),
                allowedServiceForPlmn);

        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00102");
        assertEquals(List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS, SERVICE_TYPE_DATA,
                        SERVICE_TYPE_MMS),
                allowedServiceForPlmn);

        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00103");
        assertEquals(List.of(SERVICE_TYPE_DATA, SERVICE_TYPE_SMS),
                allowedServiceForPlmn);
    }

    @Test
    public void testSupportedSatelliteServices_WithoutDataEntitlement_NoMmsServiceWithConfig()
            throws Exception {
        logd("TestGetSupportedSatelliteServicesForPlmn_WithEntitlement");

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED);
        PersistableBundle carrierSupportedSatelliteServicesPerProvider =
                new PersistableBundle();
        List<String> carrierConfigPlmnList = List.of("00101", "00102", "00103");
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(0), new int[]{2, 3});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(1), new int[]{2, 3});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(2), new int[]{2, 3});
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        invokeCarrierConfigChanged();

        List<String> entitlementPlmnList =
                Arrays.stream(new String[]{"00101", "00102", "00103", "00104"})
                        .toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, List<Integer>> serviceTypeListMap = Map.of(
                "00101", List.of(SERVICE_TYPE_SMS),
                "00102", List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS),
                "00103", List.of());
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), serviceTypeListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        List<Integer> allowedServiceForPlmn;
        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00101");
        assertEquals(List.of(SERVICE_TYPE_SMS, SERVICE_TYPE_DATA), allowedServiceForPlmn);

        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00102");
        assertEquals(List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS, SERVICE_TYPE_DATA),
                allowedServiceForPlmn);

        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00103");
        assertEquals(List.of(SERVICE_TYPE_DATA, SERVICE_TYPE_SMS), allowedServiceForPlmn);
    }

    @Test
    public void testSupportedSatelliteServices_WithoutDataEntitlement_NonRestrictedMode()
            throws Exception {
        logd("TestGetSupportedSatelliteServicesForPlmn_WithEntitlement");

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);
        PersistableBundle carrierSupportedSatelliteServicesPerProvider =
                new PersistableBundle();
        List<String> carrierConfigPlmnList = List.of("00101", "00102", "00103");
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(0), new int[]{2, 3, 6});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(1), new int[]{2, 3, 6});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(2), new int[]{2, 3, 6});
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        invokeCarrierConfigChanged();

        List<String> entitlementPlmnList =
                Arrays.stream(new String[]{"00101", "00102", "00103", "00104"})
                        .toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, List<Integer>> serviceTypeListMap = Map.of(
                "00101", List.of(SERVICE_TYPE_SMS),
                "00102", List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS),
                "00103", List.of());
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), serviceTypeListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        List<Integer> allowedServiceForPlmn;
        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00101");
        assertEquals(List.of(SERVICE_TYPE_SMS), allowedServiceForPlmn);

        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00102");
        assertEquals(List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS),
                allowedServiceForPlmn);

        allowedServiceForPlmn = mSatelliteControllerUT
                .getSupportedSatelliteServicesForPlmn(SUB_ID, "00103");
        assertEquals(List.of(SERVICE_TYPE_DATA, SERVICE_TYPE_SMS, SERVICE_TYPE_MMS),
                allowedServiceForPlmn);
    }

    @Test
    public void testGetSupportedSatelliteServicesForPlmn_WithoutEntitlement() throws Exception {
        logd("TestGetSupportedSatelliteServicesForPlmn_WithoutAllowedServices");

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);

        List<String> entitlementPlmnList =
                Arrays.stream(new String[]{"00101", "00102", "00103", "00104"})
                        .toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, Integer> dataPlanListMap =  new HashMap<>();
        Map<String, List<Integer>> allowedServiceListMap = new HashMap<>();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, dataPlanListMap, allowedServiceListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        // Verify whether the carrier config plmn list is returned with conditions below
        // the config data plmn list : empty
        // the carrier config plmn list : exist with services {{2}}
        setConfigData(new ArrayList<>());
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        PersistableBundle carrierSupportedSatelliteServicesPerProvider =
                new PersistableBundle();
        List<String> carrierConfigPlmnList = List.of("00101");
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(0), new int[]{2, 3, 6});
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        invokeCarrierConfigChanged();

        List<Integer> servicesPerPlmn;
        servicesPerPlmn = mSatelliteControllerUT.getSupportedSatelliteServicesForPlmn(
                SUB_ID, "00101");
        assertEquals(Arrays.asList(SERVICE_TYPE_DATA, SERVICE_TYPE_SMS, SERVICE_TYPE_MMS).stream()
                .sorted().toList(), servicesPerPlmn.stream().sorted().toList());
    }

    @Test
    public void testGetSupportedSatelliteDataModeForPlmn_WithEntitlement() throws Exception {
        logd("testGetSupportedSatelliteDataModeForPlmn_WithEntitlement");

        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode, SATELLITE_DATA_SUPPORT_ALL);
        doReturn(SATELLITE_DATA_SUPPORT_ALL).when(mMockConfig).getSatelliteMaxAllowedDataMode();

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);

        // With Satellite entitlement support bool true with entitlement data service policy
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);

        List<String> entitlementPlmnList =
                Arrays.stream(new String[]{"00101", "00102", "00103", "00104"})
                        .toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, Integer> dataServicePolicyMap = Map.of(
                "00101", SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED,
                "00102", SATELLITE_DATA_SUPPORT_ALL
        );
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), new HashMap<>(),
                dataServicePolicyMap, new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        int dataSupportModeForPlmn;
        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED, dataSupportModeForPlmn);

        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, "00102");
        assertEquals(SATELLITE_DATA_SUPPORT_ALL, dataSupportModeForPlmn);

        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, "");
        assertEquals(SATELLITE_DATA_SUPPORT_ALL, dataSupportModeForPlmn);

        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, null);
        assertEquals(SATELLITE_DATA_SUPPORT_ALL, dataSupportModeForPlmn);

        // When satellite entitlement bool is false , validate the value is read from carrier
        // config, when data services is supported
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);
        setConfigData(new ArrayList<>());
        PersistableBundle carrierSupportedSatelliteServicesPerProvider =
                new PersistableBundle();
        List<String> carrierConfigPlmnList = List.of("00101");
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(0), new int[]{2, 3, 5});
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        mCarrierConfigBundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SATELLITE_DATA_SUPPORT_ALL);
        invokeCarrierConfigChanged();

        // satellite data service policy for plmn is as per carrier config set when
        // satellite entitlement boolean is false with satellite entitlement data available
        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_ALL, dataSupportModeForPlmn);

        // Empty data service policy map case, validate the value is read from carrier
        // config, when data services is supported
        dataServicePolicyMap = new HashMap<>();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, true,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), new HashMap<>(),
                dataServicePolicyMap, new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        mCarrierConfigBundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);
        // satellite data service policy is as per carrier config set when data entitlement
        // policy is empty
        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED, dataSupportModeForPlmn);
    }

    @Test
    public void testRegularMetricsDataReport() throws Exception {
        setSatelliteSubscriberTesting(false);
        doReturn(new int[]{SUB_ID, SUB_ID1}).when(mMockSubscriptionManagerService)
                .getActiveSubIdList(true);
        doReturn(mMockConfig).when(mMockConfigParser).getConfig();

        sendEventWaitForRegularMetricsReportHysteresisTimedOut();
        processAllMessages();

        verify(mMockControllerMetricsStats, times(1))
                .setIsProvisioned(anyInt(), anyBoolean(), anyBoolean(),
                        intThat(lastArg -> VALID_GLOBAL_CONNECT_TYPES.contains(lastArg)));
        verify(mMockCarrierRoamingSatelliteControllerStats, times(2))
                .reportIsDeviceEntitled(anyInt(), anyBoolean());
        verify(mMockControllerMetricsStats, times(2))
                .reportCurrentVersionOfCarrierRoamingSatelliteConfig(anyInt(), anyInt(),
                        intThat(lastArg -> VALID_GLOBAL_CONNECT_TYPES.contains(lastArg)));
        verify(mMockControllerMetricsStats, times(2))
                .reportCurrentMaxAllowedDataMode(anyInt(), anyInt(),
                        intThat(lastArg -> VALID_GLOBAL_CONNECT_TYPES.contains(lastArg)));

        verify(mMockAlarmManager, atLeast(1))
                .cancel(any(AlarmManager.OnAlarmListener.class));
        verify(mMockAlarmManager, atLeast(1))
                .setExact(eq(AlarmManager.ELAPSED_REALTIME_WAKEUP), anyLong(), anyString(),
                        any(Executor.class), any(WorkSource.class),
                        any(AlarmManager.OnAlarmListener.class));
    }

    @Test
    public void testGetSupportedSatelliteDataModeForPlmn_WithEntitlement_AllMaxAllowedDataMode()
            throws Exception {
        logd("testGetSupportedSatelliteDataModeForPlmn_WithEntitlement_AllMaxAllowedDataMode");

        replaceInstance(
                SatelliteController.class,
                "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT,
                new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(
                SatelliteController.class,
                "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT,
                overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);

        // With Satellite entitlement support bool true with entitlement data service policy map
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);

        List<String> entitlementPlmnList =
                Arrays.stream(new String[] {"00101", "00102", "00103", "00104"}).toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, Integer> dataServicePolicyMap =
                Map.of(
                        "00101", SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED,
                        "00102", SATELLITE_DATA_SUPPORT_ALL);
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(
                SUB_ID,
                false,
                entitlementPlmnList,
                barredPlmnList,
                new HashMap<>(),
                new HashMap<>(),
                dataServicePolicyMap,
                new HashMap<>(),
                new ArrayList<>(),
                mIIntegerConsumer);
        processAllMessages();

        // Cap maxAllowedDataMode to SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED
        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode,
                SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED);
        doReturn(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED)
                .when(mMockConfig)
                .getSatelliteMaxAllowedDataMode();

        int dataSupportModeForPlmn;
        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00102");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, null);
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        // Cap maxAllowedDataMode to SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED
        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode,
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);
        doReturn(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED)
                .when(mMockConfig)
                .getSatelliteMaxAllowedDataMode();

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00102");
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "");
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, null);
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED, dataSupportModeForPlmn);

        // Cap maxAllowedDataMode to SATELLITE_DATA_SUPPORT_ALL
        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode, SATELLITE_DATA_SUPPORT_ALL);
        doReturn(SATELLITE_DATA_SUPPORT_ALL).when(mMockConfig).getSatelliteMaxAllowedDataMode();

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00102");
        assertEquals(SATELLITE_DATA_SUPPORT_ALL, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "");
        assertEquals(SATELLITE_DATA_SUPPORT_ALL, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, null);
        assertEquals(SATELLITE_DATA_SUPPORT_ALL, dataSupportModeForPlmn);
    }

    @Test
    public void testGetSupportedSatelliteDataModeForPlmn_WithoutEntitlement() throws Exception {
        logd("testGetSupportedSatelliteDataModeForPlmn_WithoutEntitlement");

        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode, SATELLITE_DATA_SUPPORT_ALL);
        doReturn(SATELLITE_DATA_SUPPORT_ALL).when(mMockConfig).getSatelliteMaxAllowedDataMode();

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);

        List<String> entitlementPlmnList =
                Arrays.stream(new String[]{"00101", "00102", "00103", "00104"})
                        .toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, Integer> dataServicePolicyMap = new HashMap<>();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), new HashMap<>(),
                dataServicePolicyMap, new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        // when Available satellite services is not configured with data service
        mCarrierConfigBundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);
        int dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, "");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, null);
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        setConfigData(new ArrayList<>());
        PersistableBundle carrierSupportedSatelliteServicesPerProvider =
                new PersistableBundle();
        List<String> carrierConfigPlmnList = List.of("00101");
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(0), new int[]{2, 3, 5});
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        invokeCarrierConfigChanged();

        // when Available satellite services support data service
        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED, dataSupportModeForPlmn);

        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, "");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, null);
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);
    }

    @Test
    public void testGetSupportedSatelliteDataModeForPlmn_WithoutEntitlement_AllMaxAllowedDataMode()
            throws Exception {
        logd("testGetSupportedSatelliteDataModeForPlmn_WithoutEntitlement_AllMaxAllowedDataMode");

        replaceInstance(
                SatelliteController.class,
                "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT,
                new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(
                SatelliteController.class,
                "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT,
                overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);

        // Without entitlement
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);

        List<String> entitlementPlmnList =
                Arrays.stream(new String[] {"00101", "00102", "00103", "00104"}).toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, Integer> dataServicePolicyMap = new HashMap<>();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(
                SUB_ID,
                false,
                entitlementPlmnList,
                barredPlmnList,
                new HashMap<>(),
                new HashMap<>(),
                dataServicePolicyMap,
                new HashMap<>(),
                new ArrayList<>(),
                mIIntegerConsumer);
        processAllMessages();

        // when Available satellite services is not configured with data service
        mCarrierConfigBundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);
        int dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, null);
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        setConfigData(new ArrayList<>());
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        List<String> carrierConfigPlmnList = List.of("00101");
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                carrierConfigPlmnList.get(0), new int[] {2, 3, 5});
        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        invokeCarrierConfigChanged();

        // when Available satellite services support data service
        // And maxAllowedDataMode capped to SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED
        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode,
                SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED);
        doReturn(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED)
                .when(mMockConfig)
                .getSatelliteMaxAllowedDataMode();

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, null);
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        // when Available satellite services support data service
        // And maxAllowedDataMode capped to SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED
        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode,
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);
        doReturn(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED)
                .when(mMockConfig)
                .getSatelliteMaxAllowedDataMode();

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, null);
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        // when Available satellite services support data service
        // And maxAllowedDataMode capped to SATELLITE_DATA_SUPPORT_ALL
        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode, SATELLITE_DATA_SUPPORT_ALL);
        doReturn(SATELLITE_DATA_SUPPORT_ALL).when(mMockConfig).getSatelliteMaxAllowedDataMode();

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101");
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED, dataSupportModeForPlmn);

        dataSupportModeForPlmn =
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "");
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);

        dataSupportModeForPlmn = mSatelliteControllerUT
                .getSatelliteDataServicePolicyForPlmn(SUB_ID, null);
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, dataSupportModeForPlmn);
    }

    @Test
    public void testGetSatelliteDataServicePolicyForPlmn_CarrierOverride() throws Exception {
        logd("testGetSatelliteDataServicePolicyForPlmn_CarrierOverride");

        // Enable feature flag
        when(mFeatureFlags.satelliteDataSaverMode()).thenReturn(true);

        // Default setup: maxAllowedDataMode is ALL
        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode, SATELLITE_DATA_SUPPORT_ALL);
        doReturn(SATELLITE_DATA_SUPPORT_ALL).when(mMockConfig).getSatelliteMaxAllowedDataMode();

        replaceInstance(SatelliteController.class, "mMergedPlmnListPerCarrier",
                mSatelliteControllerUT, new ConcurrentHashMap<>());
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);

        // Setup PLMN policies:
        // "00101" -> RESTRICTED
        // "00102" -> BANDWIDTH_CONSTRAINED
        // "00103" -> ALL
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        List<String> entitlementPlmnList = List.of("00101", "00102", "00103");
        Map<String, Integer> dataServicePolicyMap = Map.of(
                "00101", SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED,
                "00102", SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED,
                "00103", SATELLITE_DATA_SUPPORT_ALL);
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, new ArrayList<>(), new HashMap<>(), new HashMap<>(),
                dataServicePolicyMap, new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        // 1. Without overrides, should return original PLMN policies
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED,
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101"));
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED,
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00102"));
        assertEquals(SATELLITE_DATA_SUPPORT_ALL,
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00103"));

        // 2. Override as unconstrained (ALL)
        // - "00101" (RESTRICTED) must NOT be overridden
        // - "00102" (BANDWIDTH_CONSTRAINED) should be overridden to ALL
        // - "00103" (ALL) remains ALL
        mCarrierConfigBundle.putBoolean(KEY_OVERRIDE_SATELLITE_AS_UNCONSTRAINED_BOOL, true);
        invokeCarrierConfigChanged();
        assertEquals(SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED,
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00101"));
        assertEquals(SATELLITE_DATA_SUPPORT_ALL,
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00102"));
        assertEquals(SATELLITE_DATA_SUPPORT_ALL,
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00103"));

        // 3. Capping check: maxAllowedDataMode is BANDWIDTH_CONSTRAINED, override as
        // unconstrained (ALL) for "00102" should be capped to BANDWIDTH_CONSTRAINED
        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode,
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);
        doReturn(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED)
                .when(mMockConfig)
                .getSatelliteMaxAllowedDataMode();
        mCarrierConfigBundle.putBoolean(KEY_OVERRIDE_SATELLITE_AS_UNCONSTRAINED_BOOL, true);
        invokeCarrierConfigChanged();
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED,
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00102"));

        // Reset maxAllowedDataMode to ALL
        mContextFixture.putIntResource(
                com.android.internal.R.integer.max_allowed_data_mode, SATELLITE_DATA_SUPPORT_ALL);
        doReturn(SATELLITE_DATA_SUPPORT_ALL).when(mMockConfig).getSatelliteMaxAllowedDataMode();

        // 4. Disable feature flag, overrides should not apply
        when(mFeatureFlags.satelliteDataSaverMode()).thenReturn(false);
        mCarrierConfigBundle.putBoolean(KEY_OVERRIDE_SATELLITE_AS_UNCONSTRAINED_BOOL, true);
        invokeCarrierConfigChanged();
        assertEquals(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED,
                mSatelliteControllerUT.getSatelliteDataServicePolicyForPlmn(SUB_ID, "00102"));
    }

    @Test
    public void testGetSupportedServicesOnCarrierRoamingNtn_unsupportedSatelliteViaCarrier() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, false);
        invokeCarrierConfigChanged();
        int[] services = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(SUB_ID);
        assertEquals(0, services.length);
    }

    @Test
    public void testGetSupportedServicesOnCarrierRoamingNtn_entitlementDataSource()
            throws Exception {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        invokeCarrierConfigChanged();

        List<String> entitlementPlmnList = Arrays.stream(
                new String[]{"00101", "00102", "00103", "00104"}).toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, List<Integer>> serviceTypeListMap = Map.of("00101",
                List.of(NetworkRegistrationInfo.SERVICE_TYPE_DATA,
                        NetworkRegistrationInfo.SERVICE_TYPE_SMS), "00102",
                List.of(NetworkRegistrationInfo.SERVICE_TYPE_VOICE,
                        NetworkRegistrationInfo.SERVICE_TYPE_SMS), "00103",
                List.of(NetworkRegistrationInfo.SERVICE_TYPE_DATA,
                        NetworkRegistrationInfo.SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS));
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), serviceTypeListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        int[] expectedServices = new int[]{NetworkRegistrationInfo.SERVICE_TYPE_DATA,
                NetworkRegistrationInfo.SERVICE_TYPE_VOICE,
                NetworkRegistrationInfo.SERVICE_TYPE_SMS};
        int[] supportedServices = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(
                SUB_ID);
        Arrays.sort(expectedServices);
        Arrays.sort(supportedServices);
        assertArrayEquals(expectedServices, supportedServices);
    }

    @Test
    public void testGetSupportedServicesOnCarrierRoamingNtn_configUpdaterDataSource() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        setConfigData(Arrays.asList("00101", "00102", "31024"));
        invokeCarrierConfigChanged();

        int[] expectedServices = new int[]{NetworkRegistrationInfo.SERVICE_TYPE_SMS,
                NetworkRegistrationInfo.SERVICE_TYPE_VOICE,
                NetworkRegistrationInfo.SERVICE_TYPE_EMERGENCY};
        int[] supportedServices = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(
                SUB_ID);
        Arrays.sort(expectedServices);
        Arrays.sort(supportedServices);
        assertArrayEquals(expectedServices, supportedServices);
    }

    @Test
    public void testGetSupportedServicesOnCarrierRoamingNtn_carrierConfigDataSource() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        setCarrierConfigDataPlmnList(Arrays.asList("00101", "00102", "00104"));
        invokeCarrierConfigChanged();

        int[] expectedServices = new int[]{NetworkRegistrationInfo.SERVICE_TYPE_DATA,
                NetworkRegistrationInfo.SERVICE_TYPE_VOICE,
                NetworkRegistrationInfo.SERVICE_TYPE_SMS};
        int[] supportedServices = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(
                SUB_ID);
        Arrays.sort(expectedServices);
        Arrays.sort(supportedServices);
        assertArrayEquals(expectedServices, supportedServices);
    }

    @Test
    public void testGetSupportedServicesOnCarrierRoamingNtn_defaultCarrierConfigDataSource() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        int[] defaultServices = {NetworkRegistrationInfo.SERVICE_TYPE_SMS,
                NetworkRegistrationInfo.SERVICE_TYPE_MMS};
        mCarrierConfigBundle.putIntArray(
                CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_DEFAULT_SERVICES_INT_ARRAY,
                defaultServices);
        invokeCarrierConfigChanged();

        int[] supportedServices = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(
                SUB_ID);
        assertArrayEquals(defaultServices, supportedServices);
    }

    @Test
    public void testGetSupportedServicesOnCarrierRoamingNtn_noDataSource() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        invokeCarrierConfigChanged();

        int[] supportedServices = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(
                SUB_ID);
        assertEquals(0, supportedServices.length);
    }

    @Test
    public void testNotifyCarrierRoamingNtnAvailableServicesChanged_noServices() throws Exception {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putIntArray(
                CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_DEFAULT_SERVICES_INT_ARRAY,
                new int[]{});
        invokeCarrierConfigChanged();
        List<String> entitlementPlmnList = Arrays.stream(
                new String[]{"00101", "00102", "00103", "00104"}).toList();
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, new ArrayList<>(), new HashMap<>(),
                new HashMap<>() /*serviceTypeListMap*/, new HashMap<>(), new HashMap<>(),
                new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        verify(mPhone, times(2)).notifyCarrierRoamingNtnAvailableServicesChanged(
                (int[]) ArgumentMatchers.any());
    }

    @Test
    public void testNotifyCarrierRoamingNtnAvailableServicesChanged() throws Exception {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        invokeCarrierConfigChanged();

        List<String> entitlementPlmnList = Arrays.stream(
                new String[]{"00101", "00102", "00103", "00104"}).toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, List<Integer>> serviceTypeListMap = Map.of("00101",
                List.of(SERVICE_TYPE_DATA, SERVICE_TYPE_SMS), "00102",
                List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS), "00103",
                List.of(SERVICE_TYPE_DATA, SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS));
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), serviceTypeListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        int[] expectedServices = new int[]{1, 2, 3};
        int[] supportedServices = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(
                SUB_ID);
        assertArrayEquals(expectedServices, supportedServices);
        verify(mPhone, times(2)).notifyCarrierRoamingNtnAvailableServicesChanged(
                (int[]) ArgumentMatchers.any());
    }

    @Test
    public void testNotifyCarrierRoamingNtnAvailableServicesChange_duplicateUpdates()
            throws Exception {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        invokeCarrierConfigChanged();

        List<String> entitlementPlmnList = Arrays.stream(
                new String[]{"00101", "00102", "00103", "00104"}).toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, List<Integer>> serviceTypeListMap = Map.of("00101",
                List.of(SERVICE_TYPE_DATA, SERVICE_TYPE_SMS), "00102",
                List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS), "00103",
                List.of(SERVICE_TYPE_DATA, SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS));
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), serviceTypeListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        int[] expectedServices = new int[]{1, 2, 3};
        int[] supportedServices = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(
                SUB_ID);
        assertArrayEquals(expectedServices, supportedServices);
        verify(mPhone, times(2)).notifyCarrierRoamingNtnAvailableServicesChanged(
                (int[]) ArgumentMatchers.any());

        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), serviceTypeListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        // There is no change in services between 2 calls, so notify should not invoke again.
        supportedServices = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(SUB_ID);
        assertArrayEquals(expectedServices, supportedServices);
        verify(mPhone, times(2)).notifyCarrierRoamingNtnAvailableServicesChanged(
                (int[]) ArgumentMatchers.any());
    }

    @Test
    public void testNotifyCarrierRoamingNtnAvailableServicesChange_multipleUpdates()
            throws Exception {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        List<String> overlayConfigPlmnList = new ArrayList<>();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, overlayConfigPlmnList);
        mCarrierConfigBundle.putBoolean(
                KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        invokeCarrierConfigChanged();

        List<String> entitlementPlmnList = Arrays.stream(
                new String[]{"00101", "00102", "00103", "00104"}).toList();
        List<String> barredPlmnList = new ArrayList<>();
        Map<String, List<Integer>> serviceTypeListMap = Map.of("00101",
                List.of(SERVICE_TYPE_DATA, SERVICE_TYPE_SMS), "00102",
                List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS), "00103",
                List.of(SERVICE_TYPE_DATA, SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS));
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), serviceTypeListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        int[] expectedServices = new int[]{1, 2, 3};
        int[] supportedServices = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(
                SUB_ID);
        assertArrayEquals(expectedServices, supportedServices);
        verify(mPhone, times(2)).notifyCarrierRoamingNtnAvailableServicesChanged(
                (int[]) ArgumentMatchers.any());

        serviceTypeListMap = Map.of("00101", List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS), "00102",
                List.of(SERVICE_TYPE_SMS), "00103", List.of(SERVICE_TYPE_VOICE, SERVICE_TYPE_SMS));
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, false,
                entitlementPlmnList, barredPlmnList, new HashMap<>(), serviceTypeListMap,
                new HashMap<>(), new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        expectedServices = new int[]{1, 3};
        supportedServices = mSatelliteControllerUT.getSupportedServicesOnCarrierRoamingNtn(SUB_ID);
        assertArrayEquals(expectedServices, supportedServices);
        // 2 times notify called due to previous and current changes
        verify(mPhone, times(3)).notifyCarrierRoamingNtnAvailableServicesChanged(
                (int[]) ArgumentMatchers.any());
    }

    @Test
    public void testGetPhoneNumberBasedCarrier() throws Exception {
        assertEquals("", mSatelliteControllerUT.getPhoneNumberBasedCarrier(-1));

        int carrierId_subID = 0;
        SubscriptionInfoInternal subInfoInternal =
                new SubscriptionInfoInternal.Builder().setCarrierId(
                        carrierId_subID).setImsi("").setIccId(mIccId).build();
        doReturn(subInfoInternal).when(mMockSubscriptionManagerService)
                .getSubscriptionInfoInternal(eq(SUB_ID));

        // subscriptionManager is null
        Field field = SatelliteController.class.getDeclaredField("mInjectSubscriptionManager");
        field.setAccessible(true);
        field.set(mSatelliteControllerUT, null);
        assertEquals("", mSatelliteControllerUT.getPhoneNumberBasedCarrier(SUB_ID));

        // phoneNumber is empty
        field.set(mSatelliteControllerUT, mSubscriptionManager);
        doReturn("").when(mSubscriptionManager).getLastKnownPhoneNumber(eq(SUB_ID));
        assertEquals("", mSatelliteControllerUT.getPhoneNumberBasedCarrier(SUB_ID));

        // IMSI is empty
        doReturn(mMsisdn).when(mSubscriptionManager).getLastKnownPhoneNumber(eq(SUB_ID));
        assertEquals("", mSatelliteControllerUT.getPhoneNumberBasedCarrier(SUB_ID));

        // IMSI length is less than 6
        subInfoInternal = new SubscriptionInfoInternal.Builder().setCarrierId(
                carrierId_subID).setImsi("12345").setIccId(mIccId).build();
        doReturn(subInfoInternal).when(mMockSubscriptionManagerService)
                .getSubscriptionInfoInternal(eq(SUB_ID));
        assertEquals("", mSatelliteControllerUT.getPhoneNumberBasedCarrier(SUB_ID));

        subInfoInternal = new SubscriptionInfoInternal.Builder().setCarrierId(
                carrierId_subID).setImsi(mImsi).setIccId(mIccId).build();
        doReturn(subInfoInternal).when(mMockSubscriptionManagerService)
                .getSubscriptionInfoInternal(eq(SUB_ID));
        String expectedResult = "123456" + "0987654321";
        assertEquals(expectedResult, mSatelliteControllerUT.getPhoneNumberBasedCarrier(SUB_ID));
    }

    @Test
    public void testEvaluateCarrierRoamingNtnEligibilityChange_inSatelliteMode() {
        mSatelliteControllerUT.isSatelliteEnabledOrBeingEnabled = true;
        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.isSatelliteAllowedCallback = null;
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        sendCmdEvaluateCarrierRoamingNtnEligibilityChange();
        processAllMessages();
        verify(mPhone, times(0)).notifyCarrierRoamingNtnEligibleStateChanged(anyBoolean());
    }

    @Test
    public void testExitOutOfP2pSessionIfSatelliteIsNotAllowed() throws Exception {
        when(mFeatureFlags.satelliteExitP2pSessionOutsideGeofence()).thenReturn(true);

        // Enable satellite P2P session
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestIsSatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        setUpResponseForRequestSatelliteEnabled(true, false, false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestSatelliteEnabled(true, false, false, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));
        verifySatelliteEnabled(true, SATELLITE_RESULT_SUCCESS);

        ArgumentCaptor<SatelliteModemEnableRequestAttributes> enableSatelliteRequest =
                ArgumentCaptor.forClass(SatelliteModemEnableRequestAttributes.class);
        ArgumentCaptor<Message> enableSatelliteResponse = ArgumentCaptor.forClass(Message.class);

        reset(mMockSatelliteModemInterface);
        doReturn(true).when(mMockSatelliteModemInterface).isSatelliteServiceSupported();
        // Set access allowed to false
        final int carrierSubId = SUB_ID;
        final int oemSubId = SUB_ID1;
        setSatelliteSubscriberTesting(false);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo), k -> new ArrayList<>())
                .add(testSubscriptionInfo);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo2), k -> new ArrayList<>())
                .add(testSubscriptionInfo2);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID1);
        mSatelliteControllerUT.handleSatelliteAccessAllowedStateChanged(false);
        processAllMessages();
        verify(mMockSatelliteModemInterface).requestSatelliteEnabled(
                enableSatelliteRequest.capture(), enableSatelliteResponse.capture());

        // Disable satellite request is sent to modem
        SatelliteModemEnableRequestAttributes request = enableSatelliteRequest.getValue();
        assertFalse(request.isEnabled());
        assertFalse(request.isForDemoMode());
        assertFalse(request.isForEmergencyMode());
        // OEM satellite subscription should be selected as current location is not supported
        assertEquals(oemSubId, mSatelliteControllerUT.getSelectedSatelliteSubId());

        // As current location is allowed, carrier subscription should be selected
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.handleSatelliteAccessAllowedStateChanged(true);
        processAllMessages();
        assertEquals(carrierSubId, mSatelliteControllerUT.getSelectedSatelliteSubId());

        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT, 1);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        int[] supportedServices2 = {2};
        int[] supportedServices3 = {1, 3};
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00102", supportedServices2);
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00103", supportedServices3);
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        processAllMessages();

        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
    }

    @Test
    public void testIsSatelliteAvailableAtCurrentLocation() throws Exception {
        SubscriptionInfo ntnOnlySubscriptionInfo = new SubscriptionInfo.Builder()
                .setOnlyNonTerrestrialNetwork(true)
                .build();
        final int carrierId = 1001;
        SubscriptionInfo esosSubscriptionInfo = new SubscriptionInfo.Builder()
                .setSatelliteESOSSupported(true)
                .setCarrierId(carrierId)
                .build();
        Field currentLocationTagIdsField = SatelliteController.class.getDeclaredField(
                "mCurrentLocationTagIds");
        currentLocationTagIdsField.setAccessible(true);
        Field currentLocationCarrierIdsField = SatelliteController.class.getDeclaredField(
                "mCurrentLocationCarrierIds");
        currentLocationCarrierIdsField.setAccessible(true);

        // Null subscription info
        assertFalse(mSatelliteControllerUT.isSatelliteAvailableAtCurrentLocation(null));

        // Satellite is not allowed
        mSatelliteControllerUT.setIsSatelliteAllowedState(false);
        assertFalse(mSatelliteControllerUT.isSatelliteAvailableAtCurrentLocation(
                ntnOnlySubscriptionInfo));
        assertFalse(mSatelliteControllerUT.isSatelliteAvailableAtCurrentLocation(
                esosSubscriptionInfo));

        // Satellite is allowed
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        assertTrue(mSatelliteControllerUT.isSatelliteAvailableAtCurrentLocation(
                ntnOnlySubscriptionInfo));

        // Carrier id is allowed at current location
        currentLocationCarrierIdsField.set(mSatelliteControllerUT, Arrays.asList(carrierId));
        assertTrue(mSatelliteControllerUT.isSatelliteAvailableAtCurrentLocation(
                esosSubscriptionInfo));

        // Make current location carrier IDs an empty list
        currentLocationCarrierIdsField.set(mSatelliteControllerUT, new ArrayList<>());

        // Both config_verizon_satellite_enabled_tagids and satellite_access_config_file
        // are not configured
        assertTrue(mSatelliteControllerUT.isSatelliteAvailableAtCurrentLocation(
                esosSubscriptionInfo));

        // config_verizon_satellite_enabled_tagids is not configured whereas
        // satellite_access_config_file is configured
        Resources mockResources = mContext.getResources();
        doReturn("test_satellite_access_config_file").when(mockResources).getString(
                eq(com.android.internal.R.string.satellite_access_config_file));
        assertFalse(mSatelliteControllerUT.isSatelliteAvailableAtCurrentLocation(
                esosSubscriptionInfo));

        // Both config_verizon_satellite_enabled_tagids and satellite_access_config_file
        // are configured, but mCurrentLocationTagIds is empty
        mContextFixture.putIntArrayResource(
                R.array.config_verizon_satellite_enabled_tagids,
                new int[]{1001});
        assertFalse(mSatelliteControllerUT.isSatelliteAvailableAtCurrentLocation(
                esosSubscriptionInfo));

        // Both config_verizon_satellite_enabled_tagids and satellite_access_config_file
        // are configured, and mCurrentLocationTagIds contains the carrier tag id
        currentLocationTagIdsField.set(mSatelliteControllerUT, Arrays.asList(1001));
        assertTrue(mSatelliteControllerUT.isSatelliteAvailableAtCurrentLocation(
                esosSubscriptionInfo));
    }

    public void testNotifyNtnEligibilityLocationServiceStatusChanged() {
        // Enable CarrierRoamingNtn
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_should_notify_availability, true);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mSatelliteControllerUT.setIsSatelliteSupported(true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        mCarrierConfigBundle.putInt(
                KEY_CARRIER_SUPPORTED_SATELLITE_NOTIFICATION_HYSTERESIS_SEC_INT, 1 * 60);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        int[] supportedServices2 = {2};
        int[] supportedServices3 = {1, 3};
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00102", supportedServices2);
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00103", supportedServices3);
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.isSatelliteAllowedCallback = null;
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        processAllMessages();
        clearInvocations(mPhone);

        doReturn(LocationManager.MODE_CHANGED_ACTION).when(mMockLocationIntent).getAction();

        // Location service off
        mSatelliteControllerUT.setLocationServiceEnabled(false);
        BroadcastReceiver receiver = mSatelliteControllerUT.getLocationReceiver();
        receiver.onReceive(mContext, mMockLocationIntent);

        processAllMessages();

        verify(mPhone, times(1)).notifyCarrierRoamingNtnEligibleStateChanged(eq(false));
        clearInvocations(mPhone);

        // Location service off
        mSatelliteControllerUT.setLocationServiceEnabled(true);
        receiver.onReceive(mContext, mMockLocationIntent);

        processAllMessages();

        verify(mPhone, times(1)).notifyCarrierRoamingNtnEligibleStateChanged(eq(true));
    }

    @Test
    public void testGetSatelliteEnabledForCarrier() {
        reset(mPhone);
        sendCmdGetSatelliteEnabledForCarrier(mPhone);
        processAllMessages();
        verify(mPhone, times(1)).isSatelliteEnabledForCarrier(anyInt(), any());
        reset(mPhone);

        sendEventGetSatelliteEnabledForCarrierDone(mPhone.getSubId(), false,
                new SatelliteException(SATELLITE_RESULT_ERROR));
        processAllMessages();
        assertFalse(mSatelliteControllerUT.isSatelliteEnabledForCarrierAtModem(mPhone.getSubId()));

        sendEventGetSatelliteEnabledForCarrierDone(mPhone.getSubId(), true, null);
        processAllMessages();
        assertTrue(mSatelliteControllerUT.isSatelliteEnabledForCarrierAtModem(mPhone.getSubId()));

        sendEventGetSatelliteEnabledForCarrierDone(mPhone.getSubId(), false, null);
        processAllMessages();
        assertFalse(mSatelliteControllerUT.isSatelliteEnabledForCarrierAtModem(mPhone.getSubId()));
    }

    @Test
    public void testSelectBindingSatelliteSubscription_satelliteIsBeingEnabled_satelliteSubIdNotSelectedYet()
            throws Exception {
        mSatelliteControllerUT.setSelectedSatelliteSubId(
                SubscriptionManager.INVALID_SUBSCRIPTION_ID);
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);
        setUpResponseForRequestSatelliteEnabled(true, false, true, SATELLITE_RESULT_SUCCESS);

        assertEquals(
                SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                mSatelliteControllerUT.getSelectedSatelliteSubId());

        final int oemSubId = SUB_ID1;
        setSatelliteSubscriberTesting(false);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo), k -> new ArrayList<>())
                .add(testSubscriptionInfo);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo2), k -> new ArrayList<>())
                .add(testSubscriptionInfo2);

        mSatelliteControllerUT.requestSatelliteEnabled(true, false, true, mIIntegerConsumer);
        processAllMessages();

        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));

        // OEM subscription should be selected as satellite is not allowed
        assertEquals(oemSubId, mSatelliteControllerUT.getSelectedSatelliteSubId());
    }

    @Test
    public void testSelectBindingSatelliteSubscription_satelliteSubIdNotSelectedYetWhenEnableSatellite()
            throws Exception {
        mSatelliteControllerUT.setSelectedSatelliteSubId(
                SubscriptionManager.INVALID_SUBSCRIPTION_ID);
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);
        setUpResponseForRequestSatelliteEnabled(true, false, true, SATELLITE_RESULT_SUCCESS);

        assertEquals(
                SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                mSatelliteControllerUT.getSelectedSatelliteSubId());

        final int oemSubId = SUB_ID1;
        setSatelliteSubscriberTesting(false);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo), k -> new ArrayList<>())
                .add(testSubscriptionInfo);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo2), k -> new ArrayList<>())
                .add(testSubscriptionInfo2);

        mSatelliteControllerUT.requestSatelliteEnabled(true, false, true, mIIntegerConsumer);
        processAllMessages();

        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));

        // Select binding satellite subscription should be triggered since no satellite sub ID is
        // selected yet. As OEM subscription should be selected as satellite is not allowed.
        assertEquals(oemSubId, mSatelliteControllerUT.getSelectedSatelliteSubId());
    }

    @Test
    public void testSelectBindingSatelliteSubscription_satelliteSubIdAlreadySelectedWhenEnableSatellite()
            throws Exception {
        final int carrierSubId = SUB_ID;
        final int oemSubId = SUB_ID1;
        setSatelliteSubscriberTesting(false);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo), k -> new ArrayList<>())
                .add(testSubscriptionInfo);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo2), k -> new ArrayList<>())
                .add(testSubscriptionInfo2);

        // Make sure satellite is allowed
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);

        // Make sure carrier subscription is allowed
        mContextFixture.putIntArrayResource(
                R.array.config_verizon_satellite_enabled_tagids,
                new int[]{1001});
        Field currentLocationTagIdsField = SatelliteController.class.getDeclaredField(
                "mCurrentLocationTagIds");
        currentLocationTagIdsField.setAccessible(true);
        currentLocationTagIdsField.set(mSatelliteControllerUT, Arrays.asList(1001));

        // Explicitly select OEM sub ID as satellite sub ID
        mSatelliteControllerUT.setSelectedSatelliteSubId(oemSubId);
        setUpResponseForRequestIsSatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        verifySatelliteSupported(true, SATELLITE_RESULT_SUCCESS);
        setProvisionedState(true);
        processAllMessages();
        verifySatelliteProvisioned(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.setSatelliteSessionController(mMockSatelliteSessionController);
        setUpResponseForRequestSatelliteEnabled(true, false, true, SATELLITE_RESULT_SUCCESS);

        assertEquals(oemSubId, mSatelliteControllerUT.getSelectedSatelliteSubId());

        mSatelliteControllerUT.requestSatelliteEnabled(true, false, true, mIIntegerConsumer);
        processAllMessages();

        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));

        // Since satellite is being enabled, select binding satellite subscription should
        // be skipped
        assertEquals(oemSubId, mSatelliteControllerUT.getSelectedSatelliteSubId());
    }

    @Test
    public void testSelectBindingSatelliteSubscription_satelliteAccessConfigurationChanged()
            throws Exception {
        final int carrierSubId = SUB_ID;
        final int oemSubId = SUB_ID1;
        setSatelliteSubscriberTesting(false);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo), k -> new ArrayList<>())
                .add(testSubscriptionInfo);
        mSatelliteControllerUT.subsInfoListPerPriority().computeIfAbsent(
                        getKeyPriority(testSubscriptionInfo2), k -> new ArrayList<>())
                .add(testSubscriptionInfo2);

        // Make sure satellite is allowed
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);

        // Make sure carrier subscription is allowed
        mContextFixture.putIntArrayResource(
                R.array.config_verizon_satellite_enabled_tagids,
                new int[]{1001});
        when(mContext.getResources()).thenReturn(mResources);
        when(mResources.getIntArray(
                R.array.config_verizon_satellite_enabled_tagids)).thenReturn(new int[]{1001});

        // Make sure carrier and OEM sub IDs are provisioned
        final String carrierSubscriberId = mSubscriberId;
        final String oemSubscriberId = mSubscriberId2;
        Field provisionedSubscriberIdField = SatelliteController.class.getDeclaredField(
                "mProvisionedSubscriberId");
        provisionedSubscriberIdField.setAccessible(true);
        ConcurrentHashMap<String, Boolean> testProvisionedSubscriberId = new ConcurrentHashMap<>();
        testProvisionedSubscriberId.put(carrierSubscriberId, true);
        testProvisionedSubscriberId.put(oemSubscriberId, true);
        provisionedSubscriberIdField.set(mSatelliteControllerUT, testProvisionedSubscriberId);

        // Explicitly select OEM sub ID as satellite sub ID
        mSatelliteControllerUT.setSelectedSatelliteSubId(oemSubId);
        assertEquals(oemSubId, mSatelliteControllerUT.getSelectedSatelliteSubId());

        // Trigger satellite access configuration changed event
        List<Integer> tagIds = Arrays.asList(1001, 10002);
        SatelliteAccessConfiguration satelliteAccessConfiguration =
                new SatelliteAccessConfiguration(new ArrayList<>(), tagIds);
        mSatelliteControllerUT.sendSatelliteAccessConfigurationChangedEvent(
                satelliteAccessConfiguration);
        processAllMessages();

        // Carrier subscription should be selected as binding satellite subscription
        assertEquals(carrierSubId, mSatelliteControllerUT.getSelectedSatelliteSubId());
    }

    @Test
    public void testNotification_isAuthenticationRequired() throws Exception {
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_should_notify_availability, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        invokeCarrierConfigChanged();

        ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(
                Notification.class);

        // Check sending a system notification when the satellite is connected
        NetworkRegistrationInfo nri = new NetworkRegistrationInfo.Builder()
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(nri));
        doReturn(true).when(mServiceState).isUsingNonTerrestrialNetwork();
        sendServiceStateChangedEvent();
        processAllMessages();
        verify(mMockNotificationManager, times(1)).notifyAsUser(
                anyString(), anyInt(), notificationCaptor.capture(), any());

        // Check authentication required is set to true for actions in the notification
        Notification notification = notificationCaptor.getValue();
        for (Notification.Action action : notification.actions) {
            assertTrue(action.isAuthenticationRequired());
        }
    }

    @Test
    public void testNotificationInteraction_openMessageButton_defaultSmsNull() throws Exception {
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_should_notify_availability, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        invokeCarrierConfigChanged();

        NetworkRegistrationInfo nri = new NetworkRegistrationInfo.Builder()
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(nri));
        doReturn(true).when(mServiceState).isUsingNonTerrestrialNetwork();
        sendServiceStateChangedEvent();
        processAllMessages();

        ArgumentCaptor<BroadcastReceiver> receiverCaptor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        ArgumentCaptor<IntentFilter> filterCaptor =
                ArgumentCaptor.forClass(IntentFilter.class);
        verify(mContext, atLeastOnce()).registerReceiver(receiverCaptor.capture(),
                filterCaptor.capture(), anyInt());

        BroadcastReceiver notificationReceiver = null;
        List<BroadcastReceiver> receivers = receiverCaptor.getAllValues();
        List<IntentFilter> filters = filterCaptor.getAllValues();
        for (int i = 0; i < filters.size(); i++) {
            if (filters.get(i).hasAction(SatelliteController.OPEN_MESSAGE_BUTTON)) {
                notificationReceiver = receivers.get(i);
                break;
            }
        }
        assertNotNull(notificationReceiver);

        Intent openMessageIntent = new Intent(SatelliteController.OPEN_MESSAGE_BUTTON);
        notificationReceiver.onReceive(mContext, openMessageIntent);

        ArgumentCaptor<Intent> intentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext).startActivity(intentCaptor.capture());
        Intent launchedIntent = intentCaptor.getValue();
        assertEquals(Intent.ACTION_VIEW, launchedIntent.getAction());
        assertEquals(Uri.parse("sms:"), launchedIntent.getData());
        assertTrue((launchedIntent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        verify(mMockNotificationManager).cancelAsUser(eq(SatelliteController.NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID), any());
        verify(mMockStatusBarManager).collapsePanels();
        assertTrue(mSharedPreferences.getBoolean(SATELLITE_SYSTEM_NOTIFICATION_DONE_KEY, false));
    }

    @Test
    public void testNotificationInteraction_howItWorksButton() throws Exception {
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_should_notify_availability, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        invokeCarrierConfigChanged();

        NetworkRegistrationInfo nri = new NetworkRegistrationInfo.Builder()
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoList()).thenReturn(List.of(nri));
        doReturn(true).when(mServiceState).isUsingNonTerrestrialNetwork();
        sendServiceStateChangedEvent();
        processAllMessages();

        ArgumentCaptor<BroadcastReceiver> receiverCaptor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        ArgumentCaptor<IntentFilter> filterCaptor =
                ArgumentCaptor.forClass(IntentFilter.class);
        verify(mContext, atLeastOnce()).registerReceiver(receiverCaptor.capture(),
                filterCaptor.capture(), anyInt());

        BroadcastReceiver notificationReceiver = null;
        List<BroadcastReceiver> receivers = receiverCaptor.getAllValues();
        List<IntentFilter> filters = filterCaptor.getAllValues();
        for (int i = 0; i < filters.size(); i++) {
            if (filters.get(i).hasAction(SatelliteController.HOW_IT_WORKS_BUTTON)) {
                notificationReceiver = receivers.get(i);
                break;
            }
        }
        assertNotNull(notificationReceiver);

        Intent howItWorksIntent = new Intent(SatelliteController.HOW_IT_WORKS_BUTTON);
        howItWorksIntent.putExtra("SUBID", SUB_ID);
        notificationReceiver.onReceive(mContext, howItWorksIntent);

        ArgumentCaptor<Intent> intentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext).startActivity(intentCaptor.capture());
        Intent launchedIntent = intentCaptor.getValue();
        assertEquals(Settings.ACTION_SATELLITE_SETTING, launchedIntent.getAction());
        assertEquals(SUB_ID, launchedIntent.getIntExtra("sub_id", -1));
        assertTrue((launchedIntent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        verify(mMockNotificationManager).cancelAsUser(eq(SatelliteController.NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID), any());
        verify(mMockStatusBarManager).collapsePanels();
        assertTrue(mSharedPreferences.getBoolean(SATELLITE_SYSTEM_NOTIFICATION_DONE_KEY, false));
    }

    @Test
    public void testConnectTypeMetrics() {
        // Case 1: KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is false.
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                false);
        invokeCarrierConfigChanged();
        assertEquals("getSupportedConnectTypeMetrics should return UNKNOWN.",
                SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_UNKNOWN,
                mSatelliteControllerUT.getSupportedConnectTypeMetrics(SUB_ID));

        // Case 2: KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is false, type AUTOMATIC.
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                false);
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        invokeCarrierConfigChanged();
        assertEquals("getSupportedConnectTypeMetrics should return UNKNOWN.",
                SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_UNKNOWN,
                mSatelliteControllerUT.getSupportedConnectTypeMetrics(SUB_ID));
        assertEquals("getSupportedConnectTypeMetrics should return UNKNOWN.",
                SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_UNKNOWN,
                mSatelliteControllerUT.getSessionConnectTypeMetrics(SUB_ID));

        // Case 3: KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is false, type MANUAL
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                false);
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        invokeCarrierConfigChanged();
        assertEquals("getSupportedConnectTypeMetrics should return UNKNOWN.",
                SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_UNKNOWN,
                mSatelliteControllerUT.getSupportedConnectTypeMetrics(SUB_ID));
        assertEquals("getSupportedConnectTypeMetrics should return UNKNOWN.",
                SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_UNKNOWN,
                mSatelliteControllerUT.getSessionConnectTypeMetrics(SUB_ID));

        // Case 4: KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is false, type HYBRID
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                false);
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        invokeCarrierConfigChanged();
        assertEquals("getSupportedConnectTypeMetrics should return UNKNOWN.",
                SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_UNKNOWN,
                mSatelliteControllerUT.getSupportedConnectTypeMetrics(SUB_ID));
        assertEquals("getSupportedConnectTypeMetrics should return UNKNOWN.",
                SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_UNKNOWN,
                mSatelliteControllerUT.getSessionConnectTypeMetrics(SUB_ID));

        // Case 5 KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is true, type AUTOMATIC.
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        invokeCarrierConfigChanged();
        assertEquals("getSupportedConnectTypeMetrics should return AUTOMATIC.",
                SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_AUTOMATIC,
                mSatelliteControllerUT.getSupportedConnectTypeMetrics(SUB_ID));
        assertEquals("getSupportedConnectTypeMetrics should return AUTOMATIC.",
                SatelliteConstants.SESSION_NTN_CONNECT_TYPE_AUTOMATIC,
                mSatelliteControllerUT.getSessionConnectTypeMetrics(SUB_ID));

        // Case 6: KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is true, type MANUAL
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        invokeCarrierConfigChanged();
        assertEquals("getSupportedConnectTypeMetrics should return MANUAL.",
                SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_MANUAL,
                mSatelliteControllerUT.getSupportedConnectTypeMetrics(SUB_ID));
        assertEquals("getSupportedConnectTypeMetrics should return MANUAL.",
                SatelliteConstants.SESSION_NTN_CONNECT_TYPE_MANUAL,
                mSatelliteControllerUT.getSessionConnectTypeMetrics(SUB_ID));

        // Case 7: KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is true, type HYBRID
        mCarrierConfigBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL,
                true);
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        invokeCarrierConfigChanged();
        assertEquals("getSupportedConnectTypeMetrics should return HYBRID.",
                SatelliteConstants.GLOBAL_NTN_CONNECT_TYPE_HYBRID,
                mSatelliteControllerUT.getSupportedConnectTypeMetrics(SUB_ID));
        // Session Connection Type does not have HYBRID.
        assertEquals("getSupportedConnectTypeMetrics should return UNKNOWN.",
                SatelliteConstants.SESSION_NTN_CONNECT_TYPE_UNKNOWN,
                mSatelliteControllerUT.getSessionConnectTypeMetrics(SUB_ID));
    }

    @Test
    public void testSatelliteEligibilitySourceMetrics_withFeatureFlagEnabled() {
        doReturn(true).when(mFeatureFlags).satelliteMetricsEnhancement();

        // 1. KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is false
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, false);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        // Eligibility source should be SATELLITE_ELIGIBILITY_SOURCE_UNKNOWN.
        verify(mMockCarrierRoamingSatelliteControllerStats, never()).reportIsDeviceEntitled(
                anyInt(), anyBoolean());
        verify(mMockCarrierRoamingSatelliteControllerStats, times(1)).reportDeviceEligibilitySource(
                eq(SUB_ID), eq(false),
                eq(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_UNKNOWN));
        assertEquals(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_UNKNOWN,
                mSatelliteControllerUT.getSatelliteEligibilitySource(SUB_ID));

        // 2. KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is true but
        // KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL is false.
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        // Eligibility source should be SATELLITE_ELIGIBILITY_SOURCE_CARRIER_CONFIG.
        verify(mMockCarrierRoamingSatelliteControllerStats, never()).reportIsDeviceEntitled(
                anyInt(), anyBoolean());
        verify(mMockCarrierRoamingSatelliteControllerStats, times(1)).reportDeviceEligibilitySource(
                eq(SUB_ID), eq(true),
                eq(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_CARRIER_CONFIG));
        assertEquals(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_CARRIER_CONFIG,
                mSatelliteControllerUT.getSatelliteEligibilitySource(SUB_ID));

        // 3. KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is true and
        // KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL is true, but the SUB_ID is not entitled yet.
        clearInvocations(mMockCarrierRoamingSatelliteControllerStats);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        // Eligibility source should be SATELLITE_ELIGIBILITY_SOURCE_UNKNOWN.
        verify(mMockCarrierRoamingSatelliteControllerStats, times(1)).reportIsDeviceEntitled(
                anyInt(), eq(false));
        verify(mMockCarrierRoamingSatelliteControllerStats, times(2)).reportDeviceEligibilitySource(
                eq(SUB_ID), eq(true),
                eq(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_ENTITLEMENT));
        assertEquals(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_ENTITLEMENT,
                mSatelliteControllerUT.getSatelliteEligibilitySource(SUB_ID));

        // 4. KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is true and
        // KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL is true, the SUB_ID is entitled.
        clearInvocations(mMockCarrierRoamingSatelliteControllerStats);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, true, new ArrayList<>(),
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();
        // Eligibility source should be SATELLITE_ELIGIBILITY_SOURCE_ENTITLEMENT.
        verify(mMockCarrierRoamingSatelliteControllerStats, times(1)).reportIsDeviceEntitled(
                eq(SUB_ID), eq(true));
        verify(mMockCarrierRoamingSatelliteControllerStats, times(2)).reportDeviceEligibilitySource(
                eq(SUB_ID), eq(true),
                eq(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_ENTITLEMENT));
        assertEquals(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_ENTITLEMENT,
                mSatelliteControllerUT.getSatelliteEligibilitySource(SUB_ID));
    }

    @Test
    public void testIsDtcSatelliteTechnologySupported() throws Exception {
        logd("testIsDtcSatelliteTechnologySupported");
        doReturn(false).when(mFeatureFlags).nrNtn();
        invokeCarrierConfigChanged();
        verify(mSubscriptionManagerService, never()).getActiveSubIdList(anyBoolean());

        doReturn(true).when(mFeatureFlags).nrNtn();
        replaceInstance(SatelliteController.class, "mSatellitePlmnListFromOverlayConfig",
                mSatelliteControllerUT, List.of("11111", "22222"));
        replaceInstance(SatelliteController.class, "mIgnorePlmnListFromStorage",
                mSatelliteControllerUT, new AtomicBoolean(true));

        int subId1 = SUB_ID;
        String satellitePlmn = "11111";
        doReturn(new int[]{subId1}).when(mMockSubscriptionManagerService).getActiveSubIdList(true);

        String nonSatellitePlmn = "99999";
        assertFalse(
                mSatelliteControllerUT.isDtcSatelliteTechnologySupported(subId1, nonSatellitePlmn));

        logd("Test bundle with null data");
        assertTrue(mSatelliteControllerUT.isDtcSatelliteTechnologySupported(subId1, satellitePlmn));

        logd("Test bundle with satellite technology DTC list data");
        PersistableBundle rootBundle = new PersistableBundle();
        PersistableBundle configsBundle = new PersistableBundle();
        PersistableBundle plmnBundle = new PersistableBundle();

        doReturn(rootBundle).when(mCarrierConfigManager).getConfigForSubId(anyInt());
        doReturn(rootBundle).when(mCarrierConfigManager).getConfigForSubId(anyInt(), any());

        plmnBundle.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[] {SatelliteManager.NT_RADIO_TECHNOLOGY_LTE_DTC});
        configsBundle.putPersistableBundle(satellitePlmn, plmnBundle);
        rootBundle.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE, configsBundle);

        invokeCarrierConfigChanged();
        assertTrue(mSatelliteControllerUT.isDtcSatelliteTechnologySupported(subId1, satellitePlmn));

        logd("Test bundle with satellite technology NR_NTN list data");
        rootBundle.clear();
        configsBundle.clear();
        plmnBundle.clear();
        plmnBundle.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[] {SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN});
        configsBundle.putPersistableBundle(satellitePlmn, plmnBundle);
        rootBundle.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE, configsBundle);

        invokeCarrierConfigChanged();
        assertFalse(
                mSatelliteControllerUT.isDtcSatelliteTechnologySupported(subId1, satellitePlmn));

        logd("Test bundle with empty data");
        rootBundle.clear();
        configsBundle.clear();
        plmnBundle.clear();
        plmnBundle.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[] {});
        configsBundle.putPersistableBundle(satellitePlmn, plmnBundle);
        rootBundle.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE, configsBundle);

        invokeCarrierConfigChanged();
        assertTrue(mSatelliteControllerUT.isDtcSatelliteTechnologySupported(subId1, satellitePlmn));
    }

    @Test
    public void testSetSatelliteNetworkInfo_multipleTechnologies() throws Exception {
        doReturn(true).when(mFeatureFlags).nrNtn();
        replaceInstance(SatelliteController.class, "sInstance", null, mSatelliteControllerUT);

        int subId = SUB_ID;
        int phoneId = mPhone.getPhoneId();
        String plmn = "12345";
        doReturn(new int[]{subId}).when(mMockSubscriptionManagerService)
                .getActiveSubIdList(true);

        logd("CarrierConfig data configuration");
        PersistableBundle rootBundle = new PersistableBundle();
        PersistableBundle satelliteProviderBundle = new PersistableBundle();
        PersistableBundle configsBundle = new PersistableBundle();
        PersistableBundle plmnBundle = new PersistableBundle();

        satelliteProviderBundle.putIntArray(plmn, new int[]{3, 5, 6});
        rootBundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                satelliteProviderBundle);

        plmnBundle.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[] {
                        SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN,
                        SatelliteManager.NT_RADIO_TECHNOLOGY_NR_DTC,
                        SatelliteManager.NT_RADIO_TECHNOLOGY_LTE_DTC
                });
        configsBundle.putPersistableBundle(plmn, plmnBundle);
        rootBundle.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE, configsBundle);

        doReturn(rootBundle).when(mCarrierConfigManager).getConfigForSubId(anyInt());
        doReturn(rootBundle).when(mCarrierConfigManager)
                .getConfigForSubId(anyInt(), any());

        logd("Prepare condition check with the latch");
        CountDownLatch latch = new CountDownLatch(1);
        doAnswer(invocation -> {
            logd("Argument capture, 1st one is a SatelliteNetworkInfo");
            android.hardware.radio.network.SatelliteNetworkInfo info = invocation.getArgument(1);

            if (info != null && info.allowedPlmns != null) {
                logd("Verify if the number of NetworkInfo and plmn is the same with expected");
                logd("info.allowedPlmns.length=" + info.allowedPlmns.length);
                if (info.allowedPlmns.length == 3) {
                    boolean allPlmnMatch = true;
                    for (android.hardware.radio.network.NetworkInfo plmnInfo : info.allowedPlmns) {
                        logd("allowePlmn=" + plmnInfo.plmn);
                        if (!plmn.equals(plmnInfo.plmn)) {
                            allPlmnMatch = false;
                            break;
                        }
                    }

                    if (allPlmnMatch) {
                        logd("Extract HAL technology types into a Set for verification");
                        Set<Integer> capturedHalTechs = Arrays.stream(info.allowedPlmns)
                                .map(pInfo -> pInfo.satelliteTechnology)
                                .collect(Collectors.toSet());
                        logd("capturedHalTechs=" + capturedHalTechs);
                        logd("Verify that both 3GPP_NTN and DTC technologies are present");
                        boolean hasRequiredTechs = capturedHalTechs.contains(
                                android.hardware.radio.network
                                        .SatelliteTechnology.SAT_TECH_3GPP_NTN)
                                && capturedHalTechs.contains(
                                android.hardware.radio.network.SatelliteTechnology.SAT_TECH_DTC);

                        logd("Only countdown if all data(Length, PLMN, and SatTechs) are correct");
                        if (hasRequiredTechs) {
                            latch.countDown();
                        }
                    }
                }
            }
            return null; // Return null as it is a void method
        }).when(mPhone).setSatelliteNetworkInfo(eq(phoneId), any(), any());

        logd("Trigger carrier config update");
        invokeCarrierConfigChanged();

        logd("Wait for the expected result within timer");
        assertTrue("Timed out waiting for setSatelliteNetworkInfo with expected PLMN and satTechs",
                latch.await(TIMEOUT, TimeUnit.MILLISECONDS));
    }

    @Test
    public void testSetSatelliteNetworkInfoFallback() throws Exception {
        if (!mFeatureFlags.nrNtn()) return;

        logd("Prepare carrier configuration");
        String plmn = "12345";
        int phoneId = mPhone.getPhoneId();
        PersistableBundle plmnConfig = new PersistableBundle();
        plmnConfig.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[] {SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN});
        PersistableBundle configsBundle = new PersistableBundle();
        configsBundle.putPersistableBundle(plmn, plmnConfig);
        PersistableBundle rootBundle = new PersistableBundle();
        rootBundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        rootBundle.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE, configsBundle);
        doReturn(rootBundle).when(mCarrierConfigManager).getConfigForSubId(anyInt());
        doReturn(rootBundle).when(mCarrierConfigManager).getConfigForSubId(anyInt(), any());

        // Mock HAL version < 2.4
        HalVersion halVersion23 = new HalVersion(2, 3);
        doReturn(halVersion23).when(mPhone).getHalVersion(
                eq(android.telephony.TelephonyManager.HAL_SERVICE_NETWORK));

        logd("Trigger carrier config update");
        invokeCarrierConfigChanged();

        logd("Verify that SatelliteModemInterface.setSatelliteNetworkInfo was called");
        verify(mMockSatelliteModemInterface).setSatelliteNetworkInfo(
                eq(phoneId), any(android.hardware.radio.network.SatelliteNetworkInfo.class), any());
    }

    @Test
    public void testUpdateSatelliteTechPerPlmnForActiveSubscriptions() throws Exception {
        doReturn(false).when(mFeatureFlags).nrNtn();
        invokeCarrierConfigChanged();
        verify(mSubscriptionManagerService, never()).getActiveSubIdList(anyBoolean());

        doReturn(true).when(mFeatureFlags).nrNtn();

        int subId1 = SUB_ID;
        int subId2 = SUB_ID1;
        doReturn(new int[]{subId1, subId2}).when(mMockSubscriptionManagerService)
                .getActiveSubIdList(true);

        logd("Prepare bundle data");
        String plmn = "12345";
        PersistableBundle plmnConfig1 = new PersistableBundle();
        plmnConfig1.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[] {SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN,
                        SatelliteManager.NT_RADIO_TECHNOLOGY_EMTC_NTN});

        PersistableBundle configsBundle1 = new PersistableBundle();
        configsBundle1.putPersistableBundle(plmn, plmnConfig1);

        PersistableBundle rootBundle1 = new PersistableBundle();
        rootBundle1.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        rootBundle1.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE, configsBundle1);

        logd("Mocking carrier config manager per subId");
        doReturn(rootBundle1).when(mCarrierConfigManager).getConfigForSubId(eq(subId1));
        doReturn(rootBundle1).when(mCarrierConfigManager).getConfigForSubId(eq(subId1), any());

        PersistableBundle rootBundle2 = new PersistableBundle();
        rootBundle2.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        doReturn(rootBundle2).when(mCarrierConfigManager).getConfigForSubId(eq(subId2));
        doReturn(rootBundle2).when(mCarrierConfigManager).getConfigForSubId(eq(subId2), any());

        logd("Execute the target test method");
        invokeCarrierConfigChanged();

        logd("Verify all the data is correct");
        Map<String, Integer> resultSub1 = getPlmnSatelliteTechForCarrier(subId1);
        assertNotNull("Map should not be null", resultSub1);
        assertEquals("Map should have 1 entry", 1, resultSub1.size());
        assertEquals(List.of(SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN),
                mSatelliteControllerUT.getSupportedSatelliteTechnologies(subId1, plmn));

        Map<String, Integer> resultSub2 = getPlmnSatelliteTechForCarrier(subId2);
        assertTrue("Unknown technology should be filtered out", resultSub2.isEmpty());
        assertTrue(
                mSatelliteControllerUT.getSupportedSatelliteTechnologies(subId2, plmn).isEmpty());
    }

    private Map<String, Integer> getPlmnSatelliteTechForCarrier(int subId)
            throws Exception {
        Method method = SatelliteController.class.getDeclaredMethod(
                "getPlmnSatelliteTechForCarrier", int.class);
        method.setAccessible(true);
        return (Map<String, Integer>) method.invoke(mSatelliteControllerUT, subId);
    }

    @Test
    public void testSatelliteEligibilitySourceMetrics_withFeatureFlagDisabled() {
        doReturn(false).when(mFeatureFlags).satelliteMetricsEnhancement();

        // 1. KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is false
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, false);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        verify(mMockCarrierRoamingSatelliteControllerStats, never()).reportIsDeviceEntitled(
                anyInt(), anyBoolean());
        verify(mMockCarrierRoamingSatelliteControllerStats, never()).reportDeviceEligibilitySource(
                anyInt(), anyBoolean(), anyInt());
        assertEquals(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_UNKNOWN,
                mSatelliteControllerUT.getSatelliteEligibilitySource(SUB_ID));

        // 2. KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is true but
        // KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL is false.
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        verify(mMockCarrierRoamingSatelliteControllerStats, never()).reportIsDeviceEntitled(
                anyInt(), anyBoolean());
        verify(mMockCarrierRoamingSatelliteControllerStats, never()).reportDeviceEligibilitySource(
                anyInt(), anyBoolean(), anyInt());
        assertEquals(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_UNKNOWN,
                mSatelliteControllerUT.getSatelliteEligibilitySource(SUB_ID));

        // 3. KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is true and
        // KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL is true, but the SUB_ID is not entitled yet.
        clearInvocations(mMockCarrierRoamingSatelliteControllerStats);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();

        verify(mMockCarrierRoamingSatelliteControllerStats, times(1)).reportIsDeviceEntitled(
                eq(SUB_ID), eq(false));
        verify(mMockCarrierRoamingSatelliteControllerStats, never()).reportDeviceEligibilitySource(
                anyInt(), anyBoolean(), anyInt());
        assertEquals(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_UNKNOWN,
                mSatelliteControllerUT.getSatelliteEligibilitySource(SUB_ID));

        // 4. KEY_SATELLITE_ATTACH_SUPPORTED_BOOL is true and
        // KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL is true, the SUB_ID is entitled.
        clearInvocations(mMockCarrierRoamingSatelliteControllerStats);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, true);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        mSatelliteControllerUT.onSatelliteEntitlementStatusUpdated(SUB_ID, true, new ArrayList<>(),
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), new ArrayList<>(), mIIntegerConsumer);
        processAllMessages();

        verify(mMockCarrierRoamingSatelliteControllerStats, times(1)).reportIsDeviceEntitled(
                eq(SUB_ID), eq(true));
        verify(mMockCarrierRoamingSatelliteControllerStats, never()).reportDeviceEligibilitySource(
                anyInt(), anyBoolean(), anyInt());
        assertEquals(SatelliteConstants.SATELLITE_ELIGIBILITY_SOURCE_UNKNOWN,
                mSatelliteControllerUT.getSatelliteEligibilitySource(SUB_ID));
    }

    @Test
    public void testPropagateEvents_updatesStateForAllInstances() {
        doReturn(true).when(mFeatureFlags).satelliteMetricsEnhancement();
        doReturn(new int[]{SUB_ID}).when(mMockSubscriptionManagerService).getActiveSubIdList(
                true);

        TestCarrierRoamingSatelliteSessionStats stats1 =
                new TestCarrierRoamingSatelliteSessionStats(SUB_ID);
        TestCarrierRoamingSatelliteSessionStats stats2 =
                new TestCarrierRoamingSatelliteSessionStats(SUB_ID1);

        mSatelliteControllerUT.clearCarrierRoamingSatelliteSessionStatsMap();
        mSatelliteControllerUT.injectCarrierRoamingSatelliteSessionInstanceForTest(SUB_ID, stats1);
        mSatelliteControllerUT.injectCarrierRoamingSatelliteSessionInstanceForTest(SUB_ID1, stats2);

        TestCarrierRoamingSatelliteSessionStats.setCurrentTime(100_000L);
        stats1.onSessionStart(CARRIER_ID_1, mPhone, SUPPORTED_SERVICES_1,
                SATELLITE_ENTITLEMENT_SERVICE_POLICY_CONSTRAINED, SATELLITE_APPS_1,
                GLOBAL_NTN_CONNECT_TYPE_AUTOMATIC,
                SESSION_NTN_CONNECT_TYPE_AUTOMATIC, SATELLITE_PLMN_1, mFeatureFlags, true, true);

        TestCarrierRoamingSatelliteSessionStats.increaseCurrentTime(10_000L);
        stats2.onSessionStart(CARRIER_ID_2, mPhone2, SUPPORTED_SERVICES_2,
                SATELLITE_ENTITLEMENT_SERVICE_POLICY_UNCONSTRAINED, SATELLITE_APPS_2,
                GLOBAL_NTN_CONNECT_TYPE_MANUAL,
                SESSION_NTN_CONNECT_TYPE_MANUAL, SATELLITE_PLMN_2, mFeatureFlags, true, false);

        TestCarrierRoamingSatelliteSessionStats.increaseCurrentTime(30_000L);
        sendEventScreenStateChanged(false, null);
        processAllMessages();

        TestCarrierRoamingSatelliteSessionStats.increaseCurrentTime(5_000L);
        sendEventScreenStateChanged(true, null);
        processAllMessages();

        TestCarrierRoamingSatelliteSessionStats.increaseCurrentTime(14_000L);
        stats1.onSessionEnd(SUB_ID, SATELLITE_APPS_1);

        TestCarrierRoamingSatelliteSessionStats.increaseCurrentTime(10_000L);
        sendEventChargingStateChanged(true, null);
        processAllMessages();

        TestCarrierRoamingSatelliteSessionStats.increaseCurrentTime(30_000L);
        sendEventScreenStateChanged(false, null);
        processAllMessages();

        TestCarrierRoamingSatelliteSessionStats.increaseCurrentTime(30_000L);
        sendEventScreenStateChanged(true, null);
        sendEventWifiConnectivityStateChanged(true, null);
        processAllMessages();

        TestCarrierRoamingSatelliteSessionStats.increaseCurrentTime(480_000L);
        stats2.onSessionEnd(SUB_ID1, SATELLITE_APPS_2);

        ArgumentCaptor<SatelliteStats.CarrierRoamingSatelliteSessionParams> captor =
                ArgumentCaptor.forClass(SatelliteStats.CarrierRoamingSatelliteSessionParams.class);
        // Verify onCarrierRoamingSatelliteSessionMetrics was invoked 2 times.
        verify(mMockSatelliteStats, times(2)).onCarrierRoamingSatelliteSessionMetrics(
                captor.capture());
        List<SatelliteStats.CarrierRoamingSatelliteSessionParams> allParams = captor.getAllValues();
        assertThat(allParams).hasSize(2);

        SatelliteStats.CarrierRoamingSatelliteSessionParams param1 = allParams.stream()
                .filter(session -> session.getCarrierId() == CARRIER_ID_1)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Params for subId 0 not found"));

        SatelliteStats.CarrierRoamingSatelliteSessionParams param2 = allParams.stream()
                .filter(session -> session.getCarrierId() == CARRIER_ID_2)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Params for subId 1 not found"));

        assertThat(param1.getTotalSatelliteModeTimeSec()).isEqualTo(59);
        assertThat(param1.getScreenOnTimeSec()).isEqualTo(54);
        assertThat(param1.isWifiConnected()).isEqualTo(true);
        assertThat(param1.wasChargingDuringSession()).isEqualTo(false);

        assertThat(param2.getTotalSatelliteModeTimeSec()).isEqualTo(599);
        assertThat(param2.getScreenOnTimeSec()).isEqualTo(564);
        assertThat(param2.isWifiConnected()).isEqualTo(true);
        assertThat(param2.wasChargingDuringSession()).isEqualTo(true);
    }

    @Test
    public void testRequestPointingUiAppLaunchIntent() {
        PointingUiAppLaunchIntentAttributes attributes =
                new PointingUiAppLaunchIntentAttributes(true, true, true);
        ResultReceiver resultReceiver = mock(ResultReceiver.class);

        // Feature flag disabled
        when(mFeatureFlags.systemSelectionSpecifierEnhancement()).thenReturn(false);
        mSatelliteControllerUT.requestPointingUiAppLaunchIntent(attributes, resultReceiver);
        processAllMessages();
        verify(resultReceiver).send(SATELLITE_RESULT_REQUEST_NOT_SUPPORTED, null);

        // Feature flag enabled
        when(mFeatureFlags.systemSelectionSpecifierEnhancement()).thenReturn(true);

        // PendingIntent creation successful
        PendingIntent pendingIntent = PendingIntent.getActivity(mContext, 0, new Intent(),
                PendingIntent.FLAG_IMMUTABLE);
        when(mMockPointingAppController.createPointingUiAppPendingIntent(any()))
                .thenReturn(pendingIntent);
        mSatelliteControllerUT.requestPointingUiAppLaunchIntent(attributes, resultReceiver);
        processAllMessages();
        ArgumentCaptor<Bundle> bundleCaptor = ArgumentCaptor.forClass(Bundle.class);
        verify(resultReceiver).send(eq(SATELLITE_RESULT_SUCCESS), bundleCaptor.capture());
        assertEquals(pendingIntent, bundleCaptor.getValue().getParcelable(
                SatelliteManager.KEY_POINTING_UI_APP_LAUNCH_INTENT, PendingIntent.class));

        // PendingIntent creation failed
        reset(resultReceiver);
        when(mMockPointingAppController.createPointingUiAppPendingIntent(any()))
                .thenReturn(null);
        mSatelliteControllerUT.requestPointingUiAppLaunchIntent(attributes, resultReceiver);
        processAllMessages();
        verify(resultReceiver).send(SatelliteManager.SATELLITE_RESULT_REQUEST_FAILED, null);
    }

    @Test
    public void testIsSatelliteEnabledByDefaultForReasonCaching() {
        // Test when user default is true
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, true);
        assertTrue(mSatelliteControllerUT.isSatelliteEnabledByDefaultForReason(
                SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER));

        // Change the resource value - the method should still return true because it's cached
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, false);
        assertTrue(mSatelliteControllerUT.isSatelliteEnabledByDefaultForReason(
                SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER));
    }

    @Test
    public void testIsSatelliteEnabledByDefaultForUserReason_Enabled() {
        // Test when user default is true
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, true);
        assertTrue(mSatelliteControllerUT.isSatelliteEnabledByDefaultForReason(
                SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER));
    }

    @Test
    public void testIsSatelliteEnabledByDefaultForUserReason_Disabled() {
        // Test when user default is false
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, false);
        assertFalse(mSatelliteControllerUT.isSatelliteEnabledByDefaultForReason(
                SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER));
    }

    @Test
    public void testIsSatelliteEnabledByDefaultForUnknownReason() {
        // Test unknown reason (should return false by default)
        assertFalse(mSatelliteControllerUT.isSatelliteEnabledByDefaultForReason(9999));
    }

    /**
     * Case 1: Unset/Default State Verification (-1) for Mobile
     * config_satellite_enabled_reason_user_default = true
     */
    @Test
    public void testIsSatelliteAttachEnabledForCarrierByUser_Default_Mobile() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        // Mock default for Mobile as true
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, true);
        mSatelliteControllerUT.clearSatelliteEnabledByDefaultForReasonCache();

        // Mock DB returns unset (-1)
        doReturn("-1").when(mMockSubscriptionManagerService).getSubscriptionProperty(eq(SUB_ID),
                eq(SATELLITE_ATTACH_ENABLED_FOR_CARRIER), any(), any());

        // Should return true (enabled), so isSatelliteRestrictedForCarrier should be false
        assertFalse(mSatelliteControllerUT.isSatelliteRestrictedForCarrier(SUB_ID));
    }

    /**
     * Case 1: Unset/Default State Verification (-1) for Wearable
     * config_satellite_enabled_reason_user_default = false
     */
    @Test
    public void testIsSatelliteAttachEnabledForCarrierByUser_Default_Wearable() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        // Mock default for Wearable as false
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, false);
        mSatelliteControllerUT.clearSatelliteEnabledByDefaultForReasonCache();

        // Mock DB returns unset (-1)
        doReturn("-1").when(mMockSubscriptionManagerService).getSubscriptionProperty(eq(SUB_ID),
                eq(SATELLITE_ATTACH_ENABLED_FOR_CARRIER), any(), any());

        // Now since there's no satellite enablement state at DB, it will fallback to default
        // value, which is false (disabled). So, satellite is restricted.
        assertTrue(mSatelliteControllerUT.isSatelliteRestrictedForCarrier(SUB_ID));
    }

    /**
     * Case 2: Explicit User Override - Enabled (1)
     * On ALL Devices: API should return true regardless of hardware default.
     */
    @Test
    public void testIsSatelliteAttachEnabledForCarrierByUser_ExplicitEnabled() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        // Default is false (e.g., wearable), but user enabled it
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, false);
        mSatelliteControllerUT.clearSatelliteEnabledByDefaultForReasonCache();

        // Mock DB returns enabled (1)
        doReturn("1").when(mMockSubscriptionManagerService).getSubscriptionProperty(eq(SUB_ID),
                eq(SATELLITE_ATTACH_ENABLED_FOR_CARRIER), any(), any());

        // Now since satellite enablement state is explicitly enabled by user, which is
        // persisted in DB, it should return true (enabled). Therefore, satellite is NOT
        // restricted.
        assertFalse(mSatelliteControllerUT.isSatelliteRestrictedForCarrier(SUB_ID));
    }

    /**
     * Case 3: Explicit User Override - Disabled (0)
     * On ALL Devices: API should return false regardless of hardware default.
     */
    @Test
    public void testIsSatelliteAttachEnabledForCarrierByUser_ExplicitDisabled() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        // Default is true (e.g., mobile), but user disabled it
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, true);
        mSatelliteControllerUT.clearSatelliteEnabledByDefaultForReasonCache();

        // Mock DB returns disabled (0)
        doReturn("0").when(mMockSubscriptionManagerService).getSubscriptionProperty(eq(SUB_ID),
                eq(SATELLITE_ATTACH_ENABLED_FOR_CARRIER), any(), any());

        // Should return false (disabled), so isSatelliteRestrictedForCarrier should be true
        assertTrue(mSatelliteControllerUT.isSatelliteRestrictedForCarrier(SUB_ID));
    }

    /**
     * Case: DB returns null
     * Should fallback to resource.
     */
    @Test
    public void testIsSatelliteAttachEnabledForCarrierByUser_NullData() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, true);
        mSatelliteControllerUT.clearSatelliteEnabledByDefaultForReasonCache();

        // Mock DB returns null
        doReturn(null).when(mMockSubscriptionManagerService).getSubscriptionProperty(eq(SUB_ID),
                eq(SATELLITE_ATTACH_ENABLED_FOR_CARRIER), any(), any());

        // Should return true (enabled), so isSatelliteRestrictedForCarrier should be false
        assertFalse(mSatelliteControllerUT.isSatelliteRestrictedForCarrier(SUB_ID));
    }

    /**
     * Case: DB returns empty string
     * Should fallback to resource.
     */
    @Test
    public void testIsSatelliteAttachEnabledForCarrierByUser_EmptyData() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ENTITLEMENT_SUPPORTED_BOOL, false);
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mContextFixture.putBooleanResource(
                R.bool.config_satellite_enabled_reason_user_default, false);
        mSatelliteControllerUT.clearSatelliteEnabledByDefaultForReasonCache();

        // Mock DB returns empty string
        doReturn("").when(mMockSubscriptionManagerService).getSubscriptionProperty(eq(SUB_ID),
                eq(SATELLITE_ATTACH_ENABLED_FOR_CARRIER), any(), any());

        // Should return false (disabled), so isSatelliteRestrictedForCarrier should be true
        assertTrue(mSatelliteControllerUT.isSatelliteRestrictedForCarrier(SUB_ID));
    }

    @Test
    public void testGetManualConnectSatellitePlmnsForCarrier() {
        doReturn(true).when(mFeatureFlags).nrNtn();
        doReturn(true).when(mFeatureFlags).systemSelectionSpecifierEnhancement();

        // Setup supported satellite services (PLMN list)
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        String plmn1 = "00101"; // NB-IOT
        String plmn2 = "00102"; // NR-NTN
        String plmn3 = "00103"; // NB-IOT + NR-NTN
        String plmn4 = "00104"; // No technology info, but Manual connect via per-PLMN config
        String plmn5 = "00105"; // NR-NTN, but Manual connect via per-PLMN config

        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                plmn1, new int[]{NetworkRegistrationInfo.SERVICE_TYPE_SMS});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                plmn2, new int[]{NetworkRegistrationInfo.SERVICE_TYPE_SMS});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                plmn3, new int[]{NetworkRegistrationInfo.SERVICE_TYPE_SMS});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                plmn4, new int[]{NetworkRegistrationInfo.SERVICE_TYPE_SMS});
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                plmn5, new int[]{NetworkRegistrationInfo.SERVICE_TYPE_SMS});
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);

        // Setup satellite technologies per PLMN
        PersistableBundle satelliteConfigsPerPlmnBundle = new PersistableBundle();

        PersistableBundle plmn1Config = new PersistableBundle();
        plmn1Config.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[]{SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN});
        satelliteConfigsPerPlmnBundle.putPersistableBundle(plmn1, plmn1Config);

        PersistableBundle plmn2Config = new PersistableBundle();
        plmn2Config.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[]{SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN});
        satelliteConfigsPerPlmnBundle.putPersistableBundle(plmn2, plmn2Config);

        PersistableBundle plmn3Config = new PersistableBundle();
        plmn3Config.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[]{
                        SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN,
                        SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN});
        satelliteConfigsPerPlmnBundle.putPersistableBundle(plmn3, plmn3Config);

        PersistableBundle plmn4Config = new PersistableBundle();
        plmn4Config.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        satelliteConfigsPerPlmnBundle.putPersistableBundle(plmn4, plmn4Config);

        PersistableBundle plmn5Config = new PersistableBundle();
        plmn5Config.putIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[]{SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN});
        plmn5Config.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        satelliteConfigsPerPlmnBundle.putPersistableBundle(plmn5, plmn5Config);

        mCarrierConfigBundle.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE,
                satelliteConfigsPerPlmnBundle);

        // Case 1: Carrier Config is MANUAL. All PLMNs should be returned.
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        invokeCarrierConfigChanged();

        List<String> manualPlmns =
                mSatelliteControllerUT.getManualConnectSatellitePlmnsForCarrier(SUB_ID);
        assertEquals(5, manualPlmns.size());
        assertTrue(manualPlmns.containsAll(Arrays.asList(plmn1, plmn2, plmn3, plmn4, plmn5)));

        // Case 2: Carrier Config is HYBRID.
        // plmn1: NB-IOT -> Included
        // plmn2: NR-NTN -> Excluded
        // plmn3: NB-IOT + NR-NTN -> Included
        // plmn4: No tech, Manual connect -> Included
        // plmn5: NR-NTN, Manual connect -> Included
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        invokeCarrierConfigChanged();

        manualPlmns = mSatelliteControllerUT.getManualConnectSatellitePlmnsForCarrier(SUB_ID);
        assertEquals(4, manualPlmns.size());
        assertTrue(manualPlmns.contains(plmn1));
        assertFalse(manualPlmns.contains(plmn2));
        assertTrue(manualPlmns.contains(plmn3));
        assertTrue(manualPlmns.contains(plmn4));
        assertTrue(manualPlmns.contains(plmn5));

        // Case 3: Carrier Config is AUTOMATIC.
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        invokeCarrierConfigChanged();

        manualPlmns = mSatelliteControllerUT.getManualConnectSatellitePlmnsForCarrier(SUB_ID);
        assertTrue(manualPlmns.isEmpty());

        // Case 4: Feature flag disabled.
        doReturn(false).when(mFeatureFlags).systemSelectionSpecifierEnhancement();
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        invokeCarrierConfigChanged();
        manualPlmns = mSatelliteControllerUT.getManualConnectSatellitePlmnsForCarrier(SUB_ID);
        assertTrue(manualPlmns.isEmpty());

        // Case 5: Hybrid connection type with vzwAstSkyloFallback enabled and last connected
        // to manual PLMN.
        doReturn(true).when(mFeatureFlags).systemSelectionSpecifierEnhancement();
        doReturn(true).when(mFeatureFlags).vzwAstSkyloFallback();
        mCarrierConfigBundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        invokeCarrierConfigChanged();

        SatellitePerPlmnConfiguration registeredManualPlmnConfig =
                new SatellitePerPlmnConfiguration();
        registeredManualPlmnConfig.plmn = plmn5;
        registeredManualPlmnConfig.connectType =
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL;
        mSatelliteControllerUT.mSatellitePerPlmnConfiguration = registeredManualPlmnConfig;

        manualPlmns = mSatelliteControllerUT.getManualConnectSatellitePlmnsForCarrier(SUB_ID);
        // The framework should filter PLMNs using global HYBRID connect type, returning only
        // manual PLMNs. plmn2 (auto) should be excluded.
        assertEquals(4, manualPlmns.size());
        assertTrue(manualPlmns.contains(plmn1));
        assertFalse(manualPlmns.contains(plmn2));
        assertTrue(manualPlmns.contains(plmn3));
        assertTrue(manualPlmns.contains(plmn4));
        assertTrue(manualPlmns.contains(plmn5));

        // Cleanup
        mSatelliteControllerUT.mSatellitePerPlmnConfiguration = null;
    }



    @Test
    public void testGetSatelliteMessageTrigger() {
        mSatelliteControllerUT.setSatellitePhone(SUB_ID);

        // Initially default
        assertEquals(SatelliteConstants.SATELLITE_MESSAGE_TRIGGER_DIRECT_MESSAGES_UI,
                mSatelliteControllerUT.getSatelliteMessageTrigger(mPhone));

        // 1. Notification displayed
        mSatelliteControllerUT.elapsedRealtime = TimeUnit.HOURS.toMillis(10);
        mSatelliteControllerUT.onAutoConnectSatelliteNotificationDisplayed(SUB_ID);
        assertEquals(SatelliteConstants.SATELLITE_MESSAGE_TRIGGER_SYSTEM_NOTIFICATION,
                mSatelliteControllerUT.getSatelliteMessageTrigger(mPhone));

        // 2. Non-emergency dialog displayed (higher priority than notification)
        mSatelliteControllerUT.elapsedRealtime += 1000;
        mSatelliteControllerUT.onNonEmergencyDialerDialogDisplayed(mPhone);
        assertEquals(SatelliteConstants.SATELLITE_MESSAGE_TRIGGER_NON_EMERGENCY_DIALER_DIALOG,
                mSatelliteControllerUT.getSatelliteMessageTrigger(mPhone));

        // 3. Emergency button displayed (highest priority)
        mSatelliteControllerUT.elapsedRealtime += 1000;
        mSatelliteControllerUT.onEmergencyDialerButtonDisplayed(SUB_ID);
        assertEquals(SatelliteConstants.SATELLITE_MESSAGE_TRIGGER_EMERGENCY_DIALER_BUTTON,
                mSatelliteControllerUT.getSatelliteMessageTrigger(mPhone));

        // 4. Move time forward but stay within 2 hours of all events
        mSatelliteControllerUT.elapsedRealtime += TimeUnit.HOURS.toMillis(1);
        assertEquals(SatelliteConstants.SATELLITE_MESSAGE_TRIGGER_EMERGENCY_DIALER_BUTTON,
                mSatelliteControllerUT.getSatelliteMessageTrigger(mPhone));

        // 5. Expire Emergency Button window (Button was at 10h 2s, current is 12h 2s + 1ms)
        mSatelliteControllerUT.elapsedRealtime = TimeUnit.HOURS.toMillis(10)
                + TimeUnit.SECONDS.toMillis(2)
                + TimeUnit.HOURS.toMillis(2) + 1;
        // Button expired. Dialog was at 10h 1s. Diff is 2h 1s 1ms. Expired.
        // Notification was at 10h. Diff is 2h 2s 1ms. Expired.
        assertEquals(SatelliteConstants.SATELLITE_MESSAGE_TRIGGER_DIRECT_MESSAGES_UI,
                mSatelliteControllerUT.getSatelliteMessageTrigger(mPhone));
    }

    @Test
    public void testCarrierRoamingSatelliteSessionMetrics_CountOfDialerDisplayed() {
        CarrierRoamingSatelliteSessionStats.clearInstancesForTest();
        mSatelliteControllerUT.onNonEmergencyDialerDialogDisplayed(mPhone);
        mSatelliteControllerUT.onEmergencyDialerButtonDisplayed(SUB_ID);
        mSatelliteControllerUT.onAutoConnectSatelliteNotificationDisplayed(SUB_ID);

        CarrierRoamingSatelliteSessionStats sessionStats =
                CarrierRoamingSatelliteSessionStats.getInstance(SUB_ID);
        sessionStats.onSessionStart(CARRIER_ID_1, mPhone, SUPPORTED_SERVICES_1,
                SATELLITE_ENTITLEMENT_SERVICE_POLICY_CONSTRAINED, SATELLITE_APPS_1,
                GLOBAL_NTN_CONNECT_TYPE_AUTOMATIC,
                SESSION_NTN_CONNECT_TYPE_AUTOMATIC, SATELLITE_PLMN_1, mFeatureFlags, true, true);
        sessionStats.onSessionEnd(SUB_ID, SATELLITE_APPS_1);

        ArgumentCaptor<SatelliteStats.CarrierRoamingSatelliteSessionParams> captor =
                ArgumentCaptor.forClass(SatelliteStats.CarrierRoamingSatelliteSessionParams.class);
        verify(mMockSatelliteStats).onCarrierRoamingSatelliteSessionMetrics(captor.capture());
        SatelliteStats.CarrierRoamingSatelliteSessionParams params = captor.getValue();
        assertEquals(1, params.getCountOfNonEmergencyDialerDialogDisplayed());
        assertEquals(1, params.getCountOfEmergencyDialerButtonDisplayed());
        assertEquals(1, params.getCountOfSatelliteNotificationDisplayed());
    }

    private static class TestCarrierRoamingSatelliteSessionStats extends
            CarrierRoamingSatelliteSessionStats {
        // Time should be shared for every stats.
        private static long sCurrentTime;
        private long mDataUsage = 0L;

        TestCarrierRoamingSatelliteSessionStats(int subId) {
            super(subId);
            logd("construct TestCarrierRoamingSatelliteSessionStats: subId=" + subId);
        }

        @Override
        protected long getDataUsage() {
            return mDataUsage;
        }

        @Override
        protected long getElapsedRealtime() {
            return sCurrentTime;
        }

        private static void setCurrentTime(long currentTime) {
            sCurrentTime = currentTime;
        }

        private static void increaseCurrentTime(long incTime) {
            sCurrentTime += incTime;
        }
    }

    @Test
    public void testIsSatelliteRestrictedForCarrier_attachNotSupported() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, false);
        invokeCarrierConfigChanged();

        // Should return true (restricted) because attach is not supported
        assertTrue(mSatelliteControllerUT.isSatelliteRestrictedForCarrier(SUB_ID));
    }

    @Test
    public void testHandleCarrierConfigChanged_InactiveSubId() throws Exception {
        logd("testHandleCarrierConfigChanged_InactiveSubId");
        int inactiveSubId = 100; // A subId that won't have a corresponding mocked Phone

        // Mock SubscriptionManagerService to return INVALID_PHONE_INDEX for this subId
        // We mock both mSubscriptionManagerService (from TelephonyTest) and mMockSubscriptionManagerService
        // to be sure, as the static SubscriptionManager uses the one registered in ServiceManager.
        doReturn(SubscriptionManager.INVALID_PHONE_INDEX).when(mSubscriptionManagerService)
                .getPhoneId(inactiveSubId);
        doReturn(SubscriptionManager.INVALID_PHONE_INDEX).when(mMockSubscriptionManagerService)
                .getPhoneId(inactiveSubId);

        // Ensure getPhone returns null for this subId
        assertNull(SatelliteServiceUtils.getPhone(inactiveSubId));

        // Simulate Carrier Config change for an inactive subId
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ inactiveSubId, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        processAllMessages();
        // The test passes if no NullPointerException occurs during message processing
    }

    @Test
    public void testIsCarrierRoamingNtnEligible_withUserRestriction() {
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT, 1);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        int[] supportedServices2 = {2};
        int[] supportedServices3 = {1, 3};
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00102", supportedServices2);
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00103", supportedServices3);
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        processAllMessages();

        assertTrue(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));

        // Add USER restriction
        mIIntegerConsumerResults.clear();
        setUpResponseForRequestSetSatelliteEnabledForCarrier(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.addAttachRestrictionForCarrier(SUB_ID,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        processAllMessages();
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));

        // Now eligibility should be false
        assertFalse(mSatelliteControllerUT.isCarrierRoamingNtnEligible(mPhone));
    }

    private void doTestUserRestrictionFlow(int connectType) {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        mSatelliteControllerUT.mIsApplicationSupportsP2P = true;
        mSatelliteControllerUT.setNtnSmsSupportedByMessagesApp(true);
        mCarrierConfigBundle.putInt(
                CarrierConfigManager
                    .KEY_CARRIER_SUPPORTED_SATELLITE_NOTIFICATION_HYSTERESIS_SEC_INT,
                10);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mCarrierConfigBundle.putInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT, connectType);
        mCarrierConfigBundle.putBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL, true);
        int[] supportedServices2 = {2};
        int[] supportedServices3 = {1, 3};
        PersistableBundle carrierSupportedSatelliteServicesPerProvider = new PersistableBundle();
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00102", supportedServices2);
        carrierSupportedSatelliteServicesPerProvider.putIntArray(
                "00103", supportedServices3);
        mCarrierConfigBundle.putPersistableBundle(CarrierConfigManager
                        .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                carrierSupportedSatelliteServicesPerProvider);
        processAllMessages();

        mSatelliteControllerUT.setSatellitePhone(1);
        mSatelliteControllerUT.setSelectedSatelliteSubId(SUB_ID);
        mSatelliteControllerUT.isSatelliteProvisioned = true;
        mSatelliteControllerUT.setIsSatelliteAllowedState(true);
        doReturn("1").when(mMockSubscriptionManagerService).getSubscriptionProperty(eq(SUB_ID),
                eq(SATELLITE_ATTACH_ENABLED_FOR_CARRIER), any(), any());
        logd("Triggering config change");
        for (Pair<Executor, CarrierConfigManager.CarrierConfigChangeListener> pair
                : mCarrierConfigChangedListenerList) {
            pair.first.execute(() -> pair.second.onCarrierConfigChanged(
                    /*slotIndex*/ 0, /*subId*/ SUB_ID, /*carrierId*/ 0, /*specificCarrierId*/ 0)
            );
        }
        logd("Calling processAllMessages (B)");
        processAllMessages();
        logd("Calling moveTimeForward (C) - 12s");
        moveTimeForward(12 * 1000);
        processAllMessages();
        logd("Calling assertions");

        // 1. Check for no restrictions initially
        Set<Integer> restrictionSet =
                mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertFalse(restrictionSet.contains(SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));


        // Verify initial PLMN config
        verify(mPhone, atLeastOnce()).setSatellitePlmn(eq(0),
                eq(new ArrayList<>(Arrays.asList("00102", "00103"))),
                any(), any());

        clearInvocations(mPhone);

        // 2. requestEnabled(disabled, USER) -> should add USER restriction
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSetSatelliteEnabledForCarrier(false, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestEnableSatelliteForCarrier(SUB_ID, false,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));

        // 3. Check for USER restrictions
        restrictionSet = mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertTrue(restrictionSet.contains(SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));


        // Disabling should configure empty PLMN list
        verify(mPhone, atLeastOnce()).setSatellitePlmn(eq(0),
                eq(new ArrayList<>()),
                any(), any());

        clearInvocations(mPhone);

        // 4. requestEnabled(enabled, USER) -> should remove USER restriction
        mIIntegerConsumerResults.clear();
        mIIntegerConsumerSemaphore.drainPermits();
        setUpResponseForRequestSetSatelliteEnabledForCarrier(true, SATELLITE_RESULT_SUCCESS);
        mSatelliteControllerUT.requestEnableSatelliteForCarrier(SUB_ID, true,
                SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER, mIIntegerConsumer);
        processAllMessages();
        assertTrue(waitForIIntegerConsumerResult(1));
        assertEquals(SATELLITE_RESULT_SUCCESS, (long) mIIntegerConsumerResults.get(0));

        // 5. Check for no restrictions
        restrictionSet = mSatelliteControllerUT.getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertFalse(restrictionSet.contains(SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        // Enabling should configure PLMNs immediately
        verify(mPhone, atLeastOnce()).setSatellitePlmn(eq(0),
                eq(new ArrayList<>(Arrays.asList("00102", "00103"))),
                any(), any());
    }

    @Test
    public void testGetAllPlmnSetReturnsCopy() {
        mSatelliteControllerUT.setCallOnlySuperMethod();
        Set<String> testPlmns = new HashSet<>(Arrays.asList("123456", "234567"));
        mSharedPreferences.edit().putStringSet(
                SatelliteController.CARRIER_ROAMING_NTN_ALL_SATELLITE_PLMN_SET_KEY, testPlmns).commit();

        Set<String> firstCallSet = mSatelliteControllerUT.getAllPlmnSet();
        assertNotNull(firstCallSet);
        System.out.println("JetskiDebug: firstCallSet=" + firstCallSet + ", identity=" + System.identityHashCode(firstCallSet));

        // Modify the returned set
        int originalSize = firstCallSet.size();
        firstCallSet.add("999999");
        System.out.println("JetskiDebug: firstCallSet after add=" + firstCallSet + ", identity=" + System.identityHashCode(firstCallSet));

        // Call it again
        Set<String> secondCallSet = mSatelliteControllerUT.getAllPlmnSet();
        System.out.println("JetskiDebug: secondCallSet=" + secondCallSet + ", identity=" + System.identityHashCode(secondCallSet));

        org.junit.Assert.assertNotSame("Should return different instances", firstCallSet, secondCallSet);

        // Verify the second set does not contain the modification
        assertFalse("Second set should not contain modified element", secondCallSet.contains("999999"));
        assertEquals(originalSize, secondCallSet.size());
    }

    @Test
    public void testUserRestrictionFlow_AutoConnect() {
        doTestUserRestrictionFlow(CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
    }

    @Test
    public void testUserRestrictionFlow_HybridConnect() {
        when(mFeatureFlags.vzwAstSkyloFallback()).thenReturn(true);
        doTestUserRestrictionFlow(CARRIER_ROAMING_NTN_CONNECT_HYBRID);
    }

    @Test
    public void testUserRestrictionFlow_ManualConnect() {
        doTestUserRestrictionFlow(CARRIER_ROAMING_NTN_CONNECT_MANUAL);
    }

    @Test
    public void testConstructor_earlyWifiCallback() throws Exception {
        logd("testConstructor_earlyWifiCallback");
        // Reset singletons to simulate fresh start where metrics are not initialized
        replaceInstance(TelephonyCountryDetector.class, "sInstance", null, mMockCountryDetector);
        replaceInstance(ControllerMetricsStats.class, "sInstance", null, null);
        replaceInstance(ProvisionMetricsStats.class, "sInstance", null, null);
        replaceInstance(SessionMetricsStats.class, "sInstance", null, null);
        replaceInstance(CarrierRoamingSatelliteControllerStats.class, "sInstance", null, null);

        // We need mPhone to call real method for notifyCarrierRoamingNtnEligibleStateChanged
        // to verify it uses ControllerMetricsStats correctly.
        doCallRealMethod().when(mPhone).notifyCarrierRoamingNtnEligibleStateChanged(anyBoolean());
        // Initialize mNotifier on mPhone to avoid NPE in notifyCarrierRoamingNtnEligibleStateChanged
        replaceInstance(Phone.class, "mNotifier", mPhone, mNotifier);

        // Mock TelephonyCountryDetector to trigger callback synchronously upon registration
        doAnswer(invocation -> {
            Handler h = invocation.getArgument(0);
            int what = invocation.getArgument(1);
            // Send message immediately
            Message msg = h.obtainMessage(what, new AsyncResult(null, true, null));
            h.handleMessage(msg);
            return null;
        }).when(mMockCountryDetector).registerForWifiConnectivityStateChanged(any(), anyInt(), any());

        new TestSatelliteController(mContext, Looper.myLooper(), mFeatureFlags);
    }

    @Test
    public void testGetAttachRestrictionReasonsForCarrier_Delegation() {
        doReturn(true).when(mFeatureFlags).satelliteUpsell26q4();
        SatelliteEnablementController mockController = mock(SatelliteEnablementController.class);
        SatelliteEnablementController.setInstance(mockController);

        Set<Integer> expectedRestrictions = new HashSet<>(Arrays.asList(1, 2));
        doReturn(expectedRestrictions).when(mockController).getRestrictions(SUB_ID);

        Set<Integer> actualRestrictions = mSatelliteControllerUT
                .getAttachRestrictionReasonsForCarrier(SUB_ID);
        assertEquals(expectedRestrictions, actualRestrictions);
        verify(mockController).getRestrictions(SUB_ID);
    }

    @Test
    public void testIsSatelliteRestrictedForCarrier_Delegation_Unrestricted() {
        doReturn(true).when(mFeatureFlags).satelliteUpsell26q4();
        SatelliteEnablementController mockController = mock(SatelliteEnablementController.class);
        SatelliteEnablementController.setInstance(mockController);

        // Mock restrictions to be empty
        Set<Integer> restrictions = new HashSet<>();
        doReturn(restrictions).when(mockController).getRestrictions(SUB_ID);

        // Ensure satellite is supported via carrier
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mSatelliteControllerUT.setCallOnlySuperMethod();

        assertFalse(mSatelliteControllerUT.isSatelliteRestrictedForCarrier(SUB_ID));
        // Verify getRestrictions was called (at least once, might be multiple times because of
        // multiple internal calls)
        verify(mockController, atLeastOnce()).getRestrictions(SUB_ID);
    }

    @Test
    public void testIsSatelliteRestrictedForCarrier_Delegation_RestrictedByUser() {
        doReturn(true).when(mFeatureFlags).satelliteUpsell26q4();
        SatelliteEnablementController mockController = mock(SatelliteEnablementController.class);
        SatelliteEnablementController.setInstance(mockController);

        // Mock restrictions to contain USER
        Set<Integer> restrictions =
                new HashSet<>(Arrays.asList(SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        doReturn(restrictions).when(mockController).getRestrictions(SUB_ID);

        // Ensure satellite is supported via carrier
        mCarrierConfigBundle.putBoolean(
                CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        mSatelliteControllerUT.setCallOnlySuperMethod();

        assertTrue(mSatelliteControllerUT.isSatelliteRestrictedForCarrier(SUB_ID));
    }

    @Test
    public void testIsSatelliteEnabledForCarrierAtModem_Delegation() {
        doReturn(true).when(mFeatureFlags).satelliteUpsell26q4();
        AutoModeConnectionController mockController = mock(AutoModeConnectionController.class);
        AutoModeConnectionController.setInstance(mockController);

        doReturn(true).when(mockController).isSatelliteEnabledForCarrierAtModem(SUB_ID);

        assertTrue(mSatelliteControllerUT.isSatelliteEnabledForCarrierAtModem(SUB_ID));
        verify(mockController).isSatelliteEnabledForCarrierAtModem(SUB_ID);
    }
}
