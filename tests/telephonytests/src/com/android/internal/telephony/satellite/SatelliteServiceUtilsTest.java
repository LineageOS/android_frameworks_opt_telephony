/*
 * Copyright (C) 2023 The Android Open Source Project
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

import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_EMTC_NTN;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_LTE_DTC;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_NR_DTC;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_PROPRIETARY;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import android.os.PersistableBundle;
import android.telephony.CarrierConfigManager;
import android.telephony.AccessNetworkConstants;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.ServiceState;
import android.telephony.satellite.stub.NTRadioTechnology;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.Phone;
import com.android.internal.telephony.PhoneFactory;
import com.android.internal.telephony.TelephonyTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class SatelliteServiceUtilsTest extends TelephonyTest {
    private static final String TAG = "SatelliteServiceUtilsTest";
    private static final int SUB_ID = 0;
    private static final int SUB_ID1 = 1;
    @Mock private ServiceState mServiceState2;

    @Mock SatelliteControllerTest.TestSatelliteController mMockSatelliteController;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        MockitoAnnotations.initMocks(this);
        logd(TAG + " Setup!");

        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mPhone, mPhone2});
        when(mPhone.getServiceState()).thenReturn(mServiceState);
        when(mPhone.getSubId()).thenReturn(SUB_ID);
        when(mPhone.getPhoneId()).thenReturn(0);
        when(mPhone2.getServiceState()).thenReturn(mServiceState2);
        when(mPhone2.getSubId()).thenReturn(SUB_ID1);
        when(mPhone2.getPhoneId()).thenReturn(1);
        replaceInstance(SatelliteController.class, "sInstance", null,
                mMockSatelliteController);
    }

    @After
    public void tearDown() throws Exception {
        logd(TAG + " tearDown");
        super.tearDown();
    }

    @Test
    public void testParseSupportedSatelliteServicesFromPersistableBundle() {
        PersistableBundle supportedServicesBundle = new PersistableBundle();
        String plmn1 = "10101";
        String plmn2 = "10102";
        String plmn3 = "10103";
        String plmn4 = "";
        String plmn5 = "123456789";
        int[] supportedServicesForPlmn1 = {1, 2, 3};
        int[] supportedServicesForPlmn2 = {3, 4, 100};
        int[] expectedServicesForPlmn1 = {1, 2, 3};
        int[] expectedServicesForPlmn2 = {3, 4};

        // Parse an empty bundle
        Map<String, Set<Integer>> supportedServiceMap =
                SatelliteServiceUtils.parseSupportedSatelliteServices(supportedServicesBundle);
        assertTrue(supportedServiceMap.isEmpty());

        // Add some more fields
        supportedServicesBundle.putIntArray(plmn1, supportedServicesForPlmn1);
        supportedServicesBundle.putIntArray(plmn2, supportedServicesForPlmn2);
        supportedServicesBundle.putIntArray(plmn3, new int[0]);
        supportedServicesBundle.putIntArray(plmn4, supportedServicesForPlmn1);
        supportedServicesBundle.putIntArray(plmn5, supportedServicesForPlmn2);

        supportedServiceMap =
                SatelliteServiceUtils.parseSupportedSatelliteServices(supportedServicesBundle);
        assertEquals(3, supportedServiceMap.size());

        assertTrue(supportedServiceMap.containsKey(plmn1));
        Set<Integer> supportedServices = supportedServiceMap.get(plmn1);
        assertTrue(Arrays.equals(expectedServicesForPlmn1,
                supportedServices.stream()
                        .mapToInt(Integer::intValue)
                        .toArray()));

        assertTrue(supportedServiceMap.containsKey(plmn2));
        supportedServices = supportedServiceMap.get(plmn2);
        assertTrue(Arrays.equals(expectedServicesForPlmn2,
                supportedServices.stream()
                        .mapToInt(Integer::intValue)
                        .toArray()));

        assertTrue(supportedServiceMap.containsKey(plmn3));
        supportedServices = supportedServiceMap.get(plmn3);
        assertTrue(supportedServices.isEmpty());

        assertFalse(supportedServiceMap.containsKey(plmn4));
        assertFalse(supportedServiceMap.containsKey(plmn5));
    }

    @Test
    public void testMergeStrLists() {
        List<String> l1 = Arrays.asList("1", "2", "2");
        List<String> l2 = Arrays.asList("1", "3", "3");
        List<String> expectedMergedList = Arrays.asList("1", "2", "3");
        List<String> mergedList = SatelliteServiceUtils.mergeStrLists(l1, l2);
        assertEquals(expectedMergedList, mergedList);

        List<String> l3 = Arrays.asList("2", "3", "4");
        expectedMergedList = Arrays.asList("1", "2", "3", "4");
        mergedList = SatelliteServiceUtils.mergeStrLists(l1, l2, l3);
        assertEquals(expectedMergedList, mergedList);
    }

    @Test
    public void testIsCellularAvailable() {
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        when(mServiceState2.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(null);
        assertFalse(SatelliteServiceUtils.isCellularAvailable());

        when(mServiceState.getState()).thenReturn(ServiceState.STATE_EMERGENCY_ONLY);
        assertTrue(SatelliteServiceUtils.isCellularAvailable());

        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_EMERGENCY_ONLY);
        assertTrue(SatelliteServiceUtils.isCellularAvailable());

        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.isEmergencyOnly()).thenReturn(true);
        assertTrue(SatelliteServiceUtils.isCellularAvailable());

        NetworkRegistrationInfo dataNri = new NetworkRegistrationInfo.Builder()
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_HOME)
                .build();
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(dataNri);
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.isEmergencyOnly()).thenReturn(false);
        assertTrue(SatelliteServiceUtils.isCellularAvailable());

        dataNri = new NetworkRegistrationInfo.Builder()
                .setRegistrationState(NetworkRegistrationInfo.REGISTRATION_STATE_EMERGENCY)
                .build();
        when(mServiceState.getNetworkRegistrationInfo(anyInt(), anyInt())).thenReturn(dataNri);
        when(mServiceState.getState()).thenReturn(ServiceState.STATE_OUT_OF_SERVICE);
        when(mServiceState2.isEmergencyOnly()).thenReturn(false);
        assertFalse(SatelliteServiceUtils.isCellularAvailable());
    }

    @Test
    public void testIsSatelliteTechSupported() {
        assertTrue(SatelliteServiceUtils.isSatelliteTechSupported(NT_RADIO_TECHNOLOGY_NB_IOT_NTN));
        assertTrue(SatelliteServiceUtils.isSatelliteTechSupported(NT_RADIO_TECHNOLOGY_LTE_DTC));
        assertTrue(SatelliteServiceUtils.isSatelliteTechSupported(NT_RADIO_TECHNOLOGY_NR_DTC));
        assertTrue(SatelliteServiceUtils.isSatelliteTechSupported(NT_RADIO_TECHNOLOGY_NR_NTN));
        assertFalse(
                SatelliteServiceUtils.isSatelliteTechSupported(NT_RADIO_TECHNOLOGY_PROPRIETARY));
        assertFalse(SatelliteServiceUtils.isSatelliteTechSupported(NT_RADIO_TECHNOLOGY_EMTC_NTN));
        assertFalse(SatelliteServiceUtils.isSatelliteTechSupported(NT_RADIO_TECHNOLOGY_EMTC_NTN));
    }

    @Test
    public void testIsSatellitePlmn() {
        int subId = 1;
        logd("testIsSatellitePlmn: set all PLMN set empty");
        when(mMockSatelliteController.getAllPlmnSet())
                .thenReturn(new HashSet<>(new ArrayList<>()));
        assertFalse(SatelliteServiceUtils.isSatellitePlmn(subId, mServiceState));

        logd("testIsSatellitePlmn: registered PLMN is null");
        NetworkRegistrationInfo nri = new NetworkRegistrationInfo.Builder()
                .setRegisteredPlmn(null)
                .build();
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        assertFalse(SatelliteServiceUtils.isSatellitePlmn(subId, mServiceState));

        logd("testIsSatellitePlmn: cell identity is null");
        when(mMockSatelliteController.getAllPlmnSet()).thenReturn(
                new HashSet<>(List.of("120260")));
        nri = new NetworkRegistrationInfo.Builder()
                .setRegisteredPlmn("123456")
                .setCellIdentity(null)
                .build();
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        assertFalse(SatelliteServiceUtils.isSatellitePlmn(subId, mServiceState));

        logd("testIsSatellitePlmn: mcc and mnc are null");
        when(mCellIdentity.getMccString()).thenReturn(null);
        when(mCellIdentity.getMncString()).thenReturn(null);
        nri = new NetworkRegistrationInfo.Builder()
                .setRegisteredPlmn("123456")
                .setCellIdentity(mCellIdentity)
                .build();
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        assertFalse(SatelliteServiceUtils.isSatellitePlmn(subId, mServiceState));

        logd("testIsSatellitePlmn: cell identity and registered PLMN are null "
                + "but non-terrestrial network is true");
        nri = new NetworkRegistrationInfo.Builder()
                .setRegisteredPlmn(null)
                .setCellIdentity(null)
                .setIsNonTerrestrialNetwork(true)
                .build();
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        assertTrue(SatelliteServiceUtils.isSatellitePlmn(subId, mServiceState));

        logd("testIsSatellitePlmn: mccmnc equal to satellite PLMN");
        when(mCellIdentity.getMccString()).thenReturn("120");
        when(mCellIdentity.getMncString()).thenReturn("260");
        nri = new NetworkRegistrationInfo.Builder()
                .setRegisteredPlmn("123456")
                .setCellIdentity(mCellIdentity)
                .build();
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        assertTrue(SatelliteServiceUtils.isSatellitePlmn(subId, mServiceState));

        logd("testIsSatellitePlmn: registered PLMN equal to satellite PLMN");
        when(mCellIdentity.getMccString()).thenReturn("123");
        when(mCellIdentity.getMncString()).thenReturn("456");
        nri = new NetworkRegistrationInfo.Builder()
                .setRegisteredPlmn("120260")
                .setCellIdentity(mCellIdentity)
                .build();
        when(mServiceState.getNetworkRegistrationInfoListForTransportType(
                eq(AccessNetworkConstants.TRANSPORT_TYPE_WWAN)))
                .thenReturn(List.of(nri));
        assertTrue(SatelliteServiceUtils.isSatellitePlmn(subId, mServiceState));
    }

    @Test
    public void testToStubSatelliteTechnology() {
        android.hardware.radio.network.NetworkInfo halNetworkInfo =
                new android.hardware.radio.network.NetworkInfo();

        halNetworkInfo.satelliteTechnology =
                android.hardware.radio.network.SatelliteTechnology.SAT_TECH_NB_IOT_NTN;
        assertEquals(NTRadioTechnology.NB_IOT_NTN,
                SatelliteServiceUtils.toStubSatelliteTechnology(halNetworkInfo));

        halNetworkInfo.satelliteTechnology =
                android.hardware.radio.network.SatelliteTechnology.SAT_TECH_3GPP_NTN;
        assertEquals(NTRadioTechnology.NR_NTN,
                SatelliteServiceUtils.toStubSatelliteTechnology(halNetworkInfo));

        halNetworkInfo.satelliteTechnology =
                android.hardware.radio.network.SatelliteTechnology.SAT_TECH_DTC;
        halNetworkInfo.accessNetwork = AccessNetworkConstants.AccessNetworkType.EUTRAN;
        assertEquals(NTRadioTechnology.LTE_DTC,
                SatelliteServiceUtils.toStubSatelliteTechnology(halNetworkInfo));

        halNetworkInfo.accessNetwork = AccessNetworkConstants.AccessNetworkType.NGRAN;
        assertEquals(NTRadioTechnology.NR_DTC,
                SatelliteServiceUtils.toStubSatelliteTechnology(halNetworkInfo));

        halNetworkInfo.satelliteTechnology =
                android.hardware.radio.network.SatelliteTechnology.SAT_TECH_NONE;
        assertEquals(NTRadioTechnology.UNKNOWN,
                SatelliteServiceUtils.toStubSatelliteTechnology(halNetworkInfo));
    }

    @Test
    public void testGetSubscriptionConnectType() {
        // Case 1: Config returns valid value
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt(CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        when(mCarrierConfigManager.getConfigForSubId(eq(SUB_ID), any())).thenReturn(bundle);

        assertEquals(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL,
                SatelliteServiceUtils.getSubscriptionConnectType(mContext, SUB_ID));

        // Case 2: Config returns empty/null, should fallback to default (AUTOMATIC)
        when(mCarrierConfigManager.getConfigForSubId(eq(SUB_ID), any())).thenReturn(null);
        assertEquals(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC,
                SatelliteServiceUtils.getSubscriptionConnectType(mContext, SUB_ID));

        // Case 3: Empty bundle returned, should fallback to default (AUTOMATIC)
        PersistableBundle emptyBundle = new PersistableBundle();
        when(mCarrierConfigManager.getConfigForSubId(eq(SUB_ID), any())).thenReturn(emptyBundle);
        assertEquals(CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC,
                SatelliteServiceUtils.getSubscriptionConnectType(mContext, SUB_ID));
    }
}
