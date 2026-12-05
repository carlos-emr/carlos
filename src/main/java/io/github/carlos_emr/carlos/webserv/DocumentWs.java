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

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import jakarta.jws.WebParam;
import jakarta.jws.WebService;

import io.github.carlos_emr.carlos.documentManager.DocumentListAccess;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;

import org.apache.commons.lang3.time.DateFormatUtils;
import org.apache.cxf.annotations.GZIP;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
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
@GZIP(threshold = AbstractWs.GZIP_THRESHOLD)
public class DocumentWs extends AbstractWs {
    private static final Logger logger = MiscUtils.getLogger();
    private static final String EDOC_OBJECT = "_edoc";

    @Autowired
    private DocumentManager documentManager;

    @Autowired
    private ProgramManager programManager;

    /**
     * Unscoped gate first, then the linked patient's scope before the transfer is built.
     *
     * <p>{@code DocumentTransfer.toTransfer} embeds the document's file bytes, and
     * {@code DocumentManager.getDocument} authorizes with an empty demographic scope, so the scoped
     * re-check has to happen here. Only documents linked to a patient carry a scope; module rows
     * that are not {@code demographic} keep the unscoped decision.</p>
     */
    public DocumentTransfer getDocument(Integer documentId) {
        requirePrivilege(EDOC_OBJECT, "r");
        DocumentListProfile.current();
        if (documentId == null || documentId <= 0) {
            throw new SecurityException("Document read access is required");
        }
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(getSecurityInfoManager(), loggedInInfo, documentId);
        try {
            Document document = documentManager.getDocument(loggedInInfo, documentId);
            CtlDocument ctlDocument = documentManager.getCtlDocumentByDocumentId(loggedInInfo, documentId);
            requireDocumentReadPrivilege(ctlDocument);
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
            return DocumentListAccess.readableStoredDocuments(caller, getSecurityInfoManager(), documents);
        } catch (RuntimeException failure) {
            throw new org.apache.cxf.binding.soap.SoapFault("Document access could not be verified",
                    failure, org.apache.cxf.binding.soap.SoapFault.FAULT_CODE_SERVER);
        }
    }

    /**
     * Patient scope of a document, or null when the row is not linked to a patient.
     *
     * <p>{@code ctl_document} is a generic join table: {@code moduleId} only means a demographic
     * number when {@code module} is {@code demographic}, so anything else must stay unscoped rather
     * than be read as a patient id.</p>
     */
    private Integer demographicScope(CtlDocument ctlDocument) {
        if (ctlDocument == null || ctlDocument.getId() == null || !ctlDocument.isDemographicDocument()) {
            return null;
        }
        return ctlDocument.getId().getModuleId();
    }

    private void requireDocumentReadPrivilege(CtlDocument ctlDocument) {
        Integer demographicId = demographicScope(ctlDocument);
        if (demographicId != null) {
            requirePrivilege(EDOC_OBJECT, "r", String.valueOf(demographicId));
        }
    }

    /**
     * Drops documents whose patient the caller may not read, for the bulk sync endpoint.
     *
     * <p>Costs one {@code ctl_document} lookup per document on top of the one
     * {@code DocumentTransfer.getTransfers} already performs. That duplication is deliberate: the
     * transfer builds the file bytes, so the decision has to be made before it runs.</p>
     */
    private List<Document> filterReadableDocuments(LoggedInInfo loggedInInfo, List<Document> documents) {
        List<Document> readable = new ArrayList<Document>();
        if (documents == null) {
            return readable;
        }
        for (Document document : documents) {
            if (document == null) {
                continue;
            }
            Integer demographicId = demographicScope(
                    documentManager.getCtlDocumentByDocumentId(loggedInInfo, document.getId()));
            if (demographicId == null || hasPrivilege(EDOC_OBJECT, "r", demographicId)) {
                readable.add(document);
            }
        }
        return readable;
    }
}
