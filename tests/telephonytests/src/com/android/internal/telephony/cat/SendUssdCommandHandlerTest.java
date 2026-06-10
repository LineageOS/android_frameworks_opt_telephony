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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.os.AsyncResult;
import android.os.Handler;
import android.os.Message;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.CallStateException;
import com.android.internal.telephony.MmiCode;
import com.android.internal.telephony.PhoneInternalInterface.DialArgs;
import com.android.internal.telephony.TelephonyTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class SendUssdCommandHandlerTest extends TelephonyTest {
    private SendUssdCommandHandler mHandler;

    private Handler mCaller;
    private Message mSentMessage;

    @Mock
    private CommandDetails mCmdDet;

    private int mSubId = 1;
    private int mSlotId = 0;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());

        mCaller = new Handler(mTestableLooper.getLooper()) {
            @Override
            public void handleMessage(Message msg) {
                mSentMessage = Message.obtain(msg);
            }
        };

        mHandler = new SendUssdCommandHandler(
                mTestableLooper.getLooper(), mCaller, mContext, mSubId, mSlotId);
    }

    @After
    public void tearDown() throws Exception {
        mHandler = null;
        super.tearDown();
    }

    @Test
    public void testStart() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(mPhone);

        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();

        verify(mCallManager).registerForMmiComplete(eq(mHandler), eq(1), any());
        verify(mCallManager).dial(eq(mPhone), eq("*100#"), any(DialArgs.class));
    }

    @Test
    public void testStartPhoneNull() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(null);

        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();

        verify(mCallManager).registerForMmiComplete(eq(mHandler), eq(1), any());

        assertEquals(CatService.MSG_ID_NOTIFY_SEND_USSD_RESULT, mSentMessage.what);
        SendUssdCommandHandler.UssdResult result =
                (SendUssdCommandHandler.UssdResult) mSentMessage.obj;
        assertEquals(ResultCode.TERMINAL_CRNTLY_UNABLE_TO_PROCESS, result.resultCode);
    }

    @Test
    public void testStartException() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(mPhone);
        doThrow(new CallStateException("error")).when(mCallManager).dial(any(), any(), any());

        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();

        assertEquals(CatService.MSG_ID_NOTIFY_SEND_USSD_RESULT, mSentMessage.what);
        SendUssdCommandHandler.UssdResult result =
                (SendUssdCommandHandler.UssdResult) mSentMessage.obj;
        assertEquals(ResultCode.TERMINAL_CRNTLY_UNABLE_TO_PROCESS, result.resultCode);
    }

    @Test
    public void testHandleMmiComplete_StateComplete() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(mPhone);
        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();
        mSentMessage = null;

        MmiCode mmi = mock(MmiCode.class);
        when(mmi.getPhone()).thenReturn(mPhone);
        when(mPhone.getPhoneId()).thenReturn(mSlotId);
        when(mmi.isPinPukCommand()).thenReturn(false);
        when(mmi.getState()).thenReturn(MmiCode.State.COMPLETE);
        when(mmi.getMessage()).thenReturn("response");
        when(mmi.getDialString()).thenReturn("*100#");

        AsyncResult ar = new AsyncResult(null, mmi, null);
        Message msg = mHandler.obtainMessage(1 /* MSG_ID_MMI_COMPLETE */, ar);
        mHandler.handleMessage(msg);
        processAllMessages();

        verify(mCallManager).unregisterForMmiComplete(eq(mHandler));

        assertEquals(CatService.MSG_ID_NOTIFY_SEND_USSD_RESULT, mSentMessage.what);
        SendUssdCommandHandler.UssdResult result =
                (SendUssdCommandHandler.UssdResult) mSentMessage.obj;
        assertEquals(ResultCode.OK, result.resultCode);
        assertEquals("com.android.internal.telephony.cat.SendUssdResponseData",
                result.resp.getClass().getName());
    }

    @Test
    public void testHandleMmiComplete_StateFailed() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(mPhone);
        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();
        mSentMessage = null;

        MmiCode mmi = mock(MmiCode.class);
        when(mmi.getPhone()).thenReturn(mPhone);
        when(mPhone.getPhoneId()).thenReturn(mSlotId);
        when(mmi.isPinPukCommand()).thenReturn(false);
        when(mmi.getState()).thenReturn(MmiCode.State.FAILED);
        when(mmi.getDialString()).thenReturn("*100#");

        AsyncResult ar = new AsyncResult(null, mmi, null);
        Message msg = mHandler.obtainMessage(1 /* MSG_ID_MMI_COMPLETE */, ar);
        mHandler.handleMessage(msg);
        processAllMessages();

        assertEquals(CatService.MSG_ID_NOTIFY_SEND_USSD_RESULT, mSentMessage.what);
        SendUssdCommandHandler.UssdResult result =
                (SendUssdCommandHandler.UssdResult) mSentMessage.obj;
        assertEquals(ResultCode.USSD_RETURN_ERROR, result.resultCode);
    }

    @Test
    public void testHandleMmiComplete_StateCancelled() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(mPhone);
        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();
        mSentMessage = null;

        MmiCode mmi = mock(MmiCode.class);
        when(mmi.getPhone()).thenReturn(mPhone);
        when(mPhone.getPhoneId()).thenReturn(mSlotId);
        when(mmi.isPinPukCommand()).thenReturn(false);
        when(mmi.getState()).thenReturn(MmiCode.State.CANCELLED);
        when(mmi.getDialString()).thenReturn("*100#");

        AsyncResult ar = new AsyncResult(null, mmi, null);
        Message msg = mHandler.obtainMessage(1 /* MSG_ID_MMI_COMPLETE */, ar);
        mHandler.handleMessage(msg);
        processAllMessages();

        assertEquals(CatService.MSG_ID_NOTIFY_SEND_USSD_RESULT, mSentMessage.what);
        SendUssdCommandHandler.UssdResult result =
                (SendUssdCommandHandler.UssdResult) mSentMessage.obj;
        assertEquals(ResultCode.UICC_SESSION_TERM_BY_USER, result.resultCode);
    }

    @Test
    public void testHandleMmiComplete_StatePending() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(mPhone);
        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();
        mSentMessage = null;

        MmiCode mmi = mock(MmiCode.class);
        when(mmi.getPhone()).thenReturn(mPhone);
        when(mPhone.getPhoneId()).thenReturn(mSlotId);
        when(mmi.isPinPukCommand()).thenReturn(false);
        when(mmi.getState()).thenReturn(MmiCode.State.PENDING);
        when(mmi.getDialString()).thenReturn("*100#");

        AsyncResult ar = new AsyncResult(null, mmi, null);
        Message msg = mHandler.obtainMessage(1 /* MSG_ID_MMI_COMPLETE */, ar);
        mHandler.handleMessage(msg);
        processAllMessages();

        // The handler shouldn't notify a result for the PENDING state.
        assertNull(mSentMessage);
    }

    @Test
    public void testHandleMmiComplete_IgnoreUnrelatedSlot() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(mPhone);
        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();
        mSentMessage = null;

        MmiCode mmi = mock(MmiCode.class);
        when(mmi.getPhone()).thenReturn(mPhone);
        when(mPhone.getPhoneId()).thenReturn(mSlotId + 1); // Different slotId!
        when(mmi.isPinPukCommand()).thenReturn(false);

        AsyncResult ar = new AsyncResult(null, mmi, null);
        Message msg = mHandler.obtainMessage(1 /* MSG_ID_MMI_COMPLETE */, ar);
        mHandler.handleMessage(msg);
        processAllMessages();

        assertNull(mSentMessage);
    }

    @Test
    public void testHandleMmiComplete_IgnorePinPuk() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(mPhone);
        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();
        mSentMessage = null;

        MmiCode mmi = mock(MmiCode.class);
        when(mmi.getPhone()).thenReturn(mPhone);
        when(mPhone.getPhoneId()).thenReturn(mSlotId);
        when(mmi.isPinPukCommand()).thenReturn(true);

        AsyncResult ar = new AsyncResult(null, mmi, null);
        Message msg = mHandler.obtainMessage(1 /* MSG_ID_MMI_COMPLETE */, ar);
        mHandler.handleMessage(msg);
        processAllMessages();

        assertNull(mSentMessage);
    }

    @Test
    public void testHandleMmiComplete_IgnoreUnrelatedUssd() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(mPhone);
        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();
        mSentMessage = null;

        MmiCode mmi = mock(MmiCode.class);
        when(mmi.getPhone()).thenReturn(mPhone);
        when(mPhone.getPhoneId()).thenReturn(mSlotId);
        when(mmi.isPinPukCommand()).thenReturn(false);
        when(mmi.getDialString()).thenReturn("*101#");

        AsyncResult ar = new AsyncResult(null, mmi, null);
        Message msg = mHandler.obtainMessage(1 /* MSG_ID_MMI_COMPLETE */, ar);
        mHandler.handleMessage(msg);
        processAllMessages();

        assertNull(mSentMessage);
    }

    @Test
    public void testHandleMmiComplete_NullResult() throws Exception {
        when(mCallManager.getPhone(eq(mSubId))).thenReturn(mPhone);
        mHandler.start(mCmdDet, "*100#", (byte) 0x0f);
        processAllMessages();
        mSentMessage = null;

        AsyncResult ar = new AsyncResult(null, null, null);
        Message msg = mHandler.obtainMessage(1 /* MSG_ID_MMI_COMPLETE */, ar);
        mHandler.handleMessage(msg);
        processAllMessages();

        assertEquals(CatService.MSG_ID_NOTIFY_SEND_USSD_RESULT, mSentMessage.what);
        SendUssdCommandHandler.UssdResult result =
                (SendUssdCommandHandler.UssdResult) mSentMessage.obj;
        assertEquals(ResultCode.TERMINAL_CRNTLY_UNABLE_TO_PROCESS, result.resultCode);
    }

    @Test
    public void testHandleMessage_IgnoreOtherMessage() throws Exception {
        Message msg = mHandler.obtainMessage(999);
        mHandler.handleMessage(msg);
        processAllMessages();

        assertNull(mSentMessage);
    }
}
