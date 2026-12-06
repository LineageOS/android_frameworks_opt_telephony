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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Resources;
import android.os.AsyncResult;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.RemoteException;
import android.telephony.satellite.AntennaPosition;
import android.telephony.satellite.NtnSignalStrength;
import android.telephony.satellite.SatelliteCapabilities;
import android.telephony.satellite.SatelliteDatagram;
import android.telephony.satellite.SatelliteManager;
import android.telephony.satellite.SatelliteManager.SatelliteException;
import android.telephony.IIntegerConsumer;
import android.telephony.satellite.stub.ISatellite;
import android.telephony.satellite.stub.ISatelliteCapabilitiesConsumer;
import android.telephony.satellite.stub.ISatelliteListener;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;
import android.util.Pair;

import com.android.internal.R;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.flags.FeatureFlags;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class SatelliteModemInterfaceTest extends TelephonyTest {
    private static final String TAG = "SatelliteModemInterfaceTest";
    private static final String TEST_SATELLITE_PACKAGE =
            "com.android.internal.telephony.satellite";

    @Mock private SatelliteController mMockSatelliteController;
    @Mock private FeatureFlags mMockFeatureFlags;
    @Mock private ISatellite mMockSatelliteService;
    @Mock private IBinder mMockBinder;
    @Mock private Resources mResources;

    private SatelliteModemInterface mSatelliteModemInterface;
    private ISatelliteListener mSatelliteListener;

    @FunctionalInterface
    private interface ThrowingConsumer<T> {
        void accept(T t) throws Exception;
    }

    @FunctionalInterface
    private interface ThrowingConsumer2<T1, T2> {
        void accept(T1 t1, T2 t2) throws Exception;
    }

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        MockitoAnnotations.initMocks(this);
        replaceInstance(SatelliteModemInterface.class, "sInstance", null, null);

        when(mContext.getResources()).thenReturn(mResources);
        when(mResources.getString(R.string.config_satellite_service_package))
                .thenReturn(TEST_SATELLITE_PACKAGE);
        doReturn(true).when(mContext).bindService(any(), anyInt(), any(), any());
        when(mMockSatelliteController.isDemoModeEnabled()).thenReturn(false);

        replaceInstance(SatelliteController.class, "sInstance", null, mMockSatelliteController);
        mSatelliteModemInterface = SatelliteModemInterface.make(
                mContext, mMockSatelliteController, mTestableLooper.getLooper(),
                mMockFeatureFlags);
        mSatelliteModemInterface.initialize();
        processAllMessages();
    }

    @After
    public void tearDown() throws Exception {
        mSatelliteModemInterface = null;
        replaceInstance(SatelliteModemInterface.class, "sInstance", null, null);
        super.tearDown();
    }

    private ServiceConnection setUpActiveBinding() throws Exception {
        ArgumentCaptor<ServiceConnection> serviceConnectionCaptor =
                ArgumentCaptor.forClass(ServiceConnection.class);
        ArgumentCaptor<ISatelliteListener> listenerCaptor =
                ArgumentCaptor.forClass(ISatelliteListener.class);

        verify(mContext).bindService(
                any(Intent.class),
                eq(Context.BIND_AUTO_CREATE),
                any(Executor.class),
                serviceConnectionCaptor.capture());

        ServiceConnection serviceConnection = serviceConnectionCaptor.getValue();
        assertNotNull(serviceConnection);

        when(mMockBinder.queryLocalInterface(anyString())).thenReturn(mMockSatelliteService);
        ComponentName componentName = new ComponentName(
                TEST_SATELLITE_PACKAGE, "SatelliteService");
        serviceConnection.onServiceConnected(componentName, mMockBinder);
        processAllMessages();

        verify(mMockSatelliteService).setSatelliteListener(listenerCaptor.capture());
        mSatelliteListener = listenerCaptor.getValue();
        assertNotNull(mSatelliteListener);

        return serviceConnection;
    }

    @Test
    public void testInitializeTriggersBindService() throws Exception {
        replaceInstance(SatelliteModemInterface.class, "sInstance", null, null);
        Mockito.clearInvocations(mContext);

        SatelliteModemInterface modemInterface = SatelliteModemInterface.make(
                mContext, mMockSatelliteController, mTestableLooper.getLooper(),
                mMockFeatureFlags);
        processAllMessages();
        verify(mContext, never()).bindService(any(), anyInt(), any(), any());

        modemInterface.initialize();
        processAllMessages();
        verify(mContext, times(1)).bindService(any(), anyInt(), any(), any());
    }

    @Test
    public void testInitializeAndBindSuccess() throws Exception {
        setUpActiveBinding();
        assertEquals(mMockSatelliteService, mSatelliteModemInterface.getService());
        verify(mMockSatelliteController).onSatelliteServiceConnected();
    }

    @Test
    public void testInitializeAndBindFailureRetry() throws Exception {
        // Configure bindService to fail
        doReturn(false).when(mContext).bindService(any(), anyInt(), any(), any());
        Mockito.clearInvocations(mContext);
        replaceInstance(SatelliteModemInterface.class, "sInstance", null, null);
        mSatelliteModemInterface = SatelliteModemInterface.make(
                mContext, mMockSatelliteController, mTestableLooper.getLooper(),
                mMockFeatureFlags);
        mSatelliteModemInterface.initialize();
        processAllMessages();

        // Should have attempted to bind once
        verify(mContext, times(1)).bindService(any(), anyInt(), any(), any());

        // Advance time past exponential backoff delay
        moveTimeForward(5000);
        processAllMessages();

        // Should have attempted to bind again (total 2 times)
        verify(mContext, times(2)).bindService(any(), anyInt(), any(), any());
    }

    @Test
    public void testServiceDisconnected() throws Exception {
        ServiceConnection serviceConnection = setUpActiveBinding();
        assertEquals(mMockSatelliteService, mSatelliteModemInterface.getService());

        ComponentName componentName = new ComponentName(
                TEST_SATELLITE_PACKAGE, "SatelliteService");
        serviceConnection.onServiceDisconnected(componentName);
        processAllMessages();

        assertNull(mSatelliteModemInterface.getService());
    }

    @Test
    public void testBindingDied() throws Exception {
        ServiceConnection serviceConnection = setUpActiveBinding();
        assertEquals(mMockSatelliteService, mSatelliteModemInterface.getService());

        ComponentName componentName = new ComponentName(
                TEST_SATELLITE_PACKAGE, "SatelliteService");
        serviceConnection.onBindingDied(componentName);
        processAllMessages();

        assertNull(mSatelliteModemInterface.getService());
        verify(mContext).unbindService(eq(serviceConnection));

        // Should attempt to rebind after delay
        moveTimeForward(2000);
        processAllMessages();
        // Total bind attempts should be 2 (1 initial + 1 after binding died)
        verify(mContext, times(2)).bindService(any(), anyInt(), any(), any());
    }

    @Test
    public void testOutdatedConnectionIgnored() throws Exception {
        ArgumentCaptor<ServiceConnection> serviceConnectionCaptor =
                ArgumentCaptor.forClass(ServiceConnection.class);

        // Change package name to trigger rebind immediately
        mSatelliteModemInterface.setSatelliteServicePackageName("new.package");
        processAllMessages();

        // Verify bindService was called twice and capture both connections
        verify(mContext, times(2)).bindService(
                any(Intent.class),
                eq(Context.BIND_AUTO_CREATE),
                any(Executor.class),
                serviceConnectionCaptor.capture());

        List<ServiceConnection> connections = serviceConnectionCaptor.getAllValues();
        assertEquals(2, connections.size());
        ServiceConnection conn1 = connections.get(0);
        ServiceConnection conn2 = connections.get(1);
        assertTrue(conn1 != conn2);

        // Simulate conn1 (outdated) connecting
        when(mMockBinder.queryLocalInterface(anyString())).thenReturn(mMockSatelliteService);
        ComponentName componentName1 = new ComponentName(
                TEST_SATELLITE_PACKAGE, "SatelliteService");
        conn1.onServiceConnected(componentName1, mMockBinder);
        processAllMessages();

        // Should still be null because conn1 was ignored
        assertNull(mSatelliteModemInterface.getService());

        // Simulate conn2 (active) connecting
        ComponentName componentName2 = new ComponentName("new.package", "SatelliteService");
        conn2.onServiceConnected(componentName2, mMockBinder);
        processAllMessages();

        // Should be set now
        assertEquals(mMockSatelliteService, mSatelliteModemInterface.getService());
    }

    @Test
    public void testSetSatelliteServicePackageName() throws Exception {
        setUpActiveBinding();
        verify(mContext, times(1)).bindService(any(), anyInt(), any(), any());

        // Change to different package
        mSatelliteModemInterface.setSatelliteServicePackageName("new.package");
        processAllMessages();
        // Should trigger unbind and bind again
        verify(mContext).unbindService(any());
        verify(mContext, times(2)).bindService(any(), anyInt(), any(), any());

        // Change to null (should stop support and unbind)
        when(mResources.getString(R.string.config_satellite_service_package)).thenReturn("");
        mSatelliteModemInterface.setSatelliteServicePackageName(null);
        processAllMessages();
        verify(mContext, times(2)).unbindService(any()); // total 2 unbinds
        // Should not bind again because package is null/empty
        verify(mContext, times(2)).bindService(any(), anyInt(), any(), any()); // still 2
    }

    @Test
    public void testIsSatelliteServiceConnected() throws Exception {
        assertFalse(mSatelliteModemInterface.isSatelliteServiceConnected());
        setUpActiveBinding();
        assertTrue(mSatelliteModemInterface.isSatelliteServiceConnected());
    }

    private void verifyRegistrantNotification(
            Runnable registerRunnable,
            Runnable unregisterRunnable,
            Runnable triggerRunnable,
            Handler mockHandler,
            int what,
            Consumer<Object> resultVerifier) throws Exception {

        registerRunnable.run();
        triggerRunnable.run();
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mockHandler).sendMessageAtTime(messageCaptor.capture(), anyLong());
        Message msg = messageCaptor.getValue();
        assertEquals(what, msg.what);
        AsyncResult ar = (AsyncResult) msg.obj;
        assertNull(ar.exception);
        resultVerifier.accept(ar.result);

        Mockito.reset(mockHandler);
        unregisterRunnable.run();
        triggerRunnable.run();
        processAllMessages();
        verify(mockHandler, never()).sendMessageAtTime(any(), anyLong());
    }

    @Test
    public void testRegisterForPendingDatagrams() throws Exception {
        setUpActiveBinding();
        Handler mockHandler = Mockito.mock(Handler.class);
        int what = 1;

        verifyRegistrantNotification(
                () -> mSatelliteModemInterface.registerForPendingDatagrams(mockHandler, what, null),
                () -> mSatelliteModemInterface.unregisterForPendingDatagrams(mockHandler),
                () -> {
                    try {
                        mSatelliteListener.onPendingDatagrams();
                    } catch (RemoteException e) {
                        // ignore
                    }
                },
                mockHandler,
                what,
                result -> assertNull(result)
        );
    }

    @Test
    public void testRegisterForSatelliteDatagramsReceived() throws Exception {
        setUpActiveBinding();
        Handler mockHandler = Mockito.mock(Handler.class);
        int what = 1;

        byte[] data = new byte[]{1, 2, 3};
        android.telephony.satellite.stub.SatelliteDatagram stubDatagram =
                new android.telephony.satellite.stub.SatelliteDatagram();
        stubDatagram.data = data;

        verifyRegistrantNotification(
                () -> mSatelliteModemInterface.registerForSatelliteDatagramsReceived(
                        mockHandler, what, null),
                () -> mSatelliteModemInterface.unregisterForSatelliteDatagramsReceived(mockHandler),
                () -> {
                    try {
                        mSatelliteListener.onSatelliteDatagramReceived(stubDatagram, 5);
                    } catch (RemoteException e) {
                        // ignore
                    }
                },
                mockHandler,
                what,
                result -> {
                    Pair<SatelliteDatagram, Integer> pair =
                            (Pair<SatelliteDatagram, Integer>) result;
                    assertTrue(Arrays.equals(data, pair.first.getSatelliteDatagram()));
                    assertEquals(5, (int) pair.second);
                }
        );
    }

    @Test
    public void testRegisterForNtnSignalStrengthChanged() throws Exception {
        setUpActiveBinding();
        Handler mockHandler = Mockito.mock(Handler.class);
        int what = 1;

        android.telephony.satellite.stub.NtnSignalStrength stubSignal =
                new android.telephony.satellite.stub.NtnSignalStrength();
        stubSignal.signalStrengthLevel = 3; // GOOD

        NtnSignalStrength expectedSignal = new NtnSignalStrength(3);

        verifyRegistrantNotification(
                () -> mSatelliteModemInterface.registerForNtnSignalStrengthChanged(
                        mockHandler, what, null),
                () -> mSatelliteModemInterface.unregisterForNtnSignalStrengthChanged(mockHandler),
                () -> {
                    try {
                        mSatelliteListener.onNtnSignalStrengthChanged(stubSignal);
                    } catch (RemoteException e) {
                        // ignore
                    }
                },
                mockHandler,
                what,
                result -> assertEquals(expectedSignal, result)
        );
    }

    @Test
    public void testRegisterForSatelliteCapabilitiesChanged() throws Exception {
        setUpActiveBinding();
        Handler mockHandler = Mockito.mock(Handler.class);
        int what = 1;

        android.telephony.satellite.stub.SatelliteCapabilities stubCaps =
                new android.telephony.satellite.stub.SatelliteCapabilities();
        stubCaps.supportedRadioTechnologies = new int[]{0}; // NB_IOT_NTN
        stubCaps.isPointingRequired = true;
        stubCaps.maxBytesPerOutgoingDatagram = 100;
        stubCaps.antennaPositionKeys = new int[0];
        stubCaps.antennaPositionValues = new AntennaPosition[0];

        Set<Integer> expectedTechs = new HashSet<>();
        expectedTechs.add(SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN);
        SatelliteCapabilities expectedCaps = new SatelliteCapabilities(
                expectedTechs, true, 100, new HashMap<>());

        verifyRegistrantNotification(
                () -> mSatelliteModemInterface.registerForSatelliteCapabilitiesChanged(
                        mockHandler, what, null),
                () -> mSatelliteModemInterface
                        .unregisterForSatelliteCapabilitiesChanged(mockHandler),
                () -> {
                    try {
                        mSatelliteListener.onSatelliteCapabilitiesChanged(stubCaps);
                    } catch (RemoteException e) {
                        // ignore
                    }
                },
                mockHandler,
                what,
                result -> assertEquals(expectedCaps, result)
        );
    }

    private void verifyRequestApiErrorOnly(
            Consumer<Message> apiCall,
            ThrowingConsumer<ArgumentCaptor<IIntegerConsumer>> serviceBinderCallSimulator,
            int stubError,
            int expectedFrameworkError) throws Exception {

        setUpActiveBinding();
        Handler mockHandler = Mockito.mock(Handler.class);
        Message message = mockHandler.obtainMessage(1);

        apiCall.accept(message);
        processAllMessages();

        ArgumentCaptor<IIntegerConsumer> consumerCaptor =
                ArgumentCaptor.forClass(IIntegerConsumer.class);
        serviceBinderCallSimulator.accept(consumerCaptor);
        consumerCaptor.getValue().accept(stubError);
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mockHandler).sendMessageAtTime(messageCaptor.capture(), anyLong());
        Message msg = messageCaptor.getValue();
        assertEquals(1, msg.what);
        AsyncResult ar = (AsyncResult) msg.obj;
        if (expectedFrameworkError == SatelliteManager.SATELLITE_RESULT_SUCCESS) {
            assertNull(ar.exception);
        } else {
            assertNotNull(ar.exception);
            assertTrue(ar.exception instanceof SatelliteException);
            assertEquals(expectedFrameworkError,
                    ((SatelliteException) ar.exception).getErrorCode());
        }
    }

    private void verifyRequestApiServiceUnavailable(Consumer<Message> apiCall) throws Exception {
        Handler mockHandler = Mockito.mock(Handler.class);
        Message message = mockHandler.obtainMessage(1);

        apiCall.accept(message);
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mockHandler).sendMessageAtTime(messageCaptor.capture(), anyLong());
        Message msg = messageCaptor.getValue();
        assertEquals(1, msg.what);
        AsyncResult ar = (AsyncResult) msg.obj;
        assertNotNull(ar.exception);
        assertTrue(ar.exception instanceof SatelliteException);
        assertEquals(SatelliteManager.SATELLITE_RESULT_RADIO_NOT_AVAILABLE,
                ((SatelliteException) ar.exception).getErrorCode());
    }

    private void verifyRequestApiRemoteException(
            Consumer<Message> apiCall,
            Runnable serviceBinderCallExpectedBehavior) throws Exception {

        setUpActiveBinding();
        serviceBinderCallExpectedBehavior.run();

        Handler mockHandler = Mockito.mock(Handler.class);
        Message message = mockHandler.obtainMessage(1);

        apiCall.accept(message);
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mockHandler).sendMessageAtTime(messageCaptor.capture(), anyLong());
        Message msg = messageCaptor.getValue();
        assertEquals(1, msg.what);
        AsyncResult ar = (AsyncResult) msg.obj;
        assertNotNull(ar.exception);
        assertTrue(ar.exception instanceof SatelliteException);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SERVICE_ERROR,
                ((SatelliteException) ar.exception).getErrorCode());
    }

    private <T, C> void verifyRequestApiWithResult(
            Consumer<Message> apiCall,
            ThrowingConsumer2<ArgumentCaptor<IIntegerConsumer>,
                    ArgumentCaptor<C>> serviceBinderCallSimulator,
            Class<C> consumerClass,
            BiConsumer<C, T> triggerSuccessCallback,
            T stubResult,
            Consumer<Object> resultVerifier) throws Exception {

        setUpActiveBinding();
        Handler mockHandler = Mockito.mock(Handler.class);
        Message message = mockHandler.obtainMessage(1);

        apiCall.accept(message);
        processAllMessages();

        ArgumentCaptor<IIntegerConsumer> errorConsumerCaptor =
                ArgumentCaptor.forClass(IIntegerConsumer.class);
        ArgumentCaptor<C> resultConsumerCaptor =
                ArgumentCaptor.forClass(consumerClass);

        serviceBinderCallSimulator.accept(errorConsumerCaptor, resultConsumerCaptor);

        triggerSuccessCallback.accept(resultConsumerCaptor.getValue(), stubResult);
        processAllMessages();

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(mockHandler).sendMessageAtTime(messageCaptor.capture(), anyLong());
        Message msg = messageCaptor.getValue();
        assertEquals(1, msg.what);
        AsyncResult ar = (AsyncResult) msg.obj;
        assertNull(ar.exception);
        resultVerifier.accept(ar.result);
    }

    @Test
    public void testRequestSatelliteListeningEnabled_success() throws Exception {
        verifyRequestApiErrorOnly(
                message -> mSatelliteModemInterface.requestSatelliteListeningEnabled(
                        true, 100, message),
                consumerCaptor -> verify(mMockSatelliteService).requestSatelliteListeningEnabled(
                        eq(true), eq(100), consumerCaptor.capture()),
                0, // stub success
                SatelliteManager.SATELLITE_RESULT_SUCCESS
        );
    }

    @Test
    public void testRequestSatelliteListeningEnabled_failure() throws Exception {
        verifyRequestApiErrorOnly(
                message -> mSatelliteModemInterface.requestSatelliteListeningEnabled(
                        true, 100, message),
                consumerCaptor -> verify(mMockSatelliteService).requestSatelliteListeningEnabled(
                        eq(true), eq(100), consumerCaptor.capture()),
                1, // stub error (SATELLITE_RESULT_ERROR)
                SatelliteManager.SATELLITE_RESULT_ERROR
        );
    }

    @Test
    public void testRequestSatelliteListeningEnabled_serviceUnavailable() throws Exception {
        verifyRequestApiServiceUnavailable(
                message -> mSatelliteModemInterface.requestSatelliteListeningEnabled(
                        true, 100, message)
        );
    }

    @Test
    public void testRequestSatelliteListeningEnabled_remoteException() throws Exception {
        verifyRequestApiRemoteException(
                message -> mSatelliteModemInterface.requestSatelliteListeningEnabled(
                        true, 100, message),
                () -> {
                    try {
                        doThrow(new RemoteException("Failed")).when(mMockSatelliteService)
                                .requestSatelliteListeningEnabled(anyBoolean(), anyInt(), any());
                    } catch (RemoteException e) {
                        // ignore
                    }
                }
        );
    }

    @Test
    public void testRequestSatelliteCapabilities_success() throws Exception {
        android.telephony.satellite.stub.SatelliteCapabilities stubCaps =
                new android.telephony.satellite.stub.SatelliteCapabilities();
        stubCaps.supportedRadioTechnologies = new int[]{0}; // NB_IOT_NTN
        stubCaps.isPointingRequired = true;
        stubCaps.maxBytesPerOutgoingDatagram = 100;
        stubCaps.antennaPositionKeys = new int[0];
        stubCaps.antennaPositionValues = new AntennaPosition[0];

        Set<Integer> expectedTechs = new HashSet<>();
        expectedTechs.add(SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN);
        SatelliteCapabilities expectedCaps = new SatelliteCapabilities(
                expectedTechs, true, 100, new HashMap<>());

        verifyRequestApiWithResult(
                message -> mSatelliteModemInterface.requestSatelliteCapabilities(message),
                (errorConsumer, capsConsumer) -> verify(mMockSatelliteService)
                        .requestSatelliteCapabilities(
                                errorConsumer.capture(), capsConsumer.capture()),
                ISatelliteCapabilitiesConsumer.class,
                (consumer, caps) -> {
                    try {
                        consumer.accept(caps);
                    } catch (RemoteException e) {
                        // ignore
                    }
                },
                stubCaps,
                result -> assertEquals(expectedCaps, result)
        );
    }
}
