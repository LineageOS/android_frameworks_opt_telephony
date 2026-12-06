/*
 * Copyright (C) 2024 The Android Open Source Project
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

import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID;
import static android.telephony.CarrierConfigManager.SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED;
import static android.telephony.NetworkRegistrationInfo.SERVICE_TYPE_DATA;
import static android.telephony.NetworkRegistrationInfo.SERVICE_TYPE_SMS;
import static android.telephony.NetworkRegistrationInfo.SERVICE_TYPE_VOICE;

import static junit.framework.Assert.assertNotNull;
import static junit.framework.TestCase.assertFalse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

import android.content.Context;
import android.telephony.CarrierConfigManager;
import android.testing.AndroidTestingRunner;

import androidx.test.InstrumentationRegistry;

import com.android.internal.telephony.TelephonyConfigData;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.protobuf.ByteString;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockitoAnnotations;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RunWith(AndroidTestingRunner.class)
public class SatelliteConfigParserTest extends TelephonyTest {

    private static final String PLMN_310160 = "310160";
    private static final String PLMN_310220 = "310220";
    private static final String PLMN_310260 = "310260";
    private static final String PLMN_45005  = "45060";
    private static final String PLMN_310210  = "310210";
    private static final String PLMN_310211  = "310211";

    private static final String COUNTRY_US = "US";
    private static final String COUNTRY_IN = "IN";

    private byte[] mBytesProtoBuffer;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        MockitoAnnotations.initMocks(this);
        logd(TAG + " Setup!");

        TelephonyConfigData.TelephonyConfigProto.Builder telephonyConfigBuilder =
                TelephonyConfigData.TelephonyConfigProto.newBuilder();
        TelephonyConfigData.SatelliteConfigProto.Builder satelliteConfigBuilder =
                TelephonyConfigData.SatelliteConfigProto.newBuilder();

        // version
        satelliteConfigBuilder.setVersion(4);

        // carrierroamingconfig
        TelephonyConfigData.CarrierRoamingConfigProto.Builder carrierRoamingConfigBuilder =
                TelephonyConfigData.CarrierRoamingConfigProto.newBuilder();
        carrierRoamingConfigBuilder.setMaxAllowedDataMode(
                SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);
        carrierRoamingConfigBuilder.addDeviceSatellitePlmn(PLMN_310160);
        carrierRoamingConfigBuilder.addDeviceSatellitePlmn(PLMN_310210);
        carrierRoamingConfigBuilder.addDeviceSatellitePlmn(PLMN_310220);
        carrierRoamingConfigBuilder.setOverrideWfcRoamingModeWhileUsingNtn(true);
        satelliteConfigBuilder.setCarrierRoamingConfig(carrierRoamingConfigBuilder);

        // carriersupportedservices
        TelephonyConfigData.CarrierSupportedSatelliteServicesProto.Builder
                carrierSupportedSatelliteServiceBuilder =
                TelephonyConfigData.CarrierSupportedSatelliteServicesProto.newBuilder();

        // carriersupportedservices#carrier_id
        carrierSupportedSatelliteServiceBuilder.setCarrierId(1);
        carrierSupportedSatelliteServiceBuilder.setAttachSupported(true);
        carrierSupportedSatelliteServiceBuilder.setDataSupportMode(1);
        carrierSupportedSatelliteServiceBuilder.setNtnConnectType(0);
        carrierSupportedSatelliteServiceBuilder.setEmergencyMessagingSupported(true);
        carrierSupportedSatelliteServiceBuilder.setEntitlementSupported(true);
        carrierSupportedSatelliteServiceBuilder.setEntitlementServerUrl("https://test.url");
        carrierSupportedSatelliteServiceBuilder.setConnectionHysteresisSec(30);
        carrierSupportedSatelliteServiceBuilder.setSatelliteNetworkAttachControlledWithFplmn(true);
        carrierSupportedSatelliteServiceBuilder.setUpsellSupported(true);

        // carriersupportedservices#providercapability
        TelephonyConfigData.SatelliteProviderCapabilityProto.Builder
                satelliteProviderCapabilityBuilder =
                TelephonyConfigData.SatelliteProviderCapabilityProto.newBuilder();
        satelliteProviderCapabilityBuilder.setCarrierPlmn(PLMN_310160);
        satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_VOICE);
        satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_DATA);
        satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_SMS);
        satelliteProviderCapabilityBuilder.setNtnConnectType(CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        satelliteProviderCapabilityBuilder.setNtnEmergencyCallToSatelliteHandover(1);
        carrierSupportedSatelliteServiceBuilder.addSupportedSatelliteProviderCapabilities(
                satelliteProviderCapabilityBuilder);

        TelephonyConfigData.SatelliteProviderCapabilityProto.Builder
                satelliteProviderCapabilityBuilder2 =
                TelephonyConfigData.SatelliteProviderCapabilityProto.newBuilder();
        satelliteProviderCapabilityBuilder2.setCarrierPlmn(PLMN_310220);
        satelliteProviderCapabilityBuilder2.addAllowedServices(SERVICE_TYPE_SMS);
        carrierSupportedSatelliteServiceBuilder.addSupportedSatelliteProviderCapabilities(
                satelliteProviderCapabilityBuilder2);

        satelliteConfigBuilder.addCarrierSupportedSatelliteServices(
                carrierSupportedSatelliteServiceBuilder);

        // satelliteregion
        TelephonyConfigData.SatelliteRegionProto.Builder satelliteRegionBuilder =
                TelephonyConfigData.SatelliteRegionProto.newBuilder();
        String testS2Content = "0123456789", testSatelliteAccessConfigContent = "sac";
        satelliteRegionBuilder.setS2CellFile(ByteString.copyFrom(testS2Content.getBytes()));
        satelliteRegionBuilder.setSatelliteAccessConfigFile(
                ByteString.copyFrom(testSatelliteAccessConfigContent.getBytes()));
        satelliteRegionBuilder.addCountryCodes(COUNTRY_US);
        satelliteRegionBuilder.setIsAllowed(true);
        satelliteConfigBuilder.setDeviceSatelliteRegion(satelliteRegionBuilder);

        telephonyConfigBuilder.setSatellite(satelliteConfigBuilder);

        TelephonyConfigData.TelephonyConfigProto telephonyConfigData =
                telephonyConfigBuilder.build();
        mBytesProtoBuffer = telephonyConfigData.toByteArray();
    }

    @After
    public void tearDown() throws Exception {
        logd(TAG + " tearDown");
        super.tearDown();
    }

    @Test
    public void testGetAllSatellitePlmnsFromDevice() {
        List<String> matchedList = new ArrayList<>();
        matchedList.add(PLMN_310160);
        matchedList.add(PLMN_310210);
        matchedList.add(PLMN_310220);

        List<String> unmatchedList = new ArrayList<>();
        unmatchedList.add(PLMN_310160);
        unmatchedList.add(PLMN_310210);
        unmatchedList.add(PLMN_45005);

        SatelliteConfigParser satelliteConfigParserNull = new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserNull);
        assertNull(satelliteConfigParserNull.getConfig());

        SatelliteConfigParser satelliteConfigParserPlaceHolder =
                new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserPlaceHolder);
        assertNull(satelliteConfigParserPlaceHolder.getConfig());

        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);

        List<String> parsedList1 =
                new ArrayList<>(satelliteConfigParser.getConfig().getDeviceSatelliteProviderList());
        Collections.sort(parsedList1);
        Collections.sort(matchedList);
        Collections.sort(unmatchedList);

        assertEquals(matchedList, parsedList1);
        assertNotEquals(unmatchedList, parsedList1);
    }

    @Test
    public void testGetAllSatellitePlmnsForCarrier() {
        List<String> compareList_cid1 = new ArrayList<>();
        compareList_cid1.add(PLMN_310160);
        compareList_cid1.add(PLMN_310220);
        List<String> compareList_cid_placeholder = new ArrayList<>();
        compareList_cid_placeholder.add(PLMN_310260);
        compareList_cid_placeholder.add(PLMN_45005);


        SatelliteConfigParser satelliteConfigParserNull = new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserNull);
        assertNull(satelliteConfigParserNull.getConfig());

        SatelliteConfigParser satelliteConfigParserPlaceHolder =
                new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserPlaceHolder);
        assertNull(satelliteConfigParserPlaceHolder.getConfig());

        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);

        List<String> parsedList1 = satelliteConfigParser.getConfig()
                .getAllSatellitePlmnsForCarrier(1);
        Collections.sort(compareList_cid1);
        Collections.sort(compareList_cid_placeholder);
        Collections.sort(parsedList1);

        assertEquals(compareList_cid1, parsedList1);
        assertNotEquals(compareList_cid_placeholder, parsedList1);

        List<String> parsedList2 = satelliteConfigParser.getConfig()
                .getAllSatellitePlmnsForCarrier(0);
        assertEquals(0, parsedList2.size());
    }

    @Test
    public void testGetSupportedSatelliteServices() {
        Map<String, Set<Integer>> compareMapCarrierId1 = new HashMap<>();
        Set<Integer> compareSet310160 = new HashSet<>();
        compareSet310160.add(SERVICE_TYPE_VOICE);
        compareSet310160.add(SERVICE_TYPE_DATA);
        compareSet310160.add(SERVICE_TYPE_SMS);
        compareMapCarrierId1.put(PLMN_310160, compareSet310160);

        Set<Integer> compareSet310220 = new HashSet<>();
        compareSet310220.add(SERVICE_TYPE_SMS);
        compareMapCarrierId1.put(PLMN_310220, compareSet310220);

        SatelliteConfigParser satelliteConfigParserNull = new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserNull);
        assertNull(satelliteConfigParserNull.getConfig());

        SatelliteConfigParser satelliteConfigParserPlaceholder =
                new SatelliteConfigParser("test".getBytes());
        assertNotNull(satelliteConfigParserPlaceholder);
        assertNull(satelliteConfigParserPlaceholder.getConfig());

        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        Map<String, Set<Integer>> parsedMap1 = satelliteConfigParser.getConfig()
                .getSupportedSatelliteServices(0);
        Map<String, Set<Integer>> parsedMap2 = satelliteConfigParser.getConfig()
                .getSupportedSatelliteServices(1);
        assertEquals(0, parsedMap1.size());
        assertEquals(2, parsedMap2.size());
        assertEquals(compareMapCarrierId1, parsedMap2);
    }

    @Test
    public void testGetDeviceSatelliteCountryCodes() {
        List<String> compareList_countryCodes = new ArrayList<>();
        compareList_countryCodes.add(COUNTRY_US);
        Collections.sort(compareList_countryCodes);

        List<String> compareList_countryCodes_placeholder = new ArrayList<>();
        compareList_countryCodes_placeholder.add(COUNTRY_US);
        compareList_countryCodes_placeholder.add(COUNTRY_IN);
        Collections.sort(compareList_countryCodes_placeholder);

        SatelliteConfigParser satelliteConfigParserNull = new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserNull);
        assertNull(satelliteConfigParserNull.getConfig());

        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        List<String> tempList = satelliteConfigParser.getConfig().getDeviceSatelliteCountryCodes();
        List<String> parsedList = new ArrayList<>(tempList);
        Collections.sort(parsedList);

        assertEquals(compareList_countryCodes, parsedList);
        assertNotEquals(compareList_countryCodes_placeholder, parsedList);
    }

    @Test
    public void testGetSatelliteS2CellFile() {
        SatelliteConfigParser spySatelliteConfigParserNull = spy(
                new SatelliteConfigParser((byte[]) null));
        assertNotNull(spySatelliteConfigParserNull);
        assertNull(spySatelliteConfigParserNull.getConfig());

        SatelliteConfigParser spySatelliteConfigParserPlaceholder =
                spy(new SatelliteConfigParser("test".getBytes()));
        assertNotNull(spySatelliteConfigParserPlaceholder);
        assertNull(spySatelliteConfigParserPlaceholder.getConfig());

        SatelliteConfigParser spySatelliteConfigParser =
                spy(new SatelliteConfigParser(mBytesProtoBuffer));
        assertNotNull(spySatelliteConfigParser.getDomain());
        assertNotNull(spySatelliteConfigParser.getConfig());

        SatelliteConfig mockedSatelliteConfig = mock(SatelliteConfig.class);
        File mMockSatS2File = mock(File.class);
        doReturn(mMockSatS2File).when(mockedSatelliteConfig).getSatelliteS2CellFile(any());
        doReturn(mockedSatelliteConfig).when(spySatelliteConfigParser).getConfig();
        assertEquals(
                mMockSatS2File,
                spySatelliteConfigParser.getConfig().getSatelliteS2CellFile(mContext));
    }

    @Test
    public void testSatelliteS2FileParsing() {
        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());

        Context instrumentationContext = InstrumentationRegistry.getContext();
        File actualS2File =
                satelliteConfigParser.getConfig().getSatelliteS2CellFile(instrumentationContext);
        logd("actualS2File's path: " + actualS2File.getAbsolutePath());
        assertNotNull(actualS2File);
        assertTrue(actualS2File.exists());

        // Verify the content of actualS2File
        InputStream inputStream = null;
        try {
            inputStream = new FileInputStream(actualS2File);
            byte[] buffer = new byte[inputStream.available()];
            inputStream.read(buffer);
            String actualS2FileContent = new String(buffer);
            assertNotNull(actualS2FileContent);
            assertFalse(actualS2FileContent.isEmpty());
            assertEquals("0123456789", actualS2FileContent);
        } catch (IOException e) {
            fail("Failed to read file content: " + e.getMessage());
        } finally {
            try {
                if (inputStream != null) {
                    inputStream.close();
                }
            } catch (IOException e) {
                fail("Failed to close input stream: " + e.getMessage());
            }
        }
    }

    @Test
    public void testGetSatelliteAccessAllow() {
        SatelliteConfigParser satelliteConfigParserNull = new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserNull);
        assertNull(satelliteConfigParserNull.getConfig());

        SatelliteConfigParser satelliteConfigParserPlaceholder =
                new SatelliteConfigParser("test".getBytes());
        assertNotNull(satelliteConfigParserPlaceholder);
        assertNull(satelliteConfigParserPlaceholder.getConfig());

        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertTrue(satelliteConfigParser.getConfig().isSatelliteDataForAllowedRegion());
    }

    @Test
    public void testGetSatelliteAccessConfigJsonFile() {
        SatelliteConfigParser spySatelliteConfigParserNull =
                spy(new SatelliteConfigParser((byte[]) null));
        assertNotNull(spySatelliteConfigParserNull);
        assertNull(spySatelliteConfigParserNull.getConfig());

        SatelliteConfigParser spySatelliteConfigParserPlaceholder =
                spy(new SatelliteConfigParser("test".getBytes()));
        assertNotNull(spySatelliteConfigParserPlaceholder);
        assertNull(spySatelliteConfigParserPlaceholder.getConfig());

        SatelliteConfigParser spySatelliteConfigParser =
                spy(new SatelliteConfigParser(mBytesProtoBuffer));
        assertNotNull(spySatelliteConfigParser.getConfig());

        SatelliteConfig mockedSatelliteConfig = mock(SatelliteConfig.class);
        File mMockSatelliteAccessConfigFile = mock(File.class);
        doReturn(mMockSatelliteAccessConfigFile)
                .when(mockedSatelliteConfig)
                .getSatelliteAccessConfigJsonFile(any());
        doReturn(mockedSatelliteConfig).when(spySatelliteConfigParser).getConfig();
        assertEquals(
                mMockSatelliteAccessConfigFile,
                spySatelliteConfigParser.getConfig().getSatelliteAccessConfigJsonFile(mContext));
    }

    @Test
    public void testSatelliteAccessConfigJsonFileParsing() {
        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());

        Context instrumentationContext = InstrumentationRegistry.getContext();
        File actualSatelliteAccessConfigFile =
                satelliteConfigParser
                        .getConfig()
                        .getSatelliteAccessConfigJsonFile(instrumentationContext);
        logd(
                "actualSatelliteAccessConfigFile's path: "
                        + actualSatelliteAccessConfigFile.getAbsolutePath());
        assertNotNull(actualSatelliteAccessConfigFile);
        assertTrue(actualSatelliteAccessConfigFile.exists());

        // Verify the content of actualSatelliteAccessConfigFile
        InputStream inputStream = null;
        try {
            inputStream = new FileInputStream(actualSatelliteAccessConfigFile);
            byte[] buffer = new byte[inputStream.available()];
            inputStream.read(buffer);
            String actualSatelliteAccessConfigFileContent = new String(buffer);
            assertNotNull(actualSatelliteAccessConfigFileContent);
            assertFalse(actualSatelliteAccessConfigFileContent.isEmpty());
            assertEquals("sac", actualSatelliteAccessConfigFileContent);
        } catch (IOException e) {
            fail("Failed to read file content: " + e.getMessage());
        } finally {
            try {
                if (inputStream != null) {
                    inputStream.close();
                }
            } catch (IOException e) {
                fail("Failed to close input stream: " + e.getMessage());
            }
        }
    }

    @Test
    public void testGetSatelliteConfigVersion() {
        SatelliteConfigParser satelliteConfigParserNull = new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserNull);
        assertNull(satelliteConfigParserNull.getConfig());

        SatelliteConfigParser satelliteConfigParserPlaceholder =
                new SatelliteConfigParser("test".getBytes());
        assertNotNull(satelliteConfigParserPlaceholder);
        assertNull(satelliteConfigParserPlaceholder.getConfig());

        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertEquals(4, satelliteConfigParser.getConfig().getSatelliteConfigDataVersion());
    }

    @Test
    public void testGetCarrierRoamingConfigMaxAllowedDataMode() {
        SatelliteConfigParser satelliteConfigParserNull = new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserNull);
        assertNull(satelliteConfigParserNull.getConfig());

        SatelliteConfigParser satelliteConfigParserPlaceholder =
                new SatelliteConfigParser("test".getBytes());
        assertNotNull(satelliteConfigParserPlaceholder);
        assertNull(satelliteConfigParserPlaceholder.getConfig());

        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNotNull(satelliteConfigParser.getConfig().getSatelliteMaxAllowedDataMode());
        assertEquals(Integer.valueOf(SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED),
                satelliteConfigParser.getConfig().getSatelliteMaxAllowedDataMode());
    }

    @Test
    public void testNullCarrierRoamingConfig() {
        TelephonyConfigData.TelephonyConfigProto.Builder telephonyConfigBuilder =
                TelephonyConfigData.TelephonyConfigProto.newBuilder();
        TelephonyConfigData.SatelliteConfigProto.Builder satelliteConfigBuilder =
                TelephonyConfigData.SatelliteConfigProto.newBuilder();

        // version
        satelliteConfigBuilder.setVersion(4);

        // carriersupportedservices
        TelephonyConfigData.CarrierSupportedSatelliteServicesProto.Builder
                carrierSupportedSatelliteServiceBuilder =
                TelephonyConfigData.CarrierSupportedSatelliteServicesProto.newBuilder();

        // carriersupportedservices#carrier_id
        carrierSupportedSatelliteServiceBuilder.setCarrierId(1);

        // not building carrierroamingconfig

        // carriersupportedservices#providercapability
        TelephonyConfigData.SatelliteProviderCapabilityProto.Builder
                satelliteProviderCapabilityBuilder =
                TelephonyConfigData.SatelliteProviderCapabilityProto.newBuilder();
        satelliteProviderCapabilityBuilder.setCarrierPlmn(PLMN_310160);
        satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_VOICE);
        satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_DATA);
        satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_SMS);
        carrierSupportedSatelliteServiceBuilder.addSupportedSatelliteProviderCapabilities(
                satelliteProviderCapabilityBuilder);

        TelephonyConfigData.SatelliteProviderCapabilityProto.Builder
                satelliteProviderCapabilityBuilder2 =
                TelephonyConfigData.SatelliteProviderCapabilityProto.newBuilder();
        satelliteProviderCapabilityBuilder2.setCarrierPlmn(PLMN_310220);
        satelliteProviderCapabilityBuilder2.addAllowedServices(SERVICE_TYPE_SMS);
        carrierSupportedSatelliteServiceBuilder.addSupportedSatelliteProviderCapabilities(
                satelliteProviderCapabilityBuilder2);

        satelliteConfigBuilder.addCarrierSupportedSatelliteServices(
                carrierSupportedSatelliteServiceBuilder);

        // satelliteregion
        TelephonyConfigData.SatelliteRegionProto.Builder satelliteRegionBuilder =
                TelephonyConfigData.SatelliteRegionProto.newBuilder();
        String testS2Content = "0123456789", testSatelliteAccessConfigContent = "sac";
        satelliteRegionBuilder.setS2CellFile(ByteString.copyFrom(testS2Content.getBytes()));
        satelliteRegionBuilder.setSatelliteAccessConfigFile(
                ByteString.copyFrom(testSatelliteAccessConfigContent.getBytes()));
        satelliteRegionBuilder.addCountryCodes(COUNTRY_US);
        satelliteRegionBuilder.setIsAllowed(true);
        satelliteConfigBuilder.setDeviceSatelliteRegion(satelliteRegionBuilder);

        telephonyConfigBuilder.setSatellite(satelliteConfigBuilder);

        TelephonyConfigData.TelephonyConfigProto telephonyConfigData =
                telephonyConfigBuilder.build();
        mBytesProtoBuffer = telephonyConfigData.toByteArray();

        SatelliteConfigParser satelliteConfigParserNull = new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserNull);
        assertNull(satelliteConfigParserNull.getConfig());

        SatelliteConfigParser satelliteConfigParserPlaceholder =
                new SatelliteConfigParser("test".getBytes());
        assertNotNull(satelliteConfigParserPlaceholder);
        assertNull(satelliteConfigParserPlaceholder.getConfig());

        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNull(satelliteConfigParser.getConfig().getSatelliteMaxAllowedDataMode());
    }

    @Test
    public void testNullMaxAllowedDataMode() {
        TelephonyConfigData.TelephonyConfigProto.Builder telephonyConfigBuilder =
                TelephonyConfigData.TelephonyConfigProto.newBuilder();
        TelephonyConfigData.SatelliteConfigProto.Builder satelliteConfigBuilder =
                TelephonyConfigData.SatelliteConfigProto.newBuilder();

        // version
        satelliteConfigBuilder.setVersion(4);

        // carriersupportedservices
        TelephonyConfigData.CarrierSupportedSatelliteServicesProto.Builder
                carrierSupportedSatelliteServiceBuilder =
                TelephonyConfigData.CarrierSupportedSatelliteServicesProto.newBuilder();

        // carriersupportedservices#carrier_id
        carrierSupportedSatelliteServiceBuilder.setCarrierId(1);

        // carrierroamingconfig, but not setting maxAllowedDataMode
        TelephonyConfigData.CarrierRoamingConfigProto.Builder carrierRoamingConfigBuilder =
                TelephonyConfigData.CarrierRoamingConfigProto.newBuilder();
        satelliteConfigBuilder.setCarrierRoamingConfig(carrierRoamingConfigBuilder);
        carrierRoamingConfigBuilder.clear();

        // carriersupportedservices#providercapability
        TelephonyConfigData.SatelliteProviderCapabilityProto.Builder
                satelliteProviderCapabilityBuilder =
                TelephonyConfigData.SatelliteProviderCapabilityProto.newBuilder();
        satelliteProviderCapabilityBuilder.setCarrierPlmn(PLMN_310160);
        satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_VOICE);
        satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_DATA);
        satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_SMS);
        carrierSupportedSatelliteServiceBuilder.addSupportedSatelliteProviderCapabilities(
                satelliteProviderCapabilityBuilder);

        satelliteProviderCapabilityBuilder.clear();

        satelliteProviderCapabilityBuilder.setCarrierPlmn(PLMN_310220);
        satelliteProviderCapabilityBuilder.addAllowedServices(3);
        carrierSupportedSatelliteServiceBuilder.addSupportedSatelliteProviderCapabilities(
                satelliteProviderCapabilityBuilder);
        satelliteProviderCapabilityBuilder.clear();

        satelliteConfigBuilder.addCarrierSupportedSatelliteServices(
                carrierSupportedSatelliteServiceBuilder);

        // satelliteregion
        TelephonyConfigData.SatelliteRegionProto.Builder satelliteRegionBuilder =
                TelephonyConfigData.SatelliteRegionProto.newBuilder();
        String testS2Content = "0123456789", testSatelliteAccessConfigContent = "sac";
        satelliteRegionBuilder.setS2CellFile(ByteString.copyFrom(testS2Content.getBytes()));
        satelliteRegionBuilder.setSatelliteAccessConfigFile(
                ByteString.copyFrom(testSatelliteAccessConfigContent.getBytes()));
        satelliteRegionBuilder.addCountryCodes(COUNTRY_US);
        satelliteRegionBuilder.setIsAllowed(true);
        satelliteConfigBuilder.setDeviceSatelliteRegion(satelliteRegionBuilder);

        telephonyConfigBuilder.setSatellite(satelliteConfigBuilder);

        TelephonyConfigData.TelephonyConfigProto telephonyConfigData =
                telephonyConfigBuilder.build();
        mBytesProtoBuffer = telephonyConfigData.toByteArray();

        SatelliteConfigParser satelliteConfigParserNull = new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserNull);
        assertNull(satelliteConfigParserNull.getConfig());

        SatelliteConfigParser satelliteConfigParserPlaceholder =
                new SatelliteConfigParser("test".getBytes());
        assertNotNull(satelliteConfigParserPlaceholder);
        assertNull(satelliteConfigParserPlaceholder.getConfig());

        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNotNull(satelliteConfigParser.getConfig().getSatelliteMaxAllowedDataMode());
        assertEquals(Integer.valueOf(0),
                satelliteConfigParser.getConfig().getSatelliteMaxAllowedDataMode());
    }

    private void setProtoData(boolean carrierSupportedSatelliteServices,
            boolean carrierRoamingConfigs, boolean satelliteRegion) {

        TelephonyConfigData.TelephonyConfigProto.Builder telephonyConfigBuilder =
                TelephonyConfigData.TelephonyConfigProto.newBuilder();
        TelephonyConfigData.SatelliteConfigProto.Builder satelliteConfigBuilder =
                TelephonyConfigData.SatelliteConfigProto.newBuilder();

        // set version
        satelliteConfigBuilder.setVersion(4);

        if (carrierSupportedSatelliteServices) {
            TelephonyConfigData.CarrierSupportedSatelliteServicesProto.Builder
                    carrierSupportedSatelliteServiceBuilder =
                    TelephonyConfigData.CarrierSupportedSatelliteServicesProto.newBuilder();

            // set carriersupportedservices#carrier_id
            carrierSupportedSatelliteServiceBuilder.setCarrierId(1);

            // set carriersupportedservices#providercapability
            TelephonyConfigData.SatelliteProviderCapabilityProto.Builder
                    satelliteProviderCapabilityBuilder =
                    TelephonyConfigData.SatelliteProviderCapabilityProto.newBuilder();
            satelliteProviderCapabilityBuilder.setCarrierPlmn(PLMN_310160);
            satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_VOICE);
            satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_DATA);
            satelliteProviderCapabilityBuilder.addAllowedServices(SERVICE_TYPE_SMS);
            carrierSupportedSatelliteServiceBuilder.addSupportedSatelliteProviderCapabilities(
                    satelliteProviderCapabilityBuilder);

            TelephonyConfigData.SatelliteProviderCapabilityProto.Builder
                    satelliteProviderCapabilityBuilder2 =
                    TelephonyConfigData.SatelliteProviderCapabilityProto.newBuilder();
            satelliteProviderCapabilityBuilder2.setCarrierPlmn(PLMN_310220);
            satelliteProviderCapabilityBuilder2.addAllowedServices(SERVICE_TYPE_SMS);
            carrierSupportedSatelliteServiceBuilder.addSupportedSatelliteProviderCapabilities(
                    satelliteProviderCapabilityBuilder2);

            satelliteConfigBuilder.addCarrierSupportedSatelliteServices(
                    carrierSupportedSatelliteServiceBuilder);
        }

        if (carrierRoamingConfigs) {
            // set carrierRoamingConfigs#maxalloweddatamode
            TelephonyConfigData.CarrierRoamingConfigProto.Builder carrierRoamingConfigBuilder =
                    TelephonyConfigData.CarrierRoamingConfigProto.newBuilder();
            carrierRoamingConfigBuilder.setMaxAllowedDataMode(
                    SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);

            carrierRoamingConfigBuilder.addDeviceSatellitePlmn(PLMN_310210);
            carrierRoamingConfigBuilder.addDeviceSatellitePlmn(PLMN_310211);

            satelliteConfigBuilder.setCarrierRoamingConfig(carrierRoamingConfigBuilder);

        }

        if (satelliteRegion) {
            TelephonyConfigData.SatelliteRegionProto.Builder satelliteRegionBuilder =
                    TelephonyConfigData.SatelliteRegionProto.newBuilder();
            String testS2Content = "0123456789", testSatelliteAccessConfigContent = "sac";
            // set satelliteRegions#s2cellFile
            satelliteRegionBuilder.setS2CellFile(ByteString.copyFrom(testS2Content.getBytes()));
            // set satelliteRegions#satelliteAccessConfigFile
            satelliteRegionBuilder.setSatelliteAccessConfigFile(
                    ByteString.copyFrom(testSatelliteAccessConfigContent.getBytes()));
            // set satelliteRegions#countrycode
            satelliteRegionBuilder.addCountryCodes(COUNTRY_US);
            // set satelliteRegions#isAllowed
            satelliteRegionBuilder.setIsAllowed(true);

            satelliteConfigBuilder.setDeviceSatelliteRegion(satelliteRegionBuilder);
        }

        telephonyConfigBuilder.setSatellite(satelliteConfigBuilder);
        TelephonyConfigData.TelephonyConfigProto telephonyConfigData =
                telephonyConfigBuilder.build();
        mBytesProtoBuffer = telephonyConfigData.toByteArray();
    }

    @Test
    public void testEmptyCasePerEachTopLevelProto() {
        SatelliteConfigParser satelliteConfigParserNull = new SatelliteConfigParser((byte[]) null);
        assertNotNull(satelliteConfigParserNull);
        assertNull(satelliteConfigParserNull.getConfig());

        SatelliteConfigParser satelliteConfigParserPlaceholder =
                new SatelliteConfigParser("test".getBytes());
        assertNotNull(satelliteConfigParserPlaceholder);
        assertNull(satelliteConfigParserPlaceholder.getConfig());

        // When carrierRoamingConfigs null and satelliteRegion null,
        // Verify carrierSupportedSatelliteServices child items are not null
        setProtoData(true, false, false);
        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNotNull(satelliteConfigParser.getConfig().getSupportedSatelliteServices(1));

        // When carrierSupportedSatelliteServices is null and satelliteRegion is null
        // Verify carrierRoamingConfigs child items are not null
        setProtoData(false, true, false);
        satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNotNull(satelliteConfigParser.getConfig().getSatelliteMaxAllowedDataMode());
        assertNotNull(satelliteConfigParser.getConfig().getDeviceSatelliteProviderList());

        // When carrierSupportedSatelliteServices null and carrierRoamingConfigs null
        // Verify satelliteRegion child items are not null
        setProtoData(false, false, true);
        satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNotNull(satelliteConfigParser.getConfig().getDeviceSatelliteCountryCodes());
        assertNotNull(satelliteConfigParser.getConfig().isSatelliteDataForAllowedRegion());
    }

    private void setProtoDataOnlySatelliteRegionProto(
            boolean countryCodes,
            boolean allowed,
            boolean s2CellFile,
            boolean satelliteAccessConfigFile) {

        TelephonyConfigData.TelephonyConfigProto.Builder telephonyConfigBuilder =
                TelephonyConfigData.TelephonyConfigProto.newBuilder();
        TelephonyConfigData.SatelliteConfigProto.Builder satelliteConfigBuilder =
                TelephonyConfigData.SatelliteConfigProto.newBuilder();

        satelliteConfigBuilder.setVersion(4);

        TelephonyConfigData.SatelliteRegionProto.Builder satelliteRegionBuilder =
                TelephonyConfigData.SatelliteRegionProto.newBuilder();
        String testS2Content = "0123456789", testSatelliteAccessConfigContent = "sac";

        if (s2CellFile) {
            satelliteRegionBuilder.setS2CellFile(ByteString.copyFrom(testS2Content.getBytes()));
        }

        if (satelliteAccessConfigFile) {
            satelliteRegionBuilder.setSatelliteAccessConfigFile(
                    ByteString.copyFrom(testSatelliteAccessConfigContent.getBytes()));
        }

        if (countryCodes) {
            satelliteRegionBuilder.addCountryCodes(COUNTRY_US);
        }

        if (allowed) {
            satelliteRegionBuilder.setIsAllowed(true);
        }

        satelliteConfigBuilder.setDeviceSatelliteRegion(satelliteRegionBuilder);
        telephonyConfigBuilder.setSatellite(satelliteConfigBuilder);
        TelephonyConfigData.TelephonyConfigProto telephonyConfigData =
                telephonyConfigBuilder.build();
        mBytesProtoBuffer = telephonyConfigData.toByteArray();
    }

    @Test
    public void testEmptyItemOfSatelliteRegionProto() {
        setProtoDataOnlySatelliteRegionProto(false, true, true, true);
        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNotNull(satelliteConfigParser.getConfig().getDeviceSatelliteCountryCodes());
        assertEquals(0,
                satelliteConfigParser.getConfig().getDeviceSatelliteCountryCodes().size());
        assertNotNull(satelliteConfigParser.getConfig().isSatelliteDataForAllowedRegion());
        assertTrue(satelliteConfigParser.getConfig().hasSatelliteS2CellFile());
        assertTrue(satelliteConfigParser.getConfig().hasSatelliteAccessConfigFile());

        setProtoDataOnlySatelliteRegionProto(true, false, true, true);
        satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNotNull(satelliteConfigParser.getConfig().getDeviceSatelliteCountryCodes());
        assertNotNull(satelliteConfigParser.getConfig().isSatelliteDataForAllowedRegion());
        assertTrue(satelliteConfigParser.getConfig().hasSatelliteS2CellFile());
        assertTrue(satelliteConfigParser.getConfig().hasSatelliteAccessConfigFile());

        setProtoDataOnlySatelliteRegionProto(true, true, false, true);
        satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNotNull(satelliteConfigParser.getConfig().isSatelliteDataForAllowedRegion());
        assertNotNull(satelliteConfigParser.getConfig().getDeviceSatelliteCountryCodes());
        assertFalse(satelliteConfigParser.getConfig().hasSatelliteS2CellFile());
        assertTrue(satelliteConfigParser.getConfig().hasSatelliteAccessConfigFile());

        setProtoDataOnlySatelliteRegionProto(true, true, true, false);
        satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNotNull(satelliteConfigParser.getConfig().isSatelliteDataForAllowedRegion());
        assertNotNull(satelliteConfigParser.getConfig().getDeviceSatelliteCountryCodes());
        assertTrue(satelliteConfigParser.getConfig().hasSatelliteS2CellFile());
        assertFalse(satelliteConfigParser.getConfig().hasSatelliteAccessConfigFile());
    }

    private void setProtoDataOnlyCarrierSupportedSatelliteServicesProto(
            boolean carrierId,
            boolean plmn,
            boolean serviceType) {
        TelephonyConfigData.TelephonyConfigProto.Builder telephonyConfigBuilder =
                TelephonyConfigData.TelephonyConfigProto.newBuilder();
        TelephonyConfigData.SatelliteConfigProto.Builder satelliteConfigBuilder =
                TelephonyConfigData.SatelliteConfigProto.newBuilder();

        satelliteConfigBuilder.setVersion(4);

        TelephonyConfigData.CarrierSupportedSatelliteServicesProto.Builder
                carrierSupportedSatelliteServiceBuilder =
                TelephonyConfigData.CarrierSupportedSatelliteServicesProto.newBuilder();

        if (carrierId) {
            carrierSupportedSatelliteServiceBuilder.setCarrierId(1);
        }

        TelephonyConfigData.SatelliteProviderCapabilityProto.Builder providerCapabilityBuilder =
                TelephonyConfigData.SatelliteProviderCapabilityProto.newBuilder();
        if (plmn) {
            providerCapabilityBuilder.setCarrierPlmn(PLMN_45005);
        }
        if (serviceType) {
            providerCapabilityBuilder.addAllowedServices(SERVICE_TYPE_SMS);
        }
        carrierSupportedSatelliteServiceBuilder
                .addSupportedSatelliteProviderCapabilities(providerCapabilityBuilder);

        satelliteConfigBuilder
                .addCarrierSupportedSatelliteServices(carrierSupportedSatelliteServiceBuilder);
        telephonyConfigBuilder.setSatellite(satelliteConfigBuilder);
        TelephonyConfigData.TelephonyConfigProto telephonyConfigData =
                telephonyConfigBuilder.build();
        mBytesProtoBuffer = telephonyConfigData.toByteArray();
    }

    @Test
    public void testEmptyItemOfCarrierSupportedSatelliteServicesProto() {
        setProtoDataOnlyCarrierSupportedSatelliteServicesProto(false, true, true);
        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertTrue(satelliteConfigParser.getConfig()
                .getSupportedSatelliteServices(1).isEmpty());

        setProtoDataOnlyCarrierSupportedSatelliteServicesProto(true, false, true);
        satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        // Since PLMN is missing, the entry should not be added to the map.
        assertTrue(satelliteConfigParser.getConfig()
                .getSupportedSatelliteServices(1).isEmpty());

        setProtoDataOnlyCarrierSupportedSatelliteServicesProto(true, true, false);
        satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        // Since allowedServices is empty, the entry should not be added to the map.
        assertTrue(satelliteConfigParser.getConfig()
                .getSupportedSatelliteServices(1).isEmpty());

        setProtoDataOnlyCarrierSupportedSatelliteServicesProto(true, true, true);
        satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertFalse(satelliteConfigParser.getConfig()
                .getSupportedSatelliteServices(1).isEmpty());
        assertTrue(satelliteConfigParser.getConfig()
                .getSupportedSatelliteServices(1).containsKey(PLMN_45005));
        assertEquals(Set.of(SERVICE_TYPE_SMS), satelliteConfigParser.getConfig()
                .getSupportedSatelliteServices(1).get(PLMN_45005));
    }

    @Test
    public void testOverrideConfigByOverridingSatelliteMaxAllowedDataMode() {
        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertNotNull(satelliteConfigParser);
        assertNotNull(satelliteConfigParser.getConfig());
        assertNotNull(satelliteConfigParser.getConfig().getSatelliteMaxAllowedDataMode());
        assertEquals(
                Integer.valueOf(CarrierConfigManager.SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED),
                satelliteConfigParser.getConfig().getSatelliteMaxAllowedDataMode());

        SatelliteConfig satelliteConfig = new SatelliteConfig();
        satelliteConfig.overrideSatelliteMaxAllowedDataMode(
                CarrierConfigManager.SATELLITE_DATA_SUPPORT_ALL);
        satelliteConfigParser.overrideConfig(satelliteConfig);
        assertEquals(
                Integer.valueOf(CarrierConfigManager.SATELLITE_DATA_SUPPORT_ALL),
                satelliteConfigParser.getConfig().getSatelliteMaxAllowedDataMode());

        satelliteConfig.overrideSatelliteMaxAllowedDataMode(
                CarrierConfigManager.SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED);
        satelliteConfigParser.overrideConfig(satelliteConfig);
        assertEquals(
                Integer.valueOf(CarrierConfigManager.SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED),
                satelliteConfigParser.getConfig().getSatelliteMaxAllowedDataMode());
    }

    @Test
    public void testNewSatelliteConfigs() {
        doReturn(1).when(mPhone).getCarrierId();

        SatelliteConfigParser satelliteConfigParser = new SatelliteConfigParser(mBytesProtoBuffer);
        SatelliteConfig config = satelliteConfigParser.getConfig();
        assertNotNull(config);

        assertEquals(true, config.isSatelliteAttachSupportedByCarrierId(1));
        assertEquals(Integer.valueOf(1), config.getSatelliteDataSupportModeByCarrierId(1));
        assertEquals(Integer.valueOf(0), config.getSatelliteNtnConnectTypeByCarrierId(1));
        assertEquals(true, config.isEmergencyMessagingSupportedByCarrierId(1));
        assertEquals(true, config.isSatelliteEntitlementSupportedByCarrierId(1));
        assertEquals("https://test.url", config.getSatelliteEntitlementServerUrlByCarrierId(1));
        assertEquals(Integer.valueOf(30), config.getConnectHysteresisSecByCarrierId(1));
        assertEquals(true, config.isSatelliteNetworkAttachControlledWithFplmnByCarrierId(1));
        assertEquals(true, config.isUpsellSupportedByCarrierId(1));

        List<SatelliteConfig.PlmnConfig> plmnConfigs = config.getSatellitePlmnConfigsByCarrierId(1);
        assertNotNull(plmnConfigs);
        assertEquals(2, plmnConfigs.size());
        assertEquals(PLMN_310160, plmnConfigs.get(0).getPlmn());
        assertEquals(CARRIER_ROAMING_NTN_CONNECT_HYBRID, plmnConfigs.get(0).getNtnConnectType());
        assertEquals(1, plmnConfigs.get(0).getNtnEmergencyCallToSatelliteHandover());
        assertEquals(CARRIER_ROAMING_NTN_CONNECT_HYBRID,
                config.getSatellitePlmnConfigByCarrierId(1, PLMN_310160).getNtnConnectType());
        assertEquals(1, config.getSatellitePlmnConfigByCarrierId(1, PLMN_310160)
                        .getNtnEmergencyCallToSatelliteHandover());

        assertEquals(true, config.isSatelliteAttachSupportedBySubId(0));
        assertEquals(Integer.valueOf(1), config.getSatelliteDataSupportModeBySubId(0));
        assertEquals(Integer.valueOf(0), config.getSatelliteNtnConnectTypeBySubId(0));
        assertEquals(true, config.isEmergencyMessagingSupportedBySubId(0));
        assertEquals(true, config.isSatelliteEntitlementSupportedBySubId(0));
        assertEquals("https://test.url", config.getSatelliteEntitlementServerUrlBySubId(0));
        assertEquals(Integer.valueOf(30), config.getConnectHysteresisSecBySubId(0));
        assertEquals(true, config.isSatelliteNetworkAttachControlledWithFplmnBySubId(0));
        assertEquals(true, config.isUpsellSupportedBySubId(0));
        assertEquals(2, config.getSatellitePlmnConfigsBySubId(0).size());
        assertEquals(CARRIER_ROAMING_NTN_CONNECT_HYBRID,
                config.getSatellitePlmnConfigBySubId(0, PLMN_310160).getNtnConnectType());
        assertEquals(1, config.getSatellitePlmnConfigBySubId(0, PLMN_310160)
                        .getNtnEmergencyCallToSatelliteHandover());

        // Test with carrier id that doesn't exist
        assertNull(config.isSatelliteAttachSupportedByCarrierId(2));
        assertNull(config.getConnectHysteresisSecByCarrierId(2));
        assertNull(config.isUpsellSupportedByCarrierId(2));
    }

    @Test
    public void testNewSatelliteConfigsWithMissingFields() {
        TelephonyConfigData.TelephonyConfigProto.Builder telephonyConfigBuilder =
                TelephonyConfigData.TelephonyConfigProto.newBuilder();
        TelephonyConfigData.SatelliteConfigProto.Builder satelliteConfigBuilder =
                TelephonyConfigData.SatelliteConfigProto.newBuilder();

        satelliteConfigBuilder.setVersion(5);

        // Carrier config with carrier_id but missing other optional fields
        TelephonyConfigData.CarrierSupportedSatelliteServicesProto.Builder
                carrierSupportedSatelliteServiceBuilder =
                TelephonyConfigData.CarrierSupportedSatelliteServicesProto.newBuilder();
        carrierSupportedSatelliteServiceBuilder.setCarrierId(10);

        satelliteConfigBuilder.addCarrierSupportedSatelliteServices(
                carrierSupportedSatelliteServiceBuilder);

        // Carrier roaming config - NOT SETTING IT AT ALL to ensure nulls
        // This ensures the hasCarrierRoamingConfig() check in SatelliteConfig fails.

        telephonyConfigBuilder.setSatellite(satelliteConfigBuilder);
        byte[] bytes = telephonyConfigBuilder.build().toByteArray();

        SatelliteConfigParser parser = new SatelliteConfigParser(bytes);
        SatelliteConfig config = parser.getConfig();
        assertNotNull(config);

        // Should return null for missing optional integer fields
        assertNull(config.getSatelliteMaxAllowedDataMode());

        assertNull(config.isSatelliteAttachSupportedByCarrierId(10));
        assertNull(config.getSatelliteDataSupportModeByCarrierId(10));
        assertNull(config.getSatelliteNtnConnectTypeByCarrierId(10));
        assertNull(config.isEmergencyMessagingSupportedByCarrierId(10));
        assertNull(config.isSatelliteEntitlementSupportedByCarrierId(10));
        assertNull(config.getSatelliteEntitlementServerUrlByCarrierId(10));
        assertNull(config.getConnectHysteresisSecByCarrierId(10));
        assertNull(config.isSatelliteNetworkAttachControlledWithFplmnByCarrierId(10));
        assertNull(config.isUpsellSupportedByCarrierId(10));

        List<SatelliteConfig.PlmnConfig> plmnConfigs =
                config.getSatellitePlmnConfigsByCarrierId(10);
        assertNotNull(plmnConfigs);
        assertTrue(plmnConfigs.isEmpty());
    }

    @Test
    public void testNewSatelliteConfigsWithMissingPlmn() {
        TelephonyConfigData.TelephonyConfigProto.Builder telephonyConfigBuilder =
                TelephonyConfigData.TelephonyConfigProto.newBuilder();
        TelephonyConfigData.SatelliteConfigProto.Builder satelliteConfigBuilder =
                TelephonyConfigData.SatelliteConfigProto.newBuilder();

        satelliteConfigBuilder.setVersion(6);

        TelephonyConfigData.CarrierSupportedSatelliteServicesProto.Builder
                carrierSupportedSatelliteServiceBuilder =
                TelephonyConfigData.CarrierSupportedSatelliteServicesProto.newBuilder();
        carrierSupportedSatelliteServiceBuilder.setCarrierId(1);

        // Capability without PLMN (Optional in SatelliteProviderCapabilityProto)
        TelephonyConfigData.SatelliteProviderCapabilityProto.Builder providerCapabilityBuilder =
                TelephonyConfigData.SatelliteProviderCapabilityProto.newBuilder();
        providerCapabilityBuilder.addAllowedServices(SERVICE_TYPE_SMS);
        carrierSupportedSatelliteServiceBuilder
                .addSupportedSatelliteProviderCapabilities(providerCapabilityBuilder);

        satelliteConfigBuilder.addCarrierSupportedSatelliteServices(
                carrierSupportedSatelliteServiceBuilder);
        telephonyConfigBuilder.setSatellite(satelliteConfigBuilder);
        byte[] bytes = telephonyConfigBuilder.build().toByteArray();

        SatelliteConfigParser parser = new SatelliteConfigParser(bytes);
        SatelliteConfig config = parser.getConfig();
        assertNotNull(config);

        // Map should be empty because PLMN key was missing in capability
        assertTrue(config.getSupportedSatelliteServices(1).isEmpty());
        // Map should be empty because optional ntn_connect_type was missing in plmnConfig
        assertTrue(config.getSatellitePlmnConfigsByCarrierId(1).isEmpty());

        // Test case for empty allowed services
        telephonyConfigBuilder.clear();
        satelliteConfigBuilder.clear();
        carrierSupportedSatelliteServiceBuilder.clear();
        providerCapabilityBuilder.clear();

        satelliteConfigBuilder.setVersion(7);
        carrierSupportedSatelliteServiceBuilder.setCarrierId(1);

        // PLMN is present, but allowed services is empty
        providerCapabilityBuilder.setCarrierPlmn(PLMN_310160);
        // Not adding any services
        carrierSupportedSatelliteServiceBuilder
                .addSupportedSatelliteProviderCapabilities(providerCapabilityBuilder);

        satelliteConfigBuilder.addCarrierSupportedSatelliteServices(
                carrierSupportedSatelliteServiceBuilder);
        telephonyConfigBuilder.setSatellite(satelliteConfigBuilder);
        bytes = telephonyConfigBuilder.build().toByteArray();

        parser = new SatelliteConfigParser(bytes);
        config = parser.getConfig();
        assertNotNull(config);

        // Should be empty because allowed services count was 0
        assertTrue(config.getSupportedSatelliteServices(1).isEmpty());
    }

    @Test
    public void testGetDomain() {
        SatelliteConfigParser parser = new SatelliteConfigParser(mBytesProtoBuffer);
        assertEquals("satellite", parser.getDomain());
    }
}
