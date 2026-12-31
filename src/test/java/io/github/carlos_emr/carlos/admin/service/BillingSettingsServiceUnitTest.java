/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Property.PROPERTY_KEY;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.GENERAL_SETTINGS_KEYS;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

@Tag("unit")
@Tag("admin")
@Tag("billing")
@DisplayName("What a clinic sets for its bills")
class BillingSettingsServiceUnitTest {

    private final PropertyDao properties = mock(PropertyDao.class);
    private final SystemPreferencesDao preferences = mock(SystemPreferencesDao.class);
    private final BillingSettingsService service = new BillingSettingsService(properties, preferences);

    private static Property row(PROPERTY_KEY key, String value) {
        Property property = new Property(key.name());
        property.setValue(value);
        return property;
    }

    @Test
    void shouldChangeEveryStoredRow_andInsertAMissingOne() {
        Property first = row(PROPERTY_KEY.default_billing_form, "GP");
        Property second = row(PROPERTY_KEY.default_billing_form, "INT");
        when(properties.findGlobalByName(PROPERTY_KEY.default_billing_form)).thenReturn(List.of(first, second));

        service.save(new BillingSettings(true, "A", "OB", false, null));

        assertThat(List.of(first, second)).extracting(Property::getValue).containsOnly("OB");
        verify(properties).merge(first);
        verify(properties).merge(second);
        ArgumentCaptor<Property> added = ArgumentCaptor.captor();
        verify(properties, times(2)).persist(added.capture());
        assertThat(added.getAllValues()).extracting(Property::getName, Property::getValue)
                .containsExactlyInAnyOrder(tuple("auto_populate_refer", "true"), tuple("bc_default_service_location", "A"));
    }

    @Test
    void shouldLeaveTheClinicsOwnText_whileItIsNotUsed() {
        service.save(new BillingSettings(false, "A", "OB", false, null));

        verify(preferences).upsertPreference(GENERAL_SETTINGS_KEYS.invoice_use_custom_clinic_info, "off");
        verify(preferences, never()).upsertPreference(eq(GENERAL_SETTINGS_KEYS.invoice_custom_clinic_info), any());
    }

    @Test
    void shouldReadTheCode_ofALocationStoredWithItsDescription() {
        when(properties.findGlobalByName(PROPERTY_KEY.bc_default_service_location))
                .thenReturn(List.of(row(PROPERTY_KEY.bc_default_service_location, "A|FAKE office")));
        when(properties.findGlobalByName(PROPERTY_KEY.auto_populate_refer))
                .thenReturn(List.of(row(PROPERTY_KEY.auto_populate_refer, "true")));

        assertThat(service.load().serviceLocation()).isEqualTo("A");
        assertThat(service.load().autoPopulateReferrer()).isTrue();
    }
}
