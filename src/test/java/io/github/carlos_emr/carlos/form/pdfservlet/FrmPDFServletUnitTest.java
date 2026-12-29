/**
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
package io.github.carlos_emr.carlos.form.pdfservlet;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("fast")
@Tag("security")
class FrmPDFServletUnitTest extends CarlosUnitTestBase {
    private final FrmPDFServlet servlet = new FrmPDFServlet();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/form/createpdf");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo actor = new LoggedInInfo();
    private SecurityInfoManager security;

    @BeforeEach
    void registerSecurity() throws Exception {
        servlet.init(new MockServletConfig());
        security = createAndRegisterMock(SecurityInfoManager.class);
        actor.setLoggedInProvider(new Provider());
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        request.setParameter("demographic_no", "123");
    }

    private void allowPatient() {
        when(security.hasPrivilege(actor, "_form", "r", "123")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 123)).thenReturn(true);
    }

    private void assertPackageRequired() throws Exception {
        try (var records = mockConstruction(FrmRecordFactory.class)) {
            servlet.service(request, response);
            assertThat(records.constructed()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNPROCESSABLE_CONTENT);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.formPrintedPageMissing");
        assertThat(response.getContentType()).isNull();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldRefuseEvenWithAValidClinicPdfAndMatchingLayout(String method, @TempDir Path clinic) throws Exception {
        allowPatient();
        request.setMethod(method);
        request.setParameter("__template", "ownForm");
        request.setParameter("__cfgfile", "own");
        request.setParameter("answer", "Synthetic example");
        try (var pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.save(clinic.resolve("ownForm.pdf").toFile());
        }
        Files.writeString(clinic.resolve("own.txt"), "answer: left, 50, 100, 0, BaseFont.HELVETICA, 12");
        var properties = CarlosProperties.getInstance();
        String before = properties.getProperty("pdfFORMDIR");
        properties.setProperty("pdfFORMDIR", clinic.toString());
        try {
            assertPackageRequired();
        } finally {
            if (before == null) properties.remove("pdfFORMDIR");
            else properties.setProperty("pdfFORMDIR", before);
        }
    }

    @Test
    void shouldRefuseAnOldBatchWithoutLoadingSavedAnswers() throws Exception {
        allowPatient();
        request.setParameter("form_class", "LabReq10");
        request.setParameter("formId", "42");
        request.setParameter("multiple", "2");
        assertPackageRequired();
    }

    @Test
    void shouldRejectUnauthenticatedRequests() throws Exception {
        request.getSession().invalidate();
        servlet.service(request, response);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(security);
    }

    @Test
    void shouldStopWhenTheUnauthenticatedClientDisconnects() throws IOException {
        request.getSession().invalidate();
        var disconnected = mock(HttpServletResponse.class);
        doThrow(new IOException("Client disconnected")).when(disconnected).sendError(HttpServletResponse.SC_FORBIDDEN);
        servlet.doPost(request, disconnected);
        verifyNoInteractions(security);
    }

    @Test
    void shouldRequireReadAccessToTheRequestedPatient() {
        allowPatient();
        request.setParameter("demographic_no", "999");
        assertThatThrownBy(() -> servlet.service(request, response))
                .isInstanceOf(SecurityException.class).hasMessageContaining("_form");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldRespectThePatientRecordLock() {
        when(security.hasPrivilege(actor, "_form", "r", "123")).thenReturn(true);
        assertThatThrownBy(() -> servlet.service(request, response))
                .isInstanceOf(SecurityException.class).hasMessage("Patient record access denied");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"00123", "+123", " 123", "123,_form"})
    void shouldRejectNonCanonicalPatientNumbers(String alias) {
        request.setParameter("demographic_no", alias);
        assertThatThrownBy(() -> servlet.service(request, response)).isInstanceOf(SecurityException.class);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(security);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldRequireGeneralReadPrivilegeWithoutAPatient(String patient) throws Exception {
        if (patient == null) request.removeParameter("demographic_no");
        else request.setParameter("demographic_no", patient);
        assertThatThrownBy(() -> servlet.service(request, response)).isInstanceOf(SecurityException.class);
        when(security.hasPrivilege(actor, "_form", "r", null)).thenReturn(true);
        assertPackageRequired();
    }
}
