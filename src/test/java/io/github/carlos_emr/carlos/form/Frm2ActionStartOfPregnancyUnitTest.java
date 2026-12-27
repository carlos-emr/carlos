/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Properties;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** What a save does with the start of pregnancy on the first page of the Rourke 2017 and 2020 records. */
@Tag("unit")
@Tag("form")
class Frm2ActionStartOfPregnancyUnitTest extends CarlosUnitTestBase {
    private final FrmRecord formRecord = mock(FrmRecord.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/form/formname");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private void submit(String form, String submit, String startOfPregnancy, String birthDate) throws Exception {
        request.setParameter("form_class", form);
        request.setParameter("form_link", "formrourke" + form.substring(6) + "complete.jsp");
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
        request.setParameter("submit", submit);
        request.setParameter("c_startOfGestation", startOfPregnancy);
        request.setParameter("c_birthDate", birthDate);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        for (String right : new String[] {"r", "w"}) {
            when(security.hasPrivilege(actor, "_form", right, null)).thenReturn(true);
            when(security.hasPrivilege(actor, "_form", right, "1")).thenReturn(true);
        }
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        when(formRecord.saveFormRecord(eq(actor), any(Properties.class))).thenReturn(8);
        when(formRecord.getGraph(eq(actor), eq(1), eq(7))).thenReturn(new Properties());
        when(formRecord.findActionValue(submit)).thenReturn(submit);
        when(formRecord.createActionURL(submit, submit, "1", submit.equals("graph") ? "7" : "8")).thenReturn(submit);
        try (var servlet = mockStatic(ServletActionContext.class);
             var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory(form)).thenReturn(formRecord))) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            new Frm2Action().execute();
            assertThat(factory.constructed()).hasSize(1);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "Rourke2017, save,         28/03/2",
            "Rourke2017, autosaveAjax, 28/3/23",
            "Rourke2017, exit,         31/02/2024",
            "Rourke2020, save,         28/03/0002",
            "Rourke2020, autosaveAjax, about March",
            "Rourke2020, exit,         31/08/2024",
            "Rourke2020, save,         23/11/2026"})
    void shouldStoreNothing_whenTheStartOfPregnancyCannotBeOne(String form, String submit, String startOfPregnancy) throws Exception {
        submit(form, submit, startOfPregnancy, "30/08/2024");

        verify(formRecord, never()).saveFormRecord(any(), any());
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getErrorMessage()).contains("start of pregnancy", "28/03/2023", "birth");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "Rourke2017, save,         23/11/2023, 30/08/2024",
            "Rourke2017, autosaveAjax, 3/1/2024,   30/08/2024",
            "Rourke2020, exit,         2023-11-23, 30/08/2024",
            "Rourke2020, save,         30/08/2024, 30/08/2024",
            "Rourke2020, save,         '',         30/08/2024",
            // Without a birth date there is nothing to compare with.
            "Rourke2020, save,         23/11/2023, ''"})
    void shouldStoreTheRecord_whenTheStartOfPregnancyIsPossible(String form, String submit, String startOfPregnancy, String birthDate) throws Exception {
        submit(form, submit, startOfPregnancy, birthDate);

        verify(formRecord).saveFormRecord(any(), any());
        assertThat(response.getStatus()).isLessThan(400);
    }

    /** A growth graph is drawn from the stored record, so a date typed on the page does not stand in its way. */
    @ParameterizedTest
    @ValueSource(strings = {"Rourke2017", "Rourke2020"})
    void shouldDrawTheGraph_whenTheDateOnThePageIsUnreadable(String form) throws Exception {
        submit(form, "graph", "28/03/2", "30/08/2024");

        verify(formRecord).getGraph(any(), eq(1), eq(7));
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
