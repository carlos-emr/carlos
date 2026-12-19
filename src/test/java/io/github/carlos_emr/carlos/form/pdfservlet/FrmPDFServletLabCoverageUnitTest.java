/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.pdfservlet;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;

import java.sql.SQLException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class FrmPDFServletLabCoverageUnitTest extends CarlosUnitTestBase {
    private final FrmRecord formRecord = mock(FrmRecord.class);
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/form/createpdf");

    private MockHttpServletResponse print(String edition) throws Exception {
        return print(edition, new MockHttpServletResponse());
    }

    private MockHttpServletResponse print(String edition, MockHttpServletResponse response) throws Exception {
        boolean old = "LabReq07".equals(edition);
        request.setParameter("__template", old ? "labReqForm07" : "labReqForm2010");
        request.setParameter("__cfgfile", old ? "labReqPrint07" : "labReqPrintEncounterForm2010");
        request.setParameter("form_class", edition);
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
        var servlet = new FrmPDFServlet();
        servlet.init(new MockServletConfig());
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "r", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        when(actor.getLoggedInProvider()).thenReturn(new Provider());
        try (var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory(edition)).thenReturn(formRecord))) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            servlet.doPost(request, response);
            assertThat(factory.constructed()).hasSize(1);
        }
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getContentType()).isNull();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        return response;
    }

    @ParameterizedTest
    @CsvSource({"LabReq07,psa,true", "LabReq10,psa,false", "LabReq10,vitd,true", "LabReq10,vitd,false"})
    void shouldRefuseConflictingCoverage_whenPostedOrForwardedAnswersOverlayARevision(
            String edition, String test, boolean forwarded) throws Exception {
        var saved = new Properties();
        saved.setProperty(test + "_insured", "checked='checked'");
        when(formRecord.getFormRecord(actor, 1, 7)).thenReturn(saved);
        if (forwarded) request.setAttribute(test + "_uninsured", "on");
        else request.setParameter(test + "_uninsured", "on");
        var response = print(edition);
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getErrorMessage()).contains("payment");
        assertThat(saved).hasSize(1).containsEntry(test + "_insured", "checked='checked'");
    }

    @ParameterizedTest
    @ValueSource(strings = {"LabReq07", "LabReq10"})
    void shouldNeverIssueAPartialOrder_whenTheRecordCannotBeRead(String edition) throws Exception {
        when(formRecord.getFormRecord(actor, 1, 7)).thenThrow(new SQLException("Read failed"));
        request.setParameter("psa_uninsured", "on");
        assertThat(print(edition).getStatus()).isEqualTo(500);
    }

    @Test
    void shouldKeepTheRefusalAndLogSafely_whenTheContainerCannotSendTheErrorPage() throws Exception {
        var saved = new Properties();
        saved.setProperty("psa_insured", "checked='checked'");
        when(formRecord.getFormRecord(actor, 1, 7)).thenReturn(saved);
        request.setParameter("psa_uninsured", "on");
        var response = spy(new MockHttpServletResponse());
        doThrow(new java.io.IOException("sensitive fixture")).when(response).sendError(eq(422), anyString());
        try (var logs = LogCapture.forLogger(FrmPDFServlet.class)) {
            assertThat(print("LabReq10", response).getStatus()).isEqualTo(422);
            assertThat(logs.messages()).anySatisfy(message ->
                    assertThat(message).contains("Unable to send 422").doesNotContain("sensitive fixture"));
        }
    }
}
