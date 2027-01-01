/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.app.mvc.form.FormFields;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentExtraReviewerDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.DocumentEditRevision;
import io.github.carlos_emr.carlos.documentManager.DocumentLink;
import io.github.carlos_emr.carlos.documentManager.DocumentReviewService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AddEditHtmlController}: explicit Spring MVC endpoints
 * ({@code addLink}, {@code addHtmlDocument}, {@code updateHtmlDocument}), lowercase
 * {@code functionid} alias, validation-retry form preservation (DEF-079), and Add Link
 * URL handling (issue #3949).
 *
 * @since 2026-08-30
 */
@DisplayName("AddEditHtmlController binding and Add Link handling")
@Tag("unit")
@Tag("document")
class AddEditHtmlControllerUnitTest extends CarlosUnitTestBase {

    private static final String VIEW_DOCUMENT_REPORT = "documentManager/documentReport";
    private static final String VIEW_HTML_EDITOR = "documentManager/addedithtmldocument";

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private DocumentDao storedDocuments;
    private RecordingTransactionManager transactions;
    private AddEditHtmlForm lastForm;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        registerMock(CtlDocumentDao.class, mock(CtlDocumentDao.class));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        storedDocuments = mock(DocumentDao.class);
        Document stored = new Document(123);
        stored.setStatus('H');
        when(storedDocuments.find(123)).thenReturn(stored);
        when(storedDocuments.findForPageMutation(123)).thenReturn(stored);
        Document edited = new Document(777);
        edited.setStatus('H');
        when(storedDocuments.find(777)).thenReturn(edited);
        when(storedDocuments.findForPageMutation(777)).thenReturn(edited);
        registerMock(DocumentDao.class, storedDocuments);

        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("42"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        transactions = new RecordingTransactionManager();
        registerMock(DocumentReviewService.class,
                new DocumentReviewService(
                        storedDocuments,
                        mock(DocumentExtraReviewerDao.class),
                        mock(CtlDocumentDao.class),
                        securityInfoManager,
                        transactions));
        registerMock(io.github.carlos_emr.carlos.documentManager.AddEditHtmlViewModelAssembler.class,
                mock(io.github.carlos_emr.carlos.documentManager.AddEditHtmlViewModelAssembler.class));
        registerMock(io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler.class,
                mock(io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler.class));
        request.setParameter("contentRevision", DocumentEditRevision.digest((Object) null));
        request.setParameter("metadataRevision", DocumentEditRevision.metadata(edited));
        response = new MockHttpServletResponse();
    }

    @Test
    @DisplayName("should not expose File upload setters or mode field")
    void shouldNotExposeFileSetters_onAddEditHtmlController() {
        assertThatThrownBy(() -> AddEditHtmlController.class.getMethod("setDocFile", File.class))
                .isInstanceOf(NoSuchMethodException.class);
        assertThatThrownBy(() -> AddEditHtmlController.class.getMethod("setFiledata", File.class))
                .isInstanceOf(NoSuchMethodException.class);
        assertThatThrownBy(() -> AddEditHtmlForm.class.getMethod("setMode", String.class))
                .isInstanceOf(NoSuchMethodException.class);
    }

    @Test
    @DisplayName("should bind lowercase functionid to the same property as functionId")
    void shouldBindLowercaseFunctionid_toSameProperty() {
        for (String[] typed : new String[][] {{}, {""}}) {
            MockHttpServletRequest form = new MockHttpServletRequest();
            if (typed.length > 0) {
                form.setParameter("functionId", typed);
            }
            form.setParameter("functionid", "42");
            AddEditHtmlForm actionForm = new AddEditHtmlForm();

            assertThat(FormFields.fill(actionForm, form, Locale.ENGLISH)).isEmpty();

            assertThat(actionForm.getFunctionId()).isEqualTo("42");
        }
    }

    @Test
    @DisplayName("should preserve every submitted field the retry form re-renders")
    void shouldPreserveSubmittedMetadata_whenBuildingRetryForm() {
        AddEditHtmlController action = newController(AddEditHtmlController.class);
        AddEditHtmlForm form = new AddEditHtmlForm();
        form.setFunction("demographic");
        form.setFunctionId("42");
        form.setDocType("Lab");
        form.setDocClass("Consultant Report");
        form.setDocSubClass("Cardiology");
        form.setDocDesc("Echocardiogram");
        form.setDocCreator("101");
        form.setResponsibleId("202");
        form.setSource("Referring MD");
        form.setSourceFacility("General Hospital");
        form.setAppointmentNo("321");
        form.setObservationDate("2026/08/30");
        form.setContentDateTime("2026/08/30 09:15:00");
        form.setDocPublic("checked");
        form.setReviewerId("303");
        form.setReviewDateTime("2026-08-31 10:00:00");
        form.setHtml("<p>report body</p>");

        AddEditDocument2Form retry = action.submittedForm(form);

        assertThat(retry.getFunction()).isEqualTo("demographic");
        assertThat(retry.getFunctionId()).isEqualTo("42");
        assertThat(retry.getDocType()).isEqualTo("Lab");
        assertThat(retry.getDocClass()).isEqualTo("Consultant Report");
        assertThat(retry.getDocSubClass()).isEqualTo("Cardiology");
        assertThat(retry.getDocDesc()).isEqualTo("Echocardiogram");
        assertThat(retry.getDocCreator()).isEqualTo("101");
        assertThat(retry.getResponsibleId()).isEqualTo("202");
        assertThat(retry.getSource()).isEqualTo("Referring MD");
        assertThat(retry.getSourceFacility()).isEqualTo("General Hospital");
        assertThat(retry.getAppointmentNo()).isEqualTo("321");
        assertThat(retry.getObservationDate()).isEqualTo("2026/08/30");
        assertThat(retry.getContentDateTime()).isEqualTo("2026/08/30 09:15:00");
        assertThat(retry.getDocPublic()).isEqualTo("checked");
        assertThat(retry.getReviewerId()).isEqualTo("303");
        assertThat(retry.getReviewDateTime()).isEqualTo("2026-08-31 10:00:00");
        assertThat(retry.getHtml()).isEqualTo("<p>report body</p>");
    }

    @Test
    @DisplayName("should keep scheduleNav on the add-link redirect")
    void shouldKeepScheduleNav_whenAddLinkSucceedsInScheduleShell() throws IOException {
        request.addParameter("scheduleNav", "1");

        assertThat(addLinkAndCaptureRedirect()).contains("scheduleNav=1");
    }

    @Test
    @DisplayName("should not add scheduleNav to the add-link redirect outside the schedule shell")
    void shouldOmitScheduleNav_whenAddLinkSucceedsOutsideScheduleShell() throws IOException {
        assertThat(addLinkAndCaptureRedirect()).doesNotContain("scheduleNav");
    }

    @Test
    @DisplayName("should store an https link without prepending http:// (issue #3949)")
    void shouldStoreHttpsLink_withoutHttpPrefix() throws IOException {
        EDoc stored = addLinkAndCaptureStoredDoc("https://example.org/report?id=1");

        assertThat(stored.getHtml())
                .contains("url=https://example.org/report?id=1\"")
                .contains("href=\"https://example.org/report?id=1\"")
                .doesNotContain("http://https://")
                .doesNotContainIgnoringCase("<script");
        assertThat(stored.getDescription()).isEqualTo("Reference site (link)");
    }

    @Test
    @DisplayName("should prepend https:// to a schemeless link")
    void shouldPrependHttps_whenLinkHasNoScheme() throws IOException {
        EDoc stored = addLinkAndCaptureStoredDoc("www.example.org");

        assertThat(stored.getHtml()).contains("url=https://www.example.org\"");
    }

    @Test
    @DisplayName("should HTML-encode a single quote in the stored link")
    void shouldEncodeQuote_whenLinkContainsSingleQuote() throws IOException {
        EDoc stored = addLinkAndCaptureStoredDoc("https://example.org/it's");

        assertThat(stored.getHtml())
                .contains("url=https://example.org/it&#39;s\"")
                .contains("href=\"https://example.org/it&#39;s\"")
                .doesNotContain("url=https://example.org/it's");
    }

    @Test
    @DisplayName("should reject a javascript: link and store nothing")
    void shouldRejectLink_whenSchemeIsJavascript() throws IOException {
        assertRejectedWithoutSaving("javascript:alert(document.cookie)");
    }

    @Test
    @DisplayName("should reject a link containing a double quote and store nothing")
    void shouldRejectLink_whenUrlContainsDoubleQuote() throws IOException {
        assertRejectedWithoutSaving("https://example.org/\"onmouseover=\"alert(1)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:1", "data:1", "ftp:1", "custom:123", "https://:443",
            "https://user@", "https://example.org:bad/path", "https://example.org:65536"})
    void shouldRejectInvalidAuthorityOrScheme_withoutSaving(String url) throws IOException {
        assertRejectedWithoutSaving(url);
    }

    @Test
    void shouldPersistSourceFacilityAndAppointment_whenAddingLink() throws IOException {
        AddEditHtmlController action = newAddLinkAction("https://example.org/report");
        lastForm.setSourceFacility("FAKE referral hospital");
        lastForm.setAppointmentNo("123");
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        Appointment appointment = new Appointment();
        appointment.setDemographicNo(42);
        when(appointments.find(123)).thenReturn(appointment);
        registerMock(OscarAppointmentDao.class, appointments);
        ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.addLink(request, response, lastForm)).isNull();
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(saved.capture()));
        }
        assertThat(saved.getValue().getSourceFacility()).isEqualTo("FAKE referral hospital");
        assertThat(saved.getValue().getAppointmentNo()).isEqualTo(123);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "other-patient", "provider-module"})
    void shouldRejectUnrelatedAppointment_withoutSaving(String scenario) throws IOException {
        AddEditHtmlController action = newAddLinkAction("https://example.org/report");
        lastForm.setAppointmentNo("123");
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        if (!"missing".equals(scenario)) {
            Appointment appointment = new Appointment();
            appointment.setDemographicNo(43);
            when(appointments.find(123)).thenReturn(appointment);
        }
        if ("provider-module".equals(scenario)) {
            lastForm.setFunction("provider");
        }
        registerMock(OscarAppointmentDao.class, appointments);
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.addLink(request, response, lastForm)).isEqualTo(VIEW_DOCUMENT_REPORT);
            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL(any(), any()), never());
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }
    }

    @Test
    void shouldKeepSourceFacility_whenEditingHtmlDocument() throws IOException {
        AddEditHtmlController action = newAddLinkAction("<p>Updated report</p>");
        lastForm.setDocumentNo("777");
        lastForm.setSourceFacility("FAKE referral hospital");
        ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.updateHtmlDocument(request, response, lastForm)).isNull();
            eDocUtilMock.verify(() -> EDocUtil.editDocumentSQL(saved.capture(), eq(false)));
        }
        assertThat(saved.getValue().getSourceFacility()).isEqualTo("FAKE referral hospital");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "not-an-id", "2147483648"})
    void shouldRejectInvalidAppointment_withoutSaving(String appointment) throws IOException {
        AddEditHtmlController action = newAddLinkAction("https://example.org/report");
        lastForm.setAppointmentNo(appointment);
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.addLink(request, response, lastForm)).isEqualTo(VIEW_DOCUMENT_REPORT);
            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL(any(), any()), never());
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getAppointmentNo())
                .isEqualTo(appointment);
    }

    @Test
    void shouldCreateNewDocumentType_whenSubmissionIsValid() throws IOException {
        AddEditHtmlController action = newAddLinkAction("https://example.org/report");
        lastForm.setDocType("New valid type");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.addLink(request, response, lastForm)).isNull();
            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL("New valid type", "demographic"));
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)));
        }
    }

    @Test
    @DisplayName("should preserve untampered typed link values in completedForm on save failure (DEF-079)")
    void shouldPreserveOriginalLinkInputs_whenCreateFails() throws IOException {
        AddEditHtmlController action = newAddLinkAction("www.example.org");
        lastForm.setDocDesc("FAKE Reference Site");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class)))
                    .thenThrow(new IllegalStateException("synthetic db failure"));
            assertThat(action.addLink(request, response, lastForm)).isEqualTo(VIEW_DOCUMENT_REPORT);
        }
        AddEditDocument2Form retry = (AddEditDocument2Form) request.getAttribute("completedForm");
        assertThat(retry.getDocDesc()).isEqualTo("FAKE Reference Site");
        assertThat(retry.getHtml()).isEqualTo("www.example.org");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "0", "-5"})
    void shouldReturnBadRequest_whenUpdateHtmlDocumentHasInvalidDocumentNo(String badId) throws IOException {
        AddEditHtmlController action = newAddLinkAction("<p>FAKE edit</p>");
        lastForm.setDocumentNo(badId);
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.updateHtmlDocument(request, response, lastForm)).isNull();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            eDocUtilMock.verifyNoInteractions();
        }
    }

    /** One character in document.docdesc (utf8mb4), two Java chars. */
    private static final String EMOJI = "\uD83D\uDE00";

    @ParameterizedTest
    @ValueSource(strings = {"d", EMOJI})
    @DisplayName("should store a link description that with its \" (link)\" fills document.docdesc exactly")
    void shouldStoreTheWholeLinkDescription_whenWithItsSuffixItFillsTheColumn(String character) throws IOException {
        String typed = character.repeat(Document.DESCRIPTION_MAX_LENGTH - DocumentLink.DESCRIPTION_SUFFIX.length());
        AddEditHtmlController action = newAddLinkAction("https://example.org/report");
        lastForm.setDocDesc(typed);
        ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.addLink(request, response, lastForm)).isNull();
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(saved.capture()));
        }

        String stored = saved.getValue().getDescription();
        assertThat(stored).isEqualTo(typed + DocumentLink.DESCRIPTION_SUFFIX);
        assertThat(stored.codePointCount(0, stored.length())).isEqualTo(Document.DESCRIPTION_MAX_LENGTH);
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", EMOJI})
    @DisplayName("should refuse a link description that with its \" (link)\" is longer than document.docdesc, storing nothing")
    @SuppressWarnings("unchecked")
    void shouldRefuseTheLinkDescription_whenWithItsSuffixItIsLongerThanTheColumn(String character) throws IOException {
        String typed = character.repeat(Document.DESCRIPTION_MAX_LENGTH - DocumentLink.DESCRIPTION_SUFFIX.length() + 1);
        AddEditHtmlController action = newAddLinkAction("https://example.org/report");
        lastForm.setDocDesc(typed);
        lastForm.setDocType("New type that must not be created");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.addLink(request, response, lastForm)).isEqualTo(VIEW_DOCUMENT_REPORT);
            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL(any(), any()), never());
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }

        Map<String, String> errors = (Map<String, String>) request.getAttribute("linkhtmlerrors");
        assertThat(errors).containsExactly(entry("desctoolong", "dms.error.linkDescriptionTooLong"));
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getDocDesc()).isEqualTo(typed);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"addHtml", "777"})
    @DisplayName("should store a description of exactly document.docdesc's length for an HTML document or an edit")
    void shouldStoreTheWholeDescription_whenItFillsTheColumnWithoutASuffix(String mode) throws IOException {
        String typed = EMOJI.repeat(Document.DESCRIPTION_MAX_LENGTH);
        AddEditHtmlController action = newAddLinkAction("<p>FAKE report</p>");
        lastForm.setDocDesc(typed);
        ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            if ("addHtml".equals(mode)) {
                assertThat(action.addHtmlDocument(request, response, lastForm)).isNull();
                eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(saved.capture()));
            } else {
                lastForm.setDocumentNo(mode);
                assertThat(action.updateHtmlDocument(request, response, lastForm)).isNull();
                eDocUtilMock.verify(() -> EDocUtil.editDocumentSQL(saved.capture(), eq(false)));
            }
        }

        assertThat(saved.getValue().getDescription()).isEqualTo(typed);
    }

    @ParameterizedTest
    @ValueSource(strings = {"addHtml", "777"})
    @DisplayName("should refuse a description one character longer than document.docdesc for an HTML document or an edit")
    @SuppressWarnings("unchecked")
    void shouldRefuseTheDescription_whenItIsOneCharacterLongerThanTheColumn(String mode) throws IOException {
        String typed = "d".repeat(Document.DESCRIPTION_MAX_LENGTH + 1);
        AddEditHtmlController action = newAddLinkAction("<p>FAKE report</p>");
        lastForm.setDocDesc(typed);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            String view;
            if ("addHtml".equals(mode)) {
                view = action.addHtmlDocument(request, response, lastForm);
            } else {
                lastForm.setDocumentNo(mode);
                view = action.updateHtmlDocument(request, response, lastForm);
            }
            assertThat(view).isEqualTo(VIEW_HTML_EDITOR);
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
            eDocUtilMock.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()), never());
        }

        Map<String, String> errors = (Map<String, String>) request.getAttribute("linkhtmlerrors");
        assertThat(errors).containsExactly(entry("desctoolong", "dms.error.descriptionTooLong"));
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getDocDesc()).isEqualTo(typed);
        assertThat(request.getAttribute("editDocumentNo")).isEqualTo("addHtml".equals(mode) ? "" : mode);
    }

    @Test
    void shouldAvoidCreatingDocumentType_whenUrlIsInvalid() throws IOException {
        AddEditHtmlController action = newAddLinkAction("javascript:alert(1)");
        lastForm.setDocType("New rejected type");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.addLink(request, response, lastForm)).isEqualTo(VIEW_DOCUMENT_REPORT);
            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL(any(), any()), never());
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }
    }

    @SuppressWarnings("unchecked")
    private void assertRejectedWithoutSaving(String url) throws IOException {
        AddEditHtmlController action = newAddLinkAction(url);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);

            assertThat(action.addLink(request, response, lastForm)).isEqualTo(VIEW_DOCUMENT_REPORT);

            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }
        Map<String, String> errors = (Map<String, String>) request.getAttribute("linkhtmlerrors");
        assertThat(errors).containsEntry("urlinvalid", "dms.error.urlInvalid");
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getHtml()).isEqualTo(url);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    private EDoc addLinkAndCaptureStoredDoc(String url) throws IOException {
        AddEditHtmlController action = newAddLinkAction(url);
        ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);

            assertThat(action.addLink(request, response, lastForm)).isNull();

            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(saved.capture()));
        }
        return saved.getValue();
    }

    @Test
    @DisplayName("should reject invalid target modules and allow provider module saves")
    void shouldRejectInvalidTargetModule_andAllowProviderModule() throws IOException {
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);

        for (String badModule : new String[]{null, "clinic"}) {
            AddEditHtmlController action = newAddLinkAction("https://example.org/report");
            AddEditHtmlForm form = lastForm;
            form.setFunction(badModule);
            try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                 MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
                stubLinkStatics(loggedInInfoMock, eDocUtilMock);
                assertThatThrownBy(() -> action.addLink(request, response, form))
                        .isInstanceOf(SecurityException.class)
                        .hasMessage("Invalid document target module");
            }
        }

        AddEditHtmlController providerAction = newAddLinkAction("https://example.org/report");
        AddEditHtmlForm providerActionForm = lastForm;
        providerActionForm.setFunction("provider");
        providerActionForm.setFunctionId("");
        request.setParameter("function", "provider");
        request.setParameter("functionid", "");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider")).thenReturn(new ArrayList<>(List.of("Lab")));
            assertThat(providerAction.addLink(request, response, providerActionForm)).isNull();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("should map DocumentReviewService SaveFailure causes and rethrow SecurityException on edit")
    void shouldMapDocumentReviewServiceSaveFailures_onEdit() throws IOException {
        Document missingDoc = new Document(999);
        missingDoc.setStatus('H');
        when(storedDocuments.find(999)).thenReturn(missingDoc);
        when(storedDocuments.findForPageMutation(999)).thenReturn(null);
        AddEditHtmlController missing = newAddLinkAction("<p>FAKE edit</p>");
        AddEditHtmlForm form = lastForm;
        form.setDocumentNo("999");
        form.setFunction("provider");
        form.setFunctionId("");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider")).thenReturn(new ArrayList<>(List.of("Lab")));
            assertThat(missing.updateHtmlDocument(request, response, form)).isEqualTo(VIEW_HTML_EDITOR);
            assertThat((Map<String, String>) request.getAttribute("linkhtmlerrors"))
                    .containsEntry("savefailure", "dms.error.documentMissing");
            assertThat(request.getAttribute("editDocumentNo")).isEqualTo("999");
        }

        AddEditHtmlController conflict = newAddLinkAction("<p>FAKE edit</p>");
        AddEditHtmlForm conflictForm = lastForm;
        conflictForm.setDocumentNo("777");
        conflictForm.setFunction("provider");
        conflictForm.setFunctionId("");
        request.setParameter("contentRevision", "stale-revision");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider")).thenReturn(new ArrayList<>(List.of("Lab")));
            assertThat(conflict.updateHtmlDocument(request, response, conflictForm)).isEqualTo(VIEW_HTML_EDITOR);
            assertThat((Map<String, String>) request.getAttribute("linkhtmlerrors"))
                    .containsEntry("savefailure", "dms.error.documentChanged");
        }

        Document deniedDoc = new Document(778);
        deniedDoc.setStatus('H');
        when(storedDocuments.find(778)).thenReturn(deniedDoc);
        when(storedDocuments.findForPageMutation(778)).thenThrow(new SecurityException("denied"));
        AddEditHtmlController denied = newAddLinkAction("<p>FAKE edit</p>");
        AddEditHtmlForm deniedForm = lastForm;
        deniedForm.setDocumentNo("778");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThatThrownBy(() -> denied.updateHtmlDocument(request, response, deniedForm))
                    .isInstanceOf(SecurityException.class).hasMessage("denied");
        }

        request.setParameter("contentRevision", DocumentEditRevision.digest((Object) null));
        AddEditHtmlController rollbackFail = newAddLinkAction("<p>FAKE edit</p>");
        AddEditHtmlForm rollbackFailForm = lastForm;
        rollbackFailForm.setDocumentNo("777");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            eDocUtilMock.when(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()))
                    .thenThrow(new IllegalStateException("disk full"));
            assertThat(rollbackFail.updateHtmlDocument(request, response, rollbackFailForm)).isEqualTo(VIEW_HTML_EDITOR);
            assertThat((Map<String, String>) request.getAttribute("linkhtmlerrors"))
                    .containsEntry("savefailure", "dms.error.saveFailed");
        }

        transactions.failCommit = true;
        AddEditHtmlController unconfirmedFail = newAddLinkAction("<p>FAKE edit</p>");
        AddEditHtmlForm unconfirmedFailForm = lastForm;
        unconfirmedFailForm.setDocumentNo("777");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(unconfirmedFail.updateHtmlDocument(request, response, unconfirmedFailForm)).isEqualTo(VIEW_HTML_EDITOR);
            assertThat((Map<String, String>) request.getAttribute("linkhtmlerrors"))
                    .containsEntry("savefailure", "dms.error.saveUnconfirmed");
        }
    }

    private AddEditHtmlController newAddLinkAction(String url) {
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        request.addParameter("function", "demographic");
        request.addParameter("functionid", "42");
        registerMock(ProgramManager2.class, mock(ProgramManager2.class));

        AddEditHtmlController action = newController(AddEditHtmlController.class);
        lastForm = new AddEditHtmlForm();
        lastForm.setFunction("demographic");
        lastForm.setFunctionId("42");
        lastForm.setDocType("Lab");
        lastForm.setDocDesc("Reference site");
        lastForm.setDocCreator("999998");
        lastForm.setResponsibleId("999998");
        lastForm.setObservationDate("2026-09-06");
        lastForm.setHtml(url);
        return action;
    }

    private static void stubLinkStatics(MockedStatic<LoggedInInfo> loggedInInfoMock, MockedStatic<EDocUtil> eDocUtilMock) {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        eDocUtilMock.when(() -> EDocUtil.getDoctypes("demographic")).thenReturn(new ArrayList<>(List.of("Lab")));
        eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("777");
    }

    private String addLinkAndCaptureRedirect() throws IOException {
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        request.addParameter("function", "demographic");
        request.addParameter("functionid", "42");
        registerMock(ProgramManager2.class, mock(ProgramManager2.class));

        AddEditHtmlController action = newController(AddEditHtmlController.class);
        AddEditHtmlForm form = new AddEditHtmlForm();
        form.setFunction("demographic");
        form.setFunctionId("42");
        form.setDocType("Lab");
        form.setDocDesc("Reference site");
        form.setDocCreator("999998");
        form.setResponsibleId("999998");
        form.setObservationDate("2026-09-06");
        form.setHtml("http://example.invalid/report");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.addLink(request, response, form)).isNull();
            return response.getRedirectedUrl();
        }
    }
}
