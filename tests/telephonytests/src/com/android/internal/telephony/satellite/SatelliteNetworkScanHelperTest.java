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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;

import android.content.Context;
import android.os.PersistableBundle;
import android.telephony.AccessNetworkConstants;
import android.telephony.CarrierConfigManager;
import android.telephony.NetworkScanRequest;
import android.telephony.RadioAccessSpecifier;
import android.telephony.satellite.SatelliteManager;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.List;
import java.util.Optional;

public class SatelliteNetworkScanHelperTest {

    @Mock private Context mContext;
    @Mock private SatelliteController mSatelliteController;
    @Mock private CarrierConfigManager mCarrierConfigManager;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        doReturn(Context.CARRIER_CONFIG_SERVICE).when(mContext)
                .getSystemServiceName(CarrierConfigManager.class);
        doReturn(mCarrierConfigManager).when(mContext)
                .getSystemService(Context.CARRIER_CONFIG_SERVICE);
    }

    @Test
    public void testBuildNetworkRequest_ValidConfig() {
        List<String> purchasablePlmns = List.of("12345");
        doReturn(purchasablePlmns).when(mSatelliteController).getPurchaseCapablePlmns(1);

        PersistableBundle carrierConfigs = createCarrierConfig("12345",
                new int[]{SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN},
                new int[]{1000, 2000});
        doReturn(carrierConfigs).when(mCarrierConfigManager).getConfigForSubId(1);

        Optional<NetworkScanRequest> requestOpt =
                SatelliteNetworkScanHelper.buildNetworkRequestForUpsellScan(
                        mContext, mSatelliteController, 1);

        assertNotNull(requestOpt);
        assertTrue(requestOpt.isPresent());
        NetworkScanRequest request = requestOpt.get();
        assertEquals(NetworkScanRequest.SCAN_TYPE_ONE_SHOT, request.getScanType());
        assertEquals(60, request.getMaxSearchTime());
        assertEquals(purchasablePlmns, request.getPlmns());

        RadioAccessSpecifier[] specs = request.getSpecifiers();
        assertNotNull(specs);
        assertEquals(1, specs.length);
        assertEquals(AccessNetworkConstants.AccessNetworkType.EUTRAN,
                specs[0].getRadioAccessNetwork());
        // In CL 2.B, bands are expected to be null as filtering/calculation is not implemented.
        assertNull(specs[0].getBands());
        assertArrayEquals(new int[]{1000, 2000}, specs[0].getChannels());
    }

    @Test
    public void testBuildNetworkRequest_NoConfig() {
        List<String> purchasablePlmns = List.of("12345");
        doReturn(purchasablePlmns).when(mSatelliteController).getPurchaseCapablePlmns(1);
        doReturn(null).when(mCarrierConfigManager).getConfigForSubId(1);

        // No fallback yet, so should return null
        Optional<NetworkScanRequest> requestOpt =
                SatelliteNetworkScanHelper.buildNetworkRequestForUpsellScan(
                        mContext, mSatelliteController, 1);
        assertNotNull(requestOpt);
        assertFalse(requestOpt.isPresent());
    }

    @Test
    public void testBuildNetworkRequest_Misconfiguration_MissingFreqs() {
        List<String> purchasablePlmns = List.of("12345");
        doReturn(purchasablePlmns).when(mSatelliteController).getPurchaseCapablePlmns(1);

        // Techs present, freqs missing
        PersistableBundle carrierConfigs = new PersistableBundle();
        PersistableBundle satelliteConfigs = new PersistableBundle();
        PersistableBundle plmnConfig = new PersistableBundle();
        plmnConfig.putIntArray(
                CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY,
                new int[]{SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN});
        satelliteConfigs.putPersistableBundle("12345", plmnConfig);
        carrierConfigs.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE, satelliteConfigs);
        doReturn(carrierConfigs).when(mCarrierConfigManager).getConfigForSubId(1);

        // No fallback yet, so should return null
        Optional<NetworkScanRequest> requestOpt =
                SatelliteNetworkScanHelper.buildNetworkRequestForUpsellScan(
                        mContext, mSatelliteController, 1);
        assertNotNull(requestOpt);
        assertFalse(requestOpt.isPresent());
    }

    @Test
    public void testBuildNetworkRequest_EmptyFreqs_ReturnsNull() {
        List<String> purchasablePlmns = List.of("12345");
        doReturn(purchasablePlmns).when(mSatelliteController).getPurchaseCapablePlmns(1);

        // Freqs is empty array (length 0)
        PersistableBundle carrierConfigs = createCarrierConfig("12345",
                new int[]{SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN},
                new int[]{});
        doReturn(carrierConfigs).when(mCarrierConfigManager).getConfigForSubId(1);

        Optional<NetworkScanRequest> requestOpt =
                SatelliteNetworkScanHelper.buildNetworkRequestForUpsellScan(
                        mContext, mSatelliteController, 1);
        assertNotNull(requestOpt);
        assertFalse(requestOpt.isPresent());
    }

    private PersistableBundle createCarrierConfig(String plmn, int[] techs, int[] freqs) {
        PersistableBundle carrierConfigs = new PersistableBundle();
        PersistableBundle satelliteConfigs = new PersistableBundle();
        PersistableBundle plmnConfig = new PersistableBundle();

        plmnConfig.putIntArray(
                CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY, techs);
        plmnConfig.putIntArray(
                CarrierConfigManager.KEY_SATELLITE_SUPPORTED_FREQUENCIES_INT_ARRAY, freqs);

        satelliteConfigs.putPersistableBundle(plmn, plmnConfig);
        carrierConfigs.putPersistableBundle(
                CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE, satelliteConfigs);
        return carrierConfigs;
    }
}
