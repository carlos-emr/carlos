/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.actions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApproval;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService.Operation;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EformTextOverflowException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The second try of a PDF, for a form that is stored already. */
@Tag("unit")
@Tag("eform")
class ApprovedEFormPdfControllerUnitTest extends CarlosUnitTestBase {

    private static final String DOWNLOAD = "/eform/downloadEFormPdf";
    private static final String TO_DOCUMENTS = "/eform/saveEFormAsEDoc";
    private static final String FORM_PAGE = "/WEB-INF/jsp/eform/efmshowform_data.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DocumentAttachmentManager documents = mock(DocumentAttachmentManager.class);
    private final EFormRenderApprovalService approvals = mock(EFormRenderApprovalService.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final EFormDataDao storedForms = mock(EFormDataDao.class);
    private final EFormRenderApproval approval = mock(EFormRenderApproval.class);
    private final EFormData form = new EFormData();
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    @TempDir
    private Path rendered;

    @BeforeEach
    void open() throws Exception {
        when(rights.hasPrivilege(any(), eq("_eform"), any(), eq("123"))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);
        when(patients.getDemographicFormattedName(any(), anyInt())).thenReturn("FAKE-Doe, Jane");
        form.setDemographicId(123);
        when(storedForms.find(42)).thenReturn(form);
        for (Operation operation : List.of(Operation.EDOC, Operation.DOWNLOAD)) {
            when(approvals.consume(any(), any(), eq(42), eq("123"), eq(operation), eq("ticket"))).thenReturn(approval);
        }
        when(documents.renderEFormPacketWithCompleteness(any(), any(), any())).thenAnswer(call ->
                new EformDataManager.EformPdfRender(Files.writeString(rendered.resolve("form.pdf"), "FAKE"),
                        EFormRenderCompletenessReport.complete()));
        when(documents.convertPDFToBase64(any())).thenReturn("QUJD");
        pages = PageServletFixture.with(rights, ApprovedEFormPdfController.class, () -> new ApprovedEFormPdfController(rights,
                storedForms, approvals, new EFormResultPageComposer(documents, approvals, patients)));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    /** @param values names and values in turn, after the form 42 of the patient 123 */
    private MockHttpServletResponse post(String address, String... values) throws Exception {
        request = pages.signedIn("POST", address);
        request.setParameter("fdid", "42");
        request.setParameter("demographicNo", "123");
        for (int i = 0; i < values.length; i += 2) {
            request.setParameter(values[i], values[i + 1]);
        }
        return pages.send(request);
    }

    @Test
    void shouldDownloadTheStoredForm_withTheConsentOfTheUser() throws Exception {
        assertThat(post(DOWNLOAD, "renderApproval", "ticket").getForwardedUrl()).isEqualTo(FORM_PAGE);
        verify(documents).renderEFormPacketWithCompleteness(any(), any(), eq(approval));
        assertThat(request.getAttribute("eFormPDF")).isEqualTo("QUJD");
        assertThat(request.getAttribute("eFormPDFName").toString()).matches("\\d{4}_\\d{2}_\\d{2}_FAKE-Doe\\.pdf");
        assertThat(request.getAttribute("isDownload")).isEqualTo("true");
        assertThat(request.getAttribute("fdid")).isEqualTo("42");
        assertThat(request.getAttribute("demographicId")).isEqualTo("123");
        assertThat(request.getAttribute("isSuccess_Autoclose")).isNull();
        // The whole document of a patient must not stay behind.
        assertThat(rendered.resolve("form.pdf")).doesNotExist();
    }

    @Test
    void shouldCloseTheWindow_afterASubmissionWithItsPdf() throws Exception {
        post(DOWNLOAD, "renderApproval", "ticket", "autoClose", "true");
        assertThat(request.getAttribute("isSuccess_Autoclose")).isEqualTo("true");
    }

    @Test
    void shouldFileTheStoredForm_withTheConsentOfTheUser() throws Exception {
        assertThat(post(TO_DOCUMENTS, "renderApproval", "ticket").getForwardedUrl()).isEqualTo(FORM_PAGE);
        verify(documents).saveEFormAsEDoc(any(), any(), eq(approval));
        assertThat(request.getAttribute("isSuccess_Autoclose")).isEqualTo("true");
        assertThat(request.getAttribute("error")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"/eform/downloadEFormPdf, spent", "/eform/saveEFormAsEDoc, spent", "/eform/saveEFormAsEDoc, ' '", "/eform/saveEFormAsEDoc,"})
    void shouldAskToStartAgain_withoutAValidConsent(String address, String token) throws Exception {
        MockHttpServletResponse response = token == null ? post(address) : post(address, "renderApproval", token);
        assertThat(response.getForwardedUrl()).isEqualTo(FORM_PAGE);
        assertThat(request.getAttribute("error")).isEqualTo("true");
        assertThat(request.getAttribute("errorMessage")).isEqualTo((DOWNLOAD.equals(address)
                ? EFormRenderMessage.DOWNLOAD_APPROVAL_EXPIRED : EFormRenderMessage.EDOC_APPROVAL_EXPIRED).english());
        verifyNoInteractions(documents);
    }

    @Test
    void shouldNeverReleaseACutText_withAConsent() throws Exception {
        when(documents.renderEFormPacketWithCompleteness(any(), any(), any())).thenThrow(new EformTextOverflowException());
        assertThat(post(DOWNLOAD, "renderApproval", "ticket").getForwardedUrl()).isEqualTo(FORM_PAGE);
        assertThat(request.getAttribute("errorMessage")).asString().contains("multiline field", "enlarge");
        assertThat(request.getAttribute("eFormPDF")).isNull();
        assertThat(request.getAttribute("renderApproval")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {DOWNLOAD, TO_DOCUMENTS})
    void shouldAnswerPostOnly_soThatALinkCannotUseAConsent(String address) throws Exception {
        for (String method : List.of("GET", "HEAD", "get", "post")) {
            MockHttpServletResponse response = pages.send(pages.signedIn(method, address));
            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(documents, approvals);
    }

    @ParameterizedTest
    @CsvSource({"/eform/downloadEFormPdf, r", "/eform/saveEFormAsEDoc, u"})
    void shouldRefuse_withoutTheRightForThisPatient(String address, String level) throws Exception {
        when(rights.hasPrivilege(any(), eq("_eform"), eq(level), eq("123"))).thenReturn(false);
        assertThat(post(address, "renderApproval", "ticket").getStatus()).isEqualTo(403);
        verifyNoInteractions(documents, approvals);
    }

    @ParameterizedTest
    @ValueSource(strings = {DOWNLOAD, TO_DOCUMENTS})
    void shouldRefuseBeforeAnyWork_whatIsNotAFormOfThisPatient(String address) throws Exception {
        assertThat(post(address, "demographicNo", "456").getStatus()).isEqualTo(403);
        assertThat(post(address, "fdid", "43").getStatus()).isEqualTo(404);
        for (String name : List.of("fdid", "demographicNo")) {
            for (String value : Arrays.asList("not-a-number", "")) {
                assertThat(post(address, name, value).getStatus()).as("%s=%s", name, value).isEqualTo(400);
            }
        }
        form.setDemographicId(null);
        assertThat(post(address).getStatus()).isEqualTo(404);
        verifyNoInteractions(documents, approvals);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseThePdf_ofARestrictedPatient(boolean formWithoutPatient) throws Exception {
        form.setPatientIndependent(formWithoutPatient);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(false);
        assertThat(post(DOWNLOAD, "renderApproval", "ticket").getStatus()).isEqualTo(403);
        verifyNoInteractions(documents, approvals);
    }

    @Test
    void shouldDownload_aFormWithoutPatient() throws Exception {
        form.setPatientIndependent(true);
        form.setDemographicId(0);
        when(rights.hasPrivilege(any(), eq("_eform"), eq("r"), eq("0"))).thenReturn(true);
        assertThat(post(DOWNLOAD, "demographicNo", "0").getForwardedUrl()).isEqualTo(FORM_PAGE);
        assertThat(request.getAttribute("eFormPDF")).isEqualTo("QUJD");
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseAddToDocuments_ofARestrictedPatientBeforeConsumingApproval(boolean formWithoutPatient)
            throws Exception {
        form.setPatientIndependent(formWithoutPatient);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(false);
        assertThat(post(TO_DOCUMENTS, "renderApproval", "ticket").getStatus()).isEqualTo(403);
        verifyNoInteractions(documents, approvals);
    }

    /** Filling in a form does not ask for its role, and this page follows the save. */
    @ParameterizedTest
    @CsvSource({"doctor, true, 111, 200", "doctor, false, 999998, 200", "null, false, 111, 200", "' ', false, 111, 200",
        "doctor, false, 111, 403"})
    void shouldAskForTheRoleOfTheForm_exceptOfItsAuthor(String role, boolean mayReadRole, String savedBy, int status)
            throws Exception {
        form.setRoleType(role);
        form.setProviderNo(savedBy);
        when(rights.hasPrivilege(any(), eq("_eform.doctor"), eq("r"), isNull())).thenReturn(mayReadRole);
        assertThat(post(DOWNLOAD).getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource({"doctor, true, 111, 200", "doctor, false, 999998, 200", "null, false, 111, 200", "' ', false, 111, 200",
        "doctor, false, 111, 403"})
    void shouldAskForTheRoleOfTheForm_beforeConsumingAddToDocumentsApproval(String role, boolean mayReadRole,
            String savedBy, int status) throws Exception {
        form.setRoleType(role);
        form.setProviderNo(savedBy);
        when(rights.hasPrivilege(any(), eq("_eform.doctor"), eq("r"), isNull())).thenReturn(mayReadRole);
        assertThat(post(TO_DOCUMENTS, "renderApproval", "ticket").getStatus()).isEqualTo(status);
        if (status == 403) {
            verifyNoInteractions(documents, approvals);
        }
    }
}
