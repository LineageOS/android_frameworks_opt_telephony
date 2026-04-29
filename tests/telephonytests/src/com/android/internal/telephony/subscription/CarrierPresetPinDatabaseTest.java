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

package com.android.internal.telephony.subscription;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;
import android.os.Looper;
import android.os.Message;
import android.os.TestLooperManager;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.function.Consumer;

@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
public class CarrierPresetPinDatabaseTest {
    private Context mContext;
    private CarrierPresetPinDatabase mCarrierPresetPinDatabase;

    private TestLooperManager mTestLoopManager;

    @Before
    public void setUp() throws Exception {
        mContext = ApplicationProvider.getApplicationContext();
        mTestLoopManager = InstrumentationRegistry.getInstrumentation().acquireLooperManager(
                Looper.getMainLooper());
        mCarrierPresetPinDatabase = new CarrierPresetPinDatabase(mContext, Looper.getMainLooper());
    }

    @After
    public void tearDown() {
        mTestLoopManager.release();
    }

    private void consumeAllTasks() {
        Message m = mTestLoopManager.poll();
        while (m != null) {
            mTestLoopManager.execute(m);
            m = mTestLoopManager.poll();
        }
    }

    private Consumer<String> newConsumerExpectingPin(String expectedPin) {
        return new Consumer<String>() {
            @Override
            public void accept(String pin) {
                assertEquals(expectedPin, pin);
            }
        };
    }

    private Consumer<String> newConsumerExpectingNullOrEmpty() {
        return new Consumer<String>() {
            @Override
            public void accept(String pin) {
                assertNull(pin);
            }
        };
    }

    /**
     * Test finding the SIM PIN for Verizon (carrier_id = 1839).
     */
    @Test
    public void testGetPresetPin_Verizon() {
        // Verizon is defined in carrier_pins.xml as carrier_id=1839, pin=1111
        mCarrierPresetPinDatabase.getPresetPin(1839, newConsumerExpectingPin("1111"));
        consumeAllTasks();
    }

    /**
     * Test finding a SIM PIN for a carrier not in the XML file.
     */
    @Test
    public void testGetPresetPin_CarrierNotInXml() {
        // A carrier not in the XML file (e.g., 999999)
        mCarrierPresetPinDatabase.getPresetPin(999999, newConsumerExpectingNullOrEmpty());
        consumeAllTasks();
    }

    /**
     * Ensure that the database provided by config updater takes precedence.
     */
    @Test
    public void testConfigUpdaterDatabaseTakesPrecedence() throws Exception {
        File file = createDatabaseXmlFile("1234567", "9999");

        CarrierPresetPinDatabase db = new CarrierPresetPinDatabase(
                mContext, Looper.getMainLooper(), file.getAbsolutePath());

        db.getPresetPin(1234567, newConsumerExpectingPin("9999"));
        db.getPresetPin(1839, newConsumerExpectingPin("5678"));
        consumeAllTasks();

        file.delete();
    }

    @NonNull
    private File createDatabaseXmlFile(String carrierId, String pin) throws IOException {
        String xmlContent = "<carrier_database>\n"
                + "    <carrier>\n"
                + "        <canonical_id>" + carrierId + "</canonical_id>\n"
                + "        <default_sim_pin>" + pin + "</default_sim_pin>\n"
                + "    </carrier>\n"
                + "    <carrier>\n"
                + "        <canonical_id>1839</canonical_id>\n"
                + "        <default_sim_pin>5678</default_sim_pin>\n"
                + "    </carrier>\n"
                + "</carrier_database>";
        File file = new File(mContext.getFilesDir(), "test_carrier_pins.xml");
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(xmlContent.getBytes());
        }
        return file;
    }
}
