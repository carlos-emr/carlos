/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.PMmodule.utility.ProgramAccessCache;
import io.github.carlos_emr.carlos.PMmodule.web.admin.ProgramManager2Action;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.*;

@Tag("unit")
class ProgramManager2ActionPhoneUnitTest extends DirectoryPhoneWriterTestBase {
    private ProgramManager2Action action;
    private boolean programsEnabled = true;

    @Test
    void shouldRefuseTheSaveBeforePhoneValidation_whenProgramsAreDisabled() throws Exception {
        programsEnabled = false;
        assertThat(post("+16045550101", "invalid")).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(503);
        verify(bean(ProgramManager.class), never()).saveProgram(any());
    }

    @Test
    void shouldRedisplayTheSubmittedNumbers_whenAnotherBusinessRuleRejectsTheProgram() throws Exception {
        request.setParameter("program.holdingTank", "on");
        request.setParameter("program.fax", "604-555-0104");
        assertThat(post("+16045550101", "604-555-0103")).isEqualTo("edit");
        assertThat(action.getProgram().getPhone()).isEqualTo("604-555-0103");
        assertThat(action.getProgram().getFax()).isEqualTo("604-555-0104");
        verify(bean(ProgramManager.class), never()).saveProgram(any());
    }

    @Override protected String input() { return "program.phone"; }
    @Override protected String number(Object row) { return (String) ReflectionTestUtils.getField(row, "phone"); }

    @Override protected String post(String shown, String typed) throws Exception {
        var manager = bean(ProgramManager.class);
        var stored = new Program(); stored.setId(37);
        ReflectionTestUtils.setField(stored, "phone", shown);
        when(manager.getProgram(Integer.valueOf(37))).thenReturn(stored);
        doAnswer(this::written).when(manager).saveProgram(any());
        when(bean(ProviderManager.class).getProvider("77")).thenReturn(new Provider());
        var bound = new Program(); bound.setId(37); bound.setName("FAKE Program"); bound.setPhone(typed);
        bound.setHoldingTank(request.getParameter("program.holdingTank") != null);
        bound.setFax(request.getParameter("program.fax"));
        action = spy(new ProgramManager2Action());
        doReturn("Program rejected").when(action).getText(anyString());
        doReturn("Program saved").when(action).getText(anyString(), anyString());
        doReturn("edit").when(action).edit();
        action.setProgram(bound);
        request.setParameter("method", "save"); request.setParameter("program.facilityId", "1");
        request.setParameter("program.programStatus", "active"); request.setParameter("old_maxAllowed", "1");
        request.setParameter("old_name", "FAKE previous"); request.setParameter(input(), typed);
        request.getSession().setAttribute("user", "77");
        try (var audit = mockStatic(LogAction.class); var access = mockStatic(ProgramAccessCache.class);
                var properties = mockStatic(CarlosProperties.class)) {
            var settings = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            when(settings.isProgramsEnabled()).thenReturn(programsEnabled);
            return action.execute();
        }
    }
}
