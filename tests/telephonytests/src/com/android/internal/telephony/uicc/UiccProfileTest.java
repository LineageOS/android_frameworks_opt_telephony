/*
 * Copyright 2017 The Android Open Source Project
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
package com.android.internal.telephony.uicc;

import static com.android.internal.telephony.TelephonyTestUtils.waitForMs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.isA;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.os.Handler;
import android.os.Message;
import android.os.PersistableBundle;
import android.telephony.CarrierConfigManager;
import android.telephony.SubscriptionInfo;
import android.telephony.TelephonyManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.ISub;
import com.android.internal.telephony.IccCardConstants.State;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.cat.CatService;
import com.android.internal.telephony.subscription.SubscriptionInfoInternal;
import com.android.internal.telephony.uicc.IccCardApplicationStatus.AppState;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;

import java.util.Map;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class UiccProfileTest extends TelephonyTest {
    private UiccProfile mUiccProfile;

    public UiccProfileTest() {
        super();
    }

    private IccIoResult mIccIoResult;
    private PersistableBundle mBundle;
    private CarrierConfigManager.CarrierConfigChangeListener mCarrierConfigChangeListener;

    private static final int UICCPROFILE_CARRIER_PRIVILEGE_LOADED_EVENT = 3;

    // Mocked classes
    private CatService mCAT;
    private IccCardStatus mIccCardStatus;
    private Handler mMockedHandler;
    private UiccCard mUiccCard;
    private SubscriptionInfo mSubscriptionInfo;
    private ISub mMockedIsub;
    private static final int TEST_CARRIER_ID = 1;

    private IccCardApplicationStatus composeUiccApplicationStatus(
            IccCardApplicationStatus.AppType appType,
            IccCardApplicationStatus.AppState appState, String aid) {
        IccCardApplicationStatus mIccCardAppStatus = new IccCardApplicationStatus();
        mIccCardAppStatus.aid = aid;
        mIccCardAppStatus.app_type = appType;
        mIccCardAppStatus.app_state = appState;
        mIccCardAppStatus.pin1 = mIccCardAppStatus.pin2 =
                IccCardStatus.PinState.PINSTATE_ENABLED_VERIFIED;
        return mIccCardAppStatus;
    }

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mCAT = mock(CatService.class);
        mIccCardStatus = mock(IccCardStatus.class);
        mMockedHandler = mock(Handler.class);
        mUiccCard = mock(UiccCard.class);
        mSubscriptionInfo = mock(SubscriptionInfo.class);
        mMockedIsub = mock(ISub.class);

        doReturn(mMockedIsub).when(mIBinder).queryLocalInterface(anyString());
        mServiceManagerMockedServices.put("isub", mIBinder);

        doReturn(1).when(mMockedIsub).getSubId(0);
        doReturn(1).when(mPhone).getSubId();
        /* initially there are no application available, but the array should not be empty. */
        IccCardApplicationStatus umtsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                IccCardApplicationStatus.AppState.APPSTATE_UNKNOWN, "0xA2");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{umtsApp};
        mIccCardStatus.mImsSubscriptionAppIndex =
                mIccCardStatus.mGsmUmtsSubscriptionAppIndex = -1;
        mIccIoResult = new IccIoResult(0x90, 0x00, IccUtils.hexStringToBytes("FF40"));
        mSimulatedCommands.setIccIoResultForApduLogicalChannel(mIccIoResult);
        mBundle = mContextFixture.getCarrierConfigBundle();
        when(mCarrierConfigManager.getConfigForSubId(anyInt(), any())).thenReturn(mBundle);

        // Capture CarrierConfigChangeListener to emulate the carrier config change notification
        ArgumentCaptor<CarrierConfigManager.CarrierConfigChangeListener> listenerArgumentCaptor =
                ArgumentCaptor.forClass(CarrierConfigManager.CarrierConfigChangeListener.class);
        mUiccProfile = new UiccProfile(mContext, mSimulatedCommands, mIccCardStatus,
                0 /* phoneId */, mUiccCard, new Object(), mFeatureFlags);
        verify(mCarrierConfigManager).registerCarrierConfigChangeListener(any(),
                listenerArgumentCaptor.capture());
        mCarrierConfigChangeListener = listenerArgumentCaptor.getAllValues().get(0);

        processAllMessages();
        logd("Create UiccProfile");

        replaceInstance(UiccProfile.class, "mCatService", mUiccProfile, mCAT);
    }

    @After
    public void tearDown() throws Exception {
        mUiccProfile = null;
        mIccIoResult = null;
        mBundle = null;
        super.tearDown();
    }

    @Test
    public void tesUiccProfileInfoSanity() {
        assertEquals(1, mUiccProfile.getNumApplications());
        assertNull(mUiccProfile.getUniversalPinState());
        assertNull(mUiccProfile.getOperatorBrandOverride());
        for (IccCardApplicationStatus.AppType mAppType :
                IccCardApplicationStatus.AppType.values()) {
            if (mAppType == IccCardApplicationStatus.AppType.APPTYPE_USIM) {
                assertTrue(mUiccProfile.isApplicationOnIcc(mAppType));
            } else {
                assertFalse(mUiccProfile.isApplicationOnIcc(mAppType));
            }
        }
    }

    @Test
    public void testSimRefreshResetRaceCondition() {
        doReturn(true).when(mFeatureFlags).fixInconsistentRefreshState();
        /* update app status and index */
        IccCardApplicationStatus umtsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA2");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{umtsApp};
        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = 0;
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();

        // Ensure initially LOADED or READY
        assertEquals(AppState.APPSTATE_READY, mUiccProfile.getApplication(
                UiccController.APP_FAM_3GPP).getState());

        // Simulate SIM_REFRESH (RESET) which clears applications
        logd("Simulate SIM_REFRESH RESET");
        mUiccProfile.resetAppWithAid(null, true);

        // Verify that current application and records references are cleared
        // synchronously (root fix)
        assertNull(mUiccProfile.getIccRecords());
        assertNull(mUiccProfile.getApplication(UiccController.APP_FAM_3GPP));

        // With references cleared, updateExternalState() will see
        // mUiccApplication as null and go to NOT_READY
        mUiccProfile.updateExternalState();
        processAllMessages();

        // Verify state is NOT_READY because applications are cleared and references are nulled
        assertEquals(State.NOT_READY, mUiccProfile.getState());
    }

    @Test
    public void testSimRefreshResetRaceConditionFlagDisabled() {
        doReturn(false).when(mFeatureFlags).fixInconsistentRefreshState();
        /* update app status and index */
        IccCardApplicationStatus umtsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA2");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{umtsApp};
        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = 0;
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();

        // Simulate SIM_REFRESH (RESET) which clears applications
        mUiccProfile.resetAppWithAid(null, true);

        // Verify that references are NOT cleared when flag is disabled
        // (old buggy behavior). Array is still cleared.
        assertNotNull(mUiccProfile.getIccRecords()); // Stale records still accessible!
        assertNull(mUiccProfile.getApplication(UiccController.APP_FAM_3GPP));

        // Before the fix (or with flag disabled), updateExternalState() would
        // broadcast LOADED because loop is skipped but mUiccApplication is stale
        mUiccProfile.updateExternalState();
        processAllMessages();

        // Verify state is LOADED (buggy behavior) because flag is disabled
        assertEquals(State.LOADED, mUiccProfile.getState());
    }

    @Test
    public void testParseAllowListMapFromString() {
        String allowList = "";
        Map<String, String> parsedMap = UiccProfile.parseToCertificateToPackageMap(allowList);
        assertTrue(parsedMap.isEmpty());

        allowList = "nokey;value;separation";
        parsedMap = UiccProfile.parseToCertificateToPackageMap(allowList);
        assertTrue(parsedMap.isEmpty());

        allowList = "KEY1:value1";
        parsedMap = UiccProfile.parseToCertificateToPackageMap(allowList);
        assertEquals("value1", parsedMap.get("KEY1"));

        allowList = "KEY1:value1;   KEY2:value2  ;KEY3:value3";
        parsedMap = UiccProfile.parseToCertificateToPackageMap(allowList);
        assertEquals("value1", parsedMap.get("KEY1"));
        assertEquals("value2", parsedMap.get("KEY2"));
        assertEquals("value3", parsedMap.get("KEY3"));
    }

    @Test
    public void testUpdateUiccProfileApplication() {
        /* update app status and index */
        IccCardApplicationStatus imsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_ISIM,
                IccCardApplicationStatus.AppState.APPSTATE_UNKNOWN, "0xA1");
        IccCardApplicationStatus umtsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                IccCardApplicationStatus.AppState.APPSTATE_UNKNOWN, "0xA2");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{imsApp, umtsApp};
        mIccCardStatus.mImsSubscriptionAppIndex = 0;
        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = 1;
        logd("Update UICC Profile Applications");
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();
        assertEquals(2, mUiccProfile.getNumApplications());
        assertTrue(mUiccProfile.isApplicationOnIcc(IccCardApplicationStatus.AppType.APPTYPE_ISIM));
        assertTrue(mUiccProfile.isApplicationOnIcc(IccCardApplicationStatus.AppType.APPTYPE_USIM));
    }

    @Test
    public void testUpdateUiccProfile() {
        int mChannelId = 1;
        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        mSimulatedCommands.setOpenChannelId(mChannelId);
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();

        assertTrue(mUiccProfile.areCarrierPrivilegeRulesLoaded());
        verify(mSimulatedCommandsVerifier, times(2)).iccOpenLogicalChannel(isA(String.class),
                anyInt(), isA(Message.class));
        verify(mSimulatedCommandsVerifier, times(2)).iccTransmitApduLogicalChannel(
                anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyString(),
                anyBoolean(), isA(Message.class)
        );
    }

    @Test
    public void testUpdateUiccProfilePinState() {
        mIccCardStatus.mUniversalPinState = IccCardStatus.PinState.PINSTATE_ENABLED_VERIFIED;
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        assertEquals(IccCardStatus.PinState.PINSTATE_ENABLED_VERIFIED,
                mUiccProfile.getUniversalPinState());
    }

    @Test
    public void testInitialCardState() {
        // after updateExternalState() is called, the state will not be UNKNOWN
        assertEquals(mUiccProfile.getState(), State.NOT_READY);
    }

    @Test
    public void testUpdateUiccProfileApplicationNotReady() {
        /* update app status and index */
        IccCardApplicationStatus imsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_ISIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA1");
        IccCardApplicationStatus umtsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                IccCardApplicationStatus.AppState.APPSTATE_UNKNOWN, "0xA2");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{imsApp, umtsApp};
        mIccCardStatus.mImsSubscriptionAppIndex = 0;
        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = 1;
        logd("Update UICC Profile Applications");
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();
        assertEquals(2, mUiccProfile.getNumApplications());
        mUiccProfile.mHandler.sendMessage(
                mUiccProfile.mHandler.obtainMessage(UiccProfile.EVENT_APP_READY));
        waitForMs(100);
        processAllMessages();
        assertEquals(mUiccProfile.getState(), State.NOT_READY);
    }

    @Test
    public void testUpdateUiccProfileApplicationAllReady() {
        /* update app status and index */
        IccCardApplicationStatus imsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_ISIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA1");
        IccCardApplicationStatus umtsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA2");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{imsApp, umtsApp};
        mIccCardStatus.mImsSubscriptionAppIndex = 0;
        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = 1;
        logd("Update UICC Profile Applications");
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();
        assertEquals(2, mUiccProfile.getNumApplications());
        mUiccProfile.mHandler.sendMessage(
                mUiccProfile.mHandler.obtainMessage(UiccProfile.EVENT_APP_READY));
        waitForMs(100);
        processAllMessages();
        // state is loaded as all records are loaded right away as SimulatedCommands returns
        // response for them right away. Ideally applications and records should be mocked.
        assertEquals(State.LOADED, mUiccProfile.getState());
    }

    @Test
    public void testUpdateUiccProfileApplicationAllSupportedAppsReady() {
        /* update app status and index */
        IccCardApplicationStatus umtsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA2");
        IccCardApplicationStatus imsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_ISIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA1");
        IccCardApplicationStatus unknownApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_UNKNOWN,
                IccCardApplicationStatus.AppState.APPSTATE_UNKNOWN, "0xA2");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{imsApp, umtsApp, unknownApp};
        mIccCardStatus.mImsSubscriptionAppIndex = 0;
        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = 1;
        logd("Update UICC Profile Applications");
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();
        assertEquals(3, mUiccProfile.getNumApplications());
        mUiccProfile.mHandler.sendMessage(
                mUiccProfile.mHandler.obtainMessage(UiccProfile.EVENT_APP_READY));
        waitForMs(100);
        processAllMessages();
        // state is loaded as all records are loaded right away as SimulatedCommands returns
        // response for them right away. Ideally applications and records should be mocked.
        assertEquals(State.LOADED, mUiccProfile.getState());
    }

    @Test
    public void testUpdateUiccProfileApplicationWithDuplicateApps() {
        /* update app status and index */
        IccCardApplicationStatus umtsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA2");
        IccCardApplicationStatus imsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_ISIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA1");
        IccCardApplicationStatus unknownApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_UNKNOWN,
                IccCardApplicationStatus.AppState.APPSTATE_UNKNOWN, "0xA2");
        IccCardApplicationStatus umtsAppDup = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                AppState.APPSTATE_DETECTED, "0xA2");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{imsApp, umtsApp, unknownApp,
                umtsAppDup};
        mIccCardStatus.mImsSubscriptionAppIndex = 0;
        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = 1;
        logd("Update UICC Profile Applications");
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();

        assertEquals(4, mUiccProfile.getNumApplications());

        mUiccProfile.mHandler.sendMessage(
                mUiccProfile.mHandler.obtainMessage(UiccProfile.EVENT_APP_READY));
        waitForMs(100);
        processAllMessages();
        // state is loaded as all records are loaded right away as SimulatedCommands returns
        // response for them right away. Ideally applications and records should be mocked.
        assertEquals(State.LOADED, mUiccProfile.getState());
    }

    @Test
    public void testUpdateUiccProfileApplicationWithDuplicateAppsInDifferentOrder() {
        /* update app status and index */
        IccCardApplicationStatus umtsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA2");
        IccCardApplicationStatus imsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_ISIM,
                IccCardApplicationStatus.AppState.APPSTATE_READY, "0xA1");
        IccCardApplicationStatus unknownApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_UNKNOWN,
                IccCardApplicationStatus.AppState.APPSTATE_UNKNOWN, "0xA2");
        IccCardApplicationStatus umtsAppDup = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                AppState.APPSTATE_DETECTED, "0xA2");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{umtsAppDup, imsApp, umtsApp,
                unknownApp};
        mIccCardStatus.mImsSubscriptionAppIndex = 0;
        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = 2;
        logd("Update UICC Profile Applications");
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();

        assertEquals(4, mUiccProfile.getNumApplications());

        mUiccProfile.mHandler.sendMessage(
                mUiccProfile.mHandler.obtainMessage(UiccProfile.EVENT_APP_READY));
        waitForMs(100);
        processAllMessages();
        // state is loaded as all records are loaded right away as SimulatedCommands returns
        // response for them right away. Ideally applications and records should be mocked.
        assertEquals(State.LOADED, mUiccProfile.getState());
    }

    @Test
    public void testUpdateUiccProfileApplicationNoApplication() {
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{};
        mIccCardStatus.mImsSubscriptionAppIndex = -1;
        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = -1;
        logd("Update UICC Profile Applications");
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();

        assertEquals(0, mUiccProfile.getNumApplications());

        mUiccProfile.mHandler.sendMessage(
                mUiccProfile.mHandler.obtainMessage(UiccProfile.EVENT_APP_READY));
        waitForMs(100);
        processAllMessages();
        // state is loaded since there is no applications.
        assertEquals(State.NOT_READY, mUiccProfile.getState());
    }

    @Test
    public void testUpdateUiccProfileApplicationNoSupportApplication() {
        IccCardApplicationStatus unknownApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_UNKNOWN,
                IccCardApplicationStatus.AppState.APPSTATE_UNKNOWN, "");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{unknownApp};
        mIccCardStatus.mImsSubscriptionAppIndex = -1;
        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = -1;
        logd("Update UICC Profile Applications");
        mUiccProfile.update(mContext, mSimulatedCommands, mIccCardStatus);
        processAllMessages();

        assertEquals(1, mUiccProfile.getNumApplications());

        mUiccProfile.mHandler.sendMessage(
                mUiccProfile.mHandler.obtainMessage(UiccProfile.EVENT_APP_READY));
        waitForMs(100);
        processAllMessages();
        // state is loaded since there is no applications.
        assertEquals(State.NOT_READY, mUiccProfile.getState());
    }

    @Test
    public void testUpdateExternalState() {
        // IO_ERROR
        doReturn(IccCardStatus.CardState.CARDSTATE_ERROR).when(mUiccCard).getCardState();
        mUiccProfile.updateExternalState();
        assertEquals(State.CARD_IO_ERROR, mUiccProfile.getState());

        // RESTRICTED
        doReturn(IccCardStatus.CardState.CARDSTATE_RESTRICTED).when(mUiccCard).getCardState();
        mUiccProfile.updateExternalState();
        assertEquals(State.CARD_RESTRICTED, mUiccProfile.getState());

        // CARD PRESENT; no mUiccApplication - state should be NOT_READY
        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mUiccCard).getCardState();
        mUiccProfile.updateExternalState();
        assertEquals(State.NOT_READY, mUiccProfile.getState());

        // set mUiccApplication
        testUpdateUiccProfileApplicationAllReady();
        mUiccProfile.updateExternalState();
        assertEquals(State.LOADED, mUiccProfile.getState());
    }

    @Test
    public void testCarrierConfigHandling() {
        testUpdateUiccProfileApplication();

        // Fake carrier name
        String fakeCarrierName = "fakeCarrierName";
        PersistableBundle carrierConfigBundle = mContextFixture.getCarrierConfigBundle();
        carrierConfigBundle.putBoolean(CarrierConfigManager.KEY_CARRIER_NAME_OVERRIDE_BOOL, true);
        carrierConfigBundle.putString(CarrierConfigManager.KEY_CARRIER_NAME_STRING,
                fakeCarrierName);

        // send carrier config change
        mCarrierConfigChangeListener.onCarrierConfigChanged(mPhone.getPhoneId(), mPhone.getSubId(),
                TEST_CARRIER_ID, TEST_CARRIER_ID);
        processAllMessages();

        // verify that setSimOperatorNameForPhone() is called with fakeCarrierName
        ArgumentCaptor<String> stringArgumentCaptor = ArgumentCaptor.forClass(String.class);
        verify(mTelephonyManager, atLeast(1)).setSimOperatorNameForPhone(anyInt(),
                stringArgumentCaptor.capture());
        boolean carrierFound = false;
        for (String carrierName : stringArgumentCaptor.getAllValues()) {
            if (fakeCarrierName.equals(carrierName)) {
                carrierFound = true;
                break;
            }
        }
        assertTrue(carrierFound);
    }

    @Test
    public void testCarrierConfigHandlingForInvalidSlotIndex() {
        testUpdateUiccProfileApplication();

        // Fake carrier name
        String fakeCarrierName = "fakeCarrierName";
        PersistableBundle carrierConfigBundle = mContextFixture.getCarrierConfigBundle();
        carrierConfigBundle.putBoolean(CarrierConfigManager.KEY_CARRIER_NAME_OVERRIDE_BOOL, true);
        carrierConfigBundle.putString(CarrierConfigManager.KEY_CARRIER_NAME_STRING,
                fakeCarrierName);

        // send carrier config change with invalid slot index
        mCarrierConfigChangeListener.onCarrierConfigChanged(10, mPhone.getSubId(),
                TEST_CARRIER_ID, TEST_CARRIER_ID);
        processAllMessages();

        // verify that setSimOperatorNameForPhone() is NOT called with fakeCarrierName
        ArgumentCaptor<String> stringArgumentCaptor = ArgumentCaptor.forClass(String.class);
        verify(mTelephonyManager, atLeast(1)).setSimOperatorNameForPhone(anyInt(),
                stringArgumentCaptor.capture());
        boolean carrierFound = false;
        for (String carrierName : stringArgumentCaptor.getAllValues()) {
            if (fakeCarrierName.equals(carrierName)) {
                carrierFound = true;
                break;
            }
        }
        // As we are sending invalid slot index it fails to set the carrierName
        assertFalse(carrierFound);
    }

    @Test
    public void testSetOperatorBrandOverride() {
        testUpdateUiccProfileApplication();
        String fakeIccId = "1234567";
        String fakeBrand = "operator";

        mUiccProfile.getApplicationIndex(0).getIccRecords().mIccId = fakeIccId;

        doReturn(new SubscriptionInfoInternal.Builder().setSimSlotIndex(0).setId(1)
                .setIccId("98765").build()).when(mSubscriptionManagerService)
                .getSubscriptionInfoInternal(anyInt());
        mUiccProfile.setOperatorBrandOverride(fakeBrand);
        String brandInSharedPreference = mContext.getSharedPreferences("file name", 0)
                .getString("operator_branding_" + fakeIccId, null);
        assertNotEquals(fakeBrand, brandInSharedPreference);

        doReturn(new SubscriptionInfoInternal.Builder().setSimSlotIndex(0).setId(1)
                .setIccId(fakeIccId).build()).when(mSubscriptionManagerService)
                .getSubscriptionInfoInternal(anyInt());
        mUiccProfile.setOperatorBrandOverride(fakeBrand);
        brandInSharedPreference = mContext.getSharedPreferences("file name", 0)
                .getString("operator_branding_" + fakeIccId, null);
        assertEquals(fakeBrand, brandInSharedPreference);
    }

    @Test
    public void testSetOperatorBrandOverrideIccNotMatch() {
        testUpdateUiccProfileApplication();
        String fakeIccId1 = "1234567";
        String fakeIccId2 = "7654321";
        String fakeBrand = "operator";

        mUiccProfile.getApplicationIndex(0).getIccRecords().mIccId = fakeIccId1;
        doReturn(fakeIccId2).when(mSubscriptionInfo).getIccId();

        mUiccProfile.setOperatorBrandOverride(fakeBrand);
        String brandInSharedPreference = mContext.getSharedPreferences("file name", 0)
                .getString("operator_branding_" + fakeIccId1, null);
        assertNull(brandInSharedPreference);
        brandInSharedPreference = mContext.getSharedPreferences("file name", 0)
                .getString("operator_branding_" + fakeIccId2, null);
        assertNull(brandInSharedPreference);
    }

    @Test
    public void testIsEmptyProfile() {
        testUpdateUiccProfileApplication();
        assertFalse(mUiccProfile.isEmptyProfile());

        // Manually resetting app shouldn't indicate we are on empty profile.
        mUiccProfile.resetAppWithAid("", true);
        assertFalse(mUiccProfile.isEmptyProfile());

        // If we update there's no application, then we are on empty profile.
        testUpdateUiccProfileApplicationNoApplication();
        assertTrue(mUiccProfile.isEmptyProfile());
    }

    @Test
    public void testCarrierConfigHandlingForInvalidCarrierId() {
        testUpdateUiccProfileApplication();
        String fakeCarrierName = "Private Network";
        PersistableBundle carrierConfigBundle = mContextFixture.getCarrierConfigBundle();
        carrierConfigBundle.putBoolean(CarrierConfigManager.KEY_CARRIER_NAME_OVERRIDE_BOOL, true);
        carrierConfigBundle.putString(CarrierConfigManager.KEY_CARRIER_NAME_STRING,
                fakeCarrierName);

        // send carrier config change with carrierId = -1
        mCarrierConfigChangeListener.onCarrierConfigChanged(mPhone.getPhoneId(), mPhone.getSubId(),
                TelephonyManager.UNKNOWN_CARRIER_ID, TelephonyManager.UNKNOWN_CARRIER_ID);
        processAllMessages();

        // verify that setSimOperatorNameForPhone() is called with carrierNameOverride
        ArgumentCaptor<String> stringArgumentCaptor = ArgumentCaptor.forClass(String.class);
        verify(mTelephonyManager, atLeast(1)).setSimOperatorNameForPhone(anyInt(),
                stringArgumentCaptor.capture());
        boolean carrierFound = stringArgumentCaptor.getAllValues().stream()
                .anyMatch(carrierName -> fakeCarrierName.equals(carrierName));
        // As we are sending invalid slot index it fails to set the carrierName
        assertTrue(carrierFound);
    }

    @Test
    public void testUpdateExternalStateWithMepIsolation() throws Exception {
        // Enable the feature flag
        when(mFeatureFlags.refactorUiccProfileToUseCorrectCardState()).thenReturn(true);

        // Mock UiccPort for phone 0
        UiccPort mockedPort = mock(UiccPort.class);
        doReturn(mockedPort).when(mUiccCard).getUiccPortForPhone(0);

        // Scenario 1: Port state is RESTRICTED, Card state is PRESENT
        // This ensures the port state is preferred over card state.
        doReturn(IccCardStatus.CardState.CARDSTATE_RESTRICTED).when(mockedPort).getCardState();
        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mUiccCard).getCardState();

        mUiccProfile.updateExternalState();

        // Verify state is RESTRICTED (isolated to the port)
        assertEquals(State.CARD_RESTRICTED, mUiccProfile.getState());

        // Scenario 2: Port state is PRESENT, Card state is RESTRICTED
        // This simulates MEP where another port is restricted, but THIS port is not.
        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mockedPort).getCardState();
        doReturn(IccCardStatus.CardState.CARDSTATE_RESTRICTED).when(mUiccCard).getCardState();

        // Mock UiccApplication as READY
        UiccCardApplication mockedApp = mock(UiccCardApplication.class);
        doReturn(AppState.APPSTATE_READY).when(mockedApp).getState();
        doReturn(IccCardStatus.PinState.PINSTATE_ENABLED_VERIFIED).when(mockedApp).getPin1State();
        doReturn(true).when(mockedApp).isReady();
        doReturn(false).when(mockedApp).isAppIgnored();

        IccRecords mockedRecords = mock(IccRecords.class);
        doReturn(mockedRecords).when(mockedApp).getIccRecords();
        doReturn(false).when(mockedRecords).getRecordsLoaded();

        UiccCarrierPrivilegeRules mockedRules = mock(UiccCarrierPrivilegeRules.class);
        doReturn(false).when(mockedRules).areCarrierPriviligeRulesLoaded();
        replaceInstance(UiccProfile.class, "mCarrierPrivilegeRules", mUiccProfile, mockedRules);

        replaceInstance(UiccProfile.class, "mUiccApplication", mUiccProfile, mockedApp);
        UiccCardApplication[] mockedApps = new UiccCardApplication[]{mockedApp};
        replaceInstance(UiccProfile.class, "mUiccApplications", mUiccProfile, mockedApps);

        mUiccProfile.updateExternalState();

        // Verify state is NOT restricted (isolation successful)
        assertNotEquals(State.CARD_RESTRICTED, mUiccProfile.getState());
        assertEquals(State.READY, mUiccProfile.getState());

        // Scenario 3: getUiccPortForPhone returns null
        doReturn(null).when(mUiccCard).getUiccPortForPhone(0);
        mUiccProfile.updateExternalState();
        // Fallback to ABSENT, should not crash and should maintain state based on apps
        assertEquals(State.READY, mUiccProfile.getState());
    }

    @Test
    public void testUpdateExternalStateWithoutMepIsolation() {
        // Disable the feature flag
        when(mFeatureFlags.refactorUiccProfileToUseCorrectCardState()).thenReturn(false);

        // Mock UiccPort for phone 0
        UiccPort mockedPort = mock(UiccPort.class);
        doReturn(mockedPort).when(mUiccCard).getUiccPortForPhone(0);

        // Scenario: Port state is PRESENT, Card state is RESTRICTED
        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mockedPort).getCardState();
        doReturn(IccCardStatus.CardState.CARDSTATE_RESTRICTED).when(mUiccCard).getCardState();

        mUiccProfile.updateExternalState();

        // Verify state IS restricted (old behavior: leakage occurs)
        assertEquals(State.CARD_RESTRICTED, mUiccProfile.getState());
    }

    @Test
    public void testHasIccCardWithMepIsolation() {
        // Enable the feature flag
        when(mFeatureFlags.refactorUiccProfileToUseCorrectCardState()).thenReturn(true);

        // Mock UiccPort for phone 0
        UiccPort mockedPort = mock(UiccPort.class);
        doReturn(mockedPort).when(mUiccCard).getUiccPortForPhone(0);

        // Scenario 1: Port is present
        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mockedPort).getCardState();
        assertTrue(mUiccProfile.hasIccCard());

        // Scenario 2: Port is absent, but Card is present
        // hasIccCard should reflect the PORT state (absent)
        doReturn(IccCardStatus.CardState.CARDSTATE_ABSENT).when(mockedPort).getCardState();
        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mUiccCard).getCardState();
        assertFalse(mUiccProfile.hasIccCard());

        // Scenario 3: getUiccPortForPhone returns null
        doReturn(null).when(mUiccCard).getUiccPortForPhone(0);
        assertFalse(mUiccProfile.hasIccCard());
    }

    @Test
    public void testHasIccCardWithoutMepIsolation() {
        // Disable the feature flag
        when(mFeatureFlags.refactorUiccProfileToUseCorrectCardState()).thenReturn(false);

        // Scenario: Port is absent, but Card is present
        // hasIccCard should reflect the CARD state (present)
        doReturn(null).when(mUiccCard).getUiccPortForPhone(0);
        doReturn(IccCardStatus.CardState.CARDSTATE_PRESENT).when(mUiccCard).getCardState();
        assertTrue(mUiccProfile.hasIccCard());
    }

    @Test
    public void testUiccProfileDelegates() throws Exception {
        // Mock UiccCardApplication and IccRecords
        UiccCardApplication mockedApp = mock(UiccCardApplication.class);
        IccRecords mockedRecords = mock(IccRecords.class);

        // Inject mocks
        replaceInstance(UiccProfile.class, "mUiccApplication", mUiccProfile, mockedApp);
        replaceInstance(UiccProfile.class, "mIccRecords", mUiccProfile, mockedRecords);

        // Test getIccRecordsLoaded
        doReturn(true).when(mockedRecords).getRecordsLoaded();
        assertTrue(mUiccProfile.getIccRecordsLoaded());
        doReturn(false).when(mockedRecords).getRecordsLoaded();
        assertFalse(mUiccProfile.getIccRecordsLoaded());

        // Test getIccLockEnabled
        doReturn(true).when(mockedApp).getIccLockEnabled();
        assertTrue(mUiccProfile.getIccLockEnabled());
        doReturn(false).when(mockedApp).getIccLockEnabled();
        assertFalse(mUiccProfile.getIccLockEnabled());

        // Test getIccFdnEnabled
        doReturn(true).when(mockedApp).getIccFdnEnabled();
        assertTrue(mUiccProfile.getIccFdnEnabled());
        doReturn(false).when(mockedApp).getIccFdnEnabled();
        assertFalse(mUiccProfile.getIccFdnEnabled());

        // Test getIccFdnAvailable
        doReturn(true).when(mockedApp).getIccFdnAvailable();
        assertTrue(mUiccProfile.getIccFdnAvailable());
        doReturn(false).when(mockedApp).getIccFdnAvailable();
        assertFalse(mUiccProfile.getIccFdnAvailable());

        // Test getIccPin2Blocked
        doReturn(true).when(mockedApp).getIccPin2Blocked();
        assertTrue(mUiccProfile.getIccPin2Blocked());
        doReturn(false).when(mockedApp).getIccPin2Blocked();
        assertFalse(mUiccProfile.getIccPin2Blocked());

        // Test getIccPuk2Blocked
        doReturn(true).when(mockedApp).getIccPuk2Blocked();
        assertTrue(mUiccProfile.getIccPuk2Blocked());
        doReturn(false).when(mockedApp).getIccPuk2Blocked();
        assertFalse(mUiccProfile.getIccPuk2Blocked());

        // Test null app behavior
        replaceInstance(UiccProfile.class, "mUiccApplication", mUiccProfile, null);
        assertFalse(mUiccProfile.getIccLockEnabled());
        assertFalse(mUiccProfile.getIccFdnEnabled());
        assertFalse(mUiccProfile.getIccFdnAvailable());
        assertFalse(mUiccProfile.getIccPin2Blocked());
        assertFalse(mUiccProfile.getIccPuk2Blocked());

        // Test null records behavior
        replaceInstance(UiccProfile.class, "mIccRecords", mUiccProfile, null);
        assertFalse(mUiccProfile.getIccRecordsLoaded());
    }
}
