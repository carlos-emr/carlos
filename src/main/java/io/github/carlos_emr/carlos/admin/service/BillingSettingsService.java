/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Property.PROPERTY_KEY;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.GENERAL_SETTINGS_KEYS;

/**
 * Reads and saves what a clinic in British Columbia sets for its bills. A provider can have own values for the first
 * three settings.
 *
 * @since 2026-12-29
 */
@Service
public class BillingSettingsService {

    private final PropertyDao properties;
    private final SystemPreferencesDao systemPreferences;

    public BillingSettingsService(PropertyDao properties, SystemPreferencesDao systemPreferences) {
        this.properties = properties;
        this.systemPreferences = systemPreferences;
    }

    /** The stored settings. A location or form that is not stored is the one of carlos.properties. */
    public BillingSettings load() {
        CarlosProperties defaults = CarlosProperties.getInstance();
        String location = StringUtils.defaultIfEmpty(stored(PROPERTY_KEY.bc_default_service_location),
                defaults.getProperty("visittype", ""));
        String form = StringUtils.defaultIfEmpty(stored(PROPERTY_KEY.default_billing_form),
                defaults.getProperty("default_view", ""));
        return new BillingSettings("true".equals(stored(PROPERTY_KEY.auto_populate_refer)),
                codeOf(location), form.trim(),
                "on".equals(stored(GENERAL_SETTINGS_KEYS.invoice_use_custom_clinic_info)),
                stored(GENERAL_SETTINGS_KEYS.invoice_custom_clinic_info));
    }

    /** Saves all settings. The text for invoices stays as it is while the clinic's address is used instead. */
    @Transactional
    public void save(BillingSettings settings) {
        store(PROPERTY_KEY.auto_populate_refer, Boolean.toString(settings.autoPopulateReferrer()));
        store(PROPERTY_KEY.bc_default_service_location, settings.serviceLocation());
        store(PROPERTY_KEY.default_billing_form, settings.billingForm());
        if (settings.customClinicInfo()) {
            systemPreferences.upsertPreference(GENERAL_SETTINGS_KEYS.invoice_custom_clinic_info, settings.clinicInfo());
        }
        systemPreferences.upsertPreference(GENERAL_SETTINGS_KEYS.invoice_use_custom_clinic_info,
                settings.customClinicInfo() ? "on" : "off");
    }

    /** The code of a location that is written with its description, as in "A|Practitioner's Office - In Community". */
    private static String codeOf(String location) {
        return StringUtils.substringBefore(location, "|").trim();
    }

    private String stored(PROPERTY_KEY key) {
        return properties.findGlobalByName(key).stream().findFirst().map(Property::getValue).orElse("");
    }

    private String stored(GENERAL_SETTINGS_KEYS key) {
        SystemPreferences preference = systemPreferences.findPreferenceByName(key);
        return preference == null ? "" : preference.getValue();
    }

    private void store(PROPERTY_KEY key, String value) {
        List<Property> stored = properties.findGlobalByName(key);
        if (stored.isEmpty()) {
            Property property = new Property(key.name());
            property.setValue(value);
            properties.persist(property);
        }
        for (Property property : stored) {
            property.setValue(value);
            properties.merge(property);
        }
    }
}
