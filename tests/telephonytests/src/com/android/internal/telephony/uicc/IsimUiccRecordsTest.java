/* Copyright (c) 2016, The Linux Foundation. All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *     * Redistributions of source code must retain the above copyright
 *       notice, this list of conditions and the following disclaimer.
 *     * Redistributions in binary form must reproduce the above
 *       copyright notice, this list of conditions and the following
 *       disclaimer in the documentation and/or other materials provided
 *       with the distribution.
 *     * Neither the name of The Linux Foundation nor the names of its
 *       contributors may be used to endorse or promote products derived
 *       from this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED "AS IS" AND ANY EXPRESS OR IMPLIED
 * WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF
 * MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NON-INFRINGEMENT
 * ARE DISCLAIMED.  IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS
 * BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR
 * BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY,
 * WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE
 * OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN
 * IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 */

package com.android.internal.telephony.uicc;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import android.content.Context;
import android.content.Intent;
import android.os.AsyncResult;
import android.os.Handler;
import android.os.Message;
import android.os.test.TestLooper;
import android.telephony.SubscriptionManager;

import com.android.internal.telephony.CommandException;
import com.android.internal.telephony.CommandsInterface;
import com.android.internal.telephony.GsmAlphabet;
import com.android.internal.telephony.PhoneConstants;
import com.android.internal.telephony.TelephonyTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatcher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class IsimUiccRecordsTest extends TelephonyTest {

    // Mocked classes
    private IccFileHandler mFhMock;
    private TestLooper mTestLooper;
    private Handler mTestHandler;
    private IsimUiccRecordsUT mIsimUiccRecordsUT;

    @SuppressWarnings("ClassCanBeStatic")
    private class IsimUiccRecordsUT extends IsimUiccRecords {
        IsimUiccRecordsUT(UiccCardApplication app, Context c,
                CommandsInterface ci, IccFileHandler mFhMock) {
            super(app, c, ci, mFeatureFlags);
            mFh = mFhMock;
        }

        // FrameworksTelephonyTests links telephony-common dynamically (Android.bp "libs"), so
        // IsimUiccRecords is loaded by a different class loader than this test. Protected access
        // is scoped to the runtime package (class loader + package name), which means the test
        // class cannot touch IccRecords' protected members directly without hitting
        // IllegalAccessError. Widen them to public on this subclass instead, which is legal
        // because the subclass itself is a member of the inheritance hierarchy.

        @Override
        public void onAllRecordsLoaded() {
            super.onAllRecordsLoaded();
        }

        @Override
        public void handleFileUpdate(int efid) {
            super.handleFileUpdate(efid);
        }

        public boolean isRecordsRequestedForTest() {
            return mRecordsRequested;
        }

        public void setRecordsRequestedForTest(boolean recordsRequested) {
            mRecordsRequested = recordsRequested;
        }

        /**
         * Simulates the parent application having been torn down. Note that dispose() must not
         * be called afterwards: IccRecords.dispose() dereferences mParentApp.
         */
        public void clearParentAppForTest() {
            mParentApp = null;
        }
    }

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mFhMock = mock(IccFileHandler.class);
        mTestLooper = new TestLooper();
        mTestHandler = new Handler(mTestLooper.getLooper());
        mTestHandler.post(
                () -> {
                    mIsimUiccRecordsUT =
                            new IsimUiccRecordsUT(
                                    mUiccCardApplication3gpp,
                                    mContext,
                                    mSimulatedCommands,
                                    mFhMock);
                });
        mTestLooper.dispatchAll();
    }

    @After
    public void tearDown() throws Exception {
        if (mTestLooper != null) {
            mTestLooper.dispatchAll();
            mTestLooper = null;
        }
        mTestHandler.removeCallbacksAndMessages(null);
        mTestHandler = null;
        mIsimUiccRecordsUT = null;
        super.tearDown();
    }

    /** Matches only the ISIM refresh broadcast, so unrelated broadcasts cannot skew counts. */
    private static ArgumentMatcher<Intent> isimRefreshIntent() {
        return intent -> intent != null
                && IsimUiccRecords.INTENT_ISIM_REFRESH.equals(intent.getAction());
    }

    @Test
    public void testBroadcastRefresh_deferredUntilAllRecordsLoaded() {
        mIsimUiccRecordsUT.setIsimRefreshPending(true);
        assertTrue(mIsimUiccRecordsUT.isIsimRefreshPending());

        // Verify no broadcast before records are loaded
        verify(mContext, never()).sendBroadcast(any(Intent.class));

        // Trigger all records loaded
        mIsimUiccRecordsUT.onAllRecordsLoaded();

        ArgumentCaptor<Intent> intentCapture = ArgumentCaptor.forClass(Intent.class);
        verify(mContext).sendBroadcast(intentCapture.capture());
        assertEquals(
                IsimUiccRecords.INTENT_ISIM_REFRESH,
                intentCapture.getValue().getAction());
        assertFalse(mIsimUiccRecordsUT.isIsimRefreshPending());

        // Subsequent record load without refresh should not broadcast again
        mIsimUiccRecordsUT.onAllRecordsLoaded();
        verify(mContext, times(1)).sendBroadcast(argThat(isimRefreshIntent()));
    }

    @Test
    public void testEventRefresh_doesNotBroadcastSynchronously() {
        Message msg = new Message();
        msg.what = IccRecords.EVENT_REFRESH;
        IccRefreshResponse response = new IccRefreshResponse();
        response.refreshResult = IccRefreshResponse.REFRESH_RESULT_INIT;
        msg.obj = new AsyncResult(null, response, null);
        mIsimUiccRecordsUT.handleMessage(msg);

        // Broadcast must NOT be sent synchronously upon EVENT_REFRESH
        verify(mContext, never()).sendBroadcast(any(Intent.class));
    }

    @Test
    public void testEventRefresh_fileUpdate_marksRefreshPendingWithoutBroadcasting() {
        Message msg = new Message();
        msg.what = IccRecords.EVENT_REFRESH;
        IccRefreshResponse response = new IccRefreshResponse();
        response.refreshResult = IccRefreshResponse.REFRESH_RESULT_FILE_UPDATE;
        response.efId = IsimUiccRecords.EF_IMPU;
        msg.obj = new AsyncResult(null, response, null);
        mIsimUiccRecordsUT.handleMessage(msg);

        // The refresh is only latched here; the broadcast waits for the reload to complete.
        assertTrue(mIsimUiccRecordsUT.isIsimRefreshPending());
        verify(mContext, never()).sendBroadcast(any(Intent.class));

        mIsimUiccRecordsUT.onAllRecordsLoaded();
        verify(mContext, times(1)).sendBroadcast(argThat(isimRefreshIntent()));
        assertFalse(mIsimUiccRecordsUT.isIsimRefreshPending());
    }

    @Test
    public void testHandleFileUpdate_afterFullRead_readsOnlyUpdatedEf() {
        mIsimUiccRecordsUT.setRecordsRequestedForTest(true);

        mIsimUiccRecordsUT.handleFileUpdate(IsimUiccRecords.EF_IMPU);

        verify(mFhMock).loadEFLinearFixedAll(eq(IsimUiccRecords.EF_IMPU), any(Message.class));
        // EF_IMPI is only read by fetchIsimRecords(), so its absence proves the targeted path.
        verify(mFhMock, never()).loadEFTransparent(eq(IsimUiccRecords.EF_IMPI),
                any(Message.class));
        assertTrue(mIsimUiccRecordsUT.isIsimRefreshPending());
        assertTrue(mIsimUiccRecordsUT.isRecordsRequestedForTest());
    }

    @Test
    public void testHandleFileUpdate_beforeFirstFullRead_readsAllIsimRecords() {
        // mRecordsRequested is false on freshly created records and is also cleared by
        // onDetected() / onLocked(), so a refresh can legitimately arrive in this state.
        mIsimUiccRecordsUT.setRecordsRequestedForTest(false);

        mIsimUiccRecordsUT.handleFileUpdate(IsimUiccRecords.EF_IMPU);

        // Reloading only EF_IMPU would return mRecordsToLoad to zero with mRecordsRequested
        // set, so getRecordsLoaded() would report true and onAllRecordsLoaded() would broadcast
        // with EF_IMPI/EF_DOMAIN/EF_IST/EF_PCSCF still null. The whole ISIM must be re-read.
        verify(mFhMock).loadEFTransparent(eq(IsimUiccRecords.EF_IMPI), any(Message.class));
        verify(mFhMock).loadEFTransparent(eq(IsimUiccRecords.EF_DOMAIN), any(Message.class));
        verify(mFhMock).loadEFTransparent(eq(IsimUiccRecords.EF_IST), any(Message.class));
        assertTrue(mIsimUiccRecordsUT.isIsimRefreshPending());
        assertTrue(mIsimUiccRecordsUT.isRecordsRequestedForTest());
    }

    @Test
    public void testAllRecordsLoaded_withoutRefreshPending_doesNotBroadcast() {
        mIsimUiccRecordsUT.setIsimRefreshPending(false);
        mIsimUiccRecordsUT.onAllRecordsLoaded();
        verify(mContext, never()).sendBroadcast(any(Intent.class));
    }

    @Test
    public void testBroadcastRefresh_includesPhoneIdExtras() {
        doReturn(0).when(mUiccCardApplication3gpp).getPhoneId();
        mIsimUiccRecordsUT.setIsimRefreshPending(true);
        mIsimUiccRecordsUT.onAllRecordsLoaded();

        ArgumentCaptor<Intent> intentCapture = ArgumentCaptor.forClass(Intent.class);
        verify(mContext).sendBroadcast(intentCapture.capture());
        Intent capturedIntent = intentCapture.getValue();
        assertEquals(IsimUiccRecords.INTENT_ISIM_REFRESH, capturedIntent.getAction());
        // Only the phone id extras are asserted: putPhoneIdAndMaybeSubIdExtra() writes
        // EXTRA_SLOT_INDEX and PHONE_KEY on both branches, whereas EXTRA_SUBSCRIPTION_INDEX
        // depends on whether the slot resolves to a valid subscription, which this test
        // does not control.
        assertEquals(0, capturedIntent.getIntExtra(SubscriptionManager.EXTRA_SLOT_INDEX, -1));
        assertEquals(0, capturedIntent.getIntExtra(PhoneConstants.PHONE_KEY, -1));
    }

    @Test
    public void testBroadcastRefresh_nullParentApp_abortsGracefully() {
        mIsimUiccRecordsUT.clearParentAppForTest();
        mIsimUiccRecordsUT.setIsimRefreshPending(true);
        mIsimUiccRecordsUT.onAllRecordsLoaded();
        verify(mContext, never()).sendBroadcast(any(Intent.class));
    }

    @Test
    public void testBroadcastRefresh_invalidPhoneId_abortsGracefully() {
        doReturn(-1).when(mUiccCardApplication3gpp).getPhoneId();
        mIsimUiccRecordsUT.setIsimRefreshPending(true);
        mIsimUiccRecordsUT.onAllRecordsLoaded();
        verify(mContext, never()).sendBroadcast(any(Intent.class));
    }

    @Test
    public void testDispose_clearsRefreshPending() {
        mIsimUiccRecordsUT.setIsimRefreshPending(true);
        assertTrue(mIsimUiccRecordsUT.isIsimRefreshPending());
        mIsimUiccRecordsUT.dispose();
        assertFalse(mIsimUiccRecordsUT.isIsimRefreshPending());
    }

    @Test
    public void testHandleFileUpdate_supportedEfs_setRefreshPendingAndRecordsRequested() {
        int[] efs = {
            IsimUiccRecords.EF_IMPI,
            IsimUiccRecords.EF_IMPU,
            IsimUiccRecords.EF_DOMAIN,
            IsimUiccRecords.EF_IST,
            IsimUiccRecords.EF_PCSCF,
            0xFFFF // unknown EF falls into default branch
        };
        for (int ef : efs) {
            mIsimUiccRecordsUT.setIsimRefreshPending(false);
            // A prior full read is required to reach the per-EF branches; with
            // mRecordsRequested false, handleFileUpdate() deliberately re-reads everything.
            mIsimUiccRecordsUT.setRecordsRequestedForTest(true);
            mIsimUiccRecordsUT.handleFileUpdate(ef);
            assertTrue("Expected refresh pending for EF 0x" + Integer.toHexString(ef),
                    mIsimUiccRecordsUT.isIsimRefreshPending());
            assertTrue("Expected records requested for EF 0x" + Integer.toHexString(ef),
                    mIsimUiccRecordsUT.isRecordsRequestedForTest());
        }
    }

    @Test
    public void testPsiSmscTelValue() {
        // Testing smsc successfully reading case
        String smscTest = "tel:+13123149810";
        String hexSmsc =
                "801074656C3A2B3133313233313439383130FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"
                        + "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF";
        byte[] smscBytes = getStringToByte(hexSmsc);
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IccRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getPsiSmscObject());
        AsyncResult.forMessage(message, smscBytes, null);
        mIsimUiccRecordsUT.handleMessage(message);
        assertEquals(smscTest, mIsimUiccRecordsUT.getSmscIdentity());
    }

    private byte[] getStringToByte(String hexSmsc) {
        byte[] smscBytes = IccUtils.hexStringToBytes(hexSmsc);
        return smscBytes;
    }

    @Test
    public void testGetPsiSmscSipValue() {
        // Testing smsc successfully reading case
        String smscTest = "sip:+12063130004@msg.pc.t-mobile.com;user=phone";
        byte[] smscBytes = getStringToByte(
                "802F7369703A2B3132303633313330303034406D73672E70632E742D6D6F62696C6"
                        + "52E636F6D3B757365723D70686F6E65FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"
                        + "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"
                        + "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF");
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IccRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getPsiSmscObject());
        AsyncResult.forMessage(message, smscBytes, null);
        mIsimUiccRecordsUT.handleMessage(message);
        assertEquals(smscTest, mIsimUiccRecordsUT.getSmscIdentity());
    }

    @Test
    public void testGetPsiSmscValueException() {
        // Testing smsc exception handling case
        String hexSmsc =
                "801074656C3A2B3133313233313439383130FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"
                        + "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF";
        byte[] smscBytes = getStringToByte(hexSmsc);
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IccRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getPsiSmscObject());
        AsyncResult.forMessage(message, smscBytes,
                new CommandException(
                        CommandException.Error.OPERATION_NOT_ALLOWED));
        mIsimUiccRecordsUT.handleMessage(message);
        assertEquals(null, mIsimUiccRecordsUT.getSmscIdentity());
    }

    @Test
    public void testGetPsiSmscValueInvalidObject() {
        // Testing smsc invalid data handling case
        String smscTest = "tel:+13123149810";
        byte[] smscBytes = GsmAlphabet.stringToGsm8BitPacked(smscTest);
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IccRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getPsiSmscObject());
        AsyncResult.forMessage(message, smscBytes,
                new CommandException(
                        CommandException.Error.OPERATION_NOT_ALLOWED));
        mIsimUiccRecordsUT.handleMessage(message);
        assertEquals(null, mIsimUiccRecordsUT.getSmscIdentity());
    }

    @Test
    public void testGetSmssTpmrValue() {
        // Testing tpmr successfully reading case
        byte[] smss = new byte[2];
        int tpmr = 10;
        smss[0] = (byte) (tpmr & 0xFF);
        IccRecords.SmssRecord smssRecord = mIsimUiccRecordsUT.createSmssRecord(null, smss);
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IsimUiccRecords.EVENT_SET_SMSS_RECORD_DONE, smssRecord);
        AsyncResult.forMessage(message, null, null);
        mIsimUiccRecordsUT.handleMessage(message);
        assertEquals(tpmr, mIsimUiccRecordsUT.getSmssTpmrValue());
    }

    @Test
    public void testGetSmssTpmrValueException() {
        // Testing tpmr reading fail case [ exception case ]
        byte[] smss = new byte[2];
        int tpmr = 10;
        smss[0] = (byte) (tpmr & 0xFF);
        IccRecords.SmssRecord smssRecord = mIsimUiccRecordsUT.createSmssRecord(null, smss);
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IsimUiccRecords.EVENT_SET_SMSS_RECORD_DONE, smssRecord);
        AsyncResult.forMessage(message, null,
                new CommandException(
                        CommandException.Error.OPERATION_NOT_ALLOWED));
        mIsimUiccRecordsUT.handleMessage(message);
        assertEquals(-1, mIsimUiccRecordsUT.getSmssTpmrValue());
    }

    @Test
    public void testGetSmssTpmrValueExtreme() {
        // Testing extreme tpmr value case [ fails ]
        byte[] smss = new byte[2];
        int tpmr = 400;
        smss[0] = (byte) (tpmr & 0xFF);
        IccRecords.SmssRecord smssRecord = mIsimUiccRecordsUT.createSmssRecord(null, smss);
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IsimUiccRecords.EVENT_SET_SMSS_RECORD_DONE, smssRecord);
        AsyncResult.forMessage(message, null, null);
        mIsimUiccRecordsUT.handleMessage(message);
        assertEquals(144, mIsimUiccRecordsUT.getSmssTpmrValue());
    }

    private void setValidSmssValue() {
        // preset/ initialize smssvalue
        byte[] smss = new byte[2];
        int tpmr = 10;
        smss[0] = (byte) (tpmr & 0xFF);
        IccRecords.SmssRecord smssRecord = mIsimUiccRecordsUT.createSmssRecord(null, smss);
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IsimUiccRecords.EVENT_SET_SMSS_RECORD_DONE, smssRecord);
        AsyncResult.forMessage(message, null, null);
        mIsimUiccRecordsUT.handleMessage(message);
        assertEquals(tpmr, mIsimUiccRecordsUT.getSmssTpmrValue());
    }

    @Test
    public void testSetSmssTpmrValue() {
        // Testing tpmr successfully setting case
        setValidSmssValue();
        int updateTpmr = 30;
        doAnswer(
                invocation -> {
                    Message response = invocation.getArgument(2);
                    AsyncResult.forMessage(response, true, null);
                    response.sendToTarget();
                    return null;
                })
                .when(mFhMock)
                .updateEFTransparent(anyInt(), any(byte[].class), any(Message.class));

        Message message = Message.obtain(mTestHandler);
        mIsimUiccRecordsUT.setSmssTpmrValue(updateTpmr, message);
        mTestLooper.dispatchAll();
        assertEquals(updateTpmr, mIsimUiccRecordsUT.getSmssTpmrValue());
    }


    @Test
    public void testSetSmssTpmrValueException() {
        // Testing exception while setting TPMR [ with out setting initial value]
        int updateTpmr = 30;
        doAnswer(
                invocation -> {
                    Message response = invocation.getArgument(2);
                    AsyncResult.forMessage(response, true, null);
                    response.sendToTarget();
                    return null;
                })
                .when(mFhMock)
                .updateEFTransparent(anyInt(), any(byte[].class), any(Message.class));
        Message message = Message.obtain(mTestHandler);
        mIsimUiccRecordsUT.setSmssTpmrValue(updateTpmr, message);
        mTestLooper.dispatchAll();
        assertEquals(-1, mIsimUiccRecordsUT.getSmssTpmrValue());
    }

    @Test
    public void testSetSmssTpmrValueException2() {
        // Testing exception while setting TPMR
        setValidSmssValue();
        int updateTpmr = 30;
        doAnswer(
                invocation -> {
                    Message response = invocation.getArgument(2);

                    AsyncResult.forMessage(response, true, new CommandException(
                            CommandException.Error.OPERATION_NOT_ALLOWED));
                    response.sendToTarget();
                    return null;
                })
                .when(mFhMock)
                .updateEFTransparent(anyInt(), any(byte[].class), any(Message.class));
        Message message = Message.obtain(mTestHandler);
        mIsimUiccRecordsUT.setSmssTpmrValue(updateTpmr, message);
        mTestLooper.dispatchAll();

        AsyncResult ar = (AsyncResult) message.obj;
        assertTrue(ar.exception instanceof CommandException);
        assertTrue(((CommandException) ar.exception).getCommandError() ==
                CommandException.Error.OPERATION_NOT_ALLOWED);
    }

    @Test
    public void testGetSimServiceTable() {
        // reading sim service table successfully case
        byte[] sst = new byte[9];
        for (int i = 0; i < sst.length; i++) {
            if (i % 2 == 0) {
                sst[i] = 0;
            } else {
                sst[i] = 1;
            }
        }
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IccRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getIsimIstObject());
        AsyncResult ar = AsyncResult.forMessage(message, sst, null);
        mIsimUiccRecordsUT.handleMessage(message);
        String mockSst = IccUtils.bytesToHexString(sst);
        String resultSst = mIsimUiccRecordsUT.getIsimIst();
        assertEquals(mockSst, resultSst);
    }

    @Test
    public void testGetSimServiceTableException() {
        // sim service table exception handling case
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IccRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getIsimIstObject());
        AsyncResult ar = AsyncResult.forMessage(message,  null, new CommandException(
                CommandException.Error.OPERATION_NOT_ALLOWED));
        mIsimUiccRecordsUT.handleMessage(message);
        String resultSst = mIsimUiccRecordsUT.getIsimIst();
        assertEquals(null, resultSst);
    }

    @Test
    public void testGetSsimServiceTableLessTableSize() {
        // The less IST table size will not give any problem
        byte[] sst = new byte[5];
        for (int i = 0; i < sst.length; i++) {
            if (i % 2 == 0) {
                sst[i] = 0;
            } else {
                sst[i] = 1;
            }
        }
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IccRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getIsimIstObject());
        AsyncResult ar = AsyncResult.forMessage(message, sst, null);
        mIsimUiccRecordsUT.handleMessage(message);
        String mockSst = IccUtils.bytesToHexString(sst);
        String resultSst = mIsimUiccRecordsUT.getIsimIst();
        assertEquals(mockSst, resultSst);
    }

    @Test
    public void testGetSsimServiceTableLargeTableSize() {
        // The Big IST table size will not give any problem [ in feature the table may grows]
        byte[] sst = new byte[99];
        for (int i = 0; i < sst.length; i++) {
            if (i % 2 == 0) {
                sst[i] = 0;
            } else {
                sst[i] = 1;
            }
        }
        Message message = mIsimUiccRecordsUT.obtainMessage(
                IccRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getIsimIstObject());
        AsyncResult ar = AsyncResult.forMessage(message, sst, null);
        mIsimUiccRecordsUT.handleMessage(message);
        String mockSst = IccUtils.bytesToHexString(sst);
        String resultSst = mIsimUiccRecordsUT.getIsimIst();
        assertEquals(mockSst, resultSst);
    }

    @Test
    public void testGetImsApplicationReferenceIdentifier() {
        String[] expectedIari = {"urn:3gpp-access:apn-id.ims.mnc001.mcc001.gprs"};
        List<byte[]> iariBytes = encodeIariTlvObject(expectedIari);

        Message message = mIsimUiccRecordsUT.obtainMessage(
                SIMRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getIsimIariObject());
        AsyncResult.forMessage(message, iariBytes, null);
        mIsimUiccRecordsUT.handleMessage(message);

        assertArrayEquals(expectedIari, mIsimUiccRecordsUT.getUiccIari());
    }

    @Test
    public void testGetImsApplicationReferenceIdentifierIsNull() {
        Message message = mIsimUiccRecordsUT.obtainMessage(
                SIMRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getIsimIariObject());
        AsyncResult.forMessage(message, null, null);
        mIsimUiccRecordsUT.handleMessage(message);

        assertNull(mIsimUiccRecordsUT.getUiccIari());
    }

    @Test
    public void testGetImsApplicationReferenceIdentifierException() {
        String[] expectedIari = {"urn:3gpp-access:apn-id.ims.mnc001.mcc001.gprs"};
        List<byte[]> iariBytes = encodeIariTlvObject(expectedIari);

        Message message = mIsimUiccRecordsUT.obtainMessage(
                SIMRecords.EVENT_GET_ICC_RECORD_DONE, mIsimUiccRecordsUT.getIsimIariObject());
        AsyncResult.forMessage(message, iariBytes, new CommandException(
                CommandException.Error.OPERATION_NOT_ALLOWED));
        mIsimUiccRecordsUT.handleMessage(message);

        assertNull(mIsimUiccRecordsUT.getUiccIari());
    }

    private static List<byte[]> encodeIariTlvObject(String[] iariValues) {
        List<byte[]> tlvList = new ArrayList<>();
        if (iariValues == null || iariValues.length == 0) {
            return tlvList;
        }

        for (String iariValue : iariValues) {
            byte[] iari = iariValue.getBytes(StandardCharsets.UTF_8);
            byte[] size = new byte[]{(byte) iari.length};
            ByteArrayOutputStream tlvData = new ByteArrayOutputStream();

            try {
                tlvData.write(0x80); // IARI TLV TAG
                tlvData.write(size);    // Length of IARI
                tlvData.write(iari);    // IARI value
            } catch (IOException e) {
                fail("encodeIariTlvObject: IO exception:" + e);
            }

            tlvList.add(tlvData.toByteArray());
        }

        return tlvList;
    }
}
