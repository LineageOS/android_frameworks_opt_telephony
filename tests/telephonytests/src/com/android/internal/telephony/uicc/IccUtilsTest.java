/*
 * Copyright 2019 The Android Open Source Project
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

package com.android.internal.telephony.uicc;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;

import android.text.TextUtils;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class IccUtilsTest {
    private static final int NUM_FPLMN = 3;
    private static final List<String> FPLMNS_SAMPLE = Arrays.asList("123456", "12345", "54321");
    private static final int DATA_LENGTH = 12;
    private static final String EMOJI = new String(Character.toChars(0x1F642));

    @Test
    public void encodeFplmns() {
        byte[] encodedFplmns = IccUtils.encodeFplmns(FPLMNS_SAMPLE, DATA_LENGTH);
        int numValidPlmns = 0;
        for (int i = 0; i < NUM_FPLMN; i++) {
            String parsed = IccUtils.bcdPlmnToString(encodedFplmns, i * IccUtils.FPLMN_BYTE_SIZE);
            assertEquals(FPLMNS_SAMPLE.get(i), parsed);
            // we count the valid (non empty) records and only increment if valid
            if (!TextUtils.isEmpty(parsed)) numValidPlmns++;
        }
        assertEquals(NUM_FPLMN, numValidPlmns);
    }

    @Test
    public void stringToAdnStringField_gsmBasic() {
        String alphaTag = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz 1234567890"
                + "!@#$%&*()_+,.?;:<>";

        byte[] result = IccUtils.stringToAdnStringField(alphaTag);
        assertThat(result.length).isEqualTo(alphaTag.length());
        assertThat(IccUtils.adnStringFieldToString(result, 0, result.length))
                .isEqualTo(alphaTag);
    }

    @Test
    public void stringToAdnStringField_nonGsm() {
        String alphaTag = "日本";

        byte[] result = IccUtils.stringToAdnStringField(alphaTag);
        assertThat(result.length).isEqualTo(alphaTag.length() * 2 + 1);
        assertThat(result[0]).isEqualTo((byte) 0x80);
        assertThat(IccUtils.adnStringFieldToString(result, 0, result.length))
                .isEqualTo(alphaTag);
    }

    @Test
    public void stringToAdnStringField_mixed() {
        String alphaTag = "ni=日;hon=本;";

        byte[] result = IccUtils.stringToAdnStringField(alphaTag);
        assertThat(result.length).isEqualTo(alphaTag.length() * 2 + 1);
        assertThat(result[0]).isEqualTo((byte) 0x80);
        assertThat(IccUtils.adnStringFieldToString(result, 0, result.length))
                .isEqualTo(alphaTag);
    }

    @Test
    public void stringToAdnStringField_gsmWithEmoji() {
        String alphaTag = ":)=" + EMOJI + ";";

        byte[] result = IccUtils.stringToAdnStringField(alphaTag);
        assertThat(result.length).isEqualTo(alphaTag.length() * 2 + 1);
        assertThat(IccUtils.adnStringFieldToString(result, 0, result.length))
                .isEqualTo(alphaTag);
    }

    @Test
    public void stringToAdnStringField_mixedWithEmoji() {
        String alphaTag = "ni=日;hon=本;:)=" + EMOJI + ";";

        byte[] result = IccUtils.stringToAdnStringField(alphaTag);
        assertThat(result.length).isEqualTo(alphaTag.length() * 2 + 1);
        assertThat(result[0]).isEqualTo((byte) 0x80);
        assertThat(IccUtils.adnStringFieldToString(result, 0, result.length))
                .isEqualTo(alphaTag);
    }

    @Test
    public void testGetFormattedAid() {
        assertThat(IccUtils.getFormattedAid("a0000005591010")).isEqualTo(UiccConstants.AID_ISDR);
        assertThat(IccUtils.getFormattedAid("A0000005591010")).isEqualTo(UiccConstants.AID_ISDR);
        assertThat(IccUtils.getFormattedAid("  a0000005591010  "))
                .isEqualTo(UiccConstants.AID_ISDR);
        assertThat(IccUtils.getFormattedAid("  A0000005591010  "))
                .isEqualTo(UiccConstants.AID_ISDR);

        // Suffix bypass / root normalization checks
        assertThat(IccUtils.getFormattedAid(UiccConstants.AID_ISDR + "FFFF"))
                .isEqualTo(UiccConstants.AID_ISDR);
        assertThat(IccUtils.getFormattedAid("  " + UiccConstants.AID_ISDR.toLowerCase() + "ffff  "))
                .isEqualTo(UiccConstants.AID_ISDR);
        assertThat(IccUtils.getFormattedAid(UiccConstants.AID_ARAM + "1234"))
                .isEqualTo(UiccConstants.AID_ARAM);
        assertThat(IccUtils.getFormattedAid(UiccConstants.AID_ARAD + "ABCD"))
                .isEqualTo(UiccConstants.AID_ARAD);
        assertThat(IccUtils.getFormattedAid(UiccConstants.AID_ISD + "9999"))
                .isEqualTo(UiccConstants.AID_ISD);
        assertThat(IccUtils.getFormattedAid(UiccConstants.AID_PKCS15 + "5678"))
                .isEqualTo(UiccConstants.AID_PKCS15);

        assertThat(IccUtils.getFormattedAid(null)).isEqualTo(UiccConstants.AID_DEFAULT);
        assertThat(IccUtils.getFormattedAid("")).isEqualTo(UiccConstants.AID_DEFAULT);
        assertThat(IccUtils.getFormattedAid("   ")).isEqualTo(UiccConstants.AID_DEFAULT);
    }

    @Test
    public void testIsEitherPrefixMatch() {
        assertThat(IccUtils.isEitherPrefixMatch("A0000005591010", UiccConstants.AID_ISDR)).isTrue();
        assertThat(IccUtils.isEitherPrefixMatch(UiccConstants.AID_ISDR, "A0000005591010")).isTrue();
        assertThat(IccUtils.isEitherPrefixMatch("A0000005599999", UiccConstants.AID_ISDR))
                .isFalse();
        assertThat(IccUtils.isEitherPrefixMatch((String) null, UiccConstants.AID_ISDR)).isFalse();

        byte[] prefixBytes = new byte[] {(byte) 0xA0, 0x00, 0x00, 0x05, 0x59, 0x10, 0x10};
        assertThat(IccUtils.isEitherPrefixMatch(prefixBytes, UiccConstants.AID_ISDR_BYTES))
                .isTrue();
        assertThat(IccUtils.isEitherPrefixMatch(UiccConstants.AID_ISDR_BYTES, prefixBytes))
                .isTrue();
    }

    @Test
    public void testIsRestrictedAid() {
        assertThat(IccUtils.isRestrictedAid(UiccConstants.AID_ISDR)).isTrue();
        assertThat(IccUtils.isRestrictedAid(UiccConstants.AID_ISDR + "FFFF")).isTrue();
        assertThat(IccUtils.isRestrictedAid("A0000005591010")).isTrue(); // Prefix match
        assertThat(IccUtils.isRestrictedAid("A0000005599999")).isFalse();
        assertThat(IccUtils.isRestrictedAid("")).isTrue();
        assertThat(IccUtils.isRestrictedAid((String) null)).isTrue();

        byte[] prefixBytes = new byte[] {(byte) 0xA0, 0x00, 0x00, 0x05, 0x59, 0x10, 0x10};
        assertThat(IccUtils.isRestrictedAid(prefixBytes)).isTrue();
        byte[] nonMatchingBytes =
                new byte[] {(byte) 0xA0, 0x00, 0x00, 0x05, 0x59, (byte) 0xFF, 0x10};
        assertThat(IccUtils.isRestrictedAid(nonMatchingBytes)).isFalse();
        assertThat(IccUtils.isRestrictedAid((byte[]) null)).isTrue();
        assertThat(IccUtils.isRestrictedAid(new byte[0])).isTrue();
    }

    @Test
    public void testGetFormattedAid_normalAid_returnsFormattedAid() {
        assertThat(IccUtils.getFormattedAid("  a0000000041010  ")).isEqualTo("A0000000041010");
        assertThat(IccUtils.getFormattedAid("A000000151000000")).isEqualTo("A000000151000000");
    }

    @Test
    public void testUiccConstantsAidsAreUppercase() {
        verifyIsUppercase(UiccConstants.AID_DEFAULT);
        verifyIsUppercase(UiccConstants.AID_ISD);
        verifyIsUppercase(UiccConstants.AID_ISDR);
        verifyIsUppercase(UiccConstants.AID_ARAM);
        verifyIsUppercase(UiccConstants.AID_ARAD);
        verifyIsUppercase(UiccConstants.AID_PKCS15);
    }

    @Test
    public void testUiccConstantsBytesAndStringsMatch() {
        assertThat(IccUtils.bytesToHexString(UiccConstants.AID_DEFAULT_BYTES))
                .isEqualTo(UiccConstants.AID_DEFAULT);
        assertThat(IccUtils.bytesToHexString(UiccConstants.AID_ISDR_BYTES))
                .isEqualTo(UiccConstants.AID_ISDR);
        assertThat(IccUtils.bytesToHexString(UiccConstants.AID_ISD_BYTES))
                .isEqualTo(UiccConstants.AID_ISD);
        assertThat(IccUtils.bytesToHexString(UiccConstants.AID_ARAM_BYTES))
                .isEqualTo(UiccConstants.AID_ARAM);
        assertThat(IccUtils.bytesToHexString(UiccConstants.AID_ARAD_BYTES))
                .isEqualTo(UiccConstants.AID_ARAD);
        assertThat(IccUtils.bytesToHexString(UiccConstants.AID_PKCS15_BYTES))
                .isEqualTo(UiccConstants.AID_PKCS15);
    }

    private void verifyIsUppercase(String str) {
        assertThat(str).isNotNull();
        assertThat(str.toUpperCase(java.util.Locale.ROOT)).isEqualTo(str);
    }
}
