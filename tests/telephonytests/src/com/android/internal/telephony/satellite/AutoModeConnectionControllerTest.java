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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.os.AsyncResult;
import android.os.Message;
import android.telephony.satellite.SatelliteManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.CommandException;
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
import java.util.function.Consumer;

/**
 * Unit tests for {@link AutoModeConnectionController}.
 * <p>
 * This test suite verifies the orchestration logic used to configure satellite modem
 * connection states. It covers different scenarios based on feature flags (NR-NTN)
 * and modem response sequences.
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
    private static final boolean EXPECTED_ENABLED = true;
    private static final boolean ENABLED_AT_MODEM = false;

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
     * Verifies that when NR-NTN is on, the orchestration waits for both configurations
     * and proceeds to enablement once both succeed.
     */
    @Test
    public void testFirstSuccessSecondSuccess_CallsSetSatelliteEnabledOnce() {
        // Step 1: Feature setup
        mockSetSatelliteEnabledForCarrier(true);

        // Step 2: Capture the asynchronous messages to control the completion sequence
        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, Collections.emptyMap(),
                mCallback);

        // Capture messages passed to the Phone instance
        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Step 3: Simulate PLMN finishing successfully first
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null, null);
        plmnMsg.sendToTarget();
        processAllMessages();

        // Verify enablement evaluation was NOT triggered yet (waiting for second config)
        verify(mPhone, never())
                .setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());

        // Step 4: Simulate NetworkInfo finishing successfully afterward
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
     * Verifies that when NR-NTN is on, if the first config succeeds, the controller
     * proceeds to enablement even if the second config subsequently fails.
     */
    @Test
    public void testFirstSuccessSecondFailure_CallsSetSatelliteEnabledOnce() {
        // Step 1: Feature setup
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, Collections.emptyMap(),
                mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Step 2: Simulate PLMN finishing successfully first
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null, null);
        plmnMsg.sendToTarget();
        processAllMessages();

        // Verify set sat enabled NOT triggered yet (waiting for second config)
        verify(mPhone, never())
                .setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());

        // Step 3: Simulate NetworkInfo finishing with failure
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
     * Verifies that when NR-NTN is on, if the first config fails, the controller
     * waits for the second. If the second succeeds, it proceeds to enablement.
     */
    @Test
    public void testFirstFailureSecondSuccess_CallsSetSatelliteEnabledOnce() {
        // Step 1: Feature setup
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, Collections.emptyMap(),
                mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Step 2: Simulate PLMN finishing with failure first
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        plmnMsg.sendToTarget();
        processAllMessages();

        // Verify set sat enabled NOT called yet (waiting for other config to potentially succeed)
        verify(mPhone, never()).setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());

        // Step 3: Simulate NetworkInfo finishing with success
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
     * Verifies that when NR-NTN is on, if both configurations fail, the controller
     * returns an error callback only once (after the final completion).
     */
    @Test
    public void testBothFailure_ReturnsErrorOnce() {
        // Step 1: Feature setup
        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, Collections.emptyMap(),
                mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Step 2: First config fails
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        plmnMsg.sendToTarget();
        processAllMessages();

        // Step 3: Second config fails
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
     * Verifies that when the final enablement step fails, the appropriate
     * error code is propagated through the callback.
     */
    @Test
    public void testSetSatelliteEnabled_Failure() {
        // Step 1: Setup
        mockSetSatellitePlmn(true);

        // Step 2: Modem setup (Enablement step fails)
        mockSetSatelliteEnabledForCarrier(false);

        // Step 3: Trigger
        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, Collections.emptyMap(),
                mCallback);
        processAllMessages();

        // Step 4: Verify generic error result
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_ERROR);
    }

    /**
     * Verifies that a synchronous exception during a modem call is caught
     * and correctly results in a MODEM_ERROR callback.
     */
    @Test
    public void testSetSatellitePlmn_ThrowsSynchronousException() {
        // Step 1: Trigger exception on synchronous call
        doThrow(new RuntimeException("Test Exception")).when(mPhone)
                .setSatellitePlmn(anyInt(), any(), any(), any());

        // Step 2: Trigger
        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, Collections.emptyMap(),
                mCallback);
        processAllMessages();

        // Step 3: Verify caught and returned error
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
        // Step 1: Feature setup
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, Collections.emptyMap(),
                mCallback);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Step 2: Simulate PLMN finishing successfully first
        Message plmnMsg = plmnMsgCaptor.getValue();
        AsyncResult.forMessage(plmnMsg, null, null);
        plmnMsg.sendToTarget();
        processAllMessages();

        // Verify set sat enabled NOT triggered yet (waiting for second config)
        verify(mPhone, never())
                .setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());

        // Step 3: Simulate NetworkInfo finishing with NOT_SUPPORTED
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
        replaceInstance(PhoneFactory.class, "sPhones", null,
                new com.android.internal.telephony.Phone[2]);

        mAutoModeConnectionController.setupSatelliteConnection(
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, EXPECTED_ENABLED, Collections.emptyMap(),
                mCallback);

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
        assertFalse(
                mAutoModeConnectionController.hasSatelliteAttachEnabledStatusForSubId(SUB_ID));

        // Update
        invokePrivateMethod(mAutoModeConnectionController,
                "updateSatelliteAttachEnabledStatusForSubId",
                new Class[]{int.class, boolean.class}, new Object[]{SUB_ID, true});

        // Check again
        assertTrue(
                mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID));
        assertTrue(
                mAutoModeConnectionController.hasSatelliteAttachEnabledStatusForSubId(SUB_ID));

        // Update to false
        invokePrivateMethod(mAutoModeConnectionController,
                "updateSatelliteAttachEnabledStatusForSubId",
                new Class[]{int.class, boolean.class}, new Object[]{SUB_ID, false});
        assertFalse(
                mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID));
        assertTrue(
                mAutoModeConnectionController.hasSatelliteAttachEnabledStatusForSubId(SUB_ID));

        // Remove
        invokePrivateMethod(mAutoModeConnectionController,
                "removeSatelliteAttachEnabledStatusForSubId",
                new Class[]{int.class}, new Object[]{SUB_ID});
        assertFalse(
                mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID));
        assertFalse(
                mAutoModeConnectionController.hasSatelliteAttachEnabledStatusForSubId(SUB_ID));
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
                SUB_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST, false, Collections.emptyMap(),
                mCallback);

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
}
