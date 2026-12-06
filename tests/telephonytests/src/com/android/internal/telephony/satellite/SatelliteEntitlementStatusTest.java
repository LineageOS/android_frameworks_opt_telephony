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

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.os.Parcel;
import android.telephony.satellite.SatelliteEntitlementStatus;
import android.telephony.satellite.SatelliteManager;

import org.junit.Test;

public class SatelliteEntitlementStatusTest {

    @Test
    public void testBuilderAndGetters() {
        SatelliteEntitlementStatus status = new SatelliteEntitlementStatus.Builder()
                .setEnabled(true)
                .setDataMode(SatelliteManager.SATELLITE_DATA_SUPPORT_CONSTRAINED)
                .setVoiceStatus(SatelliteManager.SATELLITE_VOICE_SUPPORT_RESTRICTED)
                .build();

        assertTrue(status.isEnabled());
        assertEquals(SatelliteManager.SATELLITE_DATA_SUPPORT_CONSTRAINED, status.getDataMode());
        assertEquals(SatelliteManager.SATELLITE_VOICE_SUPPORT_RESTRICTED, status.getVoiceStatus());
    }

    @Test
    public void testParcel() {
        SatelliteEntitlementStatus status = new SatelliteEntitlementStatus.Builder()
                .setEnabled(true)
                .setDataMode(SatelliteManager.SATELLITE_DATA_SUPPORT_CONSTRAINED)
                .setVoiceStatus(SatelliteManager.SATELLITE_VOICE_SUPPORT_RESTRICTED)
                .build();

        Parcel parcel = Parcel.obtain();
        status.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        SatelliteEntitlementStatus fromParcel =
                SatelliteEntitlementStatus.CREATOR.createFromParcel(parcel);
        parcel.recycle();

        assertThat(status).isEqualTo(fromParcel);
    }

    @Test
    public void testEquals() {
        SatelliteEntitlementStatus status1 = new SatelliteEntitlementStatus.Builder()
                .setEnabled(true)
                .setDataMode(SatelliteManager.SATELLITE_DATA_SUPPORT_CONSTRAINED)
                .setVoiceStatus(SatelliteManager.SATELLITE_VOICE_SUPPORT_RESTRICTED)
                .build();

        SatelliteEntitlementStatus status2 = new SatelliteEntitlementStatus.Builder()
                .setEnabled(true)
                .setDataMode(SatelliteManager.SATELLITE_DATA_SUPPORT_CONSTRAINED)
                .setVoiceStatus(SatelliteManager.SATELLITE_VOICE_SUPPORT_RESTRICTED)
                .build();

        assertEquals(status1, status2);

        SatelliteEntitlementStatus status3 = new SatelliteEntitlementStatus.Builder()
                .setEnabled(false)
                .setDataMode(SatelliteManager.SATELLITE_DATA_SUPPORT_CONSTRAINED)
                .setVoiceStatus(SatelliteManager.SATELLITE_VOICE_SUPPORT_RESTRICTED)
                .build();

        assertNotEquals(status1, status3);
    }
}
