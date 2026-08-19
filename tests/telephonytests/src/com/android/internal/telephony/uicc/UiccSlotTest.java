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
package com.android.internal.telephony.uicc;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.platform.test.annotations.EnableFlags;
import android.telephony.TelephonyManager;

import androidx.test.filters.SmallTest;

import com.android.internal.telephony.CommandsInterface;
import com.android.internal.telephony.flags.Flags;
import com.android.internal.telephony.IccCardConstants;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.uicc.IccCardStatus.CardState;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;

public class UiccSlotTest extends TelephonyTest {
    private UiccSlotTestHandlerThread mTestHandlerThread;
    private Handler mTestHandler;

    // Mocked classes
    private IccCardStatus mIccCardStatus;

    private static final int UICCCARD_ABSENT = 1;
    private static final int UICCCARD_UPDATE_CARD_STATE_EVENT = 2;

    private class UiccSlotTestHandlerThread extends HandlerThread {
        private UiccSlotTestHandlerThread(String name) {
            super(name);
        }

        @Override
        public void onLooperPrepared() {
            mUiccSlot = new UiccSlot(mContext, true /* isActive */, mFeatureFlags);
            mTestHandler = new Handler(mTestHandlerThread.getLooper()) {
                @Override
                public void handleMessage(Message msg) {
                    switch (msg.what) {
                        case UICCCARD_UPDATE_CARD_STATE_EVENT:
                            mUiccSlot.update(mSimulatedCommands, mIccCardStatus, 0 /* phoneId */,
                                    0 /* slotIndex */);
                            setReady(true);
                            break;
                        default:
                            logd("Unknown Event " + msg.what);
                            break;
                    }
                }
            };
            setReady(true);
        }
    }

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mIccCardStatus = mock(IccCardStatus.class);
        mContextFixture.putBooleanResource(com.android.internal.R.bool.config_hotswapCapable, true);
        /* initially there are no application available */
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{};
        mIccCardStatus.mCdmaSubscriptionAppIndex =
                mIccCardStatus.mImsSubscriptionAppIndex =
                        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = -1;
        mIccCardStatus.mSlotPortMapping = new IccSlotPortMapping();
        /* starting the Handler Thread */
        mTestHandlerThread = new UiccSlotTestHandlerThread(getClass().getSimpleName());
        mTestHandlerThread.start();

        waitUntilReady();
    }

    @After
    public void tearDown() throws Exception {
        mTestHandlerThread.quit();
        mTestHandlerThread.join();
        mTestHandlerThread = null;
        mTestHandler.removeCallbacksAndMessages(null);
        mTestHandler = null;
        mUiccSlot.dispose();
        mUiccSlot = null;
        super.tearDown();
    }

    @Test
    @SmallTest
    public void testUpdateInactiveSlotStatus() {
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo = new IccSimPortInfo();
        simPortInfo.mPortActive = false;
        simPortInfo.mLogicalSlotIndex = 0;
        simPortInfo.mIccId = "fake-iccid";
        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;

        // initial state
        assertTrue(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());

        // update slot to inactive
        mUiccSlot.update(null, iss, 0 /* slotIndex */);

        // assert on updated values
        assertFalse(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());
    }

    @Test
    @SmallTest
    public void testUpdateActiveSlotStatus() {
        // initial state
        assertTrue(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());

        mSimulatedCommands.setRadioPower(true, null);
        int phoneId = 0;
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo = new IccSimPortInfo();
        simPortInfo.mPortActive = true;
        simPortInfo.mLogicalSlotIndex = phoneId;
        simPortInfo.mIccId = "fake-iccid";
        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_ABSENT;

        // update slot to inactive
        mUiccSlot.update(new CommandsInterface[] {mSimulatedCommands}, iss, 0 /* slotIndex */);

        // assert on updated values
        assertTrue(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());
        verify(mUiccController).updateSimState(phoneId, IccCardConstants.State.ABSENT, null);
    }

    @Test
    @SmallTest
    public void testUpdateSlotStatusEuiccIsSupported() {
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo = new IccSimPortInfo();
        simPortInfo.mPortActive = false;
        simPortInfo.mLogicalSlotIndex = 0;
        simPortInfo.mIccId = "fake-iccid";
        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        iss.atr = "3F979580BFFE8210428031A073BE211797";

        // initial state
        assertTrue(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());

        // update slot to inactive
        mUiccSlot.update(null, iss, 0 /* slotIndex */);
        // assert on updated values
        assertFalse(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());

        iss.mSimPortInfos[0].mPortActive = true;

        // update slot to active
        mUiccSlot.update(new CommandsInterface[] {mSimulatedCommands}, iss, 0 /* slotIndex */);

        // assert on updated values
        assertTrue(mUiccSlot.isActive());
        assertTrue(mUiccSlot.isEuicc());
    }

    @Test
    @SmallTest
    public void testUpdateSlotStatusEuiccIsNotSupported() {
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo = new IccSimPortInfo();
        simPortInfo.mPortActive = false;
        simPortInfo.mLogicalSlotIndex = 0;
        simPortInfo.mIccId = "fake-iccid";
        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        iss.atr = "3F979580BFFE8110428031A073BE211797";

        // initial state
        assertTrue(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());

        // update slot to inactive
        mUiccSlot.update(null, iss, 0 /* slotIndex */);

        // assert on updated values
        assertFalse(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());

        iss.mSimPortInfos[0].mPortActive = true;

        // update slot to active
        mUiccSlot.update(new CommandsInterface[] {mSimulatedCommands}, iss, 0 /* slotIndex */);

        // assert on updated values
        assertTrue(mUiccSlot.isActive());
        assertFalse(mUiccSlot.isEuicc());
    }

    @Test
    @SmallTest
    public void testUpdateSlotStatusVoltageClassA() {
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo = new IccSimPortInfo();
        simPortInfo.mPortActive = false;
        simPortInfo.mLogicalSlotIndex = 0;
        simPortInfo.mIccId = "fake-iccid";
        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        iss.atr = "3b9795801F018031A073BE211500";

        // initial state
        assertTrue(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());

        // update slot to inactive
        mUiccSlot.update(null, iss, 0 /* slotIndex */);

        // assert on updated values
        assertFalse(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());

        iss.mSimPortInfos[0].mPortActive = true;

        // update slot to active
        mUiccSlot.update(new CommandsInterface[] {mSimulatedCommands}, iss, 0 /* slotIndex */);

        // assert on updated values
        assertTrue(mUiccSlot.isActive());
        assertEquals(UiccSlot.VOLTAGE_CLASS_A, mUiccSlot.getMinimumVoltageClass());
    }

    @Test
    @SmallTest
    public void testUpdateSlotStatusVoltageClassANoTa() {
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo = new IccSimPortInfo();
        simPortInfo.mPortActive = false;
        simPortInfo.mLogicalSlotIndex = 0;
        simPortInfo.mIccId = "fake-iccid";
        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        iss.atr = "3b9795800F048031A073BE2115";

        // initial state
        assertTrue(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());

        // update slot to inactive
        mUiccSlot.update(null, iss, 0 /* slotIndex */);

        // assert on updated values
        assertFalse(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());

        iss.mSimPortInfos[0].mPortActive = true;

        // update slot to active
        mUiccSlot.update(new CommandsInterface[] {mSimulatedCommands}, iss, 0 /* slotIndex */);

        // assert on updated values
        assertTrue(mUiccSlot.isActive());
        assertEquals(UiccSlot.VOLTAGE_CLASS_A, mUiccSlot.getMinimumVoltageClass());
    }

    @Test
    @SmallTest
    public void testUpdateSlotStatusVoltageClassB() {
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo = new IccSimPortInfo();
        simPortInfo.mPortActive = false;
        simPortInfo.mLogicalSlotIndex = 0;
        simPortInfo.mIccId = "fake-iccid";
        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        iss.atr = "3b9795801F428031A073BE211500";

        // initial state
        assertTrue(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());

        // update slot to inactive
        mUiccSlot.update(null, iss, 0 /* slotIndex */);

        // assert on updated values
        assertFalse(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());

        iss.mSimPortInfos[0].mPortActive = true;

        // update slot to active
        mUiccSlot.update(new CommandsInterface[] {mSimulatedCommands}, iss, 0 /* slotIndex */);

        // assert on updated values
        assertTrue(mUiccSlot.isActive());
        assertEquals(UiccSlot.VOLTAGE_CLASS_B, mUiccSlot.getMinimumVoltageClass());
    }

    @Test
    @SmallTest
    public void testUpdateSlotStatusVoltageClassC() {
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo = new IccSimPortInfo();
        simPortInfo.mPortActive = false;
        simPortInfo.mLogicalSlotIndex = 0;
        simPortInfo.mIccId = "fake-iccid";
        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        iss.atr = "3b9795801F048031A073BE211500";

        // initial state
        assertTrue(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());

        // update slot to inactive
        mUiccSlot.update(null, iss, 0 /* slotIndex */);

        // assert on updated values
        assertFalse(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());

        iss.mSimPortInfos[0].mPortActive = true;

        // update slot to active
        mUiccSlot.update(new CommandsInterface[] {mSimulatedCommands}, iss, 0 /* slotIndex */);

        // assert on updated values
        assertTrue(mUiccSlot.isActive());
        assertEquals(UiccSlot.VOLTAGE_CLASS_C, mUiccSlot.getMinimumVoltageClass());
    }

    @Test
    @SmallTest
    public void testUpdateAbsentState() {
        int phoneId = 0;
        int slotIndex = 0;
        // Make sure when received CARDSTATE_ABSENT state in the first time,
        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_ABSENT;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, phoneId, slotIndex);
        verify(mUiccController).updateSimState(phoneId, IccCardConstants.State.ABSENT, null);
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());
        assertNull(mUiccSlot.getUiccCard());
    }

    @Test
    @SmallTest
    public void testUpdateAbsentStateInactiveSlotStatus() {
        IccSlotStatus activeIss = new IccSlotStatus();
        IccSimPortInfo activePortInfo = new IccSimPortInfo();
        activePortInfo.mPortActive = true;
        activePortInfo.mLogicalSlotIndex = 0;
        activePortInfo.mIccId = "fake-iccid";
        activeIss.mSimPortInfos = new IccSimPortInfo[] {activePortInfo};
        activeIss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        IccSlotStatus inactiveIss = new IccSlotStatus();
        IccSimPortInfo inactivePortInfo = new IccSimPortInfo();
        inactivePortInfo.mPortActive = false;
        inactivePortInfo.mLogicalSlotIndex = 0;
        inactivePortInfo.mIccId = "fake-iccid";
        inactiveIss.mSimPortInfos = new IccSimPortInfo[] {inactivePortInfo};
        inactiveIss.cardState = IccCardStatus.CardState.CARDSTATE_ABSENT;

        // update slot to inactive with absent card
        mUiccSlot.update(null, activeIss, 0 /* slotIndex */);
        mUiccSlot.update(null, inactiveIss, 0 /* slotIndex */);

        // assert on updated values
        assertFalse(mUiccSlot.isActive());
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());

        // assert that we tried to update subscriptions
        verify(mUiccController).updateSimStateForInactivePort(
                activeIss.mSimPortInfos[0].mLogicalSlotIndex,
                inactiveIss.mSimPortInfos[0].mIccId);
    }

    @Test
    @SmallTest
    public void testUiccSlotCreateAndDispose() {
        int phoneId = 0;
        int slotIndex = 0;
        // Simulate when SIM is added, UiccCard and UiccProfile should be created.
        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        mIccCardStatus.mSlotPortMapping.mPhysicalSlotIndex = slotIndex;
        mIccCardStatus.mSlotPortMapping.mPortIndex = 0;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, phoneId, slotIndex);
        verify(mTelephonyComponentFactory).makeUiccProfile(
                any(), eq(mSimulatedCommands), eq(mIccCardStatus), anyInt(), any(),
                any(), any());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());
        assertNotNull(mUiccSlot.getUiccCard());

        // Simulate when SIM is removed
        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_ABSENT;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, phoneId, slotIndex);
        verify(mUiccController).updateSimState(phoneId, IccCardConstants.State.ABSENT, null);
        verify(mUiccProfile).dispose();
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());
        assertNull(mUiccSlot.getUiccCard());
    }

    @Test
    @SmallTest
    public void testUiccSlotBroadcastAbsent() {
        int phoneId = 0;
        int slotIndex = 0;
        // Simulate when SIM is added, UiccCard and UiccProfile should be created.
        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, phoneId, slotIndex);
        verify(mTelephonyComponentFactory).makeUiccProfile(
                any(), eq(mSimulatedCommands), eq(mIccCardStatus), anyInt(), any(),
                any(), any());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());
        assertNotNull(mUiccSlot.getUiccCard());

        // radio state unavailable
        mUiccSlot.onRadioStateUnavailable(phoneId);

        verify(mUiccController).updateSimState(phoneId, IccCardConstants.State.UNKNOWN, null);
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());
        assertNull(mUiccSlot.getUiccCard());

        // SIM removed while radio is unavailable, and then radio state on triggers update()
        mIccCardStatus.mCardState = CardState.CARDSTATE_ABSENT;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, phoneId, slotIndex);

        verify(mUiccController).updateSimState(phoneId, IccCardConstants.State.ABSENT, null);
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());
        assertNull(mUiccSlot.getUiccCard());
    }

    @Test
    public void testNotRemovable() throws InterruptedException {
        int phoneId = 0;
        int slotIndex = 0;

        // mock the resource overlay which declares the euicc slots
        mContextFixture.putIntArrayResource(com.android.internal.R.array.non_removable_euicc_slots,
                new int[]{0, 1});

        // Simulate when SIM is added, UiccCard and UiccProfile should be created.
        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, phoneId, slotIndex);

        assertFalse("EuiccCard should not be removable", mUiccSlot.isRemovable());
    }

    @Test
    public void testIsRemovable() throws InterruptedException {
        int phoneId = 0;
        int slotIndex = 0;

        // mock the resource overlay which declares the euicc slots
        mContextFixture.putIntArrayResource(com.android.internal.R.array.non_removable_euicc_slots,
                new int[]{1});

        // Simulate when SIM is added, UiccCard and UiccProfile should be created.
        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, phoneId, slotIndex);

        assertTrue("EuiccCard should be removable", mUiccSlot.isRemovable());
    }

    @Test
    @SmallTest
    public void testMultipleEnabledProfilesData() {
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo1 = new IccSimPortInfo();
        simPortInfo1.mPortActive = false;
        simPortInfo1.mLogicalSlotIndex = -1;
        simPortInfo1.mIccId = "fake-iccid";

        IccSimPortInfo simPortInfo2 = new IccSimPortInfo();
        simPortInfo2.mPortActive = true;
        simPortInfo2.mLogicalSlotIndex = 0;
        simPortInfo2.mIccId = "fake-iccid";

        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo1, simPortInfo2};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        iss.atr = "3B9F97C00AB1FE453FC6838031E073FE211F65D002341569810F21";
        iss.setMultipleEnabledProfilesMode(3);


        // initial state
        assertEquals(IccCardStatus.CardState.CARDSTATE_ABSENT, mUiccSlot.getCardState());
        assertEquals(IccSlotStatus.MultipleEnabledProfilesMode.NONE,
                mUiccSlot.getSupportedMepMode());
        assertFalse(mUiccSlot.isMultipleEnabledProfileSupported());

        // update slot to inactive
        mUiccSlot.update(null, iss, 0 /* slotIndex */);

        // assert on updated values
        assertNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());
        assertTrue(mUiccSlot.isMultipleEnabledProfileSupported());
        assertEquals(IccSlotStatus.MultipleEnabledProfilesMode.MEP_B,
                mUiccSlot.getSupportedMepMode());

        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo1};
        iss.setMultipleEnabledProfilesMode(1); // Set MEP mode to MEP-A1

        // update port info and MEP mode
        mUiccSlot.update(null, iss, 0 /* slotIndex */);

        // assert on updated values
        assertTrue(mUiccSlot.isMultipleEnabledProfileSupported());
        assertEquals(IccSlotStatus.MultipleEnabledProfilesMode.MEP_A1,
                mUiccSlot.getSupportedMepMode());

        //update port info and MEP mode to test HAL version 2.0
        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo1, simPortInfo2};
        iss.setMultipleEnabledProfilesMode(0); // Set MEP mode to NONE(assume modem sends)

        // update port info and MEP mode
        mUiccSlot.update(null, iss, 0 /* slotIndex */);
        assertTrue(mUiccSlot.isMultipleEnabledProfileSupported());
        assertEquals(IccSlotStatus.MultipleEnabledProfilesMode.MEP_B,
                mUiccSlot.getSupportedMepMode());
    }

    @Test
    @SmallTest
    public void testSimStateUnknown() {
        int phoneId = 0;
        int slotIndex = 0;
        // Initially state is unknown
        assertTrue(mUiccSlot.isStateUnknown());
        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_ABSENT;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, phoneId, slotIndex);
        assertNull(mUiccSlot.getUiccCard());
        // As CardState is absent, state should not be unknown
        assertFalse(mUiccSlot.isStateUnknown());
        // radio state unavailable
        mUiccSlot.onRadioStateUnavailable(phoneId);
        // When radio is not available, state is unknown
        assertTrue(mUiccSlot.isStateUnknown());
    }

    @Test
    @SmallTest
    public void testSimTypeInfo() {
        assertEquals(TelephonyManager.SIM_TYPE_UNKNOWN, mUiccSlot.getSimType());
        assertArrayEquals(new int[]{TelephonyManager.SIM_TYPE_UNKNOWN},
                mUiccSlot.getSupportedSimTypes());

        SimTypeInfo simTypeInfo = new SimTypeInfo();
        simTypeInfo.mCurrentSimType = SimTypeInfo.SimType.SIM_TYPE_ESIM;
        simTypeInfo.mSupportedSimTypes = SimTypeInfo.SimType.SIM_TYPE_ESIM;
        mUiccSlot.updateSimTypeInfo(simTypeInfo);
        assertEquals(TelephonyManager.SIM_TYPE_EMBEDDED, mUiccSlot.getSimType());
        assertNotNull(mUiccSlot.getSupportedSimTypes());
        assertEquals(1, mUiccSlot.getSupportedSimTypes().length);

        int[] expectedSimTypes =
                {TelephonyManager.SIM_TYPE_PHYSICAL, TelephonyManager.SIM_TYPE_EMBEDDED};
        simTypeInfo.mCurrentSimType = SimTypeInfo.SimType.SIM_TYPE_ESIM;
        simTypeInfo.mSupportedSimTypes =
                (SimTypeInfo.SimType.SIM_TYPE_PHYSICAL | SimTypeInfo.SimType.SIM_TYPE_ESIM);
        mUiccSlot.updateSimTypeInfo(simTypeInfo);
        assertEquals(TelephonyManager.SIM_TYPE_EMBEDDED, mUiccSlot.getSimType());
        int[] actualSimTypes = mUiccSlot.getSupportedSimTypes();
        assertNotNull(actualSimTypes);
        assertEquals(2, actualSimTypes.length);
        Arrays.sort(expectedSimTypes);
        Arrays.sort(actualSimTypes);
        assertArrayEquals(expectedSimTypes, actualSimTypes);
    }

    @Test
    @SmallTest
    public void testUpdateIccCardStatusRemappedPhoneId() {
        int initialPhoneId = 0;
        int remappedPhoneId = 1;
        int slotIndex = 0;
        // Set up the initial card status and update the slot with the initial phoneId
        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        mIccCardStatus.mSlotPortMapping.mPhysicalSlotIndex = slotIndex;
        mIccCardStatus.mSlotPortMapping.mPortIndex = 0;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, initialPhoneId, slotIndex);

        // Verify the initial state
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());
        assertNotNull(mUiccSlot.getUiccCard());

        // Update the slot with the remapped phoneId without an ABSENT state
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, remappedPhoneId, slotIndex);

        // Verify that the state for the original phoneId is updated to ABSENT
        verify(mUiccController).updateSimState(
                initialPhoneId, IccCardConstants.State.ABSENT, null);
    }

    @Test
    @SmallTest
    public void testUpdateIccSlotStatusRemappedPhoneId() {
        int initialPhoneId = 0;
        int remappedPhoneId = 1;
        int slotIndex = 0;
        int portIndex = 0;
        // Active card with an initial phoneId using an IccCardStatus update.
        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        mIccCardStatus.mSlotPortMapping.mPhysicalSlotIndex = slotIndex;
        mIccCardStatus.mSlotPortMapping.mPortIndex = portIndex;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, initialPhoneId, slotIndex);

        // Verify the initial state is correct.
        assertNotNull(mUiccSlot.getUiccCard());
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());

        // Create an IccSlotStatus that remaps the port to a new phoneId, while the card state
        // remains PRESENT.
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo = new IccSimPortInfo();
        simPortInfo.mPortActive = true;
        simPortInfo.mLogicalSlotIndex = remappedPhoneId; // The new, remapped phoneId
        iss.mSimPortInfos = new IccSimPortInfo[]{simPortInfo};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;

        // Update the slot with the IccSlotStatus.
        mUiccSlot.update(new CommandsInterface[]{mSimulatedCommands, mSimulatedCommands}, iss,
                slotIndex);

        // Verify that the state for the original phoneId is updated to ABSENT
        verify(mUiccController).updateSimState(
                initialPhoneId, IccCardConstants.State.ABSENT, null);
    }

    @Test
    @SmallTest
    public void testUpdateIccCardStatusAbsentDoesNotClearIsEuicc() {
        IccSlotStatus iss = new IccSlotStatus();
        IccSimPortInfo simPortInfo = new IccSimPortInfo();
        simPortInfo.mPortActive = true;
        simPortInfo.mLogicalSlotIndex = 0;
        simPortInfo.mIccId = "fake-iccid";
        iss.mSimPortInfos = new IccSimPortInfo[] {simPortInfo};
        iss.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        iss.atr = "3F979580BFFE8210428031A073BE211797";
        mUiccSlot.update(new CommandsInterface[] {mSimulatedCommands}, iss, 0 /* slotIndex */);
        assertTrue(mUiccSlot.isEuicc());

        mIccCardStatus.mCardState = IccCardStatus.CardState.CARDSTATE_ABSENT;
        mIccCardStatus.atr = "";
        mIccCardStatus.mSlotPortMapping.mPhysicalSlotIndex = 0;
        mIccCardStatus.mSlotPortMapping.mPortIndex = 0;
        mUiccSlot.update(mSimulatedCommands, mIccCardStatus, 0, 0);

        assertTrue(mUiccSlot.isEuicc());
    }

    @Test
    @SmallTest
    @EnableFlags(Flags.FLAG_DISPOSE_STALE_UICC_PORTS)
    public void testUpdateSlotStatus_shrinkNumberOfPorts_disposesStalePorts() {
        // Mock the feature flag to return true for this test
        doReturn(true).when(mFeatureFlags).disposeStaleUiccPorts();

        // 1. Setup slot status with 2 active ports (MEP mode)
        IccSlotStatus iss2Ports = new IccSlotStatus();
        IccSimPortInfo port0 = new IccSimPortInfo();
        port0.mPortActive = true;
        port0.mLogicalSlotIndex = 0;
        port0.mIccId = "iccid-port-0";

        IccSimPortInfo port1 = new IccSimPortInfo();
        port1.mPortActive = true;
        port1.mLogicalSlotIndex = 1;
        port1.mIccId = "iccid-port-1";

        iss2Ports.mSimPortInfos = new IccSimPortInfo[] {port0, port1};
        iss2Ports.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        iss2Ports.mSupportedMepMode = IccSlotStatus.MultipleEnabledProfilesMode.MEP_B;

        mUiccSlot.update(new CommandsInterface[] {mSimulatedCommands, mSimulatedCommands},
                iss2Ports, 0 /* slotIndex */);

        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());
        assertEquals("iccid-port-0", mUiccSlot.getIccId(0));
        assertEquals("iccid-port-1", mUiccSlot.getIccId(1));
        assertArrayEquals(new int[] {0, 1}, mUiccSlot.getPortList());

        // 2. Update slot status with only 1 port (Single port / pSIM mode)
        IccSlotStatus iss1Port = new IccSlotStatus();
        iss1Port.mSimPortInfos = new IccSimPortInfo[] {port0};
        iss1Port.cardState = IccCardStatus.CardState.CARDSTATE_PRESENT;
        iss1Port.mSupportedMepMode = IccSlotStatus.MultipleEnabledProfilesMode.NONE;

        mUiccSlot.update(new CommandsInterface[] {mSimulatedCommands},
                iss1Port, 0 /* slotIndex */);

        // 3. Verify port 1 is cleaned up and not lingering
        assertEquals(IccCardStatus.CardState.CARDSTATE_PRESENT, mUiccSlot.getCardState());
        assertEquals("iccid-port-0", mUiccSlot.getIccId(0));
        assertNull(mUiccSlot.getIccId(1));
        assertArrayEquals(new int[] {0}, mUiccSlot.getPortList());
        if (mUiccSlot.getUiccCard() != null) {
            assertNull(mUiccSlot.getUiccCard().getUiccPort(1));
        }
    }
}
