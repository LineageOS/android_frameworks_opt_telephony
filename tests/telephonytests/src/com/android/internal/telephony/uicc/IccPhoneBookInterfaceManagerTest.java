/*
 * Copyright (C) 2016 The Android Open Source Project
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
package com.android.internal.telephony.uicc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import android.content.ContentValues;
import android.os.AsyncResult;
import android.os.HandlerThread;
import android.os.Message;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telephony.SubscriptionManager;

import androidx.test.filters.SmallTest;

import com.android.internal.telephony.IccPhoneBookInterfaceManager;
import com.android.internal.telephony.IccProvider;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class IccPhoneBookInterfaceManagerTest extends TelephonyTest {
    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();
    // Mocked classes
    private AdnRecordCache mAdnRecordCache;
    private AdnRecord mAdnRecord;
    private SimPhonebookRecordCache mSimPhonebookRecordCache;
    private IccFileHandler mIccFileHandler;

    private IccPhoneBookInterfaceManager mIccPhoneBookInterfaceMgr;
    private IccPhoneBookInterfaceManagerHandler mIccPhoneBookInterfaceManagerHandler;
    private List<AdnRecord> mAdnList = Arrays.asList(mAdnRecord);

    private class IccPhoneBookInterfaceManagerHandler extends HandlerThread {

        private IccPhoneBookInterfaceManagerHandler(String name) {
            super(name);
        }

        @Override
        public void onLooperPrepared() {
            mIccPhoneBookInterfaceMgr = new IccPhoneBookInterfaceManager(mPhone);
            setReady(true);
        }
    }

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mAdnRecordCache = mock(AdnRecordCache.class);
        mAdnRecord = mock(AdnRecord.class);
        mSimPhonebookRecordCache = mock(SimPhonebookRecordCache.class);
        mIccFileHandler = mock(IccFileHandler.class);
        //APP_FAM_3GPP default mPhone is GSM
        doReturn(mSimRecords).when(mPhone).getIccRecords();
        doReturn(mAdnRecordCache).when(mSimRecords).getAdnCache();
        doReturn(mIccFileHandler).when(mPhone).getIccFileHandler();
        doReturn(true).when(mSubscriptionManager)
                .isSubscriptionAssociatedWithUser(anyInt(), any());

        doAnswer(new Answer<Void>() {
            @Override
            public Void answer(InvocationOnMock invocation) throws Throwable {
                Message response = (Message) invocation.getArguments()[2];
                //set result for load ADN EF
                AsyncResult.forMessage(response).result = mAdnList;
                response.sendToTarget();
                return null;
            }
        }).when(mAdnRecordCache).requestLoadAllAdnLike(anyInt(), anyInt(), (Message) any());

        doAnswer(invocation -> {
            Message response = (Message) invocation.getArguments()[0];
            //set result for load ADN EF
            AsyncResult.forMessage(response).result = mAdnList;
            response.sendToTarget();
            return null;
        }).when(mSimPhonebookRecordCache).requestLoadAllPbRecords((Message)any());

        doAnswer(invocation -> {
            Message response = (Message) invocation.getArguments()[1];
            AsyncResult.forMessage(response).result = new int[] {10, 20, 30};
            response.sendToTarget();
            return null;
        }).when(mIccFileHandler).getEFLinearRecordSize(anyInt(), any(Message.class));
        mIccPhoneBookInterfaceManagerHandler = new IccPhoneBookInterfaceManagerHandler(TAG);
        mIccPhoneBookInterfaceManagerHandler.start();

        waitUntilReady();
        replaceInstance(IccPhoneBookInterfaceManager.class,
                "mSimPbRecordCache", mIccPhoneBookInterfaceMgr, mSimPhonebookRecordCache);
    }

    @After
    public void tearDown() throws Exception {
        mIccPhoneBookInterfaceManagerHandler.quit();
        mIccPhoneBookInterfaceManagerHandler.join();
        mIccPhoneBookInterfaceManagerHandler = null;
        mIccPhoneBookInterfaceMgr = null;
        mSimPhonebookRecordCache = null;
        mAdnList = null;
        super.tearDown();
    }

    @Test
    @SmallTest
    public void testAdnEFLoadWithFailure() {
        doReturn(false).when(mSimPhonebookRecordCache).isEnabled();
        List<AdnRecord> adnListResult = mIccPhoneBookInterfaceMgr.getAdnRecordsInEf(
                IccConstants.EF_ADN);
        assertEquals(mAdnList, adnListResult);
        //mock a ADN Ef load failure
        doAnswer(new Answer<Void>() {
            @Override
            public Void answer(InvocationOnMock invocation) throws Throwable {
                Message response = (Message) invocation.getArguments()[2];
                AsyncResult.forMessage(response).exception = new RuntimeException();
                response.sendToTarget();
                return null;
            }
        }).when(mAdnRecordCache).requestLoadAllAdnLike(anyInt(), anyInt(), (Message) any());
        List<AdnRecord> adnListResultNew = mIccPhoneBookInterfaceMgr.getAdnRecordsInEf(
                IccConstants.EF_ADN);
        //the later read return null due to exception
        assertNull(adnListResultNew);
        //verify the previous read is not got affected
        assertEquals(mAdnList, adnListResult);
    }

    @Test
    @SmallTest
    public void testAdnEFLoadByPbCacheWithFailure() {
        doReturn(true).when(mSimPhonebookRecordCache).isEnabled();
        List<AdnRecord> adnListResult = mIccPhoneBookInterfaceMgr.getAdnRecordsInEf(
                IccConstants.EF_ADN);
        assertEquals(mAdnList, adnListResult);
        //mock a ADN Ef load failure
        doAnswer(invocation -> {
            Message response = (Message) invocation.getArguments()[0];
            AsyncResult.forMessage(response).exception = new RuntimeException();
            response.sendToTarget();
            return null;
        }).when(mSimPhonebookRecordCache).requestLoadAllPbRecords((Message) any());
        List<AdnRecord> adnListResultNew = mIccPhoneBookInterfaceMgr.getAdnRecordsInEf(
                IccConstants.EF_ADN);
        //the later read return null due to exception
        assertNull(adnListResultNew);
        //verify the previous read is not got affected
        assertEquals(mAdnList, adnListResult);
    }

    @Test
    @SmallTest
    @EnableFlags(Flags.FLAG_SIM_PHONEBOOK_MULTI_USER_ISOLATION)
    public void testGetAdnRecordsInEfThrowsSecurityExceptionForUnassociatedUser() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS);
        doReturn(1).when(mPhone).getSubId();
        doReturn(false).when(mSubscriptionManager)
                .isSubscriptionAssociatedWithUser(anyInt(), any());

        assertThrows(SecurityException.class,
                () -> mIccPhoneBookInterfaceMgr.getAdnRecordsInEf(IccConstants.EF_ADN));
    }

    @Test
    @SmallTest
    @EnableFlags(Flags.FLAG_SIM_PHONEBOOK_MULTI_USER_ISOLATION)
    public void testUpdateAdnRecordsInEfBySearchThrowsSecurityExceptionForUnassociatedUser() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.WRITE_CONTACTS);
        doReturn(1).when(mPhone).getSubId();
        doReturn(false).when(mSubscriptionManager)
                .isSubscriptionAssociatedWithUser(anyInt(), any());

        assertThrows(SecurityException.class,
                () -> mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfBySearchForSubscriber(
                        IccConstants.EF_ADN, new ContentValues(), null));
    }

    @Test
    @SmallTest
    @EnableFlags(Flags.FLAG_SIM_PHONEBOOK_MULTI_USER_ISOLATION)
    public void testUpdateAdnRecordsInEfByIndexThrowsSecurityExceptionForUnassociatedUser() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.WRITE_CONTACTS);
        doReturn(1).when(mPhone).getSubId();
        doReturn(false).when(mSubscriptionManager)
                .isSubscriptionAssociatedWithUser(anyInt(), any());

        assertThrows(SecurityException.class,
                () -> mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfByIndex(
                        IccConstants.EF_ADN, new ContentValues(), 1, null));
    }

    @Test
    @SmallTest
    @EnableFlags(Flags.FLAG_SIM_PHONEBOOK_MULTI_USER_ISOLATION)
    public void testGetAdnRecordsSizeThrowsSecurityExceptionForUnassociatedUser() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS);
        doReturn(1).when(mPhone).getSubId();
        doReturn(false).when(mSubscriptionManager)
                .isSubscriptionAssociatedWithUser(anyInt(), any());

        assertThrows(SecurityException.class,
                () -> mIccPhoneBookInterfaceMgr.getAdnRecordsSize(IccConstants.EF_ADN));
    }

    @Test
    @SmallTest
    @EnableFlags(Flags.FLAG_SIM_PHONEBOOK_MULTI_USER_ISOLATION)
    public void testGetAdnRecordsCapacityThrowsSecurityExceptionForUnassociatedUser() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS);
        doReturn(1).when(mPhone).getSubId();
        doReturn(false).when(mSubscriptionManager)
                .isSubscriptionAssociatedWithUser(anyInt(), any());

        assertThrows(SecurityException.class,
                () -> mIccPhoneBookInterfaceMgr.getAdnRecordsCapacity());
    }

    @Test
    @SmallTest
    @EnableFlags(Flags.FLAG_SIM_PHONEBOOK_MULTI_USER_ISOLATION)
    public void testGetAdnRecordsInEfAllowedWithCrossProfilePermission() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS);
        mContextFixture.addCallingOrSelfPermission(
                android.Manifest.permission.INTERACT_ACROSS_USERS_FULL);
        doReturn(1).when(mPhone).getSubId();
        doReturn(false).when(mSubscriptionManager)
                .isSubscriptionAssociatedWithUser(anyInt(), any());

        mIccPhoneBookInterfaceMgr.getAdnRecordsInEf(IccConstants.EF_ADN);
    }

    @Test
    @SmallTest
    @EnableFlags(Flags.FLAG_SIM_PHONEBOOK_MULTI_USER_ISOLATION)
    public void testGetAdnRecordsInEfAllowedForPhoneOrSystemProcess() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS);
        mContextFixture.addCallingOrSelfPermission(
                android.Manifest.permission.INTERACT_ACROSS_USERS_FULL);
        doReturn(1).when(mPhone).getSubId();
        doReturn(false).when(mSubscriptionManager)
                .isSubscriptionAssociatedWithUser(anyInt(), any());

        mIccPhoneBookInterfaceMgr.getAdnRecordsInEf(IccConstants.EF_ADN);
    }

    @Test
    @SmallTest
    @EnableFlags(Flags.FLAG_SIM_PHONEBOOK_MULTI_USER_ISOLATION)
    public void testGetAdnRecordsInEfWithInvalidSubIdDoesNotThrowSecurityException() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS);
        doReturn(SubscriptionManager.INVALID_SUBSCRIPTION_ID).when(mPhone).getSubId();

        mIccPhoneBookInterfaceMgr.getAdnRecordsInEf(IccConstants.EF_ADN);
    }

    @Test
    @SmallTest
    public void testUpdateAdnRecord() {
        doReturn(false).when(mSimPhonebookRecordCache).isEnabled();
        doAnswer(new Answer<Void>() {
            @Override
            public Void answer(InvocationOnMock invocation) throws Throwable {
                Message response = (Message) invocation.getArguments()[4];
                //set result for update ADN EF
                AsyncResult.forMessage(response).exception = null;
                response.sendToTarget();
                return null;
            }
        }).when(mAdnRecordCache).updateAdnBySearch(
            anyInt(), any(), any(),
            any(), (Message) any());

        ContentValues values = new ContentValues();
        values.put(IccProvider.STR_TAG, "");
        values.put(IccProvider.STR_NUMBER, "");
        values.put(IccProvider.STR_EMAILS, "");
        values.put(IccProvider.STR_ANRS, "");
        values.put(IccProvider.STR_NEW_TAG, "test");
        values.put(IccProvider.STR_NEW_NUMBER, "123456");
        values.put(IccProvider.STR_NEW_EMAILS, "");
        values.put(IccProvider.STR_NEW_ANRS, "");

        boolean result = mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfBySearchForSubscriber(
                IccConstants.EF_ADN, values , null);

        assertTrue(result);
    }

    @Test
    @SmallTest
    public void testUpdateAdnRecordByPbCache() {
        doReturn(true).when(mSimPhonebookRecordCache).isEnabled();
        doAnswer(invocation -> {
            Message response = (Message) invocation.getArguments()[2];
            //set result for update ADN EF
            AsyncResult.forMessage(response).exception = null;
            response.sendToTarget();
            return null;
        }).when(mSimPhonebookRecordCache).updateSimPbAdnBySearch(any(),
            any(), (Message) any());

        ContentValues values = new ContentValues();
        values.put(IccProvider.STR_TAG, "");
        values.put(IccProvider.STR_NUMBER, "");
        values.put(IccProvider.STR_EMAILS, "");
        values.put(IccProvider.STR_ANRS, "");
        values.put(IccProvider.STR_NEW_TAG, "test");
        values.put(IccProvider.STR_NEW_NUMBER, "123456");
        values.put(IccProvider.STR_NEW_EMAILS, "");
        values.put(IccProvider.STR_NEW_ANRS, "");

        boolean result = mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfBySearchForSubscriber(
                IccConstants.EF_ADN, values , "12");

        assertTrue(result);
    }

    @Test
    @SmallTest
    public void testGetAdnRecordsSizeSuccess() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS);
        int[] size = mIccPhoneBookInterfaceMgr.getAdnRecordsSize(IccConstants.EF_ADN);
        assertEquals(3, size.length);
        assertEquals(10, size[0]);
        assertEquals(20, size[1]);
        assertEquals(30, size[2]);
    }

    @Test
    @SmallTest
    public void testGetAdnRecordsSizePbrSuccess() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS);
        int[] size = mIccPhoneBookInterfaceMgr.getAdnRecordsSize(IccConstants.EF_PBR);
        assertEquals(3, size.length);
        assertEquals(10, size[0]);
        assertEquals(20, size[1]);
        assertEquals(30, size[2]);
    }

    @Test
    @SmallTest
    public void testGetAdnRecordsSizeFailure() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.WRITE_CONTACTS);
        try {
            mIccPhoneBookInterfaceMgr.getAdnRecordsSize(IccConstants.EF_ADN);
            fail("SecurityException expected");
        } catch (SecurityException e) {
            assertTrue(e.getMessage().contains("READ_CONTACTS"));
        }
    }

    @Test
    @SmallTest
    public void testGetAdnRecordsSizeInvalidEfId() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS);
        int invalidEfId = 0x1234;
        try {
            mIccPhoneBookInterfaceMgr.getAdnRecordsSize(invalidEfId);
            fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains(
                    "0x" + Integer.toHexString(invalidEfId).toUpperCase(Locale.ROOT)));
            assertTrue(e.getMessage().contains("Only ADN-like EFs"));
        }
    }

    @Test
    @SmallTest
    public void testGetAdnRecordsInEfInvalidEfId() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS);
        int invalidEfId = 0x1234;
        try {
            mIccPhoneBookInterfaceMgr.getAdnRecordsInEf(invalidEfId);
            fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains(
                    "0x" + Integer.toHexString(invalidEfId).toUpperCase(Locale.ROOT)));
            assertTrue(e.getMessage().contains("Only ADN-like EFs"));
        }
    }

    @Test
    @SmallTest
    public void testUpdateAdnRecordsInEfBySearchInvalidEfId() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.WRITE_CONTACTS);
        ContentValues values = new ContentValues();
        int invalidEfId = 0x1234;
        try {
            mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfBySearchForSubscriber(
                    invalidEfId, values, null);
            fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains(
                    "0x" + Integer.toHexString(invalidEfId).toUpperCase(Locale.ROOT)));
            assertTrue(e.getMessage().contains("Only ADN-like EFs"));
        }
    }

    @Test
    @SmallTest
    public void testUpdateAdnRecordsInEfByIndexInvalidEfId() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.WRITE_CONTACTS);
        ContentValues values = new ContentValues();
        int invalidEfId = 0x1234;
        try {
            mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfByIndex(
                    invalidEfId, values, 1, null);
            fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains(
                    "0x" + Integer.toHexString(invalidEfId).toUpperCase(Locale.ROOT)));
            assertTrue(e.getMessage().contains("Only ADN-like EFs"));
        }
    }

    @Test
    @SmallTest
    public void testUpdateAdnRecordsInEfByIndexSuccess() {
        doReturn(true).when(mSimPhonebookRecordCache).isEnabled();
        doAnswer(invocation -> {
            Message response = (Message) invocation.getArguments()[2];
            AsyncResult.forMessage(response).exception = null;
            response.sendToTarget();
            return null;
        }).when(mSimPhonebookRecordCache)
                .updateSimPbAdnByRecordId(anyInt(), any(), (Message) any());

        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.WRITE_CONTACTS);
        ContentValues values = new ContentValues();
        values.put(IccProvider.STR_NEW_TAG, "test");
        values.put(IccProvider.STR_NEW_NUMBER, "123456");

        boolean result = mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfByIndex(
                IccConstants.EF_ADN, values, 1, null);

        assertTrue(result);
    }

    @Test
    @SmallTest
    public void testUpdateAdnRecordsInEfByIndexPbrFailure() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.WRITE_CONTACTS);
        ContentValues values = new ContentValues();
        try {
            mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfByIndex(
                    IccConstants.EF_PBR, values, 1, null);
            fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("EF_PBR is not supported for update by index"));
        }
    }

    @Test
    @SmallTest
    public void testUpdateAdnRecordsInEfByIndexUsimSuccess() {
        doReturn(false).when(mSimPhonebookRecordCache).isEnabled();
        doAnswer(invocation -> {
            Message response = (Message) invocation.getArguments()[4];
            AsyncResult.forMessage(response).exception = null;
            response.sendToTarget();
            return null;
        }).when(mAdnRecordCache)
                .updateAdnByIndex(anyInt(), any(), anyInt(), any(), (Message) any());

        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.WRITE_CONTACTS);
        ContentValues values = new ContentValues();
        values.put(IccProvider.STR_NEW_TAG, "test");
        values.put(IccProvider.STR_NEW_NUMBER, "123456");

        boolean result = mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfByIndex(
                0x4F3A, values, 1, null);

        assertTrue(result);
    }

    @Test
    @SmallTest
    public void testUpdateAdnRecordsInEfByIndexInvalidUsimEfId() {
        mContextFixture.addCallingOrSelfPermission(android.Manifest.permission.WRITE_CONTACTS);
        ContentValues values = new ContentValues();

        // EF_IMG (0x4F20) should be invalid
        try {
            mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfByIndex(
                    IccConstants.EF_IMG, values, 1, null);
            fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("0x4F20"));
            assertTrue(e.getMessage().contains("Only ADN-like EFs"));
        }

        // EF_CSIM_MSPL (0x4F21) should be invalid
        try {
            mIccPhoneBookInterfaceMgr.updateAdnRecordsInEfByIndex(
                    IccConstants.EF_CSIM_MSPL, values, 1, null);
            fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("0x4F21"));
            assertTrue(e.getMessage().contains("Only ADN-like EFs"));
        }
    }
}
