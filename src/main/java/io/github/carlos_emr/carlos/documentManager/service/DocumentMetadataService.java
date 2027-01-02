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

import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import jakarta.persistence.OptimisticLockException;

import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.documentManager.ConfirmedTransaction;
import io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * Persists metadata updates, patient routing changes, and provider inbox unlinks for stored
 * documents inside a single {@link ConfirmedTransaction}.
 *
 * <p>Every mutation locks the document row via {@link DocumentDao#findForPageMutation(Integer)},
 * rechecks write authorization after acquiring the lock, and uses strict provider inbox routing
 * so partial failures roll back atomically.</p>
 *
 * @since 2027-01-01
 */
@Service
public class DocumentMetadataService {

    private static final String DEMOGRAPHIC_MODULE = "demographic";

    private final DocumentDao documentDao;
    private final CtlDocumentDao ctlDocumentDao;
    private final ProviderInboxRoutingDao providerInboxRoutingDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final DemographicDao demographicDao;
    private final DemographicMergedDao demographicMergedDao;
    private final DocumentAssignmentHistory documentAssignmentHistory;
    private final SecurityInfoManager securityInfoManager;
    private final ConfirmedTransaction confirmedTransaction;

    /**
     * Creates the service with all collaborators required for transactional metadata updates.
     *
     * @param documentDao DocumentDao DAO for document lookups, row locks, and merges
     * @param ctlDocumentDao CtlDocumentDao DAO for document ownership links
     * @param providerInboxRoutingDao ProviderInboxRoutingDao DAO for provider inbox routing
     * @param patientLabRoutingDao PatientLabRoutingDao DAO for patient lab/document routing
     * @param demographicDao DemographicDao DAO for merge-safe patient row locks
     * @param demographicMergedDao DemographicMergedDao DAO for checking retired patient charts
     * @param documentAssignmentHistory DocumentAssignmentHistory service recording chart history notes
     * @param securityInfoManager SecurityInfoManager manager enforcing document and patient access
     * @param confirmedTransaction ConfirmedTransaction wrapper for REQUIRES_NEW confirmed writes
     */
    public DocumentMetadataService(
            @Qualifier("documentDao") DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            ProviderInboxRoutingDao providerInboxRoutingDao,
            PatientLabRoutingDao patientLabRoutingDao,
            DemographicDao demographicDao,
            DemographicMergedDao demographicMergedDao,
            DocumentAssignmentHistory documentAssignmentHistory,
            SecurityInfoManager securityInfoManager,
            ConfirmedTransaction confirmedTransaction) {
        this.documentDao = documentDao;
        this.ctlDocumentDao = ctlDocumentDao;
        this.providerInboxRoutingDao = providerInboxRoutingDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.demographicDao = demographicDao;
        this.demographicMergedDao = demographicMergedDao;
        this.documentAssignmentHistory = documentAssignmentHistory;
        this.securityInfoManager = securityInfoManager;
        this.confirmedTransaction = confirmedTransaction;
    }

    /**
     * Input values for updating metadata, provider routing, and patient assignment of a stored document.
     *
     * @param documentId int positive stored document identifier
     * @param requestedPatient String target patient ID, {@code "0"}, {@code "-1"}, or {@code null}
     * @param filedPatient String previously displayed patient ID, {@code "0"}, or {@code null}
     * @param description String trimmed document description, or {@code null} when omitted
     * @param docType String posted document type; blank values leave the stored type intact
     * @param observationDate Date validated calendar date for the document observation date
     * @param flagProviders String[] provider numbers to route the document to
     */
    public record MetadataUpdateCommand(
            int documentId,
            String requestedPatient,
            String filedPatient,
            String description,
            String docType,
            Date observationDate,
            String[] flagProviders) {

        /** Copies mutable inputs defensively to isolate the transaction snapshot. */
        public MetadataUpdateCommand {
            observationDate = observationDate == null ? null : new Date(observationDate.getTime());
            flagProviders = flagProviders == null ? new String[0] : flagProviders.clone();
        }

        @Override
        public Date observationDate() {
            return observationDate == null ? null : new Date(observationDate.getTime());
        }

        @Override
        public String[] flagProviders() {
            return flagProviders.clone();
        }
    }

    /**
     * Outcome of a confirmed metadata update.
     *
     * @param documentId String updated document identifier
     * @param patient String authorized destination patient identifier, or {@code null}
     */
    public record MetadataUpdateResult(String documentId, String patient) {
    }

    /**
     * Outcome of a confirmed provider unlink operation.
     *
     * @param documentId int updated document identifier
     * @param linkedProviders List&lt;ProviderInboxItem&gt; active remaining linked providers (status != {@code "X"})
     */
    public record ProviderUnlinkResult(int documentId, List<ProviderInboxItem> linkedProviders) {

        /** Copies the provider list defensively so callers cannot mutate service results. */
        public ProviderUnlinkResult {
            linkedProviders = List.copyOf(linkedProviders);
        }
    }

    /**
     * Updates stored document metadata, optional provider inbox routing, and optional patient filing
     * inside a single {@link ConfirmedTransaction}.
     *
     * @param info LoggedInInfo authenticated user session context
     * @param command MetadataUpdateCommand validated request values for the update
     * @return MetadataUpdateResult the saved document ID and authorized patient ID
     * @throws SecurityException if authorization, document selection, or provider selection fails
     * @throws OptimisticLockException if {@code filedPatient} no longer matches the stored owner
     * @throws IllegalArgumentException if the destination chart is unavailable or shared ambiguously
     * @throws ConfirmedTransaction.UnconfirmedException if commit outcome is unknown
     */
    public MetadataUpdateResult updateMetadata(LoggedInInfo info, MetadataUpdateCommand command) {
        if (command.documentId() <= 0) {
            throw new SecurityException("Invalid document selection");
        }
        int documentId = command.documentId();
        String sourceId = String.valueOf(documentId);
        IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, sourceId);

        return confirmedTransaction.execute(() -> {
            Document document = documentDao.findForPageMutation(documentId);
            if (document == null) {
                throw new SecurityException("Document is not available");
            }
            // Recheck after waiting for another metadata/page operation's row lock.
            IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, sourceId);
            CtlDocument primary = ctlDocumentDao.getCtrlDocument(documentId);
            if (command.filedPatient() != null) {
                // Uploads and received faxes without a patient are stored with module_id -1,
                // the viewer posts "no patient yet" as 0.
                Integer owner = primary != null && primary.isDemographicDocument()
                        ? primary.getId().getModuleId() : null;
                String current = owner != null && owner > 0 ? String.valueOf(owner) : "0";
                if (!current.equals(command.filedPatient()) && !current.equals(command.requestedPatient())) {
                    throw new OptimisticLockException("The document's patient has changed");
                }
            }
            String patient = authorizedMetadataPatient(info, primary, command.requestedPatient());
            String[] providers = validatedMetadataProviders(command.flagProviders());
            // No audit, metadata, routing or note write precedes all authorization checks.
            LogAction.addLogStrict(info, LogConst.UPDATE, LogConst.CON_DOCUMENT, sourceId, patient,
                    "Document metadata updated");
            if (providers.length > 0) {
                for (String provider : new LinkedHashSet<>(Arrays.asList(providers))) {
                    providerInboxRoutingDao.addToProviderInboxStrict(provider, documentId, LabResultData.DOCUMENT);
                }
                if (!providerInboxRoutingDao.removeLinkFromDocument(LabResultData.DOCUMENT, documentId, "0")) {
                    throw new IllegalStateException("Unassigned provider cleanup was not confirmed");
                }
            }
            document.setDocdesc(command.description());
            // A viewer that does not offer the stored type posts a blank one, which is not a request to clear it.
            String type = command.docType();
            if (type != null && !type.isBlank()) {
                document.setDoctype(type);
            }
            document.setObservationdate(command.observationDate());
            documentDao.merge(document);
            if (patient != null) {
                routeMetadataPatient(info, document, primary, Integer.parseInt(patient));
            }
            return new MetadataUpdateResult(sourceId, patient);
        });
    }

    /**
     * Marks a provider inbox routing link removed for a document inside a single
     * {@link ConfirmedTransaction} and returns the remaining active provider links.
     *
     * @param info LoggedInInfo authenticated user session context
     * @param documentId int positive stored document identifier
     * @param providerNo String provider number to unlink
     * @return ProviderUnlinkResult the document ID and remaining active provider links
     * @throws SecurityException if selection or document write authorization fails
     * @throws IllegalStateException if the unlink update was not confirmed
     * @throws ConfirmedTransaction.UnconfirmedException if commit outcome is unknown
     */
    public ProviderUnlinkResult removeProviderLink(LoggedInInfo info, int documentId, String providerNo) {
        if (documentId <= 0 || providerNo == null || !providerNo.matches("[a-zA-Z0-9_-]+")) {
            throw new SecurityException("Invalid document provider selection");
        }
        String selectedId = String.valueOf(documentId);
        IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, selectedId);

        return confirmedTransaction.execute(() -> {
            if (documentDao.findForPageMutation(documentId) == null) {
                throw new SecurityException("Document is not available");
            }
            IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, selectedId);
            if (!providerInboxRoutingDao.removeLinkFromDocument(LabResultData.DOCUMENT, documentId, providerNo)) {
                throw new IllegalStateException("Provider unlink was not confirmed");
            }
            // Unlink preserves the routing audit row with status X. Match the viewer's
            // active-provider list instead of reporting that retained row as still linked.
            List<ProviderInboxItem> linkedProviders = providerInboxRoutingDao
                    .getProvidersWithRoutingForDocument(LabResultData.DOCUMENT, documentId)
                    .stream()
                    .filter(link -> !"X".equals(link.getStatus()))
                    .toList();
            return new ProviderUnlinkResult(documentId, linkedProviders);
        });
    }

    private String authorizedMetadataPatient(LoggedInInfo info, CtlDocument primary, String requestedPatient) {
        String patient = IncomingDocumentCapacityResponse.positiveId(requestedPatient) ? requestedPatient : null;
        if (primary != null && !primary.isDemographicDocument() && patient != null) {
            // Provider viewers echo their module ID as demog; it is not a patient ID.
            if (!("provider".equals(primary.getId().getModule()) || "providers".equals(primary.getId().getModule()))
                    || !patient.equals(String.valueOf(primary.getId().getModuleId()))) {
                throw new SecurityException("Patient selection does not match document module");
            }
            return null;
        }
        if (patient != null) {
            IncomingDocumentCapacityResponse.requirePatientDocumentWriteAccess(securityInfoManager, info, patient);
            int destination = Integer.parseInt(patient);
            // Merges take this same patient-row lock before retiring the chart. Inactive charts
            // remain selectable when the viewer's active-only filter is cleared.
            if (!demographicDao.lockForMerge(destination)
                    || !demographicMergedDao.findCurrentByDemographicNo(destination).isEmpty()) {
                throw new IllegalArgumentException("The selected patient chart is no longer available");
            }
        }
        return patient;
    }

    private static String[] validatedMetadataProviders(String[] providers) {
        if (providers == null) {
            return new String[0];
        }
        for (String provider : providers) {
            if (provider == null || !provider.matches("[a-zA-Z0-9_-]+")) {
                throw new SecurityException("Invalid provider selection");
            }
        }
        return providers;
    }

    private void routeMetadataPatient(LoggedInInfo info, Document document, CtlDocument primary, int target) {
        int documentId = document.getDocumentNo();
        List<CtlDocument> links = ctlDocumentDao.findByDocumentNoAndModule(documentId, DEMOGRAPHIC_MODULE);
        Set<Integer> owners = new HashSet<>();
        for (CtlDocument link : links) {
            owners.add(link.getId().getModuleId());
        }
        boolean newAssignment = !owners.contains(target);
        if (newAssignment && owners.stream().filter(id -> id != null && id > 0).count() > 1) {
            // The form has no source selector for an explicitly shared document.
            throw new IllegalArgumentException("Select a single source chart before moving this document");
        }
        Set<Integer> formerPatients = new TreeSet<>();
        if (newAssignment) {
            replaceMetadataPatientLinks(documentId, target, primary, links, formerPatients);
            owners.clear();
            owners.add(target);
        }

        reconcileMetadataRoutes(info, documentId, target, owners, formerPatients);
        if (newAssignment || !formerPatients.isEmpty()) {
            documentAssignmentHistory.record(info, document, formerPatients, target, newAssignment);
        }
    }

    private void replaceMetadataPatientLinks(int documentId, int target, CtlDocument primary,
                                             List<CtlDocument> links, Set<Integer> formerPatients) {
        CtlDocument replacement = new CtlDocument();
        replacement.setId(new CtlDocumentPK(DEMOGRAPHIC_MODULE, target, documentId));
        replacement.setStatus(primary == null ? "A" : primary.getStatus());
        ctlDocumentDao.persist(replacement);
        for (CtlDocument old : links) {
            Integer owner = old.getId().getModuleId();
            if (owner != null && owner > 0) {
                formerPatients.add(owner);
            }
            if (!ctlDocumentDao.remove(old.getId())) {
                throw new IllegalStateException("Document ownership changed");
            }
        }
    }

    private void reconcileMetadataRoutes(LoggedInInfo info, int documentId, int target,
                                         Set<Integer> owners, Set<Integer> formerPatients) {
        Set<Integer> routed = new HashSet<>();
        for (PatientLabRouting route : patientLabRoutingDao.findByLabNoAndLabTypeForUpdate(
                documentId, LabResultData.DOCUMENT)) {
            Integer owner = route.getDemographicNo();
            if (owners.contains(owner) && routed.add(owner)) {
                continue;
            }
            if (owner != null && owner > 0 && !owners.contains(owner)) {
                IncomingDocumentCapacityResponse.requirePatientDocumentWriteAccess(
                        securityInfoManager, info, owner.toString());
                formerPatients.add(owner);
            }
            patientLabRoutingDao.remove(route);
        }
        if (!routed.contains(target)) {
            PatientLabRouting route = new PatientLabRouting();
            route.setDemographicNo(target);
            route.setLabNo(documentId);
            route.setLabType(LabResultData.DOCUMENT);
            patientLabRoutingDao.persist(route);
        }
    }
}
