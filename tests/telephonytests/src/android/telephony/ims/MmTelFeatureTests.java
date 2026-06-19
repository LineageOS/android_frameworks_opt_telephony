/*
 * Copyright (C) 2018 The Android Open Source Project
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

package android.telephony.ims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import android.content.Context;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.telephony.ims.aidl.IImsCapabilityCallback;
import android.telephony.ims.aidl.IImsMmTelFeature;
import android.telephony.ims.aidl.IImsSmsListener;
import android.telephony.ims.feature.MmTelFeature;
import android.telephony.ims.stub.ImsCallSessionImplBase;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.ims.internal.IImsCallSession;
import com.android.ims.internal.IImsVideoCallProvider;
import com.android.internal.telephony.ims.ImsTestBase;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(AndroidJUnit4.class)
public class MmTelFeatureTests extends ImsTestBase {

    // Public for Mockito testing
    public class CapabilityCallback extends IImsCapabilityCallback.Stub {

        @Override
        public void onQueryCapabilityConfiguration(int capability, int radioTech, boolean enabled) {

        }

        @Override
        public void onChangeCapabilityConfigurationError(int capability, int radioTech,
                int reason) {

        }

        @Override
        public void onCapabilitiesStatusChanged(int config) {

        }
    }

    private static final int TEST_CAPABILITY = 1;
    private static final int TEST_RADIO_TECH = 0;

    private static final int TEST_TTY_RESULT = 0;
    private static final int TEST_SEND_DTMF_RESULT = 1;
    private static final int TEST_RESULT_MAX = 2;

    private static final int TEST_RESULT_DELAY_MS = 5000;

    private android.telephony.ims.TestMmTelFeature mFeature;
    private IImsMmTelFeature mFeatureBinder;
    private CapabilityCallback mCapabilityCallback;
    private MmTelFeature.Listener mListener;

    // set to true when the handler receives a message back from the Feature.
    private boolean[] mHandlerResults;

    private class TestHandler extends Handler {

        TestHandler(Looper looper) {
            super(looper);
        }

        @Override
        public void handleMessage(Message msg) {
            switch (msg.what) {
                case TEST_TTY_RESULT:
                    mHandlerResults[TEST_TTY_RESULT] = true;
                    break;
                case TEST_SEND_DTMF_RESULT:
                    mHandlerResults[TEST_SEND_DTMF_RESULT] = true;
                    break;
            }
        }
    }
    private final Handler mHandler = new TestHandler(Looper.getMainLooper());
    private final Messenger mHandlerMessenger = new Messenger(mHandler);

    @Before
    public void setup() throws Exception {
        super.setUp();
        mFeature = new TestMmTelFeature();
        mFeatureBinder = mFeature.getBinder();
        mCapabilityCallback = spy(new CapabilityCallback());
        mListener = spy(new MmTelFeature.Listener());
        mFeatureBinder.setListener(mListener);
        mHandlerResults = new boolean[TEST_RESULT_MAX];
    }

    @After
    public void tearDown() throws Exception {
        mFeature = null;
        mFeatureBinder = null;
        super.tearDown();
    }

    @SmallTest
    @Test
    public void testQueryCapabilityConfiguration() throws Exception {
        mFeature.queryConfigurationResult = true;

        mFeatureBinder.queryCapabilityConfiguration(TEST_CAPABILITY, TEST_RADIO_TECH,
                mCapabilityCallback);

        verify(mCapabilityCallback).onQueryCapabilityConfiguration(eq(TEST_CAPABILITY),
                eq(TEST_RADIO_TECH), eq(true));
    }

    @SmallTest
    @Test
    public void testNewIncomingCall() throws Exception {
        IImsCallSession sessionBinder = Mockito.mock(IImsCallSession.class);
        ImsCallSessionImplBase session = new ImsCallSessionImplBase();
        session.setServiceImpl(sessionBinder);

        mFeature.incomingCall(session);
        ArgumentCaptor<IImsCallSession> captor = ArgumentCaptor.forClass(IImsCallSession.class);
        verify(mListener).onIncomingCall(captor.capture(), eq(null), any());

        assertEquals(sessionBinder, captor.getValue());
    }

    @SmallTest
    @Test
    public void testNewIncomingCallReturnListener() throws Exception {
        IImsCallSession sessionBinder = Mockito.mock(IImsCallSession.class);
        ImsCallSessionImplBase session = new ImsCallSessionImplBase();
        session.setServiceImpl(sessionBinder);
        String callId = "callID";
        Bundle extra = new Bundle();
        mFeature.incomingCall(session, callId, extra);
        ArgumentCaptor<IImsCallSession> captor = ArgumentCaptor.forClass(IImsCallSession.class);
        verify(mListener).onIncomingCall(captor.capture(), eq(callId), eq(extra));
        assertEquals(sessionBinder, captor.getValue());
    }

    @SmallTest
    @Test
    public void testSetTtyMessageMessenger() throws Exception {
        Message resultMessage = Message.obtain(mHandler, TEST_TTY_RESULT);
        resultMessage.replyTo = mHandlerMessenger;
        mFeatureBinder.setUiTtyMode(TelecomManager.TTY_MODE_FULL, resultMessage);
        waitForHandlerAction(mHandler, TEST_RESULT_DELAY_MS);
        assertTrue(mHandlerResults[TEST_TTY_RESULT]);
    }

    @SmallTest
    @Test
    public void testSendDtmfMessageMessenger() throws Exception {
        Message resultMessage = Message.obtain(mHandler, TEST_SEND_DTMF_RESULT);
        resultMessage.replyTo = mHandlerMessenger;
        IImsCallSession callSession = mFeatureBinder.createCallSession(null);
        callSession.sendDtmf('0', resultMessage);
        waitForHandlerAction(mHandler, TEST_RESULT_DELAY_MS);
        assertTrue(mHandlerResults[TEST_SEND_DTMF_RESULT]);
    }

    @SmallTest
    @Test
    public void testChangeOfferedRtpHeaderExtensionTypes() throws Exception {
        Message resultMessage = Message.obtain(mHandler, TEST_SEND_DTMF_RESULT);
        resultMessage.replyTo = mHandlerMessenger;
        RtpHeaderExtensionType type = new RtpHeaderExtensionType(1,
                Uri.parse("http://developer.android.com/test"));
        ArrayList<RtpHeaderExtensionType> types = new ArrayList<>();
        types.add(type);
        mFeatureBinder.changeOfferedRtpHeaderExtensionTypes(types);
        waitForHandlerAction(mHandler, TEST_RESULT_DELAY_MS);
        mFeature.configuredRtpHeaderExtensions.await(TEST_RESULT_DELAY_MS, TimeUnit.MILLISECONDS);
        assertEquals(types.size(), mFeature.receivedExtensions.size());
        assertEquals(types.get(0), mFeature.receivedExtensions.iterator().next());
    }

    @SmallTest
    @Test
    public void testCreateCallSession_CameraPermissionEnforced() throws Exception {
        Context mockContext = mock(Context.class);
        // Use a test MmTelFeature that uses the mock context
        TestMmTelFeature feature = new TestMmTelFeature(mockContext);

        // Mock permission denial
        doThrow(new SecurityException("No Camera Permission"))
                .when(mockContext)
                .enforceCallingOrSelfPermission(
                        eq(android.Manifest.permission.CAMERA), anyString());

        ImsCallProfile videoProfile =
                new ImsCallProfile(ImsCallProfile.SERVICE_TYPE_NORMAL, ImsCallProfile.CALL_TYPE_VT);

        try {
            feature.getBinder().createCallSession(videoProfile);
            fail("Should have thrown SecurityException for VT call");
        } catch (SecurityException e) {
            // Expected
        }

        ImsCallProfile voiceProfile =
                new ImsCallProfile(
                        ImsCallProfile.SERVICE_TYPE_NORMAL, ImsCallProfile.CALL_TYPE_VOICE);

        // This should not throw exception (as it's not a video call)
        feature.getBinder().createCallSession(voiceProfile);
    }

    @SmallTest
    @Test
    public void testVideoCallProvider_UidSpoofingPrevented() throws Exception {
        SecurityTestVideoCallProvider provider = new SecurityTestVideoCallProvider();
        IImsVideoCallProvider binder = provider.getInterface();

        int fakeUid = 1001; // Spoofed Phone UID
        int realUid = Binder.getCallingUid();

        binder.setCamera("1", fakeUid);

        // Wait for handler to process message
        if (!provider.mLatch.await(5, TimeUnit.SECONDS)) {
            fail("onSetCamera was not called within timeout");
        }

        assertEquals(
                "Should use real calling UID, not spoofed UID", realUid, provider.mLastUid.get());
    }

    @Test
    @SmallTest
    public void testEnforcePhoneCaller_phoneUid_success() throws Exception {
        // Set Process.PHONE_UID (Call App)
        mFeature.setMockCallingUid(Process.PHONE_UID);
        try {
            mFeatureBinder.setListener(mListener);
        } finally {
            mFeature.setMockCallingUid(null);
        }
    }

    @Test
    @SmallTest
    public void testEnforcePhoneCaller_systemUid_success() throws Exception {
        // Set Process.SYSTEM_UID (System Server)
        mFeature.setMockCallingUid(Process.SYSTEM_UID);
        try {
            mFeatureBinder.setListener(mListener);
        } finally {
            mFeature.setMockCallingUid(null);
        }
    }

    @Test
    @SmallTest
    public void testEnforcePhoneCaller_failure() throws Exception {
        // Mock to return a non-allowed UID
        int nonAllowedUid = Process.myUid() + 1;
        mFeature.setMockCallingUid(nonAllowedUid);

        try {
            mFeatureBinder.setListener(mListener);
            fail("Expected SecurityException");
        } catch (SecurityException e) {
            // Expected
            assertTrue(e.getMessage().contains("IImsMmTelFeature: caller"));
        } finally {
            mFeature.setMockCallingUid(null);
        }
    }

    @Test
    @SmallTest
    public void testSetTerminalBasedCallWaitingStatus_success() throws Exception {
        mFeatureBinder.setTerminalBasedCallWaitingStatus(true);
    }

    @Test
    @SmallTest
    public void testSetTerminalBasedCallWaitingStatus_failure() throws Exception {
        int nonAllowedUid = Process.myUid() + 1;
        mFeature.setMockCallingUid(nonAllowedUid);
        try {
            mFeatureBinder.setTerminalBasedCallWaitingStatus(true);
            fail("Expected SecurityException");
        } catch (SecurityException e) {
            assertTrue(e.getMessage().contains("IImsMmTelFeature: caller"));
        } finally {
            mFeature.setMockCallingUid(null);
        }
    }

    @Test
    @SmallTest
    public void testSetSmsListener_success() throws Exception {
        IImsSmsListener smsListener = Mockito.mock(IImsSmsListener.class);
        mFeatureBinder.setSmsListener(smsListener);
    }

    @Test
    @SmallTest
    public void testSetSmsListener_failure() throws Exception {
        IImsSmsListener smsListener = Mockito.mock(IImsSmsListener.class);
        int nonAllowedUid = Process.myUid() + 1;
        mFeature.setMockCallingUid(nonAllowedUid);
        try {
            mFeatureBinder.setSmsListener(smsListener);
            fail("Expected SecurityException");
        } catch (SecurityException e) {
            assertTrue(e.getMessage().contains("IImsMmTelFeature: caller"));
        } finally {
            mFeature.setMockCallingUid(null);
        }
    }

    @Test
    @SmallTest
    public void testShouldProcessCall_success() throws Exception {
        mFeatureBinder.shouldProcessCall(new String[]{"123"});
    }

    @Test
    @SmallTest
    public void testShouldProcessCall_failure() throws Exception {
        int nonAllowedUid = Process.myUid() + 1;
        mFeature.setMockCallingUid(nonAllowedUid);
        try {
            mFeatureBinder.shouldProcessCall(new String[]{"123"});
            fail("Expected SecurityException");
        } catch (SecurityException e) {
            assertTrue(e.getMessage().contains("IImsMmTelFeature: caller"));
        } finally {
            mFeature.setMockCallingUid(null);
        }
    }

    @Test
    @SmallTest
    public void testGetSmsFormat_success() throws Exception {
        mFeatureBinder.getSmsFormat();
    }

    @Test
    @SmallTest
    public void testGetSmsFormat_failure() throws Exception {
        int nonAllowedUid = Process.myUid() + 1;
        mFeature.setMockCallingUid(nonAllowedUid);
        try {
            mFeatureBinder.getSmsFormat();
            fail("Expected SecurityException");
        } catch (SecurityException e) {
            assertTrue(e.getMessage().contains("IImsMmTelFeature: caller"));
        } finally {
            mFeature.setMockCallingUid(null);
        }
    }

    @Test
    @SmallTest
    public void testChangeOfferedRtpHeaderExtensionTypes_failure() throws Exception {
        int nonAllowedUid = Process.myUid() + 1;
        mFeature.setMockCallingUid(nonAllowedUid);
        try {
            mFeatureBinder.changeOfferedRtpHeaderExtensionTypes(new ArrayList<>());
            fail("Expected SecurityException");
        } catch (SecurityException e) {
            assertTrue(e.getMessage().contains("IImsMmTelFeature: caller"));
        } finally {
            mFeature.setMockCallingUid(null);
        }
    }

    @Test
    @SmallTest
    public void testCreateCallSession_failure() throws Exception {
        int nonAllowedUid = Process.myUid() + 1;
        mFeature.setMockCallingUid(nonAllowedUid);
        try {
            mFeatureBinder.createCallSession(null);
            fail("Expected SecurityException");
        } catch (SecurityException e) {
            assertTrue(e.getMessage().contains("IImsMmTelFeature: caller"));
        } finally {
            mFeature.setMockCallingUid(null);
        }
    }

    private static class SecurityTestVideoCallProvider extends ImsVideoCallProvider {
        AtomicInteger mLastUid = new AtomicInteger(-1);
        CountDownLatch mLatch = new CountDownLatch(1);

        @Override
        public void onSetCamera(String cameraId) {}

        @Override
        public void onSetCamera(String cameraId, int uid) {
            mLastUid.set(uid);
            mLatch.countDown();
        }

        @Override
        public void onSetPreviewSurface(android.view.Surface surface) {}

        @Override
        public void onSetDisplaySurface(android.view.Surface surface) {}

        @Override
        public void onSetDeviceOrientation(int rotation) {}

        @Override
        public void onSetZoom(float value) {}

        @Override
        public void onSendSessionModifyRequest(VideoProfile fromProfile, VideoProfile toProfile) {}

        @Override
        public void onSendSessionModifyResponse(VideoProfile responseProfile) {}

        @Override
        public void onRequestCameraCapabilities() {}

        @Override
        public void onRequestCallDataUsage() {}

        @Override
        public void onSetPauseImage(Uri uri) {}
    }
}
