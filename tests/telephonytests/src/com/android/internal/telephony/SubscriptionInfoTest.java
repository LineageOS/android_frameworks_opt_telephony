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
package com.android.internal.telephony;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.os.Parcel;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import com.android.internal.telephony.flags.Flags;
import com.android.internal.telephony.subscription.SubscriptionInfoInternal;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.Set;

public class SubscriptionInfoTest {
    private SubscriptionInfo mSubscriptionInfoUT;
    private static final String[] EHPLMNS = new String[]{"310999", "310998"};
    private static final String[] HPLMNS = new String[]{"310001"};

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @After
    public void tearDown() throws Exception {
        mSubscriptionInfoUT = null;
    }

    @Before
    public void setUp() throws Exception {
        mSubscriptionInfoUT = new SubscriptionInfo.Builder()
                .setId(1)
                .setIccId("890126042XXXXXXXXXXX")
                .setSimSlotIndex(0)
                .setDisplayName("T-mobile")
                .setCarrierName("T-mobile")
                .setDisplayNameSource(SubscriptionManager.NAME_SOURCE_CARRIER_ID)
                .setIconTint(255)
                .setNumber("12345")
                .setDataRoaming(SubscriptionManager.DATA_ROAMING_DISABLE)
                .setMcc("310")
                .setMnc("260")
                .setEhplmns(EHPLMNS)
                .setHplmns(HPLMNS)
                .setCountryIso("us")
                .setOnlyNonTerrestrialNetwork(true)
                .setServiceCapabilities(SubscriptionManager.getServiceCapabilitiesSet(
                    SubscriptionManager.SERVICE_CAPABILITY_DATA_BITMASK))
                .setTransferStatus(1)
                .setSatelliteESOSSupported(true)
                .setStreamingAppMaxDownlinkKbps(100000)
                .setStreamingAppMaxUplinkKbps(1000)
                .build();
    }

    @Test
    public void testSubProperties() {
        assertThat(mSubscriptionInfoUT.getMcc()).isEqualTo(310);
        assertThat(mSubscriptionInfoUT.getMccString()).isEqualTo("310");
        assertThat(mSubscriptionInfoUT.getMnc()).isEqualTo(260);
        assertThat(mSubscriptionInfoUT.getMncString()).isEqualTo("260");
        assertThat(mSubscriptionInfoUT.getNumber()).isEqualTo("12345");
        assertThat(mSubscriptionInfoUT.getDataRoaming()).isEqualTo(0);
        assertThat(mSubscriptionInfoUT.getDisplayName().toString()).isEqualTo("T-mobile");
        assertThat(mSubscriptionInfoUT.getCarrierName().toString()).isEqualTo("T-mobile");
        assertThat(mSubscriptionInfoUT.getCountryIso()).isEqualTo("us");
        assertThat(mSubscriptionInfoUT.getIconTint()).isEqualTo(255);
        assertThat(mSubscriptionInfoUT.getDisplayNameSource()).isEqualTo(0);
        assertThat(mSubscriptionInfoUT.getSubscriptionId()).isEqualTo(1);
        assertThat(mSubscriptionInfoUT.getSimSlotIndex()).isEqualTo(0);
        assertThat(mSubscriptionInfoUT.getIccId()).isEqualTo("890126042XXXXXXXXXXX");
        assertThat(mSubscriptionInfoUT.isOnlyNonTerrestrialNetwork()).isTrue();
        assertThat(mSubscriptionInfoUT.getServiceCapabilities()).isEqualTo(
                Set.of(SubscriptionManager.SERVICE_CAPABILITY_DATA));
        if (Flags.supportPsimToEsimConversion()) {
            assertThat(mSubscriptionInfoUT.getTransferStatus()).isEqualTo(1);
        }
        assertThat(mSubscriptionInfoUT.getStreamingAppMaxDownlinkKbps()).isEqualTo(100000);
        assertThat(mSubscriptionInfoUT.getStreamingAppMaxUplinkKbps()).isEqualTo(1000);
    }

    @Test
    public void testParcelUnparcel() {
        Parcel p = Parcel.obtain();
        mSubscriptionInfoUT.writeToParcel(p, 0);
        p.setDataPosition(0);
        SubscriptionInfo copy = SubscriptionInfo.CREATOR.createFromParcel(p);
        assertThat(mSubscriptionInfoUT).isEqualTo(copy);
    }

    @Test
    public void testEquals() {
        SubscriptionInfo copiedInfo = new SubscriptionInfo.Builder(mSubscriptionInfoUT).build();
        SubscriptionInfo differentDisplayName = new SubscriptionInfo.Builder(mSubscriptionInfoUT)
                .setDisplayName("Different display name")
                .build();
        SubscriptionInfo differentSubId = new SubscriptionInfo.Builder(mSubscriptionInfoUT)
                .setId(1234)
                .build();

        assertThat(mSubscriptionInfoUT).isEqualTo(copiedInfo);
        assertThat(mSubscriptionInfoUT).isNotEqualTo(differentDisplayName);
        assertThat(mSubscriptionInfoUT).isNotEqualTo(differentSubId);

        SubscriptionInfo differentServiceCapabilities =
                new SubscriptionInfo.Builder(mSubscriptionInfoUT)
                        .setServiceCapabilities(SubscriptionManager.getServiceCapabilitiesSet(
                                SubscriptionManager.SERVICE_CAPABILITY_SMS_BITMASK))
                        .build();
        assertThat(mSubscriptionInfoUT).isNotEqualTo(differentServiceCapabilities);
    }

    @Test
    public void testInvalidServiceCapability_tooLarge() {
        assertThrows("IllegalArgumentException should throw when set invalid service capability.",
                IllegalArgumentException.class,
                () -> new SubscriptionInfo.Builder()
                        .setServiceCapabilities(
                                Set.of(SubscriptionManager.SERVICE_CAPABILITY_MAX + 1))
                        .build());
    }

    @Test
    public void testInvalidServiceCapability_tooSmall() {
        assertThrows("IllegalArgumentException should throw when set invalid service capability.",
                IllegalArgumentException.class,
                () -> new SubscriptionInfo.Builder()
                        .setServiceCapabilities(
                                Set.of(SubscriptionManager.SERVICE_CAPABILITY_VOICE - 1))
                        .build());
    }

    @Test
    public void testIsActive_mepRules() {
        SubscriptionInfo embeddedNoPort = new SubscriptionInfo.Builder()
                .setSimSlotIndex(0)
                .setEmbedded(true)
                .setPortIndex(TelephonyManager.INVALID_PORT_INDEX)
                .build();
        assertThat(embeddedNoPort.isActive()).isFalse();

        SubscriptionInfo embeddedWithPort = new SubscriptionInfo.Builder()
                .setSimSlotIndex(0)
                .setEmbedded(true)
                .setPortIndex(0)
                .build();
        assertThat(embeddedWithPort.isActive()).isTrue();

        SubscriptionInfo physicalNoPort = new SubscriptionInfo.Builder()
                .setSimSlotIndex(0)
                .setEmbedded(false)
                .setPortIndex(TelephonyManager.INVALID_PORT_INDEX)
                .build();
        assertThat(physicalNoPort.isActive()).isTrue();

        SubscriptionInfo remoteSim = new SubscriptionInfo.Builder()
                .setSimSlotIndex(SubscriptionManager.INVALID_SIM_SLOT_INDEX)
                .setType(SubscriptionManager.SUBSCRIPTION_TYPE_REMOTE_SIM)
                .build();
        assertThat(remoteSim.isActive()).isTrue();
    }

    @Test
    public void testIsActive_parityWithSubscriptionInfoInternal() {
        // 1. Embedded without port
        SubscriptionInfo info1 = new SubscriptionInfo.Builder()
                .setSimSlotIndex(0).setEmbedded(true)
                .setPortIndex(TelephonyManager.INVALID_PORT_INDEX).build();
        SubscriptionInfoInternal internal1 = new SubscriptionInfoInternal.Builder()
                .setSimSlotIndex(0).setEmbedded(1)
                .setPortIndex(TelephonyManager.INVALID_PORT_INDEX).build();
        assertThat(info1.isActive()).isEqualTo(internal1.isActive());

        // 2. Embedded with port
        SubscriptionInfo info2 = new SubscriptionInfo.Builder()
                .setSimSlotIndex(0).setEmbedded(true).setPortIndex(0).build();
        SubscriptionInfoInternal internal2 = new SubscriptionInfoInternal.Builder()
                .setSimSlotIndex(0).setEmbedded(1).setPortIndex(0).build();
        assertThat(info2.isActive()).isEqualTo(internal2.isActive());

        // 3. Physical SIM
        SubscriptionInfo info3 = new SubscriptionInfo.Builder()
                .setSimSlotIndex(0).setEmbedded(false)
                .setPortIndex(TelephonyManager.INVALID_PORT_INDEX).build();
        SubscriptionInfoInternal internal3 = new SubscriptionInfoInternal.Builder()
                .setSimSlotIndex(0).setEmbedded(0)
                .setPortIndex(TelephonyManager.INVALID_PORT_INDEX).build();
        assertThat(info3.isActive()).isEqualTo(internal3.isActive());

        // 4. Remote SIM
        SubscriptionInfo info4 = new SubscriptionInfo.Builder()
                .setSimSlotIndex(SubscriptionManager.INVALID_SIM_SLOT_INDEX)
                .setType(SubscriptionManager.SUBSCRIPTION_TYPE_REMOTE_SIM)
                .build();
        SubscriptionInfoInternal internal4 = new SubscriptionInfoInternal.Builder()
                .setSimSlotIndex(SubscriptionManager.INVALID_SIM_SLOT_INDEX)
                .setType(SubscriptionManager.SUBSCRIPTION_TYPE_REMOTE_SIM)
                .build();
        assertThat(info4.isActive()).isEqualTo(internal4.isActive());

        // 5. Inactive slot
        SubscriptionInfo info5 = new SubscriptionInfo.Builder()
                .setSimSlotIndex(SubscriptionManager.INVALID_SIM_SLOT_INDEX)
                .setType(SubscriptionManager.SUBSCRIPTION_TYPE_LOCAL_SIM)
                .build();
        SubscriptionInfoInternal internal5 = new SubscriptionInfoInternal.Builder()
                .setSimSlotIndex(SubscriptionManager.INVALID_SIM_SLOT_INDEX)
                .setType(SubscriptionManager.SUBSCRIPTION_TYPE_LOCAL_SIM)
                .build();
        assertThat(info5.isActive()).isEqualTo(internal5.isActive());
    }
}
