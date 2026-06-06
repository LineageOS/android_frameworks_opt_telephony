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

package com.android.internal.telephony.cat;

import static com.google.common.truth.Truth.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import org.mockito.Mockito;

import android.os.Parcel;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.uicc.IccFileHandler;
import com.android.internal.telephony.uicc.IccUtils;
import com.android.internal.telephony.GsmAlphabet;

import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import com.android.internal.telephony.flags.Flags;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;


@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class CommandParamsFactoryTest extends TelephonyTest {

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private CommandParamsFactory mFactory;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mFactory = CommandParamsFactory.getInstance(null, mock(IccFileHandler.class), mContext);
    }

    @Test
    @EnableFlags(Flags.FLAG_STK_SMS_PACKING)
    public void testProcessSMSEventNotify_CallsPackSmsTpdu() throws Exception {
        // Prepare the simulated SIM Command Details for an SMS Event Notify
        Parcel p = Parcel.obtain();
        p.writeInt(1);
        p.writeInt(1);
        p.writeInt(0x13);
        p.writeInt(0x01);
        p.setDataPosition(0);
        CommandDetails cmdDet = CommandDetails.CREATOR.createFromParcel(p);
        p.recycle();

        // Simulate an unpacked raw TPDU typically extracted from UICC EventNotify
        String inputTpduHex = "0100099110325476F840F40568656C6C6F";
        byte[] rawTpduValue = IccUtils.hexStringToBytes(inputTpduHex);

        ComprehensionTlv ctlvTpdu = new ComprehensionTlv(
                ComprehensionTlvTag.SMS_TPDU.value(), false, rawTpduValue.length, rawTpduValue, 0);

        List<ComprehensionTlv> ctlvs = new ArrayList<>();
        ctlvs.add(ctlvTpdu);

        CommandParamsFactory spyFactory = Mockito.spy(mFactory);
        spyFactory.processSMSEventNotify(cmdDet, ctlvs);

        Mockito.verify(spyFactory, Mockito.times(1)).packSmsTpdu(Mockito.any());
    }

    @Test
    public void testPackSmsTpdu_Success() throws Exception {
        // Unpacked raw TPDU for "hello":
        String inputTpduHex = "0100099110325476F840F40568656C6C6F";
        byte[] rawTpduValue = IccUtils.hexStringToBytes(inputTpduHex);

        // The fully packed septet payload expected for "hello"
        String expectedPackedHex = "0100099110325476F840F005E8329BFD06";
        byte[] expectedBytes = IccUtils.hexStringToBytes(expectedPackedHex);

        byte[] packedTpdu = mFactory.packSmsTpdu(rawTpduValue);

        assertThat(packedTpdu).isNotNull();
        assertThat(packedTpdu).isEqualTo(expectedBytes);
    }
}
