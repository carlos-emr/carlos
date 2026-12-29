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

import java.io.ByteArrayOutputStream;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.DocumentException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Authorization contract for the standard-form PDF servlet.
 *
 * <p>This servlet is mapped at {@code /form/createpdf} and is not exempt from {@code LoginFilter},
 * so authentication was enforced — but authentication is not authorization. The patient whose form
 * is rendered comes straight from the {@code demographic_no} request parameter and is handed to
 * {@code FrmRecord.getFormRecord}, which issues raw SQL with no gate of its own. Any authenticated
 * user, including a role holding no {@code _form} privilege at all, could therefore stream any
 * patient's stored form as a PDF — and the audit line is written only after the bytes are sent.</p>
 */
@DisplayName("FrmPDFServlet unit tests")
@Tag("unit")
@Tag("fast")
@Tag("security")
class FrmPDFServletUnitTest extends CarlosUnitTestBase {

    @RegisterExtension
    final EmptyFormPages pages = new EmptyFormPages("ownForm")
            .with("twoSheets", 2)
            .layout("own", "answer: left, 50, 100, 0, BaseFont.HELVETICA, 12")
            .layout("blank", "# No fields configured")
            .layout("unfinished", "answer: left, 50")
            .layout("plot", """
                    __className: io.github.carlos_emr.carlos.form.graphic.FrmPdfGraphicGrowthChart
                    __origX: 60
                    __origY: 450
                    __nMaxPixX: 120
                    __nMaxPixY: 200
                    __fStartX: 0
                    __fEndX: 10
                    __fStartY: 0
                    __fEndY: 100
                    age: weight
                    """);

    private SecurityInfoManager securityInfoManager;

    @BeforeEach
    void registerSecurity() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
    }

    /** A request carrying an authenticated session, which is all the pre-existing gate required. */
    private MockHttpServletRequest authenticatedRequest(String demographicNo) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/form/createpdf");
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        request.getSession().setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        request.setParameter("demographic_no", demographicNo);
        return request;
    }

    @Test
    @DisplayName("should refuse to render a form for a demographic the caller may not read")
    void shouldRefuseRender_whenDemographicNotReadable() {
        FrmPDFServlet servlet = new HeaderOnlyFrmPDFServlet();
        MockHttpServletRequest request = authenticatedRequest("999");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> servlet.doPost(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_form");
        // No bytes may reach the client: the point is that PHI is withheld, not merely that an
        // exception is raised somewhere after the stream has started.
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should pass the gate when the caller may read the requested demographic")
    void shouldPassGate_whenDemographicReadable() {
        // The positive control. Without it, a check that denied unconditionally would satisfy the
        // test above while breaking every legitimate form print.
        //
        // Asserts the GATE, not the rendered bytes. Generation continues past the gate into
        // LogAction.addLogSynchronous, which needs Spring beans this unit JVM has none of; doPost
        // catches that and sendError()s, resetting the buffer. Asserting on the body would therefore
        // be asserting on an unrelated environmental failure, and would go red for reasons that have
        // nothing to do with authorization.
        FrmPDFServlet servlet = new HeaderOnlyFrmPDFServlet();
        MockHttpServletRequest request = authenticatedRequest("123");
        when(securityInfoManager.hasPrivilege(
                nullable(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(
                nullable(LoggedInInfo.class), eq(123))).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatCode(() -> servlet.doPost(request, response))
                .doesNotThrowAnyException();
        verify(securityInfoManager).hasPrivilege(
                nullable(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"));
        verify(securityInfoManager).isAllowedAccessToPatientRecord(
                nullable(LoggedInInfo.class), eq(123));
    }

    @Test
    @DisplayName("should scope the privilege check to the requested patient rather than any patient")
    void shouldScopeCheck_toRequestedDemographic() {
        // Granting read on one patient must not release another's form. An unscoped check — passing
        // null as the demographic, which is the easy mistake here — would pass this test's setup and
        // then serve patient 999, so this pins the scoping specifically.
        FrmPDFServlet servlet = new HeaderOnlyFrmPDFServlet();
        when(securityInfoManager.hasPrivilege(
                nullable(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"))).thenReturn(true);
        MockHttpServletRequest request = authenticatedRequest("999");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> servlet.doPost(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_form");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should reject an unauthenticated request before any privilege lookup")
    void shouldReject_whenNoAuthenticatedSession() throws Exception {
        FrmPDFServlet servlet = new HeaderOnlyFrmPDFServlet();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/form/createpdf");
        request.setParameter("demographic_no", "123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.doPost(request, response);

        assertThat(response.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    /** The printed page travels with the package of the form, so a print without it explains that and gives no PDF. */
    @ParameterizedTest
    @ValueSource(strings = {"bcar1", "labReqForm2010", ""})
    void shouldExplainThatThePrintedPageIsMissing_whenTheClinicHasNone(String template) throws Exception {
        MockHttpServletRequest request = readable(authenticatedRequest("123"));
        request.setParameter("__template", template);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FrmPDFServlet servlet = new FrmPDFServlet();
        servlet.init(new MockServletConfig());

        servlet.doPost(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNPROCESSABLE_CONTENT);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.formPrintedPageMissing");
        assertThat(response.getContentType()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    /** Several pages in one print: one page without its paper refuses the whole print. */
    @Test
    void shouldPrintNothing_whenOnePageOfSeveralIsMissing() throws Exception {
        MockHttpServletRequest request = readable(authenticatedRequest("123"));
        request.setParameter("multiple", "2");
        request.setParameter("__template", "ownForm");
        request.setParameter("__cfgfile", "own");
        request.setParameter("__template1", "bcar2");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FrmPDFServlet servlet = new FrmPDFServlet();
        servlet.init(new MockServletConfig());

        servlet.doPost(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNPROCESSABLE_CONTENT);
        assertThat(response.getContentAsByteArray()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    private void assertLayoutRefused(MockHttpServletRequest request) throws Exception {
        var servlet = new FrmPDFServlet();
        servlet.init(new MockServletConfig());
        var response = new MockHttpServletResponse();
        servlet.doPost(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNPROCESSABLE_CONTENT);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.formPrintLayoutMissing");
        assertThat(response.getContentType()).isNull();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "blank", "unfinished", "labReqPrint07", "growthBoyLength0_36Print"})
    void shouldRefuseAClinicPageWithoutItsLayout(String layout) throws Exception {
        var request = readable(authenticatedRequest("123"));
        request.setParameter("__template", "ownForm");
        request.setParameter("__cfgfile", layout);
        assertLayoutRefused(request);
    }

    @Test
    void shouldRefuseWhenThePrintRequestHasNoLayout() throws Exception {
        var request = readable(authenticatedRequest("123"));
        request.setParameter("__template", "ownForm");
        assertLayoutRefused(request);
    }

    @Test
    void shouldRefuseWhenThePdfHasMorePagesThanLayouts() throws Exception {
        var request = readable(authenticatedRequest("123"));
        request.setParameter("__template", "twoSheets");
        request.setParameter("__cfgfile", "own");
        assertLayoutRefused(request);
    }

    @Test
    void shouldRefuseTheWholeBatchWhenTheLastLayoutIsMissing() throws Exception {
        var request = readable(authenticatedRequest("123"));
        request.setParameter("multiple", "2");
        request.setParameter("__template", "ownForm");
        request.setParameter("__cfgfile", "own");
        request.setParameter("__template1", "ownForm");
        request.setParameter("__cfgfile1", "missing");
        assertLayoutRefused(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"growthChartGirlGraphic2", "blank", "own"})
    void shouldRefuseTheWholeSheetWhenASecondGraphIsUnavailable(String second) throws Exception {
        var request = readable(authenticatedRequest("123"));
        request.setParameter("__template", "ownForm");
        request.setParameter("__cfgfile", "own");
        request.setParameter("__cfgGraphicFile", "plot", second);
        assertLayoutRefused(request);
    }

    /** A clinic can still print on its own page when it supplies the matching layouts. */
    @Test
    void shouldPrintOnThePageOfTheClinic_whenItKeepsOne() throws Exception {
        MockHttpServletRequest request = readable(authenticatedRequest("123"));
        request.setParameter("__template", "ownForm");
        request.setParameter("__cfgfile", "own");
        request.setParameter("__cfgGraphicFile", "plot");
        request.setParameter("age", "3");
        request.setParameter("weight", "18");
        request.setParameter("answer", "Synthetic example");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FrmPDFServlet servlet = new FrmPDFServlet();
        servlet.init(new MockServletConfig());

        servlet.doPost(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        try (var pdf = Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(new PDFTextStripper().getText(pdf)).contains("Synthetic example");
        }
    }

    private MockHttpServletRequest readable(MockHttpServletRequest request) {
        var actor = (LoggedInInfo) request.getSession().getAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY);
        actor.setLoggedInProvider(new Provider());
        when(securityInfoManager.hasPrivilege(
                nullable(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(
                nullable(LoggedInInfo.class), eq(123))).thenReturn(true);
        return request;
    }

    @Test
    void shouldFailTheResponse_whenPageGenerationFails() throws Exception {
        FrmPDFServlet servlet = new FrmPDFServlet() {
            @Override
            protected ByteArrayOutputStream generatePDFDocumentBytes(
                    HttpServletRequest request, ServletContext context, ByteArrayOutputStream output, int page)
                    throws DocumentException {
                throw new DocumentException("Synthetic form rendering failure");
            }
        };
        servlet.init(new MockServletConfig());
        MockHttpServletRequest request = authenticatedRequest("123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(
                nullable(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(
                nullable(LoggedInInfo.class), eq(123))).thenReturn(true);

        servlet.doPost(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getContentType()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should reject non-canonical demographic_no aliases and patient-record lockouts")
    void shouldRejectNonCanonicalAliasOrLockedPatient_whenGeneratingFormPdf() throws Exception {
        FrmPDFServlet servlet = new HeaderOnlyFrmPDFServlet();
        servlet.init(new MockServletConfig()); // the canonical render below reads the servlet context
        // Every downstream check allows, so an alias can only be refused by canonicalization itself.
        when(securityInfoManager.hasPrivilege(
                nullable(LoggedInInfo.class), eq("_form"), eq("r"), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(
                nullable(LoggedInInfo.class), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);

        for (String alias : java.util.List.of("00123", "+123", " 123", "123,_form")) {
            MockHttpServletResponse aliasResp = new MockHttpServletResponse();
            assertThatThrownBy(() -> servlet.doPost(authenticatedRequest(alias), aliasResp))
                    .isInstanceOf(SecurityException.class);
            assertThat(aliasResp.getContentAsByteArray()).isEmpty();
        }
        verify(securityInfoManager, org.mockito.Mockito.never())
                .isAllowedAccessToPatientRecord(nullable(LoggedInInfo.class), org.mockito.ArgumentMatchers.anyInt());

        // The canonical identifier is served while the patient is accessible.
        MockHttpServletResponse canonicalResp = new MockHttpServletResponse();
        try {
            servlet.doPost(authenticatedRequest("123"), canonicalResp);
        } catch (Exception e) {
            throw new AssertionError("canonical demographic_no must be served", e);
        }
        assertThat(canonicalResp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(canonicalResp.getContentAsByteArray()).containsExactly(1, 2, 3, 4);

        when(securityInfoManager.isAllowedAccessToPatientRecord(
                nullable(LoggedInInfo.class), eq(123))).thenReturn(false);

        MockHttpServletResponse lockedResp = new MockHttpServletResponse();
        assertThatThrownBy(() -> servlet.doPost(authenticatedRequest("123"), lockedResp))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");
        assertThat(lockedResp.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should enforce general _form privilege when demographic_no is omitted or empty")
    void shouldEnforceGeneralFormPrivilege_whenDemographicNoOmittedOrEmpty() throws Exception {
        FrmPDFServlet servlet = new HeaderOnlyFrmPDFServlet();
        MockHttpServletRequest omittedDenied = new MockHttpServletRequest("POST", "/form/createpdf");
        LoggedInInfo.setLoggedInInfoIntoSession(omittedDenied.getSession(), new LoggedInInfo());
        assertThatThrownBy(() -> servlet.doPost(omittedDenied, new MockHttpServletResponse()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_form");

        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_form"), eq("r"), org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(true);
        MockHttpServletRequest emptyAllowed = authenticatedRequest("");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        assertThatCode(() -> servlet.doPost(emptyAllowed, resp)).doesNotThrowAnyException();
        verify(securityInfoManager, org.mockito.Mockito.times(2))
                .hasPrivilege(nullable(LoggedInInfo.class), eq("_form"), eq("r"), org.mockito.ArgumentMatchers.isNull());
    }

    /**
     * Replaces the OpenPDF generation so these tests exercise the gate rather than form rendering,
     * mirroring {@code EFormPDFServletUnitTest}'s HeaderOnlyEFormPDFServlet.
     */
    private static final class HeaderOnlyFrmPDFServlet extends FrmPDFServlet {
        @Override
        protected ByteArrayOutputStream generatePDFDocumentBytes(
                HttpServletRequest req, ServletContext ctx, ByteArrayOutputStream baosPDF, int multiple) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            output.write(new byte[] {1, 2, 3, 4}, 0, 4);
            return output;
        }
    }
}
