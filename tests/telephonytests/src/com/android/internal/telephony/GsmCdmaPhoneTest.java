/*
 * Copyright (C) 2016 The Android Open Source Project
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

import static com.android.internal.telephony.CommandsInterface.CF_ACTION_ENABLE;
import static com.android.internal.telephony.CommandsInterface.CF_REASON_UNCONDITIONAL;
import static com.android.internal.telephony.Phone.EVENT_ICC_CHANGED;
import static com.android.internal.telephony.Phone.EVENT_IMS_DEREGISTRATION_TRIGGERED;
import static com.android.internal.telephony.Phone.EVENT_RADIO_AVAILABLE;
import static com.android.internal.telephony.Phone.EVENT_SET_IDENTIFIER_DISCLOSURE_ENABLED_DONE;
import static com.android.internal.telephony.Phone.EVENT_SET_NULL_CIPHER_AND_INTEGRITY_DONE;
import static com.android.internal.telephony.Phone.EVENT_SET_SECURITY_ALGORITHMS_UPDATED_ENABLED_DONE;
import static com.android.internal.telephony.Phone.EVENT_SRVCC_STATE_CHANGED;
import static com.android.internal.telephony.Phone.EVENT_UICC_APPS_ENABLEMENT_STATUS_CHANGED;
import static com.android.internal.telephony.SimulatedCommands.FAKE_IMEI;
import static com.android.internal.telephony.SimulatedCommands.FAKE_IMEISV;
import static com.android.internal.telephony.TelephonyTestUtils.waitForMs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.radio.modem.ImeiInfo;
import android.os.AsyncResult;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.PersistableBundle;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;
import android.os.WorkSource;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.preference.PreferenceManager;
import android.provider.DeviceConfig;
import android.sysprop.TelephonyProperties;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.telephony.AccessNetworkConstants;
import android.telephony.CarrierConfigManager;
import android.telephony.CellIdentity;
import android.telephony.CellIdentityCdma;
import android.telephony.CellIdentityGsm;
import android.telephony.CellularIdentifierDisclosure;
import android.telephony.LinkCapacityEstimate;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.NetworkSecurityEvent;
import android.telephony.RadioAccessFamily;
import android.telephony.SecurityAlgorithmUpdate;
import android.telephony.ServiceState;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.telephony.ims.ImsCallProfile;
import android.telephony.ims.stub.ImsRegistrationImplBase;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;
import android.util.Log;

import androidx.test.filters.FlakyTest;
import androidx.test.filters.SmallTest;

import com.android.internal.telephony.domainselection.DomainSelectionResolver;
import com.android.internal.telephony.emergency.EmergencyStateTracker;
import com.android.internal.telephony.flags.Flags;
import com.android.internal.telephony.imsphone.ImsPhone;
import com.android.internal.telephony.imsphone.ImsPhoneCall;
import com.android.internal.telephony.subscription.SubscriptionInfoInternal;
import com.android.internal.telephony.subscription.SubscriptionManagerService;
import com.android.internal.telephony.uicc.AdnRecord;
import com.android.internal.telephony.uicc.AdnRecordCache;
import com.android.internal.telephony.uicc.IccCardApplicationStatus;
import com.android.internal.telephony.uicc.IccCardStatus;
import com.android.internal.telephony.uicc.IccConstants;
import com.android.internal.telephony.uicc.IccRecords;
import com.android.internal.telephony.uicc.UiccController;
import com.android.internal.telephony.uicc.UiccPort;
import com.android.internal.telephony.uicc.UiccProfile;
import com.android.internal.telephony.uicc.UiccSlot;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class GsmCdmaPhoneTest extends TelephonyTest {
    private static final String LOG_TAG = "GsmCdmaPhoneTest";
    private static final String TEST_EMERGENCY_NUMBER = "555";
    private static final int EVENT_SET_ICC_LOCK_ENABLED = 3;
    // Mocked classes
    private Handler mTestHandler;
    private UiccSlot mUiccSlot;
    private CommandsInterface mMockCi;
    private AdnRecordCache adnRecordCache;
    //mPhoneUnderTest
    private GsmCdmaPhone mPhoneUT;
    // Ideally we would use TestableDeviceConfig, but that's not doable because the Settings
    // app is not currently debuggable. For now, we use the real device config and ensure that
    // we reset the cellular_security namespace property to its pre-test value after every test.
    private DeviceConfig.Properties mPreTestProperties;
    private CarrierConfigManager.CarrierConfigChangeListener mCarrierConfigChangeListener;

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mPreTestProperties = DeviceConfig.getProperties(
                TelephonyManager.PROPERTY_ENABLE_NULL_CIPHER_TOGGLE);
        mTestHandler = mock(Handler.class);
        mUiccSlot = mock(UiccSlot.class);
        mUiccPort = mock(UiccPort.class);
        mMockCi = mock(CommandsInterface.class);
        adnRecordCache = mock(AdnRecordCache.class);

        doReturn(false).when(mSST).isDeviceShuttingDown();
        doReturn(true).when(mImsManager).isVolteEnabledByPlatform();

        mPhoneUT = new GsmCdmaPhone(mContext, mSimulatedCommands, mNotifier, true, 0,
            PhoneConstants.PHONE_TYPE_GSM, mTelephonyComponentFactory, (c, p) -> mImsManager,
                mFeatureFlags);
        mPhoneUT.setVoiceCallSessionStats(mVoiceCallSessionStats);
        // Trigger lazy initialization of CarrierConfigChangeListener
        mPhoneUT.isInEmergencySmsMode();

        ArgumentCaptor<CarrierConfigManager.CarrierConfigChangeListener> listenerArgumentCaptor =
                ArgumentCaptor.forClass(CarrierConfigManager.CarrierConfigChangeListener.class);
        verify(mCarrierConfigManager, atLeastOnce()).registerCarrierConfigChangeListener(any(),
                listenerArgumentCaptor.capture());
        // Find the listener registered by Phone
        mCarrierConfigChangeListener = listenerArgumentCaptor.getAllValues().stream()
                .filter(l -> l.getClass().getName().contains("Phone"))
                .findFirst().orElse(listenerArgumentCaptor.getAllValues().get(0));

        ArgumentCaptor<Integer> integerArgumentCaptor = ArgumentCaptor.forClass(Integer.class);
        verify(mUiccController).registerForIccChanged(eq(mPhoneUT), integerArgumentCaptor.capture(),
                nullable(Object.class));
        Message msg = Message.obtain();
        msg.what = integerArgumentCaptor.getValue();
        mPhoneUT.sendMessage(msg);
        processAllMessages();

        doReturn(IccCardConstants.State.LOADED).when(mUiccProfile).getState();
        doReturn(IccCardConstants.State.LOADED).when(mIccCard).getState();
        doReturn(mUiccProfile).when(mUiccController).getUiccProfileForPhone(anyInt());

        doReturn(true).when(mFeatureFlags).fixCsFallbackSsOnVowifi();
    }

    @After
    public void tearDown() throws Exception {
        if (mPhoneUT != null) {
            mPhoneUT.removeCallbacksAndMessages(null);
            mPhoneUT.dispose();
            mPhoneUT = null;
        }
        try {
            DeviceConfig.setProperties(mPreTestProperties);
        } catch (DeviceConfig.BadConfigException e) {
            Log.e(LOG_TAG,
                    "Failed to reset DeviceConfig to pre-test state. Test results may be impacted. "
                            + e.getMessage());
        }
        super.tearDown();
    }

    @Test
    @SmallTest
    public void testGetServiceState() {
        ServiceState serviceState = new ServiceState();
        mSST.mSS = serviceState;
        doReturn(serviceState).when(mSST).getServiceState();
        assertEquals(serviceState, mPhoneUT.getServiceState());
    }

    @Test
    @SmallTest
    public void testGetMergedServiceState() throws Exception {
        ServiceState imsServiceState = new ServiceState();

        NetworkRegistrationInfo imsPsWwanRegInfo = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_PS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_LTE)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();

        NetworkRegistrationInfo imsPsWlanRegInfo = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_PS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WLAN)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_IWLAN)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();

        // Only PS states are tracked for IMS.
        imsServiceState.addNetworkRegistrationInfo(imsPsWwanRegInfo);
        imsServiceState.addNetworkRegistrationInfo(imsPsWlanRegInfo);

        // Voice reg state in this case is whether or not IMS is registered.
        imsServiceState.setVoiceRegState(ServiceState.STATE_IN_SERVICE);
        imsServiceState.setDataRegState(ServiceState.STATE_IN_SERVICE);
        imsServiceState.setIwlanPreferred(true);
        doReturn(imsServiceState).when(mImsPhone).getServiceState();

        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);

        ServiceState serviceState = new ServiceState();

        NetworkRegistrationInfo csWwanRegInfo = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_CS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_LTE)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_NOT_REGISTERED_OR_SEARCHING)
                .build();

        NetworkRegistrationInfo psWwanRegInfo = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_PS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_LTE)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_NOT_REGISTERED_OR_SEARCHING)
                .build();

        NetworkRegistrationInfo psWlanRegInfo = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_PS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WLAN)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_IWLAN)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();

        serviceState.addNetworkRegistrationInfo(csWwanRegInfo);
        serviceState.addNetworkRegistrationInfo(psWwanRegInfo);
        serviceState.addNetworkRegistrationInfo(psWlanRegInfo);
        serviceState.setVoiceRegState(ServiceState.STATE_OUT_OF_SERVICE);
        serviceState.setDataRegState(ServiceState.STATE_IN_SERVICE);
        serviceState.setIwlanPreferred(true);

        mSST.mSS = serviceState;
        doReturn(serviceState).when(mSST).getServiceState();
        mPhoneUT.mSST = mSST;

        ServiceState mergedServiceState = mPhoneUT.getServiceState();

        assertEquals(ServiceState.STATE_IN_SERVICE, mergedServiceState.getState());
        assertEquals(ServiceState.STATE_IN_SERVICE, mergedServiceState.getDataRegistrationState());
        assertEquals(TelephonyManager.NETWORK_TYPE_IWLAN, mergedServiceState.getDataNetworkType());
    }

    /**
     * Some vendors do not provide a voice registration for LTE when attached to LTE only (no CSFB
     * available). In this case, we should still get IN_SERVICE for voice service state, since
     * IMS is registered.
     */
    @Test
    @SmallTest
    public void testGetMergedServiceStateNoCsfb() throws Exception {
        ServiceState imsServiceState = new ServiceState();

        NetworkRegistrationInfo imsPsWwanRegInfo = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_PS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_LTE)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();

        NetworkRegistrationInfo imsPsWlanRegInfo = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_PS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WLAN)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_IWLAN)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_NOT_REGISTERED_OR_SEARCHING)
                .build();

        // Only PS states are tracked for IMS.
        imsServiceState.addNetworkRegistrationInfo(imsPsWwanRegInfo);
        imsServiceState.addNetworkRegistrationInfo(imsPsWlanRegInfo);

        // Voice reg state in this case is whether or not IMS is registered.
        imsServiceState.setVoiceRegState(ServiceState.STATE_IN_SERVICE);
        imsServiceState.setDataRegState(ServiceState.STATE_IN_SERVICE);
        imsServiceState.setIwlanPreferred(true);
        doReturn(imsServiceState).when(mImsPhone).getServiceState();

        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);

        ServiceState serviceState = new ServiceState();

        NetworkRegistrationInfo csWwanRegInfo = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_CS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_UNKNOWN)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_NOT_REGISTERED_OR_SEARCHING)
                .build();

        NetworkRegistrationInfo psWwanRegInfo = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_PS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_LTE)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();

        NetworkRegistrationInfo psWlanRegInfo = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_PS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WLAN)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_IWLAN)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_NOT_REGISTERED_OR_SEARCHING)
                .build();

        serviceState.addNetworkRegistrationInfo(csWwanRegInfo);
        serviceState.addNetworkRegistrationInfo(psWwanRegInfo);
        serviceState.addNetworkRegistrationInfo(psWlanRegInfo);
        // No CSFB, voice is OOS for LTE only attach
        serviceState.setVoiceRegState(ServiceState.STATE_OUT_OF_SERVICE);
        serviceState.setDataRegState(ServiceState.STATE_IN_SERVICE);
        serviceState.setIwlanPreferred(true);

        mSST.mSS = serviceState;
        doReturn(serviceState).when(mSST).getServiceState();
        mPhoneUT.mSST = mSST;

        ServiceState mergedServiceState = mPhoneUT.getServiceState();

        assertEquals(ServiceState.STATE_IN_SERVICE, mergedServiceState.getState());
        assertEquals(ServiceState.STATE_IN_SERVICE, mergedServiceState.getDataRegistrationState());
        assertEquals(TelephonyManager.NETWORK_TYPE_LTE, mergedServiceState.getDataNetworkType());
    }

    @Test
    @SmallTest
    public void testGetSubscriberIdForGsmPhone() {
        final String subscriberId = "123456789";
        IccRecords iccRecords = mock(IccRecords.class);
        doReturn(subscriberId).when(iccRecords).getIMSI();
        doReturn(iccRecords).when(mUiccController)
                .getIccRecords(anyInt() /* phoneId */, eq(UiccController.APP_FAM_3GPP));

        // Ensure the phone type is GSM
        GsmCdmaPhone spyPhone = spy(mPhoneUT);

        assertEquals(subscriberId, spyPhone.getSubscriberId());
    }

    @Test
    @SmallTest
    public void testGetCellLocation() {
        // GSM
        CellIdentity cellLocation = new CellIdentityGsm();
        WorkSource workSource = new WorkSource(Process.myUid(),
            mContext.getPackageName());
        doReturn(cellLocation).when(mSST).getCellIdentity();
        assertEquals(cellLocation, mPhoneUT.getCurrentCellIdentity());

        CellIdentityCdma cdmaCellLocation = new CellIdentityCdma();
        doReturn(cdmaCellLocation).when(mSST).getCellIdentity();

        CellIdentityCdma actualCellLocation =
                (CellIdentityCdma) mPhoneUT.getCurrentCellIdentity();

        assertEquals(actualCellLocation, cdmaCellLocation);
    }

    @Test
    @SmallTest
    public void testDial() throws Exception {
        try {
            mSST.mSS = mServiceState;
            doReturn(ServiceState.STATE_IN_SERVICE).when(mServiceState).getState();

            mCT.mForegroundCall = mGsmCdmaCall;
            mCT.mBackgroundCall = mGsmCdmaCall;
            mCT.mRingingCall = mGsmCdmaCall;
            doReturn(GsmCdmaCall.State.IDLE).when(mGsmCdmaCall).getState();

            replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);

            Connection connection = mPhoneUT.dial("1234567890",
                    new PhoneInternalInterface.DialArgs.Builder().build());
            verify(mCT).dialGsm(eq("1234567890"), any(PhoneInternalInterface.DialArgs.class));
        } catch (CallStateException e) {
            fail();
        }
    }

    @Test
    @SmallTest
    public void testDialWithShortEmergencyNumber() throws Exception {
        ServiceState serviceState = mock(ServiceState.class);
        ImsPhoneCall imsPhoneCall = mock(ImsPhoneCall.class);
        GsmCdmaCall gsmCdmaCall2 = mock(GsmCdmaCall.class);

        mSST.mSS = mServiceState;
        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = gsmCdmaCall2;
        mCT.mRingingCall = gsmCdmaCall2;

        // Set the 2-digits as emergency number.
        doReturn(true).when(mPackageManager).hasSystemFeature(
                eq(PackageManager.FEATURE_TELEPHONY_CALLING));
        doReturn(true).when(mTelephonyManager).isEmergencyNumber(eq("17"));

        // Exist active call.
        doReturn(GsmCdmaCall.State.ACTIVE).when(mGsmCdmaCall).getState();
        doReturn(GsmCdmaCall.State.IDLE).when(gsmCdmaCall2).getState();
        // ImsService is not ready.
        doReturn(ServiceState.STATE_OUT_OF_SERVICE).when(serviceState).getState();
        doReturn(serviceState).when(mImsPhone).getServiceState();
        doReturn(false).when(imsPhoneCall).isRinging();
        doReturn(imsPhoneCall).when(mImsPhone).getRingingCall();

        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);

        Connection connection = mPhoneUT.dial("17",
                new PhoneInternalInterface.DialArgs.Builder()
                        .setIsEmergency(true)
                        .build());
        assertNull(connection);
        verify(mCT).dialGsm(eq("17"), any(PhoneInternalInterface.DialArgs.class));
    }

    @Test
    @SmallTest
    public void testDialInternal_silentRedialDuringEmergencyCall_doesNotIgnoreDial()
            throws Exception {
        doReturn(true).when(mFeatureFlags).ignoreIncallMmiForEmergency();
        doReturn(true).when(mTelecomManager).isInEmergencyCall();
        doReturn(true).when(mCT).isInEmergencyCall();

        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = mGsmCdmaCall;
        mCT.mRingingCall = mGsmCdmaCall;
        doReturn(GsmCdmaCall.State.IDLE).when(mGsmCdmaCall).getState();

        mSST.mSS = mServiceState;
        doReturn(ServiceState.STATE_IN_SERVICE).when(mServiceState).getState();

        PhoneInternalInterface.DialArgs dialArgs = new PhoneInternalInterface.DialArgs.Builder()
                .setIsEmergency(false)
                .build();

        mPhoneUT.dial("911", dialArgs);

        verify(mCT).dialGsm(eq("911"), any(PhoneInternalInterface.DialArgs.class));
    }

    @Test
    @SmallTest
    public void testWpsDialOverCs() throws Exception {
        try {
            setupForWpsCallTest();

            mContextFixture.getCarrierConfigBundle().putBoolean(
                    CarrierConfigManager.KEY_SUPPORT_WPS_OVER_IMS_BOOL, false);

            mPhoneUT.dial("*27216505551212", new PhoneInternalInterface.DialArgs.Builder().build());

            verify(mCT).dialGsm(eq("*27216505551212"), any(PhoneInternalInterface.DialArgs.class));
            verify(mImsCT).hangupAllConnections();
        } catch (CallStateException e) {
            fail();
        }
    }

    @Test
    @SmallTest
    public void testClirCs() {
        mPhoneUT.mCi = mMockCi;
        // Start out with no preference set and ensure CommandsInterface receives setClir with
        // the default set.
        mPhoneUT.sendEmptyMessage(Phone.EVENT_REGISTERED_TO_NETWORK);
        processAllMessages();
        verify(mMockCi).setCLIR(eq(CommandsInterface.CLIR_DEFAULT), any());
        // Now set the CLIR mode explicitly
        mPhoneUT.setOutgoingCallerIdDisplay(CommandsInterface.CLIR_SUPPRESSION, null);
        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi).setCLIR(eq(CommandsInterface.CLIR_SUPPRESSION), messageCaptor.capture());
        Message message = messageCaptor.getValue();
        assertNotNull(message);
        message.obj = AsyncResult.forMessage(message);
        // Now Call registered to network again and the CLIR mode sent should reflect the new value.
        mPhoneUT.sendEmptyMessage(Phone.EVENT_REGISTERED_TO_NETWORK);
        processAllMessages();
        verify(mMockCi).setCLIR(eq(CommandsInterface.CLIR_SUPPRESSION), any());
    }

    @Test
    @SmallTest
    public void testWpsClirActiveDialOverCs() throws Exception {
        try {
            setupForWpsCallTest();

            mContextFixture.getCarrierConfigBundle().putBoolean(
                    CarrierConfigManager.KEY_SUPPORT_WPS_OVER_IMS_BOOL, false);

            mPhoneUT.dial("*31#*27216505551212",
                    new PhoneInternalInterface.DialArgs.Builder().build());

            verify(mCT).dialGsm("*27216505551212", CommandsInterface.CLIR_SUPPRESSION, null, null);
            verify(mImsCT).hangupAllConnections();
        } catch (CallStateException e) {
            fail();
        }
    }

    @Test
    @SmallTest
    public void testWpsClirInactiveDialOverCs() throws Exception {
        try {
            setupForWpsCallTest();

            mContextFixture.getCarrierConfigBundle().putBoolean(
                    CarrierConfigManager.KEY_SUPPORT_WPS_OVER_IMS_BOOL, false);

            mPhoneUT.dial("#31#*27216505551212",
                    new PhoneInternalInterface.DialArgs.Builder().build());

            verify(mCT).dialGsm("*27216505551212", CommandsInterface.CLIR_INVOCATION, null, null);
            verify(mImsCT).hangupAllConnections();
        } catch (CallStateException e) {
            fail();
        }
    }

    @Test
    @SmallTest
    public void testWpsDialOverIms() throws Exception {
        try {
            setupForWpsCallTest();

            mContextFixture.getCarrierConfigBundle().putBoolean(
                    CarrierConfigManager.KEY_SUPPORT_WPS_OVER_IMS_BOOL, true);

            mPhoneUT.dial("*27216505551212",
                    new PhoneInternalInterface.DialArgs.Builder().build());
            verify(mCT).dialGsm(eq("*27216505551212"), any(PhoneInternalInterface.DialArgs.class));
            verify(mImsCT, never()).hangupAllConnections();
        } catch (CallStateException e) {
            fail();
        }
    }

    @Test
    @SmallTest
    public void testWpsClirActiveDialOverIms() throws Exception {
        try {
            setupForWpsCallTest();

            mContextFixture.getCarrierConfigBundle().putBoolean(
                    CarrierConfigManager.KEY_SUPPORT_WPS_OVER_IMS_BOOL, true);

            mPhoneUT.dial("*31#*27216505551212",
                    new PhoneInternalInterface.DialArgs.Builder().build());
            verify(mCT).dialGsm("*27216505551212", CommandsInterface.CLIR_SUPPRESSION, null, null);
            verify(mImsCT, never()).hangupAllConnections();
        } catch (CallStateException e) {
            fail();
        }
    }

    @Test
    @SmallTest
    public void testWpsClirInactiveDialOverIms() throws Exception {
        try {
            setupForWpsCallTest();

            mContextFixture.getCarrierConfigBundle().putBoolean(
                    CarrierConfigManager.KEY_SUPPORT_WPS_OVER_IMS_BOOL, true);

            mPhoneUT.dial("#31#*27216505551212",
                    new PhoneInternalInterface.DialArgs.Builder().build());

            verify(mCT).dialGsm("*27216505551212", CommandsInterface.CLIR_INVOCATION, null, null);
            verify(mImsCT, never()).hangupAllConnections();
        } catch (CallStateException e) {
            fail();
        }
    }

    @Test
    @SmallTest
    public void testHandlePinMmi() {
        assertFalse(mPhoneUT.handlePinMmi("1234567890"));
    }

    @Test
    @SmallTest
    public void testEmergencySmsMode() throws Exception {
        String emergencyNumber = "111";
        String nonEmergencyNumber = "222";
        int timeout = 200;
        mContextFixture.getCarrierConfigBundle().putInt(
                CarrierConfigManager.KEY_EMERGENCY_SMS_MODE_TIMER_MS_INT, timeout);
        mCarrierConfigChangeListener.onCarrierConfigChanged(0, 0, 0, 0);
        doReturn(true).when(mTelephonyManager).isEmergencyNumber(emergencyNumber);
        RadioInterfaceCapabilityController radioController = mock(
                RadioInterfaceCapabilityController.class);
        replaceInstance(RadioInterfaceCapabilityController.class, "sInstance", null,
                radioController);

        mPhoneUT.notifySmsSent(nonEmergencyNumber);
        processAllMessages();
        assertFalse(mPhoneUT.isInEmergencySmsMode());

        mPhoneUT.notifySmsSent(emergencyNumber);
        processAllMessages();
        assertTrue(mPhoneUT.isInEmergencySmsMode());
        // mTimeLastEmergencySmsSentMs uses System.currentTimeMillis()
        waitForMs(timeout + 5);
        processAllMessages();
        assertFalse(mPhoneUT.isInEmergencySmsMode());

        // Feature not supported
        mContextFixture.getCarrierConfigBundle().putInt(
                CarrierConfigManager.KEY_EMERGENCY_SMS_MODE_TIMER_MS_INT, 0);
        mCarrierConfigChangeListener.onCarrierConfigChanged(0, 0, 0, 0);
        mPhoneUT.notifySmsSent(emergencyNumber);
        processAllMessages();
        assertFalse(mPhoneUT.isInEmergencySmsMode());
    }

    @Test
    @SmallTest
    public void testEmergencySmsModeTimerUpdate() throws Exception {
        String emergencyNumber = "111";
        int timeout = 200;
        mContextFixture.getCarrierConfigBundle().putInt(
                CarrierConfigManager.KEY_EMERGENCY_SMS_MODE_TIMER_MS_INT, timeout);
        mCarrierConfigChangeListener.onCarrierConfigChanged(0, 0, 0, 0);
        doReturn(true).when(mTelephonyManager).isEmergencyNumber(emergencyNumber);
        RadioInterfaceCapabilityController radioController = mock(
                RadioInterfaceCapabilityController.class);
        replaceInstance(RadioInterfaceCapabilityController.class, "sInstance", null,
                radioController);

        mPhoneUT.notifySmsSent(emergencyNumber);
        processAllMessages();
        assertTrue(mPhoneUT.isInEmergencySmsMode());

        // Update timer to 0 (unsupported) while in emergency SMS mode
        mContextFixture.getCarrierConfigBundle().putInt(
                CarrierConfigManager.KEY_EMERGENCY_SMS_MODE_TIMER_MS_INT, 0);
        mCarrierConfigChangeListener.onCarrierConfigChanged(0, 0, 0, 0);
        processAllMessages();
        // It should now return false even if the original timer hadn't expired
        assertFalse(mPhoneUT.isInEmergencySmsMode());
    }

    @Test
    @SmallTest
    public void testEmergencySmsModeWithTelephonyFeatureMapping() throws Exception {
        String emergencyNumber = "111";
        int timeout = 200;
        mContextFixture.getCarrierConfigBundle().putInt(
                CarrierConfigManager.KEY_EMERGENCY_SMS_MODE_TIMER_MS_INT, timeout);
        mCarrierConfigChangeListener.onCarrierConfigChanged(0, 0, 0, 0);
        doReturn(true).when(mTelephonyManager).isEmergencyNumber(emergencyNumber);
        RadioInterfaceCapabilityController radioController = mock(
                RadioInterfaceCapabilityController.class);
        replaceInstance(RadioInterfaceCapabilityController.class, "sInstance", null,
                radioController);

        // Feature flag enabled
        // Device does not have FEATURE_TELEPHONY_MESSAGING
        doReturn(false).when(mPackageManager).hasSystemFeature(
                eq(PackageManager.FEATURE_TELEPHONY_MESSAGING));
        mPhoneUT.notifySmsSent(emergencyNumber);
        processAllMessages();
        assertFalse(mPhoneUT.isInEmergencySmsMode());

        // Device has FEATURE_TELEPHONY_MESSAGING
        doReturn(true).when(mPackageManager).hasSystemFeature(
                eq(PackageManager.FEATURE_TELEPHONY_MESSAGING));
        mPhoneUT.notifySmsSent(emergencyNumber);
        processAllMessages();
        assertTrue(mPhoneUT.isInEmergencySmsMode());
    }

    @Test
    @SmallTest
    public void testIsInEmergencySmsModeInitialization() throws Exception {
        // Create a new GsmCdmaPhone instance so it is not initialized.
        GsmCdmaPhone phone = new GsmCdmaPhone(mContext, mSimulatedCommands, mNotifier, true, 0,
            PhoneConstants.PHONE_TYPE_GSM, mTelephonyComponentFactory, (c, p) -> mImsManager,
                mFeatureFlags);

        // Mocking CarrierConfigManager to throw an IllegalStateException
        doThrow(new IllegalStateException("CarrierConfig not ready")).when(mCarrierConfigManager)
                .getConfigForSubId(anyInt(), any());

        // Call isInEmergencySmsMode() when uninitialized. It should hit the initialization block,
        // catch the exception, and return false due to the finally block.
        assertFalse(phone.isInEmergencySmsMode());

        // Verify that registerCarrierConfigChangeListener was called once during initialization.
        verify(mCarrierConfigManager, atLeastOnce()).registerCarrierConfigChangeListener(any(),
                any(CarrierConfigManager.CarrierConfigChangeListener.class));
    }

    @Test
    @SmallTest
    public void testIsInEmergencySmsModeInitializationSuccess() throws Exception {
        // Create a new GsmCdmaPhone instance so it is not initialized.
        GsmCdmaPhone phone = new GsmCdmaPhone(mContext, mSimulatedCommands, mNotifier, true, 0,
            PhoneConstants.PHONE_TYPE_GSM, mTelephonyComponentFactory, (c, p) -> mImsManager,
                mFeatureFlags);

        int timeout = 200;
        mContextFixture.getCarrierConfigBundle().putInt(
                CarrierConfigManager.KEY_EMERGENCY_SMS_MODE_TIMER_MS_INT, timeout);

        // First call should initialize and return false due to finally block.
        assertFalse(phone.isInEmergencySmsMode());

        // Second call should skip initialization and proceed with normal logic.
        // Since no emergency SMS was sent, it should still return false.
        assertFalse(phone.isInEmergencySmsMode());

        // Now send an emergency SMS and check it returns true.
        String emergencyNumber = "111";
        doReturn(true).when(mTelephonyManager).isEmergencyNumber(emergencyNumber);
        phone.notifySmsSent(emergencyNumber);
        processAllMessages();
        assertTrue(phone.isInEmergencySmsMode());
    }

    @Test
    @SmallTest
    public void testVoiceMailNumberGsm() {
        String voiceMailNumber = "1234567890";
        // first test for GSM
        assertEquals(PhoneConstants.PHONE_TYPE_GSM, mPhoneUT.getPhoneType());

        // no resource or sharedPreference set -- should be null
        assertEquals(null, mPhoneUT.getVoiceMailNumber());

        // config_telephony_use_own_number_for_voicemail
        mContextFixture.getCarrierConfigBundle()
                .putBoolean(CarrierConfigManager
                        .KEY_CONFIG_TELEPHONY_USE_OWN_NUMBER_FOR_VOICEMAIL_BOOL, true);
        doReturn(voiceMailNumber).when(mSimRecords).getMsisdnNumber();
        assertEquals(voiceMailNumber, mPhoneUT.getVoiceMailNumber());

        // voicemail number from config
        mContextFixture.getCarrierConfigBundle().
                putString(CarrierConfigManager.KEY_DEFAULT_VM_NUMBER_STRING, voiceMailNumber);
        assertEquals(voiceMailNumber, mPhoneUT.getVoiceMailNumber());

        // voicemail number from config for roaming network
        String voiceMailNumberForRoaming = "1234567892";
        mContextFixture.getCarrierConfigBundle()
                .putString(CarrierConfigManager.KEY_DEFAULT_VM_NUMBER_ROAMING_STRING,
                        voiceMailNumberForRoaming);

        // voicemail number from config for roaming network and ims unregistered
        String voiceMailNumberForImsRoamingAndUnregistered = "1234567893";
        mContextFixture.getCarrierConfigBundle().putString(
                CarrierConfigManager.KEY_DEFAULT_VM_NUMBER_ROAMING_AND_IMS_UNREGISTERED_STRING,
                        voiceMailNumberForImsRoamingAndUnregistered);

        //Verify voicemail number for home
        doReturn(false).when(mSST.mSS).getRoaming();
        doReturn(true).when(mSST).isImsRegistered();
        assertEquals(voiceMailNumber, mPhoneUT.getVoiceMailNumber());
        //Move to ims condition, verify voicemail number for ims unregistered
        doReturn(false).when(mSST).isImsRegistered();
        assertEquals(voiceMailNumber, mPhoneUT.getVoiceMailNumber());
        //Move to roaming condition, verify voicemail number for roaming
        doReturn(true).when(mSST.mSS).getRoaming();
        assertEquals(voiceMailNumberForImsRoamingAndUnregistered, mPhoneUT.getVoiceMailNumber());
        //Move to ims condition, verify voicemail number for roaming
        doReturn(true).when(mSST).isImsRegistered();
        assertEquals(voiceMailNumberForRoaming, mPhoneUT.getVoiceMailNumber());
        //Move to home condition, verify voicemail number for home
        doReturn(false).when(mSST.mSS).getRoaming();
        assertEquals(voiceMailNumber, mPhoneUT.getVoiceMailNumber());

        // voicemail number that is explicitly set
        voiceMailNumber = "1234567891";
        mPhoneUT.setVoiceMailNumber("alphaTag", voiceMailNumber, null);
        verify(mSimRecords).setVoiceMailNumber(eq("alphaTag"), eq(voiceMailNumber),
                nullable(Message.class));

        doReturn(voiceMailNumber).when(mSimRecords).getVoiceMailNumber();
        assertEquals(voiceMailNumber, mPhoneUT.getVoiceMailNumber());
    }

    @FlakyTest
    @Test
    @Ignore
    public void testVoiceMailCount() {
        // initial value
        assertEquals(0, mPhoneUT.getVoiceMessageCount());

        // old sharedPreference set (testing upgrade from M to N scenario)
        SharedPreferences sharedPreferences =
                PreferenceManager.getDefaultSharedPreferences(mContext);
        SharedPreferences.Editor editor = sharedPreferences.edit();
        String imsi = "1234567890";
        editor.putString("vm_id_key", imsi);
        editor.putInt("vm_count_key", 5);
        editor.apply();
        doReturn(imsi).when(mSimRecords).getIMSI();

        // updateVoiceMail should read old shared pref and delete it and new sharedPref should be
        // updated now
        doReturn(-1).when(mSimRecords).getVoiceMessageCount();
        mPhoneUT.updateVoiceMail();
        assertEquals(5, mPhoneUT.getVoiceMessageCount());
        assertEquals(null, sharedPreferences.getString("vm_id_key", null));
        assertEquals(5, sharedPreferences.getInt("vm_count_key" + mPhoneUT.getSubId(), 0));

        // sim records return count as 0, that overrides shared preference
        doReturn(0).when(mSimRecords).getVoiceMessageCount();
        mPhoneUT.updateVoiceMail();
        assertEquals(0, mPhoneUT.getVoiceMessageCount());

        // sim records return count as -1
        doReturn(-1).when(mSimRecords).getVoiceMessageCount();
        mPhoneUT.updateVoiceMail();
        assertEquals(-1, mPhoneUT.getVoiceMessageCount());

        // sim records return count as -1 and sharedPreference says 0
        mPhoneUT.setVoiceMessageCount(0);
        mPhoneUT.updateVoiceMail();
        assertEquals(-1, mPhoneUT.getVoiceMessageCount());

        // sim records return count as -1 and sharedPreference says 2
        mPhoneUT.setVoiceMessageCount(2);
        mPhoneUT.updateVoiceMail();
        assertEquals(2, mPhoneUT.getVoiceMessageCount());

        // sim records return count as 0 and sharedPreference says 2
        doReturn(0).when(mSimRecords).getVoiceMessageCount();
        mPhoneUT.setVoiceMessageCount(2);
        mPhoneUT.updateVoiceMail();
        assertEquals(0, mPhoneUT.getVoiceMessageCount());
    }

    @Test
    @SmallTest
    public void testGetCallForwardingOption() {
        // invalid reason (-1)
        mPhoneUT.getCallForwardingOption(-1, null);
        verify(mSimulatedCommandsVerifier, times(0)).queryCallForwardStatus(
                anyInt(), anyInt(), nullable(String.class), nullable(Message.class));

        // valid reason
        String imsi = "1234567890";
        doReturn(imsi).when(mSimRecords).getIMSI();
        mPhoneUT.getCallForwardingOption(CF_REASON_UNCONDITIONAL, null);
        verify(mSimulatedCommandsVerifier).queryCallForwardStatus(
                eq(CF_REASON_UNCONDITIONAL), eq(CommandsInterface.SERVICE_CLASS_VOICE),
                nullable(String.class), nullable(Message.class));
        processAllMessages();
        verify(mSimRecords).setVoiceCallForwardingFlag(anyInt(), anyBoolean(),
                nullable(String.class));

        // should have updated shared preferences
        SharedPreferences sharedPreferences = PreferenceManager.
                getDefaultSharedPreferences(mContext);
        assertEquals(IccRecords.CALL_FORWARDING_STATUS_DISABLED,
                sharedPreferences.getInt(Phone.CF_STATUS + mPhoneUT.getSubId(),
                        IccRecords.CALL_FORWARDING_STATUS_ENABLED));

        // clean up
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.remove(Phone.CF_STATUS + mPhoneUT.getSubId());
        editor.apply();
    }

    @Test
    @SmallTest
    public void testSetCallForwardingOption() {
        String cfNumber = "1234567890";

        // invalid action
        mPhoneUT.setCallForwardingOption(-1, CF_REASON_UNCONDITIONAL,
                cfNumber, 0, null);
        verify(mSimulatedCommandsVerifier, times(0)).setCallForward(anyInt(), anyInt(), anyInt(),
                nullable(String.class), anyInt(), nullable(Message.class));

        // valid action
        mPhoneUT.setCallForwardingOption(CF_ACTION_ENABLE, CF_REASON_UNCONDITIONAL, cfNumber, 0,
                null);
        verify(mSimulatedCommandsVerifier).setCallForward(eq(CF_ACTION_ENABLE),
                eq(CF_REASON_UNCONDITIONAL), anyInt(), eq(cfNumber), eq(0),
                nullable(Message.class));
        processAllMessages();
        verify(mSimRecords).setVoiceCallForwardingFlag(anyInt(), anyBoolean(), eq(cfNumber));
    }

    private void verifyEcbmIntentSent(int times, boolean isInEcm) throws Exception {
        ArgumentCaptor<Intent> intentArgumentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, atLeast(times)).sendStickyBroadcastAsUser(intentArgumentCaptor.capture(),
                any());
        Intent intent = intentArgumentCaptor.getValue();
        assertEquals(TelephonyIntents.ACTION_EMERGENCY_CALLBACK_MODE_CHANGED, intent.getAction());
        assertEquals(isInEcm, intent.getBooleanExtra(
                TelephonyManager.EXTRA_PHONE_IN_ECM_STATE, false));
    }

    @Test
    @SmallTest
    public void testEcmCancelledPreservedThroughSrvcc() throws Exception {
        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);
        assertFalse(mPhoneUT.isEcmCanceledForEmergency());
        // Set ECM cancelled state on ImsPhone to be transferred via migrateFrom
        doReturn(true).when(mImsPhone).isEcmCanceledForEmergency();
        verify(mSimulatedCommandsVerifier).registerForSrvccStateChanged(any(),
                eq(EVENT_SRVCC_STATE_CHANGED), any());

        // Start SRVCC
        Message msg = Message.obtain();
        msg.what = EVENT_SRVCC_STATE_CHANGED;
        msg.obj = new AsyncResult(null, new int[]{TelephonyManager.SRVCC_STATE_HANDOVER_STARTED},
                null);
        mPhoneUT.sendMessage(msg);
        processAllMessages();

        // verify ECM cancelled is transferred correctly.
        assertTrue(mPhoneUT.isEcmCanceledForEmergency());
    }

    @Test
    @SmallTest
    public void testCallForwardingIndicator() {
        doReturn(IccRecords.CALL_FORWARDING_STATUS_UNKNOWN).when(mSimRecords).
                getVoiceCallForwardingFlag();

        // invalid subId
        doReturn(SubscriptionManager.INVALID_SUBSCRIPTION_ID).when(mSubscriptionManagerService)
                .getSubId(anyInt());
        assertEquals(false, mPhoneUT.getCallForwardingIndicator());

        // valid subId, sharedPreference not present
        int subId1 = 0;
        int subId2 = 1;
        doReturn(subId1).when(mSubscriptionManagerService).getSubId(anyInt());
        assertEquals(false, mPhoneUT.getCallForwardingIndicator());

        // old sharedPreference present
        String imsi = "1234";
        doReturn(imsi).when(mSimRecords).getIMSI();
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(mContext);
        SharedPreferences.Editor editor = sp.edit();
        editor.putString(Phone.CF_ID, imsi);
        editor.putInt(Phone.CF_STATUS, IccRecords.CALL_FORWARDING_STATUS_ENABLED);
        editor.apply();
        assertEquals(true, mPhoneUT.getCallForwardingIndicator());

        // old sharedPreference should be removed now
        assertEquals(null, sp.getString(Phone.CF_ID, null));
        assertEquals(IccRecords.CALL_FORWARDING_STATUS_UNKNOWN,
                sp.getInt(Phone.CF_ID, IccRecords.CALL_FORWARDING_STATUS_UNKNOWN));

        // now verify value from new sharedPreference
        assertEquals(true, mPhoneUT.getCallForwardingIndicator());

        // check for another subId
        doReturn(subId2).when(mSubscriptionManagerService).getSubId(anyInt());
        assertEquals(false, mPhoneUT.getCallForwardingIndicator());

        // set value for the new subId in sharedPreference
        editor.putInt(Phone.CF_STATUS + subId2, IccRecords.CALL_FORWARDING_STATUS_ENABLED);
        editor.apply();
        assertEquals(true, mPhoneUT.getCallForwardingIndicator());

        // switching back to previous subId, stored value should still be available
        doReturn(subId1).when(mSubscriptionManagerService).getSubId(anyInt());
        assertEquals(true, mPhoneUT.getCallForwardingIndicator());

        // cleanup
        editor.remove(Phone.CF_STATUS + subId1);
        editor.remove(Phone.CF_STATUS + subId2);
        editor.apply();
    }

    @Test
    @SmallTest
    public void testGetIccCardUnknownAndAbsent() {
        // If UiccSlot.isStateUnknown is true, we should return a placeholder IccCard with the state
        // set to UNKNOWN
        doReturn(null).when(mUiccController).getUiccProfileForPhone(anyInt());
        UiccSlot mockSlot = mock(UiccSlot.class);
        doReturn(mockSlot).when(mUiccController).getUiccSlotForPhone(anyInt());
        doReturn(true).when(mockSlot).isStateUnknown();

        IccCard iccCard = mPhoneUT.getIccCard();
        assertEquals(IccCardConstants.State.UNKNOWN, iccCard.getState());

        // if isStateUnknown is false, we should return a placeholder IccCard with the state set to
        // ABSENT
        doReturn(false).when(mockSlot).isStateUnknown();
        iccCard = mPhoneUT.getIccCard();
        assertEquals(IccCardConstants.State.ABSENT, iccCard.getState());
    }

    @Test
    @SmallTest
    public void testGetEmptyIccCard() {
        doReturn(null).when(mUiccController).getUiccProfileForPhone(anyInt());
        doReturn(null).when(mUiccController).getUiccSlotForPhone(anyInt());

        IccCard iccCard = mPhoneUT.getIccCard();

        // The iccCard should be a placeholder object, not null.
        assertTrue(!(iccCard instanceof UiccProfile));

        assertTrue(iccCard != null);
        assertEquals(IccCardConstants.State.UNKNOWN, iccCard.getState());
        assertEquals(null, iccCard.getIccRecords());
        assertEquals(false, iccCard.getIccLockEnabled());
        assertEquals(false, iccCard.getIccFdnEnabled());
        assertEquals(false, iccCard.isApplicationOnIcc(
                IccCardApplicationStatus.AppType.APPTYPE_SIM));
        assertEquals(false, iccCard.hasIccCard());
        assertEquals(false, iccCard.getIccPin2Blocked());
        assertEquals(false, iccCard.getIccPuk2Blocked());

        Message onComplete = mTestHandler.obtainMessage(EVENT_SET_ICC_LOCK_ENABLED);
        iccCard.setIccLockEnabled(true, "password", onComplete);

        processAllMessages();

        ArgumentCaptor<Message> messageArgumentCaptor = ArgumentCaptor.forClass(Message.class);
        // Verify that message is sent back with exception.
        verify(mTestHandler, times(1)).sendMessageAtTime(messageArgumentCaptor.capture(),
                anyLong());
        Message message = messageArgumentCaptor.getAllValues().get(0);
        AsyncResult ret = (AsyncResult) message.obj;
        assertEquals(EVENT_SET_ICC_LOCK_ENABLED, message.what);
        assertTrue(ret.exception != null);
    }

    @Test
    @SmallTest
    public void testGetCsCallRadioTech() {
        ServiceState ss = new ServiceState();
        mSST.mSS = ss;

        // vrs in-service, vrat umts, expected umts
        ss.setVoiceRegState(ServiceState.STATE_IN_SERVICE);
        NetworkRegistrationInfo nri = new NetworkRegistrationInfo.Builder()
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setDomain(NetworkRegistrationInfo.DOMAIN_CS)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_UMTS)
                .build();
        ss.addNetworkRegistrationInfo(nri);
        assertEquals(mPhoneUT.getCsCallRadioTech(), ServiceState.RIL_RADIO_TECHNOLOGY_UMTS);

        // vrs oos, vrat umts, expected unknown
        ss.setVoiceRegState(ServiceState.STATE_OUT_OF_SERVICE);
        assertEquals(mPhoneUT.getCsCallRadioTech(), ServiceState.RIL_RADIO_TECHNOLOGY_UNKNOWN);

        // vrs in-service, vrat lte, expected unknown
        ss.setVoiceRegState(ServiceState.STATE_IN_SERVICE);
        nri = new NetworkRegistrationInfo.Builder()
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setDomain(NetworkRegistrationInfo.DOMAIN_CS)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_LTE)
                .build();
        ss.addNetworkRegistrationInfo(nri);
        assertEquals(mPhoneUT.getCsCallRadioTech(), ServiceState.RIL_RADIO_TECHNOLOGY_UNKNOWN);
    }

    @Test
    @SmallTest
    public void testGetLine1NumberForGsmPhone() {
        final String msisdn = "+1234567890";
        doReturn(msisdn).when(mSimRecords).getMsisdnNumber();
        assertEquals(msisdn, mPhoneUT.getLine1Number());
    }

    @Test
    @SmallTest
    public void testEnableUiccApplications() throws Exception {
        mPhoneUT.mCi = mMockCi;
        // UiccSlot is null. Doing nothing.
        mPhoneUT.enableUiccApplications(true, null);
        verify(mMockCi, never()).enableUiccApplications(anyBoolean(), any());

        // Card state is not PRESENT. Doing nothing.
        doReturn(mUiccSlot).when(mUiccController).getUiccSlotForPhone(anyInt());
        doReturn(IccCardStatus.CardState.CARDSTATE_ABSENT).when(mUiccSlot).getCardState();
        mPhoneUT.enableUiccApplications(true, null);
        verify(mMockCi, never()).enableUiccApplications(anyBoolean(), any());

        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mUiccSlot).getCardState();
        Message message = Message.obtain();
        mPhoneUT.enableUiccApplications(true, message);
        verify(mMockCi).enableUiccApplications(eq(true), eq(message));
    }

    @Test
    @SmallTest
    public void testReapplyUiccApplicationEnablementNotNeeded() throws Exception {
        mPhoneUT.mCi = mMockCi;
        // UiccSlot is null, or not present, or mUiccApplicationsEnabled is not available, or IccId
        // is not available, Doing nothing.
        doReturn(mUiccSlot).when(mUiccController).getUiccSlotForPhone(anyInt());
        Message.obtain(mPhoneUT, EVENT_ICC_CHANGED, null).sendToTarget();
        processAllMessages();
        doReturn(IccCardStatus.CardState.CARDSTATE_ABSENT).when(mUiccSlot).getCardState();
        Message.obtain(mPhoneUT, EVENT_ICC_CHANGED, null).sendToTarget();
        processAllMessages();
        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mUiccSlot).getCardState();
        Message.obtain(mPhoneUT, EVENT_ICC_CHANGED, null).sendToTarget();
        Message.obtain(mPhoneUT, EVENT_UICC_APPS_ENABLEMENT_STATUS_CHANGED,
                new AsyncResult(null, true, null)).sendToTarget();
        processAllMessages();

        verify(mSubscriptionManagerService, never()).getAllSubInfoList(anyString(), anyString());

        // Have IccId defined. But expected value and current value are the same. So no RIL command
        // should be sent.
        String iccId = "Fake iccId";
        doReturn(iccId).when(mUiccSlot).getIccId(anyInt());
        Message.obtain(mPhoneUT, EVENT_ICC_CHANGED, null).sendToTarget();
        processAllMessages();
        verify(mSubscriptionManagerService).getAllSubInfoList(anyString(),
                nullable(String.class));
        verify(mMockCi, never()).enableUiccApplications(anyBoolean(), any());
    }

    @Test
    @SmallTest
    public void testReapplyUiccApplicationEnablementSuccess() throws Exception {
        mPhoneUT.mCi = mMockCi;
        // Set SIM to be present, with a fake iccId, and notify enablement being false.
        doReturn(mUiccSlot).when(mUiccController).getUiccSlotForPhone(anyInt());
        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mUiccSlot).getCardState();
        String iccId = "Fake iccId";
        doReturn(iccId).when(mUiccSlot).getIccId(anyInt());
        Message.obtain(mPhoneUT, EVENT_UICC_APPS_ENABLEMENT_STATUS_CHANGED,
                new AsyncResult(null, false, null)).sendToTarget();
        processAllMessages();

        // Should try to enable uicc applications as by default hey are expected to be true.
        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi, times(1)).enableUiccApplications(eq(true), messageCaptor.capture());
        // Send message back with no exception.
        AsyncResult.forMessage(messageCaptor.getValue(), null, null);
        messageCaptor.getValue().sendToTarget();
        processAllMessages();

        // There shouldn't be any retry message.
        moveTimeForward(5000);
        processAllMessages();
        verify(mMockCi, times(1)).enableUiccApplications(eq(true), any());
    }

    @Test
    @SmallTest
    public void testSetRadioPower() throws Exception {
        mPhoneUT.setRadioPower(false);
        verify(mSST).setRadioPowerForReason(false, false, false, false,
                TelephonyManager.RADIO_POWER_REASON_USER);

        // Turn on radio for emergency call.
        mPhoneUT.setRadioPower(true, true, false, true);
        verify(mSST).setRadioPowerForReason(true, true, false, true,
                TelephonyManager.RADIO_POWER_REASON_USER);
    }

    @Test
    @SmallTest
    public void testSetRadioPowerOnForTestEmergencyCall() {
        mPhoneUT.setRadioPower(false);
        verify(mSST).setRadioPowerForReason(false, false, false, false,
                TelephonyManager.RADIO_POWER_REASON_USER);

        mPhoneUT.setRadioPowerOnForTestEmergencyCall(false);
        verify(mSST).clearAllRadioOffReasons();
        verify(mSST).setRadioPowerForReason(eq(true), eq(false), anyBoolean(), eq(false),
                eq(TelephonyManager.RADIO_POWER_REASON_USER));
    }

    @Test
    @SmallTest
    public void testReapplyUiccApplicationEnablementRetry() throws Exception {
        mPhoneUT.mCi = mMockCi;
        // Set SIM to be present, with a fake iccId, and notify enablement being false.
        doReturn(mUiccSlot).when(mUiccController).getUiccSlotForPhone(anyInt());
        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mUiccSlot).getCardState();
        String iccId = "Fake iccId";
        doReturn(iccId).when(mUiccSlot).getIccId(anyInt());
        Message.obtain(mPhoneUT, EVENT_UICC_APPS_ENABLEMENT_STATUS_CHANGED,
                new AsyncResult(null, false, null)).sendToTarget();
        processAllMessages();

        // Should try to enable uicc applications as by default hey are expected to be true.
        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi).enableUiccApplications(eq(true), messageCaptor.capture());
        clearInvocations(mMockCi);
        for (int i = 0; i < GsmCdmaPhone.ENABLE_UICC_APPS_MAX_RETRIES; i++) {
            // Send message back with SIM_BUSY exception. Should retry.
            AsyncResult.forMessage(messageCaptor.getValue(), null, new CommandException(
                    CommandException.Error.SIM_BUSY));
            messageCaptor.getValue().sendToTarget();
            processAllMessages();
            // There should be a retry message.
            moveTimeForward(5000);
            processAllMessages();
            verify(mMockCi).enableUiccApplications(eq(true), messageCaptor.capture());
            clearInvocations(mMockCi);
        }

        // Reaches max retries. Should NOT retry.
        AsyncResult.forMessage(messageCaptor.getValue(), null, new CommandException(
                CommandException.Error.SIM_BUSY));
        messageCaptor.getValue().sendToTarget();
        processAllMessages();
        // There should NOT be a retry message.
        moveTimeForward(5000);
        processAllMessages();
        verify(mMockCi, never()).enableUiccApplications(eq(true), messageCaptor.capture());
        clearInvocations(mMockCi);
    }

    @Test
    @SmallTest
    public void testSendUssdInService() throws Exception {
        PhoneInternalInterface.DialArgs dialArgs = new PhoneInternalInterface.DialArgs
                .Builder().setVideoState(VideoProfile.STATE_AUDIO_ONLY).build();

        setupTestSendUssd(dialArgs);

        // ServiceState is in service.
        doReturn(ServiceState.STATE_IN_SERVICE).when(mSST.mSS).getState();
        mPhoneUT.dial("*135#", dialArgs);
        verify(mMockCi).sendUSSD(eq("*135#"), any());
    }

    @Test
    @SmallTest
    public void testSendUssdInOutOfService() throws Exception {
        PhoneInternalInterface.DialArgs dialArgs = new PhoneInternalInterface.DialArgs
                .Builder().setVideoState(VideoProfile.STATE_AUDIO_ONLY).build();

        setupTestSendUssd(dialArgs);

        // ServiceState is out of service
        doReturn(ServiceState.STATE_OUT_OF_SERVICE).when(mSST.mSS)
                .getState(); /* CS out of service */
        doReturn(ServiceState.STATE_IN_SERVICE).when(mSST.mSS).getDataRegState();
        doReturn(ServiceState.RIL_RADIO_TECHNOLOGY_GSM).when(mSST.mSS)
                .getRilDataRadioTechnology(); /* PS not in LTE */
        mPhoneUT.dial("*135#", dialArgs);
        verify(mMockCi).sendUSSD(eq("*135#"), any());
    }

    @Test
    @SmallTest
    public void testSendUssdInAirplaneMode() throws Exception {
        PhoneInternalInterface.DialArgs dialArgs = new PhoneInternalInterface.DialArgs
                .Builder().setVideoState(VideoProfile.STATE_AUDIO_ONLY).build();

        setupTestSendUssd(dialArgs);

        // ServiceState is airplane mode.
        doReturn(ServiceState.STATE_POWER_OFF).when(mSST.mSS).getState(); /* CS POWER_OFF */
        mPhoneUT.dial("*135#", dialArgs);
        verify(mMockCi).sendUSSD(eq("*135#"), any());
    }

    private void setupTestSendUssd(PhoneInternalInterface.DialArgs dialArgs) throws Exception {
        mPhoneUT.mCi = mMockCi;
        ServiceState mImsServiceState = mock(ServiceState.class);
        CallStateException callStateException = mock(CallStateException.class);

        // Enable VoWiFi
        doReturn(true).when(mImsManager).isVolteEnabledByPlatform();
        doReturn(true).when(mImsManager).isEnhanced4gLteModeSettingEnabledByUser();
        doReturn(mImsServiceState).when(mImsPhone).getServiceState();
        doReturn(ServiceState.STATE_IN_SERVICE).when(mImsServiceState).getState();
        doReturn(true).when(mImsPhone).isWifiCallingEnabled();

        // Disable UT/XCAP
        doReturn(false).when(mImsPhone).isUtEnabled();

        // Throw CallStateException(Phone.CS_FALLBACK) from ImsPhone.dial().
        doReturn(Phone.CS_FALLBACK).when(callStateException).getMessage();
        doThrow(callStateException).when(mImsPhone).dial(eq("*135#"),
                any(PhoneInternalInterface.DialArgs.class));

        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);
    }

    @Test
    public void testEventCarrierConfigChanged() throws Exception {
        doReturn(null).when(mSubscriptionManagerService).getSubscriptionProperty(anyInt(),
                eq(SubscriptionManager.NR_ADVANCED_CALLING_ENABLED), anyString(), anyString());
        addRadioCapabilities(new HashSet<>());

        mPhoneUT.mCi = mMockCi;
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi).getRadioCapability(captor.capture());
        assertEquals(captor.getValue().what, Phone.EVENT_GET_RADIO_CAPABILITY);
    }

    private void setIsCarrierConfigForIdentifiedCarrier(
            PersistableBundle carrierConfig, boolean isIdentified) {
        carrierConfig.putBoolean(
                CarrierConfigManager.KEY_CARRIER_CONFIG_APPLIED_BOOL,
                isIdentified);
    }

    @Test
    public void testNrCapabilityChanged_firstRequest_incompleteCarrierConfig_changeNeeded()
            throws Exception {
        mPhoneUT.mCi = mMockCi;
        PersistableBundle bundle = mContextFixture.getCarrierConfigBundle();
        bundle.putIntArray(CarrierConfigManager.KEY_CARRIER_NR_AVAILABILITIES_INT_ARRAY,
                new int[]{
                    CarrierConfigManager.CARRIER_NR_AVAILABILITY_NSA});
        addRadioCapabilities(new HashSet<>());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();


        verify(mMockCi, never()).isN1ModeEnabled(any());
        verify(mMockCi, never()).setN1ModeEnabled(anyBoolean(), any());

        setIsCarrierConfigForIdentifiedCarrier(bundle, true);

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi, times(1)).isN1ModeEnabled(messageCaptor.capture());
        AsyncResult.forMessage(messageCaptor.getValue(), Boolean.TRUE, null);
        messageCaptor.getValue().sendToTarget();
        processAllMessages();

        verify(mMockCi, times(1)).setN1ModeEnabled(eq(false), messageCaptor.capture());
    }

    @Test
    public void testNrCapabilityChanged_firstRequest_noChangeNeeded() throws Exception {
        mPhoneUT.mCi = mMockCi;
        PersistableBundle bundle = mContextFixture.getCarrierConfigBundle();
        bundle.putIntArray(CarrierConfigManager.KEY_CARRIER_NR_AVAILABILITIES_INT_ARRAY,
                new int[]{
                    CarrierConfigManager.CARRIER_NR_AVAILABILITY_NSA,
                    CarrierConfigManager.CARRIER_NR_AVAILABILITY_SA});
        setIsCarrierConfigForIdentifiedCarrier(bundle, true);
        addRadioCapabilities(new HashSet<>());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi, times(1)).isN1ModeEnabled(messageCaptor.capture());
        AsyncResult.forMessage(messageCaptor.getValue(), Boolean.TRUE, null);
        messageCaptor.getValue().sendToTarget();
        processAllMessages();

        verify(mMockCi, never()).setN1ModeEnabled(anyBoolean(), any());
    }

    @Test
    public void testNrCapabilityChanged_firstRequest_needsChange() throws Exception {
        mPhoneUT.mCi = mMockCi;
        PersistableBundle bundle = mContextFixture.getCarrierConfigBundle();
        bundle.putIntArray(CarrierConfigManager.KEY_CARRIER_NR_AVAILABILITIES_INT_ARRAY,
                new int[]{
                    CarrierConfigManager.CARRIER_NR_AVAILABILITY_NSA,
                    CarrierConfigManager.CARRIER_NR_AVAILABILITY_SA});
        setIsCarrierConfigForIdentifiedCarrier(bundle, true);
        addRadioCapabilities(new HashSet<>());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi, times(1)).isN1ModeEnabled(messageCaptor.capture());
        AsyncResult.forMessage(messageCaptor.getValue(), Boolean.FALSE, null);
        messageCaptor.getValue().sendToTarget();
        processAllMessages();

        verify(mMockCi, times(1)).setN1ModeEnabled(eq(true), messageCaptor.capture());
    }

    @Test
    public void testNrCapabilityChanged_CarrierConfigChanges() throws Exception {
        // Initialize the inner cache and set the modem to N1 mode = enabled/true
        testNrCapabilityChanged_firstRequest_needsChange();

        PersistableBundle bundle = mContextFixture.getCarrierConfigBundle();
        // Remove SA support and send an additional carrier config change
        bundle.putIntArray(
                CarrierConfigManager.KEY_CARRIER_NR_AVAILABILITIES_INT_ARRAY,
                new int[]{CarrierConfigManager.CARRIER_NR_AVAILABILITY_NSA});
        setIsCarrierConfigForIdentifiedCarrier(bundle, true);
        addRadioCapabilities(new HashSet<>());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi, times(1)).isN1ModeEnabled(any()); // not called again
        verify(mMockCi, times(1)).setN1ModeEnabled(eq(false), messageCaptor.capture());
    }

    @Test
    public void testNrCapabilityChanged_CarrierConfigChanges_ErrorResponse() throws Exception {
        mPhoneUT.mCi = mMockCi;
        for (int i = 0; i < 2; i++) {
            PersistableBundle bundle = mContextFixture.getCarrierConfigBundle();
            bundle.putIntArray(CarrierConfigManager.KEY_CARRIER_NR_AVAILABILITIES_INT_ARRAY,
                    new int[]{
                        CarrierConfigManager.CARRIER_NR_AVAILABILITY_NSA,
                        CarrierConfigManager.CARRIER_NR_AVAILABILITY_SA});
            setIsCarrierConfigForIdentifiedCarrier(bundle, true);
            addRadioCapabilities(new HashSet<>());

            mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
            processAllMessages();

            ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
            verify(mMockCi, times(i + 1)).isN1ModeEnabled(messageCaptor.capture());
            AsyncResult.forMessage(messageCaptor.getValue(), null, new RuntimeException());
            messageCaptor.getValue().sendToTarget();
            processAllMessages();

            verify(mMockCi, never()).setN1ModeEnabled(anyBoolean(), any());
        }
    }

    @Test
    public void testNrCapabilityChanged_firstRequest_ImsChanges() {
        mPhoneUT.mCi = mMockCi;
        Message passthroughMessage = mTestHandler.obtainMessage(0xC0FFEE);

        mPhoneUT.setN1ModeEnabled(false, passthroughMessage);
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi, times(1)).isN1ModeEnabled(messageCaptor.capture());
        assertEquals(messageCaptor.getValue().obj, passthroughMessage);
        AsyncResult.forMessage(messageCaptor.getValue(), Boolean.TRUE, null);
        messageCaptor.getValue().sendToTarget();
        processAllMessages();

        verify(mMockCi, times(1)).setN1ModeEnabled(eq(false), messageCaptor.capture());
        assertEquals(messageCaptor.getValue().obj, passthroughMessage);
        AsyncResult.forMessage(messageCaptor.getValue(), null, null);
        messageCaptor.getValue().sendToTarget();
        processAllMessages();

        // Verify the return message was received
        ArgumentCaptor<Message> messageArgumentCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mTestHandler, times(1)).sendMessageAtTime(messageArgumentCaptor.capture(),
                anyLong());
        assertEquals(messageArgumentCaptor.getValue(), passthroughMessage);

        mPhoneUT.setN1ModeEnabled(true, null);
        processAllMessages();

        verify(mMockCi, times(1)).isN1ModeEnabled(any()); // not called again
        verify(mMockCi, times(1)).setN1ModeEnabled(eq(true), messageCaptor.capture());
    }

    @Test
    public void testUpdateVoNrSettings_handlesUnidentifiedCarrierConfig() throws Exception {
        mPhoneUT.mCi = mMockCi;

        // SIM loaded
        doReturn(IccCardConstants.State.LOADED).when(mUiccProfile).getState();
        doReturn(mUiccProfile).when(mUiccController).getUiccProfileForPhone(anyInt());

        PersistableBundle bundle = mContextFixture.getCarrierConfigBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_VONR_ENABLED_BOOL, true);
        bundle.putBoolean(CarrierConfigManager.KEY_VONR_ON_BY_DEFAULT_BOOL, true);
        addRadioCapabilities(new HashSet<>());

        // carrier config changed with KEY_CARRIER_CONFIG_APPLIED_BOOL as false
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        // verify that mCi.setVoNrEnabled has never been called.
        verify(mMockCi, never()).setVoNrEnabled(anyBoolean(), any(), any());

        // set KEY_CARRIER_CONFIG_APPLIED_BOOL as true
        setIsCarrierConfigForIdentifiedCarrier(bundle, true);

        SubscriptionInfoInternal si = new SubscriptionInfoInternal.Builder()
                .setId(1)
                .setNrAdvancedCallingEnabled(1)
                .build();
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(anyInt());

        // carrier config changed with KEY_CARRIER_CONFIG_APPLIED_BOOL as true
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        // verify that mCi.setVoNrEnabled is called once.
        verify(mMockCi, times(1)).setVoNrEnabled(eq(true), any(), any());
    }

    private void setupForWpsCallTest() throws Exception {
        mSST.mSS = mServiceState;
        doReturn(ServiceState.STATE_IN_SERVICE).when(mServiceState).getState();
        when(mImsPhone.getCallTracker()).thenReturn(mImsCT);
        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = mGsmCdmaCall;
        mCT.mRingingCall = mGsmCdmaCall;
        doReturn(GsmCdmaCall.State.IDLE).when(mGsmCdmaCall).getState();
        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);
    }

    @Test
    public void testEventLceUpdate() {
        mPhoneUT.mCi = mMockCi;

        ArgumentCaptor<List<LinkCapacityEstimate>> captor = ArgumentCaptor.forClass(List.class);
        List<LinkCapacityEstimate> lceList1 = new ArrayList<>();
        lceList1.add(new LinkCapacityEstimate(LinkCapacityEstimate.LCE_TYPE_PRIMARY, 2000, 5000));
        lceList1.add(new LinkCapacityEstimate(LinkCapacityEstimate.LCE_TYPE_SECONDARY, 1000, 1500));

        List<LinkCapacityEstimate> lceList2 = new ArrayList<>();
        lceList2.add(new LinkCapacityEstimate(LinkCapacityEstimate.LCE_TYPE_COMBINED, 2000, 5000));

        List<LinkCapacityEstimate> lceList3 = new ArrayList<>();
        lceList3.add(new LinkCapacityEstimate(LinkCapacityEstimate.LCE_TYPE_COMBINED, 2000,
                LinkCapacityEstimate.INVALID));

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(GsmCdmaPhone.EVENT_LINK_CAPACITY_CHANGED,
                new AsyncResult(null, lceList1, null)));
        processAllMessages();
        verify(mNotifier, times(1))
                .notifyLinkCapacityEstimateChanged(any(), captor.capture());
        assertEquals(2, captor.getValue().size());
        LinkCapacityEstimate lce1 = captor.getValue().get(1);
        assertEquals(1000, lce1.getDownlinkCapacityKbps());
        assertEquals(LinkCapacityEstimate.LCE_TYPE_SECONDARY, lce1.getType());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(GsmCdmaPhone.EVENT_LINK_CAPACITY_CHANGED,
                new AsyncResult(null, lceList2, null)));
        processAllMessages();
        verify(mNotifier, times(2))
                .notifyLinkCapacityEstimateChanged(any(), captor.capture());
        assertEquals(1, captor.getValue().size());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(GsmCdmaPhone.EVENT_LINK_CAPACITY_CHANGED,
                new AsyncResult(null, lceList3, null)));
        processAllMessages();
        verify(mNotifier, times(3))
                .notifyLinkCapacityEstimateChanged(any(), captor.capture());
        LinkCapacityEstimate lce3 = captor.getValue().get(0);
        assertEquals(LinkCapacityEstimate.INVALID, lce3.getUplinkCapacityKbps());
        assertEquals(LinkCapacityEstimate.LCE_TYPE_COMBINED, lce3.getType());
    }

    @Test
    public void testNrCapabilityChanged_PreventToggleDuringSimLoading() throws Exception {
        mPhoneUT.mCi = mMockCi;
        clearInvocations(mMockCi);
        addRadioCapabilities(new HashSet<>());
        doReturn(mUiccProfile).when(mUiccController).getUiccProfileForPhone(anyInt());

        // 1. Initial state: SIM READY (not LOADED)
        doReturn(IccCardConstants.State.READY).when(mUiccProfile).getState();
        doReturn(IccCardConstants.State.READY).when(mIccCard).getState();

        // 2. Trigger Carrier Config change that would disable N1 (no SA)
        PersistableBundle bundle = mContextFixture.getCarrierConfigBundle();
        bundle.putIntArray(
                CarrierConfigManager.KEY_CARRIER_NR_AVAILABILITIES_INT_ARRAY,
                new int[]{CarrierConfigManager.CARRIER_NR_AVAILABILITY_NSA});
        setIsCarrierConfigForIdentifiedCarrier(bundle, true);

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        // VERIFY: No N1 commands are sent because SIM is NOT LOADED
        verify(mMockCi, never()).isN1ModeEnabled(any());
        verify(mMockCi, never()).setN1ModeEnabled(anyBoolean(), any());

        // 3. Set SIM state to LOADED and re-trigger config processing
        doReturn(IccCardConstants.State.LOADED).when(mUiccProfile).getState();
        doReturn(IccCardConstants.State.LOADED).when(mIccCard).getState();
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        // VERIFY: Now that SIM is LOADED, it initializes and acts on the config
        verify(mMockCi, times(1)).isN1ModeEnabled(any());
    }

    @Test
    @SmallTest
    public void testLoadAllowedNetworksFromSubscriptionDatabase_loadTheNullValue_isLoadedTrue() {
        int subId = 1;
        doReturn(subId).when(mSubscriptionManagerService).getSubId(anyInt());

        doReturn(null).when(mSubscriptionManagerService).getSubscriptionProperty(anyInt(),
                eq(SubscriptionManager.ALLOWED_NETWORK_TYPES), anyString(), anyString());

        mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();

        assertEquals(true,  mPhoneUT.isAllowedNetworkTypesLoadedFromDb());
    }

    @Test
    @SmallTest
    public void testLoadAllowedNetworksFromSubscriptionDatabase_subIdNotValid_isLoadedFalse() {
        int subId = -1;
        doReturn(subId).when(mSubscriptionManagerService).getSubId(anyInt());

        when(mSubscriptionManagerService.getSubscriptionProperty(anyInt(),
                eq(SubscriptionManager.ALLOWED_NETWORK_TYPES), anyString(), anyString()))
                .thenReturn(null);

        mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();

        assertEquals(false, mPhoneUT.isAllowedNetworkTypesLoadedFromDb());
    }

    @Test
    public void testLoadAllowedNetworksFromSubscriptionDatabase_allValidData() {
        int subId = 1;
        doReturn(subId).when(mSubscriptionManagerService).getSubId(anyInt());

        // 13 == TelephonyManager.NETWORK_TYPE_LTE
        // NR_BITMASK == 4096 == 1 << (13 - 1)
        String validSerializedNetworkMap = "user=4096,power=4096,carrier=4096,enable_2g=4096";
        SubscriptionInfoInternal si = new SubscriptionInfoInternal.Builder()
                .setId(1)
                .setAllowedNetworkTypesForReasons(validSerializedNetworkMap)
                .build();
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(eq(1));

        assertFalse(mPhoneUT.isAllowedNetworkTypesLoadedFromDb());
        mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();
        assertTrue(mPhoneUT.isAllowedNetworkTypesLoadedFromDb());

        for (int i = 0; i < 4; ++i) {
            assertEquals(TelephonyManager.NETWORK_TYPE_BITMASK_LTE,
                    mPhoneUT.getAllowedNetworkTypes(i));
        }
    }

    @Test
    public void testLoadAllowedNetworksFromSubscriptionDatabase_invalidKeys() {
        int subId = 1;
        doReturn(subId).when(mSubscriptionManagerService).getSubId(anyInt());

        // 13 == TelephonyManager.NETWORK_TYPE_LTE
        // NR_BITMASK == 4096 == 1 << (13 - 1)
        String validSerializedNetworkMap =
                "user=4096,power=4096,carrier=4096,enable_2g=4096,-1=4096";
        SubscriptionInfoInternal si = new SubscriptionInfoInternal.Builder()
                .setId(1)
                .setAllowedNetworkTypesForReasons(validSerializedNetworkMap)
                .build();
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(eq(1));

        assertFalse(mPhoneUT.isAllowedNetworkTypesLoadedFromDb());
        mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();
        assertTrue(mPhoneUT.isAllowedNetworkTypesLoadedFromDb());

        for (int i = 0; i < 4; ++i) {
            assertEquals(TelephonyManager.NETWORK_TYPE_BITMASK_LTE,
                    mPhoneUT.getAllowedNetworkTypes(i));
        }
    }

    @Test
    public void testLoadAllowedNetworksFromSubscriptionDatabase_invalidValues() {
        int subId = 1;
        doReturn(subId).when(mSubscriptionManagerService).getSubId(anyInt());

        // 19 == TelephonyManager.NETWORK_TYPE_NR
        // NR_BITMASK == 524288 == 1 << 19
        String validSerializedNetworkMap = "user=4096,power=4096,carrier=4096,enable_2g=-1";
        SubscriptionInfoInternal si = new SubscriptionInfoInternal.Builder()
                .setId(1)
                .setAllowedNetworkTypesForReasons(validSerializedNetworkMap)
                .build();
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(eq(1));

        mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();

        for (int i = 0; i < 3; ++i) {
            assertEquals(TelephonyManager.NETWORK_TYPE_BITMASK_LTE,
                    mPhoneUT.getAllowedNetworkTypes(i));
        }

        long defaultAllowedNetworkTypes = RadioAccessFamily.getRafFromNetworkType(
                RILConstants.PREFERRED_NETWORK_MODE);
        assertEquals(defaultAllowedNetworkTypes, mPhoneUT.getAllowedNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G));
    }

    @Test
    @SmallTest
    public void testGetAllowedNetworkTypes_flagDisabled() {
        doReturn(false).when(mFeatureFlags).useSlotDefaultNetworkType();
        long expectedDefault = RadioAccessFamily.getRafFromNetworkType(
                RILConstants.PREFERRED_NETWORK_MODE);

        // Slot 0 (mPhoneUT)
        assertEquals(expectedDefault, mPhoneUT.getAllowedNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER));
        assertEquals(expectedDefault, mPhoneUT.getAllowedNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_POWER));

        // Slot 1 (DSDS secondary phone)
        GsmCdmaPhone phone1 = new GsmCdmaPhone(mContext, mSimulatedCommands, mNotifier, true, 1,
                PhoneConstants.PHONE_TYPE_GSM, mTelephonyComponentFactory, (c, p) -> mImsManager,
                mFeatureFlags);
        try {
            assertEquals(expectedDefault, phone1.getAllowedNetworkTypes(
                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER));
            assertEquals(expectedDefault, phone1.getAllowedNetworkTypes(
                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_POWER));
        } finally {
            phone1.removeCallbacksAndMessages(null);
            phone1.dispose();
        }
    }

    @Test
    @SmallTest
    public void testGetAllowedNetworkTypes_flagEnabled_slotDefaultCalculation() {
        doReturn(true).when(mFeatureFlags).useSlotDefaultNetworkType();

        List<Integer> defaultNetworkList = TelephonyProperties.default_network();
        long expectedSlot0Default = (defaultNetworkList != null && !defaultNetworkList.isEmpty()
                && defaultNetworkList.get(0) != null)
                ? RadioAccessFamily.getRafFromNetworkType(defaultNetworkList.get(0))
                : RadioAccessFamily.getRafFromNetworkType(RILConstants.PREFERRED_NETWORK_MODE);
        long expectedSlot1Default = (defaultNetworkList != null && defaultNetworkList.size() > 1
                && defaultNetworkList.get(1) != null)
                ? RadioAccessFamily.getRafFromNetworkType(defaultNetworkList.get(1))
                : RadioAccessFamily.getRafFromNetworkType(RILConstants.PREFERRED_NETWORK_MODE);

        // Slot 0
        assertEquals(expectedSlot0Default, mPhoneUT.getAllowedNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER));

        // Slot 1 (DSDS secondary phone)
        GsmCdmaPhone phone1 = new GsmCdmaPhone(mContext, mSimulatedCommands, mNotifier, true, 1,
                PhoneConstants.PHONE_TYPE_GSM, mTelephonyComponentFactory, (c, p) -> mImsManager,
                mFeatureFlags);
        try {
            assertEquals(expectedSlot1Default, phone1.getAllowedNetworkTypes(
                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER));
        } finally {
            phone1.removeCallbacksAndMessages(null);
            phone1.dispose();
        }

        // Out-of-bounds slot index fallback
        GsmCdmaPhone phoneOutOfBounds = new GsmCdmaPhone(mContext, mSimulatedCommands, mNotifier,
                true, 999, PhoneConstants.PHONE_TYPE_GSM, mTelephonyComponentFactory,
                (c, p) -> mImsManager, mFeatureFlags);
        try {
            long expectedFallback = RadioAccessFamily.getRafFromNetworkType(
                    RILConstants.PREFERRED_NETWORK_MODE);
            assertEquals(expectedFallback, phoneOutOfBounds.getAllowedNetworkTypes(
                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER));
        } finally {
            phoneOutOfBounds.removeCallbacksAndMessages(null);
            phoneOutOfBounds.dispose();
        }
    }

    @Test
    @SmallTest
    public void testGetAllowedNetworkTypes_retentionAfterDbLoading_multiSim() {
        doReturn(true).when(mFeatureFlags).useSlotDefaultNetworkType();

        int subId0 = 1;
        int subId1 = 2;
        doReturn(subId0).when(mSubscriptionManagerService).getSubId(0);
        doReturn(subId1).when(mSubscriptionManagerService).getSubId(1);

        // Configure DB values for slot 0 (LTE) and slot 1 (NR)
        long lteBitmask = TelephonyManager.NETWORK_TYPE_BITMASK_LTE;
        long nrBitmask = TelephonyManager.NETWORK_TYPE_BITMASK_NR;

        SubscriptionInfoInternal si0 = new SubscriptionInfoInternal.Builder()
                .setId(subId0)
                .setAllowedNetworkTypesForReasons("user=" + lteBitmask)
                .build();
        SubscriptionInfoInternal si1 = new SubscriptionInfoInternal.Builder()
                .setId(subId1)
                .setAllowedNetworkTypesForReasons("user=" + nrBitmask)
                .build();

        doReturn(si0).when(mSubscriptionManagerService).getSubscriptionInfoInternal(eq(subId0));
        doReturn(si1).when(mSubscriptionManagerService).getSubscriptionInfoInternal(eq(subId1));

        GsmCdmaPhone phone1 = new GsmCdmaPhone(mContext, mSimulatedCommands, mNotifier, true, 1,
                PhoneConstants.PHONE_TYPE_GSM, mTelephonyComponentFactory, (c, p) -> mImsManager,
                mFeatureFlags);
        try {
            // Before DB load, slot 1 returns slot default
            assertFalse(phone1.isAllowedNetworkTypesLoadedFromDb());

            // Load DB for slot 0 and slot 1
            mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();
            phone1.loadAllowedNetworksFromSubscriptionDatabase();

            assertTrue(mPhoneUT.isAllowedNetworkTypesLoadedFromDb());
            assertTrue(phone1.isAllowedNetworkTypesLoadedFromDb());

            // After DB load, persisted values are retained and override slot default
            assertEquals(lteBitmask, mPhoneUT.getAllowedNetworkTypes(
                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER));
            assertEquals(nrBitmask, phone1.getAllowedNetworkTypes(
                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER));
        } finally {
            phone1.removeCallbacksAndMessages(null);
            phone1.dispose();
        }
    }

    /**
     * Verifies that an emergency call placed on a SIM which does NOT explicitly define a number as
     * an emergency call will still be placed as an emergency call.
     * @throws CallStateException
     */
    @Test
    public void testEmergencyCallAnySim() throws CallStateException {
        setupEmergencyCallScenario(false /* USE_ONLY_DIALED_SIM_ECC_LIST */,
                false /* isEmergencyOnDialedSim */);

        ArgumentCaptor<PhoneInternalInterface.DialArgs> dialArgsArgumentCaptor =
                ArgumentCaptor.forClass(PhoneInternalInterface.DialArgs.class);
        mPhoneUT.dial(TEST_EMERGENCY_NUMBER, new ImsPhone.ImsDialArgs.Builder().build());

        // Should have dialed out over IMS and should have specified that it is an emergency call
        verify(mImsPhone).dial(anyString(), dialArgsArgumentCaptor.capture());
        PhoneInternalInterface.DialArgs args = dialArgsArgumentCaptor.getValue();
        assertTrue(args.isEmergency);
    }

    /**
     * Tests the scenario where a number is dialed on a sim where it is NOT an emergency number,
     * but it IS an emergency number based on {@link TelephonyManager#isEmergencyNumber(String)},
     * and the carrier wants to ONLY use the dialed SIM's ECC list.
     * @throws CallStateException
     */
    @Test
    public void testNotEmergencyNumberOnDialedSim1() throws CallStateException {
        setupEmergencyCallScenario(true /* USE_ONLY_DIALED_SIM_ECC_LIST */,
                false /* isEmergencyOnDialedSim */);

        ArgumentCaptor<PhoneInternalInterface.DialArgs> dialArgsArgumentCaptor =
                ArgumentCaptor.forClass(PhoneInternalInterface.DialArgs.class);
        mPhoneUT.dial(TEST_EMERGENCY_NUMBER, new ImsPhone.ImsDialArgs.Builder().build());

        // Should have dialed out over IMS and should have specified that it is NOT an emergency
        // call
        verify(mImsPhone).dial(anyString(), dialArgsArgumentCaptor.capture());
        PhoneInternalInterface.DialArgs args = dialArgsArgumentCaptor.getValue();
        assertFalse(args.isEmergency);
    }

    /**
     * Tests the scenario where a number is dialed on a sim where it is NOT an emergency number,
     * but it IS an emergency number based on {@link TelephonyManager#isEmergencyNumber(String)},
     * and the carrier wants to use the global ECC list.
     * @throws CallStateException
     */
    @Test
    public void testNotEmergencyNumberOnDialedSim2() throws CallStateException {
        setupEmergencyCallScenario(false /* USE_ONLY_DIALED_SIM_ECC_LIST */,
                false /* isEmergencyOnDialedSim */);

        ArgumentCaptor<PhoneInternalInterface.DialArgs> dialArgsArgumentCaptor =
                ArgumentCaptor.forClass(PhoneInternalInterface.DialArgs.class);
        mPhoneUT.dial(TEST_EMERGENCY_NUMBER, new ImsPhone.ImsDialArgs.Builder().build());

        // Should have dialed out over IMS and should have specified that it is an emergency call
        verify(mImsPhone).dial(anyString(), dialArgsArgumentCaptor.capture());
        PhoneInternalInterface.DialArgs args = dialArgsArgumentCaptor.getValue();
        assertTrue(args.isEmergency);
    }

    private void setupEmergencyCallScenario(boolean isUsingOnlyDialedSim,
            boolean isEmergencyPerDialedSim) {
        PersistableBundle bundle = mContextFixture.getCarrierConfigBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_USE_ONLY_DIALED_SIM_ECC_LIST_BOOL,
                isUsingOnlyDialedSim);
        bundle.putBoolean(CarrierConfigManager.KEY_CARRIER_USE_IMS_FIRST_FOR_EMERGENCY_BOOL, true);
        doReturn(true).when(mImsPhone).isImsAvailable();
        doReturn(true).when(mImsManager).isVolteEnabledByPlatform();
        doReturn(true).when(mImsManager).isEnhanced4gLteModeSettingEnabledByUser();
        doReturn(true).when(mImsManager).isNonTtyOrTtyOnVolteEnabled();
        doReturn(true).when(mImsPhone).isVoiceOverCellularImsEnabled();
        ServiceState ss = mock(ServiceState.class);
        doReturn(ServiceState.STATE_IN_SERVICE).when(ss).getState();
        doReturn(ss).when(mImsPhone).getServiceState();

        doReturn(true).when(mTelephonyManager).isEmergencyNumber(anyString());
        doReturn(isEmergencyPerDialedSim).when(mEmergencyNumberTracker).isEmergencyNumber(
                anyString());

        mPhoneUT.setImsPhone(mImsPhone);
    }

    @Test
    public void testSetVoiceServiceStateOverride() throws Exception {
        // Start with CS voice and IMS both OOS, no override
        ServiceState csServiceState = new ServiceState();
        csServiceState.setStateOutOfService();
        csServiceState.setDataRegState(ServiceState.STATE_IN_SERVICE);
        doReturn(csServiceState).when(mSST).getServiceState();
        ServiceState imsServiceState = new ServiceState();
        imsServiceState.setStateOutOfService();
        doReturn(imsServiceState).when(mImsPhone).getServiceState();
        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);

        assertEquals(ServiceState.STATE_OUT_OF_SERVICE, mPhoneUT.getServiceState().getState());

        // Now set the telecom override
        mPhoneUT.setVoiceServiceStateOverride(true);
        verify(mSST).onTelecomVoiceServiceStateOverrideChanged();
        assertEquals(ServiceState.STATE_IN_SERVICE, mPhoneUT.getServiceState().getState());

        // IMS and telecom voice are treated as equivalent for merging purposes
        imsServiceState.setVoiceRegState(ServiceState.STATE_IN_SERVICE);
        assertEquals(ServiceState.STATE_IN_SERVICE, mPhoneUT.getServiceState().getState());

        // Clearing the telecom override still lets IMS override separately
        mPhoneUT.setVoiceServiceStateOverride(false);
        verify(mSST, times(2)).onTelecomVoiceServiceStateOverrideChanged();
        assertEquals(ServiceState.STATE_IN_SERVICE, mPhoneUT.getServiceState().getState());

        // And now removing the IMS IN_SERVICE results in the base OOS showing through
        imsServiceState.setStateOutOfService();
        assertEquals(ServiceState.STATE_OUT_OF_SERVICE, mPhoneUT.getServiceState().getState());
    }

    private void setupUsageSettingResources() {
        // The most common case, request a voice-centric->data-centric change
        mContextFixture.putIntResource(
                com.android.internal.R.integer.config_default_cellular_usage_setting,
                SubscriptionManager.USAGE_SETTING_VOICE_CENTRIC);
        mContextFixture.putIntArrayResource(
                com.android.internal.R.array.config_supported_cellular_usage_settings,
                new int[]{
                        SubscriptionManager.USAGE_SETTING_VOICE_CENTRIC,
                        SubscriptionManager.USAGE_SETTING_DATA_CENTRIC});
    }


    private SubscriptionInfoInternal makeSubscriptionInfoInternal(
            boolean isOpportunistic, int usageSetting) {
        return new SubscriptionInfoInternal.Builder()
                .setId(1)
                .setIccId("xxxxxxxxx")
                .setSimSlotIndex(1)
                .setDisplayName("Android Test")
                .setDisplayName("Android Test")
                .setDisplayNameSource(SubscriptionManager.NAME_SOURCE_CARRIER)
                .setNumber("8675309")
                .setMcc("001")
                .setMnc("01")
                .setCountryIso("us")
                .setEmbedded(1)
                .setOpportunistic(isOpportunistic ? 1 : 0)
                .setCarrierId(1)
                .setProfileClass(SubscriptionManager.PROFILE_CLASS_PROVISIONING)
                .setUsageSetting(usageSetting)
                .build();
    }

    @Test
    @SmallTest
    public void testUsageSettingUpdate_DataCentric() {
        setupUsageSettingResources();
        mPhoneUT.mCi = mMockCi;

        final SubscriptionInfoInternal si = makeSubscriptionInfoInternal(
                false, SubscriptionManager.USAGE_SETTING_DATA_CENTRIC);

        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(anyInt());

        mPhoneUT.updateUsageSetting();
        processAllMessages();

        verify(mMockCi).getUsageSetting(any());
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(GsmCdmaPhone.EVENT_GET_USAGE_SETTING_DONE,
                new AsyncResult(null,
                        new int[]{SubscriptionManager.USAGE_SETTING_VOICE_CENTRIC}, null)));
        processAllMessages();
        verify(mMockCi).setUsageSetting(any(), eq(SubscriptionManager.USAGE_SETTING_DATA_CENTRIC));
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(GsmCdmaPhone.EVENT_SET_USAGE_SETTING_DONE,
                new AsyncResult(null, null, null)));
    }

    @Test
    @SmallTest
    public void testUsageSettingUpdate_ResetToDefault() {
        setupUsageSettingResources();
        mPhoneUT.mCi = mMockCi;

        SubscriptionInfoInternal si = makeSubscriptionInfoInternal(
                false, SubscriptionManager.USAGE_SETTING_DATA_CENTRIC);
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(anyInt());

        mPhoneUT.updateUsageSetting();
        processAllMessages();

        verify(mMockCi).getUsageSetting(any());
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(GsmCdmaPhone.EVENT_GET_USAGE_SETTING_DONE,
                new AsyncResult(null,
                        new int[]{SubscriptionManager.USAGE_SETTING_VOICE_CENTRIC}, null)));
        processAllMessages();

        // Grab the message to ensure it returns the preferred value for updating the cache
        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi).setUsageSetting(
                messageCaptor.capture(), eq(SubscriptionManager.USAGE_SETTING_DATA_CENTRIC));
        AsyncResult.forMessage(messageCaptor.getValue());
        messageCaptor.getValue().sendToTarget();
        processAllMessages();

        si = makeSubscriptionInfoInternal(false, SubscriptionManager.USAGE_SETTING_VOICE_CENTRIC);
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(anyInt());

        mPhoneUT.updateUsageSetting();
        processAllMessages();

        verify(mMockCi).setUsageSetting(any(), eq(SubscriptionManager.USAGE_SETTING_VOICE_CENTRIC));
    }

    @Test
    @SmallTest
    public void testUsageSettingUpdate_DefaultOpportunistic() {
        setupUsageSettingResources();
        mPhoneUT.mCi = mMockCi;

        final SubscriptionInfoInternal si = makeSubscriptionInfoInternal(
                true, SubscriptionManager.USAGE_SETTING_DEFAULT);
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(anyInt());

        mPhoneUT.updateUsageSetting();
        processAllMessages();

        verify(mMockCi).getUsageSetting(any());
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(GsmCdmaPhone.EVENT_GET_USAGE_SETTING_DONE,
                new AsyncResult(null,
                        new int[]{SubscriptionManager.USAGE_SETTING_VOICE_CENTRIC}, null)));
        processAllMessages();
        verify(mMockCi).setUsageSetting(any(), eq(SubscriptionManager.USAGE_SETTING_DATA_CENTRIC));
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(GsmCdmaPhone.EVENT_SET_USAGE_SETTING_DONE,
                new AsyncResult(null, null, null)));
    }

    @Test
    @SmallTest
    public void testUsageSettingUpdate_DefaultNonOpportunistic() {
        setupUsageSettingResources();
        mPhoneUT.mCi = mMockCi;

        final SubscriptionInfoInternal si = makeSubscriptionInfoInternal(
                false, SubscriptionManager.USAGE_SETTING_DEFAULT);

        assertNotNull(si);
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(anyInt());

        mPhoneUT.updateUsageSetting();
        processAllMessages();

        verify(mMockCi).getUsageSetting(any());
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(GsmCdmaPhone.EVENT_GET_USAGE_SETTING_DONE,
                new AsyncResult(null,
                        new int[]{SubscriptionManager.USAGE_SETTING_VOICE_CENTRIC}, null)));
        processAllMessages();
        verify(mMockCi, never()).setUsageSetting(any(), anyInt());
    }

    public void fdnCheckSetup() {
        // FDN check setup
        mPhoneUT.mCi = mMockCi;
        doReturn(adnRecordCache).when(mSimRecords).getAdnCache();
        doReturn(mUiccProfile).when(mUiccController).getUiccProfileForPhone(anyInt());
        doReturn(true).when(mUiccCardApplication3gpp).getIccFdnAvailable();
        doReturn(true).when(mUiccCardApplication3gpp).getIccFdnEnabled();
    }

    @Test
    public void testGetCallForwardingOption_FdnCheck() {
        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);
        Message message = Message.obtain(mTestHandler);

        // FDN check success - no exception is returned
        AdnRecord adnRecord = new AdnRecord(null, "*#21");
        fdnList.add(0, adnRecord);
        mPhoneUT.getCallForwardingOption(CommandsInterface.CF_REASON_UNCONDITIONAL, message);
        processAllMessages();
        verify(mMockCi).queryCallForwardStatus(eq(CommandsInterface.CF_REASON_UNCONDITIONAL),
                eq(CommandsInterface.SERVICE_CLASS_VOICE), any(), any());
        // FDN check failure - returns CommandException in onComplete
        fdnList.remove(0);
        mPhoneUT.getCallForwardingOption(CommandsInterface.CF_REASON_UNCONDITIONAL, message);
        processAllMessages();
        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertEquals(((CommandException) ar.exception).getCommandError(),
                CommandException.Error.FDN_CHECK_FAILURE);

        // clean up
        fdnCheckCleanup();
    }

    @Test
    public void testSetCallForwardingOption_FdnCheck() {
        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);
        Message message = Message.obtain(mTestHandler);

        // FDN check success - no exception is returned
        AdnRecord adnRecord = new AdnRecord(null, "**21");
        fdnList.add(0, adnRecord);
        mPhoneUT.setCallForwardingOption(CommandsInterface.CF_ACTION_REGISTRATION,
                CommandsInterface.CF_REASON_UNCONDITIONAL, "123", 0,
                message);
        processAllMessages();
        verify(mMockCi).setCallForward(eq(CommandsInterface.CF_ACTION_REGISTRATION),
                eq(CommandsInterface.CF_REASON_UNCONDITIONAL),
                eq(CommandsInterface.SERVICE_CLASS_VOICE), eq("123"), eq(0), any());
        // FDN check failure - returns CommandException in onComplete
        fdnList.remove(0);
        mPhoneUT.setCallForwardingOption(CommandsInterface.CF_ACTION_REGISTRATION,
                CommandsInterface.CF_REASON_UNCONDITIONAL, "", 0, message);
        processAllMessages();
        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertEquals(((CommandException) ar.exception).getCommandError(),
                CommandException.Error.FDN_CHECK_FAILURE);

        // clean up
        fdnCheckCleanup();
    }

    @Test
    public void testGetCallBarring_FdnCheck() {
        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);
        Message message = Message.obtain(mTestHandler);

        // FDN check success - no exception is returned
        AdnRecord adnRecord = new AdnRecord(null, "*#330");
        fdnList.add(0, adnRecord);
        mPhoneUT.getCallBarring(CommandsInterface.CB_FACILITY_BA_ALL, "", message,
                CommandsInterface.SERVICE_CLASS_VOICE);
        processAllMessages();
        verify(mMockCi).queryFacilityLock(eq(CommandsInterface.CB_FACILITY_BA_ALL), any(),
                eq(CommandsInterface.SERVICE_CLASS_VOICE), any());
        // FDN check failure - returns CommandException in onComplete
        fdnList.remove(0);
        mPhoneUT.getCallBarring(CommandsInterface.CB_FACILITY_BA_ALL, "", message,
                CommandsInterface.SERVICE_CLASS_VOICE);
        processAllMessages();
        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertEquals(((CommandException) ar.exception).getCommandError(),
                CommandException.Error.FDN_CHECK_FAILURE);

        // clean up
        fdnCheckCleanup();
    }

    @Test
    public void testSetCallBarring_FdnCheck() {
        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);
        Message message = Message.obtain(mTestHandler);

        // FDN check success - no exception is returned
        AdnRecord adnRecord = new AdnRecord(null, "*330");
        fdnList.add(0, adnRecord);
        mPhoneUT.setCallBarring(CommandsInterface.CB_FACILITY_BA_ALL, true, "",
                message, CommandsInterface.SERVICE_CLASS_VOICE);
        processAllMessages();
        verify(mMockCi).setFacilityLock(eq(CommandsInterface.CB_FACILITY_BA_ALL),
                eq(true), any(), eq(CommandsInterface.SERVICE_CLASS_VOICE), any());
        // FDN check failure - returns CommandException in onComplete
        fdnList.remove(0);
        mPhoneUT.setCallBarring(CommandsInterface.CB_FACILITY_BA_ALL, true, "",
                message, CommandsInterface.SERVICE_CLASS_VOICE);
        processAllMessages();
        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertEquals(((CommandException) ar.exception).getCommandError(),
                CommandException.Error.FDN_CHECK_FAILURE);

        // clean up
        fdnCheckCleanup();
    }

    @Test
    public void testChangeCallBarringPassword_FdnCheck() {
        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);
        Message message = Message.obtain(mTestHandler);

        // FDN check success - no exception is returned
        AdnRecord adnRecord = new AdnRecord(null, "**03*330");
        fdnList.add(0, adnRecord);
        mPhoneUT.changeCallBarringPassword(CommandsInterface.CB_FACILITY_BA_ALL, "",
                "", message);
        processAllMessages();
        verify(mMockCi).changeBarringPassword(eq(CommandsInterface.CB_FACILITY_BA_ALL), any(),
                any(), any());
        // FDN check failure - returns CommandException in onComplete
        fdnList.remove(0);
        mPhoneUT.changeCallBarringPassword(CommandsInterface.CB_FACILITY_BA_ALL, "",
                "", message);
        processAllMessages();
        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertEquals(((CommandException) ar.exception).getCommandError(),
                CommandException.Error.FDN_CHECK_FAILURE);

        // clean up
        fdnCheckCleanup();
    }

    @Test
    public void testGetOutgoingCallerIdDisplay_FdnCheck() {
        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);
        Message message = Message.obtain(mTestHandler);

        // FDN check success - no exception is returned
        AdnRecord adnRecord = new AdnRecord(null, "*#31");
        fdnList.add(0, adnRecord);
        mPhoneUT.getOutgoingCallerIdDisplay(message);
        processAllMessages();
        verify(mMockCi).getCLIR(any());
        // FDN check failure - returns CommandException in onComplete
        fdnList.remove(0);
        mPhoneUT.getOutgoingCallerIdDisplay(message);
        processAllMessages();
        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertEquals(((CommandException) ar.exception).getCommandError(),
                CommandException.Error.FDN_CHECK_FAILURE);

        // clean up
        fdnCheckCleanup();
    }

    @Test
    public void testSetOutgoingCallerIdDisplay_FdnCheck() {
        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);
        Message message = Message.obtain(mTestHandler);

        // FDN check success - no exception is returned
        AdnRecord adnRecord = new AdnRecord(null, "*31");
        fdnList.add(0, adnRecord);
        mPhoneUT.setOutgoingCallerIdDisplay(CommandsInterface.CLIR_SUPPRESSION, message);
        processAllMessages();
        verify(mMockCi).setCLIR(eq(CommandsInterface.CLIR_SUPPRESSION), any());
        // FDN check failure - returns CommandException in onComplete
        fdnList.remove(0);
        mPhoneUT.setOutgoingCallerIdDisplay(CommandsInterface.CLIR_SUPPRESSION, message);
        processAllMessages();
        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertEquals(((CommandException) ar.exception).getCommandError(),
                CommandException.Error.FDN_CHECK_FAILURE);

        // clean up
        fdnCheckCleanup();
    }

    @Test
    public void testQueryCLIP_FdnCheck() {
        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);
        Message message = Message.obtain(mTestHandler);

        // FDN check success - no exception is returned
        AdnRecord adnRecord = new AdnRecord(null, "*#30");
        fdnList.add(0, adnRecord);
        mPhoneUT.queryCLIP(message);
        processAllMessages();
        verify(mMockCi).queryCLIP(any());
        // FDN check failure - returns CommandException in onComplete
        fdnList.remove(0);
        mPhoneUT.queryCLIP(message);
        processAllMessages();
        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertEquals(((CommandException) ar.exception).getCommandError(),
                CommandException.Error.FDN_CHECK_FAILURE);

        // clean up
        fdnCheckCleanup();
    }

    @Test
    public void testGetCallWaiting_FdnCheck() {
        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);
        Message message = Message.obtain(mTestHandler);

        // FDN check success - no exception is returned
        AdnRecord adnRecord = new AdnRecord(null, "*#43");
        fdnList.add(0, adnRecord);
        mPhoneUT.getCallWaiting(message);
        processAllMessages();
        verify(mMockCi).queryCallWaiting(eq(CommandsInterface.SERVICE_CLASS_NONE), any());
        // FDN check failure - returns CommandException in onComplete
        fdnList.remove(0);
        mPhoneUT.getCallWaiting(message);
        processAllMessages();
        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertEquals(((CommandException) ar.exception).getCommandError(),
                CommandException.Error.FDN_CHECK_FAILURE);

        // clean up
        fdnCheckCleanup();
    }

    @Test
    public void testSetCallWaiting_FdnCheck() {
        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);
        Message message = Message.obtain(mTestHandler);

        // FDN check success - no exception is returned
        AdnRecord adnRecord = new AdnRecord(null, "*43");
        fdnList.add(0, adnRecord);
        mPhoneUT.setCallWaiting(true, CommandsInterface.SERVICE_CLASS_VOICE, message);
        processAllMessages();
        verify(mMockCi).setCallWaiting(eq(true), eq(CommandsInterface.SERVICE_CLASS_VOICE),
                any());
        // FDN check failure - returns CommandException in onComplete
        fdnList.remove(0);
        mPhoneUT.setCallWaiting(true, CommandsInterface.SERVICE_CLASS_VOICE, message);
        processAllMessages();
        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertEquals(((CommandException) ar.exception).getCommandError(),
                CommandException.Error.FDN_CHECK_FAILURE);

        // clean up
        fdnCheckCleanup();
    }

    private void setupDialCsfbOnVowifiTest(NetworkRegistrationInfo wwanNri) throws Exception {
        // Prevent SimulatedCommands from auto-replying and causing an async MMI NPE
        mPhoneUT.mCi = mMockCi;

        // 1. Mock CS as Out of Service
        mSST.mSS = mServiceState;
        doReturn(ServiceState.STATE_OUT_OF_SERVICE).when(mServiceState).getState();

        // 2. Mock WWAN PS
        doReturn(wwanNri).when(mServiceState).getNetworkRegistrationInfo(
                NetworkRegistrationInfo.DOMAIN_PS,
                AccessNetworkConstants.TRANSPORT_TYPE_WWAN);

        // 3. Mock overall data RAT as IWLAN (VoWiFi is active)
        doReturn(ServiceState.RIL_RADIO_TECHNOLOGY_IWLAN).when(mServiceState)
                .getRilDataRadioTechnology();
        doReturn(ServiceState.STATE_IN_SERVICE).when(mServiceState)
                .getDataRegistrationState();

        // 4. Setup CallTracker and ImsPhone mocks to prevent NullPointerExceptions
        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = mGsmCdmaCall;
        mCT.mRingingCall = mGsmCdmaCall;
        doReturn(GsmCdmaCall.State.IDLE).when(mGsmCdmaCall).getState();

        doReturn(mServiceState).when(mImsPhone).getServiceState();

        ImsPhoneCall imsPhoneCall = mock(ImsPhoneCall.class);
        doReturn(false).when(imsPhoneCall).isRinging();
        doReturn(imsPhoneCall).when(mImsPhone).getRingingCall();

        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);
    }

    @Test
    public void testDial_CsOutOfService_WwanPsInServiceOnNr_IwlanActive_allowsCsfb()
            throws Exception {
        NetworkRegistrationInfo wwanNri = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_PS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_NR)
                .build();
        setupDialCsfbOnVowifiTest(wwanNri);

        PhoneInternalInterface.DialArgs args =
                new PhoneInternalInterface.DialArgs.Builder().build();
        mPhoneUT.dial("*#21#", args);
    }

    @Test
    public void testDial_CsOutOfService_WwanPsOutOfService_IwlanActive()
            throws Exception {
        NetworkRegistrationInfo wwanNri = new NetworkRegistrationInfo.Builder()
                .setDomain(NetworkRegistrationInfo.DOMAIN_PS)
                .setTransportType(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                .setRegistrationState(
                        NetworkRegistrationInfo.REGISTRATION_STATE_NOT_REGISTERED_SEARCHING)
                .setAccessNetworkTechnology(TelephonyManager.NETWORK_TYPE_UNKNOWN)
                .build();
        setupDialCsfbOnVowifiTest(wwanNri);

        PhoneInternalInterface.DialArgs args =
                new PhoneInternalInterface.DialArgs.Builder().build();

        try {
            mPhoneUT.dial("*#21#", args);
            fail("Expected CallStateException due to WWAN PS being out of service");
        } catch (CallStateException e) {
            assertEquals(CallStateException.ERROR_OUT_OF_SERVICE, e.getError());
        }
    }

    @Test
    public void testDial_CsOutOfService_WwanPsNriNull_IwlanActive()
            throws Exception {
        setupDialCsfbOnVowifiTest(null);

        PhoneInternalInterface.DialArgs args =
                new PhoneInternalInterface.DialArgs.Builder().build();

        try {
            mPhoneUT.dial("*#21#", args);
            fail("Expected CallStateException due to WWAN PS NRI being null");
        } catch (CallStateException e) {
            assertEquals(CallStateException.ERROR_OUT_OF_SERVICE, e.getError());
        }
    }

    @Test
    public void testDial_fdnCheck() throws Exception {
        // dial setup
        mSST.mSS = mServiceState;
        doReturn(ServiceState.STATE_IN_SERVICE).when(mServiceState).getState();
        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = mGsmCdmaCall;
        mCT.mRingingCall = mGsmCdmaCall;
        doReturn(GsmCdmaCall.State.IDLE).when(mGsmCdmaCall).getState();
        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);

        // FDN check setup
        fdnCheckSetup();
        ArrayList<AdnRecord> fdnList = new ArrayList<>();
        doReturn(fdnList).when(adnRecordCache).getRecordsIfLoaded(IccConstants.EF_FDN);

        // FDN check success - no exception is returned
        AdnRecord dialRecord = new AdnRecord(null, "1234567890");
        fdnList.add(0, dialRecord);
        Connection connection = mPhoneUT.dial("1234567890",
                new PhoneInternalInterface.DialArgs.Builder().build());
        verify(mCT).dialGsm(eq("1234567890"), any(PhoneInternalInterface.DialArgs.class));

        // FDN check failure - returns CallStateException
        fdnList.remove(0);
        try {
            connection = mPhoneUT.dial("1234567890",
                    new PhoneInternalInterface.DialArgs.Builder().build());
            fail("Expected CallStateException with ERROR_FDN_BLOCKED thrown.");
        } catch (CallStateException e) {
            assertEquals(CallStateException.ERROR_FDN_BLOCKED, e.getError());
        }

        // clean up
        fdnCheckCleanup();
    }

    @Test
    public void testHandleNullCipherAndIntegrityEnabled_radioFeatureUnsupported() {
        DeviceConfig.setProperty(DeviceConfig.NAMESPACE_CELLULAR_SECURITY,
                TelephonyManager.PROPERTY_ENABLE_NULL_CIPHER_TOGGLE, Boolean.TRUE.toString(),
                false);
        mPhoneUT.mCi = mMockCi;
        assertFalse(mPhoneUT.isNullCipherAndIntegritySupported());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(EVENT_RADIO_AVAILABLE,
                new AsyncResult(null, new int[]{ServiceState.RIL_RADIO_TECHNOLOGY_GSM}, null)));
        processAllMessages();

        verify(mMockCi, times(1)).setNullCipherAndIntegrityEnabled(anyBoolean(),
                any(Message.class));

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(EVENT_SET_NULL_CIPHER_AND_INTEGRITY_DONE,
                new AsyncResult(null, null,
                        new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED))));
        processAllMessages();
        assertFalse(mPhoneUT.isNullCipherAndIntegritySupported());
    }

    @Test
    public void testHandleNullCipherAndIntegrityEnabled_radioUnavailable() {
        DeviceConfig.setProperty(DeviceConfig.NAMESPACE_CELLULAR_SECURITY,
                TelephonyManager.PROPERTY_ENABLE_NULL_CIPHER_TOGGLE, Boolean.TRUE.toString(),
                false);
        mPhoneUT.mCi = mMockCi;
        assertFalse(mPhoneUT.isNullCipherAndIntegritySupported());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(EVENT_RADIO_AVAILABLE,
                new AsyncResult(null, new int[]{ServiceState.RIL_RADIO_TECHNOLOGY_GSM}, null)));
        processAllMessages();

        verify(mMockCi, times(1)).setNullCipherAndIntegrityEnabled(anyBoolean(),
                any(Message.class));

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(EVENT_SET_NULL_CIPHER_AND_INTEGRITY_DONE,
                new AsyncResult(null, null,
                        new CommandException(CommandException.Error.RADIO_NOT_AVAILABLE))));
        processAllMessages();
        assertFalse(mPhoneUT.isNullCipherAndIntegritySupported());
    }

    @Test
    public void testHandleNullCipherAndIntegrityEnabled_radioSupportsFeature() {
        DeviceConfig.setProperty(DeviceConfig.NAMESPACE_CELLULAR_SECURITY,
                TelephonyManager.PROPERTY_ENABLE_NULL_CIPHER_TOGGLE, Boolean.TRUE.toString(),
                false);
        mPhoneUT.mCi = mMockCi;
        assertFalse(mPhoneUT.isNullCipherAndIntegritySupported());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(EVENT_RADIO_AVAILABLE,
                new AsyncResult(null, new int[]{ServiceState.RIL_RADIO_TECHNOLOGY_GSM}, null)));
        processAllMessages();

        verify(mMockCi, times(1)).setNullCipherAndIntegrityEnabled(anyBoolean(),
                any(Message.class));

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(EVENT_SET_NULL_CIPHER_AND_INTEGRITY_DONE,
                new AsyncResult(null, null, null)));
        processAllMessages();
        assertTrue(mPhoneUT.isNullCipherAndIntegritySupported());
    }

    @Test
    public void testHandleNullCipherAndIntegrityEnabled_featureFlagOn() {
        DeviceConfig.setProperty(DeviceConfig.NAMESPACE_CELLULAR_SECURITY,
                TelephonyManager.PROPERTY_ENABLE_NULL_CIPHER_TOGGLE, Boolean.TRUE.toString(),
                false);
        mPhoneUT.mCi = mMockCi;

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(EVENT_RADIO_AVAILABLE,
                new AsyncResult(null, new int[]{ServiceState.RIL_RADIO_TECHNOLOGY_GSM}, null)));
        processAllMessages();

        verify(mMockCi, times(1)).setNullCipherAndIntegrityEnabled(anyBoolean(),
                any(Message.class));
    }

    public void fdnCheckCleanup() {
        doReturn(false).when(mUiccCardApplication3gpp).getIccFdnAvailable();
        doReturn(false).when(mUiccCardApplication3gpp).getIccFdnEnabled();
    }

    @Test
    @SmallTest
    public void testTriggerImsDeregistration() throws Exception {
        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(EVENT_IMS_DEREGISTRATION_TRIGGERED,
                new AsyncResult(null,
                        new int[]{ImsRegistrationImplBase.REASON_SIM_REFRESH}, null)));
        processAllMessages();

        verify(mImsPhone, times(1)).triggerImsDeregistration(
                eq(ImsRegistrationImplBase.REASON_SIM_REFRESH));
    }

    @Test
    public void testDomainSelectionEmergencyCallCs() throws CallStateException {
        setupEmergencyCallScenario(false /* USE_ONLY_DIALED_SIM_ECC_LIST */,
                false /* isEmergencyOnDialedSim */);

        Bundle extras = new Bundle();
        extras.putInt(PhoneConstants.EXTRA_DIAL_DOMAIN, NetworkRegistrationInfo.DOMAIN_CS);
        ImsPhone.ImsDialArgs dialArgs = new ImsPhone.ImsDialArgs.Builder()
                .setIntentExtras(extras)
                .build();
        mPhoneUT.dial(TEST_EMERGENCY_NUMBER, dialArgs);

        verify(mCT).dialGsm(anyString(), any(PhoneInternalInterface.DialArgs.class));
    }

    @Test
    public void testDomainSelectionEmergencyCallPs() throws CallStateException {
        setupEmergencyCallScenario(false /* USE_ONLY_DIALED_SIM_ECC_LIST */,
                false /* isEmergencyOnDialedSim */);

        doReturn(false).when(mImsPhone).isImsAvailable();

        Bundle extras = new Bundle();
        extras.putInt(PhoneConstants.EXTRA_DIAL_DOMAIN, NetworkRegistrationInfo.DOMAIN_PS);
        ImsPhone.ImsDialArgs dialArgs = new ImsPhone.ImsDialArgs.Builder()
                .setIntentExtras(extras)
                .build();
        mPhoneUT.dial(TEST_EMERGENCY_NUMBER, dialArgs);

        verify(mImsPhone).dial(anyString(), any(PhoneInternalInterface.DialArgs.class));

        extras = dialArgs.intentExtras;

        assertFalse(extras.containsKey(ImsCallProfile.EXTRA_CALL_RAT_TYPE));
    }

    @Test
    public void testDomainSelectionEmergencyCallNon3GppPs() throws CallStateException {
        setupEmergencyCallScenario(false /* USE_ONLY_DIALED_SIM_ECC_LIST */,
                false /* isEmergencyOnDialedSim */);

        doReturn(false).when(mImsPhone).isImsAvailable();

        Bundle extras = new Bundle();
        extras.putInt(PhoneConstants.EXTRA_DIAL_DOMAIN, PhoneConstants.DOMAIN_NON_3GPP_PS);
        ImsPhone.ImsDialArgs dialArgs = new ImsPhone.ImsDialArgs.Builder()
                .setIntentExtras(extras)
                .build();
        mPhoneUT.dial(TEST_EMERGENCY_NUMBER, dialArgs);

        verify(mImsPhone).dial(anyString(), any(PhoneInternalInterface.DialArgs.class));

        extras = dialArgs.intentExtras;

        assertTrue(extras.containsKey(ImsCallProfile.EXTRA_CALL_RAT_TYPE));
        assertEquals(String.valueOf(ServiceState.RIL_RADIO_TECHNOLOGY_IWLAN),
                extras.getString(ImsCallProfile.EXTRA_CALL_RAT_TYPE));
    }

    @Test
    public void testDomainSelectionDialCs() throws Exception {
        doReturn(true).when(mImsPhone).isImsAvailable();
        doReturn(true).when(mImsManager).isVolteEnabledByPlatform();
        doReturn(true).when(mImsManager).isEnhanced4gLteModeSettingEnabledByUser();
        doReturn(true).when(mImsManager).isNonTtyOrTtyOnVolteEnabled();
        doReturn(true).when(mImsPhone).isVoiceOverCellularImsEnabled();
        doReturn(true).when(mImsPhone).isUtEnabled();

        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);

        Bundle extras = new Bundle();
        extras.putInt(PhoneConstants.EXTRA_DIAL_DOMAIN, NetworkRegistrationInfo.DOMAIN_CS);
        ImsPhone.ImsDialArgs dialArgs = new ImsPhone.ImsDialArgs.Builder()
                .setIntentExtras(extras)
                .build();
        Connection connection = mPhoneUT.dial("1234567890", dialArgs);
        verify(mCT).dialGsm(eq("1234567890"), any(PhoneInternalInterface.DialArgs.class));
    }

    @Test
    public void testDomainSelectionDialPs() throws Exception {
        mSST.mSS = mServiceState;
        doReturn(ServiceState.STATE_IN_SERVICE).when(mServiceState).getState();

        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = mGsmCdmaCall;
        mCT.mRingingCall = mGsmCdmaCall;
        doReturn(GsmCdmaCall.State.IDLE).when(mGsmCdmaCall).getState();

        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);

        Bundle extras = new Bundle();
        extras.putInt(PhoneConstants.EXTRA_DIAL_DOMAIN, NetworkRegistrationInfo.DOMAIN_PS);
        ImsPhone.ImsDialArgs dialArgs = new ImsPhone.ImsDialArgs.Builder()
                .setIntentExtras(extras)
                .build();
        Connection connection = mPhoneUT.dial("1234567890", dialArgs);
        verify(mImsPhone).dial(eq("1234567890"), any(PhoneInternalInterface.DialArgs.class));
    }

    @Test
    public void getImeiType_primary() {
        Message message = mPhoneUT.obtainMessage(Phone.EVENT_GET_DEVICE_IMEI_DONE);
        ImeiInfo imeiInfo = new ImeiInfo();
        imeiInfo.imei = FAKE_IMEI;
        imeiInfo.svn = FAKE_IMEISV;
        imeiInfo.type = ImeiInfo.ImeiType.PRIMARY;
        AsyncResult.forMessage(message, imeiInfo, null);
        mPhoneUT.handleMessage(message);
        assertEquals(Phone.IMEI_TYPE_PRIMARY, mPhoneUT.getImeiType());
        assertEquals(FAKE_IMEI, mPhoneUT.getImei());
    }

    @Test
    public void getImeiType_Secondary() {
        Message message = mPhoneUT.obtainMessage(Phone.EVENT_GET_DEVICE_IMEI_DONE);
        ImeiInfo imeiInfo = new ImeiInfo();
        imeiInfo.imei = FAKE_IMEI;
        imeiInfo.svn = FAKE_IMEISV;
        imeiInfo.type = ImeiInfo.ImeiType.SECONDARY;
        AsyncResult.forMessage(message, imeiInfo, null);
        mPhoneUT.handleMessage(message);
        assertEquals(Phone.IMEI_TYPE_SECONDARY, mPhoneUT.getImeiType());
        assertEquals(FAKE_IMEI, mPhoneUT.getImei());
    }

    @Test
    public void testSetAllowedNetworkTypes_admin2gRestrictionHonored() throws Exception {
        // circumvent loading/saving to sim db. it's not behavior under test.
        TelephonyManager.setupISubForTest(mock(SubscriptionManagerService.class));
        TelephonyManager.enableServiceHandleCaching();
        mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();

        // 2g is disabled by admin
        UserManager userManagerMock = mContext.getSystemService(UserManager.class);
        when(userManagerMock.hasUserRestriction(UserManager.DISALLOW_CELLULAR_2G)).thenReturn(true);
        mContext.sendBroadcast(new Intent(UserManager.ACTION_USER_RESTRICTIONS_CHANGED));

        // carrier requests 2g to be enabled
        mPhoneUT.setAllowedNetworkTypes(TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_CARRIER,
                TelephonyManager.NETWORK_CLASS_BITMASK_2G, null);

        // Assert that 2g was not passed as an allowed network type to the modem
        ArgumentCaptor<Integer> captureBitMask = ArgumentCaptor.forClass(Integer.class);
        // One call for the admin restriction update, another by this test
        verify(mSimulatedCommandsVerifier, times(2)).setAllowedNetworkTypesBitmap(
                captureBitMask.capture(),
                nullable(Message.class));
        assertEquals(0, captureBitMask.getValue() & TelephonyManager.NETWORK_CLASS_BITMASK_2G);
    }

    // This test only validates whether the key2gToggleEmergency flag is functional by disabling it.
    // If the flag is removed from the system, we should remove these test cases.
    @Test
    public void testSetAllowedEmergencyNetworkTypes_flag2gToggleEmergencyFalse() throws Exception {
        // 2g is disabled by admin
        UserManager userManagerMock = mContext.getSystemService(UserManager.class);
        when(userManagerMock.hasUserRestriction(UserManager.DISALLOW_CELLULAR_2G)).thenReturn(true);
        mContext.sendBroadcast(new Intent(UserManager.ACTION_USER_RESTRICTIONS_CHANGED));
        doReturn(false).when(mFeatureFlags).key2gToggleEmergency();

        // carrier requests 2g to be enabled
        mPhoneUT.setAllowedEmergencyNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_CARRIER,
                TelephonyManager.NETWORK_CLASS_BITMASK_2G, null);

        assertFalse(mPhoneUT.isUse2gForEmergencyCalls());
    }

    @Test
    public void testSetAllowedEmergencyNetworkTypes_2gDisabledByUserAdmin() throws Exception {
        // circumvent loading/saving to sim db. it's not behavior under test.
        TelephonyManager.setupISubForTest(mock(SubscriptionManagerService.class));
        TelephonyManager.enableServiceHandleCaching();
        mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();

        // 2g is disabled by admin
        UserManager userManagerMock = mContext.getSystemService(UserManager.class);
        when(userManagerMock.hasUserRestriction(UserManager.DISALLOW_CELLULAR_2G)).thenReturn(true);
        mContext.sendBroadcast(new Intent(UserManager.ACTION_USER_RESTRICTIONS_CHANGED));

        // carrier requests 2g to be enabled
        mPhoneUT.setAllowedEmergencyNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G,
                TelephonyManager.NETWORK_CLASS_BITMASK_2G, null);

        // Assert that 2g was passed as an allowed network type to the modem
        ArgumentCaptor<Integer> captureBitMask = ArgumentCaptor.forClass(Integer.class);
        // One call for the admin restriction update, another by this test
        verify(mSimulatedCommandsVerifier, times(2)).setAllowedNetworkTypesBitmap(
                captureBitMask.capture(),
                nullable(Message.class));
        assertNotEquals(0, captureBitMask.getValue() & TelephonyManager.NETWORK_CLASS_BITMASK_2G);
        assertTrue(mPhoneUT.isUse2gForEmergencyCalls());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_TIMEOUT_EMERGENCY_CALLS));
        processAllMessages();

        // Assert that 2g was not passed as an allowed network type to the modem
        ArgumentCaptor<Integer> captureBitmapMask = ArgumentCaptor.forClass(Integer.class);
        verify(mSimulatedCommandsVerifier, times(3)).setAllowedNetworkTypesBitmap(
                captureBitmapMask.capture(),
                nullable(Message.class));
        assertEquals(0, captureBitmapMask.getValue() & TelephonyManager.NETWORK_CLASS_BITMASK_2G);
        assertFalse(mPhoneUT.isUse2gForEmergencyCalls());
    }

    @Test
    public void testSetAllowedEmergencyNetworkTypes() throws Exception {
        // circumvent loading/saving to sim db. it's not behavior under test.
        TelephonyManager.setupISubForTest(mock(SubscriptionManagerService.class));
        TelephonyManager.enableServiceHandleCaching();
        mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();
        AtomicBoolean messageExecuted = new AtomicBoolean(false);
        Message message = new Handler(Looper.myLooper()) {
            @Override
            public void handleMessage(Message msg) {
                messageExecuted.set(true);
            }
        }.obtainMessage();
        mContextFixture.putResource(
                com.android.internal.R.string.config_network_change_notification,
                "com.android/com.android.test");
        ResolveInfo resolveInfo = new ResolveInfo();
        doReturn(Collections.singletonList(resolveInfo)).when(mPackageManager)
                                                        .queryBroadcastReceivers(any(), anyInt());

        // carrier requests 2g to be enabled
        mPhoneUT.setAllowedEmergencyNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_CARRIER,
                TelephonyManager.NETWORK_CLASS_BITMASK_2G, message);
        // Assert that 2g was passed as an allowed network type to the modem
        ArgumentCaptor<Integer> captureBitMask = ArgumentCaptor.forClass(Integer.class);
        // One call for the admin restriction update, another by this test
        verify(mSimulatedCommandsVerifier).setAllowedNetworkTypesBitmap(
                captureBitMask.capture(),
                nullable(Message.class));
        assertNotEquals(0, captureBitMask.getValue() & TelephonyManager.NETWORK_CLASS_BITMASK_2G);
        assertFalse(mPhoneUT.isUse2gForEmergencyCalls());

        processAllMessages();

        verify(mContext).sendBroadcastAsUser(any(Intent.class), eq(UserHandle.ALL));
        assertTrue(messageExecuted.get());
    }

    @Test
    @SmallTest
    public void testEcbm() throws Exception {
        doReturn(false).when(mFeatureFlags).deleteCdma();
        assertFalse(mPhoneUT.isInEcm());

        mPhoneUT.handleMessage(mPhoneUT.obtainMessage(
                GsmCdmaPhone.EVENT_EMERGENCY_CALLBACK_MODE_ENTER));

        assertTrue(mPhoneUT.isInEcm());
        verifyEcbmIntentWasSent(1 /*times*/, true /*inEcm*/);
        // verify that wakeLock is acquired in ECM
        assertTrue(mPhoneUT.getWakeLock().isHeld());

        boolean isTestingEmergencyCallbackMode = true;
        replaceInstance(GsmCdmaPhone.class, "mIsTestingEmergencyCallbackMode", mPhoneUT,
                isTestingEmergencyCallbackMode);
        mPhoneUT.exitEmergencyCallbackMode();
        processAllMessages();

        assertFalse(mPhoneUT.isInEcm());
        verifyEcbmIntentWasSent(2/*times*/, false /*inEcm*/);
        // verify wakeLock released
        assertFalse(mPhoneUT.getWakeLock().isHeld());
    }

    private void verifyEcbmIntentWasSent(int times, boolean isInEcm) throws Exception {
        // verify ACTION_EMERGENCY_CALLBACK_MODE_CHANGED
        ArgumentCaptor<Intent> intentArgumentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, atLeast(times)).sendStickyBroadcastAsUser(intentArgumentCaptor.capture(),
                any());

        Intent intent = intentArgumentCaptor.getValue();
        assertNotNull(intent);
        assertEquals(TelephonyIntents.ACTION_EMERGENCY_CALLBACK_MODE_CHANGED, intent.getAction());
        assertEquals(isInEcm, intent.getBooleanExtra(
                TelephonyManager.EXTRA_PHONE_IN_ECM_STATE, false));
    }

    @Test
    @SmallTest
    public void testEcbmWhenDomainSelectionEnabled() throws Exception {
        DomainSelectionResolver dsResolver = mock(DomainSelectionResolver.class);
        doReturn(true).when(dsResolver).isDomainSelectionSupported();
        DomainSelectionResolver.setDomainSelectionResolver(dsResolver);

        EmergencyStateTracker est = mock(EmergencyStateTracker.class);
        replaceInstance(EmergencyStateTracker.class, "INSTANCE", null, est);

        mPhoneUT.handleMessage(mPhoneUT.obtainMessage(
                GsmCdmaPhone.EVENT_EMERGENCY_CALLBACK_MODE_ENTER));

        boolean isTestingEmergencyCallbackMode = true;
        replaceInstance(GsmCdmaPhone.class, "mIsTestingEmergencyCallbackMode", mPhoneUT,
                isTestingEmergencyCallbackMode);
        mPhoneUT.exitEmergencyCallbackMode();
        processAllMessages();

        // Verify that the request is routed to EmergencyStateTracker.
        verify(est).exitEmergencyCallbackMode();
    }

    @Test
    public void testResetNetworkSelectionModeOnSimSwap() {
        // Set current network selection manual mode.
        mSimulatedCommands.setNetworkSelectionModeManual("123", 0, null);
        clearInvocations(mSimulatedCommandsVerifier);

        // SIM loaded.
        Intent simLoadedIntent = new Intent(TelephonyManager.ACTION_SIM_APPLICATION_STATE_CHANGED);
        simLoadedIntent.putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, mPhone.getPhoneId());
        simLoadedIntent.putExtra(TelephonyManager.EXTRA_SIM_STATE,
                TelephonyManager.SIM_STATE_LOADED);
        mContext.sendBroadcast(simLoadedIntent);

        processAllFutureMessages();
        // Verify set network selection mode to be AUTO
        verify(mSimulatedCommandsVerifier).getNetworkSelectionMode(any(Message.class));
        verify(mSimulatedCommandsVerifier).setNetworkSelectionModeAutomatic(any(Message.class));
    }

    /**
     * Verify the ImeiMappingChange and EVENT_GET_DEVICE_IMEI_CHANGE_DONE are handled properly.
     */
    @Test
    public void testChangeInPrimaryImei() {
        // Initially assign the primaryImei and test it.
        Message message = mPhoneUT.obtainMessage(Phone.EVENT_GET_DEVICE_IMEI_DONE);
        ImeiInfo imeiInfo = new ImeiInfo();
        imeiInfo.imei = FAKE_IMEI;
        imeiInfo.svn = FAKE_IMEISV;
        imeiInfo.type = ImeiInfo.ImeiType.PRIMARY;
        AsyncResult.forMessage(message, imeiInfo, null);
        mPhoneUT.handleMessage(message);
        assertEquals(Phone.IMEI_TYPE_PRIMARY, mPhoneUT.getImeiType());
        assertEquals(FAKE_IMEI, mPhoneUT.getImei());

        // Now update the same one to secondary and check whether it is reflecting or not.
        message = mPhoneUT.obtainMessage(Phone.EVENT_IMEI_MAPPING_CHANGED);
        imeiInfo.imei = FAKE_IMEI;
        imeiInfo.svn = FAKE_IMEISV;
        imeiInfo.type = ImeiInfo.ImeiType.SECONDARY;
        AsyncResult.forMessage(message, imeiInfo, null);
        mPhoneUT.handleMessage(message);
        assertEquals(Phone.IMEI_TYPE_SECONDARY, mPhoneUT.getImeiType());
        assertEquals(FAKE_IMEI, mPhoneUT.getImei());
    }

    /**
     * Verifies that the {@link CarrierKeyDownloadManager} instance (mCDM) is initialized
     * within the {@link GsmCdmaPhone} constructor.
     *
     * This test is crucial to prevent static analysis tools from flagging and potentially removing
     * the private {@code mCDM} field in {@link GsmCdmaPhone}, as it is essential for carrier key
     * downloading functionality, even if not directly referenced in all code paths.
     *
     * <p>This test uses reflection to access the private {@code mCDM} field to ensure it is not
     * null after the phone object is created. This is to prevent regressions where the
     * initialization might be accidentally removed, as a non-null instance is expected
     * for correct operation, even if not directly accessed through public methods.
     *
     * @throws Exception if any error occurs during reflection or test execution.
     */
    @Test
    public void testCarrierKeyDownloadManagerInitialization() {
        try {
            GsmCdmaPhone phone = makeNewPhoneUT();

            // Use reflection to access the private mCDM field
            Field mcdmField = GsmCdmaPhone.class.getDeclaredField("mCDM");
            mcdmField.setAccessible(true);
            CarrierKeyDownloadManager mcdmInstance =
                    (CarrierKeyDownloadManager) mcdmField.get(phone);

            // Assert that the mCDM instance is not null
            assertNotNull("CarrierKeyDownloadManager (mCDM) should be initialized", mcdmInstance);

        } catch (NoSuchFieldException e) {
            fail("Field mCDM not found in GsmCdmaPhone: " + e.getMessage());
        } catch (IllegalAccessException e) {
            fail("Cannot access field mCDM in GsmCdmaPhone: " + e.getMessage());
        } catch (Exception e) {
            fail("Exception during test: " + e.getMessage());
        }
    }

    @Test
    public void testCellularIdentifierDisclosure() {
        Phone phoneUT =
                new GsmCdmaPhone(
                        mContext,
                        mMockCi,
                        mNotifier,
                        true,
                        0,
                        PhoneConstants.PHONE_TYPE_GSM,
                        mTelephonyComponentFactory,
                        (c, p) -> mImsManager,
                        mFeatureFlags);

        verify(mMockCi, times(1))
                .registerForCellularIdentifierDisclosures(
                        eq(phoneUT),
                        eq(Phone.EVENT_CELL_IDENTIFIER_DISCLOSURE),
                        nullable(Object.class));
    }

    @Test
    public void testCellularIdentifierDisclosure_disclosureEventAddedToNotifier() {
        int phoneId = 0;
        int subId = 10;
        when(mSubscriptionManagerService.getSubId(phoneId)).thenReturn(subId);

        Phone phoneUT =
                new GsmCdmaPhone(
                        mContext,
                        mMockCi,
                        mNotifier,
                        true,
                        phoneId,
                        PhoneConstants.PHONE_TYPE_GSM,
                        mTelephonyComponentFactory,
                        (c, p) -> mImsManager,
                        mFeatureFlags);

        CellularIdentifierDisclosure disclosure =
                new CellularIdentifierDisclosure(
                        CellularIdentifierDisclosure.NAS_PROTOCOL_MESSAGE_ATTACH_REQUEST,
                        CellularIdentifierDisclosure.CELLULAR_IDENTIFIER_IMSI,
                        "001001",
                        false,
                        System.currentTimeMillis());
        phoneUT.sendMessage(
                mPhoneUT.obtainMessage(
                        Phone.EVENT_CELL_IDENTIFIER_DISCLOSURE,
                        new AsyncResult(null, disclosure, null)));
        processAllMessages();

        verify(mIdentifierDisclosureNotifier, times(1))
                .addDisclosure(eq(mContext), eq(subId), eq(disclosure));
    }

    @Test
    public void testCellularIdentifierDisclosure_disclosureEventNull() {
        int phoneId = 4;
        int subId = 6;
        when(mSubscriptionManagerService.getSubId(phoneId)).thenReturn(subId);
        Phone phoneUT =
                new GsmCdmaPhone(
                        mContext,
                        mMockCi,
                        mNotifier,
                        true,
                        phoneId,
                        PhoneConstants.PHONE_TYPE_GSM,
                        mTelephonyComponentFactory,
                        (c, p) -> mImsManager,
                        mFeatureFlags);

        phoneUT.sendMessage(
                mPhoneUT.obtainMessage(
                        Phone.EVENT_CELL_IDENTIFIER_DISCLOSURE, new AsyncResult(null, null, null)));
        processAllMessages();

        verify(mIdentifierDisclosureNotifier, never())
                .addDisclosure(eq(mContext), eq(subId), any(CellularIdentifierDisclosure.class));
    }

    @Test
    public void testCellularIdentifierDisclosure_withInvalidSubscriptionID() {
        int phoneId = 0;
        int subId = -1;
        when(mSubscriptionManagerService.getSubId(phoneId)).thenReturn(subId);

        GsmCdmaPhone phoneUT =
                new GsmCdmaPhone(
                        mContext,
                        mMockCi,
                        mNotifier,
                        true,
                        phoneId,
                        PhoneConstants.PHONE_TYPE_GSM,
                        mTelephonyComponentFactory,
                        (c, p) -> mImsManager,
                        mFeatureFlags);

        CellularIdentifierDisclosure disclosure =
                new CellularIdentifierDisclosure(
                        CellularIdentifierDisclosure.NAS_PROTOCOL_MESSAGE_ATTACH_REQUEST,
                        CellularIdentifierDisclosure.CELLULAR_IDENTIFIER_IMSI,
                        "001001",
                        false,
                        System.currentTimeMillis());
        phoneUT.sendMessage(
                mPhoneUT.obtainMessage(
                        Phone.EVENT_CELL_IDENTIFIER_DISCLOSURE,
                        new AsyncResult(null, disclosure, null)));
        processAllMessages();

        verify(mIdentifierDisclosureNotifier, never())
                .addDisclosure(eq(mContext), eq(subId), any(CellularIdentifierDisclosure.class));
        assertTrue(phoneUT.mCellularEventMessages.size() == 1);

        int subscriptionId = 10;
        when(mSubscriptionManagerService.getSubId(phoneId)).thenReturn(subscriptionId);

        // sending SIM loaded broadCast.
        Intent simLoadedIntent = new Intent(TelephonyManager.ACTION_SIM_APPLICATION_STATE_CHANGED);
        simLoadedIntent.putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, mPhone.getPhoneId());
        simLoadedIntent.putExtra(TelephonyManager.EXTRA_SIM_STATE,
                TelephonyManager.SIM_STATE_LOADED);
        mContext.sendBroadcast(simLoadedIntent);
        processAllMessages();

        verify(mIdentifierDisclosureNotifier, times(1))
                .addDisclosure(eq(mContext), eq(subscriptionId), eq(disclosure));
        assertTrue(phoneUT.mCellularEventMessages.isEmpty());

    }

    @Test
    @EnableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testCellularIdentifier_unsupportedByModemOnRadioAvailable_enableCellularApi() {
        when(mFeatureFlags.keyEnableCellularSecurityApi()).thenReturn(true);
        GsmCdmaPhone phoneUT = makeNewPhoneUT();
        assertFalse(phoneUT.isIdentifierDisclosureTransparencySupported());

        // The following block emulates incoming messages from the modem in the case that
        // the modem does not support the new HAL APIs. We expect the phone instance to attempt
        // to set cipher-identifier-transparency-enabled state when the radio becomes available.
        sendRadioAvailableToPhone(phoneUT);
        verify(mMockCi, times(1)).setCellularIdentifierTransparencyEnabled(eq(true),
                any(Message.class));
        sendRequestNotSupportedToPhone(phoneUT, EVENT_SET_IDENTIFIER_DISCLOSURE_ENABLED_DONE);

        assertFalse(phoneUT.isIdentifierDisclosureTransparencySupported());
    }

    @Test
    @EnableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testCellularIdentifier_supportedByModem_enableCellularApi() {
        when(mFeatureFlags.keyEnableCellularSecurityApi()).thenReturn(true);
        GsmCdmaPhone phoneUT = makeNewPhoneUT();
        assertFalse(phoneUT.isIdentifierDisclosureTransparencySupported());

        // The following block emulates incoming messages from the modem in the case that
        // the modem supports the new HAL APIs. We expect the phone instance to attempt
        // to set cipher-identifier-transparency-enabled state when the radio becomes available.
        sendRadioAvailableToPhone(phoneUT);
        verify(mMockCi, times(1)).setCellularIdentifierTransparencyEnabled(eq(true),
                any(Message.class));
        sendRequestSuccessToPhone(phoneUT, EVENT_SET_IDENTIFIER_DISCLOSURE_ENABLED_DONE);

        assertTrue(phoneUT.isIdentifierDisclosureTransparencySupported());
    }

    @Test
    @DisableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testCellularIdentifier_unsupportedByModemOnRadioAvailable_diableCellularApi() {
        GsmCdmaPhone phoneUT = makeNewPhoneUT();
        assertFalse(phoneUT.isIdentifierDisclosureTransparencySupported());

        // The following block emulates incoming messages from the modem in the case that
        // the modem does not support the new HAL APIs. We expect the phone instance to attempt
        // to set cipher-identifier-transparency-enabled state when the radio becomes available.
        sendRadioAvailableToPhone(phoneUT);
        verify(mMockCi, times(1)).setCellularIdentifierTransparencyEnabled(anyBoolean(),
                any(Message.class));
        sendRequestNotSupportedToPhone(phoneUT, EVENT_SET_IDENTIFIER_DISCLOSURE_ENABLED_DONE);

        assertFalse(phoneUT.isIdentifierDisclosureTransparencySupported());
    }

    @Test
    @DisableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testCellularIdentifier_supportedByModem_diableCellularApi() {
        GsmCdmaPhone phoneUT = makeNewPhoneUT();
        assertFalse(phoneUT.isIdentifierDisclosureTransparencySupported());

        // The following block emulates incoming messages from the modem in the case that
        // the modem supports the new HAL APIs. We expect the phone instance to attempt
        // to set cipher-identifier-transparency-enabled state when the radio becomes available.
        sendRadioAvailableToPhone(phoneUT);
        verify(mMockCi, times(1)).setCellularIdentifierTransparencyEnabled(anyBoolean(),
                any(Message.class));
        sendRequestSuccessToPhone(phoneUT, EVENT_SET_IDENTIFIER_DISCLOSURE_ENABLED_DONE);

        assertTrue(phoneUT.isIdentifierDisclosureTransparencySupported());
    }

    @Test
    public void testNetworkSecurityEventIndication() {
        GsmCdmaPhone phoneUT = makeNewPhoneUT();

        verify(mMockCi, times(1))
                .registerForNetworkSecurityEvents(
                        eq(phoneUT),
                        eq(Phone.EVENT_NETWORK_SECURITY_EVENTS),
                        nullable(Object.class));
    }

    @Test
    public void testNetworkSecurityEvent_eventAddedToNotifier() {
        when(mFeatureFlags.networkSecurityEventIndications()).thenReturn(true);
        when(mSubscriptionManagerService.getSubId(0)).thenReturn(10);
        GsmCdmaPhone phoneUT = makeNewPhoneUT();

        Set<NetworkSecurityEvent> events = new HashSet<>();
        events.add(new NetworkSecurityEvent(
                NetworkSecurityEvent.ALERT_CATEGORY_DOWNGRADE,
                NetworkSecurityEvent.ALERT_STATUS_DETECTED,
                new int[]{NetworkSecurityEvent.REASON_CODE_DOWNGRADE_FORCED_HANDOVER},
                123L, 456, 789, "101112",
                ServiceState.RIL_RADIO_TECHNOLOGY_LTE,
                false,
                System.currentTimeMillis()));
        phoneUT.sendMessage(
                phoneUT.obtainMessage(
                        Phone.EVENT_NETWORK_SECURITY_EVENTS,
                        new AsyncResult(null, events, null)));
        processAllMessages();

        verify(mNotifier, times(1)).notifyNetworkSecurityEvents(eq(phoneUT), eq(events));
    }

    @Test
    public void testNetworkSecurityEvent_eventNull() {
        when(mFeatureFlags.networkSecurityEventIndications()).thenReturn(true);
        GsmCdmaPhone phoneUT = makeNewPhoneUT();


        phoneUT.sendMessage(
                phoneUT.obtainMessage(
                        Phone.EVENT_NETWORK_SECURITY_EVENTS, new AsyncResult(null, null, null)));
        processAllMessages();

        verify(mNotifier, never()).notifyNetworkSecurityEvents(any(Phone.class), any());
    }

    @Test
    public void testNetworkSecurityEvent_withInvalidSubscriptionID() {
        when(mFeatureFlags.networkSecurityEventIndications()).thenReturn(true);
        when(mSubscriptionManagerService.getSubId(0)).thenReturn(-1);
        GsmCdmaPhone phoneUT = makeNewPhoneUT();

        Set<NetworkSecurityEvent> events = new HashSet<>();
        events.add(new NetworkSecurityEvent(
                NetworkSecurityEvent.ALERT_CATEGORY_DOWNGRADE,
                NetworkSecurityEvent.ALERT_STATUS_DETECTED,
                new int[]{NetworkSecurityEvent.REASON_CODE_DOWNGRADE_FORCED_HANDOVER},
                123L, 456, 789, "101112",
                ServiceState.RIL_RADIO_TECHNOLOGY_LTE,
                false,
                System.currentTimeMillis()));

        phoneUT.sendMessage(
                phoneUT.obtainMessage(
                        Phone.EVENT_NETWORK_SECURITY_EVENTS,
                        new AsyncResult(null, events, null)));
        processAllMessages();

        verify(mNotifier, never()).notifyNetworkSecurityEvents(any(Phone.class), any());
        assertEquals(1, phoneUT.mCellularEventMessages.size());

        when(mSubscriptionManagerService.getSubId(0)).thenReturn(10);

        // sending SIM loaded broadCast.
        Intent simLoadedIntent = new Intent(TelephonyManager.ACTION_SIM_APPLICATION_STATE_CHANGED);
        simLoadedIntent.putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, phoneUT.getPhoneId());
        simLoadedIntent.putExtra(TelephonyManager.EXTRA_SIM_STATE,
                TelephonyManager.SIM_STATE_LOADED);
        mContext.sendBroadcast(simLoadedIntent);
        processAllMessages();

        verify(mNotifier, times(1)).notifyNetworkSecurityEvents(eq(phoneUT), eq(events));
        assertTrue(phoneUT.mCellularEventMessages.isEmpty());
    }

    @Test
    public void testSecurityAlgorithmUpdateFlagOn() {
        Phone phoneUT = makeNewPhoneUT();

        verify(mMockCi, times(1))
                .registerForSecurityAlgorithmUpdates(
                        eq(phoneUT),
                        eq(Phone.EVENT_SECURITY_ALGORITHM_UPDATE),
                        any());
    }

    @Test
    public void testSecurityAlgorithm_updateAddedToNotifier() {
        Phone phoneUT = makeNewPhoneUT();
        SecurityAlgorithmUpdate update =
                new SecurityAlgorithmUpdate(
                        SecurityAlgorithmUpdate.CONNECTION_EVENT_PS_SIGNALLING_3G,
                        SecurityAlgorithmUpdate.SECURITY_ALGORITHM_UEA1,
                        SecurityAlgorithmUpdate.SECURITY_ALGORITHM_AUTH_HMAC_SHA2_256_128,
                        true,
                        System.currentTimeMillis());

        phoneUT.sendMessage(
                mPhoneUT.obtainMessage(
                        Phone.EVENT_SECURITY_ALGORITHM_UPDATE,
                        new AsyncResult(null, update, null)));
        processAllMessages();

        verify(mNullCipherNotifier, times(1))
                .onSecurityAlgorithmUpdate(eq(mContext), eq(0), eq(0), eq(update));
    }

    @Test
    public void testSecurityAlgorithm_withInValidSubscriptionId() {
        GsmCdmaPhone phoneUT = makeNewPhoneUT();
        int subId = -1;
        int phoneId = 0;
        when(mSubscriptionManagerService.getSubId(phoneId)).thenReturn(subId);
        SecurityAlgorithmUpdate update =
                new SecurityAlgorithmUpdate(
                        SecurityAlgorithmUpdate.CONNECTION_EVENT_PS_SIGNALLING_3G,
                        SecurityAlgorithmUpdate.SECURITY_ALGORITHM_UEA1,
                        SecurityAlgorithmUpdate.SECURITY_ALGORITHM_AUTH_HMAC_SHA2_256_128,
                        true,
                        System.currentTimeMillis());

        phoneUT.sendMessage(
                mPhoneUT.obtainMessage(
                        Phone.EVENT_SECURITY_ALGORITHM_UPDATE,
                        new AsyncResult(null, update, null)));
        processAllMessages();

        verify(mNullCipherNotifier, never())
                .onSecurityAlgorithmUpdate(eq(mContext), eq(0), eq(subId), eq(update));
        assertTrue(phoneUT.mCellularEventMessages.size() == 1);

        int subscriptionId = 10;
        when(mSubscriptionManagerService.getSubId(phoneId)).thenReturn(subscriptionId);

        // sending SIM loaded broadCast.
        Intent simLoadedIntent = new Intent(TelephonyManager.ACTION_SIM_APPLICATION_STATE_CHANGED);
        simLoadedIntent.putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, mPhone.getPhoneId());
        simLoadedIntent.putExtra(TelephonyManager.EXTRA_SIM_STATE,
                TelephonyManager.SIM_STATE_LOADED);
        mContext.sendBroadcast(simLoadedIntent);
        processAllMessages();

        verify(mNullCipherNotifier, times(1))
                .onSecurityAlgorithmUpdate(eq(mContext), eq(0), eq(subscriptionId), eq(update));
        assertTrue(phoneUT.mCellularEventMessages.isEmpty());
    }

    @Test
    public void testUpdateNullCipherNotifier_activeSubscription() {
        int subId = 10;
        SubscriptionInfoInternal subInfo = new SubscriptionInfoInternal.Builder().setSimSlotIndex(
                0).setId(subId).build();
        when(mSubscriptionManagerService.getSubscriptionInfoInternal(subId)).thenReturn(
                subInfo);
        doReturn(subId).when(mSubscriptionManagerService)
                .getSubId(anyInt());
        Phone phoneUT = makeNewPhoneUT();

        phoneUT.sendMessage(
                mPhoneUT.obtainMessage(
                        Phone.EVENT_SUBSCRIPTIONS_CHANGED,
                        new AsyncResult(null, null, null)));
        processAllMessages();

        verify(mNullCipherNotifier, times(1)).setSubscriptionMapping(eq(mContext), eq(0), eq(10));
    }

    @Test
    public void testUpdateNullCipherNotifier_inactiveSubscription() {
        int subId = 1;
        SubscriptionInfoInternal subInfo = new SubscriptionInfoInternal.Builder().setSimSlotIndex(
                -1).setId(subId).build();
        when(mSubscriptionManagerService.getSubscriptionInfoInternal(subId)).thenReturn(
                subInfo);
        doReturn(subId).when(mSubscriptionManagerService)
                .getSubId(anyInt());
        Phone phoneUT = makeNewPhoneUT();

        phoneUT.sendMessage(
                mPhoneUT.obtainMessage(
                        Phone.EVENT_SUBSCRIPTIONS_CHANGED,
                        new AsyncResult(null, null, null)));
        processAllMessages();

        verify(mNullCipherNotifier, times(1)).setSubscriptionMapping(eq(mContext), eq(0), eq(-1));
    }

    @Test
    @EnableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testNullCipherNotification_unsupportedByModemOnRadioAvailable_enableCellularApi() {
        when(mFeatureFlags.keyEnableCellularSecurityApi()).thenReturn(true);
        GsmCdmaPhone phoneUT = makeNewPhoneUT();
        assertFalse(phoneUT.isNullCipherNotificationSupported());

        sendRadioAvailableToPhone(phoneUT);
        verify(mMockCi, times(1)).setSecurityAlgorithmsUpdatedEnabled(eq(true), any(Message.class));
        sendRequestNotSupportedToPhone(phoneUT, EVENT_SET_SECURITY_ALGORITHMS_UPDATED_ENABLED_DONE);

        assertFalse(phoneUT.isNullCipherNotificationSupported());
    }

    @Test
    @EnableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testNullCipherNotification_supportedByModem_enableCellularApi() {
        when(mFeatureFlags.keyEnableCellularSecurityApi()).thenReturn(true);
        GsmCdmaPhone phoneUT = makeNewPhoneUT();
        assertFalse(phoneUT.isNullCipherNotificationSupported());

        sendRadioAvailableToPhone(phoneUT);
        verify(mMockCi, times(1)).setSecurityAlgorithmsUpdatedEnabled(eq(true), any(Message.class));
        sendRequestSuccessToPhone(phoneUT, EVENT_SET_SECURITY_ALGORITHMS_UPDATED_ENABLED_DONE);

        assertTrue(phoneUT.isNullCipherNotificationSupported());
    }

    @Test
    @EnableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testNullCipherNotification_preferenceEnabled_enableCellularApi() {
        when(mFeatureFlags.keyEnableCellularSecurityApi()).thenReturn(true);
        GsmCdmaPhone phoneUT = makeNewPhoneUT();

        setNullCipherNotificationPreferenceEnabled(true);
        phoneUT.handleNullCipherNotificationPreferenceChanged();

        verify(mNullCipherNotifier, times(1)).enable(eq(mContext));
        verify(mMockCi, times(1)).setSecurityAlgorithmsUpdatedEnabled(eq(true), any(Message.class));
    }

    @Test
    @EnableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testNullCipherNotification_preferenceDisabled_enableCellularApi() {
        when(mFeatureFlags.keyEnableCellularSecurityApi()).thenReturn(true);
        Mockito.reset(mNullCipherNotifier);
        GsmCdmaPhone phoneUT = makeNewPhoneUT();

        setNullCipherNotificationPreferenceEnabled(false);
        phoneUT.handleNullCipherNotificationPreferenceChanged();

        verify(mNullCipherNotifier, times(1)).disable(eq(mContext));
        verify(mMockCi, times(1)).setSecurityAlgorithmsUpdatedEnabled(eq(true), any(Message.class));
    }

    @Test
    @DisableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testNullCipherNotification_unsupportedByModemOnRadioAvailable_diableCellularApi() {
        GsmCdmaPhone phoneUT = makeNewPhoneUT();
        assertFalse(phoneUT.isNullCipherNotificationSupported());

        sendRadioAvailableToPhone(phoneUT);
        verify(mMockCi, times(1)).setSecurityAlgorithmsUpdatedEnabled(anyBoolean(),
                any(Message.class));
        sendRequestNotSupportedToPhone(phoneUT, EVENT_SET_SECURITY_ALGORITHMS_UPDATED_ENABLED_DONE);

        assertFalse(phoneUT.isNullCipherNotificationSupported());
    }

    @Test
    @DisableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testNullCipherNotification_supportedByModem_diableCellularApi() {
        GsmCdmaPhone phoneUT = makeNewPhoneUT();
        assertFalse(phoneUT.isNullCipherNotificationSupported());

        sendRadioAvailableToPhone(phoneUT);
        verify(mMockCi, times(1)).setSecurityAlgorithmsUpdatedEnabled(anyBoolean(),
                any(Message.class));
        sendRequestSuccessToPhone(phoneUT, EVENT_SET_SECURITY_ALGORITHMS_UPDATED_ENABLED_DONE);

        assertTrue(phoneUT.isNullCipherNotificationSupported());
    }

    @Test
    @DisableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testNullCipherNotification_preferenceEnabled_diableCellularApi() {
        GsmCdmaPhone phoneUT = makeNewPhoneUT();

        setNullCipherNotificationPreferenceEnabled(true);
        phoneUT.handleNullCipherNotificationPreferenceChanged();

        verify(mNullCipherNotifier, times(1)).enable(eq(mContext));
        verify(mMockCi, times(1)).setSecurityAlgorithmsUpdatedEnabled(eq(true),
                any(Message.class));
    }

    @Test
    @DisableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testNullCipherNotification_preferenceDisabled_diableCellularApi() {
        Mockito.reset(mNullCipherNotifier);
        GsmCdmaPhone phoneUT = makeNewPhoneUT();

        setNullCipherNotificationPreferenceEnabled(false);
        phoneUT.handleNullCipherNotificationPreferenceChanged();

        verify(mNullCipherNotifier, times(1)).disable(eq(mContext));
        verify(mMockCi, times(1)).setSecurityAlgorithmsUpdatedEnabled(eq(false),
                any(Message.class));
    }

    @Test
    public void testAllowedImsServices() {
        mPhoneUT.mCi = mMockCi;
        // Update allowed IMS service for VoLTE and VoWiFi
        mPhoneUT.setAllowedImsServicesForAny(ImsRegistrationImplBase.REGISTRATION_TECH_LTE, true);
        verify(mMockCi, times(1)).updateAllowedImsServices(any(), any(), any());
        mPhoneUT.setAllowedImsServicesForHomeOnly(
                ImsRegistrationImplBase.REGISTRATION_TECH_IWLAN, true);
        verify(mMockCi, times(2)).updateAllowedImsServices(any(), any(), any());

        // Do not update allowed IMS services to modem if no change
        mPhoneUT.setAllowedImsServicesForAny(ImsRegistrationImplBase.REGISTRATION_TECH_LTE, true);
        verify(mMockCi, times(2)).updateAllowedImsServices(any(), any(), any());

        // Update allowed IMS service for VoWiFi
        mPhoneUT.setAllowedImsServicesForAny(
                ImsRegistrationImplBase.REGISTRATION_TECH_IWLAN, true);
        verify(mMockCi, times(3)).updateAllowedImsServices(any(), any(), any());
    }

    @Test
    public void testClearAllowedImsServicesOnSimAbsent() {
        mPhoneUT.mCi = mMockCi;
        // Set allowed IMS service for VoLTE.
        mPhoneUT.setAllowedImsServicesForAny(ImsRegistrationImplBase.REGISTRATION_TECH_LTE, true);
        verify(mMockCi, times(1)).updateAllowedImsServices(any(), any(), any());

        // Clear allowed IMS service on SIM absent.
        Intent intent = new Intent(TelephonyManager.ACTION_SIM_CARD_STATE_CHANGED);
        intent.putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, mPhone.getPhoneId());
        intent.putExtra(TelephonyManager.EXTRA_SIM_STATE, TelephonyManager.SIM_STATE_ABSENT);
        mContext.sendBroadcast(intent);
        processAllFutureMessages();

        // Set allowed IMS service for VoLTE.
        mPhoneUT.setAllowedImsServicesForAny(ImsRegistrationImplBase.REGISTRATION_TECH_LTE, true);
        verify(mMockCi, times(2)).updateAllowedImsServices(any(), any(), any());
    }

    @Test
    public void testClearAllowedImsServicesOnSimUnknown() {
        mPhoneUT.mCi = mMockCi;
        // Set allowed IMS service for VoLTE.
        mPhoneUT.setAllowedImsServicesForAny(ImsRegistrationImplBase.REGISTRATION_TECH_LTE, true);
        verify(mMockCi, times(1)).updateAllowedImsServices(any(), any(), any());

        // Clear allowed IMS service on SIM unknown.
        Intent intent = new Intent(TelephonyManager.ACTION_SIM_CARD_STATE_CHANGED);
        intent.putExtra(SubscriptionManager.EXTRA_SLOT_INDEX, mPhone.getPhoneId());
        intent.putExtra(TelephonyManager.EXTRA_SIM_STATE, TelephonyManager.SIM_STATE_UNKNOWN);
        mContext.sendBroadcast(intent);
        processAllFutureMessages();

        // Set allowed IMS service for VoLTE.
        mPhoneUT.setAllowedImsServicesForAny(ImsRegistrationImplBase.REGISTRATION_TECH_LTE, true);
        verify(mMockCi, times(2)).updateAllowedImsServices(any(), any(), any());
    }

    @Test
    public void testUpdateDefaultEnable2gSettings_disable2g() throws Exception {
        mPhoneUT.mCi = mMockCi;
        int subId = 1;
        doReturn(subId).when(mSubscriptionManagerService).getSubId(anyInt());
        TelephonyManager.setupISubForTest(mSubscriptionManagerService);
        TelephonyManager.enableServiceHandleCaching();
        mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();
        addRadioCapabilities(new HashSet<>(
                Arrays.asList(TelephonyManager.CAPABILITY_USES_ALLOWED_NETWORK_TYPES_BITMASK)));
        // 2g is disabled by carrier
        mContextFixture.getCarrierConfigBundle().putBoolean(
                CarrierConfigManager.KEY_CARRIER_DEFAULT_2G_PROTECTION_ENABLED_BOOL, true);

        // Update cc settings
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        ArgumentCaptor<Message> captureMessage = ArgumentCaptor.forClass(Message.class);
        verify(mMockCi).setAllowedNetworkTypesBitmap(anyInt(), captureMessage.capture());
        assertEquals(mPhoneUT.EVENT_SET_ALLOWED_NETWORK_TYPES_FOR_2G_DISABLED_DONE,
                captureMessage.getAllValues().get(0).what);
        assertTrue(isCarrier2gToggleUpdated(subId));
        verify(mNotifier).notifyAllowedNetworkTypesChanged(any(),
                eq(TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G), anyLong());

        // verifying the '2G disabled' broadcast notification called.
        mContextFixture.putResource(
                com.android.internal.R.string.config_network_change_notification,
                "com.android/com.android.test");
        ResolveInfo resolveInfo = new ResolveInfo();
        doReturn(Collections.singletonList(resolveInfo)).when(mPackageManager)
                                                        .queryBroadcastReceivers(any(), anyInt());
        AsyncResult ar = new AsyncResult(null, null, null);

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(
                GsmCdmaPhone.EVENT_SET_ALLOWED_NETWORK_TYPES_FOR_2G_DISABLED_DONE, ar));
        processAllMessages();

        verify(mContext).sendBroadcastAsUser(any(Intent.class), eq(UserHandle.ALL));

    }

    @Test
    public void testUpdateDefaultEnable2gSettings_InvalidSubcriptionId() throws Exception {
        doReturn(SubscriptionManager.INVALID_SUBSCRIPTION_ID).when(mSubscriptionManagerService)
                .getSubId(anyInt());
        RadioInterfaceCapabilityController radioController = mock(
                RadioInterfaceCapabilityController.class);
        replaceInstance(RadioInterfaceCapabilityController.class, "sInstance", null,
                radioController);

        // Update cc settings
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        verify(radioController, never()).getCapabilities();
    }

    @Test
    public void testUpdateDefaultEnable2gSettings_radioInterfaceCapabilityNotSupported()
            throws Exception {
        int subId = 1;
        doReturn(subId).when(mSubscriptionManagerService).getSubId(anyInt());
        addRadioCapabilities(new HashSet<>());

        // Update cc settings
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        assertFalse(isCarrier2gToggleUpdated(subId));
    }

    @Test
    public void testUpdateDefaultEnable2gSettings_2gAlreadyDisabledInPhone_CarrierDisabling2g()
            throws Exception {
        int subId = 1;
        doReturn(subId).when(mSubscriptionManagerService).getSubId(anyInt());
        addRadioCapabilities(new HashSet<>(
                Arrays.asList(TelephonyManager.CAPABILITY_USES_ALLOWED_NETWORK_TYPES_BITMASK)));
        // 2g is disabled by carrier
        mContextFixture.getCarrierConfigBundle().putBoolean(
                CarrierConfigManager.KEY_CARRIER_DEFAULT_2G_PROTECTION_ENABLED_BOOL, true);
        // 13 == TelephonyManager.NETWORK_TYPE_LTE
        // NR_BITMASK == 4096 == 1 << (13 - 1)
        loadAllowedNetworks("user=4096,power=4096,carrier=4096,enable_2g=4096");

        // Update cc settings
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        assertTrue(isCarrier2gToggleUpdated(subId));
    }

    @Test
    public void testUpdateDefaultEnable2gSettings_commandException() throws Exception {
        int subId = 1;
        doReturn(subId).when(mSubscriptionManagerService).getSubId(anyInt());
        doReturn(subId).when(mSubscriptionManagerService).getSubId(anyInt());
        addRadioCapabilities(new HashSet<>(
                Arrays.asList(TelephonyManager.CAPABILITY_USES_ALLOWED_NETWORK_TYPES_BITMASK)));
        // 2g is disabled by carrier
        mContextFixture.getCarrierConfigBundle().putBoolean(
                CarrierConfigManager.KEY_CARRIER_DEFAULT_2G_PROTECTION_ENABLED_BOOL, true);
        // 19 == TelephonyManager.NETWORK_TYPE_NR
        // NR_BITMASK == 524288 == 1 << 19
        loadAllowedNetworks("user=4096,power=4096,carrier=4096,enable_2g=-1");
        replaceInstance(Phone.class, "mRadioCapability", mPhoneUT,
                new AtomicReference<RadioCapability>());


        // Update cc settings
        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        assertFalse(isCarrier2gToggleUpdated(subId));
        verify(mContext, never()).sendBroadcastAsUser(any(), eq(UserHandle.ALL));
    }

    private void loadAllowedNetworks(String validSerializedNetworkMap) {
        SubscriptionInfoInternal si = new SubscriptionInfoInternal.Builder()
                .setId(1)
                .setAllowedNetworkTypesForReasons(validSerializedNetworkMap)
                .build();
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(eq(1));
        mPhoneUT.loadAllowedNetworksFromSubscriptionDatabase();
    }

    private void addRadioCapabilities(Set<String> capabilitySet) throws Exception {
        RadioInterfaceCapabilityController radioController = mock(
                RadioInterfaceCapabilityController.class);
        replaceInstance(RadioInterfaceCapabilityController.class, "sInstance", null,
                radioController);
        doReturn(capabilitySet).when(radioController).getCapabilities();
    }

    private boolean isCarrier2gToggleUpdated(int subId) {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(mContext);
        return sp.getBoolean(mPhoneUT.PREF_KEY_HAS_APPLIED_2G_PROTECTION_DEFAULT + subId, false);
    }

    public void testMissingSscTriggersIllegalStateException() {
        mSignalStrengthController = null;
        final Phone phoneUT = makeNewPhoneUT();
        final Message onComplete = mTestHandler.obtainMessage(123456);

        phoneUT.requestSignalStrengthUpdate(onComplete, null);
        processAllMessages();

        ArgumentCaptor<Message> messageArgumentCaptor = ArgumentCaptor.forClass(Message.class);
        // Verify that message is sent back with exception.
        verify(mTestHandler, times(1)).sendMessageAtTime(messageArgumentCaptor.capture(),
                anyLong());
        Message rspMessage = messageArgumentCaptor.getValue();
        assertEquals(onComplete, rspMessage);
        AsyncResult result = (AsyncResult) rspMessage.obj;
        assertTrue(result.exception instanceof IllegalStateException);
    }

    private void sendRadioAvailableToPhone(GsmCdmaPhone phone) {
        phone.sendMessage(phone.obtainMessage(EVENT_RADIO_AVAILABLE,
                new AsyncResult(null, new int[]{ServiceState.RIL_RADIO_TECHNOLOGY_GSM}, null)));
        processAllMessages();
    }

    private void sendRequestNotSupportedToPhone(GsmCdmaPhone phone, int eventId) {
        phone.sendMessage(phone.obtainMessage(eventId, new AsyncResult(null, null,
                new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED))));
        processAllMessages();
    }

    private void sendRequestSuccessToPhone(GsmCdmaPhone phone, int eventId) {
        phone.sendMessage(phone.obtainMessage(eventId, new AsyncResult(null, null, null)));
        processAllMessages();
    }

    private void setNullCipherNotificationPreferenceEnabled(boolean enabled) {
        SharedPreferences sharedPreferences =
                PreferenceManager.getDefaultSharedPreferences(mContext);
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putBoolean(Phone.PREF_NULL_CIPHER_NOTIFICATIONS_ENABLED, enabled);
        editor.apply();
    }

    private GsmCdmaPhone makeNewPhoneUT() {
        return new GsmCdmaPhone(
                mContext,
                mMockCi,
                mNotifier,
                true,
                0,
                PhoneConstants.PHONE_TYPE_GSM,
                mTelephonyComponentFactory,
                (c, p) -> mImsManager,
                mFeatureFlags);
    }

    @Test
    @SmallTest
    public void testTtyModeBroadcast() throws Exception {
        mPhoneUT.mCi = mMockCi;
        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, mImsPhone);

        // Test ACTION_CURRENT_TTY_MODE_CHANGED
        Intent intent = new Intent(TelecomManager.ACTION_CURRENT_TTY_MODE_CHANGED);
        intent.putExtra(TelecomManager.EXTRA_CURRENT_TTY_MODE, TelephonyManager.TTY_MODE_FULL);
        mContext.sendBroadcast(intent);
        processAllMessages();

        verify(mMockCi).setTTYMode(eq(Phone.TTY_MODE_FULL), nullable(Message.class));
        verify(mImsPhone).setTTYMode(eq(Phone.TTY_MODE_FULL), nullable(Message.class));

        // Test ACTION_TTY_PREFERRED_MODE_CHANGED
        intent = new Intent(TelecomManager.ACTION_TTY_PREFERRED_MODE_CHANGED);
        intent.putExtra(TelecomManager.EXTRA_TTY_PREFERRED_MODE, TelephonyManager.TTY_MODE_HCO);
        mContext.sendBroadcast(intent);
        processAllMessages();

        verify(mImsPhone).setUiTTYMode(eq(Phone.TTY_MODE_FULL), nullable(Message.class));
    }

    private boolean getIsVoiceCapable(Phone phone) throws Exception {
        java.lang.reflect.Field field = Phone.class.getDeclaredField("mIsVoiceCapable");
        field.setAccessible(true);
        return (boolean) field.get(phone);
    }

    @Test
    public void testConstructor_offloadStartupBinderCalls_resourceTrue() throws Exception {
        mContextFixture.putBooleanResource(com.android.internal.R.bool.config_voice_capable, true);
        doReturn(true).when(mFeatureFlags).offloadStartupBinderCalls();
        org.mockito.Mockito.clearInvocations(mTelephonyManager);

        GsmCdmaPhone phone = new GsmCdmaPhone(mContext, mSimulatedCommands, mNotifier, true, 0,
                PhoneConstants.PHONE_TYPE_GSM, mTelephonyComponentFactory, (c, p) -> mImsManager,
                mFeatureFlags);

        boolean isVoiceCapable = getIsVoiceCapable(phone);
        assertTrue(isVoiceCapable);
        // verify that TelephonyManager.isVoiceCapable() was NOT called
        verify(mTelephonyManager, times(0)).isVoiceCapable();
    }

    @Test
    public void testConstructor_offloadStartupBinderCalls_resourceFalse() throws Exception {
        mContextFixture.putBooleanResource(com.android.internal.R.bool.config_voice_capable, false);
        doReturn(true).when(mFeatureFlags).offloadStartupBinderCalls();
        org.mockito.Mockito.clearInvocations(mTelephonyManager);

        GsmCdmaPhone phone = new GsmCdmaPhone(mContext, mSimulatedCommands, mNotifier, true, 0,
                PhoneConstants.PHONE_TYPE_GSM, mTelephonyComponentFactory, (c, p) -> mImsManager,
                mFeatureFlags);

        boolean isVoiceCapable = getIsVoiceCapable(phone);
        assertFalse(isVoiceCapable);
        // verify that TelephonyManager.isVoiceCapable() was NOT called
        verify(mTelephonyManager, times(0)).isVoiceCapable();
    }

    @Test
    public void testConstructor_noOffloadStartupBinderCalls() throws Exception {
        doReturn(false).when(mFeatureFlags).offloadStartupBinderCalls();
        doReturn(true).when(mTelephonyManager).isVoiceCapable();
        org.mockito.Mockito.clearInvocations(mTelephonyManager);

        GsmCdmaPhone phone = new GsmCdmaPhone(mContext, mSimulatedCommands, mNotifier, true, 0,
                PhoneConstants.PHONE_TYPE_GSM, mTelephonyComponentFactory, (c, p) -> mImsManager,
                mFeatureFlags);

        boolean isVoiceCapable = getIsVoiceCapable(phone);
        assertTrue(isVoiceCapable);
        // verify that TelephonyManager.isVoiceCapable() WAS called
        verify(mTelephonyManager, times(1)).isVoiceCapable();
    }

    @Test
    @SmallTest
    public void testDeviceIdAllZeros() throws Exception {
        replaceInstance(GsmCdmaPhone.class, "mImei", mPhoneUT, null);
        String[] respId = new String[]{"000000000000000", "00", "esn", "meid"};
        Message msg = mPhoneUT.obtainMessage(Phone.EVENT_GET_DEVICE_IDENTITY_DONE,
                new AsyncResult(null, respId, null));
        mPhoneUT.sendMessage(msg);
        processAllMessages();

        assertNull(mPhoneUT.getDeviceId());
        assertNull(mPhoneUT.getImei());
        assertEquals(Phone.IMEI_TYPE_UNKNOWN, mPhoneUT.getImeiType());
    }

    @Test
    @SmallTest
    public void testImeiInfoAllZeros() {
        ImeiInfo imeiInfo = new ImeiInfo();
        imeiInfo.imei = "000000000000000";
        imeiInfo.svn = "00";
        imeiInfo.type = ImeiInfo.ImeiType.PRIMARY;

        Message msg = mPhoneUT.obtainMessage(Phone.EVENT_GET_DEVICE_IMEI_DONE,
                new AsyncResult(null, imeiInfo, null));
        mPhoneUT.sendMessage(msg);
        processAllMessages();

        assertNull(mPhoneUT.getImei());
        assertEquals(Phone.IMEI_TYPE_UNKNOWN, mPhoneUT.getImeiType());
    }

    @Test
    @SmallTest
    public void testImeiValid() throws Exception {
        replaceInstance(GsmCdmaPhone.class, "mImei", mPhoneUT, null);
        String[] respId = new String[]{"123456789012345", "01", "esn", "meid"};
        Message msg = mPhoneUT.obtainMessage(Phone.EVENT_GET_DEVICE_IDENTITY_DONE,
                new AsyncResult(null, respId, null));
        mPhoneUT.sendMessage(msg);
        processAllMessages();

        assertEquals("123456789012345", mPhoneUT.getDeviceId());
        assertEquals("123456789012345", mPhoneUT.getImei());
    }

    @Test
    @SmallTest
    public void testSendDialerSpecialCode() {
        mPhoneUT.sendDialerSpecialCode("4636");

        ArgumentCaptor<Intent> intentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, times(2)).sendBroadcastAsUser(intentCaptor.capture(), eq(UserHandle.ALL));

        List<Intent> intents = intentCaptor.getAllValues();
        assertEquals(2, intents.size());

        Intent intent1 = intents.get(0);
        assertEquals(TelephonyIntents.SECRET_CODE_ACTION, intent1.getAction());
        assertEquals("android_secret_code://4636", intent1.getData().toString());
        assertTrue((intent1.getFlags() & Intent.FLAG_RECEIVER_FOREGROUND) != 0);

        Intent intent2 = intents.get(1);
        assertEquals(TelephonyManager.ACTION_SECRET_CODE, intent2.getAction());
        assertEquals("android_secret_code://4636", intent2.getData().toString());
        assertTrue((intent2.getFlags() & Intent.FLAG_RECEIVER_FOREGROUND) != 0);
    }

    @Test
    @SmallTest
    public void testHandleUssdRequestWithInCallMmiCode() throws Exception {
        replaceInstance(GsmCdmaPhone.class, "mCT", mPhoneUT, mCT);
        replaceInstance(Phone.class, "mImsPhone", mPhoneUT, null);

        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = mGsmCdmaCall;
        mCT.mRingingCall = mGsmCdmaCall;
        doReturn(GsmCdmaCall.State.INCOMING).when(mGsmCdmaCall).getState();

        android.os.ResultReceiver mockCallback = mock(android.os.ResultReceiver.class);
        boolean handled = mPhoneUT.handleUssdRequest("2", mockCallback);

        assertTrue(handled);
        // Verify we NEVER triggered GsmCdmaCallTracker.acceptCall
        verify(mCT, never()).acceptCall();
    }

    @Test
    @SmallTest
    public void testHandleUssdRequestNonMmi() throws Exception {
        mPhoneUT.setImsPhone(null);
        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = mGsmCdmaCall;
        mCT.mRingingCall = mGsmCdmaCall;
        doReturn(GsmCdmaCall.State.IDLE).when(mGsmCdmaCall).getState();

        android.os.ResultReceiver mockCallback = mock(android.os.ResultReceiver.class);
        boolean handled = mPhoneUT.handleUssdRequest("12345678", mockCallback);
        assertTrue(handled);
        // Verify it sent USSD_RETURN_FAILURE
        ArgumentCaptor<Bundle> bundleCaptor = ArgumentCaptor.forClass(Bundle.class);
        verify(mockCallback).send(eq(TelephonyManager.USSD_RETURN_FAILURE), bundleCaptor.capture());
        // Verify we didn't call dialGsm
        verify(mCT, never()).dialGsm(anyString(), any(PhoneInternalInterface.DialArgs.class));
    }

    @Test
    @SmallTest
    public void testHandleUssdRequestClir() throws Exception {
        mPhoneUT.setImsPhone(null);
        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = mGsmCdmaCall;
        mCT.mRingingCall = mGsmCdmaCall;
        doReturn(GsmCdmaCall.State.IDLE).when(mGsmCdmaCall).getState();

        android.os.ResultReceiver mockCallback = mock(android.os.ResultReceiver.class);
        // *31#12345678 is temporary mode CLIR
        boolean handled = mPhoneUT.handleUssdRequest("*31#12345678", mockCallback);
        assertTrue(handled);
        // Verify it sent USSD_RETURN_FAILURE
        ArgumentCaptor<Bundle> bundleCaptor = ArgumentCaptor.forClass(Bundle.class);
        verify(mockCallback).send(eq(TelephonyManager.USSD_RETURN_FAILURE), bundleCaptor.capture());
        // Verify we didn't call dialGsm
        verify(mCT, never()).dialGsm(anyString(), any(PhoneInternalInterface.DialArgs.class));
    }

    @Test
    public void testUpdateVoNrSettings_visibilityFalse_ignoresUserPreference() throws Exception {
        doReturn(true).when(mFeatureFlags).ignoreVonrUserPreferenceWhenToggleHidden();
        mPhoneUT.mCi = mMockCi;

        // SIM loaded
        doReturn(IccCardConstants.State.LOADED).when(mUiccProfile).getState();
        doReturn(mUiccProfile).when(mUiccController).getUiccProfileForPhone(anyInt());

        PersistableBundle bundle = mContextFixture.getCarrierConfigBundle();
        setIsCarrierConfigForIdentifiedCarrier(bundle, true);
        bundle.putBoolean(CarrierConfigManager.KEY_VONR_ENABLED_BOOL, true);
        bundle.putBoolean(CarrierConfigManager.KEY_VONR_SETTING_VISIBILITY_BOOL, false);
        bundle.putBoolean(CarrierConfigManager.KEY_VONR_ON_BY_DEFAULT_BOOL, true);
        addRadioCapabilities(new HashSet<>());

        SubscriptionInfoInternal si = new SubscriptionInfoInternal.Builder()
                .setId(1)
                .setNrAdvancedCallingEnabled(0)
                .build();
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(anyInt());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        // Verify that when KEY_VONR_SETTING_VISIBILITY_BOOL is false, user preference (0 / OFF)
        // is ignored and KEY_VONR_ON_BY_DEFAULT_BOOL (true) is used instead.
        verify(mMockCi, times(1)).setVoNrEnabled(eq(true), any(), any());

        // Test with KEY_VONR_ON_BY_DEFAULT_BOOL as false and user preference as ON (1)
        org.mockito.Mockito.clearInvocations(mMockCi);
        bundle.putBoolean(CarrierConfigManager.KEY_VONR_ON_BY_DEFAULT_BOOL, false);

        si = new SubscriptionInfoInternal.Builder()
                .setId(1)
                .setNrAdvancedCallingEnabled(1)
                .build();
        doReturn(si).when(mSubscriptionManagerService).getSubscriptionInfoInternal(anyInt());

        mPhoneUT.sendMessage(mPhoneUT.obtainMessage(Phone.EVENT_CARRIER_CONFIG_CHANGED));
        processAllMessages();

        // Verify that user preference (1 / ON) is ignored and KEY_VONR_ON_BY_DEFAULT_BOOL (false)
        // is used instead.
        verify(mMockCi, times(1)).setVoNrEnabled(eq(false), any(), any());
    }

    @Test
    @SmallTest
    public void testIsDialStringInCallMmiCode() {
        mPhoneUT.setImsPhone(null);
        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = mGsmCdmaCall;
        mCT.mRingingCall = mGsmCdmaCall;

        // Not in call
        doReturn(GsmCdmaCall.State.IDLE).when(mGsmCdmaCall).getState();
        assertFalse(mPhoneUT.isDialStringInCallMmiCode("0"));
        assertFalse(mPhoneUT.isDialStringInCallMmiCode("1"));
        assertFalse(mPhoneUT.isDialStringInCallMmiCode("2"));

        // In call
        doReturn(GsmCdmaCall.State.ACTIVE).when(mGsmCdmaCall).getState();

        assertTrue(mPhoneUT.isDialStringInCallMmiCode("0"));
        assertFalse(mPhoneUT.isDialStringInCallMmiCode("00"));

        assertTrue(mPhoneUT.isDialStringInCallMmiCode("1"));
        assertTrue(mPhoneUT.isDialStringInCallMmiCode("10"));
        assertFalse(mPhoneUT.isDialStringInCallMmiCode("100"));

        assertTrue(mPhoneUT.isDialStringInCallMmiCode("2"));
        assertTrue(mPhoneUT.isDialStringInCallMmiCode("20"));
        assertFalse(mPhoneUT.isDialStringInCallMmiCode("200"));

        assertTrue(mPhoneUT.isDialStringInCallMmiCode("3"));
        assertFalse(mPhoneUT.isDialStringInCallMmiCode("30"));

        assertTrue(mPhoneUT.isDialStringInCallMmiCode("4"));
        assertFalse(mPhoneUT.isDialStringInCallMmiCode("40"));

        assertTrue(mPhoneUT.isDialStringInCallMmiCode("5"));
        assertFalse(mPhoneUT.isDialStringInCallMmiCode("50"));

        assertFalse(mPhoneUT.isDialStringInCallMmiCode("123456"));
    }

    @Test
    @SmallTest
    public void testDialInternal_inCallMmiDuringEmergencyCall_ignoresMmi()
            throws Exception {
        doReturn(true).when(mFeatureFlags).ignoreIncallMmiForEmergency();
        doReturn(true).when(mTelecomManager).isInEmergencyCall();
        doReturn(true).when(mCT).isInEmergencyCall();

        mCT.mForegroundCall = mGsmCdmaCall;
        mCT.mBackgroundCall = mGsmCdmaCall;
        mCT.mRingingCall = mGsmCdmaCall;
        doReturn(GsmCdmaCall.State.ACTIVE).when(mGsmCdmaCall).getState();

        PhoneInternalInterface.DialArgs dialArgs = new PhoneInternalInterface.DialArgs.Builder()
                .setIsEmergency(false)
                .build();

        Connection connection = mPhoneUT.dial("1", dialArgs);

        assertNull(connection);
        verify(mCT, never()).dialGsm(anyString(), any(PhoneInternalInterface.DialArgs.class));
        verify(mCT, never()).acceptCall();
        verify(mCT, never()).hangup(any(GsmCdmaCall.class));
    }
}

