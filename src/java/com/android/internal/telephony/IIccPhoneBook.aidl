/*
** Copyright 2007, The Android Open Source Project
**
** Licensed under the Apache License, Version 2.0 (the "License");
** you may not use this file except in compliance with the License.
** You may obtain a copy of the License at
**
**     http://www.apache.org/licenses/LICENSE-2.0
**
** Unless required by applicable law or agreed to in writing, software
** distributed under the License is distributed on an "AS IS" BASIS,
** WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
** See the License for the specific language governing permissions and
** limitations under the License.
*/

package com.android.internal.telephony;

import android.content.ContentValues;

import com.android.internal.telephony.uicc.AdnCapacity;
import com.android.internal.telephony.uicc.AdnRecord;

/**
 * Interface for applications to access the ICC phone book.
 */
interface IIccPhoneBook {

    /**
     * Loads the AdnRecords in efid and returns them as a
     * List of AdnRecords
     *
     * @param efid the EF id of a ADN-like SIM. Must be one among EF_ADN,
     *        EF_FDN, EF_SDN, and EF_PBR.
     * @return List of AdnRecord
     * @throws SecurityException if the caller does not have
     *         android.permission.READ_CONTACTS permission.
     * @throws IllegalArgumentException if the efid is not supported.
     */
    @UnsupportedAppUsage
    List<AdnRecord> getAdnRecordsInEf(int efid);

    /**
     * Loads the AdnRecords in efid and returns them as a
     * List of AdnRecords
     *
     * @param efid the EF id of a ADN-like SIM. Must be one among EF_ADN,
     *        EF_FDN, EF_SDN, and EF_PBR.
     * @param subId user preferred subId
     * @return List of AdnRecord
     * @throws SecurityException if the caller does not have
     *         android.permission.READ_CONTACTS permission.
     * @throws IllegalArgumentException if the efid is not supported.
     */
    @UnsupportedAppUsage
    List<AdnRecord> getAdnRecordsInEfForSubscriber(int subId, int efid);

    /**
     * Replace oldAdn with newAdn in ADN-like record in EF
     *
     * getAdnRecordsInEf must be called at least once before this function,
     * otherwise an error will be returned
     *
     * @param efid must be one among EF_ADN, EF_FDN, and EF_SDN
     * @param oldTag adn tag to be replaced
     * @param oldPhoneNumber adn number to be replaced
     *        Set both oldTag and oldPhoneNubmer to "" means to replace an
     *        empty record, aka, insert new record
     * @param newTag adn tag to be stored
     * @param newPhoneNumber adn number ot be stored
     *        Set both newTag and newPhoneNubmer to "" means to replace the old
     *        record with empty one, aka, delete old record
     * @param pin2 required to update EF_FDN, otherwise must be null
     * @return true for success
     */
    @UnsupportedAppUsage
    boolean updateAdnRecordsInEfBySearch(int efid,
            String oldTag, String oldPhoneNumber,
            String newTag, String newPhoneNumber,
            String pin2);

    /**
     * Replace oldAdn with newAdn in ADN-like record in EF
     *
     * getAdnRecordsInEf must be called at least once before this function,
     * otherwise an error will be returned
     *
     * @param subId user preferred subId
     * @param efid must be one among EF_ADN, EF_FDN, EF_SDN, and EF_PBR.
     * @param values including ADN,EMAIL,ANR to be updated
     * @param pin2 required to update EF_FDN, otherwise must be null
     * @return true for success
     * @throws SecurityException if the caller does not have
     *         android.permission.WRITE_CONTACTS permission.
     * @throws IllegalArgumentException if the efid is not supported.
     */
    boolean updateAdnRecordsInEfBySearchForSubscriber(int subId,
            int efid, in ContentValues values, String pin2);

    /**
     * Update an ADN-like EF record by record index
     *
     * This is useful for iteration the whole ADN file, such as write the whole
     * phone book or erase/format the whole phonebook
     *
     * @param subId user preferred subId
     * @param efid must be a valid phonebook EF (e.g., EF_ADN, EF_FDN,
     *        EF_SDN, or USIM phonebook EFs). EF_PBR is not supported.
     * @param values including ADN,EMAIL,ANR to be updated
     * @param index is 1-based adn record index to be updated
     * @param pin2 required to update EF_FDN, otherwise must be null
     * @return true for success
     * @throws SecurityException if the caller does not have
     *         android.permission.WRITE_CONTACTS permission.
     * @throws IllegalArgumentException if the efid is not supported.
     */
    boolean updateAdnRecordsInEfByIndexForSubscriber(int subId, int efid, in ContentValues values,
            int index, String pin2);

    /**
     * Get the max number of records in efid
     *
     * @param efid the EF id of a ADN-like SIM. Must be one among EF_ADN,
     *        EF_FDN, EF_SDN, and EF_PBR.
     * @return  int[3] array
     *            recordSizes[0]  is the single record length
     *            recordSizes[1]  is the total length of the EF file
     *            recordSizes[2]  is the number of records in the EF file
     * @throws SecurityException if the caller does not have
     *         android.permission.READ_CONTACTS permission.
     * @throws IllegalArgumentException if the efid is not supported.
     */
    @UnsupportedAppUsage
    int[] getAdnRecordsSize(int efid);

    /**
     * Get the max number of records in efid
     *
     * @param efid the EF id of a ADN-like SIM. Must be one among EF_ADN,
     *        EF_FDN, EF_SDN, and EF_PBR.
     * @param subId user preferred subId
     * @return  int[3] array
     *            recordSizes[0]  is the single record length
     *            recordSizes[1]  is the total length of the EF file
     *            recordSizes[2]  is the number of records in the EF file
     * @throws SecurityException if the caller does not have
     *         android.permission.READ_CONTACTS permission.
     * @throws IllegalArgumentException if the efid is not supported.
     */
    @UnsupportedAppUsage
    int[] getAdnRecordsSizeForSubscriber(int subId, int efid);

    /**
     * Get the capacity of ADN records
     *
     * @param subId user preferred subId
     * @return AdnCapacity
     */
    AdnCapacity getAdnRecordsCapacityForSubscriber(int subId);
}
