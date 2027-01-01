/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.service.ClinicInformationService;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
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
class ClinicManageControllerPhoneUnitTest extends DirectoryPhoneWriterTestBase {
    @Override protected String input() { return "clinicPhone"; }
    @Override protected String number(Object row) { return (String) ReflectionTestUtils.getField(row, "clinicPhone"); }

    @Test
    void shouldKeepAdjacentLegacySlotsAndArchiveTheWholeChangedColumn_whenTwoEntriesAreFixed() throws Exception {
        var stored = new Clinic();
        stored.setId(37);
        ReflectionTestUtils.setField(stored, "clinicDelimPhone", "  legacy  |604 555 0100||");
        ReflectionTestUtils.setField(stored, "clinicDelimFax", " original fax ");
        var dao = bean(ClinicDAO.class);
        when(dao.getClinicForUpdate()).thenReturn(stored);
        String posted = "  legacy  |604=555-0101||604=555-0102";
        request.setParameter("clinicDelimPhone", posted);
        save();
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

    /** The numbers of the form are checked and stored by the service. */
    private void save() {
        new ClinicInformationService(bean(ClinicDAO.class), bean(SystemPreferencesDao.class),
                bean(PhoneOriginalDao.class),
                bean(org.springframework.transaction.PlatformTransactionManager.class))
                .save(37, clinic -> { }, null, request);
    }

    @Override protected String post(String shown, String typed) throws Exception {
        var dao = bean(ClinicDAO.class);
        var row = new Clinic();
        row.setId(37);
        ReflectionTestUtils.setField(row, "clinicPhone", shown);
        when(dao.getClinicForUpdate()).thenReturn(row);
        doAnswer(this::written).when(dao).save(any());
        request.setParameter(input(), typed);
        try {
            save();
            return "saved";
        } catch (PhoneColumnForm.Refused refused) {
            return answer(refused);
        }
    }
}
