/*
 * Copyright (C) 2020 The Android Open Source Project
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

import static com.android.internal.telephony.TelephonyTestUtils.waitForMs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.AppOpsManager;
import android.os.AsyncResult;
import android.os.Message;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import androidx.test.filters.SmallTest;

import com.android.internal.telephony.emergency.EmergencyNumberTracker;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;


@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class IccSmsInterfaceManagerTest extends TelephonyTest {
    // object under test
    private IccSmsInterfaceManager mIccSmsInterfaceManager;

    // Mocked classes
    private SmsPermissions mMockSmsPermissions;
    protected EmergencyNumberTracker mEmergencyNumberTracker2;
    protected IccSmsInterfaceManager.PhoneFactoryProxy mPhoneFactoryProxy;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mMockSmsPermissions = mock(SmsPermissions.class);
        mIccSmsInterfaceManager = new IccSmsInterfaceManager(mPhone, mContext, mAppOpsManager,
                mSmsDispatchersController, mMockSmsPermissions);

        mPhoneFactoryProxy = mock(IccSmsInterfaceManager.PhoneFactoryProxy.class);
        mIccSmsInterfaceManager.setPhoneFactoryProxy(mPhoneFactoryProxy);

        mEmergencyNumberTracker2 = mock(EmergencyNumberTracker.class);
        doReturn(mEmergencyNumberTracker2).when(mPhone2).getEmergencyNumberTracker();
    }

    @After
    public void tearDown() throws Exception {
        mIccSmsInterfaceManager = null;
        super.tearDown();
    }

    @Test
    @SmallTest
    public void testSynchronization() throws Exception {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission
                .RECEIVE_EMERGENCY_BROADCAST);
        when(mMockSmsPermissions.checkCallingOrSelfCanGetSmscAddress(anyString(), anyString()))
                .thenReturn(true);
        mSimulatedCommands.mSendSetGsmBroadcastConfigResponse = false;
        mSimulatedCommands.mSendGetSmscAddressResponse = false;
        CountDownLatch enableRangeLatch = new CountDownLatch(1);
        CountDownLatch getSmscLatch = new CountDownLatch(1);

        // call enableGsmBroadcastRange from first thread
        Thread enableRangeThread = new Thread(new Runnable() {
            @Override
            public void run() {
                mIccSmsInterfaceManager.enableGsmBroadcastRange(0, 5);
                enableRangeLatch.countDown();
            }
        });
        enableRangeThread.start();

        // call getSmscAddressFromIccEf from second thread
        Thread getSmscThread = new Thread(new Runnable() {
            @Override
            public void run() {
                mIccSmsInterfaceManager.getSmscAddressFromIccEf("calling package");
                getSmscLatch.countDown();
            }
        });
        getSmscThread.start();

        // wait for half a second to let the threads send their messages
        waitForMs(500);
        processAllMessages();

        // latch count should not be reduced until response is sent
        assertEquals("enableRangeLatch.getCount should be 1", 1, enableRangeLatch.getCount());
        assertEquals("getSmscLatch.getCount should be 1", 1, getSmscLatch.getCount());

        // send back response for first request and assert that only the first thread is unblocked
        ArgumentCaptor<Message> enableRangeCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mSimulatedCommandsVerifier).setGsmBroadcastConfig(any(),
                enableRangeCaptor.capture());
        Message enableRangeResponse = enableRangeCaptor.getValue();
        AsyncResult.forMessage(enableRangeResponse);
        enableRangeResponse.sendToTarget();
        processAllMessages();

        // the response triggers setGsmBroadcastActivation and since that's on another thread
        // (enableRangeThread), wait for half a second for the response message of that to reach
        // the handler before calling processAllMessages(). Consider increasing this timeout if the
        // test fails.
        waitForMs(500);
        processAllMessages();

        try {
            assertEquals("enableRangeLatch.await should be true", true,
                    enableRangeLatch.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException ie) {
            fail("enableRangeLatch.await interrupted");
        }
        assertEquals("getSmscLatch.getCount should still be 1", 1, getSmscLatch.getCount());

        // send back response for second request and assert that the second thread gets unblocked
        ArgumentCaptor<Message> getSmscCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mSimulatedCommandsVerifier).getSmscAddress(getSmscCaptor.capture());
        Message getSmscResponse = getSmscCaptor.getValue();
        AsyncResult.forMessage(getSmscResponse);
        getSmscResponse.sendToTarget();
        processAllMessages();

        try {
            assertEquals("getSmscLatch.await should be true", true,
                    getSmscLatch.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException ie) {
            fail("getSmscLatch.await interrupted");
        }
    }

    @Test
    public void testNotifyIfOutgoingEmergencySmsWithDualSim() {
        //Replicate Dual-SIM:
        Phone [] phones = {mPhone, mPhone2};
        when(mPhoneFactoryProxy.getPhones()).thenReturn(phones);
        doReturn(1).when(mPhone).getPhoneId();
        doReturn(2).when(mPhone2).getPhoneId();

        //Replicate behavior when a number is an emergency number
        // on the secondary SIM but not on the default SIM:
        when(mPhone.getEmergencyNumberTracker().getEmergencyNumber(any())).thenReturn(null);
        when(mEmergencyNumberTracker2.getEmergencyNumber(any()))
                .thenReturn(getTestEmergencyNumber());

        mIccSmsInterfaceManager.notifyIfOutgoingEmergencySms("1234");
        verify(mEmergencyNumberTracker2).getEmergencyNumber("1234");
    }

    @Test
    public void testSendRawPdu() {
        byte[] pdu = new byte[] {0x01, 0x02};
        mIccSmsInterfaceManager.sendRawPdu("callingPackage", 0, "1234", "5678", pdu, null, null, 0);
        verify(mSmsDispatchersController).sendRawPdu(eq("callingPackage"), eq(0),
                eq("1234"), eq("5678"), eq(pdu), isNull(), isNull(), eq(0));
    }

    @Test
    public void testCopyMessageToIccEf_withoutPermission_throwsSecurityException() {
        mContextFixture.removeCallingOrSelfPermission(
                android.Manifest.permission.ACCESS_MESSAGES_ON_ICC);
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.RECEIVE_SMS);
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.SEND_SMS);

        assertThrows(SecurityException.class, () ->
                mIccSmsInterfaceManager.copyMessageToIccEf("callingPackage",
                        1, new byte[]{0x00}, new byte[]{0x00})
        );
    }

    @Test
    public void testCopyMessageToIccEf_withPermission_success() throws Exception {
        mContextFixture.addCallingOrSelfPermission(
                android.Manifest.permission.ACCESS_MESSAGES_ON_ICC);
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.RECEIVE_SMS);
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.SEND_SMS);

        doReturn(AppOpsManager.MODE_ALLOWED).when(mAppOpsManager).noteOp(
                eq(AppOpsManager.OPSTR_WRITE_ICC_SMS), anyInt(), anyString());

        CountDownLatch writeSmsLatch = new CountDownLatch(1);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean result = new AtomicBoolean(false);
        AtomicReference<Exception> exceptionRef = new AtomicReference<>();

        // Spy on inherited mSimulatedCommands to mock writeSmsToSim and return success response
        mSimulatedCommands = spy(mSimulatedCommands);
        mPhone.mCi = mSimulatedCommands;
        doAnswer(invocation -> {
            Message msg = invocation.getArgument(3);
            AsyncResult.forMessage(msg, null, null);
            msg.sendToTarget();
            writeSmsLatch.countDown();
            return null;
        }).when(mSimulatedCommands).writeSmsToSim(
                anyInt(), anyString(), anyString(), any(Message.class));

        Thread thread = new Thread(() -> {
            try {
                boolean success = mIccSmsInterfaceManager.copyMessageToIccEf("callingPackage",
                        1, new byte[]{0x00}, new byte[]{0x00});
                result.set(success);
            } catch (Exception e) {
                // Capture exception to fail test on main thread
                exceptionRef.set(e);
            } finally {
                latch.countDown();
            }
        });
        thread.start();

        assertTrue("writeSmsLatch.await should be true",
                writeSmsLatch.await(5, TimeUnit.SECONDS));
        processAllMessages();

        assertTrue("latch.await should be true", latch.await(5, TimeUnit.SECONDS));

        if (exceptionRef.get() != null) {
            fail("Exception thrown on test thread: " + exceptionRef.get().getMessage());
        }

        assertTrue("copyMessageToIccEf should return true", result.get());
    }

}
