/*
 * Copyright 2018 The Android Open Source Project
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

import static junit.framework.Assert.fail;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.content.pm.PackageManager.NameNotFoundException;
import android.provider.Telephony.Sms.Intents;
import android.telephony.SmsMessage;

import com.android.internal.telephony.uicc.IccUtils;

import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class AppSmsManagerTest extends TelephonyTest {

    /**
     * The sms message information represent by the {@link #PDU}.
     *
     * SMSC#+31624000000
     * Sender:+31641600986
     * TimeStamp:26/08/02 19:37:41
     * TP_PID:00
     * TP_DCS:00
     * TP_DCS-popis:Uncompressed Text
     * class:0
     * Alphabet:Default
     * How are you?
     * Length:12
     */
    private static final String PDU =
            "07911326040000F0040B911346610089F60000208062917314080CC8F71D14969741F977FD07";

    private AppSmsManager mAppSmsManagerUT;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mAppSmsManagerUT = new AppSmsManager(mContextFixture.getTestDouble());
    }

    @After
    public void tearDown() throws Exception {
        mAppSmsManagerUT = null;
        super.tearDown();
    }

    @Test
    public void testHandleSmsReceivedIntent() {
        Intent intent = new Intent();
        intent.setAction(Intents.SMS_DELIVER_ACTION);
        intent.putExtra("pdus", new byte[][]{IccUtils.hexStringToBytes(PDU), null, null});
        intent.putExtra("format", SmsMessage.FORMAT_3GPP);

        try {
            // Assumes the AppSmsManager can handle the null pdu.
            mAppSmsManagerUT.handleSmsReceivedIntent(intent);
        } catch (NullPointerException ex) {
            fail("Test failed because of null pointer exception " + ex);
        }
    }

    @Test
    public void testCreateAppSpecificSmsToken_nullIntent() {
        try {
            mAppSmsManagerUT.createAppSpecificSmsToken("com.example.app", null);
            fail("Expected NullPointerException for null intent in createAppSpecificSmsToken");
        } catch (NullPointerException expected) {
            // Pass
        }
    }

    @Test
    public void testCreateAppSpecificSmsTokenWithPackageInfo_nullIntent() {
        try {
            mAppSmsManagerUT.createAppSpecificSmsTokenWithPackageInfo(
                    1 /* subId */, "com.example.app", "prefix", null);
            fail("Expected NullPointerException for null intent in "
                    + "createAppSpecificSmsTokenWithPackageInfo");
        } catch (NullPointerException expected) {
            // Pass
        }
    }


    @Test
    public void testCreateAppSpecificSmsTokenWithPackageInfo_success() {
        String callingPackage = "com.example.app";
        PendingIntent intent = PendingIntent.getBroadcast(mContext, 0,
                new Intent("TEST_ACTION"), PendingIntent.FLAG_IMMUTABLE);

        // Mock PackageInfo with signatures
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = callingPackage;
        Signature signature = new Signature("1234567890abcdef");
        packageInfo.signatures = new Signature[]{signature};

        try {
            doReturn(packageInfo).when(mPackageManager).getPackageInfo(eq(callingPackage), anyInt());

            // Mock getInstalledPackages to return our package
            List<PackageInfo> installedPackages = new ArrayList<>();
            installedPackages.add(packageInfo);
            doReturn(installedPackages).when(mPackageManager).getInstalledPackages(anyInt());

            String token = mAppSmsManagerUT.createAppSpecificSmsTokenWithPackageInfo(
                    1 /* subId */, callingPackage, "prefix", intent);

            assertNotNull(token);
        } catch (Exception e) {
            fail("Test failed: " + e);
        }
    }

    @Test
    public void testCreateAppSpecificSmsTokenWithPackageInfo_packageNotFound() {
        String callingPackage = "com.example.app";
        PendingIntent intent = PendingIntent.getBroadcast(mContext, 0,
                new Intent("TEST_ACTION"), PendingIntent.FLAG_IMMUTABLE);

        try {
            // Mock getPackageInfo to throw NameNotFoundException
            doThrow(new NameNotFoundException()).when(mPackageManager)
                    .getPackageInfo(eq(callingPackage), anyInt());

            // Mock getInstalledPackages to return empty list (or at least not containing our package)
            doReturn(new ArrayList<PackageInfo>()).when(mPackageManager).getInstalledPackages(anyInt());

            String token = mAppSmsManagerUT.createAppSpecificSmsTokenWithPackageInfo(
                    1 /* subId */, callingPackage, "prefix", intent);

            // Should return null, but not throw NPE
            assertNull(token);
        } catch (Exception e) {
            fail("Test failed: " + e);
        }
    }
}
