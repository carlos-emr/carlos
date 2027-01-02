/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Derived from ManageDocumentController.java.
 */
package io.github.carlos_emr.carlos.documentManager.service;

import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.documentManager.ConfirmedTransaction;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Persists the database records for a newly filed incoming document inside a single
 * {@link ConfirmedTransaction}.
 *
 * <p>File validation, page counting, and moving the queued PDF into the document store happen
 * before this service is called so no database transaction stays open during file I/O. Because
 * the queued source file has already been moved out of the incoming queue when this service runs,
 * callers must preserve the destination file on any failure or rollback and report an unconfirmed
 * outcome rather than deleting the only copy of the document.</p>
 *
 * @since 2027-01-01
 */
@Service
public class IncomingDocumentFilingService {

    private static final Logger log = MiscUtils.getLogger();

    private final CtlDocumentDao ctlDocumentDao;
    private final ProviderInboxRoutingDao providerInboxRoutingDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final SecRoleDao secRoleDao;
    private final CaseManagementManager caseManagementManager;
    private final ConfirmedTransaction confirmedTransaction;

    /**
     * Creates the service with all collaborators required to file an incoming document.
     *
     * @param ctlDocumentDao CtlDocumentDao DAO for loading and merging document ownership links
     * @param providerInboxRoutingDao ProviderInboxRoutingDao DAO for strict provider inbox routing
     * @param patientLabRoutingDao PatientLabRoutingDao DAO for patient document routing
     * @param secRoleDao SecRoleDao DAO for resolving the reporter role on chart notes
     * @param caseManagementManager CaseManagementManager manager persisting filing chart notes
     * @param confirmedTransaction ConfirmedTransaction wrapper for REQUIRES_NEW confirmed writes
     */
    public IncomingDocumentFilingService(
            CtlDocumentDao ctlDocumentDao,
            ProviderInboxRoutingDao providerInboxRoutingDao,
            PatientLabRoutingDao patientLabRoutingDao,
            SecRoleDao secRoleDao,
            CaseManagementManager caseManagementManager,
            ConfirmedTransaction confirmedTransaction) {
        this.ctlDocumentDao = ctlDocumentDao;
        this.providerInboxRoutingDao = providerInboxRoutingDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.secRoleDao = secRoleDao;
        this.caseManagementManager = caseManagementManager;
        this.confirmedTransaction = confirmedTransaction;
    }

    /**
     * Database inputs for filing an incoming PDF after it has been moved into the document store.
     *
     * @param document EDoc metadata object populated with storage name, type, and patient module
     * @param demographicNo int positive target patient demographic number
     * @param docType String validated incoming document type
     * @param documentDescription String submitted document description text
     * @param flagProviders String[] optional provider numbers selected for inbox routing
     * @param providerNo String authenticated provider number for the audit record
     * @param remoteAddr String client remote address for the audit record
     * @param userNo String session user identifier recorded on the chart note
     * @param numberOfPages int validated page count of the moved PDF
     * @param programNoSupplier Supplier&lt;String&gt; lazy lookup for the filing note's program number
     */
    public record IncomingFilingCommand(
            EDoc document,
            int demographicNo,
            String docType,
            String documentDescription,
            String[] flagProviders,
            String providerNo,
            String remoteAddr,
            String userNo,
            int numberOfPages,
            Supplier<String> programNoSupplier) {

        /** Validates required fields and copies mutable provider arrays defensively. */
        public IncomingFilingCommand {
            Objects.requireNonNull(document, "document must not be null");
            Objects.requireNonNull(programNoSupplier, "programNoSupplier must not be null");
            if (demographicNo <= 0) {
                throw new IllegalArgumentException("A valid patient is required to file the document.");
            }
            flagProviders = flagProviders == null ? new String[0] : flagProviders.clone();
        }

        @Override
        public String[] flagProviders() {
            return flagProviders.clone();
        }
    }

    /**
     * Inserts the document record, logs the addition, routes to selected providers via
     * {@link ProviderInboxRoutingDao#addToProviderInboxStrict(String, Integer, String)}, ensures
     * patient routing exists, updates the control link, and records a chart note for demographic
     * documents — all inside one {@link ConfirmedTransaction}.
     *
     * <p>The destination file on disk must NOT be deleted when this method throws, because the
     * caller has already moved the queued source file into the document store and deleting the
     * destination would destroy the only copy of the document.</p>
     *
     * @param command IncomingFilingCommand prepared metadata and audit context
     * @return int the newly assigned document number
     * @throws IllegalArgumentException if any selected provider number is invalid
     * @throws ConfirmedTransaction.UnconfirmedException if commit outcome is unknown
     */
    public int fileIncomingDocument(IncomingFilingCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        String demographicNoText = String.valueOf(command.demographicNo());

        return confirmedTransaction.execute(() -> {
            EDoc newDoc = command.document();
            newDoc.setContentType("application/pdf");
            newDoc.setNumberOfPages(command.numberOfPages());
            String docNo = EDocUtil.addDocumentSQL(newDoc);
            int parsedDocNo = Integer.parseInt(docNo);
            LogAction.addLog(command.providerNo(), LogConst.ADD, LogConst.CON_DOCUMENT,
                    docNo, command.remoteAddr(), demographicNoText);
            routeDocumentToProviders(command.flagProviders(), docNo);

            List<PatientLabRouting> patientLabRoutingList =
                    patientLabRoutingDao.findByLabNoAndLabType(parsedDocNo, LabResultData.DOCUMENT);
            if (patientLabRoutingList == null || patientLabRoutingList.isEmpty()) {
                PatientLabRouting patientLabRouting = new PatientLabRouting();
                patientLabRouting.setDemographicNo(command.demographicNo());
                patientLabRouting.setLabNo(parsedDocNo);
                patientLabRouting.setLabType(LabResultData.DOCUMENT);
                patientLabRoutingDao.persist(patientLabRouting);
            }
            CtlDocument ctlDocument = ctlDocumentDao.getCtrlDocument(parsedDocNo);
            ctlDocument.getId().setModuleId(command.demographicNo());
            ctlDocumentDao.merge(ctlDocument);
            if (ctlDocument.isDemographicDocument()) {
                saveDocNote(command.userNo(), command.programNoSupplier().get(),
                        command.documentDescription(), demographicNoText, docNo);
            }
            return parsedDocNo;
        });
    }

    /**
     * Validates every selected provider number and adds the document to each inbox strictly.
     * Package-private so callers cannot invoke routing outside {@link #fileIncomingDocument}.
     *
     * @param flagProviders String[] provider numbers to route to
     * @param docNo String newly assigned document number
     */
    void routeDocumentToProviders(String[] flagProviders, String docNo) {
        if (flagProviders == null || flagProviders.length == 0) {
            return;
        }

        // Validate every selected recipient before beginning routing. A rejected or
        // failed delivery must abort and roll back the filing transaction, never look successful.
        for (String proNo : flagProviders) {
            if (proNo == null || !proNo.matches("^[a-zA-Z0-9_-]+$")) {
                throw new IllegalArgumentException("Invalid selected provider");
            }
        }
        int parsedDocNo = Integer.parseInt(docNo);
        for (String proNo : flagProviders) {
            providerInboxRoutingDao.addToProviderInboxStrict(proNo, parsedDocNo, LabResultData.DOCUMENT);
        }
    }

    private void saveDocNote(String userNo, String programNo, String docDesc, String demographicNo, String documentId) {
        Date now = EDocUtil.getDmsDateTimeAsDate();
        CaseManagementNote cmn = new CaseManagementNote();
        cmn.setUpdate_date(now);
        cmn.setObservation_date(now);
        cmn.setDemographic_no(demographicNo);
        // Set the provider number to -1 so the editor appears as 'System'.
        cmn.setProviderNo("-1");
        Provider provider = EDocUtil.getProvider(userNo);
        String provFirstName = "";
        String provLastName = "";
        if (provider != null) {
            provFirstName = provider.getFirstName();
            provLastName = provider.getLastName();
        }
        String strNote = "Document" + " " + docDesc + " " + "created at " + now + " by "
                + provFirstName + " " + provLastName + ".";

        cmn.setNote(strNote);
        cmn.setSigned(true);
        cmn.setSigning_provider_no("-1");
        cmn.setProgram_no(programNo);

        SecRole doctorRole = secRoleDao.findByName("doctor");
        cmn.setReporter_caisi_role(doctorRole == null || doctorRole.getId() == null ? "0" : doctorRole.getId().toString());

        cmn.setReporter_program_team("0");
        cmn.setLocked(false);
        cmn.setHistory(strNote);
        cmn.setPosition(0);

        Long noteId = caseManagementManager.saveNoteSimpleReturnID(cmn);
        log.info("Document Note ID: {}", noteId);

        CaseManagementNoteLink cmnl = new CaseManagementNoteLink();
        cmnl.setTableName(CaseManagementNoteLink.DOCUMENT);
        cmnl.setTableId(Long.parseLong(documentId));
        cmnl.setNoteId(noteId);
        EDocUtil.addCaseMgmtNoteLink(cmnl);
    }
}
