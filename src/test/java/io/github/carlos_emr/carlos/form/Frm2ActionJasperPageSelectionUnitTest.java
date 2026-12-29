/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.form.util.JasperReportPdfPrint;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/** Check the actual pages sent to Jasper and the native popup/download contract. */
@Tag("unit")
@Tag("form")
class Frm2ActionJasperPageSelectionUnitTest extends CarlosUnitTestBase {
    private void print(String action, String edition, List<Integer> expected, String... pages) throws Exception {
        print(new MockHttpServletResponse(), action, edition, expected, pages);
    }

    private void print(MockHttpServletResponse response, String action, String edition,
                       List<Integer> expected, String... pages) throws Exception {
        printRevision(response, action, edition, "7", expected, pages);
    }

    private void printRevision(MockHttpServletResponse response, String action, String edition,
                               String revision, List<Integer> expected, String... pages) throws Exception {
        var request = new MockHttpServletRequest("POST", "/form/formname");
        request.setParameter("form_class", edition);
        request.setParameter("demographic_no", "1");
        if (revision != null) request.setParameter("formId", revision);
        request.setParameter("submit", action);
        if (pages.length > 0) request.setParameter("__cfgfile", pages);
        var actor = mock(LoggedInInfo.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(actor), eq("_form"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "r", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        var formRecord = mock(FrmRecord.class, withSettings().extraInterfaces(JasperReportPdfPrint.class));
        try (var servlet = mockStatic(CurrentRequest.class);
             var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory(edition)).thenReturn(formRecord))) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(new Frm2Action().execute()).isEqualTo(PageSupport.NONE);
            assertThat(factory.constructed()).hasSize(1);
        }
        var printer = (JasperReportPdfPrint) formRecord;
        if (expected.isEmpty()) {
            verify(printer, never()).PrintJasperPdf(any(), any(), any(), any(), any());
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentType()).isNull();
            assertThat(response.getHeader("Content-Disposition")).isNull();
        } else {
            verify(printer).PrintJasperPdf(any(), eq(actor), eq(1), eq(Integer.valueOf(revision)), eq(expected));
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            String disposition = "Rourke2020".equals(edition) ? "inline" : "attachment";
            assertThat(response.getHeader("Content-Disposition"))
                    .isEqualTo(disposition + "; filename=\"" + edition + "_" + revision + ".pdf\"");
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "unknown", "2147483648"})
    void shouldRejectMissingOrInvalidRevisionBeforeOpeningThePdf(String revision) throws Exception {
        var response = new MockHttpServletResponse();
        printRevision(response, "printAllJasperReport", "Rourke2017", revision, List.of(), "rourke2017printCfgPg1");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0"})
    void shouldKeepExplicitNewRecordPrintIdentifiers(String revision) throws Exception {
        printRevision(new MockHttpServletResponse(), "printAll", "Rourke2020", revision, List.of(2),
                "Rourke2020printCfgPg2");
    }

    @ParameterizedTest
    @CsvSource({"Rourke2017,rourke2017", "Rourke2020,Rourke2020"})
    void shouldPreserveBothNativePrintAllConventions(String edition, String prefix) throws Exception {
        print("printAllJasperReport", edition, List.of(1, 2, 3, 4), prefix + "printCfgPg1", prefix + "printCfgPg2",
                prefix + "printCfgPg3", prefix + "printCfgPg4");
    }

    @ParameterizedTest
    @CsvSource({"Rourke2017,rourke2017", "Rourke2020,Rourke2020", "Rourke2020,rourke2020"})
    void shouldRenderOnlyRequestedPagesOnceInDocumentOrder(String edition, String prefix) throws Exception {
        print("printAllJasperReport", edition, List.of(1, 3),
                prefix + "printCfgPg3", prefix + "printCfgPg1", prefix + "printCfgPg3");
    }

    @ParameterizedTest
    @CsvSource({"Rourke2017,rourke2017", "Rourke2020,Rourke2020"})
    void shouldHonorSinglePageForLegacyPrintAllAction(String edition, String prefix) throws Exception {
        print("printAll", edition, List.of(2), prefix + "printCfgPg2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "other", "Rourke2020printCfgPg0", "Rourke2020printCfgPg5",
            "Rourke2020printCfgPg01", "rourke2017printCfgPg2"})
    void shouldRejectInvalidOrMixedPageSetsBeforeRendering(String invalid) throws Exception {
        print("printAllJasperReport", "Rourke2020", List.of(), "Rourke2020printCfgPg1", invalid);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Rourke2017", "Rourke2020"})
    void shouldRejectMissingSelectionBeforeRendering(String edition) throws Exception {
        print("printAllJasperReport", edition, List.of());
    }

    @Test
    void shouldRejectUnsupportedEditions_evenWhenThePagePrefixMatches() throws Exception {
        print("printAllJasperReport", "Other", List.of(), "OtherprintCfgPg1");
    }

    @Test
    void shouldStopWithoutRendering_whenSendingTheRejectionFails() throws Exception {
        var disconnected = new MockHttpServletResponse() {
            @Override
            public void sendError(int status, String message) throws IOException {
                super.sendError(status, message);
                throw new IOException("Disconnected while sending error");
            }
        };

        print(disconnected, "printAllJasperReport", "Rourke2020", List.of(), "Rourke2020printCfgPg5");

        assertThat(disconnected.getErrorMessage()).isEqualTo("Invalid report page selection");
        assertThat(disconnected.getContentAsByteArray()).isEmpty();
    }
}
