/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import java.util.List;
import java.util.Locale;
import java.util.StringTokenizer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;

/**
 * Shared clean-room resolver for BC invoice payee text, clinic-info visibility,
 * and custom vs. default clinic contact lines used across BC billing preferences,
 * receipts, and private-billing statements.
 *
 * @since 2026-12-19
 */
@Service
public class BcPayeeAndClinicDisplayResolver {

    private final PropertyDao propertyDao;
    private final SystemPreferencesDao systemPreferencesDao;
    private final ProviderDao providerDao;

    /**
     * Immutable representation of resolved clinic contact details for display on BC invoices.
     *
     * @param custom true when custom multi-line clinic info from system preferences is active
     * @param customText custom clinic text (empty when {@code custom} is false)
     * @param clinicName default clinic name
     * @param addressLine formatted default address line ({@code address, city, province postal})
     * @param phone primary clinic phone number
     * @param fax primary clinic fax number
     */
    public record ClinicDisplayBlock(
            boolean custom,
            String customText,
            String clinicName,
            String addressLine,
            String phone,
            String fax) {
    }

    /**
     * Constructs the resolver with its required persistence collaborators.
     *
     * @param propertyDao provider property repository
     * @param systemPreferencesDao system preferences repository
     * @param providerDao provider lookup repository
     */
    @Autowired
    public BcPayeeAndClinicDisplayResolver(PropertyDao propertyDao,
                                           SystemPreferencesDao systemPreferencesDao,
                                           ProviderDao providerDao) {
        this.propertyDao = propertyDao;
        this.systemPreferencesDao = systemPreferencesDao;
        this.providerDao = providerDao;
    }

    /**
     * Resolves the payee display text for a provider's billing preference.
     *
     * @param preference the provider's billing preference (may be null)
     * @param providerNo the provider number owning the preference
     * @param doctorPrefix true to prepend {@code "Dr. "} when resolving a provider payee
     * @return resolved payee display text, or {@code ""} when none is configured
     */
    public String resolvePayeeInfo(BillingPreference preference, String providerNo, boolean doctorPrefix) {
        if (preference == null) {
            return "";
        }
        String defaultPayeeNo = preference.getDefaultPayeeNo();
        if (defaultPayeeNo == null || defaultPayeeNo.isBlank() || "NONE".equals(defaultPayeeNo)) {
            return "";
        }
        if ("CUSTOM".equals(defaultPayeeNo)) {
            if (providerNo == null || providerNo.isBlank()) {
                return "";
            }
            List<Property> properties = propertyDao.findByNameAndProvider(
                    Property.PROPERTY_KEY.invoice_payee_info, providerNo);
            if (properties != null) {
                for (Property property : properties) {
                    if (property != null && property.getValue() != null) {
                        return property.getValue();
                    }
                }
            }
            return "";
        }

        Provider payeeProvider = providerDao.getProvider(defaultPayeeNo);
        if (payeeProvider == null) {
            return "";
        }
        String first = safeTrim(payeeProvider.getFirstName());
        String last = safeTrim(payeeProvider.getLastName());
        String fullName = (first + " " + last).trim();
        if (fullName.isEmpty()) {
            return "";
        }
        return doctorPrefix ? "Dr. " + fullName : fullName;
    }

    /**
     * Determines whether clinic contact details should be rendered beneath the payee block.
     * Defaults to {@code true} when no explicit provider property has been stored.
     *
     * @param providerNo the provider number to check
     * @return {@code true} if clinic details should be displayed
     */
    public boolean shouldDisplayClinicInfo(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return true;
        }
        List<Property> properties = propertyDao.findByNameAndProvider(
                Property.PROPERTY_KEY.invoice_payee_display_clinic, providerNo);
        if (properties == null || properties.isEmpty()) {
            return true;
        }
        return Boolean.TRUE.equals(propertyDao.isActiveBooleanProperty(
                Property.PROPERTY_KEY.invoice_payee_display_clinic, providerNo));
    }

    /**
     * Resolves either custom clinic text from system preferences or structured default
     * contact details from {@link ClinicData}.
     *
     * @param clinicData clinic data source (created lazily when null)
     * @return immutable {@link ClinicDisplayBlock} ready for HTML-encoded rendering
     */
    public ClinicDisplayBlock resolveClinicDisplay(ClinicData clinicData) {
        SystemPreferences useCustomPref = systemPreferencesDao.findPreferenceByName(
                SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_use_custom_clinic_info);
        if (isEnabledFlag(useCustomPref)) {
            SystemPreferences customInfoPref = systemPreferencesDao.findPreferenceByName(
                    SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_custom_clinic_info);
            String customText = customInfoPref != null ? nonNull(customInfoPref.getValue()) : "";
            return new ClinicDisplayBlock(true, customText, "", "", "", "");
        }

        ClinicData source = clinicData != null ? clinicData : new ClinicData();
        String clinicName = nonNull(source.getClinicName());
        String addressLine = formatAddressLine(
                source.getClinicAddress(),
                source.getClinicCity(),
                source.getClinicProvince(),
                source.getClinicPostal());
        String phone = firstDelimitedOrFallback(source.getClinicDelimPhone(), source.getClinicPhone());
        String fax = firstDelimitedOrFallback(source.getClinicDelimFax(), source.getClinicFax());

        return new ClinicDisplayBlock(false, "", clinicName, addressLine, phone, fax);
    }

    /**
     * Extracts the first pipe-delimited token if present, falling back to the raw value.
     *
     * @param delimited pipe-delimited contact string
     * @param fallback fallback single value
     * @return non-null resolved contact string
     */
    public static String firstDelimitedOrFallback(String delimited, String fallback) {
        if (delimited != null && !delimited.isEmpty()) {
            StringTokenizer tokenizer = new StringTokenizer(delimited, "|");
            if (tokenizer.hasMoreTokens()) {
                return tokenizer.nextToken();
            }
        }
        return nonNull(fallback);
    }

    private static boolean isEnabledFlag(SystemPreferences pref) {
        if (pref == null || pref.getValue() == null) {
            return false;
        }
        String normalized = pref.getValue().trim().toLowerCase(Locale.ROOT);
        return "on".equals(normalized) || "true".equals(normalized);
    }

    private static String formatAddressLine(String address, String city, String province, String postal) {
        String addrPart = nonNull(address);
        String cityPart = nonNull(city);
        String provPart = nonNull(province);
        String postalPart = nonNull(postal);
        StringBuilder sb = new StringBuilder();
        sb.append(addrPart);
        if (!cityPart.isEmpty()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(cityPart);
        }
        String regionPostal = (provPart + (provPart.isEmpty() || postalPart.isEmpty() ? "" : " ") + postalPart).trim();
        if (!regionPostal.isEmpty()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(regionPostal);
        }
        return sb.toString();
    }

    private static String nonNull(String value) {
        return value != null ? value : "";
    }

    private static String safeTrim(String value) {
        return value != null ? value.trim() : "";
    }
}
