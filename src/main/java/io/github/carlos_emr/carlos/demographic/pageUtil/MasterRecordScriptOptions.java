/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.demographic.DemographicExtensionScript;

/**
 * Configuration for the linked scripts on one authorized registration or edit response.
 * The provider's preference and clinic settings are read for every rendering.
 *
 * @param validatePostal whether Canadian postal codes are checked
 * @param checkReferral whether Ontario referral numbers are checked
 * @param isoEnabled whether to populate ISO province selectors
 * @param defaultProvince configured fallback for a missing province
 * @param openEncounterInTab current provider's encounter preference
 * @param extensionIntegrity SHA-384 of the optional clinic script, empty when absent
 */
public record MasterRecordScriptOptions(boolean validatePostal, boolean checkReferral, boolean isoEnabled,
                                        String defaultProvince, boolean openEncounterInTab, String extensionIntegrity) {
    static MasterRecordScriptOptions from(CarlosProperties properties, boolean openEncounterInTab) {
        return from(properties, properties.getProperty("demographic.default_province", ""), openEncounterInTab);
    }

    /** A new patient starts in the clinic's province; a stored record without one is never given it. */
    static MasterRecordScriptOptions forRegistration(CarlosProperties properties) {
        String province = StringUtils.firstNonBlank(properties.getProperty("demographic.default_province"),
                properties.getProperty("hctype"), properties.getProperty("billregion"));
        return from(properties, StringUtils.trimToEmpty(province), false);
    }

    private static MasterRecordScriptOptions from(CarlosProperties properties, String defaultProvince,
                                                  boolean openEncounterInTab) {
        return new MasterRecordScriptOptions(
                "false".equals(properties.getProperty("skip_postal_code_validation", "false")),
                !"true".equals(properties.getProperty("SKIP_REFERRAL_NO_CHECK", "false")),
                "true".equals(properties.getProperty("iso3166.2.enabled", "false")),
                defaultProvince, openEncounterInTab,
                DemographicExtensionScript.from(properties).integrity());
    }
}
