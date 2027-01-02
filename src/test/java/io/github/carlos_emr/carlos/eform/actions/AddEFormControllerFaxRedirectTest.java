/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.actions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the prepared-fax POST handoff in {@link AddEFormController}.
 *
 * <p>These tests pin the security-relevant URL contract: optional recipient parameters must be
 * URL-encoded (a raw {@code &} or {@code #} would otherwise split or truncate the form-action
 * query string), empty or null optional parameters must be omitted rather than emitted as
 * dangling pairs, and the forwarding JSP must only post the narrow fax handoff without
 * replaying clinical form fields.</p>
 *
 * @since 2026-06-06
 */
@DisplayName("AddEFormController prepared-fax POST handoff")
@Tag("unit")
@Tag("eform")
@Tag("security")
class AddEFormControllerFaxRedirectTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<EFormUtil> eFormUtilMock;
    private MockedStatic<EFormLoader> eFormLoaderMock;
    private AutoCloseable mockitoMocks;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private EformDataManager mockEformDataManager;
    @Mock private DocumentAttachmentManager mockDocumentAttachmentManager;
    @Mock private EmailManager mockEmailManager;
    @Mock private DemographicManager mockDemographicManager;
    @Mock private EFormRenderApprovalService mockRenderApprovalService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoMocks = MockitoAnnotations.openMocks(this);

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(EformDataManager.class, mockEformDataManager);
        registerMock(PlatformTransactionManager.class, spy(new RecordingTransactionManager()));
        registerMock(DocumentAttachmentManager.class, mockDocumentAttachmentManager);
        registerMock(EmailManager.class, mockEmailManager);
        registerMock(DemographicManager.class, mockDemographicManager);
        registerMock(EFormRenderApprovalService.class, mockRenderApprovalService);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("doc1");

        eFormUtilMock = mockStatic(EFormUtil.class);
        HashMap<String, Object> eformData = new HashMap<>();
        eformData.put("formName", "FAKE Referral");
        eformData.put("formHtml", "");
        eformData.put("formSubject", "");
        eformData.put("formDate", "");
        eformData.put("formFileName", "FakeReferral.html");
        eformData.put("formCreator", "doc1");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(eformData);
        eFormUtilMock.when(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()))
                .then(invocation -> null);

        eFormLoaderMock = mockStatic(EFormLoader.class);
        eFormLoaderMock.when(EFormLoader::getInstance).thenReturn(mock(EFormLoader.class));
        eFormLoaderMock.when(EFormLoader::getOpener).thenReturn("oscarOPEN=");

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), eq("12345")))
                .thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(12345)))
                .thenReturn(true);
        when(mockEformDataManager.saveEformData(any(LoggedInInfo.class), any())).thenReturn(67);

        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockRequest.setContextPath("/carlos");
        mockRequest.setParameter("efmfid", "3");
        mockRequest.setParameter("efmdemographic_no", "12345");
        mockRequest.setParameter("faxEForm", "true");
        mockRequest.setParameter(EFormSubmissionGuard.PARAMETER,
                EFormSubmissionGuard.issue(mockRequest.getSession(), "3", "12345"));
        mockResponse = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (eFormLoaderMock != null) eFormLoaderMock.close();
        if (eFormUtilMock != null) eFormUtilMock.close();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoMocks != null) mockitoMocks.close();
    }

    /** Returns the target of the narrow form, not a redirect that replays the saved body. */
    private String redirect(String recipient, String faxNo, String letterhead) {
        if (recipient != null) {
            mockRequest.setParameter("recipient", recipient);
        }
        if (faxNo != null) {
            mockRequest.setParameter("recipientFaxNumber", faxNo);
        }
        if (letterhead != null) {
            mockRequest.setParameter("letterheadFax", letterhead);
        }
        String view = SubmittedEForm.save(mockRequest, mockResponse);
        assertThat(view).isEqualTo(SubmittedEForm.FAX);
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(mockResponse.getHeader("Location")).isNull();
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        return (String) mockRequest.getAttribute("preparedFaxTarget");
    }

    @Test
    @DisplayName("should target a same-origin fax path with the mandatory params")
    void shouldIncludeMandatoryParams_onFaxRedirect() {
        String url = redirect(null, null, null);
        assertThat(url)
                .startsWith("/carlos/fax/PrepareFax?transactionId=67&")
                .contains("&transactionType=EFORM")
                .contains("&demographicNo=12345");
    }

    @Test
    @DisplayName("should URL-encode a recipient containing query-significant characters")
    void shouldEncodeRecipient_whenContainsSpecialChars() {
        String url = redirect("Dr & Smith", null, null);
        assertThat(url)
                .contains("&recipient=Dr+%26+Smith")
                .doesNotContain("Dr & Smith");
    }

    @Test
    @DisplayName("should omit optional params when null or empty")
    void shouldOmitOptionalParams_whenNullOrEmpty() {
        String url = redirect("", null, "");
        assertThat(url)
                .doesNotContain("&recipient=")
                .doesNotContain("&recipientFaxNumber=")
                .doesNotContain("&letterheadFax=");
    }

    @Test
    @DisplayName("should encode every optional fax param when all are provided")
    void shouldEncodeAllOptionalParams_whenProvided() {
        String url = redirect("Smith", "555 1234", "Clinic#1");
        assertThat(url)
                .contains("&recipient=Smith")
                .contains("&recipientFaxNumber=555+1234")
                .contains("&letterheadFax=Clinic%231");
    }

    @Test
    @DisplayName("should render only the narrow protected POST without replaying clinical fields")
    void shouldRenderOnlyTheNarrowProtectedPost_withoutReplayingClinicalFields() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/EFormFaxPreparation.jsp"));
        String script = Files.readString(Path.of("src/main/webapp/js/eform/eformFaxPreparation.js"));
        assertThat(jsp).contains("method=\"post\"", "<csrf:tokenname/>", "<csrf:tokenvalue/>",
                "${requestScope.preparedFaxTarget}", "context=\"htmlAttribute\"",
                "id=\"eform-fax-preparation\"",
                "<carlos:script src=\"/js/eform/eformFaxPreparation.js\" defer=\"defer\"/>");
        assertThat(jsp).doesNotContain("paramValues", "parameterMap", "carlos-image-link", "sendRedirect");
        assertThat(jsp.split("<input ", -1)).hasSize(2);
        assertThat(script).contains("document.getElementById('eform-fax-preparation')", "form.requestSubmit()");
        assertThat(PageRoutes.of("/eform/addEForm").pages())
                .contains("/WEB-INF/jsp/eform/EFormFaxPreparation.jsp");
    }
}
