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

package com.android.internal.telephony.gsm;

import static com.android.internal.telephony.TelephonyTestUtils.waitForMs;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.BroadcastOptions;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.AsyncResult;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.os.UserManager;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.provider.Telephony;
import android.provider.VoicemailContract;
import android.telecom.PhoneAccountHandle;
import android.telephony.NetworkSecurityEvent;
import android.telephony.ServiceState;
import android.telephony.SubscriptionManager;
import android.telephony.VisualVoicemailSmsFilterSettings;
import android.test.mock.MockContentResolver;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;
import android.view.textclassifier.TextClassifier;
import android.view.textclassifier.TextLinks;

import androidx.test.filters.MediumTest;

import com.android.ims.ImsManager;
import com.android.internal.telephony.FakeSmsContentProvider;
import com.android.internal.telephony.InboundSmsHandler;
import com.android.internal.telephony.InboundSmsTracker;
import com.android.internal.telephony.PhoneConstants;
import com.android.internal.telephony.SmsBroadcastUndelivered;
import com.android.internal.telephony.SmsHeader;
import com.android.internal.telephony.SmsStorageMonitor;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.VisualVoicemailSmsFilter;
import com.android.internal.telephony.WapPushOverSms;
import com.android.internal.telephony.cdma.CdmaInboundSmsHandler;
import com.android.internal.util.IState;
import com.android.internal.util.StateMachine;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.mockito.verification.VerificationMode;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class GsmInboundSmsHandlerTest extends TelephonyTest {
    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    // Mocked classes
    private SmsStorageMonitor mSmsStorageMonitor;
    private android.telephony.SmsMessage mSmsMessage;
    private SmsMessage mGsmSmsMessage;
    private SmsHeader mSmsHeader;
    private CdmaInboundSmsHandler mCdmaInboundSmsHandler;
    private InboundSmsHandler.SmsFilter mSmsFilter;
    private InboundSmsHandler.SmsFilter mSmsFilter2;

    private InboundSmsTracker mInboundSmsTracker;
    private InboundSmsTracker mInboundSmsTrackerSub1;
    private InboundSmsTracker mInboundSmsTrackerPart1;
    private InboundSmsTracker mInboundSmsTrackerPart2;
    private List<InboundSmsHandler.SmsFilter> mSmsFilters;

    private GsmInboundSmsHandler mGsmInboundSmsHandler;

    private FakeSmsContentProvider mContentProvider;
    private UserManager mUserManager;
    private ContentResolver mContentResolver;
    private static final String RAW_TABLE_NAME = "raw";
    private static final Uri sRawUri = Uri.withAppendedPath(Telephony.Sms.CONTENT_URI,
            RAW_TABLE_NAME);
    private static final UserHandle MOCKED_MAIN_USER = UserHandle.of(0);

    private final String mMessageBody = "This is the message body of a single-part message";
    private final String mMessageBodyPart1 = "This is the first part of a multi-part message";
    private final String mMessageBodyPart2 = "This is the second part of a multi-part message";
    private final int mSubId0 = 0;
    private final int mSubId1 = 0;

    final byte[] mSmsPdu = new byte[]{(byte) 0xFF, (byte) 0xFF, (byte) 0xFF};

    private IState getCurrentState() {
        try {
            Method method = StateMachine.class.getDeclaredMethod("getCurrentState");
            method.setAccessible(true);
            return (IState) method.invoke(mGsmInboundSmsHandler);
        } catch (Exception e) {
            fail(e.toString());
            return null;
        }
    }

    /**
     * This is used only for InboundSmsTracker constructed through Cursor. This should be used only
     * for tests related to SmsBroadcastUndelivered. Also, this adds a second tracker for multisim.
     */
    private void createInboundSmsTrackerMultiSim() {
        mInboundSmsTrackerSub1 = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                -1, /* destPort */
                false, /* is3gpp2 */
                false, /* is3gpp2WapPdu */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                mMessageBody, /* messageBody */
                false, /* isClass0 */
                mSubId1,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);

        doReturn(mInboundSmsTracker).doReturn(mInboundSmsTrackerSub1)
                .when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(Cursor.class),
                        anyBoolean());
    }

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mSmsStorageMonitor = Mockito.mock(SmsStorageMonitor.class);
        mSmsMessage = Mockito.mock(android.telephony.SmsMessage.class);
        mGsmSmsMessage = Mockito.mock(SmsMessage.class);
        mSmsHeader = Mockito.mock(SmsHeader.class);
        mCdmaInboundSmsHandler = Mockito.mock(CdmaInboundSmsHandler.class);
        mSmsFilter = Mockito.mock(InboundSmsHandler.SmsFilter.class);
        mSmsFilter2 = Mockito.mock(InboundSmsHandler.SmsFilter.class);
        mUserManager = Mockito.mock(UserManager.class);
        ContentResolver resolver = mContext.getContentResolver();
        mContentResolver = Mockito.spy(resolver);

        doReturn(true).when(mTelephonyManager).getSmsReceiveCapableForPhone(anyInt(), anyBoolean());
        doReturn(true).when(mSmsStorageMonitor).isStorageAvailable();

        UserManager userManager = (UserManager)mContext.getSystemService(Context.USER_SERVICE);
        doReturn(true).when(userManager).isUserUnlocked();
        doReturn(true).when(userManager).isUserUnlocked(any(UserHandle.class));
        doReturn(true).when(userManager).isUserRunning(any(UserHandle.class));

        List<UserHandle> userHandles = new ArrayList();
        userHandles.add(MOCKED_MAIN_USER);

        doReturn(MOCKED_MAIN_USER).when(userManager).getMainUser();
        doReturn(userHandles).when(userManager).getUserHandles(anyBoolean());

        mSmsMessage.mWrappedSmsMessage = mGsmSmsMessage;

        mInboundSmsTracker = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                -1, /* destPort */
                false, /* is3gpp2 */
                false, /* is3gpp2WapPdu */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                mMessageBody, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);
        doReturn(mInboundSmsTracker).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        anyBoolean(), nullable(String.class), nullable(String.class),
                        nullable(String.class), anyBoolean(), anyInt(), anyInt(),
                        nullable(NetworkSecurityEvent.class));
        createInboundSmsTrackerMultiSim();

        mContentProvider = new FakeSmsContentProvider();
        ((MockContentResolver)mContext.getContentResolver()).addProvider(
                Telephony.Sms.CONTENT_URI.getAuthority(), mContentProvider);

        mGsmInboundSmsHandler = GsmInboundSmsHandler.makeInboundSmsHandler(mContext,
                mSmsStorageMonitor, mPhone, mTestableLooper.getLooper(), mFeatureFlags);
        mSmsFilters = new ArrayList<>();
        mSmsFilters.add(mSmsFilter);
        mSmsFilters.add(mSmsFilter2);
        mGsmInboundSmsHandler.setSmsFiltersForTesting(mSmsFilters);

        doReturn(mGsmInboundSmsHandler).when(mPhone).getInboundSmsHandler(false);
        doReturn(mCdmaInboundSmsHandler).when(mPhone).getInboundSmsHandler(true);

        processAllMessages();
        logd("setUp: complete");
    }

    @After
    public void tearDown() throws Exception {
        // wait for wakelock to be released; timeout at 10s
        int i = 0;
        while (mGsmInboundSmsHandler.getWakeLock().isHeld() && i < 100) {
            waitForMs(100);
            processAllMessages();
            i++;
        }
        assertFalse(mGsmInboundSmsHandler.getWakeLock().isHeld());
        mGsmInboundSmsHandler.quit();
        mGsmInboundSmsHandler = null;
        mContentProvider.shutdown();
        mContentProvider = null;
        mInboundSmsTracker = null;
        mInboundSmsTrackerSub1 = null;
        mInboundSmsTrackerPart1 = null;
        mInboundSmsTrackerPart2 = null;
        mSmsFilters = null;
        VisualVoicemailSmsFilter.setPhoneAccountHandleConverterForTest(null);
        super.tearDown();
    }

    private void transitionFromStartupToIdle() {
        // verify initially in StartupState
        assertEquals("StartupState", getCurrentState().getName());

        // trigger transition to IdleState
        mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_START_ACCEPTING_SMS);
        processAllMessages();

        assertEquals("IdleState", getCurrentState().getName());
    }

    private void verifySmsIntentBroadcasts(int numPastBroadcasts) {
        verifySmsIntentBroadcasts(numPastBroadcasts, false /* allowBgActivityStarts */);
    }

    private void verifySmsIntentBroadcasts(int numPastBroadcasts, boolean allowBgActivityStarts) {
        verifySmsIntentBroadcasts(numPastBroadcasts, allowBgActivityStarts, mSubId0,
                false /* moreMessages */);
    }

    private void verifySmsIntentBroadcasts(int numPastBroadcasts, int subId, boolean moreMessages) {
        verifySmsIntentBroadcasts(numPastBroadcasts, false /* allowBgActivityStarts */, subId,
                moreMessages);
    }

    private void verifySmsIntentBroadcasts(int numPastBroadcasts, boolean allowBgActivityStarts,
            int subId, boolean moreMessages) {
        ArgumentCaptor<Intent> intentArgumentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, times(1 + numPastBroadcasts)).sendBroadcast(
                intentArgumentCaptor.capture());
        Intent intent = intentArgumentCaptor.getAllValues().get(numPastBroadcasts);
        assertEquals(Telephony.Sms.Intents.SMS_DELIVER_ACTION, intent.getAction());
        assertEquals(subId, intent.getIntExtra(PhoneConstants.SUBSCRIPTION_KEY,
                SubscriptionManager.INVALID_SUBSCRIPTION_ID));
        assertEquals(subId, intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
                SubscriptionManager.INVALID_SUBSCRIPTION_ID));
        assertEquals("WaitingState", getCurrentState().getName());
        if (allowBgActivityStarts) {
            Bundle broadcastOptions = mContextFixture.getLastBroadcastOptions();
            BroadcastOptions brOptions = new BroadcastOptions(broadcastOptions);
            assertTrue(brOptions.allowsBackgroundActivityStarts());
        }

        mContextFixture.sendBroadcastToOrderedBroadcastReceivers();

        intentArgumentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, times(2 + numPastBroadcasts)).sendBroadcast(
                intentArgumentCaptor.capture());
        intent = intentArgumentCaptor.getAllValues().get(numPastBroadcasts + 1);
        assertEquals(Telephony.Sms.Intents.SMS_RECEIVED_ACTION, intent.getAction());
        assertEquals(subId, intent.getIntExtra(PhoneConstants.SUBSCRIPTION_KEY,
                SubscriptionManager.INVALID_SUBSCRIPTION_ID));
        assertEquals(subId, intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
                SubscriptionManager.INVALID_SUBSCRIPTION_ID));
        assertEquals("WaitingState", getCurrentState().getName());

        mContextFixture.sendBroadcastToOrderedBroadcastReceivers();
        processAllMessages();
        if (!moreMessages) {
            processAllMessages();
            assertEquals("IdleState", getCurrentState().getName());
        }
    }

    private void sendNewSms() {
        mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_NEW_SMS,
                new AsyncResult(null, mSmsMessage, null));
        // handle EVENT_NEW_SMS, EVENT_BROADCAST_SMS
        processAllMessages();
    }

    @Test
    @MediumTest
    public void testNewSms() {
        transitionFromStartupToIdle();

        // send new SMS to state machine and verify that triggers SMS_DELIVER_ACTION
        sendNewSms();

        verifySmsIntentBroadcasts(0);

        // send same SMS again, verify no broadcasts are sent
        sendNewSms();

        verify(mContext, times(2)).sendBroadcast(any(Intent.class));
        assertEquals("IdleState", getCurrentState().getName());

        verifySmsFiltersInvoked(times(1));
    }

    @Test
    @MediumTest
    @EnableFlags(com.android.internal.telephony.flags.Flags.FLAG_SMS_NETWORK_SECURITY_EVENTS)
    public void testNewSms_withNetworkSecurityEvent() {
        when(mFeatureFlags.smsNetworkSecurityEvents()).thenReturn(true);
        int[] reasonCodes = {NetworkSecurityEvent.REASON_CODE_UNAUTH_SMS_INTEGRITY_CHECK_FAILED};
        long cellId = 123;
        int physCellId = 456;
        int arfcn = 789;
        String plmn = "101112";
        int rat = ServiceState.RIL_RADIO_TECHNOLOGY_LTE;
        boolean isEmergency = false;
        transitionFromStartupToIdle();
        NetworkSecurityEvent mockEvent = new NetworkSecurityEvent(
                NetworkSecurityEvent.ALERT_CATEGORY_UNAUTH_SMS,
                NetworkSecurityEvent.ALERT_STATUS_DETECTED,
                reasonCodes, cellId, physCellId, arfcn, plmn, rat, isEmergency,
                System.currentTimeMillis());
        doReturn(mockEvent).when(mGsmSmsMessage).getNetworkSecurityEvent();
        InboundSmsTracker mockInboundSmsTracker = new InboundSmsTracker(
                mContext, mSmsPdu, System.currentTimeMillis(), -1, false, false,
                "1234567890", "1234567890", mMessageBody, false, mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, mockEvent);
        doReturn(mockInboundSmsTracker).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        anyBoolean(), nullable(String.class), nullable(String.class),
                        nullable(String.class), anyBoolean(), anyInt(), anyInt(),
                        nullable(NetworkSecurityEvent.class));

        // send new SMS to state machine
        sendNewSms();

        // Verify that the inbound sms tracker is created with the network security event
        ArgumentCaptor<NetworkSecurityEvent> eventCaptor =
                ArgumentCaptor.forClass(NetworkSecurityEvent.class);
        verify(mTelephonyComponentFactory, times(1))
                .makeInboundSmsTracker(
                        any(Context.class),
                        nullable(byte[].class),
                        anyLong(),
                        anyInt(),
                        anyBoolean(),
                        anyBoolean(),
                        nullable(String.class),
                        nullable(String.class),
                        nullable(String.class),
                        anyBoolean(),
                        anyInt(),
                        anyInt(),
                        eventCaptor.capture());

        assertEquals(mockEvent, eventCaptor.getValue());

        // Verify the two initial broadcasts for the security event and the SMS deliver action.
        ArgumentCaptor<Intent> intentArgumentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, times(2)).sendBroadcast(intentArgumentCaptor.capture());

        List<Intent> capturedIntents = intentArgumentCaptor.getAllValues();
        Intent safetyCenterIntent = capturedIntents.stream()
                .filter(i ->
                        Telephony.Sms.Intents.ACTION_SMS_NETWORK_SECURITY_EVENT_RECEIVED.equals(
                                i.getAction()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Security event intent not found"));
        Intent deliverIntent = capturedIntents.stream()
                .filter(i -> Telephony.Sms.Intents.SMS_DELIVER_ACTION.equals(i.getAction()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Deliver intent not found"));

        assertEquals(mockEvent, safetyCenterIntent.getParcelableExtra(
                android.telephony.TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT,
                NetworkSecurityEvent.class));
        assertEquals(mockEvent.getAlertCategory(), deliverIntent.getIntExtra(
                android.telephony.TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY,
                NetworkSecurityEvent.ALERT_CATEGORY_UNAUTH_SMS));

        // Trigger the result receiver for the ordered broadcast.
        mContextFixture.sendBroadcastToOrderedBroadcastReceivers();

        // Verify the final SMS_RECEIVED_ACTION broadcast.
        verify(mContext, times(3)).sendBroadcast(intentArgumentCaptor.capture());
        Intent receivedIntent = intentArgumentCaptor.getValue();
        assertEquals(Telephony.Sms.Intents.SMS_RECEIVED_ACTION, receivedIntent.getAction());
        assertEquals(mockEvent.getAlertCategory(), receivedIntent.getIntExtra(
                android.telephony.TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY,
                NetworkSecurityEvent.ALERT_CATEGORY_UNAUTH_SMS));

        mContextFixture.sendBroadcastToOrderedBroadcastReceivers();
        processAllMessages();
        assertEquals("IdleState", getCurrentState().getName());

        verifySmsFiltersInvoked(times(1));
    }

    @Test
    @MediumTest
    public void testNewSMSProcessedThroughMainUser() {
        transitionFromStartupToIdle();
        UserHandle mockedMainSecUser = UserHandle.of(10);

        UserManager userManager = (UserManager) mContext.getSystemService(Context.USER_SERVICE);
        List<UserHandle> userHandles = new ArrayList();
        userHandles.add(mockedMainSecUser);
        doReturn(mockedMainSecUser).when(userManager).getMainUser();
        doReturn(userHandles).when(userManager).getUserHandles(anyBoolean());

        // send new SMS to state machine and verify that it triggers SMS_DELIVER_ACTION
        // and context being used is from the MAIN user
        sendNewSms();

        // Verify that the context created to send the broadcast is created from the MAIN user.
        try {
            verify(mContext).createPackageContextAsUser(any(String.class),
                    any(Integer.class), eq(mockedMainSecUser));
        } catch (PackageManager.NameNotFoundException e) {
            fail(e.toString());
        }

        verifySmsIntentBroadcasts(0);
    }

    @Test
    @MediumTest
    public void testNewSmsFromBlockedNumber_noBroadcastsSent() {
        String blockedNumber = "1234567890";
        mFakeBlockedNumberContentProvider.mBlockedNumbers.add(blockedNumber);

        transitionFromStartupToIdle();

        sendNewSms();

        verify(mContext, never()).sendBroadcast(any(Intent.class));
        assertEquals("IdleState", getCurrentState().getName());

        // Filter should still be invoked.
        verifySmsFiltersInvoked(times(1));
    }

    @Test
    @MediumTest
    public void testNewSmsWithUserLocked_notificationShown() {
        // user locked
        UserManager userManager = (UserManager) mContext.getSystemService(Context.USER_SERVICE);
        doReturn(false).when(userManager).isUserUnlocked();
        doReturn(false).when(userManager).isUserUnlocked(any(UserHandle.class));

        transitionFromStartupToIdle();

        sendNewSms();

        verify(mContext, never()).sendBroadcast(any(Intent.class));
        assertEquals("IdleState", getCurrentState().getName());

        // Filter should be invoked.
        verifySmsFiltersInvoked(times(1));

        // New message notification should be shown.
        NotificationManager notificationManager =
                (NotificationManager) mContext.getSystemService(Context.NOTIFICATION_SERVICE);
        verify(notificationManager).notifyAsUser(
                eq(InboundSmsHandler.NOTIFICATION_TAG),
                eq(InboundSmsHandler.NOTIFICATION_ID_NEW_MESSAGE),
                any(Notification.class),
                eq(MOCKED_MAIN_USER));
    }

    @Test
    @MediumTest
    public void testNewSmsFromBlockedNumberWithUserLocked_noNotificationShown() {
        String blockedNumber = "1234567890";
        mFakeBlockedNumberContentProvider.mBlockedNumbers.add(blockedNumber);

        // user locked
        UserManager userManager = (UserManager) mContext.getSystemService(Context.USER_SERVICE);
        doReturn(false).when(userManager).isUserUnlocked();
        doReturn(false).when(userManager).isUserUnlocked(any(UserHandle.class));

        transitionFromStartupToIdle();

        sendNewSms();

        verify(mContext, never()).sendBroadcast(any(Intent.class));
        assertEquals("IdleState", getCurrentState().getName());

        // Filter should be invoked.
        verifySmsFiltersInvoked(times(1));

        // No new message notification should be shown.
        NotificationManager notificationManager =
                (NotificationManager) mContext.getSystemService(Context.NOTIFICATION_SERVICE);
        verify(notificationManager, never()).notifyAsUser(
                eq(InboundSmsHandler.NOTIFICATION_TAG),
                eq(InboundSmsHandler.NOTIFICATION_ID_NEW_MESSAGE),
                any(Notification.class),
                eq(MOCKED_MAIN_USER));
    }

    @Test
    @MediumTest
    public void testNewSms_filterInvoked_noBroadcastsSent() {
        // Configure the first filter to drop the SMS.
        when(mSmsFilter.filterSms(any(byte[][].class), anyInt(),
                any(InboundSmsTracker.class), any(InboundSmsHandler.SmsBroadcastReceiver.class),
                anyBoolean(), anyBoolean(),
                Mockito.<List<InboundSmsHandler.SmsFilter>>any())).thenAnswer(
                    (Answer<Boolean>) invocation -> {
                        mGsmInboundSmsHandler.sendMessage(
                                InboundSmsHandler.EVENT_BROADCAST_COMPLETE);
                        return true;
                        });
        transitionFromStartupToIdle();

        sendNewSms();

        verify(mContext, never()).sendBroadcast(any(Intent.class));
        assertEquals("IdleState", getCurrentState().getName());

        // verify second filter was never invoked.
        verify(mSmsFilter2, never()).filterSms(any(byte[][].class), anyInt(),
                any(InboundSmsTracker.class), any(InboundSmsHandler.SmsBroadcastReceiver.class),
                anyBoolean(), anyBoolean(), Mockito.<List<InboundSmsHandler.SmsFilter>>any());
    }

    @Test
    @MediumTest
    public void testNewSms_filterChaining_noBroadcastsSent() {
        // Have the first filter indicate it matched without completing the flow.
        when(mSmsFilter.filterSms(any(byte[][].class), anyInt(),
                any(InboundSmsTracker.class), any(InboundSmsHandler.SmsBroadcastReceiver.class),
                anyBoolean(), anyBoolean(), Mockito.<List<InboundSmsHandler.SmsFilter>>any()))
                .thenReturn(true);

        transitionFromStartupToIdle();

        sendNewSms();

        verify(mContext, never()).sendBroadcast(any(Intent.class));
        // Now waiting for the first filter to complete.
        assertEquals("WaitingState", getCurrentState().getName());

        // Verify the first filter was invoked with the right set of remaining filters.
        verify(mSmsFilter).filterSms(any(byte[][].class), anyInt(),
                any(InboundSmsTracker.class), any(InboundSmsHandler.SmsBroadcastReceiver.class),
                anyBoolean(), anyBoolean(), eq(Collections.singletonList(mSmsFilter2)));

        // Verify second filter was never invoked.
        verify(mSmsFilter2, never()).filterSms(any(byte[][].class), anyInt(),
                any(InboundSmsTracker.class), any(InboundSmsHandler.SmsBroadcastReceiver.class),
                anyBoolean(), anyBoolean(), Mockito.<List<InboundSmsHandler.SmsFilter>>any());

        // Clean up by completing the broadcast, as an asynchronous filter must do.
        mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_BROADCAST_COMPLETE);
        processAllMessages();
        assertEquals("IdleState", getCurrentState().getName());
    }

    private void verifyDataSmsIntentBroadcasts(int numPastBroadcasts) {
        ArgumentCaptor<Intent> intentArgumentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, times(1 + numPastBroadcasts)).sendBroadcast(
                intentArgumentCaptor.capture());
        assertEquals(Telephony.Sms.Intents.DATA_SMS_RECEIVED_ACTION,
                intentArgumentCaptor.getAllValues().get(numPastBroadcasts).getAction());
        // TODO mock messageId correctly in InboundSmsTracker
        /* assertNotEquals(0L,
                intentArgumentCaptor.getAllValues().get(numPastBroadcasts)
                        .getLongExtra("messageId", 0L)); */
        assertEquals("WaitingState", getCurrentState().getName());

        mContextFixture.sendBroadcastToOrderedBroadcastReceivers();
        processAllMessages();

        assertEquals("IdleState", getCurrentState().getName());
    }

    @Test
    @MediumTest
    public void testClass0Sms() {
        transitionFromStartupToIdle();

        mInboundSmsTracker = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                -1, /* destPort */
                false, /* is3gpp2 */
                false, /* is3gpp2WapPdu */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                mMessageBody, /* messageBody */
                true, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);
        doReturn(mInboundSmsTracker).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        anyBoolean(), nullable(String.class), nullable(String.class),
                        nullable(String.class), anyBoolean(), anyInt(), anyInt(),
                        nullable(NetworkSecurityEvent.class));
        mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_BROADCAST_SMS,
                mInboundSmsTracker);
        processAllMessages();

        verifySmsIntentBroadcasts(0, true /* allowBgActivityStarts */);
        verifySmsFiltersInvoked(times(1));
    }

    @Test
    @MediumTest
    public void testTypeZeroSms() {
        // This test verifies the handling of SMS Type 0 (Silent SMS) by GsmInboundSmsHandler.
        // According to 3GPP TS 23.040 Section 9.2.3.9, Type 0 messages must be acknowledged
        // but discarded silently (not stored or displayed to the user).
        // Some carriers (like Telus) use Type 0 SMS for Visual Voicemail (VVM) notifications.
        // The AP must intercept these, run them through the VVM filter, and then discard them.

        transitionFromStartupToIdle();

        // 1. Setup Mocking:
        // Mock the incoming SMS to identify as Type 0.
        doReturn(true).when(mGsmSmsMessage).isTypeZero();

        // Provide a fake PDU. Since it's not a valid VVM PDU, the VVM filter will
        // skip it, and we will test the generic "silent discard" path.
        byte[] fakePdu = new byte[]{(byte) 0xFF};
        doReturn(fakePdu).when(mGsmSmsMessage).getPdu();

        // 2. Action:
        // Inject the mock SMS into the handler.
        sendNewSms();

        // 3. Verifications:
        // A: Verify that NO public broadcasts (like SMS_DELIVER_ACTION) were sent.
        // This ensures the message remains silent and is not intercepted by SMS apps.
        verify(mContext, never()).sendBroadcast(any(Intent.class));

        // B: Verify that the SMS was acknowledged to the modem/network as successfully handled.
        // Cause 0 maps to Intents.RESULT_SMS_HANDLED (success).
        verify(mSimulatedCommandsVerifier).acknowledgeLastIncomingGsmSms(true, 0, null);

        // C: Verify that the state machine cleaned up and returned to IdleState.
        assertEquals("IdleState", getCurrentState().getName());
    }

    @Test
    @MediumTest
    public void testTypeZeroVvmSms() {
        // This test verifies that a VVM SMS Type 0 (as sent by Telus) is correctly
        // intercepted by GsmInboundSmsHandler, processed by VisualVoicemailSmsFilter,
        // and triggers the VVM broadcast to the Dialer app.

        transitionFromStartupToIdle();

        // 1. Setup VVM Filter Settings
        String clientPrefix = "//VVM";
        VisualVoicemailSmsFilterSettings settings = new VisualVoicemailSmsFilterSettings.Builder()
                .setClientPrefix(clientPrefix)
                .setPackageName("com.android.dialer")
                .build();
        doReturn(settings).when(mTelephonyManager)
                .getActiveVisualVoicemailSmsFilterSettings(anyInt());

        // 2. Setup PhoneAccountHandleConverter to avoid null pointer in filter
        PhoneAccountHandle realPhoneAccountHandle = new PhoneAccountHandle(
                new ComponentName("com.example", "com.example.SomeService"), "1");
        VisualVoicemailSmsFilter.setPhoneAccountHandleConverterForTest(
                (subId, context) -> realPhoneAccountHandle);

        // 3. Mock the SMS message to be Type 0 and contain VVM data
        doReturn(true).when(mGsmSmsMessage).isTypeZero();

        // Use a valid VVM PDU (representing //VVM:SYNC:ev=NM;...)
        byte[] vvmPdu = new byte[]{
                (byte) 0x07, (byte) 0x91, (byte) 0x41, (byte) 0x50, (byte) 0x74, (byte) 0x02,
                (byte) 0x50, (byte) 0xF5, (byte) 0x44, (byte) 0x03, (byte) 0xC9, (byte) 0x21,
                (byte) 0xF9, (byte) 0x00, (byte) 0x00, (byte) 0x71, (byte) 0x30, (byte) 0x70,
                (byte) 0x81, (byte) 0x71, (byte) 0x81, (byte) 0x2B, (byte) 0x53, (byte) 0x06,
                (byte) 0x05, (byte) 0x04, (byte) 0x07, (byte) 0x10, (byte) 0x01, (byte) 0x01,
                (byte) 0xAF, (byte) 0x97, (byte) 0xD5, (byte) 0xDA, (byte) 0xD4, (byte) 0x4D,
                (byte) 0xB3, (byte) 0xCE, (byte) 0xA1, (byte) 0xAE, (byte) 0x6C, (byte) 0xEF,
                (byte) 0x39, (byte) 0x9B, (byte) 0xBB, (byte) 0x34, (byte) 0xB9, (byte) 0x17,
                (byte) 0xA3, (byte) 0xCD, (byte) 0x76, (byte) 0xE3, (byte) 0x9E, (byte) 0x6D,
                (byte) 0x47, (byte) 0xEF, (byte) 0xD9, (byte) 0x77, (byte) 0xF3, (byte) 0x5E,
                (byte) 0x2C, (byte) 0x16, (byte) 0x8B, (byte) 0xC5, (byte) 0x62, (byte) 0xB1,
                (byte) 0x58, (byte) 0x2C, (byte) 0x16, (byte) 0xDB, (byte) 0x91, (byte) 0xE9,
                (byte) 0x3D, (byte) 0xD8, (byte) 0xED, (byte) 0x05, (byte) 0x9B, (byte) 0xBD,
                (byte) 0x64, (byte) 0xB0, (byte) 0xD8, (byte) 0x0D, (byte) 0x14, (byte) 0xC3,
                (byte) 0xE9, (byte) 0x62, (byte) 0x37, (byte) 0x50, (byte) 0x0B, (byte) 0x86,
                (byte) 0x83, (byte) 0xC1, (byte) 0x76, (byte) 0xEC, (byte) 0x1E, (byte) 0x0D};
        doReturn(vvmPdu).when(mGsmSmsMessage).getPdu();

        // 4. Action: Send the SMS
        sendNewSms();

        // 5. Verifications:
        // A: Verify that the VVM broadcast was sent to the Dialer.
        ArgumentCaptor<Intent> intentArgumentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext).sendBroadcastAsUser(intentArgumentCaptor.capture(), eq(UserHandle.ALL));
        Intent intent = intentArgumentCaptor.getValue();
        assertEquals(VoicemailContract.ACTION_VOICEMAIL_SMS_RECEIVED, intent.getAction());
        assertEquals("com.android.dialer",
                intent.getStringExtra(VoicemailContract.EXTRA_TARGET_PACKAGE));

        // B: Verify that the SMS was acknowledged as HANDLED (cause 0)
        verify(mSimulatedCommandsVerifier).acknowledgeLastIncomingGsmSms(true, 0, null);

        assertEquals("IdleState", getCurrentState().getName());

    }

    @Test
    @MediumTest
    public void testBroadcastSms() {
        transitionFromStartupToIdle();

        mInboundSmsTracker = spy(new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                0, /* destPort */
                false, /* is3gpp2 */
                false, /* is3gpp2WapPdu */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                mMessageBody, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null));
        doReturn(mInboundSmsTracker).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        anyBoolean(), nullable(String.class), nullable(String.class),
                        nullable(String.class), anyBoolean(), anyInt(), anyInt(),
                        nullable(NetworkSecurityEvent.class));
        doReturn(2131L).when(mInboundSmsTracker).getMessageId();
        mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_BROADCAST_SMS,
                mInboundSmsTracker);
        processAllMessages();

        verifyDataSmsIntentBroadcasts(0);

        // send same data sms again, and since it's not text sms it should be broadcast again
        mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_BROADCAST_SMS,
                mInboundSmsTracker);
        processAllMessages();

        verifyDataSmsIntentBroadcasts(1);

        verifySmsFiltersInvoked(times(2));
    }

    @Test
    @MediumTest
    public void testInjectSms() {
        transitionFromStartupToIdle();

        mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_INJECT_SMS, new AsyncResult(null,
                mSmsMessage, null));
        processAllMessages();

        verifySmsIntentBroadcasts(0);

        // inject same SMS again, verify no broadcasts are sent
        mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_INJECT_SMS, new AsyncResult(null,
                mSmsMessage, null));
        processAllMessages();

        verify(mContext, times(2)).sendBroadcast(any(Intent.class));
        assertEquals("IdleState", getCurrentState().getName());

        verifySmsFiltersInvoked(times(1));
    }

    private void prepareMultiPartSms(boolean is3gpp2WapPush) {
        // Part 1
        mInboundSmsTrackerPart1 = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                -1, /* destPort */
                is3gpp2WapPush, /* is3gpp2 */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                1, /* referenceNumber */
                1, /* sequenceNumber */
                2, /* messageCount */
                is3gpp2WapPush, /* is3gpp2WapPdu */
                mMessageBodyPart1, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);

        // Part 2
        mInboundSmsTrackerPart2 = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                -1, /* destPort */
                is3gpp2WapPush, /* is3gpp2 */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                1, /* referenceNumber */
                2, /* sequenceNumber */
                2, /* messageCount */
                is3gpp2WapPush, /* is3gpp2WapPdu */
                mMessageBodyPart2, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);
    }

    @Test
    @MediumTest
    public void testMultiPartSmsWithIncompleteWAP() {
        /**
         * Test scenario: 3 messages are received with same address, ref number, count. two of the
         * messages are belonging to the same multi-part SMS and the other one is a 3GPP2WAP.
         * we should not try to merge 3gpp2wap with the multi-part SMS.
         */
        transitionFromStartupToIdle();

        // prepare SMS part 1 and part 2
        prepareMultiPartSms(false);

        mSmsHeader.concatRef = new SmsHeader.ConcatRef();
        doReturn(mSmsHeader).when(mGsmSmsMessage).getUserDataHeader();

        // part 2 of non-3gpp2wap arrives first
        doReturn(mInboundSmsTrackerPart2).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // State machine should go back to idle and wait for second part
        assertEquals("IdleState", getCurrentState().getName());

        // mock a 3gpp2wap push
        prepareMultiPartSms(true);
        doReturn(mInboundSmsTrackerPart2).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // State machine should go back to idle and wait for second part
        assertEquals("IdleState", getCurrentState().getName());

        // verify no broadcast sent.
        verify(mContext, times(0)).sendBroadcast(any(Intent.class));
        verifySmsFiltersInvoked(never());

        // additional copy of part 1 of non-3gpp2wap
        prepareMultiPartSms(false);
        doReturn(mInboundSmsTrackerPart1).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // verify broadcast intents
        verifySmsIntentBroadcasts(0);
        assertEquals("IdleState", getCurrentState().getName());
        // verify there are three segments in the db and only one of them is not marked as deleted.
        assertEquals(3, mContentProvider.getNumRows());

        Cursor c = mContentProvider.query(sRawUri, null, "deleted=0", null, null);
        assertEquals(1, c.getCount());
        verifySmsFiltersInvoked(times(1));
        c.close();
    }

    @Test
    @MediumTest
    public void testMultiPartSms() {
        transitionFromStartupToIdle();

        // prepare SMS part 1 and part 2
        prepareMultiPartSms(false);

        mSmsHeader.concatRef = new SmsHeader.ConcatRef();
        doReturn(mSmsHeader).when(mGsmSmsMessage).getUserDataHeader();

        doReturn(mInboundSmsTrackerPart1).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // State machine should go back to idle and wait for second part
        assertEquals("IdleState", getCurrentState().getName());

        doReturn(mInboundSmsTrackerPart2).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // verify broadcast intents
        verifySmsIntentBroadcasts(0);
        verifySmsFiltersInvoked(times(1));

        // if an additional copy of one of the segments above is received, it should not be kept in
        // the db and should not be combined with any subsequent messages received from the same
        // sender

        // additional copy of part 2 of message
        doReturn(mInboundSmsTrackerPart2).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // verify no additional broadcasts sent
        verify(mContext, times(2)).sendBroadcast(any(Intent.class));
        verifySmsFiltersInvoked(times(1));

        // part 1 of new sms recieved from same sender with same parameters, just different
        // timestamps, should not be combined with the additional part 2 received above

        // call prepareMultiPartSms() to update timestamps
        prepareMultiPartSms(false);

        // part 1 of new sms
        doReturn(mInboundSmsTrackerPart1).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // verify no additional broadcasts sent
        verify(mContext, times(2)).sendBroadcast(any(Intent.class));
        verifySmsFiltersInvoked(times(1));

        assertEquals("IdleState", getCurrentState().getName());
    }

    @Test
    @MediumTest
    public void testMultiPartIncompleteSms() {
        /**
         * Test scenario: 2 messages are received with same address, ref number, count, and
         * seqNumber, with count = 2 and seqNumber = 1. We should not try to merge these.
         */
        transitionFromStartupToIdle();

        // prepare SMS part 1 and part 2
        prepareMultiPartSms(false);
        // change seqNumber in part 2 to 1
        mInboundSmsTrackerPart2 = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                -1, /* destPort */
                false, /* is3gpp2 */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                1, /* referenceNumber */
                1, /* sequenceNumber */
                2, /* messageCount */
                false, /* is3gpp2WapPdu */
                mMessageBodyPart2, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);

        mSmsHeader.concatRef = new SmsHeader.ConcatRef();
        doReturn(mSmsHeader).when(mGsmSmsMessage).getUserDataHeader();

        doReturn(mInboundSmsTrackerPart1).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // State machine should go back to idle and wait for second part
        assertEquals("IdleState", getCurrentState().getName());

        doReturn(mInboundSmsTrackerPart2).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // verify no broadcasts sent
        verify(mContext, never()).sendBroadcast(any(Intent.class));
        // verify there's only 1 of the segments in the db (other should be discarded as dup)
        assertEquals(1, mContentProvider.getNumRows());
        // verify the first one is discarded, and second message is present in the db
        Cursor c = mContentProvider.query(sRawUri, null, null, null, null);
        c.moveToFirst();
        assertEquals(mMessageBodyPart2, c.getString(c.getColumnIndex("message_body")));
        // State machine should go back to idle
        assertEquals("IdleState", getCurrentState().getName());
        verifySmsFiltersInvoked(never());
        c.close();
    }

    @Test
    @MediumTest
    public void testMultiPartSmsWithInvalidSeqNumber() {
        transitionFromStartupToIdle();

        // prepare SMS part 1 and part 2
        prepareMultiPartSms(false);

        mSmsHeader.concatRef = new SmsHeader.ConcatRef();
        doReturn(mSmsHeader).when(mGsmSmsMessage).getUserDataHeader();

        doReturn(mInboundSmsTrackerPart1).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // verify the message is stored in the raw table
        assertEquals(1, mContentProvider.getNumRows());

        // State machine should go back to idle and wait for second part
        assertEquals("IdleState", getCurrentState().getName());

        // change seqNumber in part 2 to an invalid value
        int invalidSeqNumber = -1;
        mInboundSmsTrackerPart2 = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                -1, /* destPort */
                false, /* is3gpp2 */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                1, /* referenceNumber */
                invalidSeqNumber, /* sequenceNumber */
                2, /* messageCount */
                false, /* is3gpp2WapPdu */
                mMessageBodyPart2, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);

        doReturn(mInboundSmsTrackerPart2).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // verify no broadcasts sent
        verify(mContext, never()).sendBroadcast(any(Intent.class));
        // State machine should go back to idle
        assertEquals("IdleState", getCurrentState().getName());
        verifySmsFiltersInvoked(never());
    }

    @Test
    @MediumTest
    public void testMultipartSmsFromBlockedNumber_noBroadcastsSent() {
        mFakeBlockedNumberContentProvider.mBlockedNumbers.add("1234567890");

        transitionFromStartupToIdle();

        // prepare SMS part 1 and part 2
        prepareMultiPartSms(false);

        mSmsHeader.concatRef = new SmsHeader.ConcatRef();
        doReturn(mSmsHeader).when(mGsmSmsMessage).getUserDataHeader();
        doReturn(mInboundSmsTrackerPart1).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));

        sendNewSms();

        // State machine should go back to idle and wait for second part
        assertEquals("IdleState", getCurrentState().getName());

        doReturn(mInboundSmsTrackerPart2).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        verify(mContext, never()).sendBroadcast(any(Intent.class));
        assertEquals("IdleState", getCurrentState().getName());
        // Filter should still be invoked.
        verifySmsFiltersInvoked(times(1));
    }

    @Test
    @MediumTest
    public void testMultipartSmsFromBlockedEmail_noBroadcastsSent() {
        mFakeBlockedNumberContentProvider.mBlockedNumbers.add("1234567890@test.com");

        transitionFromStartupToIdle();

        // prepare SMS part 1 and part 2
        prepareMultiPartSms(false);
        // only the first SMS is configured with the display originating email address
        mInboundSmsTrackerPart1 = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                -1, /* destPort */
                false, /* is3gpp2 */
                "1234567890", /* address */
                "1234567890@test.com", /* displayAddress */
                1, /* referenceNumber */
                1, /* sequenceNumber */
                2, /* messageCount */
                false, /* is3gpp2WapPdu */
                mMessageBodyPart1, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);

        mSmsHeader.concatRef = new SmsHeader.ConcatRef();
        doReturn(mSmsHeader).when(mGsmSmsMessage).getUserDataHeader();
        doReturn(mInboundSmsTrackerPart1).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));

        sendNewSms();

        // State machine should go back to idle and wait for second part
        assertEquals("IdleState", getCurrentState().getName());

        doReturn(mInboundSmsTrackerPart2).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        verify(mContext, never()).sendBroadcast(any(Intent.class));
        assertEquals("IdleState", getCurrentState().getName());
        // Filter should still be invoked.
        verifySmsFiltersInvoked(times(1));
    }

    @Test
    @MediumTest
    public void testMultipartSms_filterInvoked_noBroadcastsSent() {
        // Configure the first filter to drop the SMS.
        when(mSmsFilter.filterSms(any(byte[][].class), anyInt(),
                any(InboundSmsTracker.class), any(InboundSmsHandler.SmsBroadcastReceiver.class),
                anyBoolean(), anyBoolean(), Mockito.<List<InboundSmsHandler.SmsFilter>>any()))
                .thenAnswer((Answer<Boolean>) invocation -> {
                    mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_BROADCAST_COMPLETE);
                    return true;
                });

        transitionFromStartupToIdle();

        // prepare SMS part 1 and part 2
        prepareMultiPartSms(false);

        mSmsHeader.concatRef = new SmsHeader.ConcatRef();
        doReturn(mSmsHeader).when(mGsmSmsMessage).getUserDataHeader();

        doReturn(mInboundSmsTrackerPart1).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // State machine should go back to idle and wait for second part
        assertEquals("IdleState", getCurrentState().getName());

        doReturn(mInboundSmsTrackerPart2).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        nullable(String.class), nullable(String.class), anyInt(), anyInt(),
                        anyInt(), anyBoolean(), nullable(String.class), anyBoolean(), anyInt(),
                        anyInt(), nullable(NetworkSecurityEvent.class));
        sendNewSms();

        // verify no broadcasts sent
        verify(mContext, never()).sendBroadcast(any(Intent.class));
        assertEquals("IdleState", getCurrentState().getName());

        // verify second filter was never invoked.
        verify(mSmsFilter2, never()).filterSms(any(byte[][].class), anyInt(),
                any(InboundSmsTracker.class), any(InboundSmsHandler.SmsBroadcastReceiver.class),
                anyBoolean(), anyBoolean(), Mockito.<List<InboundSmsHandler.SmsFilter>>any());
    }

    @Test
    @MediumTest
    public void testBroadcastUndeliveredUserLocked() throws Exception {
        replaceInstance(SmsBroadcastUndelivered.class, "instance", null, null);

        mInboundSmsTracker = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                0, /* destPort */
                false, /* is3gpp2 */
                false, /* is3gpp2WapPdu */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                mMessageBody, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);

        doReturn(mInboundSmsTracker)
                .when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(Cursor.class),
                        anyBoolean());

        // add a fake entry to db
        mContentProvider.insert(sRawUri, mInboundSmsTracker.getContentValues());

        // user locked
        UserManager userManager = (UserManager) mContext.getSystemService(Context.USER_SERVICE);
        doReturn(false).when(userManager).isUserUnlocked();
        doReturn(false).when(userManager).isUserUnlocked(any(UserHandle.class));

        SmsBroadcastUndelivered.initialize(
                mContext, mGsmInboundSmsHandler, mCdmaInboundSmsHandler, mFeatureFlags);

        verify(mContext).registerReceiverAsUser(any(BroadcastReceiver.class),
                any(UserHandle.class), any(IntentFilter.class), any(), any());

        // wait for ScanRawTableThread
        waitForMs(100);
        processAllMessages();

        // verify no broadcasts sent because due to !isUserUnlocked
        verify(mContext, never()).sendBroadcast(any(Intent.class));

        // when user unlocks the device, the message in db should be broadcast
        doReturn(true).when(userManager).isUserUnlocked();
        doReturn(true).when(userManager).isUserUnlocked(any(UserHandle.class));
        mContext.sendBroadcast(
                new Intent(Intent.ACTION_USER_UNLOCKED)
                        .putExtra(Intent.EXTRA_USER_HANDLE, MOCKED_MAIN_USER.getIdentifier()));
        // wait for ScanRawTableThread
        waitForMs(100);
        processAllMessages();

        verifyDataSmsIntentBroadcasts(1);
        verifySmsFiltersInvoked(times(1));
    }

    @Test
    @MediumTest
    public void testBroadcastUndeliveredUserUnlocked() throws Exception {
        replaceInstance(SmsBroadcastUndelivered.class, "instance", null, null);
        mInboundSmsTracker = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                0, /* destPort */
                false, /* is3gpp2 */
                false, /* is3gpp2WapPdu */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                mMessageBody, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);

        doReturn(mInboundSmsTracker)
                .when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(Cursor.class),
                        anyBoolean());

        // add a fake entry to db
        mContentProvider.insert(sRawUri, mInboundSmsTracker.getContentValues());

        SmsBroadcastUndelivered.initialize(
                mContext, mGsmInboundSmsHandler, mCdmaInboundSmsHandler, mFeatureFlags);

        // wait for ScanRawTableThread
        waitForMs(100);
        processAllMessages();

        // user is unlocked; intent should be broadcast right away
        verifyDataSmsIntentBroadcasts(0);
        verifySmsFiltersInvoked(times(1));
    }

    @Test
    @MediumTest
    public void testBroadcastUndeliveredDeleted() throws Exception {
        replaceInstance(SmsBroadcastUndelivered.class, "instance", null, null);
        SmsBroadcastUndelivered.initialize(
                mContext, mGsmInboundSmsHandler, mCdmaInboundSmsHandler, mFeatureFlags);
        mInboundSmsTracker = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                0, /* destPort */
                false, /* is3gpp2 */
                false, /* is3gpp2WapPdu */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                mMessageBody, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED, null);
        doReturn(mInboundSmsTracker).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        anyBoolean(), nullable(String.class), nullable(String.class),
                        nullable(String.class), anyBoolean(), anyInt(), anyInt(),
                        nullable(NetworkSecurityEvent.class));
        //add a fake entry to db
        ContentValues rawSms = new ContentValues();
        rawSms.put("deleted", 1);
        mContentProvider.insert(sRawUri, rawSms);

        //when user unlocks the device, broadcast should not be sent for new message
        mContext.sendBroadcast(
                new Intent(Intent.ACTION_USER_UNLOCKED)
                        .putExtra(Intent.EXTRA_USER_HANDLE, MOCKED_MAIN_USER.getIdentifier()));
        // wait for ScanRawTableThread
        waitForMs(100);
        processAllMessages();

        verify(mContext, times(1)).sendBroadcast(any(Intent.class));
        assertEquals("IdleState", getCurrentState().getName());
        verifySmsFiltersInvoked(never());
    }

    @Test
    @MediumTest
    public void testBroadcastUndeliveredMultiPart() throws Exception {
        replaceInstance(SmsBroadcastUndelivered.class, "instance", null, null);

        // prepare SMS part 1 and part 2
        prepareMultiPartSms(false);

        //add the 2 SMS parts to db
        mContentProvider.insert(sRawUri, mInboundSmsTrackerPart1.getContentValues());
        mContentProvider.insert(sRawUri, mInboundSmsTrackerPart2.getContentValues());

        //return InboundSmsTracker objects corresponding to the 2 parts
        doReturn(mInboundSmsTrackerPart1).doReturn(mInboundSmsTrackerPart2).
                when(mTelephonyComponentFactory).makeInboundSmsTracker(any(Context.class),
                        any(Cursor.class), anyBoolean());

        SmsBroadcastUndelivered.initialize(
                mContext, mGsmInboundSmsHandler, mCdmaInboundSmsHandler, mFeatureFlags);
        // wait for ScanRawTableThread
        waitForMs(100);
        processAllMessages();

        verifySmsIntentBroadcasts(0);
        verifySmsFiltersInvoked(times(1));
    }

    @Test
    @MediumTest
    public void testBroadcastUndeliveredMultiSim() throws Exception {
        replaceInstance(SmsBroadcastUndelivered.class, "instance", null, null);

        // add SMSs from different subs to db
        mContentProvider.insert(sRawUri, mInboundSmsTracker.getContentValues());
        mContentProvider.insert(sRawUri, mInboundSmsTrackerSub1.getContentValues());

        SmsBroadcastUndelivered.initialize(
                mContext, mGsmInboundSmsHandler, mCdmaInboundSmsHandler, mFeatureFlags);
        // wait for ScanRawTableThread
        waitForMs(100);
        processAllMessages();

        verifySmsIntentBroadcasts(0, mSubId0, true);
        verifySmsIntentBroadcasts(2, mSubId1, false);
        verifySmsFiltersInvoked(times(2));
    }

    private void verifySmsFiltersInvoked(VerificationMode verificationMode) {
        verify(mSmsFilter, verificationMode).filterSms(any(byte[][].class), anyInt(),
                any(InboundSmsTracker.class), any(InboundSmsHandler.SmsBroadcastReceiver.class),
                anyBoolean(), anyBoolean(), Mockito.<List<InboundSmsHandler.SmsFilter>>any());
        verify(mSmsFilter2, verificationMode).filterSms(any(byte[][].class), anyInt(),
                any(InboundSmsTracker.class), any(InboundSmsHandler.SmsBroadcastReceiver.class),
                anyBoolean(), anyBoolean(), Mockito.<List<InboundSmsHandler.SmsFilter>>any());
    }

    @Test
    @MediumTest
    public void testBroadcastTimeout() {
        InboundSmsHandler.sTimeoutDurationMillis = 100;
        transitionFromStartupToIdle();

        // send new SMS to state machine and verify that triggers SMS_DELIVER_ACTION
        sendNewSms();

        ArgumentCaptor<Intent> intentArgumentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext).sendBroadcast(intentArgumentCaptor.capture());
        Intent intent = intentArgumentCaptor.getAllValues().get(0);
        assertEquals(Telephony.Sms.Intents.SMS_DELIVER_ACTION, intent.getAction());
        assertEquals("WaitingState", getCurrentState().getName());

        // don't send broadcast back to InboundSmsHandler, instead wait for timeout
        waitForMs(300);
        processAllMessages();

        intentArgumentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, times(2)).sendBroadcast(intentArgumentCaptor.capture());
        intent = intentArgumentCaptor.getAllValues().get(1);
        assertEquals(Telephony.Sms.Intents.SMS_RECEIVED_ACTION, intent.getAction());

        // don't send broadcast back to InboundSmsHandler, instead wait for timeout
        waitForMs(300);
        processAllMessages();

        assertEquals("IdleState", getCurrentState().getName());

    }

    @Test
    public void testSetImsManager() {
        ImsManager imsManager = Mockito.mock(ImsManager.class);
        transitionFromStartupToIdle();
        assertTrue(mGsmInboundSmsHandler.setImsManager(imsManager));
    }

    @Test
    public void testNewMessageNotification_nullLaunchIntent_doesNotCrash() {
        BroadcastReceiver receiver =
                mGsmInboundSmsHandler.makeNewMessageNotificationActionReceiver();

        when(mContext.getSystemService(Context.USER_SERVICE)).thenReturn(mUserManager);
        when(mContext.getPackageManager()).thenReturn(mPackageManager);
        when(mUserManager.isUserUnlocked()).thenReturn(true);

        // getLaunchIntentForPackage returns null
        when(mPackageManager.getLaunchIntentForPackage(anyString())).thenReturn(null);
        Intent intent = new Intent("com.android.internal.telephony.OPEN_DEFAULT_SMS_APP");

        transitionFromStartupToIdle();
        receiver.onReceive(mContext, intent);

        // There should not happen the invocation for below method, nor exception
        verify(mContext, never()).startActivityAsUser(any(Intent.class), any(UserHandle.class));
    }

    @Test
    public void testNewMessageNotification_nullSmsPackage_doesNotCrash() {
        transitionFromStartupToIdle();

        BroadcastReceiver receiver =
                mGsmInboundSmsHandler.makeNewMessageNotificationActionReceiver();

        when(mContext.getSystemService(Context.USER_SERVICE)).thenReturn(mUserManager);
        when(mUserManager.isUserUnlocked()).thenReturn(true);
        // ContentResolver returns null for the default package name for the SMS
        Intent intent = new Intent("com.android.internal.telephony.OPEN_DEFAULT_SMS_APP");
        receiver.onReceive(mContext, intent);

        // There should not happen the invocation for below method, nor exception
        verify(mContext, never()).startActivityAsUser(any(Intent.class), any(UserHandle.class));
    }

    @Test
    @EnableFlags(android.view.flags.Flags.FLAG_REDACT_WEB_OTP_SMS_API)
    @DisableFlags(android.view.flags.Flags.FLAG_REDACT_OTP_APP_COMPAT_API)
    public void testGetIncludedTextClassifierTypes_enableWebOtpRedaction_containsWebOtpType() {
        transitionFromStartupToIdle();
        assertThat(InboundSmsHandler.getIncludedTextClassifierTypes())
            .containsExactly(TextClassifier.TYPE_SMS_RETRIEVER_OTP,
                             TextClassifier.TYPE_SMS_WEB_OTP);
    }

    @Test
    @EnableFlags({
        android.view.flags.Flags.FLAG_REDACT_WEB_OTP_SMS_API,
        android.view.flags.Flags.FLAG_REDACT_OTP_APP_COMPAT_API})
    public void testGetAdditionalOtpTrustedPackages() {
        transitionFromStartupToIdle();

        Bundle smsRetrieverOtpExtras = new Bundle();
        smsRetrieverOtpExtras.putString(
            TextClassifier.EXTRA_SMS_RETRIEVER_HASH_MATCHED_PACKAGE,
            "sms_retriever_package");

        ArrayList<String> webOtpTrustedPackages = new ArrayList<>();
        webOtpTrustedPackages.add("web_otp_package");
        Bundle webOtpExtras = new Bundle();
        webOtpExtras.putStringArrayList(
            TextClassifier.EXTRA_OTP_TRUSTED_PACKAGES,
            webOtpTrustedPackages);

        assertThat(InboundSmsHandler.getOtpTrustedPackagesFromTextLinks(
            new TextLinks.Builder("")
                .addLink(0, 0,
                    Collections.singletonMap(TextClassifier.TYPE_SMS_RETRIEVER_OTP, 1.0f),
                    smsRetrieverOtpExtras)
                .addLink(0, 0,
                    Collections.singletonMap(TextClassifier.TYPE_SMS_WEB_OTP, 1.0f),
                    webOtpExtras)
                .build().getLinks()))
            .containsExactly("sms_retriever_package", "web_otp_package");
    }

    @Test
    public void testTestModeBroadcastReceiverRegistrationIsAsync() throws Exception {
        // mGsmInboundSmsHandler is created in setUp() and holds a wakelock in StartupState.
        // We must transition it to IdleState to release the wakelock before tearDown.
        transitionFromStartupToIdle();

        // Since TEST_MODE is static final and based on ro.debuggable, we skip this test
        // on non-debuggable builds as the code path we want to test is not active.
        boolean isDebuggable = SystemProperties.getInt("ro.debuggable", 0) == 1;
        assumeTrue("Test mode is not enabled; skipping async registration test", isDebuggable);

        final AtomicBoolean wasCalledOnMainThread = new AtomicBoolean(false);
        final CountDownLatch latch = new CountDownLatch(1);

        doAnswer(invocation -> {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                wasCalledOnMainThread.set(true);
            }
            latch.countDown();
            return null;
        }).when(mContext).registerReceiver(any(BroadcastReceiver.class),
                any(IntentFilter.class), anyInt());

        // Create handler - this triggers the async registration
        GsmInboundSmsHandler handler = GsmInboundSmsHandler.makeInboundSmsHandler(mContext,
                mSmsStorageMonitor, mPhone, mTestableLooper.getLooper(), mFeatureFlags);

        // Wait for async registration
        assertTrue("Registration should happen within timeout",
                latch.await(1, TimeUnit.SECONDS));

        // Verify it was NOT on main thread (or at least it was offloaded from the calling
        // thread).
        // Note: In this test environment, the calling thread is the test thread.
        // CompletableFuture.runAsync() ensures it's on a different thread.
        assertFalse("Registration should NOT happen on main thread",
                wasCalledOnMainThread.get());

        handler.quit();
        processAllMessages();
    }

    @Test
    @MediumTest
    public void testBroadcastSms_nullTracker_failsGracefully() {
        transitionFromStartupToIdle();

        mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_BROADCAST_SMS, null);
        processAllMessages();

        // Should return to IdleState
        assertEquals("IdleState", getCurrentState().getName());
    }

    @Test
    @MediumTest
    public void testBroadcastSms_RuntimeExceptionInDecoder_deletesTracker() throws Exception {
        transitionFromStartupToIdle();

        // Mock WapPushOverSms to throw RuntimeException
        WapPushOverSms mockWapPush = Mockito.mock(WapPushOverSms.class);
        doThrow(new RuntimeException("Test Exception"))
                .when(mockWapPush)
                .dispatchWapPdu(any(), any(), any(), any(), anyInt(), anyLong());

        java.lang.reflect.Field field = InboundSmsHandler.class.getDeclaredField("mWapPush");
        field.setAccessible(true);
        field.set(mGsmInboundSmsHandler, mockWapPush);

        // Create WAP tracker
        InboundSmsTracker wapTracker = new InboundSmsTracker(
                mContext,
                mSmsPdu, /* pdu */
                System.currentTimeMillis(), /* timestamp */
                SmsHeader.PORT_WAP_PUSH, /* destPort */
                true, /* is3gpp2 */
                false, /* is3gpp2WapPdu */
                "1234567890", /* address */
                "1234567890", /* displayAddress */
                mMessageBody, /* messageBody */
                false, /* isClass0 */
                mSubId0,
                InboundSmsHandler.SOURCE_NOT_INJECTED);

        // Insert tracker to database so it exists when we try to delete it
        ContentValues values = wapTracker.getContentValues();
        values.put("pdu", com.android.internal.util.HexDump.toHexString(mSmsPdu));
        Uri newUri = mContentResolver.insert(sRawUri, values);
        long rowId = android.content.ContentUris.parseId(newUri);
        wapTracker.setDeleteWhere(
                InboundSmsHandler.SELECT_BY_ID, new String[]{Long.toString(rowId)});

        // Mock the makeInboundSmsTracker to return our wapTracker
        doReturn(wapTracker).when(mTelephonyComponentFactory)
                .makeInboundSmsTracker(any(Context.class), nullable(byte[].class), anyLong(),
                        anyInt(), anyBoolean(),
                        anyBoolean(), nullable(String.class), nullable(String.class),
                        nullable(String.class), anyBoolean(), anyInt(), anyInt());

        // Assert tracker is in database before
        try (Cursor cursorBefore = mContentProvider.query(
                sRawUri, null, "deleted=0", null, null)) {
            assertEquals(1, cursorBefore.getCount());
        }

        // Send EVENT_BROADCAST_SMS
        mGsmInboundSmsHandler.sendMessage(InboundSmsHandler.EVENT_BROADCAST_SMS, wapTracker);
        processAllMessages();

        // Assert tracker is deleted from database
        try (Cursor cursorAfter = mContentProvider.query(
                sRawUri, null, "deleted=0", null, null)) {
            assertEquals(0, cursorAfter.getCount());
        }

        // Should return to IdleState
        assertEquals("IdleState", getCurrentState().getName());
    }
}

