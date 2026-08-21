/*
 * Copyright (C) 2024 The Android Open Source Project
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

import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_UNKNOWN;
import static android.telephony.satellite.SatelliteManager.EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_UNKNOWN;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.Context;
import android.os.FileUtils;
import android.util.ArraySet;
import android.util.Log;

import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.telephony.TelephonyConfigData;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * SatelliteConfig is utility class for satellite.
 * It is obtained through the getConfig() at the SatelliteConfigParser.
 */
public class SatelliteConfig {

    private static final String TAG = "SatelliteConfig";
    private static final String SATELLITE_DIR_NAME = "satellite";
    private static final String S2_CELL_FILE_NAME = "s2_cell_file";
    private static final String SATELLITE_ACCESS_CONFIG_JSON_FILE_NAME =
            "satelltie_access_config.json";
    private int mVersion;
    /** Key: carrierId, Value: {@link SatelliteCarrierConfig}. */
    private final Map<Integer, SatelliteCarrierConfig> mSatelliteCarrierConfig =
            new ConcurrentHashMap<>();
    private Integer mCarrierRoamingMaxAllowedDataMode;
    private List<String> mSatelliteRegionCountryCodes;
    private Boolean mIsSatelliteRegionAllowed;
    private File mSatS2File;
    private File mSatelliteAccessConfigJsonFile;
    private List<String> mDeviceSatelliteProviders;
    private TelephonyConfigData.SatelliteConfigProto mConfigData;

    public SatelliteConfig() {
        logd("SatelliteConfig: constructing from scratch");
    }

    public SatelliteConfig(@NonNull SatelliteConfig satelliteConfig) {
        logd("SatelliteConfig: constructing through deep copy of: " + satelliteConfig);
        if (satelliteConfig.mConfigData == null) {
            loge("SatelliteConfig: satelliteConfig.mConfigData is null, return");
            return;
        }
        // Lite proto messages are immutable, so we can just share the reference or use copyFrom if
        // needed, but here the constructor logic expects to parse it again.
        // Actually the original code did 'new SatelliteConfig(satelliteConfig.mConfigData)'.
        // Since Lite objects are immutable, we can just call the other constructor.
        // However, we need to be careful. The original code:
        // new SatelliteConfig(satelliteConfig.mConfigData); -> calling the constructor below.
        // I will replicate that behavior.
        init(satelliteConfig.mConfigData);
    }

    public SatelliteConfig(@NonNull TelephonyConfigData.SatelliteConfigProto configData) {
        logd("SatelliteConfig: constructing with configData: " + configData);
        init(configData);
    }

    private void init(@NonNull TelephonyConfigData.SatelliteConfigProto configData) {
        mConfigData = configData;
        mVersion = mConfigData.getVersion();
        logd("mVersion: " + mVersion);
        buildCarrierSpecificConfigs();
        buildDeviceSpecificCarrierRoamingConfig();
        buildDeviceSatelliteRegion();
    }

    /**
     *  Builds the carrier-specific satellite configuration maps from the raw configuration data.
     *  This method iterates through CarrierSupportedSatelliteServicesProto in {@code mConfigData}
     *  and populates the {@code mSatelliteCarrierConfig} map.
     */
    private void buildCarrierSpecificConfigs() {
        List<TelephonyConfigData.CarrierSupportedSatelliteServicesProto>
                satelliteCarrlierConigList = mConfigData.getCarrierSupportedSatelliteServicesList();
        for (TelephonyConfigData.CarrierSupportedSatelliteServicesProto carrierProto :
                satelliteCarrlierConigList) {
            if (!carrierProto.hasCarrierId()) {
                loge("carrierProto doesn't have carrierId, continue ");
                continue;
            }

            int carrierId = carrierProto.getCarrierId();

            if (mSatelliteCarrierConfig.containsKey(carrierId)) {
                loge("Duplicate carrierId found: " + carrierId + ". "
                        + "Skipping further configurations for this ID.");
                continue;
            }

            SatelliteCarrierConfig config = new SatelliteCarrierConfig();

            List<TelephonyConfigData.SatelliteProviderCapabilityProto> satelliteCapabilities =
                    carrierProto.getSupportedSatelliteProviderCapabilitiesList();
            for (TelephonyConfigData.SatelliteProviderCapabilityProto capabilityProto :
                    satelliteCapabilities) {
                if (!capabilityProto.hasCarrierPlmn()) {
                    loge("no plmn, continue to next");
                    continue;
                }

                String carrierPlmn = capabilityProto.getCarrierPlmn();

                Set<Integer> allowedServices =
                        new HashSet<>(capabilityProto.getAllowedServicesList());

                Integer ntnConnectType = null;
                Integer ntnEmergencyCallToSatelliteHandover = null;
                if (capabilityProto.hasNtnConnectType()) {
                    ntnConnectType = capabilityProto.getNtnConnectType();
                }
                if (capabilityProto.hasNtnEmergencyCallToSatelliteHandover()) {
                    ntnEmergencyCallToSatelliteHandover =
                            capabilityProto.getNtnEmergencyCallToSatelliteHandover();
                }

                ProviderCapability providerCapability =
                        new ProviderCapability(ntnConnectType,
                                allowedServices,
                                ntnEmergencyCallToSatelliteHandover);
                config.mProviderCapabilities.put(carrierPlmn, providerCapability);
            }

            if (carrierProto.hasAttachSupported()) {
                config.mIsAttachSupported = carrierProto.getAttachSupported();
            }
            if (carrierProto.hasDataSupportMode()) {
                config.mDataSupportMode = carrierProto.getDataSupportMode();
            }
            if (carrierProto.hasNtnConnectType()) {
                config.mNtnConnectType = carrierProto.getNtnConnectType();
            }
            if (carrierProto.hasEmergencyMessagingSupported()) {
                config.mIsEmergencyMessagingSupported =
                        carrierProto.getEmergencyMessagingSupported();
            }
            if (carrierProto.hasEntitlementSupported()) {
                config.mIsEntitlementSupported =
                        carrierProto.getEntitlementSupported();
            }
            if (carrierProto.hasEntitlementServerUrl()) {
                config.mEntitlementServerUrl =
                        carrierProto.getEntitlementServerUrl();
            }
            if (carrierProto.hasConnectionHysteresisSec()) {
                config.mConnectHysteresisSec =
                        carrierProto.getConnectionHysteresisSec();
            }
            if (carrierProto.hasSatelliteNetworkAttachControlledWithFplmn()) {
                config.mIsSatelliteNetworkAttachControlledWithFplmn =
                        carrierProto.getSatelliteNetworkAttachControlledWithFplmn();
            }
            if (carrierProto.hasUpsellSupported()) {
                config.mIsUpsellSupported =
                        carrierProto.getUpsellSupported();
            }
            mSatelliteCarrierConfig.put(carrierId, config);
        }
        logd("mSatelliteCarrierConfig: " + mSatelliteCarrierConfig);
    }

    private void buildDeviceSpecificCarrierRoamingConfig() {
        if (!mConfigData.hasCarrierRoamingConfig()) {
            logd("buildCarrierRoamingConfig: carrierRoamingConfig empty");
        } else {
            mCarrierRoamingMaxAllowedDataMode =
                    mConfigData.getCarrierRoamingConfig().getMaxAllowedDataMode();
            logd("buildCarrierRoamingConfig: mCarrierRoamingMaxAllowedDataMode is "
                    + mCarrierRoamingMaxAllowedDataMode);

            if (mConfigData.getCarrierRoamingConfig().getDeviceSatellitePlmnCount() == 0) {
                logd("buildCarrierRoamingConfig: deviceSatellitePlmn is null, set empty list");
                mDeviceSatelliteProviders = new ArrayList<>();
            } else {
                mDeviceSatelliteProviders =
                        mConfigData.getCarrierRoamingConfig().getDeviceSatellitePlmnList();
                logd("buildCarrierRoamingConfig: mDeviceSatelliteProviders: "
                        + String.join(", ", mDeviceSatelliteProviders));
            }
        }
    }

    private void buildDeviceSatelliteRegion() {
        logd("buildDeviceSatelliteRegion");
        if (!mConfigData.hasDeviceSatelliteRegion()) {
            logd("mConfigData.deviceSatelliteRegion: empty");
        } else {
            if (mConfigData.getDeviceSatelliteRegion().getCountryCodesCount() == 0) {
                logd("mConfigData.deviceSatelliteRegion.countryCodes is null, set empty list");
                mSatelliteRegionCountryCodes = new ArrayList<>();
            } else {
                mSatelliteRegionCountryCodes =
                        mConfigData.getDeviceSatelliteRegion().getCountryCodesList();
                logd("mSatelliteRegionCountryCodes: "
                        + String.join(",", mSatelliteRegionCountryCodes));
            }

            mIsSatelliteRegionAllowed = mConfigData.getDeviceSatelliteRegion().getIsAllowed();
            logd("mIsSatelliteRegionAllowed: " + mIsSatelliteRegionAllowed);

            mSatS2File = null;
            if (mConfigData.getDeviceSatelliteRegion().hasS2CellFile()
                    && !mConfigData.getDeviceSatelliteRegion().getS2CellFile().isEmpty()) {
                logd("s2CellFile size: "
                        + mConfigData.getDeviceSatelliteRegion().getS2CellFile().size());
            } else {
                logd("s2CellFile: empty");
            }

            mSatelliteAccessConfigJsonFile = null;
            if (mConfigData.getDeviceSatelliteRegion().hasSatelliteAccessConfigFile()
                    && !mConfigData.getDeviceSatelliteRegion().getSatelliteAccessConfigFile()
                            .isEmpty()) {
                logd("satellite_access_config_json size: "
                        + mConfigData.getDeviceSatelliteRegion()
                                .getSatelliteAccessConfigFile().size());
            } else {
                logd("satellite_access_config_json: empty");
            }
        }
    }

    /**
     * @return An {@link Integer} representing the value of
     * {@code mCarrierRoamingMaxAllowedDataMode}. Returns {@code null} if it is not set,
     * which usually implies missing or incomplete configuration
     */
    @Nullable
    public Integer getSatelliteMaxAllowedDataMode() {
        if (mCarrierRoamingMaxAllowedDataMode != null) {
            return mCarrierRoamingMaxAllowedDataMode;
        }
        logd("mCarrierRoamingMaxAllowedDataMode : mConfigData is null or no config data");
        return null;
    }

    /**
     * @param subId the subscription identifier.
     * @return Whether satellite PLMN scan and attachment are supported for the subscription id.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Boolean isSatelliteAttachSupportedBySubId(int subId) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return isSatelliteAttachSupportedByCarrierId(carrierId);
    }

    /**
     * @param carrierId the carrier identifier.
     * @return Whether satellite PLMN scan and attachment are supported for the carrier.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Boolean isSatelliteAttachSupportedByCarrierId(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        return (config != null) ? config.mIsAttachSupported : null;
    }

    /**
     * @param subId the subscription identifier.
     * @return Satellite network data traffic support mode for the subscription id.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Integer getSatelliteDataSupportModeBySubId(int subId) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return getSatelliteDataSupportModeByCarrierId(carrierId);
    }

    /**
     * @param carrierId the carrier identifier.
     * @return Satellite network data traffic support mode for the carrier.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Integer getSatelliteDataSupportModeByCarrierId(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        return (config != null) ? config.mDataSupportMode : null;
    }

    /**
     * @param subId the subscription identifier.
     * @return Satellite connection method for the subscription id.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Integer getSatelliteNtnConnectTypeBySubId(int subId) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return getSatelliteNtnConnectTypeByCarrierId(carrierId);
    }

    /**
     * @param carrierId the carrier identifier.
     * @return Satellite connection method for the carrier.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Integer getSatelliteNtnConnectTypeByCarrierId(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        return (config != null) ? config.mNtnConnectType : null;
    }

    /**
     * Gets the detailed satellite configurations per PLMN for the given subscription id.
     *
     * @param subId The subscription id to fetch the configurations for.
     * @return A list containing detailed configuration values per PLMN string.
     *         Returns an empty map if no configuration is found for the given subscription id.
     */
    @NonNull
    public List<PlmnConfig> getSatellitePlmnConfigsBySubId(int subId) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return getSatellitePlmnConfigsByCarrierId(carrierId);
    }

    /**
     * Gets the detailed satellite configurations per PLMN for the given carrier.
     *
     * @param carrierId The carrier ID to fetch the configurations for.
     * @return A list containing detailed configuration values per PLMN string.
     *         Returns an empty map if no configuration is found for the given carrier.
     */
    @NonNull
    public List<PlmnConfig> getSatellitePlmnConfigsByCarrierId(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        if (config == null) {
            return Collections.emptyList();
        }

        return config.mProviderCapabilities.entrySet().stream()
                .map(e -> {
                    Integer connectType = e.getValue().getNtnConnectType();
                    int ntnConnectType = (connectType != null) ? connectType
                            : CARRIER_ROAMING_NTN_CONNECT_UNKNOWN;

                    Integer handoverType = e.getValue().getNtnEmergencyCallToSatelliteHandover();
                    int ntnHandoverType = (handoverType != null) ? handoverType
                            : EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_UNKNOWN;

                    return new PlmnConfig(e.getKey(), ntnConnectType, ntnHandoverType);
                })
                .collect(Collectors.toList());
    }

    /**
     * Gets the satellite configuration for the given subscription id and plmn.
     *
     * @param subId The subscription id to fetch the configuration for.
     * @param plmn The PLMN string to match.
     * @return The {@link PlmnConfig} for the given subscription id and PLMN, or {@code null} if no
     *         configuration is found.
     */
    @Nullable
    public PlmnConfig getSatellitePlmnConfigBySubId(int subId, @NonNull String plmn) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return getSatellitePlmnConfigByCarrierId(carrierId, plmn);
    }

    /**
     * Gets the satellite configuration for the given carrier and plmn.
     *
     * @param carrierId The carrier ID to fetch the configuration for.
     * @param plmn The PLMN string to match.
     * @return The {@link PlmnConfig} for the given carrier and PLMN, or {@code null} if no
     *         configuration is found.
     */
    @Nullable
    public PlmnConfig getSatellitePlmnConfigByCarrierId(int carrierId, @NonNull String plmn) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        if (config == null) {
            return null;
        }

        return config.mProviderCapabilities.entrySet().stream()
                .filter(e -> e.getKey().equals(plmn))
                .map(e -> {
                    Integer connectType = e.getValue().getNtnConnectType();
                    int ntnConnectType = (connectType != null) ? connectType :
                            CARRIER_ROAMING_NTN_CONNECT_UNKNOWN;

                    Integer handoverType = e.getValue().getNtnEmergencyCallToSatelliteHandover();
                    int ntnHandoverType = (handoverType != null) ? handoverType
                            : EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_UNKNOWN;

                    return new PlmnConfig(e.getKey(), ntnConnectType, ntnHandoverType);
                })
                .findFirst()
                .orElse(null);
    }

    /**
     * Get the satellite configuration of satellite connection hysteresis time
     * for the given subId which the device continues in satellite mode after it loses
     * the connection with the satellite network.
     *
     * @param subId the subscription identifier.
     * @return The connection hysteresis in seconds for the subscription id.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Integer getConnectHysteresisSecBySubId(int subId) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return getConnectHysteresisSecByCarrierId(carrierId);
    }

    /**
     * Get the satellite configuration of satellite connection hysteresis time
     * for the given carrierId which the device continues in satellite mode after it loses
     * the connection with the satellite network.
     *
     * @param carrierId the carrier identifier.
     * @return The connection hysteresis in seconds for the carrier.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Integer getConnectHysteresisSecByCarrierId(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        return (config != null) ? config.mConnectHysteresisSec : null;
    }

    /**
     * @param subId the subscription identifier.
     * @return Whether satellite emergency messaging is supported for the subscription id.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Boolean isEmergencyMessagingSupportedBySubId(int subId) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return isEmergencyMessagingSupportedByCarrierId(carrierId);
    }

    /**
     * @param carrierId the carrier identifier.
     * @return Whether satellite emergency messaging is supported for the carrier.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Boolean isEmergencyMessagingSupportedByCarrierId(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        return (config != null) ? config.mIsEmergencyMessagingSupported : null;
    }

    /**
     * @param subId the subscription identifier.
     * @return Whether to use satellite entitlement check server query for the subscription id.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Boolean isSatelliteEntitlementSupportedBySubId(int subId) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return isSatelliteEntitlementSupportedByCarrierId(carrierId);
    }

    /**
     * @param carrierId the carrier identifier.
     * @return Whether to use satellite entitlement check server query for the carrier.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Boolean isSatelliteEntitlementSupportedByCarrierId(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        return (config != null) ? config.mIsEntitlementSupported : null;
    }

    /**
     * @param subId the subscription identifier.
     * @return The URL of the entitlement server for the subscription id.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public String getSatelliteEntitlementServerUrlBySubId(int subId) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return getSatelliteEntitlementServerUrlByCarrierId(carrierId);
    }

    /**
     * @param carrierId the carrier identifier.
     * @return The URL of the entitlement server for the carrier.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public String getSatelliteEntitlementServerUrlByCarrierId(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        return (config != null) ? config.mEntitlementServerUrl : null;
    }

    /**
     * @param subId the subscription identifier.
     * @return Whether satellite network attach controlled with FPLMN is enabled for the
     * subscription id. Returns {@code null} if it is not set.
     */
    @Nullable
    public Boolean isSatelliteNetworkAttachControlledWithFplmnBySubId(int subId) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return isSatelliteNetworkAttachControlledWithFplmnByCarrierId(carrierId);
    }

    /**
     * @param carrierId the carrier identifier.
     * @return Whether satellite network attach controlled with FPLMN is enabled for the carrier.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Boolean isSatelliteNetworkAttachControlledWithFplmnByCarrierId(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        return (config != null) ? config.mIsSatelliteNetworkAttachControlledWithFplmn : null;
    }

    /**
     * @param subId the subscription identifier.
     * @return Whether carrier roaming satellite upsell is supported for the
     * subscription id. Returns {@code null} if it is not set.
     */
    @Nullable
    public Boolean isUpsellSupportedBySubId(int subId) {
        int carrierId = SatelliteServiceUtils.getCarrierIdFromSubscription(subId);
        return isUpsellSupportedByCarrierId(carrierId);
    }

    /**
     * @param carrierId the carrier identifier.
     * @return Whether carrier roaming satellite upsell is supported for the carrier.
     * Returns {@code null} if it is not set.
     */
    @Nullable
    public Boolean isUpsellSupportedByCarrierId(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        return (config != null) ? config.mIsUpsellSupported : null;
    }

    /**
     * Overrides the satellite max allowed data mode.
     *
     * @param maxAllowedDataMode the new max allowed data mode
     */
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PRIVATE)
    public void overrideSatelliteMaxAllowedDataMode(int maxAllowedDataMode) {
        logd("overrideSatelliteMaxAllowedDataMode: " + maxAllowedDataMode);
        mCarrierRoamingMaxAllowedDataMode = maxAllowedDataMode;
    }

    /**
     * Get satellite plmns for carrier
     *
     * @param carrierId the carrier identifier.
     * @return Plmns corresponding to carrier identifier.
     */
    @NonNull
    public List<String> getAllSatellitePlmnsForCarrier(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        if (config != null) {
            List<String> result = new ArrayList<>(config.mProviderCapabilities.keySet());
            return result;
        }
        return new ArrayList<>();
    }

    /**
     * Get supported satellite services of all providers for a carrier.
     * The format of the return value - Key: PLMN, Value: Set of supported satellite services.
     *
     * @param carrierId the carrier identifier.
     * @return all supported satellite services for a carrier
     */
    @NonNull
    public Map<String, Set<Integer>> getSupportedSatelliteServices(int carrierId) {
        SatelliteCarrierConfig config = mSatelliteCarrierConfig.get(carrierId);
        Map<String, Set<Integer>> resultMap = new HashMap<>();
        if (config != null) {
            for (Map.Entry<String, ProviderCapability> entry :
                    config.mProviderCapabilities.entrySet()) {
                String plmn = entry.getKey();
                Set<Integer> allowedServices = entry.getValue().getAllowedServices();
                if (!allowedServices.isEmpty()) {
                    resultMap.put(plmn, allowedServices);
                }
            }
        }
        return resultMap;
    }

    /**
     * Get carrier identifier set for the satellite
     *
     * @return carrier identifier set from the config data.
     */
    @NonNull
    public Set<Integer> getAllSatelliteCarrierIds() {
        if (mSatelliteCarrierConfig != null) {
            Set<Integer> carrierIds = new ArraySet<>(mSatelliteCarrierConfig.keySet());
            logd("getAllSatelliteCarrierIds: " + carrierIds);
            return carrierIds;
        }
        return new ArraySet<>();
    }

    /**
     * @return satellite region country codes
     */
    @NonNull
    public List<String> getDeviceSatelliteCountryCodes() {
        if (mSatelliteRegionCountryCodes != null) {
            return mSatelliteRegionCountryCodes;
        }
        logd("getDeviceSatelliteCountryCodes : mConfigData is null or no config data");
        return new ArrayList<>();
    }

    /**
     * @return satellite access allow value, if there is no config data then it returns null.
     */
    @Nullable
    public Boolean isSatelliteDataForAllowedRegion() {
        if (mIsSatelliteRegionAllowed == null) {
            logd("getIsSatelliteRegionAllowed : mConfigData is null or no config data");
        }
        return mIsSatelliteRegionAllowed;
    }

    /**
     * @return satellite provider plmn list, if there is no config data then it returns empty.
     */
    @NonNull
    public List<String> getDeviceSatelliteProviderList() {
        if (mDeviceSatelliteProviders == null) {
            logd("getDeviceSatelliteProviderList : mDeviceSatelliteProviders is null");
            return new ArrayList<>();
        }
        return mDeviceSatelliteProviders;
    }

    /**
     * @param context the Context
     * @return satellite s2_cell_file path
     */
    @Nullable
    public File getSatelliteS2CellFile(@Nullable Context context) {
        if (context == null) {
            logd("getSatelliteS2CellFile : context is null");
            return null;
        }

        if (isFileExist(mSatS2File)) {
            logd("File mSatS2File is already exist");
            return mSatS2File;
        }

        if (mConfigData != null && mConfigData.hasDeviceSatelliteRegion()) {
            mSatS2File = copySatelliteFileToPhoneDirectory(
                    context, mConfigData.getDeviceSatelliteRegion().getS2CellFile().toByteArray(),
                    S2_CELL_FILE_NAME);
            return mSatS2File;
        }
        logd("getSatelliteS2CellFile: "
                + "mConfigData is null or mConfigData.deviceSatelliteRegion is null");
        return null;
    }

    /**
     * @param context the Context
     * @return satellite access config json path
     */
    @Nullable
    public File getSatelliteAccessConfigJsonFile(@Nullable Context context) {
        if (context == null) {
            logd("getSatelliteAccessConfigJsonFile : context is null");
            return null;
        }

        if (isFileExist(mSatelliteAccessConfigJsonFile)) {
            logd("File mSatelliteAccessConfigJsonFile is already exist");
            return mSatelliteAccessConfigJsonFile;
        }

        if (mConfigData != null && mConfigData.hasDeviceSatelliteRegion()) {
            mSatelliteAccessConfigJsonFile = copySatelliteFileToPhoneDirectory(context,
                    mConfigData.getDeviceSatelliteRegion().getSatelliteAccessConfigFile()
                            .toByteArray(),
                    SATELLITE_ACCESS_CONFIG_JSON_FILE_NAME);
            return mSatelliteAccessConfigJsonFile;
        }
        logd("mSatelliteAccessConfigJsonFile: "
                + "mConfigData is null or mConfigData.deviceSatelliteRegion is null");
        return null;
    }

    /**
     * Get the version of satellite config data
     *
     * @return version corresponding version number of satellite config data.
     */
    @NonNull
    public int getSatelliteConfigDataVersion() {
        logd("getSatelliteConfigDataVersion: mVersion: " + mVersion);
        return mVersion;
    }

    /**
     * @param context       the Context
     * @param byteArrayFile byte array type of protobuffer config data
     * @return the path for satellite_file in phone process
     */
    @Nullable
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PRIVATE)
    public File copySatelliteFileToPhoneDirectory(@Nullable Context context,
            @Nullable byte[] byteArrayFile, String fileName) {

        if (context == null || byteArrayFile == null) {
            logd("copySatelliteFileToPhoneDirectory : context or byteArrayFile are null");
            return null;
        }

        File satelliteFileDir = context.getDir(SATELLITE_DIR_NAME, Context.MODE_PRIVATE);
        if (!satelliteFileDir.exists()) {
            satelliteFileDir.mkdirs();
        }

        Path targetSatelliteFilePath = satelliteFileDir.toPath().resolve(fileName);
        try {
            InputStream inputStream = new ByteArrayInputStream(byteArrayFile);
            if (inputStream == null) {
                logd("copySatelliteFileToPhoneDirectory: Resource=" + fileName
                        + " not found");
            } else {
                Files.copy(inputStream, targetSatelliteFilePath,
                        StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            loge("copySatelliteFileToPhoneDirectory: ex=" + ex);
        }
        logd("targetSatelliteFilePath's path: "
                + targetSatelliteFilePath.toAbsolutePath().toString());
        return targetSatelliteFilePath.toFile();
    }

    /**
     * This method cleans the Satellite Config OTA resources and it should be used only in CTS/Unit
     * tests
     */
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PRIVATE)
    public void cleanOtaResources(@Nullable Context context) {
        if (context == null) {
            logd("cleanOtaResources : context is null");
            return;
        }
        try {
            File satelliteFileDir = context.getDir(SATELLITE_DIR_NAME, Context.MODE_PRIVATE);
            if (!satelliteFileDir.exists()) {
                logd("cleanOtaResources: " + SATELLITE_DIR_NAME
                        + " does not exist. No need to clean.");
                return;
            }
            logd("cleanOtaResources: Deleting contents under " + SATELLITE_DIR_NAME);
            FileUtils.deleteContents(satelliteFileDir);
        } catch (Exception e) {
            loge("cleanOtaResources error : " + e);
        }
    }

    /**
     * This method cleans the Satellite Config OTA resources and it should be used only in CTS/Unit
     * tests
     */
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PRIVATE)
    public boolean hasSatelliteS2CellFile() {
        if (mConfigData != null && mConfigData.hasDeviceSatelliteRegion()) {
            if (mConfigData.getDeviceSatelliteRegion().hasS2CellFile()
                    && !mConfigData.getDeviceSatelliteRegion().getS2CellFile().isEmpty()) {
                logd("hasSatelliteS2CellFile: s2CellFile is exist");
                return true;
            }
        }
        logd("hasSatelliteS2CellFile: s2CellFile is not exist");
        return false;
    }

    /**
     * This method cleans the Satellite Config OTA resources and it should be used only in CTS/Unit
     * tests
     */
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PRIVATE)
    public boolean hasSatelliteAccessConfigFile() {
        if (mConfigData != null && mConfigData.hasDeviceSatelliteRegion()) {
            if (mConfigData.getDeviceSatelliteRegion().hasSatelliteAccessConfigFile()
                    && !mConfigData.getDeviceSatelliteRegion().getSatelliteAccessConfigFile()
                            .isEmpty()) {
                logd("hasSatelliteAccessConfigFile: satelliteAccessConfigFile is exist");
                return true;
            }
        }
        logd("hasSatelliteAccessConfigFile: satelliteAccessConfigFile is not exist");
        return false;
    }

    /**
     * @return {@code true} if the SatS2File is already existed and {@code false} otherwise.
     */
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PRIVATE)
    public boolean isFileExist(@Nullable File file) {
        if (file == null) {
            logd("isFileExist : file is null");
            return false;
        }
        return file.exists();
    }

    private static void logd(@NonNull String log) {
        Log.d(TAG, log);
    }

    private static void loge(@NonNull String log) {
        Log.e(TAG, log);
    }

    @Override
    public String toString() {
        return "SatelliteConfig{"
                + "mVersion=" + mVersion
                + ", mCarrierRoamingMaxAllowedDataMode=" + mCarrierRoamingMaxAllowedDataMode
                + ", mSatelliteRegionCountryCodes=" + mSatelliteRegionCountryCodes
                + ", mIsSatelliteRegionAllowed=" + mIsSatelliteRegionAllowed
                + ", mSatS2File=" + mSatS2File
                + ", mSatelliteAccessConfigJsonFile=" + mSatelliteAccessConfigJsonFile
                + ", mSatelliteCarrierConfig=" + mSatelliteCarrierConfig
                + ", mConfigData=" + mConfigData
                + "}";
    }

    /** Represents the satellite configuration(ntnConnectType, ntnEmergencyCallToSatelliteHandover)
     *  for a specific PLMN. */
    public static class PlmnConfig {
        /** The Public Land Mobile Network string. */
        @NonNull private final String mPlmn;
        /** The Non-Terrestrial Network connect type for this PLMN. */
        private final int mNtnConnectType;
        /** The NTN emergency call to satellite handover for this PLMN. */
        private final int mNtnEmergencyCallToSatelliteHandover;

        /**
         * @param plmn The PLMN string.
         * @param ntnConnectType The NTN connect type.
         * @param ntnEmergencyCallToSatelliteHandover The NTN emergency call to satellite handover.
         */
        public PlmnConfig(@NonNull String plmn, int ntnConnectType,
                int ntnEmergencyCallToSatelliteHandover) {
            this.mPlmn = plmn;
            this.mNtnConnectType = ntnConnectType;
            this.mNtnEmergencyCallToSatelliteHandover = ntnEmergencyCallToSatelliteHandover;
        }

        /** @return The PLMN string. */
        @NonNull
        public String getPlmn() {
            return mPlmn;
        }

        /** @return The NTN connect type. */
        public int getNtnConnectType() {
            return mNtnConnectType;
        }

        /** @return The NTN emergency call to satellite handover. */
        public int getNtnEmergencyCallToSatelliteHandover() {
            return mNtnEmergencyCallToSatelliteHandover;
        }
    }

    /**
     * Represents the capabilities of a specific Satellite Provider (PLMN).
     * Maps to SatelliteProviderCapabilityProto.
     */
    private static class ProviderCapability {
        @Nullable
        private final Integer mNtnConnectType;
        @NonNull
        private final Set<Integer> mAllowedServices;
        @Nullable
        private final Integer mNtnEmergencyCallToSatelliteHandover;

        ProviderCapability(
                @Nullable Integer ntnConnectType,
                @NonNull Set<Integer> allowedServices,
                @Nullable Integer ntnEmergencyCallToSatelliteHandover) {
            this.mNtnConnectType = ntnConnectType;
            this.mAllowedServices = allowedServices;
            this.mNtnEmergencyCallToSatelliteHandover = ntnEmergencyCallToSatelliteHandover;
        }

        @Nullable
        Integer getNtnConnectType() {
            return mNtnConnectType;
        }

        @NonNull
        Set<Integer> getAllowedServices() {
            return mAllowedServices;
        }

        @Nullable
        Integer getNtnEmergencyCallToSatelliteHandover() {
            return mNtnEmergencyCallToSatelliteHandover;
        }

        @Override
        public String toString() {
            return "ProviderCapability{"
                    + "mNtnConnectType=" + mNtnConnectType
                    + ", mAllowedServices=" + mAllowedServices
                    + ", mNtnEmergencyCallToSatelliteHandover="
                    + mNtnEmergencyCallToSatelliteHandover
                    + "}";
        }
    }

    private static class SatelliteCarrierConfig {
        /** Key: PLMN (String), Value: ProviderCapability object */
        @NonNull
        Map<String, ProviderCapability> mProviderCapabilities = new ConcurrentHashMap<>();
        @Nullable
        Boolean mIsAttachSupported;
        @Nullable
        Integer mDataSupportMode;
        @Nullable
        Integer mNtnConnectType;
        @Nullable
        Boolean mIsEmergencyMessagingSupported;
        @Nullable
        Boolean mIsEntitlementSupported;
        @Nullable
        String mEntitlementServerUrl;
        @Nullable
        Integer mConnectHysteresisSec;
        @Nullable
        Boolean mIsSatelliteNetworkAttachControlledWithFplmn;
        @Nullable
        Boolean mIsUpsellSupported;

        @Override
        public String toString() {
            return "SatelliteCarrierConfig{"
                    + "mProviderCapabilities="
                    + mProviderCapabilities
                    + ", mIsAttachSupported="
                    + mIsAttachSupported
                    + ", mDataSupportMode="
                    + mDataSupportMode
                    + ", mNtnConnectType="
                    + mNtnConnectType
                    + ", mIsEmergencyMessagingSupported="
                    + mIsEmergencyMessagingSupported
                    + ", mIsEntitlementSupported="
                    + mIsEntitlementSupported
                    + ", mEntitlementServerUrl='"
                    + mEntitlementServerUrl + '\''
                    + ", mConnectHysteresisSec="
                    + mConnectHysteresisSec
                    + ", mIsSatelliteNetworkAttachControlledWithFplmn="
                    + mIsSatelliteNetworkAttachControlledWithFplmn
                    + ", mIsUpsellSupported="
                    + mIsUpsellSupported
                    + '}';
        }
    }
}
