/*
 * Copyright (C) 2022 The Android Open Source Project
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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;

import android.app.Activity;
import android.graphics.Bitmap;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.os.AsyncResult;
import android.os.Message;
import android.os.UserHandle;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telephony.SmsManager;
import android.telephony.SmsMessage;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.telephony.ims.feature.ImsFeature;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.ProxyController;
import com.android.internal.telephony.SMSDispatcher;
import com.android.internal.telephony.SimulatedCommands;
import com.android.internal.telephony.SmsController;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.flags.Flags;
import com.android.internal.telephony.ims.ImsResolver;
import com.android.internal.telephony.uicc.IccCardApplicationStatus;
import com.android.internal.telephony.uicc.IccCardStatus;
import com.android.internal.telephony.uicc.IccFileHandler;
import com.android.internal.telephony.uicc.IccIoResult;
import com.android.internal.telephony.uicc.IccUtils;
import com.android.internal.telephony.uicc.UiccCard;
import com.android.internal.telephony.uicc.UiccProfile;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class CATServiceTest extends TelephonyTest {
    @Rule
    public SetFlagsRule setFlagsRule = new SetFlagsRule();

    private static final String SMS_SENT_ACTION =
            "com.android.internal.telephony.cat.SMS_SENT_ACTION";
    private static final String SMS_DELIVERY_ACTION =
            "com.android.internal.telephony.cat.SMS_DELIVERY_ACTION";

    //Mocked Classes
    @Mock
    private RilMessageDecoder mRilMessageDecoder;
    private IccFileHandler mIccFileHandler;
    private SmsController mSmsController;
    private CommandDetails mCommandDetails;
    private CatService mCatService;
    private IccCardStatus mIccCardStatus;
    private ImsResolver mImsResolver;
    private IccIoResult mIccIoResult;
    private String mData =
            "D059810301130082028183051353656E64696E672072657175657374202E2E2E0607911989548056780B"
                    + "3051FF05812143F500F6082502700000201115001500BFFF01BA23C2169EA9B02D7A7FBAA0"
                    + "DAABFEE8B8DE9DA06DCD234E";
    private byte[] mRawdata = IccUtils.hexStringToBytes(mData);
    private List<ComprehensionTlv> mCtlvs;

    /**
     * Terminal Response with result code in last 3 bytes = length + SMS_RP_ERROR(0x35)
     * + ErrorCode(= 41)
     */
    private String mTerminalResponseForSmsRpError = "81030113000202828183023529";

    /**
     * Terminal Response with result code in last 3 bytes = length + NETWORK_UNABLE_TO_PROCESS(0x21)
     * + ErrorCode(= 41 with 8th bit set to 1)
     */
    private String mTerminalResponseForNetworkUnableToProcess = "810301130002028281830221A9";

    /**
     * Terminal Response with result code in last 2 bytes = length
     * + TERMINAL_UNABLE_TO_PROCESS(0x20)
     */
    private String mTerminalResponseForTerminalUnableToProcess = "810301130002028281830120";

    //Terminal Response with result code(0x00)for delivery success in last 2 bytes
    private String mTerminalResponseForDeliverySuccess = "810301130002028281830100";

    public CATServiceTest() {
        super();
    }

    private IccCardApplicationStatus composeUiccApplicationStatus(
            IccCardApplicationStatus.AppType appType,
            IccCardApplicationStatus.AppState appState, String aid) {
        IccCardApplicationStatus mIccCardAppStatus = new IccCardApplicationStatus();
        mIccCardAppStatus.aid = aid;
        mIccCardAppStatus.app_type = appType;
        mIccCardAppStatus.aid = aid;
        mIccCardAppStatus.app_type = appType;
        mIccCardAppStatus.app_state = appState;
        mIccCardAppStatus.pin1 = mIccCardAppStatus.pin2 =
                IccCardStatus.PinState.PINSTATE_ENABLED_VERIFIED;
        return mIccCardAppStatus;
    }

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.config_stk_sms_tp_mr_handling, true);
        mRilMessageDecoder = mock(RilMessageDecoder.class);
        mIccFileHandler = mock(IccFileHandler.class);
        mSmsController = mock(SmsController.class);
        mIccCardStatus = mock(IccCardStatus.class);
        mProxyController = mock(ProxyController.class);
        mUiccCard = mock(UiccCard.class);
        mImsResolver = mock(ImsResolver.class);
        replaceInstance(ImsResolver.class, "sInstance", null, mImsResolver);
        IccCardApplicationStatus umtsApp = composeUiccApplicationStatus(
                IccCardApplicationStatus.AppType.APPTYPE_USIM,
                IccCardApplicationStatus.AppState.APPSTATE_UNKNOWN, "0xA2");
        mIccCardStatus.mApplications = new IccCardApplicationStatus[]{umtsApp};
        mIccCardStatus.mCdmaSubscriptionAppIndex =
                mIccCardStatus.mImsSubscriptionAppIndex =
                        mIccCardStatus.mGsmUmtsSubscriptionAppIndex = -1;
        mIccIoResult = new IccIoResult(0x90, 0x00, IccUtils.hexStringToBytes("FF40"));
        mSimulatedCommands = mock(SimulatedCommands.class);
        mSimulatedCommands.setIccIoResultForApduLogicalChannel(mIccIoResult);
        mUiccProfile = new UiccProfile(mContext, mSimulatedCommands, mIccCardStatus,
                0 /* phoneId */, mUiccCard, new Object(), mFeatureFlags);
        processAllMessages();
        logd("Created UiccProfile");
        processAllMessages();
        mCatService = CatService.getInstance(mSimulatedCommands, mContext,
                mUiccProfile, mUiccController.getSlotIdFromPhoneId(0), mFeatureFlags);
        logd("Created CATService");
        createCommandDetails();
        createComprehensionTlvList();

        doReturn(true).when(mFeatureFlags).supportImsRegistrationEventDownload();
    }

    @After
    public void tearDown() throws Exception {
        mCatService.dispose();
        mUiccProfile = null;
        mCatService = null;
        mCtlvs = null;
        mProxyController = null;
        mRilMessageDecoder = null;
        mCommandDetails = null;
        mContext = null;
        mSimulatedCommands = null;
        mIccCardStatus = null;
        mIccCard = null;
        mIccFileHandler = null;
        mIccIoResult = null;
        mSmsController = null;
        super.tearDown();
    }

    private void createCommandDetails() {
        mCommandDetails = mock(CommandDetails.class);
        mCommandDetails.compRequired = true;
        mCommandDetails.commandNumber = 1;
        mCommandDetails.typeOfCommand = 19;
        mCommandDetails.commandQualifier = 0;
    }

    private void createComprehensionTlvList() {
        ComprehensionTlv ctlv1 = new ComprehensionTlv(1, false, 3, mRawdata, 4);
        ComprehensionTlv ctlv2 = new ComprehensionTlv(2, false, 2, mRawdata, 9);
        ComprehensionTlv ctlv3 = new ComprehensionTlv(5, false, 19, mRawdata, 13);
        ComprehensionTlv ctlv4 = new ComprehensionTlv(6, false, 7, mRawdata, 34);
        ComprehensionTlv ctlv5 = new ComprehensionTlv(11, false, 48, mRawdata, 43);
        mCtlvs = new ArrayList<>();
        mCtlvs.add(ctlv1);
        mCtlvs.add(ctlv2);
        mCtlvs.add(ctlv3);
        mCtlvs.add(ctlv4);
        mCtlvs.add(ctlv5);
    }

    @Test
    public void testSendSmsCommandParams() throws Exception {
        ComprehensionTlv ctlv = new ComprehensionTlv(11, false, 48, mRawdata, 43);
        SmsMessage smsMessage = ValueParser.retrieveTpduAsSmsMessage(ctlv);
        assertNotNull(smsMessage);
        assertEquals("12345", smsMessage.getRecipientAddress());
    }

    @Test
    public void testSendSTKSmsViaCatService() throws Exception {
        TextMessage textMsg = createTextMessage();
        textMsg.text = "test";
        TextMessage destAddr = createTextMessage();
        destAddr.text = "12345";
        SendSMSParams cmdPrms = new SendSMSParams(mCommandDetails, textMsg, destAddr, null,
                mRawdata);

        when(mProxyController.getSmsController()).thenReturn(mSmsController);
        replaceInstance(ProxyController.class, "sProxyController", null, mProxyController);

        SubscriptionManager sm = mContext.getSystemService(SubscriptionManager.class);
        SubscriptionInfo subInfo = mock(SubscriptionInfo.class);
        doReturn(1).when(subInfo).getSubscriptionId();
        doReturn(subInfo).when(sm).getActiveSubscriptionInfoForSimSlotIndex(anyInt());

        mCatService.sendStkSms(cmdPrms);
        verify(mSmsController, Mockito.times(1)).sendRawPduForSubscriber(anyInt(),
                anyString(), anyString(), nullable(String.class), any(byte[].class), any(), any());
    }

    @Test
    public void testprocessSMSEventNotify() throws Exception {
        CommandParamsFactory cmdPF = CommandParamsFactory.getInstance(mRilMessageDecoder,
                mIccFileHandler, mContext);
        assertEquals(false, cmdPF.processSMSEventNotify(mCommandDetails, mCtlvs));
    }

    @Test
    public void testSkipFdnCheckforSTKSmsViaCatService() throws Exception {
        TextMessage textMsg = createTextMessage();
        textMsg.text = "test";
        TextMessage destAddr = createTextMessage();
        destAddr.text = "12345";
        SendSMSParams cmdPrms = new SendSMSParams(mCommandDetails, textMsg, destAddr, null,
                mRawdata);

        when(mProxyController.getSmsController()).thenReturn(mSmsController);
        replaceInstance(ProxyController.class, "sProxyController", null, mProxyController);

        SubscriptionManager sm = mContext.getSystemService(SubscriptionManager.class);
        SubscriptionInfo subInfo = mock(SubscriptionInfo.class);
        doReturn(1).when(subInfo).getSubscriptionId();
        doReturn(subInfo).when(sm).getActiveSubscriptionInfoForSimSlotIndex(anyInt());

        mCatService.sendStkSms(cmdPrms);
        verify(mSmsController, Mockito.times(0)).isNumberBlockedByFDN(1, "12345",
                "com.android.internal.telephony");
    }

    //Create and assign a PendingResult object in BroadcastReceiver with which resultCode is updated
    private void setBroadcastReceiverPendingResult(BroadcastReceiver receiver, int resultCode) {
        BroadcastReceiver.PendingResult pendingResult =
                new BroadcastReceiver.PendingResult(resultCode,
                        "resultData",
                        /* resultExtras= */ null,
                        BroadcastReceiver.PendingResult.TYPE_UNREGISTERED,
                        /* ordered= */ true,
                        /* sticky= */ false,
                        /* token= */ null,
                        UserHandle.myUserId(),
                        /* flags= */ 0);
        receiver.setPendingResult(pendingResult);
    }

    @Test
    public void testSendTerminalResponseForSendSuccess() {
        doReturn(true).when(mFeatureFlags).stkSendSmsTerminalResponseOnSendSuccess();
        setBroadcastReceiverPendingResult(mCatService.mSmsBroadcastReceiver, Activity.RESULT_OK);
        Intent intent = new Intent(SMS_SENT_ACTION).putExtra("cmdDetails", mCommandDetails);
        intent.putExtra("ims", true);
        mContext.sendOrderedBroadcast(intent, null, mCatService.mSmsBroadcastReceiver, null,
                Activity.RESULT_OK, null, null);
        processAllMessages();
        verify(mSimulatedCommands, atLeastOnce()).sendTerminalResponse(
                any(), any());

        doReturn(false).when(mFeatureFlags).stkSendSmsTerminalResponseOnSendSuccess();
        Mockito.clearInvocations(mSimulatedCommands);
        mContext.sendOrderedBroadcast(intent, null, mCatService.mSmsBroadcastReceiver, null,
                Activity.RESULT_OK, null, null);
        processAllMessages();
        verify(mSimulatedCommands, never()).sendTerminalResponse(
                any(), any());
    }

    @Test
    public void testSendTerminalResponseForSendSmsRpError() {
        setBroadcastReceiverPendingResult(mCatService.mSmsBroadcastReceiver,
                SmsManager.RESULT_ERROR_GENERIC_FAILURE);
        Intent intent = new Intent(SMS_SENT_ACTION).putExtra("cmdDetails", mCommandDetails);
        intent.putExtra("ims", true);
        intent.putExtra("errorCode", 41);
        mContext.sendOrderedBroadcast(intent, null, mCatService.mSmsBroadcastReceiver, null,
                SmsManager.RESULT_ERROR_GENERIC_FAILURE, null, null);
        processAllMessages();
        //Verify if the command is encoded with correct Result byte as per TS 101.267
        verify(mSimulatedCommands, atLeastOnce()).sendTerminalResponse(
                eq(mTerminalResponseForSmsRpError), any());
    }

    @Test
    public void testSendTerminalResponseForSendSmsNetworkError() {
        setBroadcastReceiverPendingResult(mCatService.mSmsBroadcastReceiver,
                SmsManager.RESULT_ERROR_GENERIC_FAILURE);
        Intent intent = new Intent(SMS_SENT_ACTION).putExtra("cmdDetails", mCommandDetails);
        intent.putExtra("ims", false);
        intent.putExtra("errorCode", 41);
        mContext.sendOrderedBroadcast(intent, null, mCatService.mSmsBroadcastReceiver, null,
                SmsManager.RESULT_ERROR_GENERIC_FAILURE, null, null);
        processAllMessages();
        //Verify if the command is encoded with correct Result byte as per TS 101.267
        verify(mSimulatedCommands, atLeastOnce()).sendTerminalResponse(
                eq(mTerminalResponseForNetworkUnableToProcess), any());
    }

    @Test
    public void testSendTerminalResponseForDeliveryFailure() {
        setBroadcastReceiverPendingResult(mCatService.mSmsBroadcastReceiver,
                SmsManager.RESULT_ERROR_GENERIC_FAILURE);
        Intent intent = new Intent(SMS_DELIVERY_ACTION).putExtra("cmdDetails", mCommandDetails);
        mContext.sendOrderedBroadcast(intent, null, mCatService.mSmsBroadcastReceiver, null,
                SmsManager.RESULT_ERROR_GENERIC_FAILURE, null, null);
        processAllMessages();
        //Verify if the command is encoded with correct Result byte as per TS 101.267
        verify(mSimulatedCommands, atLeastOnce()).sendTerminalResponse(
                eq(mTerminalResponseForTerminalUnableToProcess), any());
    }

    @Test
    public void testSendTerminalResponseForDeliverySuccess() {
        doReturn(false).when(mFeatureFlags).stkSendSmsTerminalResponseOnSendSuccess();
        setBroadcastReceiverPendingResult(mCatService.mSmsBroadcastReceiver,
                Activity.RESULT_OK);
        Intent intent = new Intent(SMS_DELIVERY_ACTION).putExtra("cmdDetails", mCommandDetails);
        mContext.sendOrderedBroadcast(intent, null, mCatService.mSmsBroadcastReceiver, null,
                Activity.RESULT_OK, null, null);
        processAllMessages();
        //Verify if the command is encoded with correct Result byte as per TS 101.267
        verify(mSimulatedCommands, atLeastOnce()).sendTerminalResponse(
                eq(mTerminalResponseForDeliverySuccess), any());

        doReturn(true).when(mFeatureFlags).stkSendSmsTerminalResponseOnSendSuccess();
        Mockito.clearInvocations(mSimulatedCommands);
        mContext.sendOrderedBroadcast(intent, null, mCatService.mSmsBroadcastReceiver, null,
                Activity.RESULT_OK, null, null);
        processAllMessages();
        verify(mSimulatedCommands, never()).sendTerminalResponse(
                any(), any());
    }

    @Test
    public void testSendUssdAndReceivesUssdResponse() throws Exception {
        when(mSubscriptionManager.getActiveSubscriptionInfoForSimSlotIndex(anyInt())).thenReturn(
                new SubscriptionInfo.Builder().setId(1).build());
        when(mCallManager.getPhone(anyInt())).thenReturn(mPhone);

        mCatService.sendUssd(mCommandDetails, "*100#", (byte) 0x04);
        verify(mCallManager).dial(eq(mPhone), eq("*100#"), any());
        verify(mCallManager).registerForMmiComplete(any(),
                eq(1), nullable(Object.class));

        Object resp = createSendUssdResponseData("response", (byte) 0x04);
        SendUssdCommandHandler.UssdResult result = createUssdResult(
                mCommandDetails, ResultCode.OK, resp);

        Message msg = mCatService.obtainMessage(CatService.MSG_ID_NOTIFY_SEND_USSD_RESULT, result);
        mCatService.handleMessage(msg);

        final String terminalResponseForOkWithResponse =
                "8103011300020282818301008D0904726573706F6E7365";
        verify(mSimulatedCommands, atLeastOnce()).sendTerminalResponse(
                eq(terminalResponseForOkWithResponse), any());
    }

    @Test
    public void testSendUssdAndReceivesUssdResponseFailed() throws Exception {
        when(mSubscriptionManager.getActiveSubscriptionInfoForSimSlotIndex(anyInt())).thenReturn(
                new SubscriptionInfo.Builder().setId(1).build());
        when(mCallManager.getPhone(anyInt())).thenReturn(mPhone);

        mCatService.sendUssd(mCommandDetails, "*100#", (byte) 0x04);

        SendUssdCommandHandler.UssdResult result = createUssdResult(
                mCommandDetails, ResultCode.USSD_RETURN_ERROR, null);

        Message msg = mCatService.obtainMessage(CatService.MSG_ID_NOTIFY_SEND_USSD_RESULT, result);
        mCatService.handleMessage(msg);

        final String terminalResponseForUssdReturnError = "810301130002028281830137";
        verify(mSimulatedCommands, atLeastOnce()).sendTerminalResponse(
                eq(terminalResponseForUssdReturnError), any());
    }

    @Test
    public void testBroadcastSetupEventList() {
        doReturn("receiver1").when(mImsResolver)
                .getConfiguredImsServicePackageName(anyInt(), eq(ImsFeature.FEATURE_MMTEL));
        String data = "D00D81030105008202818299021704";
        Message msg = mCatService.obtainMessage(CatService.MSG_ID_PROACTIVE_COMMAND,
                new AsyncResult(null, data, null));
        mCatService.handleMessage(msg);
        processAllMessages();
        waitForLastHandlerAction(mCatService);

        ArgumentCaptor<Intent> captorIntent = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, atLeastOnce()).sendBroadcastAsUser(captorIntent.capture(),
                eq(UserHandle.ALL), eq(AppInterface.STK_PERMISSION));
        assertThat(captorIntent.getAllValues().stream().map(Intent::getAction).toList())
                .contains(TelephonyManager.ACTION_STK_SETUP_EVENT_LIST);
    }

    @Test
    public void testBroadcastSetupEventListEvenThoughIncludeUnsupportedEvent() {
        doReturn("receiver1").when(mImsResolver)
                .getConfiguredImsServicePackageName(anyInt(), eq(ImsFeature.FEATURE_MMTEL));
        // event list is 02 (Call disconnected), 03 (Location status), 17 (IMS Registration)
        String data = "D00E8103010500820281829903020317";
        Message msg = mCatService.obtainMessage(CatService.MSG_ID_PROACTIVE_COMMAND,
                new AsyncResult(null, data, null));
        mCatService.handleMessage(msg);
        processAllMessages();
        waitForLastHandlerAction(mCatService);

        ArgumentCaptor<Intent> captorIntent = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, atLeastOnce()).sendBroadcastAsUser(captorIntent.capture(),
                eq(UserHandle.ALL), eq(AppInterface.STK_PERMISSION));
        assertThat(captorIntent.getAllValues().stream().map(Intent::getAction).toList())
                .contains(TelephonyManager.ACTION_STK_SETUP_EVENT_LIST);
    }

    @Test
    public void testSkipBroadcastSetupEventListIfReceiverIsNotExist() {
        doReturn(null).when(mImsResolver)
                .getConfiguredImsServicePackageName(anyInt(), eq(ImsFeature.FEATURE_MMTEL));

        String data = "D00D81030105008202818299021704";
        Message msg = mCatService.obtainMessage(CatService.MSG_ID_PROACTIVE_COMMAND,
                new AsyncResult(null, data, null));
        mCatService.handleMessage(msg);
        processAllMessages();
        waitForLastHandlerAction(mCatService);

        ArgumentCaptor<Intent> captorIntent = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, atLeastOnce()).sendBroadcastAsUser(captorIntent.capture(),
                eq(UserHandle.ALL), eq(AppInterface.STK_PERMISSION));
        assertThat(captorIntent.getAllValues().stream().map(Intent::getAction).toList())
                .doesNotContain(TelephonyManager.ACTION_STK_SETUP_EVENT_LIST);
    }

    @Test
    @EnableFlags(Flags.FLAG_SUPPORT_STK_COMMAND_USSD_AND_CALL)
    public void testHandleSendUssd_FlagOnConfigOn() throws Exception {
        // Flag ON, Config ON -> Should call sendUssd
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.config_stk_send_ussd_by_telephony, true);
        mCatService.dispose();
        mCatService = CatService.getInstance(mSimulatedCommands, mContext,
                mUiccProfile, 0, mFeatureFlags);

        when(mSubscriptionManager.getActiveSubscriptionInfoForSimSlotIndex(anyInt())).thenReturn(
                new SubscriptionInfo.Builder().setId(1).build());
        when(mCallManager.getPhone(anyInt())).thenReturn(mPhone);
        mCommandDetails.typeOfCommand = AppInterface.CommandType.SEND_USSD.value();
        mCommandDetails.commandNumber = 1;
        mCommandDetails.compRequired = true;

        TextMessage textMsg = createTextMessage();
        textMsg.text = "USSDReturn";
        CommandParams params = createSendUssdParams(mCommandDetails, textMsg, "*123#", (byte) 0x44);
        Object rilMsg = createRilMessage(CatService.MSG_ID_PROACTIVE_COMMAND, "", params,
                ResultCode.OK);

        Message msg = mCatService.obtainMessage(CatService.MSG_ID_RIL_MSG_DECODED, rilMsg);
        mCatService.handleMessage(msg);
        processAllMessages();

        // Verify that dial was called on CallManager
        verify(mCallManager, atLeastOnce()).dial(eq(mPhone), eq("*123#"), any());
    }

    @Test
    @EnableFlags(Flags.FLAG_SUPPORT_STK_COMMAND_USSD_AND_CALL)
    public void testHandleSendUssd_FlagOnConfigOff() throws Exception {
        // Flag ON, Config OFF -> Should NOT call sendUssd
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.config_stk_send_ussd_by_telephony, false);
        mCatService.dispose();
        mCatService = CatService.getInstance(mSimulatedCommands, mContext,
                mUiccProfile, 0, mFeatureFlags);

        when(mSubscriptionManager.getActiveSubscriptionInfoForSimSlotIndex(anyInt())).thenReturn(
                new SubscriptionInfo.Builder().setId(1).build());
        mCommandDetails.typeOfCommand = AppInterface.CommandType.SEND_USSD.value();
        mCommandDetails.commandNumber = 1;
        mCommandDetails.compRequired = true;

        TextMessage textMsg = createTextMessage();
        textMsg.text = "USSDReturn";
        CommandParams params = createDisplayTextParams(mCommandDetails, textMsg);
        Object rilMsg = createRilMessage(CatService.MSG_ID_PROACTIVE_COMMAND, "", params,
                ResultCode.OK);

        Message msg = mCatService.obtainMessage(CatService.MSG_ID_RIL_MSG_DECODED, rilMsg);
        mCatService.handleMessage(msg);
        processAllMessages();

        // Verify that dial was NOT called on CallManager
        verify(mCallManager, never()).dial(any(), anyString(), any());
    }

    @Test
    @DisableFlags(Flags.FLAG_SUPPORT_STK_COMMAND_USSD_AND_CALL)
    public void testHandleSendUssd_FlagOffConfigOn() throws Exception {
        // Flag OFF, Config ON -> Should NOT call sendUssd
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.config_stk_send_ussd_by_telephony, true);
        mCatService.dispose();
        mCatService = CatService.getInstance(mSimulatedCommands, mContext,
                mUiccProfile, 0, mFeatureFlags);

        when(mSubscriptionManager.getActiveSubscriptionInfoForSimSlotIndex(anyInt())).thenReturn(
                new SubscriptionInfo.Builder().setId(1).build());
        mCommandDetails.typeOfCommand = AppInterface.CommandType.SEND_USSD.value();
        mCommandDetails.commandNumber = 1;
        mCommandDetails.compRequired = true;

        TextMessage textMsg = createTextMessage();
        textMsg.text = "USSDReturn";
        CommandParams params = createDisplayTextParams(mCommandDetails, textMsg);
        Object rilMsg = createRilMessage(CatService.MSG_ID_PROACTIVE_COMMAND, "", params,
                ResultCode.OK);

        Message msg = mCatService.obtainMessage(CatService.MSG_ID_RIL_MSG_DECODED, rilMsg);
        mCatService.handleMessage(msg);
        processAllMessages();

        // Verify that dial was NOT called on CallManager
        verify(mCallManager, never()).dial(any(), anyString(), any());
    }

    @Test
    @DisableFlags(Flags.FLAG_SUPPORT_STK_COMMAND_USSD_AND_CALL)
    public void testHandleSendUssd_FlagOffConfigOff() throws Exception {
        // Flag OFF, Config OFF -> Should NOT call sendUssd
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.config_stk_send_ussd_by_telephony, false);
        mCatService.dispose();
        mCatService = CatService.getInstance(mSimulatedCommands, mContext,
                mUiccProfile, 0, mFeatureFlags);

        when(mSubscriptionManager.getActiveSubscriptionInfoForSimSlotIndex(anyInt())).thenReturn(
                new SubscriptionInfo.Builder().setId(1).build());
        mCommandDetails.typeOfCommand = AppInterface.CommandType.SEND_USSD.value();
        mCommandDetails.commandNumber = 1;
        mCommandDetails.compRequired = true;

        TextMessage textMsg = createTextMessage();
        textMsg.text = "USSDReturn";
        CommandParams params = createDisplayTextParams(mCommandDetails, textMsg);
        Object rilMsg = createRilMessage(CatService.MSG_ID_PROACTIVE_COMMAND, "", params,
                ResultCode.OK);

        Message msg = mCatService.obtainMessage(CatService.MSG_ID_RIL_MSG_DECODED, rilMsg);
        mCatService.handleMessage(msg);
        processAllMessages();

        // Verify that dial was NOT called on CallManager
        verify(mCallManager, never()).dial(any(), anyString(), any());
    }

    private Object createSendUssdResponseData(String ussdResponse, byte codingScheme) {
        try {
            Class<?> clazz = Class.forName(
                    "com.android.internal.telephony.cat.SendUssdResponseData");
            java.lang.reflect.Constructor<?> ctor = clazz.getDeclaredConstructor(
                    String.class, byte.class);
            ctor.setAccessible(true);
            return ctor.newInstance(ussdResponse, codingScheme);
        } catch (Exception e) {
            throw new RuntimeException("Failed to instantiate SendUssdResponseData", e);
        }
    }

    private SendUssdCommandHandler.UssdResult createUssdResult(
            CommandDetails cmdDet, ResultCode resultCode, Object resp) {
        try {
            Class<?> ussdResultClass = SendUssdCommandHandler.UssdResult.class;
            Class<?> responseDataClass = Class.forName(
                    "com.android.internal.telephony.cat.ResponseData");
            java.lang.reflect.Constructor<?> ctor = ussdResultClass.getDeclaredConstructor(
                    CommandDetails.class, ResultCode.class, responseDataClass);
            ctor.setAccessible(true);
            return (SendUssdCommandHandler.UssdResult) ctor.newInstance(cmdDet, resultCode, resp);
        } catch (Exception e) {
            throw new RuntimeException("Failed to instantiate UssdResult", e);
        }
    }

    @Test
    public void testSendSTKSmsTpMrHandling_Enabled_3gpp_SubmitPdu() throws Exception {
        TextMessage textMsg = createTextMessage();
        textMsg.text = "test";
        TextMessage destAddr = createTextMessage();
        destAddr.text = "12345";
        byte[] rawTpdu = new byte[] { 0x01, 0x00, 0x03 }; // SUBMIT PDU
        SendSMSParams cmdPrms = new SendSMSParams(mCommandDetails, textMsg, destAddr, null,
                rawTpdu);

        when(mProxyController.getSmsController()).thenReturn(mSmsController);
        replaceInstance(ProxyController.class, "sProxyController", null, mProxyController);

        SubscriptionManager sm = mContext.getSystemService(SubscriptionManager.class);
        SubscriptionInfo subInfo = mock(SubscriptionInfo.class);
        doReturn(1).when(subInfo).getSubscriptionId();
        doReturn(subInfo).when(sm).getActiveSubscriptionInfoForSimSlotIndex(anyInt());

        when(mFeatureFlags.stkSmsTpMrHandling()).thenReturn(true);
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.config_stk_sms_tp_mr_handling, true);
        when(mSmsDispatchersController.is3gppFormatAndSmsSubmitOrCommandPdu(any()))
                .thenReturn(true);
        SMSDispatcher mockGsmDispatcher = mock(SMSDispatcher.class);
        when(mSmsDispatchersController.getGsmDispatcher()).thenReturn(mockGsmDispatcher);
        when(mockGsmDispatcher.nextMessageRef()).thenReturn(25);

        mCatService.sendStkSms(cmdPrms);
        verify(mSmsController, Mockito.times(1)).sendRawPduForSubscriber(anyInt(),
                anyString(), anyString(), nullable(String.class), any(byte[].class), any(), any());
        assertEquals(25, cmdPrms.mRawTpdu[1]);
    }

    @Test
    public void testSelectItemNpeReproduction() throws Exception {
        // 1. Mock IconLoader (now public, so we can mock it directly)
        IconLoader mockIconLoader = mock(IconLoader.class);

        CountDownLatch iconLoaderLatch = new CountDownLatch(1);
        // Stub loadIcons to return 2 mock bitmaps
        doAnswer(invocation -> {
            int[] recordNumbers = invocation.getArgument(0);
            Message msg = invocation.getArgument(1);
            Bitmap[] bitmaps = new Bitmap[recordNumbers.length];
            for (int i = 0; i < bitmaps.length; i++) {
                bitmaps[i] = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }
            msg.obj = bitmaps;
            msg.sendToTarget();
            iconLoaderLatch.countDown();
            return null;
        }).when(mockIconLoader).loadIcons(any(), any());

        // Inject mock IconLoader
        replaceInstance(IconLoader.class, "sLoader", null, mockIconLoader);

        // Inject mock IconLoader into CommandParamsFactory
        java.lang.reflect.Field msgDecoderField =
                CatService.class.getDeclaredField("mMsgDecoder");
        msgDecoderField.setAccessible(true);
        RilMessageDecoder realMsgDecoder =
                (RilMessageDecoder) msgDecoderField.get(mCatService);

        java.lang.reflect.Field cmdParamsFactoryField =
                RilMessageDecoder.class.getDeclaredField("mCmdParamsFactory");
        cmdParamsFactoryField.setAccessible(true);
        CommandParamsFactory realCmdParamsFactory =
                (CommandParamsFactory) cmdParamsFactoryField.get(realMsgDecoder);

        replaceInstance(CommandParamsFactory.class, "mIconLoader",
                realCmdParamsFactory, mockIconLoader);

        // 2. Send malformed SELECT_ITEM APDU
        // Contains:
        // - Command Details: Select Item
        // - Device Identities: SIM to ME
        // - Alpha ID: "Menu"
        // - Item 1: Valid (ID 1, "Item1")
        // - Item 2: Malformed (Length 0)
        // - Item Icon ID List: 2 icons requested (record 1, record 2)
        String malformedApdu = "D01E81030124008202818285044D656E758F06014974656D318F009F03000102";

        Message msg = mCatService.obtainMessage(CatService.MSG_ID_PROACTIVE_COMMAND,
                new AsyncResult(null, malformedApdu, null));

        CountDownLatch broadcastLatch = new CountDownLatch(1);
        doAnswer(invocation -> {
            broadcastLatch.countDown();
            return null;
        }).when(mContext).sendBroadcastAsUser(any(), any(), any());

        // This should trigger parsing -> icon loading -> setIcon -> NPE (in buggy code)
        mCatService.handleMessage(msg);

        // Wait for RilMessageDecoder to call loadIcons and post
        // MSG_ID_LOAD_ICON_DONE to TEST thread
        assertThat(iconLoaderLatch.await(5000, TimeUnit.MILLISECONDS)).isTrue();

        processAllMessages();

        // Wait for WorkerThread to process MSG_ID_RIL_MSG_DECODED and send broadcast
        assertThat(broadcastLatch.await(5000, TimeUnit.MILLISECONDS)).isTrue();

        // Assert that the command was successfully broadcasted without NPE
        ArgumentCaptor<Intent> captorIntent = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, atLeastOnce()).sendBroadcastAsUser(captorIntent.capture(),
                eq(UserHandle.ALL), eq(AppInterface.STK_PERMISSION));

        Intent broadcastIntent = null;
        for (Intent intent : captorIntent.getAllValues()) {
            if (AppInterface.CAT_CMD_ACTION.equals(intent.getAction())) {
                broadcastIntent = intent;
                break;
            }
        }

        assertNotNull("CAT_CMD_ACTION broadcast was not sent", broadcastIntent);
        CatCmdMessage cmdMsg = (CatCmdMessage) broadcastIntent.getParcelableExtra("STK CMD");
        assertNotNull("STK CMD extra is missing", cmdMsg);
        assertNotNull("Menu is null in CatCmdMessage", cmdMsg.getMenu());

        // The empty placeholder item should be filtered out, leaving exactly 1 valid item
        assertEquals(1, cmdMsg.getMenu().items.size());
        Item item = cmdMsg.getMenu().items.get(0);
        assertNotNull("Menu item is null", item);
        assertEquals(1, item.id);
        assertEquals("Item1", item.text);
        assertNotNull("Icon is missing from item", item.icon);
    }

    @Test
    public void testSelectItemEntirelyEmptyMenu() throws Exception {
        // Send empty menu SELECT_ITEM APDU
        // Contains:
        // - Command Details: Select Item (24)
        // - Device Identities: SIM to ME
        // - Alpha ID: "Menu"
        // - Item 1: Malformed/Empty (Length 0)
        String emptyMenuApdu = "D01181030124008202818285044D656E758F00";

        Message msg = mCatService.obtainMessage(CatService.MSG_ID_PROACTIVE_COMMAND,
                new AsyncResult(null, emptyMenuApdu, null));

        CountDownLatch broadcastLatch = new CountDownLatch(1);
        doAnswer(invocation -> {
            broadcastLatch.countDown();
            return null;
        }).when(mContext).sendBroadcastAsUser(any(), any(), any());

        mCatService.handleMessage(msg);
        processAllMessages();

        // Wait for WorkerThread to process MSG_ID_RIL_MSG_DECODED and send broadcast
        assertThat(broadcastLatch.await(5000, TimeUnit.MILLISECONDS)).isTrue();

        // Assert that the command was successfully broadcasted without NPE
        ArgumentCaptor<Intent> captorIntent = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, atLeastOnce()).sendBroadcastAsUser(captorIntent.capture(),
                eq(UserHandle.ALL), eq(AppInterface.STK_PERMISSION));

        Intent broadcastIntent = null;
        for (Intent intent : captorIntent.getAllValues()) {
            if (AppInterface.CAT_CMD_ACTION.equals(intent.getAction())) {
                broadcastIntent = intent;
                break;
            }
        }

        assertNotNull("CAT_CMD_ACTION broadcast was not sent", broadcastIntent);
        CatCmdMessage cmdMsg = (CatCmdMessage) broadcastIntent.getParcelableExtra("STK CMD");
        assertNotNull("STK CMD extra is missing", cmdMsg);
        assertNotNull("Menu is null in CatCmdMessage", cmdMsg.getMenu());

        // For SELECT_ITEM, the empty placeholder should be filtered out completely,
        // leaving an empty list (not [null]) to prevent STK App crash.
        assertEquals(0, cmdMsg.getMenu().items.size());
    }

    @Test
    public void testSetUpMenuEntirelyEmptyMenu() throws Exception {
        // Send empty menu SET_UP_MENU APDU
        // Contains:
        // - Command Details: Set Up Menu (25)
        // - Device Identities: SIM to ME
        // - Alpha ID: "Menu"
        // - Item 1: Malformed/Empty (Length 0)
        String emptyMenuApdu = "D01181030125008202818285044D656E758F00";

        Message msg = mCatService.obtainMessage(CatService.MSG_ID_PROACTIVE_COMMAND,
                new AsyncResult(null, emptyMenuApdu, null));

        CountDownLatch broadcastLatch = new CountDownLatch(1);
        doAnswer(invocation -> {
            broadcastLatch.countDown();
            return null;
        }).when(mContext).sendBroadcastAsUser(any(), any(), any());

        mCatService.handleMessage(msg);
        processAllMessages();

        // Wait for WorkerThread to process MSG_ID_RIL_MSG_DECODED and send broadcast
        assertThat(broadcastLatch.await(5000, TimeUnit.MILLISECONDS)).isTrue();

        // Assert that the command was successfully broadcasted without NPE
        ArgumentCaptor<Intent> captorIntent = ArgumentCaptor.forClass(Intent.class);
        verify(mContext, atLeastOnce()).sendBroadcastAsUser(captorIntent.capture(),
                eq(UserHandle.ALL), eq(AppInterface.STK_PERMISSION));

        Intent broadcastIntent = null;
        for (Intent intent : captorIntent.getAllValues()) {
            if (AppInterface.CAT_CMD_ACTION.equals(intent.getAction())) {
                broadcastIntent = intent;
                break;
            }
        }

        assertNotNull("CAT_CMD_ACTION broadcast was not sent", broadcastIntent);
        CatCmdMessage cmdMsg = (CatCmdMessage) broadcastIntent.getParcelableExtra("STK CMD");
        assertNotNull("STK CMD extra is missing", cmdMsg);
        assertNotNull("Menu is null in CatCmdMessage", cmdMsg.getMenu());

        // For SET_UP_MENU, the empty placeholder item should be replaced with null
        // to match the AOSP 'remove menu' contract [null]
        assertEquals(1, cmdMsg.getMenu().items.size());
        assertThat(cmdMsg.getMenu().items.get(0)).isNull();
    }

    private TextMessage createTextMessage() {
        try {
            java.lang.reflect.Constructor<TextMessage> ctor =
                    TextMessage.class.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (Exception e) {
            throw new RuntimeException("Failed to instantiate TextMessage", e);
        }
    }

    private Object createRilMessage(int msgId, String rawData, Object data, ResultCode resCode) {
        try {
            Class<?> clazz = Class.forName("com.android.internal.telephony.cat.RilMessage");
            java.lang.reflect.Constructor<?> ctor =
                    clazz.getDeclaredConstructor(int.class, String.class);
            ctor.setAccessible(true);
            Object rilMsg = ctor.newInstance(msgId, rawData);

            java.lang.reflect.Field dataField = clazz.getDeclaredField("mData");
            dataField.setAccessible(true);
            dataField.set(rilMsg, data);

            java.lang.reflect.Field resCodeField = clazz.getDeclaredField("mResCode");
            resCodeField.setAccessible(true);
            resCodeField.set(rilMsg, resCode);
            return rilMsg;
        } catch (Exception e) {
            throw new RuntimeException("Failed to instantiate RilMessage", e);
        }
    }

    private CommandParams createSendUssdParams(CommandDetails cmdDet, TextMessage textMsg,
            String ussdString, byte codingScheme) {
        try {
            Class<?> clazz = Class.forName("com.android.internal.telephony.cat.SendUssdParams");
            java.lang.reflect.Constructor<?> ctor = clazz.getDeclaredConstructor(
                            CommandDetails.class, TextMessage.class, String.class, byte.class);
            ctor.setAccessible(true);
            return (CommandParams) ctor.newInstance(cmdDet, textMsg, ussdString, codingScheme);
        } catch (Exception e) {
            throw new RuntimeException("Failed to instantiate SendUssdParams", e);
        }
    }

    private CommandParams createDisplayTextParams(CommandDetails cmdDet, TextMessage textMsg) {
        try {
            Class<?> clazz = Class.forName("com.android.internal.telephony.cat.DisplayTextParams");
            java.lang.reflect.Constructor<?> ctor = clazz.getDeclaredConstructor(
                    CommandDetails.class, TextMessage.class);
            ctor.setAccessible(true);
            return (CommandParams) ctor.newInstance(cmdDet, textMsg);
        } catch (Exception e) {
            throw new RuntimeException("Failed to instantiate DisplayTextParams", e);
        }
    }
}
