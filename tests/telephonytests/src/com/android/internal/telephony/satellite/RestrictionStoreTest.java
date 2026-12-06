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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.testing.AndroidTestingRunner;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

@RunWith(AndroidTestingRunner.class)
public class RestrictionStoreTest {
    private static final int SUB_ID = 1;
    private static final int APPLICABLE_REASON = 1;
    private static final int NON_APPLICABLE_REASON = 2;

    private final Predicate<Integer> mApplicabilityCheck = reason -> reason == APPLICABLE_REASON;
    private final RestrictionStore mRestrictionStore = new RestrictionStore(mApplicabilityCheck);

    @Test
    public void testAddRestriction_applicable() {
        assertTrue(mRestrictionStore.addRestriction(SUB_ID, APPLICABLE_REASON));
        Set<Integer> expected = new HashSet<>(Collections.singletonList(APPLICABLE_REASON));
        assertEquals(expected, mRestrictionStore.getRestrictions(SUB_ID));
    }

    @Test
    public void testAddRestriction_nonApplicable() {
        assertFalse(mRestrictionStore.addRestriction(SUB_ID, NON_APPLICABLE_REASON));
        assertTrue(mRestrictionStore.getRestrictions(SUB_ID).isEmpty());
    }

    @Test
    public void testAddRestriction_duplicate() {
        assertTrue(mRestrictionStore.addRestriction(SUB_ID, APPLICABLE_REASON));
        assertFalse(mRestrictionStore.addRestriction(SUB_ID, APPLICABLE_REASON));
    }

    @Test
    public void testRemoveRestriction_applicable() {
        mRestrictionStore.addRestriction(SUB_ID, APPLICABLE_REASON);
        assertTrue(mRestrictionStore.removeRestriction(SUB_ID, APPLICABLE_REASON));
        assertTrue(mRestrictionStore.getRestrictions(SUB_ID).isEmpty());
    }

    @Test
    public void testRemoveRestriction_nonApplicable() {
        assertFalse(mRestrictionStore.removeRestriction(SUB_ID, NON_APPLICABLE_REASON));
    }

    @Test
    public void testRemoveRestriction_notFound() {
        assertFalse(mRestrictionStore.removeRestriction(SUB_ID, APPLICABLE_REASON));
    }

    @Test
    public void testGetRestrictions_empty() {
        assertTrue(mRestrictionStore.getRestrictions(SUB_ID).isEmpty());
    }
}
