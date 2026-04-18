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

package com.android.internal.telephony;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.UserHandle;
import android.telephony.SmsManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;

import java.io.File;

/**
 * Unit tests for {@link PremiumSmsPolicyStore}.
 * Ensures that policies can be set, retrieved, persisted, and cleaned up correctly
 * across process lifecycles.
 */
@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class PremiumSmsPolicyStoreTest extends TelephonyTest {
    private static final String TEST_TAG = "PremiumSmsPolicyStoreTest";
    private PremiumSmsPolicyStore mPremiumSmsPolicyStore;
    private File mTestFile;
    private static final String PACKAGE_NAME = "com.test.app";

    @Before
    public void setUp() throws Exception {
        // Create a temporary file in the test instrumentation's internal storage
        mTestFile = new File(
                InstrumentationRegistry.getInstrumentation().getContext().getFilesDir(),
                "premium_sms_policy_test.xml");
        Log.d(TEST_TAG, "setUp: Initializing test. Test file: " + mTestFile.getAbsolutePath());

        if (mTestFile.exists()) {
            mTestFile.delete();
        }

        super.setUp(getClass().getSimpleName());

        // Initialize the store with the test-specific looper and file.
        mPremiumSmsPolicyStore = new PremiumSmsPolicyStore(mContext,
                TestableLooper.get(this).getLooper(), mTestFile);

        // Process the initial initialize() task to ensure the store is ready.
        processAllMessages();
    }

    @After
    public void tearDown() throws Exception {
        Log.d(TEST_TAG, "tearDown: Cleaning up test resources.");
        if (mTestFile != null && mTestFile.exists()) {
            mTestFile.delete();
        }
        mPremiumSmsPolicyStore = null;
        super.tearDown();
    }

    /**
     * Verifies basic memory-based set and get operations.
     */
    @Test
    public void testSetAndGetPermission() {
        Log.d(TEST_TAG, "testSetAndGetPermission: Setting policy for " + PACKAGE_NAME);
        mPremiumSmsPolicyStore.setPremiumSmsPermission(PACKAGE_NAME,
                SmsManager.PREMIUM_SMS_CONSENT_ALWAYS_ALLOW);
        processAllMessages();

        int result = mPremiumSmsPolicyStore.getPremiumSmsPermission(PACKAGE_NAME);
        assertEquals("Permission should match the set value",
                SmsManager.PREMIUM_SMS_CONSENT_ALWAYS_ALLOW, result);
    }

    /**
     * Verifies that removing a package's permission resets it to UNKNOWN.
     */
    @Test
    public void testRemovePermission() {
        Log.d(TEST_TAG, "testRemovePermission: Testing removal of policy for " + PACKAGE_NAME);
        mPremiumSmsPolicyStore.setPremiumSmsPermission(PACKAGE_NAME,
                SmsManager.PREMIUM_SMS_CONSENT_ALWAYS_ALLOW);
        processAllMessages();

        mPremiumSmsPolicyStore.removePremiumSmsPermission(PACKAGE_NAME);
        processAllMessages();

        int result = mPremiumSmsPolicyStore.getPremiumSmsPermission(PACKAGE_NAME);
        assertEquals("Permission should be UNKNOWN after removal",
                SmsManager.PREMIUM_SMS_CONSENT_UNKNOWN, result);
    }

    /**
     * Verifies that data is correctly persisted to disk and can be reloaded
     * by a new instance of the store.
     */
    @Test
    public void testPersistence() {
        Log.d(TEST_TAG, "testPersistence: Testing data persistence and reload.");
        mPremiumSmsPolicyStore.setPremiumSmsPermission(PACKAGE_NAME,
                SmsManager.PREMIUM_SMS_CONSENT_ALWAYS_ALLOW);
        processAllMessages();

        // Simulate a process restart by creating a new store pointing to the same file.
        PremiumSmsPolicyStore secondStore = new PremiumSmsPolicyStore(mContext,
                TestableLooper.get(this).getLooper(), mTestFile);

        // Wait for the asynchronous disk load to complete.
        processAllMessages();

        int result = secondStore.getPremiumSmsPermission(PACKAGE_NAME);
        assertEquals("Data should be persisted and reloaded correctly across instances",
                SmsManager.PREMIUM_SMS_CONSENT_ALWAYS_ALLOW, result);
    }

    /**
     * Verifies that receiving an ACTION_PACKAGE_FULLY_REMOVED broadcast
     * correctly triggers the removal of that package's premium SMS policy.
     */
    @Test
    public void testPackageRemovedIntent() {
        Log.d(TEST_TAG, "testPackageRemovedIntent: Testing cleanup on package uninstall.");
        mPremiumSmsPolicyStore.setPremiumSmsPermission(PACKAGE_NAME,
                SmsManager.PREMIUM_SMS_CONSENT_ALWAYS_ALLOW);
        processAllMessages();

        // Capture the BroadcastReceiver that was registered during PremiumSmsPolicyStore init.
        ArgumentCaptor<BroadcastReceiver> receiverCaptor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        ArgumentCaptor<IntentFilter> filterCaptor =
                ArgumentCaptor.forClass(IntentFilter.class);

        verify(mContext).registerReceiverAsUser(receiverCaptor.capture(), eq(UserHandle.ALL),
                filterCaptor.capture(), any(), any());

        BroadcastReceiver receiver = receiverCaptor.getValue();
        IntentFilter filter = filterCaptor.getValue();

        assertEquals(Intent.ACTION_PACKAGE_FULLY_REMOVED, filter.getAction(0));
        assertEquals("package", filter.getDataScheme(0));

        // Simulate the package uninstallation broadcast.
        Intent intent = new Intent(Intent.ACTION_PACKAGE_FULLY_REMOVED);
        intent.setData(Uri.parse("package:" + PACKAGE_NAME));

        Log.d(TEST_TAG, "Simulating uninstall broadcast for: " + PACKAGE_NAME);
        receiver.onReceive(mContext, intent);

        // Process the removal and the debounced disk write messages.
        processAllMessages();

        int result = mPremiumSmsPolicyStore.getPremiumSmsPermission(PACKAGE_NAME);
        assertEquals("Policy should be removed from the store after package uninstall",
                SmsManager.PREMIUM_SMS_CONSENT_UNKNOWN, result);
    }
}
