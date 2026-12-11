/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.webserv;

import java.util.Calendar;
import java.util.Date;
import java.util.List;

import jakarta.jws.WebParam;
import jakarta.jws.WebService;

import io.github.carlos_emr.carlos.documentManager.DocumentListAccess;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;

import org.apache.commons.lang3.time.DateFormatUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DocumentTransfer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@WebService(targetNamespace = "http://ws.oscarehr.org/")
@Component
// Authorize and materialize each response against one snapshot of the document and its links.
@Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
@org.apache.cxf.interceptor.OutInterceptors(interceptors = {"io.github.carlos_emr.carlos.webserv.DocumentListProfileOutInterceptor"})
@org.apache.cxf.interceptor.OutFaultInterceptors(interceptors = {"io.github.carlos_emr.carlos.webserv.DocumentListProfileOutInterceptor"})
public class DocumentWs extends AbstractWs {
    private static final Logger logger = MiscUtils.getLogger();
    private static final String EDOC_OBJECT = "_edoc";

    @Autowired
    private DocumentManager documentManager;

    private final PatientConsentManager patientConsentManager;

    public DocumentWs() {
        this(null);
    }

    @Autowired
    public DocumentWs(PatientConsentManager patientConsentManager) {
        this.patientConsentManager = patientConsentManager;
    }

    // CXF can register a Java-created endpoint. Resolve its policy only when a protected read needs it.
    private PatientConsentManager consentManager() {
        return patientConsentManager != null ? patientConsentManager : SpringUtils.getBean(PatientConsentManager.class);
    }

    public DocumentTransfer getDocument(Integer documentId) {
        requirePrivilege(EDOC_OBJECT, "r");
        DocumentListProfile.current();
        if (documentId == null || documentId <= 0) {
            throw new SecurityException("Document read access is required");
        }
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        var patients = IncomingDocumentCapacityResponse.readableStoredDocumentPatients(getSecurityInfoManager(), loggedInInfo, documentId);
        if (!patients.stream().allMatch(patient -> consentManager().permitsPatientRead(loggedInInfo, patient))) {
            throw new SecurityException("Document read access is required");
        }
        try {
            Document document = documentManager.getDocument(loggedInInfo, documentId);
            CtlDocument ctlDocument = documentManager.getCtlDocumentByDocumentId(loggedInInfo, documentId);
            return (DocumentTransfer.toTransfer(document, ctlDocument));
        } catch (java.io.IOException e) {
            logger.error("Document content read failed: {}", io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(e));
            throw new org.apache.cxf.binding.soap.SoapFault("Document content could not be read",
                    org.apache.cxf.binding.soap.SoapFault.FAULT_CODE_SERVER);
        }
    }

    public DocumentTransfer[] getDocumentsUpdateAfterDate(Date updatedAfterThisDateExclusive, int itemsToReturn) {
        requirePrivilege(EDOC_OBJECT, "r");
        DocumentListProfile.current();
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        List<Document> documents = documentManager.getDocumentsUpdateAfterDateForSync(loggedInInfo,
                updatedAfterThisDateExclusive, itemsToReturn, rows -> readableDocuments(loggedInInfo, rows));
        return DocumentTransfer.getTransfers(loggedInInfo, documents);
    }

    public DocumentTransfer[] getDocumentsByProgramProviderDemographicDate(Integer programId, String providerNo, Integer demographicId, Calendar updatedAfterThisDateExclusive, int itemsToReturn) {
        requirePrivilege(EDOC_OBJECT, "r");
        if (demographicId != null) {
            requirePatientAccess(EDOC_OBJECT, "r", demographicId);
        }
        DocumentListProfile.current();
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        List<Document> documents = documentManager.getDocumentsByProgramProviderDemographicDateForSync(loggedInInfo,
                programId, providerNo, demographicId, updatedAfterThisDateExclusive.getTime(), itemsToReturn,
                rows -> readableDocuments(loggedInInfo, rows));
        logger.debug("programId=" + programId + ", providerNo=" + providerNo + ", demographicId=" + demographicId + ", updatedAfterThisDateExclusive=" + DateFormatUtils.ISO_DATETIME_FORMAT.format(updatedAfterThisDateExclusive) + ", itemsToReturn=" + itemsToReturn + ", results=" + documents.size());
        return DocumentTransfer.getTransfers(loggedInInfo, documents);
    }

    public DocumentTransfer[] getDocumentsByDemographicIdAfter(@WebParam(name = "lastUpdate") Calendar lastUpdate, @WebParam(name = "demographicId") Integer demographicId) {
        requirePrivilege(EDOC_OBJECT, "r");
        if (demographicId == null || demographicId <= 0) {
            return new DocumentTransfer[0];
        }
        requirePatientAccess(EDOC_OBJECT, "r", demographicId);
        DocumentListProfile.current();
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        List<Document> documents = documentManager.getDocumentsByDemographicIdUpdateAfterDate(loggedInInfo, demographicId, lastUpdate.getTime());
        List<Document> readable = readableDocuments(loggedInInfo, documents);
        return DocumentTransfer.getTransfers(loggedInInfo, readable);
    }

    @Override
    protected void writeDenialAudit(LoggedInInfo caller, String data) {
        // A denied request rolls its document snapshot back. The denial audit must still commit.
        LogAction.addLogSynchronousInNewTransaction(caller, "ws.accessDenied", data);
    }

    private List<Document> readableDocuments(LoggedInInfo caller, List<Document> documents) {
        try {
            return DocumentListAccess.readableStoredDocuments(caller, getSecurityInfoManager(), documents,
                    patient -> consentManager().permitsPatientRead(caller, patient));
        } catch (RuntimeException failure) {
            throw new org.apache.cxf.binding.soap.SoapFault("Document access could not be verified",
                    failure, org.apache.cxf.binding.soap.SoapFault.FAULT_CODE_SERVER);
        }
    }
}
