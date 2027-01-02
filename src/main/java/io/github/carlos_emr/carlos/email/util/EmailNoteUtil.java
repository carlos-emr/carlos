/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.email.util;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.ChartDisplayOption;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmReportDate;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.labs.LabIdAndType;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.utility.DateUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.util.StringUtils;

/**
 * Utility class for generating clinical notes from email communications in the OpenO EMR system.
 *
 * <p>This class handles the creation of comprehensive clinical notes from {@link EmailLog} objects,
 * which represent email communications between healthcare providers and patients. The generated notes
 * include email content, encryption information, attachments (eForms, documents, lab results, HRM documents,
 * and forms), and technical metadata for audit trail purposes.</p>
 *
 * <p>Key features:</p>
 * <ul>
 *   <li>Formats email subject, body, and metadata into clinical note format</li>
 *   <li>Handles encrypted email content with password clues</li>
 *   <li>Processes multiple attachment types (eForms, documents, labs, HRM, forms)</li>
 *   <li>Supports secure handling of Protected Health Information (PHI)</li>
 *   <li>Provides formatted date/time stamps for audit trails</li>
 *   <li>Supports internal comments for provider-to-provider communication</li>
 * </ul>
 *
 * <p>The utility generates notes in a standardized format that includes email content,
 * encryption details, attached clinical documents, technical metadata, and internal comments.</p>
 *
 * @see EmailLog
 * @see EmailAttachment
 * @see LoggedInInfo
 * @since 2026-01-23
 */
public class EmailNoteUtil {
    private EmailLog emailLog;
    private LoggedInInfo loggedInInfo;
    private String DATE_FORMAT = "yyyy.MM.dd";
    private String TIME_FORMAT = "hh:mm a";
    private static final String SENT_DATE_FORMAT = "dd-MMM-yyyy H:mm";

    private CommonLabResultData commonLabResultData;
    private EformDataManager eFormDataManager;
    private FormsManager formsManager;
    private ProviderExtDao providerExtDao;

    /**
     * Private default constructor to prevent instantiation without required parameters.
     */
    private EmailNoteUtil() {
    }

    /**
     * Constructs an EmailNoteUtil instance for generating clinical notes from email communications.
     *
     * <p>This constructor initializes the utility with the logged-in user's context and the email log
     * to be processed. It also initializes the {@link CommonLabResultData} instance for processing
     * laboratory result attachments.</p>
     *
     * @param loggedInInfo {@link LoggedInInfo} the logged-in user's session information, used for
     *                     accessing healthcare provider context and security credentials
     * @param emailLog {@link EmailLog} the email communication record containing subject, body,
     *                 recipients, attachments, encryption information, and metadata
     * @param eFormDataManager {@link EformDataManager} used to load attached eForms
     * @param formsManager {@link FormsManager} used to load attached encounter forms
     * @param providerExtDao {@link ProviderExtDao} used to resolve sender signature text
     * @since 2026-01-23
     */
    public EmailNoteUtil(LoggedInInfo loggedInInfo, EmailLog emailLog,
                         EformDataManager eFormDataManager, FormsManager formsManager,
                         ProviderExtDao providerExtDao) {
        this.emailLog = emailLog;
        this.loggedInInfo = loggedInInfo;
        this.eFormDataManager = eFormDataManager;
        this.formsManager = formsManager;
        this.providerExtDao = providerExtDao;
        this.commonLabResultData = new CommonLabResultData();
    }

    /**
     * Generates a comprehensive clinical note from the email log data.
     *
     * <p>This method constructs a formatted clinical note that includes all relevant information
     * from the email communication. The note follows a standardized structure to ensure consistency
     * across the EMR system and compliance with healthcare documentation requirements.</p>
     *
     * <p>The generated note includes:</p>
     * <ul>
     *   <li>Email subject and body content</li>
     *   <li>Encryption information including password clues when applicable</li>
     *   <li>Attached clinical documents (eForms, documents, labs, HRM documents, and forms)
     *       with identifiers, dates, and encryption details</li>
     *   <li>Technical metadata for audit trail (sender, recipients, timestamp, log ID)</li>
     *   <li>Internal provider-to-provider comments when configured for display</li>
     * </ul>
     *
     * <p>The method processes multiple clinical document types and includes appropriate metadata
     * for each attachment to support clinical workflows and regulatory compliance.</p>
     *
     * <p>It never holds the password of the protected files: everyone who may read the chart, and
     * everyone who receives a copy of it, would read the password too.</p>
     *
     * @return String the formatted clinical note ready for insertion into the patient's chart
     * @since 2026-01-23
     */
    public String createNote() {
        StringBuilder noteBuilder = new StringBuilder();
        addHeader(emailLog, noteBuilder);
        addBody(emailLog, noteBuilder);
        addEncryptionInformation(emailLog, noteBuilder);
        addAttachments(emailLog, noteBuilder);
        addEncryptedBody(emailLog, noteBuilder);
        addTechnicalInformation(emailLog, noteBuilder);
        addSentByLine(noteBuilder);
        addInternalComment(emailLog, noteBuilder);
        return noteBuilder.toString();
    }

    private void addHeader(EmailLog emailLog, StringBuilder noteBuilder) {
        noteBuilder.append("Email Subject: ").append(emailLog.getSubject()).append("\n\n");
    }

    private void addBody(EmailLog emailLog, StringBuilder noteBuilder) {
        noteBuilder.append(emailLog.getBody().trim()).append("\n\n");
    }

    private void addEncryptionInformation(EmailLog emailLog, StringBuilder noteBuilder) {
        if (!emailLog.getIsEncrypted()) {
            return;
        }

        noteBuilder.append("\n*****\n").append(emailLog.getPasswordClue().trim()).append("\n*****\n\n");
    }

    private void addAttachments(EmailLog emailLog, StringBuilder noteBuilder) {
        List<EmailAttachment> emailAttachmentList = emailLog.getEmailAttachments();
        if (emailAttachmentList == null || emailAttachmentList.isEmpty()) {
            return;
        }
        noteBuilder.append("***Attached Files***").append("\n\n");

        List<EFormData> eFormDataList = new ArrayList<>();
        List<EDoc> eDocList = new ArrayList<>();
        List<LabResultData> labResultDataList = new ArrayList<>();
        List<HRMDocument> hrmDocumentList = new ArrayList<>();
        List<PatientForm> formList = new ArrayList<>();
        for (EmailAttachment emailAttachment : emailAttachmentList) {
            switch (emailAttachment.getDocumentType()) {
                case EFORM:
                    EFormData eFormData = eFormDataManager.findByFdid(loggedInInfo, emailAttachment.getDocumentId());
                    if (eFormData != null) {
                        eFormDataList.add(eFormData);
                    }
                    break;
                case DOC:
                    EDoc eDoc = EDocUtil.getEDocFromDocId(String.valueOf(emailAttachment.getDocumentId()));
                    if (eDoc != null) {
                        eDocList.add(eDoc);
                    }
                    break;
                case LAB:
                    LabResultData labResultData = commonLabResultData.getLab(new LabIdAndType(emailAttachment.getDocumentId(), "HL7"));
                    if (labResultData != null) {
                        labResultDataList.add(labResultData);
                    }
                    break;
                case HRM:
                    HRMDocument hrmDocument = HRMUtil.getHRMDocumentById(loggedInInfo, emailAttachment.getDocumentId());
                    if (hrmDocument != null) {
                        hrmDocumentList.add(hrmDocument);
                    }
                    break;
                case FORM:
                    PatientForm form = formsManager.getFormById(loggedInInfo, emailAttachment.getDocumentId(), emailLog.getDemographic().getDemographicNo());
                    if (form != null) {
                        formList.add(form);
                    }
                    break;
                default:
                    break;
            }
        }

        addEFormAttachments(eFormDataList, emailLog, noteBuilder);
        addDocumentAttachments(eDocList, emailLog, noteBuilder);
        addLabAttachments(labResultDataList, emailLog, noteBuilder);
        addHRMAttachments(hrmDocumentList, emailLog, noteBuilder);
        addFormAttachments(formList, emailLog, noteBuilder);
        noteBuilder.append("\n");
    }

    private void addEFormAttachments(List<EFormData> eFormDataList, EmailLog emailLog, StringBuilder noteBuilder) {
        Collections.sort(eFormDataList, Collections.reverseOrder(EFormData.FORM_DATE_COMPARATOR));
        for (EFormData eFormData : eFormDataList) {
            noteBuilder.append("eForm: ");
            String eFormDisplayName = StringUtils.isNullOrEmpty(eFormData.getSubject()) ? eFormData.getFormName() : eFormData.getSubject();
            noteBuilder.append(eFormDisplayName).append(" ");
            noteBuilder.append(getFormattedDate(eFormData.getFormDate())).append(" ");
            noteBuilder.append("(").append("ID: ").append(eFormData.getId()).append(") ");
            if (emailLog.getIsAttachmentEncrypted()) {
                noteBuilder.append("(password-protected)");
            }
            noteBuilder.append("\n");
        }
    }

    private void addDocumentAttachments(List<EDoc> eDocList, EmailLog emailLog, StringBuilder noteBuilder) {
        Collections.sort(eDocList, Collections.reverseOrder(EDoc.OBSERVATION_DATE_COMPARATOR));
        for (EDoc eDoc : eDocList) {
            noteBuilder.append("Doc: ").append(eDoc.getDescription()).append(" ");
            noteBuilder.append(getFormattedDate(eDoc.getObservationDate(), "yyyy/MM/dd")).append(" ");
            noteBuilder.append("(").append("ID: ").append(eDoc.getDocId()).append(") ");
            if (emailLog.getIsAttachmentEncrypted()) {
                noteBuilder.append("(password-protected)");
            }
            noteBuilder.append("\n");
        }
    }

    private void addLabAttachments(List<LabResultData> labResultDataList, EmailLog emailLog, StringBuilder noteBuilder) {
        Collections.sort(labResultDataList);
        for (LabResultData lab : labResultDataList) {
            noteBuilder.append("Lab: ");
            String labName = StringUtils.isNullOrEmpty(lab.getLabel()) ? lab.getDiscipline() : lab.getLabel();
            labName = StringUtils.isNullOrEmpty(labName) ? "UNLABELLED" : labName;
            noteBuilder.append(labName).append(" ");
            noteBuilder.append(getFormattedDate(lab.getDateObjFormated(), "yyyy-MM-dd")).append(" ");
            noteBuilder.append("(").append("ID: ").append(lab.getSegmentID()).append(") ");
            if (emailLog.getIsAttachmentEncrypted()) {
                noteBuilder.append("(password-protected)");
            }
            noteBuilder.append("\n");
        }
    }

    private void addHRMAttachments(List<HRMDocument> hrmDocumentList, EmailLog emailLog, StringBuilder noteBuilder) {
        Collections.sort(hrmDocumentList, Collections.reverseOrder(HRMDocument.REPORT_DATE_COMPARATOR));
        for (HRMDocument hrmDocument : hrmDocumentList) {
            noteBuilder.append("HRM: ").append(hrmDocument.getDisplayName()).append(" ");
            noteBuilder.append(HrmReportDate.textOrUnknown(hrmDocument,
                    HRMReportParser.parseReport(loggedInInfo, hrmDocument.getReportFile()),
                    new SimpleDateFormat(DATE_FORMAT), Locale.ENGLISH)).append(" ");
            noteBuilder.append("(").append("ID: ").append(hrmDocument.getId()).append(") ");
            if (emailLog.getIsAttachmentEncrypted()) {
                noteBuilder.append("(password-protected)");
            }
            noteBuilder.append("\n");
        }
    }

    private void addFormAttachments(List<PatientForm> formList, EmailLog emailLog, StringBuilder noteBuilder) {
        Collections.sort(formList, PatientForm.EDITED_DATE_COMPARATOR);
        for (PatientForm form : formList) {
            noteBuilder.append("Form: ").append(form.getFormName()).append(" ");
            if (form.edited != null) {
                noteBuilder.append(getFormattedDate(form.getEdited(), "dd-MM-yyyy HH:mm:ss")).append(" ");
            }
            noteBuilder.append("(").append("ID: ").append(form.getFormId()).append(") ");
            if (emailLog.getIsAttachmentEncrypted()) {
                noteBuilder.append("(password-protected)");
            }
            noteBuilder.append("\n");
        }
    }

    private void addEncryptedBody(EmailLog emailLog, StringBuilder noteBuilder) {
        if (!emailLog.getIsEncrypted() || StringUtils.isNullOrEmpty(emailLog.getEncryptedMessage())) {
            return;
        }

        noteBuilder.append("***Attached Message (message.pdf, password-protected)***").append("\n\n");
        noteBuilder.append(emailLog.getEncryptedMessage().trim()).append("\n\n");
    }

    private void addTechnicalInformation(EmailLog emailLog, StringBuilder noteBuilder) {
        noteBuilder.append("***Technical Information***").append("\n\n");
        noteBuilder.append("From: ").append(emailLog.getFromEmail()).append("\n");
        noteBuilder.append("To: ").append(getRecipientEmail()).append("\n");
        noteBuilder.append("Sent: ").append(getEmailTime()).append(" on ").append(getEmailDate()).append("\n");
        noteBuilder.append("Unique Email Log ID: ").append(emailLog.getId());
    }

    private void addInternalComment(EmailLog emailLog, StringBuilder noteBuilder) {
        if (emailLog.getChartDisplayOption().equals(ChartDisplayOption.WITHOUT_NOTE)) { return; }

        noteBuilder.append("\n\n").append("***Internal Comment***").append("\n\n");
        noteBuilder.append(emailLog.getInternalComment());
    }

    private void addSentByLine(StringBuilder noteBuilder) {
        String dateTime = DateUtils.format(SENT_DATE_FORMAT, emailLog.getTimestamp(), Locale.ENGLISH);
        String displayName = resolveProviderDisplayName();
        noteBuilder.append("\n\n[Sent on ").append(dateTime);
        if (!displayName.isBlank()) {
            noteBuilder.append(" by ").append(displayName);
        }
        noteBuilder.append("]");
    }

    private String resolveProviderDisplayName() {
        Provider provider = loggedInInfo.getLoggedInProvider();
        if (provider == null) return "";
        ProviderExt pe = providerExtDao.find(provider.getProviderNo());
        return Optional.ofNullable(pe)
            .map(ProviderExt::getSignature)
            .filter(sig -> !sig.isBlank())
            .map(String::trim)
            .orElseGet(provider::getFullName);
    }

    private String getRecipientEmail() {
        String[] recipientEmailList = emailLog.getToEmail();
        StringBuilder formattedEmails = new StringBuilder();

        for (int i = 0; i < recipientEmailList.length; i++) {
            if (i == 0) {
                formattedEmails.append(recipientEmailList[0]);
            } else if (i < recipientEmailList.length - 1) {
                formattedEmails.append(", ").append(recipientEmailList[i]);
            } else if (i == recipientEmailList.length - 1) {
                formattedEmails.append(", and ").append(recipientEmailList[i]);
            }
        }

        return formattedEmails.toString();
    }

    private String getFormattedDate(String dateString, String format) {
        String formattedDate = "";
        try {
            SimpleDateFormat simpleDateFormat = new SimpleDateFormat(format);
            Date date = simpleDateFormat.parse(dateString);
            formattedDate = DateUtils.format(DATE_FORMAT, date, null);
        } catch (ParseException e) {
            formattedDate = "";
        }
        return formattedDate;
    }

    private String getFormattedDate(Date date) {
        return DateUtils.format(DATE_FORMAT, date, null);
    }

    private String getEmailDate() {
        return DateUtils.format(DATE_FORMAT, emailLog.getTimestamp(), null);
    }

    private String getEmailTime() {
        return DateUtils.format(TIME_FORMAT, emailLog.getTimestamp(), null);
    }
}