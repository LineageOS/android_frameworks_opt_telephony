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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.hardware.radio.network.NetworkInfo;
import android.hardware.radio.network.PrioritizedNetworkScanRequest;
import android.hardware.radio.network.SatelliteNetworkInfo;
import android.hardware.radio.network.SatelliteTechnology;
import android.os.AsyncResult;
import android.os.Looper;
import android.os.Message;
import android.telephony.AccessNetworkConstants;
import android.telephony.SubscriptionManager;
import android.telephony.satellite.SatelliteManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.CommandException;
import com.android.internal.telephony.Phone;
import com.android.internal.telephony.PhoneFactory;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.uicc.IccRecords;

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

    private static final int SUB_ID_0 = 0;
    private static final int SUB_ID_1 = 1;
    private static final String SATELLITE_PLMN_1 = "12345";
    private static final String SATELLITE_PLMN_2 = "67890";
    private static final String SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT = "11111";
    private static final String TERRESTRIAL_PLMN = "99999";
    private static final int EVENT_GET_SATELLITE_ENABLED_DONE = 1;
    private static final List<String> ALL_PLMN_LIST = List.of(SATELLITE_PLMN_1, SATELLITE_PLMN_2,
            SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT);
    private static final List<String> ALLOWED_PLMN_LIST = List.of(SATELLITE_PLMN_1,
            SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT);
    private static final Map<String, List<Integer>> SUPPORTED_TECH_MAP = Map.of(
            SATELLITE_PLMN_1, List.of(SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN),
            SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT,
            List.of(SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN));
    private static final boolean EXPECTED_ENABLED = true;
    private static final boolean EXPECTED_DISABLED = false;
    private static final boolean IS_PRIORITIZED = true;
    private static final boolean NOT_PRIORITIZED = false;
    private static final int SEARCH_INTERVAL_MS = 10000;
    private static final int VALID_DURATION_SEC = 300;

    private AutoCloseable mOpenMocks;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mOpenMocks = MockitoAnnotations.openMocks(this);

        // --- Arrange Infrastructure ---
        // Reset the singleton instance to ensure a clean state for each test
        replaceInstance(AutoModeConnectionController.class, "sInstance", null, null);

        // Map sub IDs to phone IDs (matching parent defaults for mPhone/mPhone2)
        doReturn(0).when(mSubscriptionManagerService).getPhoneId(SUB_ID_0);
        doReturn(1).when(mSubscriptionManagerService).getPhoneId(SUB_ID_1);

        // Setup phone instance identification
        when(mPhone.getSubId()).thenReturn(SUB_ID_0);
        when(mPhone2.getSubId()).thenReturn(SUB_ID_1);
        doReturn(mSimRecords).when(mPhone).getIccRecords();

        // Mock Sim Fplmn Management enabled by default for tests that rely on it
        when(mSatelliteController.isSatelliteNetworkAttachControlledWithFplmn(anyInt()))
                .thenReturn(true);

        // Default setup for satellite technology lookup using parent field
        when(mSatelliteController.getSupportedSatelliteTechnologies(anyInt(), any()))
                .thenReturn(Collections.singletonList(SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN));

        // --- Act (Initialize) ---
        AutoModeConnectionController.make(Looper.myLooper());
        mAutoModeConnectionController = AutoModeConnectionController.getInstance();
        processAllMessages();

        // --- Assert (Initial State Noise Cleanup) ---
        // Clear initialization noise to ensure tests start with a clean invocation count
        clearInvocations(mPhone, mPhone2, mSimRecords);
    }

    @After
    public void tearDown() throws Exception {
        super.tearDown();
        if (mOpenMocks != null) {
            mOpenMocks.close();
        }

        // Properly restore singletons to prevent cross-class pollution
        try {
            restoreInstances();
        } catch (Exception e) {
            // Ignore if already restored
        }
        mAutoModeConnectionController = null;
    }

    // --- SECTION: Satellite Connection Orchestration ---

    /**
     * Verifies that the orchestration waits for both configurations and proceeds to enablement once
     * both succeed.
     */
    @Test
    public void testFirstSuccessSecondSuccess_CallsSetSatelliteEnabledOnce() {
        // Feature setup
        mockSetSatelliteEnabledForCarrier(true);

        // Capture the asynchronous messages to control the completion sequence
        ArgumentCaptor<Message> plmnMsgCaptor = ArgumentCaptor.forClass(Message.class);
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);

        // Capture messages passed to the Phone instance
        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Simulate PLMN finishing successfully first
        completeMessage(plmnMsgCaptor.getValue(), null, null);
        processAllMessages();

        // Verify enablement evaluation was NOT triggered yet (waiting for second config)
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 0);

        // Simulate NetworkInfo finishing successfully afterward
        completeMessage(networkInfoMsgCaptor.getValue(), null, null);
        processAllMessages();

        // Verify set sat enabled was called once after both configs returned
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);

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

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Simulate PLMN finishing successfully first
        completeMessage(plmnMsgCaptor.getValue(), null, null);
        processAllMessages();

        // Verify set sat enabled NOT triggered yet (waiting for second config)
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 0);

        // Simulate NetworkInfo finishing with failure
        completeMessage(networkInfoMsgCaptor.getValue(), null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        processAllMessages();

        // Verify orchestration state: success is maintained because one component succeeded
        // and enablement is triggered after both have completed
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);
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

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Simulate PLMN finishing with failure first
        completeMessage(plmnMsgCaptor.getValue(), null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        processAllMessages();

        // Verify set sat enabled NOT called yet (waiting for other config to potentially succeed)
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 0);

        // Simulate NetworkInfo finishing with success
        completeMessage(networkInfoMsgCaptor.getValue(), null, null);
        processAllMessages();

        // Verify set sat enabled called once now after second call succeeded
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);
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

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), plmnMsgCaptor.capture());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // First config fails
        completeMessage(plmnMsgCaptor.getValue(), null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        processAllMessages();

        // Second config fails
        completeMessage(networkInfoMsgCaptor.getValue(), null,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        processAllMessages();

        // Verify orchestration results: error returned once, enablement never called
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 0);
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
        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify generic error result
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_ERROR);

        // Verify that because cache was missing, we triggered a refresh
        verifyFinalStatusSync(mPhone, 1);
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
                new Object[]{SUB_ID_0, EXPECTED_ENABLED});

        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(false);
        clearInvocations(mPhone);

        // Trigger a request to change state to 'false'
        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify cache still contains the old value 'true'
        assertTrue(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID_0));

        // Verify that we triggered a refresh
        verifyFinalStatusSync(mPhone, 1);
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
        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify caught and returned error
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_MODEM_ERROR);
    }

    /**
     * Verifies the internal status tracking logic used by AutoModeConnectionController. Ensures
     * enablement state is successfully cached, updated, queried, and removed.
     */
    @Test
    public void testStatusTrackingMethods() {
        // Initially should be false/not have
        assertFalse(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID_0));

        // Update
        invokePrivateMethod(
                mAutoModeConnectionController,
                "updateSatelliteAttachEnabledStatusForSubId",
                new Class[]{int.class, boolean.class},
                new Object[]{SUB_ID_0, EXPECTED_ENABLED});

        // Check again
        assertTrue(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID_0));

        // Update to false
        invokePrivateMethod(
                mAutoModeConnectionController,
                "updateSatelliteAttachEnabledStatusForSubId",
                new Class[]{int.class, boolean.class},
                new Object[]{SUB_ID_0, EXPECTED_DISABLED});
        assertFalse(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID_0));
    }

    // --- SECTION: Controller Initialization ---

    /**
     * Verifies that when the controller is initialized, it prepopulates the enablement cache by
     * requesting the current state from the modem for all available phones.
     */
    @Test
    public void testInitialization_prepopulatesEnablementCache() throws Exception {
        // --- Arrange ---
        // Force a re-initialization with multiple phones
        replaceInstance(AutoModeConnectionController.class, "sInstance", null, null);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[]{mPhone, mPhone2});

        // Setup modem responses for initial status requests
        mockIsSatelliteEnabledForCarrier(EXPECTED_ENABLED, null, mPhone);
        mockIsSatelliteEnabledForCarrier(EXPECTED_DISABLED, null, mPhone2);

        // --- Act ---
        clearInvocations(mPhone);
        AutoModeConnectionController.make(Looper.myLooper());
        mAutoModeConnectionController = AutoModeConnectionController.getInstance();
        processAllMessages();

        // --- Assert ---
        verifyFinalStatusSync(mPhone, 1);
        verifyFinalStatusSync(mPhone2, 1);

        assertTrue(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID_0));
        assertFalse(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID_1));
    }

    /**
     * Verifies that when a synchronous exception occurs during prioritized scan dispatch, the
     * controller reports SATELLITE_RESULT_PRIORITIZED_SCAN_FAILED.
     */
    @Test
    public void testSetPrioritizedNetworkScan_ThrowsSynchronousException_ReportsScanFailed() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);

        // Throw exception when trying to enable prioritized scan
        doThrow(new RuntimeException("Test Exception"))
                .when(mPhone)
                .enablePrioritizedNetworkScan(anyInt(), any(), any());

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, IS_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify that even though scan dispatch failed with exception, callback reports scan
        // failure
        verify(mCallback, times(1))
                .accept(SatelliteController.SATELLITE_RESULT_PRIORITIZED_SCAN_FAILED);
    }

    /**
     * Verifies that every successful orchestration triggers a status refresh via
     * CMD_GET_SATELLITE_ENABLED_FOR_CARRIER.
     */
    @Test
    public void testOrchestrationCompletion_TriggersStatusRefresh() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);
        clearInvocations(mPhone);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify that after enablement, we call isSatelliteEnabledForCarrier to refresh state
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that if the modem returns an error during a state refresh, the cache remains
     * unchanged.
     */
    @Test
    public void testCacheRefresh_ModemError_DoesNotUpdateCache() {
        // Pre-populate cache with 'true'
        invokePrivateMethod(
                mAutoModeConnectionController,
                "updateSatelliteAttachEnabledStatusForSubId",
                new Class[]{int.class, boolean.class},
                new Object[]{SUB_ID_0, EXPECTED_ENABLED});

        Message msg = mAutoModeConnectionController.obtainMessage(EVENT_GET_SATELLITE_ENABLED_DONE);
        msg.obj = SUB_ID_0; // userObj
        completeMessage(msg, EXPECTED_DISABLED,
                new CommandException(CommandException.Error.GENERIC_FAILURE));
        processAllMessages();

        // Verify cache still reflects the old value 'true' and wasn't overwritten by 'false' result
        assertTrue(mAutoModeConnectionController.isSatelliteEnabledForCarrierAtModem(SUB_ID_0));
    }

    /**
     * Verifies that if the modem returns a null result during a state refresh, the controller
     * handles it gracefully without crashing.
     */
    @Test
    public void testCacheRefresh_NullResult_DoesNotCrash() {
        Message msg = mAutoModeConnectionController.obtainMessage(EVENT_GET_SATELLITE_ENABLED_DONE);
        msg.obj = SUB_ID_0; // userObj
        completeMessage(msg, null, null);
        processAllMessages();
    }

    /**
     * Verifies that for older modems that do not support setSatelliteNetworkInfo, if
     * setSatelliteNetworkInfo returns SATELLITE_RESULT_REQUEST_NOT_SUPPORTED but setSatellitePlmn
     * succeeds, the orchestration still proceeds.
     */
    @Test
    public void testSetupSatelliteConnection_OldModem_SimFplmnManagementWorks() {
        // Feature setup
        mockSetSatelliteEnabledForCarrier(true);

        // We only care about capturing NetworkInfo to simulate its specific error
        ArgumentCaptor<Message> networkInfoMsgCaptor = ArgumentCaptor.forClass(Message.class);

        // Pre-mock PLMN to succeed automatically
        mockAsyncResult(3, null, null, mPhone).setSatellitePlmn(anyInt(), any(), any(), any());

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);

        // Capture and verify NetworkInfo was dispatched
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), any(), networkInfoMsgCaptor.capture());

        // Simulate NetworkInfo finishing with NOT_SUPPORTED
        completeMessage(networkInfoMsgCaptor.getValue(), null,
                new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED));
        processAllMessages();

        // Verify orchestration state: success is maintained because one component (PLMN) succeeded
        // and enablement is triggered after both have completed
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verify(mCallback, never()).accept(eq(SatelliteManager.SATELLITE_RESULT_MODEM_ERROR));
    }

    /**
     * Verifies that if satellite network attach controlled with FPLMN is disabled in config, the
     * controller returns REQUEST_NOT_SUPPORTED when the modem enablement fails.
     */
    @Test
    public void testSetupSatelliteConnection_SimFplmnManagementDisabled_ReturnsError() {
        // Disable fallback in config
        when(mSatelliteController.isSatelliteNetworkAttachControlledWithFplmn(anyInt()))
                .thenReturn(false);

        mockSetSatellitePlmn(true);
        // Enablement returns NOT_SUPPORTED
        mockSetSatelliteEnabledForCarrier(
                new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED));

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify fallback was NOT triggered
        verify(mSimRecords, never()).getForbiddenPlmns(any());
        // Verify that we still refreshed the status to keep cache in sync
        verifyFinalStatusSync(mPhone, 1);
        // Verify terminal error
        verify(mCallback).accept(SatelliteManager.SATELLITE_RESULT_REQUEST_NOT_SUPPORTED);
    }

    /**
     * Verifies that if getting the Phone instance fails (returns null), the orchestration
     * correctly returns an INVALID_TELEPHONY_STATE error.
     */
    @Test
    public void testSetupSatelliteConnection_PhoneNull() throws Exception {
        replaceInstance(PhoneFactory.class, "sPhone", null, null);
        replaceInstance(PhoneFactory.class, "sPhones", null, new Phone[2]);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);

        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_INVALID_TELEPHONY_STATE);
    }

    /**
     * Verifies the disable orchestration path.
     * Ensures that when disabling the connection, the NetworkInfo object sent to the modem
     * clears out all allowed PLMNs to prevent unintended connections before disabling.
     */
    @Test
    public void testSetupSatelliteConnection_DisablePath() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<SatelliteNetworkInfo> networkInfoCaptor =
                ArgumentCaptor.forClass(SatelliteNetworkInfo.class);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_DISABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), any());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), networkInfoCaptor.capture(), any());

        // Verify the NetworkInfo passed to modem has empty allowed list on disable path
        SatelliteNetworkInfo capturedInfo =
                networkInfoCaptor.getValue();
        assertEquals(0, capturedInfo.allowedPlmns.length);

        verifySatelliteEnabledInvocation(EXPECTED_DISABLED, 1);
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifyFinalStatusSync(mPhone, 1);
    }

    @Test
    public void testSetupSatelliteConnection_NetworkInfoMapping() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<SatelliteNetworkInfo> networkInfoCaptor =
                ArgumentCaptor.forClass(SatelliteNetworkInfo.class);

        Map<String, List<Integer>> supportedTechMap =
                Map.of(
                        SATELLITE_PLMN_1,
                        List.of(
                                SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN,
                                SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN));

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, supportedTechMap);
        processAllMessages();

        verify(mPhone).setSatellitePlmn(anyInt(), any(), any(), any());
        verify(mPhone).setSatelliteNetworkInfo(anyInt(), networkInfoCaptor.capture(), any());

        SatelliteNetworkInfo capturedInfo =
                networkInfoCaptor.getValue();

        assertEquals(2, capturedInfo.allowedPlmns.length);

        boolean hasNrNtn = false;
        boolean hasNbIot = false;
        for (NetworkInfo info : capturedInfo.allowedPlmns) {
            assertEquals(SATELLITE_PLMN_1, info.plmn);
            if (info.satelliteTechnology
                    == SatelliteTechnology.SAT_TECH_3GPP_NTN) {
                hasNrNtn = true;
                assertEquals(AccessNetworkConstants.AccessNetworkType.NGRAN,
                        info.accessNetwork);
                assertFalse(info.hasSamePriorityAsTn);
            } else if (info.satelliteTechnology
                    == SatelliteTechnology.SAT_TECH_NB_IOT_NTN) {
                hasNbIot = true;
                assertEquals(AccessNetworkConstants.AccessNetworkType.EUTRAN,
                        info.accessNetwork);
                assertFalse(info.hasSamePriorityAsTn);
            }
        }
        assertTrue(hasNrNtn);
        assertTrue(hasNbIot);

        assertEquals(1, capturedInfo.disallowedPlmns.length);
        assertEquals(SATELLITE_PLMN_2, capturedInfo.disallowedPlmns[0].plmn);
        assertFalse(capturedInfo.disallowedPlmns[0].hasSamePriorityAsTn);

        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);
        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifyFinalStatusSync(mPhone, 1);
    }

    // --- SECTION: Prioritized Network Scanning ---

    /**
     * Verifies that when isPrioritized is true and satellite enablement succeeds, the controller
     * triggers enablePrioritizedNetworkScan.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedEnable_CallsEnableScan() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);
        mockEnablePrioritizedNetworkScan(true);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, IS_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify set sat enabled was called
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);

        // Verify prioritized scan was enabled
        verify(mPhone).enablePrioritizedNetworkScan(anyInt(), any(), any());

        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that when isPrioritized is true and disabling satellite,
     * the controller triggers disablePrioritizedNetworkScan.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedDisable_CallsDisableScan() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);
        mockDisablePrioritizedNetworkScan(true);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_DISABLED, IS_PRIORITIZED, Collections.emptyMap());
        processAllMessages();

        // Complete enablement
        verifySatelliteEnabledInvocation(EXPECTED_DISABLED, 1);

        // Verify prioritized scan was disabled
        verify(mPhone).disablePrioritizedNetworkScan(anyInt(), any());

        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifyFinalStatusSync(mPhone, 1);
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

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_DISABLED, IS_PRIORITIZED, Collections.emptyMap());
        processAllMessages();

        // Verify prioritized scan was disabled
        verify(mPhone).disablePrioritizedNetworkScan(anyInt(), any());

        // Verify overall failure as scan cleanup failed
        verify(mCallback, times(1))
                .accept(SatelliteController.SATELLITE_RESULT_PRIORITIZED_SCAN_FAILED);
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that when enablePrioritizedNetworkScan fails, the controller reports
     * SATELLITE_RESULT_PRIORITIZED_SCAN_FAILED.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedEnable_ScanFailure_ReportsScanFailed() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);
        mockEnablePrioritizedNetworkScan(false);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, IS_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify set sat enabled was called
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);

        // Verify prioritized scan was enabled
        verify(mPhone).enablePrioritizedNetworkScan(anyInt(), any(), any());

        // Verify prioritized scan failure
        verify(mCallback, times(1))
                .accept(SatelliteController.SATELLITE_RESULT_PRIORITIZED_SCAN_FAILED);
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that when isPrioritized is true but there are no allowed network infos,
     * the controller skips enablePrioritizedNetworkScan and completes successfully.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedEnable_NoNetworkInfo_SkipsScan() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);

        // Call with an empty allowed list to trigger the skip logic
        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, Collections.emptyList(),
                EXPECTED_ENABLED, IS_PRIORITIZED, Collections.emptyMap());
        processAllMessages();

        // Verify set sat enabled was called
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);

        // Verify prioritized scan was SKIPPED (never called)
        verify(mPhone, never()).enablePrioritizedNetworkScan(anyInt(), any(), any());

        // Verify overall success
        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that when an invalid subId is provided, the orchestration
     * correctly returns SATELLITE_RESULT_NO_VALID_SATELLITE_SUBSCRIPTION.
     */
    @Test
    public void testSetupSatelliteConnection_InvalidSubId() {
        // --- Act ---
        triggerOrchestration(
                SubscriptionManager.INVALID_SUBSCRIPTION_ID, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);

        // --- Assert ---
        verify(mCallback, times(1))
                .accept(SatelliteManager.SATELLITE_RESULT_NO_VALID_SATELLITE_SUBSCRIPTION);
        verify(mPhone, never()).setSatellitePlmn(anyInt(), any(), any(), any());
    }

    /**
     * Verifies that when a prioritized network scan is requested, the scan request fields (search
     * interval and valid duration) are correctly passed to the modem.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedEnable_VerifiesScanRequestFields() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);
        mockEnablePrioritizedNetworkScan(true);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, IS_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        ArgumentCaptor<PrioritizedNetworkScanRequest> scanRequestCaptor =
                ArgumentCaptor.forClass(PrioritizedNetworkScanRequest.class);

        // Verify prioritized scan was enabled with correct fields
        verify(mPhone).enablePrioritizedNetworkScan(anyInt(), scanRequestCaptor.capture(), any());

        PrioritizedNetworkScanRequest capturedRequest =
                scanRequestCaptor.getValue();
        assertEquals(SEARCH_INTERVAL_MS, capturedRequest.searchIntervalMs);
        assertEquals(VALID_DURATION_SEC, capturedRequest.validDurationSec);
    }

    /**
     * Verifies that if the modem enablement fails, the controller does not attempt to trigger a
     * prioritized network scan, even if one was requested.
     */
    @Test
    public void testSetupSatelliteConnection_PrioritizedEnable_EnablementFailure_NoScan() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(false); // Enablement fails

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, IS_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify set sat enabled was called and failed
        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);

        // Verify prioritized scan was NEVER called because enablement failed
        verify(mPhone, never()).enablePrioritizedNetworkScan(anyInt(), any(), any());

        // Verify that the callback reflects the enablement error (generic error in our mock)
        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_ERROR);
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that when an allowed PLMN is missing from the technology map, it is handled
     * gracefully (it should be omitted from the allowed network info list in HAL).
     */
    @Test
    public void testSetupSatelliteConnection_AllowedPlmnMissingFromTechMap() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<SatelliteNetworkInfo> networkInfoCaptor =
                ArgumentCaptor.forClass(SatelliteNetworkInfo.class);

        // Call with a PLMN that is allowed but NOT in the tech map
        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, List.of(TERRESTRIAL_PLMN),
                EXPECTED_ENABLED, NOT_PRIORITIZED, Collections.emptyMap());
        processAllMessages();

        verify(mPhone).setSatelliteNetworkInfo(anyInt(), networkInfoCaptor.capture(), any());

        // The unknown PLMN should result in 0 allowed entries because no techs were mapped
        assertEquals(0, networkInfoCaptor.getValue().allowedPlmns.length);

        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);
        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that a synchronous exception during the dispatch of setSatelliteNetworkInfo is
     * caught and correctly results in a MODEM_ERROR callback.
     */
    @Test
    public void testSetupSatelliteConnection_SetSatelliteNetworkInfo_ThrowsException() {
        // First dispatch (PLMN) succeeds, but second (NetworkInfo) throws
        mockAsyncResult(3, null, null, mPhone).setSatellitePlmn(anyInt(), any(), any(), any());

        doThrow(new RuntimeException("Test Exception"))
                .when(mPhone)
                .setSatelliteNetworkInfo(anyInt(), any(), any());

        // Trigger
        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify caught and returned error
        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_MODEM_ERROR);
    }

    /**
     * Verifies that Direct-to-Cell (DTC) technologies are correctly mapped to SAT_TECH_DTC and
     * their corresponding access network types.
     */
    @Test
    public void testSetupSatelliteConnection_DtcMapping() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(true);

        ArgumentCaptor<SatelliteNetworkInfo> networkInfoCaptor = ArgumentCaptor.forClass(
                SatelliteNetworkInfo.class);

        Map<String, List<Integer>> supportedTechMap = Map.of(
                SATELLITE_PLMN_1,
                List.of(SatelliteManager.NT_RADIO_TECHNOLOGY_LTE_DTC,
                        SatelliteManager.NT_RADIO_TECHNOLOGY_NR_DTC));

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, supportedTechMap);
        processAllMessages();

        verify(mPhone).setSatelliteNetworkInfo(anyInt(), networkInfoCaptor.capture(), any());
        SatelliteNetworkInfo capturedInfo = networkInfoCaptor.getValue();

        assertEquals(2, capturedInfo.allowedPlmns.length);
        boolean hasLteDtc = false;
        boolean hasNrDtc = false;

        for (NetworkInfo info : capturedInfo.allowedPlmns) {
            assertEquals(SATELLITE_PLMN_1, info.plmn);
            assertEquals(SatelliteTechnology.SAT_TECH_DTC, info.satelliteTechnology);
            if (info.accessNetwork == AccessNetworkConstants.AccessNetworkType.EUTRAN) {
                hasLteDtc = true;
            } else if (info.accessNetwork == AccessNetworkConstants.AccessNetworkType.NGRAN) {
                hasNrDtc = true;
            }
            assertFalse(info.hasSamePriorityAsTn);
        }
        assertTrue("LTE DTC mapping failed", hasLteDtc);
        assertTrue("NR DTC mapping failed", hasNrDtc);

        verifySatelliteEnabledInvocation(EXPECTED_ENABLED, 1);
        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that when EVENT_GET_FORBIDDEN_PLMNS_DONE returns an exception, the controller
     * reports REQUEST_NOT_SUPPORTED.
     */
    @Test
    public void testUpdateSatellitePlmnsOnSim_GetForbiddenPlmns_Failure() {
        mockSetSatellitePlmn(true);
        // Enablement returns NOT_SUPPORTED to trigger SIM FPLMN management
        mockSetSatelliteEnabledForCarrier(
                new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED));

        // Mock FPLMN retrieval failure
        mockGetForbiddenPlmns(null, new RuntimeException("Modem error"));

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        verify(mCallback).accept(SatelliteManager.SATELLITE_RESULT_REQUEST_NOT_SUPPORTED);
    }

    // --- SECTION: SIM-Based Satellite PLMN Management ---

    /**
     * Verifies that when setSatelliteEnabledForCarrier returns NOT_SUPPORTED during enablement, the
     * controller triggers the FPLMN management flow and removes the satellite PLMN from the SIM's
     * forbidden list.
     */
    @Test
    public void testUpdateSatellitePlmnsOnSim_Enable_Success() {
        mockSetSatellitePlmn(true);

        // Enablement returns NOT_SUPPORTED
        mockSetSatelliteEnabledForCarrier(
                new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED));

        // Mock SIM has satellite PLMN and a terrestrial PLMN forbidden
        String[] originalFplmns =
                new String[]{SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT, TERRESTRIAL_PLMN};
        mockGetForbiddenPlmns(originalFplmns, null);

        // Mock FPLMN write
        mockSetForbiddenPlmns(null);

        // Trigger
        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify FPLMN retrieval was called
        verify(mSimRecords).getForbiddenPlmns(any(Message.class));

        // Verify FPLMN write was called with updated list (SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT
        // removed)
        ArgumentCaptor<List<String>> fplmnCaptor = ArgumentCaptor.forClass(List.class);
        verify(mSimRecords).setForbiddenPlmns(any(Message.class), fplmnCaptor.capture());
        List<String> updatedFplmns = fplmnCaptor.getValue();
        assertEquals(1, updatedFplmns.size());
        assertTrue(updatedFplmns.contains(TERRESTRIAL_PLMN));
        assertFalse(updatedFplmns.contains(SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT));

        // Verify final success callback
        verify(mCallback, times(1)).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that during enablement, if the satellite PLMN is already NOT in the forbidden list,
     * the controller skips the SIM write and completes successfully.
     */
    @Test
    public void testUpdateSatellitePlmnsOnSim_Enable_Unchanged_SkipsSimWrite() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(
                new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED));

        // SIM forbidden list doesn't contain SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT
        mockGetForbiddenPlmns(new String[]{TERRESTRIAL_PLMN}, null);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_ENABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Should skip write and return success
        verify(mSimRecords, never()).setForbiddenPlmns(any(), any());
        verify(mCallback).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that when setSatelliteEnabledForCarrier returns NOT_SUPPORTED during disablement,
     * the controller triggers the FPLMN management flow and adds the satellite PLMN to the SIM's
     * forbidden list.
     */
    @Test
    public void testUpdateSatellitePlmnsOnSim_Disable_Success() {
        mockSetSatellitePlmn(true);
        // Enablement returns NOT_SUPPORTED
        mockSetSatelliteEnabledForCarrier(
                new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED));

        // Mock SIM only has terrestrial PLMN forbidden
        mockGetForbiddenPlmns(new String[]{TERRESTRIAL_PLMN}, null);

        // Mock FPLMN write success
        mockSetForbiddenPlmns(null);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_DISABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify SIM was updated with satellite PLMN added
        ArgumentCaptor<List<String>> updatedFplmnCaptor = ArgumentCaptor.forClass(List.class);
        verify(mSimRecords).setForbiddenPlmns(any(), updatedFplmnCaptor.capture());
        List<String> result = updatedFplmnCaptor.getValue();
        assertEquals(2, result.size());
        assertTrue(result.contains(SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT));
        assertTrue(result.contains(TERRESTRIAL_PLMN));

        verify(mCallback).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifyFinalStatusSync(mPhone, 1);
    }

    /**
     * Verifies that during disablement, even if the satellite PLMN is already in the forbidden
     * list, the controller still proceeds with the SIM write.
     */
    @Test
    public void testUpdateSatellitePlmnsOnSim_Disable_Unchanged_ProceedsWithSimWrite() {
        mockSetSatellitePlmn(true);
        mockSetSatelliteEnabledForCarrier(
                new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED));

        // SIM already has SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT forbidden
        mockGetForbiddenPlmns(
                new String[]{SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT, TERRESTRIAL_PLMN}, null);

        // Mock SIM write success
        mockSetForbiddenPlmns(null);

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_DISABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Should still call write during disablement
        verify(mSimRecords).setForbiddenPlmns(any(), any());
        verify(mCallback).accept(SatelliteManager.SATELLITE_RESULT_SUCCESS);
    }

    /**
     * Verifies that when SIM records are missing or not of the expected type, the satellite PLMN
     * management fails gracefully.
     */
    @Test
    public void testUpdateSatellitePlmnsOnSim_NoSimRecords() {
        mockSetSatellitePlmn(true);
        // Enablement returns NOT_SUPPORTED to trigger FPLMN management
        mockSetSatelliteEnabledForCarrier(
                new CommandException(CommandException.Error.REQUEST_NOT_SUPPORTED));

        // Phone returns something that is NOT SIMRecords
        doReturn(mock(IccRecords.class)).when(mPhone).getIccRecords();

        // --- Act ---
        triggerOrchestration(
                SUB_ID_0, ALL_PLMN_LIST, ALLOWED_PLMN_LIST,
                EXPECTED_DISABLED, NOT_PRIORITIZED, SUPPORTED_TECH_MAP);
        processAllMessages();

        // Verify it returns REQUEST_NOT_SUPPORTED as terminal error
        verify(mCallback).accept(SatelliteManager.SATELLITE_RESULT_REQUEST_NOT_SUPPORTED);
    }

    // --- SECTION: Orchestration Helpers ---

    /** Helper to trigger a satellite connection orchestration with specific parameters. */
    private void triggerOrchestration(
            int subId,
            List<String> allPlmns,
            List<String> allowedPlmns,
            boolean isEnabled,
            boolean isPrioritized,
            Map<String, List<Integer>> techMap) {
        mAutoModeConnectionController.setupSatelliteConnection(
                subId, allPlmns, allowedPlmns, isEnabled, isPrioritized,
                SEARCH_INTERVAL_MS, VALID_DURATION_SEC, techMap,
                SATELLITE_PLMN_FOR_SIM_FPLMN_MANAGEMENT, mCallback);
    }

    // --- SECTION: Mocking Helpers ---

    /**
     * Mocks the Phone.setSatellitePlmn call to simulate a modem response.
     *
     * @param success True to simulate a successful PLMN configuration; false for failure.
     */
    private void mockSetSatellitePlmn(boolean success) {
        mockSetSatellitePlmn(
                success ? null : new CommandException(CommandException.Error.GENERIC_FAILURE),
                mPhone);
    }

    /**
     * Mocks the setSatellitePlmn and setSatelliteNetworkInfo calls for a specific phone.
     *
     * @param exception The exception to simulate, if any.
     * @param phone     The phone instance to mock.
     */
    private void mockSetSatellitePlmn(Throwable exception, Phone phone) {
        mockAsyncResult(3, null, exception, phone).setSatellitePlmn(anyInt(), any(), any(), any());
        mockAsyncResult(2, null, exception, phone).setSatelliteNetworkInfo(anyInt(), any(), any());
    }

    /**
     * Mocks the Phone.setSatelliteEnabledForCarrier call to simulate a modem response.
     *
     * @param success True to simulate successful enablement; false for failure.
     */
    private void mockSetSatelliteEnabledForCarrier(boolean success) {
        mockSetSatelliteEnabledForCarrier(
                success ? null : new CommandException(CommandException.Error.GENERIC_FAILURE),
                mPhone);
    }

    /**
     * Mocks the Phone.setSatelliteEnabledForCarrier call with a specific exception.
     *
     * @param exception The exception to simulate.
     */
    private void mockSetSatelliteEnabledForCarrier(Throwable exception) {
        mockSetSatelliteEnabledForCarrier(exception, mPhone);
    }

    /**
     * Mocks the Phone.setSatelliteEnabledForCarrier call for a specific phone and exception.
     *
     * @param exception The exception to simulate.
     * @param phone     The phone instance to mock.
     */
    private void mockSetSatelliteEnabledForCarrier(Throwable exception, Phone phone) {
        mockAsyncResult(2, null, exception, phone)
                .setSatelliteEnabledForCarrier(anyInt(), anyBoolean(), any());
    }

    /**
     * Mocks the Phone.isSatelliteEnabledForCarrier call.
     *
     * @param result    The result object.
     * @param exception The exception to simulate, if any.
     * @param phone     The phone instance to mock.
     */
    private void mockIsSatelliteEnabledForCarrier(Object result, Throwable exception, Phone phone) {
        mockAsyncResult(1, result, exception, phone).isSatelliteEnabledForCarrier(anyInt(), any());
    }

    /**
     * Mocks the SIM record FPLMN retrieval.
     *
     * @param fplmns    The list of FPLMNs to return.
     * @param exception The exception to simulate, if any.
     */
    private void mockGetForbiddenPlmns(String[] fplmns, Throwable exception) {
        mockAsyncResult(0, fplmns, exception, mSimRecords).getForbiddenPlmns(any(Message.class));
    }

    /**
     * Mocks the SIM record FPLMN update.
     *
     * @param exception The exception to simulate, if any.
     */
    private void mockSetForbiddenPlmns(Throwable exception) {
        mockAsyncResult(0, null, exception, mSimRecords)
                .setForbiddenPlmns(any(Message.class), any());
    }

    /**
     * Mocks the Phone.enablePrioritizedNetworkScan call to simulate a modem response.
     *
     * @param success True to simulate successful scan enablement; false for failure.
     */
    private void mockEnablePrioritizedNetworkScan(boolean success) {
        mockAsyncResult(2, null,
                success ? null : new CommandException(CommandException.Error.GENERIC_FAILURE),
                mPhone
        ).enablePrioritizedNetworkScan(anyInt(), any(), any());
    }

    /**
     * Mocks the Phone.disablePrioritizedNetworkScan call to simulate a modem response.
     *
     * @param success True to simulate successful scan disablement; false for failure.
     */
    private void mockDisablePrioritizedNetworkScan(boolean success) {
        mockAsyncResult(1, null,
                success ? null : new CommandException(CommandException.Error.GENERIC_FAILURE),
                mPhone
        ).disablePrioritizedNetworkScan(anyInt(), any());
    }

    /**
     * Completes a Message with an AsyncResult.
     *
     * @param msg       The message to complete.
     * @param result    The result object.
     * @param exception The exception, if any.
     */
    private void completeMessage(Message msg, Object result, Throwable exception) {
        AsyncResult.forMessage(msg, result, exception);
        msg.sendToTarget();
    }

    /**
     * Reusable helper to mock an asynchronous method call that returns via a Message.
     *
     * <p>This method handles the standard modem interaction pattern: 1. Capture the Message
     * argument at {@code messageIndex}. 2. Wrap the {@code result} or {@code exception} in an
     * AsyncResult. 3. Send the Message back to its target.
     *
     * @param messageIndex The 0-based index of the Message argument in the mocked method.
     * @param result       The object to be placed in AsyncResult.result.
     * @param exception    The exception to be placed in AsyncResult.exception.
     * @param mock         The mock object on which the method is called.
     * @return The Mockito 'when' stubbing object.
     */
    private <T> T mockAsyncResult(
            int messageIndex,
            Object result,
            Throwable exception,
            T mock
    ) {
        return doAnswer(invocation -> {
            Message msg = invocation.getArgument(messageIndex);
            AsyncResult.forMessage(msg, result, exception);
            msg.sendToTarget();
            return null;
        }).when(mock);
    }

    // --- SECTION: Verification Helpers ---

    /**
     * Verifies the setSatelliteEnabledForCarrier invocation.
     *
     * @param expectedState The expected enablement state.
     * @param times         The expected number of invocations.
     */
    private void verifySatelliteEnabledInvocation(boolean expectedState, int times) {
        verify(mPhone, times(times))
                .setSatelliteEnabledForCarrier(anyInt(), eq(expectedState), any());
    }

    /**
     * Verifies that the modem state is refreshed for the given phone.
     *
     * @param phone The phone instance to verify.
     * @param times The expected number of invocations.
     */
    private void verifyFinalStatusSync(Phone phone, int times) {
        verify(phone, times(times)).isSatelliteEnabledForCarrier(anyInt(), any());
    }

    // --- SECTION: Utility Helpers ---

    /**
     * Invokes a private method using reflection.
     *
     * <p>This utility is used to test internal Handler messages and state transitions that are not
     * exposed via public APIs.
     *
     * @param instance       The object instance.
     * @param methodName     The name of the method to invoke.
     * @param parameterTypes The types of the method parameters.
     * @param parameters     The values to pass to the method.
     */
    private void invokePrivateMethod(
            Object instance, String methodName, Class[] parameterTypes, Object[] parameters) {
        try {
            Method method = instance.getClass().getDeclaredMethod(methodName, parameterTypes);
            method.setAccessible(true);
            method.invoke(instance, parameters);
        } catch (Exception e) {
            fail("Failed to invoke private method " + methodName + ": " + e);
        }
    }
}
