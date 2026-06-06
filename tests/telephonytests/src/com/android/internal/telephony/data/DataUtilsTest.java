/*
 * Copyright 2021 The Android Open Source Project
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

package com.android.internal.telephony.data;

import static com.google.common.truth.Truth.assertThat;

import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.telephony.data.ApnSetting;
import android.telephony.data.DataProfile;
import android.telephony.data.TrafficDescriptor;

import com.android.internal.telephony.HalVersion;
import com.android.internal.telephony.RIL;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.data.DataNetworkController.NetworkRequestList;
import com.android.internal.telephony.flags.FeatureFlags;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import java.util.List;

public class DataUtilsTest extends TelephonyTest {

    private FeatureFlags mFeatureFlags;

    @Before
    public void setUp() throws Exception {
        logd("DataUtilsTest +Setup!");
        super.setUp(getClass().getSimpleName());
        mFeatureFlags = Mockito.mock(FeatureFlags.class);
        logd("DataUtilsTest -Setup!");
    }

    @After
    public void tearDown() throws Exception {
        super.tearDown();
    }

    @Test
    public void testGetGroupedNetworkRequestList() {
        NetworkRequestList requestList = new NetworkRequestList();

        int[] netCaps = new int[]{
                NetworkCapabilities.NET_CAPABILITY_INTERNET,
                NetworkCapabilities.NET_CAPABILITY_INTERNET,
                NetworkCapabilities.NET_CAPABILITY_MMS,
                NetworkCapabilities.NET_CAPABILITY_MMS,
                NetworkCapabilities.NET_CAPABILITY_EIMS,
                NetworkCapabilities.NET_CAPABILITY_ENTERPRISE,
                NetworkCapabilities.NET_CAPABILITY_ENTERPRISE,
                NetworkCapabilities.NET_CAPABILITY_ENTERPRISE,
                NetworkCapabilities.NET_CAPABILITY_IMS,
                NetworkCapabilities.NET_CAPABILITY_IMS,
        };

        int requestId = 0;
        int enterpriseId = 1;
        int transportType = NetworkCapabilities.TRANSPORT_CELLULAR;
        TelephonyNetworkRequest networkRequest;
        for (int netCap : netCaps) {
            if (netCap == NetworkCapabilities.NET_CAPABILITY_ENTERPRISE) {
                networkRequest = new TelephonyNetworkRequest(new NetworkRequest(
                        new NetworkCapabilities.Builder()
                                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                                .addCapability(NetworkCapabilities.NET_CAPABILITY_ENTERPRISE)
                                .addEnterpriseId(enterpriseId).build(), -1, requestId++,
                        NetworkRequest.Type.REQUEST), mPhone, mFeatureFlags);
                if (enterpriseId == 1) enterpriseId++;
            } else if (netCap == NetworkCapabilities.NET_CAPABILITY_IMS) {
                networkRequest = new TelephonyNetworkRequest(new NetworkRequest(
                        new NetworkCapabilities.Builder()
                                .addTransportType(transportType)
                                .addCapability(netCap).build(), -1, requestId++,
                        NetworkRequest.Type.REQUEST), mPhone, mFeatureFlags);
                transportType = NetworkCapabilities.TRANSPORT_SATELLITE;
            } else {
                networkRequest = new TelephonyNetworkRequest(new NetworkRequest(
                        new NetworkCapabilities.Builder()
                                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                                .addCapability(netCap).build(), -1, requestId++,
                        NetworkRequest.Type.REQUEST), mPhone, mFeatureFlags);
            }
            requestList.add(networkRequest);
        }

        assertThat(requestList).hasSize(10);

        List<NetworkRequestList> requestListList =
                DataUtils.getGroupedNetworkRequestList(requestList, mFeatureFlags);

        assertThat(requestListList).hasSize(7);
        requestList = requestListList.get(0);
        assertThat(requestList).hasSize(1);
        assertThat(requestList.get(0).hasCapability(
                NetworkCapabilities.NET_CAPABILITY_EIMS)).isTrue();

        requestList = requestListList.get(1);
        assertThat(requestList).hasSize(2);
        assertThat(requestList.get(0).hasCapability(
                NetworkCapabilities.NET_CAPABILITY_MMS)).isTrue();
        assertThat(requestList.get(1).hasCapability(
                NetworkCapabilities.NET_CAPABILITY_MMS)).isTrue();

        requestList = requestListList.get(2);
        assertThat(requestList).hasSize(1);
        assertThat(requestList.get(0).hasCapability(
                NetworkCapabilities.NET_CAPABILITY_IMS)).isTrue();
        assertThat(requestList.get(0).getNativeNetworkRequest().hasTransport(
                NetworkCapabilities.TRANSPORT_CELLULAR)).isTrue();

        requestList = requestListList.get(3);
        assertThat(requestList).hasSize(1);
        assertThat(requestList.get(0).hasCapability(
                NetworkCapabilities.NET_CAPABILITY_IMS)).isTrue();
        assertThat(requestList.get(0).getNativeNetworkRequest().hasTransport(
                NetworkCapabilities.TRANSPORT_SATELLITE)).isTrue();

        requestList = requestListList.get(4);
        assertThat(requestList).hasSize(2);
        assertThat(requestList.get(0).hasCapability(
                NetworkCapabilities.NET_CAPABILITY_INTERNET)).isTrue();
        assertThat(requestList.get(1).hasCapability(
                NetworkCapabilities.NET_CAPABILITY_INTERNET)).isTrue();

        requestList = requestListList.get(5);
        assertThat(requestList).hasSize(1);
        assertThat(requestList.get(0).hasCapability(
                NetworkCapabilities.NET_CAPABILITY_ENTERPRISE)).isTrue();
        assertThat(requestList.get(0).getCapabilityDifferentiator()).isEqualTo(1);

        requestList = requestListList.get(6);
        assertThat(requestList).hasSize(2);
        assertThat(requestList.get(0).hasCapability(
                NetworkCapabilities.NET_CAPABILITY_ENTERPRISE)).isTrue();
        assertThat(requestList.get(0).getCapabilityDifferentiator()).isEqualTo(2);
        assertThat(requestList.get(1).hasCapability(
                NetworkCapabilities.NET_CAPABILITY_ENTERPRISE)).isTrue();
        assertThat(requestList.get(1).getCapabilityDifferentiator()).isEqualTo(2);
    }

    @Test
    public void testGetNetworkCapabilitiesFromString() {
        String normal = " MMS  ";
        assertThat(DataUtils.getNetworkCapabilitiesFromString(normal)).containsExactly(
                NetworkCapabilities.NET_CAPABILITY_MMS);
        String normal2 = "MMS|IMS";
        assertThat(DataUtils.getNetworkCapabilitiesFromString(normal2)).containsExactly(
                NetworkCapabilities.NET_CAPABILITY_MMS, NetworkCapabilities.NET_CAPABILITY_IMS);
        String normal3 = " MMS |IMS ";
        assertThat(DataUtils.getNetworkCapabilitiesFromString(normal3)).containsExactly(
                NetworkCapabilities.NET_CAPABILITY_MMS, NetworkCapabilities.NET_CAPABILITY_IMS);

        String containsUnknown = "MMS |IMS | what";
        assertThat(DataUtils.getNetworkCapabilitiesFromString(containsUnknown)
                .contains(-1)).isTrue();

        String malFormatted = "";
        assertThat(DataUtils.getNetworkCapabilitiesFromString(malFormatted).contains(-1)).isTrue();
        String malFormatted2 = " ";
        assertThat(DataUtils.getNetworkCapabilitiesFromString(malFormatted2).contains(-1)).isTrue();
        String malFormatted3 = "MMS |IMS |";
        assertThat(DataUtils.getNetworkCapabilitiesFromString(malFormatted3).contains(-1)).isTrue();
        String composedDelim = " | ||";
        assertThat(DataUtils.getNetworkCapabilitiesFromString(composedDelim).contains(-1)).isTrue();
        String malFormatted4 = "mms||ims";
        assertThat(DataUtils.getNetworkCapabilitiesFromString(malFormatted4).contains(-1)).isTrue();
    }

    @Test
    public void testAreTrafficDescriptorsEqual() {
        TrafficDescriptor td1 = new TrafficDescriptor.Builder()
                .setDataNetworkName("internet")
                .setConnectionCapability(TrafficDescriptor.CONNECTION_CAPABILITY_INTERNET)
                .build();
        TrafficDescriptor td2 = new TrafficDescriptor.Builder()
                .setDataNetworkName("internet")
                .setConnectionCapability(TrafficDescriptor.CONNECTION_CAPABILITY_UNKNOWN)
                .build();
        TrafficDescriptor td3 = new TrafficDescriptor.Builder()
                .setDataNetworkName("internet")
                .setConnectionCapability(TrafficDescriptor.CONNECTION_CAPABILITY_INTERNET)
                .build();

        // HAL 2.4: Mismatch allowed if the second one is UNKNOWN
        assertThat(DataUtils.areTrafficDescriptorsEqual(td1, td2, RIL.RADIO_HAL_VERSION_2_4))
                .isTrue();
        // HAL 2.4: Mismatch NOT allowed if the second one is NOT UNKNOWN
        assertThat(DataUtils.areTrafficDescriptorsEqual(td2, td1, RIL.RADIO_HAL_VERSION_2_4))
                .isFalse();
        assertThat(DataUtils.areTrafficDescriptorsEqual(td1, td3, RIL.RADIO_HAL_VERSION_2_4))
                .isTrue();

        // HAL < 2.4: Connection capability ignored
        assertThat(DataUtils.areTrafficDescriptorsEqual(td1, td2, RIL.RADIO_HAL_VERSION_1_6))
                .isTrue();

        // HAL > 2.4: Exact match required (assuming 2.5 exists for testing)
        HalVersion hal25 = new HalVersion(2, 5);
        assertThat(DataUtils.areTrafficDescriptorsEqual(td1, td2, hal25)).isFalse();
    }

    @Test
    public void testAreDataProfilesEqual() {
        ApnSetting apn1 = new ApnSetting.Builder()
                .setEntryName("internet")
                .setApnName("internet")
                .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                .build();
        TrafficDescriptor td1 = new TrafficDescriptor.Builder()
                .setDataNetworkName("internet")
                .setConnectionCapability(TrafficDescriptor.CONNECTION_CAPABILITY_INTERNET)
                .build();
        DataProfile dp1 = new DataProfile.Builder()
                .setApnSetting(apn1)
                .setTrafficDescriptor(td1)
                .build();

        TrafficDescriptor td2 = new TrafficDescriptor.Builder()
                .setDataNetworkName("internet")
                .setConnectionCapability(TrafficDescriptor.CONNECTION_CAPABILITY_UNKNOWN)
                .build();
        DataProfile dp2 = new DataProfile.Builder()
                .setApnSetting(apn1)
                .setTrafficDescriptor(td2)
                .build();

        // HAL 2.4: Equal (directional: second one is UNKNOWN)
        assertThat(DataUtils.areDataProfilesEqual(dp1, dp2, RIL.RADIO_HAL_VERSION_2_4)).isTrue();
        // HAL 2.4: NOT Equal (directional: second one is NOT UNKNOWN)
        assertThat(DataUtils.areDataProfilesEqual(dp2, dp1, RIL.RADIO_HAL_VERSION_2_4)).isFalse();

        // HAL > 2.4: Not equal
        assertThat(DataUtils.areDataProfilesEqual(dp1, dp2, new HalVersion(2, 5))).isFalse();
    }
}
