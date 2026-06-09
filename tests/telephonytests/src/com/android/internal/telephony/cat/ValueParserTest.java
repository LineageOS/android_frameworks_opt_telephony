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

package com.android.internal.telephony.cat;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import com.android.internal.telephony.uicc.IccUtils;

import org.junit.Test;

import java.lang.reflect.Method;

public class ValueParserTest {
    @Test
    public void testRetrieveCellBroadcastCodingScheme() throws Exception {
        // Group 0000: GSM 7-bit packed
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("00"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x00);

        // Group 01xx, alphabet 01: 8-bit data
        ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("44"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x04);

        // Group 01xx, alphabet 10: UCS2
        ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("48"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x08);

        // Group 0001, alphabet 01: UCS2
        ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("11"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x08);

        // Group 0010, language 01: UCS2
        ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("21"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x08);

        // Group 0010, language 02: UCS2
        ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("22"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x08);

        // Group 0010, language 03: UCS2
        ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("23"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x08);

        // Group 0001, alphabet 00: GSM 7-bit packed
        ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("10"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x00);

        // Group 01xx, alphabet 0: GSM 7-bit packed
        ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("40"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x00);

        // Group 1111, alphabet 0: GSM 7-bit packed
        ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("F0"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x00);

        // Group 1111, alphabet 1: 8-bit data
        ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes("F4"),
                0);
        assertThat(ValueParser.retrieveCellBroadcastCodingScheme(ctlv)).isEqualTo((byte) 0x04);
    }

    @Test
    public void testRetrieveCellBroadcastCodingSchemeForNotSupportedScheme() throws Exception {
        // Compression not supported (group 6, bit 5 set)
        assertCellBroadcastCodingSchemeThrows("60");

        // Group 2, language 0 (unsupported language)
        assertCellBroadcastCodingSchemeThrows("20");

        // Group 2, language 4 (unsupported language)
        assertCellBroadcastCodingSchemeThrows("24");

        // Group 3 (unsupported group)
        assertCellBroadcastCodingSchemeThrows("30");

        // Group 4, alphabet 3 (reserved)
        assertCellBroadcastCodingSchemeThrows("4C");

        // Group 8 (unsupported group)
        assertCellBroadcastCodingSchemeThrows("80");

        // Group 9 (unsupported message type for UDH)
        assertCellBroadcastCodingSchemeThrows("90");
    }

    private void assertCellBroadcastCodingSchemeThrows(String hexDcs) {
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                1,
                IccUtils.hexStringToBytes(hexDcs),
                0);
        ResultException e = assertThrows(
                ResultException.class,
                () -> ValueParser.retrieveCellBroadcastCodingScheme(ctlv));
        assertThat(e.result()).isEqualTo(ResultCode.CMD_DATA_NOT_UNDERSTOOD);
    }

    @Test
    public void testRetrieveCellBroadcastCodingSchemeForZeroLength() throws Exception {
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                0,
                IccUtils.hexStringToBytes(""),
                0);

        ResultException e = assertThrows(
                ResultException.class,
                () -> ValueParser.retrieveCellBroadcastCodingScheme(ctlv));
        assertThat(e.result()).isEqualTo(ResultCode.CMD_DATA_NOT_UNDERSTOOD);
    }

    @Test
    public void testRetrieveUssdStringForZeroLength() throws Exception {
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                false,
                0,
                IccUtils.hexStringToBytes(""),
                0);

        String result = invokeRetrieveUssdString(ctlv, (byte) 0x00);
        assertThat(result).isNull();
    }

    @Test
    public void testRetrieveUssdStringForGsm7BitDefault() throws Exception {
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                true,
                0x39,
                IccUtils.hexStringToBytes(
                        "F041E19058341E9149E592D9743EA151E9945AB55EB1596D2B2C1E93CBE6333A"
                        + "AD5EB3DBEE373C2E9FD3EBF63B3EAF6FC564335ACD76C3E560"),
                0);

        String result = invokeRetrieveUssdString(ctlv, (byte) 0x00);
        assertThat(result).isEqualTo(
                "ABCDEFGHIJKLMNOPQRSTUVWXYZ-abcdefghijklmnopqrstuvwxyz-1234567890");
    }

    @Test
    public void testRetrieveUssdStringForGsm7BitWithLanguageIndicator() throws Exception {
        // DCS 0x10 -> Coding Group 0x01, Alphabet 0x00 (7-bit packed).
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                true,
                0x39,
                IccUtils.hexStringToBytes(
                        "1041E19058341E9149E592D9743EA151E9945AB55EB1596D2B2C1E93CBE6333A"
                        + "AD5EB3DBEE373C2E9FD3EBF63B3EAF6FC564335ACD76C3E560"),
                0);

        String result = invokeRetrieveUssdString(ctlv, (byte) 0x00);
        // The first 3 characters ("ABC") should be stripped as the language indicator.
        assertThat(result).isEqualTo(
                "DEFGHIJKLMNOPQRSTUVWXYZ-abcdefghijklmnopqrstuvwxyz-1234567890");
    }

    @Test
    public void testRetrieveUssdStringForGsm7BitWithLanguageIndicatorShort() throws Exception {
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                true,
                0x02,
                IccUtils.hexStringToBytes("1031"),
                0);

        String result = invokeRetrieveUssdString(ctlv, (byte) 0x00);
        // Payload decodes to "1", which is shorter than the 3-character language indicator
        assertThat(result).isEqualTo("");
    }

    @Test
    public void testRetrieveUssdStringForGsm8Bit() throws Exception {
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                true,
                0x41,
                IccUtils.hexStringToBytes(
                        "444142434445464748494A4B4C4D4E4F505152535455565758595A2D61626364"
                        + "65666768696A6B6C6D6E6F707172737475767778797A2D31323334353637383930"),
                0);

        String result = invokeRetrieveUssdString(ctlv, (byte) 0x04);
        assertThat(result).isEqualTo(
                "ABCDEFGHIJKLMNOPQRSTUVWXYZ-abcdefghijklmnopqrstuvwxyz-1234567890");
    }

    @Test
    public void testRetrieveUssdStringForUcs2() throws Exception {
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                true,
                0x19,
                IccUtils.hexStringToBytes("48041704140420041004120421042204120423041904220415"),
                0);

        String result = invokeRetrieveUssdString(ctlv, (byte) 0x08);
        assertThat(result).isEqualTo("ЗДРАВСТВУЙТЕ");
    }

    @Test
    public void testRetrieveUssdStringForUcs2WithLanguageIndicator() throws Exception {
        // DCS 0x11 -> Coding Group 0x01, Alphabet 0x01 (UCS2).
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                true,
                0x1B,
                IccUtils.hexStringToBytes(
                        "11656E041704140420041004120421042204120423041904220415"),
                0);

        String result = invokeRetrieveUssdString(ctlv, (byte) 0x08);
        // The 2-byte language indicator "656E" should be skipped.
        assertThat(result).isEqualTo("ЗДРАВСТВУЙТЕ");
    }

    @Test
    public void testRetrieveUssdStringForUcs2WithLanguageIndicatorShort() throws Exception {
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.USSD_STRING.value(),
                true,
                0x02,
                IccUtils.hexStringToBytes("1165"),
                0);

        String result = invokeRetrieveUssdString(ctlv, (byte) 0x08);
        // Payload has only 1 byte, which is shorter than the 2-byte language indicator
        assertThat(result).isEqualTo("");
    }

    @Test
    public void testRetrieveAddress() throws Exception {
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.ADDRESS.value(),
                false,
                3,
                IccUtils.hexStringToBytes("801234"),
                0);

        String result = ValueParser.retrieveAddress(ctlv);
        assertThat(result).isEqualTo("2143");
    }

    @Test
    public void testRetrieveAddressForInvalidLength() throws Exception {
        ComprehensionTlv ctlv = new ComprehensionTlv(
                ComprehensionTlvTag.ADDRESS.value(),
                false,
                7,
                IccUtils.hexStringToBytes("801234"),
                0);

        ResultException e = assertThrows(
                ResultException.class,
                () -> ValueParser.retrieveAddress(ctlv));
        assertThat(e.result()).isEqualTo(ResultCode.CMD_DATA_NOT_UNDERSTOOD);
    }

    private String invokeRetrieveUssdString(ComprehensionTlv ctlv, byte codingScheme) {
        try {
            Method method = ValueParser.class.getDeclaredMethod(
                    "retrieveUssdString", ComprehensionTlv.class, byte.class);
            method.setAccessible(true);
            return (String) method.invoke(null, ctlv, codingScheme);
        } catch (Exception e) {
            throw new RuntimeException("Failed to invoke retrieveUssdString");
        }
    }
}
