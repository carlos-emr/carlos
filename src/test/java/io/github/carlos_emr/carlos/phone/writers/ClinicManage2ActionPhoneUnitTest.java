/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.web.ClinicManage2Action;
import java.util.List;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.*;

@Tag("unit")
class ClinicManage2ActionPhoneUnitTest extends DirectoryPhoneWriterTestBase {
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
        var action = new ClinicManage2Action();
        request.setParameter("method", "update");
        request.setParameter("clinic.clinicDelimPhone", posted);
        action.getClinic().setClinicDelimPhone(posted);
        assertThat(action.execute()).isEqualTo("success");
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
    void shouldRejectStaleClinicLinksAndWritesEvenIfAnotherClinicIsNowManaged() throws Exception {
        var dao = bean(ClinicDAO.class);
        var current = new Clinic();
        current.setId(10);
        when(dao.getClinic()).thenReturn(current);
        var action = new ClinicManage2Action();
        request.setMethod("GET");
        request.setParameter("expectedClinicId", "9");
        assertThat(action.execute()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(request.getAttribute("clinicForm")).isNull();

        request.setMethod("POST");
        request.setParameter("method", "update");
        request.setParameter("clinic.id", "9");
        assertThat(action.execute()).isEqualTo("none");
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
        assertThat(new ClinicManage2Action().execute()).isEqualTo("none");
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
        var action = new ClinicManage2Action();
        request.setParameter("method", "update");
        request.setParameter(input(), typed);
        action.getClinic().setClinicPhone(typed);
        return action.execute();
    }
}
