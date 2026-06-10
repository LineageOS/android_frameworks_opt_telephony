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
import android.telephony.NetworkScanRequest;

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
     * @return A built NetworkScanRequest, or null if no specifiers could be built.
     */
    @Nullable
    public static NetworkScanRequest buildNetworkRequestForUpsellScan(
            Context context, SatelliteController satelliteController, int subId) {
        // Skeleton version for CL 2.A: always return null.
        return null;
    }
}
