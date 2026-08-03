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

import android.annotation.NonNull;
import android.util.Log;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Helper class to manage and store attach restrictions for satellite enablement strategies.
 */
public class RestrictionStore {
    private final String TAG = "RestrictionStore";
    private final Map<Integer, Set<Integer>> mAttachRestrictionsMap = new ConcurrentHashMap<>();
    private final Predicate<Integer> mApplicabilityCheck;

    public RestrictionStore(@NonNull Predicate<Integer> applicabilityCheck) {
        mApplicabilityCheck = applicabilityCheck;
    }

    /**
     * Add a restriction reason if it is applicable.
     *
     * @param subId The subId of the subscription.
     * @param restrictionReason The restriction reason to add.
     * @return {@code true} if the restriction was added, {@code false} otherwise.
     */
    public boolean addRestriction(int subId, int restrictionReason) {
        Log.d(TAG, "addRestriction: subId=" + subId + ", reason=" + restrictionReason);
        if (!mApplicabilityCheck.test(restrictionReason)) {
            Log.d(TAG, "addRestriction: restriction reason " + restrictionReason
                    + " is not applicable, ignoring.");
            return false;
        }
        Set<Integer> restrictions = mAttachRestrictionsMap.computeIfAbsent(subId,
                k -> ConcurrentHashMap.newKeySet());
        Log.d(TAG, "addRestriction: restrictions=" + restrictions);
        boolean added = restrictions.add(restrictionReason);
        Log.d(TAG, "addRestriction: after adding: restrictions=" + restrictions);
        return added;
    }

    /**
     * Remove a restriction reason if it is applicable.
     *
     * @param subId The subId of the subscription.
     * @param restrictionReason The restriction reason to remove.
     * @return {@code true} if the restriction was removed, {@code false} otherwise.
     */
    public boolean removeRestriction(int subId, int restrictionReason) {
        Log.d(TAG, "removeRestriction: subId=" + subId + ", reason=" + restrictionReason);
        if (!mApplicabilityCheck.test(restrictionReason)) {
            Log.d(TAG, "removeRestriction: restriction reason " + restrictionReason
                    + " is not applicable, ignoring.");
            return false;
        }
        Set<Integer> restrictions = mAttachRestrictionsMap.get(subId);
        if (restrictions == null) {
            Log.d(TAG, "removeRestriction: no restrictions found for subId=" + subId);
            return false;
        }
        Log.d(TAG, "removeRestriction: restrictions=" + restrictions);
        boolean removed = restrictions.remove(restrictionReason);
        Log.d(TAG, "removeRestriction: after removing: restrictions=" + restrictions);
        return removed;
    }

    /**
     * Get the restriction reasons.
     *
     * @param subId The subId of the subscription.
     * @return The set of restriction reasons.
     */
    @NonNull
    public Set<Integer> getRestrictions(int subId) {
        Set<Integer> restrictions = mAttachRestrictionsMap.get(subId);
        return restrictions != null
                ? Collections.unmodifiableSet(restrictions) : Collections.emptySet();
    }
}
