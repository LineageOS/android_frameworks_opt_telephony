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
package com.android.internal.telephony.uicc;

import static android.security.keystore.KeyProperties.BLOCK_MODE_GCM;
import static android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE;
import static android.security.keystore.KeyProperties.KEY_ALGORITHM_AES;
import static android.security.keystore.KeyProperties.PURPOSE_DECRYPT;
import static android.security.keystore.KeyProperties.PURPOSE_ENCRYPT;

import static com.android.internal.telephony.IccCardConstants.State.PIN_REQUIRED;
import static com.android.internal.telephony.IccCardConstants.State.READY;
import static com.android.internal.telephony.uicc.IccCardStatus.PinState.PINSTATE_ENABLED_VERIFIED;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.AsyncResult;
import android.os.Looper;
import android.os.Message;
import android.os.PersistableBundle;
import android.os.WorkSource;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.preference.PreferenceManager;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.telephony.CarrierConfigManager;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import androidx.test.InstrumentationRegistry;

import com.android.internal.R;
import com.android.internal.telephony.CommandException;
import com.android.internal.telephony.Phone;
import com.android.internal.telephony.PhoneConstants;
import com.android.internal.telephony.PhoneFactory;
import com.android.internal.telephony.TelephonyTest;
import com.android.internal.telephony.nano.StoredPinProto;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.security.GeneralSecurityException;
import java.security.InvalidAlgorithmParameterException;
import java.security.KeyStore;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.util.List;
import java.util.Set;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class PinStorageTest extends TelephonyTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String ICCID_1 = "89010003006562472370";
    private static final String ICCID_2 = "89010003006562472399";
    private static final String ICCID_3 = "8981100022152967705F";
    private static final String PIN_1 = "1234";
    private static final String PIN_2 = "2345";
    private static final String PIN_3 = "3456";

    private static final StoredPinProto.PlatformManagedPin PLATFORM_PIN_1 =
            new StoredPinProto.PlatformManagedPin();
    private static final StoredPinProto.PlatformManagedPin PLATFORM_PIN_2 =
            new StoredPinProto.PlatformManagedPin();
    private static final StoredPinProto.PlatformManagedPin PLATFORM_PIN_3 =
            new StoredPinProto.PlatformManagedPin();

    private static final String ICCID_INVALID = "1234";
    private static final String PACKAGE_NAME = "com.package.name";
    private static final int UID = -1;
    private static final WorkSource sWorkSource = new WorkSource(UID, PACKAGE_NAME);

    private int mBootCount;
    private int mSimulatedRebootsCount;
    private PinStorage mPinStorage;
    private PersistableBundle mBundle;

    // mocks
    private CarrierConfigManager.CarrierConfigChangeListener mCarrierConfigChangeListener;

    private void simulateReboot() throws Exception {
        mSimulatedRebootsCount++;
        Settings.Global.putInt(mContext.getContentResolver(),
                Settings.Global.BOOT_COUNT, mBootCount + mSimulatedRebootsCount);

        createPinStorageAndCaptureListener();
    }

    private void createPinStorageAndCaptureListener() throws Exception {
        // Capture listener to emulate the carrier config change notification used later
        ArgumentCaptor<CarrierConfigManager.CarrierConfigChangeListener> listenerArgumentCaptor =
                ArgumentCaptor.forClass(CarrierConfigManager.CarrierConfigChangeListener.class);
        mPinStorage = new PinStorage(mContext, Looper.myLooper());
        processAllMessages();
        mPinStorage.mShortTermSecretKeyDurationSeconds = 0;
        verify(mCarrierConfigManager, atLeastOnce()).registerCarrierConfigChangeListener(any(),
                listenerArgumentCaptor.capture());
        mCarrierConfigChangeListener = listenerArgumentCaptor.getAllValues().get(0);
    }

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        mCarrierConfigChangeListener = Mockito.mock(
                CarrierConfigManager.CarrierConfigChangeListener.class);

        mBundle = mContextFixture.getCarrierConfigBundle();
        when(mCarrierConfigManager.getConfigForSubId(anyInt(), any())).thenReturn(mBundle);

        // Store boot count, so that correct value can be restored at the end.
        mBootCount = Settings.Global.getInt(
                mContext.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        mSimulatedRebootsCount = 0;

        // Clear shared preferences.
        PreferenceManager.getDefaultSharedPreferences(InstrumentationRegistry.getContext())
                .edit().clear().commit();
        // Enable PIN storage in resources
        mContextFixture.putBooleanResource(
                R.bool.config_allow_pin_storage_for_unattended_reboot, true);
        // Remaining setup
        doReturn(ICCID_1).when(mPhone).getFullIccSerialNumber();
        // Simulate the device is not secure by default
        when(mKeyguardManager.isDeviceSecure()).thenReturn(false);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(false);

        PLATFORM_PIN_1.iccid = ICCID_1;
        PLATFORM_PIN_1.pin = PIN_1;
        PLATFORM_PIN_2.iccid = ICCID_2;
        PLATFORM_PIN_2.pin = PIN_2;
        PLATFORM_PIN_3.iccid = ICCID_3;
        PLATFORM_PIN_3.pin = PIN_3;

        createPinStorageAndCaptureListener();
    }

    @After
    public void tearDown() throws Exception {
        mPinStorage = null;
        // Restore boot count
        if (mBootCount == -1) {
            Settings.Global.resetToDefaults(
                    mContext.getContentResolver(), Settings.Global.BOOT_COUNT);
        } else {
            Settings.Global.putInt(
                    mContext.getContentResolver(), Settings.Global.BOOT_COUNT, mBootCount);
        }
        super.tearDown();
    }

    @Test
    public void storePin_withoutReboot_pinCannotBeRetrieved() {
        mPinStorage.storePin("1234", 0);

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_normalReboot_pinCannotBeRetrieved() throws Exception {
        mPinStorage.storePin("1234", 0);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_crash_pinCannotBeRetrieved() throws Exception {
        mPinStorage.storePin("1234", 0);

        // Simulate crash
        mPinStorage = new PinStorage(mContext, Looper.myLooper());
        processAllMessages();
        mPinStorage.mShortTermSecretKeyDurationSeconds = 0;

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_unattendedReboot_pinCanBeRetrievedOnce() throws Exception {
        mPinStorage.storePin("1234", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        processAllMessages();
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        // PIN can be retrieved only once after unattended reboot
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("1234");
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_unattendedReboot_deviceIsLocked() throws Exception {
        // Simulate the device is still locked
        when(mKeyguardManager.isDeviceSecure()).thenReturn(true);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(true);
        simulateReboot();

        mPinStorage.storePin("1234", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_ERROR);

        simulateReboot();

        // PIN cannot  be retrieved
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_unattendedReboot_pinIsRemovedAfterDelay() throws Exception {
        mPinStorage.storePin("1234", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        // Move time forward by 60 seconds
        moveTimeForward(60000);
        processAllMessages();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");

        // Simulate a second unattended reboot to make sure that PIN was deleted.
        result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_unattendedRebootNotDone_pinCannotBeRetrieved() throws Exception {
        mPinStorage.storePin("1234", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        processAllMessages();
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        // Move time forward by 60 seconds before simulating reboot
        moveTimeForward(60000);
        processAllMessages();
        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_unattendedReboot_iccidChange() throws Exception {
        mPinStorage.storePin("1234", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        // Switch to a different ICCID in the device after the reboot
        doReturn(ICCID_2).when(mPhone).getFullIccSerialNumber();

        assertThat(mPinStorage.getPin(0, ICCID_2)).isEqualTo("");

        // Switch back to the initial ICCID to make sure that PIN was deleted.
        doReturn(ICCID_1).when(mPhone).getFullIccSerialNumber();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void clearPin_pinCannotBeRetrieved() throws Exception {
        mPinStorage.storePin("1234", 0);
        mPinStorage.clearPin(0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_pinChanged_pinIsUpdated() throws Exception {
        mPinStorage.storePin("1234", 0);
        mPinStorage.storePin("5678", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        processAllMessages();
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("5678");
    }

    @Test
    public void storePin_pinTooShort_pinIsNotStored() throws Exception {
        mPinStorage.storePin("12", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_pinTooLong_pinIsNotStored() throws Exception {
        mPinStorage.storePin("123456789", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_invalidIccid_pinIsNotStored() throws Exception {
        doReturn(ICCID_INVALID).when(mPhone).getFullIccSerialNumber();

        mPinStorage.storePin("1234", 0);
        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_INVALID)).isEqualTo("");
    }

    @Test
    public void storePin_disabledInResources_pinIsNotStored() throws Exception {
        mContextFixture.putBooleanResource(
                R.bool.config_allow_pin_storage_for_unattended_reboot, false);

        mPinStorage.storePin("1234", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_disabledInResources_containsSimWithPinEnabledAndVerified()
            throws Exception {
        mContextFixture.putBooleanResource(
                R.bool.config_allow_pin_storage_for_unattended_reboot, false);

        when(mUiccController.getUiccProfileForPhone(anyInt())).thenReturn(mUiccProfile);
        when(mUiccCardApplication3gpp.getPin1State()).thenReturn(PINSTATE_ENABLED_VERIFIED);

        mPinStorage.storePin("1234", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_PIN_REQUIRED);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_disabledInCarrierConfig_pinIsNotStored() throws Exception {
        PersistableBundle carrierConfigs = new PersistableBundle();
        carrierConfigs.putBoolean(
                CarrierConfigManager.KEY_STORE_SIM_PIN_FOR_UNATTENDED_REBOOT_BOOL, false);
        when(mCarrierConfigManager.getConfigForSubId(anyInt(), any())).thenReturn(carrierConfigs);

        mPinStorage.storePin("1234", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_changeToDisabledInCarrierConfig_pinIsRemoved() throws Exception {
        mPinStorage.storePin("1234", 0);

        // Simulate change in the carrier configuration
        PersistableBundle carrierConfigs = new PersistableBundle();
        carrierConfigs.putBoolean(
                CarrierConfigManager.KEY_STORE_SIM_PIN_FOR_UNATTENDED_REBOOT_BOOL, false);
        when(mCarrierConfigManager.getConfigForSubId(anyInt(), any())).thenReturn(carrierConfigs);
        mCarrierConfigChangeListener.onCarrierConfigChanged(0 /* slotIndex */,
                SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                TelephonyManager.UNKNOWN_CARRIER_ID, TelephonyManager.UNKNOWN_CARRIER_ID);
        processAllMessages();

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_simIsRemoved_pinIsRemoved() throws Exception {
        mPinStorage.storePin("1234", 0);

        // SIM is removed
        final Intent intent = new Intent(TelephonyManager.ACTION_SIM_CARD_STATE_CHANGED);
        intent.putExtra(PhoneConstants.PHONE_KEY, 0);
        intent.putExtra(TelephonyManager.EXTRA_SIM_STATE, TelephonyManager.SIM_STATE_ABSENT);
        mContext.sendBroadcast(intent);
        processAllMessages();

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_simReadyAfterUnattendedReboot_pinIsRemoved() throws Exception {
        mPinStorage.storePin("1234", 0);

        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        processAllMessages();
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);

        simulateReboot();

        // SIM is fully loaded before cached PIN is used.
        final Intent intent = new Intent(TelephonyManager.ACTION_SIM_APPLICATION_STATE_CHANGED);
        intent.putExtra(PhoneConstants.PHONE_KEY, 0);
        intent.putExtra(TelephonyManager.EXTRA_SIM_STATE, TelephonyManager.SIM_STATE_LOADED);
        mContext.sendBroadcast(intent);
        processAllMessages();

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void testIsPinPlatformManaged() {
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isFalse();
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isTrue();
    }

    @Test
    public void testStorePlatformManagedPin() {
        boolean result = mPinStorage.storePlatformManagedPin(0, "1234", "0000");
        assertThat(result).isTrue();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("1234");
        assertThat(mPinStorage.getOldPin(ICCID_1)).isEqualTo("0000");
    }

    @Test
    public void testClearPlatformManagedPin() {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isTrue();
        boolean result = mPinStorage.clearPlatformManagedPin(0);
        assertThat(result).isTrue();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isFalse();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_notPlatformManaged_indicatesCorrectly() {
        mPinStorage.storePin("1234", 0);

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(false);
    }

    @Test
    public void storePin_platformManaged_indicatesCorrectly() {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
    }

    @Test
    public void storePin_simIsRemoved_stillPlatformManaged() throws Exception {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        // SIM is removed
        final Intent intent = new Intent(TelephonyManager.ACTION_SIM_CARD_STATE_CHANGED);
        intent.putExtra(PhoneConstants.PHONE_KEY, 0);
        intent.putExtra(TelephonyManager.EXTRA_SIM_STATE, TelephonyManager.SIM_STATE_ABSENT);
        mContext.sendBroadcast(intent);
        processAllMessages();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);

        // Assert the state removed after preparing unattended reboot.
        int result = mPinStorage.prepareUnattendedReboot(sWorkSource);
        assertThat(result).isEqualTo(TelephonyManager.PREPARE_UNATTENDED_REBOOT_SUCCESS);
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);

        // And after "rebooting".
        simulateReboot();
        processAllMessages();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
    }

    @Test
    public void storePin_platformManaged_doesNotChangeStateViaStorePin() throws Exception {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
        mPinStorage.storePin("1234", 0);
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
        simulateReboot();
        processAllMessages();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
    }

    @Test
    public void storePin_platformManaged_doesNotChangeStateViaClearPin() throws Exception {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
        mPinStorage.clearPin(0);
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
        simulateReboot();
        processAllMessages();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
    }

    @Test
    public void storePin_platformManaged_unenrollsCorrectly() throws Exception {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
        mPinStorage.clearPlatformManagedPin(0);
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(false);
        simulateReboot();
        processAllMessages();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(false);
    }

    @Test
    public void storePin_platformManaged_indicatesCorrectlyWhenDeviceLocked() throws Exception {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);

        when(mKeyguardManager.isDeviceSecure()).thenReturn(true);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(true);
        simulateReboot();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
    }

    @Test
    public void storePin_notPlatformManaged_cannotReadWhenDeviceLocked() throws Exception {
        mPinStorage.storePin("1234", 0);

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(false);

        when(mKeyguardManager.isDeviceSecure()).thenReturn(true);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(true);
        simulateReboot();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_platformManaged_canReadOnlyOnceWhenDeviceLocked() throws Exception {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
        mPinStorage.handleMessage(mPinStorage.obtainMessage(7 /* DEVICE_UNLOCKED_EVENT */));

        when(mKeyguardManager.isDeviceSecure()).thenReturn(true);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(true);
        simulateReboot();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("1234");
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_platformManaged_cannotReadIfRebootPersistentKeyUnavailable()
            throws Exception {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isTrue();
        mPinStorage.handleMessage(mPinStorage.obtainMessage(7 /* DEVICE_UNLOCKED_EVENT */));

        when(mKeyguardManager.isDeviceSecure()).thenReturn(true);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(true);

        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(/*param=*/ null);
        keyStore.deleteEntry("PinStorage_crossReboot_key");

        simulateReboot();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
        assertThat(keyStore.containsAlias("PinStorage_crossReboot_key")).isFalse();
    }

    @Test
    public void storePin_platformManaged_cannotReadWhenRebootReadyKeyExpires() throws Exception {
        mPinStorage.mShortTermSecretKeyDurationSeconds = -10;
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isTrue();
        mPinStorage.handleMessage(mPinStorage.obtainMessage(7 /* DEVICE_UNLOCKED_EVENT */));

        when(mKeyguardManager.isDeviceSecure()).thenReturn(true);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(true);
        simulateReboot();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_platformManaged_rebootReadyKeyRefreshed() throws Exception {
        mPinStorage.mShortTermSecretKeyDurationSeconds = -10;
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);

        mPinStorage.mShortTermSecretKeyDurationSeconds = 60;
        mPinStorage.handleMessage(mPinStorage.obtainMessage(7 /* DEVICE_UNLOCKED_EVENT */));
        when(mKeyguardManager.isDeviceSecure()).thenReturn(true);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(true);
        simulateReboot();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("1234");
    }

    @Test
    public void storePin_platformManaged_multiSlot_UnlockEvent_bothPinsReadableAfterReboot()
            throws Exception {
        mPhones = new Phone[] {mPhone, mPhone2};
        doReturn(ICCID_2).when(mPhone2).getFullIccSerialNumber();
        replaceInstance(PhoneFactory.class, "sPhones", null, mPhones);
        // Store PIN for Slot 0 and Slot 1 in separate invocations
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");
        mPinStorage.storePlatformManagedPin(1, "5678", "1111");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_2)).isEqualTo(true);

        mPinStorage.handleMessage(mPinStorage.obtainMessage(7 /* DEVICE_UNLOCKED_EVENT */));
        when(mKeyguardManager.isDeviceSecure()).thenReturn(true);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(true);

        simulateReboot();

        // Verify that PINs are available post-reboot for both slots.
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("1234");
        assertThat(mPinStorage.getPin(1, ICCID_2)).isEqualTo("5678");
        // Verify that neither is readable more than once.
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
        assertThat(mPinStorage.getPin(1, ICCID_2)).isEqualTo("");
    }

    @Test
    public void storePin_platformManaged_multiSlot_bothPinsReadableAfterReboot() throws Exception {
        mPhones = new Phone[] {mPhone, mPhone2};
        doReturn(ICCID_2).when(mPhone2).getFullIccSerialNumber();
        replaceInstance(PhoneFactory.class, "sPhones", null, mPhones);

        // Store PIN for Slot 0 and Slot 1 in separate invocations
        mPinStorage.mShortTermSecretKeyDurationSeconds = 60;
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");
        mPinStorage.storePlatformManagedPin(1, "5678", "1111");
        when(mKeyguardManager.isDeviceSecure()).thenReturn(true);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(true);

        simulateReboot();

        // Verify that PINs are available post-reboot for both slots.
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("1234");
        assertThat(mPinStorage.getPin(1, ICCID_2)).isEqualTo("5678");
        // Verify that neither is readable more than once.
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
        assertThat(mPinStorage.getPin(1, ICCID_2)).isEqualTo("");
    }

    @Test
    public void clearPin_platformManaged_indicatesCorrectly() throws Exception {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(true);
        mPinStorage.clearPlatformManagedPin(0);
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(false);
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
        // Make sure the state remains correct after a reboot.
        simulateReboot();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(false);
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
        assertThat(mPinStorage.getOldPin(ICCID_1)).isEqualTo("");
    }

    @Test
    public void storePin_platformManaged_canReadPins() {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("1234");
        assertThat(mPinStorage.getOldPin(ICCID_1)).isEqualTo("0000");
    }

    @Test
    public void storePin_platformManaged_doesNotProvidePinForOtherIccid() {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        // Change to the second ICCID
        doReturn(ICCID_2).when(mPhone).getFullIccSerialNumber();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("1234");
        assertThat(mPinStorage.getPin(0, ICCID_2)).isEqualTo("");
    }

    private SecretKey createSecretKey(String alias)
            throws InvalidAlgorithmParameterException, NoSuchAlgorithmException,
            NoSuchProviderException {
        final KeyGenerator keyGenerator =
                KeyGenerator.getInstance(KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec.Builder keyGenParameterSpec =
                new KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT | PURPOSE_DECRYPT)
                        .setBlockModes(BLOCK_MODE_GCM)
                        .setEncryptionPaddings(ENCRYPTION_PADDING_NONE);

        keyGenerator.init(keyGenParameterSpec.build());
        return keyGenerator.generateKey();
    }

    @Test
    public void testEncryptAndDecryptOfPlatformManagedPins_canDecrypt()
            throws Exception {
        String keyAlias = "encryption_test";
        byte[] payload = "hello".getBytes();

        SecretKey key = createSecretKey(keyAlias);

        byte[] ciphertext = PinStorage.encryptPlatformManagedPins(key, payload);
        StoredPinProto.EncryptedPlatformManagedPins platformPins =
                StoredPinProto.EncryptedPlatformManagedPins.parseFrom(ciphertext);
        assertThat(platformPins.encryptedPlatformPins.length).isGreaterThan(0);
        assertThat(platformPins.iv.length).isGreaterThan(0);

        byte[] plaintext = PinStorage.decryptPlatformManagedPins(key, ciphertext);
        assertThat(plaintext).isEqualTo(payload);
    }

    @Test
    public void testEncryptAndDecryptOfPlatformManagedPins_emptyOnDecryptionFailure()
            throws GeneralSecurityException {

        String keyAlias = "decryption_test";

        SecretKey key = createSecretKey(keyAlias);

        byte[] plaintext = PinStorage.decryptPlatformManagedPins(key, "invalid".getBytes());
        assertThat(plaintext).isNull();
    }

    @Test
    public void testSerializationOfIccIds() {
        String iccid1 = "8981100022152967705F";
        String iccid2 = "8981100022152961205F";
        Set<String> iccids = Set.of(iccid1, iccid2);

        String serialized = PinStorage.serializeIccidsSet(iccids);

        Set<String> deserialized = PinStorage.deserializeIccids(serialized);
        assertThat(deserialized).containsExactly(iccid1, iccid2);
    }

    @Test
    public void testGetPlatformManagedPinsForBackup() {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");
        assertThat(mPinStorage.getPlatformManagedPinsForBackup()).isNotEmpty();
    }

    @Test
    public void testMergingOfPlatformManagedPins() {
        StoredPinProto.PlatformManagedPin platformPin2Modified =
                new StoredPinProto.PlatformManagedPin();
        platformPin2Modified.iccid = PLATFORM_PIN_2.iccid;
        platformPin2Modified.pin = "7890";

        StoredPinProto.PlatformManagedPins existingPins = new StoredPinProto.PlatformManagedPins();
        existingPins.pins = new StoredPinProto.PlatformManagedPin[]{PLATFORM_PIN_1, PLATFORM_PIN_2};

        StoredPinProto.PlatformManagedPins backupPins = new StoredPinProto.PlatformManagedPins();
        backupPins.pins =
                new StoredPinProto.PlatformManagedPin[]{platformPin2Modified, PLATFORM_PIN_3};

        List<StoredPinProto.PlatformManagedPin> merged = PinStorage.mergeExistingAndBackupPins(
                existingPins, backupPins);

        assertThat(merged).containsExactly(PLATFORM_PIN_1, PLATFORM_PIN_2, PLATFORM_PIN_3);
    }

    @Test
    public void testRestorePlatformManagedPinsFromBackup() {
        mPinStorage.storePlatformManagedPin(0, PIN_1, "0000");

        StoredPinProto.PlatformManagedPin platformPin1Modified =
                new StoredPinProto.PlatformManagedPin();
        platformPin1Modified.iccid = PLATFORM_PIN_1.iccid;
        platformPin1Modified.pin = "7890";

        StoredPinProto.PlatformManagedPins pinsToRestore = new StoredPinProto.PlatformManagedPins();
        pinsToRestore.pins =
                new StoredPinProto.PlatformManagedPin[]{platformPin1Modified, PLATFORM_PIN_2,
                        PLATFORM_PIN_3};
        byte[] blobToRestore = StoredPinProto.PlatformManagedPins.toByteArray(pinsToRestore);

        mPinStorage.restorePlatformManagedPinsFromBackup(blobToRestore);
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isTrue();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_2)).isTrue();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_3)).isTrue();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo(PIN_1);
        assertThat(mPinStorage.getPin(0, ICCID_2)).isEqualTo(PIN_2);
        assertThat(mPinStorage.getPin(0, ICCID_3)).isEqualTo(PIN_3);
    }

    @Test
    public void testRestorePlatformManagedPinsFromBackup_validatesIsPinPlatformManagedAndGetPin() {
        StoredPinProto.PlatformManagedPin pin1 = new StoredPinProto.PlatformManagedPin();
        pin1.iccid = ICCID_1;
        pin1.pin = PIN_1;
        pin1.oldPin = "0000";

        StoredPinProto.PlatformManagedPin pin2 = new StoredPinProto.PlatformManagedPin();
        pin2.iccid = ICCID_2;
        pin2.pin = PIN_2;
        pin2.oldPin = "1111";

        StoredPinProto.PlatformManagedPins platformManagedPins =
                new StoredPinProto.PlatformManagedPins();
        platformManagedPins.pins = new StoredPinProto.PlatformManagedPin[]{pin1, pin2};
        byte[] serializedData = StoredPinProto.PlatformManagedPins.toByteArray(platformManagedPins);

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isFalse();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_2)).isFalse();

        mPinStorage.restorePlatformManagedPinsFromBackup(serializedData);

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isTrue();
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_2)).isTrue();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo(PIN_1);
        assertThat(mPinStorage.getPin(1, ICCID_2)).isEqualTo(PIN_2);
    }

    @Test
    public void storePin_platformManaged_doesNotReturnIfRequested() {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.getPin(0, ICCID_1, true)).isEqualTo("1234");
        assertThat(mPinStorage.getPin(0, ICCID_1, false)).isEmpty();
    }

    private SharedPreferences getPrefs() {
        return mContext.getSharedPreferences("pinstorage_prefs", 0);
    }

    private void markDeviceSecureAndSimulateReboot() throws Exception {
        when(mKeyguardManager.isDeviceSecure()).thenReturn(true);
        when(mKeyguardManager.isDeviceLocked()).thenReturn(true);
        simulateReboot();
    }

    @Test
    public void deviceLocked_postRebootPinNotAvailable() throws Exception {
        mPinStorage.storePlatformManagedPin(0, PIN_1, "0000");

        markDeviceSecureAndSimulateReboot();

        mPinStorage.handleMessage(mPinStorage.obtainMessage(4 /* USER_UNLOCKED_EVENT */));
        mPinStorage.handleMessage(mPinStorage.obtainMessage(7 /* DEVICE_UNLOCKED_EVENT */));
        mPinStorage.handleMessage(mPinStorage.obtainMessage(6 /* DEVICE_LOCKED_EVENT */));
        processAllMessages();

        SharedPreferences preferences = getPrefs();
        assertThat(preferences.getString("encrypted_pin_reboot_0", "")).isEmpty();
    }

    @Test
    public void deviceUnlocked_postRebootPinAvailable() throws Exception {
        mPinStorage.storePlatformManagedPin(0, PIN_1, "0000");

        markDeviceSecureAndSimulateReboot();

        mPinStorage.handleMessage(mPinStorage.obtainMessage(7 /* DEVICE_UNLOCKED_EVENT */));
        processAllMessages();

        SharedPreferences preferences = getPrefs();
        assertThat(preferences.getString("encrypted_pin_reboot_0", "")).isNotEmpty();
    }

    @Test
    public void deviceUnlocked_pinSuppliedToLockedSim() throws Exception {
        mPinStorage.storePlatformManagedPin(0, PIN_1, "0000");
        when(mUiccController.getUiccProfileForPhone(anyInt())).thenReturn(mUiccProfile);
        when(mUiccProfile.getState()).thenReturn(PIN_REQUIRED);
        mPinStorage.handleMessage(mPinStorage.obtainMessage(7 /* DEVICE_UNLOCKED_EVENT */));
        processAllMessages();

        verify(mUiccProfile, times(1)).supplyPin(eq(PIN_1), any());
    }

    @Test
    public void deviceUnlocked_pinNotSuppliedToReadySim() throws Exception {
        mPinStorage.storePlatformManagedPin(0, PIN_1, "0000");
        when(mUiccController.getUiccProfileForPhone(anyInt())).thenReturn(mUiccProfile);
        when(mUiccProfile.getState()).thenReturn(READY);
        mPinStorage.handleMessage(mPinStorage.obtainMessage(7 /* DEVICE_UNLOCKED_EVENT */));
        processAllMessages();

        verify(mUiccProfile, never()).supplyPin(eq(PIN_1), any());
    }

    @Test
    public void deviceUnlocked_pinSuppliedToLockedSimButIsIncorrect() throws Exception {
        mPinStorage.storePlatformManagedPin(0, PIN_1, "0000");
        when(mUiccController.getUiccProfileForPhone(anyInt())).thenReturn(mUiccProfile);
        when(mUiccProfile.getState()).thenReturn(PIN_REQUIRED);
        mPinStorage.handleMessage(mPinStorage.obtainMessage(7 /* DEVICE_UNLOCKED_EVENT */));
        processAllMessages();

        verify(mUiccProfile, times(1)).supplyPin(eq(PIN_1), any());

        Message message = mPinStorage.obtainMessage(8 /* SUPPLY_PLATFORM_MANAGED_PIN_COMPLETE */);
        message.arg1 = 3;
        message.arg2 = 0;
        CommandException ex = CommandException.fromRilErrno(3);
        AsyncResult.forMessage(message, null, ex);
        mPinStorage.handleMessage(message);
        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isEqualTo(false);
    }

    @Test
    public void testRestorePlatformManagedPinsFromBackup_emptyOrNullData() {
        mPinStorage.restorePlatformManagedPinsFromBackup(null);
        mPinStorage.restorePlatformManagedPinsFromBackup(new byte[0]);
        // The above should return without throwing an exception or modifying the state.
    }

    @Test
    public void testRestorePlatformManagedPinsFromBackup_invalidData() {
        byte[] invalidData = new byte[] {0x01, 0x02, 0x03};
        mPinStorage.restorePlatformManagedPinsFromBackup(invalidData);
        // The above should return without throwing an exception.
    }

    @Test
    public void getPin_invalidSlotId_platformManagedPinCanBeRetrieved() {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        assertThat(mPinStorage.getPin(-1, ICCID_1)).isEqualTo("1234");
        assertThat(mPinStorage.getPin(mPhones.length, ICCID_1)).isEqualTo("1234");
    }

    @Test
    public void checkSimPinStillPlatformManaged_iccLockOn() {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        when(mUiccController.getUiccProfileForPhone(anyInt())).thenReturn(mUiccProfile);
        when(mUiccProfile.getIccId()).thenReturn(ICCID_1);
        when(mUiccProfile.getIccLockEnabled()).thenReturn(true);
        mPinStorage.handleMessage(mPinStorage.obtainMessage(1 /* ICC_CHANGED_EVENT */, /*slotId=*/0,
                TelephonyManager.SIM_STATE_LOADED));
        processAllMessages();

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isTrue();
    }

    @Test
    public void checkSimPinStillPlatformManaged_iccLockOff() {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        when(mUiccController.getUiccProfileForPhone(anyInt())).thenReturn(mUiccProfile);
        when(mUiccProfile.getIccId()).thenReturn(ICCID_1);
        when(mUiccProfile.getIccLockEnabled()).thenReturn(false);
        mPinStorage.handleMessage(mPinStorage.obtainMessage(1 /* ICC_CHANGED_EVENT */, /*slotId=*/0,
                TelephonyManager.SIM_STATE_LOADED));
        processAllMessages();

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isFalse();
        assertThat(mPinStorage.getPin(0, ICCID_1)).isEqualTo("");
    }

    @Test
    public void checkSimPinStillPlatformManaged_iccLockOffButIccidMismatch() {
        mPinStorage.storePlatformManagedPin(0, "1234", "0000");

        when(mUiccController.getUiccProfileForPhone(anyInt())).thenReturn(mUiccProfile);
        when(mUiccProfile.getIccId()).thenReturn(ICCID_2);
        when(mUiccProfile.getIccLockEnabled()).thenReturn(false);
        mPinStorage.handleMessage(mPinStorage.obtainMessage(1 /* ICC_CHANGED_EVENT */, /*slotId=*/0,
                TelephonyManager.SIM_STATE_LOADED));
        processAllMessages();

        assertThat(mPinStorage.isPinPlatformManaged(ICCID_1)).isTrue();
    }
}
