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

package com.android.internal.telephony.security;

import static android.telephony.SecurityAlgorithmUpdate.CONNECTION_EVENT_PS_SIGNALLING_3G;
import static android.telephony.SecurityAlgorithmUpdate.CONNECTION_EVENT_VOLTE_SIP;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_ALGORITHM_A50;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_ALGORITHM_A53;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_ALGORITHM_AUTH_HMAC_SHA2_256_128;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_ALGORITHM_EEA2;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_ALGORITHM_HMAC_SHA1_96;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_ALGORITHM_UEA1;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_LEVEL_INSECURE;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_LEVEL_LEGACY;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_LEVEL_SECURE;
import static android.telephony.SecurityAlgorithmUpdate.SECURITY_ALGORITHM_SIP_NO_IPSEC_CONFIG;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;

import android.hardware.radio.network.ConnectionEvent;
import android.hardware.radio.network.SecurityAlgorithm;
import android.os.Parcel;
import android.platform.test.annotations.EnableFlags;
import android.telephony.SecurityAlgorithmUpdate;

import com.android.internal.telephony.RILUtils;
import com.android.internal.telephony.flags.Flags;

import org.junit.Test;

public final class SecurityAlgorithmUpdateTest {
    private final long mCurrentTimeMillis = System.currentTimeMillis();

    @Test
    public void testEqualsAndHash() {
        SecurityAlgorithmUpdate update = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_EEA2,
                SECURITY_ALGORITHM_HMAC_SHA1_96, false, mCurrentTimeMillis);
        SecurityAlgorithmUpdate sameUpdate = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_EEA2,
                SECURITY_ALGORITHM_HMAC_SHA1_96, false, mCurrentTimeMillis);

        assertThat(update).isEqualTo(sameUpdate);
        assertThat(update.hashCode()).isEqualTo(sameUpdate.hashCode());
    }

    @Test
    public void testNotEqualsAndHash() {
        SecurityAlgorithmUpdate update = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_EEA2,
                SECURITY_ALGORITHM_HMAC_SHA1_96, false, mCurrentTimeMillis);
        SecurityAlgorithmUpdate sameUpdate = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_EEA2,
                SECURITY_ALGORITHM_HMAC_SHA1_96, true, mCurrentTimeMillis);

        assertThat(update).isNotEqualTo(sameUpdate);
        assertThat(update.hashCode()).isNotEqualTo(sameUpdate.hashCode());
    }

    @Test
    public void testGetters() {
        // Old constructor
        SecurityAlgorithmUpdate algorithmUpdate = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_EEA2,
                SECURITY_ALGORITHM_HMAC_SHA1_96, false);

        assertThat(algorithmUpdate.getConnectionEvent()).isEqualTo(CONNECTION_EVENT_VOLTE_SIP);
        assertThat(algorithmUpdate.getEncryption()).isEqualTo(SECURITY_ALGORITHM_EEA2);
        assertThat(algorithmUpdate.getIntegrity()).isEqualTo(SECURITY_ALGORITHM_HMAC_SHA1_96);
        assertThat(algorithmUpdate.isUnprotectedEmergency()).isFalse();
        assertEquals(algorithmUpdate.getTimestampMillis(), 0L);

        // New constructor including a timestamp.
        SecurityAlgorithmUpdate update = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_EEA2,
                SECURITY_ALGORITHM_HMAC_SHA1_96, false, mCurrentTimeMillis);

        assertThat(update.getConnectionEvent()).isEqualTo(CONNECTION_EVENT_VOLTE_SIP);
        assertThat(update.getEncryption()).isEqualTo(SECURITY_ALGORITHM_EEA2);
        assertThat(update.getIntegrity()).isEqualTo(SECURITY_ALGORITHM_HMAC_SHA1_96);
        assertThat(update.isUnprotectedEmergency()).isFalse();
        assertEquals(update.getTimestampMillis(), mCurrentTimeMillis);
    }

    @Test
    public void testParcel() {
        SecurityAlgorithmUpdate update = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_EEA2,
                SECURITY_ALGORITHM_HMAC_SHA1_96, false, mCurrentTimeMillis);

        Parcel p = Parcel.obtain();
        update.writeToParcel(p, 0);
        p.setDataPosition(0);

        SecurityAlgorithmUpdate fromParcel = SecurityAlgorithmUpdate.CREATOR.createFromParcel(p);
        assertThat(fromParcel).isEqualTo(update);
    }

    @Test
    public void testConvertSecurityAlgorithmUpdate() {
        android.hardware.radio.network.SecurityAlgorithmUpdate aidlUpdate =
                new android.hardware.radio.network.SecurityAlgorithmUpdate();
        aidlUpdate.connectionEvent = ConnectionEvent.PS_SIGNALLING_3G;
        aidlUpdate.encryption = SecurityAlgorithm.UEA1;
        aidlUpdate.integrity = SecurityAlgorithm.AUTH_HMAC_SHA2_256_128;
        aidlUpdate.isUnprotectedEmergency = true;

        validateNetworkSecurityEvent(RILUtils.convertSecurityAlgorithmUpdate(aidlUpdate),
                new SecurityAlgorithmUpdate(
                        CONNECTION_EVENT_PS_SIGNALLING_3G,
                        SECURITY_ALGORITHM_UEA1,
                        SECURITY_ALGORITHM_AUTH_HMAC_SHA2_256_128,
                        true,
                        System.currentTimeMillis()));
    }

    @Test
    @EnableFlags(Flags.FLAG_KEY_ENABLE_CELLULAR_SECURITY_API)
    public void testGetSecurityLevel() {
        // Both encryption and integrity insecure
        SecurityAlgorithmUpdate algorithmUpdateInsecure = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_A50, SECURITY_ALGORITHM_A50, false,
                mCurrentTimeMillis);

        assertThat(algorithmUpdateInsecure.getSecurityLevel()).isEqualTo(SECURITY_LEVEL_INSECURE);

        //Encryption insecure and integrity legacy
        SecurityAlgorithmUpdate algorithmUpdateEncryptionInsecure = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_A50, SECURITY_ALGORITHM_HMAC_SHA1_96,
                false, mCurrentTimeMillis);
        assertThat(algorithmUpdateEncryptionInsecure.getSecurityLevel()).isEqualTo(
                SECURITY_LEVEL_INSECURE);

        // Integrity insecure
        SecurityAlgorithmUpdate algorithmUpdateIntegrityInsecure = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_A53, SECURITY_ALGORITHM_A50, false,
                mCurrentTimeMillis);

        assertThat(algorithmUpdateIntegrityInsecure.getSecurityLevel()).isEqualTo(
                SECURITY_LEVEL_INSECURE);

        // Both encryption and integrity secure
        SecurityAlgorithmUpdate algorithmUpdateSecure = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_SIP_NO_IPSEC_CONFIG,
                SECURITY_ALGORITHM_A53, false, mCurrentTimeMillis);

        assertThat(algorithmUpdateSecure.getSecurityLevel()).isEqualTo(SECURITY_LEVEL_SECURE);

        // Both encryption and integrity legacy
        SecurityAlgorithmUpdate algorithmUpdateLegacy = new SecurityAlgorithmUpdate(
                CONNECTION_EVENT_VOLTE_SIP, SECURITY_ALGORITHM_UEA1,
                SECURITY_ALGORITHM_HMAC_SHA1_96, false, mCurrentTimeMillis);

        assertThat(algorithmUpdateLegacy.getSecurityLevel()).isEqualTo(SECURITY_LEVEL_LEGACY);
    }

    private void validateNetworkSecurityEvent(
            SecurityAlgorithmUpdate sendEvent, SecurityAlgorithmUpdate receivedUpdate) {
        assertEquals(sendEvent.getConnectionEvent(), receivedUpdate.getConnectionEvent());
        assertEquals(sendEvent.getEncryption(), receivedUpdate.getEncryption());
        assertEquals(sendEvent.getIntegrity(), receivedUpdate.getIntegrity());
        assertEquals(sendEvent.isUnprotectedEmergency(), receivedUpdate.isUnprotectedEmergency());
        assertEquals(sendEvent.getTimestampMillis(), receivedUpdate.getTimestampMillis());
        assertEquals(sendEvent.getSecurityLevel(), receivedUpdate.getSecurityLevel());
    }
}
