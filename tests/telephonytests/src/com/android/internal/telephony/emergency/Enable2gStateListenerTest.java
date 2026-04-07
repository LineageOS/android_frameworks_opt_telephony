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

package com.android.internal.telephony.emergency;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.os.AsyncResult;
import android.os.Handler;
import android.os.Message;
import android.telephony.TelephonyManager;

import androidx.test.runner.AndroidJUnit4;

import com.android.internal.telephony.CommandException;
import com.android.internal.telephony.Phone;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tests the Enable2gStateListenerTest, which listens to one Phone.
 */
@RunWith(AndroidJUnit4.class)
public class Enable2gStateListenerTest {

    private static final long TIMEOUT_MS = 1000;
    private static final int MODEM_RECONFIG_DELAY_MS = 2000;

    @Mock Phone mMockPhone;
    @Mock Enable2gStateListener.Callback mCallback;
    Enable2gStateListener mListener;

    @Before
    public void setUp() throws Exception {
        MockitoAnnotations.initMocks(this);
        mListener = new Enable2gStateListener();
    }

    @After
    public void tearDown() throws Exception {
        mListener.getHandler().removeCallbacksAndMessages(null);
        // Wait for the queue to clear...
        waitForHandlerAction(mListener.getHandler(), TIMEOUT_MS /* ms timeout */);
        mListener = null;
    }

    @Test
    public void testWaitForEnable2g_with2gNetworkAlreadyEnabled() {
        when(mMockPhone.getAllowedNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G)).thenReturn(
                TelephonyManager.NETWORK_CLASS_BITMASK_2G);
        final AtomicBoolean isSuccessRef = new AtomicBoolean(false);

        mListener.waitForEnable2g(mMockPhone,   new Enable2gStateListener.Callback() {
            @Override
            public void onComplete(boolean isSuccess) {
                isSuccessRef.set(isSuccess);
            }
        }, MODEM_RECONFIG_DELAY_MS);

        waitForHandlerAction(mListener.getHandler(), TIMEOUT_MS);
        assertTrue(isSuccessRef.get());
    }

    @Test
    public void testWaitForEnable2g_with2gDisabledAndModemReconfigDelay_phoneResSuccess()
            throws Exception {
        final Object mLock = new Object();
        when(mMockPhone.getAllowedNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G)).thenReturn(
                TelephonyManager.NETWORK_CLASS_BITMASK_4G);
        final AtomicBoolean isSuccessRef = new AtomicBoolean(false);
        mListener.waitForEnable2g(mMockPhone, new Enable2gStateListener.Callback() {
            @Override
            public void onComplete(boolean isSuccess) {
                isSuccessRef.set(isSuccess);
                synchronized (mLock) {
                    mLock.notify();
                }
            }
        }, MODEM_RECONFIG_DELAY_MS);
        Handler handler = mListener.getHandler();
        waitForHandlerAction(handler, TIMEOUT_MS);

        ArgumentCaptor<Message> captureMessage = ArgumentCaptor.forClass(Message.class);
        verify(mMockPhone).setAllowedEmergencyNetworkTypes(anyInt(), anyLong(),
                captureMessage.capture());
        Message message = captureMessage.getAllValues().get(0);
        assertEquals(Enable2gStateListener.MSG_ENABLED_2G, message.what);
        AsyncResult.forMessage(message, null, null);
        message.sendToTarget();

        waitForHandlerAction(handler, TIMEOUT_MS);
        assertFalse(isSuccessRef.get());

        synchronized (mLock) {
            long endTime = System.currentTimeMillis() + MODEM_RECONFIG_DELAY_MS + TIMEOUT_MS;
            while (!isSuccessRef.get() && System.currentTimeMillis() < endTime) {
                mLock.wait(endTime - System.currentTimeMillis());
            }
        }
        assertTrue(isSuccessRef.get());
    }

    @Test
    public void testWaitForEnable2g_with2gDisabledAndWithoutModemReconfigDelay_phoneResSuccess() {
        when(mMockPhone.getAllowedNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G)).thenReturn(
                TelephonyManager.NETWORK_CLASS_BITMASK_4G);
        final AtomicBoolean isSuccessRef = new AtomicBoolean(false);
        mListener.waitForEnable2g(mMockPhone, new Enable2gStateListener.Callback() {
            @Override
            public void onComplete(boolean isSuccess) {
                isSuccessRef.set(isSuccess);
            }
        }, 0);
        Handler handler = mListener.getHandler();
        waitForHandlerAction(handler, TIMEOUT_MS);

        ArgumentCaptor<Message> captureMessage = ArgumentCaptor.forClass(Message.class);
        verify(mMockPhone).setAllowedEmergencyNetworkTypes(anyInt(), anyLong(),
                captureMessage.capture());
        Message message = captureMessage.getAllValues().get(0);
        assertEquals(Enable2gStateListener.MSG_ENABLED_2G, message.what);
        AsyncResult.forMessage(message, null, null);
        message.sendToTarget();

        waitForHandlerAction(handler, TIMEOUT_MS);
        assertTrue(isSuccessRef.get());
    }

    @Test
    public void testWaitForEnable2g_with2gNetworkDisabled_phoneResException() {
        when(mMockPhone.getAllowedNetworkTypes(
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G)).thenReturn(
                TelephonyManager.NETWORK_CLASS_BITMASK_4G);
        final AtomicBoolean isSuccessRef = new AtomicBoolean(false);

        mListener.waitForEnable2g(mMockPhone,   new Enable2gStateListener.Callback() {
            @Override
            public void onComplete(boolean isSuccess) {
                isSuccessRef.set(isSuccess);
            }
        }, MODEM_RECONFIG_DELAY_MS);
        Handler handler = mListener.getHandler();
        waitForHandlerAction(handler, TIMEOUT_MS);

        ArgumentCaptor<Message> captureMessage = ArgumentCaptor.forClass(Message.class);
        verify(mMockPhone).setAllowedEmergencyNetworkTypes(anyInt(), anyLong(),
                captureMessage.capture());
        Message message = captureMessage.getAllValues().get(0);
        assertEquals(Enable2gStateListener.MSG_ENABLED_2G, message.what);
        AsyncResult.forMessage(message, null,
                new CommandException(CommandException.Error.INVALID_ARGUMENTS));
        message.sendToTarget();

        waitForHandlerAction(handler, TIMEOUT_MS);
        assertFalse(isSuccessRef.get());
    }

    private void waitForHandlerAction(Handler h, long timeoutMillis) {
        final CountDownLatch lock = new CountDownLatch(1);
        h.post(lock::countDown);
        while (lock.getCount() > 0) {
            try {
                lock.await(timeoutMillis, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                // do nothing
            }
        }
    }
}
