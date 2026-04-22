/*
 * Copyright (C) 2025 The Android Open Source Project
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

import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_LTE_DTC;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_NR_DTC;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN;
import static android.telephony.satellite.SatelliteManager.NT_RADIO_TECHNOLOGY_UNKNOWN;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.telephony.AccessNetworkConstants;
import android.telephony.SubscriptionManager;
import android.testing.AndroidTestingRunner;

import com.android.internal.telephony.TelephonyTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RunWith(AndroidTestingRunner.class)
public class SatellitePlmnNetworkInfoTest extends TelephonyTest {
    private static final String TAG = "SatellitePlmnNetworkInfoTest";

    private static final String PLMN_ALLOWED_1 = "11111";
    private static final String PLMN_DISALLOWED = "67890";
    private static final int[] ARFCNS = {100, 200};
    private static final int SUB_ID = 1;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        logd(TAG + " Setup!");
    }

    @After
    public void tearDown() throws Exception {
        logd(TAG + " tearDown");
        super.tearDown();
    }

    /**
     * Test NetworkInfo Builder and Getter
     */
    @Test
    public void testNetworkInfoBuilder() {
        SatellitePlmnNetworkInfo.NetworkInfo info =
                new SatellitePlmnNetworkInfo.NetworkInfo.Builder(PLMN_ALLOWED_1)
                        .setArfcns(ARFCNS)
                        .setAccessNetwork(AccessNetworkConstants.AccessNetworkType.EUTRAN)
                        .setSatelliteTechnology(NT_RADIO_TECHNOLOGY_NB_IOT_NTN)
                        .setHasSamePriorityAsTn(true)
                        .build();

        assertEquals(PLMN_ALLOWED_1, info.getPlmn());
        assertArrayEquals(ARFCNS, info.getArfcns());
        assertEquals(AccessNetworkConstants.AccessNetworkType.EUTRAN, info.getAccessNetwork());
        assertEquals(NT_RADIO_TECHNOLOGY_NB_IOT_NTN, info.getSatelliteTechnology());
        assertTrue(info.hasSamePriorityAsTn());
    }

    /**
     * Test for default value
     */
    @Test
    public void testNetworkInfoCreateWithDefaults() {
        SatellitePlmnNetworkInfo.NetworkInfo info =
                SatellitePlmnNetworkInfo.NetworkInfo.createWithDefaults(PLMN_ALLOWED_1);

        assertEquals(PLMN_ALLOWED_1, info.getPlmn());
        assertEquals(0, info.getArfcns().length);
        assertEquals(AccessNetworkConstants.AccessNetworkType.UNKNOWN, info.getAccessNetwork());
        assertEquals(NT_RADIO_TECHNOLOGY_UNKNOWN, info.getSatelliteTechnology());
        assertFalse(info.hasSamePriorityAsTn());
    }

    /**
     * Tests the conversion of the internal {@link SatellitePlmnNetworkInfo.NetworkInfo}
     * data to the HAL-defined {@link android.hardware.radio.network.NetworkInfo} object.
     */
    @Test
    public void testToHalNetworkInfo() {
        SatellitePlmnNetworkInfo.NetworkInfo info =
                new SatellitePlmnNetworkInfo.NetworkInfo.Builder(PLMN_ALLOWED_1)
                        .setArfcns(ARFCNS)
                        .setAccessNetwork(AccessNetworkConstants.AccessNetworkType.EUTRAN)
                        .setSatelliteTechnology(NT_RADIO_TECHNOLOGY_NB_IOT_NTN)
                        .build();

        android.hardware.radio.network.NetworkInfo halInfo = info.toHalNetworkInfo();

        assertEquals(PLMN_ALLOWED_1, halInfo.plmn);
        assertArrayEquals(ARFCNS, halInfo.arfcns);
        assertEquals(AccessNetworkConstants.AccessNetworkType.EUTRAN, halInfo.accessNetwork);
        assertEquals(NT_RADIO_TECHNOLOGY_NB_IOT_NTN, halInfo.satelliteTechnology);
    }

    /**
     * Verifies the integrity of {@link SatellitePlmnNetworkInfo} when initialized with
     * both allowed and disallowed PLMN lists.
     */
    @Test
    public void testSatellitePlmnNetworkInfoLists() {
        SatellitePlmnNetworkInfo.NetworkInfo allowed =
                SatellitePlmnNetworkInfo.NetworkInfo.createWithDefaults(PLMN_ALLOWED_1);
        SatellitePlmnNetworkInfo.NetworkInfo disallowed =
                SatellitePlmnNetworkInfo.NetworkInfo.createWithDefaults(PLMN_DISALLOWED);

        SatellitePlmnNetworkInfo satelliteInfo = new SatellitePlmnNetworkInfo(
                List.of(allowed), List.of(disallowed));

        assertEquals(1, satelliteInfo.getAllowedPlmns().size());
        assertEquals(PLMN_ALLOWED_1, satelliteInfo.getAllowedPlmns().get(0).getPlmn());
        assertEquals(1, satelliteInfo.getDisallowedPlmnsAsArray().length);
    }

    /**
     * Tests the comprehensive conversion of the {@link SatellitePlmnNetworkInfo} container
     * to the HAL-defined {@link android.hardware.radio.network.SatelliteNetworkInfo} structure.
     */
    @Test
    public void testToHalSatelliteNetworkInfo() {
        SatellitePlmnNetworkInfo.NetworkInfo allowed =
                SatellitePlmnNetworkInfo.NetworkInfo.createWithDefaults(PLMN_ALLOWED_1);
        SatellitePlmnNetworkInfo.NetworkInfo disallowed =
                SatellitePlmnNetworkInfo.NetworkInfo.createWithDefaults(PLMN_DISALLOWED);

        SatellitePlmnNetworkInfo satelliteInfo = new SatellitePlmnNetworkInfo(
                List.of(allowed), List.of(disallowed));

        android.hardware.radio.network.SatelliteNetworkInfo halSatelliteInfo =
                satelliteInfo.toHalSatelliteNetworkInfo();

        assertEquals(1, halSatelliteInfo.allowedPlmns.length);
        assertEquals(PLMN_ALLOWED_1, halSatelliteInfo.allowedPlmns[0].plmn);
        assertEquals(1, halSatelliteInfo.disallowedPlmns.length);
        assertEquals(PLMN_DISALLOWED, halSatelliteInfo.disallowedPlmns[0].plmn);
    }

    /**
     * Test {@link SatellitePlmnNetworkInfo#fromPlmn}, which is responsible for creating
     * a {@link SatellitePlmnNetworkInfo} instance from raw PLMN string lists.
     */
    @Test
    public void testFromPlmn() {
        Map<String, List<Integer>> supportedTechMap = new HashMap<>();
        supportedTechMap.put(PLMN_ALLOWED_1,
                List.of(NT_RADIO_TECHNOLOGY_LTE_DTC, NT_RADIO_TECHNOLOGY_NR_NTN));

        List<String> allowedPlmns = List.of(PLMN_ALLOWED_1);
        List<String> disallowedPlmns = List.of(PLMN_DISALLOWED);

        SatellitePlmnNetworkInfo info = SatellitePlmnNetworkInfo.fromPlmn(SUB_ID, allowedPlmns,
                disallowedPlmns, supportedTechMap);

        assertEquals(1, info.getDisallowedPlmns().size());
        assertEquals(PLMN_DISALLOWED, info.getDisallowedPlmns().get(0).getPlmn());
        assertEquals(2, info.getAllowedPlmns().size());
        assertEquals(PLMN_ALLOWED_1, info.getAllowedPlmns().get(0).getPlmn());
    }

    /**
     * Verifies that {@link SatellitePlmnNetworkInfo#fromPlmn} robustly handles edge cases
     * such as null inputs, empty strings, and PLMNs missing from the technology map.
     */
    @Test
    public void testFromPlmn_EdgeCases() {
        Map<String, List<Integer>> supportedTechMap = new HashMap<>();
        supportedTechMap.put(PLMN_ALLOWED_1, List.of(NT_RADIO_TECHNOLOGY_LTE_DTC));

        SatellitePlmnNetworkInfo info = SatellitePlmnNetworkInfo.fromPlmn(SUB_ID, null, null,
                supportedTechMap);
        assertEquals(0, info.getAllowedPlmns().size());
        assertEquals(0, info.getDisallowedPlmns().size());

        info = SatellitePlmnNetworkInfo.fromPlmn(SUB_ID, List.of(""), List.of(""),
                supportedTechMap);
        assertEquals(0, info.getAllowedPlmns().size());
        assertEquals(0, info.getDisallowedPlmns().size());

        info = SatellitePlmnNetworkInfo.fromPlmn(SUB_ID, List.of("UnknownPlmn"), List.of(),
                supportedTechMap);
        assertEquals(0, info.getAllowedPlmns().size());
    }

    /**
     * Verifies that {@link SatellitePlmnNetworkInfo#fromPlmn} returns empty lists when
     * an invalid subscription ID is provided.
     */
    @Test
    public void testFromPlmn_InvalidSubId() {
        Map<String, List<Integer>> supportedTechMap = new HashMap<>();
        supportedTechMap.put(PLMN_ALLOWED_1, List.of(NT_RADIO_TECHNOLOGY_LTE_DTC));

        SatellitePlmnNetworkInfo info = SatellitePlmnNetworkInfo.fromPlmn(
                SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                List.of(PLMN_ALLOWED_1), List.of(PLMN_DISALLOWED), supportedTechMap);

        assertEquals(0, info.getAllowedPlmns().size());
        assertEquals(0, info.getDisallowedPlmns().size());
    }

    /**
     * Verifies that framework-defined SatelliteTechnology constants correctly map to
     * HAL-defined SatelliteTechnology constants during HAL network info conversion.
     */
    @Test
    public void testToHalSatelliteTechnology_Mappings() {
        SatellitePlmnNetworkInfo.NetworkInfo nbIotNtn =
                new SatellitePlmnNetworkInfo.NetworkInfo.Builder("123")
                        .setSatelliteTechnology(NT_RADIO_TECHNOLOGY_NB_IOT_NTN).build();
        assertEquals(android.hardware.radio.network.SatelliteTechnology.SAT_TECH_NB_IOT_NTN,
                nbIotNtn.toHalNetworkInfo().satelliteTechnology);

        SatellitePlmnNetworkInfo.NetworkInfo lteDtc =
                new SatellitePlmnNetworkInfo.NetworkInfo.Builder("123")
                        .setSatelliteTechnology(NT_RADIO_TECHNOLOGY_LTE_DTC)
                        .build();
        assertEquals(android.hardware.radio.network.SatelliteTechnology.SAT_TECH_DTC,
                lteDtc.toHalNetworkInfo().satelliteTechnology);

        SatellitePlmnNetworkInfo.NetworkInfo nrDtc =
                new SatellitePlmnNetworkInfo.NetworkInfo.Builder("123")
                        .setSatelliteTechnology(NT_RADIO_TECHNOLOGY_NR_DTC).build();
        assertEquals(android.hardware.radio.network.SatelliteTechnology.SAT_TECH_DTC,
                nrDtc.toHalNetworkInfo().satelliteTechnology);

        SatellitePlmnNetworkInfo.NetworkInfo nrNtn =
                new SatellitePlmnNetworkInfo.NetworkInfo.Builder("123")
                        .setSatelliteTechnology(NT_RADIO_TECHNOLOGY_NR_NTN).build();
        assertEquals(android.hardware.radio.network.SatelliteTechnology.SAT_TECH_3GPP_NTN,
                nrNtn.toHalNetworkInfo().satelliteTechnology);

        SatellitePlmnNetworkInfo.NetworkInfo unknown =
                new SatellitePlmnNetworkInfo.NetworkInfo.Builder("123")
                        .setSatelliteTechnology(NT_RADIO_TECHNOLOGY_UNKNOWN).build();
        assertEquals(android.hardware.radio.network.SatelliteTechnology.SAT_TECH_NONE,
                unknown.toHalNetworkInfo().satelliteTechnology);
    }

    /**
     * Verifies that {@link SatellitePlmnNetworkInfo#fromPlmn} correctly maps satellite
     * technologies to their corresponding AccessNetworkType values (e.g., EUTRAN, NGRAN).
     */
    @Test
    public void testFromPlmn_AccessNetworkMappings() {
        Map<String, List<Integer>> supportedTechMap = new HashMap<>();
        supportedTechMap.put(PLMN_ALLOWED_1,
                List.of(NT_RADIO_TECHNOLOGY_NB_IOT_NTN, NT_RADIO_TECHNOLOGY_NR_NTN,
                        NT_RADIO_TECHNOLOGY_LTE_DTC, NT_RADIO_TECHNOLOGY_NR_DTC,
                        NT_RADIO_TECHNOLOGY_UNKNOWN));

        SatellitePlmnNetworkInfo info = SatellitePlmnNetworkInfo.fromPlmn(SUB_ID,
                List.of(PLMN_ALLOWED_1), null, supportedTechMap);
        assertEquals(5, info.getAllowedPlmns().size());

        SatellitePlmnNetworkInfo.NetworkInfo nbIot = info.getAllowedPlmns().get(0);
        assertEquals(NT_RADIO_TECHNOLOGY_NB_IOT_NTN, nbIot.getSatelliteTechnology());
        assertEquals(AccessNetworkConstants.AccessNetworkType.EUTRAN, nbIot.getAccessNetwork());

        SatellitePlmnNetworkInfo.NetworkInfo nrNtn = info.getAllowedPlmns().get(1);
        assertEquals(NT_RADIO_TECHNOLOGY_NR_NTN, nrNtn.getSatelliteTechnology());
        assertEquals(AccessNetworkConstants.AccessNetworkType.NGRAN, nrNtn.getAccessNetwork());

        SatellitePlmnNetworkInfo.NetworkInfo lteDtc = info.getAllowedPlmns().get(2);
        assertEquals(NT_RADIO_TECHNOLOGY_LTE_DTC, lteDtc.getSatelliteTechnology());
        assertEquals(AccessNetworkConstants.AccessNetworkType.EUTRAN, lteDtc.getAccessNetwork());

        SatellitePlmnNetworkInfo.NetworkInfo nrDtc = info.getAllowedPlmns().get(3);
        assertEquals(NT_RADIO_TECHNOLOGY_NR_DTC, nrDtc.getSatelliteTechnology());
        assertEquals(AccessNetworkConstants.AccessNetworkType.NGRAN, nrDtc.getAccessNetwork());

        SatellitePlmnNetworkInfo.NetworkInfo unknown = info.getAllowedPlmns().get(4);
        assertEquals(NT_RADIO_TECHNOLOGY_UNKNOWN, unknown.getSatelliteTechnology());
        assertEquals(AccessNetworkConstants.AccessNetworkType.UNKNOWN, unknown.getAccessNetwork());
    }

    /**
     * Verifies defensive programming concepts within {@link SatellitePlmnNetworkInfo},
     * such as immutability of returned lists and enforcement of non-null parameters.
     */
    @Test
    public void testImmutabilityAndValidation() {
        SatellitePlmnNetworkInfo info = SatellitePlmnNetworkInfo.fromPlmn(SUB_ID, List.of(),
                List.of(), new HashMap<>());

        boolean threw = false;
        try {
            info.getAllowedPlmns().add(
                    SatellitePlmnNetworkInfo.NetworkInfo.createWithDefaults("123"));
        } catch (UnsupportedOperationException e) {
            threw = true;
        }
        assertTrue(threw);

        threw = false;
        try {
            new SatellitePlmnNetworkInfo(null, List.of());
        } catch (NullPointerException e) {
            threw = true;
        }
        assertTrue(threw);
    }

    /**
     * Tests the copy constructor of the {@link SatellitePlmnNetworkInfo.NetworkInfo.Builder}
     * to ensure all properties are properly duplicated.
     */
    @Test
    public void testNetworkInfoBuilderCopyConstructor() {
        SatellitePlmnNetworkInfo.NetworkInfo original =
                new SatellitePlmnNetworkInfo.NetworkInfo.Builder(PLMN_ALLOWED_1)
                        .setArfcns(ARFCNS)
                        .setAccessNetwork(AccessNetworkConstants.AccessNetworkType.EUTRAN)
                        .setSatelliteTechnology(NT_RADIO_TECHNOLOGY_NB_IOT_NTN)
                        .setHasSamePriorityAsTn(true)
                        .build();

        SatellitePlmnNetworkInfo.NetworkInfo copy =
                new SatellitePlmnNetworkInfo.NetworkInfo.Builder(original).build();

        assertEquals(original.getPlmn(), copy.getPlmn());
        assertArrayEquals(original.getArfcns(), copy.getArfcns());
        assertEquals(original.getAccessNetwork(), copy.getAccessNetwork());
        assertEquals(original.getSatelliteTechnology(), copy.getSatelliteTechnology());
        assertEquals(original.hasSamePriorityAsTn(), copy.hasSamePriorityAsTn());
    }

    /**
     * Verifies that the toString methods generate meaningful representations
     * containing expected key properties.
     */
    @Test
    public void testToString() {
        SatellitePlmnNetworkInfo.NetworkInfo info =
                SatellitePlmnNetworkInfo.NetworkInfo.createWithDefaults(PLMN_ALLOWED_1);
        assertTrue(info.toString().contains(PLMN_ALLOWED_1));

        SatellitePlmnNetworkInfo container = new SatellitePlmnNetworkInfo(List.of(info), List.of());
        assertTrue(container.toString().contains("mAllowedPlmns"));
    }
}
