/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.web.ClinicManageController;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class ClinicManageControllerPhoneUnitTest extends DirectoryPhoneWriterTestBase {
    @Override protected String input() { return "clinic.clinicPhone"; }
    @Override protected String number(Object row) { return (String) ReflectionTestUtils.getField(row, "clinicPhone"); }

    @Test
    void shouldKeepAdjacentLegacySlotsAndArchiveTheWholeChangedColumn_whenTwoEntriesAreFixed() throws Exception {
        var stored = new Clinic();
        stored.setId(37);
        ReflectionTestUtils.setField(stored, "clinicDelimPhone", "  legacy  |604 555 0100||");
        ReflectionTestUtils.setField(stored, "clinicDelimFax", " original fax ");
        var dao = bean(ClinicDAO.class);
        when(dao.getClinic()).thenReturn(stored);
        String posted = "  legacy  |604=555-0101||604=555-0102";
        var action = newController(ClinicManageController.class);
        request.setParameter("method", "update");
        request.setParameter("clinic.clinicDelimPhone", posted);
        action.getClinic().setClinicDelimPhone(posted);
        assertThat(action.execute(request, response)).isEqualTo("success");
        String expected = "  legacy  |+16045550101||+16045550102";
        assertThat(ReflectionTestUtils.getField(stored, "clinicDelimPhone")).isEqualTo(expected);
        assertThat(ReflectionTestUtils.getField(stored, "clinicDelimFax")).isEqualTo(" original fax ");
        var originals = ArgumentCaptor.<List<PhoneOriginalRow>>captor();
        verify(bean(PhoneOriginalDao.class)).save(originals.capture(), eq("37"));
        assertThat(originals.getValue()).hasSize(1);
        var original = originals.getValue().getFirst();
        assertThat(original.field()).isEqualTo("clinic_delim_phone");
        assertThat(original.rowKey()).isEqualTo("37");
        assertThat(original.before()).isEqualTo(posted);
        assertThat(original.after()).isEqualTo(expected);
        var entries = new ObjectMapper().readTree(original.detailJson()).get("entries");
        assertThat(entries.size()).isEqualTo(2);
        assertThat(entries.get(0).get("entry").asInt()).isEqualTo(2);
        assertThat(entries.get(1).get("entry").asInt()).isEqualTo(4);
    }

    @Test
    void shouldPreserveClinicSettings_whenPartialUpdateOmitsSettingsMarker() throws Exception {
        var stored = new Clinic();
        stored.setId(37);
        when(bean(ClinicDAO.class).getClinic()).thenReturn(stored);
        var prefsDao = bean(SystemPreferencesDao.class);
        when(prefsDao.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_digital_signatures))
                .thenReturn(true);
        when(prefsDao.getReadIntPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, 0, 0, 4))
                .thenReturn(3);

        var action = newController(ClinicManageController.class);
        request.setParameter("method", "update");
        request.setParameter("clinic.id", "37");
        action.getClinic().setClinicName("CARLOS Clinic");

        assertThat(action.execute(request, response)).isEqualTo("success");
        verify(prefsDao, never()).upsertPreferences(any());
        assertThat(action.getClinic().isEnableDigitalSignatures()).isTrue();
        assertThat(action.getClinic().getRxInteractionWarningLevel()).isEqualTo(3);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldUpsertMigratedClinicSettings_whenSettingsMarkerSubmitted() throws Exception {
        var stored = new Clinic();
        stored.setId(37);
        when(bean(ClinicDAO.class).getClinic()).thenReturn(stored);
        var prefsDao = bean(SystemPreferencesDao.class);

        var action = newController(ClinicManageController.class);
        request.setParameter("method", "update");
        request.setParameter("clinic.id", "37");
        action.setClinicSettingsSubmitted(true);
        action.getClinic().setClinicName("CARLOS Clinic");
        action.getClinic().setEnableDigitalSignatures(true);
        action.getClinic().setRxInteractionWarningLevel(2);
        action.getClinic().setEnableGroupNotes(true);
        action.getClinic().setEnableEncounterTime(false);

        assertThat(action.execute(request, response)).isEqualTo("success");
        ArgumentCaptor<Map<SystemPreferences.CLINIC_SETTINGS_KEYS, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(prefsDao).upsertPreferences(captor.capture());
        assertThat(captor.getValue())
                .containsEntry(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_digital_signatures, "true")
                .containsEntry(SystemPreferences.CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, "2")
                .containsEntry(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes, "true")
                .containsEntry(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_encounter_time, "false");
    }

    @Test
    void shouldRejectStaleClinicLinksAndWritesEvenIfAnotherClinicIsNowManaged() throws Exception {
        var dao = bean(ClinicDAO.class);
        var current = new Clinic();
        current.setId(10);
        when(dao.getClinic()).thenReturn(current);
        var action = newController(ClinicManageController.class);
        when(bean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class)
                .hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        request.setMethod("GET");
        request.setParameter("expectedClinicId", "9");
        assertThat(action.execute(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(request.getAttribute("clinicForm")).isNull();

        request.setMethod("POST");
        request.setParameter("method", "update");
        request.setParameter("clinic.id", "9");
        assertThat(action.execute(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(409);
        verify(dao, never()).save(any());
    }

    @Test
    void shouldKeepNonPositiveLegacyClinicsReadOnlyEvenWhenTheClientOmitsTheId() throws Exception {
        var dao = bean(ClinicDAO.class);
        var current = new Clinic();
        current.setId(0);
        when(dao.getClinic()).thenReturn(current);
        request.setParameter("method", "update");
        assertThat(newController(ClinicManageController.class).execute(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(409);
        verify(dao, never()).save(any());
    }

    @Override protected String post(String shown, String typed) throws Exception {
        var dao = bean(ClinicDAO.class);
        var row = new Clinic();
        row.setId(37);
        ReflectionTestUtils.setField(row, "clinicPhone", shown);
        when(dao.getClinic()).thenReturn(row);
        doAnswer(this::written).when(dao).save(any());
        var action = newController(ClinicManageController.class);
        request.setParameter("method", "update");
        request.setParameter(input(), typed);
        action.getClinic().setClinicPhone(typed);
        return action.execute(request, response);
    }
}
