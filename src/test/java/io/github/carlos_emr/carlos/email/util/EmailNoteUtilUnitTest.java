/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The text of the chart note that records a sent email. */
@Tag("unit")
@Tag("email")
@DisplayName("Chart note text of a sent email")
class EmailNoteUtilUnitTest extends CarlosUnitTestBase {
    private static final String PASSWORD = "FAKE-pdf-secret";

    private final EformDataManager eforms = mock(EformDataManager.class);
    private final FormsManager forms = mock(FormsManager.class);
    private final ProviderExtDao providerExtDao = mock(ProviderExtDao.class);
    private final LoggedInInfo user = new LoggedInInfo();

    @BeforeEach
    void setUp() {
        registerMock(EformDataManager.class, eforms);
        registerMock(FormsManager.class, forms);
        registerMock(ProviderExtDao.class, providerExtDao);
        registerMock(SecurityInfoManager.class, mock(SecurityInfoManager.class));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        Provider provider = new Provider("999998");
        provider.setFirstName("FAKE");
        provider.setLastName("Sender");
        user.setLoggedInProvider(provider);
    }

    private static EmailLog encryptedEmail(boolean attachmentsEncrypted) {
        EmailLog log = new EmailLog();
        log.setDemographic(new Demographic(7311));
        log.setSubject("FAKE subject");
        log.setBody("FAKE body");
        log.setFromEmail("sender@example.invalid");
        log.setToEmail(new String[]{"recipient@example.invalid"});
        log.setTimestamp(new Date());
        log.setIsEncrypted(true);
        log.setIsAttachmentEncrypted(attachmentsEncrypted);
        log.setPassword(PASSWORD);
        log.setPasswordClue("FAKE clue");
        log.setEncryptedMessage("FAKE private message");
        log.setInternalComment("");
        log.setChartDisplayOption(EmailLog.ChartDisplayOption.WITH_FULL_NOTE);
        log.setEmailAttachments(Stream.of(DocumentType.EFORM, DocumentType.DOC, DocumentType.LAB,
                DocumentType.HRM, DocumentType.FORM).map(type -> {
                    EmailAttachment attachment = new EmailAttachment();
                    attachment.setDocumentType(type);
                    attachment.setDocumentId(5);
                    return attachment;
                }).toList());
        return log;
    }

    /** Writes the note of an email that carries one attachment of every kind. */
    private String note(EmailLog log) {
        EFormData eform = new EFormData();
        eform.setFormName("FAKE eForm");
        eform.setFormDate(new Date());
        when(eforms.findByFdid(any(), any())).thenReturn(eform);
        PatientForm form = mock(PatientForm.class);
        when(form.getFormName()).thenReturn("FAKE form");
        when(forms.getFormById(any(), any(), any())).thenReturn(form);
        EDoc document = mock(EDoc.class);
        when(document.getDescription()).thenReturn("FAKE document");
        when(document.getObservationDate()).thenReturn("2026/12/23");
        LabResultData lab = mock(LabResultData.class);
        when(lab.getLabel()).thenReturn("FAKE lab");
        when(lab.getDateObjFormated()).thenReturn("2026-12-23");
        HRMDocument report = mock(HRMDocument.class);
        when(report.getDisplayName()).thenReturn("FAKE report");
        when(report.getReportDate()).thenReturn(new Date());
        try (var documents = mockStatic(EDocUtil.class);
             var reports = mockStatic(HRMUtil.class);
             var labs = mockConstruction(CommonLabResultData.class,
                     (data, context) -> when(data.getLab(any())).thenReturn(lab))) {
            documents.when(() -> EDocUtil.getEDocFromDocId("5")).thenReturn(document);
            reports.when(() -> HRMUtil.getHRMDocumentById(any(), anyInt())).thenReturn(report);
            return new EmailNoteUtil(user, log, eforms, forms, providerExtDao).createNote();
        }
    }

    @Test
    @DisplayName("should name every protected file but never its password")
    void shouldLeaveThePasswordOut_forEveryKindOfAttachment() {
        String note = note(encryptedEmail(true));

        List<String> files = note.lines()
                .filter(line -> line.matches("(eForm|Doc|Lab|HRM|Form): FAKE .*")).toList();
        assertThat(files).hasSize(5).allSatisfy(line -> assertThat(line).endsWith("(password-protected)"));
        assertThat(note).doesNotContain(PASSWORD)
                .contains("FAKE clue", "FAKE private message", "(message.pdf, password-protected)");
    }

    @Test
    @DisplayName("should date an attached hospital report as the hospital did")
    void shouldNotNameTheStoredDate_whenTheHospitalGaveOnlyAYear() {
        HRMReport sent = mock(HRMReport.class);
        when(sent.getStatedDate()).thenReturn(new HRMReport.StatedDate(Calendar.getInstance(), "2018"), (HRMReport.StatedDate) null);
        try (var parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(any(), any())).thenReturn(sent);

            assertThat(note(encryptedEmail(false))).contains("HRM: FAKE report 2018 (ID: ");
            assertThat(note(encryptedEmail(false))).contains("HRM: FAKE report Unknown date (ID: ");
        }
    }

    @Test
    @DisplayName("should not call files protected that were sent open")
    void shouldNotCallFilesProtected_whenOnlyTheMessageIsEncrypted() {
        assertThat(note(encryptedEmail(false)).lines().filter(line -> line.startsWith("Doc: ")))
                .hasSize(1).allSatisfy(line -> assertThat(line).doesNotContain("password"));
    }
}
