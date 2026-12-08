/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.DocumentLink;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;

import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.junit.jupiter.api.AfterEach;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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
 * Unit tests for {@link AddEditHtml2Action}: the lowercase parameter alias, the validation-retry
 * form, and the Add Link URL handling (issue #3949).
 *
 * <p>The Add-Link and Add-HTML forms carry the same case-variant duplicate that orphaned eDocs
 * uploads: they post both {@code functionId} and {@code functionid}, Struts 7's case-insensitive
 * {@code HttpParameters} collapses the pair into the lowercase key, and the case-sensitive
 * {@code @StrutsParameter} lookup then matched no member and dropped the patient id — filing the
 * document against no chart at all.
 *
 * <p>{@link AddEditDocument2Action} got both the fix and a test; this class got the fix only, so
 * deleting its alias re-orphaned link and HTML documents with every check still green.
 *
 * @since 2026-08-30
 */
@DisplayName("AddEditHtml2Action binding and Add Link handling")
@Tag("unit")
@Tag("document")
class AddEditHtml2ActionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private io.github.carlos_emr.carlos.commn.dao.DocumentDao storedDocuments;
    private io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager transactions;

    @BeforeEach
    void setUp() {
        // The action resolves SecurityInfoManager and the servlet request/response in field
        // initializers, so both have to be in place before the constructor runs.
        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        registerMock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class, mock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class, mock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class, mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class));
        storedDocuments = mock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class);
        var stored = new io.github.carlos_emr.carlos.commn.model.Document(123); stored.setStatus('H');
        when(storedDocuments.find(123)).thenReturn(stored); when(storedDocuments.findForPageMutation(123)).thenReturn(stored);
        var edited = new io.github.carlos_emr.carlos.commn.model.Document(777); edited.setStatus('H');
        when(storedDocuments.find(777)).thenReturn(edited); when(storedDocuments.findForPageMutation(777)).thenReturn(edited);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class, storedDocuments);

        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("42"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        transactions = new io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager();
        registerMock(io.github.carlos_emr.carlos.documentManager.DocumentReviewService.class,
            new io.github.carlos_emr.carlos.documentManager.DocumentReviewService(
                storedDocuments,
                mock(io.github.carlos_emr.carlos.commn.dao.DocumentExtraReviewerDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class), securityInfoManager,
                transactions));
        request.setParameter("contentRevision", io.github.carlos_emr.carlos.documentManager.DocumentEditRevision.digest((Object) null));
        request.setParameter("metadataRevision", io.github.carlos_emr.carlos.documentManager.DocumentEditRevision.metadata(edited));
        response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should bind lowercase functionid to the same property as functionId")
    void shouldBindLowercaseFunctionid_toSameProperty() throws NoSuchMethodException {
        AddEditHtml2Action action = new AddEditHtml2Action();

        action.setFunctionid("42");

        assertThat(action.getFunctionId()).isEqualTo("42");

        // Delegation alone is not enough: Struts binds a request parameter only through a setter
        // carrying @StrutsParameter, so removing just the annotation reopens the defect while
        // leaving the delegation assertion above green. Pin the annotation too.
        assertThat(AddEditHtml2Action.class.getMethod("setFunctionid", String.class)
                .isAnnotationPresent(StrutsParameter.class))
                .as("setFunctionid must be @StrutsParameter-annotated or Struts will not bind it")
                .isTrue();
    }

    @Test
    @DisplayName("should preserve every submitted field the retry form re-renders")
    void shouldPreserveSubmittedMetadata_whenBuildingRetryForm() {
        AddEditHtml2Action action = new AddEditHtml2Action();
        action.setFunction("demographic");
        action.setFunctionId("42");
        action.setDocType("Lab");
        action.setDocClass("Consultant Report");
        action.setDocSubClass("Cardiology");
        action.setDocDesc("Echocardiogram");
        action.setDocCreator("101");
        action.setResponsibleId("202");
        action.setSource("Referring MD");
        action.setSourceFacility("General Hospital");
        action.setAppointmentNo("321");
        action.setObservationDate("2026/08/30");
        action.setContentDateTime("2026/08/30 09:15:00");
        action.setDocPublic("checked");
        action.setReviewerId("303");
        action.setReviewDateTime("2026-08-31 10:00:00");
        action.setHtml("<p>report body</p>");

        AddEditDocument2Form retry = action.submittedForm();

        // addedithtmldocument.jsp rebuilds each of these as a visible or hidden form input on the
        // validation-retry render, so a field dropped from the retry bean is re-POSTed blank and
        // then persisted over the eDoc's real creator/date/source/classification/visibility.
        // Assert the whole set, not just the field the user was fixing.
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
    void shouldKeepScheduleNav_whenAddLinkSucceedsInScheduleShell() {
        request.addParameter("scheduleNav", "1");

        assertThat(addLinkAndCaptureRedirect()).contains("scheduleNav=1");
    }

    @Test
    @DisplayName("should not add scheduleNav to the add-link redirect outside the schedule shell")
    void shouldOmitScheduleNav_whenAddLinkSucceedsOutsideScheduleShell() {
        assertThat(addLinkAndCaptureRedirect()).doesNotContain("scheduleNav");
    }

    @Test
    @DisplayName("should store an https link without prepending http:// (issue #3949)")
    void shouldStoreHttpsLink_withoutHttpPrefix() {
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
    void shouldPrependHttps_whenLinkHasNoScheme() {
        EDoc stored = addLinkAndCaptureStoredDoc("www.example.org");

        assertThat(stored.getHtml()).contains("url=https://www.example.org\"");
    }

    @Test
    @DisplayName("should HTML-encode a single quote in the stored link")
    void shouldEncodeQuote_whenLinkContainsSingleQuote() {
        EDoc stored = addLinkAndCaptureStoredDoc("https://example.org/it's");

        assertThat(stored.getHtml())
                .contains("url=https://example.org/it&#39;s\"")
                .contains("href=\"https://example.org/it&#39;s\"")
                .doesNotContain("url=https://example.org/it's");
    }

    @Test
    @DisplayName("should reject a javascript: link and store nothing")
    void shouldRejectLink_whenSchemeIsJavascript() {
        assertRejectedWithoutSaving("javascript:alert(document.cookie)");
    }

    @Test
    @DisplayName("should reject a link containing a double quote and store nothing")
    void shouldRejectLink_whenUrlContainsDoubleQuote() {
        assertRejectedWithoutSaving("https://example.org/\"onmouseover=\"alert(1)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:1", "data:1", "ftp:1", "custom:123", "https://:443",
            "https://user@", "https://example.org:bad/path", "https://example.org:65536"})
    void shouldRejectInvalidAuthorityOrScheme_withoutSaving(String url) {
        assertRejectedWithoutSaving(url);
    }

    @Test
    void shouldPersistSourceFacilityAndAppointment_whenAddingLink() {
        AddEditHtml2Action action = newAddLinkAction("https://example.org/report");
        action.setSourceFacility("FAKE referral hospital");
        action.setAppointmentNo("123");
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        Appointment appointment = new Appointment();
        appointment.setDemographicNo(42);
        when(appointments.find(123)).thenReturn(appointment);
        registerMock(OscarAppointmentDao.class, appointments);
        ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.execute()).isEqualTo(AddEditHtml2Action.NONE);
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(saved.capture()));
        }
        assertThat(saved.getValue().getSourceFacility()).isEqualTo("FAKE referral hospital");
        assertThat(saved.getValue().getAppointmentNo()).isEqualTo(123);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "other-patient", "provider-module"})
    void shouldRejectUnrelatedAppointment_withoutSaving(String scenario) {
        AddEditHtml2Action action = newAddLinkAction("https://example.org/report");
        action.setAppointmentNo("123");
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        if (!"missing".equals(scenario)) {
            Appointment appointment = new Appointment();
            appointment.setDemographicNo(43);
            when(appointments.find(123)).thenReturn(appointment);
        }
        if ("provider-module".equals(scenario)) action.setFunction("provider");
        registerMock(OscarAppointmentDao.class, appointments);
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.execute()).isEqualTo("failed");
            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL(any(), any()), never());
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }
    }

    @Test
    void shouldKeepSourceFacility_whenEditingHtmlDocument() {
        AddEditHtml2Action action = newAddLinkAction("<p>Updated report</p>");
        action.setMode("777");
        action.setSourceFacility("FAKE referral hospital");
        ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.execute()).isEqualTo(AddEditHtml2Action.NONE);
            eDocUtilMock.verify(() -> EDocUtil.editDocumentSQL(saved.capture(), eq(false)));
        }
        assertThat(saved.getValue().getSourceFacility()).isEqualTo("FAKE referral hospital");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "not-an-id", "2147483648"})
    void shouldRejectInvalidAppointment_withoutSaving(String appointment) {
        AddEditHtml2Action action = newAddLinkAction("https://example.org/report");
        action.setAppointmentNo(appointment);
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.execute()).isEqualTo("failed");
            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL(any(), any()), never());
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getAppointmentNo())
                .isEqualTo(appointment);
    }

    @Test
    void shouldCreateNewDocumentType_whenSubmissionIsValid() {
        AddEditHtml2Action action = newAddLinkAction("https://example.org/report");
        action.setDocType("New valid type");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.execute()).isEqualTo(AddEditHtml2Action.NONE);
            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL("New valid type", "demographic"));
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)));
        }
    }

    /** One character in document.docdesc (utf8mb4), two Java chars. */
    private static final String EMOJI = "\uD83D\uDE00";

    /**
     * Add Link stores the typed description with " (link)" after it, so what fits document.docdesc
     * (255 characters) is 248 typed characters; longer was cut by the database without a word.
     */
    @ParameterizedTest
    @ValueSource(strings = {"d", EMOJI})
    @DisplayName("should store a link description that with its \" (link)\" fills document.docdesc exactly")
    void shouldStoreTheWholeLinkDescription_whenWithItsSuffixItFillsTheColumn(String character) {
        String typed = character.repeat(Document.DESCRIPTION_MAX_LENGTH - DocumentLink.DESCRIPTION_SUFFIX.length());
        AddEditHtml2Action action = newAddLinkAction("https://example.org/report");
        action.setDocDesc(typed);
        ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.execute()).isEqualTo(AddEditHtml2Action.NONE);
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
    void shouldRefuseTheLinkDescription_whenWithItsSuffixItIsLongerThanTheColumn(String character) {
        String typed = character.repeat(Document.DESCRIPTION_MAX_LENGTH - DocumentLink.DESCRIPTION_SUFFIX.length() + 1);
        AddEditHtml2Action action = newAddLinkAction("https://example.org/report");
        action.setDocDesc(typed);
        action.setDocType("New type that must not be created");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.execute()).isEqualTo("failed");
            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL(any(), any()), never());
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }

        Map<String, String> errors = (Map<String, String>) request.getAttribute("linkhtmlerrors");
        assertThat(errors).containsExactly(entry("desctoolong", "dms.error.linkDescriptionTooLong"));
        // The retry form shows what was typed, without the suffix the save would have added.
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getDocDesc()).isEqualTo(typed);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    /** An HTML document (addHtml) or an edit of a link or HTML document stores the description as typed. */
    @ParameterizedTest
    @ValueSource(strings = {"addHtml", "777"})
    @DisplayName("should store a description of exactly document.docdesc's length for an HTML document or an edit")
    void shouldStoreTheWholeDescription_whenItFillsTheColumnWithoutASuffix(String mode) {
        String typed = EMOJI.repeat(Document.DESCRIPTION_MAX_LENGTH);
        AddEditHtml2Action action = newAddLinkAction("<p>FAKE report</p>");
        action.setMode(mode);
        action.setDocDesc(typed);
        ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.execute()).isEqualTo(AddEditHtml2Action.NONE);
            if ("addHtml".equals(mode)) {
                eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(saved.capture()));
            } else {
                eDocUtilMock.verify(() -> EDocUtil.editDocumentSQL(saved.capture(), eq(false)));
            }
        }

        assertThat(saved.getValue().getDescription()).isEqualTo(typed);
    }

    @ParameterizedTest
    @ValueSource(strings = {"addHtml", "777"})
    @DisplayName("should refuse a description one character longer than document.docdesc for an HTML document or an edit")
    @SuppressWarnings("unchecked")
    void shouldRefuseTheDescription_whenItIsOneCharacterLongerThanTheColumn(String mode) {
        String typed = "d".repeat(Document.DESCRIPTION_MAX_LENGTH + 1);
        AddEditHtml2Action action = newAddLinkAction("<p>FAKE report</p>");
        action.setMode(mode);
        action.setDocDesc(typed);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.execute()).isEqualTo("failed");
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
            eDocUtilMock.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()), never());
        }

        Map<String, String> errors = (Map<String, String>) request.getAttribute("linkhtmlerrors");
        assertThat(errors).containsExactly(entry("desctoolong", "dms.error.descriptionTooLong"));
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getDocDesc()).isEqualTo(typed);
    }

    @Test
    void shouldAvoidCreatingDocumentType_whenUrlIsInvalid() {
        AddEditHtml2Action action = newAddLinkAction("javascript:alert(1)");
        action.setDocType("New rejected type");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(action.execute()).isEqualTo("failed");
            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL(any(), any()), never());
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }
    }

    /**
     * Drives an Add Link whose URL must fail validation and asserts the retry render: the
     * {@code urlinvalid} error, the user's original input preserved, and no document persisted.
     */
    @SuppressWarnings("unchecked")
    private void assertRejectedWithoutSaving(String url) {
        AddEditHtml2Action action = newAddLinkAction(url);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);

            assertThat(action.execute()).isEqualTo("failed");

            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }
        Map<String, String> errors = (Map<String, String>) request.getAttribute("linkhtmlerrors");
        assertThat(errors).containsEntry("urlinvalid", "dms.error.urlInvalid");
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getHtml()).isEqualTo(url);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    /** Drives one successful Add Link through {@code execute()} and returns the persisted document. */
    private EDoc addLinkAndCaptureStoredDoc(String url) {
        AddEditHtml2Action action = newAddLinkAction(url);
        ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);

            assertThat(action.execute()).isEqualTo(AddEditHtml2Action.NONE);

            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(saved.capture()));
        }
        return saved.getValue();
    }

    @Test
    @DisplayName("should reject invalid target modules and allow provider module saves")
    void shouldRejectInvalidTargetModule_andAllowProviderModule() {
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);

        for (String badModule : new String[]{null, "clinic"}) {
            AddEditHtml2Action action = newAddLinkAction("https://example.org/report");
            action.setFunction(badModule);
            try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                 MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
                stubLinkStatics(loggedInInfoMock, eDocUtilMock);
                assertThatThrownBy(action::execute)
                        .isInstanceOf(SecurityException.class)
                        .hasMessage("Invalid document target module");
            }
        }

        AddEditHtml2Action providerAction = newAddLinkAction("https://example.org/report");
        providerAction.setFunction("provider");
        providerAction.setFunctionId("");
        request.setParameter("function", "provider");
        request.setParameter("functionid", "");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider")).thenReturn(new ArrayList<>(List.of("Lab")));
            assertThat(providerAction.execute()).isEqualTo(AddEditHtml2Action.NONE);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("should map DocumentReviewService SaveFailure causes and rethrow SecurityException on edit")
    void shouldMapDocumentReviewServiceSaveFailures_onEdit() {
        // MissingDocument -> dms.error.documentMissing (present on initial access check, gone before mutation)
        var missingDoc = new io.github.carlos_emr.carlos.commn.model.Document(999);
        missingDoc.setStatus('H');
        when(storedDocuments.find(999)).thenReturn(missingDoc);
        when(storedDocuments.findForPageMutation(999)).thenReturn(null);
        AddEditHtml2Action missing = newAddLinkAction("<p>FAKE edit</p>");
        missing.setMode("999");
        missing.setFunction("provider");
        missing.setFunctionId("");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider")).thenReturn(new ArrayList<>(List.of("Lab")));
            assertThat(missing.execute()).isEqualTo("failed");
            assertThat((Map<String, String>) request.getAttribute("linkhtmlerrors"))
                    .containsEntry("savefailure", "dms.error.documentMissing");
        }

        // Conflict (stale contentRevision) -> dms.error.documentChanged
        AddEditHtml2Action conflict = newAddLinkAction("<p>FAKE edit</p>");
        conflict.setMode("777");
        conflict.setFunction("provider");
        conflict.setFunctionId("");
        request.setParameter("contentRevision", "stale-revision");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider")).thenReturn(new ArrayList<>(List.of("Lab")));
            assertThat(conflict.execute()).isEqualTo("failed");
            assertThat((Map<String, String>) request.getAttribute("linkhtmlerrors"))
                    .containsEntry("savefailure", "dms.error.documentChanged");
        }

        // SecurityException cause -> rethrown
        var deniedDoc = new io.github.carlos_emr.carlos.commn.model.Document(778);
        deniedDoc.setStatus('H');
        when(storedDocuments.find(778)).thenReturn(deniedDoc);
        when(storedDocuments.findForPageMutation(778)).thenThrow(new SecurityException("denied"));
        AddEditHtml2Action denied = newAddLinkAction("<p>FAKE edit</p>");
        denied.setMode("778");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThatThrownBy(denied::execute).isInstanceOf(SecurityException.class).hasMessage("denied");
        }

        // Rollback confirmed -> dms.error.saveFailed; unconfirmed commit -> dms.error.saveUnconfirmed
        request.setParameter("contentRevision", io.github.carlos_emr.carlos.documentManager.DocumentEditRevision.digest((Object) null));
        AddEditHtml2Action rollbackFail = newAddLinkAction("<p>FAKE edit</p>");
        rollbackFail.setMode("777");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            eDocUtilMock.when(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()))
                    .thenThrow(new IllegalStateException("disk full"));
            assertThat(rollbackFail.execute()).isEqualTo("failed");
            assertThat((Map<String, String>) request.getAttribute("linkhtmlerrors"))
                    .containsEntry("savefailure", "dms.error.saveFailed");
        }

        transactions.failCommit = true;
        AddEditHtml2Action unconfirmedFail = newAddLinkAction("<p>FAKE edit</p>");
        unconfirmedFail.setMode("777");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            stubLinkStatics(loggedInInfoMock, eDocUtilMock);
            assertThat(unconfirmedFail.execute()).isEqualTo("failed");
            assertThat((Map<String, String>) request.getAttribute("linkhtmlerrors"))
                    .containsEntry("savefailure", "dms.error.saveUnconfirmed");
        }
    }

    private AddEditHtml2Action newAddLinkAction(String url) {
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        request.addParameter("function", "demographic");
        request.addParameter("functionid", "42");
        registerMock(ProgramManager2.class, mock(ProgramManager2.class));

        AddEditHtml2Action action = new AddEditHtml2Action();
        action.setMode("addLink");
        action.setFunction("demographic");
        action.setFunctionId("42");
        action.setDocType("Lab");
        action.setDocDesc("Reference site");
        action.setDocCreator("999998");
        action.setResponsibleId("999998");
        action.setObservationDate("2026-09-06");
        action.setHtml(url);
        return action;
    }

    private static void stubLinkStatics(MockedStatic<LoggedInInfo> loggedInInfoMock, MockedStatic<EDocUtil> eDocUtilMock) {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(loggedInInfo);
        eDocUtilMock.when(() -> EDocUtil.getDoctypes("demographic")).thenReturn(new ArrayList<>(List.of("Lab")));
        eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("777");
    }

    /** Drives one successful Add Link through {@code execute()} and returns the redirect it sent. */
    private String addLinkAndCaptureRedirect() {
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        request.addParameter("function", "demographic");
        request.addParameter("functionid", "42");

        ProgramManager2 programManager = mock(ProgramManager2.class);
        registerMock(ProgramManager2.class, programManager);

        AddEditHtml2Action action = new AddEditHtml2Action();
        action.setMode("addLink");
        action.setFunction("demographic");
        action.setFunctionId("42");
        action.setDocType("Lab");
        action.setDocDesc("Reference site");
        action.setDocCreator("999998");
        action.setResponsibleId("999998");
        action.setObservationDate("2026-09-06");
        action.setHtml("http://example.invalid/report");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class)) {
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(loggedInInfo);
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("demographic"))
                    .thenReturn(new ArrayList<>(List.of("Lab")));
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("777");

            assertThat(action.execute()).isEqualTo(AddEditHtml2Action.NONE);
            return response.getRedirectedUrl();
        }
    }
}
