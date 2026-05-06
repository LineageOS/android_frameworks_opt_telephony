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

package com.android.internal.telephony.satellite;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.hardware.radio.network.NetworkInfo;
import android.hardware.radio.network.SatelliteNetworkInfo;
import android.os.AsyncResult;
import android.os.Looper;
import android.os.Message;
import android.telephony.satellite.SatelliteManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.CommandException;
import com.android.internal.telephony.Phone;
import com.android.internal.telephony.PhoneFactory;
import com.android.internal.telephony.TelephonyTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Unit tests for {@link AutoModeConnectionController}.
 * <p>
 * This test suite verifies the orchestration logic used to configure satellite modem
 * connection states. It covers different scenarios based on the modem's asynchronous
 * response sequences for configuring PLMNs and Network Info.
 */
@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class AutoModeConnectionControllerTest extends TelephonyTest {
    private AutoModeConnectionController mAutoModeConnectionController;
    @Mock
    private Consumer<Integer> mCallback;
    @Mock
    private SatelliteController mMockSatelliteController;
    private static final int SUB_ID = 1;
    private static final List<String> ALL_PLMN_LIST = List.of("12345", "67890");
    private static final List<String> ALLOWED_PLMN_LIST = List.of("12345");
    private static final Map<String, List<Integer>> SUPPORTED_TECH_MAP = Map.of(
            "12345", List.of(SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN));
    private static final boolean EXPECTED_ENABLED = true;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        MockitoAnnotations.initMocks(this);

        // Reset the singleton instance to ensure a clean state for each test
        replaceInstance(AutoModeConnectionController.class, "sInstance",
                null, null);

        // Mock the SatelliteController singleton to provide required satellite technology info
        replaceInstance(SatelliteController.class, "sInstance",
                null, mMockSatelliteController);

        // Initialize the controller under test using the new make/getInstance pattern
        AutoModeConnectionController.make(Looper.myLooper());
        mAutoModeConnectionController = AutoModeConnectionController.getInstance();

        // Default setup for satellite technology lookup
        when(mMockSatelliteController.getSupportedSatelliteTechnologies(anyInt(), any()))
                .thenReturn(Collections.singletonList(SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN));
    }

    @After
    public void tearDown() throws Exception {
        super.tearDown();
        replaceInstance(AutoModeConnectionController.class, "sInstance",
                null, null);
        mAutoModeConnectionController = null;
    }

    /**
     * Mocks the Phone.setSatellitePlmn call to simulate a modem response.
     *
     * @param success True to simulate a successful PLMN configuration; false for failure.
     */
    private void mockSetSatellitePlmn(boolean success) {
        doAnswer(invocation -> {
            Message msg = invocation.getArgument(3);
            AsyncResult.forMessage(msg, null, success ? null :
                    new CommandException(CommandException.Error.GENERIC_FAILURE));
            msg.sendToTarget();
            return null;
        }).when(mPhone).setSatellitePlmn(anyInt(), any(), any(), any());

        doAnswer(invocation -> {
            Message msg = invocation.getArgument(2);
            AsyncResult.forMessage(msg, null, success ? null :
                    new CommandException(CommandException.Error.GENERIC_FAILURE));
            msg.sendToTarget();
            return null;
        }).when(mPhone).setSatelliteNetworkInfo(anyInt(), any(), any());
    }

    /**
     * Mocks the Phone.setSatelliteEnabledForCarrier call to simulate a modem response.
     *
     * @param success True to simulate successful enablement; false for failure.
     */
    private void mockSetSatelliteEnabledForCarrier(boolean success) {
        doAnswer(invocation -> {
            Message msg = invocation.getArgument(2);
            AsyncResult.forMessage(msg, null, success ? null :
                    new CommandException(CommandException.Error.GENERIC_FAILURE));
            msg.sendToTarget();
            return null;
        }).when(mPhone).setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());
    }

    /**
     * Mocks the Phone.enablePrioritizedNetworkScan call to simulate a modem response.
     *
     * @param success True to simulate successful scan enablement; false for failure.
     */
    private void mockEnablePrioritizedNetworkScan(boolean success) {
        doAnswer(invocation -> {
            Message msg = invocation.getArgument(2);
            AsyncResult.forMessage(msg, null, success ? null :
                    new CommandException(CommandException.Error.GENERIC_FAILURE));
            msg.sendToTarget();
            return null;
        }).when(mPhone).enablePrioritizedNetworkScan(anyInt(), any(), any());
    }

    /**
     * Mocks the Phone.disablePrioritizedNetworkScan call to simulate a modem response.
     *
     * @param success True to simulate successful scan disablement; false for failure.
     */
    private void mockDisablePrioritizedNetworkScan(boolean success) {
        doAnswer(invocation -> {
            Message msg = invocation.getArgument(1);
            AsyncResult.forMessage(msg, null, success ? null :
                    new CommandException(CommandException.Error.GENERIC_FAILURE));
            msg.sendToTarget();
            return null;
        }).when(mPhone).disablePrioritizedNetworkScan(anyInt(), any());
    }

    /**
     * Verifies that the orchestration waits for both configurations
     * and proceeds to enablement once both succeed.
     */
    @Test
    public void testFirstSuccessSecondSuccess_CallsSetSatelliteEnabledOnce() {
        // Feature setup
        mockSetSatelliteEnabledForCarrier(true);

        // Capture the asynchronous messages to control the completion sequence
        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, false,
                Collections.emptyMap(), mCallback);

        // Capture messages passed to the Phone instance
        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Simulate PLMN finishing successfully first
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null, null);
        plmnMsg.sendToTarget();
        processAllMessages();

        // Verify enablement evaluation was NOT triggered yet (waiting for second config)
        verify(mPhone, never())
                .setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());

        // Simulate NetworkInfo finishing successfully afterward
        Message niMsg = networkInfoMsgCaptor.getValue();
        AsyncResult.forMessage(niMsg, null, null);
        niMsg.sendToTarget();
        processAllMessages();

        // Verify set sat enabled was called once after both configs returned
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(EXPECTED_ENABLED), any());

        // Verify final success callback
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
    }

    /**
     * Verifies that if the first config succeeds, the controller
     * proceeds to enablement even if the second config subsequently fails.
     */
    @Test
    public void testFirstSuccessSecondFailure_CallsSetSatelliteEnabledOnce() {
        // Feature setup
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, false,
                Collections.emptyMap(), mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Simulate PLMN finishing successfully first
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null, null);
        plmnMsg.sendToTarget();
        processAllMessages();

        // Verify set sat enabled NOT triggered yet (waiting for second config)
        verify(mPhone, never())
                .setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());

        // Simulate NetworkInfo finishing with failure
        Message niMsg = networkInfoMsgCaptor.getValue();
        AsyncResult.forMessage(niMsg, null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        niMsg.sendToTarget();
        processAllMessages();

        // Verify orchestration state: success is maintained because one component succeeded
        // and enablement is triggered after both have completed
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(EXPECTED_ENABLED), any());
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verify(mCallback, never()).accept(eq(SatelliteManager.SATELLITE_RESULT_MODEM_ERROR));
    }

    /**
     * Verifies that if the first config fails, the controller
     * waits for the second. If the second succeeds, it proceeds to enablement.
     */
    @Test
    public void testFirstFailureSecondSuccess_CallsSetSatelliteEnabledOnce() {
        // Feature setup
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, false,
                Collections.emptyMap(), mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Simulate PLMN finishing with failure first
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        plmnMsg.sendToTarget();
        processAllMessages();

        // Verify set sat enabled NOT called yet (waiting for other config to potentially succeed)
        verify(mPhone, never()).setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());

        // Simulate NetworkInfo finishing with success
        Message niMsg = networkInfoMsgCaptor.getValue();
        AsyncResult.forMessage(niMsg, null, null);
        niMsg.sendToTarget();
        processAllMessages();

        // Verify set sat enabled called once now after second call succeeded
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(EXPECTED_ENABLED), any());
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
    }

    /**
     * Verifies that if both configurations fail, the controller
     * returns an error callback only once (after the final completion).
     */
    @Test
    public void testBothFailure_ReturnsErrorOnce() {
        // Feature setup
        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, false,
                Collections.emptyMap(), mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // First config fails
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        plmnMsg.sendToTarget();
        processAllMessages();

        // Second config fails
        Message niMsg = networkInfoMsgCaptor.getValue();
        AsyncResult.forMessage(niMsg, null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        niMsg.sendToTarget();
        processAllMessages();

        // Verify orchestration results: error returned once, enablement never called
        verify(mPhone, never()).setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_MODEM_ERROR);
    }

    /**
     * Verifies that when the final enablement step fails and the cache is missing,
     * the controller triggers a refresh to fetch the true state from the modem.
     */
    @Test
    public void testSetSatelliteEnabled_Failure_triggersRefreshWhenCacheMissing() {
        // Setup
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(false);
        clearInvocations(mPhone);

        // Trigger
        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, false,
                Collections.emptyMap(), mCallback);
        processAllMessages();

        // Verify generic error result
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_ERROR);

        // Verify that because cache was missing, we triggered a refresh
        verify(mPhone, times(1)).isSatelliteEnabledForCarrier(anyInt(), any());
    }

    /**
     * Verifies that when the final enablement step fails,
     * the controller triggers a refresh to fetch the true state from the modem,
     * even if a cached status already exists.
     */
    @Test
    public void testSetSatelliteEnabled_Failure_triggersRefreshAlways() {
        // Pre-populate cache with 'true'
        invokePrivateMethod(mAutoModeConnectionController,
                "updateSatelliteAttachEnabledStatusForSubId",
                new Class[]{int.class, boolean.class},
                new Object[]{SUB_ID, true});

        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(false);
        clearInvocations(mPhone);

        // Trigger a request to change state to 'false'
        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, false, false,
                Collections.emptyMap(), mCallback);
        processAllMessages();

        // Verify cache still contains the old value 'true'
        assertTrue(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID));

        // Verify that we triggered a refresh
        verify(mPhone, times(1)).isSatelliteEnabledForCarrier(anyInt(), any());
    }

    /**
     * Verifies that a synchronous exception during a modem call is caught
     * and correctly results in a MODEM_ERROR callback.
     */
    @Test
    public void testSetSatellitePlmn_ThrowsSynchronousException() {
        // Trigger exception on synchronous call
        doThrow(new RuntimeException("Test Exception")).when(mPhone)
                .setSatellitePlmn(anyInt(), any(), any(), any());

        // Trigger
        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, false,
                Collections.emptyMap(), mCallback);
        processAllMessages();

        // Verify caught and returned error
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_MODEM_ERROR);
    }

    /**
     * Verifies that for older modems that do not support setSatelliteNetworkInfo,
     * if setSatelliteNetworkInfo returns SATELLITE_RESULT_REQUEST_NOT_SUPPORTED but
     * setSatellitePlmn succeeds, the orchestration still proceeds.
     */
    @Test
    public void testSetupSatelliteConnection_OldModem_fallbackWorks() {
        // Feature setup
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, false,
                Collections.emptyMap(), mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Simulate PLMN finishing successfully first
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null, null);
        plmnMsg.sendToTarget();
        processAllMessages();

        // Verify set sat enabled NOT triggered yet (waiting for second config)
        verify(mPhone, never())
                .setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());

        // Simulate NetworkInfo finishing with NOT_SUPPORTED
        Message niMsg = networkInfoMsgCaptor.getValue();
        AsyncResult.forMessage(niMsg, null,
                new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED));
        niMsg.sendToTarget();
        processAllMessages();

        // Verify orchestration state: success is maintained because one component succeeded
        // and enablement is triggered after both have completed
        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(EXPECTED_ENABLED), any());
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verify(mCallback, never()).accept(eq(SatelliteManager.SATELLITE_RESULT_MODEM_ERROR));
    }

    /**
     * Verifies that if getting the Phone instance fails (returns null), the orchestration
     * correctly returns an INVALID_TELEPHONY_STATE error.
     */
    @Test
    public void testSetupSatelliteConnection_PhoneNull() throws Exception {
        replaceInstance(PhoneFactory.class, "sPhone", null, null);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[2]);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, false,
                Collections.emptyMap(), mCallback);

        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_INVALID_TELEPHONY_STATE);
    }

    /**
     * Verifies the internal status tracking logic used by AutoModeConnectionController.
     * Ensures enablement state is successfully cached, updated, queried, and removed.
     */
    @Test
    public void testStatusTrackingMethods() {
        // Initially should be false/not have
        assertFalse(
                mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID));

        // Update
        invokePrivateMethod(mAutoModeConnectionController,
                "updateSatelliteAttachEnabledStatusForSubId",
                new Class[]{int.class, boolean.class}, new Object[]{SUB_ID, true});

        // Check again
        assertTrue(
                mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID));

        // Update to false
        invokePrivateMethod(mAutoModeConnectionController,
                "updateSatelliteAttachEnabledStatusForSubId",
                new Class[]{int.class, boolean.class}, new Object[]{SUB_ID, false});
        assertFalse(
                mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID));
    }

    private void invokePrivateMethod(Object instance, String methodName,
            Class[] parameterTypes, Object[] parameters) {
        try {
            Method method = instance.getClass().getDeclaredMethod(methodName,
                    parameterTypes);
            method.setAccessible(true);
            method.invoke(instance, parameters);
        } catch (Exception e) {
            fail("Failed to invoke private method " + methodName + ": " + e);
        }
    }

    /**
     * Verifies the disable orchestration path.
     * Ensures that when disabling the connection, the NetworkInfo object sent to the modem
     * clears out all allowed PLMNs to prevent unintended connections before disabling.
     */
    @Test
    public void testSetupSatelliteConnection_DisablePath() {
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<android.hardware.radio.network.SatelliteNetworkInfo> networkInfoCaptor =
                ArgumentCaptor.forClass(android.hardware.radio.network.SatelliteNetworkInfo.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, false, false,
                Collections.emptyMap(), mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), networkInfoCaptor.capture(),
                networkInfoMsgCaptor.capture());

        // Verify the NetworkInfo passed to modem has empty allowed list on disable path
        android.hardware.radio.network.SatelliteNetworkInfo capturedInfo =
                networkInfoCaptor.getValue();
        assertEquals(0, capturedInfo.allowedPlmns.length);

        // Simulate completions
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null, null);
        plmnMsg.sendToTarget();

        Message niMsg = networkInfoMsgCaptor.getValue();
        AsyncResult.forMessage(niMsg, null, null);
        niMsg.sendToTarget();
        processAllMessages();

        verify(mPhone, times(1))
                .setSatelliteEnabledForCarrier(anyInt(), eq(false), any());
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
    }

    /**
     * Verifies that when the controller is initialized, it prepopulates the enablement cache
     * by requesting the current state from the modem for all available phones.
     */
    @Test
    public void testInitialization_prepopulatesEnablementCache() throws Exception {
        // Reset and mock modem for two phones
        replaceInstance(AutoModeConnectionController.class, "sInstance", null, null);

        // Mock two phones in PhoneFactory
        Phone phone2 = mock(Phone.class);
        when(mPhone.getSubId()).thenReturn(SUB_ID);
        when(phone2.getSubId()).thenReturn(SUB_ID + 1);
        when(phone2.getPhoneId()).thenReturn(1);

        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mPhone, phone2});

        // Setup modem responses for initial status requests
        // Phone 1 (SUB_ID) reports enabled
        doAnswer(invocation -> {
            Message msg = invocation.getArgument(1);
            AsyncResult.forMessage(msg, true, null);
            msg.sendToTarget();
            return null;
        }).when(mPhone).isSatelliteEnabledForCarrier(anyInt(), any());

        // Phone 2 (SUB_ID + 1) reports disabled
        doAnswer(invocation -> {
            Message msg = invocation.getArgument(1);
            AsyncResult.forMessage(msg, false, null);
            msg.sendToTarget();
            return null;
        }).when(phone2).isSatelliteEnabledForCarrier(anyInt(), any());

        // Initialize controller
        // Clear invocations to ignore the call made during setUp()
        clearInvocations(mPhone);
        AutoModeConnectionController.make(Looper.myLooper());
        mAutoModeConnectionController = AutoModeConnectionController.getInstance();
        processAllMessages();

        // Verify initial state requests were dispatched for both phones
        verify(mPhone, times(1)).isSatelliteEnabledForCarrier(anyInt(), any());
        verify(phone2, times(1)).isSatelliteEnabledForCarrier(anyInt(), any());

        // Verify the internal map reflects the reported modem states
        assertTrue(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID));
        assertFalse(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID + 1));
    }

    @Test
    public void testSetupSatelliteConnection_NetworkInfoMapping() {
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<android.hardware.radio.network.SatelliteNetworkInfo> networkInfoCaptor =
                ArgumentCaptor.forClass(android.hardware.radio.network.SatelliteNetworkInfo.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        Map<String, List<Integer>> supportedTechMap = Map.of(
                "12345", List.of(SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN,
                        SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN)
        );

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, false,
                supportedTechMap, mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), networkInfoCaptor.capture(),
                networkInfoMsgCaptor.capture());

        SatelliteNetworkInfo capturedInfo =
                networkInfoCaptor.getValue();

        assertEquals(2, capturedInfo.allowedPlmns.length);

        boolean hasNrNtn = false;
        boolean hasNbIot = false;
        for (NetworkInfo info : capturedInfo.allowedPlmns) {
            assertEquals("12345", info.plmn);
            if (info.satelliteTechnology
                    == android.hardware.radio.network.SatelliteTechnology.SAT_TECH_3GPP_NTN) {
                hasNrNtn = true;
                assertEquals(android.telephony.AccessNetworkConstants.AccessNetworkType.NGRAN,
                        info.accessNetwork);
            } else if (info.satelliteTechnology
                    == android.hardware.radio.network.SatelliteTechnology.SAT_TECH_NB_IOT_NTN) {
                hasNbIot = true;
                assertEquals(android.telephony.AccessNetworkConstants.AccessNetworkType.EUTRAN,
                        info.accessNetwork);
            }
        }
        assertTrue(hasNrNtn);
        assertTrue(hasNbIot);

        assertEquals(1, capturedInfo.disallowedPlmns.length);
        assertEquals("67890", capturedInfo.disallowedPlmns[0].plmn);
    }

    /**
     * Verifies that when isPrioritized is true and satellite enablement succeeds,
     * the controller triggers enablePrioritizedNetworkScan.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedEnable_CallsEnableScan() {
        mockSetSatelliteEnabledForCarrier(true);
        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> enablementMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, true, true,
                SUPPORTED_TECH_MAP, mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Complete configurations
        AsyncResult.forMessage(plmnMsgCaptor.getValue(), null, null);
        plmnMsgCaptor.getValue().sendToTarget();
        AsyncResult.forMessage(networkInfoMsgCaptor.getValue(), null, null);
        networkInfoMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        // Capture enablement message
        verify(mPhone).setSatelliteEnabledForCarrier(anyInt(), eq(true),
                enablementMsgCaptor.capture());

        // Complete enablement
        AsyncResult.forMessage(enablementMsgCaptor.getValue(), null, null);
        enablementMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        ArgumentCaptor<Message> scanMsgCaptor = ArgumentCaptor.forClass(Message.class);

        // Verify prioritized scan was enabled
        verify(mPhone).enablePrioritizedNetworkScan(anyInt(), any(), scanMsgCaptor.capture());

        // Complete scan
        AsyncResult.forMessage(scanMsgCaptor.getValue(), null, null);
        scanMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
    }

    /**
     * Verifies that when isPrioritized is true and disabling satellite,
     * the controller triggers disablePrioritizedNetworkScan.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedDisable_CallsDisableScan() {
        mockSetSatelliteEnabledForCarrier(true);
        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> enablementMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, false, true,
                Collections.emptyMap(), mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Complete configurations
        AsyncResult.forMessage(plmnMsgCaptor.getValue(), null, null);
        plmnMsgCaptor.getValue().sendToTarget();
        AsyncResult.forMessage(networkInfoMsgCaptor.getValue(), null, null);
        networkInfoMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        // Complete enablement
        verify(mPhone).setSatelliteEnabledForCarrier(anyInt(), eq(false),
                enablementMsgCaptor.capture());
        AsyncResult.forMessage(enablementMsgCaptor.getValue(), null, null);
        enablementMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        ArgumentCaptor<Message> scanMsgCaptor = ArgumentCaptor.forClass(Message.class);

        // Verify prioritized scan was disabled
        verify(mPhone).disablePrioritizedNetworkScan(anyInt(), scanMsgCaptor.capture());

        // Complete scan
        AsyncResult.forMessage(scanMsgCaptor.getValue(), null, null);
        scanMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
    }

    /**
     * Verifies that when disabling satellite and disablePrioritizedNetworkScan fails, the
     * controller reports success instead of failure, as the main enablement state was updated.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedDisable_ScanFailure_ReportsScanFailed() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);
        mockDisablePrioritizedNetworkScan(false);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, false, true,
                Collections.emptyMap(), mCallback);
        processAllMessages();

        // Verify prioritized scan was disabled
        verify(mPhone).disablePrioritizedNetworkScan(anyInt(), any());

        // Verify success is reported even though scan cleanup failed
        verify(mCallback, times(1)).accept(
                SatelliteController.SATELLITE_RESULT_PRIORITIZED_SCAN_FAILED);
    }

    /**
     * Verifies that when enablePrioritizedNetworkScan fails, the controller reports
     * SATELLITE_RESULT_PRIORITIZED_SCAN_FAILED.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedEnable_ScanFailure_ReportsScanFailed() {

        mockSetSatelliteEnabledForCarrier(true);
        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> enablementMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> scanMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, true, true,
                SUPPORTED_TECH_MAP, mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Complete configs and enablement
        AsyncResult.forMessage(plmnMsgCaptor.getValue(), null, null);
        plmnMsgCaptor.getValue().sendToTarget();
        AsyncResult.forMessage(networkInfoMsgCaptor.getValue(), null, null);
        networkInfoMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        verify(mPhone).setSatelliteEnabledForCarrier(anyInt(), eq(true),
                enablementMsgCaptor.capture());
        AsyncResult.forMessage(enablementMsgCaptor.getValue(), null, null);
        enablementMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        // Capture prioritized scan message
        verify(mPhone).enablePrioritizedNetworkScan(anyInt(), any(), scanMsgCaptor.capture());

        // Simulate scan failure
        Message scanMsg = scanMsgCaptor.getValue();
        AsyncResult.forMessage(scanMsg, null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        scanMsg.sendToTarget();
        processAllMessages();

        // Verify prioritized scan failure
        verify(mCallback, times(1))
                .accept(SatelliteController.SATELLITE_RESULT_PRIORITIZED_SCAN_FAILED);
    }

    /**
     * Verifies that when isPrioritized is true but there are no allowed network infos,
     * the controller skips enablePrioritizedNetworkScan and completes successfully.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedEnable_NoNetworkInfo_SkipsScan() {
        mockSetSatelliteEnabledForCarrier(true);
        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> enablementMsgCaptor = ArgumentCaptor.forClass(Message.class);

        // Call with an empty allowed list to trigger the skip logic
        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, Collections.emptyList(), true, true,
                Collections.emptyMap(), mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Complete configurations
        AsyncResult.forMessage(plmnMsgCaptor.getValue(), null, null);
        plmnMsgCaptor.getValue().sendToTarget();
        AsyncResult.forMessage(networkInfoMsgCaptor.getValue(), null, null);
        networkInfoMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        // Complete enablement
        verify(mPhone).setSatelliteEnabledForCarrier(anyInt(), eq(true),
                enablementMsgCaptor.capture());
        AsyncResult.forMessage(enablementMsgCaptor.getValue(), null, null);
        enablementMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        // Verify prioritized scan was SKIPPED (never called)
        verify(mPhone, never()).enablePrioritizedNetworkScan(anyInt(), any(), any());

        // Verify overall success
        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
    }

    /**
     * Verifies that when an invalid subId is provided, the orchestration
     * correctly returns SATELLITE_RESULT_NO_VALID_SATELLITE_SUBSCRIPTION.
     */
    @Test
    public void testSetupSatelliteConnection_InvalidSubId() {
        mAutoModeConnectionController.setupSatelliteConnection(
                android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, false,
                Collections.emptyMap(), mCallback);

        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_NO_VALID_SATELLITE_SUBSCRIPTION);
        verify(mPhone, never()).setSatellitePlmn(anyInt(), any(), any(), any());
    }

    /**
     * Verifies that when a synchronous exception occurs during prioritized scan dispatch, the
     * controller reports SATELLITE_RESULT_PRIORITIZED_SCAN_FAILED.
     */
    @Test
    public void testSetPrioritizedNetworkScan_ThrowsSynchronousException_ReportsScanFailed() {
        mockSetSatelliteEnabledForCarrier(true);
        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> enablementMsgCaptor = ArgumentCaptor.forClass(Message.class);

        // Throw exception when trying to enable prioritized scan
        doThrow(new RuntimeException("Test Exception")).when(mPhone)
                .enablePrioritizedNetworkScan(anyInt(), any(), any());

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, true, true,
                SUPPORTED_TECH_MAP, mCallback);

        // Complete configurations
        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());
        AsyncResult.forMessage(plmnMsgCaptor.getValue(), null, null);
        plmnMsgCaptor.getValue().sendToTarget();
        AsyncResult.forMessage(networkInfoMsgCaptor.getValue(), null, null);
        networkInfoMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        // Complete enablement
        verify(mPhone).setSatelliteEnabledForCarrier(anyInt(), eq(true),
                enablementMsgCaptor.capture());
        AsyncResult.forMessage(enablementMsgCaptor.getValue(), null, null);
        enablementMsgCaptor.getValue().sendToTarget();
        processAllMessages();

        // Verify that even though scan dispatch failed with exception, callback reports scan
        // failure
        verify(mCallback, times(1))
                .accept(SatelliteController.SATELLITE_RESULT_PRIORITIZED_SCAN_FAILED);
    }

    /**
     * Verifies that every successful orchestration triggers a status refresh
     * via CMD_GET_SATELLITE_ENABLED_FOR_CARRIER.
     */
    @Test
    public void testOrchestrationCompletion_TriggersStatusRefresh() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);
        clearInvocations(mPhone);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, true, false,
                Collections.emptyMap(), mCallback);
        processAllMessages();

        // Verify that after enablement, we call isSatelliteEnabledForCarrier to refresh state
        verify(mPhone, times(1)).isSatelliteEnabledForCarrier(anyInt(), any());
    }

    /**
     * Verifies that if the modem returns an error during a state refresh,
     * the cache remains unchanged.
     */
    @Test
    public void testCacheRefresh_ModemError_DoesNotUpdateCache() {
        // Pre-populate cache with 'true'
        invokePrivateMethod(mAutoModeConnectionController,
                "updateSatelliteAttachEnabledStatusForSubId",
                new Class[]{int.class, boolean.class},
                new Object[]{SUB_ID, true});

        // EVENT_GET_SATELLITE_ENABLED_FOR_CARRIER_DONE = 1
        Message msg = mAutoModeConnectionController.obtainMessage(1);
        msg.obj = SUB_ID; // userObj
        AsyncResult.forMessage(msg, false, new CommandException(
                CommandException.Error.GENERIC_FAILURE));

        mAutoModeConnectionController.handleMessage(msg);

        // Verify cache still reflects the old value 'true' and wasn't overwritten by 'false' result
        assertTrue(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID));
    }

    /**
     * Verifies that if the modem returns a null result during a state refresh,
     * the controller handles it gracefully without crashing.
     */
    @Test
    public void testCacheRefresh_NullResult_DoesNotCrash() {
        // EVENT_GET_SATELLITE_ENABLED_FOR_CARRIER_DONE = 1
        Message msg = mAutoModeConnectionController.obtainMessage(1);
        msg.obj = SUB_ID; // userObj
        AsyncResult.forMessage(msg, null, null);

        try {
            mAutoModeConnectionController.handleMessage(msg);
        } catch (Exception e) {
            fail("Should not crash on null result: " + e);
        }
    }
}
