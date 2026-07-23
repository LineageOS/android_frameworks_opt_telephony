/*
 * Copyright (C) 2022 The Android Open Source Project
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

package com.android.internal.telephony.data;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.AppOpsManager;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.PersistableBundle;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telephony.AccessNetworkConstants;
import android.telephony.AccessNetworkConstants.AccessNetworkType;
import android.telephony.TelephonyManager;
import android.telephony.data.ApnSetting;
import android.telephony.data.DataCallResponse;
import android.telephony.data.DataProfile;
import android.telephony.data.DataService;
import android.telephony.data.DataServiceCallback;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.R;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class DataServiceManagerTest extends TelephonyTest {
    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private final DataProfile mGeneralPurposeDataProfile = new DataProfile.Builder()
            .setApnSetting(new ApnSetting.Builder()
                    .setId(2163)
                    .setOperatorNumeric("12345")
                    .setEntryName("internet_supl_mms_apn")
                    .setApnName("internet_supl_mms_apn")
                    .setUser("user")
                    .setPassword("passwd")
                    .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT | ApnSetting.TYPE_SUPL
                            | ApnSetting.TYPE_MMS)
                    .setProtocol(ApnSetting.PROTOCOL_IPV6)
                    .setRoamingProtocol(ApnSetting.PROTOCOL_IP)
                    .setCarrierEnabled(true)
                    .setNetworkTypeBitmask((int) (TelephonyManager.NETWORK_TYPE_BITMASK_LTE
                            | TelephonyManager.NETWORK_TYPE_BITMASK_IWLAN
                            | TelephonyManager.NETWORK_TYPE_BITMASK_1xRTT))
                    .setLingeringNetworkTypeBitmask((int) (TelephonyManager.NETWORK_TYPE_BITMASK_LTE
                            | TelephonyManager.NETWORK_TYPE_BITMASK_1xRTT
                            | TelephonyManager.NETWORK_TYPE_BITMASK_UMTS
                            | TelephonyManager.NETWORK_TYPE_BITMASK_NR))
                    .setProfileId(1234)
                    .setMaxConns(321)
                    .setWaitTime(456)
                    .setMaxConnsTime(789)
                    .build())
            .setPreferred(false)
            .build();

    private DataServiceManager mDataServiceManagerUT;
    private CellularDataService mCellularDataService;

    private Handler mHandler;
    private Handler mDataServiceHandler;
    private PersistableBundle mBundle;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mBundle = mContextFixture.getCarrierConfigBundle();
        when(mCarrierConfigManager.getConfigForSubId(anyInt(), any())).thenReturn(mBundle);
    }

    @After
    public void tearDown() throws Exception {
        mDataServiceManagerUT = null;
        mBundle = null;
        super.tearDown();
    }

    private void createDataServiceManager(boolean validDataServiceExisting) throws Exception {
        if (validDataServiceExisting) {
            mContextFixture.putResource(R.string.config_wwan_data_service_package,
                    "com.android.phone");
        }

        mHandler = mock(Handler.class);

        mCellularDataService = new CellularDataService();

        Field field = DataService.class.getDeclaredField("mHandler");
        field.setAccessible(true);
        mDataServiceHandler = (Handler) field.get(mCellularDataService);
        monitorTestableLooper(new TestableLooper(mDataServiceHandler.getLooper()));

        ServiceInfo serviceInfo = new ServiceInfo();
        serviceInfo.packageName = "com.android.phone";
        serviceInfo.permission = "android.permission.BIND_TELEPHONY_DATA_SERVICE";
        IntentFilter filter = new IntentFilter();
        mContextFixture.addService(
                DataService.SERVICE_INTERFACE,
                null,
                "com.android.phone",
                mCellularDataService.mBinder,
                serviceInfo,
                filter);

        mDataServiceManagerUT = new DataServiceManager(mPhone, Looper.myLooper(),
                AccessNetworkConstants.TRANSPORT_TYPE_WWAN, mFeatureFlags);
    }

    private void waitAndVerifyResult(Message message, int resultCode) {
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(message.getTarget()).sendMessageAtTime(messageCaptor.capture(), anyLong());
        assertThat(messageCaptor.getValue().arg1).isEqualTo(resultCode);
    }

    @Test
    public void testSetupDataCall() throws Exception {
        createDataServiceManager(true);
        Message message = Message.obtain(mHandler, 1234);
        mDataServiceManagerUT.setupDataCall(AccessNetworkType.NGRAN, mGeneralPurposeDataProfile,
                false, true, DataService.REQUEST_REASON_NORMAL, null, 1, null, null, false,
                message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_SUCCESS);
        verify(mSimulatedCommandsVerifier).setupDataCall(anyInt(), any(DataProfile.class),
                anyBoolean(), anyInt(), any(), anyInt(), any(), any(), anyBoolean(),
                any(Message.class));
    }

    @Test
    public void testSetupDataCallServiceNotBound() throws Exception {
        createDataServiceManager(false);
        Message message = Message.obtain(mHandler, 1234);
        mDataServiceManagerUT.setupDataCall(AccessNetworkType.NGRAN, mGeneralPurposeDataProfile,
                false, true, DataService.REQUEST_REASON_NORMAL, null, 1, null, null, false,
                message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mSimulatedCommandsVerifier, never()).setupDataCall(anyInt(), any(DataProfile.class),
                anyBoolean(), anyInt(), any(), anyInt(), any(), any(), anyBoolean(),
                any(Message.class));
    }

    @Test
    public void testDeactivateDataCall() throws Exception {
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.deactivateDataCall(123, DataService.REQUEST_REASON_NORMAL, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_SUCCESS);
        verify(mSimulatedCommandsVerifier).deactivateDataCall(anyInt(), anyInt(),
                any(Message.class));
    }

    @Test
    public void testDeactivateDataCallServiceNotBound() throws Exception {
        createDataServiceManager(false);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.deactivateDataCall(123, DataService.REQUEST_REASON_NORMAL, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mSimulatedCommandsVerifier, never()).deactivateDataCall(anyInt(), anyInt(),
                any(Message.class));
    }

    @Test
    public void testSetInitialAttachApn() throws Exception {
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.setInitialAttachApn(mGeneralPurposeDataProfile, false, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_SUCCESS);
        verify(mSimulatedCommandsVerifier).setInitialAttachApn(any(DataProfile.class),
                any(Message.class));
    }

    @Test
    public void testSetInitialAttachApnServiceNotBound() throws Exception {
        createDataServiceManager(false);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.setInitialAttachApn(mGeneralPurposeDataProfile, false, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mSimulatedCommandsVerifier, never()).setInitialAttachApn(any(DataProfile.class),
                any(Message.class));
    }

    @Test
    public void testSetDataProfile() throws Exception {
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.setDataProfile(List.of(mGeneralPurposeDataProfile), false, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_SUCCESS);
        verify(mSimulatedCommandsVerifier).setDataProfile(any(DataProfile[].class),
                any(Message.class));
    }

    @Test
    public void testSetDataProfileServiceNotBound() throws Exception {
        createDataServiceManager(false);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.setDataProfile(List.of(mGeneralPurposeDataProfile), false, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mSimulatedCommandsVerifier, never()).setDataProfile(any(DataProfile[].class),
                any(Message.class));
    }

    @Test
    public void testStartHandover() throws Exception {
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.startHandover(123, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_SUCCESS);
        verify(mSimulatedCommandsVerifier).startHandover(any(Message.class), anyInt());
    }

    @Test
    public void testStartHandoverServiceNotBound() throws Exception {
        createDataServiceManager(false);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.startHandover(123, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mSimulatedCommandsVerifier, never()).startHandover(any(Message.class), anyInt());
    }

    @Test
    public void testCancelHandover() throws Exception {
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.cancelHandover(123, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_SUCCESS);
        verify(mSimulatedCommandsVerifier).cancelHandover(any(Message.class), anyInt());
    }

    @Test
    public void testCancelHandoverServiceNotBound() throws Exception {
        createDataServiceManager(false);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.cancelHandover(123, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mSimulatedCommandsVerifier, never()).cancelHandover(any(Message.class), anyInt());
    }

    @Test
    public void testRequestNetworkValidation_ServiceNotBound() throws Exception {
        createDataServiceManager(false);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.requestNetworkValidation(123, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
    }

    @Test
    public void testRequestNetworkValidation_ServiceBound() throws Exception {
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.requestNetworkValidation(123, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_UNSUPPORTED);
    }

    @Test
    public void testNotifyUserDataEnabled_FlagDisabled() throws Exception {
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.notifyUserDataEnabled(true, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_UNSUPPORTED);
        verify(mSimulatedCommandsVerifier, never()).setUserDataRoamingEnabled(any(Message.class),
                anyBoolean());
    }

    @Test
    @EnableFlags(Flags.FLAG_DATA_SERVICE_USER_DATA_TOGGLE_NOTIFY)
    public void testNotifyUserDataEnabled_ServiceNotBound() throws Exception {
        doReturn(true).when(mFeatureFlags).dataServiceUserDataToggleNotify();
        createDataServiceManager(false);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.notifyUserDataEnabled(true, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mSimulatedCommandsVerifier, never()).setUserDataRoamingEnabled(any(Message.class),
                anyBoolean());
    }

    @Test
    @EnableFlags(Flags.FLAG_DATA_SERVICE_USER_DATA_TOGGLE_NOTIFY)
    public void testNotifyUserDataEnabled_FlagEnabled() throws Exception {
        doReturn(true).when(mFeatureFlags).dataServiceUserDataToggleNotify();
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.notifyUserDataEnabled(true, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_SUCCESS);
        verify(mSimulatedCommandsVerifier).setUserDataEnabled(any(Message.class), anyBoolean());
    }

    @Test
    public void testNotifyUserDataRoamingEnabled_FlagDisabled() throws Exception {
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.notifyUserDataRoamingEnabled(true, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_UNSUPPORTED);
        verify(mSimulatedCommandsVerifier, never()).setUserDataRoamingEnabled(any(Message.class),
                anyBoolean());
    }

    @Test
    @EnableFlags(Flags.FLAG_DATA_SERVICE_USER_DATA_TOGGLE_NOTIFY)
    public void testNotifyUserDataRoamingEnabled_ServiceNotBound() throws Exception {
        doReturn(true).when(mFeatureFlags).dataServiceUserDataToggleNotify();
        createDataServiceManager(false);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.notifyUserDataRoamingEnabled(true, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mSimulatedCommandsVerifier, never()).setUserDataRoamingEnabled(any(Message.class),
                anyBoolean());
    }

    @Test
    @EnableFlags(Flags.FLAG_DATA_SERVICE_USER_DATA_TOGGLE_NOTIFY)
    public void testNotifyUserDataRoamingEnabled_FlagEnabled() throws Exception {
        doReturn(true).when(mFeatureFlags).dataServiceUserDataToggleNotify();
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.notifyUserDataRoamingEnabled(true, message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_SUCCESS);
        verify(mSimulatedCommandsVerifier).setUserDataRoamingEnabled(any(Message.class),
                anyBoolean());
    }

    @Test
    public void testNotifyImsDataNetwork_FlagDisabled() throws Exception {
        doReturn(false).when(mFeatureFlags).dataServiceNotifyImsDataNetwork();
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.notifyImsDataNetwork(AccessNetworkType.EUTRAN,
                TelephonyManager.DATA_CONNECTED, AccessNetworkConstants.TRANSPORT_TYPE_WWAN, 0,
                message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_UNSUPPORTED);
        verify(mSimulatedCommandsVerifier, never()).notifyImsDataNetwork(anyInt(), anyInt(),
                anyInt(), anyInt(), any(Message.class));
    }

    @Test
    @EnableFlags(Flags.FLAG_DATA_SERVICE_NOTIFY_IMS_DATA_NETWORK)
    public void testNotifyImsDataNetwork_ServiceNotBound() throws Exception {
        createDataServiceManager(false);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.notifyImsDataNetwork(AccessNetworkType.EUTRAN,
                TelephonyManager.DATA_CONNECTED, AccessNetworkConstants.TRANSPORT_TYPE_WWAN, 0,
                message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mSimulatedCommandsVerifier, never()).notifyImsDataNetwork(anyInt(), anyInt(),
                anyInt(), anyInt(), any(Message.class));
    }

    @Test
    @EnableFlags(Flags.FLAG_DATA_SERVICE_NOTIFY_IMS_DATA_NETWORK)
    public void testNotifyImsDataNetwork_FlagEnabled() throws Exception {
        createDataServiceManager(true);
        Message message = mHandler.obtainMessage(1234);
        mDataServiceManagerUT.notifyImsDataNetwork(AccessNetworkType.EUTRAN,
                TelephonyManager.DATA_CONNECTED, AccessNetworkConstants.TRANSPORT_TYPE_WWAN, 0,
                message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_SUCCESS);
        verify(mSimulatedCommandsVerifier)
                .notifyImsDataNetwork(anyInt(), anyInt(), anyInt(), anyInt(), any(Message.class));
    }

    @Test
    public void testRequestDataCallList_ignoreInactive() throws Exception {
        createDataServiceManager(true);

        DataCallResponse activeCall =
                new DataCallResponse.Builder()
                        .setId(1)
                        .setLinkStatus(DataCallResponse.LINK_STATUS_ACTIVE)
                        .setProtocolType(ApnSetting.PROTOCOL_IP)
                        .setInterfaceName("rmnet0")
                        .build();
        DataCallResponse inactiveCall =
                new DataCallResponse.Builder()
                        .setId(2)
                        .setLinkStatus(DataCallResponse.LINK_STATUS_INACTIVE)
                        .setProtocolType(ApnSetting.PROTOCOL_IP)
                        .setInterfaceName("rmnet1")
                        .build();

        // Set initial state: one active, one inactive
        Field field = DataServiceManager.class.getDeclaredField("mLastDataCallResponseList");
        field.setAccessible(true);
        field.set(mDataServiceManagerUT, new ArrayList<>(List.of(activeCall, inactiveCall)));

        // Simulate onRequestDataCallListComplete with only the active call
        // Use reflection to call the inner class method
        Class<?> callbackClass = Class.forName(DataServiceManager.class.getName()
            + "$DataServiceCallbackWrapper");
        java.lang.reflect.Constructor<?> constructor =
                callbackClass.getDeclaredConstructor(DataServiceManager.class, String.class);
        constructor.setAccessible(true);
        Object callback = constructor.newInstance(mDataServiceManagerUT, "testTag");

        java.lang.reflect.Method method =
                callbackClass.getDeclaredMethod(
                        "onRequestDataCallListComplete", int.class, List.class);
        method.setAccessible(true);
        method.invoke(callback, DataServiceCallback.RESULT_SUCCESS, List.of(activeCall));

        // Verification: mLastDataCallResponseList should now only contain the active call
        List<DataCallResponse> lastDataCallResponseList =
                (List<DataCallResponse>) field.get(mDataServiceManagerUT);
        assertThat(lastDataCallResponseList).containsExactly(activeCall);
    }

    @Test
    public void testRequestDataCallList_failureResultDoesNotReportAnomaly() throws Exception {
        createDataServiceManager(true);

        DataCallResponse activeCall =
                new DataCallResponse.Builder()
                        .setId(1)
                        .setLinkStatus(DataCallResponse.LINK_STATUS_ACTIVE)
                        .setProtocolType(ApnSetting.PROTOCOL_IP)
                        .setInterfaceName("rmnet0")
                        .build();

        // Set initial state: one active call
        Field field = DataServiceManager.class.getDeclaredField("mLastDataCallResponseList");
        field.setAccessible(true);
        field.set(mDataServiceManagerUT, new ArrayList<>(List.of(activeCall)));

        // Simulate onRequestDataCallListComplete with a failure resultCode and an empty list
        Class<?> callbackClass = Class.forName(DataServiceManager.class.getName()
                + "$DataServiceCallbackWrapper");
        java.lang.reflect.Constructor<?> constructor =
                callbackClass.getDeclaredConstructor(DataServiceManager.class, String.class);
        constructor.setAccessible(true);
        Object callback = constructor.newInstance(mDataServiceManagerUT, "testTag");

        java.lang.reflect.Method method =
                callbackClass.getDeclaredMethod(
                        "onRequestDataCallListComplete", int.class, List.class);
        method.setAccessible(true);
        method.invoke(callback, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE, new ArrayList<>());

        // Verification: mLastDataCallResponseList should still contain the active call
        List<DataCallResponse> lastDataCallResponseList =
                (List<DataCallResponse>) field.get(mDataServiceManagerUT);
        assertThat(lastDataCallResponseList).containsExactly(activeCall);
    }

    @Test
    public void testGrantPermissionsToService_SystemApp() throws Exception {
        ApplicationInfo sysAppInfo = new ApplicationInfo();
        sysAppInfo.flags = ApplicationInfo.FLAG_SYSTEM;
        sysAppInfo.uid = 1001;
        doReturn(sysAppInfo).when(mPackageManager).getApplicationInfo(
                eq("com.android.phone"), anyInt());

        createDataServiceManager(true);

        verify(mAppOpsManager).setMode(AppOpsManager.OPSTR_MANAGE_IPSEC_TUNNELS, 1001,
                "com.android.phone", AppOpsManager.MODE_ALLOWED);
        verify(mAppOpsManager).setMode(AppOpsManager.OPSTR_FINE_LOCATION, 1001,
                "com.android.phone", AppOpsManager.MODE_ALLOWED);
    }

    @Test
    public void testGrantPermissionsToService_NonSystemApp() throws Exception {
        ApplicationInfo nonSysAppInfo = new ApplicationInfo();
        nonSysAppInfo.flags = 0; // Not a system app
        nonSysAppInfo.uid = 1002;
        doReturn(nonSysAppInfo).when(mPackageManager).getApplicationInfo(
                eq("com.attacker.carrier"), anyInt());

        mContextFixture.putResource(R.string.config_wwan_data_service_package,
                "com.attacker.carrier");

        createDataServiceManager(false);

        verify(mAppOpsManager, never()).setMode(anyString(), anyInt(),
                eq("com.attacker.carrier"), anyInt());
    }

    @Test
    public void testBindDataService_nonSystemApp_failsBinding() throws Exception {
        mContextFixture.putResource(R.string.config_wwan_data_service_package,
                "com.attacker.carrier");

        ServiceInfo serviceInfo = new ServiceInfo();
        serviceInfo.packageName = "com.attacker.carrier";
        serviceInfo.permission = "android.permission.BIND_TELEPHONY_DATA_SERVICE";
        serviceInfo.applicationInfo = new ApplicationInfo();
        serviceInfo.applicationInfo.flags = 0; // Not a system app

        IntentFilter filter = new IntentFilter(DataService.SERVICE_INTERFACE);
        mContextFixture.addService(
                DataService.SERVICE_INTERFACE,
                null,
                "com.attacker.carrier",
                null,
                serviceInfo,
                filter);

        createDataServiceManager(false);

        Message message = Message.obtain(mHandler, 1234);
        mDataServiceManagerUT.setupDataCall(AccessNetworkType.NGRAN, mGeneralPurposeDataProfile,
                false, true, DataService.REQUEST_REASON_NORMAL, null, 1, null, null, false,
                message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mAppOpsManager, never()).setMode(anyString(), anyInt(),
                eq("com.attacker.carrier"), anyInt());
        verify(mMockLegacyPermissionManager, never())
                .grantDefaultPermissionsToEnabledTelephonyDataServices(
                any(), anyInt());
    }

    @Test
    public void testBindDataService_missingIntentFilter_failsBinding() throws Exception {
        mContextFixture.putResource(R.string.config_wwan_data_service_package,
                "com.attacker.nointentfilter");

        createDataServiceManager(false);

        Message message = Message.obtain(mHandler, 1234);
        mDataServiceManagerUT.setupDataCall(AccessNetworkType.NGRAN, mGeneralPurposeDataProfile,
                false, true, DataService.REQUEST_REASON_NORMAL, null, 1, null, null, false,
                message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mAppOpsManager, never()).setMode(anyString(), anyInt(),
                eq("com.attacker.nointentfilter"), anyInt());
        verify(mMockLegacyPermissionManager, never())
                .grantDefaultPermissionsToEnabledTelephonyDataServices(
                any(), anyInt());
    }
    @Test
    public void testBindDataService_missingPermission_failsBinding() throws Exception {
        mContextFixture.putResource(R.string.config_wwan_data_service_package,
                "com.attacker.nopermission");

        ServiceInfo serviceInfo = new ServiceInfo();
        serviceInfo.packageName = "com.attacker.nopermission";
        serviceInfo.permission = "android.permission.SOME_OTHER_PERMISSION";
        serviceInfo.applicationInfo = new ApplicationInfo();
        serviceInfo.applicationInfo.flags = ApplicationInfo.FLAG_SYSTEM;

        IntentFilter filter = new IntentFilter(DataService.SERVICE_INTERFACE);
        mContextFixture.addService(
                DataService.SERVICE_INTERFACE,
                null,
                "com.attacker.nopermission",
                null,
                serviceInfo,
                filter);

        createDataServiceManager(false);

        Message message = Message.obtain(mHandler, 1234);
        mDataServiceManagerUT.setupDataCall(AccessNetworkType.NGRAN, mGeneralPurposeDataProfile,
                false, true, DataService.REQUEST_REASON_NORMAL, null, 1, null, null, false,
                message);
        waitAndVerifyResult(message, DataServiceCallback.RESULT_ERROR_ILLEGAL_STATE);
        verify(mAppOpsManager, never()).setMode(anyString(), anyInt(),
                eq("com.attacker.nopermission"), anyInt());
        verify(mMockLegacyPermissionManager, never())
                .grantDefaultPermissionsToEnabledTelephonyDataServices(any(), anyInt());
    }
}
