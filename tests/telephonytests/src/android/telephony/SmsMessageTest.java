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

package android.telephony;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import androidx.test.filters.SmallTest;

import com.android.internal.telephony.SmsConstants;
import com.android.internal.telephony.cdma.sms.SmsEnvelope;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class SmsMessageTest {
    @Test @SmallTest
    public void testCreateInvalidSmsMessage() {
        // should return null instead of SmsMessage with null wrappedMessage
        assertEquals(null, android.telephony.SmsMessage.createFromPdu(
                null, SmsConstants.FORMAT_3GPP2));
        assertEquals(null, android.telephony.SmsMessage.createFromPdu(
                null, SmsConstants.FORMAT_3GPP));
        assertEquals(null, android.telephony.SmsMessage.createFromPdu(null));
    }

    @Test @SmallTest
    public void testPreprocessCdmaFdeaWapInvalidUserData() throws IOException {
        // Attack payload bearerData:
        // 00 (MESSAGE_IDENTIFIER subparam ID)
        // 03 (MESSAGE_IDENTIFIER subparam len)
        // 10 00 00 (MESSAGE_IDENTIFIER data: DELIVER, msgId=0, no UDH)
        // 01 (USER_DATA subparam ID)
        // 0B (USER_DATA subparam len = 11 bytes)
        // 00 48 00 18 80 00 00 08 00 00 00 (USER_DATA data: msgEncoding=0, numFields=9,
        //     and the inner payload = 00 03 10 00 00 01 00 00 00,
        //     which has nested USER_DATA subparam len = 0)
        byte[] bearerData = new byte[] {
            0x00, 0x03, 0x10, 0x00, 0x00, 0x01, 0x0B, 0x00,
            0x48, 0x00, 0x18, (byte) 0x80, 0x00, 0x00, 0x08, 0x00,
            0x00, 0x00
        };

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);

        // env.messageType = POINT_TO_POINT (0)
        dos.writeInt(0);
        // env.teleService = TELESERVICE_FDEA_WAP (0xFDEA)
        dos.writeInt(SmsEnvelope.TELESERVICE_FDEA_WAP);
        // env.serviceCategory = 0
        dos.writeInt(0);

        // addr.digitMode = DIGIT_MODE_4BIT_DTMF (0)
        dos.writeByte(0);
        // addr.numberMode = 0
        dos.writeByte(0);
        // addr.ton = 0
        dos.writeByte(0);
        // addr.numberPlan = 1
        dos.writeByte(1);

        // length = 5 digits
        dos.writeByte(5);
        // origBytes
        dos.write(new byte[]{1, 2, 3, 4, 5});

        // env.bearerReply = 0
        dos.writeInt(0);
        // env.replySeqNo = 0
        dos.writeByte(0);
        // env.errorClass = 0
        dos.writeByte(0);
        // env.causeCode = 0
        dos.writeByte(0);

        // bearerDataLength
        dos.writeInt(bearerData.length);
        // bearerData
        dos.write(bearerData);

        dos.close();
        byte[] pdu = baos.toByteArray();

        // Parse SMS. This will parse the outer SMS successfully.
        android.telephony.SmsMessage sms = android.telephony.SmsMessage.createFromPdu(
                pdu, SmsConstants.FORMAT_3GPP2);
        assertNotNull(sms);

        com.android.internal.telephony.cdma.SmsMessage cdmaSms =
                (com.android.internal.telephony.cdma.SmsMessage) sms.mWrappedSmsMessage;
        assertNotNull(cdmaSms);

        // Verify that the teleservice is indeed TELESERVICE_FDEA_WAP
        assertEquals(SmsEnvelope.TELESERVICE_FDEA_WAP, cdmaSms.getTeleService());

        // preprocessCdmaFdeaWap() should return false (indicating failed parsing/preprocessing)
        // instead of throwing an OutOfMemoryError and crashing.
        assertFalse(cdmaSms.preprocessCdmaFdeaWap());
    }
}
