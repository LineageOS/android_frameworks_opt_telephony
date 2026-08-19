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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.UserInfo;
import android.os.Bundle;
import android.os.Looper;
import android.os.UserHandle;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import com.android.internal.telephony.TelephonyTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockitoAnnotations;

import java.util.Collections;
import java.util.List;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class SatelliteOptimizedApplicationsTrackerTest extends TelephonyTest {
    private static final String TAG = "SatelliteOptimizedApplicationsTrackerTest";
    private static final String TEST_PACKAGE = "com.example.satellite.app";
    private static final String APP_PROPERTY =
            "android.telephony.PROPERTY_SATELLITE_DATA_OPTIMIZED";
    private static final int TEST_USER_ID = 0;

    private SatelliteOptimizedApplicationsTracker mTracker;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        MockitoAnnotations.initMocks(this);

        UserInfo userInfo = new UserInfo(TEST_USER_ID, "Owner", 0);
        doReturn(Collections.singletonList(userInfo)).when(mUserManager).getUsers();
    }

    @After
    public void tearDown() throws Exception {
        mTracker = null;
        super.tearDown();
    }

    @Test
    public void testConstructor_defersRegistrationToHandler() {
        // Construct the tracker on the current looper
        mTracker = new SatelliteOptimizedApplicationsTracker(Looper.myLooper(), mContext);

        // Before messages on looper are processed, verify constructor did NOT register receivers
        verify(mContext, never()).createContextAsUser(any(), anyInt());

        // Process ACTION_INITIALIZE_TRACKER on handler
        processAllMessages();

        // After processing, receivers should be registered via createContextAsUser
        verify(mContext, atLeastOnce()).createContextAsUser(eq(UserHandle.ALL), anyInt());
    }

    @Test
    public void testInitializeTracker_populatesOptimizedApplications() throws Exception {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = TEST_PACKAGE;
        packageInfo.applicationInfo = new ApplicationInfo();
        packageInfo.applicationInfo.packageName = TEST_PACKAGE;
        packageInfo.applicationInfo.metaData = new Bundle();
        packageInfo.applicationInfo.metaData.putString(APP_PROPERTY, TEST_PACKAGE);

        when(mPackageManager.getInstalledPackages(anyInt()))
                .thenReturn(Collections.singletonList(packageInfo));
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE), anyInt()))
                .thenReturn(packageInfo);
        when(mPackageManager.getPackageUidAsUser(eq(TEST_PACKAGE), anyInt(), eq(TEST_USER_ID)))
                .thenReturn(10001);

        mTracker = new SatelliteOptimizedApplicationsTracker(Looper.myLooper(), mContext);
        processAllMessages();

        List<String> apps = mTracker.getSatelliteOptimizedApplications(TEST_USER_ID);
        assertEquals(1, apps.size());
        assertTrue(apps.contains(TEST_PACKAGE));
    }
}

