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

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.Context;
import android.content.res.XmlResourceParser;
import android.os.Handler;
import android.os.Looper;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.util.Log;
import android.util.Xml;

import com.android.internal.R;
import com.android.internal.annotations.VisibleForTesting;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/**
 * CarrierPresetPinDatabase provides access to carrier-preset SIM PINs for various carriers.
 * This is the values of the PIN set for a given carrier's SIM card when it was initially
 * supplied to the end-user (not all carriers have a common preset value).
 * This class parses and validates carrier pin information from an XML resource
 * according to the defined schema. A priority is given to the XML file provided by the config
 * updater, falling back to the XML file shipped with the platform (see comment below).
 */
public class CarrierPresetPinDatabase {
    private static final String TAG = "CarrierPinDatabase";
    private static final String SIM_PIN_DB_PATH =
            "/data/misc/carrier_sim_pin_db/carrier-sim-pin.xml";
    public static final String CARRIER_TAG = "carrier";

    private final Context mContext;
    private final String mDatabasePath;

    private final Handler mHandler;

    private static class CarrierEntry {
        final int mCarrierId;
        final String mDefaultPin;

        CarrierEntry(int carrierId, String defaultPin) {
            mCarrierId = carrierId;
            mDefaultPin = defaultPin;
        }

        boolean matches(int carrierId) {
            return mCarrierId == carrierId;
        }

        String getDefaultPin() {
            return mDefaultPin;
        }
    }

    public CarrierPresetPinDatabase(Context context, Looper looper) {
        this(context, looper, SIM_PIN_DB_PATH);
    }

    @VisibleForTesting
    public CarrierPresetPinDatabase(Context context, Looper looper, String databasePath) {
        mContext = context;
        mDatabasePath = databasePath;
        mHandler = new Handler(looper);
    }

    /**
     * Get a parser for the file containing the carrier-default SIM PIN database. The config
     * updater always takes precedence. Because this is a user convenience feature (we allow
     * the user to opt into automatic SIM PIN management even if we do not know the carrier
     * default SIM PIN, they just have to enter it themselves manually) it's OK from a product
     * perspective if the framework resources are newer but are not used (this is unlikely
     * because we don't expect to update this file very often and we plan to keep the platform
     * and config updater version identical).
     */
    private ClosableXmlParserProvider getParserFromFileOrResource() throws FileNotFoundException {
        File dbFromConfigUpdater = new File(mDatabasePath);
        if (!dbFromConfigUpdater.exists()) {
            return new ResourceBasedXmlParserProvider(
                    mContext.getResources().getXml(R.xml.carrier_pins));
        }

        return new FileBasedXmlParserProvider(new FileInputStream(dbFromConfigUpdater));
    }

    private abstract static class ClosableXmlParserProvider implements AutoCloseable {
        @Nullable abstract XmlPullParser getParser();
    }

    private static class FileBasedXmlParserProvider extends ClosableXmlParserProvider {
        private final FileInputStream mInputStream;

        FileBasedXmlParserProvider(@NonNull FileInputStream inputStream) {
            mInputStream = inputStream;
        }

        @Override
        public void close() throws Exception {
            mInputStream.close();
        }

        @Override
        public XmlPullParser getParser() {
            try {
                XmlPullParser parser = Xml.newPullParser();
                parser.setInput(mInputStream, StandardCharsets.UTF_8.name());
                return parser;
            } catch (XmlPullParserException e) {
                Log.w(TAG, "Failure parsing XML: " + e);
            }

            return null;
        }
    }

    private static class ResourceBasedXmlParserProvider extends ClosableXmlParserProvider {
        private final XmlResourceParser mResourceParser;

        ResourceBasedXmlParserProvider(@NonNull XmlResourceParser resourceParser) {
            mResourceParser = resourceParser;
        }

        @Override
        public void close() throws Exception {
            mResourceParser.close();
        }

        @Override
        public XmlPullParser getParser() {
            return mResourceParser;
        }
    }

    private static boolean isAtCarrierStartTag(int eventType, String tagName) {
        return eventType == XmlPullParser.START_TAG && CARRIER_TAG.equals(tagName);
    }

    private static boolean isAtCarrierEndTag(int eventType, String tagName) {
        return eventType == XmlPullParser.END_TAG && CARRIER_TAG.equals(tagName);
    }

    /**
     * Loads the carrier default SIM PINs into the map.
     */
    private void loadCarrierPinsAndMatch(int carrierId, Consumer<String> callback) {
        String pin = null;
        try (ClosableXmlParserProvider provider = getParserFromFileOrResource()) {
            XmlPullParser parser = provider.getParser();
            if (parser == null) {
                return;
            }

            int eventType = parser.getEventType();
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (isAtCarrierStartTag(eventType, parser.getName())) {
                    CarrierEntry carrierInfo = parseCarrier(parser);
                    if (carrierInfo != null && carrierInfo.matches(carrierId)) {
                        Log.d(TAG, "Found default PIN for carrier ID " + carrierInfo.mCarrierId);
                        pin = carrierInfo.getDefaultPin();
                        break;
                    }
                }
                eventType = parser.next();
            }
        } catch (XmlPullParserException e) {
            Log.e(TAG, "Failure while parsing carrier DB file: " + e);
        } catch (IOException e) {
            Log.e(TAG, "I/O error while parsing carrier DB file: " + e);
        } catch (Exception e) {
            Log.e(TAG, "Closable exception: " + e);
        } finally {
            callback.accept(pin);
        }
    }

    private boolean isValidPin(@Nullable String pin) {
        return !TextUtils.isEmpty(pin) && (pin.length() >= 4) && (pin.length() <= 8)
                && TextUtils.isDigitsOnly(pin);
    }

    @Nullable
    private CarrierEntry parseCarrier(XmlPullParser parser)
            throws XmlPullParserException, IOException {
        int carrierId = TelephonyManager.UNKNOWN_CARRIER_ID;
        String pin = null;

        int eventType = parser.next();
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) {
                String tagName = parser.getName();
                switch (tagName) {
                    case "canonical_id" -> {
                        String canonicalId = parser.nextText();
                        try {
                            carrierId = Integer.parseInt(canonicalId);
                        } catch (NumberFormatException e) {
                            Log.w(TAG, "Invalid carrier ID: " + canonicalId + " in file "
                                    + mDatabasePath + ", skipping.");
                        }

                    }
                    case "default_sim_pin" -> pin = parser.nextText();
                }
            } else if (isAtCarrierEndTag(eventType, parser.getName())) {
                break;
            }
            if (eventType != XmlPullParser.END_DOCUMENT) {
                eventType = parser.next();
            }
        }

        if (carrierId != TelephonyManager.UNKNOWN_CARRIER_ID && isValidPin(pin)) {
            return new CarrierEntry(carrierId, pin);
        }

        return null;
    }

    /**
     * Provides the default SIM PIN for the given carrier.
     *
     * @param carrierId The carrier's identifier.
     * @param callback Callback to provide the PIN to.
     */
    public void getPresetPin(int carrierId, Consumer<String> callback) {
        mHandler.post(() -> loadCarrierPinsAndMatch(carrierId, callback));
    }
}
