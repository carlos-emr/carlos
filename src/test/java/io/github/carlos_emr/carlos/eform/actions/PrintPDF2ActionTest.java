/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.eform.EFormNotice;
import io.github.carlos_emr.carlos.eform.util.EFormPrintPDFUtil;
import io.github.carlos_emr.carlos.eform.util.GrowthGraphUnavailableException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;
import java.util.Properties;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;

/**
 * Integration tests for {@link PrintPDF2Action}.
 *
 * <p>Focuses on submit value validation and authorization before the action forwards to the
 * eForm PDF generation servlet, and on which values become request attributes.</p>
 *
 * @since 2026-06-08
 */
@DisplayName("PrintPDF2Action Integration Tests")
@Tag("integration")
@Tag("web")
@Tag("eform")
class PrintPDF2ActionTest extends CarlosWebTestBase {

    private static final String UNSUPPORTED_SUBMIT_MESSAGE = "Unsupported submit action";

    private PrintPDF2Action action;

    @BeforeEach
    void setUp() {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        allowPrivilege("_eform", "r");
        // The graph also needs the patient's record to be open to the caller (no lockout).
        Mockito.when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123)))
                .thenReturn(true);
        mockRequest.setMethod("POST");
        mockRequest.setRequestURI("/eform/efmPrintPDF");
        action = new PrintPDF2Action();
    }

    @Test
    @DisplayName("Should check _eform read against the requested demographic, not an unscoped null")
    void shouldScopePrivilegeCheck_toRequestedDemographic() throws Exception {
        // Previously this passed a null demographic, so the check only asked "may this caller read
        // eForms at all" and any authenticated user could print for any patient. This route carries
        // no fdid, so the demographic can only come from the request — which is safe, because naming
        // someone else's demographic makes the check harder to pass, never easier.
        mockRequest.setParameter("submit", "printAll");
        mockRequest.setParameter("demographic_no", "123");

        action.execute();

        Mockito.verify(mockSecurityInfoManager)
                .hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), eq("123"));
    }

    @Test
    @DisplayName("Should refuse a demographic the caller may not read")
    void shouldRefuseRequest_whenDemographicNotReadable() {
        denyPrivilege("_eform", "r");
        mockRequest.setParameter("submit", "printAll");
        mockRequest.setParameter("demographic_no", "999");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eform");
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("Should return 400 when submit is missing")
    void shouldReturnBadRequest_whenSubmitIsMissing() throws Exception {
        mockRequest.setParameter("demographic_no", "123");

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(mockResponse.getErrorMessage()).isEqualTo(UNSUPPORTED_SUBMIT_MESSAGE);
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("Should return 400 when submit is unsupported")
    void shouldReturnBadRequest_whenSubmitIsUnsupported() throws Exception {
        mockRequest.setParameter("submit", "delete");
        mockRequest.setParameter("demographic_no", "123");

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(mockResponse.getErrorMessage()).isEqualTo(UNSUPPORTED_SUBMIT_MESSAGE);
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("Should forward printAll to createpdf with the posted form, reading nothing stored")
    void shouldForwardToCreatePdf_whenSubmitIsPrintAll() throws Exception {
        mockRequest.setContextPath("/carlos");
        mockRequest.setParameter("submit", "PrInTaLl");
        mockRequest.setParameter("demographic_no", "123");
        mockRequest.setParameter("__template", "SomeForm");
        mockRequest.setParameter("__cfgfile", "SomeFormCfg");
        mockRequest.setParameter("patient_name", "Typed on screen");

        try (MockedStatic<EFormPrintPDFUtil> eformPrintPdfUtilMock = mockStatic(EFormPrintPDFUtil.class)) {
            String result = action.execute();

            // It used to redirect with only demographic_no and formId=0, so the servlet never saw
            // __template and every printAll ended in a 400. A forward keeps the posted form, which
            // the servlet reads as parameters.
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(mockResponse.getForwardedUrl()).isEqualTo(PrintPDF2Action.CREATE_PDF_PATH);
            assertThat(mockResponse.getRedirectedUrl()).isNull();
            assertThat(mockResponse.getErrorMessage()).isNull();
            assertThat(mockRequest.getParameter("__template")).isEqualTo("SomeForm");
            // Printing what is on screen reads no stored record: no graph loader, no measurement
            // or form privilege, and no posted field copied into the request's attributes.
            eformPrintPdfUtilMock.verifyNoInteractions();
            Mockito.verify(mockSecurityInfoManager, Mockito.never())
                    .hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), any(), any());
            Mockito.verify(mockSecurityInfoManager, Mockito.never())
                    .hasPrivilege(any(LoggedInInfo.class), eq("_form"), any(), any());
            assertThat(mockRequest.getAttribute("patient_name")).isNull();
            assertThat(mockRequest.getAttribute("__template")).isNull();
        }
    }

    @Test
    @DisplayName("Should make request attributes of the loader's answer only, never of posted field names")
    void shouldSetOnlyLoaderProperties_asRequestAttributes() throws Exception {
        mockRequest.setParameter("submit", "graph");
        mockRequest.setParameter("demographic_no", "123");
        // Names a filter or the container reads from request attributes. Posted as form fields they
        // must stay parameters: the PDF servlet reads posted fields as parameters on its own.
        mockRequest.setParameter("cspNonce", "posted-nonce");
        mockRequest.setParameter("org.apache.tomcat.sendfile.filename", "/etc/passwd");
        mockRequest.setParameter("xVal_0_1_0", "2020-01-01");
        mockRequest.setParameter("birthday", "2024-01-02");

        Properties plot = new Properties();
        plot.setProperty("birthday", "2024-01-02");
        plot.setProperty("c_Age", "700");
        plot.setProperty("xVal_3_1_0", "2024-06-01");
        plot.setProperty("yVal_3_1_0", "66");

        try (MockedStatic<EFormPrintPDFUtil> eformPrintPdfUtilMock = mockStatic(EFormPrintPDFUtil.class)) {
            eformPrintPdfUtilMock.when(() -> EFormPrintPDFUtil.getFrmRourkeGraph(
                    any(LoggedInInfo.class), any(Properties.class)))
                    .thenReturn(plot);

            action.execute();

            assertThat(mockResponse.getForwardedUrl()).isEqualTo(PrintPDF2Action.CREATE_PDF_PATH);
            assertThat(mockRequest.getAttribute("c_Age")).isEqualTo("700");
            assertThat(mockRequest.getAttribute("xVal_3_1_0")).isEqualTo("2024-06-01");
            assertThat(mockRequest.getAttribute("yVal_3_1_0")).isEqualTo("66");
            assertThat(mockRequest.getAttribute("birthday")).isEqualTo("2024-01-02");
            // A plot point the browser made up is not a plot point.
            assertThat(mockRequest.getAttribute("xVal_0_1_0")).isNull();
            assertThat(mockRequest.getAttribute("cspNonce")).isNull();
            assertThat(mockRequest.getAttribute("org.apache.tomcat.sendfile.filename")).isNull();
            // The loader is still handed the whole posted form: it reads __graphType, __template,
            // demographic_no and the Rourke visit fields from it.
            eformPrintPdfUtilMock.verify(() -> EFormPrintPDFUtil.getFrmRourkeGraph(any(LoggedInInfo.class),
                    Mockito.argThat(posted -> "posted-nonce".equals(posted.getProperty("cspNonce"))
                            && "123".equals(posted.getProperty("demographic_no")))));
        }
    }

    @Test
    @DisplayName("Should forward to createpdf, keeping the chart data, when submit is graph")
    void shouldForwardToCreatePdf_whenSubmitIsGraph() throws Exception {
        Properties graphProperties = new Properties();
        graphProperties.setProperty("graphScore", "42");
        mockRequest.setContextPath("/carlos");
        mockRequest.setParameter("submit", "gRaPh");
        mockRequest.setParameter("demographic_no", "123");

        try (MockedStatic<EFormPrintPDFUtil> eformPrintPdfUtilMock = mockStatic(EFormPrintPDFUtil.class)) {
            eformPrintPdfUtilMock.when(() -> EFormPrintPDFUtil.getFrmRourkeGraph(
                    any(LoggedInInfo.class), any(Properties.class)))
                    .thenReturn(graphProperties);

            String result = action.execute();

            // A redirect would drop both the posted __template/__cfgfile parameters and the plot
            // attributes; the OSCAR 19 Rourke Baby Record eForm's graph buttons depend on them.
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(mockResponse.getForwardedUrl()).isEqualTo(PrintPDF2Action.CREATE_PDF_PATH);
            assertThat(mockResponse.getRedirectedUrl()).isNull();
            assertThat(mockRequest.getAttribute("graphScore")).isEqualTo("42");
            assertThat(mockResponse.getErrorMessage()).isNull();
            // The graph is drawn from the patient's measurements and Growth 0-36 form, so read
            // access to both is asked for the same patient before the loader runs.
            Mockito.verify(mockSecurityInfoManager)
                    .hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), eq("123"));
            Mockito.verify(mockSecurityInfoManager)
                    .hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"));
            Mockito.verify(mockSecurityInfoManager, Mockito.atLeastOnce())
                    .isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123));
        }
    }

    @Test
    @DisplayName("Should explain on a page, not a 500, why a growth graph cannot be drawn")
    void shouldShowNotice_whenGrowthGraphCannotBeDrawn() throws Exception {
        mockRequest.setParameter("submit", "graph");
        mockRequest.setParameter("demographic_no", "123");

        try (MockedStatic<EFormPrintPDFUtil> eformPrintPdfUtilMock = mockStatic(EFormPrintPDFUtil.class)) {
            eformPrintPdfUtilMock.when(() -> EFormPrintPDFUtil.getFrmRourkeGraph(
                    any(LoggedInInfo.class), any(Properties.class)))
                    .thenThrow(new GrowthGraphUnavailableException(HttpServletResponse.SC_CONFLICT,
                            "eform.growthChart.noBirthDate", "eform.growthChart.noBirthDateAdvice"));

            String result = action.execute();

            // The action answers the request itself: no Struts result, and nothing reaches the
            // PDF servlet.
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(409);
            assertThat(mockResponse.getForwardedUrl()).isEqualTo(EFormNotice.VIEW);
            assertThat(mockRequest.getAttribute(EFormNotice.TITLE_KEY)).isEqualTo("eform.growthChart.title");
            assertThat(mockRequest.getAttribute(EFormNotice.MESSAGE_KEY)).isEqualTo("eform.growthChart.noBirthDate");
            assertThat(mockRequest.getAttribute(EFormNotice.ADVICE_KEY))
                    .isEqualTo("eform.growthChart.noBirthDateAdvice");
            // The notice names the kind of gap only: no patient detail is put on the page.
            assertThat(mockRequest.getAttribute(EFormNotice.DETAIL)).isNull();
        }
    }

    @ParameterizedTest(name = "without {0} read")
    @ValueSource(strings = {"_measurement", "_form"})
    @DisplayName("Should refuse the graph, loading nothing, when a record it is drawn from is not readable")
    void shouldRefuseGraph_whenSourceRecordNotReadable(String secObject) {
        // eForm read alone used to be enough to have the patient's stored heights, weights and
        // Growth 0-36 form drawn into a chart.
        denyPrivilege(secObject, "r");
        mockRequest.setParameter("submit", "graph");
        mockRequest.setParameter("demographic_no", "123");

        try (MockedStatic<EFormPrintPDFUtil> eformPrintPdfUtilMock = mockStatic(EFormPrintPDFUtil.class)) {
            // Not wrapped in a ServletException: the refusal has to reach the SecurityException mapping.
            assertThatThrownBy(() -> action.execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (" + secObject + ")");

            eformPrintPdfUtilMock.verifyNoInteractions();
            assertThat(mockResponse.getForwardedUrl()).isNull();
            assertThat(mockResponse.getRedirectedUrl()).isNull();
        }
    }

    @Test
    @DisplayName("Should refuse the graph, loading nothing, when the patient's record is locked to the caller")
    void shouldRefuseGraph_whenPatientRecordIsLockedOut() {
        // Measurement and form read are not enough on their own: a _demographic$N or _eChart$N
        // lockout closes the patient's record, and the measurement pages refuse it the same way.
        Mockito.when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123)))
                .thenReturn(false);
        mockRequest.setParameter("submit", "graph");
        mockRequest.setParameter("demographic_no", "123");

        try (MockedStatic<EFormPrintPDFUtil> eformPrintPdfUtilMock = mockStatic(EFormPrintPDFUtil.class)) {
            assertThatThrownBy(() -> action.execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Patient record access denied");

            eformPrintPdfUtilMock.verifyNoInteractions();
            assertThat(mockResponse.getForwardedUrl()).isNull();
            assertThat(mockResponse.getRedirectedUrl()).isNull();
        }
    }

    @ParameterizedTest(name = "demographic_no \"{0}\"")
    @NullSource
    @ValueSource(strings = {"", "+123", "0123", "12 3", "99999999999"})
    @DisplayName("Should return 400, loading nothing, when the graph names no patient in canonical form")
    void shouldReturnBadRequest_whenGraphPatientIsNotCanonical(String demographicNo) throws Exception {
        // The loader parses the number more leniently than the privilege check reads it ("+123" is
        // patient 123 to Integer.valueOf), so only the canonical form may reach it.
        mockRequest.setParameter("submit", "graph");
        if (demographicNo != null) {
            mockRequest.setParameter("demographic_no", demographicNo);
        }

        try (MockedStatic<EFormPrintPDFUtil> eformPrintPdfUtilMock = mockStatic(EFormPrintPDFUtil.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(mockResponse.getErrorMessage()).isEqualTo("A valid demographic_no is required");
            eformPrintPdfUtilMock.verifyNoInteractions();
            assertThat(mockResponse.getForwardedUrl()).isNull();
            Mockito.verify(mockSecurityInfoManager, Mockito.never())
                    .hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), any());
            Mockito.verify(mockSecurityInfoManager, Mockito.never())
                    .hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), any());
        }
    }
}
