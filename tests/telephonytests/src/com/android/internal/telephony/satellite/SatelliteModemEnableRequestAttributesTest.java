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

import android.os.Parcel;
import android.telephony.satellite.SatelliteModemEnableRequestAttributes;
import android.telephony.satellite.SatelliteSubscriptionInfo;

import org.junit.Test;

public class SatelliteModemEnableRequestAttributesTest {
    private static final String TEST_ICC_ID = "8901000000000000000";
    private static final String TEST_NIDD_APN = "test.nidd.apn";
    private static final int TEST_TRAILING_VALUE = 0x5A5A5A5A;

    @Test
    public void testConstructorAndGetters() {
        SatelliteSubscriptionInfo subscriptionInfo =
                new SatelliteSubscriptionInfo(TEST_ICC_ID, TEST_NIDD_APN);
        SatelliteModemEnableRequestAttributes attributes =
                new SatelliteModemEnableRequestAttributes(true, false, true, subscriptionInfo);

        assertTrue(attributes.isEnabled());
        assertFalse(attributes.isForDemoMode());
        assertTrue(attributes.isForEmergencyMode());
        assertEquals(subscriptionInfo, attributes.getSatelliteSubscriptionInfo());
    }

    @Test
    public void testParcel() {
        SatelliteModemEnableRequestAttributes attributes = createAttributes();
        Parcel p = Parcel.obtain();
        try {
            attributes.writeToParcel(p, 0);
            p.setDataPosition(0);

            SatelliteModemEnableRequestAttributes fromParcel =
                    SatelliteModemEnableRequestAttributes.CREATOR.createFromParcel(p);

            assertEquals(attributes, fromParcel);
            // Reading must consume exactly the bytes that writing produced.
            assertEquals(0, p.dataAvail());
        } finally {
            p.recycle();
        }
    }

    @Test
    public void testParcel_withTrailingData() {
        SatelliteModemEnableRequestAttributes attributes = createAttributes();
        Parcel p = Parcel.obtain();
        try {
            p.writeParcelable(attributes, 0);
            p.writeInt(TEST_TRAILING_VALUE);
            p.setDataPosition(0);

            SatelliteModemEnableRequestAttributes fromParcel =
                    p.readParcelable(
                            SatelliteModemEnableRequestAttributes.class.getClassLoader(),
                            SatelliteModemEnableRequestAttributes.class);

            assertEquals(attributes, fromParcel);
            // Data written after the object must still be read back unchanged.
            assertEquals(TEST_TRAILING_VALUE, p.readInt());
            assertEquals(0, p.dataAvail());
        } finally {
            p.recycle();
        }
    }

    private static SatelliteModemEnableRequestAttributes createAttributes() {
        return new SatelliteModemEnableRequestAttributes(
                true, false, true, new SatelliteSubscriptionInfo(TEST_ICC_ID, TEST_NIDD_APN));
    }
}
