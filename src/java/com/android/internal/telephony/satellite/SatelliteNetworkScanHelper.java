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

import android.annotation.Nullable;
import android.content.Context;
import android.os.PersistableBundle;
import android.telephony.AccessNetworkConstants;
import android.telephony.CarrierConfigManager;
import android.telephony.NetworkScanRequest;
import android.telephony.RadioAccessSpecifier;
import android.telephony.satellite.SatelliteManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Helper class to build NetworkScanRequest for satellite network scan.
 */
public class SatelliteNetworkScanHelper {
    private static final String TAG = "SatelliteNetworkScanHelper";

    /**
     * Builds a NetworkScanRequest for active satellite upsell search.
     *
     * @param context Context.
     * @param satelliteController SatelliteController instance.
     * @param subId Subscription ID.
     * @return A built NetworkScanRequest wrapped in Optional, or Optional.empty() if none built.
     */
    public static Optional<NetworkScanRequest> buildNetworkRequestForUpsellScan(
            Context context, SatelliteController satelliteController, int subId) {
        List<String> purchasablePlmnList = satelliteController.getPurchaseCapablePlmns(subId);
        if (purchasablePlmnList == null || purchasablePlmnList.isEmpty()) {
            Log.d(TAG, "buildNetworkRequestForUpsellScan: purchasablePlmnList is null or empty");
            return Optional.empty();
        }

        PersistableBundle satellitePlmnBundle = getSatellitePlmnBundle(context, subId);
        Set<RadioAccessSpecifier> specs = new LinkedHashSet<>();
        Set<String> plmnsToScan = new LinkedHashSet<>();

        for (String plmn : purchasablePlmnList) {
            processPlmnConfig(plmn, satellitePlmnBundle, specs, plmnsToScan);
        }

        if (specs.isEmpty()) {
            Log.d(TAG, "buildNetworkRequestForUpsellScan: No radio access specifiers built");
            return Optional.empty();
        }

        return Optional.of(new NetworkScanRequest(
                NetworkScanRequest.SCAN_TYPE_ONE_SHOT,
                specs.toArray(new RadioAccessSpecifier[0]),
                0, // searchPeriodicity
                60, // maxSearchTimeSec (hardcoded 60 in CL 2.B)
                false, // incrementalResults
                0, // incrementalResultsPeriodicity
                new ArrayList<>(plmnsToScan)
        ));
    }

    /** Extracts the satellite configuration bundle from CarrierConfig. */
    @Nullable
    private static PersistableBundle getSatellitePlmnBundle(Context context, int subId) {
        CarrierConfigManager configManager = context.getSystemService(CarrierConfigManager.class);
        if (configManager == null) {
            return null;
        }

        PersistableBundle carrierConfigs = configManager.getConfigForSubId(subId);
        return (carrierConfigs != null)
                ? carrierConfigs.getPersistableBundle(
                        CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE)
                : null;
    }

    /** Check the configuration for an individual PLMN and adds it to the spec set. */
    private static void processPlmnConfig(String plmn, PersistableBundle satellitePlmnBundle,
            Set<RadioAccessSpecifier> specs, Set<String> plmnsToScan) {

        PersistableBundle plmnConfig = (satellitePlmnBundle != null)
                ? satellitePlmnBundle.getPersistableBundle(plmn)
                : null;

        // If config is missing, add to target PLMNs and return
        if (plmnConfig == null) {
            Log.d(TAG, "processPlmnConfig: plmnConfig is null for " + plmn);
            plmnsToScan.add(plmn);
            return;
        }

        int[] techs = plmnConfig.getIntArray(
                CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY);
        int[] freqs = plmnConfig.getIntArray(
                CarrierConfigManager.KEY_SATELLITE_SUPPORTED_FREQUENCIES_INT_ARRAY);

        // If techs or freqs are missing, log and trigger fallback
        if (techs == null || freqs == null) {
            Log.d(TAG, "processPlmnConfig: techs or freqs are null for " + plmn
                    + ". techs=" + java.util.Arrays.toString(techs)
                    + ", freqs=" + java.util.Arrays.toString(freqs)
                    + ". Adding to fallback scan target.");
            plmnsToScan.add(plmn);
            return;
        }

        // Iterate through supported technologies to build specifiers
        for (int tech : techs) {
            int accessNetworkType = mapSatelliteTechToAccessNetworkType(tech);
            if (accessNetworkType == AccessNetworkConstants.AccessNetworkType.UNKNOWN) {
                Log.d(TAG, "processPlmnConfig: Skipping unknown technology: " + tech);
                continue;
            }

            RadioAccessSpecifier spec = buildRadioAccessSpecifier(accessNetworkType, freqs);
            if (spec != null) {
                specs.add(spec);
                plmnsToScan.add(plmn);
            }
        }
    }

    @Nullable
    private static RadioAccessSpecifier buildRadioAccessSpecifier(
            int accessNetworkType, int[] freqs) {
        if (freqs != null && freqs.length == 0) {
            Log.d(TAG, "buildRadioAccessSpecifier: freqs is empty");
            return null;
        }
        // Simplified version for CL 2.B: no band calculation or validation.
        return new RadioAccessSpecifier(accessNetworkType, null, freqs);
    }

    private static int mapSatelliteTechToAccessNetworkType(int tech) {
        return switch (tech) {
            case SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN,
                 SatelliteManager.NT_RADIO_TECHNOLOGY_LTE_DTC ->
                    AccessNetworkConstants.AccessNetworkType.EUTRAN;
            case SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN,
                 SatelliteManager.NT_RADIO_TECHNOLOGY_NR_DTC ->
                    AccessNetworkConstants.AccessNetworkType.NGRAN;
            default -> {
                Log.d(TAG, "mapSatelliteTechToAccessNetworkType: Unknown tech=" + tech);
                yield AccessNetworkConstants.AccessNetworkType.UNKNOWN;
            }
        };
    }
}
