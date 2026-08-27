/*
 * Copyright (C) 2020 The Android Open Source Project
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

import static android.telephony.CarrierConfigManager.KEY_CARRIER_CERTIFICATE_STRING_ARRAY;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_CONFIG_APPLIED_BOOL;
import static android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID;
import static android.telephony.TelephonyManager.CARRIER_PRIVILEGE_STATUS_HAS_ACCESS;
import static android.telephony.TelephonyManager.CARRIER_PRIVILEGE_STATUS_NO_ACCESS;
import static android.telephony.TelephonyManager.CARRIER_PRIVILEGE_STATUS_RULES_NOT_LOADED;
import static android.telephony.TelephonyManager.EXTRA_SIM_STATE;
import static android.telephony.TelephonyManager.SIM_STATE_ABSENT;
import static android.telephony.TelephonyManager.SIM_STATE_LOADED;
import static android.telephony.TelephonyManager.SIM_STATE_NOT_READY;
import static android.telephony.TelephonyManager.SIM_STATE_READY;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.content.pm.Signature;
import android.content.pm.UserInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Handler;
import android.os.PersistableBundle;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Telephony;
import android.service.carrier.CarrierService;
import android.telephony.CarrierConfigManager;
import android.test.mock.MockContentProvider;
import android.test.mock.MockContentResolver;
import android.telephony.TelephonyManager;
import android.telephony.UiccAccessRule;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;
import android.util.ArraySet;
import android.util.Pair;

import com.android.internal.telephony.uicc.IccUtils;
import com.android.internal.telephony.util.WorkerThread;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class CarrierPrivilegesTrackerTest extends TelephonyTest {
    private static final int PHONE_ID = 2;
    private static final int PHONE_ID_INCORRECT = 3;
    private static final int SUB_ID = 4;

    private static final int USER_ID_1 = 5;
    private static final int USER_ID_2 = 6;

    private static final UserInfo USER_1 = new UserInfo(USER_ID_1, "" /* name */, 0 /* flags */);
    private static final UserInfo USER_2 = new UserInfo(USER_ID_2, "" /* name */, 0 /* flags */);

    private static final String PACKAGE_1 = "android.test.package1";
    private static final String PACKAGE_2 = "android.test.package2";
    private static final String PACKAGE_3 = "android.test.package3";
    private static final String PACKAGE_4 = "android.test.package4";
    private static final String PACKAGE_5 = "android.test.package5";
    private static final String PACKAGE_6 = "android.test.package6";
    private static final String PACKAGE_7 = "android.test.package7";
    private static final String PACKAGE_8 = "android.test.package8";
    private static final Set<String> PRIVILEGED_PACKAGES = Set.of(PACKAGE_1, PACKAGE_2);

    private static final String CERT_1 = "11223344";
    private static final String CERT_2 = "AABBCCDD";
    private static final String CERT_3 = "FFFFFFFF";

    private static final String SHA_1 = "SHA-1";

    private static final int UID_1 = 10000001;
    private static final int UID_2 = 10000002;
    private static final int UID_3 = 10000003;
    private static final int[] PRIVILEGED_UIDS = {UID_1, UID_2};
    private static final Set<Integer> PRIVILEGED_UIDS_SET = Set.of(UID_1, UID_2);

    private static final int INIT_TIMEOUT_MILLIS = 5000;
    private static final int MAX_WAIT_TIME_MS = 5000;
    private static final int PM_FLAGS =
            PackageManager.GET_SIGNING_CERTIFICATES
                    | PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS
                    | PackageManager.MATCH_HIDDEN_UNTIL_INSTALLED_COMPONENTS
                    | PackageManager.MATCH_ANY_USER;

    private PersistableBundle mCarrierConfigs;
    private CarrierPrivilegesTracker mCarrierPrivilegesTracker;
    private CarrierConfigManager.CarrierConfigChangeListener mCarrierConfigChangeListener;
    private FakeCarrierPrivilegesProvider mFakeCarrierPrivilegesProvider;

    @Before
    public void setUp() throws Exception {
        logd("CarrierPrivilegesTrackerTest +Setup!");
        super.setUp(getClass().getSimpleName());

        when(mPhone.getPhoneId()).thenReturn(PHONE_ID);
        when(mPhone.getSubId()).thenReturn(SUB_ID);

        mFakeCarrierPrivilegesProvider = new FakeCarrierPrivilegesProvider();
        ((MockContentResolver) mContext.getContentResolver()).addProvider(
                Telephony.CarrierPrivileges.AUTHORITY, mFakeCarrierPrivilegesProvider);

        mCarrierConfigs = new PersistableBundle();

        // set mock behavior so CarrierPrivilegeTracker initializes with no privileged UIDs
        setupCarrierConfigRules();
        setupSimLoadedRules();
        setupInstalledPackages();
    }

    @After
    public void tearDown() throws Exception {
        mCarrierPrivilegesTracker = null;
        mCarrierConfigs =  null;
        super.tearDown();
    }

    /** @param rules can either be "hash" or "hash:package[,package...]" */
    private void setupCarrierConfigRules(String... rules) {
        mCarrierConfigs.putStringArray(KEY_CARRIER_CERTIFICATE_STRING_ARRAY, rules);
        mCarrierConfigs.putBoolean(KEY_CARRIER_CONFIG_APPLIED_BOOL, true);
        when(mCarrierConfigManager.getConfigForSubId(eq(SUB_ID), any()))
                .thenReturn(mCarrierConfigs);
    }

    private static String carrierConfigRuleString(String certificateHash, String... packageNames) {
        if (packageNames == null || packageNames.length == 0) {
            return certificateHash;
        }
        return certificateHash + ':' + String.join(",", packageNames);
    }

    private void setupSimLoadedRules(UiccAccessRule... certHashes) {
        when(mTelephonyManager.hasIccCard(PHONE_ID)).thenReturn(true);
        when(mUiccProfile.getCarrierPrivilegeAccessRules()).thenReturn(Arrays.asList(certHashes));
    }

    private static UiccAccessRule ruleWithHashOnly(String certificateHash) {
        return ruleWithHashAndPackage(certificateHash, null /* packageName */);
    }

    private static UiccAccessRule ruleWithHashAndPackage(
            String certificateHash, String packageName) {
        return new UiccAccessRule(
                IccUtils.hexStringToBytes(certificateHash), packageName, /* accessType= */ 0L);
    }

    private void setupInstalledPackages(PackageCertInfo... pkgCertInfos) throws Exception {
        Set<UserInfo> users = new ArraySet<>();
        List<PackageInfo> installedPackages = new ArrayList<>();
        for (PackageCertInfo pkgCertInfo : pkgCertInfos) {
            users.add(pkgCertInfo.userInfo);

            PackageInfo pkg = new PackageInfo();
            pkg.packageName = pkgCertInfo.pkgName;
            pkg.signatures = new Signature[] {new Signature(pkgCertInfo.cert)};

            when(mPackageManager.getPackageInfoAsUser(
                    eq(pkgCertInfo.pkgName), eq(PM_FLAGS), anyInt()))
                    .thenReturn(pkg);
            when(mPackageManager.getPackageUidAsUser(
                    eq(pkgCertInfo.pkgName), eq(pkgCertInfo.userInfo.id)))
                    .thenReturn(pkgCertInfo.uid);
            installedPackages.add(pkg);
        }
        when(mUserManager.getUsers()).thenReturn(new ArrayList<>(users));
        when(mPackageManager.getInstalledPackagesAsUser(eq(PM_FLAGS), anyInt()))
                .thenReturn(installedPackages);
    }

    /**
     * Creates and returns a CarrierPrivilegesTracker instance.
     *
     * <p>The initial configuration of the CarrierPrivilegesTracker will be based on the current
     * state of certificate hashes and installed packages.
     *
     * <p>See {@link #setupCarrierConfigRules}, {@link #setupSimLoadedRules}, {@link
     * #setupInstalledPackages}.
     */
    private CarrierPrivilegesTracker createCarrierPrivilegesTracker() throws Exception {
        // Capture CarrierConfigChangeListener to emulate the carrier config change notification
        ArgumentCaptor<CarrierConfigManager.CarrierConfigChangeListener> listenerArgumentCaptor =
                ArgumentCaptor.forClass(CarrierConfigManager.CarrierConfigChangeListener.class);
        CarrierPrivilegesTracker cpt =
                new CarrierPrivilegesTracker(
                        mTestableLooper.getLooper(), mPhone, mContext, mFeatureFlags);
        verify(mCarrierConfigManager).registerCarrierConfigChangeListener(any(),
                listenerArgumentCaptor.capture());
        mCarrierConfigChangeListener = listenerArgumentCaptor.getAllValues().get(0);
        mTestableLooper.processAllMessages();

        // Ensure that the CPT has finished initialization on the WorkerThread.
        // Yes, this is leaking some implementation details.
        CountDownLatch latch = new CountDownLatch(1);
        WorkerThread.getExecutor().execute(latch::countDown);
        latch.await(INIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        return cpt;
    }

    private void setupCarrierPrivilegesTrackerWithCarrierConfigUids() throws Exception {
        setupCarrierConfigRules(
                carrierConfigRuleString(getHash(CERT_1)), carrierConfigRuleString(getHash(CERT_2)));
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2),
                new PackageCertInfo(PACKAGE_3, CERT_3, USER_1, UID_3));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();
    }

    private void setupCarrierPrivilegesTrackerWithSimLoadedUids() throws Exception {
        setupSimLoadedRules(ruleWithHashOnly(getHash(CERT_1)), ruleWithHashOnly(getHash(CERT_2)));
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2),
                new PackageCertInfo(PACKAGE_3, CERT_3, USER_1, UID_3));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();
    }

    private void verifyCurrentState(Set<String> expectedPackageNames, int[] expectedUids) {
        assertEquals(
                expectedPackageNames, mCarrierPrivilegesTracker.getPackagesWithCarrierPrivileges());
        for (String packageName : expectedPackageNames) {
            assertEquals(
                    CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                    mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(packageName));
        }
        for (int uid : expectedUids) {
            assertEquals(
                    CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                    mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(uid));
        }
    }

    private void verifyCarrierPrivilegesChangedUpdates(
            List<Pair<Set<String>, Set<Integer>>> expectedUpdates) {
        if (expectedUpdates.isEmpty()) {
            verify(mTelephonyRegistryManager, never())
                    .notifyCarrierPrivilegesChanged(anyInt(), any(), any());
        } else {
            InOrder inOrder = inOrder(mTelephonyRegistryManager);
            for (Pair<Set<String>, Set<Integer>> expectedUpdate : expectedUpdates) {
                // By looking at TelephonyRegistryManager, we can see the full flow as it evolves.
                inOrder.verify(mTelephonyRegistryManager)
                        .notifyCarrierPrivilegesChanged(
                                eq(PHONE_ID),
                                eq(expectedUpdate.first),
                                eq(expectedUpdate.second));
            }
        }
    }

    private void verifyCarrierServicesChangedUpdates(List<Pair<String, Integer>> expectedUpdates) {
        if (expectedUpdates.isEmpty()) {
            verify(mTelephonyRegistryManager, never())
                    .notifyCarrierPrivilegesChanged(anyInt(), any(), any());
        } else {
            InOrder inOrder = inOrder(mTelephonyRegistryManager);
            for (Pair<String, Integer> expectedUpdate : expectedUpdates) {
                // By looking at TelephonyRegistryManager, we can see the full flow as
                // it evolves.
                inOrder.verify(mTelephonyRegistryManager)
                        .notifyCarrierServiceChanged(
                                eq(PHONE_ID), eq(expectedUpdate.first), eq(expectedUpdate.second));
            }
        }
    }

    @Test
    public void testCarrierConfigChange_UsesMessageInsteadOfRunnable() throws Exception {
        setupCarrierPrivilegesTrackerWithCarrierConfigUids();

        // Trigger the carrier config change
        sendCarrierConfigChanged(SUB_ID, PHONE_ID);

        // Wait for the WorkerThread to process the forwarded message
        CountDownLatch latch = new CountDownLatch(1);
        WorkerThread.getExecutor().execute(latch::countDown);
        latch.await(5000, TimeUnit.MILLISECONDS);

        // Get the MainThreadHandler to check its queue
        Field handlerField = CarrierPrivilegesTracker.class.getDeclaredField("mMainThreadHandler");
        handlerField.setAccessible(true);
        Handler handler = (Handler) handlerField.get(mCarrierPrivilegesTracker);

        // Verify that the event was routed as a Message, not just a raw Runnable
        // ACTION_CARRIER_CONFIG_CHANGE is 13
        assertTrue("CarrierConfig updates should be routed via message to avoid data race",
                handler.hasMessages(13));

        mTestableLooper.processAllMessages();

        // Verify that processing the message maintains the correct state
        verifyCurrentState(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS);
    }

    @Test
    public void testDump() throws Exception {
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        Field handlerField = CarrierPrivilegesTracker.class.getDeclaredField("mMainThreadHandler");
        handlerField.setAccessible(true);
        Handler handler = (Handler) handlerField.get(mCarrierPrivilegesTracker);

        // Test dump from main thread
        StringWriter stringWriterMain = new StringWriter();
        PrintWriter printWriterMain = new PrintWriter(stringWriterMain);
        handler.post(() -> {
            mCarrierPrivilegesTracker.dump(FileDescriptor.in, printWriterMain, new String[0]);
            printWriterMain.flush();
        });
        mTestableLooper.processAllMessages();
        assertTrue("Dump should contain valid data when called from main thread",
                stringWriterMain.toString().contains("CarrierPrivilegesTracker - phoneId:"));

        // Test dump from another thread
        StringWriter stringWriterOther = new StringWriter();
        PrintWriter printWriterOther = new PrintWriter(stringWriterOther);

        WorkerThread.getExecutor().execute(() -> {
            mCarrierPrivilegesTracker.dump(FileDescriptor.in, printWriterOther, new String[0]);
            printWriterOther.flush();
        });

        // Post a canary to the main thread after the dump task.
        // Because WorkerThread uses a single-thread executor by default, this canary
        // is guaranteed to be queued only after dump() has returned (which means
        // ACTION_DUMP was successfully processed by the main thread).
        CountDownLatch canaryLatch = new CountDownLatch(1);
        WorkerThread.getExecutor().execute(() -> {
            handler.post(canaryLatch::countDown);
        });

        // Pump the message queue until the canary runs, unblocking dump() in the process.
        // We must loop because TestableLooper.processAllMessages() is non-blocking.
        long start = System.currentTimeMillis();
        while (canaryLatch.getCount() > 0
                && (System.currentTimeMillis() - start) < MAX_WAIT_TIME_MS) {
            mTestableLooper.processAllMessages();
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                // Ignore
            }
        }

        assertEquals("Dump thread timed out", 0, canaryLatch.getCount());

        assertTrue("Dump should contain valid data when called from another thread",
                stringWriterOther.toString().contains("CarrierPrivilegesTracker - phoneId:"));
    }

    @Test
    public void testCarrierConfigUpdated() throws Exception {
        // Start with packages installed and no certs
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();
        setupCarrierConfigRules(
                carrierConfigRuleString(getHash(CERT_1)), carrierConfigRuleString(getHash(CERT_2)));

        sendCarrierConfigChanged(SUB_ID, PHONE_ID);
        mTestableLooper.processAllMessages();

        verifyCurrentState(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET)));
    }

    @Test
    public void testCarrierConfigUpdatedMismatchedSlotIndex() throws Exception {
        // Start with privileges. Incorrect phoneId shouldn't affect certs
        setupCarrierPrivilegesTrackerWithCarrierConfigUids();

        sendCarrierConfigChanged(SUB_ID, PHONE_ID_INCORRECT);
        mTestableLooper.processAllMessages();

        verifyCurrentState(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET)));
    }

    @Test
    public void testCarrierConfigUpdatedInvalidSubId() throws Exception {
        // Start with privileges, verify clearing certs clears UIDs
        setupCarrierPrivilegesTrackerWithCarrierConfigUids();

        sendCarrierConfigChanged(INVALID_SUBSCRIPTION_ID, PHONE_ID);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(), new int[0]);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(
                        new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET),
                        new Pair<>(Set.of(), Set.of())));
    }

    @Test
    public void testCarrierConfigUpdatedNotIdentifiedCarrier() throws Exception {
        // Start with privileges, verify clearing certs clears UIDs
        setupCarrierPrivilegesTrackerWithCarrierConfigUids();

        mCarrierConfigs.putBoolean(KEY_CARRIER_CONFIG_APPLIED_BOOL, false);
        when(mCarrierConfigManager.getConfigForSubId(eq(SUB_ID), any()))
                .thenReturn(mCarrierConfigs);

        sendCarrierConfigChanged(SUB_ID, PHONE_ID);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(), new int[0]);
        verifyCarrierPrivilegesChangedUpdates(List.of(new Pair<>(Set.of(), Set.of())));
    }

    @Test
    public void testCarrierConfigUpdatedExplicitPackageNames() throws Exception {
        // Start with privileges specified just by wildcard certificate hashes, verify specifying
        // package names clears privileges on UIDs that don't match the updated rules.
        setupCarrierPrivilegesTrackerWithCarrierConfigUids();

        // Package 1 keeps its privileges by matching the first rule; the second rule no longer
        // matches package 2.
        setupCarrierConfigRules(
                carrierConfigRuleString(getHash(CERT_1), PACKAGE_1),
                carrierConfigRuleString(getHash(CERT_2), PACKAGE_1));

        sendCarrierConfigChanged(SUB_ID, PHONE_ID);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(PACKAGE_1), new int[] {UID_1});
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(PACKAGE_1), Set.of(UID_1))));

        // Give package 2 privileges again.
        setupCarrierConfigRules(
                carrierConfigRuleString(getHash(CERT_1), PACKAGE_1),
                carrierConfigRuleString(getHash(CERT_2), PACKAGE_1, PACKAGE_2));

        sendCarrierConfigChanged(SUB_ID, PHONE_ID);
        mTestableLooper.processAllMessages();

        verifyCurrentState(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET)));
    }

    @Test
    public void testSimCardStateChanged() throws Exception {
        // Start with packages installed and no certs
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        setupSimLoadedRules(ruleWithHashOnly(getHash(CERT_1)), ruleWithHashOnly(getHash(CERT_2)));

        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_LOADED);
        mTestableLooper.processAllMessages();

        verifyCurrentState(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET)));
    }

    @Test
    public void testSimApplicationStateChanged() throws Exception {
        // Start with packages installed and no certs
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        setupSimLoadedRules(ruleWithHashOnly(getHash(CERT_1)), ruleWithHashOnly(getHash(CERT_2)));

        sendSimApplicationStateChangedIntent(PHONE_ID, SIM_STATE_LOADED);
        mTestableLooper.processAllMessages();

        verifyCurrentState(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET)));
    }

    @Test
    public void testSimStateChangedWithoutIccCard() throws Exception {
        // Start with privileges, verify no Icc Card clears UIDs
        setupCarrierPrivilegesTrackerWithSimLoadedUids();

        when(mTelephonyManager.hasIccCard(PHONE_ID)).thenReturn(false);

        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_LOADED);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(), new int[0]);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(
                        new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET),
                        new Pair<>(Set.of(), Set.of())));
    }

    @Test
    public void testSimStateChangedMismatchedSlotIndex() throws Exception {
        // Start with privileges. Incorrect phoneId shouldn't affect certs
        setupCarrierPrivilegesTrackerWithSimLoadedUids();

        when(mTelephonyManager.hasIccCard(PHONE_ID)).thenReturn(false);

        sendSimCardStateChangedIntent(PHONE_ID_INCORRECT, SIM_STATE_LOADED);
        mTestableLooper.processAllMessages();

        verifyCurrentState(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET)));
    }

    // TODO(b/232273884): turn UT case on when grace period is on
    @Ignore
    public void testSimStateChangedSimStateNotReady() throws Exception {
        // Start with privileges, verify clearing certs clears UIDs
        setupCarrierPrivilegesTrackerWithSimLoadedUids();

        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_NOT_READY);
        mTestableLooper.processAllMessages();

        // Immediately check current state, nothing should change
        verifyCurrentState(Set.of(PACKAGE_1, PACKAGE_2), new int[]{UID_1, UID_2});

        // Wait for 30 seconds
        moveTimeForward(TimeUnit.SECONDS.toMillis(30));
        mTestableLooper.processAllMessages();

        // Check again, the carrier privileges should be emptied
        verifyCurrentState(Set.of(), new int[0]);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(
                        new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET),
                        new Pair<>(Set.of(), Set.of())));
    }

    // TODO(b/232273884): turn UT case on when grace period is on
    @Ignore
    public void testSimStateChangedSimStateAbsentThenLoadedWithSameRules() throws Exception {
        // Start with privileges
        setupCarrierPrivilegesTrackerWithSimLoadedUids();
        // CPT initialization process may trigger notification, remove the interfere here
        reset(mTelephonyRegistryManager);

        // SIM is removed
        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_ABSENT);
        mTestableLooper.processAllMessages();


        // Wait for 20 seconds and the same SIM is inserted
        moveTimeForward(TimeUnit.SECONDS.toMillis(20));
        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_LOADED);
        mTestableLooper.processAllMessages();
        // Wait for another 20 seconds
        moveTimeForward(TimeUnit.SECONDS.toMillis(20));

        // verify all carrier privileges should remain, no CP change notified
        verifyCurrentState(Set.of(PACKAGE_1, PACKAGE_2), new int[]{UID_1, UID_2});
        verifyCarrierPrivilegesChangedUpdates(List.of());
    }

    @Test
    public void testSimStateChangedSimStateAbsentForever() throws Exception {
        // Start with privileges
        setupCarrierPrivilegesTrackerWithSimLoadedUids();
        // CPT initialization process may trigger notification, remove the interfere here
        reset(mTelephonyRegistryManager);

        // SIM is removed
        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_ABSENT);
        mTestableLooper.processAllMessages();

        // Wait for 30 seconds
        moveTimeForward(TimeUnit.SECONDS.toMillis(30));
        mTestableLooper.processAllMessages();

        // verify the carrier privileges should be emptied
        verifyCurrentState(Set.of(), new int[0]);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(), Set.of())));
    }

    @Test
    public void testSimStateChangedSimStateNotReadyForever() throws Exception {
        // Start with privileges
        setupCarrierPrivilegesTrackerWithSimLoadedUids();
        // CPT initialization process may trigger notification, remove the interfere here
        reset(mTelephonyRegistryManager);

        // eSIM profile disabled and leave in state SIM_STATE_NOT_READY
        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_NOT_READY);
        mTestableLooper.processAllMessages();

        // Wait for 30 seconds
        moveTimeForward(TimeUnit.SECONDS.toMillis(30));
        mTestableLooper.processAllMessages();

        // verify the carrier privileges should be emptied
        verifyCurrentState(Set.of(), new int[0]);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(), Set.of())));
    }

    // TODO(b/232273884): turn UT case on when grace period is on
    @Ignore
    public void testSimStateChangedSimStateAbsentThenLoadedWithUpdatedRules() throws Exception {
        // Start with privileges
        setupCarrierPrivilegesTrackerWithSimLoadedUids();
        reset(mTelephonyRegistryManager);

        // SIM is removed
        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_ABSENT);
        mTestableLooper.processAllMessages();


        // Wait for 20 seconds and a different SIM is inserted
        moveTimeForward(TimeUnit.SECONDS.toMillis(20));
        setupSimLoadedRules(ruleWithHashOnly(getHash(CERT_1)));
        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_LOADED);
        mTestableLooper.processAllMessages();
        // Wait for another 20 seconds
        moveTimeForward(TimeUnit.SECONDS.toMillis(20));

        // Carrier privileges should be updated and CP change should be notified
        verifyCurrentState(Set.of(PACKAGE_1), new int[] {UID_1});
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(PACKAGE_1), Set.of(UID_1))));
    }

    @Test
    public void testSimStateChangedSimStateReadyThenLoaded() throws Exception {
        // Start with privileges (from carrier config)
        setupCarrierPrivilegesTrackerWithCarrierConfigUids();

        ResolveInfo pkg1ResolveInfo = new ResolveInfoBuilder().setActivity(PACKAGE_1).build();
        ResolveInfo pkg2ResolveInfo = new ResolveInfoBuilder().setActivity(PACKAGE_2).build();
        when(mPackageManager.queryBroadcastReceiversAsUser(any(), anyInt(),
                anyInt())).thenReturn(
                List.of(pkg1ResolveInfo, pkg2ResolveInfo));

        // SIM is READY
        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_READY);
        mTestableLooper.processAllMessages();

        assertEquals(Collections.emptyList(),
                mCarrierPrivilegesTracker.getCarrierPackageNamesForIntent(
                        new Intent(CarrierService.CARRIER_SERVICE_INTERFACE)));
        assertEquals(CARRIER_PRIVILEGE_STATUS_RULES_NOT_LOADED,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_1));
        assertEquals(Collections.EMPTY_SET,
                mCarrierPrivilegesTracker.getPackagesWithCarrierPrivileges());
        assertEquals(CARRIER_PRIVILEGE_STATUS_RULES_NOT_LOADED,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1));

        // SIM is LOADED
        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_LOADED);
        mTestableLooper.processAllMessages();

        assertEquals(List.of(PACKAGE_1, PACKAGE_2),
                mCarrierPrivilegesTracker.getCarrierPackageNamesForIntent(
                        new Intent(CarrierService.CARRIER_SERVICE_INTERFACE)));
        assertEquals(CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_1));
        assertEquals(PRIVILEGED_PACKAGES,
                mCarrierPrivilegesTracker.getPackagesWithCarrierPrivileges());
        assertEquals(CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1));
    }

    @Test
    public void testSimStateChangedExplicitPackageNames() throws Exception {
        // Start with privileges specified just by wildcard certificate hashes, verify specifying
        // package names clears privileges on UIDs that don't match the updated rules.
        setupCarrierPrivilegesTrackerWithSimLoadedUids();

        // Package 1 keeps its privileges by matching the first rule; the second rule no longer
        // matches package 2.
        setupSimLoadedRules(
                ruleWithHashAndPackage(getHash(CERT_1), PACKAGE_1),
                ruleWithHashAndPackage(getHash(CERT_2), PACKAGE_1));

        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_LOADED);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(PACKAGE_1), new int[] {UID_1});
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(PACKAGE_1), Set.of(UID_1))));

        // Give package 2 privileges again.
        setupSimLoadedRules(
                ruleWithHashAndPackage(getHash(CERT_1), PACKAGE_1),
                ruleWithHashAndPackage(getHash(CERT_2), PACKAGE_1),
                ruleWithHashAndPackage(getHash(CERT_2), PACKAGE_2));

        sendSimCardStateChangedIntent(PHONE_ID, SIM_STATE_LOADED);
        mTestableLooper.processAllMessages();

        verifyCurrentState(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET)));
    }

    @Test
    public void testPackageAdded() throws Exception {
        // Start with certs and no packages installed
        setupCarrierConfigRules(carrierConfigRuleString(getHash(CERT_1)));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        setupInstalledPackages(new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1));

        sendPackageChangedIntent(Intent.ACTION_PACKAGE_ADDED, PACKAGE_1);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(PACKAGE_1), new int[] {UID_1});
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(PACKAGE_1), Set.of(UID_1))));
    }

    @Test
    public void testPackageAddedMultipleUsers() throws Exception {
        // Start with certs and no packages installed
        setupCarrierConfigRules(
                carrierConfigRuleString(getHash(CERT_1)), carrierConfigRuleString(getHash(CERT_2)));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_1, CERT_2, USER_2, UID_2));

        sendPackageChangedIntent(Intent.ACTION_PACKAGE_ADDED, PACKAGE_1);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(PACKAGE_1), PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(PACKAGE_1), PRIVILEGED_UIDS_SET)));
    }

    @Test
    public void testPackageReplaced() throws Exception {
        // Start with certs and an unmatched package
        setupCarrierConfigRules(
                carrierConfigRuleString(getHash(CERT_1)), carrierConfigRuleString(getHash(CERT_2)));
        setupInstalledPackages(new PackageCertInfo(PACKAGE_1, CERT_3, USER_1, UID_1));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_1, CERT_2, USER_2, UID_2));

        sendPackageChangedIntent(Intent.ACTION_PACKAGE_REPLACED, PACKAGE_1);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(PACKAGE_1), PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(PACKAGE_1), PRIVILEGED_UIDS_SET)));
    }

    @Test
    public void testPackageAddedOrReplacedNoSignatures() throws Exception {
        // Start with certs and packages installed
        setupCarrierConfigRules(
                carrierConfigRuleString(getHash(CERT_1)), carrierConfigRuleString(getHash(CERT_2)));
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        // Update PACKAGE_1 to have no signatures
        PackageInfo pkg = new PackageInfo();
        pkg.packageName = PACKAGE_1;
        when(mPackageManager.getPackageInfoAsUser(eq(PACKAGE_1), eq(PM_FLAGS), anyInt()))
                .thenReturn(pkg);

        sendPackageChangedIntent(Intent.ACTION_PACKAGE_ADDED, PACKAGE_1);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(PACKAGE_2), new int[] {UID_2});
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(PACKAGE_2), Set.of(UID_2))));
    }

    @Test
    public void testPackageAddedOrReplacedSignatureChanged() throws Exception {
        // Start with certs and packages installed
        setupCarrierConfigRules(
                carrierConfigRuleString(getHash(CERT_1)), carrierConfigRuleString(getHash(CERT_2)));
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        // Update PACKAGE_1 to have a different signature
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_3, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2));

        sendPackageChangedIntent(Intent.ACTION_PACKAGE_ADDED, PACKAGE_1);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(PACKAGE_2), new int[] {UID_2});
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(PACKAGE_2), Set.of(UID_2))));
    }

    @Test
    public void testPackageRemoved() throws Exception {
        // Start with certs and packages installed
        setupCarrierConfigRules(
                carrierConfigRuleString(getHash(CERT_1)), carrierConfigRuleString(getHash(CERT_2)));
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        sendPackageChangedIntent(Intent.ACTION_PACKAGE_REMOVED, PACKAGE_1);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(PACKAGE_2), new int[] {UID_2});
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(PACKAGE_2), Set.of(UID_2))));
    }

    @Test
    public void testPackageRemovedNoChanges() throws Exception {
        // Start with packages installed and no certs
        setupInstalledPackages(new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        sendPackageChangedIntent(Intent.ACTION_PACKAGE_REMOVED, PACKAGE_1);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(), new int[0]);
        verifyCarrierPrivilegesChangedUpdates(List.of());
    }

    @Test
    public void testPackageDisabledAndThenEnabled() throws Exception {
        // Start with certs and packages installed
        setupSimLoadedRules(ruleWithHashOnly(getHash(CERT_1)));
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2));
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_1), anyInt())).thenReturn(UID_1);
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_2), anyInt())).thenReturn(UID_2);
        ResolveInfo resolveInfoPkg1 = new ResolveInfoBuilder().setService(PACKAGE_1).build();
        doReturn(List.of(resolveInfoPkg1))
                .when(mPackageManager)
                .queryIntentServicesAsUser(any(), anyInt(), anyInt());
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        // Package_1 is disabled
        when(mPackageManager.getApplicationEnabledSetting(eq(PACKAGE_1))).thenReturn(
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER);
        doReturn(List.of()).when(
                mPackageManager).queryIntentServicesAsUser(any(), anyInt(), anyInt());
        sendPackageChangedIntent(Intent.ACTION_PACKAGE_CHANGED, PACKAGE_1);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(), new int[0]);
        verifyCarrierPrivilegesChangedUpdates(List.of(new Pair<>(Set.of(), Set.of())));
        verifyCarrierServicesChangedUpdates(List.of(new Pair<>(null, -1)));

        // Package_1 is re-enabled
        when(mPackageManager.getApplicationEnabledSetting(eq(PACKAGE_1))).thenReturn(
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        doReturn(List.of(resolveInfoPkg1)).when(
                mPackageManager).queryIntentServicesAsUser(any(), anyInt(), anyInt());
        sendPackageChangedIntent(Intent.ACTION_PACKAGE_CHANGED, PACKAGE_1);
        mTestableLooper.processAllMessages();

        verifyCurrentState(Set.of(PACKAGE_1), new int[] {UID_1});
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(Set.of(PACKAGE_1), Set.of(UID_1))));
        verifyCarrierServicesChangedUpdates(List.of(new Pair<>(PACKAGE_1, UID_1)));
    }

    @Test
    public void testSetCarrierTestOverrideWithEmptyRule() throws Exception {
        // Start with PACKAGE_1 & PACKAGE_2 installed and have privileges from CarrierConfig
        setupCarrierPrivilegesTrackerWithCarrierConfigUids();

        // Set test override with EMPTY rule
        mCarrierPrivilegesTracker.setTestOverrideCarrierPrivilegeRules("");
        mTestableLooper.processAllMessages();

        // Expect no package will have privilege at last
        verifyCurrentState(Set.of(), new int[0]);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(
                        new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET),
                        new Pair<>(Set.of(), Set.of())));

        // Set test override with null rule to revoke previous test override
        mCarrierPrivilegesTracker.setTestOverrideCarrierPrivilegeRules(null);
        mTestableLooper.processAllMessages();

        // Expect all privileges from Carrier Config come back
        verifyCurrentState(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET)));
    }

    @Test
    public void testSetCarrierTestOverrideWithNonEmptyRule() throws Exception {
        // Start with PACKAGE_1 & PACKAGE_2 installed and have privileges from UICC
        setupCarrierPrivilegesTrackerWithSimLoadedUids();

        // Set test override with non-EMPTY rule (PACKAGE_3)
        mCarrierPrivilegesTracker.setTestOverrideCarrierPrivilegeRules(getHash(CERT_3));
        mTestableLooper.processAllMessages();

        // Expect only PACKAGE_3 will have privilege at last
        verifyCurrentState(Set.of(PACKAGE_3), new int[]{UID_3});
        verifyCarrierPrivilegesChangedUpdates(
                List.of(
                        new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET),
                        new Pair<>(Set.of(PACKAGE_3), Set.of(UID_3))));


        // Set test override with null rule to revoke previous test override
        mCarrierPrivilegesTracker.setTestOverrideCarrierPrivilegeRules(null);
        mTestableLooper.processAllMessages();

        // Expect all privileges from UICC come back
        verifyCurrentState(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS);
        verifyCarrierPrivilegesChangedUpdates(
                List.of(new Pair<>(PRIVILEGED_PACKAGES, PRIVILEGED_UIDS_SET)));
    }

    @Test
    public void testGetCarrierPackageNameForIntent() throws Exception {
        // Only packages with CERT_1 have carrier privileges
        setupCarrierConfigRules(carrierConfigRuleString(getHash(CERT_1)));
        // Setup all odd packages privileged, even packages not
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2),
                new PackageCertInfo(PACKAGE_3, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_4, CERT_2, USER_1, UID_2),
                new PackageCertInfo(PACKAGE_5, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_6, CERT_2, USER_1, UID_2),
                new PackageCertInfo(PACKAGE_7, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_8, CERT_2, USER_1, UID_2));

        ResolveInfo privilegeBroadcast = new ResolveInfoBuilder().setActivity(PACKAGE_1).build();
        ResolveInfo noPrivilegeBroadcast = new ResolveInfoBuilder().setActivity(PACKAGE_2).build();
        when(mPackageManager.queryBroadcastReceiversAsUser(any(), anyInt(),
                anyInt())).thenReturn(
                List.of(privilegeBroadcast, noPrivilegeBroadcast));

        ResolveInfo privilegeActivity = new ResolveInfoBuilder().setActivity(PACKAGE_3).build();
        ResolveInfo noPrivilegeActivity = new ResolveInfoBuilder().setActivity(PACKAGE_4).build();
        when(mPackageManager.queryIntentActivitiesAsUser(any(), anyInt(), anyInt())).thenReturn(
                List.of(privilegeActivity, noPrivilegeActivity));

        ResolveInfo privilegeService = new ResolveInfoBuilder().setService(PACKAGE_5).build();
        ResolveInfo noPrivilegeService = new ResolveInfoBuilder().setService(PACKAGE_6).build();
        // Use doReturn instead of when/thenReturn which has NPE with unknown reason
        doReturn(List.of(privilegeService, noPrivilegeService)).when(
                mPackageManager).queryIntentServicesAsUser(any(), anyInt(), anyInt());

        ResolveInfo privilegeProvider = new ResolveInfoBuilder().setProvider(PACKAGE_7).build();
        ResolveInfo noPrivilegeProvider = new ResolveInfoBuilder().setProvider(PACKAGE_8).build();
        when(mPackageManager.queryIntentContentProvidersAsUser(any(), anyInt(), anyInt()))
                .thenReturn(List.of(privilegeProvider, noPrivilegeProvider));

        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();
        Intent intent = new Intent(CarrierService.CARRIER_SERVICE_INTERFACE);
        List<String> carrierPackageNames =
                mCarrierPrivilegesTracker.getCarrierPackageNamesForIntent(intent);
        mTestableLooper.processAllMessages();

        // Order of the result packages doesn't matter. Comparing the Set instead of the List
        assertEquals(Set.of(PACKAGE_1, PACKAGE_3, PACKAGE_5, PACKAGE_7),
                new HashSet<>(carrierPackageNames));
    }

    @Test
    public void testGetCarrierService_haveCarrierServiceWithSimCarrierPrivileges()
            throws Exception {
        // Package 1 has SIM loaded rules, making it eligible for carrier service bindings
        setupSimLoadedRules(ruleWithHashOnly(getHash(CERT_1)));
        // Package 2 has only carrier-config based rules, which is insufficient for carrier services
        setupCarrierConfigRules(carrierConfigRuleString(getHash(CERT_2)));
        // Setup all odd packages privileged, even packages not
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2),
                new PackageCertInfo(PACKAGE_3, CERT_1, USER_1, UID_1));
        // Two declared CarrierService, only PACKAGE_1 has carrier privileges
        ResolveInfo privilegeService = new ResolveInfoBuilder().setService(PACKAGE_1).build();
        ResolveInfo noPrivilegeService = new ResolveInfoBuilder().setService(PACKAGE_2).build();
        // Use doReturn instead of when/thenReturn which has NPE with unknown reason
        doReturn(List.of(privilegeService, noPrivilegeService)).when(
                mPackageManager).queryIntentServicesAsUser(any(), anyInt(), anyInt());
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_1), anyInt())).thenReturn(UID_1);
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_2), anyInt())).thenReturn(UID_2);
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_3), anyInt())).thenReturn(UID_1);

        // Get CS package name for the first time
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();
        String carrierServicePackageName = mCarrierPrivilegesTracker.getCarrierServicePackageName();
        int carrierServiceUid = mCarrierPrivilegesTracker.getCarrierServicePackageUid();
        mTestableLooper.processAllMessages();

        // Package manager should be queried from
        verify(mPackageManager).queryIntentServicesAsUser(any(), anyInt(), anyInt());
        assertEquals(PACKAGE_1, carrierServicePackageName);
        assertEquals(UID_1, carrierServiceUid);

        reset(mPackageManager);
        // Get CS again
        carrierServicePackageName = mCarrierPrivilegesTracker.getCarrierServicePackageName();
        carrierServiceUid = mCarrierPrivilegesTracker.getCarrierServicePackageUid();
        mTestableLooper.processAllMessages();

        // It should return the same result, but didn't query package manager
        verify(mPackageManager, never()).queryIntentServicesAsUser(any(), anyInt(), anyInt());
        assertEquals(PACKAGE_1, carrierServicePackageName);
        assertEquals(UID_1, carrierServiceUid);
    }

    @Test
    public void testGetCarrierService_haveCarrierServiceWithoutSimCarrierPrivileges()
            throws Exception {
        // Package 1 has no carrier privileges, package 2 has carrier-config based privileges, but
        // no matching certificate on the SIM.
        setupCarrierConfigRules(carrierConfigRuleString(getHash(CERT_2)));
        // Setup all odd packages privileged, even packages not
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2),
                new PackageCertInfo(PACKAGE_3, CERT_1, USER_1, UID_1));
        // Two declared CarrierService, only PACKAGE_1 has carrier privileges
        ResolveInfo service1 = new ResolveInfoBuilder().setService(PACKAGE_1).build();
        ResolveInfo service2 = new ResolveInfoBuilder().setService(PACKAGE_2).build();
        // Use doReturn instead of when/thenReturn which has NPE with unknown reason
        doReturn(List.of(service1, service2))
                .when(mPackageManager)
                .queryIntentServicesAsUser(any(), anyInt(), anyInt());
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_1), anyInt())).thenReturn(UID_1);
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_2), anyInt())).thenReturn(UID_2);
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_3), anyInt())).thenReturn(UID_1);

        // Verify that neither carrier service (no privileges, or carrier-config based privileges)
        // are accepted.
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();
        String carrierServicePackageName = mCarrierPrivilegesTracker.getCarrierServicePackageName();
        int carrierServiceUid = mCarrierPrivilegesTracker.getCarrierServicePackageUid();
        mTestableLooper.processAllMessages();

        verify(mPackageManager).queryIntentServicesAsUser(any(), anyInt(), anyInt());
        assertNull(carrierServicePackageName);
        assertEquals(Process.INVALID_UID, carrierServiceUid);
    }

    @Test
    public void testGetCarrierService_haveNoCarrierService() throws Exception {
        // Only packages with CERT_1 have carrier privileges
        setupCarrierConfigRules(carrierConfigRuleString(getHash(CERT_1)));
        // Setup all odd packages privileged, even packages not
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2),
                new PackageCertInfo(PACKAGE_3, CERT_1, USER_1, UID_1));
        // No CarrierService declared at all
        // Use doReturn instead of when/thenReturn which has NPE with unknown reason
        doReturn(List.of()).when(
                mPackageManager).queryIntentServicesAsUser(any(), anyInt(), anyInt());
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_1), anyInt())).thenReturn(UID_1);
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_2), anyInt())).thenReturn(UID_2);
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_3), anyInt())).thenReturn(UID_1);

        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();
        String carrierServicePackageName = mCarrierPrivilegesTracker.getCarrierServicePackageName();
        int carrierServiceUid = mCarrierPrivilegesTracker.getCarrierServicePackageUid();
        mTestableLooper.processAllMessages();

        assertNull(carrierServicePackageName);
        assertEquals(Process.INVALID_UID, carrierServiceUid);
        verify(mPackageManager).queryIntentServicesAsUser(any(), anyInt(), anyInt());
    }

    @Test
    public void testSetCarrierServiceOverride_noCarrierPrivileges() throws Exception {
        // Setup one package, without a matching cert to grant carrier privileges
        setupInstalledPackages(new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1));
        ResolveInfo carrierService = new ResolveInfoBuilder().setService(PACKAGE_1).build();

        doReturn(List.of(carrierService))
                .when(mPackageManager)
                .queryIntentServicesAsUser(any(), anyInt(), anyInt());
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_1), anyInt())).thenReturn(UID_1);

        // Set override, and verify the carrier service package was not set due to a lack of a
        // matching cert.
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();
        mCarrierPrivilegesTracker.setTestOverrideCarrierServicePackage(PACKAGE_1);
        mTestableLooper.processAllMessages();

        assertNull(mCarrierPrivilegesTracker.getCarrierServicePackageName());
        assertEquals(Process.INVALID_UID, mCarrierPrivilegesTracker.getCarrierServicePackageUid());
    }

    @Test
    public void testSetCarrierServiceOverride_withCarrierConfigCarrierPrivileges()
            throws Exception {
        // Setup two packages with matching carrier config certificates
        setupCarrierConfigRules(carrierConfigRuleString(getHash(CERT_1)));
        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_1, USER_1, UID_2));
        ResolveInfo service1 = new ResolveInfoBuilder().setService(PACKAGE_1).build();
        ResolveInfo service2 = new ResolveInfoBuilder().setService(PACKAGE_2).build();

        doReturn(List.of(service1, service2))
                .when(mPackageManager)
                .queryIntentServicesAsUser(any(), anyInt(), anyInt());
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_1), anyInt())).thenReturn(UID_1);
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_2), anyInt())).thenReturn(UID_2);

        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        // Set override, and verify the carrier service package was truly set.
        mCarrierPrivilegesTracker.setTestOverrideCarrierServicePackage(PACKAGE_1);
        mTestableLooper.processAllMessages();

        assertEquals(PACKAGE_1, mCarrierPrivilegesTracker.getCarrierServicePackageName());
        assertEquals(UID_1, mCarrierPrivilegesTracker.getCarrierServicePackageUid());

        // Set other package as override, and verify the carrier service package was truly set.
        mCarrierPrivilegesTracker.setTestOverrideCarrierServicePackage(PACKAGE_2);
        mTestableLooper.processAllMessages();

        assertEquals(PACKAGE_2, mCarrierPrivilegesTracker.getCarrierServicePackageName());
        assertEquals(UID_2, mCarrierPrivilegesTracker.getCarrierServicePackageUid());

        // Clear override, and verify that everything went back to null.
        mCarrierPrivilegesTracker.setTestOverrideCarrierServicePackage(null);
        mTestableLooper.processAllMessages();

        assertNull(mCarrierPrivilegesTracker.getCarrierServicePackageName());
        assertEquals(Process.INVALID_UID, mCarrierPrivilegesTracker.getCarrierServicePackageUid());
    }

    @Test
    public void testSetCarrierServiceOverride_invalidPackage() throws Exception {
        // Setup one package, without a matching cert to grant carrier privileges
        setupCarrierConfigRules(carrierConfigRuleString(getHash(CERT_1)));
        setupInstalledPackages(new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1));
        ResolveInfo carrierService = new ResolveInfoBuilder().setService(PACKAGE_1).build();

        doReturn(List.of(carrierService))
                .when(mPackageManager)
                .queryIntentServicesAsUser(any(), anyInt(), anyInt());
        when(mPackageManager.getPackageUidAsUser(eq(PACKAGE_1), anyInt())).thenReturn(UID_1);

        // Set override, and expect that an invalid package name would not be selected as the
        // carrier config service.
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();
        mCarrierPrivilegesTracker.setTestOverrideCarrierServicePackage("invalid.package");
        mTestableLooper.processAllMessages();

        assertNull(mCarrierPrivilegesTracker.getCarrierServicePackageName());
        assertEquals(Process.INVALID_UID, mCarrierPrivilegesTracker.getCarrierServicePackageUid());
    }

    private void sendCarrierConfigChanged(int subId, int phoneId) {
        mCarrierConfigChangeListener.onCarrierConfigChanged(phoneId, subId,
                TelephonyManager.UNKNOWN_CARRIER_ID, TelephonyManager.UNKNOWN_CARRIER_ID);
    }

    private void sendSimCardStateChangedIntent(int phoneId, int simState) {
        mContext.sendBroadcastAsUser(
                new Intent(TelephonyManager.ACTION_SIM_CARD_STATE_CHANGED)
                        .putExtra(EXTRA_SIM_STATE, simState)
                        .putExtra(PhoneConstants.PHONE_KEY, phoneId), UserHandle.ALL);
    }

    private void sendSimApplicationStateChangedIntent(int phoneId, int simState) {
        mContext.sendBroadcastAsUser(
                new Intent(TelephonyManager.ACTION_SIM_APPLICATION_STATE_CHANGED)
                        .putExtra(EXTRA_SIM_STATE, simState)
                        .putExtra(PhoneConstants.PHONE_KEY, phoneId), UserHandle.ALL);
    }

    private void sendPackageChangedIntent(String action, String pkgName) {
        mContext.sendBroadcastAsUser(
                new Intent(action, new Uri.Builder().path(pkgName).build()), UserHandle.ALL);
    }

    /** Returns the SHA-1 hash (as a hex String) for the given hex String. */
    private static String getHash(String hexString) throws Exception {
        MessageDigest sha1 = MessageDigest.getInstance(SHA_1);
        byte[] result = sha1.digest(IccUtils.hexStringToBytes(hexString));
        return IccUtils.bytesToHexString(result);
    }

    private class PackageCertInfo {
        public final String pkgName;
        public final String cert;
        public final UserInfo userInfo;
        public final int uid;

        PackageCertInfo(String pkgName, String cert, UserInfo userInfo, int uid) {
            this.pkgName = pkgName;
            this.cert = cert;
            this.userInfo = userInfo;
            this.uid = uid;
        }
    }

    /**
     * Utility class to build {@link ResolveInfo} for testing.
     */
    private static final class ResolveInfoBuilder {
        private ActivityInfo mActivityInfo;
        private ServiceInfo mServiceInfo;
        private ProviderInfo mProviderInfo;

        public ResolveInfoBuilder setActivity(String packageName) {
            mActivityInfo = new ActivityInfo();
            mActivityInfo.packageName = packageName;
            return this;
        }

        public ResolveInfoBuilder setService(String packageName) {
            mServiceInfo = new ServiceInfo();
            mServiceInfo.packageName = packageName;
            return this;
        }

        public ResolveInfoBuilder setProvider(String packageName) {
            mProviderInfo = new ProviderInfo();
            mProviderInfo.packageName = packageName;
            return this;
        }

        public ResolveInfo build() {
            ResolveInfo resolveInfo = new ResolveInfo();
            resolveInfo.activityInfo = mActivityInfo;
            resolveInfo.serviceInfo = mServiceInfo;
            resolveInfo.providerInfo = mProviderInfo;
            return resolveInfo;
        }
    }

    @Test
    public void testCarrierPrivilegeSegmentationDisabled_throwsException() throws Exception {
        when(mFeatureFlags.carrierPrivilegeSegmentation()).thenReturn(false);
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        assertThrows(
                UnsupportedOperationException.class,
                () -> mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 1));
        assertThrows(
                UnsupportedOperationException.class,
                () -> mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_1, 1));
    }

    @Test
    public void testGetCarrierPrivilegeStatusForPackageAndUid_withSegmentation() throws Exception {
        when(mFeatureFlags.carrierPrivilegeSegmentation()).thenReturn(true);

        MatrixCursor cursor =
                new MatrixCursor(
                        new String[] {
                            Telephony.CarrierPrivileges.COLUMN_PACKAGE_NAME,
                            Telephony.CarrierPrivileges.COLUMN_CERTIFICATE_HASH,
                            Telephony.CarrierPrivileges.COLUMN_ALLOWED_SEGMENTS
                        });
        cursor.addRow(
                new Object[] {
                    PACKAGE_1, IccUtils.hexStringToBytes(getHash(CERT_1)), "[1, 2]"
                });
        mFakeCarrierPrivilegesProvider.setCursor(cursor);

        setupInstalledPackages(
                new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1),
                new PackageCertInfo(PACKAGE_2, CERT_2, USER_1, UID_2));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        // Verify package status for PACKAGE_1 (has segment access 1 & 2, but no full privileges)
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_NO_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 1));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 2));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_NO_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 3));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_NO_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_2, 1));

        // Verify UID status for UID_1
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_NO_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_1));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_1, 1));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_1, 2));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_NO_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_1, 3));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_NO_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_2, 1));
    }

    @Test
    public void testGetCarrierPrivilegeStatusForPackageAndUid_fullPrivilegeSupercedesSegment()
            throws Exception {
        when(mFeatureFlags.carrierPrivilegeSegmentation()).thenReturn(true);

        setupCarrierConfigRules(carrierConfigRuleString(getHash(CERT_1)));
        setupInstalledPackages(new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        // PACKAGE_1 has full carrier privileges, so any segment check should return HAS_ACCESS
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 1));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 99));

        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_1));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_1, 1));
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForUid(UID_1, 99));
    }

    @Test
    public void testCarrierSegmentsUpdated() throws Exception {
        when(mFeatureFlags.carrierPrivilegeSegmentation()).thenReturn(true);

        setupInstalledPackages(new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        // Initially no segment rules
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_NO_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 1));

        // Update provider cursor with segment rules
        MatrixCursor cursor =
                new MatrixCursor(
                        new String[] {
                            Telephony.CarrierPrivileges.COLUMN_PACKAGE_NAME,
                            Telephony.CarrierPrivileges.COLUMN_CERTIFICATE_HASH,
                            Telephony.CarrierPrivileges.COLUMN_ALLOWED_SEGMENTS
                        });
        cursor.addRow(
                new Object[] {
                    PACKAGE_1, IccUtils.hexStringToBytes(getHash(CERT_1)), "[1]"
                });
        mFakeCarrierPrivilegesProvider.setCursor(cursor);

        // Notify content observer of change
        mCarrierPrivilegesTracker
                .getContentObserver()
                .dispatchChange(false, Telephony.CarrierPrivileges.CONTENT_URI);
        mTestableLooper.processAllMessages();

        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 1));
    }

    @Test
    public void testCarrierConfigUpdated_withSegmentation_refreshesSegmentedRules()
            throws Exception {
        when(mFeatureFlags.carrierPrivilegeSegmentation()).thenReturn(true);

        setupInstalledPackages(new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        // Initially no segment rules
        assertEquals(
                CARRIER_PRIVILEGE_STATUS_NO_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 1));

        // Update provider cursor with segment rules
        MatrixCursor cursor =
                new MatrixCursor(
                        new String[] {
                            Telephony.CarrierPrivileges.COLUMN_PACKAGE_NAME,
                            Telephony.CarrierPrivileges.COLUMN_CERTIFICATE_HASH,
                            Telephony.CarrierPrivileges.COLUMN_ALLOWED_SEGMENTS
                        });
        cursor.addRow(
                new Object[] {
                    PACKAGE_1, IccUtils.hexStringToBytes(getHash(CERT_1)), "[1]"
                });
        mFakeCarrierPrivilegesProvider.setCursor(cursor);

        // Send CarrierConfig change to refresh segmented rules
        sendCarrierConfigChanged(SUB_ID, PHONE_ID);
        mTestableLooper.processAllMessages();

        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 1));
    }

    @Test
    public void testCarrierConfigUpdated_withSegmentation_clearsSegmentedRulesOnSimRemoval()
            throws Exception {
        when(mFeatureFlags.carrierPrivilegeSegmentation()).thenReturn(true);

        MatrixCursor cursor =
                new MatrixCursor(
                        new String[] {
                            Telephony.CarrierPrivileges.COLUMN_PACKAGE_NAME,
                            Telephony.CarrierPrivileges.COLUMN_CERTIFICATE_HASH,
                            Telephony.CarrierPrivileges.COLUMN_ALLOWED_SEGMENTS
                        });
        cursor.addRow(
                new Object[] {
                    PACKAGE_1, IccUtils.hexStringToBytes(getHash(CERT_1)), "[1]"
                });
        mFakeCarrierPrivilegesProvider.setCursor(cursor);

        setupInstalledPackages(new PackageCertInfo(PACKAGE_1, CERT_1, USER_1, UID_1));
        mCarrierPrivilegesTracker = createCarrierPrivilegesTracker();

        assertEquals(
                CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 1));

        // SIM removed -> INVALID_SUBSCRIPTION_ID
        sendCarrierConfigChanged(INVALID_SUBSCRIPTION_ID, PHONE_ID);
        mTestableLooper.processAllMessages();

        assertEquals(
                CARRIER_PRIVILEGE_STATUS_NO_ACCESS,
                mCarrierPrivilegesTracker.getCarrierPrivilegeStatusForPackage(PACKAGE_1, 1));
    }

    private static class FakeCarrierPrivilegesProvider extends MockContentProvider {
        private MatrixCursor mCursor;

        public void setCursor(MatrixCursor cursor) {
            mCursor = cursor;
        }

        @Override
        public Cursor query(
                Uri uri,
                String[] projection,
                String selection,
                String[] selectionArgs,
                String sortOrder) {
            return mCursor;
        }
    }
}
