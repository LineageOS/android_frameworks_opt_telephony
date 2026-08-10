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
import static android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID;

import static com.android.internal.telephony.satellite.UpsellNotificationController.EXTRA_SUB_ID;
import static com.android.internal.telephony.satellite.UpsellNotificationController.KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.StatusBarManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.net.Uri;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;
import android.os.PersistableBundle;
import android.os.UserHandle;
import android.provider.Settings;
import android.telephony.CarrierConfigManager;
import android.telephony.CellIdentityLte;
import android.telephony.CellInfoLte;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.NetworkScan;
import android.telephony.NetworkScanRequest;
import android.telephony.ServiceState;
import android.telephony.SubscriptionPlan;
import android.telephony.TelephonyManager;
import android.telephony.TelephonyScanManager.NetworkScanCallback;
import android.telephony.satellite.SatelliteManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;
import android.util.DisplayMetrics;
import android.util.Log;

import com.android.internal.telephony.Phone;
import com.android.internal.telephony.PhoneFactory;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.flags.FeatureFlags;
import com.android.internal.telephony.util.WorkerThread;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class UpsellNotificationControllerTest extends TelephonyTest {
    private static final String TAG = "UpsellNotificationControllerTest";
    private static final int SUB_ID = 1;
    private static final String UPSELL_NOTIFICATION_TAG = "SatelliteUpsell";

    private NotificationManager mMockNotificationManager;
    private SharedPreferences mMockSharedPreferences;
    private SatelliteController mMockSatelliteController;
    private UpsellNotificationController mUpsellNotificationController;
    private static long sFakeElapsedRealtime = 0;
    private Resources mMockResources;

    private static final int EVENT_SERVICE_STATE_CHANGED = 1;
    private static final int EVENT_ACTIVE_DATA_SUB_CHANGED = 2;
    private static final int EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED = 7;
    private static final int EVENT_SCAN_RETRY_TIMER_EXPIRED = 8;
    private static final int EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED = 9;
    private static final String TEST_PURCHASE_APP_PACKAGE = "com.example.test.purchase_package";

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        sFakeElapsedRealtime = 0;

        mMockNotificationManager = mock(NotificationManager.class);
        mMockSharedPreferences = mock(SharedPreferences.class);
        mMockResources = mock(Resources.class);

        doReturn(mMockNotificationManager).when(mContext)
                .getSystemService(Context.NOTIFICATION_SERVICE);
        doReturn(mMockSharedPreferences).when(mContext).getSharedPreferences(anyString(), anyInt());
        doReturn(mMockResources).when(mContext).getResources();

        // Mock for Notification.Builder to avoid NPE
        when(mContext.getApplicationInfo()).thenReturn(new ApplicationInfo());
        DisplayMetrics dm = new DisplayMetrics();
        dm.density = 1.0f;
        doReturn(dm).when(mMockResources).getDisplayMetrics();

        mMockSatelliteController = mock(SatelliteController.class);
        doReturn(Collections.singleton(SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN))
                .when(mMockSatelliteController).getSupportedRadioTechnologies();
        doReturn(mTelephonyManager).when(mTelephonyManager).createForSubscriptionId(anyInt());
        doReturn(true).when(mTelephonyManager).isRadioOn();
        replaceInstance(SatelliteController.class, "sInstance", null, mMockSatelliteController);
        Mockito.doNothing().when(mCarrierConfigManager)
                .registerCarrierConfigChangeListener(any(), any());
        doReturn(SUB_ID).when(mPhone).getSubId();
        mUpsellNotificationController = new TestUpsellNotificationController(
                mContext, mTestableLooper.getLooper(), mFeatureFlags);

        syncInternalFields();
        setActiveDataSubId(SUB_ID);

        Field instance = UpsellNotificationController.class.getDeclaredField("sInstance");
        instance.setAccessible(true);
        instance.set(null, mUpsellNotificationController);
    }

    private void syncInternalFields() throws Exception {
        setPrivateField(mUpsellNotificationController, "mNotificationManager",
                mMockNotificationManager);
        setPrivateField(mUpsellNotificationController, "mSubscriptionManager",
                mSubscriptionManager);
        setPrivateField(mUpsellNotificationController, "mTelephonyManager",
                mTelephonyManager);
        setPrivateField(mUpsellNotificationController, "mSatelliteController",
                mMockSatelliteController);
        setPrivateField(mUpsellNotificationController, "mCarrierConfigManager",
                mCarrierConfigManager);
    }

    @After
    public void tearDown() throws Exception {
        Field instance = UpsellNotificationController.class.getDeclaredField("sInstance");
        instance.setAccessible(true);
        instance.set(null, null);
        super.tearDown();
    }

    @Test
    public void testMake() {
        assertNotNull(mUpsellNotificationController);
    }

    @Test
    public void testInit() throws Exception {
        logd("testInit");

        WorkerThread workerThread = (WorkerThread) WorkerThread.get();
        replaceInstance(HandlerThread.class, "mLooper",
                workerThread, mTestableLooper.getLooper());
        replaceInstance(WorkerThread.class, "sInstance", null, workerThread);
        replaceInstance(UpsellNotificationController.class, "sInstance", null, null);

        clearInvocations(mPhone, mTelephonyManager, mCarrierConfigManager, mContext);

        logd("invoke make");
        UpsellNotificationController controller =
                UpsellNotificationController.make(mContext, mFeatureFlags);
        assertTrue("EVENT_SATELLITE_UPSELL_NOTIFICATION_INIT(10)"
                        + "must be queued after calling make()",
                controller.hasMessages(10 /* EVENT_SATELLITE_UPSELL_NOTIFICATION_INIT */));
        processAllMessages();

        verify(mPhone, times(1)).registerForServiceStateChanged(
                any(UpsellNotificationController.class),
                eq(EVENT_SERVICE_STATE_CHANGED),
                eq(null));

        verify(mCarrierConfigManager, times(1)).registerCarrierConfigChangeListener(
                any(Executor.class),
                any(CarrierConfigManager.CarrierConfigChangeListener.class));

        ArgumentCaptor<IntentFilter> filterCaptor = ArgumentCaptor.forClass(IntentFilter.class);
        verify(mContext).registerReceiver(
                any(BroadcastReceiver.class),
                filterCaptor.capture(),
                eq(Context.RECEIVER_NOT_EXPORTED));

        IntentFilter filter = filterCaptor.getValue();
        assertTrue(filter.hasAction(
                "com.android.internal.telephony.satellite.ACTION_UPSELL_CLICKED"));
        assertTrue(filter.hasAction(
                "com.android.internal.telephony.satellite.ACTION_UPSELL_DISMISSED"));
        assertTrue(filter.hasAction(
                "com.android.internal.telephony.satellite.ACTION_UPSELL_SUPPRESSED"));
    }

    @Test
    public void testInit_cancelsOrphanNotification() throws Exception {
        logd("testInit_cancelsOrphanNotification");

        clearInvocations(mMockNotificationManager);

        // Trigger init via reflection
        Method initMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "init");
        initMethod.setAccessible(true);
        initMethod.invoke(mUpsellNotificationController);
        processAllMessages();

        // Verify cancelAsUser was called to clear orphan notification
        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));
    }

    @Ignore("enable test code after displaySatelliteUpsellNotification is referred")
    @Test
    public void testDisplayUpsellNotification() throws Exception {
        logd("testDisplayUpsellNotification");
        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "displaySatelliteUpsellNotification", int.class);
        method.setAccessible(true);
        // Instead of mocking builder with final methods, we provided Context/Resources in setUp
        method.invoke(mUpsellNotificationController, SUB_ID);

        logd("Check if notifyAsUser is called.");
        verify(mMockNotificationManager).notifyAsUser(any(), anyInt(), any(), any());
    }

    @Test
    public void testDisplayUpsellNotification_Redirection() throws Exception {
        logd("testDisplayUpsellNotification_Redirection");
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE,
                        TEST_PURCHASE_APP_PACKAGE);

        Intent mockLaunchIntent = new Intent("mock.action.LAUNCH");
        doReturn(mockLaunchIntent).when(mPackageManager)
                .getLaunchIntentForPackage(TEST_PURCHASE_APP_PACKAGE);

        setupEligibleState(true);

        // Trigger hysteresis timer expiration message which should display the notification
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        // Verify Package Manager was queried
        verify(mPackageManager).getLaunchIntentForPackage(TEST_PURCHASE_APP_PACKAGE);

        // Verify correct intent was used for PendingIntent
        Intent capturedIntent = ((TestUpsellNotificationController) mUpsellNotificationController)
                .mLastTargetIntent;
        assertNotNull(capturedIntent);
        assertEquals("mock.action.LAUNCH", capturedIntent.getAction());
        assertEquals(SUB_ID, capturedIntent.getIntExtra(
                UpsellNotificationController.EXTRA_SUB_ID, -1));
        assertFalse(capturedIntent.hasExtra("purchase_url"));

        logd("Check if notifyAsUser is called.");
        verify(mMockNotificationManager).notifyAsUser(
                eq(UPSELL_NOTIFICATION_TAG), eq(SatelliteController.NOTIFICATION_ID),
                any(), eq(UserHandle.ALL));
    }

    @Test
    public void testDisplayUpsellNotification_NoPackage_FallbackToSettings() throws Exception {
        logd("testDisplayUpsellNotification_NoPackage_FallbackToSettings");
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE, null);

        setupEligibleState(true);

        // Trigger hysteresis timer expiration message which should display the notification
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        Intent capturedIntent = ((TestUpsellNotificationController) mUpsellNotificationController)
                .mLastTargetIntent;
        assertNotNull(capturedIntent);
        assertEquals(Settings.ACTION_SATELLITE_SETTING, capturedIntent.getAction());
        assertEquals(SUB_ID, capturedIntent.getIntExtra(
                UpsellNotificationController.EXTRA_SUB_ID, -1));
        assertTrue((capturedIntent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        logd("Check if notifyAsUser is called.");
        verify(mMockNotificationManager).notifyAsUser(
                eq(UPSELL_NOTIFICATION_TAG), eq(SatelliteController.NOTIFICATION_ID),
                any(), eq(UserHandle.ALL));
    }

    @Test
    public void testDisplayUpsellNotification_RedirectionResolutionFailed_FallbackToSettings()
            throws Exception {
        logd("testDisplayUpsellNotification_RedirectionResolutionFailed_FallbackToSettings");
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE,
                        TEST_PURCHASE_APP_PACKAGE);

        // Return null to simulate resolution failure
        doReturn(null).when(mPackageManager)
                .getLaunchIntentForPackage(TEST_PURCHASE_APP_PACKAGE);

        setupEligibleState(true);

        // Trigger hysteresis timer expiration message which should display the notification
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        // Verify Package Manager was queried
        verify(mPackageManager).getLaunchIntentForPackage(TEST_PURCHASE_APP_PACKAGE);

        Intent capturedIntent = ((TestUpsellNotificationController) mUpsellNotificationController)
                .mLastTargetIntent;
        assertNotNull(capturedIntent);
        assertEquals(Settings.ACTION_SATELLITE_SETTING, capturedIntent.getAction());
        assertEquals(SUB_ID, capturedIntent.getIntExtra(
                UpsellNotificationController.EXTRA_SUB_ID, -1));
        assertTrue((capturedIntent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        logd("Check if notifyAsUser is called.");
        verify(mMockNotificationManager).notifyAsUser(
                eq(UPSELL_NOTIFICATION_TAG), eq(SatelliteController.NOTIFICATION_ID),
                any(), eq(UserHandle.ALL));
    }

    @Test
    public void testDisplayUpsellNotification_CarrierRedirectUrl() throws Exception {
        logd("testDisplayUpsellNotification_CarrierRedirectUrl");
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE, null);

        setupEligibleState(true);
        setupCarrierConfig(SUB_ID, true, "https://example.com/upsell");

        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        Intent capturedIntent = ((TestUpsellNotificationController) mUpsellNotificationController)
                .mLastTargetIntent;
        assertNotNull(capturedIntent);
        assertEquals(Intent.ACTION_VIEW, capturedIntent.getAction());
        assertEquals("https://example.com/upsell", capturedIntent.getDataString());
        assertTrue((capturedIntent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        logd("Check if notifyAsUser is called.");
        verify(mMockNotificationManager).notifyAsUser(
                eq(UPSELL_NOTIFICATION_TAG), eq(SatelliteController.NOTIFICATION_ID),
                any(), eq(UserHandle.ALL));
    }

    @Test
    public void testGetSatellitePurchaseIntent_Resolution() throws Exception {
        logd("testGetSatellitePurchaseIntent_Resolution");

        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "getSatellitePurchaseIntent", int.class);
        method.setAccessible(true);

        // 1st Priority: Carrier Test App Package
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE,
                        TEST_PURCHASE_APP_PACKAGE);
        Intent mockLaunchIntent = new Intent("mock.action.LAUNCH");
        doReturn(mockLaunchIntent).when(mPackageManager)
                .getLaunchIntentForPackage(TEST_PURCHASE_APP_PACKAGE);

        Intent intent = (Intent) method.invoke(mUpsellNotificationController, SUB_ID);
        assertNotNull(intent);
        assertEquals("mock.action.LAUNCH", intent.getAction());
        assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        // 2nd Priority: Carrier Redirect URL (when package is null/empty)
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE, null);
        setupCarrierConfig(SUB_ID, true, "https://example.com/upsell");

        intent = (Intent) method.invoke(mUpsellNotificationController, SUB_ID);
        assertNotNull(intent);
        assertEquals(Intent.ACTION_VIEW, intent.getAction());
        assertEquals("https://example.com/upsell", intent.getDataString());
        assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        // 3rd Priority (Fallback): Settings Screen (when both package and URL are empty)
        setupCarrierConfig(SUB_ID, true, (String) null); // Clear redirect URL

        intent = (Intent) method.invoke(mUpsellNotificationController, SUB_ID);
        assertNotNull(intent);
        assertEquals(Settings.ACTION_SATELLITE_SETTING, intent.getAction());
        assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test
    public void testDisplayUpsellNotification_NonDebuggable_NoRedirection() throws Exception {
        logd("testDisplayUpsellNotification_NonDebuggable_NoRedirection");
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE,
                        TEST_PURCHASE_APP_PACKAGE);
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setsDebuggable(false);

        String actualPackage = ((TestUpsellNotificationController) mUpsellNotificationController)
                .getSatellitePurchaseAppPackage();
        assertNull(actualPackage);
    }

    @Test
    public void testGetSatellitePurchaseAppPackage_WithDebuggableAndEmptyProperty()
            throws Exception {
        logd("testGetSatellitePurchaseAppPackage_WithDebuggableAndEmptyProperty");
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE, "");

        String actualPackage = ((TestUpsellNotificationController) mUpsellNotificationController)
                .getSatellitePurchaseAppPackage();
        assertNull(actualPackage);
    }


    @Test
    public void testGetSatellitePurchaseAppPackage_WithDebuggableAndPropertySet()
            throws Exception {
        logd("testGetSatellitePurchaseAppPackage_WithDebuggableAndPropertySet");
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE,
                        TEST_PURCHASE_APP_PACKAGE);

        String actualPackage = ((TestUpsellNotificationController) mUpsellNotificationController)
                .getSatellitePurchaseAppPackage();
        assertEquals(TEST_PURCHASE_APP_PACKAGE, actualPackage);
    }

    @Test
    public void testCancelUpsellNotification() throws Exception {
        logd("testCancelUpsellNotification");

        // Set showing state to true so it triggers cancellation
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(true));

        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "cancelSatelliteUpsellNotification", int.class);
        method.setAccessible(true);
        method.invoke(mUpsellNotificationController, SUB_ID);

        logd("Confirm that the notification cancellation API is called");
        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));

        AtomicBoolean flag = (AtomicBoolean) getPrivateField(
                mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing");
        assertFalse(flag.get());
    }

    @Test
    public void testCancelUpsellNotification_whenNotShowing() throws Exception {
        logd("testCancelUpsellNotification_whenNotShowing");

        // Set showing state to false so it does NOT trigger cancellation
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(false));

        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "cancelSatelliteUpsellNotification", int.class);
        method.setAccessible(true);
        method.invoke(mUpsellNotificationController, SUB_ID);

        logd("Confirm that the notification cancellation API is NOT called");
        verify(mMockNotificationManager, never()).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));
    }

    @Test
    public void testIsCellularInService() throws Exception {
        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isCellularInService");
        method.setAccessible(true);

        Phone mockPhone = mock(Phone.class);
        ServiceState ss = mock(ServiceState.class);
        when(mockPhone.getServiceState()).thenReturn(ss);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mockPhone});

        // Case 1: In Service (Voice)
        when(ss.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(ss.getDataRegistrationState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        assertTrue((boolean) method.invoke(mUpsellNotificationController));

        // Case 2: In Service (Data)
        when(ss.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(ss.getDataRegistrationState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        assertTrue((boolean) method.invoke(mUpsellNotificationController));

        // Case 3: OOS
        when(ss.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(ss.getDataRegistrationState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        assertFalse((boolean) method.invoke(mUpsellNotificationController));
    }

    @Test
    public void testGetTnStabilityDurationMillis() throws Exception {
        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "getTnStabilityDurationMillis");
        method.setAccessible(true);

        when(mMockResources.getInteger(anyInt())).thenReturn(1800);
        assertEquals(1800000L, (long) method.invoke(mUpsellNotificationController));

        when(mMockResources.getInteger(anyInt())).thenThrow(new RuntimeException());
        assertEquals(1800000L, (long) method.invoke(mUpsellNotificationController));
    }

    @Test
    public void testStartInServiceStabilityTimer() throws Exception {
        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "startInServiceStabilityTimer", int.class);
        method.setAccessible(true);

        // Case 1: Notification is not showing -> should return early
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(false));
        method.invoke(mUpsellNotificationController, SUB_ID);
        assertFalse(mUpsellNotificationController.hasMessages(
                EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED));

        // Case 2: Notification is showing -> should start timer
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(true));
        when(mMockResources.getInteger(anyInt())).thenReturn(1800);
        method.invoke(mUpsellNotificationController, SUB_ID);
        assertTrue(mUpsellNotificationController.hasMessages(
                EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED));
    }

    @Test
    public void testStartOosHysteresisTimer() throws Exception {
        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "startOosHysteresisTimer", int.class);
        method.setAccessible(true);

        setupCarrierConfig(SUB_ID, true);

        // Case 1: Notification is already showing -> do nothing
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(true));
        method.invoke(mUpsellNotificationController, SUB_ID);
        assertFalse(mUpsellNotificationController.hasMessages(
                EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED));

        // Case 2: Notification not showing -> start timer
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(false));
        method.invoke(mUpsellNotificationController, SUB_ID);
        assertTrue(mUpsellNotificationController.hasMessages(
                EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED));
    }

    @Test
    public void testGetUpsellIneligibilityReason() throws Exception {
        Method method = getMethodInHierarchy(UpsellNotificationController.class,
                "getUpsellEligibilityStatus", int.class);
        method.setAccessible(true);

        setActiveDataSubId(SUB_ID);
        setupCarrierConfig(SUB_ID, true);
        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID)).thenReturn(Collections.emptyList());
        SubscriptionPlan enrollablePlan = createSatelliteSubscriptionPlan(1, 2);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(enrollablePlan));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false)))
                .thenReturn(false);

        // Test INELIGIBLE_AIRPLANE_MODE
        setupRadioPowerOff();
        Object reason = method.invoke(mUpsellNotificationController, SUB_ID);
        assertTrue("Should be AIRPLANE_MODE", reason.toString().contains("AIRPLANE_MODE"));
        setupOosServiceState(SUB_ID);

        // Test INELIGIBLE_WIFI_ON
        setPrivateField(mUpsellNotificationController, "mIsWifiConnected",
                new AtomicBoolean(true));
        reason = method.invoke(mUpsellNotificationController, SUB_ID);
        assertTrue("Should be WIFI_ON", reason.toString().contains("WIFI_ON"));
        setPrivateField(mUpsellNotificationController, "mIsWifiConnected",
                new AtomicBoolean(false));

        // Test INELIGIBLE_CARRIER_NOT_SUPPORTED
        setupCarrierConfig(SUB_ID, false);
        reason = method.invoke(mUpsellNotificationController, SUB_ID);
        assertTrue("Should be CARRIER_NOT_SUPPORTED",
                reason.toString().contains("CARRIER_NOT_SUPPORTED"));
        setupCarrierConfig(SUB_ID, true);

        // Test INELIGIBLE_ALREADY_HAS_PLAN
        SubscriptionPlan activePlan = createSatelliteSubscriptionPlan(
                SubscriptionPlan.SUBSCRIPTION_STATUS_ACTIVE, SubscriptionPlan.PLAN_TYPE_SATELLITE);
        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(activePlan));
        reason = method.invoke(mUpsellNotificationController, SUB_ID);
        assertTrue("Should be ALREADY_HAS_PLAN",
                reason.toString().contains("ALREADY_HAS_PLAN"));
        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID)).thenReturn(Collections.emptyList());

        // Test INELIGIBLE_NO_ENROLLABLE_PLANS
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.emptyList());
        reason = method.invoke(mUpsellNotificationController, SUB_ID);
        assertTrue("Should be NO_ENROLLABLE_PLANS",
                reason.toString().contains("NO_ENROLLABLE_PLANS"));
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(enrollablePlan));

        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(true);
        reason = method.invoke(mUpsellNotificationController, SUB_ID);
        assertTrue("Should be INELIGIBLE_USER_SUPPRESSED",
                reason.toString().contains("INELIGIBLE_USER_SUPPRESSED"));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(false);

        // Test INELIGIBLE_CELLULAR_IN_SERVICE
        setupInServiceState(SUB_ID);
        reason = method.invoke(mUpsellNotificationController, SUB_ID);
        assertTrue("Should be CELLULAR_IN_SERVICE",
                reason.toString().contains("CELLULAR_IN_SERVICE"));
        setupOosServiceState(SUB_ID);

        reason = method.invoke(mUpsellNotificationController, SUB_ID);
        assertTrue("Should be ELIGIBLE",
                reason.toString().contains("ELIGIBLE"));
    }

    @Test
    public void testIsSubscriptionEligibleForSatelliteUpsellNotification() throws Exception {
        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isSubscriptionEligibleForSatelliteUpsellNotification", int.class);
        method.setAccessible(true);

        // INVALID_SUBSCRIPTION_ID should return false
        assertFalse((boolean) method
                .invoke(mUpsellNotificationController, INVALID_SUBSCRIPTION_ID));

        // Setup all criteria to be met
        setupCarrierConfig(SUB_ID, true);
        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID)).thenReturn(Collections.emptyList());
        SubscriptionPlan enrollablePlan = createSatelliteSubscriptionPlan(1, 2);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(enrollablePlan));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(false);

        assertTrue((boolean) method.invoke(mUpsellNotificationController, SUB_ID));

        // Test individual failure cases
        // 1. Carrier not supported
        setupCarrierConfig(SUB_ID, false);
        assertFalse((boolean) method.invoke(mUpsellNotificationController, SUB_ID));
        setupCarrierConfig(SUB_ID, true);

        // 2. Already has active plan
        SubscriptionPlan activePlan = createSatelliteSubscriptionPlan(
                SubscriptionPlan.SUBSCRIPTION_STATUS_ACTIVE, SubscriptionPlan.PLAN_TYPE_SATELLITE);
        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(activePlan));
        assertFalse((boolean) method.invoke(mUpsellNotificationController, SUB_ID));
        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID)).thenReturn(Collections.emptyList());

        // 3. No enrollable plans
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.emptyList());
        assertFalse((boolean) method.invoke(mUpsellNotificationController, SUB_ID));
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(enrollablePlan));

        // 4. User suppressed
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(true);
        assertFalse((boolean) method.invoke(mUpsellNotificationController, SUB_ID));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(false);
    }

    @Test
    public void testGetSatelliteUpsellNotificationSubId() throws Exception {
        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "getSatelliteUpsellNotificationSubId");
        method.setAccessible(true);

        int subId1 = 1;
        int subId2 = 2;
        setActiveDataSubId(subId1);

        Phone mockPhone1 = mock(Phone.class);
        when(mockPhone1.getSubId()).thenReturn(subId1);
        Phone mockPhone2 = mock(Phone.class);
        when(mockPhone2.getSubId()).thenReturn(subId2);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mockPhone1, mockPhone2});

        // Case 1: No eligible subs
        setupCarrierConfig(subId1, false);
        setupCarrierConfig(subId2, false);
        assertEquals(INVALID_SUBSCRIPTION_ID, (int) method.invoke(mUpsellNotificationController));

        // Case 2: Only active data sub (subId1) is eligible
        setupCarrierConfig(subId1, true);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(subId1)).thenReturn(
                Collections.singletonList(createSatelliteSubscriptionPlan(1, 2)));
        assertEquals(subId1, (int) method.invoke(mUpsellNotificationController));

        // Case 3: Only the other sub (subId2) is eligible
        setupCarrierConfig(subId1, false);
        setupCarrierConfig(subId2, true);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(subId2)).thenReturn(
                Collections.singletonList(createSatelliteSubscriptionPlan(1, 2)));
        assertEquals(subId2, (int) method.invoke(mUpsellNotificationController));

        // Case 4: Both are eligible, should return active data subId (subId1)
        setupCarrierConfig(subId1, true);
        assertEquals(subId1, (int) method.invoke(mUpsellNotificationController));
    }

    @Test
    public void testEvaluateSatelliteUpsellNotification() throws Exception {
        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "evaluateSatelliteUpsellNotification");
        method.setAccessible(true);

        UpsellNotificationController spyController =
                org.mockito.Mockito.spy(mUpsellNotificationController);

        // Ensure getSatelliteUpsellNotificationSubId finds an eligible sub
        setupOosServiceState(SUB_ID);
        setActiveDataSubId(SUB_ID);
        setupCarrierConfig(SUB_ID, true);

        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(createSatelliteSubscriptionPlan(1, 2)));

        // Case 1: Transition to ELIGIBLE -> should start OOS Hysteresis timer
        method.invoke(spyController);
        assertTrue(spyController.hasMessages(EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED));

        // Case 2: Transition to INELIGIBLE_CELLULAR_IN_SERVICE -> should start TN stability timer
        setupInServiceState(SUB_ID);
        // Ensure notification is showing for TN stability timer to start
        setPrivateField(spyController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(true));
        method.invoke(spyController);
        assertTrue(spyController.hasMessages(
                EVENT_SATELLITE_UPSELL_TN_RESTORED_STABILITY_TIMER_EXPIRED));
    }

    private void setupCarrierConfig(int subId, boolean supported) throws Exception {
        setupCarrierConfig(subId, supported, 24, 5, 20, null);
    }

    private void setupCarrierConfig(int subId, boolean supported, String redirectUrl)
            throws Exception {
        setupCarrierConfig(subId, supported, 24, 5, 20, redirectUrl);
    }

    private void setupCarrierConfig(int subId, boolean supported, int throttleHours, int maxDaily,
            int maxMonthly) throws Exception {
        setupCarrierConfig(subId, supported, throttleHours, maxDaily, maxMonthly, null);
    }

    private void setupCarrierConfig(int subId, boolean supported, int throttleHours, int maxDaily,
            int maxMonthly, String redirectUrl) throws Exception {
        PersistableBundle config = new PersistableBundle();
        config.putBoolean(KEY_CARRIER_ROAMING_SATELLITE_UPSELL_SUPPORTED_BOOL, supported);
        config.putInt(KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_HYSTERESIS_SEC_INT, 900);
        config.putInt(KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_THROTTLE_HOURS_INT,
                throttleHours);
        config.putInt(KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_DAILY_COUNT_INT,
                maxDaily);
        config.putInt(KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_MONTHLY_COUNT_INT,
                maxMonthly);
        if (redirectUrl != null) {
            config.putString(CarrierConfigManager.KEY_SATELLITE_INFORMATION_REDIRECT_URL_STRING,
                    redirectUrl);
        }

        Field mapField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mCarrierConfigMap");
        mapField.setAccessible(true);
        Map<Integer, PersistableBundle> map =
                (Map<Integer, PersistableBundle>) mapField.get(mUpsellNotificationController);
        if (map == null) {
            map = new ConcurrentHashMap<>();
            mapField.set(mUpsellNotificationController, map);
        }
        map.put(subId, config);
        doReturn(config).when(mCarrierConfigManager).getConfigForSubId(anyInt());
        doReturn(config).when(mCarrierConfigManager).getConfigForSubId(anyInt(),
                (String[]) any());
        doReturn(config).when(mCarrierConfigManager).getConfigForSubId(anyInt(),
                anyString(), anyString(), anyString(), anyString(), anyString());
    }

    private void setupCarrierConfigManagerForScan(int subId, String plmn, int tech, int[] freqs)
            throws Exception {
        PersistableBundle carrierConfigs = new PersistableBundle();
        PersistableBundle satelliteConfigs = new PersistableBundle();
        PersistableBundle plmnConfig = new PersistableBundle();
        plmnConfig.putIntArray(
                CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[]{tech});
        if (freqs != null) {
            plmnConfig.putIntArray(
                    CarrierConfigManager.KEY_SATELLITE_SUPPORTED_FREQUENCIES_INT_ARRAY,
                    freqs);
        }
        satelliteConfigs.putPersistableBundle(plmn, plmnConfig);
        carrierConfigs.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE, satelliteConfigs);
        doReturn(carrierConfigs).when(mCarrierConfigManager).getConfigForSubId(subId);
    }

    private void setActiveDataSubId(int subId) throws Exception {
        Field field = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mActiveDataSubId");
        field.setAccessible(true);
        ((AtomicInteger) field.get(mUpsellNotificationController)).set(subId);
    }

    private void setupOosServiceState(int subId) throws Exception {
        when(mTelephonyManager.isRadioOn()).thenReturn(true);
        Phone mockPhone = mock(Phone.class);
        when(mockPhone.getSubId()).thenReturn(subId);
        when(mockPhone.getPhoneId()).thenReturn(0);
        ServiceState ss = mock(ServiceState.class);
        when(ss.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(ss.getDataRegistrationState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(ss.isUsingNonTerrestrialNetwork()).thenReturn(false);
        when(mockPhone.getServiceState()).thenReturn(ss);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mockPhone});
    }

    private void setupNtnLimitedServiceState(int subId) throws Exception {
        when(mTelephonyManager.isRadioOn()).thenReturn(true);
        Phone mockPhone = mock(Phone.class);
        when(mockPhone.getSubId()).thenReturn(subId);
        when(mockPhone.getPhoneId()).thenReturn(0);
        ServiceState ss = mock(ServiceState.class);
        when(ss.getState()).thenReturn(ServiceState.STATE_EMERGENCY_ONLY);
        when(ss.getDataRegistrationState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(ss.isUsingNonTerrestrialNetwork()).thenReturn(true);
        when(mockPhone.getServiceState()).thenReturn(ss);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mockPhone});
    }

    private void setupEligibleState(boolean ntnLimited) throws Exception {
        setupCarrierConfig(SUB_ID, true);
        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID)).thenReturn(Collections.emptyList());
        SubscriptionPlan plan = createSatelliteSubscriptionPlan(1, 2);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(plan));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(false);
        if (ntnLimited) {
            setupNtnLimitedServiceState(SUB_ID);
        } else {
            setupOosServiceState(SUB_ID);
        }
        setActiveDataSubId(SUB_ID);
        setPrivateField(mUpsellNotificationController, "mIsWifiConnected",
                new AtomicBoolean(false));
    }

    private void setupEligibleState() throws Exception {
        setupEligibleState(false);
    }

    private void setupInServiceState(int subId) throws Exception {
        when(mTelephonyManager.isRadioOn()).thenReturn(true);
        Phone mockPhone = mock(Phone.class);
        when(mockPhone.getSubId()).thenReturn(subId);
        when(mockPhone.getPhoneId()).thenReturn(0);
        ServiceState ss = mock(ServiceState.class);
        when(ss.getState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(ss.getDataRegistrationState()).thenReturn(ServiceState.STATE_IN_SERVICE);
        when(mockPhone.getServiceState()).thenReturn(ss);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mockPhone});
    }

    private void setupRadioPowerOff() throws Exception {
        when(mTelephonyManager.isRadioOn()).thenReturn(false);
        Phone mockPhone = mock(Phone.class);
        when(mockPhone.getSubId()).thenReturn(SUB_ID);
        when(mockPhone.getPhoneId()).thenReturn(0);
        ServiceState ss = mock(ServiceState.class);
        when(ss.getState()).thenReturn(ServiceState.STATE_POWER_OFF);
        when(ss.getDataRegistrationState()).thenReturn(ServiceState.STATE_POWER_OFF);
        when(mockPhone.getServiceState()).thenReturn(ss);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mockPhone});
    }

    private SubscriptionPlan createSatelliteSubscriptionPlan(int status, int type) {
        ZonedDateTime startTime = ZonedDateTime.now(ZoneId.systemDefault());
        ZonedDateTime endTime = ZonedDateTime.now(ZoneId.systemDefault()).plusDays(1);
        SubscriptionPlan plan = SubscriptionPlan.Builder.createNonrecurring(startTime, endTime)
                .setTitle("Test Plan")
                .build();
        try {
            setPrivateField(plan, "mTypes", Collections.singleton(type));
        } catch (Exception e) {
            try {
                setPrivateField(plan, "mPlanType", type);
            } catch (Exception ignored) {
                logd("Could not set plan type via reflection");
            }
        }
        try {
            setPrivateField(plan, "mSubscriptionStatus", status);
        } catch (Exception e) {
            try {
                setPrivateField(plan, "mStatus", status);
            } catch (Exception ignored) {
                logd("Could not set plan status via reflection");
            }
        }
        return plan;
    }

    private void setPrivateField(Object target, String fieldName, Object value) throws Exception {
        Field field = getFieldInHierarchy(target.getClass(), fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private Object getPrivateField(Object target, String fieldName) throws Exception {
        Field field = getFieldInHierarchy(target.getClass(), fieldName);
        field.setAccessible(true);
        return field.get(target);
    }

    private Field getFieldInHierarchy(Class<?> clazz, String fieldName)
            throws NoSuchFieldException {
        Class<?> current = clazz;
        while (current != null) {
            try {
                return current.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException("Field " + fieldName + " not found in " + clazz.getName());
    }

    private Method getMethodInHierarchy(Class<?> clazz, String methodName,
            Class<?>... parameterTypes) throws NoSuchMethodException {
        Class<?> current = clazz;
        while (current != null) {
            try {
                return current.getDeclaredMethod(methodName, parameterTypes);
            } catch (NoSuchMethodException e) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchMethodException("Method " + methodName
                + " not found in " + clazz.getName());
    }

    @Test
    public void testNotificationThrottling_Cooldown() throws Exception {
        logd("testNotificationThrottling_Cooldown");
        setupCarrierConfig(SUB_ID, true, 2 /* throttleHours */, 5 /* maxDaily */,
                20 /* maxMonthly */);

        Method throttledMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isSatelliteUpsellNotificationThrottled", int.class);
        throttledMethod.setAccessible(true);

        // Initially not throttled
        assertFalse((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));

        // Trigger click via broadcast at T=1000
        sFakeElapsedRealtime = 1000;
        Intent intent =
                new Intent("com.android.internal.telephony.satellite.ACTION_UPSELL_CLICKED");
        intent.putExtra(TelephonyManager.EXTRA_SUBSCRIPTION_ID, SUB_ID);
        intent.putExtra("target_intent", new Intent("mock.action.TEST_LANDING"));
        getBroadcastReceiver().onReceive(mContext, intent);
        processAllMessages();

        // Should be throttled now due to cooldown
        assertTrue((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));

        // Advance time by 1 hour (cooldown is 2 hours)
        sFakeElapsedRealtime += 3600 * 1000L;
        assertTrue((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));

        // Advance time by another 1 hour (total 2 hours, cooldown expired)
        sFakeElapsedRealtime += 3600 * 1000L;
        assertFalse((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));
    }

    @Test
    public void testNotificationThrottling_DailyLimit() throws Exception {
        logd("testNotificationThrottling_DailyLimit");
        setupCarrierConfig(SUB_ID, true, 0 /* throttleHours */, 3 /* maxDaily */,
                20 /* maxMonthly */);

        Method throttledMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isSatelliteUpsellNotificationThrottled", int.class);
        throttledMethod.setAccessible(true);

        sFakeElapsedRealtime = 0;

        // Inject 2 notifications (at T=0, T=1h). Limit is 3.
        List<Long> timestamps = new ArrayList<>();
        timestamps.add(0L);
        timestamps.add(3600 * 1000L);
        injectNotificationHistory(SUB_ID, 0, timestamps);

        // Still not throttled (count is 2)
        sFakeElapsedRealtime = 2 * 3600 * 1000L;
        assertFalse((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));

        // Inject 3rd notification (at T=2h). Count is 3.
        timestamps.add(2 * 3600 * 1000L);
        injectNotificationHistory(SUB_ID, 0, timestamps);

        // Should be throttled now.
        assertTrue((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));

        // Advance to 23 hours (from start). Still within 24h window for all 3.
        sFakeElapsedRealtime = 23 * 3600 * 1000L;
        assertTrue((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));

        // Advance to 24.1 hours. 1st notification (at T=0) is now outside 24h window.
        // Active count: 2. Should not be throttled.
        sFakeElapsedRealtime = (long) (24.1 * 3600 * 1000L);
        assertFalse((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));
    }

    @Test
    public void testNotificationThrottling_MonthlyLimit() throws Exception {
        logd("testNotificationThrottling_MonthlyLimit");
        setupCarrierConfig(SUB_ID, true, 0 /* throttleHours */, 10 /* maxDaily */,
                2 /* maxMonthly */);

        Method throttledMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isSatelliteUpsellNotificationThrottled", int.class);
        throttledMethod.setAccessible(true);

        sFakeElapsedRealtime = 0;

        // Inject 1 notification at T=0. Limit is 2.
        List<Long> timestamps = new ArrayList<>();
        timestamps.add(0L);
        injectNotificationHistory(SUB_ID, 0, timestamps);
        assertFalse((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));

        // Inject 2nd at T=1 day. Count is 2.
        timestamps.add(24 * 3600 * 1000L);
        injectNotificationHistory(SUB_ID, 0, timestamps);

        // Should be throttled now.
        assertTrue((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));

        // Advance to 29 days. Still within 30 days window.
        sFakeElapsedRealtime = 29 * 24 * 3600 * 1000L;
        assertTrue((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));

        // Advance to 30.1 days. 1st notification (at T=0) is now outside 30 days window.
        sFakeElapsedRealtime = (long) (30.1 * 24 * 3600 * 1000L);
        assertFalse((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));
    }

    @Test
    public void testNotificationThrottling_Cleanup() throws Exception {
        logd("testNotificationThrottling_Cleanup");
        setupCarrierConfig(SUB_ID, true, 0 /* throttleHours */, 10 /* maxDaily */,
                5 /* maxMonthly */);

        Method throttledMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isSatelliteUpsellNotificationThrottled", int.class);
        throttledMethod.setAccessible(true);

        sFakeElapsedRealtime = 0;

        // Inject 3 notifications
        List<Long> timestamps = new ArrayList<>();
        timestamps.add(0L);
        timestamps.add(1000L);
        timestamps.add(2000L);
        injectNotificationHistory(SUB_ID, 0, timestamps);

        // Verify they are in history
        Field historyMapField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mNotificationHistoryMap");
        historyMapField.setAccessible(true);
        Map<Integer, Object> historyMap =
                (Map<Integer, Object>) historyMapField.get(mUpsellNotificationController);
        assertNotNull(historyMap);
        Object history = historyMap.get(SUB_ID);
        assertNotNull(history);

        Field timestampsField = getFieldInHierarchy(history.getClass(), "notificationTimestamps");
        timestampsField.setAccessible(true);
        List<Long> historyTimestamps = (List<Long>) timestampsField.get(history);
        assertEquals(3, historyTimestamps.size());

        // Advance time past 30 days (30.1 days)
        sFakeElapsedRealtime = (long) (30.1 * 24 * 3600 * 1000L);

        // Trigger throttling check which should clean up
        throttledMethod.invoke(mUpsellNotificationController, SUB_ID);

        // Verify they are cleaned up
        assertEquals(0, historyTimestamps.size());
    }

    @Test
    public void testHandleActionUpsellSuppressed() throws Exception {
        logd("testHandleActionUpsellSuppressed");
        SharedPreferences.Editor mockEditor = mock(SharedPreferences.Editor.class);
        when(mMockSharedPreferences.edit()).thenReturn(mockEditor);
        when(mockEditor.putBoolean(anyString(), anyBoolean())).thenReturn(mockEditor);

        // Set showing state to true to verify it gets cancelled
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(true));

        // Trigger suppressed via broadcast
        Intent intent =
                new Intent("com.android.internal.telephony.satellite.ACTION_UPSELL_SUPPRESSED");
        intent.putExtra(TelephonyManager.EXTRA_SUBSCRIPTION_ID, SUB_ID);
        getBroadcastReceiver().onReceive(mContext, intent);
        processAllMessages();

        // Verify SharedPreferences is updated
        String expectedKey = "satellite_upsell_notification_suppressed_by_user_" + SUB_ID;
        verify(mockEditor).putBoolean(eq(expectedKey), eq(true));
        verify(mockEditor).apply();

        // Verify notification is cancelled
        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));

        // Verify showing state is false
        AtomicBoolean isShowing = (AtomicBoolean) getPrivateField(
                mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing");
        assertFalse(isShowing.get());
    }

    @Test
    public void testHandleActionUpsellClicked() throws Exception {
        logd("testHandleActionUpsellClicked");
        setupCarrierConfig(SUB_ID, true, 2 /* throttleHours */, 5 /* maxDaily */,
                20 /* maxMonthly */);

        // Set showing state to true
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(true));

        sFakeElapsedRealtime = 1000;

        // Trigger click via broadcast
        Intent intent =
                new Intent("com.android.internal.telephony.satellite.ACTION_UPSELL_CLICKED");
        intent.putExtra(TelephonyManager.EXTRA_SUBSCRIPTION_ID, SUB_ID);
        intent.putExtra("target_intent", new Intent("mock.action.TEST_LANDING"));
        getBroadcastReceiver().onReceive(mContext, intent);
        processAllMessages();

        // Verify notification is cancelled
        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));

        // Verify cooldown is active
        Method throttledMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isSatelliteUpsellNotificationThrottled", int.class);
        throttledMethod.setAccessible(true);
        assertTrue((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));
    }

    @Test
    public void testHandleActionUpsellClicked_NullTargetIntentExtra() throws Exception {
        logd("testHandleActionUpsellClicked_NullTargetIntentExtra");
        setupCarrierConfig(SUB_ID, true, 2 /* throttleHours */, 5 /* maxDaily */,
                20 /* maxMonthly */);
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(true));

        sFakeElapsedRealtime = 1000;

        // Send broadcast WITHOUT "target_intent" extra
        Intent intent = new Intent(
                "com.android.internal.telephony.satellite.ACTION_UPSELL_CLICKED");
        intent.putExtra(TelephonyManager.EXTRA_SUBSCRIPTION_ID, SUB_ID);
        getBroadcastReceiver().onReceive(mContext, intent);
        processAllMessages();

        // Verify notification is cancelled and cooldown is active even without intent
        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));
        Method throttledMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isSatelliteUpsellNotificationThrottled", int.class);
        throttledMethod.setAccessible(true);
        assertTrue((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));
    }

    @Test
    public void testHandleActionUpsellClicked_EmptyTargetIntent() throws Exception {
        logd("testHandleActionUpsellClicked_EmptyTargetIntent");
        setupCarrierConfig(SUB_ID, true, 2 /* throttleHours */, 5 /* maxDaily */,
                20 /* maxMonthly */);
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(true));

        sFakeElapsedRealtime = 1000;

        // Send broadcast WITH new Intent() (no action/component)
        Intent intent = new Intent(
                "com.android.internal.telephony.satellite.ACTION_UPSELL_CLICKED");
        intent.putExtra(TelephonyManager.EXTRA_SUBSCRIPTION_ID, SUB_ID);
        intent.putExtra("target_intent", new Intent());
        getBroadcastReceiver().onReceive(mContext, intent);
        processAllMessages();

        // Verify notification is cancelled and cooldown is active
        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));
        Method throttledMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isSatelliteUpsellNotificationThrottled", int.class);
        throttledMethod.setAccessible(true);
        assertTrue((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));
    }

    @Test
    public void testHandleActionUpsellDismissed() throws Exception {
        logd("testHandleActionUpsellDismissed");
        setupCarrierConfig(SUB_ID, true, 2 /* throttleHours */, 5 /* maxDaily */,
                20 /* maxMonthly */);

        // Set showing state to true
        setPrivateField(mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing",
                new AtomicBoolean(true));

        sFakeElapsedRealtime = 1000;

        // Trigger dismiss via broadcast
        Intent intent =
                new Intent("com.android.internal.telephony.satellite.ACTION_UPSELL_DISMISSED");
        intent.putExtra(TelephonyManager.EXTRA_SUBSCRIPTION_ID, SUB_ID);
        getBroadcastReceiver().onReceive(mContext, intent);
        processAllMessages();

        // Verify showing state is false
        AtomicBoolean isShowing = (AtomicBoolean) getPrivateField(
                mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing");
        assertFalse(isShowing.get());

        // Verify cooldown is active
        Method throttledMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isSatelliteUpsellNotificationThrottled", int.class);
        throttledMethod.setAccessible(true);
        assertTrue((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));
    }

    @Test
    public void testNotificationThrottling_InitialStateNoCooldown() throws Exception {
        logd("testNotificationThrottling_InitialStateNoCooldown");
        // Cooldown is 24 hours
        setupCarrierConfig(SUB_ID, true, 24 /* throttleHours */, 5 /* maxDaily */,
                20 /* maxMonthly */);

        Method throttledMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "isSatelliteUpsellNotificationThrottled", int.class);
        throttledMethod.setAccessible(true);

        // Set fake elapsed time to 1 hour (less than 24 hours cooldown)
        sFakeElapsedRealtime = 3600 * 1000L;

        // Initially, no interaction has occurred.
        // Even though elapsed time is less than cooldown, it should NOT be throttled.
        assertFalse((boolean) throttledMethod.invoke(mUpsellNotificationController, SUB_ID));
    }

    private void injectNotificationHistory(int subId, long lastInteraction, List<Long> timestamps)
            throws Exception {
        Field historyMapField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mNotificationHistoryMap");
        historyMapField.setAccessible(true);
        Map<Integer, Object> historyMap =
                (Map<Integer, Object>) historyMapField.get(mUpsellNotificationController);

        Class<?> historyClass = Class.forName(
                "com.android.internal.telephony.satellite"
                        + ".UpsellNotificationController$NotificationHistory");
        Constructor<?> constructor = historyClass.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object history = constructor.newInstance();

        Field lastInteractionField = getFieldInHierarchy(historyClass,
                "lastUserInteractionTimeMillis");
        lastInteractionField.setAccessible(true);
        lastInteractionField.set(history, lastInteraction);

        Field timestampsField = getFieldInHierarchy(historyClass, "notificationTimestamps");
        timestampsField.setAccessible(true);
        List<Long> historyTimestamps = (List<Long>) timestampsField.get(history);
        historyTimestamps.addAll(timestamps);

        historyMap.put(subId, history);
    }

    private BroadcastReceiver getBroadcastReceiver() throws Exception {
        return (BroadcastReceiver) getPrivateField(
                mUpsellNotificationController, "mNotificationInteractionBroadcastReceiver");
    }

    @Test
    public void testSatelliteNetworkScan_NtnLimitedService_DirectNotification() throws Exception {
        logd("testSatelliteNetworkScan_NtnLimitedService_DirectNotification");

        // 1. Setup environment and carrier config to be eligible
        setActiveDataSubId(SUB_ID);
        setupCarrierConfig(SUB_ID, true);

        // Mock subscription plans to make it eligible
        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID))
                .thenReturn(Collections.emptyList());
        SubscriptionPlan enrollablePlan = createSatelliteSubscriptionPlan(1, 2);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(enrollablePlan));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(false);

        // Setup NTN Limited Service state
        when(mTelephonyManager.isRadioOn()).thenReturn(true);
        Phone mockPhone = mock(Phone.class);
        when(mockPhone.getSubId()).thenReturn(SUB_ID);
        when(mockPhone.getPhoneId()).thenReturn(0);

        ServiceState ss = mock(ServiceState.class);
        when(ss.getState()).thenReturn(ServiceState.STATE_EMERGENCY_ONLY);
        when(ss.getDataRegistrationState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(ss.isUsingNonTerrestrialNetwork()).thenReturn(true);
        when(ss.getOperatorNumeric()).thenReturn("123456");
        when(mockPhone.getServiceState()).thenReturn(ss);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mockPhone});

        // 2. Trigger hysteresis timer expiration
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        // 3. Verify that notification is displayed immediately
        verify(mMockNotificationManager).notifyAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                any(),
                eq(UserHandle.ALL)
        );

        // Verify that NO network scan was requested
        verify(mTelephonyManager, times(0)).requestNetworkScan(any(), any(), any());
    }

    @Test
    public void testOosHysteresisTimerExpired_TriggersScan() throws Exception {
        logd("testOosHysteresisTimerExpired_TriggersScan");
        setupEligibleState(false); // ntnLimited = false -> OOS

        TestUpsellNotificationController testController =
                (TestUpsellNotificationController) mUpsellNotificationController;
        assertFalse(testController.mStartSatelliteNetworkScanCalled);

        // Trigger hysteresis timer expiration message
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        assertTrue(testController.mStartSatelliteNetworkScanCalled);
        assertEquals(SUB_ID, testController.mStartSatelliteNetworkScanSubId);
    }

    @Test
    public void testSatelliteNetworkScan_Oos_Success() throws Exception {
        logd("testSatelliteNetworkScan_Oos_Success");

        // 1. Setup environment and carrier config
        setActiveDataSubId(SUB_ID);
        setupCarrierConfig(SUB_ID, true);

        // Mock subscription plans to make it eligible
        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID))
                .thenReturn(Collections.emptyList());
        SubscriptionPlan enrollablePlan = createSatelliteSubscriptionPlan(1, 2);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(enrollablePlan));

        // Mock carrier config for the helper (so it builds a valid request)
        PersistableBundle carrierConfigs = new PersistableBundle();
        PersistableBundle satelliteConfigs = new PersistableBundle();
        PersistableBundle plmnConfig = new PersistableBundle();
        plmnConfig.putIntArray(
                CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[]{SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN});
        plmnConfig.putIntArray(
                CarrierConfigManager.KEY_SATELLITE_SUPPORTED_FREQUENCIES_INT_ARRAY,
                new int[]{1000, 2000});
        satelliteConfigs.putPersistableBundle("123456", plmnConfig);
        carrierConfigs.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE, satelliteConfigs);
        doReturn(carrierConfigs).when(mCarrierConfigManager).getConfigForSubId(SUB_ID);

        // Mock getPurchaseCapablePlmns to return the PLMN
        when(mMockSatelliteController.getPurchaseCapablePlmns(SUB_ID))
                .thenReturn(List.of("123456"));

        // Mock getSupportedSatelliteServicesForPlmn to return non-empty list for partner PLMN
        when(mMockSatelliteController.getSupportedSatelliteServicesForPlmn(
                SUB_ID, "123456"))
                .thenReturn(List.of(NetworkRegistrationInfo.SERVICE_TYPE_DATA));

        // Mock TelephonyManager.createForSubscriptionId to return itself
        when(mTelephonyManager.createForSubscriptionId(anyInt())).thenReturn(mTelephonyManager);

        // Mock TelephonyManager.requestNetworkScan to capture the callback
        ArgumentCaptor<NetworkScanRequest> scanRequestCaptor =
                ArgumentCaptor.forClass(NetworkScanRequest.class);
        ArgumentCaptor<NetworkScanCallback> callbackCaptor =
                ArgumentCaptor.forClass(NetworkScanCallback.class);
        NetworkScan mockNetworkScan = mock(NetworkScan.class);
        when(mTelephonyManager.requestNetworkScan(scanRequestCaptor.capture(),
                any(Executor.class), callbackCaptor.capture()))
                .thenReturn(mockNetworkScan);

        // Setup OOS state to trigger complete OOS scan (isTnLimited = false)
        setupOosServiceState(SUB_ID);

        // 2. Trigger hysteresis timer expiration
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        // Verify that scan was requested
        verify(mTelephonyManager).requestNetworkScan(any(), any(), any());
        assertNotNull(scanRequestCaptor.getValue());
        assertEquals(NetworkScanRequest.SCAN_TYPE_ONE_SHOT,
                scanRequestCaptor.getValue().getScanType());

        // 3. Inject real CellInfo results with matching partner PLMN
        CellIdentityLte cellIdentity = new CellIdentityLte(
                1, 1, 1, 1, new int[]{}, 0, "123", "456", "alphaLong", "alphaShort",
                Collections.emptyList(), null);
        CellInfoLte realCellInfo = new CellInfoLte();
        realCellInfo.setCellIdentity(cellIdentity);

        NetworkScanCallback capturedCallback = callbackCaptor.getValue();
        assertNotNull(capturedCallback);

        capturedCallback.onResults(List.of(realCellInfo));
        processAllMessages();

        // 4. Verify that notification is displayed
        verify(mMockNotificationManager).notifyAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                any(),
                eq(UserHandle.ALL)
        );

        // Verify that scan is stopped after finding the network
        verify(mockNetworkScan).stopScan();
    }

    @Test
    public void testSatelliteNetworkScan_TnLimited_Success() throws Exception {
        logd("testSatelliteNetworkScan_TnLimited_Success");

        // 1. Setup environment and carrier config to be eligible
        setActiveDataSubId(SUB_ID);
        setupCarrierConfig(SUB_ID, true);

        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID))
                .thenReturn(Collections.emptyList());
        SubscriptionPlan enrollablePlan = createSatelliteSubscriptionPlan(1, 2);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(enrollablePlan));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(false);

        setupCarrierConfigManagerForScan(SUB_ID, "123456",
                SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN, new int[]{1000, 2000});

        // Mock getPurchaseCapablePlmns to return the PLMN
        when(mMockSatelliteController.getPurchaseCapablePlmns(eq(SUB_ID)))
                .thenReturn(List.of("123456"));

        // Mock getSupportedSatelliteServicesForPlmn to return SMS (purchasable)
        when(mMockSatelliteController.getSupportedSatelliteServicesForPlmn(
                eq(SUB_ID), eq("123456")))
                .thenReturn(List.of(NetworkRegistrationInfo.SERVICE_TYPE_SMS));

        // Mock requestNetworkScan
        ArgumentCaptor<NetworkScanRequest> scanRequestCaptor =
                ArgumentCaptor.forClass(NetworkScanRequest.class);
        ArgumentCaptor<NetworkScanCallback> callbackCaptor =
                ArgumentCaptor.forClass(NetworkScanCallback.class);
        NetworkScan mockNetworkScan = mock(NetworkScan.class);
        when(mTelephonyManager.requestNetworkScan(scanRequestCaptor.capture(),
                any(Executor.class), callbackCaptor.capture()))
                .thenReturn(mockNetworkScan);

        // Setup TN Limited state (any Phone in STATE_EMERGENCY_ONLY)
        when(mTelephonyManager.isRadioOn()).thenReturn(true);
        Phone mockPhone = mock(Phone.class);
        when(mockPhone.getSubId()).thenReturn(SUB_ID);
        when(mockPhone.getPhoneId()).thenReturn(0);
        ServiceState ss = mock(ServiceState.class);
        when(ss.getState()).thenReturn(ServiceState.STATE_EMERGENCY_ONLY);
        when(ss.getDataRegistrationState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mockPhone.getServiceState()).thenReturn(ss);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mockPhone});

        // 2. Trigger hysteresis timer expiration
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        // Verify that scan was requested with isTnLimited = true
        verify(mTelephonyManager).requestNetworkScan(any(), any(), any());

        // 3. Inject real CellInfo results with matching partner PLMN
        CellIdentityLte cellIdentity = new CellIdentityLte(
                1, 1, 1, 1, new int[]{}, 0, "123", "456", "alphaLong", "alphaShort",
                Collections.emptyList(), null);
        CellInfoLte realCellInfo = new CellInfoLte();
        realCellInfo.setCellIdentity(cellIdentity);

        NetworkScanCallback capturedCallback = callbackCaptor.getValue();
        assertNotNull(capturedCallback);

        capturedCallback.onResults(List.of(realCellInfo));
        processAllMessages();

        // 4. Verify that notification is displayed
        verify(mMockNotificationManager).notifyAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                any(),
                eq(UserHandle.ALL)
        );

        verify(mockNetworkScan).stopScan();
    }

    @Test
    public void testScanFailure_SchedulesExponentialRetry() throws Exception {
        logd("testScanFailure_SchedulesExponentialRetry");

        // 1. Setup environment and carrier config to be eligible
        setupEligibleState(true);

        setupCarrierConfigManagerForScan(SUB_ID, "123456",
                SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN, new int[]{1000, 2000});
        // Mock getPurchaseCapablePlmns to return the PLMN
        when(mMockSatelliteController.getPurchaseCapablePlmns(eq(SUB_ID)))
                .thenReturn(List.of("123456"));

        // Mock requestNetworkScan to capture callback
        ArgumentCaptor<NetworkScanRequest> scanRequestCaptor =
                ArgumentCaptor.forClass(NetworkScanRequest.class);
        ArgumentCaptor<NetworkScanCallback> callbackCaptor =
                ArgumentCaptor.forClass(NetworkScanCallback.class);
        NetworkScan mockNetworkScan = mock(NetworkScan.class);
        when(mTelephonyManager.requestNetworkScan(scanRequestCaptor.capture(),
                any(Executor.class), callbackCaptor.capture()))
                .thenReturn(mockNetworkScan);

        // Setup OOS state
        setupOosServiceState(SUB_ID);

        // 2. Trigger hysteresis timer expiration to start first scan
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        verify(mTelephonyManager, times(1)).requestNetworkScan(any(), any(), any());
        NetworkScanCallback capturedCallback = callbackCaptor.getValue();
        assertNotNull(capturedCallback);

        // 3. Trigger onError for first scan (attempt 0)
        // This should schedule retry in 300s (calculateBackoffDelay(0) = 300)
        clearInvocations(mTelephonyManager);
        capturedCallback.onError(NetworkScan.ERROR_MODEM_ERROR);
        processAllMessages();

        // Verify that retry timer is scheduled
        assertTrue(mUpsellNotificationController.hasMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED));

        // 4. Force trigger the 1st retry timer
        mUpsellNotificationController.removeMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED);
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SCAN_RETRY_TIMER_EXPIRED, Integer.valueOf(SUB_ID)));
        processAllMessages();

        // Verify second scan requested
        verify(mTelephonyManager, times(1)).requestNetworkScan(any(), any(), any());

        // Trigger onError for second scan (attempt 1)
        // Retry in 600s (calculateBackoffDelay(1) = 600)
        capturedCallback = callbackCaptor.getAllValues().get(
                callbackCaptor.getAllValues().size() - 1);
        clearInvocations(mTelephonyManager);
        capturedCallback.onError(NetworkScan.ERROR_MODEM_ERROR);
        processAllMessages();

        assertTrue(mUpsellNotificationController.hasMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED));

        // Force trigger the 2nd retry timer
        mUpsellNotificationController.removeMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED);
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SCAN_RETRY_TIMER_EXPIRED, Integer.valueOf(SUB_ID)));
        processAllMessages();

        // Verify third scan requested
        verify(mTelephonyManager, times(1)).requestNetworkScan(any(), any(), any());
    }

    @Test
    public void testDdsSwap_CancelsActiveScanAndRetry() throws Exception {
        logd("testDdsSwap_CancelsActiveScanAndRetry");
        int subId1 = SUB_ID;
        int subId2 = SUB_ID + 1;

        setupEligibleState(false);
        setActiveDataSubId(subId1);

        setupCarrierConfigManagerForScan(subId1, "123456",
                SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN, new int[]{1000, 2000});
        when(mMockSatelliteController.getPurchaseCapablePlmns(eq(subId1)))
                .thenReturn(List.of("123456"));

        // Mock requestNetworkScan to capture callback
        ArgumentCaptor<NetworkScanCallback> callbackCaptor =
                ArgumentCaptor.forClass(NetworkScanCallback.class);
        NetworkScan mockNetworkScan = mock(NetworkScan.class);
        when(mTelephonyManager.requestNetworkScan(any(), any(), callbackCaptor.capture()))
                .thenReturn(mockNetworkScan);

        // Trigger hysteresis expiration to start scan
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(subId1)));
        processAllMessages();

        verify(mTelephonyManager, times(1)).requestNetworkScan(any(), any(), any());
        NetworkScanCallback capturedCallback = callbackCaptor.getValue();
        assertNotNull(capturedCallback);

        // Trigger scan error to schedule retry timer
        capturedCallback.onError(NetworkScan.ERROR_MODEM_ERROR);
        processAllMessages();

        assertTrue(mUpsellNotificationController.hasMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED));

        // Send active data sub change to subId2
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(2, subId2, 0));
        processAllMessages();

        assertFalse(mUpsellNotificationController.hasMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED));
    }

    @Test
    public void testTerrestrialNetworkRestored_CancelsScanAndRetries() throws Exception {
        logd("testTerrestrialNetworkRestored_CancelsScanAndRetries");

        // 1. Setup environment and carrier config to be eligible
        setActiveDataSubId(SUB_ID);
        setupCarrierConfig(SUB_ID, true);

        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID))
                .thenReturn(Collections.emptyList());
        SubscriptionPlan enrollablePlan = createSatelliteSubscriptionPlan(1, 2);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(enrollablePlan));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(false);

        setupCarrierConfigManagerForScan(SUB_ID, "123456",
                SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN, new int[]{1000, 2000});
        when(mMockSatelliteController.getPurchaseCapablePlmns(eq(SUB_ID)))
                .thenReturn(List.of("123456"));

        // Mock requestNetworkScan
        ArgumentCaptor<NetworkScanRequest> scanRequestCaptor =
                ArgumentCaptor.forClass(NetworkScanRequest.class);
        ArgumentCaptor<NetworkScanCallback> callbackCaptor =
                ArgumentCaptor.forClass(NetworkScanCallback.class);
        NetworkScan mockNetworkScan = mock(NetworkScan.class);
        when(mTelephonyManager.requestNetworkScan(scanRequestCaptor.capture(),
                any(Executor.class), callbackCaptor.capture())).thenReturn(mockNetworkScan);

        // Setup OOS state
        setupOosServiceState(SUB_ID);

        // 2. Trigger hysteresis timer expiration to start scan
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        verify(mTelephonyManager, times(1)).requestNetworkScan(any(), any(), any());
        NetworkScanCallback capturedCallback = callbackCaptor.getValue();

        // 3. Trigger onError to schedule retry
        capturedCallback.onError(NetworkScan.ERROR_MODEM_ERROR);
        processAllMessages();
        assertTrue(mUpsellNotificationController.hasMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED));

        // 4. Mock terrestrial network restored (In Service)
        setupInServiceState(SUB_ID);

        // Call cancelSatelliteUpsellNotification (which should call stopSatelliteNetworkScan)
        Method cancelMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "cancelSatelliteUpsellNotification", int.class);
        cancelMethod.setAccessible(true);
        cancelMethod.invoke(mUpsellNotificationController, SUB_ID);
        processAllMessages();

        // Verify that retry timer is cancelled
        assertFalse(mUpsellNotificationController.hasMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED));

        // 5. Move time forward past delay (300s) and verify NO scan is triggered
        clearInvocations(mTelephonyManager);
        mTestableLooper.moveTimeForward(300000);
        processAllMessages();
        verify(mTelephonyManager, times(0)).requestNetworkScan(any(), any(), any());
    }

    @Test
    public void testActiveDataSubChanged_CancelsExistingRetryTimer() throws Exception {
        logd("testActiveDataSubChanged_CancelsExistingRetryTimer");

        // 1. Setup environment and carrier config for SUB_ID
        setActiveDataSubId(SUB_ID);
        setupCarrierConfig(SUB_ID, true);

        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID))
                .thenReturn(Collections.emptyList());
        SubscriptionPlan enrollablePlan = createSatelliteSubscriptionPlan(1, 2);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(enrollablePlan));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(false);

        setupCarrierConfigManagerForScan(SUB_ID, "123456",
                SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN, new int[]{1000, 2000});
        when(mMockSatelliteController.getPurchaseCapablePlmns(eq(SUB_ID)))
                .thenReturn(List.of("123456"));

        // Mock requestNetworkScan
        ArgumentCaptor<NetworkScanCallback> callbackCaptor =
                ArgumentCaptor.forClass(NetworkScanCallback.class);
        NetworkScan mockNetworkScan = mock(NetworkScan.class);
        when(mTelephonyManager.requestNetworkScan(any(), any(), callbackCaptor.capture()))
                .thenReturn(mockNetworkScan);

        // Setup OOS state
        setupOosServiceState(SUB_ID);

        // Trigger hysteresis timer expiration to start scan
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        verify(mTelephonyManager, times(1)).requestNetworkScan(any(), any(), any());
        NetworkScanCallback capturedCallback = callbackCaptor.getValue();

        // Trigger onError to schedule retry
        capturedCallback.onError(NetworkScan.ERROR_MODEM_ERROR);
        processAllMessages();
        assertTrue(mUpsellNotificationController.hasMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED));

        // 2. Switch Default Data SubId to SUB_ID + 1 (another SIM)
        int otherSubId = SUB_ID + 1;
        // Send EVENT_ACTIVE_DATA_SUB_CHANGED to trigger cleanups
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_ACTIVE_DATA_SUB_CHANGED, otherSubId, 0));
        processAllMessages();
        setActiveDataSubId(otherSubId);

        // 3. Verify that old SUB_ID's retry timer is cancelled
        assertFalse(mUpsellNotificationController.hasMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED));
    }

    @Test
    public void testActiveDataSubChanged_CancelsActiveNotification() throws Exception {
        logd("testActiveDataSubChanged_CancelsActiveNotification");

        // 1. Setup environment and show notification on SUB_ID
        setActiveDataSubId(SUB_ID);
        setupCarrierConfig(SUB_ID, true);

        // Mock resources to return non-null titles
        doReturn("Title").when(mMockResources).getString(
                eq(com.android.internal.R.string.satellite_upsell_notification_title));
        doReturn("Summary").when(mMockResources).getString(
                eq(com.android.internal.R.string.satellite_upsell_notification_summary));
        doReturn("Don't show again").when(mMockResources).getText(
                eq(com.android.internal.R.string.satellite_upsell_notification_suppress));

        // Trigger notification display via reflection
        Method displayMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "displaySatelliteUpsellNotification", int.class);
        displayMethod.setAccessible(true);
        displayMethod.invoke(mUpsellNotificationController, SUB_ID);
        processAllMessages();

        // Verify showing flag is true and notification is posted
        AtomicBoolean flag = (AtomicBoolean) getPrivateField(
                mUpsellNotificationController, "mIsSatelliteUpsellNotificationShowing");
        assertTrue(flag.get());
        verify(mMockNotificationManager).notifyAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                any(),
                eq(UserHandle.ALL));

        // 2. Switch Default Data SubId to SUB_ID + 1 (another SIM)
        int otherSubId = SUB_ID + 1;
        // Send EVENT_ACTIVE_DATA_SUB_CHANGED to trigger cleanups
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_ACTIVE_DATA_SUB_CHANGED, otherSubId, 0));
        processAllMessages();

        // 3. Verify that old SUB_ID's notification is cancelled
        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));
        assertFalse(flag.get());
    }

    @Test
    public void testScanCompleteWithoutMatch_SchedulesRetry() throws Exception {
        logd("testScanCompleteWithoutMatch_SchedulesRetry");

        // 1. Setup environment and carrier config for SUB_ID
        setActiveDataSubId(SUB_ID);
        setupCarrierConfig(SUB_ID, true);

        when(mSubscriptionManager.getSubscriptionPlans(SUB_ID))
                .thenReturn(Collections.emptyList());
        SubscriptionPlan enrollablePlan = createSatelliteSubscriptionPlan(1, 2);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(SUB_ID)).thenReturn(
                Collections.singletonList(enrollablePlan));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(false);

        setupCarrierConfigManagerForScan(SUB_ID, "123456",
                SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN, new int[]{1000, 2000});
        when(mMockSatelliteController.getPurchaseCapablePlmns(eq(SUB_ID)))
                .thenReturn(List.of("123456"));

        // Mock requestNetworkScan
        ArgumentCaptor<NetworkScanCallback> callbackCaptor =
                ArgumentCaptor.forClass(NetworkScanCallback.class);
        NetworkScan mockNetworkScan = mock(NetworkScan.class);
        when(mTelephonyManager.requestNetworkScan(any(), any(), callbackCaptor.capture()))
                .thenReturn(mockNetworkScan);

        // Setup OOS state
        setupOosServiceState(SUB_ID);

        // Trigger hysteresis timer expiration to start scan
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        verify(mTelephonyManager, times(1)).requestNetworkScan(any(), any(), any());
        NetworkScanCallback capturedCallback = callbackCaptor.getValue();
        assertNotNull(capturedCallback);

        // 2. Trigger onComplete without sending any matching results
        capturedCallback.onComplete();
        processAllMessages();

        // 3. Verify retry timer is scheduled (completion without a match is treated as failure)
        assertTrue(mUpsellNotificationController.hasMessages(EVENT_SCAN_RETRY_TIMER_EXPIRED));
    }

    @Test
    public void testScanFailure_MaxAttemptsReached_StopsRetries() throws Exception {
        logd("testScanFailure_MaxAttemptsReached_StopsRetries");

        // 1. Setup environment and carrier config for SUB_ID
        setActiveDataSubId(SUB_ID);
        setupCarrierConfig(SUB_ID, true, 0 /* throttleHours */,
                5 /* maxDaily */, 20 /* maxMonthly */);

        when(mSubscriptionManager.getSubscriptionPlans(anyInt()))
                .thenReturn(Collections.emptyList());
        SubscriptionPlan enrollablePlan = createSatelliteSubscriptionPlan(1, 2);
        when(mSubscriptionManager.getEnrollableSubscriptionPlans(anyInt())).thenReturn(
                Collections.singletonList(enrollablePlan));
        when(mMockSharedPreferences.getBoolean(anyString(), eq(false))).thenReturn(false);

        // Restore context safety
        setupCarrierConfig(SUB_ID, true, 0 /* throttleHours */,
                5 /* maxDaily */, 20 /* maxMonthly */);
        setupCarrierConfigManagerForScan(SUB_ID, "123456",
                SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN, new int[]{1000, 2000});
        when(mMockSatelliteController.getPurchaseCapablePlmns(eq(SUB_ID)))
                .thenReturn(List.of("123456"));

        // Mock requestNetworkScan with Answer to capture all callbacks safely
        List<NetworkScanCallback> activeCallbacks = new ArrayList<>();
        NetworkScan mockNetworkScan = mock(NetworkScan.class);
        when(mTelephonyManager.requestNetworkScan(any(), any(), any()))
                .thenAnswer(invocation -> {
                    NetworkScanCallback cb = invocation.getArgument(2);
                    activeCallbacks.add(cb);
                    return mockNetworkScan;
                });

        // Setup OOS state
        setupOosServiceState(SUB_ID);

        // First scan (Attempt 0)
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(SUB_ID)));
        processAllMessages();

        // We run 6 failure loops to reach MAX_SCAN_ATTEMPTS (5)
        for (int i = 0; i < 6; i++) {
            NetworkScanCallback callback = activeCallbacks.get(i);
            assertNotNull(callback);

            callback.onError(NetworkScan.ERROR_MODEM_ERROR);
            processAllMessages();

            // For attempts 0 to 5 (i = 0 to 4), retry should be scheduled next
            if (i < 5) {
                assertTrue(mUpsellNotificationController.hasMessages(
                        EVENT_SCAN_RETRY_TIMER_EXPIRED, Integer.valueOf(SUB_ID)));
                mTestableLooper.moveTimeForward(36000000); // 10 hours
                processAllMessages();
            }
        }

        // Verify counter has reached MAX_SCAN_ATTEMPTS (5)
        Field scanAttemptCountField = getFieldInHierarchy(
                UpsellNotificationController.class, "mScanAttemptCount");
        scanAttemptCountField.setAccessible(true);
        java.util.concurrent.atomic.AtomicInteger scanAttemptCount =
                (java.util.concurrent.atomic.AtomicInteger) scanAttemptCountField.get(
                        mUpsellNotificationController);
        assertEquals(5, scanAttemptCount.get());

        // On the 6th failure, retry should NOT be scheduled
        assertFalse(mUpsellNotificationController.hasMessages(
                EVENT_SCAN_RETRY_TIMER_EXPIRED, Integer.valueOf(SUB_ID)));
    }

    private Object getActiveScanCallback() throws Exception {
        Field field = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mActiveNetworkScanCallback");
        field.setAccessible(true);
        return ((java.util.concurrent.atomic.AtomicReference<?>)
                field.get(mUpsellNotificationController)).get();
    }

    @Test
    public void testStaleScanCallbackResults_AreIgnoredAfterCancellation() throws Exception {
        logd("testStaleScanCallbackResults_AreIgnoredAfterCancellation");
        int subId = SUB_ID;

        setupEligibleState(false);
        setupCarrierConfigManagerForScan(subId, "123456",
                SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN, new int[]{1000, 2000});
        when(mMockSatelliteController.getPurchaseCapablePlmns(eq(subId)))
                .thenReturn(List.of("123456"));
        ArgumentCaptor<NetworkScanCallback> callbackCaptor =
                ArgumentCaptor.forClass(NetworkScanCallback.class);
        NetworkScan mockNetworkScan = mock(NetworkScan.class);
        when(mTelephonyManager.requestNetworkScan(any(), any(), callbackCaptor.capture()))
                .thenReturn(mockNetworkScan);
        mUpsellNotificationController.sendMessage(
                mUpsellNotificationController.obtainMessage(
                        EVENT_SATELLITE_UPSELL_OOS_HYSTERESIS_TIMER_EXPIRED,
                        Integer.valueOf(subId)));
        processAllMessages();
        Object callback = getActiveScanCallback();
        assertNotNull(callback);

        Method isCanceledMethod = callback.getClass().getDeclaredMethod("isCanceled");
        isCanceledMethod.setAccessible(true);
        assertFalse((boolean) isCanceledMethod.invoke(callback));

        java.lang.reflect.Method stopScanMethod = UpsellNotificationController.class
                .getDeclaredMethod("stopSatelliteNetworkScan");
        stopScanMethod.setAccessible(true);
        stopScanMethod.invoke(mUpsellNotificationController);
        assertTrue((boolean) isCanceledMethod.invoke(callback));

        CellIdentityLte cellIdentity = new CellIdentityLte(
                1, 1, 1, 1, new int[]{}, 0, "123", "456", "alphaLong", "alphaShort",
                Collections.emptyList(), null);
        CellInfoLte realCellInfo = new CellInfoLte();
        realCellInfo.setCellIdentity(cellIdentity);

        clearInvocations(mMockNotificationManager);

        Method onResultsMethod = callback.getClass().getDeclaredMethod("onResults", List.class);
        onResultsMethod.setAccessible(true);
        onResultsMethod.invoke(callback, List.of(realCellInfo));
        processAllMessages();

        verify(mMockNotificationManager, times(0)).notifyAsUser(
                eq(SatelliteController.NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                any(),
                eq(UserHandle.ALL)
        );
    }

    @Test
    public void testDisplayUpsellNotification_Actions() throws Exception {
        logd("testDisplayUpsellNotification_Actions");

        // Mock resources to return non-null action titles
        doReturn("Learn More").when(mMockResources).getText(anyInt());
        doReturn("Title").when(mMockResources).getString(anyInt());

        setupCarrierConfig(SUB_ID, true, 2 /* throttleHours */, 5 /* maxDaily */,
                20 /* maxMonthly */);

        // 1st Priority: Carrier Test App Package
        ((TestUpsellNotificationController) mUpsellNotificationController)
                .setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE,
                        TEST_PURCHASE_APP_PACKAGE);
        Intent mockLaunchIntent = new Intent("mock.action.LAUNCH");
        doReturn(mockLaunchIntent).when(mPackageManager)
                .getLaunchIntentForPackage(TEST_PURCHASE_APP_PACKAGE);

        // Trigger notification display via reflection
        Method displayMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "displaySatelliteUpsellNotification", int.class);
        displayMethod.setAccessible(true);
        displayMethod.invoke(mUpsellNotificationController, SUB_ID);
        processAllMessages();

        // Capture the notification
        ArgumentCaptor<Notification> notificationCaptor =
                ArgumentCaptor.forClass(Notification.class);
        verify(mMockNotificationManager).notifyAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                notificationCaptor.capture(),
                eq(UserHandle.ALL));

        Notification notification = notificationCaptor.getValue();
        assertNotNull(notification);

        // Verify actions
        assertNotNull(notification.actions);
        assertEquals(2, notification.actions.length);

        // Verify Action 1: Learn More
        Notification.Action action1 = notification.actions[0];
        assertNotNull(action1.title);
        assertNotNull(action1.actionIntent);

        // Verify Action 2: Don't show again
        Notification.Action action2 = notification.actions[1];
        assertNotNull(action2.title);
        assertNotNull(action2.actionIntent);
    }

    @Test
    public void testDisplayUpsellNotification_DeleteIntent() throws Exception {
        logd("testDisplayUpsellNotification_DeleteIntent");

        // Mock resources to return non-null titles
        doReturn("Title").when(mMockResources).getString(
                eq(com.android.internal.R.string.satellite_upsell_notification_title));
        doReturn("Summary").when(mMockResources).getString(
                eq(com.android.internal.R.string.satellite_upsell_notification_summary));
        doReturn("Don't show again").when(mMockResources).getText(
                eq(com.android.internal.R.string.satellite_upsell_notification_suppress));

        // Trigger notification display via reflection
        Method displayMethod = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "displaySatelliteUpsellNotification", int.class);
        displayMethod.setAccessible(true);
        displayMethod.invoke(mUpsellNotificationController, SUB_ID);
        processAllMessages();

        ArgumentCaptor<Notification> notificationCaptor =
                ArgumentCaptor.forClass(Notification.class);
        verify(mMockNotificationManager).notifyAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                notificationCaptor.capture(),
                eq(UserHandle.ALL));

        Notification notification = notificationCaptor.getValue();
        assertNotNull(notification);
        assertNotNull(notification.deleteIntent);

        // Verify captured deleteIntent details
        TestUpsellNotificationController controller =
                (TestUpsellNotificationController) mUpsellNotificationController;
        boolean foundDismissIntent = false;
        for (Intent intent : controller.mCapturedIntents) {
            if ("com.android.internal.telephony.satellite.ACTION_UPSELL_DISMISSED"
                    .equals(intent.getAction())) {
                assertEquals(SUB_ID, intent.getIntExtra(
                        TelephonyManager.EXTRA_SUBSCRIPTION_ID,
                        INVALID_SUBSCRIPTION_ID));
                foundDismissIntent = true;
                break;
            }
        }
        assertTrue("Dismiss intent not generated", foundDismissIntent);
    }

    @Test
    public void testHandleUpsellClicked_InvalidSubId_ReturnsEarly() throws Exception {
        logd("testHandleUpsellClicked_InvalidSubId_ReturnsEarly");
        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "handleUpsellClicked", int.class, Intent.class);
        method.setAccessible(true);
        method.invoke(mUpsellNotificationController, INVALID_SUBSCRIPTION_ID, new Intent());

        verify(mMockNotificationManager, never()).cancelAsUser(any(), anyInt(), any());
    }

    @Test
    public void testHandleUpsellClicked_ActivityLaunchException_HandledGracefully()
            throws Exception {
        logd("testHandleUpsellClicked_ActivityLaunchException_HandledGracefully");
        Mockito.doThrow(new ActivityNotFoundException())
                .when(mContext).startActivityAsUser(any(), any());

        // Set showing state to true so cancelAsUser is executed.
        Field field = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mIsSatelliteUpsellNotificationShowing");
        field.setAccessible(true);
        ((AtomicBoolean) field.get(mUpsellNotificationController)).set(true);

        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "handleUpsellClicked", int.class, Intent.class);
        method.setAccessible(true);
        method.invoke(mUpsellNotificationController, SUB_ID, new Intent("mock.action.LAUNCH"));

        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));
    }

    @Test
    public void testNotificationBroadcastReceiver_ActionUpsellClicked() throws Exception {
        logd("testNotificationBroadcastReceiver_ActionUpsellClicked");
        Field receiverField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mNotificationInteractionBroadcastReceiver");
        receiverField.setAccessible(true);
        BroadcastReceiver receiver = (BroadcastReceiver) receiverField.get(
                mUpsellNotificationController);

        Intent intent = new Intent(
                "com.android.internal.telephony.satellite.ACTION_UPSELL_CLICKED");
        intent.putExtra(TelephonyManager.EXTRA_SUBSCRIPTION_ID, SUB_ID);
        Intent targetIntent = new Intent("mock.action.PURCHASE");
        intent.putExtra("target_intent", targetIntent);

        receiver.onReceive(mContext, intent);
        processAllMessages();

        verify(mContext).startActivityAsUser(any(), eq(UserHandle.CURRENT));
    }

    @Test
    public void testNotificationBroadcastReceiver_ActionUpsellDismissed() throws Exception {
        logd("testNotificationBroadcastReceiver_ActionUpsellDismissed");
        Field receiverField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mNotificationInteractionBroadcastReceiver");
        receiverField.setAccessible(true);
        BroadcastReceiver receiver = (BroadcastReceiver) receiverField.get(
                mUpsellNotificationController);

        Intent intent = new Intent(
                "com.android.internal.telephony.satellite.ACTION_UPSELL_DISMISSED");
        intent.putExtra(TelephonyManager.EXTRA_SUBSCRIPTION_ID, SUB_ID);

        receiver.onReceive(mContext, intent);
        processAllMessages();

        Field showingField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mIsSatelliteUpsellNotificationShowing");
        showingField.setAccessible(true);
        assertFalse(((AtomicBoolean) showingField.get(mUpsellNotificationController)).get());
    }

    @Test
    public void testNotificationBroadcastReceiver_ActionUpsellSuppressed() throws Exception {
        logd("testNotificationBroadcastReceiver_ActionUpsellSuppressed");
        Field receiverField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mNotificationInteractionBroadcastReceiver");
        receiverField.setAccessible(true);
        BroadcastReceiver receiver = (BroadcastReceiver) receiverField.get(
                mUpsellNotificationController);

        Field showingField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mIsSatelliteUpsellNotificationShowing");
        showingField.setAccessible(true);
        ((AtomicBoolean) showingField.get(mUpsellNotificationController)).set(true);

        Intent intent = new Intent(
                "com.android.internal.telephony.satellite.ACTION_UPSELL_SUPPRESSED");
        intent.putExtra(TelephonyManager.EXTRA_SUBSCRIPTION_ID, SUB_ID);

        receiver.onReceive(mContext, intent);
        processAllMessages();

        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));
    }

    @Test
    public void testNotificationBroadcastReceiver_InvalidOrEmptyAction_NoOp() throws Exception {
        logd("testNotificationBroadcastReceiver_InvalidOrEmptyAction_NoOp");
        Field receiverField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mNotificationInteractionBroadcastReceiver");
        receiverField.setAccessible(true);
        BroadcastReceiver receiver = (BroadcastReceiver) receiverField.get(
                mUpsellNotificationController);

        // Empty Action
        receiver.onReceive(mContext, new Intent());
        processAllMessages();

        // Invalid subId
        Intent intent = new Intent(
                "com.android.internal.telephony.satellite.ACTION_UPSELL_CLICKED");
        receiver.onReceive(mContext, intent);
        processAllMessages();

        verify(mContext, never()).startActivityAsUser(any(), any());
    }

    @Test
    public void testGetSatellitePurchaseIntent_3TierFallback() throws Exception {
        logd("testGetSatellitePurchaseIntent_3TierFallback");
        TestUpsellNotificationController controller =
                (TestUpsellNotificationController) mUpsellNotificationController;

        // 1. First Priority: Carrier App Package
        controller.setSystemProperty(
                KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE, TEST_PURCHASE_APP_PACKAGE);
        Intent appLaunchIntent = new Intent("mock.action.APP_LAUNCH");
        doReturn(appLaunchIntent).when(mPackageManager).getLaunchIntentForPackage(
                TEST_PURCHASE_APP_PACKAGE);

        Intent intent1 = controller.getSatellitePurchaseIntent(SUB_ID);
        assertNotNull(intent1);
        assertEquals(SUB_ID, intent1.getIntExtra(EXTRA_SUB_ID, INVALID_SUBSCRIPTION_ID));

        // 2. Second Priority: Carrier Web Redirect URL
        controller.setSystemProperty(KEY_SATELLITE_PURCHASE_TEST_APP_PACKAGE, "");
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString(CarrierConfigManager.KEY_SATELLITE_INFORMATION_REDIRECT_URL_STRING,
                "https://carrier.com/satellite_plan");
        Field configMapField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mCarrierConfigMap");
        configMapField.setAccessible(true);
        ((Map<Integer, PersistableBundle>) configMapField.get(mUpsellNotificationController))
                .put(SUB_ID, bundle);

        Intent intent2 = controller.getSatellitePurchaseIntent(SUB_ID);
        assertNotNull(intent2);
        assertEquals(Intent.ACTION_VIEW, intent2.getAction());
        assertEquals(Uri.parse("https://carrier.com/satellite_plan"), intent2.getData());

        // 3. Third Priority: Settings Fallback
        bundle.putString(CarrierConfigManager.KEY_SATELLITE_INFORMATION_REDIRECT_URL_STRING, "");
        Intent intent3 = controller.getSatellitePurchaseIntent(SUB_ID);
        assertNotNull(intent3);
        assertEquals(Settings.ACTION_SATELLITE_SETTING, intent3.getAction());
        assertEquals(SUB_ID, intent3.getIntExtra(EXTRA_SUB_ID, INVALID_SUBSCRIPTION_ID));
    }

    @Test
    public void testHandleUpsellClicked_FallbackWhenTargetIntentEmpty() throws Exception {
        logd("testHandleUpsellClicked_FallbackWhenTargetIntentEmpty");
        Field showingField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mIsSatelliteUpsellNotificationShowing");
        showingField.setAccessible(true);
        ((AtomicBoolean) showingField.get(mUpsellNotificationController)).set(true);

        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "handleUpsellClicked", int.class, Intent.class);
        method.setAccessible(true);

        // Empty targetIntent triggers fallback to Settings
        method.invoke(mUpsellNotificationController, SUB_ID, new Intent());

        ArgumentCaptor<Intent> captor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext).startActivityAsUser(captor.capture(), eq(UserHandle.CURRENT));
        assertEquals(Settings.ACTION_SATELLITE_SETTING, captor.getValue().getAction());
    }

    @Test
    public void testHandleUpsellClicked_SecurityException_HandledGracefully() throws Exception {
        logd("testHandleUpsellClicked_SecurityException_HandledGracefully");
        Mockito.doThrow(new SecurityException()).when(mContext).startActivityAsUser(any(), any());

        Field field = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mIsSatelliteUpsellNotificationShowing");
        field.setAccessible(true);
        ((AtomicBoolean) field.get(mUpsellNotificationController)).set(true);

        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "handleUpsellClicked", int.class, Intent.class);
        method.setAccessible(true);
        method.invoke(mUpsellNotificationController, SUB_ID, new Intent("mock.action.LAUNCH"));

        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));
    }

    @Test
    public void testActiveDataSubChanged_DdsSwapped_CancelsPreviousNotification() throws Exception {
        logd("testActiveDataSubChanged_DdsSwapped_CancelsPreviousNotification");
        int subId1 = 1;
        int subId2 = 2;

        Field activeSubField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mActiveDataSubId");
        activeSubField.setAccessible(true);
        ((AtomicInteger) activeSubField.get(mUpsellNotificationController)).set(subId1);

        Field showingField = getFieldInHierarchy(mUpsellNotificationController.getClass(),
                "mIsSatelliteUpsellNotificationShowing");
        showingField.setAccessible(true);
        ((AtomicBoolean) showingField.get(mUpsellNotificationController)).set(true);

        // Simulate EVENT_ACTIVE_DATA_SUB_CHANGED with subId2
        Message msg = mUpsellNotificationController.obtainMessage(
                2 /* EVENT_ACTIVE_DATA_SUB_CHANGED */, subId2, 0);
        mUpsellNotificationController.sendMessage(msg);
        processAllMessages();

        // Verify previous subId1 notification is cancelled
        verify(mMockNotificationManager).cancelAsUser(
                eq(UPSELL_NOTIFICATION_TAG),
                eq(SatelliteController.NOTIFICATION_ID),
                eq(UserHandle.ALL));
        assertEquals(subId2,
                ((AtomicInteger) activeSubField.get(mUpsellNotificationController)).get());
    }

    @Test
    public void testCollapseStatusBar_InvokesStatusBarManager() throws Exception {
        logd("testCollapseStatusBar_InvokesStatusBarManager");
        StatusBarManager mockStatusBarManager = mock(StatusBarManager.class);
        doReturn(Context.STATUS_BAR_SERVICE).when(mContext)
                .getSystemServiceName(StatusBarManager.class);
        doReturn(mockStatusBarManager).when(mContext)
                .getSystemService(Context.STATUS_BAR_SERVICE);

        Method method = getMethodInHierarchy(mUpsellNotificationController.getClass(),
                "collapseStatusBar");
        method.setAccessible(true);
        method.invoke(mUpsellNotificationController);

        verify(mockStatusBarManager).collapsePanels();
    }



    public static class TestUpsellNotificationController extends UpsellNotificationController {
        private Intent mLastTargetIntent = null;
        private boolean mIsDebuggable = true;
        private Map<String, String> mSystemProperties = new HashMap<>();
        public boolean mStartSatelliteNetworkScanCalled = false;
        public int mStartSatelliteNetworkScanSubId = INVALID_SUBSCRIPTION_ID;
        public List<Intent> mCapturedIntents = new ArrayList<>();

        public TestUpsellNotificationController(Context context, Looper looper,
                FeatureFlags featureFlags) {
            super(context, looper, featureFlags);
        }

        @Override
        protected void startSatelliteNetworkScan(int subId, boolean isRetry) {
            mStartSatelliteNetworkScanCalled = true;
            mStartSatelliteNetworkScanSubId = subId;
            super.startSatelliteNetworkScan(subId, isRetry);
        }

        @Override
        protected long getElapsedRealtime() {
            return sFakeElapsedRealtime;
        }

        @Override
        protected PendingIntent getBroadcastPendingIntent(int requestCode, Intent intent) {
            logd("getBroadcastPendingIntent override called: " + intent);
            if (intent != null) {
                mCapturedIntents.add(intent);
                if (intent.hasExtra("target_intent")) {
                    logd("getBroadcastPendingIntent intent action: " + intent.getAction());
                    mLastTargetIntent = (Intent) intent.getParcelableExtra("target_intent");
                    logd("getBroadcastPendingIntent captured targetIntent: " + mLastTargetIntent);
                }
            }
            try {
                Context realContext = androidx.test.InstrumentationRegistry.getTargetContext();
                return PendingIntent.getBroadcast(realContext, 0, intent,
                        PendingIntent.FLAG_IMMUTABLE);
            } catch (Exception e) {
                logd("Failed to create real PendingIntent: " + e);
                return null;
            }
        }

        @Override
        protected String getSatellitePurchaseAppPackage() {
            return super.getSatellitePurchaseAppPackage();
        }

        /**
         * Sets whether the build is debuggable.
         *
         * @param isDebuggable {@code true} if debuggable, {@code false} otherwise.
         */
        public void setsDebuggable(boolean isDebuggable) {
            mIsDebuggable = isDebuggable;
        }

        @Override
        protected boolean isDebuggable() {
            return mIsDebuggable;
        }

        /**
         * Sets a system property value for testing.
         *
         * @param key   The property key.
         * @param value The property value.
         */
        public void setSystemProperty(@NonNull String key, @Nullable String value) {
            mSystemProperties.put(key, value);
        }

        @Override
        protected String getSystemProperty(String key) {
            return mSystemProperties.get(key);
        }
    }



    protected static void logd(String s) {
        Log.d(TAG, s);
    }
}
