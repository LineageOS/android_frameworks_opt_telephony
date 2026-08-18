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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import android.os.Looper;
import android.os.PersistableBundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.telephony.CarrierConfigManager;
import android.telephony.satellite.EnableRequestAttributes;
import android.telephony.satellite.SatelliteManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;


@RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL_26Q4)
@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class SatelliteEnablementControllerTest extends TelephonyTest {

    private static final String TAG = "SatelliteEnablementControllerTest";
    private static final int SUB_ID = 1;
    @Mock private ManualEnablementController mManualEnablementController;
    @Mock private AutoEnablementController mAutoEnablementController;
    private SatelliteEnablementController mSatelliteEnablementController;

    @Mock private Consumer<Integer> mResultListener;
    private final Executor mExecutor = Runnable::run;


    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        MockitoAnnotations.initMocks(this);
        logd(TAG + " Setup!");
        mSatelliteEnablementController = new SatelliteEnablementController(
                mContext, Looper.myLooper(), mFeatureFlags,
                mManualEnablementController, mAutoEnablementController);
    }

    @Test
    public void testRequestSatelliteEnabled_enableManual() {
        EnableRequestAttributes attributes = new EnableRequestAttributes.Builder(true)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mManualEnablementController).enableSatellite(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mAutoEnablementController, never()).enableSatellite(anyInt(), any(), any(), any());
    }

    @Test
    public void testRequestSatelliteEnabled_disableManual() {
        EnableRequestAttributes attributes = new EnableRequestAttributes.Builder(false)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mManualEnablementController).disableSatellite(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mAutoEnablementController, never()).disableSatellite(anyInt(), any(), any(), any());
    }

    @Test
    public void testRequestSatelliteEnabled_enableAuto() {
        EnableRequestAttributes attributes = new EnableRequestAttributes.Builder(true)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mAutoEnablementController).enableSatellite(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mManualEnablementController, never()).enableSatellite(anyInt(), any(), any(), any());
    }

    @Test
    public void testRequestSatelliteEnabled_disableAuto() {
        EnableRequestAttributes attributes = new EnableRequestAttributes.Builder(false)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mAutoEnablementController).disableSatellite(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mManualEnablementController, never()).disableSatellite(
                anyInt(), any(), any(), any());
    }

    @Test
    public void testRequestSatelliteEnabled_invalidConnectType() {
        EnableRequestAttributes attributes = new EnableRequestAttributes.Builder(true)
                .setConnectType(100) // Invalid connect type
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, attributes, mExecutor, mResultListener);
        verify(mResultListener).accept(SatelliteManager.SATELLITE_RESULT_INVALID_ARGUMENTS);
        verify(mManualEnablementController, never()).enableSatellite(anyInt(), any(), any(), any());
        verify(mAutoEnablementController, never()).enableSatellite(anyInt(), any(), any(), any());
    }

    @Test
    public void testSatelliteEnabled_whenAllDisableReasonsAreCleared() {
        // Disable for POWER reason
        EnableRequestAttributes disablePowerAttributes = new EnableRequestAttributes.Builder(false)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                .setSatelliteEnablementRequestReason(
                        SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_POWER)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, disablePowerAttributes, mExecutor, mResultListener);

        // Disable for USER reason
        EnableRequestAttributes disableUserAttributes = new EnableRequestAttributes.Builder(false)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                .setSatelliteEnablementRequestReason(
                        SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, disableUserAttributes, mExecutor, mResultListener);
        assertFalse(mSatelliteEnablementController.isSatelliteEnabled(
                SUB_ID, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC));

        // Re-enable for USER reason
        EnableRequestAttributes enableUserAttributes = new EnableRequestAttributes.Builder(true)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                .setSatelliteEnablementRequestReason(
                        SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, enableUserAttributes, mExecutor, mResultListener);
        // Satellite should still be disabled as POWER reason is still active.
        assertFalse(mSatelliteEnablementController.isSatelliteEnabled(
                SUB_ID, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC));

        // Re-enable for POWER reason
        EnableRequestAttributes enablePowerAttributes = new EnableRequestAttributes.Builder(true)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                .setSatelliteEnablementRequestReason(
                        SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_POWER)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, enablePowerAttributes, mExecutor, mResultListener);
        // Now satellite should be enabled as all reasons are cleared.
        assertTrue(mSatelliteEnablementController.isSatelliteEnabled(
                SUB_ID, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC));
    }

    @Test
    public void testSatelliteRemainsDisabled_whenDisabledForPowerSaving() {
        // Disable for POWER reason
        EnableRequestAttributes disableAttributes = new EnableRequestAttributes.Builder(false)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                .setSatelliteEnablementRequestReason(
                        SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_POWER)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, disableAttributes, mExecutor, mResultListener);
        verify(mAutoEnablementController).disableSatellite(
                SUB_ID, disableAttributes, mExecutor, mResultListener);
        assertFalse(mSatelliteEnablementController.isSatelliteEnabled(
                SUB_ID, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC));

        // Try to enable for USER reason
        EnableRequestAttributes enableAttributes = new EnableRequestAttributes.Builder(true)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                .setSatelliteEnablementRequestReason(
                        SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, enableAttributes, mExecutor, mResultListener);
        // Should still be disabled because of POWER reason
        verify(mAutoEnablementController).disableSatellite(
                SUB_ID, enableAttributes, mExecutor, mResultListener);
        assertFalse(mSatelliteEnablementController.isSatelliteEnabled(
                SUB_ID, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC));

        // Re-enable for POWER reason
        EnableRequestAttributes reEnableAttributes = new EnableRequestAttributes.Builder(true)
                .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                .setSatelliteEnablementRequestReason(
                        SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_POWER)
                .build();
        mSatelliteEnablementController.requestSatelliteEnabled(
                SUB_ID, reEnableAttributes, mExecutor, mResultListener);
        // Now it should be enabled
        verify(mAutoEnablementController).enableSatellite(
                SUB_ID, reEnableAttributes, mExecutor, mResultListener);
        assertTrue(mSatelliteEnablementController.isSatelliteEnabled(
                SUB_ID, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC));
    }

    @Test
    public void testAddRestriction_manualMode_noOp() {
        // Set connect type to MANUAL
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        doReturn(bundle).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        // Mock strategy behavior: returns false (no-op)
        int reason = SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER;
        doReturn(true).when(mManualEnablementController).isRestrictionApplicable(reason);
        doReturn(false).when(mManualEnablementController).addRestriction(SUB_ID, reason);

        mSatelliteEnablementController.addAttachRestrictionForCarrier(
                SUB_ID, reason, mExecutor, mResultListener);

        verify(mManualEnablementController).addRestriction(SUB_ID, reason);
        // Verify callback called with SUCCESS immediately because it's no-op (no change)
        verify(mResultListener).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
    }

    @Test
    public void testGetRestrictions_autoMode() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        doReturn(bundle).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        Set<Integer> restrictions = new HashSet<>(Arrays.asList(1, 2));
        doReturn(restrictions).when(mAutoEnablementController).getRestrictions(SUB_ID);

        assertEquals(restrictions, mSatelliteEnablementController.getRestrictions(SUB_ID));
        verify(mAutoEnablementController).getRestrictions(SUB_ID);
    }

    @Test
    public void testGetRestrictions_manualMode_empty() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        doReturn(bundle).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        doReturn(new HashSet<>()).when(mManualEnablementController).getRestrictions(SUB_ID);

        assertTrue(mSatelliteEnablementController.getRestrictions(SUB_ID).isEmpty());
        verify(mManualEnablementController).getRestrictions(SUB_ID);
    }

    @Test
    public void testGetRestrictions_hybridMode_bothRestricted() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        doReturn(bundle).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        Set<Integer> autoRestrictions = new HashSet<>(Arrays.asList(1, 2));
        Set<Integer> manualRestrictions = new HashSet<>(Arrays.asList(2, 3));
        doReturn(autoRestrictions).when(mAutoEnablementController).getRestrictions(SUB_ID);
        doReturn(manualRestrictions).when(mManualEnablementController).getRestrictions(SUB_ID);

        Set<Integer> expectedRestrictions = new HashSet<>(Arrays.asList(1, 2, 3));
        assertEquals(expectedRestrictions, mSatelliteEnablementController.getRestrictions(SUB_ID));
    }

    @Test
    public void testGetRestrictions_hybridMode_eitherUnrestricted() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        doReturn(bundle).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        Set<Integer> autoRestrictions = new HashSet<>(Arrays.asList(1, 2));
        Set<Integer> manualRestrictions = Collections.emptySet();
        doReturn(autoRestrictions).when(mAutoEnablementController).getRestrictions(SUB_ID);
        doReturn(manualRestrictions).when(mManualEnablementController).getRestrictions(SUB_ID);

        assertEquals(autoRestrictions, mSatelliteEnablementController.getRestrictions(SUB_ID));
    }

    @Test
    public void testRegisterRestrictionChangeListener() throws Exception {
        SatelliteEnablementController.RestrictionChangeListener listener = subId -> {};
        mSatelliteEnablementController.registerRestrictionChangeListener(listener);

        Set<?> listeners = getListeners();
        assertTrue(listeners.contains(listener));
    }

    @Test
    public void testUnregisterRestrictionChangeListener() throws Exception {
        SatelliteEnablementController.RestrictionChangeListener listener = subId -> {};
        mSatelliteEnablementController.registerRestrictionChangeListener(listener);
        mSatelliteEnablementController.unregisterRestrictionChangeListener(listener);

        Set<?> listeners = getListeners();
        assertFalse(listeners.contains(listener));
    }

    @Test
    public void testConstructor_registersListeners() throws Exception {
        Set<?> listeners = getListeners();
        assertTrue(listeners.contains(mAutoEnablementController));
        assertTrue(listeners.contains(mManualEnablementController));
    }

    private Set<?> getListeners() throws Exception {
        java.lang.reflect.Field field = SatelliteEnablementController.class
                .getDeclaredField("mRestrictionChangeListeners");
        field.setAccessible(true);
        return (Set<?>) field.get(mSatelliteEnablementController);
    }

    @After
    public void tearDown() throws Exception {
        SatelliteEnablementController.setInstance(null);
        super.tearDown();
    }
}
