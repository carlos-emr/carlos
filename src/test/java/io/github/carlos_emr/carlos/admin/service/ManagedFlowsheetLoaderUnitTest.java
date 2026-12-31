/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.admin.service.ManagedFlowsheetLoader.ManagedFlowsheet;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@DisplayName("Flowsheets that an administrator can switch on and off")
@Tag("unit")
@Tag("admin")
class ManagedFlowsheetLoaderUnitTest extends CarlosUnitTestBase {

    private final Map<String, MeasurementFlowSheet> sheets = new HashMap<>();
    private final HashMap<String, Flowsheet> settings = new HashMap<>();

    private static MeasurementFlowSheet sheet(String name, boolean uploaded) {
        MeasurementFlowSheet sheet = mock(MeasurementFlowSheet.class);
        when(sheet.getName()).thenReturn(name);
        when(sheet.getDisplayName()).thenReturn("FAKE " + name);
        when(sheet.isUniversal()).thenReturn(true);
        when(sheet.getDxTriggersString()).thenReturn("icd9:250");
        when(sheet.getProgramTriggersString()).thenReturn("10");
        when(sheet.isUploadedDefinition()).thenReturn(uploaded);
        return sheet;
    }

    private static Flowsheet setting(boolean external, boolean enabled) {
        Flowsheet setting = new Flowsheet();
        setting.setExternal(external);
        setting.setEnabled(enabled);
        return setting;
    }

    @Test
    void shouldListTheFlowsheets_ofTheClinicAndOfPatients() {
        sheets.put("plain", sheet("plain", false));
        sheets.put("off", sheet("off", false));
        sheets.put("stored", sheet("stored", false));
        sheets.put("uploaded", sheet("uploaded", true));
        sheets.put("tracker", sheet("tracker", false));
        settings.put("off", setting(true, false));
        settings.put("stored", setting(false, true));
        Hashtable<String, String> names = new Hashtable<>();
        sheets.keySet().forEach(name -> names.put(name, "FAKE " + name));
        MeasurementFlowSheet ofAPatient = sheet("patient", false);
        MeasurementTemplateFlowSheetConfig config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowsheetDisplayNames()).thenReturn(names);
        names.keySet().forEach(name -> when(config.getFlowSheet(name)).thenReturn(sheets.get(name)));
        when(config.getAllScopedFlowsheets()).thenReturn(List.of(ofAPatient));
        when(config.getFlowsheetSettings()).thenReturn(settings);

        try (var registry = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            registry.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);

            assertThat(new ManagedFlowsheetLoader().load()).containsExactlyInAnyOrder(
                    entry("plain", false, true, true), entry("off", false, false, true), entry("stored", true, true, true),
                    entry("uploaded", true, true, true), entry("patient", true, true, false));
        }
    }

    private static ManagedFlowsheet entry(String name, boolean custom, boolean enabled, boolean clinicWide) {
        return new ManagedFlowsheet(name, "FAKE " + name, true, "icd9:250", "10", custom, enabled, clinicWide);
    }
}
