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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

@RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL_26Q4)
@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class AutoEnablementControllerTest extends TelephonyTest {
    private static final int SUB_ID = 1;

    private AutoEnablementController mAutoEnablementController;
    @Mock private AutoModeConnectionController mMockConnectionController;
    @Mock private Consumer<Integer> mResultListener;
    private final Executor mExecutor = Runnable::run;
    private AutoCloseable mOpenMocks;

    private List<String> mAllPlmnList = new ArrayList<>();
    private List<String> mAllowedPlmnList = new ArrayList<>();
    private Map<String, List<Integer>> mSupportedTechMap = new HashMap<>();
    private List<String> mDisasterPlmns = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mOpenMocks = MockitoAnnotations.openMocks(this);
        mAutoEnablementController = new AutoEnablementController(
                mContext, Looper.myLooper(), mFeatureFlags);
        AutoModeConnectionController.setInstance(mMockConnectionController);

        mAllPlmnList.add("10001");
        mAllowedPlmnList.add("10001");
        mDisasterPlmns.add("10002");
        mSupportedTechMap.put("10001", Arrays.asList(1));

        doReturn(new HashSet<>(mAllPlmnList)).when(mSatelliteController).getAllPlmnSet();
        doReturn(mAllowedPlmnList).when(mSatelliteController)
                .getAllowedCarrierPlmnListForModem(anyInt());
        doReturn(mSupportedTechMap).when(mSatelliteController)
                .getPlmnSatelliteTechForCarrier(anyInt());
        doReturn(mDisasterPlmns).when(mSatelliteController).getDisasterPlmnList(anyInt());

        PersistableBundle carrierConfig = new PersistableBundle();
        PersistableBundle searchIntervalBundle = new PersistableBundle();
        searchIntervalBundle.putInt(
                String.valueOf(
                        SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_UNKNOWN),
                10000);
        carrierConfig.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_PRIORITIZED_SCAN_SEARCH_INTERVAL_MS_BUNDLE,
                searchIntervalBundle);

        PersistableBundle validDurationBundle = new PersistableBundle();
        validDurationBundle.putInt(
                String.valueOf(SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_UNKNOWN), 300);
        carrierConfig.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_PRIORITIZED_SCAN_VALID_DURATION_SEC_BUNDLE,
                validDurationBundle);

        doReturn(carrierConfig).when(mCarrierConfigManager).getConfigForSubId(anyInt());
        doReturn(carrierConfig).when(mCarrierConfigManager).getConfigForSubId(anyInt(), any());
    }

    @After
    public void tearDown() throws Exception {
        AutoModeConnectionController.setInstance(null);
        if (mOpenMocks != null) {
            mOpenMocks.close();
        }
        super.tearDown();
    }

    @Test
    public void testEnableSatellite_callsConnectionController() {
        EnableRequestAttributes attributes =
                new EnableRequestAttributes.Builder(true)
                        .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                        .setPrioritizedScanningRequired(true)
                        .build();

        mAutoEnablementController.enableSatellite(SUB_ID, attributes, mExecutor, mResultListener);

        ArgumentCaptor<Consumer> captor = ArgumentCaptor.forClass(Consumer.class);
        // TODO(b/539218055): Update PLMN assertion only PLMN tracking is added in satellite
        // enablement controller path.
        verify(mMockConnectionController)
                .setupSatelliteConnection(
                        eq(SUB_ID),
                        eq(true),
                        eq(Collections.emptyList()),
                        eq(Collections.emptyList()),
                        eq(true),
                        eq(10000),
                        eq(300),
                        eq(mSupportedTechMap),
                        eq(""),
                        captor.capture()
                );
        Consumer<Integer> capturedCallback = captor.getValue();
        capturedCallback.accept(1);
        verify(mResultListener).accept(eq(1));
    }

    @Test
    public void testDisableSatellite_callsConnectionController() {
        EnableRequestAttributes attributes = new EnableRequestAttributes.Builder(false).build();

        mAutoEnablementController.disableSatellite(SUB_ID, attributes, mExecutor, mResultListener);

        ArgumentCaptor<Consumer> captor = ArgumentCaptor.forClass(Consumer.class);
        // TODO(b/539218055): Update PLMN assertion only PLMN tracking is added in satellite
        // enablement controller path.
        verify(mMockConnectionController)
                .setupSatelliteConnection(
                        eq(SUB_ID),
                        eq(false),
                        eq(Collections.emptyList()),
                        eq(Collections.emptyList()),
                        eq(false),
                        eq(10000),
                        eq(300),
                        eq(mSupportedTechMap),
                        eq(""),
                        captor.capture()
                );
        Consumer<Integer> capturedCallback = captor.getValue();
        capturedCallback.accept(1);
        verify(mResultListener).accept(eq(1));
    }

    @Test
    public void testEnableSatellite_noCarrierConfig_usesDefaults() {
        doReturn(null).when(mCarrierConfigManager).getConfigForSubId(anyInt());

        EnableRequestAttributes attributes =
                new EnableRequestAttributes.Builder(true)
                        .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                        .setPrioritizedScanningRequired(true)
                        .build();

        mAutoEnablementController.enableSatellite(SUB_ID, attributes, mExecutor, mResultListener);

        ArgumentCaptor<Consumer> captor = ArgumentCaptor.forClass(Consumer.class);
        // TODO(b/539218055): Update PLMN assertion only PLMN tracking is added in satellite
        // enablement controller path.
        verify(mMockConnectionController)
                .setupSatelliteConnection(
                        eq(SUB_ID),
                        eq(true),
                        eq(Collections.emptyList()),
                        eq(Collections.emptyList()),
                        eq(true),
                        eq(-1),
                        eq(0),
                        eq(mSupportedTechMap),
                        eq(""),
                        captor.capture()
                );
        Consumer<Integer> capturedCallback = captor.getValue();
        capturedCallback.accept(1);
        verify(mResultListener).accept(eq(1));
    }

    @Test
    public void testEnableSatellite_nullConnectionController_returnsInvalidTelephonyState() {
        AutoModeConnectionController.setInstance(null);
        EnableRequestAttributes attributes =
                new EnableRequestAttributes.Builder(true)
                        .setConnectType(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                        .setPrioritizedScanningRequired(true)
                        .build();

        mAutoEnablementController.enableSatellite(SUB_ID, attributes, mExecutor, mResultListener);

        verify(mResultListener)
                .accept(eq(SatelliteManager.SATELLITE_RESULT_INVALID_TELEPHONY_STATE));
    }

    @Test
    public void testDisableSatellite_nullConnectionController_returnsInvalidTelephonyState() {
        AutoModeConnectionController.setInstance(null);
        EnableRequestAttributes attributes = new EnableRequestAttributes.Builder(false).build();

        mAutoEnablementController.disableSatellite(SUB_ID, attributes, mExecutor, mResultListener);

        verify(mResultListener)
                .accept(eq(SatelliteManager.SATELLITE_RESULT_INVALID_TELEPHONY_STATE));
    }

    @Test
    public void testAddRestriction_applicableReasons() {
        // Initially empty
        assertTrue(mAutoEnablementController.getRestrictions(SUB_ID).isEmpty());

        // Add USER (applicable)
        assertTrue(mAutoEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        Set<Integer> expected = new HashSet<>();
        expected.add(SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER);
        assertEquals(expected, mAutoEnablementController.getRestrictions(SUB_ID));

        // Add USER again (already present)
        assertFalse(mAutoEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));

        // Add ENTITLEMENT (applicable)
        assertTrue(mAutoEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_ENTITLEMENT));
        expected.add(SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_ENTITLEMENT);
        assertEquals(expected, mAutoEnablementController.getRestrictions(SUB_ID));

        // Add POWER (applicable)
        assertTrue(mAutoEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_POWER));
        expected.add(SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_POWER);
        assertEquals(expected, mAutoEnablementController.getRestrictions(SUB_ID));

        // Add CARRIER_CONFIG (applicable)
        assertTrue(mAutoEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_CARRIER_CONFIG));
        expected.add(SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_CARRIER_CONFIG);
        assertEquals(expected, mAutoEnablementController.getRestrictions(SUB_ID));
    }

    @Test
    public void testAddRestriction_nonApplicableReasons() {
        assertTrue(mAutoEnablementController.getRestrictions(SUB_ID).isEmpty());

        // Add GEOLOCATION (non-applicable)
        assertFalse(mAutoEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION));
        assertTrue(mAutoEnablementController.getRestrictions(SUB_ID).isEmpty());

        // Add PROVISION (non-applicable)
        assertFalse(mAutoEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_PROVISION));
        assertTrue(mAutoEnablementController.getRestrictions(SUB_ID).isEmpty());
    }

    @Test
    public void testRemoveRestriction() {
        assertTrue(mAutoEnablementController.getRestrictions(SUB_ID).isEmpty());

        // Remove non-existent
        assertFalse(mAutoEnablementController.removeRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));

        // Remove non-applicable
        assertFalse(mAutoEnablementController.removeRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION));

        // Add USER
        assertTrue(mAutoEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));

        // Remove USER
        assertTrue(mAutoEnablementController.removeRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));
        assertTrue(mAutoEnablementController.getRestrictions(SUB_ID).isEmpty());
    }

    @Test
    public void testOnRestrictionChanged_AutomaticConnect() {
        PersistableBundle config = new PersistableBundle();
        config.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        doReturn(config).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        mAutoEnablementController.onRestrictionChanged(SUB_ID);

        ArgumentCaptor<Consumer> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(mMockConnectionController).setupSatelliteConnection(
                eq(SUB_ID),
                eq(true),
                eq(Collections.emptyList()),
                eq(Collections.emptyList()),
                eq(false),
                anyInt(),
                anyInt(),
                eq(mSupportedTechMap),
                eq(""),
                captor.capture()
        );
    }

    @Test
    public void testOnRestrictionChanged_HybridConnect() {
        PersistableBundle config = new PersistableBundle();
        config.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        doReturn(config).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        mAutoEnablementController.onRestrictionChanged(SUB_ID);

        ArgumentCaptor<Consumer> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(mMockConnectionController).setupSatelliteConnection(
                eq(SUB_ID),
                eq(true),
                eq(Collections.emptyList()),
                eq(Collections.emptyList()),
                eq(false),
                anyInt(),
                anyInt(),
                eq(mSupportedTechMap),
                eq(""),
                captor.capture()
        );
    }

    @Test
    public void testOnRestrictionChanged_ManualConnect() {
        PersistableBundle config = new PersistableBundle();
        config.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        doReturn(config).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        mAutoEnablementController.onRestrictionChanged(SUB_ID);

        verify(mMockConnectionController, never()).setupSatelliteConnection(
                anyInt(),
                anyBoolean(),
                any(),
                any(),
                anyBoolean(),
                anyInt(),
                anyInt(),
                any(),
                any(),
                any()
        );
    }

    @Test
    public void testOnRestrictionChanged_NoCarrierConfig() {
        doReturn(null).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID));
        doReturn(null).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        mAutoEnablementController.onRestrictionChanged(SUB_ID);

        // With no carrier config, should fallback to defaults (AUTOMATIC) and trigger evaluation
        verify(mMockConnectionController).setupSatelliteConnection(
                eq(SUB_ID),
                eq(true), // No restrictions, so expected to be enabled
                eq(Collections.emptyList()),
                eq(Collections.emptyList()),
                eq(false),
                eq(-1), // Default search interval when config is null
                eq(0),  // Default valid duration when config is null
                eq(mSupportedTechMap),
                eq(""),
                any()
        );
    }

    @Test
    public void testOnRestrictionChanged_AutomaticConnect_WithRestrictions() {
        PersistableBundle config = new PersistableBundle();
        config.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        doReturn(config).when(mCarrierConfigManager).getConfigForSubId(eq(SUB_ID), any());

        mAutoEnablementController.addRestriction(SUB_ID,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER);

        mAutoEnablementController.onRestrictionChanged(SUB_ID);

        ArgumentCaptor<Consumer> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(mMockConnectionController).setupSatelliteConnection(
                eq(SUB_ID),
                eq(false),
                eq(Collections.emptyList()),
                eq(Collections.emptyList()),
                eq(false),
                anyInt(),
                anyInt(),
                eq(mSupportedTechMap),
                eq(""),
                captor.capture()
        );
    }
}
