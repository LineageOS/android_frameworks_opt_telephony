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

package android.telephony;

import static android.content.pm.PackageManager.FEATURE_TELEPHONY_MESSAGING;
import static android.telephony.TelephonyFrameworkInitializer.ENABLE_CHECKING_TELEPHONY_FEATURES;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.compat.testing.PlatformCompatChangeRule;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.os.Build;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import libcore.junit.util.compat.CoreCompatChangeRule.DisableCompatChanges;
import libcore.junit.util.compat.CoreCompatChangeRule.EnableCompatChanges;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

@RunWith(AndroidJUnit4.class)
@SmallTest
public class TelephonyFrameworkInitializerTest {

    @Rule
    public final TestRule mCompatChangeRule = new PlatformCompatChangeRule();

    private Context mMockContext;
    private PackageManager mMockPackageManager;
    private Resources mMockResources;

    private int mOriginalVendorApiLevel;
    private Field mVendorApiLevelField;
    private Field mForcePhoneGlobalsField;

    @Before
    public void setUp() throws Exception {
        mMockContext = mock(Context.class);
        mMockPackageManager = mock(PackageManager.class);
        mMockResources = mock(Resources.class);

        when(mMockContext.getPackageManager()).thenReturn(mMockPackageManager);
        when(mMockContext.getResources()).thenReturn(mMockResources);

        // Reflectively backup the cached vendor API level field
        mVendorApiLevelField = TelephonyFrameworkInitializer.class
                .getDeclaredField("sVendorApiLevel");
        mVendorApiLevelField.setAccessible(true);
        mOriginalVendorApiLevel = (int) mVendorApiLevelField.get(null);

        // Reflectively look up the force phone globals cache field and reset it
        // to prevent cross-test state leakage
        mForcePhoneGlobalsField = TelephonyFrameworkInitializer.class
                .getDeclaredField("sForcePhoneGlobalsCreation");
        mForcePhoneGlobalsField.setAccessible(true);
        mForcePhoneGlobalsField.set(null, null);
    }

    @After
    public void tearDown() throws Exception {
        if (mVendorApiLevelField != null) {
            mVendorApiLevelField.set(null, mOriginalVendorApiLevel);
        }
        if (mForcePhoneGlobalsField != null) {
            mForcePhoneGlobalsField.set(null, null);
        }
    }

    private boolean invokeHasSystemFeature(Context context, String feature,
            int vendorApiLevel) throws Exception {
        // Set the mocked vendor API level directly
        mVendorApiLevelField.set(null, vendorApiLevel);

        Method method = TelephonyFrameworkInitializer.class.getDeclaredMethod(
                "hasSystemFeature", Context.class, String.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, context, feature);
    }

    @Test
    @EnableCompatChanges({ENABLE_CHECKING_TELEPHONY_FEATURES})
    public void testHasSystemFeature_BypassedWhenConfigEnabled() throws Exception {
        // config = true, vendor API = high, compat = true (enabled),
        // feature = false -> returns true
        when(mMockResources.getBoolean(
                com.android.internal.R.bool.config_force_phone_globals_creation))
                .thenReturn(true);
        when(mMockPackageManager.hasSystemFeature(anyString())).thenReturn(false);

        assertTrue("Should return true when force config is enabled",
                invokeHasSystemFeature(mMockContext, FEATURE_TELEPHONY_MESSAGING,
                        Build.VENDOR_API_2024_Q2));
    }

    @Test
    @EnableCompatChanges({ENABLE_CHECKING_TELEPHONY_FEATURES})
    public void testHasSystemFeature_BypassedWhenVendorApiLevelLow() throws Exception {
        // config = false, vendor API = low, compat = true (enabled),
        // feature = false -> returns true
        when(mMockResources.getBoolean(
                com.android.internal.R.bool.config_force_phone_globals_creation))
                .thenReturn(false);
        when(mMockPackageManager.hasSystemFeature(anyString())).thenReturn(false);

        assertTrue("Should return true when vendor API level is low",
                invokeHasSystemFeature(mMockContext, FEATURE_TELEPHONY_MESSAGING,
                        Build.VENDOR_API_2024_Q2 - 1));
    }

    @Test
    @DisableCompatChanges({ENABLE_CHECKING_TELEPHONY_FEATURES})
    public void testHasSystemFeature_BypassedWhenClientSdkLow() throws Exception {
        // config = false, vendor API = high, compat = false (disabled),
        // feature = false -> returns true
        when(mMockResources.getBoolean(
                com.android.internal.R.bool.config_force_phone_globals_creation))
                .thenReturn(false);
        when(mMockPackageManager.hasSystemFeature(anyString())).thenReturn(false);

        assertTrue("Should return true when client SDK (compat) is low",
                invokeHasSystemFeature(mMockContext, FEATURE_TELEPHONY_MESSAGING,
                        Build.VENDOR_API_2024_Q2));
    }

    @Test
    @EnableCompatChanges({ENABLE_CHECKING_TELEPHONY_FEATURES})
    public void testHasSystemFeature_EnforcedAndFeatureAbsent_returnsFalse() throws Exception {
        // config = false, vendor API = high, compat = true (enabled),
        // feature = false -> returns false
        when(mMockResources.getBoolean(
                com.android.internal.R.bool.config_force_phone_globals_creation))
                .thenReturn(false);
        when(mMockPackageManager.hasSystemFeature(FEATURE_TELEPHONY_MESSAGING))
                .thenReturn(false);

        assertFalse("Should return false when high API levels are enforced and feature is absent",
                invokeHasSystemFeature(mMockContext, FEATURE_TELEPHONY_MESSAGING,
                        Build.VENDOR_API_2024_Q2));
    }

    @Test
    @EnableCompatChanges({ENABLE_CHECKING_TELEPHONY_FEATURES})
    public void testHasSystemFeature_EnforcedAndFeaturePresent_returnsTrue() throws Exception {
        // config = false, vendor API = high, compat = true (enabled),
        // feature = true -> returns true
        when(mMockResources.getBoolean(
                com.android.internal.R.bool.config_force_phone_globals_creation))
                .thenReturn(false);
        when(mMockPackageManager.hasSystemFeature(FEATURE_TELEPHONY_MESSAGING))
                .thenReturn(true);

        assertTrue("Should return true when high API levels are enforced and feature is present",
                invokeHasSystemFeature(mMockContext, FEATURE_TELEPHONY_MESSAGING,
                        Build.VENDOR_API_2024_Q2));
    }
}
