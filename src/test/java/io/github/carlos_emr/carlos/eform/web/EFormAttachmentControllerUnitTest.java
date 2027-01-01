/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.service.EFormAttachmentService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
class EFormAttachmentControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DocumentAttachmentManager attachments = mock(DocumentAttachmentManager.class);
    private final EFormDataDao storedForms = mock(EFormDataDao.class);
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        when(rights.hasPrivilege(any(), eq("_eform"), eq("w"), isNull())).thenReturn(true);
        for (String object : List.of("_edoc", "_lab", "_hrm", "_eform", "_form")) {
            when(rights.hasPrivilege(any(), eq(object), eq("r"), isNull())).thenReturn(true);
        }
        when(rights.hasPrivilege(any(), eq("_lab"), eq("r"), eq(456))).thenReturn(true);
        pages = PageServletFixture.with(rights, EFormAttachmentController.class,
                () -> new EFormAttachmentController(new EFormAttachmentService(attachments, storedForms, rights)));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    /** Sends the letter 123 of the patient 456 with more names and values in turn. */
    private MockHttpServletResponse attach(String... values) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/eform/attachDoc");
        request.addParameter("requestId", "123");
        request.addParameter("demoNo", "456");
        for (int i = 0; i < values.length; i += 2) {
            request.addParameter(values[i], values[i + 1]);
        }
        return pages.send(request);
    }

    private static void assertStored(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("ok");
        assertThat(response.getContentType()).startsWith("text/plain");
    }

    private void verifyAttached(DocumentType kind, String... ids) {
        verify(attachments).attachToEForm(any(), eq(kind), aryEq(ids), eq(PROVIDER), eq(123), eq(456));
    }

    private void verifyKept(DocumentType kind) {
        verify(attachments, never()).attachToEForm(any(), eq(kind), any(), any(), any(), any());
    }

    @Test
    void shouldReplaceTheEFormsFirst_whenEveryKindIsSent() throws Exception {
        assertStored(attach("docNo", "10", "eFormNo", "11", "shownLabNo", "UNRESOLVED:77"));
        InOrder order = inOrder(attachments);
        for (DocumentType kind : List.of(DocumentType.EFORM, DocumentType.DOC, DocumentType.LAB, DocumentType.HRM,
                DocumentType.FORM)) {
            order.verify(attachments).attachToEForm(any(), eq(kind), any(), eq(PROVIDER), eq(123), eq(456));
        }
    }

    /** Opening the saved letter asks for its role; the provider who saved it may still attach to it. */
    @ParameterizedTest
    @CsvSource({"doctor,true,111,true", "doctor,false,999998,true", "null,false,111,true", "doctor,false,111,false"})
    void shouldAttach_onlyForTheRoleOfTheLetterOrItsAuthor(String role, boolean mayReadRole, String savedBy,
            boolean attached) throws Exception {
        EFormData saved = new EFormData();
        saved.setDemographicId(456);
        saved.setRoleType(role);
        saved.setProviderNo(savedBy);
        when(storedForms.find((Object) 123)).thenReturn(saved);
        when(storedForms.find(Integer.valueOf(123))).thenReturn(saved);
        when(rights.hasPrivilege(any(), eq("_eform.doctor"), eq("r"), isNull())).thenReturn(mayReadRole);

        MockHttpServletResponse response = attach("docNo", "10");

        if (attached) {
            assertStored(response);
        } else {
            assertThat(response.getStatus()).isEqualTo(403);
            verifyNoInteractions(attachments);
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"null", "999"})
    void shouldRefuseAttach_whenSavedEformDoesNotMatchDemographic(Integer ownerDemographicNo) throws Exception {
        EFormData saved = new EFormData();
        saved.setDemographicId(ownerDemographicNo);
        saved.setRoleType("doctor");
        saved.setProviderNo("111");
        when(storedForms.find(Integer.valueOf(123))).thenReturn(saved);

        MockHttpServletResponse response = attach("docNo", "10");

        assertThat(response.getStatus()).isEqualTo(403);
        verify(rights, never()).hasPrivilege(any(), eq("_eform.doctor"), any(), any());
        verifyNoInteractions(attachments);
    }

    @ParameterizedTest
    @CsvSource({"_edoc, DOC", "_lab, LAB", "_hrm, HRM", "_eform, EFORM", "_form, FORM"})
    void shouldKeepTheKind_thatTheUserMayNotRead(String object, DocumentType kind) throws Exception {
        when(rights.hasPrivilege(any(), eq(object), eq("r"), isNull())).thenReturn(false);
        assertStored(attach("shownLabNo", "UNRESOLVED:77"));
        verifyKept(kind);
    }

    @Test
    void shouldKeepTheLabs_whenOnlyThoseOfThisPatientMayNotBeRead() throws Exception {
        when(rights.hasPrivilege(any(), eq("_lab"), eq("r"), eq(456))).thenReturn(false);
        assertStored(attach("docNo", "10", "shownLabNo", "UNRESOLVED:77"));
        verifyKept(DocumentType.LAB);
        verifyAttached(DocumentType.DOC, "10");
    }

    /** The window did not show the links. The user has got the right to read them since then. */
    @Test
    void shouldKeepTheLabs_whenTheWindowDidNotShowThem() throws Exception {
        assertStored(attach("docNo", "10"));
        verifyKept(DocumentType.LAB);
        verifyAttached(DocumentType.DOC, "10");
    }

    @Test
    void shouldRemoveTheLabs_whenAllThatWereShownAreUnchecked() throws Exception {
        assertStored(attach("shownLabNo", "UNRESOLVED:77"));
        verifyAttached(DocumentType.LAB);
    }

    @Test
    void shouldAskForAReview_whenOneCheckboxWouldRemoveSeveralLabs() throws Exception {
        doThrow(new DocumentAttachmentManager.AmbiguousLabLinksException()).when(attachments)
                .attachToEForm(any(), eq(DocumentType.LAB), any(), eq(PROVIDER), eq(123), eq(456));
        MockHttpServletResponse response = attach("shownLabNo", "UNRESOLVED:77");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getContentAsString()).contains("not changed", "Review").doesNotContain("77", "456");
        verifyKept(DocumentType.HRM);
    }

    @Test
    void shouldAnswer409_whenSomebodyElseHasChangedTheLabs() throws Exception {
        doThrow(new OptimisticLockingFailureException("FAKE")).when(attachments)
                .requireUnchangedEFormLabs(any(), eq(123), eq(456), eq(Set.of("UNRESOLVED:77", "HL7:22")));
        MockHttpServletResponse response = attach("docNo", "10", "shownLabNo", "UNRESOLVED:77", "shownLabNo", "HL7:22");
        assertThat(response.getStatus()).isEqualTo(409);
        verifyKept(DocumentType.LAB);
        verifyKept(DocumentType.HRM);
    }

    @Test
    void shouldIgnoreAProvider_inTheRequest() throws Exception {
        assertStored(attach("providerNo", "attacker-provider"));
        verifyAttached(DocumentType.DOC);
    }

    @Test
    void shouldReadTheSelectionInOneList_byTheLetterOfEachKind() throws Exception {
        assertStored(attach("docNo", "9", "docNo", "bad", "attachedDocs", "D10", "attachedDocs", "11", "attachedDocs", "Dbad",
                "attachedDocs", "L22", "attachedDocs", "", "attachedDocs", "H33", "attachedDocs", "E44", "attachedDocs", "F55",
                "hrmNo", "33", "attachedDocs", "X66"));
        verifyAttached(DocumentType.DOC, "9", "11", "10");
        verifyAttached(DocumentType.LAB, "22");
        verifyAttached(DocumentType.HRM, "33");
        verifyAttached(DocumentType.EFORM, "44");
        verifyAttached(DocumentType.FORM, "55");
    }

    @Test
    void shouldKeepBothSources_whenLabNumbersOverlap() throws Exception {
        assertStored(attach("labNo", "HL7:22", "labNo", "MDS:22"));
        verify(attachments).requireUnchangedEFormLabs(any(), eq(123), eq(456), eq(Set.of()));
        verifyAttached(DocumentType.LAB, "HL7:22", "MDS:22");
    }

    @Test
    void shouldAnswer400BeforeAnyChange_forALabThatIsNamedWrong() throws Exception {
        assertThat(attach("docNo", "10", "labNo", "HL7:0").getStatus()).isEqualTo(400);
        verifyNoInteractions(attachments);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-1", "x", "99999999999"})
    void shouldAnswer400_withoutTheLetterOrThePatient(String number) throws Exception {
        for (String name : List.of("requestId", "demoNo")) {
            MockHttpServletRequest request = pages.signedIn("POST", "/eform/attachDoc");
            request.setParameter("requestId", "123");
            request.setParameter("demoNo", "456");
            request.setParameter(name, number);
            assertThat(pages.send(request).getStatus()).as(name).isEqualTo(400);
            request = pages.signedIn("POST", "/eform/attachDoc");
            request.setParameter("requestId".equals(name) ? "demoNo" : "requestId", "123");
            assertThat(pages.send(request).getStatus()).as(name).isEqualTo(400);
        }
        verifyNoInteractions(attachments);
    }

    @Test
    void shouldAnswerPostOnly_withTheRight() throws Exception {
        MockHttpServletResponse response = pages.send(pages.signedIn("GET", "/eform/attachDoc"));
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        when(rights.hasPrivilege(any(), eq("_eform"), eq("w"), isNull())).thenReturn(false);
        assertThat(attach("docNo", "10").getStatus()).isEqualTo(403);
        verifyNoInteractions(attachments);
    }
}
