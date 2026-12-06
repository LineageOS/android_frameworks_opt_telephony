/*
 * Copyright (C) 2021 The Android Open Source Project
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

import static android.telephony.ServiceState.STATE_IN_SERVICE;
import static android.telephony.ServiceState.STATE_OUT_OF_SERVICE;
import static android.telephony.ServiceState.STATE_POWER_OFF;
import static android.telephony.SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSRP;
import static android.telephony.SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSRQ;
import static android.telephony.SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSI;
import static android.telephony.SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSNR;
import static android.telephony.SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_SSRSRP;
import static android.telephony.SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_SSRSRQ;
import static android.telephony.SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_SSSINR;
import static android.telephony.TelephonyManager.HAL_SERVICE_NETWORK;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.os.AsyncResult;
import android.os.Handler;
import android.os.Message;
import android.os.PersistableBundle;
import android.os.WorkSource;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telephony.AccessNetworkConstants;
import android.telephony.CarrierConfigManager;
import android.telephony.CellSignalStrength;
import android.telephony.CellSignalStrengthCdma;
import android.telephony.CellSignalStrengthGsm;
import android.telephony.CellSignalStrengthLte;
import android.telephony.CellSignalStrengthNr;
import android.telephony.CellSignalStrengthTdscdma;
import android.telephony.CellSignalStrengthWcdma;
import android.telephony.SignalStrength;
import android.telephony.SignalStrengthUpdateRequest;
import android.telephony.SignalThresholdInfo;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import androidx.test.filters.MediumTest;

import com.android.internal.util.ArrayUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Unit test for {@link SignalStrengthController}.
 */
@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class SignalStrengthControllerTest extends TelephonyTest {
    private static final String TAG = "SignalStrengthControllerTest";

    private static final int ACTIVE_SUB_ID = 0;
    private static final int INVALID_SUB_ID = 1000;
    private static final int CALLING_UID = 12345;
    private static final int PHONE_ID = 0;
    private static final String HOME_PLMN = "310260";
    private static final String PLMN1 = "480123";
    private static final String PLMN2 = "586111";
    private static final String HOME_PNN = "home pnn";
    private static final String[] CARRIER_CONFIG_SPDI = new String[] {HOME_PLMN, PLMN2};
    private static final String[] CARRIER_CONFIG_EHPLMN = new String[] {HOME_PLMN, PLMN1};
    private static final String[] CARRIER_CONFIG_PNN = new String[] {
            String.format("%s,%s", HOME_PNN, "short"), "f2,s2"
    };

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    // Mocked classes
    private Handler mHandler;

    private SignalStrengthController mSsc;
    private PersistableBundle mBundle;
    private CarrierConfigManager.CarrierConfigChangeListener mCarrierConfigChangeListener;

    @Before
    public void setUp() throws Exception {
        super.setUp(this.getClass().getSimpleName());
        mHandler = Mockito.mock(Handler.class);
        when(mPhone.getSubId()).thenReturn(ACTIVE_SUB_ID);

        // Config a fixed supported RAN/MeasurementTypes to make the test more stable
        mBundle = mContextFixture.getCarrierConfigBundle();

        mTelephonyManager = Mockito.mock(TelephonyManager.class);
        mContextFixture.setSystemService(Context.TELEPHONY_SERVICE, mTelephonyManager);
        doReturn(mTelephonyManager).when(mTelephonyManager).createForSubscriptionId(anyInt());

        // Support GERAN with RSSI
        mBundle.putIntArray(CarrierConfigManager.KEY_GSM_RSSI_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -109, /* SIGNAL_STRENGTH_POOR */
                        -103, /* SIGNAL_STRENGTH_MODERATE */
                        -97, /* SIGNAL_STRENGTH_GOOD */
                        -89,  /* SIGNAL_STRENGTH_GREAT */
                });
        mBundle.putInt(CarrierConfigManager.KEY_GERAN_RSSI_HYSTERESIS_DB_INT, 6);
        // Support EUTRAN with RSRP
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USED_FOR_LTE_SIGNAL_BAR_INT,
                1 /* USE_RSRP */);
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -115, /* SIGNAL_STRENGTH_POOR */
                        -105, /* SIGNAL_STRENGTH_MODERATE */
                        -95, /* SIGNAL_STRENGTH_GOOD */
                        -85,  /* SIGNAL_STRENGTH_GREAT */
                });
        mBundle.putInt(CarrierConfigManager.KEY_EUTRAN_RSRP_HYSTERESIS_DB_INT, 3);
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USED_FOR_NTN_LTE_SIGNAL_BAR_INT,
                1 /* USE_RSRP */);
        // NTN defaults
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -115, /* SIGNAL_STRENGTH_POOR */
                        -105, /* SIGNAL_STRENGTH_MODERATE */
                        -95, /* SIGNAL_STRENGTH_GOOD */
                        -85,  /* SIGNAL_STRENGTH_GREAT */
                });
        mBundle.putInt(CarrierConfigManager.KEY_NTN_EUTRAN_RSRP_HYSTERESIS_DB_INT, 4);
        mBundle.putInt(CarrierConfigManager.KEY_NTN_EUTRAN_RSRQ_HYSTERESIS_DB_INT, 4);
        mBundle.putInt(CarrierConfigManager.KEY_NTN_EUTRAN_RSSNR_HYSTERESIS_DB_INT, 4);
        mBundle.putInt(
                CarrierConfigManager.KEY_NTN_EUTRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT, 3000);

        // Support NR with SSRSRP
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USE_FOR_5G_NR_SIGNAL_BAR_INT,
                1 /* USE_SSRSRP */);
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -110, /* SIGNAL_STRENGTH_POOR */
                        -90, /* SIGNAL_STRENGTH_MODERATE */
                        -80, /* SIGNAL_STRENGTH_GOOD */
                        -64,  /* SIGNAL_STRENGTH_GREAT */
                });
        mBundle.putInt(CarrierConfigManager.KEY_NGRAN_SSRSRP_HYSTERESIS_DB_INT, 1);
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USE_FOR_NTN_5G_NR_SIGNAL_BAR_INT,
                1 /* USE_SSRSRP */);
        // NTN NR defaults
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -110, /* SIGNAL_STRENGTH_POOR */
                        -90, /* SIGNAL_STRENGTH_MODERATE */
                        -80, /* SIGNAL_STRENGTH_GOOD */
                        -64,  /* SIGNAL_STRENGTH_GREAT */
                });
        mBundle.putInt(CarrierConfigManager.KEY_NTN_NGRAN_SSRSRP_HYSTERESIS_DB_INT, 4);
        mBundle.putInt(CarrierConfigManager.KEY_NTN_NGRAN_SSRSRQ_HYSTERESIS_DB_INT, 4);
        mBundle.putInt(CarrierConfigManager.KEY_NTN_NGRAN_SSSINR_HYSTERESIS_DB_INT, 4);
        mBundle.putInt(
                CarrierConfigManager.KEY_NTN_NGRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT, 3000);

        // By default, NR with SSRSRQ and SSSINR is not supported
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRQ_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -31, /* SIGNAL_STRENGTH_POOR */
                        -19, /* SIGNAL_STRENGTH_MODERATE */
                        -7, /* SIGNAL_STRENGTH_GOOD */
                        6  /* SIGNAL_STRENGTH_GREAT */
                });
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSSINR_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -5, /* SIGNAL_STRENGTH_POOR */
                        5, /* SIGNAL_STRENGTH_MODERATE */
                        15, /* SIGNAL_STRENGTH_GOOD */
                        30  /* SIGNAL_STRENGTH_GREAT */
                });
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRQ_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -31, /* SIGNAL_STRENGTH_POOR */
                        -19, /* SIGNAL_STRENGTH_MODERATE */
                        -7, /* SIGNAL_STRENGTH_GOOD */
                        6  /* SIGNAL_STRENGTH_GREAT */
                });
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSSINR_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -5, /* SIGNAL_STRENGTH_POOR */
                        5, /* SIGNAL_STRENGTH_MODERATE */
                        15, /* SIGNAL_STRENGTH_GOOD */
                        30  /* SIGNAL_STRENGTH_GREAT */
                });

        // Capture listener to emulate the carrier config change notification used later
        ArgumentCaptor<CarrierConfigManager.CarrierConfigChangeListener> listenerArgumentCaptor =
                ArgumentCaptor.forClass(CarrierConfigManager.CarrierConfigChangeListener.class);
        mSsc = new SignalStrengthController(mPhone);
        verify(mCarrierConfigManager).registerCarrierConfigChangeListener(any(),
                listenerArgumentCaptor.capture());
        mCarrierConfigChangeListener = listenerArgumentCaptor.getAllValues().get(0);

        replaceInstance(Handler.class, "mLooper", mHandler, mSsc.getLooper());
        replaceInstance(Phone.class, "mLooper", mPhone, mSsc.getLooper());

        processAllMessages();
        reset(mSimulatedCommandsVerifier);
    }

    private void setCarrierRoamingNtnMode(boolean active) {
        try {
            TelephonyCallback.CarrierRoamingNtnListener listener =
                    (TelephonyCallback.CarrierRoamingNtnListener) getPrivateField(mSsc,
                            "mCarrierRoamingNtnListener", Object.class);
            listener.onCarrierRoamingNtnModeChanged(active);
            doReturn(active).when(mServiceState).isUsingNonTerrestrialNetwork();
            processAllFutureMessages();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @After
    public void tearDown() throws Exception {
        mSsc = null;
        mBundle = null;
        super.tearDown();
    }

    /**
     * Verify that SignalStrengthUpdateRequest with invalid subId should trigger
     * setAlwaysReportSignalStrength with false.
     */
    @Test
    public void updateAlwaysReportSignalStrength_requestWithInvalidSubId_shouldBeFalse() {
        SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                createTestSignalThresholdInfo(),
                true /* shouldReportWhileIdle*/,
                true /* shouldReportSystemWhileIdle */
        );

        mSsc.setSignalStrengthUpdateRequest(INVALID_SUB_ID, CALLING_UID,
                request, Message.obtain(mHandler));
        processAllMessages();

        verify(mPhone).setAlwaysReportSignalStrength(eq(false));
    }

    /**
     * Verify that with a valid subId, SignalStrengthUpdateRequest asking to report signal while
     * idle should trigger setAlwaysReportSignalStrength with true.
     */
    @Test
    public void updateAlwaysReportSignalStrength_requestReportWhileIdle_shouldBeTrue() {
        SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                createTestSignalThresholdInfo(),
                true /* shouldReportWhileIdle*/,
                false /* shouldReportSystemWhileIdle */
        );

        mSsc.setSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                request, Message.obtain(mHandler));
        processAllMessages();

        verify(mPhone).setAlwaysReportSignalStrength(eq(true));
    }

    /**
     * Verify that with a valid subId, SignalStrengthUpdateRequest asking to report system signal
     * while idle should trigger setAlwaysReportSignalStrength with true.
     */
    @Test
    public void updateAlwaysReportSignalStrength_requestReportSystemWhileIdle_shouldBeTrue() {
        SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                createTestSignalThresholdInfo(),
                false /* shouldReportWhileIdle*/,
                true /* shouldReportSystemWhileIdle */
        );

        mSsc.setSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                request, Message.obtain(mHandler));
        processAllMessages();

        verify(mPhone).setAlwaysReportSignalStrength(eq(true));
    }

    /**
     * Verify that when device is high powered, shouldHonorSystemThresholds should return true.
     */
    @Test
    public void shouldHonorSystemThresholds_deviceIsHighPowered_returnTrue() {
        when(mPhone.isDeviceIdle()).thenReturn(false);

        assertThat(mSsc.shouldHonorSystemThresholds()).isTrue();
    }

    /**
     * Verify that when device is idle and no SignalUpdateRequest received before,
     * shouldHonorSystemThresholds should return false.
     */
    @Test
    public void shouldHonorSystemThresholds_deviceIdle_noSignalRequest_returnTrue() {
        when(mPhone.isDeviceIdle()).thenReturn(true);

        assertThat(mSsc.shouldHonorSystemThresholds()).isFalse();
    }

    /**
     * Verify that when device is idle and with SignalUpdateRequest to report system threshold
     * received before, shouldHonorSystemThresholds should return false.
     */
    @Test
    public void shouldHonorSystemThresholds_deviceIdle_systemSignalRequest_returnTrue() {
        when(mPhone.isDeviceIdle()).thenReturn(true);

        SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                createTestSignalThresholdInfo(),
                false /* shouldReportWhileIdle*/,
                true /* shouldReportSystemWhileIdle */
        );
        mSsc.setSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                request, Message.obtain(mHandler));
        processAllMessages();

        assertThat(mSsc.shouldHonorSystemThresholds()).isTrue();
    }

    /**
     * Verify that when no SignalUpdateRequest received, shouldEnableSignalThresholdForAppRequest
     * should return false.
     */
    @Test
    public void shouldEnableSignalThresholdForAppRequest_noRequest_returnFalse() {
        assertThat(mSsc.shouldEnableSignalThresholdForAppRequest(
                AccessNetworkConstants.AccessNetworkType.GERAN,
                SIGNAL_MEASUREMENT_TYPE_RSSI,
                ACTIVE_SUB_ID,
                false /* isDeviceIdle */
        )).isFalse();
    }

    /**
     * Verify that in high power mode, the shouldEnableSignalThresholdForAppRequest should return
     * true if the queried ran/measurement/subId parameters match exist SignalUpdateRecord.
     */
    @Test
    public void shouldEnableSignalThresholdForAppRequest_highPowered_matchedRequest_returnTrue() {
        SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                createTestSignalThresholdInfo(),
                false /* shouldReportWhileIdle*/,
                false /* shouldReportSystemWhileIdle */
        );
        mSsc.setSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                request, Message.obtain(mHandler));
        processAllMessages();

        assertThat(mSsc.shouldEnableSignalThresholdForAppRequest(
                AccessNetworkConstants.AccessNetworkType.GERAN,
                SIGNAL_MEASUREMENT_TYPE_RSSI,
                ACTIVE_SUB_ID,
                false /* isDeviceIdle */
        )).isTrue();
    }

    /**
     * Verify that in idle mode, the shouldEnableSignalThresholdForAppRequest should return
     * false if the queried ran/measurement/subId parameters match exist SignalUpdateRequest which
     * did not ask to report signal while idle.
     */
    @Test
    public void enableSignalThresholdForAppRequest_idle_noReportInIdle_returnTrue() {
        SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                createTestSignalThresholdInfo(),
                false /* shouldReportWhileIdle*/,
                false /* shouldReportSystemWhileIdle */
        );
        mSsc.setSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                request, Message.obtain(mHandler));
        processAllMessages();

        assertThat(mSsc.shouldEnableSignalThresholdForAppRequest(
                AccessNetworkConstants.AccessNetworkType.GERAN,
                SIGNAL_MEASUREMENT_TYPE_RSSI,
                ACTIVE_SUB_ID,
                true /* isDeviceIdle */
        )).isFalse();
    }

    /**
     * Verify that in idle mode, the shouldEnableSignalThresholdForAppRequest should return
     * true if the queried ran/measurement/subId parameters match exist SignalUpdateRecord which
     * request to report signal while idle.
     */
    @Test
    public void shouldEnableSignalThresholdForAppRequest_idle_reportInIdle_returnTrue() {
        SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                createTestSignalThresholdInfo(),
                true /* shouldReportWhileIdle*/,
                false /* shouldReportSystemWhileIdle */
        );
        mSsc.setSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                request, Message.obtain(mHandler));
        processAllMessages();

        assertThat(mSsc.shouldEnableSignalThresholdForAppRequest(
                AccessNetworkConstants.AccessNetworkType.GERAN,
                SIGNAL_MEASUREMENT_TYPE_RSSI,
                ACTIVE_SUB_ID,
                true /* isDeviceIdle */
        )).isTrue();
    }

    /**
     * Verify that in idle mode, the shouldEnableSignalThresholdForAppRequest should return
     * true if the queried ran/measurement/subId parameters match exist SignalUpdateRecord which
     * request to report system signal while idle.
     */
    @Test
    public void shouldEnableSignalThresholdForAppRequest_idle_reportSystemInIdle_returnTrue() {
        SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                createTestSignalThresholdInfo(),
                false /* shouldReportWhileIdle*/,
                true /* shouldReportSystemWhileIdle */
        );
        mSsc.setSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                request, Message.obtain(mHandler));
        processAllMessages();

        assertThat(mSsc.shouldEnableSignalThresholdForAppRequest(
                AccessNetworkConstants.AccessNetworkType.GERAN,
                SIGNAL_MEASUREMENT_TYPE_RSSI,
                ACTIVE_SUB_ID,
                true /* isDeviceIdle */
        )).isTrue();
    }

    @Test
    public void getConsolidatedSignalThresholds_consolidateAppsThresholdsWithSystem() {
        when(mPhone.isDeviceIdle()).thenReturn(false);

        final int ran = AccessNetworkConstants.AccessNetworkType.NGRAN;
        final int measurement = SIGNAL_MEASUREMENT_TYPE_SSSINR;
        final int[] systemThresholds = new int[]{0, 10, 20, 30};
        final int hysteresis = 2;

        // Map key is the candidate thresholds from application, map value is the expected
        // consolidated thresholds with systemThresholds.
        Map<int[], int[]> cases = Map.of(
                new int[]{-3, -6}, new int[]{-6, -3, 0, 10, 20, 30},
                new int[]{34, 39}, new int[]{0, 10, 20, 30, 34, 39},
                new int[]{-5, 4, 13, 23, 33}, new int[]{-5, 0, 4, 10, 13, 20, 23, 30, 33},
                new int[]{9, 10, 11, 12}, new int[]{0, 10, 20, 30},
                new int[]{1, 3, 5, 7, 8}, new int[]{0, 3, 7, 10, 20, 30},
                new int[]{17, 12, 16, 14, 17}, new int[]{0, 10, 14, 17, 20, 30}
        );

        for (int[] candidate : cases.keySet()) {
            int[] target = cases.get(candidate);

            SignalThresholdInfo info = new SignalThresholdInfo.Builder()
                    .setRadioAccessNetworkType(ran)
                    .setSignalMeasurementType(measurement)
                    .setThresholds(candidate, true /* isSystem */)
                    .build();
            SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                    info,
                    false /* shouldReportWhileIdle*/,
                    false /* shouldReportSystemWhileIdle */
            );
            mSsc.setSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                    request, Message.obtain(mHandler));
            processAllMessages();

            assertThat(mSsc.getConsolidatedSignalThresholds(
                    ran, measurement, systemThresholds, hysteresis
            )).isEqualTo(target);

            // Each pair in the Map is tested separately (instead of cumulatively).
            // Remove the request once it is done.
            mSsc.clearSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                    request, Message.obtain(mHandler));
            processAllMessages();
        }
    }

    @Test
    @MediumTest
    public void testSignalStrength() {
        // Send in GSM Signal Strength Info and expect isGsm == true
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(-53, 0, SignalStrength.INVALID),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr());

        sendSignalStrength(ss);
        assertEquals(mSsc.getSignalStrength(), ss);
        assertEquals(mSsc.getSignalStrength().isGsm(), true);

        // Send in CDMA+LTE Signal Strength Info and expect isGsm == true
        ss = new SignalStrength(
                new CellSignalStrengthCdma(-90, -12,
                        SignalStrength.INVALID, SignalStrength.INVALID, SignalStrength.INVALID),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(
                        -110, -114, -5, 0, SignalStrength.INVALID, SignalStrength.INVALID),
                new CellSignalStrengthNr());

        sendSignalStrength(ss);
        assertEquals(mSsc.getSignalStrength(), ss);
        assertEquals(mSsc.getSignalStrength().isGsm(), true);
    }

    @Test
    public void testLteSignalStrengthReportingCriteria() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(
                        -110, /* rssi */
                        -114, /* rsrp */
                        -5, /* rsrq */
                        0, /* rssnr */
                        SignalStrength.INVALID, /* cqi */
                        SignalStrength.INVALID /* ta */),
                new CellSignalStrengthNr());

        mBundle.putBoolean(CarrierConfigManager.KEY_USE_ONLY_RSRP_FOR_LTE_SIGNAL_BAR_BOOL,
                true);

        sendCarrierConfigUpdate();

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        // Default thresholds are POOR=-115 MODERATE=-105 GOOD=-95 GREAT=-85
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR, mSsc.getSignalStrength().getLevel());

        int[] lteThresholds = {
                -130, // SIGNAL_STRENGTH_POOR
                -120, // SIGNAL_STRENGTH_MODERATE
                -110, // SIGNAL_STRENGTH_GOOD
                -100,  // SIGNAL_STRENGTH_GREAT
        };
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                lteThresholds);
        sendCarrierConfigUpdate();

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(mSsc.getSignalStrength().getLevel(),
                CellSignalStrength.SIGNAL_STRENGTH_MODERATE);
    }

    @Test
    public void testSetMinimumHysteresisDb_FromThresholdDelta() {
        final int[] consolidatedThresholdList = new int[] {-120, -116, -113, -112};

        SignalThresholdInfo info =
                new SignalThresholdInfo.Builder()
                        .setRadioAccessNetworkType(AccessNetworkConstants.AccessNetworkType.GERAN)
                        .setSignalMeasurementType(SIGNAL_MEASUREMENT_TYPE_RSSI)
                        .setThresholds(new int[] {-113}, true)
                        .setHysteresisDb(2)
                        .build();
        SignalStrengthUpdateRequest request =
                createTestSignalStrengthUpdateRequest(
                        info,
                        false /* shouldReportWhileIdle*/,
                        false /* shouldReportSystemWhileIdle */);
        mSsc.setSignalStrengthUpdateRequest(
                ACTIVE_SUB_ID, CALLING_UID, request, Message.obtain(mHandler));
        processAllMessages();

        int minHysteresis =
                mSsc.getMinimumHysteresisDb(true,
                        AccessNetworkConstants.AccessNetworkType.GERAN,
                        SIGNAL_MEASUREMENT_TYPE_RSSI,
                        consolidatedThresholdList);
        assertEquals(1, minHysteresis);
        mSsc.clearSignalStrengthUpdateRequest(
                ACTIVE_SUB_ID, CALLING_UID, request, Message.obtain(mHandler));
        processAllMessages();
    }

    @Test
    public void testSetMinimumHysteresisDb_FromSignalThresholdRequest() {
        final int[] consolidatedThresholdList = new int[] {-120, -116, -112, -108};

        SignalThresholdInfo info =
                new SignalThresholdInfo.Builder()
                        .setRadioAccessNetworkType(AccessNetworkConstants.AccessNetworkType.EUTRAN)
                        .setSignalMeasurementType(SIGNAL_MEASUREMENT_TYPE_RSRP)
                        .setThresholds(new int[] {-113}, true)
                        .setHysteresisDb(3)
                        .build();
        SignalStrengthUpdateRequest request =
                createTestSignalStrengthUpdateRequest(
                        info,
                        false /* shouldReportWhileIdle*/,
                        false /* shouldReportSystemWhileIdle */);
        mSsc.setSignalStrengthUpdateRequest(
                ACTIVE_SUB_ID, CALLING_UID, request, Message.obtain(mHandler));
        processAllMessages();

        int minHysteresis =
                mSsc.getMinimumHysteresisDb(true,
                        AccessNetworkConstants.AccessNetworkType.EUTRAN,
                        SIGNAL_MEASUREMENT_TYPE_RSRP,
                        consolidatedThresholdList);
        assertEquals(3, minHysteresis);

        mSsc.clearSignalStrengthUpdateRequest(
                ACTIVE_SUB_ID, CALLING_UID, request, Message.obtain(mHandler));
        processAllMessages();
    }

    @Test
    public void testSetMinimumHysteresisDb_FromCarrierConfig() {
        final int[] consolidatedThresholdList = new int[] {-120, -115, -108, -103};

        SignalThresholdInfo info =
                new SignalThresholdInfo.Builder()
                        .setRadioAccessNetworkType(AccessNetworkConstants.AccessNetworkType.NGRAN)
                        .setSignalMeasurementType(SIGNAL_MEASUREMENT_TYPE_SSRSRP)
                        .setThresholds(new int[] {-113}, true)
                        .setHysteresisDb(6)
                        .build();
        SignalStrengthUpdateRequest request =
                createTestSignalStrengthUpdateRequest(
                        info,
                        false /* shouldReportWhileIdle*/,
                        false /* shouldReportSystemWhileIdle */);
        mSsc.setSignalStrengthUpdateRequest(
                ACTIVE_SUB_ID, CALLING_UID, request, Message.obtain(mHandler));
        processAllMessages();

        int minHysteresis =
                mSsc.getMinimumHysteresisDb(true,
                        AccessNetworkConstants.AccessNetworkType.NGRAN,
                        SIGNAL_MEASUREMENT_TYPE_SSRSRP,
                        consolidatedThresholdList);
        assertEquals(1, minHysteresis);
        mSsc.clearSignalStrengthUpdateRequest(
                ACTIVE_SUB_ID, CALLING_UID, request, Message.obtain(mHandler));
        processAllMessages();
    }

    @Test
    public void testSetHysteresisDb_WithCarrierConfigValue() {
        when(mPhone.isDeviceIdle()).thenReturn(true);
        when(mPhone.getSubId()).thenReturn(ACTIVE_SUB_ID);

        mBundle.putInt(CarrierConfigManager.KEY_GERAN_RSSI_HYSTERESIS_DB_INT, 5);
        mBundle.putInt(CarrierConfigManager.KEY_EUTRAN_RSRP_HYSTERESIS_DB_INT, 3);
        mBundle.putInt(CarrierConfigManager.KEY_NGRAN_SSRSRP_HYSTERESIS_DB_INT, 2);
        sendCarrierConfigUpdate();

        ArgumentCaptor<List<SignalThresholdInfo>> signalThresholdInfoCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce())
                .setSignalStrengthReportingCriteria(signalThresholdInfoCaptor.capture(), isNull());
        List<SignalThresholdInfo> capturedInfos = signalThresholdInfoCaptor.getAllValues().get(0);
        assertThat(capturedInfos).isNotEmpty();

        for (SignalThresholdInfo signalThresholdInfo : capturedInfos) {
            if (signalThresholdInfo.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP) {
                assertEquals(3, signalThresholdInfo.getHysteresisDb());
            }
            if (signalThresholdInfo.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSSI) {
                assertEquals(5, signalThresholdInfo.getHysteresisDb());
            }
            if (signalThresholdInfo.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_SSRSRP) {
                assertEquals(2, signalThresholdInfo.getHysteresisDb());
            }
        }
        reset(mSimulatedCommandsVerifier);
    }

    @Test
    public void testSetHysteresisDb_BetweenCarrierConfigSignalThresholdInfoThresholdDelta() {
        SignalThresholdInfo info =
                new SignalThresholdInfo.Builder()
                        .setRadioAccessNetworkType(AccessNetworkConstants.AccessNetworkType.NGRAN)
                        .setSignalMeasurementType(SIGNAL_MEASUREMENT_TYPE_SSRSRP)
                        .setThresholds(new int[] {-116}, true)
                        .setHysteresisDb(3)
                        .build();
        SignalStrengthUpdateRequest request =
                createTestSignalStrengthUpdateRequest(
                        info,
                        false /* shouldReportWhileIdle*/,
                        false /* shouldReportSystemWhileIdle */);
        mSsc.setSignalStrengthUpdateRequest(
                ACTIVE_SUB_ID, CALLING_UID, request, Message.obtain(mHandler));
        processAllMessages();

        reset(mSimulatedCommandsVerifier);
        when(mPhone.isDeviceIdle()).thenReturn(false);
        when(mPhone.getSubId()).thenReturn(ACTIVE_SUB_ID);
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -113, /* SIGNAL_STRENGTH_POOR */
                        -107, /* SIGNAL_STRENGTH_MODERATE */
                        -100, /* SIGNAL_STRENGTH_GOOD */
                        -95,  /* SIGNAL_STRENGTH_GREAT */
                });

        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USE_FOR_5G_NR_SIGNAL_BAR_INT,
                1 /* USE_SSRSRP */);
        mBundle.putInt(CarrierConfigManager.KEY_NGRAN_SSRSRP_HYSTERESIS_DB_INT, 4);
        sendCarrierConfigUpdate();

        ArgumentCaptor<List<SignalThresholdInfo>> signalThresholdInfoCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce())
                .setSignalStrengthReportingCriteria(signalThresholdInfoCaptor.capture(), isNull());
        List<SignalThresholdInfo> capturedInfos = signalThresholdInfoCaptor.getAllValues().get(0);
        assertThat(capturedInfos).isNotEmpty();

        for (SignalThresholdInfo signalThresholdInfo : capturedInfos) {
            if (signalThresholdInfo.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_SSRSRP) {
                assertEquals(4,
                        mBundle.getInt(CarrierConfigManager.KEY_NGRAN_SSRSRP_HYSTERESIS_DB_INT));
                assertEquals(3, signalThresholdInfo.getHysteresisDb());
            }
        }
    }

    @Test
    public void testSetHysteresisDb_WithInvalidCarrierConfigValue() {
        when(mPhone.isDeviceIdle()).thenReturn(true);
        when(mPhone.getSubId()).thenReturn(ACTIVE_SUB_ID);

        mBundle.putInt(CarrierConfigManager.KEY_GERAN_RSSI_HYSTERESIS_DB_INT, -4);
        mBundle.putInt(CarrierConfigManager.KEY_EUTRAN_RSRP_HYSTERESIS_DB_INT, -5);
        mBundle.putInt(CarrierConfigManager.KEY_NGRAN_SSRSRP_HYSTERESIS_DB_INT, -2);
        sendCarrierConfigUpdate();

        ArgumentCaptor<List<SignalThresholdInfo>> signalThresholdInfoCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce())
                .setSignalStrengthReportingCriteria(signalThresholdInfoCaptor.capture(), isNull());
        List<SignalThresholdInfo> capturedInfos = signalThresholdInfoCaptor.getAllValues().get(0);
        assertThat(capturedInfos).isNotEmpty();

        for (SignalThresholdInfo signalThresholdInfo : capturedInfos) {
            if (signalThresholdInfo.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP) {
                assertEquals(2, signalThresholdInfo.getHysteresisDb());
            }
            if (signalThresholdInfo.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSSI) {
                assertEquals(2, signalThresholdInfo.getHysteresisDb());
            }
            if (signalThresholdInfo.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_SSRSRP) {
                assertEquals(2, signalThresholdInfo.getHysteresisDb());
            }
        }
        reset(mSimulatedCommandsVerifier);
    }

    @Test
    public void testLteSignalStrengthReportingCriteria_convertRssnrUnitFromTenDbToDB() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(
                        -110, /* rssi */
                        -114, /* rsrp */
                        -5, /* rsrq */
                        CellSignalStrengthLte.convertRssnrUnitFromTenDbToDB(-34), /* rssnr */
                        SignalStrength.INVALID, /* cqi */
                        SignalStrength.INVALID /* ta */),
                new CellSignalStrengthNr());

        int[] lteThresholds = {
                -3, // SIGNAL_STRENGTH_POOR
                1, // SIGNAL_STRENGTH_MODERATE
                5, // SIGNAL_STRENGTH_GOOD
                13,  // SIGNAL_STRENGTH_GREAT
        };
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSSNR_THRESHOLDS_INT_ARRAY ,
                lteThresholds);
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USED_FOR_LTE_SIGNAL_BAR_INT,
                CellSignalStrengthLte.USE_RSSNR);
        sendCarrierConfigUpdate();
        sendSignalStrength(ss);
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_NONE_OR_UNKNOWN,
                mSsc.getSignalStrength().getLevel());

        ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(
                        -110, /* rssi */
                        -114, /* rsrp */
                        -5, /* rsrq */
                        CellSignalStrengthLte.convertRssnrUnitFromTenDbToDB(129), /* rssnr */
                        SignalStrength.INVALID, /* cqi */
                        SignalStrength.INVALID /* ta */),
                new CellSignalStrengthNr());
        sendSignalStrength(ss);
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_GOOD, mSsc.getSignalStrength().getLevel());
    }

    @Test
    public void test5gNrSignalStrengthReportingCriteria_UseSsRsrp() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr(
                        -139, /** csiRsrp NONE */
                        -20, /** csiRsrq NONE */
                        -23, /** CsiSinr NONE */
                        -44, /** SsRsrp SIGNAL_STRENGTH_GREAT */
                        -20, /** SsRsrq NONE */
                        -23) /** SsSinr NONE */
        );

        // SSRSRP = 1 << 0
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USE_FOR_5G_NR_SIGNAL_BAR_INT,
                CellSignalStrengthNr.USE_SSRSRP);
        sendCarrierConfigUpdate();
        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_GREAT, mSsc.getSignalStrength().getLevel());
    }

    @Test
    public void test5gNrSignalStrengthReportingCriteria_UseSsRsrpAndSsRsrq() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr(
                        -139, /** csiRsrp NONE */
                        -20, /** csiRsrq NONE */
                        -23, /** CsiSinr NONE */
                        -44, /** SsRsrp SIGNAL_STRENGTH_GREAT */
                        -32, /** SsRsrq NONE */
                        -23) /** SsSinr NONE */
        );

        // SSRSRP = 1 << 0 | SSSINR = 1 << 2
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USE_FOR_5G_NR_SIGNAL_BAR_INT,
                CellSignalStrengthNr.USE_SSRSRP | CellSignalStrengthNr.USE_SSRSRQ);
        sendCarrierConfigUpdate();
        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_NONE_OR_UNKNOWN,
                mSsc.getSignalStrength().getLevel());
    }

    @Test
    public void test5gNrSignalStrengthReportingCriteria_ConfiguredThresholds() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr(
                        -139, /** csiRsrp NONE */
                        -20, /** csiRsrq NONE */
                        -23, /** CsiSinr NONE */
                        -64, /** SsRsrp SIGNAL_STRENGTH_GREAT */
                        -20, /** SsRsrq NONE */
                        -23) /** SsSinr NONE */
        );

        // SSRSRP = 1 << 0
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USE_FOR_5G_NR_SIGNAL_BAR_INT,
                CellSignalStrengthNr.USE_SSRSRP);
        sendCarrierConfigUpdate();
        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_GREAT, mSsc.getSignalStrength().getLevel());

        int[] nrSsRsrpThresholds = {
                -110, /* SIGNAL_STRENGTH_POOR */
                -60, /* SIGNAL_STRENGTH_MODERATE */
                -55, /* SIGNAL_STRENGTH_GOOD */
                -45,  /* SIGNAL_STRENGTH_GREAT */
        };
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                nrSsRsrpThresholds);
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USE_FOR_5G_NR_SIGNAL_BAR_INT,
                CellSignalStrengthNr.USE_SSRSRP);
        sendCarrierConfigUpdate();
        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR,
                mSsc.getSignalStrength().getLevel());
    }

    @Test
    public void testWcdmaSignalStrengthReportingCriteria() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(-79, 0, -85, -5),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr());

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(mSsc.getSignalStrength().getLevel(), CellSignalStrength.SIGNAL_STRENGTH_GOOD);

        int[] wcdmaThresholds = {
                -110, // SIGNAL_STRENGTH_POOR
                -100, // SIGNAL_STRENGTH_MODERATE
                -90, // SIGNAL_STRENGTH_GOOD
                -80  // SIGNAL_STRENGTH_GREAT
        };
        mBundle.putIntArray(CarrierConfigManager.KEY_WCDMA_RSCP_THRESHOLDS_INT_ARRAY,
                wcdmaThresholds);
        mBundle.putString(
                CarrierConfigManager.KEY_WCDMA_DEFAULT_SIGNAL_STRENGTH_MEASUREMENT_STRING,
                "rscp");
        sendCarrierConfigUpdate();
        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(mSsc.getSignalStrength().getLevel(), CellSignalStrength.SIGNAL_STRENGTH_GOOD);
    }

    /**
     * Verify on both high-power and idle modes. All SignalThresholdInfo should be disabled if the
     * threshold array is empty when calling CI#setSignalStrengthReportingCriteria.
     */
    @Test
    public void consolidateAndSetReportingCriteria_allEmptyThresholdShouldBeDisabled() {
        // Firstly, test on high-power mode
        when(mPhone.isDeviceIdle()).thenReturn(false);
        SignalThresholdInfo info = new SignalThresholdInfo.Builder()
                .setRadioAccessNetworkType(AccessNetworkConstants.AccessNetworkType.EUTRAN)
                .setSignalMeasurementType(SIGNAL_MEASUREMENT_TYPE_RSRP)
                .setThresholds(new int[]{-112}, true /* isSystem */)
                .build();
        SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                info,
                true /* shouldReportWhileIdle*/,
                false /* shouldReportSystemWhileIdle */
        );

        mSsc.setSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                request, Message.obtain(mHandler));
        processAllMessages();

        // Expect 3 non-empty thresholds (GERAN/RSSI, EUTRAN/RSRP, NR/SSRSRP)
        // if Radio HAL ver is >= 1.5
        verifyAllEmptyThresholdAreDisabledWhenSetSignalStrengthReportingCriteria(
                3 /*expectedNonEmptyThreshold*/);

        // Then, test when device turns into idle mode in which all system thresholds are emptied
        // (shouldReportSystemWhileIdle is false)
        reset(mSimulatedCommandsVerifier);
        when(mPhone.isDeviceIdle()).thenReturn(true);
        mSsc.onDeviceIdleStateChanged(true /* isDeviceIdle */);
        processAllFutureMessages();

        // Expect 1 non-empty threshold left (EUTRAN/RSRP set by the SignalStrengthUpdateRequest)
        verifyAllEmptyThresholdAreDisabledWhenSetSignalStrengthReportingCriteria(
                1 /*expectedNonEmptyThreshold*/);
    }

    @Test
    public void testSignalStrengthHistoryLogging() {
        SignalStrength ss1 = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(-60, 0, SignalStrength.INVALID),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr());

        // Initial notification
        sendSignalStrength(ss1);

        // Change level
        SignalStrength ss2 = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(-90, 0, SignalStrength.INVALID),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr());
        sendSignalStrength(ss2);

        // Change dBm by 5
        SignalStrength ss3 = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(-95, 0, SignalStrength.INVALID),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr());
        sendSignalStrength(ss3);

        // Change dBm by < 5 (should NOT log)
        SignalStrength ss4 = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(-96, 0, SignalStrength.INVALID),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr());
        sendSignalStrength(ss4);

        java.io.StringWriter sw = new java.io.StringWriter();
        java.io.PrintWriter pw = new java.io.PrintWriter(sw);
        mSsc.dump(null, pw, null);
        String dumpOutput = sw.toString();

        // Verify that the history contains ss1, ss2, ss3 but NOT ss4
        assertThat(dumpOutput).contains("ss=" + ss1.toString());
        assertThat(dumpOutput).contains("ss=" + ss2.toString());
        assertThat(dumpOutput).contains("ss=" + ss3.toString());
        assertThat(dumpOutput).doesNotContain("ss=" + ss4.toString());
    }

    @Test
    public void testNotifySignalStrengthSubIdChanged() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(-53, 0, SignalStrength.INVALID),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr());

        // Initial notification
        sendSignalStrength(ss);
        verify(mPhone).notifySignalStrength();

        // Second notification with same SignalStrength and same subId should be suppressed
        reset(mPhone);
        when(mPhone.getSubId()).thenReturn(ACTIVE_SUB_ID);
        sendSignalStrength(ss);
        verify(mPhone, never()).notifySignalStrength();

        // Third notification with same SignalStrength but different subId should NOT be suppressed
        reset(mPhone);
        when(mPhone.getSubId()).thenReturn(ACTIVE_SUB_ID + 1);
        sendSignalStrength(ss);
        verify(mPhone).notifySignalStrength();
    }

    @Test
    @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_POLL_SIGNAL_STRENGTH_ON_WAKE)
    public void testOnDeviceIdleStateChanged_notIdle_pollsSignalStrength() {

        when(mPhone.isDeviceIdle()).thenReturn(false);
        mSsc.onDeviceIdleStateChanged(false);
        processAllFutureMessages();

        verify(mSimulatedCommandsVerifier).getSignalStrength(any(Message.class));
    }

    @Test
    @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_POLL_SIGNAL_STRENGTH_ON_WAKE)
    public void testOnDeviceIdleStateChanged_idle_doesNotPollSignalStrength() {

        when(mPhone.isDeviceIdle()).thenReturn(true);
        mSsc.onDeviceIdleStateChanged(true /* isDeviceIdle */);
        processAllFutureMessages();

        verify(mSimulatedCommandsVerifier, never()).getSignalStrength(any(Message.class));
    }

    @Test
    public void testSignalStrengthChangedCallback() {
        Handler mockRegistrant = Mockito.mock(Handler.class);
        int ssChangedEvent = 0;
        mSsc.registerForSignalStrengthChanged(mockRegistrant, ssChangedEvent, null);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();

        ArgumentCaptor<Message> msgCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mockRegistrant).sendMessageDelayed(msgCaptor.capture(), Mockito.anyLong());
        assertThat(msgCaptor.getValue().what).isEqualTo(ssChangedEvent);
    }

    @Test
    public void testSignalStrengthLevelUpdatedDueToCarrierConfigChanged() {
        Handler mockRegistrant = Mockito.mock(Handler.class);
        ArgumentCaptor<Message> msgCaptor = ArgumentCaptor.forClass(Message.class);
        int ssChangedEvent = 0;
        mSsc.registerForSignalStrengthChanged(mockRegistrant, ssChangedEvent, null);

        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(
                        -110, /* rssi */
                        -114, /* rsrp */
                        -5, /* rsrq */
                        0, /* rssnr */
                        SignalStrength.INVALID, /* cqi */
                        SignalStrength.INVALID /* ta */),
                new CellSignalStrengthNr());

        mBundle.putBoolean(CarrierConfigManager.KEY_USE_ONLY_RSRP_FOR_LTE_SIGNAL_BAR_BOOL, true);

        sendCarrierConfigUpdate();
        verify(mockRegistrant).sendMessageDelayed(msgCaptor.capture(), Mockito.anyLong());
        assertThat(msgCaptor.getValue().what).isEqualTo(ssChangedEvent);
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_NONE_OR_UNKNOWN,
                mSsc.getSignalStrength().getLevel());

        Mockito.clearInvocations(mockRegistrant);
        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        // Default thresholds are POOR=-115 MODERATE=-105 GOOD=-95 GREAT=-85
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR, mSsc.getSignalStrength().getLevel());
        verify(mockRegistrant).sendMessageDelayed(msgCaptor.capture(), Mockito.anyLong());
        assertThat(msgCaptor.getValue().what).isEqualTo(ssChangedEvent);

        Mockito.clearInvocations(mockRegistrant);
        int[] lteThresholds = {
                -130, // SIGNAL_STRENGTH_POOR
                -120, // SIGNAL_STRENGTH_MODERATE
                -110, // SIGNAL_STRENGTH_GOOD
                -100,  // SIGNAL_STRENGTH_GREAT
        };
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY, lteThresholds);
        sendCarrierConfigUpdate();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_MODERATE,
                mSsc.getSignalStrength().getLevel());
        verify(mockRegistrant).sendMessageDelayed(msgCaptor.capture(), Mockito.anyLong());
        assertThat(msgCaptor.getValue().what).isEqualTo(ssChangedEvent);
    }

    @Test
    public void testInvalidCarrierConfig_GERAN_RSSI_arrayIsTooLong() {
        mBundle.putIntArray(CarrierConfigManager.KEY_GSM_RSSI_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -109, /* SIGNAL_STRENGTH_POOR */
                        -103, /* SIGNAL_STRENGTH_MODERATE */
                        -97, /* SIGNAL_STRENGTH_GOOD */
                        -89,  /* SIGNAL_STRENGTH_GREAT */
                        -80, /* and extra value */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_GERAN_RSSI_arrayIsTooShort() {
        mBundle.putIntArray(CarrierConfigManager.KEY_GSM_RSSI_THRESHOLDS_INT_ARRAY,
                new int[]{});
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_GERAN_RSSI_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-113, -51]
        mBundle.putIntArray(CarrierConfigManager.KEY_GSM_RSSI_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -114, /* SIGNAL_STRENGTH_POOR */
                        -103, /* SIGNAL_STRENGTH_MODERATE */
                        -97, /* SIGNAL_STRENGTH_GOOD */
                        -89,  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_GERAN_RSSI_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-113, -51]
        mBundle.putIntArray(CarrierConfigManager.KEY_GSM_RSSI_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -109, /* SIGNAL_STRENGTH_POOR */
                        -103, /* SIGNAL_STRENGTH_MODERATE */
                        -97, /* SIGNAL_STRENGTH_GOOD */
                        -89,  /* SIGNAL_STRENGTH_GREAT */
                        -50, /* and extra value */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_UTRAN_RSCP_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-120, -24]
        mBundle.putIntArray(CarrierConfigManager.KEY_WCDMA_RSCP_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -121, /* SIGNAL_STRENGTH_POOR */
                        -104, /* SIGNAL_STRENGTH_MODERATE */
                        -94,  /* SIGNAL_STRENGTH_GOOD */
                        -84   /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_UTRAN_RSCP_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-120, -24]
        mBundle.putIntArray(CarrierConfigManager.KEY_WCDMA_RSCP_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -114, /* SIGNAL_STRENGTH_POOR */
                        -104, /* SIGNAL_STRENGTH_MODERATE */
                        -94,  /* SIGNAL_STRENGTH_GOOD */
                        -23   /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_EUTRAN_RSRP_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-140, -44]
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -141, /* SIGNAL_STRENGTH_POOR */
                        -118, /* SIGNAL_STRENGTH_MODERATE */
                        -108, /* SIGNAL_STRENGTH_GOOD */
                        -98,  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_EUTRAN_RSRP_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-140, -44]
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -128, /* SIGNAL_STRENGTH_POOR */
                        -118, /* SIGNAL_STRENGTH_MODERATE */
                        -108, /* SIGNAL_STRENGTH_GOOD */
                        -43,  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_EUTRAN_RSRQ_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-34, 3]
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRQ_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -35,  /* SIGNAL_STRENGTH_POOR */
                        -17,  /* SIGNAL_STRENGTH_MODERATE */
                        -14,  /* SIGNAL_STRENGTH_GOOD */
                        -11   /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_EUTRAN_RSRQ_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-34, 3]
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRQ_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -20,  /* SIGNAL_STRENGTH_POOR */
                        -17,  /* SIGNAL_STRENGTH_MODERATE */
                        -14,  /* SIGNAL_STRENGTH_GOOD */
                        4   /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_EUTRAN_RSSNR_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-20, 30]
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSSNR_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -21,  /* SIGNAL_STRENGTH_POOR */
                        1,   /* SIGNAL_STRENGTH_MODERATE */
                        5,   /* SIGNAL_STRENGTH_GOOD */
                        13   /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_EUTRAN_RSSNR_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-20, 30]
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSSNR_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -3,  /* SIGNAL_STRENGTH_POOR */
                        1,   /* SIGNAL_STRENGTH_MODERATE */
                        5,   /* SIGNAL_STRENGTH_GOOD */
                        31   /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NGRAN_SSRSRP_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-140, -44]
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -141, /* SIGNAL_STRENGTH_POOR */
                        -107, /* SIGNAL_STRENGTH_MODERATE */
                        -100, /* SIGNAL_STRENGTH_GOOD */
                        -95,  /* SIGNAL_STRENGTH_GREAT */
                        -90, /* and extra value */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NGRAN_SSRSRP_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-140, -44]
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -113, /* SIGNAL_STRENGTH_POOR */
                        -107, /* SIGNAL_STRENGTH_MODERATE */
                        -100, /* SIGNAL_STRENGTH_GOOD */
                        -95,  /* SIGNAL_STRENGTH_GREAT */
                        -45, /* and extra value */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NGRAN_SSRSRQ_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-43, 20]
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRQ_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -44, /* SIGNAL_STRENGTH_POOR */
                        -19, /* SIGNAL_STRENGTH_MODERATE */
                        -7, /* SIGNAL_STRENGTH_GOOD */
                        6  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NGRAN_SSRSRQ_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-43, 20]
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRQ_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -31, /* SIGNAL_STRENGTH_POOR */
                        -19, /* SIGNAL_STRENGTH_MODERATE */
                        -7, /* SIGNAL_STRENGTH_GOOD */
                        21  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NGRAN_SSSINR_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-23, 40]
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSSINR_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -24, /* SIGNAL_STRENGTH_POOR */
                        5, /* SIGNAL_STRENGTH_MODERATE */
                        15, /* SIGNAL_STRENGTH_GOOD */
                        30  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NGRAN_SSSINR_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-24, 1]
        mBundle.putIntArray(CarrierConfigManager.KEY_WCDMA_ECNO_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -25, /* SIGNAL_STRENGTH_POOR */
                        -14, /* SIGNAL_STRENGTH_MODERATE */
                        -6, /* SIGNAL_STRENGTH_GOOD */
                        1  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_UTRAN_ECNO_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-24, 1]
        mBundle.putIntArray(CarrierConfigManager.KEY_WCDMA_ECNO_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -24, /* SIGNAL_STRENGTH_POOR */
                        -14, /* SIGNAL_STRENGTH_MODERATE */
                        -6, /* SIGNAL_STRENGTH_GOOD */
                        2  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_UTRAN_ECNO_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-23, 40]
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSSINR_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -5, /* SIGNAL_STRENGTH_POOR */
                        5, /* SIGNAL_STRENGTH_MODERATE */
                        15, /* SIGNAL_STRENGTH_GOOD */
                        41  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NTN_LTE_RSRP_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-140, -44]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -141, /* SIGNAL_STRENGTH_POOR */
                        -118, /* SIGNAL_STRENGTH_MODERATE */
                        -108, /* SIGNAL_STRENGTH_GOOD */
                        -98  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }


    @Test
    public void testInvalidCarrierConfig_NTN_LTE_RSRP_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-140, -44]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSRQ_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -128, /* SIGNAL_STRENGTH_POOR */
                        -118, /* SIGNAL_STRENGTH_MODERATE */
                        -108, /* SIGNAL_STRENGTH_GOOD */
                        -43,  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NTN_LTE_RSRQ_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-34, 3]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSRQ_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -35, /* SIGNAL_STRENGTH_POOR */
                        -17, /* SIGNAL_STRENGTH_MODERATE */
                        -14, /* SIGNAL_STRENGTH_GOOD */
                        -11  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }


    @Test
    public void testInvalidCarrierConfig_NTN_LTE_RSRQ_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-34, 3]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSRQ_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -20, /* SIGNAL_STRENGTH_POOR */
                        -17, /* SIGNAL_STRENGTH_MODERATE */
                        -14, /* SIGNAL_STRENGTH_GOOD */
                        4  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NTN_LTE_RSSNR_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-20, 30]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSSNR_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -21, /* SIGNAL_STRENGTH_POOR */
                        1,  /* SIGNAL_STRENGTH_MODERATE */
                        5,  /* SIGNAL_STRENGTH_GOOD */
                        13  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NTN_LTE_RSSNR_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-20, 30]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSSNR_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -3, /* SIGNAL_STRENGTH_POOR */
                        1,  /* SIGNAL_STRENGTH_MODERATE */
                        5,  /* SIGNAL_STRENGTH_GOOD */
                        31  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testLteSignalStrengthReportingCriteriaWhenServiceStateChanged() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(
                        -110, /* rssi */
                        -114, /* rsrp */
                        -5, /* rsrq */
                        0, /* rssnr */
                        SignalStrength.INVALID, /* cqi */
                        SignalStrength.INVALID /* ta */),
                new CellSignalStrengthNr());

        // RSRP NTN_LTE threshold set to Good and LTE threshold set to poor.
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USED_FOR_NTN_LTE_SIGNAL_BAR_INT,
                CellSignalStrengthLte.USE_RSRP);
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-125 /* SIGNAL_STRENGTH_POOR */, -120 /* SIGNAL_STRENGTH_MODERATE */,
                        -115 /* SIGNAL_STRENGTH_GOOD */, -110/* SIGNAL_STRENGTH_GREAT */});
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-114, /* SIGNAL_STRENGTH_POOR */ -110, /* SIGNAL_STRENGTH_MODERATE */
                        -105, /* SIGNAL_STRENGTH_GOOD */ -100, /* SIGNAL_STRENGTH_GREAT */});
        CarrierConfigManager mockConfigManager = Mockito.mock(CarrierConfigManager.class);
        when(mContext.getSystemService(Context.CARRIER_CONFIG_SERVICE))
                .thenReturn(mockConfigManager);
        when(mockConfigManager.getConfigForSubId(anyInt())).thenReturn(mBundle);

        // When NTN is connected, check the signal strength is GOOD
        AsyncResult asyncResult = mock(AsyncResult.class);
        asyncResult.result = mServiceState;
        setCarrierRoamingNtnMode(true);

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_GOOD, mSsc.getSignalStrength().getLevel());

        // When TN connected, check the signal strength is POOR
        setCarrierRoamingNtnMode(false);

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR, mSsc.getSignalStrength().getLevel());

        // RSRP NTN_LTE threshold set to Moderate and LTE threshold set to poor.
        // When TN connected, check the signal strength is POOR.
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-130 /* SIGNAL_STRENGTH_POOR */, -120 /* SIGNAL_STRENGTH_MODERATE */,
                        -110 /* SIGNAL_STRENGTH_GOOD */, -100/* SIGNAL_STRENGTH_GREAT */});
        sendCarrierConfigUpdate();

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR, mSsc.getSignalStrength().getLevel());

        // Service State Changed with OUT_OF_SERVICE, then no update
        // SignalStrengthReportingCriteria.
        reset(mSimulatedCommandsVerifier);
        doReturn(STATE_OUT_OF_SERVICE).when(mServiceState).getState();
        processAllMessages();

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR, mSsc.getSignalStrength().getLevel());
        verify(mSimulatedCommandsVerifier, never()).setSignalStrengthReportingCriteria(anyList(),
                isNull());

        // Service State Changed with POWER_OFF, then no update SignalStrengthReportingCriteria.
        reset(mSimulatedCommandsVerifier);
        doReturn(STATE_POWER_OFF).when(mServiceState).getState();
        processAllMessages();

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR, mSsc.getSignalStrength().getLevel());
        verify(mSimulatedCommandsVerifier, never()).setSignalStrengthReportingCriteria(anyList(),
                isNull());

        // Service State Changed with IN_SERVICE, then update SignalStrengthReportingCriteria.
        // When NTN is connected, check the signal strength is MODERATE
        reset(mSimulatedCommandsVerifier);
        doReturn(STATE_IN_SERVICE).when(mServiceState).getState();
        setCarrierRoamingNtnMode(true);

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_MODERATE,
                mSsc.getSignalStrength().getLevel());
        verify(mSimulatedCommandsVerifier).setSignalStrengthReportingCriteria(anyList(), isNull());

        // Service State Changed with IN_SERVICE and still NTN is connected,
        // verify not update SignalStrengthReportingCriteria and the signal strength is MODERATE.
        reset(mSimulatedCommandsVerifier);
        processAllMessages();

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_MODERATE,
                mSsc.getSignalStrength().getLevel());
        verify(mSimulatedCommandsVerifier, never()).setSignalStrengthReportingCriteria(anyList(),
                isNull());

        // Service State Changed with IN_SERVICE, then update SignalStrengthReportingCriteria.
        // When TN is connected, check the signal strength is POOR.
        reset(mSimulatedCommandsVerifier);
        setCarrierRoamingNtnMode(false);

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR,
                mSsc.getSignalStrength().getLevel());
        verify(mSimulatedCommandsVerifier).setSignalStrengthReportingCriteria(anyList(), isNull());

        // Service State Changed with IN_SERVICE and still TN is connected,
        // verify not update SignalStrengthReportingCriteria and the signal strength is POOR.
        reset(mSimulatedCommandsVerifier);
        processAllMessages();

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR,
                mSsc.getSignalStrength().getLevel());
        verify(mSimulatedCommandsVerifier, never()).setSignalStrengthReportingCriteria(anyList(),
                isNull());

        reset(mSimulatedCommandsVerifier);
    }

    @Test
    public void testInvalidCarrierConfig_NTN_5G_NR_SSRSRP_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-140, -44]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -141, /* SIGNAL_STRENGTH_POOR */
                        -118, /* SIGNAL_STRENGTH_MODERATE */
                        -108, /* SIGNAL_STRENGTH_GOOD */
                        -98   /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NTN_5G_NR_SSRSRP_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-140, -44]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -128, /* SIGNAL_STRENGTH_POOR */
                        -118, /* SIGNAL_STRENGTH_MODERATE */
                        -108, /* SIGNAL_STRENGTH_GOOD */
                        -43   /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NTN_5G_NR_SSRSRQ_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-43, 20]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRQ_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -44, /* SIGNAL_STRENGTH_POOR */
                        -19, /* SIGNAL_STRENGTH_MODERATE */
                        -7,  /* SIGNAL_STRENGTH_GOOD */
                        6    /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NTN_5G_NR_SSRSRQ_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-43, 20]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRQ_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -31, /* SIGNAL_STRENGTH_POOR */
                        -19, /* SIGNAL_STRENGTH_MODERATE */
                        -7,  /* SIGNAL_STRENGTH_GOOD */
                        21   /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NTN_5G_NR_SSSINR_thresholdIsTooSmall() {
        // 4 threshold integers must be within the boundaries [-23, 40]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSSINR_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -24, /* SIGNAL_STRENGTH_POOR */
                        5,   /* SIGNAL_STRENGTH_MODERATE */
                        15,  /* SIGNAL_STRENGTH_GOOD */
                        30   /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testInvalidCarrierConfig_NTN_5G_NR_SSSINR_thresholdIsTooLarge() {
        // 4 threshold integers must be within the boundaries [-23, 40]
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSSINR_THRESHOLDS_INT_ARRAY,
                new int[]{
                        -5, /* SIGNAL_STRENGTH_POOR */
                        5,  /* SIGNAL_STRENGTH_MODERATE */
                        15, /* SIGNAL_STRENGTH_GOOD */
                        41  /* SIGNAL_STRENGTH_GREAT */
                });
        sendCarrierConfigUpdate();
    }

    @Test
    public void testNrSignalStrengthReportingCriteriaWhenServiceStateChanged() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr(
                        -1, /* csiRsrp */
                        -1, /* csiRsrq */
                        -1, /* csiSinr */
                        -113, /* ssRsrp */
                        -1, /* ssRsrq */
                        -1  /* ssSinr */
                ));

        logd("Add all necessary carrier configurations to mBundle in advance for the test");
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USE_FOR_NTN_5G_NR_SIGNAL_BAR_INT,
                CellSignalStrengthNr.USE_SSRSRP);

        logd("When connected to NTN: ssRsrp -113 is GOOD (above -115)");
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-125, -120, -115, -110});

        logd("When connected to TN: ssRsrp -113 is POOR (above -114)");
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-114, -110, -105, -100});

        logd("ensure the controller's cache is updated");
        sendCarrierConfigUpdate();

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();

        logd("Default thresholds are POOR=-115 MODERATE=-105 GOOD=-95 GREAT=-85");
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR, mSsc.getSignalStrength().getLevel());

        logd("Set ServiceState to NTN=true, IN_SERVICE");
        AsyncResult asyncResult = mock(AsyncResult.class);
        asyncResult.result = mServiceState;
        doReturn(STATE_IN_SERVICE).when(mServiceState).getState();
        setCarrierRoamingNtnMode(true);

        logd("updateReportingCriteria is called, which will use the NTN configs");
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-125, -120, -115, -110});
        sendCarrierConfigUpdate();

        logd("Send the signal strength and verify the level.");
        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals("Should be GOOD level when connected to NTN.",
                CellSignalStrength.SIGNAL_STRENGTH_GOOD, mSsc.getSignalStrength().getLevel());

        logd("Change ServiceState to TN");
        setCarrierRoamingNtnMode(false);

        logd("Send the signal strength and verify the level");
        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals("Should be POOR level when connected to TN.",
                CellSignalStrength.SIGNAL_STRENGTH_POOR, mSsc.getSignalStrength().getLevel());
    }

    @Test
    public void testLteSignalStrengthReportingCriteriaWhenApmOnOff() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(
                        -110, /* rssi */
                        -114, /* rsrp */
                        -5, /* rsrq */
                        0, /* rssnr */
                        SignalStrength.INVALID, /* cqi */
                        SignalStrength.INVALID /* ta */),
                new CellSignalStrengthNr());

        // RSRP NTN_LTE threshold set to Good and LTE threshold set to poor.
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USED_FOR_NTN_LTE_SIGNAL_BAR_INT,
                CellSignalStrengthLte.USE_RSRP);
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-125 /* SIGNAL_STRENGTH_POOR */, -120 /* SIGNAL_STRENGTH_MODERATE */,
                        -115 /* SIGNAL_STRENGTH_GOOD */, -110/* SIGNAL_STRENGTH_GREAT */});
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-114, /* SIGNAL_STRENGTH_POOR */ -110, /* SIGNAL_STRENGTH_MODERATE */
                        -105, /* SIGNAL_STRENGTH_GOOD */ -100, /* SIGNAL_STRENGTH_GREAT */});
        CarrierConfigManager mockConfigManager = Mockito.mock(CarrierConfigManager.class);
        when(mContext.getSystemService(Context.CARRIER_CONFIG_SERVICE))
                .thenReturn(mockConfigManager);
        when(mockConfigManager.getConfigForSubId(anyInt())).thenReturn(mBundle);

        // NTN -> APM ON -> APM OFF -> NTN
        // When NTN is connected, check the signal strength is GOOD
        AsyncResult asyncResult = mock(AsyncResult.class);
        asyncResult.result = mServiceState;
        setCarrierRoamingNtnMode(true);

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_GOOD, mSsc.getSignalStrength().getLevel());

        // APM ON -> APM OFF triggers EVENT_ON_DEVICE_IDLE_STATE_CHANGED
        // Thresholds are updated to LTE, check the signal strength is poor.
        setCarrierRoamingNtnMode(false);
        mSsc.onDeviceIdleStateChanged(false);
        processAllMessages();
        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_POOR, mSsc.getSignalStrength().getLevel());

        // Again When NTN is connected, thresholds are updated to NTN LTE
        setCarrierRoamingNtnMode(true);

        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
        assertEquals(CellSignalStrength.SIGNAL_STRENGTH_GOOD, mSsc.getSignalStrength().getLevel());
    }

    private void verifyAllEmptyThresholdAreDisabledWhenSetSignalStrengthReportingCriteria(
            int expectedNonEmptyThreshold) {
        ArgumentCaptor<List<SignalThresholdInfo>> signalThresholdInfoCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier).setSignalStrengthReportingCriteria(
                signalThresholdInfoCaptor.capture(), isNull());
        List<SignalThresholdInfo> capturedInfos = signalThresholdInfoCaptor.getAllValues().get(0);
        assertThat(capturedInfos).isNotEmpty();
        int actualNonEmptyThreshold = 0;
        for (SignalThresholdInfo signalThresholdInfo: capturedInfos) {
            if (ArrayUtils.isEmpty(signalThresholdInfo.getThresholds())) {
                assertThat(signalThresholdInfo.isEnabled()).isFalse();
            } else {
                actualNonEmptyThreshold++;
            }
        }
        // Only check on RADIO hal 1.5 and above to make it less flaky
        if (mPhone.getHalVersion(HAL_SERVICE_NETWORK).greaterOrEqual(RIL.RADIO_HAL_VERSION_1_5)) {
            assertThat(expectedNonEmptyThreshold).isEqualTo(actualNonEmptyThreshold);
        }
    }

    private void sendCarrierConfigUpdate() {
        CarrierConfigManager mockConfigManager = Mockito.mock(CarrierConfigManager.class);
        when(mContext.getSystemService(Context.CARRIER_CONFIG_SERVICE))
                .thenReturn(mockConfigManager);
        when(mockConfigManager.getConfigForSubId(anyInt())).thenReturn(mBundle);

        mCarrierConfigChangeListener.onCarrierConfigChanged(PHONE_ID, ACTIVE_SUB_ID,
                TelephonyManager.UNKNOWN_CARRIER_ID, TelephonyManager.UNKNOWN_CARRIER_ID);
        processAllFutureMessages();
    }

    private void sendSignalStrength(SignalStrength ss) {
        mSimulatedCommands.setSignalStrength(ss);
        mSimulatedCommands.notifySignalStrength();
        processAllMessages();
    }

    private SignalThresholdInfo createTestSignalThresholdInfo() {
        SignalThresholdInfo info = new SignalThresholdInfo.Builder()
                .setRadioAccessNetworkType(AccessNetworkConstants.AccessNetworkType.GERAN)
                .setSignalMeasurementType(SIGNAL_MEASUREMENT_TYPE_RSSI)
                .setThresholds(new int[]{-100, -90})
                .build();
        return info;
    }

    private SignalStrengthUpdateRequest createTestSignalStrengthUpdateRequest(
            SignalThresholdInfo info, boolean shouldReportWhileIdle,
            boolean shouldReportSystemWhileIdle) {
        List<SignalThresholdInfo> infoList = new ArrayList<>();
        infoList.add(info);

        SignalStrengthUpdateRequest.Builder builder = new SignalStrengthUpdateRequest.Builder()
                .setSignalThresholdInfos(infoList);
        if (shouldReportWhileIdle) {
            builder.setReportingRequestedWhileIdle(true);
        }
        if (shouldReportSystemWhileIdle) {
            builder.setSystemThresholdReportingRequestedWhileIdle(true);
        }
        return builder.build();
    }

    @Test
    @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_NEW_SATELLITE_ICON)
    public void updateReportingCriteria_ntnThresholds_oosPersistence() {
        // Register on NTN
        setCarrierRoamingNtnMode(true);

        // Verify NTN thresholds are used
        ArgumentCaptor<List<SignalThresholdInfo>> signalThresholdInfoCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                signalThresholdInfoCaptor.capture(), isNull());
        List<SignalThresholdInfo> capturedInfos = signalThresholdInfoCaptor.getValue();
        int[] ntnLteRsrpThresholds = mBundle.getIntArray(
                CarrierConfigManager.KEY_NTN_LTE_RSRP_THRESHOLDS_INT_ARRAY);
        SignalThresholdInfo lteRsrpInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP)
                .findFirst().orElse(null);
        assertThat(lteRsrpInfo.getThresholds()).isEqualTo(ntnLteRsrpThresholds);

        // Transition to OOS. Note: EVENT_SERVICE_STATE_CHANGED was removed, so OOS itself
        // doesn't trigger updateReportingCriteria. We manually trigger it to simulate
        // another event occurring while OOS (like a carrier config refresh or idle state change).
        doReturn(STATE_OUT_OF_SERVICE).when(mServiceState).getState();
        sendCarrierConfigUpdate();

        // Verify NTN thresholds still used despite being OOS
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                signalThresholdInfoCaptor.capture(), isNull());
        capturedInfos = signalThresholdInfoCaptor.getValue();
        lteRsrpInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP)
                .findFirst().orElse(null);
        assertThat(lteRsrpInfo.getThresholds()).isEqualTo(ntnLteRsrpThresholds);

        // Turn off NTN roaming mode
        setCarrierRoamingNtnMode(false);

        // Verify TN thresholds now used
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                signalThresholdInfoCaptor.capture(), isNull());
        capturedInfos = signalThresholdInfoCaptor.getValue();
        int[] tnLteRsrpThresholds = mBundle.getIntArray(
                CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY);
        lteRsrpInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP)
                .findFirst().orElse(null);
        assertThat(lteRsrpInfo.getThresholds()).isEqualTo(tnLteRsrpThresholds);
    }

    @Test
    @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_NEW_SATELLITE_ICON)
    public void updateReportingCriteria_ntnThresholds_selection() {
        setCarrierRoamingNtnMode(true);

        // Enable NTN thresholds in carrier config
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USED_FOR_NTN_LTE_SIGNAL_BAR_INT,
                CellSignalStrengthLte.USE_RSRP);
        int[] ntnLteRsrpThresholds = {-125, -120, -115, -110};
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                ntnLteRsrpThresholds);

        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USE_FOR_NTN_5G_NR_SIGNAL_BAR_INT,
                CellSignalStrengthNr.USE_SSRSRP);
        int[] ntnNrSsrsrpThresholds = {-125, -120, -115, -110};
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                ntnNrSsrsrpThresholds);

        sendCarrierConfigUpdate();

        // Verify HAL call uses NTN thresholds
        ArgumentCaptor<List<SignalThresholdInfo>> signalThresholdInfoCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                signalThresholdInfoCaptor.capture(), isNull());

        List<SignalThresholdInfo> capturedInfos = signalThresholdInfoCaptor.getValue();

        // Check EUTRAN RSRP
        SignalThresholdInfo lteRsrpInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP)
                .findFirst().orElse(null);
        assertThat(lteRsrpInfo).isNotNull();
        assertThat(lteRsrpInfo.getThresholds()).isEqualTo(ntnLteRsrpThresholds);

        // Check NGRAN SSRSRP
        SignalThresholdInfo nrSsrsrpInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.NGRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_SSRSRP)
                .findFirst().orElse(null);
        assertThat(nrSsrsrpInfo).isNotNull();
        assertThat(nrSsrsrpInfo.getThresholds()).isEqualTo(ntnNrSsrsrpThresholds);

        // Revert to TN
        setCarrierRoamingNtnMode(false);
        sendCarrierConfigUpdate();

        // Verify HAL call reverts to TN thresholds
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                signalThresholdInfoCaptor.capture(), isNull());
        capturedInfos = signalThresholdInfoCaptor.getValue();

        int[] tnLteRsrpThresholds = mBundle.getIntArray(
                CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY);
        lteRsrpInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP)
                .findFirst().orElse(null);
        assertThat(lteRsrpInfo).isNotNull();
        assertThat(lteRsrpInfo.getThresholds()).isEqualTo(tnLteRsrpThresholds);
    }

    @Test
    @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_NEW_SATELLITE_ICON)
    public void updateReportingCriteria_ntnHysteresis_systemDefault() {
        setCarrierRoamingNtnMode(true);

        // Carrier config uses 4 dB for NTN
        mBundle.putInt(CarrierConfigManager.KEY_NTN_EUTRAN_RSRP_HYSTERESIS_DB_INT, 4);
        sendCarrierConfigUpdate();
        // Verify HAL call uses 4 dB
        ArgumentCaptor<List<SignalThresholdInfo>> signalThresholdInfoCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                signalThresholdInfoCaptor.capture(), isNull());

        List<SignalThresholdInfo> capturedInfos = signalThresholdInfoCaptor.getValue();
        SignalThresholdInfo rsrpInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP)
                .findFirst().orElse(null);
        assertThat(rsrpInfo).isNotNull();
        assertThat(rsrpInfo.getHysteresisDb()).isEqualTo(4);
        }

        @Test
        @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_NEW_SATELLITE_ICON)
        public void updateReportingCriteria_ntnHysteresis_consolidation() {
        // Carrier config: 5 dB / 5000 ms
        mBundle.putInt(CarrierConfigManager.KEY_NTN_EUTRAN_RSRP_HYSTERESIS_DB_INT, 5);
        mBundle.putInt(
            CarrierConfigManager.KEY_NTN_EUTRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT, 5000);
        sendCarrierConfigUpdate();

        // Register on NTN
        setCarrierRoamingNtnMode(true);

        // Application Request: 1 dB
        SignalThresholdInfo info = new SignalThresholdInfo.Builder()
                .setRadioAccessNetworkType(AccessNetworkConstants.AccessNetworkType.EUTRAN)
                .setSignalMeasurementType(SIGNAL_MEASUREMENT_TYPE_RSRP)
                .setHysteresisDb(1)
                .setThresholds(new int[]{-110}, true)
                .build();
        SignalStrengthUpdateRequest request = createTestSignalStrengthUpdateRequest(
                info,
                false /* shouldReportWhileIdle*/,
                false /* shouldReportSystemWhileIdle */
        );
        mSsc.setSignalStrengthUpdateRequest(ACTIVE_SUB_ID, CALLING_UID,
                request, Message.obtain(mHandler));
        processAllMessages();

        // Verify HAL call uses 1 dB (min of 5 and 1)
        ArgumentCaptor<List<SignalThresholdInfo>> signalThresholdInfoCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                signalThresholdInfoCaptor.capture(), isNull());

        List<SignalThresholdInfo> capturedInfos = signalThresholdInfoCaptor.getValue();
        SignalThresholdInfo rsrpInfo = capturedInfos.stream()
                .filter(i -> i.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && i.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP)
                .findFirst().orElse(null);
        assertThat(rsrpInfo).isNotNull();
        assertThat(rsrpInfo.getHysteresisDb()).isEqualTo(1);
        assertThat(rsrpInfo.getHysteresisMs()).isEqualTo(5000);
        }

        @Test
        @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_NEW_SATELLITE_ICON)
        public void updateReportingCriteria_ntnHysteresis_eutranRsrqRssnr() {
        // Enable RSRQ and RSSNR for NTN EUTRAN
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USED_FOR_NTN_LTE_SIGNAL_BAR_INT,
                CellSignalStrengthLte.USE_RSRP | CellSignalStrengthLte.USE_RSRQ
                        | CellSignalStrengthLte.USE_RSSNR);
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSRQ_THRESHOLDS_INT_ARRAY,
                new int[] {-19, -17, -14, -12});
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_LTE_RSSNR_THRESHOLDS_INT_ARRAY,
                new int[] {-3, 1, 5, 13});

        // Set NTN-specific configurations
        mBundle.putInt(CarrierConfigManager.KEY_NTN_EUTRAN_RSRQ_HYSTERESIS_DB_INT, 6);
        mBundle.putInt(CarrierConfigManager.KEY_NTN_EUTRAN_RSSNR_HYSTERESIS_DB_INT, 7);
        mBundle.putInt(
            CarrierConfigManager.KEY_NTN_EUTRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT, 6000);
        // Register on NTN
        setCarrierRoamingNtnMode(true);

        sendCarrierConfigUpdate();

        // Verify HAL call with NTN-specific values
        ArgumentCaptor<List<SignalThresholdInfo>> signalThresholdInfoCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                signalThresholdInfoCaptor.capture(), isNull());

        List<SignalThresholdInfo> capturedInfos = signalThresholdInfoCaptor.getValue();
        SignalThresholdInfo rsrqInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRQ)
                .findFirst().orElse(null);
        assertThat(rsrqInfo).isNotNull();
        assertThat(rsrqInfo.getHysteresisDb()).isEqualTo(6);
        assertThat(rsrqInfo.getHysteresisMs()).isEqualTo(6000);

        SignalThresholdInfo rssnrInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSSNR)
                .findFirst().orElse(null);
        assertThat(rssnrInfo).isNotNull();
        assertThat(rssnrInfo.getHysteresisDb()).isEqualTo(7);
        assertThat(rssnrInfo.getHysteresisMs()).isEqualTo(6000);
        }

        @Test
        @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_NEW_SATELLITE_ICON)
        public void updateReportingCriteria_ntnHysteresis_ngranSsrsrqSssinr() {
        // Enable SSRSRQ and SSSINR for NTN NR
        mBundle.putInt(CarrierConfigManager.KEY_PARAMETERS_USE_FOR_NTN_5G_NR_SIGNAL_BAR_INT,
                CellSignalStrengthNr.USE_SSRSRP | CellSignalStrengthNr.USE_SSRSRQ
                        | CellSignalStrengthNr.USE_SSSINR);
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRQ_THRESHOLDS_INT_ARRAY,
                new int[] {-31, -19, -7, 6});
        mBundle.putIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSSINR_THRESHOLDS_INT_ARRAY,
                new int[] {-5, 5, 15, 30});

        // Set NTN-specific configurations
        mBundle.putInt(CarrierConfigManager.KEY_NTN_NGRAN_SSRSRQ_HYSTERESIS_DB_INT, 6);
        mBundle.putInt(CarrierConfigManager.KEY_NTN_NGRAN_SSSINR_HYSTERESIS_DB_INT, 7);
        mBundle.putInt(CarrierConfigManager.KEY_NTN_NGRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT, 6000);
        // Register on NTN
        setCarrierRoamingNtnMode(true);

        sendCarrierConfigUpdate();

        // Verify HAL call with NTN-specific values
        ArgumentCaptor<List<SignalThresholdInfo>> signalThresholdInfoCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                signalThresholdInfoCaptor.capture(), isNull());

        List<SignalThresholdInfo> capturedInfos = signalThresholdInfoCaptor.getValue();
        SignalThresholdInfo ssrsrqInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.NGRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_SSRSRQ)
                .findFirst().orElse(null);
        assertThat(ssrsrqInfo).isNotNull();
        assertThat(ssrsrqInfo.getHysteresisDb()).isEqualTo(6);
        assertThat(ssrsrqInfo.getHysteresisMs()).isEqualTo(6000);

        SignalThresholdInfo sssinrInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                        == AccessNetworkConstants.AccessNetworkType.NGRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_SSSINR)
                .findFirst().orElse(null);
        assertThat(sssinrInfo).isNotNull();
        assertThat(sssinrInfo.getHysteresisDb()).isEqualTo(7);
        assertThat(sssinrInfo.getHysteresisMs()).isEqualTo(6000);
    }

    @Test
    public void testRequestSignalStrengthUpdate_refreshAllowed() throws Exception {
        Message response = Message.obtain(mHandler);
        WorkSource workSource = new WorkSource(CALLING_UID, "com.test");

        // Ensure mSignalStrengthUpdatedTime is stale by setting it to 0
        Field field = mSsc.getClass().getDeclaredField("mSignalStrengthUpdatedTime");
        field.setAccessible(true);
        field.set(mSsc, 0L);

        CommandsInterface customCi = mock(CommandsInterface.class);
        Field ciField = mSsc.getClass().getDeclaredField("mCi");
        ciField.setAccessible(true);
        ciField.set(mSsc, customCi);

        mSsc.requestSignalStrengthUpdate(response, workSource);
        processAllMessages();

        verify(customCi).getSignalStrength(any(Message.class), eq(workSource));
    }

    @Test
    public void testRequestSignalStrengthUpdate_refreshNotAllowed() throws Exception {
        Message response = Message.obtain(mHandler);
        WorkSource workSource = new WorkSource(CALLING_UID, "com.test");

        // Set updated time to current time so it's not stale
        Field field = mSsc.getClass().getDeclaredField("mSignalStrengthUpdatedTime");
        field.setAccessible(true);
        field.set(mSsc, System.currentTimeMillis());

        CommandsInterface customCi = mock(CommandsInterface.class);
        Field ciField = mSsc.getClass().getDeclaredField("mCi");
        ciField.setAccessible(true);
        ciField.set(mSsc, customCi);

        mSsc.requestSignalStrengthUpdate(response, workSource);
        processAllMessages();

        verify(customCi, never()).getSignalStrength(any(Message.class), any());
        assertThat(response.obj).isInstanceOf(AsyncResult.class);
        AsyncResult ar = (AsyncResult) response.obj;
        assertThat(ar.result).isEqualTo(mSsc.getSignalStrength());
    }

    @Test
    @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_RETURN_SIGNAL_STRENGTH_COPY)
    public void testRequestSignalStrengthUpdate_returnsStaticCopy() throws Exception {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(-53, 0, SignalStrength.INVALID),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr());
        sendSignalStrength(ss);

        // Get the SignalStrength and then update it in place.
        Message originalResponse = Message.obtain(mHandler);
        WorkSource workSource = new WorkSource(CALLING_UID, "com.test");
        mSsc.requestSignalStrengthUpdate(originalResponse, workSource);
        processAllMessages();
        AsyncResult originalResult = (AsyncResult) originalResponse.obj;
        SignalStrength originalSignalStrength = (SignalStrength) originalResult.result;
        PersistableBundle carrierConfig = new PersistableBundle();
        carrierConfig.putIntArray(CarrierConfigManager.KEY_GSM_RSSI_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -109, /* SIGNAL_STRENGTH_POOR */
                        -103, /* SIGNAL_STRENGTH_MODERATE */
                        -40, /* SIGNAL_STRENGTH_GOOD */
                        -30,  /* SIGNAL_STRENGTH_GREAT */
                });
        originalSignalStrength.updateLevel(carrierConfig, /* ss= */ null);

        // Get the SignalStrength again and verify it was not updated.
        Message maybeUpdatedResponse = Message.obtain(mHandler);
        mSsc.requestSignalStrengthUpdate(maybeUpdatedResponse, workSource);
        processAllMessages();
        AsyncResult maybeUpdatedResult = (AsyncResult) maybeUpdatedResponse.obj;
        SignalStrength maybeUpdatedSignalStrength = (SignalStrength) maybeUpdatedResult.result;
        assertThat(originalSignalStrength).isNotEqualTo(maybeUpdatedSignalStrength);
    }

    @Test
    public void testOnSignalStrengthResult_withMessageUserObj() {
        Message response = Message.obtain(mHandler);
        SignalStrength ss = new SignalStrength();
        AsyncResult ar = new AsyncResult(response, ss, null);

        // EVENT_POLL_SIGNAL_STRENGTH_DONE is 9
        Message msg = Message.obtain(mSsc,
                SignalStrengthController.EVENT_POLL_SIGNAL_STRENGTH_DONE, ar);
        msg.sendToTarget();
        processAllMessages();

        assertThat(response.obj).isInstanceOf(AsyncResult.class);
        AsyncResult responseAr = (AsyncResult) response.obj;
        assertThat(responseAr.result).isEqualTo(ss);
    }

    private void invokeUpdateServiceStateArfcnRsrpBoost(
            android.telephony.ServiceState serviceState,
            android.telephony.CellIdentity cellIdentity) throws Exception {
        java.lang.reflect.Method method = SignalStrengthController.class.getDeclaredMethod(
                "updateServiceStateArfcnRsrpBoost",
                android.telephony.ServiceState.class,
                android.telephony.CellIdentity.class);
        method.setAccessible(true);
        method.invoke(mSsc, serviceState, cellIdentity);
    }

    @Test
    public void testDynamicNrThresholdsAlignment_unboostedBandsRetainDefault() throws Exception {
        // 1. Setup Carrier Config with standard and boosted thresholds, and boosted ranges
        // Standard thresholds (default old ones)
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-128, -120, -105, -95});
        // Boosted thresholds
        mBundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRP_BOOSTED_THRESHOLDS_INT_ARRAY,
                new int[]{-122, -114, -105, -95});
        // Configure boosted NR ARFCN ranges: 390000 to 400000 get 6 dB boost
        mBundle.putStringArray(CarrierConfigManager.KEY_BOOSTED_NRARFCNS_STRING_ARRAY,
                new String[]{"390000-400000"});
        mBundle.putIntArray(CarrierConfigManager.KEY_NRARFCNS_RSRP_BOOST_INT_ARRAY,
                new int[]{6});
        sendCarrierConfigUpdate();

        // 2. Case A: NR Cell with NON-boosted ARFCN (e.g., 500000)
        android.telephony.CellIdentityNr nonBoostedCell =
                new android.telephony.CellIdentityNr(0, 0, 500000 /* nrarfcn */, new int[]{},
                        "", "", 0, "", "", java.util.Collections.emptyList());

        // Trigger boost evaluation for non-boosted band via reflection to bypass
        // classloader boundaries
        invokeUpdateServiceStateArfcnRsrpBoost(mServiceState, nonBoostedCell);
        processAllMessages();

        // Verify boost is 0 dB in the ServiceState mock
        verify(mServiceState).setArfcnRsrpBoost(0);

        // Trigger a threshold registration criteria update by simulating exiting device idle state
        mSsc.onDeviceIdleStateChanged(false);
        processAllFutureMessages();

        // Capture setSignalStrengthReportingCriteria call and verify standard thresholds
        // are registered
        ArgumentCaptor<List<SignalThresholdInfo>> thresholdCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce())
                .setSignalStrengthReportingCriteria(thresholdCaptor.capture(), isNull());

        List<SignalThresholdInfo> capturedInfos = thresholdCaptor.getValue();
        SignalThresholdInfo nrInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                                == AccessNetworkConstants.AccessNetworkType.NGRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_SSRSRP)
                .findFirst()
                .orElse(null);

        assertThat(nrInfo).isNotNull();
        // Verify it registers the standard default old thresholds!
        assertThat(nrInfo.getThresholds()).isEqualTo(new int[]{-128, -120, -105, -95});

        // 3. Case B: NR Cell with BOOSTED ARFCN (e.g., 395000)
        org.mockito.Mockito.reset(mSimulatedCommandsVerifier); // Reset mock verification counts
        android.telephony.CellIdentityNr boostedCell =
                new android.telephony.CellIdentityNr(0, 0, 395000 /* nrarfcn */, new int[]{},
                        "", "", 0, "", "", java.util.Collections.emptyList());

        // Trigger boost evaluation for boosted band via reflection to bypass
        // classloader boundaries
        invokeUpdateServiceStateArfcnRsrpBoost(mServiceState, boostedCell);
        processAllMessages();

        // Verify boost is 6 dB in the ServiceState mock
        verify(mServiceState).setArfcnRsrpBoost(6);

        // Trigger a threshold registration criteria update
        mSsc.onDeviceIdleStateChanged(false);
        processAllFutureMessages();

        // Capture criteria and verify offset raw thresholds are registered
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                thresholdCaptor.capture(), isNull());

        capturedInfos = thresholdCaptor.getValue();
        nrInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                                == AccessNetworkConstants.AccessNetworkType.NGRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_SSRSRP)
                .findFirst()
                .orElse(null);

        assertThat(nrInfo).isNotNull();
        // Verify it registers the raw offset thresholds [-122 - 6, -114 - 6, -105 - 6, -95 - 6]!
        assertThat(nrInfo.getThresholds()).isEqualTo(new int[]{-128, -120, -111, -101});
    }

    @Test
    public void testDynamicLteThresholdsAlignment_unboostedBandsRetainDefault() throws Exception {
        // 1. Setup Carrier Config with standard and boosted thresholds, and boosted ranges
        // Standard thresholds (default old ones)
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-128, -118, -108, -98});
        // Boosted thresholds
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_BOOSTED_THRESHOLDS_INT_ARRAY,
                new int[]{-122, -115, -105, -95});
        // Configure boosted LTE EARFCN ranges: 600 to 1200 get 6 dB boost
        mBundle.putStringArray(CarrierConfigManager.KEY_BOOSTED_LTE_EARFCNS_STRING_ARRAY,
                new String[]{"600-1200"});
        mBundle.putInt(CarrierConfigManager.KEY_LTE_EARFCNS_RSRP_BOOST_INT, 6);
        sendCarrierConfigUpdate();

        // 2. Case A: LTE Cell with NON-boosted EARFCN (e.g., 5000)
        android.telephony.CellIdentityLte nonBoostedCell =
                new android.telephony.CellIdentityLte(0, 0, 0, 5000 /* earfcn */, new int[]{},
                        0, "", "", "", "", java.util.Collections.emptyList(), null);

        // Trigger boost evaluation for non-boosted band
        invokeUpdateServiceStateArfcnRsrpBoost(mServiceState, nonBoostedCell);
        processAllMessages();

        // Verify boost is 0 dB in the ServiceState mock
        verify(mServiceState).setArfcnRsrpBoost(0);

        // Trigger a threshold registration criteria update
        mSsc.onDeviceIdleStateChanged(false);
        processAllFutureMessages();

        // Capture setSignalStrengthReportingCriteria call and verify standard thresholds
        ArgumentCaptor<List<SignalThresholdInfo>> thresholdCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce())
                .setSignalStrengthReportingCriteria(thresholdCaptor.capture(), isNull());

        List<SignalThresholdInfo> capturedInfos = thresholdCaptor.getValue();
        SignalThresholdInfo lteInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                                == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP)
                .findFirst()
                .orElse(null);

        assertThat(lteInfo).isNotNull();
        // Verify it registers the standard default old thresholds!
        assertThat(lteInfo.getThresholds()).isEqualTo(new int[]{-128, -118, -108, -98});

        // 3. Case B: LTE Cell with BOOSTED EARFCN (e.g., 800)
        org.mockito.Mockito.reset(mSimulatedCommandsVerifier);
        android.telephony.CellIdentityLte boostedCell =
                new android.telephony.CellIdentityLte(0, 0, 0, 800 /* earfcn */, new int[]{},
                        0, "", "", "", "", java.util.Collections.emptyList(), null);

        // Trigger boost evaluation for boosted band
        invokeUpdateServiceStateArfcnRsrpBoost(mServiceState, boostedCell);
        processAllMessages();

        // Verify boost is 6 dB in the ServiceState mock
        verify(mServiceState).setArfcnRsrpBoost(6);

        // Trigger a threshold registration criteria update
        mSsc.onDeviceIdleStateChanged(false);
        processAllFutureMessages();

        // Capture criteria and verify offset raw thresholds are registered
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                thresholdCaptor.capture(), isNull());

        capturedInfos = thresholdCaptor.getValue();
        lteInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                                == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP)
                .findFirst()
                .orElse(null);

        assertThat(lteInfo).isNotNull();
        // Verify it registers the raw offset thresholds [-122 - 6, -115 - 6, -105 - 6, -95 - 6]!
        assertThat(lteInfo.getThresholds()).isEqualTo(new int[]{-128, -121, -111, -101});
    }

    @Test
    public void testDynamicLteThresholdsAlignment_clamping() throws Exception {
        // 1. Setup Carrier Config with standard and boosted thresholds, and boosted ranges
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-128, -118, -108, -98});
        // Boosted thresholds (with a very low first threshold to trigger clamping)
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_BOOSTED_THRESHOLDS_INT_ARRAY,
                new int[]{-138, -115, -105, -95});
        mBundle.putStringArray(CarrierConfigManager.KEY_BOOSTED_LTE_EARFCNS_STRING_ARRAY,
                new String[]{"600-1200"});
        mBundle.putInt(CarrierConfigManager.KEY_LTE_EARFCNS_RSRP_BOOST_INT, 6);
        sendCarrierConfigUpdate();

        // 2. LTE Cell with BOOSTED EARFCN (e.g., 800)
        android.telephony.CellIdentityLte boostedCell =
                new android.telephony.CellIdentityLte(0, 0, 0, 800 /* earfcn */, new int[]{},
                        0, "", "", "", "", java.util.Collections.emptyList(), null);

        // Trigger boost evaluation
        invokeUpdateServiceStateArfcnRsrpBoost(mServiceState, boostedCell);
        processAllMessages();

        // Verify boost is 6 dB
        verify(mServiceState).setArfcnRsrpBoost(6);

        // Trigger a threshold registration criteria update
        mSsc.onDeviceIdleStateChanged(false);
        processAllFutureMessages();

        // Capture criteria and verify offset raw thresholds are registered with clamping
        ArgumentCaptor<List<SignalThresholdInfo>> thresholdCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(mSimulatedCommandsVerifier, atLeastOnce()).setSignalStrengthReportingCriteria(
                thresholdCaptor.capture(), isNull());

        List<SignalThresholdInfo> capturedInfos = thresholdCaptor.getValue();
        SignalThresholdInfo lteInfo = capturedInfos.stream()
                .filter(info -> info.getRadioAccessNetworkType()
                                == AccessNetworkConstants.AccessNetworkType.EUTRAN
                        && info.getSignalMeasurementType() == SIGNAL_MEASUREMENT_TYPE_RSRP)
                .findFirst()
                .orElse(null);

        assertThat(lteInfo).isNotNull();
        // Verify it registers the raw offset thresholds:
        // [-138 - 6, -115 - 6, -105 - 6, -95 - 6] -> [-144, -121, -111, -101]
        // Clamped to min RSRP (-140 dBm): [-140, -121, -111, -101]
        assertThat(lteInfo.getThresholds()).isEqualTo(new int[]{-140, -121, -111, -101});
    }

    @Test
    public void testIsSignificantChange_levelChanged() {
        SignalStrength ss1 = mock(SignalStrength.class);
        SignalStrength ss2 = mock(SignalStrength.class);
        doReturn(1).when(ss1).getLevel();
        doReturn(2).when(ss2).getLevel();
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();
    }

    @Test
    public void testIsSignificantChange_dbmChanged() {
        SignalStrength ss1 = mock(SignalStrength.class);
        SignalStrength ss2 = mock(SignalStrength.class);
        doReturn(1).when(ss1).getLevel();
        doReturn(1).when(ss2).getLevel();

        // dbm change >= 5
        doReturn(-100).when(ss1).getDbm();
        doReturn(-95).when(ss2).getDbm();
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // dbm change < 5
        doReturn(-100).when(ss1).getDbm();
        doReturn(-96).when(ss2).getDbm();
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isFalse();

        // Transition to/from invalid dbm
        doReturn(SignalStrength.INVALID).when(ss1).getDbm();
        doReturn(-100).when(ss2).getDbm();
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        doReturn(-100).when(ss1).getDbm();
        doReturn(SignalStrength.INVALID).when(ss2).getDbm();
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // Both invalid
        doReturn(SignalStrength.INVALID).when(ss1).getDbm();
        doReturn(SignalStrength.INVALID).when(ss2).getDbm();
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isFalse();
    }

    @Test
    public void testIsSignificantChange_lteQualityChanged() {
        SignalStrength ss1 = mock(SignalStrength.class);
        SignalStrength ss2 = mock(SignalStrength.class);
        doReturn(1).when(ss1).getLevel();
        doReturn(1).when(ss2).getLevel();
        doReturn(-100).when(ss1).getDbm();
        doReturn(-100).when(ss2).getDbm();

        // LTE RSRQ change >= 5
        CellSignalStrengthLte lte1 = new CellSignalStrengthLte(
                SignalStrength.INVALID, SignalStrength.INVALID, -10, 10,
                SignalStrength.INVALID, SignalStrength.INVALID);
        CellSignalStrengthLte lte2 = new CellSignalStrengthLte(
                SignalStrength.INVALID, SignalStrength.INVALID, -5, 10,
                SignalStrength.INVALID, SignalStrength.INVALID);
        doReturn(List.of(lte1)).when(ss1).getCellSignalStrengths(CellSignalStrengthLte.class);
        doReturn(List.of(lte2)).when(ss2).getCellSignalStrengths(CellSignalStrengthLte.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // LTE RSSNR change >= 5
        CellSignalStrengthLte lte3 = new CellSignalStrengthLte(
                SignalStrength.INVALID, SignalStrength.INVALID, -10, 15,
                SignalStrength.INVALID, SignalStrength.INVALID);
        doReturn(List.of(lte3)).when(ss2).getCellSignalStrengths(CellSignalStrengthLte.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // LTE change < 5
        CellSignalStrengthLte lte4 = new CellSignalStrengthLte(
                SignalStrength.INVALID, SignalStrength.INVALID, -9, 14,
                SignalStrength.INVALID, SignalStrength.INVALID);
        doReturn(List.of(lte4)).when(ss2).getCellSignalStrengths(CellSignalStrengthLte.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isFalse();
    }

    @Test
    public void testIsSignificantChange_nrQualityChanged() {
        SignalStrength ss1 = mock(SignalStrength.class);
        SignalStrength ss2 = mock(SignalStrength.class);
        doReturn(1).when(ss1).getLevel();
        doReturn(1).when(ss2).getLevel();
        doReturn(-100).when(ss1).getDbm();
        doReturn(-100).when(ss2).getDbm();

        // NR SS-RSRQ change >= 5
        CellSignalStrengthNr nr1 = new CellSignalStrengthNr(
                SignalStrength.INVALID, SignalStrength.INVALID,
                SignalStrength.INVALID, SignalStrength.INVALID, -10, 10);
        CellSignalStrengthNr nr2 = new CellSignalStrengthNr(SignalStrength.INVALID,
                SignalStrength.INVALID, SignalStrength.INVALID, SignalStrength.INVALID, -5, 10);
        doReturn(List.of(nr1)).when(ss1).getCellSignalStrengths(CellSignalStrengthNr.class);
        doReturn(List.of(nr2)).when(ss2).getCellSignalStrengths(CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // NR SS-SINR change >= 5
        CellSignalStrengthNr nr3 = new CellSignalStrengthNr(
                SignalStrength.INVALID, SignalStrength.INVALID,
                SignalStrength.INVALID, SignalStrength.INVALID, -10, 15);
        doReturn(List.of(nr3)).when(ss2).getCellSignalStrengths(CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // NR change < 5
        CellSignalStrengthNr nr4 = new CellSignalStrengthNr(
                SignalStrength.INVALID, SignalStrength.INVALID,
                SignalStrength.INVALID, SignalStrength.INVALID, -9, 14);
        doReturn(List.of(nr4)).when(ss2).getCellSignalStrengths(CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isFalse();
    }

    @Test
    public void testIsSignificantChange_ratTransition() {
        SignalStrength ss1 = mock(SignalStrength.class);
        SignalStrength ss2 = mock(SignalStrength.class);
        doReturn(1).when(ss1).getLevel();
        doReturn(1).when(ss2).getLevel();
        doReturn(-100).when(ss1).getDbm();
        doReturn(-100).when(ss2).getDbm();

        CellSignalStrengthLte lte = new CellSignalStrengthLte(
                SignalStrength.INVALID, SignalStrength.INVALID, -10, 10,
                SignalStrength.INVALID, SignalStrength.INVALID);
        CellSignalStrengthNr nr = new CellSignalStrengthNr(
                SignalStrength.INVALID, SignalStrength.INVALID,
                SignalStrength.INVALID, SignalStrength.INVALID, -10, 10);

        // LTE transition (has LTE -> no LTE)
        doReturn(List.of(lte)).when(ss1).getCellSignalStrengths(CellSignalStrengthLte.class);
        doReturn(List.of()).when(ss2).getCellSignalStrengths(CellSignalStrengthLte.class);
        doReturn(List.of()).when(ss1).getCellSignalStrengths(CellSignalStrengthNr.class);
        doReturn(List.of()).when(ss2).getCellSignalStrengths(CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // LTE transition (no LTE -> has LTE)
        doReturn(List.of()).when(ss1).getCellSignalStrengths(CellSignalStrengthLte.class);
        doReturn(List.of(lte)).when(ss2).getCellSignalStrengths(CellSignalStrengthLte.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // NR transition (has NR -> no NR)
        doReturn(List.of()).when(ss1).getCellSignalStrengths(CellSignalStrengthLte.class);
        doReturn(List.of()).when(ss2).getCellSignalStrengths(CellSignalStrengthLte.class);
        doReturn(List.of(nr)).when(ss1).getCellSignalStrengths(CellSignalStrengthNr.class);
        doReturn(List.of()).when(ss2).getCellSignalStrengths(CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // NR transition (no NR -> has NR)
        doReturn(List.of()).when(ss1).getCellSignalStrengths(CellSignalStrengthNr.class);
        doReturn(List.of(nr)).when(ss2).getCellSignalStrengths(CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();
    }

    @Test
    public void testIsSignificantChange_invalidTransitions() {
        SignalStrength ss1 = mock(SignalStrength.class);
        SignalStrength ss2 = mock(SignalStrength.class);
        doReturn(1).when(ss1).getLevel();
        doReturn(1).when(ss2).getLevel();
        doReturn(-100).when(ss1).getDbm();
        doReturn(-100).when(ss2).getDbm();
        doReturn(List.of()).when(ss1).getCellSignalStrengths(CellSignalStrengthLte.class);
        doReturn(List.of()).when(ss1).getCellSignalStrengths(CellSignalStrengthNr.class);
        doReturn(List.of()).when(ss2).getCellSignalStrengths(CellSignalStrengthLte.class);
        doReturn(List.of()).when(ss2).getCellSignalStrengths(CellSignalStrengthNr.class);

        // LTE RSRQ: INVALID -> VALID
        CellSignalStrengthLte lteInvalidRsrq = new CellSignalStrengthLte(
                SignalStrength.INVALID, SignalStrength.INVALID, SignalStrength.INVALID, 10,
                SignalStrength.INVALID, SignalStrength.INVALID);
        CellSignalStrengthLte lteValidRsrq = new CellSignalStrengthLte(
                SignalStrength.INVALID, SignalStrength.INVALID, -10, 10,
                SignalStrength.INVALID, SignalStrength.INVALID);
        doReturn(List.of(lteInvalidRsrq)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        doReturn(List.of(lteValidRsrq)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // LTE RSRQ: VALID -> INVALID
        doReturn(List.of(lteValidRsrq)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        doReturn(List.of(lteInvalidRsrq)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // LTE RSRQ: INVALID -> INVALID
        doReturn(List.of(lteInvalidRsrq)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        doReturn(List.of(lteInvalidRsrq)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isFalse();

        // LTE RSSNR: INVALID -> VALID
        CellSignalStrengthLte lteInvalidRssnr = new CellSignalStrengthLte(
                SignalStrength.INVALID, SignalStrength.INVALID, -10, SignalStrength.INVALID,
                SignalStrength.INVALID, SignalStrength.INVALID);
        CellSignalStrengthLte lteValidRssnr = new CellSignalStrengthLte(
                SignalStrength.INVALID, SignalStrength.INVALID, -10, 10,
                SignalStrength.INVALID, SignalStrength.INVALID);
        doReturn(List.of(lteInvalidRssnr)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        doReturn(List.of(lteValidRssnr)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // LTE RSSNR: VALID -> INVALID
        doReturn(List.of(lteValidRssnr)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        doReturn(List.of(lteInvalidRssnr)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // LTE RSSNR: INVALID -> INVALID
        doReturn(List.of(lteInvalidRssnr)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        doReturn(List.of(lteInvalidRssnr)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthLte.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isFalse();

        // Reset LTE to empty for NR tests
        doReturn(List.of()).when(ss1).getCellSignalStrengths(CellSignalStrengthLte.class);
        doReturn(List.of()).when(ss2).getCellSignalStrengths(CellSignalStrengthLte.class);

        // NR SS-RSRQ: INVALID -> VALID
        CellSignalStrengthNr nrInvalidSsRsrq = new CellSignalStrengthNr(
                SignalStrength.INVALID, SignalStrength.INVALID,
                SignalStrength.INVALID, SignalStrength.INVALID, SignalStrength.INVALID, 10);
        CellSignalStrengthNr nrValidSsRsrq = new CellSignalStrengthNr(
                SignalStrength.INVALID, SignalStrength.INVALID,
                SignalStrength.INVALID, SignalStrength.INVALID, -10, 10);
        doReturn(List.of(nrInvalidSsRsrq)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        doReturn(List.of(nrValidSsRsrq)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // NR SS-RSRQ: VALID -> INVALID
        doReturn(List.of(nrValidSsRsrq)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        doReturn(List.of(nrInvalidSsRsrq)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // NR SS-RSRQ: INVALID -> INVALID
        doReturn(List.of(nrInvalidSsRsrq)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        doReturn(List.of(nrInvalidSsRsrq)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isFalse();

        // NR SS-SINR: INVALID -> VALID
        CellSignalStrengthNr nrInvalidSsSinr = new CellSignalStrengthNr(
                SignalStrength.INVALID, SignalStrength.INVALID,
                SignalStrength.INVALID, SignalStrength.INVALID, -10, SignalStrength.INVALID);
        CellSignalStrengthNr nrValidSsSinr = new CellSignalStrengthNr(
                SignalStrength.INVALID, SignalStrength.INVALID,
                SignalStrength.INVALID, SignalStrength.INVALID, -10, 10);
        doReturn(List.of(nrInvalidSsSinr)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        doReturn(List.of(nrValidSsSinr)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // NR SS-SINR: VALID -> INVALID
        doReturn(List.of(nrValidSsSinr)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        doReturn(List.of(nrInvalidSsSinr)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isTrue();

        // NR SS-SINR: INVALID -> INVALID
        doReturn(List.of(nrInvalidSsSinr)).when(ss1).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        doReturn(List.of(nrInvalidSsSinr)).when(ss2).getCellSignalStrengths(
                CellSignalStrengthNr.class);
        assertThat(mSsc.isSignificantChange(ss1, ss2)).isFalse();
    }

    @Test
    public void testIsSignificantChange_nullInputs() {
        SignalStrength ss1 = mock(SignalStrength.class);
        assertThat(mSsc.isSignificantChange(ss1, null)).isTrue();
        assertThat(mSsc.isSignificantChange(null, null)).isFalse();
        assertThat(mSsc.isSignificantChange(null, ss1)).isTrue();
    }

    @Test
    public void testCarrierConfigChange_debounced() {
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-128, -118, -108, -98});
        sendCarrierConfigUpdate();
        org.mockito.Mockito.reset(mSimulatedCommandsVerifier);

        // Update bundle with new thresholds so criteria changes and passes duplicate check
        mBundle.putIntArray(CarrierConfigManager.KEY_LTE_RSRP_THRESHOLDS_INT_ARRAY,
                new int[]{-125, -115, -105, -95});

        // Fire 5 carrier config changes in rapid succession
        for (int i = 0; i < 5; i++) {
            mCarrierConfigChangeListener.onCarrierConfigChanged(PHONE_ID, ACTIVE_SUB_ID,
                    TelephonyManager.UNKNOWN_CARRIER_ID, TelephonyManager.UNKNOWN_CARRIER_ID);
        }

        // Process all delayed messages (past the 100ms debounce window)
        processAllFutureMessages();

        // Verify setSignalStrengthReportingCriteria was called exactly once
        verify(mSimulatedCommandsVerifier, org.mockito.Mockito.times(1))
                .setSignalStrengthReportingCriteria(anyList(), isNull());
    }

    @Test
    @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_RETURN_SIGNAL_STRENGTH_COPY)
    public void testGetSignalStrengthIsStaticCopy() {
        SignalStrength ss = new SignalStrength(
                new CellSignalStrengthCdma(),
                new CellSignalStrengthGsm(-53, 0, SignalStrength.INVALID),
                new CellSignalStrengthWcdma(),
                new CellSignalStrengthTdscdma(),
                new CellSignalStrengthLte(),
                new CellSignalStrengthNr());
        sendSignalStrength(ss);

        // Get the original SignalStrength and then update it in place.
        SignalStrength originalSignalStrength = mSsc.getSignalStrength();
        PersistableBundle carrierConfig = new PersistableBundle();
        carrierConfig.putIntArray(CarrierConfigManager.KEY_GSM_RSSI_THRESHOLDS_INT_ARRAY,
                new int[] {
                        -109, /* SIGNAL_STRENGTH_POOR */
                        -103, /* SIGNAL_STRENGTH_MODERATE */
                        -40, /* SIGNAL_STRENGTH_GOOD */
                        -30,  /* SIGNAL_STRENGTH_GREAT */
                });
        originalSignalStrength.updateLevel(carrierConfig, /* ss= */ null);

        // Get the SignalStrength again and verify it was not updated.
        SignalStrength maybeUpdateSignalStrength = mSsc.getSignalStrength();
        assertNotEquals(originalSignalStrength, maybeUpdateSignalStrength);
    }
}
