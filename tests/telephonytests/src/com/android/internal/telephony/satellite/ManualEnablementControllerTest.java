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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.verify;

import android.platform.test.annotations.RequiresFlagsEnabled;
import android.telephony.CarrierConfigManager;
import android.telephony.satellite.EnableRequestAttributes;
import android.telephony.satellite.SatelliteManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.flags.Flags;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

import java.util.Set;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
@RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL_26Q4)
public class ManualEnablementControllerTest extends TelephonyTest {

    private static final int SUB_ID = 1;
    private ManualEnablementController mManualEnablementController;
    @Mock
    private Consumer<Integer> mResultListener;

    private Executor mExecutor = Runnable::run;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        MockitoAnnotations.initMocks(this);
        mManualEnablementController = new ManualEnablementController(
                android.os.Looper.myLooper(), mFeatureFlags);
    }

    @Test
    public void testEnableSatellite() {
        EnableRequestAttributes attributes = new EnableRequestAttributes.Builder(true)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL)
                .build();
        mManualEnablementController.enableSatellite(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mResultListener).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
    }

    @Test
    public void testDisableSatellite() {
        EnableRequestAttributes attributes = new EnableRequestAttributes.Builder(false)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL)
                .build();
        mManualEnablementController.disableSatellite(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mResultListener).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
    }

    @Test
    public void testAddRestriction_applicable() {
        assertTrue(mManualEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        Set<Integer> restrictions = mManualEnablementController.getRestrictions(SUB_ID);
        assertTrue(restrictions.contains(
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
    }

    @Test
    public void testAddRestriction_nonApplicable() {
        assertFalse(mManualEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_ENTITLEMENT));
        Set<Integer> restrictions = mManualEnablementController.getRestrictions(SUB_ID);
        assertFalse(restrictions.contains(
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_ENTITLEMENT));
    }

    @Test
    public void testRemoveRestriction() {
        assertTrue(mManualEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        assertTrue(mManualEnablementController.removeRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        Set<Integer> restrictions = mManualEnablementController.getRestrictions(SUB_ID);
        assertFalse(restrictions.contains(
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
    }

    @Test
    public void testGetRestrictions_empty() {
        assertTrue(mManualEnablementController.getRestrictions(SUB_ID).isEmpty());
    }
}
