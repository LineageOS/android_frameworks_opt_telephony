/*
 * Copyright (C) 2024 The Android Open Source Project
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
package com.android.internal.telephony.euicc;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import android.compat.testing.PlatformCompatChangeRule;

import androidx.test.runner.AndroidJUnit4;

import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.uicc.euicc.apdu.ApduSender;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

@RunWith(AndroidJUnit4.class)
public class EuiccSessionTest extends TelephonyTest {
    @Rule
    public final TestRule compatChangeRule = new PlatformCompatChangeRule();
    @Rule
    public final MockitoRule rule = MockitoJUnit.rule();

    private static final String SESSION_ID_1 = "SESSION_ID_1";
    private static final String SESSION_ID_2 = "SESSION_ID_2";

    private EuiccSession mEuiccSession;
    @Mock private ApduSender mApduSender;
    @Mock private ApduSender mApduSender2;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mEuiccSession = new EuiccSession(mContext);
    }

    @Test
    public void startOneSession_featureOverlayDisabled_noop() throws Exception {
        mEuiccSession.startSession(SESSION_ID_1);
        mEuiccSession.noteChannelOpen(mApduSender);
        mEuiccSession.noteChannelOpen(mApduSender2);

        assertThat(mEuiccSession.hasSession()).isFalse();

        mEuiccSession.endSession(SESSION_ID_1);

        assertThat(mEuiccSession.hasSession()).isFalse();
        verify(mApduSender, never()).closeAnyOpenChannel();
        verify(mApduSender2, never()).closeAnyOpenChannel();
    }

    @Test
    public void startOneSession_endSession_hasSession() throws Exception {
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.euicc_optimize_apdu_sender, true);
        mEuiccSession.startSession(SESSION_ID_1);
        mEuiccSession.noteChannelOpen(mApduSender);
        mEuiccSession.noteChannelOpen(mApduSender2);

        assertThat(mEuiccSession.hasSession()).isTrue();

        mEuiccSession.endSession(SESSION_ID_2);

        assertThat(mEuiccSession.hasSession()).isTrue();
        verify(mApduSender, never()).closeAnyOpenChannel();

        mEuiccSession.endSession(SESSION_ID_1);

        assertThat(mEuiccSession.hasSession()).isFalse();
        verify(mApduSender).closeAnyOpenChannel();
        verify(mApduSender2).closeAnyOpenChannel();
    }

    @Test
    public void startTwoSession_endSession_hasSession() throws Exception {
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.euicc_optimize_apdu_sender, true);
        mEuiccSession.startSession(SESSION_ID_1);
        mEuiccSession.noteChannelOpen(mApduSender);
        mEuiccSession.startSession(SESSION_ID_2);

        assertThat(mEuiccSession.hasSession()).isTrue();

        mEuiccSession.endSession(SESSION_ID_1);
        verify(mApduSender, never()).closeAnyOpenChannel();

        assertThat(mEuiccSession.hasSession()).isTrue();

        mEuiccSession.endSession(SESSION_ID_2);

        assertThat(mEuiccSession.hasSession()).isFalse();
        verify(mApduSender).closeAnyOpenChannel();
    }

    @Test
    public void startTwoSessions_endAllSessions_hasSession() throws Exception {
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.euicc_optimize_apdu_sender, true);
        mEuiccSession.startSession(SESSION_ID_1);
        mEuiccSession.noteChannelOpen(mApduSender);
        mEuiccSession.startSession(SESSION_ID_2);
        mEuiccSession.noteChannelOpen(mApduSender2);

        assertThat(mEuiccSession.hasSession()).isTrue();

        mEuiccSession.endAllSessions();

        assertThat(mEuiccSession.hasSession()).isFalse();
        verify(mApduSender).closeAnyOpenChannel();
        verify(mApduSender2).closeAnyOpenChannel();
    }

    @Test
    public void noteChannelOpen_noSession_endSession_noop() throws Exception {
        // noteChannelOpen called without a session started
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.euicc_optimize_apdu_sender, true);
        mEuiccSession.noteChannelOpen(mApduSender);

        assertThat(mEuiccSession.hasSession()).isFalse();

        mEuiccSession.endSession(SESSION_ID_1);

        assertThat(mEuiccSession.hasSession()).isFalse();
        verify(mApduSender, never()).closeAnyOpenChannel();
    }

    @Test
    public void endAllSessions_noSession_endAllSessions_noOp() throws Exception {
        // noteChannelOpen called without a session started
        mContextFixture.putBooleanResource(
                com.android.internal.R.bool.euicc_optimize_apdu_sender, true);
        mEuiccSession.noteChannelOpen(mApduSender);

        assertThat(mEuiccSession.hasSession()).isFalse();

        mEuiccSession.endAllSessions();

        assertThat(mEuiccSession.hasSession()).isFalse();
        verify(mApduSender, never()).closeAnyOpenChannel();
    }
}
